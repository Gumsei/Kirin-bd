package com.raman.coverflix.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import com.raman.coverflix.cs.CsHost
import com.raman.coverflix.ani.AniExt
import com.raman.coverflix.ani.AniHost
import com.raman.coverflix.ani.AniInstalled
import com.raman.coverflix.ani.AniRepo
import com.raman.coverflix.ani.AniResolver
import com.raman.coverflix.nuvio.NuvioHost
import com.raman.coverflix.nuvio.NuvioInstalled
import com.raman.coverflix.nuvio.NuvioRepo
import com.raman.coverflix.nuvio.NuvioResolver
import com.raman.coverflix.nuvio.NuvioScraper
import com.raman.coverflix.cs.CsInstalled
import com.raman.coverflix.cs.CsQuery
import com.raman.coverflix.cs.CsResolver
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.isActive
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import java.time.LocalDate
import java.util.Locale

private const val TAG = "TrackerSync"
/** How long one Stremio addon may take to list streams before it is given up on (and noted as slow). */
private const val ADDON_BUDGET_MS = 14_000L
/** A finished stream search is reused for this long. */
private const val STREAM_TTL_MS = 8 * 60_000L
/** Auto-resolve: how long to wait for a better stream once a playable one is on the table. */
private const val AUTO_GRACE_MS = 4_000L
/** Auto-resolve: stop waiting for stragglers after this long if anything playable exists. */
private const val AUTO_HARD_MS = 16_000L
/** Auto-resolve: never probe more than this many links. */
private const val AUTO_MAX_PROBES = 12
/** A shared stream search (CloudStream included) is stopped after this long, keeping whatever it found. */
private const val SEARCH_HARD_MS = 45_000L
/** The details page waits this long before searching, so flicking through titles doesn't fire a search for each. */
private const val DETAIL_PREFETCH_DELAY_MS = 300L
/** Next episode on the same source: give that source this long to answer before falling back to the normal picker. */
private const val SAME_SOURCE_WAIT_MS = 12_000L
/** An episode counts as watched at this fraction of its length… */
private const val EPISODE_DONE_FRACTION = 0.80f
/** …provided at least this fraction of it was actually played (so seeking to the end doesn't count). */
private const val MIN_PLAYED_FRACTION = 0.25f

private class RowSpec(
    val name: String,
    val style: RowStyle = RowStyle.POSTER,
    val limit: Int = 24,
    val more: MediaCollection? = null,
    val load: suspend () -> List<Title>
)

/** Single source of truth for the UI, so tabs keep their data while you move around. */
class AppData(private val prefs: Prefs) {
    /** Read each time, so switching to or from your own TMDB key applies straight away. */
    val tmdbKey: String get() = prefs.tmdbKey

    val profiles = mutableStateListOf<UserProfile>().also { it.addAll(prefs.readProfiles()) }
    var activeProfileId by mutableIntStateOf(prefs.activeProfile)
        private set
    val activeProfile: UserProfile get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()

    /** False on the very first launch: the tutorial and profile creation are shown once. */
    var onboarded by mutableStateOf(prefs.onboarded)
        private set
    fun completeOnboarding() { onboarded = true; prefs.onboarded = true }

    var adultUnlocked by mutableStateOf(prefs.adultUnlocked)
        private set
    init { AdultGate.allowed = adultUnlocked }

    var relockSeconds by mutableIntStateOf(prefs.relockSeconds)
        private set
    fun updateRelockSeconds(v: Int) { relockSeconds = v; prefs.relockSeconds = v }

    fun updateAdultUnlocked(v: Boolean) {
        if (v == adultUnlocked) return
        adultUnlocked = v; prefs.adultUnlocked = v; AdultGate.allowed = v
        clearCache() // cached rows were fetched under the old filter
    }

    /** Sets (or, with a null [pin], removes) the PIN of profile [id]. */
    fun setProfilePin(id: Int, pin: String?) {
        val i = profiles.indexOfFirst { it.id == id }
        if (i < 0) return
        val (h, s) = if (pin == null) "" to "" else ProfileLock.hash(pin)
        profiles[i] = profiles[i].copy(pinHash = h, pinSalt = s)
        prefs.writeProfiles(profiles.toList())
    }

    fun checkPin(id: Int, pin: String): Boolean =
        profiles.firstOrNull { it.id == id }?.let { ProfileLock.verify(pin, it.pinHash, it.pinSalt) } ?: false

    val watchlist = mutableStateListOf<Title>().also { it.addAll(prefs.readTitles("watchlist")) }
    /** "My list" status per watchlist title (Plan to watch, Watching, On hold, …). A title without one counts as Plan to watch. */
    val listStatus = mutableStateMapOf<String, ListStatus>().also { it.putAll(prefs.readListStatus()) }
    /** Title the "Add to my list" sheet is open for (any screen sets it; the app root shows the sheet). */
    var listTarget by mutableStateOf<Title?>(null)
    val recent = mutableStateListOf<Title>().also { it.addAll(prefs.readTitles("recent")) }
    val addons = mutableStateListOf<Addon>().also { it.addAll(prefs.readAddons()) }
    val csRepos = mutableStateListOf<CsRepo>().also { it.addAll(prefs.readCsRepos()) }
    val nuvioRepos = mutableStateListOf<NuvioRepo>().also { it.addAll(prefs.readNuvioRepos()) }
    val aniRepos = mutableStateListOf<AniRepo>().also { it.addAll(prefs.readAniRepos()) }
    val progress = mutableStateListOf<Progress>().also { it.addAll(prefs.readProgress()) }
    val history = mutableStateListOf<String>().also { it.addAll(prefs.readHistory()) }

    /** Feed refreshes run here (not in a screen's scope), so leaving a tab can never strand a spinner or abort a refresh. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CrashGuard.handler)
    private var homeJob: Job? = null
    private var animeJob: Job? = null

    fun refreshHome() {
        val prev = homeJob
        homeJob = appScope.launch { prev?.cancelAndJoin(); loadHome(force = true) }
    }

    fun refreshAnime() {
        val prev = animeJob
        animeJob = appScope.launch {
            prev?.cancelAndJoin()
            loadAnime(force = true)
            syncTrackers()
        }
    }

    var aniAccount by mutableStateOf(prefs.readAccount("anilist"))
        private set
    var malAccount by mutableStateOf(prefs.readAccount("mal"))
        private set
    val library = mutableStateListOf<TrackEntry>().also { it.addAll(prefs.readLibrary()) }
    var syncing by mutableStateOf(false)
        private set
    /** Anime the "Track" sheet is open for (any screen sets it; the app root shows the sheet). */
    var trackTarget by mutableStateOf<Title?>(null)
    val trackerConnected: Boolean get() = aniAccount != null || malAccount != null
    /** Last successful pull per service ("anilist" / "mal"), epoch ms; absent = never. */
    val lastSync = mutableStateMapOf<String, Long>().also { m ->
        listOf("anilist", "mal").forEach { s -> prefs.readSyncTime(s).takeIf { it > 0 }?.let { m[s] = it } }
    }
    /** Latest problem per service, shown on the Accounts page until the next clean sync. */
    val syncErrors = mutableStateMapOf<String, String>()
    /** Changes not yet written to a service (offline, rate limited, signed out). Survives restarts. */
    val pending = mutableStateListOf<SyncOp>().also { it.addAll(prefs.readPending()) }


    val rowOrder = mutableStateListOf<String>()
    val rowStyles = mutableStateMapOf<String, RowStyle>()
    val rows = mutableStateMapOf<String, List<Title>>()
    var rowsLoading by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    private var loadedFor: String? = null
    /** "See all" page behind a home row (null when the row has none). */
    val rowMore = HashMap<String, MediaCollection>()

    val animeOrder = mutableStateListOf<String>()
    val animeRows = mutableStateMapOf<String, List<Title>>()
    val animeCollections = HashMap<String, MediaCollection>()
    val animeStyles = HashMap<String, RowStyle>()
    private var animeLoaded = false
    var animeRefreshing by mutableStateOf(false)
        private set
    /** Hero carousel of the Anime tab: the top trending shows (they have a cover and a synopsis). */
    val animeHero: List<Title>
        get() = animeRows["Trending now"].orEmpty().filter { it.poster != null && it.overview.isNotBlank() }.take(6)

    /** Language chips + pages (Bollywood first, then South Indian, then the rest). Needs a TMDB key. */
    val languageCollections: List<MediaCollection>
        get() = if (tmdbKey.isBlank()) emptyList() else {
            val all = Feeds.languages.map { Feeds.language(tmdbKey, it) }
            listOf(all.first(), Feeds.southIndian(tmdbKey)) + all.drop(1)
        }

    val genreCollections: List<MediaCollection>
        get() = if (tmdbKey.isBlank()) emptyList() else Feeds.movieGenres.map { (n, id) -> Feeds.movieGenre(tmdbKey, n, id) }

    suspend fun loadAnime(force: Boolean = false) {
        if (animeLoaded && !force) return
        animeLoaded = true
        val specs = Feeds.animeRows()
        animeOrder.clear(); animeOrder.addAll(specs.map { it.name })
        specs.forEach { animeCollections[it.name] = it.collection; animeStyles[it.name] = it.style }
        // Cached rows show instantly; only rows older than 3 h (or everything on pull-to-refresh) hit the network.
        if (!force) specs.forEach { s ->
            if (animeRows[s.name] == null) prefs.readRow("anime:${s.name}")?.second?.takeIf { it.isNotEmpty() }?.let { animeRows[s.name] = it }
        }
        val now = System.currentTimeMillis()
        val todo = specs.filter { s ->
            force || animeRows[s.name] == null || now - (prefs.readRow("anime:${s.name}")?.first ?: 0L) > 3 * 60 * 60 * 1000L
        }
        animeRefreshing = force
        var done = false
        try {
            coroutineScope {
                todo.chunked(3).forEach { group ->
                    group.map { s ->
                        async {
                            val r = withTimeoutOrNull(15_000) { softLoad { s.collection.tabs[0].load(1) } }.orEmpty()
                                .let { l -> if (s.style == RowStyle.TOP10) l.take(10) else l.take(20) }
                            if (r.isNotEmpty()) { animeRows[s.name] = r; prefs.writeRow("anime:${s.name}", r) }
                        }
                    }.awaitAll()
                    delay(250)
                }
            }
            done = true
        } finally {
            animeRefreshing = false
            if (!done || animeRows.isEmpty()) animeLoaded = false
        }
    }

