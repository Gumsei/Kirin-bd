package com.raman.coverflix.ui

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.StreamKey
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.DownloaderFactory
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.PlaybackNet
import com.raman.coverflix.data.SubtitleTrack
import com.raman.coverflix.data.OpenSubtitles
import com.raman.coverflix.data.Title
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** Magnets and the in-app torrent stream can't be saved. Other links on this phone are a plugin's own relay, and can. */
internal fun isDownloadableUrl(url: String) =
    url.startsWith("http", true) && !Regex("http://127\\.0\\.0\\.1:\\d+/stream").matches(url)

/**
 * Offline downloads on Media3: direct files (MP4 / MKV), HLS and DASH, with the stream's own request headers.
 * Media lives in a cache that is never evicted, and the player reads from it, so a download plays without a network.
 */
object DownloadStore {
    /** What a download needs to be listed and played again. */
    data class Meta(
        val title: Title, val videoId: String, val label: String, val episode: Int,
        val headers: Map<String, String>, val subtitles: List<SubtitleTrack>
    ) {
        fun playCtx() = PlayCtx(title, videoId, label, headers = headers, episode = episode, subtitles = subtitles)
    }

    data class Item(val download: Download, val meta: Meta) {
        val id: String get() = download.request.id
        val url: String get() = download.request.uri.toString()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + com.raman.coverflix.data.CrashGuard.handler)
    private var database: StandaloneDatabaseProvider? = null
    private var offline: SimpleCache? = null
    private var manager: DownloadManager? = null

    @Synchronized
    fun database(c: Context): StandaloneDatabaseProvider =
        database ?: StandaloneDatabaseProvider(c.applicationContext).also { database = it }

    @Synchronized
    fun cache(c: Context): SimpleCache = offline ?: SimpleCache(
        File(c.applicationContext.getExternalFilesDir(null) ?: c.applicationContext.filesDir, "offline"),
        NoOpCacheEvictor(), database(c)
    ).also { offline = it }

    private fun http(headers: Map<String, String>) = OkHttpDataSource.Factory(PlaybackNet.client)
        .apply { if (headers.none { it.key.equals("User-Agent", true) }) setUserAgent(PlaybackNet.UA) }
        .setDefaultRequestProperties(headers)

