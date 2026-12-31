package com.raman.coverflix.cs

import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.raman.coverflix.data.SourceHealth
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.SubtitleTrack
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections

/** What the user wants to watch, in terms a CloudStream source understands. */
data class CsQuery(val name: String, val year: Int?, val kind: String /* movie | series | anime */, val season: Int, val episode: Int)

/**
 * Finds a title on every installed CloudStream source (search -> best match -> load -> loadLinks) and turns the links
 * the plugins produce into [Stream]s. Results are emitted source by source as each one answers.
 */
object CsResolver {
    private val MOVIE = setOf("Movie", "AnimeMovie", "Cartoon", "Documentary", "Others")
    private val SERIES = setOf("TvSeries", "Cartoon", "Anime", "OVA", "AsianDrama", "Documentary", "Others")
    private val ANIME = setOf("Anime", "OVA", "AnimeMovie")

    private val ENTRY_PREFIXES = listOf("kitsu:", "mal:", "anilist:")

    // Tighter than before: a source that needs longer than this is one the viewer would rather skip than wait for.
    private const val SEARCH_MS = 8_000L
    private const val LOAD_MS = 15_000L
    private const val LINKS_MS = 18_000L
    private const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

    /** "tt123:2:5" -> season 2, episode 5. Null when [videoId] has no season/episode suffix. */
    fun seasonEpisodeOf(videoId: String): Pair<Int, Int>? {
        val m = Regex(":(\\d+):(\\d+)$").find(videoId) ?: return null
        // Kitsu / MyAnimeList / AniList ids are "<service>:<entry>:<episode>": the first number is the entry (one cour
        // of a franchise), not a season, so the episode is numbered within that entry.
        if (ENTRY_PREFIXES.any { videoId.startsWith(it, true) }) return 1 to m.groupValues[2].toInt()
        return m.groupValues[1].toInt() to m.groupValues[2].toInt()
    }

    fun sourcesFor(host: CsHost, q: CsQuery): List<MainAPI> {
        val wanted = when (q.kind) { "movie" -> MOVIE; "anime" -> ANIME; else -> SERIES }
        return host.apis().filter { api -> api.supportedTypes.any { it.name in wanted } }
    }

    /** The health-tracking name for a plugin; it is also the `addon` of every stream the plugin produces. */
    private fun keyOf(api: MainAPI) = "CloudStream · ${api.name}"

    fun streams(host: CsHost, q: CsQuery): Flow<List<Stream>> = channelFlow {
        val began = SystemClock.elapsedRealtime()
        host.ensureLoaded()
        val ready = SystemClock.elapsedRealtime()
        SearchTimes.last["Loading plugins"] = seconds(ready - began)
        val gate = Semaphore(8)
        // Sources that have worked and answer fast go first; every source is still asked.
        val all = sourcesFor(host, q)
        all.sortedWith(
            compareByDescending<MainAPI> { minOf(SourceHealth.record(keyOf(it)).plays, 5) }
                .thenBy { SourceHealth.record(keyOf(it)).avgMs.takeIf { ms -> ms > 0 } ?: Long.MAX_VALUE }
        ).forEach { api ->
            launch {
                gate.withPermit {
                    val t0 = SystemClock.elapsedRealtime()
                    var failed = false
                    val found = try {
                        fromSource(api, q)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        failed = true
                        emptyList()
                    }
                    val ms = SystemClock.elapsedRealtime() - t0
                    val queued = t0 - ready
                    SearchTimes.last[keyOf(api)] = seconds(ms) +
                        (if (failed) ", failed" else ", ${found.size} links") +
                        (if (queued > 500) ", waited ${seconds(queued)} for a turn" else "")
                    SourceHealth.recordFetch(
                        keyOf(api),
                        when {
                            failed -> SourceHealth.Fetch.ERROR
                            found.isNotEmpty() -> SourceHealth.Fetch.OK
                            ms > 15_000 -> SourceHealth.Fetch.SLOW
                            else -> SourceHealth.Fetch.EMPTY
                        },
                        ms
                    )
                    if (found.isNotEmpty()) send(found)
                }
            }
        }
    }

    private fun seconds(ms: Long) = String.format(java.util.Locale.US, "%.1f s", ms / 1000.0)

    private suspend fun fromSource(api: MainAPI, q: CsQuery): List<Stream> {
        val hit = search(api, q) ?: return emptyList()
        val lr = withTimeoutOrNull(LOAD_MS) { runCatching { api.load(hit.url) }.getOrNull() } ?: return emptyList()

        // Which `data` strings (and what to call them) play the requested movie / episode.
        val targets: List<Pair<String, String>> = when (lr) {
            is MovieLoadResponse -> if (q.kind == "series") emptyList() else listOf("" to lr.dataUrl)
            is TvSeriesLoadResponse -> pick(lr.episodes, q)?.let { listOf("" to it.data) }.orEmpty()
            is AnimeLoadResponse -> lr.episodes.mapNotNull { (status, eps) ->
                pick(eps, q)?.let { (if (status.name == "None") "" else status.name) to it.data }
            }
            else -> emptyList()
        }
        // The sub / dub / season variants of an episode are independent requests: ask for them together.
        return coroutineScope { targets.map { (label, data) -> async { links(api, data, label) } }.awaitAll() }
            .flatten().distinctBy { it.url }
    }