    val heroItems: List<Title>
        get() = rowOrder.firstOrNull { rowStyles[it] == RowStyle.HERO }
            ?.let { rows[it] }.orEmpty().filter { it.backdrop != null }.take(6)

    var animeSel by mutableIntStateOf(0)
    var query by mutableStateOf("")
    val animeCache = mutableStateMapOf<Int, List<Title>>()

    var discType by mutableStateOf("movie")
    var discGenre by mutableStateOf<String?>(null)
    val discItems = mutableStateListOf<Title>()
    var discLoading by mutableStateOf(false)
        private set
    var discEnd by mutableStateOf(false)
        private set
    private var discSkip = 0
    private var discKey = ""

    fun switchProfile(id: Int) {
        if (id == activeProfileId || profiles.none { it.id == id }) return
        prefs.activeProfile = id
        activeProfileId = id
        adultUnlocked = prefs.adultUnlocked; AdultGate.allowed = adultUnlocked
        clearCache()
        watchlist.clear(); watchlist.addAll(prefs.readTitles("watchlist"))
        listStatus.clear(); listStatus.putAll(prefs.readListStatus())
        recent.clear(); recent.addAll(prefs.readTitles("recent"))
        progress.clear(); progress.addAll(prefs.readProgress())
        history.clear(); history.addAll(prefs.readHistory())
        aniAccount = prefs.readAccount("anilist"); malAccount = prefs.readAccount("mal")
        library.clear(); library.addAll(prefs.readLibrary())
        pending.clear(); pending.addAll(prefs.readPending())
        loadSyncState()
    }

    fun addProfile(draft: UserProfile): UserProfile {
        val p = draft.copy(id = (profiles.maxOfOrNull { it.id } ?: -1) + 1, name = draft.name.trim().ifBlank { "Profile" }, bio = draft.bio.trim())
        profiles.add(p)
        prefs.writeProfiles(profiles.toList())
        return p
    }

    fun updateProfile(p: UserProfile) {
        val i = profiles.indexOfFirst { it.id == p.id }
        if (i < 0) return
        profiles[i] = p.copy(name = p.name.trim().ifBlank { "Profile" }, bio = p.bio.trim())
        prefs.writeProfiles(profiles.toList())
    }

    fun deleteProfile(id: Int) {
        if (profiles.size <= 1) return
        val wasActive = id == activeProfileId
        profiles.removeAll { it.id == id }
        prefs.writeProfiles(profiles.toList())
        prefs.wipeProfile(id)
        java.io.File(prefs.appCtx.filesDir, "manga/p$id").deleteRecursively()
        if (wasActive) switchProfile(profiles.first().id)
    }

    fun addonFor(base: String): Addon? =
        if (base == Addons.CINEMETA) Addons.cinemeta else addons.firstOrNull { it.base == base }

    fun isWatched(t: Title) = watchlist.any { it.key == t.key }

    fun toggleWatch(t: Title) {
        val i = watchlist.indexOfFirst { it.key == t.key }
        if (i >= 0) { watchlist.removeAt(i); listStatus.remove(t.key) } else watchlist.add(0, t)
        prefs.writeTitles("watchlist", watchlist.toList())
        prefs.writeListStatus(listStatus.toMap())
    }

    /** Where [t] sits on My list; null when it is not on it. */
    fun statusOf(t: Title): ListStatus? = if (isWatched(t)) listStatus[t.key] ?: ListStatus.PLANNING else null

    /** Puts [t] on My list with [s] (adding it if needed), or takes it off when [s] is null. */
    fun setListStatus(t: Title, s: ListStatus?) {
        if (s == null) { if (isWatched(t)) toggleWatch(t); return }
        if (!isWatched(t)) watchlist.add(0, t)
        listStatus[t.key] = s
        prefs.writeTitles("watchlist", watchlist.toList())
        prefs.writeListStatus(listStatus.toMap())
    }

    fun addRecent(t: Title) {
        recent.removeAll { it.key == t.key }
        recent.add(0, t)
        while (recent.size > 30) recent.removeAt(recent.lastIndex)
        prefs.writeTitles("recent", recent.toList())
    }

    fun addAddon(a: Addon) {
        addons.removeAll { it.base == a.base }
        addons.add(a)
        prefs.writeAddons(addons.toList())
    }

    fun removeAddon(a: Addon) {
        addons.remove(a)
        prefs.writeAddons(addons.toList())
    }

    fun addCsRepo(r: CsRepo) {
        csRepos.removeAll { it.url == r.url }
        csRepos.add(r)
        prefs.writeCsRepos(csRepos.toList())
    }

    fun removeCsRepo(r: CsRepo) {
        csRepos.remove(r)
        prefs.writeCsRepos(csRepos.toList())
        csHost.uninstallRepo(r.url)
        refreshCs()
    }

    val csHost: CsHost by lazy { CsHost.get(prefs.appCtx) }
    val csInstalled = mutableStateListOf<CsInstalled>().also { it.addAll(CsHost.listInstalled(prefs.appCtx)) }

    fun refreshCs() {
        csInstalled.clear()
        csInstalled.addAll(CsHost.listInstalled(prefs.appCtx))
    }

    /** Installs [p] from [repo]; returns how many sources it added. */
    suspend fun installCsPlugin(repo: CsRepo, p: CsPlugin): Int = csHost.install(p, repo.url).also { refreshCs() }

    fun uninstallCsPlugin(repo: CsRepo, p: CsPlugin) {
        csHost.uninstall(p, repo.url)
        refreshCs()
    }

    fun csInstalledCount(r: CsRepo): Int {
        val tag = Integer.toHexString(r.url.lowercase().hashCode())
        return csInstalled.count { it.repoTag == tag }
    }

    fun csInstalledVersion(repo: CsRepo, p: CsPlugin): Int? {
        val tag = Integer.toHexString(repo.url.lowercase().hashCode())
        val name = p.internalName.ifBlank { p.name }
        return csInstalled.firstOrNull { it.internalName == name && it.repoTag == tag }?.version
    }

    // ───── Nuvio plugin repositories (JavaScript scrapers) ─────
    val nuvioHost: NuvioHost by lazy { NuvioHost.get(prefs.appCtx) }
    val nuvioInstalled = mutableStateListOf<NuvioInstalled>().also { it.addAll(NuvioHost.listInstalled(prefs.appCtx)) }

    private fun refreshNuvio() {
        nuvioInstalled.clear()
        nuvioInstalled.addAll(NuvioHost.listInstalled(prefs.appCtx))
    }

    fun addNuvioRepo(r: NuvioRepo) {
        nuvioRepos.removeAll { it.url == r.url }
        nuvioRepos.add(r)
        prefs.writeNuvioRepos(nuvioRepos.toList())
    }

    fun removeNuvioRepo(r: NuvioRepo) {
        nuvioRepos.remove(r)
        prefs.writeNuvioRepos(nuvioRepos.toList())
        nuvioHost.uninstallRepo(r.url)
        refreshNuvio()
    }

    suspend fun installNuvioScraper(repo: NuvioRepo, s: NuvioScraper) {
        nuvioHost.install(s, repo.url)
        refreshNuvio()
    }

    fun uninstallNuvioScraper(repo: NuvioRepo, s: NuvioScraper) {
        nuvioHost.uninstall(s, repo.url)
        refreshNuvio()
    }

    fun nuvioInstalledCount(r: NuvioRepo): Int = nuvioInstalled.count { it.repoTag == nuvioHost.tag(r.url) }

    fun nuvioInstalledVersion(repo: NuvioRepo, s: NuvioScraper): String? =
        nuvioInstalled.firstOrNull { it.id == NuvioHost.safe(s.id) && it.repoTag == nuvioHost.tag(repo.url) }?.version

    // ───── Aniyomi extension repositories (.apk) ─────
    val aniHost: AniHost by lazy { AniHost.get(prefs.appCtx) }
    val aniInstalled = mutableStateListOf<AniInstalled>().also { it.addAll(AniHost.listInstalled(prefs.appCtx)) }

    private fun refreshAni() {
        aniInstalled.clear()
        aniInstalled.addAll(AniHost.listInstalled(prefs.appCtx))
    }

    fun addAniRepo(r: AniRepo) {
        aniRepos.removeAll { it.url == r.url }
        aniRepos.add(r)
        prefs.writeAniRepos(aniRepos.toList())
    }

    fun removeAniRepo(r: AniRepo) {
        aniRepos.remove(r)
        prefs.writeAniRepos(aniRepos.toList())
        aniHost.uninstallRepo(r.url)
        refreshAni()
    }

    /** Installs [e] from [repo]; returns how many sources it added. */
    suspend fun installAniExt(repo: AniRepo, e: AniExt): Int = aniHost.install(e, repo.base, repo.url).also { refreshAni() }

    fun uninstallAniExt(repo: AniRepo, e: AniExt) {
        aniHost.uninstall(e, repo.url)
        refreshAni()
    }

    fun aniInstalledCount(r: AniRepo): Int = aniInstalled.count { it.repoTag == aniHost.tag(r.url) }

    fun aniInstalledCode(repo: AniRepo, e: AniExt): Int? =
        aniInstalled.firstOrNull { it.pkg == e.pkg && it.repoTag == aniHost.tag(repo.url) }?.code