    /** Must first be called on the main thread. */
    fun manager(c: Context): DownloadManager = manager ?: run {
        val app = c.applicationContext
        val executor = Executors.newFixedThreadPool(4)
        // One factory per request, so every download sends the headers its own stream asked for.
        val factory = object : DownloaderFactory {
            override fun createDownloader(request: DownloadRequest): Downloader {
                val source = CacheDataSource.Factory().setCache(cache(app))
                    .setUpstreamDataSourceFactory(http(meta(request)?.headers.orEmpty()))
                return DefaultDownloaderFactory(source, executor).createDownloader(request)
            }
        }
        DownloadManager(app, DefaultDownloadIndex(database(app)), factory)
            .apply {
                maxParallelDownloads = 2
                addListener(object : DownloadManager.Listener {
                    override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) {
                        if (download.state == Download.STATE_COMPLETED) DownloadExport.video(app, download)
                    }
                })
            }
            .also { manager = it }
    }

    /** Picks unfinished downloads back up after the app was closed. */
    fun resumePending(c: Context) {
        runCatching { DownloadService.start(c.applicationContext, FlixDownloadService::class.java) }
        runCatching { DownloadExport.catchUp(c) }
    }

    fun start(c: Context, play: PlayCtx, url: String, headers: Map<String, String> = play.headers) {
        val app = c.applicationContext
        fun say(m: String) = Toast.makeText(app, m, Toast.LENGTH_LONG).show()
        if (!isDownloadableUrl(url)) {
            say("Torrents and web pages can't be downloaded. Pick a direct or HLS source.")
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && c is Activity &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) c.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 41)
        say("Preparing download…")
        scope.launch {
            runCatching {
                val (request, subs) = withContext(Dispatchers.IO) {
                    val id = "${play.title.key}|${play.videoId}"
                    val (mime, keys) = inspect(url, headers)
                    // Saving a title for offline: also keep the best online-subtitle match in the viewer's first language.
                    val online = runCatching { OpenSubtitles.bestForOffline(play) }.getOrNull()
                    val subs = saveSubtitles(app, id, play.subtitles + listOfNotNull(online), headers)
                    val meta = Meta(play.title, play.videoId, play.label, play.episode, headers, subs)
                    DownloadRequest.Builder(id, Uri.parse(url)).setMimeType(mime).setStreamKeys(keys)
                        .setData(encode(meta)).build() to subs
                }
                manager(app)
                // A previous copy of this episode from another source is replaced, not merged with.
                val old = withContext(Dispatchers.IO) { manager(app).downloadIndex.getDownload(request.id) }
                if (old != null && old.request.uri != request.uri) {
                    DownloadService.sendRemoveDownload(app, FlixDownloadService::class.java, request.id, false)
                }
                DownloadService.sendAddDownload(app, FlixDownloadService::class.java, request, false)
                say("Downloading ${play.label}")
            }.onFailure { say("Couldn't download: ${it.message ?: "this source refused the request"}") }
        }
    }

    private fun get(url: String, headers: Map<String, String>, range: String? = null): Response {
        val b = Request.Builder().url(url)
        if (headers.none { it.key.equals("User-Agent", true) }) b.header("User-Agent", PlaybackNet.UA)
        headers.forEach { (k, v) -> b.header(k, v) }
        if (range != null) b.header("Range", range)
        val res = PlaybackNet.client.newCall(b.build()).execute()
        if (!res.isSuccessful) { res.close(); throw IOException("Server answered ${res.code}") }
        return res
    }

    /** Works out what the link really is (many have no extension) and which single quality to save. */
    private fun inspect(url: String, headers: Map<String, String>): Pair<String?, List<StreamKey>> {
        val (type, head) = get(url, headers, "bytes=0-2047").use {
            it.header("Content-Type").orEmpty().lowercase() to it.peekBody(2048).string().trimStart('\uFEFF', ' ', '\n', '\r')
        }
        return when {
            head.startsWith("#EXTM3U") || "mpegurl" in type -> MimeTypes.APPLICATION_M3U8 to hlsKeys(url, headers)
            "<MPD" in head || "dash+xml" in type -> MimeTypes.APPLICATION_MPD to dashKeys(url, headers)
            "text/html" in type -> throw IOException("this link is a web page, not a video")
            else -> null to emptyList()
        }
    }

    /** Best variant up to 1080p plus its audio tracks; without keys Media3 would save every quality. */
    private fun hlsKeys(url: String, headers: Map<String, String>): List<StreamKey> = get(url, headers).use { res ->
        val list = HlsPlaylistParser().parse(Uri.parse(res.request.url.toString()), res.body.byteStream())
        if (list !is HlsMultivariantPlaylist || list.variants.isEmpty()) return@use emptyList()
        val all = list.variants.indices.toList()
        val pool = all.filter { list.variants[it].format.height <= 1080 }.ifEmpty { all }
        val best = pool.maxByOrNull { list.variants[it].format.height * 100_000_000L + list.variants[it].format.bitrate }!!
        val group = list.variants[best].audioGroupId
        // Group 0 = video variants, group 1 = audio renditions.
        listOf(StreamKey(0, best)) +
            list.audios.indices.filter { group != null && list.audios[it].groupId == group }.map { StreamKey(1, it) }
    }

    private fun dashKeys(url: String, headers: Map<String, String>): List<StreamKey> = get(url, headers).use { res ->
        val mpd = DashManifestParser().parse(Uri.parse(res.request.url.toString()), res.body.byteStream())
        val keys = ArrayList<StreamKey>()
        for (p in 0 until mpd.periodCount) {
            mpd.getPeriod(p).adaptationSets.forEachIndexed { a, set ->
                val reps = set.representations
                if (reps.isEmpty()) return@forEachIndexed
                val pool = reps.indices.filter { reps[it].format.height <= 1080 }.ifEmpty { reps.indices.toList() }
                if (set.type == C.TRACK_TYPE_VIDEO || set.type == C.TRACK_TYPE_AUDIO) {
                    val best = pool.maxByOrNull { reps[it].format.height * 100_000_000L + reps[it].format.bitrate }!!
                    keys.add(StreamKey(p, a, best))
                }
            }
        }
        keys
    }

    private fun subtitleDir(c: Context, id: String) = File(c.filesDir, "offline_subs/${id.hashCode()}")

    private fun saveSubtitles(c: Context, id: String, subs: List<SubtitleTrack>, headers: Map<String, String>): List<SubtitleTrack> {
        val dir = subtitleDir(c, id).apply { mkdirs() }
        return subs.take(12).mapIndexedNotNull { i, s ->
            runCatching {
                val path = s.url.substringBefore('?').lowercase()
                val ext = listOf("vtt", "ass", "ssa", "ttml", "xml").firstOrNull { path.endsWith(".$it") } ?: "srt"
                val file = File(dir, "$i.$ext")
                if (s.url.startsWith("file:", true)) {
                    // A subtitle already on this phone (downloaded from online subtitles): copy it next to the video.
                    File(Uri.parse(s.url).path ?: return@runCatching null).copyTo(file, overwrite = true)
                } else {
                    get(s.url, headers).use { res -> file.outputStream().use { res.body.byteStream().copyTo(it) } }
                }
                SubtitleTrack(Uri.fromFile(file).toString(), s.lang, s.label)
            }.getOrNull()
        }
    }

    private fun encode(m: Meta): ByteArray = JSONObject()
        .put("title", m.title.toJson()).put("videoId", m.videoId).put("label", m.label).put("episode", m.episode)
        .put("headers", JSONObject().also { h -> m.headers.forEach { (k, v) -> h.put(k, v) } })
        .put("subs", JSONArray().also { a ->
            m.subtitles.forEach { a.put(JSONObject().put("url", it.url).put("lang", it.lang).put("label", it.label)) }
        })
        .toString().toByteArray()

    internal fun meta(r: DownloadRequest): Meta? = runCatching {
        val o = JSONObject(String(r.data))
        val h = o.getJSONObject("headers")
        val s = o.getJSONArray("subs")
        Meta(
            Title.fromJson(o.getJSONObject("title")), o.getString("videoId"), o.getString("label"), o.optInt("episode"),
            h.keys().asSequence().associateWith { h.getString(it) },
            (0 until s.length()).map { s.getJSONObject(it).let { x -> SubtitleTrack(x.getString("url"), x.getString("lang"), x.getString("label")) } }
        )
    }.getOrNull()

    /** Newest first, with live progress for the ones that are running. Call from the main thread. */
    suspend fun list(c: Context): List<Item> {
        val m = manager(c)
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                val out = ArrayList<Download>()
                m.downloadIndex.getDownloads().use { while (it.moveToNext()) out.add(it.download) }
                out
            }.getOrDefault(ArrayList())
        }
        val live = m.currentDownloads.associateBy { it.request.id }
        return saved.map { live[it.request.id] ?: it }
            .sortedByDescending { it.startTimeMs }
            .mapNotNull { d -> meta(d.request)?.let { Item(d, it) } }
    }

    /** The saved request for [url], so the player opens the same renditions that were downloaded. */
    fun requestFor(c: Context, url: String): DownloadRequest? = runCatching {
        manager(c).downloadIndex.getDownloads(Download.STATE_COMPLETED).use {
            while (it.moveToNext()) if (it.download.request.uri.toString() == url) return@use it.download.request
            null
        }
    }.getOrNull()

    fun pause(c: Context, id: String) =
        DownloadService.sendSetStopReason(c.applicationContext, FlixDownloadService::class.java, id, 1, false)

    fun resume(c: Context, item: Item) {
        val app = c.applicationContext
        if (item.download.state == Download.STATE_FAILED)
            DownloadService.sendAddDownload(app, FlixDownloadService::class.java, item.download.request, false)
        else DownloadService.sendSetStopReason(app, FlixDownloadService::class.java, item.id, Download.STOP_REASON_NONE, false)
    }

    fun remove(c: Context, id: String) {
        DownloadService.sendRemoveDownload(c.applicationContext, FlixDownloadService::class.java, id, false)
        runCatching { subtitleDir(c, id).deleteRecursively() }
        DownloadExport.forget(c, id)
    }
}
