@file:OptIn(ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.border
import android.app.Dialog
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.ExternalApiPrefs
import kotlinx.coroutines.flow.first
import com.raman.coverflix.data.Addons
import com.raman.coverflix.data.Episode
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.SubtitleTrack
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AnimeEntry
import com.raman.coverflix.data.AnimeEp
import com.raman.coverflix.data.toTitle
import com.raman.coverflix.data.Archive
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.Detail
import com.raman.coverflix.data.Http
import com.raman.coverflix.data.Jikan
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.ListStatus
import com.raman.coverflix.data.kindLabel
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.Tmdb
import kotlinx.coroutines.launch

private data class Cta(val label: String, val icon: ImageVector, val onClick: () -> Unit)

@Composable
fun DetailScreen(
    t: Title, data: AppData, onBack: () -> Unit, onOpen: (Title) -> Unit,
    onPlay: (String, String, PlayCtx?) -> Unit, onSources: () -> Unit = {}, autoResume: Boolean = false,
    onPerson: (com.raman.coverflix.data.PersonRef) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember(t.key) { mutableStateOf<Detail?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var loaded by remember(t.key) { mutableStateOf(false) }
    var addonEpisodes by remember(t.key) { mutableStateOf<List<Episode>>(emptyList()) }
    var animeEpisodes by remember(t.key) { mutableStateOf<List<Episode>>(emptyList()) }
    var tmdbEpisodes by remember(t.key) { mutableStateOf<List<Episode>>(emptyList()) }
    var season by remember(t.key) { mutableIntStateOf(1) }
    var streamReq by remember { mutableStateOf<StreamReq?>(null) }
    var externalPlayerUrl by remember(t.key) { mutableStateOf<String?>(null) }
    var externalPlayerTitle by remember(t.key) { mutableStateOf(t.name) }
    var noSources by remember { mutableStateOf(false) }
    var downloading by remember(t.key) { mutableStateOf(false) } // the next pick is saved instead of played
    val fromAddon = t.src.startsWith("http")

    // Data that lands mid-transition would rebuild the whole page and drop frames, so it waits for the motion to end.
    val settled = LocalNavSettled.current
    val settledNow by androidx.compose.runtime.rememberUpdatedState(settled)
    suspend fun awaitSettled() { androidx.compose.runtime.snapshotFlow { settledNow }.first { it } }

    // Safety net: never buffer forever if the network is slow.
    LaunchedEffect(t.key) { delay(10_000); loaded = true }
    LaunchedEffect(t.key, data.tmdbKey) {
      try {
        if (fromAddon) {
            val a = data.addonFor(t.src) ?: return@LaunchedEffect
            runCatching { Addons.metaDetail(a, t.type.ifBlank { "movie" }, t.id) }.getOrNull()?.let {
                awaitSettled()
                detail = it.first
                addonEpisodes = it.second
                season = it.second.map { e -> e.season }.filter { s -> s > 0 }.minOrNull() ?: 1
            }
        } else {
            if (t.kind == Kind.ANIME) {
                val eps = runCatching {
                    data.animeEpisodesFor(t.malId.ifBlank { if (t.src == AniList.SRC) "" else t.id })
                }.getOrDefault(emptyList())
                awaitSettled()
                animeEpisodes = eps
            }
            val fetched = runCatching {
                when (t.kind) {
                    Kind.MOVIE, Kind.SERIES -> if (data.tmdbKey.isBlank()) null else Tmdb.detail(data.tmdbKey, t)
                    Kind.ANIME -> if (t.src == AniList.SRC) AniList.detail(t.id) else
                        runCatching { AniList.detail(t.malId.ifBlank { t.id }, byMal = true) }.getOrNull()
                            ?.takeIf { it.info.isNotEmpty() } ?: Jikan.detail(t.id)
                    Kind.FREE -> null
                }
            }.getOrNull()
            awaitSettled()
            detail = fetched
        }
      } finally { loaded = true }
    }
    val imdb = detail?.imdbId ?: if (fromAddon && t.id.startsWith("tt")) t.id else null
    LaunchedEffect(t.key, imdb, addonEpisodes.size, data.tmdbKey) {
        val id = imdb ?: return@LaunchedEffect
        if (fromAddon && t.kind == Kind.SERIES && addonEpisodes.any { it.still == null } && data.tmdbKey.isNotBlank()) {
            val filled = Tmdb.fillEpisodes(data.tmdbKey, id, addonEpisodes)
            if (filled !== addonEpisodes) addonEpisodes = filled
        }
    }
    LaunchedEffect(t.key, detail?.seasonCount, season, imdb) {
        if (!fromAddon && t.kind == Kind.SERIES && (detail?.seasonCount ?: 0) > 0 && data.tmdbKey.isNotBlank()) {
            tmdbEpisodes = runCatching { Tmdb.season(data.tmdbKey, t.id, season, imdb) }.getOrDefault(emptyList())
        }
    }
    // Anime: characters with their voice actors, and the director(s), straight from AniList.
    var credits by remember(t.key) { mutableStateOf<com.raman.coverflix.data.AnimeCredits?>(null) }
    LaunchedEffect(t.key) {
        if (t.kind != Kind.ANIME || fromAddon) return@LaunchedEffect
        val byMal = t.src != AniList.SRC
        val id = (if (byMal) t.malId.ifBlank { t.id } else t.id).takeIf { it.toIntOrNull() != null } ?: return@LaunchedEffect
        val got = runCatching { AniList.credits(id, byMal) }.getOrNull() ?: return@LaunchedEffect
        awaitSettled()
        credits = got
    }
    var logo by remember(t.key) { mutableStateOf(Tmdb.cachedLogo(t)) }
    LaunchedEffect(t.key, data.tmdbKey) {
        if (logo == null && data.tmdbKey.isNotBlank() && !Tmdb.logoKnown(t)) {
            val found = Tmdb.logo(data.tmdbKey, t)
            awaitSettled()
            logo = found
        }
    }
    val isAnime = t.kind == Kind.ANIME
    // Anime opened from AniList / MyAnimeList get Anilife-style seasons (one franchise, many AniList entries) and
    // AniList-counted episodes. If that lookup fails, the page falls back to the addon episode list below.
    val animeSeasons = rememberAnimeSeasons(t, data, enabled = isAnime && (t.src == AniList.SRC || t.malId.isNotBlank()))
    val useSeasons = isAnime && animeSeasons.phase != AnimeSeasonsState.Phase.FAILED
    val isSeries = t.kind == Kind.SERIES
    val seasons = if (fromAddon) addonEpisodes.map { it.season }.filter { it > 0 }.distinct().sorted()
        else if (isAnime) animeEpisodes.map { it.season }.filter { it > 0 }.distinct().sorted()
        else (1..(detail?.seasonCount ?: 0)).toList()
    val episodes = when {
        fromAddon -> addonEpisodes.filter { it.season == season || seasons.isEmpty() }
        isAnime -> animeEpisodes.filter { it.season == season || seasons.isEmpty() }
        else -> tmdbEpisodes
    }
    val canStream = data.canStream
    val canAnimeStream = data.addons.any { it.supportsStream("anime", t.malId.ifBlank { t.id }) } || data.csInstalled.isNotEmpty()
    val streamType = when { isAnime -> "anime"; isSeries -> "series"; else -> "movie" }

    fun open(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun externalApiId(): String? {
        // TMDB catalogue entries use t.id; addon IDs may be provider-specific, so prefer their resolved IMDb ID.
        val candidates = if (fromAddon) sequenceOf(imdb.orEmpty()) else sequenceOf(t.id, imdb.orEmpty())
        return candidates.firstOrNull { it.matches(Regex("(?:[0-9]{1,12}|tt[0-9]{5,12})")) }
    }

    /** Opens the configured embedded player for a movie or one episode. Returns true when external mode handled the tap. */
    fun openExternalMovie(): Boolean {
        if (!ExternalApiPrefs.isEnabled(ctx)) return false
        val id = externalApiId()
        val url = id?.let { ExternalApiPrefs.movieUrl(ctx, it) }
        if (url == null) Toast.makeText(ctx, "External API: check the movie URL template and TMDB/IMDb ID", Toast.LENGTH_LONG).show()
        else { externalPlayerTitle = t.name; externalPlayerUrl = url }
        return true
    }

    fun openExternalEpisode(episode: Episode): Boolean {
        if (!ExternalApiPrefs.isEnabled(ctx) || !isSeries) return false
        if (episode.season < 1 || episode.number < 1) {
            Toast.makeText(ctx, "This API does not support season 0 specials", Toast.LENGTH_LONG).show()
            return true
        }
        val id = externalApiId()
        val url = id?.let { ExternalApiPrefs.tvUrl(ctx, it, episode.season, episode.number) }
        if (url == null) Toast.makeText(ctx, "External API: check the TV URL template and TMDB/IMDb ID", Toast.LENGTH_LONG).show()
        else { externalPlayerTitle = "${t.name} · S${episode.season}E${episode.number}"; externalPlayerUrl = url }
        return true
    }
    // Cast names open their page in the app (TMDB / AniList); without a TMDB key a web search is all there is.
    fun person(ref: com.raman.coverflix.data.PersonRef) {
        if (ref.source != com.raman.coverflix.data.PersonRef.ANILIST && data.tmdbKey.isBlank()) open("https://www.google.com/search?q=" + Http.enc(ref.name))
        else onPerson(ref)
    }
    fun share() {
        val text = listOf(t.name, t.year.takeIf { it.isNotBlank() }?.let { "($it)" }, "— found on Reikai")
            .filterNotNull().joinToString(" ")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        runCatching { ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    fun watchFree() {
        if (resolving) return
        scope.launch {
            resolving = true
            val url = runCatching { Archive.streamUrl(t.id) }.getOrNull()
            resolving = false
            if (url != null && downloading) { downloading = false; DownloadStore.start(ctx, PlayCtx(t, t.id, t.name), url) }
            else if (url != null) onPlay(url, t.name, PlayCtx(t, t.id, t.name))
            else Toast.makeText(ctx, "No playable file found for this title", Toast.LENGTH_SHORT).show()
        }
    }

    // Overscroll at the top stretches + enlarges the hero; the buttons on top stay put.
    val scroll = rememberScrollState()
    LaunchedEffect(externalPlayerUrl) { if (externalPlayerUrl != null) scroll.animateScrollTo(0) }
    val stretch = rememberHeroStretchState(maxStretch = 180.dp) { scroll.value == 0 }
    val heroH = (LocalConfiguration.current.screenHeightDp * 0.68f).dp.coerceIn(460.dp, 660.dp)
    val heroPx = with(LocalDensity.current) { heroH.toPx() }
    val barProgress by remember(heroPx) {
        derivedStateOf { ((scroll.value - heroPx * 0.55f) / (heroPx * 0.25f)).coerceIn(0f, 1f) }
    }

    // Progress is saved under the season's own entry, so look across the whole franchise.
    val progress = (if (useSeasons) animeSeasons.chain.firstNotNullOfOrNull { data.progressFor(it.toTitle()) } else null)
        ?: data.progressFor(t)
    val trailer = detail?.trailerUrl
    val trailerId = remember(trailer) { trailer?.let { youtubeId(it) } }
    var trailerReady by remember(trailerId) { mutableStateOf(false) }
    var trailerPlaying by remember(trailerId) { mutableStateOf(false) }
    var trailerMuted by remember { mutableStateOf(true) }
    // Creating the trailer surface is expensive: never during the open animation.
    LaunchedEffect(trailerId, settled) { if (trailerId != null && settled && !trailerReady) { delay(500); trailerReady = true } }
    val shownRating = rememberShownRating(t)
    val saved = data.isWatched(t)
    val routeActive = LocalRouteActive.current
        val entry = if (isAnime) data.trackFor(t) else null
    val externalApiEnabled = ExternalApiPrefs.isEnabled(ctx)
    val canWatchMovie = !isSeries && t.kind == Kind.MOVIE && (imdb != null || t.id.matches(Regex("[0-9]{1,12}"))) && (canStream || externalApiEnabled)

    /** Episode number that list sync may use: only plain season-1 numbering of an anime maps to AniList / MAL. */
    fun listEpisode(e: Episode) = if (isAnime && e.season == 1 && e.number > 0) e.number else 0

    fun canStreamId(id: String) = data.addons.any { it.supportsStream("anime", id) } || data.csInstalled.isNotEmpty()

    /** Starts a season's episode. The season's own entry is the title that is searched, played, tracked and synced. */
    fun playSeasonEpisode(entry: AnimeEntry, ep: AnimeEp) {
        if (!canStreamId(ep.videoId)) { noSources = true; return }
        val label = listOfNotNull(t.name, animeSeasons.labelOf(entry.id), "E${ep.number}").joinToString(" · ")
        streamReq = StreamReq("anime", ep.videoId, label, ep.number, entry.toTitle())
    }

    /** The one Play button: needs an addon with streams; otherwise it says so instead of doing nothing. */
    fun play() {
        if (externalApiEnabled) {
            when (t.kind) {
                Kind.MOVIE -> if (openExternalMovie()) return
                Kind.SERIES -> {
                    val firstEpisode = episodes.firstOrNull()
                    if (firstEpisode != null && openExternalEpisode(firstEpisode)) return
                    if (firstEpisode == null) {
                        Toast.makeText(ctx, "Episode list is still loading", Toast.LENGTH_SHORT).show()
                        return
                    }
                }
                else -> Unit
            }
        }
        when {
            t.kind == Kind.FREE -> watchFree()
            useSeasons -> {
                val entry = animeSeasons.selected
                val first = entry?.let { e -> animeSeasons.episodesOf(e.id).firstOrNull { !it.unaired } }
                if (entry != null && first != null) playSeasonEpisode(entry, first)
                else Toast.makeText(ctx, if (animeSeasons.phase == AnimeSeasonsState.Phase.LOADING) "Episodes are still loading" else "No episodes have aired for this season yet", Toast.LENGTH_SHORT).show()
            }
            isAnime && !canAnimeStream -> noSources = true
            !isAnime && !canStream -> noSources = true
            isAnime || isSeries -> {
                val first = episodes.firstOrNull { it.videoId.isNotBlank() }
                if (first != null) streamReq = StreamReq(streamType, first.videoId, "${t.name} · S${first.season}E${first.number}", listEpisode(first))
                else Toast.makeText(ctx, if (isAnime) "No episode IDs were returned by your anime sources" else "Episodes are still loading", Toast.LENGTH_SHORT).show()
            }
            else -> {
                if (imdb == null) Toast.makeText(ctx, "Still loading details, try again in a moment", Toast.LENGTH_SHORT).show()
                else streamReq = StreamReq(streamType, imdb, t.name)
            }
        }
    }

    // Nothing played here yet, but the AniList / MAL list says how far the viewer got: carry on at the next episode of this
    // season instead of starting it again from episode 1.
    val trackerNext: Pair<AnimeEntry, AnimeEp>? = if (progress == null && useSeasons && entry != null && entry.progress > 0 &&
        (entry.total == 0 || entry.progress < entry.total)
    ) {
        animeSeasons.selected?.let { sel ->
            val aired = animeSeasons.episodesOf(sel.id).filter { !it.unaired }
            val ep = aired.firstOrNull { it.number == entry.progress + 1 } ?: aired.lastOrNull()
            if (ep != null) sel to ep else null
        }
    } else null

    val cta = if (progress != null) Cta("Resume", Ti.Play) {
        if (t.kind == Kind.FREE) onPlay(progress.url, progress.label, PlayCtx(t, progress.videoId, progress.label))
        else if (externalApiEnabled && (t.kind == Kind.MOVIE || t.kind == Kind.SERIES)) play()
        else if (if (isAnime) !canAnimeStream else !canStream) noSources = true
        else streamReq = StreamReq(streamType, progress.videoId, progress.label, progress.episode, progress.title.takeIf { useSeasons })
    } else if (trackerNext != null) Cta("Continue · EP ${trackerNext.second.number}", Ti.Play) {
        playSeasonEpisode(trackerNext.first, trackerNext.second)
    } else Cta(if (resolving) "Loading…" else if (t.kind == Kind.FREE) "Watch free" else "Play", Ti.Play) { play() }

    // What the Play / Resume button would start, worked out the same way as the button itself. Its sources are searched in
    // the background as soon as it is known, so tapping Play finds them already there (see AppData.prefetchForDetail).
    val ctaReq: StreamReq? = when {
        t.kind == Kind.FREE -> null
        progress != null ->
            if (if (isAnime) canAnimeStream else canStream)
                StreamReq(streamType, progress.videoId, progress.label, progress.episode, progress.title.takeIf { useSeasons })
            else null
        trackerNext != null -> trackerNext.second.takeIf { canStreamId(it.videoId) }
            ?.let { ep -> StreamReq("anime", ep.videoId, t.name, ep.number, trackerNext.first.toTitle()) }
        useSeasons -> animeSeasons.selected?.let { e ->
            animeSeasons.episodesOf(e.id).firstOrNull { !it.unaired }?.takeIf { canStreamId(it.videoId) }
                ?.let { ep -> StreamReq("anime", ep.videoId, t.name, ep.number, e.toTitle()) }
        }
        isAnime && !canAnimeStream -> null
        !isAnime && !canStream -> null
        isAnime || isSeries -> episodes.firstOrNull { it.videoId.isNotBlank() }?.let { StreamReq(streamType, it.videoId, t.name, listEpisode(it)) }
        else -> imdb?.let { StreamReq(streamType, it, t.name) }
    }
    LaunchedEffect(ctaReq?.type, ctaReq?.id, ctaReq?.episode, externalApiEnabled) {
        if (!externalApiEnabled) ctaReq?.let { data.prefetchFor(it, t) }
    }

    // Opened from a "Continue watching" card: start playing by itself once the episode to resume is known.
    val resumeReadyNow = progress != null || t.kind == Kind.FREE || trackerNext != null ||
        (!useSeasons && (episodes.isNotEmpty() || (!isSeries && !isAnime && imdb != null))) ||
        (useSeasons && animeSeasons.phase != AnimeSeasonsState.Phase.LOADING)
    val resumeReady by androidx.compose.runtime.rememberUpdatedState(resumeReadyNow)
    val latestCta by androidx.compose.runtime.rememberUpdatedState(cta)
    LaunchedEffect(autoResume) {
        if (!autoResume) return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(12_000) { androidx.compose.runtime.snapshotFlow { resumeReady }.first { it } }
        delay(250) // let the late-arriving tracker / progress data settle so the right episode is picked
        latestCta.onClick()
    }

    Box(Modifier.fillMaxSize().background(cs.background)) {
        Column(Modifier.fillMaxSize().blurSource(LocalHaze.current).nestedScroll(stretch.nestedScrollConnection).verticalScroll(scroll)) {
            if (externalPlayerUrl != null) {
                Column(Modifier.fillMaxWidth().background(Color.Black).padding(bottom = 10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            externalPlayerTitle,
                            Modifier.weight(1f),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "✕ Close",
                            Modifier.clip(RoundedCornerShape(20.dp)).clickable { externalPlayerUrl = null }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    ExternalInlinePlayer(
                        url = externalPlayerUrl!!,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth()
                    .heroStretchHeight(heroH) { stretch.stretchPx }
                    .graphicsLayer { clip = true }
            ) {
                // The card's poster is already in memory: show it at once and cross-fade to the backdrop, so the page
                // never opens on an empty box.
                val heroModel = remember(t.key) {
                    coil.request.ImageRequest.Builder(ctx).data(t.backdrop ?: t.poster)
                        .placeholderMemoryCacheKey(t.poster).crossfade(300).build()
                }
                AsyncImage(
                    model = heroModel, contentDescription = t.name,
                    contentScale = ContentScale.Crop,
                    alignment = if (t.backdrop != null) Alignment.Center else Alignment.TopCenter,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(heroH)
                        .heroStretchZoom { stretch.stretchPx }
                        .graphicsLayer {
                            translationY = scroll.value * 0.5f
                            scaleX = 1.05f; scaleY = 1.05f
                        }
                )
                if (trailerId != null && trailerReady) {
                    // Leaving the page (back, or the player opening on top) hides the video in the same frame and lets the
                    // still backdrop do the exit animation. A live TextureView / WebView doesn't follow the screen's
                    // slide + fade (it lags, flashes black or stays opaque), which is what made "back" look broken.
                    val trailerAlpha = remember(trailerId) { androidx.compose.animation.core.Animatable(0f) }
                    val showTrailer = trailerPlaying && barProgress < 0.6f && routeActive
                    LaunchedEffect(showTrailer, routeActive) {
                        when {
                            showTrailer -> trailerAlpha.animateTo(1f, tween(700))
                            !routeActive -> trailerAlpha.snapTo(0f)
                            else -> trailerAlpha.animateTo(0f, tween(700))
                        }
                    }
                    val trailerVisible by remember(trailerAlpha) { derivedStateOf { trailerAlpha.value > 0.001f } }
                    Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(heroH)
                            .heroStretchZoom { stretch.stretchPx }
                            .graphicsLayer { translationY = scroll.value * 0.5f; alpha = trailerAlpha.value; clip = true },
                        contentAlignment = Alignment.Center
                    ) {
                        TrailerSurface(
                            trailerId, trailerMuted, play = barProgress < 0.6f && routeActive,
                            modifier = Modifier.requiredWidth(heroH * 16f / 9f).requiredHeight(heroH),
                            visible = routeActive && trailerVisible,
                            onEnded = { trailerPlaying = false }
                        ) { trailerPlaying = true }
                    }
                }
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(140.dp)
                        .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent))
                )
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.6f)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.3f to cs.background.copy(alpha = 0.16f),
                                0.55f to cs.background.copy(alpha = 0.6f),
                                0.8f to cs.background.copy(alpha = 0.92f),
                                1f to cs.background
                            )
                        )
                )
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            listOf(kindLabel(t.kind), t.extra).filter { it.isNotBlank() }.joinToString("  ·  ").uppercase(),
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.sp), fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (logo != null) {
                            AsyncImage(
                                model = logo, contentDescription = t.name,
                                contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                                modifier = Modifier.padding(top = 8.dp).height(96.dp).widthIn(max = 240.dp)
                            )
                        } else Text(
                            t.name, Modifier.padding(top = 6.dp), color = Color.White,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp,
                                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 3f), 16f)
                            ),
                            fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            Modifier.padding(top = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rememberShownRating(t)?.let { r ->
                                if (r.imdb) ImdbBadge(r.value, Modifier.padding(end = 4.dp)) else RatingPill(r.value)
                            }
                            val glassBg = Color.White.copy(alpha = 0.12f)
                            if (t.year.isNotBlank()) InfoPill(t.year, glassBg, Color.White.copy(alpha = 0.9f))
                            detail?.runtime?.takeIf { it.isNotBlank() }?.let { InfoPill(it, glassBg, Color.White.copy(alpha = 0.9f)) }
                            StatusPill(detail?.status?.takeIf { it.isNotBlank() } ?: t.status)
                        }
                    }
                    if (t.backdrop != null && t.poster != null) {
                        Box(
                            Modifier.padding(start = 16.dp).width(96.dp).aspectRatio(2f / 3f)
                                .shadow(22.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black, spotColor = Color.Black)
                                .clip(RoundedCornerShape(16.dp))
                                .background(cs.surfaceContainerHigh)
                                .border(0.75.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                        ) {
                            AsyncImage(
                                model = t.poster, contentDescription = t.name,
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            Column(Modifier.padding(horizontal = 20.dp)) {
                val myStatus = data.statusOf(t)
                val watchAction = DetailAction(
                    myStatus?.let { "My list: ${it.label}" } ?: "Add to my list",
                    myStatus?.let { listStatusIcon(it) } ?: Ti.Plus, saved
                ) { data.listTarget = t }
                val trackAction = if (isAnime) DetailAction(
                    if (entry != null) "On your list: ${entry.status.label}" else "Add to AniList / MyAnimeList",
                    Ti.ListCheck, entry != null
                ) { data.trackTarget = t } else null
                DetailActionRow(cta.label, cta.icon, { downloading = false; cta.onClick() }, listOfNotNull(trackAction, watchAction), Modifier.padding(top = 6.dp).tvInitialFocus())
                if (entry != null) {
                    var bumping by remember { mutableStateOf(false) }
                    val canBump = entry.status != ListStatus.COMPLETED && entry.status != ListStatus.DROPPED &&
                        (entry.total == 0 || entry.progress < entry.total)
                    Column(
                        Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                            .background(cs.surfaceContainer).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.status.label.uppercase(), color = cs.primary,
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black
                                )
                                Text(
                                    buildString {
                                        append("Episode ${entry.progress}")
                                        if (entry.total > 0) append(" of ${entry.total}")
                                        if (entry.score > 0) append("   •   ★ ${"%.1f".format(entry.score).removeSuffix(".0")}")
                                    },
                                    Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (canBump) FlixChip(if (bumping) "…" else "+1 episode", true, {
                                if (!bumping) scope.launch {
                                    bumping = true
                                    val np = entry.progress + 1
                                    val st = when {
                                        entry.total > 0 && np >= entry.total -> ListStatus.COMPLETED
                                        entry.status == ListStatus.PLANNING || entry.status == ListStatus.PAUSED -> ListStatus.WATCHING
                                        else -> entry.status
                                    }
                                    val r = data.saveTrack(t, st, np, entry.score)
                                    Toast.makeText(ctx, r.message, Toast.LENGTH_SHORT).show()
                                    bumping = false
                                }
                            })
                        }
                        if (entry.total > 0) Box(
                            Modifier.padding(top = 12.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                                .background(cs.onSurface.copy(alpha = 0.12f))
                        ) {
                            Box(Modifier.fillMaxWidth(entry.fraction.coerceAtLeast(0.02f)).height(6.dp).background(cs.primary))
                        }
                    }
                }
                BouncyButton(
                    if (downloading) "Cancel download" else "Download", Ti.Download,
                    {
                        if (downloading) downloading = false
                        else {
                            downloading = true
                            if (isSeries || isAnime) Toast.makeText(ctx, "Tap an episode to download it", Toast.LENGTH_LONG).show()
                            else play()
                        }
                    },
                    Modifier.fillMaxWidth().padding(top = 10.dp), filled = false
                )
                if (progress != null && (t.kind == Kind.FREE || canWatchMovie)) {
                    BouncyButton(
                        "Play from start", Ti.Play,
                        {
                            downloading = false
                            if (t.kind == Kind.FREE) watchFree()
                            else if (externalApiEnabled && t.kind == Kind.MOVIE) openExternalMovie()
                            else imdb?.let { streamReq = StreamReq(streamType, it, t.name) }
                        },
                        Modifier.fillMaxWidth().padding(top = 10.dp), filled = false
                    )
                }



                detail?.tagline?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        "“$it”", Modifier.padding(top = 20.dp), color = cs.tertiary,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                    )
                }
                if (t.overview.isNotBlank()) {
                    var expanded by remember(t.key) { mutableStateOf(false) }
                    // The rounded clip (ripple shape) used to touch the text and shave its corners: the text now sits
                    // inside padding, and the block bleeds outwards by the same amount to stay on the page margin.
                    Column(
                        Modifier.padding(top = 22.dp).bleedHorizontally(10.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { expanded = !expanded }
                            .animateContentSize(flixSpring(0.7f, 500f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            t.overview,
                            maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp), color = cs.onSurface.copy(alpha = 0.82f)
                        )
                        if (t.overview.length > 180) {
                            Text(
                                if (expanded) "Show less" else "More", Modifier.padding(top = 6.dp),
                                color = cs.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                detail?.genres?.takeIf { it.isNotEmpty() }?.let { g ->
                    FlowRow(
                        Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        g.forEach {
                            Text(
                                it, Modifier.clip(RoundedCornerShape(50)).border(0.75.dp, CardBorderColor, RoundedCornerShape(50))
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                color = cs.onSurface.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (!settled) Unit
                else if (useSeasons) AnimeSeasonsSection(animeSeasons, data, onEpisode = { e, ep -> playSeasonEpisode(e, ep) }, onOpen = onOpen)
                else if ((isSeries || isAnime) && episodes.isNotEmpty()) {
                    SectionHeader(if (isAnime) "Anime episodes · Sources" else "Episodes", Modifier.padding(top = 30.dp, bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(seasons) { n -> FlixChip(if (n == 0) "Specials" else "Season $n", n == season, { season = n }) }
                    }
                    var compact by remember { mutableStateOf(compactEpisodes(ctx)) }
                    FlixChip(if (compact) "List view" else "Compact view", compact, { compact = !compact; saveCompactEpisodes(ctx, compact) }, Modifier.padding(top = 10.dp))
                    if (compact) EpisodeGrid(episodes.map { it.number }) { n ->
                        val e = episodes.firstOrNull { it.number == n } ?: return@EpisodeGrid
                        if (openExternalEpisode(e)) Unit
                        else if (if (isAnime) !canAnimeStream else !canStream) noSources = true
                        else if (e.videoId.isBlank()) Toast.makeText(ctx, "No IMDb id for this series", Toast.LENGTH_SHORT).show()
                        else streamReq = StreamReq(streamType, e.videoId, "${t.name} · S${e.season}E${e.number}", listEpisode(e))
                    }
                    else Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        episodes.forEach { e ->
                            SeriesEpisodeRow(e, t.backdrop ?: t.poster) {
                                if (openExternalEpisode(e)) Unit
                                else if (if (isAnime) !canAnimeStream else !canStream) noSources = true
                                else if (e.videoId.isBlank()) Toast.makeText(ctx, "No IMDb id for this series", Toast.LENGTH_SHORT).show()
                                else streamReq = StreamReq(streamType, e.videoId, "${t.name} · S${e.season}E${e.number}", listEpisode(e))
                            }
                        }
                    }
                }

                detail?.videos?.takeIf { it.isNotEmpty() }?.let { vids ->
                    SectionHeader("Trailers", Modifier.padding(top = 30.dp, bottom = 12.dp))
                    Column(Modifier.layout { m, c ->
                        val pad = 20.dp.roundToPx()
                        val p = m.measure(c.copy(maxWidth = c.maxWidth + pad * 2))
                        layout(c.maxWidth, p.height) { p.place(-pad, 0) }
                    }) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
                            items(vids, key = { it.ytId }) { v ->
                                Column(Modifier.width(236.dp).slideInOnAppear().bounceClick(Haptic.CLICK) { open(v.url) }) {
                                    Box(
                                        Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh),
                                        Alignment.Center
                                    ) {
                                        AsyncImage(v.thumbnail, v.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                                            Icon(Ti.Play, "Play trailer", Modifier.size(24.dp), tint = Color.White)
                                        }
                                    }
                                    Text(
                                        v.name, Modifier.padding(top = 8.dp, start = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                                    )
                                    Text(v.type, Modifier.padding(start = 2.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                val directors = if (isAnime) credits?.directors.orEmpty() else detail?.directors.orEmpty().map { it.ref }
                if (directors.isNotEmpty()) {
                    SectionHeader(if (isAnime) "Director" else detail?.directorLabel?.replace("Directed by", "Director") ?: "Director", Modifier.padding(top = 30.dp, bottom = 12.dp))
                    Column(Modifier.layout { m, c ->
                        val pad = 20.dp.roundToPx()
                        val p = m.measure(c.copy(maxWidth = c.maxWidth + pad * 2))
                        layout(c.maxWidth, p.height) { p.place(-pad, 0) }
                    }) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
                            items(directors, key = { it.id.ifBlank { it.name } }) { member ->
                                val bg = cs.onSurface.copy(alpha = 0.08f)
                                val fg = cs.onSurface.copy(alpha = 0.8f)
                                Column(
                                    Modifier.width(90.dp).clip(RoundedCornerShape(16.dp))
                                        .bounceClick { person(member) }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(Modifier.size(78.dp).clip(CircleShape).background(bg), Alignment.Center) {
                                        Text(
                                            member.name.split(" ").filter { it.isNotBlank() }.take(2)
                                                .joinToString("") { it.first().uppercase() },
                                            color = fg, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black
                                        )
                                        if (member.photo != null) AsyncImage(
                                            model = member.photo, contentDescription = member.name,
                                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Text(
                                        member.name, Modifier.padding(top = 8.dp), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center, color = cs.onSurface,
                                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        if (isAnime) "Director" else detail?.directorLabel ?: "Director", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center, color = cs.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }

                detail?.cast?.takeIf { it.isNotEmpty() }?.let { cast ->
                    SectionHeader("Cast", Modifier.padding(top = 30.dp, bottom = 12.dp))
                    val tones = listOf(
                        cs.primaryContainer to cs.onPrimaryContainer,
                        cs.secondaryContainer to cs.onSecondaryContainer,
                        cs.tertiaryContainer to cs.onTertiaryContainer
                    )
                    Column(Modifier.layout { m, c ->
                        // let the row bleed to the screen edges despite the 20dp page padding
                        val pad = 20.dp.roundToPx()
                        val p = m.measure(c.copy(maxWidth = c.maxWidth + pad * 2))
                        layout(c.maxWidth, p.height) { p.place(-pad, 0) }
                    }) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
                            itemsIndexed(cast) { i, member ->
                                val bg = cs.onSurface.copy(alpha = 0.08f)
                                val fg = cs.onSurface.copy(alpha = 0.8f)
                                Column(
                                    Modifier.width(90.dp).clip(RoundedCornerShape(16.dp))
                                        .bounceClick { person(member.ref) }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(Modifier.size(78.dp).clip(CircleShape).background(bg), Alignment.Center) {
                                        Text(
                                            member.name.split(" ").filter { it.isNotBlank() }.take(2)
                                                .joinToString("") { it.first().uppercase() },
                                            color = fg, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black
                                        )
                                        if (member.photo != null) AsyncImage(
                                            model = member.photo, contentDescription = member.name,
                                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Text(
                                        member.name, Modifier.padding(top = 8.dp), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center, color = cs.onSurface,
                                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        member.role.ifBlank { " " }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center, color = cs.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }

                credits?.characters?.takeIf { it.isNotEmpty() }?.let { chars -> CharactersSection(chars) { person(it) } }

                detail?.relations?.takeIf { it.isNotEmpty() }?.let { rel ->
                    SectionHeader("Relations", Modifier.padding(top = 30.dp, bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(rel.distinctBy { it.second.key }, key = { it.second.key }) { (label, title) ->
                            Column(Modifier.width(112.dp).bounceClick { onOpen(title) }) {
                                AsyncImage(
                                    title.poster, title.name,
                                    Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh),
                                    contentScale = ContentScale.Crop
                                )
                                Text(title.name, Modifier.padding(top = 8.dp), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                                Text(label, color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                detail?.similar?.takeIf { it.isNotEmpty() }?.let { sim ->
                    Column(Modifier.layout { m, c ->
                        // let the row bleed to the screen edges despite the 20dp page padding
                        val pad = 20.dp.roundToPx()
                        val p = m.measure(c.copy(maxWidth = c.maxWidth + pad * 2))
                        layout(c.maxWidth, p.height) { p.place(-pad, 0) }
                    }) {
                        SectionRow(
                            "More like this", sim, onOpen,
                            isSaved = { data.isWatched(it) }, onToggle = { data.toggleWatch(it) }
                        )
                    }
                }
                val rows = buildList {
                    detail?.info?.let { addAll(it) }
                    if (detail?.info.isNullOrEmpty()) {
                        if (t.year.isNotBlank()) add("Year" to t.year)
                        (detail?.status?.takeIf { it.isNotBlank() } ?: t.status).takeIf { it.isNotBlank() }?.let { add("Status" to it) }
                        detail?.runtime?.takeIf { it.isNotBlank() }?.let { add("Runtime" to it) }
                    }
                    shownRating?.let { add((if (it.imdb) "IMDb rating" else "Rating") to "★ ${"%.1f".format(it.value)}") }
                    detail?.genres?.takeIf { it.isNotEmpty() }?.let { add("Genres" to it.joinToString(", ")) }
                }.distinctBy { it.first }
                if (rows.isNotEmpty()) {
                    SectionHeader("Details", Modifier.padding(top = 30.dp, bottom = 12.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainerHigh.copy(alpha = 0.48f)).border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), RoundedCornerShape(22.dp))) {
                        rows.forEachIndexed { i, (label, value) ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.Top) {
                                Text(label, Modifier.width(112.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    value, Modifier.weight(1f), color = cs.onSurface, textAlign = TextAlign.End,
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (i < rows.lastIndex) Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(cs.outlineVariant.copy(alpha = 0.35f)))
                        }
                    }
                }
                Box(Modifier.height(48.dp + LocalMiniInset.current))
            }
        }

        streamReq?.let { req ->
            // Auto-resolve picks the stream itself, except when saving for offline (that needs a hand-picked direct file).
            StreamPickerSheet(data, req, req.title ?: t, onClose = { streamReq = null; downloading = false }, auto = data.autoResolve && !downloading) { st, extraSubs, lang ->
                streamReq = null
                if (downloading) {
                    downloading = false
                    if (st.torrent || st.external) Toast.makeText(ctx, "This source can't be downloaded. Pick a direct or HLS one.", Toast.LENGTH_LONG).show()
                    else DownloadStore.start(
                        ctx, PlayCtx(req.title ?: t, req.id, req.label, st.headers, req.episode, (st.subtitles + extraSubs).distinctBy { it.url }),
                        st.url
                    )
                }
                else if (st.external) open(st.url) else onPlay(
                    st.url, req.label,
                    PlayCtx(
                        req.title ?: t, req.id, req.label, st.headers, req.episode, (st.subtitles + extraSubs).distinctBy { it.url }, st.fileIdx,
                        streamType = req.type, source = st.addon,
                        // The next-best streams from this search: playback moves on to them if this one dies or stalls.
                        alternates = data.alternatesFor(req.type, req.id, req.episode, st, lang, (req.title ?: t).name, t.kind == Kind.ANIME),
                        language = lang.code
                    )
                )
            }
        }
        if (noSources) NoSourcesDialog(onClose = { noSources = false }, onSources = { noSources = false; onSources() })

        // Buffering cover: the page appears only once the title's data is in, so it never shows a half-filled card.
        androidx.compose.animation.AnimatedVisibility(
            visible = !loaded, modifier = Modifier.fillMaxSize(),
            enter = androidx.compose.animation.EnterTransition.None,
            exit = androidx.compose.animation.fadeOut(tween(260))
        ) {
            Box(
                Modifier.fillMaxSize().background(cs.background)
                    .pointerInput(Unit) { detectTapGestures { } },
                Alignment.Center
            ) { Loading() }
        }

        ProgressiveBlurEdge(top = true, height = 120.dp, modifier = Modifier.align(Alignment.TopCenter), alpha = { barProgress })
        // Floating header: glass buttons over the artwork, turns into a solid app bar (with the title) once scrolled.
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth()
                .statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = barProgress)
            Text(
                t.name, Modifier.weight(1f).padding(horizontal = 12.dp).graphicsLayer { alpha = barProgress },
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurface,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
            )
            if (trailerPlaying) {
                GlassIconButton(
                    if (trailerMuted) Ti.VolumeOff else Ti.VolumeOn, if (trailerMuted) "Unmute trailer" else "Mute trailer",
                    { trailerMuted = !trailerMuted }, solid = barProgress
                )
                Spacer(Modifier.width(8.dp))
            }
            GlassIconButton(Ti.Share, "Share", { share() }, solid = barProgress)
        }
    }
}

@Composable
private fun NoSourcesDialog(onClose: () -> Unit, onSources: () -> Unit) {
    FlixDialog(
        onClose,
        title = "No sources yet",
        subtitle = "Add a Stremio or Nuvio addon, or install CloudStream plugins, to play this title.",
        actions = {
            DialogButton("Not now", onClose)
            DialogButton("Add sources", onSources, primary = true)
        }
    )
}

/** [title] overrides the page's title when the episode belongs to another entry (an anime season). */
data class StreamReq(val type: String, val id: String, val label: String, val episode: Int = 0, val title: Title? = null)

/** Widens a block by [h] on both sides (it may draw outside its parent's padding) without moving its neighbours. */
private fun Modifier.bleedHorizontally(h: androidx.compose.ui.unit.Dp): Modifier = layout { measurable, constraints ->
    val px = h.roundToPx()
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + px * 2))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-px, 0) }
}


/** Embedded external player: portrait stays in the detail page; video fullscreen is handled separately. */
@Composable
private fun ExternalInlinePlayer(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val webView = remember(url) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?
                ): Boolean = request?.url?.scheme != "https"
            }
            webChromeClient = object : WebChromeClient() {
                private var fullscreenDialog: Dialog? = null
                private var fullscreenCallback: CustomViewCallback? = null

                override fun onShowCustomView(view: android.view.View?, callback: CustomViewCallback?) {
                    if (view == null || fullscreenDialog != null) {
                        callback?.onCustomViewHidden()
                        return
                    }
                    val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                    dialog.setContentView(view)
                    dialog.setOnDismissListener {
                        fullscreenCallback?.onCustomViewHidden()
                        fullscreenCallback = null
                        fullscreenDialog = null
                    }
                    fullscreenCallback = callback
                    fullscreenDialog = dialog
                    dialog.show()
                }

                override fun onHideCustomView() {
                    fullscreenDialog?.dismiss()
                    fullscreenDialog = null
                }
            }
        }
    }

    androidx.compose.runtime.DisposableEffect(webView) {
        webView.loadUrl(url)
        onDispose {
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
            CookieManager.getInstance().flush()
        }
    }

    AndroidView(
        factory = { webView },
        modifier = modifier,
        update = { }
    )
}