    /** True when something installed can return streams: a Stremio addon, a CloudStream plugin, a Nuvio scraper or an Aniyomi extension. */
    val canStream: Boolean get() = hasStreamAddons || csInstalled.isNotEmpty() || nuvioInstalled.isNotEmpty() || aniInstalled.isNotEmpty()

    /** True when at least one installed addon can return streams. */
    val hasStreamAddons: Boolean get() = addons.any { it.hasStreams }

    fun rememberSearch(q: String) {
        val t = q.trim()
        if (t.length < 2) return
        history.removeAll { it.equals(t, true) }
        history.add(0, t)
        while (history.size > 12) history.removeAt(history.lastIndex)
        prefs.writeHistory(history.toList())
    }

    fun clearHistory() {
        history.clear()
        prefs.writeHistory(emptyList())
    }

    fun clearCache() {
        prefs.clearRows()
        animeCache.clear()
        loadedFor = null
        animeLoaded = false
    }

    fun progressFor(t: Title): Progress? = progress.firstOrNull { it.title.key == t.key }

    fun savedPosition(ctx: PlayCtx): Long =
        progress.firstOrNull { it.id == "${ctx.title.key}|${ctx.videoId}" }?.takeIf { it.fraction < 0.95f }?.pos ?: 0L

    fun saveProgress(ctx: PlayCtx, url: String, pos: Long, dur: Long) {
        if (dur <= 0 || pos < 15_000) return
        if (ctx.title.id.startsWith("live:")) return // Live TV channels are not "continue watching"
        // Keep only one entry per title (the latest episode), drop it once it is basically finished.
        progress.removeAll { it.title.key == ctx.title.key }
        if (pos.toFloat() / dur < 0.93f) {
            progress.add(0, Progress(ctx.title, ctx.videoId, ctx.label, url, pos, dur, System.currentTimeMillis(), ctx.episode))
        }
        while (progress.size > 20) progress.removeAt(progress.lastIndex)
        prefs.writeProgress(progress.toList())
    }

    fun removeProgress(p: Progress) {
        progress.remove(p)
        prefs.writeProgress(progress.toList())
    }

    var autoResolve by mutableStateOf(prefs.autoResolve)
        private set
    var autoFailover by mutableStateOf(prefs.autoFailover)
        private set
    var preferredQuality by mutableStateOf(prefs.preferredQuality)
        private set
    var autoTorrents by mutableStateOf(prefs.autoTorrents)
        private set

    fun updateAutoResolve(v: Boolean) { autoResolve = v; prefs.autoResolve = v }
    fun updateAutoFailover(v: Boolean) { autoFailover = v; prefs.autoFailover = v }
    fun updatePreferredQuality(v: Int) { preferredQuality = v; prefs.preferredQuality = v; clearStreamCache() }
    fun updateAutoTorrents(v: Boolean) { autoTorrents = v; prefs.autoTorrents = v; clearStreamCache() }

    val rankOpts: RankOpts get() = RankOpts(preferredQuality, autoTorrents)

    init { SourceHealth.init(prefs.appCtx); OpenSubtitles.init(prefs.appCtx) }

    private class StreamCacheEntry(val list: List<Stream>, val at: Long, val complete: Boolean)

    /** Last results per title/episode. A finished search is reused for a few minutes, so reopening the list or switching
     *  source mid-playback is instant; an unfinished one (Auto-resolve stopped early) seeds the next search. */
    private val streamCache = ConcurrentHashMap<String, StreamCacheEntry>()

    private fun streamKey(type: String, id: String, episode: Int) = "$type|$id|$episode|${addons.size}|${csInstalled.size}|${nuvioInstalled.size}|${aniInstalled.size}"

    fun clearStreamCache() {
        streamCache.clear()
        liveSearches.values.forEach { it.job?.cancel() }
    }

    private fun freshCache(key: String) = streamCache[key]?.takeIf { System.currentTimeMillis() - it.at < STREAM_TTL_MS }

    /** One addon's streams, timed and reported to [SourceHealth]. An answer, even an empty one, means the addon is alive. */
    private suspend fun fetchAddon(a: Addon, type: String, id: String): List<Stream> {
        val t0 = SystemClock.elapsedRealtime()
        fun took() = SystemClock.elapsedRealtime() - t0
        return try {
            val r = withTimeoutOrNull(ADDON_BUDGET_MS) { Addons.streams(a, type, id) }
            when {
                r == null -> { SourceHealth.recordFetch(a.name, SourceHealth.Fetch.SLOW, took()); emptyList() }
                r.isEmpty() -> { SourceHealth.recordFetch(a.name, SourceHealth.Fetch.EMPTY, took()); r }
                else -> { SourceHealth.recordFetch(a.name, SourceHealth.Fetch.OK, took()); r }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A 4xx is the addon saying "I don't know this id": it answered. Network errors and 5xx are real failures.
            val answered = e is HttpException && e.code in 400..499
            SourceHealth.recordFetch(a.name, if (answered) SourceHealth.Fetch.EMPTY else SourceHealth.Fetch.ERROR, took())
            emptyList()
        }
    }

    /**
     * Runs one well-known title through every installed source (Stremio / Nuvio addons, CloudStream plugins, Nuvio
     * scrapers, Aniyomi extensions) so Source health shows what works right now. Each source reports its own outcome
     * to [SourceHealth]; nothing is played or cached.
     */
    suspend fun testSources() {
        val movieId = "tt1375666"
        val movie = CsQuery("Inception", 2010, "movie", 1, 1)
        val anime = CsQuery("Naruto", 2002, "anime", 1, 1)
        withTimeoutOrNull(SEARCH_HARD_MS) {
            coroutineScope {
                addons.filter { it.supportsStream("movie", movieId) }.forEach { a -> launch { fetchAddon(a, "movie", movieId) } }
                if (csInstalled.isNotEmpty()) {
                    launch { try { CsResolver.streams(csHost, movie).collect { } } catch (e: CancellationException) { throw e } catch (_: Throwable) { } }
                    launch { try { CsResolver.streams(csHost, anime).collect { } } catch (e: CancellationException) { throw e } catch (_: Throwable) { } }
                }
                if (nuvioInstalled.isNotEmpty()) launch {
                    try { NuvioResolver.streams(prefs.appCtx, nuvioHost, tmdbKey, movieId, movie).collect { } } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
                }
                if (aniInstalled.isNotEmpty()) launch {
                    try { AniResolver.streams(aniHost, anime).collect { } } catch (e: CancellationException) { throw e } catch (_: Throwable) { }
                }
            }
        }
    }

    /** A search in progress: its ranked results so far, and whether it has finished. */
    private class SearchSnap(val list: List<Stream>, val done: Boolean)
    private class LiveSearch(val state: MutableStateFlow<SearchSnap>) { var job: Job? = null }

    /**
     * Searches currently running, one per title/episode. A search is shared: the details page can start it in the
     * background, and the picker or Auto-resolve opened a moment later attaches to the same one instead of asking every
     * source again. It runs in its own scope, so closing the picker early doesn't throw away what it was still finding.
     */
    private val liveSearches = ConcurrentHashMap<String, LiveSearch>()
    private val searchScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CrashGuard.handler)

    private fun searchFor(type: String, id: String, title: Title?, episode: Int): LiveSearch {
        val key = streamKey(type, id, episode)
        synchronized(liveSearches) {
            liveSearches[key]?.let { return it }
            val seed = freshCache(key)?.list.orEmpty()
            val s = LiveSearch(MutableStateFlow(SearchSnap(seed, false)))
            liveSearches[key] = s
            s.job = searchScope.launch(start = CoroutineStart.LAZY) { runSearch(key, s, type, id, title, episode, seed) }
            s.job?.start()
            return s
        }
    }