    private suspend fun search(api: MainAPI, q: CsQuery): SearchResponse? {
        var answered = false
        var threw = false
        // Plugins implement only one of the search entry points; the others throw NotImplementedError.
        suspend fun <T : Any> ask(block: suspend () -> T?): T? = try {
            block()?.also { answered = true }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            threw = true
            null
        }
        val res = withTimeoutOrNull(SEARCH_MS) {
            ask { api.search(q.name) } ?: ask { api.search(q.name, 1)?.items } ?: ask { api.quickSearch(q.name) }
        }.orEmpty()
        // Every entry point failed: the site is down or the plugin is broken, which is not the same as "title not found".
        if (!answered && threw) throw IllegalStateException("${api.name} could not search")
        return res.map { it to score(it, q) }.filter { it.second >= 0.8 }.maxByOrNull { it.second }?.first
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?]"), " ").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun yearOf(r: SearchResponse): Int? = when (r) {
        is MovieSearchResponse -> r.year
        is TvSeriesSearchResponse -> r.year
        is AnimeSearchResponse -> r.year
        else -> null
    }

    private fun score(r: SearchResponse, q: CsQuery): Double {
        val a = norm(r.name)
        val b = norm(q.name)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var s = when {
            a == b -> 1.0
            a.startsWith(b) || b.startsWith(a) -> 0.85
            else -> {
                val ta = a.split(' ').toSet()
                val tb = b.split(' ').toSet()
                ta.intersect(tb).size.toDouble() / ta.union(tb).size
            }
        }
        val y = yearOf(r)
        if (y != null && q.year != null) {
            if (y == q.year) s += 0.05 else if (kotlin.math.abs(y - q.year) > 1 && q.kind == "movie") s -= 0.3
        }
        return s
    }

    private fun pick(eps: List<Episode>, q: CsQuery): Episode? {
        if (eps.isEmpty()) return null
        if (q.kind == "movie") return eps.first()
        eps.withIndex().firstOrNull { (i, e) -> (e.season ?: 1) == q.season && (e.episode ?: (i + 1)) == q.episode }?.let { return it.value }
        // Anime sources number episodes continuously instead of per season.
        eps.withIndex().firstOrNull { (i, e) -> (e.episode ?: (i + 1)) == q.episode && (q.season <= 1 || e.season == null) }?.let { return it.value }
        return null
    }

    internal suspend fun links(api: MainAPI, data: String, label: String): List<Stream> {
        val links = Collections.synchronizedList(mutableListOf<ExtractorLink>())
        val subs = Collections.synchronizedList(mutableListOf<SubtitleFile>())
        withTimeoutOrNull(LINKS_MS) {
            runCatching { api.loadLinks(data, false, { sf -> subs.add(sf) }, { el -> links.add(el) }) }
        }
        val tracks = synchronized(subs) { subs.toList() }
            .filter { it.url.startsWith("http", true) }
            .map { SubtitleTrack(it.url, it.lang, it.lang) }
            .distinctBy { it.url }
        return synchronized(links) { links.toList() }.mapNotNull { el ->
            if (el is DrmExtractorLink) return@mapNotNull null // ClearKey DRM streams need a different player pipeline
            val title = listOfNotNull(
                label.ifBlank { null },
                el.quality.takeIf { it in 144..4320 }?.let { "${it}p" },
                if (el.isM3u8) "HLS" else null
            ).joinToString(" • ")
            val name = el.name.ifBlank { api.name }
            when {
                el.url.startsWith("magnet:", true) ->
                    Stream(keyOf(api), name, title, el.url, subtitles = tracks, quality = el.quality.takeIf { it in 144..4320 } ?: 0, torrent = true)
                el.url.startsWith("http", true) ->
                    Stream(keyOf(api), name, title, el.url, headersFor(el), subtitles = tracks, quality = el.quality.takeIf { it in 144..4320 } ?: 0)
                else -> null
            }
        }
    }

    /** Headers the plugin asked for, plus the Referer / Origin / browser User-Agent that anti-leech CDNs expect. */
    private fun headersFor(el: ExtractorLink): Map<String, String> {
        val h = LinkedHashMap<String, String>()
        el.headers.forEach { (k, v) -> h[k] = v }
        fun has(k: String) = h.keys.any { it.equals(k, true) }
        val ref = el.referer
        if (ref.isNotBlank() && !has("Referer")) h["Referer"] = ref
        if (!has("Origin") && ref.isNotBlank()) runCatching {
            val u = java.net.URI(ref)
            if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) h["Origin"] = "${u.scheme}://${u.host}" + if (u.port > 0) ":${u.port}" else ""
        }
        if (!has("User-Agent")) h["User-Agent"] = CfClearance.userAgent ?: UA
        // A Cloudflare clearance solved earlier is only valid with the cookie and User-Agent it was solved with.
        runCatching { android.webkit.CookieManager.getInstance().getCookie(el.url) }.getOrNull()
            ?.takeIf { it.contains("cf_clearance") && !has("Cookie") }?.let { h["Cookie"] = it }
        return h
    }
}

/** How long each CloudStream source took the last time it was asked, shown under the stream list. */
object SearchTimes {
    val last = androidx.compose.runtime.mutableStateMapOf<String, String>()
}