    private suspend fun runSearch(key: String, s: LiveSearch, type: String, id: String, title: Title?, episode: Int, seed: List<Stream>) {
        val opts = rankOpts
        val all = ArrayList<Stream>(seed)
        val seen = HashSet<String>().also { set -> all.forEach { set.add(StreamRank.hashOf(it.url) ?: it.url) } }
        val lock = Any()
        var complete = false

        fun push(more: List<Stream>) {
            if (more.isEmpty()) return
            val snap = synchronized(lock) {
                var added = false
                for (x in more) if (seen.add(StreamRank.hashOf(x.url) ?: x.url)) { all.add(x); added = true }
                if (added) all.toList() else null
            } ?: return
            val ranked = StreamRank.rank(snap, opts)
            streamCache[key] = StreamCacheEntry(ranked, System.currentTimeMillis(), false)
            s.state.value = SearchSnap(ranked, false)
        }

        try {
            val candidates = addons.filter { it.supportsStream(type, id) }
            // Every installed source is asked, including ones that failed before; ranking still puts weak ones last.
            withTimeoutOrNull(SEARCH_HARD_MS) {
                coroutineScope {
                    candidates.forEach { a -> launch { push(fetchAddon(a, type, id)) } }
                    if (title != null && csInstalled.isNotEmpty()) launch {
                        val se = CsResolver.seasonEpisodeOf(id)
                        val q = CsQuery(
                            title.name, title.year.take(4).toIntOrNull(), type,
                            se?.first ?: 1, se?.second ?: episode.takeIf { it > 0 } ?: 1
                        )
                        try {
                            CsResolver.streams(csHost, q).collect { push(it) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                        }
                    }
                    if (title != null && (nuvioInstalled.isNotEmpty() || aniInstalled.isNotEmpty())) {
                        val se = CsResolver.seasonEpisodeOf(id)
                        val q = CsQuery(
                            title.name, title.year.take(4).toIntOrNull(), type,
                            se?.first ?: 1, se?.second ?: episode.takeIf { it > 0 } ?: 1
                        )
                        if (nuvioInstalled.isNotEmpty()) launch {
                            try {
                                NuvioResolver.streams(prefs.appCtx, nuvioHost, tmdbKey, id, q).collect { push(it) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                            }
                        }
                        if (aniInstalled.isNotEmpty()) launch {
                            try {
                                AniResolver.streams(aniHost, q).collect { push(it) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                            }
                        }
                    }
                }
                complete = true
            }
        } finally {
            // Runs on cancel too: a search stopped early still seeds the next one.
            val finalList = synchronized(lock) { all.toList() }
            val ranked = if (finalList.isEmpty()) finalList else StreamRank.rank(finalList, opts)
            if (ranked.isNotEmpty()) streamCache[key] = StreamCacheEntry(ranked, System.currentTimeMillis(), complete)
            else streamCache.remove(key)
            liveSearches.remove(key, s)
            s.state.value = SearchSnap(ranked, true)
        }
    }

    /**
     * Streams for a title from every Stremio addon that handles [id] AND every installed CloudStream source, as a growing
     * list: each source's results are added the moment it answers, ranked best-first (see [StreamRank]). Sources that
     * have been failing are skipped for a while, duplicates (same link, same torrent hash) are merged, and a finished
     * search is cached for a few minutes. If a background search for the same episode is already running (see
     * [prefetchForDetail] / [warmStreams]), this joins it and starts from what it already has.
     */
    fun streamsFlow(type: String, id: String, title: Title?, episode: Int): Flow<List<Stream>> = flow {
        val cached = freshCache(streamKey(type, id, episode))
        if (cached != null && cached.complete) {
            emit(StreamRank.rank(cached.list, rankOpts))
            return@flow
        }
        val search = searchFor(type, id, title, episode)
        emitAll(search.state.transformWhile { snap ->
            if (snap.list.isNotEmpty()) emit(snap.list)
            !snap.done
        })
    }.flowOn(Dispatchers.Default)

    /** Starts (or joins) a search in the background so the results are ready when the viewer asks for them. */
    fun warmStreams(type: String, id: String, title: Title?, episode: Int) {
        if (!canStream || id.isBlank()) return
        if (freshCache(streamKey(type, id, episode))?.complete == true) return
        searchFor(type, id, title, episode)
    }

    private var detailWarm: Job? = null
    private var detailWarmKey: String? = null

    /**
     * Called when a details page opens, with what its Play / Resume button would play. After a short pause (so scrolling
     * past titles doesn't search each one) the sources are searched in the background; opening the picker then picks up
     * the running or finished search. Opening another details page drops this one's search unless something is already
     * using it (the picker, Auto-resolve).
     */
    fun prefetchForDetail(type: String, id: String, title: Title?, episode: Int) {
        if (!canStream || id.isBlank()) return
        val key = streamKey(type, id, episode)
        if (key == detailWarmKey && (detailWarm?.isActive == true || liveSearches.containsKey(key) || freshCache(key) != null)) return
        releaseDetailPrefetch()
        detailWarmKey = key
        detailWarm = appScope.launch {
            delay(DETAIL_PREFETCH_DELAY_MS)
            warmStreams(type, id, title, episode)
            if (autoResolve) preResolve(type, id, title, episode)
        }
    }

    /** A link that already answered a test request while the details page was open. */
    class ReadyPick(val stream: Stream, val at: Long) {
        @Volatile var subtitles: List<SubtitleTrack> = emptyList()
    }

    private val readyPicks = ConcurrentHashMap<String, ReadyPick>()

    fun readyPick(type: String, id: String, episode: Int): ReadyPick? =
        readyPicks[streamKey(type, id, episode)]?.takeIf {
            System.currentTimeMillis() - it.at < STREAM_TTL_MS && !SourceHealth.isBad(it.stream.url)
        }

    /**
     * Tests links while the search is still running and keeps the first one that works, so Play can start at once.
     * For the first 6 seconds links known to be under 720p are passed over.
     */
    private suspend fun preResolve(type: String, id: String, title: Title?, episode: Int) {
        if (!canStream || id.isBlank() || readyPick(type, id, episode) != null) return
        val key = streamKey(type, id, episode)
        readyPicks.remove(key)
        val opts = rankOpts
        val tried = HashSet<String>()
        val start = SystemClock.elapsedRealtime()
        var latest: List<Stream> = emptyList()
        coroutineScope {
            val subs = async { runCatching { subtitlesFor(type, id) }.getOrDefault(emptyList()) }
            fun test(low: Boolean) {
                for (s in latest) {
                    if (readyPicks.containsKey(key) || tried.size >= AUTO_MAX_PROBES) return
                    if (s.external || s.torrent || s.url in tried || SourceHealth.isBad(s.url) || StreamRank.isCam(s)) continue
                    // Unless the viewer capped quality below 720p themselves.
                    if (!low && s.quality in 1..719 && (opts.maxQuality == 0 || opts.maxQuality >= 720)) continue
                    tried += s.url
                    launch {
                        if (StreamProbe.ok(s)) readyPicks.putIfAbsent(key, ReadyPick(s, System.currentTimeMillis()))
                    }
                }
            }
            streamsFlow(type, id, title, episode).collect {
                latest = it
                test(SystemClock.elapsedRealtime() - start > 6_000)
            }
            test(true)
            val found = subs.await()
            // Probes may still be running; give the winner its subtitles once it is in.
            var waited = 0
            while (!readyPicks.containsKey(key) && waited < 7_000) {
                delay(200)
                waited += 200
            }
            readyPicks[key]?.subtitles = found
        }
    }

    /** Stops the details-page search if nothing is waiting on it. Safe to call any time. */
    fun releaseDetailPrefetch() {
        detailWarm?.cancel()
        detailWarm = null
        val k = detailWarmKey ?: return
        detailWarmKey = null
        liveSearches[k]?.let { if (it.state.subscriptionCount.value == 0) it.job?.cancel() }
    }

    /**
     * The next episode on the source the viewer is already watching ([source] is [Stream.addon]). Takes that source's
     * best links for the episode (usually already found by [warmStreams] during the previous one), checks them with a
     * real request and returns the first that answers. Null when the source has nothing playable for it, or doesn't
     * answer within [SAME_SOURCE_WAIT_MS]: the caller then falls back to the normal picker / Auto-resolve.
     */
    suspend fun resolveFromSource(
        type: String, id: String, title: Title?, episode: Int, source: String,
        lang: StreamLang = StreamLang.ANY, anime: Boolean = false, allowTorrent: Boolean = false
    ): Stream? {
        if (source.isBlank()) return null
        val o = rankOpts
        val tried = HashSet<String>()
        return withTimeoutOrNull(SAME_SOURCE_WAIT_MS) {
            streamsFlow(type, id, title, episode).mapNotNull { list ->
                val cands = list.filter {
                    it.addon == source && !it.external && it.url !in tried && !SourceHealth.isBad(it.url) &&
                        (!it.torrent || (allowTorrent && o.allowTorrent)) && !StreamRank.isCam(it) &&
                        lang.matches(it, title?.name, anime || type == "anime")
                }.take(2)
                var win: Stream? = null
                for (s in cands) {
                    tried += s.url
                    // A torrent can't be probed like a link; it is the same swarm-type the viewer already chose.
                    if (s.torrent || StreamProbe.ok(s)) { win = s; break }
                }
                win
            }.firstOrNull()
        }
    }

    /** What Auto-resolve is doing right now, for the "Finding the best stream" screen. */
    data class AutoState(val phase: String = "Searching your sources…", val sources: Int = 0, val found: Int = 0)

    /**
     * Finds the stream to play without asking: searches every source at once, and as soon as a clearly good direct link
     * shows up (or after a short grace period for a better one to arrive) checks the top candidates with a real request
     * ([StreamProbe]) and returns the best one that answers. Returns null when nothing playable was found or
     * [cancelled] turned true (the viewer chose to pick by hand); [onList] still receives every result either way.
     */
    suspend fun resolveBest(
        type: String, id: String, title: Title?, episode: Int,
        onList: (List<Stream>) -> Unit, onState: (AutoState) -> Unit, cancelled: () -> Boolean,
        lang: StreamLang = StreamLang.ANY
    ): Stream? = coroutineScope {
        val opts = rankOpts
        val sourceCount = addons.count { it.supportsStream(type, id) } + csInstalled.size + nuvioInstalled.size + aniInstalled.size
        var latest: List<Stream> = emptyList()
        var done = false
        val collector = launch {
            streamsFlow(type, id, title, episode).collect { all ->
                latest = all.filter { lang.matches(it, title?.name, title?.kind == Kind.ANIME || type == "anime") }
                onList(latest)
            }
            done = true
        }
        val t0 = SystemClock.elapsedRealtime()
        var firstAt = -1L
        val tried = HashSet<String>()
        try {
            while (isActive && !cancelled() && tried.size < AUTO_MAX_PROBES) {
                val now = SystemClock.elapsedRealtime() - t0
                val list = latest
                val cands = list.filter {
                    !it.external && it.url !in tried && !SourceHealth.isBad(it.url) &&
                        (opts.allowTorrent || !it.torrent) && !StreamRank.isCam(it)
                }
                val direct = cands.filter { !it.torrent }
                val top = direct.firstOrNull()
                if (cands.isNotEmpty() && firstAt < 0) firstAt = now
                onState(
                    AutoState(
                        if (cands.isEmpty()) "Searching your sources…" else "Comparing ${cands.size} stream${if (cands.size == 1) "" else "s"}…",
                        sourceCount, list.size
                    )
                )
                val ready = cands.isNotEmpty() && (
                    (top != null && StreamRank.isGood(top, opts)) ||      // clearly the right pick: don't wait
                        (firstAt >= 0 && now - firstAt >= AUTO_GRACE_MS) || // gave a better one time to arrive
                        (top == null && tried.isNotEmpty()) ||              // every direct link failed: torrents next
                        done || now >= AUTO_HARD_MS
                    )
                if (ready) {
                    val batch = (direct.ifEmpty { cands }).take(3)
                    onState(AutoState("Checking the best link…", sourceCount, list.size))
                    val probes = batch.map { s -> async { StreamProbe.ok(s) } }
                    var win: Stream? = null
                    for ((i, s) in batch.withIndex()) {
                        tried += s.url
                        if (probes[i].await()) { win = s; break }
                    }
                    probes.forEach { it.cancel() }
                    if (win != null) return@coroutineScope win
                } else if (done && cands.isEmpty()) {
                    break
                } else {
                    delay(120)
                }
            }
            if (cancelled()) null
            else {
                // Nothing passed a probe. Some CDNs reject range probes yet play fine, so still offer the best-ranked
                // direct link; the player's own failover covers a link that really is dead.
                latest.filter { !it.external && !it.torrent && !StreamRank.isCam(it) && !SourceHealth.isBad(it.url) }.firstOrNull()
            }
        } finally {
            collector.cancel()
        }
    }

    /** The next-best streams for failover during playback, taken from the last search of this title. */
    fun alternatesFor(
        type: String, id: String, episode: Int, picked: Stream,
        lang: StreamLang = StreamLang.ANY, titleName: String? = null, anime: Boolean = false
    ): List<Stream> {
        val o = rankOpts
        // A search that is still running has not been cached yet: take what it has so far.
        val key = streamKey(type, id, episode)
        val list = streamCache[key]?.list ?: liveSearches[key]?.state?.value?.list ?: return emptyList()
        return list.filter {
            it.url != picked.url && !it.external && !SourceHealth.isBad(it.url) &&
                (o.allowTorrent || !it.torrent) && !StreamRank.isCam(it) && lang.matches(it, titleName, anime || type == "anime")
        }.take(10)
    }

    /** Subtitles from every addon that publishes the Stremio "subtitles" resource. */
    suspend fun subtitlesFor(type: String, id: String): List<SubtitleTrack> = coroutineScope {
        addons.filter { it.supportsSubtitles(type, id) }
            .map { a -> async { softLoad { Addons.subtitles(a, type, id) } } }
            .awaitAll().flatten().distinctBy { it.url }
    }

    /** Streams for [id] from every installed addon that handles it. */
    suspend fun streamsFor(type: String, id: String): List<Stream> = coroutineScope {
        addons.filter { it.supportsStream(type, id) }
            .map { a -> async { softLoad { Addons.streams(a, type, id) } } }
            .awaitAll().flatten()
    }

    /**
     * Load episode identifiers published by installed Stremio-compatible anime metadata addons.
     * Each addon remains an independent source; no provider scraping or site-specific bypass is used.
     */
    suspend fun animeEpisodesFor(malId: String): List<Episode> = coroutineScope {
        if (malId.isBlank()) return@coroutineScope emptyList()
        addons.filter { it.supportsMeta("anime", malId) }
            .map { addon ->
                async {
                    softLoad {
                        Addons.metaDetail(addon, "anime", malId).second
                    }
                }
            }
            .awaitAll().flatten()
            .distinctBy { it.videoId }
            .sortedWith(compareBy({ it.season }, { it.number }))
    }

    /**
     * Episodes of one AniList entry as published by installed Stremio-compatible metadata addons, keyed the ways an
     * anime addon may know the entry (MyAnimeList id first, then AniList id). The ids the addon puts on its episodes
     * (a Kitsu id, say) are kept: they are what that addon's own stream resource understands.
     */
    suspend fun animeAddonEpisodes(malId: Int?, anilistId: Int): List<EpisodeInfo> = coroutineScope {
        val ids = listOfNotNull(malId?.let { "mal:$it" }, "anilist:$anilistId")
        addons.flatMap { addon -> ids.filter { addon.supportsMeta("anime", it) }.map { addon to it } }
            .map { (addon, id) ->
                async {
                    softLoad {
                        Addons.metaDetail(addon, "anime", id).second
                            .filter { it.season >= 1 && it.number > 0 }
                            .map { EpisodeInfo(it.number, it.title, videoId = it.videoId) }
                    }
                }
            }
            .awaitAll().flatten()
    }

    private fun ymd(offsetDays: Long) = LocalDate.now().plusDays(offsetDays).toString()

    private fun buildSpecs(): List<RowSpec> = buildList {
        val k = tmdbKey
        val region = Locale.getDefault().country.ifBlank { "US" }
        val year = LocalDate.now().year
        if (k.isNotBlank()) {
            fun more(id: String, title: String, sub: String, path: String, query: String = "", kind: Kind? = null) =
                Feeds.tmdb(k, id, title, sub, path, query, kind)
            fun colRow(name: String, style: RowStyle, c: MediaCollection) = RowSpec(name, style, more = c) { c.tabs[0].load(1) }
            fun lc(code: String) = Feeds.language(k, Feeds.languages.first { it.code == code })
            add(RowSpec("Trending today", RowStyle.HERO) { Tmdb.list(k, "/trending/all/day") })
            add(RowSpec("Top 10 this week", RowStyle.TOP10, 10) { Tmdb.list(k, "/trending/all/week") })
            add(colRow("In theaters", RowStyle.LANDSCAPE, more("c:theaters", "In theaters", "Now playing near you", "/movie/now_playing", "&region=$region", Kind.MOVIE)))
            add(colRow("Bollywood hits", RowStyle.LANDSCAPE, lc("hi")))
            add(colRow("New on digital", RowStyle.POSTER, more(
                "c:digital", "New on digital", "Fresh streaming releases",
                "/discover/movie?sort_by=popularity.desc&with_release_type=4&region=$region",
                "&release_date.gte=${ymd(-60)}&release_date.lte=${ymd(0)}", Kind.MOVIE
            )))
            add(colRow("South Indian movies", RowStyle.LANDSCAPE, Feeds.southIndian(k)))
            add(colRow("Coming soon", RowStyle.LANDSCAPE, more(
                "c:soon", "Coming soon", "Releasing in the next few months", "/discover/movie?sort_by=popularity.desc",
                "&primary_release_date.gte=${ymd(1)}&primary_release_date.lte=${ymd(150)}", Kind.MOVIE
            )))
            add(colRow("New episodes today", RowStyle.LANDSCAPE, more("c:airing", "New episodes today", "Airing today", "/tv/airing_today", "", Kind.SERIES)))
            add(colRow("Korean dramas", RowStyle.LANDSCAPE, lc("ko")))
            add(colRow("Popular series", RowStyle.POSTER, more("c:popseries", "Popular series", "Trending shows", "/tv/popular", "", Kind.SERIES)))
            add(colRow("Telugu cinema", RowStyle.POSTER, lc("te")))
            add(colRow("Tamil cinema", RowStyle.POSTER, lc("ta")))
            add(colRow("Action movies", RowStyle.LANDSCAPE, Feeds.movieGenre(k, "Action", 28)))
            add(colRow("Malayalam cinema", RowStyle.POSTER, lc("ml")))
            add(colRow("Kannada cinema", RowStyle.POSTER, lc("kn")))
            add(colRow("Comedy movies", RowStyle.POSTER, Feeds.movieGenre(k, "Comedy", 35)))
            add(colRow("Thrillers", RowStyle.LANDSCAPE, Feeds.movieGenre(k, "Thriller", 53)))
            add(colRow("Popular movies", RowStyle.POSTER, more("c:popmovies", "Popular movies", "Most watched right now", "/movie/popular", "", Kind.MOVIE)))
            add(colRow("Sci-Fi movies", RowStyle.POSTER, Feeds.movieGenre(k, "Sci-Fi", 878)))
            add(colRow("Horror movies", RowStyle.POSTER, Feeds.movieGenre(k, "Horror", 27)))
            add(colRow("Top rated movies", RowStyle.POSTER, more("c:toprated", "Top rated movies", "All-time favourites", "/movie/top_rated", "", Kind.MOVIE)))
        } else {
            // No key needed: Cinemeta (the catalog behind Stremio / Nuvio).
            val c = Addons.CINEMETA
            add(RowSpec("Featured", RowStyle.HERO) { Addons.catalogRaw(c, "movie", "top") })
            add(RowSpec("New movies $year") { Addons.catalogRaw(c, "movie", "year", mapOf("genre" to "$year")) })
            add(RowSpec("New series $year") { Addons.catalogRaw(c, "series", "year", mapOf("genre" to "$year")) })
            add(RowSpec("Popular movies", RowStyle.TOP10, 10) { Addons.catalogRaw(c, "movie", "top") })
            add(RowSpec("Popular series") { Addons.catalogRaw(c, "series", "top") })
            add(RowSpec("Movies ${year - 1}") { Addons.catalogRaw(c, "movie", "year", mapOf("genre" to "${year - 1}")) })
            add(RowSpec("Series ${year - 1}") { Addons.catalogRaw(c, "series", "year", mapOf("genre" to "${year - 1}")) })
        }
        for (a in addons) for (c in a.catalogs.take(4)) {
            add(RowSpec("${a.name} · ${c.name} (${c.type})") { Addons.catalog(a, c) })
        }
    }

    /** Shows cached rows instantly, then refreshes whatever is older than 3 hours (or everything when [force]). */
    suspend fun loadHome(force: Boolean = false) {
        val sig = tmdbKey + "|" + addons.joinToString(",") { it.base } + "|" + LocalDate.now()
        if (!force && loadedFor == sig) return
        loadedFor = sig
        val specs = buildSpecs()
        val names = specs.map { it.name }
        rows.keys.toList().filter { it !in names }.forEach { rows.remove(it) }
        rowOrder.clear(); rowOrder.addAll(names)
        specs.forEach { rowStyles[it.name] = it.style; it.more?.let { c -> rowMore[it.name] = c } }
        if (!force) specs.forEach { s ->
            if (rows[s.name] == null) prefs.readRow(s.name)?.second?.takeIf { it.isNotEmpty() }?.let { rows[s.name] = it }
        }
        loadFailed = false
        rowsLoading = true
        refreshing = force
        var done = false
        try {
            coroutineScope {
                specs.map { spec ->
                    async {
                        val cachedAt = prefs.readRow(spec.name)?.first ?: 0L
                        val fresh = System.currentTimeMillis() - cachedAt < 3 * 60 * 60 * 1000L
                        if (!force && fresh && rows[spec.name] != null) return@async
                        val r = withTimeoutOrNull(15_000) { softLoad(spec.load) }.orEmpty()
                            .let { list -> if (spec.style == RowStyle.TOP10) list.take(10) else list.take(spec.limit) }
                        if (r.isNotEmpty()) {
                            rows[spec.name] = r
                            prefs.writeRow(spec.name, r)
                        }
                    }
                }.awaitAll()
            }
            done = true
            loadFailed = rows.isEmpty()
        } finally {
            // A load cancelled half-way must not look finished: clear the flags and let the next visit retry.
            if (!done || loadFailed) loadedFor = null
            rowsLoading = false
            refreshing = false
        }
    }

    //
    // Local-first: every change is applied to the local library immediately and queued (`pending`, persisted) for each
    // connected service. The queue is flushed right away when online and again on launch, resume and when connectivity
    // the local library: entries with changes still queued always win locally, otherwise the most recently updated copy
    // wins, and a service that holds an older copy than the winner gets it pushed.

    private val services = listOf("anilist", "mal")
    private val syncLock = Mutex()
    private val malLock = Mutex()
    private val lastCall = HashMap<String, Long>()
    private val rateUntil = HashMap<String, Long>()
    private val reported = HashSet<String>()

    private fun accountOf(service: String) = if (service == "anilist") aniAccount else malAccount

    fun isConfigured(service: String) = TrackerConfig.isConfigured(service)

    private fun label(service: String) = TrackerConfig.label(service)

    private fun loadSyncState() {
        lastSync.clear()
        services.forEach { s -> prefs.readSyncTime(s).takeIf { it > 0 }?.let { lastSync[s] = it } }
        syncErrors.clear()
        reported.clear()
    }

    private fun setAccount(service: String, a: TrackerAccount?) {
        if (service == "anilist") aniAccount = a else malAccount = a
        prefs.writeAccount(service, a)
    }

    /** The provider rejected the session: tokens are dropped, the profile stays visible, the user has to reconnect. */
    private fun markExpired(service: String) {
        val a = accountOf(service) ?: return
        if (a.expired) return
        setAccount(service, a.copy(token = "", refresh = "", expired = true))
        syncErrors[service] = "Session expired, reconnect to keep syncing"
        Log.w(TAG, "$service session expired")
    }

    private fun describe(e: Exception): String = when (e) {
        is AuthExpiredException -> "session expired, reconnect"
        is RateLimitedException -> "rate limited, will retry shortly"
        is IOException -> "no connection, will retry"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "failed"
    }

    private fun setPending(list: List<SyncOp>) {
        pending.clear(); pending.addAll(list)
        prefs.writePending(list)
    }

    /** A newer change for the same anime replaces the queued one (one slot per service + anime), so nothing stacks up. */
    private fun enqueue(op: SyncOp) = setPending(pending.filter { it.slot != op.slot } + op)

    private fun dropOp(op: SyncOp) = setPending(pending.filter { !(it.slot == op.slot && it.ts == op.ts) })

    private fun replaceOp(op: SyncOp, next: SyncOp) = setPending(pending.map { if (it.slot == op.slot && it.ts == op.ts) next else it })

    /** Provider's own authorization page, or null when this build has no client id for it. */
    fun signInUrl(service: String): String? {
        val cid = TrackerConfig.clientId(service).takeIf { it.isNotBlank() } ?: return null
        prefs.authProfile = activeProfileId
        val state = MalApi.randomString(16)
        return if (service == "anilist") {
            prefs.setPendingAuth("anilist", "-", state)
            AniListApi.authUrl(cid)
        } else {
            val verifier = MalApi.randomString(96) // PKCE: 43..128 chars
            prefs.setPendingAuth("mal", verifier, state)
            MalApi.authUrl(cid, verifier, state)
        }
    }

    private fun endAuth(service: String, message: String): String {
        prefs.setPendingAuth(service, null, null)
        return message
    }

    /** Called with the coverflix://anilist or coverflix://mal redirect. Returns a message to show. */
    suspend fun handleAuthRedirect(uri: Uri): String {
        val service = when (uri.host) { "anilist" -> "anilist"; "mal" -> "mal"; else -> return "" }
        val name = label(service)
        return try {
            // Only a redirect for a sign-in this app started (and recently) is accepted: a stray or crafted link is ignored.
            val pend = prefs.pendingAuth(service)
            if (pend == null || System.currentTimeMillis() - pend.ts > 15 * 60_000L) {
                return endAuth(service, "$name sign-in expired or wasn’t started here, please try again")
            }
            if (prefs.authProfile != activeProfileId && profiles.any { it.id == prefs.authProfile }) switchProfile(prefs.authProfile)
            val acct: TrackerAccount = if (service == "anilist") {
                val params = (uri.encodedFragment ?: uri.encodedQuery).orEmpty().split('&').mapNotNull { kv ->
                    kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { Uri.decode(it[0]) to Uri.decode(it[1]) }
                }.toMap()
                val token = params["access_token"]
                    ?: return endAuth(service, params["error_description"] ?: "$name sign-in was cancelled")
                AniListApi.account(token, params["expires_in"]?.toLongOrNull() ?: 0L)
            } else {
                val code = uri.getQueryParameter("code")
                when {
                    code == null -> return endAuth(service, uri.getQueryParameter("error_description") ?: "$name sign-in was cancelled")
                    uri.getQueryParameter("state") != pend.state -> return endAuth(service, "Sign-in couldn’t be verified, please try again")
                    else -> MalApi.exchange(TrackerConfig.clientId("mal"), code, pend.verifier)
                }
            }
            prefs.setPendingAuth(service, null, null)
            val prev = accountOf(service)
            if (prev != null && prev.userId.isNotBlank() && prev.userId != acct.userId) stripService(service) // different user: don't mix lists
            setAccount(service, acct)
            syncErrors.remove(service)
            syncTrackers() // imports the list and writes anything that was queued for this service
            "Connected to $name as ${acct.name}"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$service sign-in failed: ${e.javaClass.simpleName}")
            endAuth(service, "Couldn’t finish $name sign-in: ${describe(e)}")
        }
    }

    /** Forgets everything this service contributed (flags on entries, queued changes). */
    private fun stripService(service: String) {
        setPending(pending.filter { it.service != service })
        val next = library
            .map { if (service == "anilist") it.copy(fromAni = false, favourite = false) else it.copy(fromMal = false) }
            .filter { e -> e.fromAni || e.fromMal || pending.any { it.key == keyOf(e) } }
        library.clear(); library.addAll(next)
        prefs.writeLibrary(next)
    }

    /** Signs out locally: tokens are erased and this service's queued changes are discarded. Returns how many were discarded. */
    fun disconnect(service: String): Int {
        val discarded = pending.count { it.service == service }
        setAccount(service, null)
        stripService(service)
        prefs.writeSyncTime(service, 0L)
        lastSync.remove(service)
        syncErrors.remove(service)
        prefs.setPendingAuth(service, null, null)
        return discarded
    }

    private fun aniToken(): String? {
        val a = aniAccount ?: return null
        if (a.expired || a.token.isBlank()) return null
        if (a.expires in 1 until System.currentTimeMillis()) { markExpired("anilist"); return null } // AniList tokens last a year
        return a.token
    }

    /** A valid MyAnimeList token, refreshed when it is about to expire (one refresh at a time: the refresh token rotates). */
    private suspend fun malToken(force: Boolean = false): String? = malLock.withLock {
        val a = malAccount ?: return@withLock null
        if (a.expired) return@withLock null
        if (!force && a.token.isNotBlank() && System.currentTimeMillis() < a.expires - 120_000L) return@withLock a.token
        val cid = TrackerConfig.clientId("mal")
        if (cid.isBlank() || a.refresh.isBlank()) { markExpired("mal"); return@withLock null }
        try {
            val fresh = MalApi.refresh(cid, a)
            setAccount("mal", fresh)
            fresh.token
        } catch (e: AuthExpiredException) {
            markExpired("mal") // refresh token revoked / expired
            null
        } // network errors propagate: the account stays and the caller retries later
    }

    private suspend fun <T> withAni(block: suspend (String) -> T): T {
        val tok = aniToken() ?: throw AuthExpiredException("anilist")
        try {
            return block(tok)
        } catch (e: AuthExpiredException) {
            markExpired("anilist")
            throw e
        }
    }

    private suspend fun <T> withMal(block: suspend (String) -> T): T {
        val tok = malToken() ?: throw AuthExpiredException("mal")
        try {
            return block(tok)
        } catch (e: AuthExpiredException) {
            // Rejected before its time: refresh once and retry before giving up on the session.
            val fresh = malToken(force = true) ?: throw AuthExpiredException("mal")
            try {
                return block(fresh)
            } catch (e2: AuthExpiredException) {
                markExpired("mal")
                throw e2
            }
        }
    }

    private fun keyOf(e: TrackEntry) = if (e.title.malId.isNotBlank()) "mal:${e.title.malId}" else "ani:${e.title.id}"

    private fun saveOp(service: String, e: TrackEntry) = SyncOp(
        service, SyncOp.SAVE, keyOf(e), aniId = if (e.title.src == AniList.SRC) e.title.id else "", malId = e.title.malId,
        status = e.status, progress = e.progress, score = e.score, favourite = e.favourite,
        ts = System.currentTimeMillis(), name = e.title.name
    )

    private suspend fun gate(service: String) {
        val wait = (lastCall[service] ?: 0L) + (if (service == "anilist") 750L else 400L) - System.currentTimeMillis()
        if (wait > 0) delay(wait) // stays under AniList's 90 / min and MAL's limits
        lastCall[service] = System.currentTimeMillis()
    }

    private suspend fun execute(op: SyncOp) {
        var ani = op.aniId.ifBlank { null }
        var mal = op.malId.ifBlank { null }
        if (op.service == "anilist" && ani == null && mal != null) ani = AniListApi.aniIdForMal(mal)
        if (op.service == "mal" && mal == null && ani != null) mal = AniListApi.malIdForAni(ani)
        if (op.service == "anilist") {
            val id = ani ?: throw ApiException(404, "couldn’t match this title on AniList")
            withAni { tok ->
                when (op.kind) {
                    SyncOp.SAVE -> AniListApi.save(tok, id, op.status, op.progress, op.score)
                    SyncOp.REMOVE -> AniListApi.remove(tok, id)
                    SyncOp.FAVOURITE -> AniListApi.setFavourite(tok, id, op.favourite)
                }
            }
        } else {
            if (op.kind == SyncOp.FAVOURITE) return // MyAnimeList has no favourites
            val id = mal ?: throw ApiException(404, "couldn’t match this title on MyAnimeList")
            withMal { tok ->
                when (op.kind) {
                    SyncOp.SAVE -> MalApi.save(tok, id, op.status, op.progress, op.score)
                    SyncOp.REMOVE -> MalApi.remove(tok, id)
                }
            }
        }
    }

    private fun markSynced(op: SyncOp) {
        if (op.kind != SyncOp.SAVE) return
        val i = library.indexOfFirst { keyOf(it) == op.key }
        if (i < 0) return
        val e = library[i]
        val e2 = if (op.service == "anilist") e.copy(fromAni = true) else e.copy(fromMal = true)
        if (e2 != e) { library[i] = e2; prefs.writeLibrary(library.toList()) }
    }

    /** Runs the queue in order. A service that is offline, rate limited or signed out is skipped for this round only. */
    private suspend fun flushLocked(errs: MutableMap<String, String>) {
        val blocked = HashSet<String>()
        for (op in pending.toList()) {
            if (op.service in blocked) continue
            val acct = accountOf(op.service)
            if (acct == null) { dropOp(op); continue } // disconnected meanwhile
            if (acct.expired) { blocked.add(op.service); errs[op.service] = "session expired, reconnect"; continue }
            if ((rateUntil[op.service] ?: 0L) > System.currentTimeMillis()) { blocked.add(op.service); errs[op.service] = "rate limited, will retry shortly"; continue }
            try {
                gate(op.service)
                execute(op)
                dropOp(op)
                markSynced(op)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthExpiredException) {
                blocked.add(op.service); errs[op.service] = describe(e)
            } catch (e: RateLimitedException) {
                blocked.add(op.service); errs[op.service] = describe(e)
                rateUntil[op.service] = System.currentTimeMillis() + (e.retryAfterSec.takeIf { it > 0 } ?: 60) * 1000L
            } catch (e: IOException) {
                blocked.add(op.service); errs[op.service] = describe(e) // offline: keep it queued
            } catch (e: Exception) {
                val permanent = e is ApiException && e.code in 400..499 && e.code != 408
                val tries = op.tries + 1
                Log.w(TAG, "${op.service} ${op.kind} failed (${e.javaClass.simpleName})")
                if (permanent || tries >= 3) {
                    dropOp(op) // the service refused it: retrying forever would block the queue
                    errs[op.service] = "couldn’t sync “${op.name}”: ${describe(e)}"
                } else {
                    replaceOp(op, op.copy(tries = tries, error = describe(e)))
                    errs[op.service] = describe(e)
                }
            }
        }
    }

    /** Writes queued changes now. Returns a short problem summary ("" when everything went through or a sync is already running). */
    suspend fun flushPending(): String {
        if (pending.isEmpty()) return ""
        if (!syncLock.tryLock()) return ""
        try {
            val errs = LinkedHashMap<String, String>()
            flushLocked(errs)
            services.forEach { s ->
                val msg = errs[s]
                if (msg != null) syncErrors[s] = msg else if (accountOf(s)?.expired != true) syncErrors.remove(s)
            }
            return errs.entries.joinToString("\n") { "${label(it.key)}: ${it.value}" }
        } finally {
            syncLock.unlock()
        }
    }

    /** Background-friendly entry points (launch, resume, connectivity back). */
    fun autoSync(force: Boolean = false) {
        if (!trackerConnected) return
        appScope.launch {
            val last = lastSync.values.maxOrNull() ?: 0L
            if (force || System.currentTimeMillis() - last > 10 * 60_000L) syncTrackers() else flushPending()
        }
    }

    fun onNetworkAvailable() {
        if (pending.isEmpty()) return
        appScope.launch { delay(1_500); flushPending() }
    }

    private class Merged(val entries: List<TrackEntry>, val pushes: List<SyncOp>)

    private fun differs(a: TrackEntry, b: TrackEntry) =
        a.status != b.status || a.progress != b.progress || abs(a.score - b.score) >= 1.0 // MAL scores are whole numbers

    /**
     * Local library + the remote lists → the new library, plus the writes needed to bring an older remote copy up to date.
     * A null remote list means that service wasn't reachable this round: its entries are left exactly as they were.
     */
    private fun mergeLibrary(aniList: List<TrackEntry>?, malList: List<TrackEntry>?, aniFavs: Set<String>?, exportMissing: Boolean): Merged {
        val aniOn = aniList != null
        val malOn = malList != null
        val ani = aniList?.associateBy { keyOf(it) }.orEmpty()
        val mal = malList?.associateBy { keyOf(it) }.orEmpty()
        val local = library.associateBy { keyOf(it) }
        val dirty = pending.filter { it.kind != SyncOp.FAVOURITE }.map { it.key }.toSet()
        val dirtyFav = pending.filter { it.kind == SyncOp.FAVOURITE }.map { it.key }.toSet()
        val removed = pending.filter { it.kind == SyncOp.REMOVE }.map { it.key }.toSet()
        val keys = LinkedHashSet<String>().apply { addAll(local.keys); addAll(ani.keys); addAll(mal.keys) }
        val out = ArrayList<TrackEntry>(keys.size)
        val pushes = ArrayList<SyncOp>()
        for (k in keys) {
            if (k in removed) continue // being removed: don't let the pull bring it back
            val l = local[k]
            val ra = ani[k]
            val rm = mal[k]
            val onAni = if (aniOn) ra != null else l?.fromAni == true // gone from a reachable service = removed there
            val onMal = if (malOn) rm != null else l?.fromMal == true
            if (!onAni && !onMal && k !in dirty) continue
            val winner = (if (k in dirty && l != null) l else listOfNotNull(l, ra, rm).maxByOrNull { it.updated }) ?: continue
            val base = ra?.title ?: l?.title ?: rm?.title ?: continue // AniList's payload is the richest and carries the AniList id
            val title = base.copy(episodes = maxOf(base.episodes, l?.title?.episodes ?: 0, rm?.title?.episodes ?: 0))
            val aniId = ra?.title?.id ?: if (title.src == AniList.SRC) title.id else null
            val fav = if (aniFavs != null && aniId != null && k !in dirtyFav) aniId in aniFavs else l?.favourite == true
            val entry = winner.copy(title = title, fromAni = onAni, fromMal = onMal, favourite = fav)
            out.add(entry)
            if (k in dirty) continue // its own queued write will bring remotes up to date
            for ((svc, r) in listOf("anilist" to ra, "mal" to rm)) {
                if ((svc == "anilist" && !aniOn) || (svc == "mal" && !malOn)) continue
                val wasThere = if (svc == "anilist") l?.fromAni == true else l?.fromMal == true
                val stale = r != null && winner !== r && differs(winner, r) && winner.updated > r.updated + 60_000L
                val missing = r == null && exportMissing && !wasThere
                if (stale || missing) pushes.add(saveOp(svc, entry))
            }
        }
        out.sortByDescending { it.updated }
        return Merged(out, pushes)
    }

    /**
     * Full round: write the queue, pull every connected list, merge, write what the merge found stale.
     * [manual] also refreshes the profile (name / avatar); [exportMissing] additionally writes entries that exist only on
     * the other service / this device to the connected accounts (otherwise a connect only imports).
     */
    suspend fun syncTrackers(manual: Boolean = false, exportMissing: Boolean = false): String {
        if (!syncLock.tryLock()) return ""
        syncing = true
        try {
            val connected = services.filter { accountOf(it) != null }
            if (connected.isEmpty()) return "No account connected"
            val errs = LinkedHashMap<String, String>()

            // 1) queued changes first, so the pull can never overwrite them
            flushLocked(errs)

            // 2) pull
            val usable = connected.filter { accountOf(it)?.expired == false }
            connected.filter { it !in usable }.forEach { errs[it] = "session expired, reconnect" }
            var aniList: List<TrackEntry>? = null
            var malList: List<TrackEntry>? = null
            var aniFavs: Set<String>? = null
            coroutineScope {
                if ("anilist" in usable) launch {
                    try {
                        val uid = aniAccount?.userId.orEmpty()
                        aniList = withAni { AniListApi.library(uid, it) }
                        aniFavs = softCall { withAni { AniListApi.favourites(it) } }
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { errs["anilist"] = describe(e); Log.w(TAG, "anilist pull failed (${e.javaClass.simpleName})") }
                }
                if ("mal" in usable) launch {
                    try { malList = withMal { MalApi.library(it) } }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { errs["mal"] = describe(e); Log.w(TAG, "mal pull failed (${e.javaClass.simpleName})") }
                }
            }
            val now = System.currentTimeMillis()
            if (aniList != null) { lastSync["anilist"] = now; prefs.writeSyncTime("anilist", now) }
            if (malList != null) { lastSync["mal"] = now; prefs.writeSyncTime("mal", now) }

            var pushed = 0
            var total = library.size
            if (aniList != null || malList != null) {
                // 3) merge (on the main thread, so nothing can change under it) and apply
                val merged = mergeLibrary(aniList, malList, aniFavs, exportMissing)
                library.clear(); library.addAll(merged.entries)
                prefs.writeLibrary(merged.entries)
                total = merged.entries.size
                if (manual) refreshProfiles(usable)
                merged.pushes.forEach { enqueue(it) }
                pushed = merged.pushes.size
                // 4) write what the merge found out of date
                if (pending.isNotEmpty()) flushLocked(errs)
            }
            connected.forEach { s ->
                val msg = errs[s]
                if (msg != null) syncErrors[s] = msg else syncErrors.remove(s)
            }
            if (aniList == null && malList == null) {
                return errs.entries.joinToString("\n") { "${label(it.key)}: ${it.value}" }.ifBlank { "Nothing to sync" }
            }
            val head = "Synced $total anime" + if (pushed > 0) ", updated $pushed on your accounts" else ""
            return if (errs.isEmpty()) head else head + "\n" + errs.entries.joinToString("\n") { "${label(it.key)}: ${it.value}" }
        } finally {
            syncing = false
            syncLock.unlock()
        }
    }

    private suspend fun refreshProfiles(usable: List<String>) {
        if ("anilist" in usable) softCall {
            val f = withAni { AniListApi.account(it) }
            aniAccount?.let { a -> setAccount("anilist", a.copy(name = f.name, avatar = f.avatar)) }
        }
        if ("mal" in usable) softCall {
            val (_, name, pic) = withMal { MalApi.profile(it) }
            malAccount?.let { a -> setAccount("mal", a.copy(name = name, avatar = pic)) }
        }
    }

    fun trackFor(t: Title): TrackEntry? {
        if (t.kind != Kind.ANIME) return null
        return library.firstOrNull { e ->
            (t.src == AniList.SRC && e.title.src == AniList.SRC && e.title.id == t.id) ||
                (t.malId.isNotBlank() && e.title.malId == t.malId)
        }
    }

    private fun putEntry(e: TrackEntry, replacing: TrackEntry?) {
        val i = if (replacing != null) library.indexOf(replacing) else -1
        if (i >= 0) library.removeAt(i)
        library.add(0, e)
        prefs.writeLibrary(library.toList())
    }

    /** Applies a change locally and queues it for every connected service. */
    private fun commitEntry(t: Title, prev: TrackEntry?, status: ListStatus, progress: Int, score: Double): TrackEntry {
        val base = prev?.title ?: t
        val total = maxOf(t.episodes, base.episodes)
        val e = TrackEntry(
            base.copy(malId = base.malId.ifBlank { t.malId }, episodes = total), status,
            if (total > 0) progress.coerceIn(0, total) else progress.coerceAtLeast(0), score.coerceIn(0.0, 10.0),
            System.currentTimeMillis(), prev?.fromAni == true, prev?.fromMal == true, prev?.favourite == true
        )
        putEntry(e, prev)
        services.filter { accountOf(it) != null }.forEach { enqueue(saveOp(it, e)) }
        return e
    }

    private suspend fun outcome(key: String, verb: String): TrackResult {
        val problems = flushPending()
        val targets = services.filter { accountOf(it) != null }
        val waiting = pending.filter { it.key == key && it.kind != SyncOp.FAVOURITE }.map { it.service }.toSet()
        val done = targets.filter { it !in waiting }.joinToString(" & ") { label(it) }
        val msg = when {
            waiting.isEmpty() -> "$verb to $done"
            done.isEmpty() -> "$verb on this device. It will sync when you’re back online."
            else -> "$verb to $done. ${waiting.joinToString(" & ") { label(it) }} will sync when it can."
        }
        return TrackResult(true, if (problems.isBlank() || waiting.isEmpty()) msg else "$msg\n$problems")
    }

    /** Saves locally, then writes to every connected service (queued if offline). */
    suspend fun saveTrack(t: Title, status: ListStatus, progress: Int, score: Double): TrackResult {
        if (!trackerConnected) return TrackResult(false, "Connect AniList or MyAnimeList first")
        val e = commitEntry(t, trackFor(t), status, progress, score)
        return outcome(keyOf(e), "Saved")
    }

    suspend fun removeTrack(t: Title): TrackResult {
        val prev = trackFor(t) ?: return TrackResult(true, "Not on your list")
        val key = keyOf(prev)
        library.remove(prev)
        prefs.writeLibrary(library.toList())
        setPending(pending.filter { it.key != key }) // anything still queued for it is moot
        // only services that actually have it need a removal (an entry that never reached a service has nothing to delete there)
        val targets = services.filter { s -> accountOf(s) != null && if (s == "anilist") prev.fromAni else prev.fromMal }
        targets.forEach { s ->
            enqueue(
                SyncOp(
                    s, SyncOp.REMOVE, key, if (prev.title.src == AniList.SRC) prev.title.id else "", prev.title.malId,
                    prev.status, prev.progress, prev.score, false, System.currentTimeMillis(), name = prev.title.name
                )
            )
        }
        if (targets.isEmpty()) return TrackResult(true, "Removed from your list")
        flushPending()
        val waiting = pending.filter { it.key == key }.map { label(it.service) }.toSet()
        return TrackResult(true, if (waiting.isEmpty()) "Removed from your list" else "Removed here. ${waiting.joinToString(" & ")} will follow when it can sync.")
    }

    /** AniList favourites (MyAnimeList's API has none). Needs the anime to be on the list. */
    suspend fun setFavourite(t: Title, fav: Boolean): TrackResult {
        val prev = trackFor(t) ?: return TrackResult(false, "Add it to your list first")
        if (aniAccount == null) return TrackResult(false, "Favourites live on AniList, connect it first")
        val i = library.indexOf(prev)
        if (i >= 0) { library[i] = prev.copy(favourite = fav); prefs.writeLibrary(library.toList()) }
        enqueue(
            SyncOp(
                "anilist", SyncOp.FAVOURITE, keyOf(prev), if (prev.title.src == AniList.SRC) prev.title.id else "", prev.title.malId,
                prev.status, prev.progress, prev.score, fav, System.currentTimeMillis(), name = prev.title.name
            )
        )
        flushPending()
        val waiting = pending.any { it.kind == SyncOp.FAVOURITE && it.key == keyOf(prev) }
        val base = if (fav) "Added to your AniList favourites" else "Removed from your AniList favourites"
        return TrackResult(true, if (waiting) "$base once you’re online" else base)
    }

    /**
     * The player reports live playback. An episode counts as watched once it is ≥ 80 % through AND enough of it was really
     * played (not just seeked to the end): then the list moves to that episode, once. Starting playback never counts.
     * [watchedMs] is the content time actually played this session.
     */
    fun onEpisodePlayback(ctx: PlayCtx, posMs: Long, durMs: Long, watchedMs: Long) {
        if (ctx.episode <= 0 || ctx.title.kind != Kind.ANIME || !trackerConnected) return
        if (durMs < 60_000L || posMs <= 0L) return
        if (posMs.toFloat() / durMs < EPISODE_DONE_FRACTION) return
        if (watchedMs < (durMs * MIN_PLAYED_FRACTION).toLong()) return
        if (!reported.add("${ctx.title.key}|${ctx.episode}")) return // already submitted this episode in this session
        appScope.launch { markEpisodeWatched(ctx.title, ctx.episode) }
    }

    private suspend fun markEpisodeWatched(t: Title, episode: Int) {
        val prev = trackFor(t)
        val total = maxOf(t.episodes, prev?.title?.episodes ?: 0)
        if (total > 0 && episode > total) return // numbering that doesn't fit this entry: don't pollute the list
        if (prev != null && episode <= prev.progress) return // never goes backwards, never repeats
        val status = when {
            total > 0 && episode >= total -> ListStatus.COMPLETED
            prev == null -> ListStatus.WATCHING
            prev.status == ListStatus.PLANNING || prev.status == ListStatus.PAUSED || prev.status == ListStatus.DROPPED ||
                prev.status == ListStatus.COMPLETED -> ListStatus.WATCHING
            else -> prev.status // watching / rewatching stay as they are
        }
        commitEntry(t, prev, status, episode, prev?.score ?: 0.0)
        flushPending()
    }

    val movieGenres = listOf(
        "Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary", "Drama", "Family", "Fantasy",
        "History", "Horror", "Mystery", "Romance", "Sci-Fi", "Thriller", "War", "Western"
    )
    val animeGenres = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror", "Mecha", "Music", "Mystery",
        "Psychological", "Romance", "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller"
    )

    fun needsDiscover() = discKey != "$discType|$discGenre" || discItems.isEmpty()

    suspend fun discover(reset: Boolean) {
        val key = "$discType|$discGenre"
        if (reset) {
            discItems.clear(); discSkip = 0; discEnd = false; discKey = key; discLoading = false
        }
        if (discLoading || discEnd) return
        discLoading = true
        val got = withTimeoutOrNull(15_000) {
            softLoad {
                when (discType) {
                    "anime" -> AniList.browse(sort = "POPULARITY_DESC", genre = discGenre, page = discSkip / 24 + 1)
                    else -> {
                        val extras = buildMap {
                            discGenre?.let { put("genre", it) }
                            if (discSkip > 0) put("skip", discSkip.toString())
                        }
                        Addons.catalogRaw(Addons.CINEMETA, discType, "top", extras)
                    }
                }
            }
        }.orEmpty()
        if (key == "$discType|$discGenre" && key == discKey) { // ignore results for a filter the user already left
            val fresh = got.filter { n -> discItems.none { it.key == n.key } }
            discItems.addAll(fresh)
            discSkip += got.size
            if (got.isEmpty() || fresh.isEmpty()) discEnd = true
        }
        discLoading = false
    }
}
