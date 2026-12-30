@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.systemBars
import com.raman.coverflix.data.SkipKind
import com.raman.coverflix.data.SkipSegment
import com.raman.coverflix.data.SkipTimes
import com.raman.coverflix.data.softCall
import android.app.Activity
import android.app.PictureInPictureParams
import android.util.Rational
import android.media.audiofx.LoudnessEnhancer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import com.raman.coverflix.data.PlaybackSession
import com.raman.coverflix.data.Kind
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.unit.Dp
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.CueGroup
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.raman.coverflix.cs.TorrentState
import com.raman.coverflix.cs.TorrentStreamer
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.SourceHealth
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.StreamLang
import com.raman.coverflix.data.SubtitleTrack
import com.raman.coverflix.data.OpenSubtitles
import com.raman.coverflix.data.OsSubtitle
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import com.raman.coverflix.data.Title
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class Playing(val url: String, val ctx: PlayCtx?)

private enum class Panel { NONE, SPEED, AUDIO, SUBTITLES, SUBSTYLE, CUSTOMIZE, OPENSUBS, SOURCES, EXTERNAL, SLEEP, MORE }

private enum class Fit(val label: String, val mode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

private data class Hud(val icon: ImageVector, val text: String, val fraction: Float? = null)

/** How long before an episode ends the next one's sources are searched (well inside the stream cache's lifetime). */
private const val NEXT_WARM_LEAD_MS = 4 * 60_000L

/** Details page: search the sources of what Play / Resume would start, in the background, as the page opens. */
internal fun AppData.prefetchFor(req: StreamReq, title: Title) = prefetchForDetail(req.type, req.id, req.title ?: title, req.episode)

private val SpeedChoices = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

/** Entry point. Magnet links are first turned into a local stream URL by the torrent streamer, then played normally. */
@Composable
internal fun PlayerScreen(session: WatchSession, data: AppData, onBack: () -> Unit) {
    val url = session.url
    val title = session.title
    val ctx = session.ctx
    val startAt = session.startAt
    val context = LocalContext.current
    var cur by remember(url, ctx) { mutableStateOf(Playing(url, ctx)) }
    SideEffect { session.nowUrl = cur.url; session.now = cur.ctx }
    // Whatever is on screen is the "session" to come back to if the app is killed in the background.
    LaunchedEffect(cur) { PlaybackSession.save(context.applicationContext, cur.url, title, cur.ctx, if (cur.url == url) startAt else 0L) }
    // The next-best streams from the search that found this one. Failover walks this list, best first.
    val queue = remember(url, ctx) { ctx?.alternates.orEmpty().toMutableList() }
    val switchTo: (Stream, List<SubtitleTrack>) -> Unit = { st, extra ->
        val c = cur.ctx
        if (st.external) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(st.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else if (c != null) {
            queue.removeAll { it.url == st.url }
            cur = Playing(
                st.url, c.copy(headers = st.headers, subtitles = (st.subtitles + extra).distinctBy { it.url }, fileIdx = st.fileIdx, source = st.addon)
            )
        }
    }
    /**
     * The stream in front of the viewer can't start, died, or keeps stalling: remember that (so the ranker and the next
     * search avoid it) and move to the next-best one. Returns false when there is nothing left to move to.
     */
    val failover: (String) -> Boolean = failover@{ why ->
        val c = cur.ctx
        if (c != null) {
            SourceHealth.recordPlayback(c.source, false)
            SourceHealth.markBadUrl(cur.url)
        }
        val next = if (c != null && data.autoFailover) queue.firstOrNull { it.url != cur.url } else null
        if (next == null || c == null) return@failover false
        queue.remove(next)
        Toast.makeText(context, "That stream $why. Trying ${next.addon}…", Toast.LENGTH_SHORT).show()
        cur = Playing(
            next.url,
            c.copy(headers = next.headers, subtitles = (c.subtitles + next.subtitles).distinctBy { it.url }, fileIdx = next.fileIdx, source = next.addon)
        )
        true
    }
    val episodes = rememberPlayerEpisodes(cur.ctx, data)
    SideEffect { session.episodes = episodes }
    var pending by remember(url, ctx) { mutableStateOf<StreamReq?>(null) }
    val episodeScope = rememberCoroutineScope()
    var sameSourceJob by remember(url, ctx) { mutableStateOf<Job?>(null) }
    /** The picker for [req]. It is a full-screen dialog, so a mini player is brought back up for it. */
    val openPicker: (StreamReq) -> Unit = { req ->
        if (session.mode == WatchMode.MINI) session.mode = WatchMode.INLINE
        pending = req
    }
    /**
     * Another episode of the show that's playing: stay on the source (server) the viewer is watching it on, with no
     * picker in between. Only if that source has nothing playable for the episode does the usual picker / Auto-resolve
     * come up.
     */
    val playEpisode: (PlayerEpisode) -> Unit = playEpisode@{ ep ->
        val req = ep.request
        val c = cur.ctx
        val showTitle = req.title ?: c?.title
        if (c == null || showTitle == null || c.source.isBlank() || c.streamType.isBlank() ||
            c.title.src.startsWith(CS_SRC)
        ) { openPicker(req); return@playEpisode }
        if (sameSourceJob?.isActive == true) return@playEpisode
        val source = c.source
        val wasTorrent = cur.url.startsWith("magnet:", true)
        sameSourceJob = episodeScope.launch {
            val lang = StreamLang.of(c.language)
            val anime = showTitle.kind == Kind.ANIME
            val subs = async { withTimeoutOrNull(3_000) { runCatching { data.subtitlesFor(req.type, req.id) }.getOrNull() }.orEmpty() }
            val st = data.resolveFromSource(req.type, req.id, showTitle, req.episode, source, lang, anime, allowTorrent = wasTorrent)
            if (st == null) {
                subs.cancel()
                Toast.makeText(context, "$source has no stream for ${req.label}. Pick another source.", Toast.LENGTH_SHORT).show()
                openPicker(req)
                return@launch
            }
            // Failover still works on the new episode: same source's other links first, then everything else.
            val alternates = data.alternatesFor(req.type, req.id, req.episode, st, lang, showTitle.name, anime)
                .sortedByDescending { it.addon == source }
            queue.clear()
            queue.addAll(alternates)
            cur = Playing(
                st.url,
                PlayCtx(
                    showTitle, req.id, req.label, st.headers, req.episode, (st.subtitles + subs.await()).distinctBy { it.url }, st.fileIdx,
                    streamType = req.type, source = st.addon, alternates = alternates, language = c.language
                )
            )
        }
    }
    /** Search the next episode's sources while this one plays, so moving on is instant. */
    val warmEpisode: (PlayerEpisode) -> Unit = { ep ->
        val showTitle = ep.request.title ?: cur.ctx?.title
        // A source's own episode id means nothing to the other sources.
        if (showTitle?.src?.startsWith(CS_SRC) != true) data.warmStreams(ep.request.type, ep.request.id, showTitle, ep.request.episode)
    }
    // The watch page asked for another episode.
    LaunchedEffect(session.episodeRequest) {
        val r = session.episodeRequest
        if (r != null) { pending = r.request; session.episodeRequest = null }
    }
    key(cur) {
        val start = if (cur.url == url) startAt else 0L
        if (cur.url.startsWith("magnet:", true)) TorrentGate(cur.url, title, cur.ctx, data, onBack, switchTo, failover, episodes, playEpisode, start, session, warmEpisode)
        else ExoPlayback(cur.url, title, cur.ctx, data, onBack, switchTo, failover, episodes, playEpisode, start, session, warmEpisode)
    }
    pending?.let { req ->
        val showTitle = req.title ?: cur.ctx?.title ?: return@let
        if (showTitle.src.startsWith(CS_SRC)) SourceEpisodeSwitch(req, showTitle, onClose = { pending = null }) { links ->
            pending = null
            val st = links.first()
            queue.clear()
            queue.addAll(links.drop(1))
            cur = Playing(
                st.url,
                PlayCtx(
                    showTitle, req.id, req.label, st.headers, req.episode, st.subtitles, st.fileIdx,
                    streamType = req.type, source = st.addon, alternates = links.drop(1)
                )
            )
        }
        else StreamPickerSheet(data, req, showTitle, onClose = { pending = null }, auto = data.autoResolve,
            preset = cur.ctx?.let { StreamLang.of(it.language) }) { st, extraSubs, lang ->
            pending = null
            if (st.external) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(st.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            } else {
                val alternates = data.alternatesFor(req.type, req.id, req.episode, st, lang, showTitle.name, showTitle.kind == Kind.ANIME)
                queue.clear()
                queue.addAll(alternates)
                cur = Playing(
                    st.url,
                    PlayCtx(
                        showTitle, req.id, req.label, st.headers, req.episode, (st.subtitles + extraSubs).distinctBy { it.url }, st.fileIdx,
                        streamType = req.type, source = st.addon, alternates = alternates, language = lang.code
                    )
                )
            }
        }
    }
}

@Composable
private fun TorrentGate(
    magnet: String, title: String, ctx: PlayCtx?, data: AppData, onBack: () -> Unit,
    onSwitch: (Stream, List<SubtitleTrack>) -> Unit, onFailover: (String) -> Boolean,
    episodes: PlayerEpisodes, onEpisode: (PlayerEpisode) -> Unit, startAt: Long, session: WatchSession,
    onWarmEpisode: (PlayerEpisode) -> Unit = {}
) {
    val context = LocalContext.current
    var local by remember(magnet) { mutableStateOf<String?>(null) }
    var failure by remember(magnet) { mutableStateOf<String?>(null) }
    var state by remember(magnet) { mutableStateOf(TorrentState("finding")) }
    var attempt by remember(magnet) { mutableIntStateOf(0) }
    var sources by remember { mutableStateOf(false) }
    LaunchedEffect(magnet, attempt) {
        failure = null
        runCatching { TorrentStreamer.start(context, magnet, ctx?.fileIdx) { state = it } }
            .onSuccess { local = it }
            .onFailure {
                if (it !is kotlinx.coroutines.CancellationException) {
                    failure = it.message ?: "Couldn’t start this torrent"
                    // No peers / not enough seeders: don't make the viewer press a button, move on to the next stream.
                    onFailover("couldn’t find enough peers")
                }
            }
    }
    // The downloaded pieces are removed again as soon as the player is left.
    DisposableEffect(magnet) { onDispose { TorrentStreamer.stop() } }
    BackHandler(enabled = sources) { sources = false }
    val url = local
    if (url != null) {
        ExoPlayback(url, title, ctx, data, onBack, onSwitch, onFailover, episodes, onEpisode, startAt, session, onWarmEpisode)
        return
    }
    val canSwitch = ctx != null && ctx.streamType.isNotBlank() && !ctx.title.src.startsWith(CS_SRC)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlayerLoading(
            ctx, title,
            status = when {
                failure != null -> "Can’t play this torrent"
                state.stage == "finding" -> "Finding peers…"
                else -> "Buffering ${(state.progress * 100).toInt()}%"
            },
            detail = when {
                failure != null -> failure
                state.stage != "finding" -> "${state.peers} peers · ${"%.1f".format(state.speedBps / 1_000_000.0)} MB/s"
                else -> null
            },
            spinning = failure == null, onBack = onBack
        ) {
            if (failure != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BouncyButton("Retry", null, { attempt++ })
                    if (canSwitch) BouncyButton("Other source", Ti.Server, { sources = true }, filled = false)
                }
            }
        }
        if (ctx != null && canSwitch) {
            PlayerSheet(sources, { sources = false }) {
                StreamPickerContent(
                    data, StreamReq(ctx.streamType, ctx.videoId, ctx.label, ctx.episode), ctx.title,
                    { st, subs -> sources = false; onSwitch(st, subs) }, Modifier.fillMaxWidth().weight(1f), onClose = { sources = false }, currentUrl = magnet,
                    lang = StreamLang.of(ctx.language)
                )
            }
        }
    }
}

/** Backdrop + spinner shown until the first frame is ready. Same look for torrents and normal streams. */
@Composable
private fun PlayerLoading(
    ctx: PlayCtx?, title: String, status: String, detail: String?, spinning: Boolean, onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val art = ctx?.title?.backdrop ?: ctx?.title?.poster
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val tiny = maxWidth < 220.dp          // the mini bar's video slot
        val compact = maxWidth < 480.dp || maxHeight < 260.dp // the watch page: the title sits below the video already
        if (art != null) AsyncImage(
            art, null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.34f }, contentScale = ContentScale.Crop
        )
        if (tiny) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { FlixSpinner(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
            Column(Modifier.align(Alignment.Center).padding(if (compact) 12.dp else 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (spinning) FlixSpinner(Modifier.size(if (compact) 38.dp else 52.dp), color = Color.White, strokeWidth = 3.5.dp)
                Text(status, Modifier.padding(top = if (compact) 8.dp else 16.dp), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                if (detail != null) Text(detail, Modifier.padding(top = 4.dp), color = Color(0xB3FFFFFF), style = MaterialTheme.typography.labelMedium)
                Box(Modifier.padding(top = 18.dp)) { actions() }
            }
            if (!compact) Column(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 26.dp, end = 28.dp)) {
                Text(
                    ctx?.title?.name ?: title, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                subLabel(ctx)?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium) }
            }
            Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) {
                GlassIconButton(Ti.ArrowLeft, "Back", onBack)
            }
        }
    }
}

/** "S1E2" under the title when the label is "Title · S1E2"; null when there is nothing extra to say. */
private fun subLabel(ctx: PlayCtx?): String? {
    if (ctx == null) return null
    val name = ctx.title.name
    return ctx.label.removePrefix("$name · ").removePrefix(name).trim().takeIf { it.isNotBlank() }
}

@Composable
private fun ExoPlayback(
    url: String, title: String, ctx: PlayCtx?, data: AppData, onBack: () -> Unit,
    onSwitch: (Stream, List<SubtitleTrack>) -> Unit, onFailover: (String) -> Boolean,
    episodes: PlayerEpisodes, onEpisode: (PlayerEpisode) -> Unit, startAt: Long, session: WatchSession,
    onWarmEpisode: (PlayerEpisode) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = context as? Activity
    val window = activity?.window
    val hapticView = androidx.compose.ui.platform.LocalView.current
    val mode = session.mode
    val fullscreen = mode == WatchMode.FULL

    var buffering by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var tick by remember { mutableIntStateOf(0) }

    // Engine: OkHttp + disk cache + tuned buffering (see PlayerEngine). Headers an addon asked for (referer, user-agent,
    // cookies…) are applied there too.
    val exo = remember(url) {
        PlayerEngine.build(context, url, ctx)
            .apply {
                val saved = if (ctx != null) DownloadStore.requestFor(context, url) else null
                val item = mediaItemFor(url, ctx)
                setMediaItem(
                    if (saved == null) item
                    else item.buildUpon().setMimeType(saved.mimeType).setStreamKeys(saved.streamKeys).build()
                )
                ctx?.let { c -> maxOf(data.savedPosition(c), startAt).takeIf { it > 0 }?.let { seekTo(it) } }
                ctx?.language?.let { StreamLang.of(it).audio }?.takeIf { it.isNotBlank() }?.let {
                    trackSelectionParameters = trackSelectionParameters.buildUpon().setPreferredAudioLanguage(it).build()
                }
                setPlaybackSpeed(PlayerPrefs.speed)
                prepare()
                // A session restored after a fresh launch waits in the mini player, paused, until the viewer presses Play.
                playWhenReady = !session.holdPaused
            }
    }

    DisposableEffect(exo) { session.player = exo; onDispose { if (session.player === exo) session.player = null } }
    val retried = remember(exo) { intArrayOf(0) }
    val counted = remember(exo) { booleanArrayOf(false) }

    // Live TV: many providers allow one connection, and refuse or stall a channel while the last one still looks open.
    val liveChannel = ctx?.title?.id?.startsWith("live:") == true
    var liveRetry by remember(exo) { mutableIntStateOf(0) }
    DisposableEffect(exo) { onDispose { if (liveChannel) dropIdleConnections() } }
    LaunchedEffect(exo, liveRetry) {
        if (!liveChannel) return@LaunchedEffect
        if (liveRetry > 0) {
            buffering = true
            exo.stop()
            dropIdleConnections()
            delay(1_000L * liveRetry.coerceAtMost(3))
            exo.seekToDefaultPosition()
            exo.prepare()
            exo.playWhenReady = !session.holdPaused
        }
        // Still nothing after 12 s: start the channel again, the way closing and reopening it would.
        delay(12_000)
        if (exo.playbackState == androidx.media3.common.Player.STATE_READY) liveRetry = 0
        else if (liveRetry < 5 && error == null) liveRetry++
    }

    // Where playback picked up, so the viewer can say "no, from the start". Shown for a few seconds as a pill.
    var resumedAt by remember(exo) { mutableLongStateOf(0L) }
    LaunchedEffect(exo) {
        val at = exo.currentPosition
        if (ctx != null && at > 30_000L) { resumedAt = at; delay(7_000); resumedAt = 0L }
    }

    // Leaving the app pauses the video (like any OTT app) and coming back picks up where it stopped. In picture-in-picture
    // the window keeps playing; closing that window stops the activity, which pauses it here.
    DisposableEffect(exo) {
        var wasPlaying = false
        val owner = (activity as? androidx.lifecycle.LifecycleOwner)
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> {
                    wasPlaying = exo.playWhenReady
                    // Remembered for the app coming back in the same process (see LiveState in App.kt).
                    session.resumePlaying = wasPlaying
                    session.lastPos = exo.currentPosition
                    exo.pause()
                    if (ctx != null) data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
                    if (exo.duration > 0) PlaybackSession.updatePos(context.applicationContext, exo.currentPosition)
                }
                Lifecycle.Event.ON_START -> if (wasPlaying && error == null) { exo.play(); wasPlaying = false }
                else -> Unit
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }

    // Picture-in-picture: the window follows the video's own shape, and starts by itself when the app is left mid-video.
    fun pipParams(autoEnter: Boolean): PictureInPictureParams {
        val vs = exo.videoSize
        val ratio = if (vs.width > 0 && vs.height > 0) (vs.width * vs.pixelWidthHeightRatio) / vs.height else 16f / 9f
        val r = ratio.coerceIn(0.45f, 2.3f)
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational((r * 1000).toInt(), 1000))
        if (android.os.Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(true)
        return b.build()
    }
    val enterPip: () -> Unit = {
        if (activity != null && !activity.isInPictureInPictureMode) {
            runCatching { activity.enterPictureInPictureMode(pipParams(false)) }
        }
    }
    var videoShape by remember(exo) { mutableIntStateOf(0) }
    LaunchedEffect(playing, videoShape, PlayerPrefs.autoPip, mode) {
        if (activity != null) runCatching { activity.setPictureInPictureParams(pipParams(playing && PlayerPrefs.autoPip && error == null && mode != WatchMode.MINI)) }
    }
    DisposableEffect(exo) {
        PipHost.enter = { if (PlayerPrefs.autoPip && exo.playWhenReady && error == null && session.mode != WatchMode.MINI) enterPip() }
        onDispose {
            PipHost.enter = null
            if (activity != null) runCatching { activity.setPictureInPictureParams(PictureInPictureParams.Builder().also { if (android.os.Build.VERSION.SDK_INT >= 31) it.setAutoEnterEnabled(false) }.build()) }
        }
    }

    // Volume boost above 100 %: dragging the volume up past the top adds gain through a LoudnessEnhancer.
    var boostLevel by remember(exo) { mutableFloatStateOf(0f) }
    val enhancer = remember(exo) { arrayOfNulls<LoudnessEnhancer>(1) }
    fun applyBoost(level: Float) {
        boostLevel = level.coerceIn(0f, 1f)
        runCatching {
            val e = enhancer[0] ?: LoudnessEnhancer(exo.audioSessionId).also { enhancer[0] = it }
            e.setTargetGain((boostLevel * 1000f).toInt()) // up to +10 dB
            e.enabled = boostLevel > 0f
        }
    }
    DisposableEffect(exo) { onDispose { runCatching { enhancer[0]?.release() }; enhancer[0] = null } }

    // Content time actually played this session (speed-adjusted): list sync only counts an episode that was really watched.
    val watchedMs = remember(exo) { longArrayOf(0L) }

    val previousEp = ctx?.let { episodes.previous(it.videoId) }
    val nextEp = ctx?.let { episodes.next(it.videoId) }
    var ended by remember(exo) { mutableStateOf(false) }
    LaunchedEffect(ended, nextEp?.request?.id) {
        // Straight on to the next episode, on the same source (see playEpisode in PlayerScreen).
        if (ended && PlayerPrefs.autoNext) nextEp?.let { onEpisode(it) }
    }
    // A few minutes before the end, search the next episode's sources in the background so it starts right away.
    LaunchedEffect(exo, nextEp?.request?.id) {
        val n = nextEp ?: return@LaunchedEffect
        while (isActive) {
            val d = exo.duration
            if (d > 0 && d != androidx.media3.common.C.TIME_UNSET && d - exo.currentPosition <= NEXT_WARM_LEAD_MS) {
                onWarmEpisode(n)
                break
            }
            delay(5_000)
        }
    }

    // The next player reads the saved position before this one is disposed, so save before switching.
    fun failoverKeepingPosition(why: String): Boolean {
        if (ctx != null) data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
        return onFailover(why)
    }

    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) ready = true
                ended = state == Player.STATE_ENDED
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (isPlaying) session.holdPaused = false
            }
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { videoShape++; session.videoHeight = videoSize.height }
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                runCatching { enhancer[0]?.release() }; enhancer[0] = null
                if (boostLevel > 0f) applyBoost(boostLevel)
            }
            override fun onTracksChanged(t: Tracks) {
                tracks = t; tick++
                // Silent video: the stream has audio, but none of it is in a format this phone can decode (AC3, DTS, TrueHD…).
                // Prefer another source over playing in silence.
                val audio = t.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                val video = t.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                fun kinds(g: List<Tracks.Group>) = g.mapNotNull { it.mediaTrackGroup.getFormat(0).sampleMimeType }.distinct().joinToString()
                if (video.isNotEmpty() && video.none { it.isSupported }) {
                    Toast.makeText(context, "No video decoder: ${kinds(video)}", Toast.LENGTH_LONG).show()
                }
                if (audio.isNotEmpty() && audio.none { it.isSupported }) {
                    Toast.makeText(context, "No audio decoder: ${kinds(audio)}", Toast.LENGTH_LONG).show()
                    failoverKeepingPosition("has no audio this phone can play")
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                // A link without ".m3u8" in it can still be an HLS playlist (or a DASH manifest): the file type was guessed
                // wrong, so the player cannot read it as a plain video. Name the other types and try again before giving up.
                val cur = exo.currentMediaItem
                val containerError = e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                val nextType = if (!containerError || cur == null) null else when (cur.localConfiguration?.mimeType) {
                    MimeTypes.APPLICATION_M3U8 -> MimeTypes.APPLICATION_MPD
                    MimeTypes.APPLICATION_MPD -> null
                    else -> MimeTypes.APPLICATION_M3U8
                }
                when {
                    // A live window moved on while we were behind: just rejoin it.
                    e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> { exo.seekToDefaultPosition(); exo.prepare() }
                    cur != null && nextType != null -> {
                        val resume = if (ctx != null) maxOf(data.savedPosition(ctx), startAt) else startAt
                        exo.setMediaItem(cur.buildUpon().setMimeType(nextType).build(), resume)
                        exo.prepare()
                        exo.playWhenReady = true
                    }
                    // A live channel that was refused or dropped is asked for again, after a pause (error codes 2xxx are network ones).
                    liveChannel && e.errorCode in 2000..2999 && liveRetry < 5 -> { buffering = true; liveRetry++ }
                    // A dropped connection / timeout deserves one more go on the same stream, resuming where it broke.
                    retried[0] < 1 && isTransient(e) -> { retried[0]++; exo.prepare(); exo.playWhenReady = true }
                    else -> {
                        buffering = false
                        // Dead link, bad codec, repeated network failure: move to the next-best stream if there is one.
                        // The server's own status number says why: 401 or 403 refused, 404 gone, 5xx their fault.
                        val status = (e.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
                        val reason = e.errorCodeName + status?.let { " ($it)" }.orEmpty()
                        if (!failoverKeepingPosition("couldn’t play ($reason)")) error = reason
                    }
                }
            }
        }
        exo.addListener(l)
        onDispose {
            // Read before release: the activity going away in a live process rebuilds this session from these.
            if (session.player === exo) {
                session.lastPos = exo.currentPosition
                val started = (activity as? androidx.lifecycle.LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true
                if (started) session.resumePlaying = exo.playWhenReady
            }
            if (ctx != null) {
                data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
                data.onEpisodePlayback(ctx, exo.currentPosition, exo.duration, watchedMs[0])
            }
            exo.removeListener(l)
            exo.release()
        }
    }

    // Save the position every 10 s so "Continue watching" survives a crash or swipe-away, and let the anime list
    // follow along (an episode is submitted once, when it is really finished).
    LaunchedEffect(exo) {
        var n = 0
        var last = SystemClock.elapsedRealtime()
        while (ctx != null) {
            delay(5_000)
            val now = SystemClock.elapsedRealtime()
            if (exo.isPlaying) {
                watchedMs[0] += ((now - last) * exo.playbackParameters.speed).toLong()
                n++
                session.lastPos = exo.currentPosition
                if (n % 2 == 0) data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
                if (exo.duration > 0) PlaybackSession.updatePos(context.applicationContext, exo.currentPosition)
                data.onEpisodePlayback(ctx, exo.currentPosition, exo.duration, watchedMs[0])
            }
            last = now
        }
    }

    // Never-started watchdog: a dead host or a stalled torrent never raises an error, it just spins. Give it a fair
    // chance (torrents need longer), then move to the next-best stream.
    LaunchedEffect(exo) {
        delay(if (url.startsWith("http://127.0.0.1")) 30_000 else 16_000)
        if (!ready && error == null) onFailover("took too long to start")
    }

    // Stall watchdog: buffering for 20 s straight mid-playback means this source can't keep up.
    LaunchedEffect(exo, buffering, ready) {
        if (buffering && ready && error == null) {
            delay(20_000)
            if (exo.playbackState == Player.STATE_BUFFERING) failoverKeepingPosition("kept buffering")
        }
    }

    // Ten seconds of real playback = this source works: it moves up the ranking next time.
    LaunchedEffect(exo, playing) {
        if (playing && !counted[0] && ctx != null && ctx.source.isNotBlank()) {
            delay(10_000)
            if (exo.isPlaying) { counted[0] = true; SourceHealth.recordPlayback(ctx.source, true) }
        }
    }

    // ── UI state ──
    var controls by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }       // bumped by every control tap: restarts the auto-hide timer
    var locked by remember { mutableStateOf(false) }
    var showUnlock by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(Panel.NONE) }
    // A subtitle downloaded from the online subtitles joins the running video: same spot, same play state, and it is switched on.
    val attachSubtitle: (SubtitleTrack) -> Unit = { t ->
        val item = exo.currentMediaItem
        if (item != null) {
            val have = item.localConfiguration?.subtitleConfigurations.orEmpty()
            if (have.none { it.uri.toString() == t.url }) {
                val pos = exo.currentPosition
                val wasPlaying = exo.playWhenReady
                val cfg = MediaItem.SubtitleConfiguration.Builder(Uri.parse(t.url))
                    .setMimeType(MimeTypes.APPLICATION_SUBRIP).setLanguage(t.lang).setLabel(t.label)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
                exo.setMediaItem(item.buildUpon().setSubtitleConfigurations(have + cfg).build(), pos)
                exo.prepare()
                exo.playWhenReady = wasPlaying
            }
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(t.lang).build()
        }
    }
    // Hand this stream to another video app: pause here, remember the spot, pass position / headers / subtitles along.
    val openExternal: (String) -> Unit = { pkg ->
        val at = exo.currentPosition
        exo.pause()
        ctx?.let { data.saveProgress(it, url, at, exo.duration) }
        ExternalPlayer.open(context, url, ctx?.label?.takeIf { it.isNotBlank() } ?: title, ctx?.headers.orEmpty(), ctx?.subtitles.orEmpty(), at, pkg)
    }
    var speed by remember { mutableFloatStateOf(PlayerPrefs.speed) }
    var boost by remember { mutableStateOf(false) }
    // Right-hand time: the video's total length by default; tapping it switches to the time remaining (and back).
    var showRemaining by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var fit by remember { mutableStateOf(Fit.entries.getOrElse(PlayerPrefs.aspect) { Fit.FIT }) }
    var browsing by remember { mutableStateOf(false) }
    val step = PlayerPrefs.seekSeconds
    val origLang = ctx?.title?.originalLang.orEmpty()
    var sleepAt by remember { mutableLongStateOf(0L) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var buf by remember { mutableLongStateOf(0L) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var hudStamp by remember { mutableIntStateOf(0) }
    var flashSide by remember { mutableIntStateOf(0) }     // -1 left, +1 right, 0 none (drives visibility)
    var flashDir by remember { mutableIntStateOf(1) }      // which way the last skip went: kept so the fade-out can't flip sides
    var flashSecs by remember { mutableIntStateOf(0) }
    var flashStamp by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(mode) {
        zoom = 1f
        if (mode == WatchMode.MINI) { controls = false; panel = Panel.NONE; browsing = false; locked = false }
        else controls = true
    }
    // The watch page's buttons (Sources, Audio, Speed…) open the same panels.
    LaunchedEffect(session.panelRequest) {
        val r = session.panelRequest ?: return@LaunchedEffect
        session.panelRequest = null
        if (r == "PIP") enterPip() else runCatching { Panel.valueOf(r) }.getOrNull()?.let { panel = it }
    }
    SideEffect { session.playing = playing; session.buffering = buffering; session.ready = ready; session.failed = error != null }

    val live = dur <= 0L
    val about = rememberPlayerAbout(ctx, data)
    SideEffect { session.about = about }
    val canDownload = ctx != null && url.startsWith("http") && !url.startsWith("http://127.0.0.1")
    val canSwitch = ctx != null && ctx.streamType.isNotBlank() && !ctx.title.src.startsWith(CS_SRC)

    fun showHud(h: Hud) { hud = h; hudStamp++ }
    fun seekToMs(ms: Long) {
        val end = if (exo.duration > 0) exo.duration else Long.MAX_VALUE
        val target = ms.coerceIn(0L, end)
        // A stream with no seek index jumps back to 0 on any seek: move to another source at that spot instead.
        if (ready && !exo.isCurrentMediaItemSeekable) {
            if (ctx != null) data.saveProgress(ctx, url, target, exo.duration)
            if (!onFailover("can’t seek")) showHud(Hud(Ti.Server, "This stream can’t seek. Try another source."))
            return
        }
        exo.seekTo(target); pos = exo.currentPosition
    }
    fun seekBy(secs: Int) {
        if (live) return
        seekToMs(exo.currentPosition + secs * 1000L)
    }
    fun applySpeed(v: Float) { speed = v; exo.setPlaybackSpeed(v) }
    fun poke() { touches++ }
    fun playEpisode(e: PlayerEpisode) { browsing = false; exo.pause(); onEpisode(e) }

    // Position poll (cheap; the bar only shows while the controls are up).
    LaunchedEffect(exo) {
        while (true) {
            pos = exo.currentPosition.coerceAtLeast(0L)
            dur = if (exo.duration == C.TIME_UNSET || exo.isCurrentMediaItemLive) 0L else exo.duration
            buf = exo.bufferedPosition
            session.progress = if (dur > 0L) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            delay(if (controls) 250 else if (session.mode != WatchMode.FULL) 500 else 1000)
        }
    }
    // Skip intro / recap / outro: AniSkip for anime, TheIntroDB / IntroDB for series. Looked up once the length is known.
    var skips by remember(exo) { mutableStateOf<List<SkipSegment>>(emptyList()) }
    LaunchedEffect(exo, ready) {
        if (!ready || ctx == null || (ctx.streamType != "series" && ctx.streamType != "anime")) return@LaunchedEffect
        val d = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        skips = softCall { SkipTimes.forPlayback(ctx, d) }.orEmpty()
    }
    val activeSkip = if (live || scrub != null) null else skips.firstOrNull { pos >= it.startMs && pos < it.endMs - 1_500 }
    // The button stays up for 10 s of the segment by itself, and for the whole segment while the controls are showing.
    val showSkip = activeSkip != null && !locked && !browsing && panel == Panel.NONE && error == null && mode != WatchMode.MINI &&
            !PipHost.inPip && (controls || pos - activeSkip.startMs < 10_000)
    fun doSkip(s: SkipSegment) {
        FlixHaptics.perform(hapticView, Haptic.CLICK)
        val toEnd = s.endMs == Long.MAX_VALUE || (dur > 0 && s.endMs >= dur - 3_000)
        if (s.kind == SkipKind.OUTRO && toEnd && nextEp != null) { playEpisode(nextEp); return }
        seekToMs(if (s.endMs == Long.MAX_VALUE) (dur - 500).coerceAtLeast(0L) else s.endMs)
        showHud(Hud(Ti.PlayerForward, s.kind.label.removePrefix("Skip ").replaceFirstChar { it.uppercase() } + " skipped"))
    }

    // Controls fade away on their own while playing.
    LaunchedEffect(controls, playing, touches, scrub, panel, ready, buffering, browsing) {
        if (controls && scrub == null && panel == Panel.NONE && !browsing) {
            // Playing: get out of the way quickly. Paused: wait longer, then hand over to the "You're watching" card.
            if (playing) { delay(PlayerPrefs.hideAfterMs.toLong()); controls = false }
            else if (ready && !buffering && ctx != null) { delay(5000); controls = false }
        }
    }
    LaunchedEffect(hudStamp) { if (hud != null) { delay(900); hud = null } }
    LaunchedEffect(flashStamp) { if (flashSide != 0) { delay(750); flashSide = 0 } }
    LaunchedEffect(showUnlock, locked) { if (showUnlock) { delay(2500); showUnlock = false } }
    LaunchedEffect(sleepAt) {
        if (sleepAt > 0L) {
            delay((sleepAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            exo.pause(); sleepAt = 0L
            Toast.makeText(context, "Sleep timer ended", Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(enabled = panel != Panel.NONE) { panel = Panel.NONE }
    BackHandler(enabled = locked && panel == Panel.NONE) { showUnlock = true }

    // ── TV remote ──
    // Controls hidden: ◀ ▶ seek, OK plays / pauses and brings the controls up, ▲ ▼ just bring them up.
    // Controls shown: the D-pad moves between buttons (focus starts on Play) and Back hides them first.
    // Media keys (play/pause, ⏩ ⏪, next/previous) work in every state.
    val tvRemote = FlixLayout.isTv
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val controlsUp = fullscreen && controls && !locked && error == null && ready && !PipHost.inPip
    BackHandler(enabled = tvRemote && controlsUp && panel == Panel.NONE && !browsing) { controls = false }
    LaunchedEffect(tvRemote, fullscreen, controlsUp, panel, browsing) {
        if (!tvRemote || !fullscreen || panel != Panel.NONE || browsing) return@LaunchedEffect
        delay(if (controlsUp) 120 else 40)
        runCatching { if (controlsUp) playFocus.requestFocus() else rootFocus.requestFocus() }
    }
    fun remoteFlash(dir: Int) {
        if (live) return
        flashSecs = if (flashSide == dir) flashSecs + step else step
        flashSide = dir; flashDir = dir; flashStamp++; seekBy(dir * step)
    }
    fun onRemoteKey(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        if (!tvRemote || PipHost.inPip) return false
        if (e.type != KeyEventType.KeyDown) return false
        if (!fullscreen) {
            // Watch page: OK on the video brings its controls back up; the D-pad otherwise moves around the page.
            if (mode == WatchMode.INLINE && !controls && (e.key == Key.DirectionCenter || e.key == Key.Enter)) { controls = true; poke(); return true }
            if (mode == WatchMode.INLINE && controls) poke()
            return false
        }
        when (e.key) {
            Key.MediaPlayPause, Key.Spacebar -> { if (exo.isPlaying) exo.pause() else exo.play(); controls = true; poke(); return true }
            Key.MediaPlay -> { exo.play(); poke(); return true }
            Key.MediaPause -> { exo.pause(); controls = true; poke(); return true }
            Key.MediaFastForward -> { remoteFlash(1); return true }
            Key.MediaRewind -> { remoteFlash(-1); return true }
            Key.MediaNext -> { nextEp?.let { playEpisode(it) }; return nextEp != null }
            Key.MediaPrevious -> { previousEp?.let { playEpisode(it) }; return previousEp != null }
        }
        if (locked) {
            // No touch on a TV: OK unlocks straight away; anything else shows the lock hint.
            if (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) { locked = false; controls = true; poke() }
            else showUnlock = true
            return e.key != Key.Back
        }
        if (panel != Panel.NONE || browsing) return false
        if (!controls) {
            when (e.key) {
                Key.DirectionLeft -> { remoteFlash(-1); return true }
                Key.DirectionRight -> { remoteFlash(1); return true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    if (exo.isPlaying) exo.pause() else exo.play()
                    controls = true; poke(); return true
                }
                Key.DirectionUp, Key.DirectionDown -> { controls = true; poke(); return true }
            }
            return false
        }
        // Controls up: any key keeps them from fading while the viewer is moving around.
        poke()
        return false
    }

    // Brightness / volume swipes.
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    fun curBrightness(): Float {
        val b = window?.attributes?.screenBrightness ?: -1f
        if (b >= 0f) return b
        return runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f)
    }
    fun setBrightness(v: Float) {
        val w = window ?: return
        val lp = w.attributes
        lp.screenBrightness = v
        w.attributes = lp
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { onRemoteKey(it) }
            .then(if (tvRemote) Modifier.focusRequester(rootFocus).focusable() else Modifier)
    ) {
        // Pinch to zoom (1×–4×); one-finger drags are left alone for seek / brightness / volume.
        val transform = rememberTransformableState { zoomChange, _, _ ->
            if (!locked) zoom = (zoom * zoomChange).coerceIn(1f, 4f)
        }
        // Subtitles are drawn by our own renderer (SubtitleOverlay.kt) rather than Media3's SubtitleView, which cannot do
        // separate outline / shadow strength, letter and line spacing, or honour a position on ASS and WebVTT cues.
        val subOverlay = remember { arrayOfNulls<SubtitleOverlayView>(1) }
        DisposableEffect(exo) {
            val cueListener = object : Player.Listener {
                override fun onCues(cueGroup: CueGroup) { subOverlay[0]?.setCues(cueGroup.cues) }
            }
            exo.addListener(cueListener)
            subOverlay[0]?.setCues(exo.currentCues.cues)
            onDispose { exo.removeListener(cueListener) }
        }
        AndroidView(
            factory = { c ->
                // TextureView-backed (see res/layout/reikai_player_view.xml): it can be rounded, moved and animated
                // smoothly, which the floating mini player needs.
                // TV: a SurfaceView instead (reikai_player_view_tv.xml). Video then goes straight to the display's
                // hardware overlay rather than through the GPU every frame, which TV boxes can't keep up with at 1080p+.
                val layoutRes = if (FlixLayout.isTv) com.raman.coverflix.R.layout.reikai_player_view_tv else com.raman.coverflix.R.layout.reikai_player_view
                (android.view.LayoutInflater.from(c).inflate(layoutRes, null) as PlayerView).apply {
                    this.player = exo
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    // Media3's own subtitle view stays hidden; ours sits over the whole picture so a position is a position
                    // on screen, also when the video is zoomed or cropped.
                    subtitleView?.visibility = View.GONE
                    val overlay = SubtitleOverlayView(c)
                    val lp = android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    (overlayFrameLayout ?: this).addView(overlay, lp)
                    subOverlay[0] = overlay
                }
            },
            update = {
                it.player = exo
                it.resizeMode = fit.mode
                subOverlay[0]?.let { sub ->
                    sub.visibility = if (mode == WatchMode.MINI && !PipHost.inPip) View.GONE else View.VISIBLE
                    sub.style = PlayerPrefs.subStyle()
                    // Subtitles ride above the controls while they are up (only if they would be under them), back down when they hide.
                    sub.setLift(if (controls && !locked) 0.26f else 0f)
                }
            },
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }
        )

        // A single tap waits briefly for a second one, so double-tap skipping never shows or hides the controls.
        val pendingTap = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
        val lastZone = remember { intArrayOf(0) }
        fun handleTap(x: Float, width: Float, seekTaps: Boolean) {
            val zone = if (x < width * 0.35f) -1 else if (x > width * 0.65f) 1 else 0
            fun skip(dir: Int) {
                flashSecs = if (flashSide == dir) flashSecs + step else step
                flashSide = dir; flashDir = dir; flashStamp++; seekBy(dir * step)
            }
            if (!live && zone != 0 && zone == flashSide) {
                skip(zone); FlixHaptics.perform(hapticView, Haptic.TICK)
            } else if (pendingTap[0]?.isActive == true && lastZone[0] == zone) {
                pendingTap[0]?.cancel()
                if (!live && seekTaps && zone != 0) skip(zone)
                else if (exo.isPlaying) exo.pause() else exo.play()
                FlixHaptics.perform(hapticView, Haptic.CLICK)
            } else {
                lastZone[0] = zone
                pendingTap[0] = scope.launch { delay(230); controls = !controls }
            }
        }

        // ── Gesture layer: tap = controls, double-tap = ±10 s / play, hold = 2×, drag = seek / brightness / volume ──
        if (fullscreen) Box(
            Modifier.fillMaxSize()
                .transformable(transform, canPan = { false }, lockRotationOnZoomPan = true, enabled = !locked && !PipHost.inPip)
                .pointerInput(locked, live) {
                    detectTapGestures(
                        // Declaring a long press makes the gesture end there: lifting the finger after holding for 2×
                        // is no longer read as a tap, so the controls stay hidden.
                        onLongPress = { if (locked) showUnlock = true },
                        onPress = {
                            if (!locked && PlayerPrefs.holdSpeed) {
                                val j = scope.launch { delay(450); boost = true; exo.setPlaybackSpeed(2f) }
                                tryAwaitRelease()
                                j.cancel()
                                if (boost) { boost = false; exo.setPlaybackSpeed(speed) }
                            }
                        },
                        onTap = { o ->
                            if (locked) showUnlock = true
                            else handleTap(o.x, size.width.toFloat(), PlayerPrefs.doubleTapSeek)
                        }
                    )
                }
                .pointerInput(locked, live) {
                    if (locked) return@pointerInput
                    var axis = 0            // 1 = horizontal seek, 2 = vertical brightness/volume, 3 = ignored
                    var left = true
                    var startPos = 0L
                    var travelled = 0f
                    var bright = 0.5f
                    var vol = 0f
                    var target = 0L
                    fun finish() {
                        if (axis == 1 && !live) seekToMs(target)
                        axis = 0; scrub = null
                    }
                    detectDragGestures(
                        onDragStart = { o ->
                            axis = 0; travelled = 0f; left = o.x < size.width / 2f
                            startPos = exo.currentPosition; target = startPos
                        },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() }
                    ) { change, drag ->
                        change.consume()
                        if (axis == 0) {
                            axis = if (abs(drag.x) > abs(drag.y)) 1 else 2
                            if (axis == 2) {
                                bright = curBrightness()
                                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                vol = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                            }
                            if (axis == 1 && (live || !PlayerPrefs.swipeSeek)) axis = 3
                            if (axis == 2 && !PlayerPrefs.swipeLevels) axis = 3
                        }
                        if (axis == 1) {
                            travelled += drag.x
                            val d = exo.duration.takeIf { it > 0 } ?: 0L
                            target = (startPos + (travelled / size.width * 120_000f).toLong()).coerceIn(0L, d)
                            scrub = if (d > 0) target.toFloat() / d else null
                            showHud(Hud(if (travelled >= 0) Ti.ChevronsRight else Ti.ChevronsLeft, "${fmtTime(target)}  (${signed((target - startPos) / 1000)}s)"))
                        } else if (axis == 2) {
                            val dv = -drag.y / size.height * 1.25f
                            if (left) {
                                bright = (bright + dv).coerceIn(0.02f, 1f)
                                setBrightness(bright)
                                showHud(Hud(Ti.Sun, "${(bright * 100).roundToInt()}%", bright))
                            } else {
                                // 0–100 % is the system volume; pushing past the top adds up to +100 % of software gain.
                                val raw = (vol + boostLevel + dv).coerceIn(0f, 2f)
                                vol = raw.coerceAtMost(1f)
                                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (vol * max).roundToInt(), 0)
                                val extra = (raw - 1f).coerceAtLeast(0f)
                                if (extra != boostLevel) applyBoost(extra)
                                showHud(Hud(if (raw <= 0.001f) Ti.VolumeOff else Ti.VolumeOn, "${(raw * 100).roundToInt()}%", raw / 2f))
                            }
                        }
                    }
                }
        ) else if (mode == WatchMode.INLINE) {
            // Watch page: tap = controls, double-tap = ±10 s / play, hold = 2×. Vertical drags belong to the page (minimise / full screen).
            Box(
                Modifier.fillMaxSize().pointerInput(live) {
                    detectTapGestures(
                        // Declared so that lifting the finger after holding for 2× is not read as a tap.
                        onLongPress = { },
                        onPress = {
                            if (PlayerPrefs.holdSpeed) {
                                val j = scope.launch { delay(450); boost = true; exo.setPlaybackSpeed(2f) }
                                tryAwaitRelease()
                                j.cancel()
                                if (boost) { boost = false; exo.setPlaybackSpeed(speed) }
                            }
                        },
                        onTap = { o -> handleTap(o.x, size.width.toFloat(), true) }
                    )
                }
            )
        }

        // Paused and left alone: what you are watching. A tap falls through and brings the controls back.
        AnimatedVisibility(
            visible = fullscreen && PlayerPrefs.pauseInfo && !PipHost.inPip && !browsing && ctx != null && ready && !playing && !buffering && !controls && !locked && panel == Panel.NONE && error == null,
            enter = fadeIn(FlixMotion.tweenFor(260)), exit = fadeOut(FlixMotion.tweenFor(180)), modifier = Modifier.fillMaxSize()
        ) {
            if (ctx != null) PauseInfoOverlay(ctx, subLabel(ctx), about)
        }

        // Double-tap feedback: soft half-moon on the side that was tapped.
        // Side, shape and arrow all come from flashDir (the last skip's direction), never from the live flashSide: that one
        // drops to 0 when the flash ends, which used to make a backward skip fade out looking like a forward one.
        AnimatedVisibility(
            visible = flashSide != 0 && !PipHost.inPip, modifier = Modifier.align(if (flashDir < 0) Alignment.CenterStart else Alignment.CenterEnd),
            enter = fadeIn(tween(100)), exit = fadeOut(tween(240))
        ) {
            SeekRipple(flashDir > 0, flashSecs, flashStamp, Modifier.fillMaxHeight().fillMaxWidth(0.4f))
        }

        // Brightness / volume / seek HUD and the 2× hold pill.
        AnimatedVisibility(
            visible = hud != null, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 18.dp),
            enter = PlayerMotion.popIn(0.82f), exit = PlayerMotion.popOut()
        ) {
            val h = hud
            if (h != null) HudPill(h)
        }
        // Holding for 2×: only a tiny "2×" in the bottom-left corner, so nothing covers the picture.
        AnimatedVisibility(
            visible = boost, modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 20.dp),
            enter = fadeIn(tween(120)), exit = fadeOut(tween(200))
        ) {
            Text(
                "2×", Modifier.background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall
            )
        }

        // Buffering spinner while the controls are hidden (with controls up it replaces the play icon).
        AnimatedVisibility(
            visible = buffering && ready && error == null && (!controls || locked), modifier = Modifier.align(Alignment.Center),
            enter = PlayerMotion.popIn(0.4f), exit = PlayerMotion.popOut(0.4f)
        ) {
            FlixSpinner(
                Modifier.size(when (mode) { WatchMode.MINI -> 20.dp; WatchMode.INLINE -> 36.dp; else -> 46.dp }),
                color = Color.White, strokeWidth = if (mode == WatchMode.MINI) 2.dp else 3.5.dp
            )
        }

        // ── Controls ──
        AnimatedVisibility(
            visible = fullscreen && controls && !locked && error == null && ready && !PipHost.inPip,
            enter = PlayerMotion.controlsEnter, exit = PlayerMotion.controlsExit,
            modifier = Modifier.fillMaxSize()
        ) {
            val shownPos = scrub?.let { (it * dur).toLong() } ?: pos
            val progress = if (dur > 0) (shownPos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val bufFrac = if (dur > 0) (buf.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val side = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = PlayerPrefs.controlsDim)))
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(130.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(190.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))))

                // Top bar: back, title + details, external player / lock.
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().then(side).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BarAction(Ti.ArrowLeft, "Back", onClick = onBack)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            ctx?.title?.name ?: title, color = Color.White, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.3).sp),
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        val line = listOfNotNull(
                            subLabel(ctx), about.episodeTitle, ctx?.title?.year?.takeIf { it.isNotBlank() && subLabel(ctx) == null },
                            exo.videoSize.height.takeIf { it > 0 }?.let { "${it}p" }, ctx?.source?.takeIf { it.isNotBlank() }
                        ).joinToString("  •  ")
                        if (line.isNotBlank()) Text(line, color = Color.White.copy(alpha = 0.68f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (live) { PlayerLiveBadge(); Spacer(Modifier.width(8.dp)) }
                    if (PlayerPrefs.shows(PlayerButton.PIP)) BarAction(Ti.PictureInPicture, "Picture in picture") { poke(); enterPip() }
                    if (PlayerPrefs.shows(PlayerButton.EXTERNAL)) BarAction(Ti.ExternalLink, "Play in external player") {
                        poke()
                        val preferred = PlayerPrefs.externalPlayer
                        if (preferred.isNotBlank() && ExternalPlayer.installed(context).any { it.packageName == preferred }) openExternal(preferred)
                        else panel = Panel.EXTERNAL
                    }
                    if (PlayerPrefs.shows(PlayerButton.LOCK)) BarAction(Ti.Lock, "Lock controls") { locked = true; controls = false; showUnlock = true }
                    BarAction(Ti.Adjustments, "Customize player") { poke(); panel = Panel.CUSTOMIZE }
                }

                // Transport: previous · back · play/pause · forward · next.
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    val series = episodes.order.size > 1 && PlayerPrefs.shows(PlayerButton.PREV_NEXT)
                    val seekButtons = !live && PlayerPrefs.shows(PlayerButton.SEEK)
                    if (series) EpisodeStep(Ti.SkipPrevious, "Previous episode", previousEp != null) { previousEp?.let { playEpisode(it) } }
                    if (seekButtons) SeekDisc(false, step) { poke(); seekBy(-step) }
                    PlayDisc(playing, buffering, modifier = Modifier.focusRequester(playFocus)) { poke(); if (exo.isPlaying) exo.pause() else exo.play() }
                    if (seekButtons) SeekDisc(true, step) { poke(); seekBy(step) }
                    if (series) EpisodeStep(Ti.SkipNext, "Next episode", nextEp != null) { nextEp?.let { playEpisode(it) } }
                }

                // Bottom: seek bar between elapsed and remaining time, then labelled actions.
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(side).padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
                ) {
                    if (!live) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TimeText(fmtTime(shownPos))
                        SeekBar(
                            progress, bufFrac, cs.primary,
                            onChange = { f -> scrub = f; poke() },
                            onEnd = { f -> scrub = null; if (f >= 0f && dur > 0) seekToMs((f * dur).toLong()) },
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                        )
                        TimeText(
                            if (showRemaining) "-" + fmtTime((dur - shownPos).coerceAtLeast(0L)) else fmtTime(dur),
                            Modifier.clip(RoundedCornerShape(8.dp)).clickable(
                                remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null
                            ) {
                                poke(); showRemaining = !showRemaining
                                FlixHaptics.perform(hapticView, Haptic.TICK)
                            }.padding(horizontal = 4.dp, vertical = 6.dp)
                        )
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            if (PlayerPrefs.shows(PlayerButton.EPISODES) && ctx != null && (ctx.streamType == "series" || ctx.streamType == "anime")) TextAction(Ti.ListCheck, "Episodes") { poke(); browsing = true }
                            if (PlayerPrefs.shows(PlayerButton.SOURCES) && canSwitch) TextAction(Ti.Server, "Sources") { poke(); panel = Panel.SOURCES }
                            if (PlayerPrefs.shows(PlayerButton.AUDIO)) TextAction(Ti.Headphones, "Audio") { poke(); panel = Panel.AUDIO }
                            if (PlayerPrefs.shows(PlayerButton.SUBTITLES)) TextAction(Ti.Captions, "Subtitles") { poke(); panel = Panel.SUBTITLES }
                            if (PlayerPrefs.shows(PlayerButton.SPEED)) TextAction(Ti.PlayerForward, if (speed == 1f) "Speed" else speedLabel(speed)) { poke(); panel = Panel.SPEED }
                            if (PlayerPrefs.shows(PlayerButton.SLEEP)) TextAction(Ti.Moon, if (sleepAt > 0L) "Sleep · ${(sleepAt - SystemClock.elapsedRealtime()) / 60_000L + 1}m" else "Sleep timer") { poke(); panel = Panel.SLEEP }
                            if (PlayerPrefs.shows(PlayerButton.DOWNLOAD) && canDownload && ctx != null) TextAction(Ti.Download, "Download") {
                                poke(); DownloadStore.start(context, ctx, url)
                            }
                        }
                        if (PlayerPrefs.shows(PlayerButton.MINIMIZE)) BarAction(Ti.Minimize, "Exit full screen") { poke(); session.mode = WatchMode.INLINE }
                        if (PlayerPrefs.shows(PlayerButton.ASPECT)) BarAction(Ti.AspectRatio, "Aspect: ${fit.label}") {
                            poke(); fit = Fit.entries[(fit.ordinal + 1) % Fit.entries.size]; zoom = 1f
                            showHud(Hud(Ti.AspectRatio, fit.label))
                        }
                        val skip = PlayerPrefs.skipSeconds
                        if (!live && skip > 0 && PlayerPrefs.shows(PlayerButton.SKIP_INTRO)) Text(
                            "Skip ${skip}s",
                            Modifier.padding(start = 10.dp).bounceClick({ poke(); seekBy(skip) }).clip(RoundedCornerShape(10.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // ── Watch-page controls: compact set over the 16:9 video ──
        AnimatedVisibility(
            visible = mode == WatchMode.INLINE && controls && error == null && ready && !PipHost.inPip,
            enter = PlayerMotion.controlsEnter, exit = PlayerMotion.controlsExit,
            modifier = Modifier.fillMaxSize()
        ) {
            val shownPos = scrub?.let { (it * dur).toLong() } ?: pos
            InlineControls(
                live = live, playing = playing, buffering = buffering, shownPos = shownPos, dur = dur,
                progress = if (dur > 0) (shownPos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                bufFrac = if (dur > 0) (buf.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                step = step, series = episodes.order.size > 1 && PlayerPrefs.shows(PlayerButton.PREV_NEXT), hasPrev = previousEp != null, hasNext = nextEp != null,
                showRemaining = showRemaining, accent = cs.primary,
                onToggleRemaining = { poke(); showRemaining = !showRemaining },
                onMinimize = onBack,
                onFullscreen = { poke(); session.mode = WatchMode.FULL },
                onPip = { poke(); enterPip() },
                onMore = { poke(); panel = Panel.MORE },
                onPlayPause = { poke(); if (exo.isPlaying) exo.pause() else exo.play() },
                onSeekBy = { poke(); seekBy(it) },
                onPrev = { previousEp?.let { playEpisode(it) } },
                onNext = { nextEp?.let { playEpisode(it) } },
                onScrub = { f -> scrub = f; poke() },
                onScrubEnd = { f -> scrub = null; if (f >= 0f && dur > 0) seekToMs((f * dur).toLong()) }
            )
        }
        // Controls hidden on the watch page: a hairline of progress along the bottom edge.
        if (mode == WatchMode.INLINE && !controls && ready && error == null && dur > 0L && !PipHost.inPip) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.5.dp).background(Color.White.copy(alpha = 0.22f)))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).height(2.5.dp).background(cs.primary))
        }

        // Skip intro / recap / outro, bottom right, above the controls.
        AnimatedVisibility(
            visible = showSkip,
            modifier = Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(end = if (fullscreen) 24.dp else 12.dp, bottom = if (fullscreen) (if (controls) 120.dp else 36.dp) else (if (controls) 64.dp else 14.dp)),
            enter = PlayerMotion.popIn(0.7f), exit = PlayerMotion.popOut()
        ) {
            val s = activeSkip ?: skips.firstOrNull()
            if (s != null) {
                val toEnd = s.endMs == Long.MAX_VALUE || (dur > 0 && s.endMs >= dur - 3_000)
                val label = if (s.kind == SkipKind.OUTRO && toEnd && nextEp != null) "Next episode" else s.kind.label
                val shape = RoundedCornerShape(50)
                Row(
                    Modifier.bounceClick { doSkip(s) }.clip(shape).background(Color.White)
                        .padding(horizontal = if (fullscreen) 20.dp else 14.dp, vertical = if (fullscreen) 11.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ti.PlayerForward, null, Modifier.size(if (fullscreen) 20.dp else 16.dp), tint = Color.Black)
                    Text(
                        label, Modifier.padding(start = 8.dp), color = Color.Black,
                        fontSize = if (fullscreen) 15.sp else 13.sp, fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Locked: only an unlock pill, shown on tap.
        AnimatedVisibility(
            visible = locked && showUnlock, modifier = Modifier.align(Alignment.CenterStart).padding(start = 32.dp),
            enter = PlayerMotion.popIn(0.6f), exit = PlayerMotion.popOut()
        ) {
            val pill = RoundedCornerShape(50)
            Row(
                Modifier.bounceClick({ locked = false; showUnlock = false; controls = true }).clip(pill).background(PlCapsule)
                    .border(0.75.dp, PlHairline, pill).padding(start = 6.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(cs.primary), Alignment.Center) {
                    Icon(Ti.LockOpen, "Unlock", Modifier.size(22.dp), tint = cs.onPrimary)
                }
                Text("Tap to unlock", Modifier.padding(start = 12.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }

        // "Resumed at 12:34 · Start over", for a few seconds after a video picks up where it was left.
        AnimatedVisibility(
            visible = resumedAt > 0L && ready && !locked && !PipHost.inPip && mode != WatchMode.MINI,
            modifier = Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).padding(start = if (fullscreen) 24.dp else 12.dp, bottom = if (fullscreen) (if (controls) 120.dp else 28.dp) else (if (controls) 64.dp else 14.dp)),
            enter = fadeIn(FlixMotion.tweenFor(200)), exit = fadeOut(FlixMotion.tweenFor(200))
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.72f)).border(0.75.dp, PlHairline, RoundedCornerShape(50))
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Resumed at ${fmtTime(resumedAt)}", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "Start over", Modifier.padding(start = 12.dp).bounceClick { resumedAt = 0L; seekToMs(0L); FlixHaptics.perform(hapticView, Haptic.CLICK) }
                        .clip(RoundedCornerShape(50)).background(cs.primary).padding(horizontal = 14.dp, vertical = 8.dp),
                    color = cs.onPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
                )
            }
        }

        // First-frame cover.
        AnimatedVisibility(
            visible = !ready && error == null, modifier = Modifier.fillMaxSize(),
            enter = fadeIn(FlixMotion.tweenFor(1)), exit = fadeOut(FlixMotion.tweenFor(320))
        ) {
            PlayerLoading(ctx, title, "Starting stream…", ctx?.source?.takeIf { it.isNotBlank() }, true, onBack)
        }

        // Error dialog: same surface as the sheets, accent-tinted icon, one primary action.
        error?.let { code ->
            val compact = !fullscreen
            if (mode == WatchMode.MINI) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), Alignment.Center) {
                Icon(Ti.InfoCircle, "Can’t play this stream", Modifier.size(22.dp), tint = Color.White)
            } else Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.54f)), if (compact) Alignment.Center else Alignment.CenterEnd) {
                val dialog = if (compact) RoundedCornerShape(20.dp) else RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
                val slide = remember { Animatable(1f) }
                LaunchedEffect(Unit) { slide.animateTo(0f, tween(200, easing = FlixMotion.Standard)) }
                Column(
                    (if (compact) Modifier.padding(8.dp).widthIn(max = 400.dp) else Modifier.width(340.dp).fillMaxHeight())
                        .graphicsLayer { translationX = slide.value * size.width }.clip(dialog).background(PlSurface).padding(if (compact) 14.dp else 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    if (!compact) Box(Modifier.size(56.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.16f)), Alignment.Center) {
                        Icon(Ti.InfoCircle, null, Modifier.size(28.dp), tint = cs.primary)
                    }
                    Text("Can’t play this stream", Modifier.padding(top = if (compact) 0.dp else 14.dp), fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text(code, Modifier.padding(top = 4.dp), color = PlSecondary, style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.padding(top = if (compact) 10.dp else 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BouncyButton("Retry", null, { error = null; buffering = true; exo.prepare(); exo.playWhenReady = true }, vPad = if (compact) 9.dp else 14.dp)
                        if (canSwitch) BouncyButton("Other source", Ti.Server, { panel = Panel.SOURCES }, filled = false, vPad = if (compact) 9.dp else 14.dp)
                        else BouncyButton("Back", null, onBack, filled = false, vPad = if (compact) 9.dp else 14.dp)
                    }
                }
            }
            if (panel == Panel.NONE && mode == WatchMode.FULL) Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { GlassIconButton(Ti.ArrowLeft, "Back", onBack) }
        }

        if (ctx != null) {
            val open = browsing && fullscreen
            BackHandler(enabled = open) { browsing = false }
            EpisodeBrowser(open, episodes, ctx.videoId, { browsing = false }) { playEpisode(it) }
        }

        // ── Sheets (speed, tracks, quality, sources, more) ──
        val lastPanel = remember { mutableStateOf(Panel.SPEED) }
        SideEffect { if (panel != Panel.NONE) lastPanel.value = panel }
        val shown = if (panel != Panel.NONE) panel else lastPanel.value
        val cfg = LocalConfiguration.current
        val portrait = cfg.screenHeightDp > cfg.screenWidthDp
        val panelState = remember { MutableTransitionState(false) }
        val sheet: @Composable BoxScope.() -> Unit = {
            PlayerSheet(panel != Panel.NONE, { panel = Panel.NONE }, panelState, shown) {
                when (shown) {
                    Panel.SOURCES -> if (ctx != null && canSwitch) StreamPickerContent(
                        data, StreamReq(ctx.streamType, ctx.videoId, ctx.label, ctx.episode), ctx.title,
                        { st, subs ->
                            panel = Panel.NONE
                            // Remember where we are so the new source resumes from here.
                            data.saveProgress(ctx, url, exo.currentPosition, exo.duration)
                            onSwitch(st, subs)
                        },
                        Modifier.fillMaxWidth().weight(1f), onClose = { panel = Panel.NONE }, currentUrl = url, lang = StreamLang.of(ctx.language)
                    )
                    Panel.SPEED -> PanelScaffold("Playback speed", { panel = Panel.NONE }) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            StepButton(Ti.Minus, "Slower") { applySpeed((((speed * 20).roundToInt() - 1) / 20f).coerceAtLeast(0.25f)) }
                            Text(
                                speedLabel(speed), Modifier.weight(1f), color = cs.primary, textAlign = TextAlign.Center,
                                fontSize = 34.sp, fontWeight = FontWeight.Black
                            )
                            StepButton(Ti.Plus, "Faster") { applySpeed((((speed * 20).roundToInt() + 1) / 20f).coerceAtMost(3f)) }
                        }
                        Spacer(Modifier.height(10.dp))
                        SheetGrid(SpeedChoices, 5) { v, m -> PlChip(speedLabel(v), speed == v, { applySpeed(v) }, m) }
                    }
                    Panel.AUDIO -> PanelScaffold("Audio", { panel = Panel.NONE }) {
                        key(tick) {
                            val opts = trackOptions(tracks, C.TRACK_TYPE_AUDIO, origLang)
                            if (opts.isEmpty()) PanelHint("This stream has a single audio track")
                            opts.forEach { o ->
                                SheetRow(o.label, o.sub, o.selected, Ti.Headphones) {
                                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, listOf(o.index))).build()
                                    tick++
                                }
                            }
                        }
                    }
                    Panel.SUBTITLES -> PanelScaffold("Subtitles", { panel = Panel.NONE }) {
                        key(tick) {
                            val opts = trackOptions(tracks, C.TRACK_TYPE_TEXT, null)
                            SheetRow("Off", null, opts.none { it.selected }, Ti.Captions) {
                                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                                tick++
                            }
                            opts.forEach { o ->
                                SheetRow(o.label, o.sub, o.selected, Ti.Captions) {
                                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, listOf(o.index))).build()
                                    tick++
                                }
                            }
                            if (opts.isEmpty()) PanelHint("No subtitles came with this stream")
                            Spacer(Modifier.height(6.dp))
                            if (ctx != null) SheetRow("Online subtitles", "Search and download subtitles for this video", false, Ti.Search) { panel = Panel.OPENSUBS }
                            SheetRow("Customize subtitles", "Font, size, outline, shadow, spacing and position", false, Ti.Typography) { panel = Panel.SUBSTYLE }
                        }
                    }
                    Panel.SUBSTYLE -> PanelScaffold("Subtitle style", { panel = Panel.NONE }, onBack = { panel = Panel.SUBTITLES }) {
                        // The settings controls, themed dark for the player.
                        MaterialTheme(colorScheme = darkColorScheme(primary = cs.primary, onPrimary = cs.onPrimary, surfaceContainer = PlTile)) {
                            CompositionLocalProvider(LocalContentColor provides Color.White) { SubtitleStyleControls() }
                        }
                    }
                    Panel.CUSTOMIZE -> PanelScaffold("Customize player", { panel = Panel.NONE }) { PlayerCustomizeControls() }
                    Panel.OPENSUBS -> PanelScaffold("Online subtitles", { panel = Panel.NONE }, onBack = { panel = Panel.SUBTITLES }) {
                        if (ctx != null) OpenSubsPanel(ctx, attachSubtitle) { panel = Panel.SUBTITLES }
                    }
                    Panel.EXTERNAL -> PanelScaffold("Play in external player", { panel = Panel.NONE }) {
                        val apps = remember(panel) { ExternalPlayer.installed(context) }
                        PanelHint("Opens this stream where you left off. Set a default app in Settings → Player.")
                        apps.forEach { app ->
                            SheetRow(app.label, null, PlayerPrefs.externalPlayer == app.packageName, Ti.PlayerForward) {
                                panel = Panel.NONE; openExternal(app.packageName)
                            }
                        }
                        SheetRow("Other apps…", "Choose from every app on your device", false, Ti.ExternalLink) {
                            panel = Panel.NONE; openExternal("")
                        }
                    }
                    Panel.SLEEP -> PanelScaffold("Sleep timer", { panel = Panel.NONE }) {
                        SheetRow("Off", null, sleepAt == 0L, Ti.Clock) { sleepAt = 0L; panel = Panel.NONE }
                        listOf(15, 30, 45, 60, 90).forEach { m ->
                            SheetRow("$m minutes", null, false, Ti.Clock) {
                                sleepAt = SystemClock.elapsedRealtime() + m * 60_000L; panel = Panel.NONE
                            }
                        }
                    }
                    Panel.MORE -> PanelScaffold("Player settings", { panel = Panel.NONE }) {
                        val tiles = buildList<TileSpec> {
                            add(TileSpec(Ti.Headphones, "Audio", null) { panel = Panel.AUDIO })
                            add(TileSpec(Ti.Captions, "Subtitles", null) { panel = Panel.SUBTITLES })
                            add(TileSpec(Ti.PlayerForward, "Speed", speedLabel(speed)) { panel = Panel.SPEED })
                            add(TileSpec(Ti.AspectRatio, "Aspect", fit.label) { fit = Fit.entries[(fit.ordinal + 1) % Fit.entries.size]; panel = Panel.NONE })
                            add(TileSpec(Ti.Moon, "Sleep timer", if (sleepAt > 0L) "On" else null) { panel = Panel.SLEEP })
                            if (canSwitch) add(TileSpec(Ti.Server, "Sources", null) { panel = Panel.SOURCES })
                            add(TileSpec(Ti.ExternalLink, "External", null) { panel = Panel.EXTERNAL })
                            if (canDownload && ctx != null) add(TileSpec(Ti.Download, "Download", null) { panel = Panel.NONE; DownloadStore.start(context, ctx, url) })
                            add(TileSpec(Ti.Adjustments, "Customize", null) { panel = Panel.CUSTOMIZE })
                        }
                        SheetGrid(tiles, 3) { t, m -> ActionTile(t.icon, t.label, t.sub, t.onClick, m) }
                    }
                    Panel.NONE -> {}
                }
            }
        }
        // Full screen: the sheet sits over the video. Watch page: the video box is too small, so it opens as a dialog.
        if (fullscreen) sheet()
        else if (panel != Panel.NONE || panelState.currentState || !panelState.isIdle) androidx.compose.ui.window.Dialog(
            onDismissRequest = { panel = Panel.NONE },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) { FullBleedDialog(); Box(Modifier.fillMaxSize()) { sheet() } }
    }
}

/** Stretches the dialog's own window to every screen edge, so the side panel sits flush. */
@Composable
private fun FullBleedDialog() {
    val view = androidx.compose.ui.platform.LocalView.current
    SideEffect {
        val w = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@SideEffect
        w.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT)
        w.setDimAmount(0f)
        w.setWindowAnimations(0) // the sheet animates itself; a second system animation on top reads as a stutter
        keepBarIconsLight(w)
        if (android.os.Build.VERSION.SDK_INT >= 28) w.attributes = w.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
}

/** Player chrome tokens, shared with the stream list inside the Sources sheet. */
internal val PlSurface = Color(0xFF16161C)
internal val PlTile = Color(0xFF20212A)
internal val PlHairline = Color(0x1FFFFFFF)
internal val PlSecondary = Color(0xFFA7A7B2)
internal val PlCapsule = Color(0x66000000)
internal val PlDisc = Color(0x73000000)

private class TileSpec(val icon: ImageVector, val label: String, val sub: String?, val onClick: () -> Unit)

@Composable
private fun HudPill(h: Hud) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.66f)).border(0.75.dp, PlHairline, RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(h.icon, null, Modifier.size(20.dp), tint = Color.White)
        h.fraction?.let { f ->
            val primary = MaterialTheme.colorScheme.primary
            Box(
                Modifier.padding(start = 12.dp).width(110.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f))
                    .drawBehind { drawRoundRect(primary, size = Size(size.width * f.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2)) }
            )
        }
        Text(h.text, Modifier.padding(start = 10.dp), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PlayerLiveBadge() {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(cs.primary).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(cs.onPrimary))
        Text("LIVE", Modifier.padding(start = 6.dp), color = cs.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Black)
    }
}

/** Bare 10-second arrow with a generous touch target. */
@Composable
private fun SeekDisc(forward: Boolean, secs: Int, size: Dp = 60.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).bounceClick(onClick).clip(CircleShape), Alignment.Center) {
        Icon(Ti.RotateCw, if (forward) "Forward $secs seconds" else "Back $secs seconds", Modifier.size(size * 0.73f).graphicsLayer { scaleX = if (forward) 1f else -1f }, tint = Color.White)
        Text("$secs", color = Color.White, fontSize = (size.value * 0.18f).sp, fontWeight = FontWeight.Black)
    }
}

/** Previous / next episode; dimmed at the ends of the list. */
@Composable
private fun EpisodeStep(icon: ImageVector, description: String, enabled: Boolean, size: Dp = 52.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).bounceClick(onClick).clip(CircleShape), Alignment.Center) {
        Icon(icon, description, Modifier.size(size * 0.62f), tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f))
    }
}

/**
 * Primary play/pause with CoverPlay's motion: a nine-lobed shape that keeps turning (faster while playing), a soft
 * press squeeze, and a 300 ms quarter turn between the play and pause icons.
 */
@Composable
private fun PlayDisc(playing: Boolean, buffering: Boolean, size: Dp = 56.dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val spin = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        val period = if (playing) 22_000 else 44_000
        while (true) {
            spin.animateTo(spin.value + 360f, tween(period, easing = LinearEasing))
            spin.snapTo(spin.value % 360f)
        }
    }
    val t by animateFloatAsState(if (playing) 1f else 0f, tween(300, easing = FastOutSlowInEasing), label = "playPause")
    val shape = remember { Path() }
    Box(
        modifier.size(size).bounceClick(onClick).clip(CircleShape)
            .drawBehind {
                val r = this.size.minDimension / 2f
                shape.reset()
                for (i in 0..180) {
                    val a = i / 180f * 2f * PI.toFloat()
                    val d = r * (0.93f + 0.07f * cos(9f * a))
                    val x = center.x + d * cos(a); val y = center.y + d * sin(a)
                    if (i == 0) shape.moveTo(x, y) else shape.lineTo(x, y)
                }
                shape.close()
                rotate(spin.value) { drawPath(shape, Color.White.copy(alpha = 0.94f)) }
            },
        Alignment.Center
    ) {
        if (buffering) FlixSpinner(Modifier.size(size * 0.46f), color = Color.Black, strokeWidth = 2.5.dp)
        else {
            Icon(Ti.Play, if (playing) null else "Play", Modifier.size(size * 0.46f).graphicsLayer { rotationZ = 90f * t; alpha = 1f - t }, tint = Color.Black)
            Icon(Ti.Pause, if (playing) "Pause" else null, Modifier.size(size * 0.46f).graphicsLayer { rotationZ = 90f * t - 90f; alpha = t }, tint = Color.Black)
        }
    }
}

@Composable
private fun TimeText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
}

/** Icon + label button in the bottom row. */
@Composable
private fun TextAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).bounceClick(onClick).clip(RoundedCornerShape(50)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val labels = PlayerPrefs.buttonLabels
        Icon(icon, if (labels) null else label, Modifier.size(if (labels) 20.dp else 22.dp), tint = Color.White)
        if (labels) Text(label, Modifier.padding(start = 8.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun BarAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).bounceClick(onClick).clip(CircleShape), Alignment.Center) {
        Icon(icon, description, Modifier.size(24.dp), tint = Color.White)
    }
}

/** Rounded seek bar: dim track, brighter buffered stretch, accent progress, white thumb that grows while dragged. */
@Composable
private fun SeekBar(
    progress: Float, buffered: Float, accent: Color,
    onChange: (Float) -> Unit, onEnd: (Float) -> Unit, modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    val end by rememberUpdatedState(onEnd)
    val trackH by animateDpAsState(if (dragging) 7.dp else 4.dp, flixSpring(0.6f, 500f), label = "seekH")
    val thumb by animateDpAsState(if (dragging) 22.dp else 14.dp, flixSpring(0.6f, 500f), label = "seekThumb")
    Box(
        modifier.height(40.dp)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val f = (o.x / size.width).coerceIn(0f, 1f); change(f); end(f)
                }
            }
            .pointerInput(Unit) {
                var last = 0f
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; last = (o.x / size.width).coerceIn(0f, 1f); change(last) },
                    onDragEnd = { dragging = false; end(last) },
                    onDragCancel = { dragging = false; end(-1f) }
                ) { pointer, _ ->
                    pointer.consume(); last = (pointer.position.x / size.width).coerceIn(0f, 1f); change(last)
                }
            }
            .drawBehind {
                val h = trackH.toPx(); val r = CornerRadius(h / 2); val y = (size.height - h) / 2
                drawRoundRect(Color.White.copy(alpha = 0.24f), Offset(0f, y), Size(size.width, h), r)
                drawRoundRect(Color.White.copy(alpha = 0.36f), Offset(0f, y), Size(size.width * buffered.coerceIn(0f, 1f), h), r)
                val px = size.width * progress.coerceIn(0f, 1f)
                drawRoundRect(accent, Offset(0f, y), Size(px.coerceAtLeast(h), h), r)
                val tr = thumb.toPx() / 2
                val c = Offset(px.coerceIn(tr, size.width - tr), size.height / 2)
                drawCircle(Color.Black.copy(alpha = 0.28f), tr + 1.5.dp.toPx(), c)
                drawCircle(accent, tr, c)
            }
    )
}

/**
 * Side panel over the video: slides in from the right, full height. Tap outside or swipe it right to dismiss.
 */
@Composable
private fun BoxScope.PlayerSheet(
    visible: Boolean, onClose: () -> Unit,
    state: MutableTransitionState<Boolean> = remember { MutableTransitionState(false) },
    page: Any = Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    state.targetState = visible
    val cfg = LocalConfiguration.current
    val portrait = cfg.screenHeightDp > cfg.screenWidthDp
    val width = if (portrait) minOf(cfg.screenWidthDp * 0.88f, 400f) else minOf(cfg.screenWidthDp * 0.55f, 400f)
    // The scrim needs its own state. Sharing [state] with the panel let the shorter fade mark the whole sheet as closed
    // while the panel was still sliding, which tore the dialog down half way.
    val scrimState = remember { MutableTransitionState(false) }
    scrimState.targetState = visible
    AnimatedVisibility(scrimState, Modifier.fillMaxSize(), enter = fadeIn(FlixMotion.tweenFor(200)), exit = fadeOut(FlixMotion.tweenFor(200))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).scrimClickable { onClose() })
    }
    var drag by remember { mutableFloatStateOf(0f) }
    // A swiped-away panel keeps its offset while it leaves (no jump back); reset on the next open.
    LaunchedEffect(visible) { if (visible) drag = 0f }
    val shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
    AnimatedVisibility(
        state, Modifier.align(Alignment.CenterEnd),
        enter = PlayerMotion.panelEnter,
        exit = PlayerMotion.panelExit
    ) {
        Column(
            Modifier.width(width.dp).fillMaxHeight()
                .graphicsLayer { translationX = drag }
                .clip(shape).background(PlSurface)
                .scrimClickable { }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { if (drag > 80.dp.toPx()) onClose() else drag = 0f },
                        onDragCancel = { drag = 0f }
                    ) { change, dx -> change.consume(); drag = (drag + dx).coerceAtLeast(0f) }
                }
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical))
                .padding(top = 14.dp)
        ) {
            // Moving between panels (Subtitles → Online, More → Speed) fades the new one in.
            val appear = remember(page) { Animatable(0f) }
            LaunchedEffect(page) { appear.animateTo(1f, tween(180)) }
            Column(Modifier.weight(1f).graphicsLayer { alpha = appear.value; translationX = (1f - appear.value) * 24.dp.toPx() }) { content() }
        }
    }
}

@Composable
private fun ColumnScope.PanelScaffold(
    title: String, onClose: () -> Unit, onBack: (() -> Unit)? = null, scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack != null) 12.dp else 22.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) { PlIconButton(Ti.ArrowLeft, "Back", onBack); Spacer(Modifier.width(10.dp)) }
        Text(title, Modifier.weight(1f), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        PlIconButton(Ti.X, "Close", onClose)
    }
    Column(
        (if (scroll) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier.weight(1f))
            .fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) { content() }
}

/** Small round tonal button used in sheet headers. */
@Composable
internal fun PlIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.size(38.dp).bounceClick(onClick).clip(CircleShape).background(PlTile), Alignment.Center) {
        Icon(icon, description, Modifier.size(20.dp), tint = Color.White)
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text, Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp), color = PlSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun PanelHint(text: String) {
    Text(text, Modifier.padding(horizontal = 8.dp, vertical = 6.dp), color = PlSecondary, fontSize = 13.sp)
}

/** Equal-width grid: [cols] items per row, last row padded so every cell keeps the same width. */
@Composable
private fun <T> SheetGrid(items: List<T>, cols: Int, item: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(cols).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { item(it, Modifier.weight(1f)) }
                repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Pill chip: accent when chosen, outlined otherwise. */
@Composable
internal fun PlChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.primary.copy(alpha = 0.22f) else Color(0x14FFFFFF), FlixMotion.tweenFor(160), label = "plChipBg")
    val shape = RoundedCornerShape(50)
    Box(
        modifier.bounceClick(onClick).heightIn(min = 44.dp).clip(shape).background(bg)
            .border(1.dp, if (selected) cs.primary else Color(0x1FFFFFFF), shape).padding(horizontal = 14.dp),
        Alignment.Center
    ) {
        Text(
            text, color = if (selected) cs.primary else PlSecondary, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1
        )
    }
}

/** Icon-over-label tile for the More sheet. */
@Composable
private fun ActionTile(icon: ImageVector, label: String, sub: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.bounceClick(onClick).heightIn(min = 88.dp).clip(shape).background(PlTile).padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = Color.White)
        Text(label, Modifier.padding(top = 6.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
        if (sub != null) Text(sub, color = PlSecondary, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).bounceClick(onClick).clip(CircleShape).background(PlTile), Alignment.Center) {
        Icon(icon, description, Modifier.size(22.dp), tint = Color.White)
    }
}

/** One grouped card of label / value lines separated by hairlines. */
@Composable
private fun PlayerInfoCard(rows: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(PlTile)) {
        rows.forEachIndexed { i, (k, v) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(PlHairline))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(k, Modifier.weight(1f), color = PlSecondary, fontSize = 14.sp)
                Text(v, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Selectable row: transparent until chosen, then an accent-tinted card with accent text and a check. */
@Composable
private fun SheetRow(label: String, sub: String?, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(if (selected) accent.copy(alpha = 0.15f) else Color.Transparent, FlixMotion.tweenFor(160), label = "rowBg")
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(bg).clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (selected) accent else PlSecondary)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = if (selected) accent else Color.White, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = PlSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Ti.Check, null, Modifier.size(20.dp), tint = accent)
    }
}

@Composable
private fun SheetSlider(label: String, shown: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) { SheetLabel(label) }
        Text(shown, Modifier.padding(end = 8.dp, bottom = 4.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    androidx.compose.material3.Slider(value.coerceIn(range.start, range.endInclusive), onChange, Modifier.padding(horizontal = 8.dp), valueRange = range)
}

/** Which buttons the player shows, their labels and the dimming behind them. */
@Composable
private fun PlayerCustomizeControls() {
    val p = PlayerPrefs
    SheetRow("Button labels", if (p.buttonLabels) "Icons with text" else "Icons only", p.buttonLabels) { p.updateButtonLabels(!p.buttonLabels) }
    SheetSlider("Background dim", "${(p.controlsDim * 100).roundToInt()}%", p.controlsDim, 0f..0.6f) { p.updateControlsDim(it) }
    SheetLabel("Visible buttons")
    PlayerButton.entries.forEach { b -> SheetRow(b.label, null, p.shows(b)) { p.setShown(b, !p.shows(b)) } }
    Spacer(Modifier.height(8.dp))
    PlChip("Reset to default", false, { p.resetControls() }, Modifier.fillMaxWidth())
}

private class TrackOpt(val group: Tracks.Group, val index: Int, val label: String, val sub: String?, val selected: Boolean)

private fun langName(code: String?): String? {
    if (code.isNullOrBlank() || code == "und") return null
    return java.util.Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
}

/** Audio or subtitle tracks of the current stream, one option each. */
private fun trackOptions(tracks: Tracks, type: Int, original: String? = null): List<TrackOpt> {
    val out = ArrayList<TrackOpt>()
    tracks.groups.filter { it.type == type }.forEach { g ->
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            val isOriginal = !original.isNullOrBlank() && sameLanguage(f.language, original)
            val label = (f.label?.takeIf { it.isNotBlank() } ?: langName(f.language) ?: "Track ${out.size + 1}") +
                    if (isOriginal) " (Original)" else ""
            val bits = ArrayList<String>()
            if (!f.label.isNullOrBlank()) langName(f.language)?.let { bits.add(it) }
            if (type == C.TRACK_TYPE_AUDIO) {
                when (f.channelCount) { 1 -> bits.add("Mono"); 2 -> bits.add("Stereo"); 6 -> bits.add("5.1"); 8 -> bits.add("7.1") }
                f.sampleMimeType?.substringAfter('/')?.uppercase()?.let { bits.add(it) }
            }
            out.add(TrackOpt(g, i, label, bits.joinToString(" · ").ifBlank { null }, g.isTrackSelected(i)))
        }
    }
    return out
}

/** "ja" and "jpn" are the same language: compare them as ISO-639-3. */
private fun sameLanguage(a: String?, b: String?): Boolean {
    if (a.isNullOrBlank() || b.isNullOrBlank()) return false
    fun iso3(x: String) = runCatching { java.util.Locale.forLanguageTag(x.substringBefore('-')).isO3Language }.getOrNull()?.takeIf { it.isNotBlank() } ?: x.lowercase()
    return iso3(a) == iso3(b)
}

private fun speedLabel(v: Float): String = (if (v % 1f == 0f) v.toInt().toString() else v.toString().trimEnd('0')) + "×"

private fun signed(secs: Long): String = if (secs >= 0) "+$secs" else "$secs"

private fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** The video plus every subtitle track that came with the stream or from subtitle addons (shown under the CC button). */
/** Network hiccups worth one more try on the same stream before giving up on it. */
/** Closes kept-alive connections, which a provider can still count as someone watching. Off the main thread. */
private fun dropIdleConnections() {
    kotlin.concurrent.thread { runCatching { com.raman.coverflix.data.PlaybackNet.client.connectionPool.evictAll() } }
}

private fun isTransient(e: PlaybackException): Boolean = e.errorCode in setOf(
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    PlaybackException.ERROR_CODE_TIMEOUT
)

private fun mediaItemFor(url: String, ctx: PlayCtx?): MediaItem {
    val subs = ctx?.subtitles.orEmpty().map { t ->
        val path = t.url.substringBefore('?').lowercase()
        val mime = when {
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            path.endsWith(".ttml") || path.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(t.url))
            .setMimeType(mime).setLanguage(t.lang).setLabel(t.label).build()
    }
    val b = MediaItem.Builder().setUri(url).setSubtitleConfigurations(subs)
    // Proxy links often hide the playlist type; naming it saves ExoPlayer a sniffing request before it can start.
    if (url.substringBefore('?').contains(".m3u8", true)) b.setMimeType(MimeTypes.APPLICATION_M3U8)
    return b.build()
}
/** Compact control set drawn over the 16:9 video on the watch page. */
@Composable
private fun InlineControls(
    live: Boolean, playing: Boolean, buffering: Boolean, shownPos: Long, dur: Long, progress: Float, bufFrac: Float,
    step: Int, series: Boolean, hasPrev: Boolean, hasNext: Boolean, showRemaining: Boolean, accent: Color,
    onToggleRemaining: () -> Unit, onMinimize: () -> Unit, onFullscreen: () -> Unit, onPip: () -> Unit, onMore: () -> Unit,
    onPlayPause: () -> Unit, onSeekBy: (Int) -> Unit, onPrev: () -> Unit, onNext: () -> Unit,
    onScrub: (Float) -> Unit, onScrubEnd: (Float) -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.34f)))
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(72.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(88.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))))

        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).bounceClick(onMinimize).clip(CircleShape), Alignment.Center) {
                Icon(Ti.ChevronDown, "Minimise player", Modifier.size(32.dp), tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            if (live) { PlayerLiveBadge(); Spacer(Modifier.width(6.dp)) }
            if (PlayerPrefs.shows(PlayerButton.PIP)) BarAction(Ti.PictureInPicture, "Picture in picture", onPip)
            BarAction(Ti.Adjustments, "Player settings", onMore)
        }

        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (series) EpisodeStep(Ti.SkipPrevious, "Previous episode", hasPrev, 44.dp) { onPrev() }
            if (!live && PlayerPrefs.shows(PlayerButton.SEEK)) SeekDisc(false, step, 50.dp) { onSeekBy(-step) }
            PlayDisc(playing, buffering, 54.dp, onClick = onPlayPause)
            if (!live && PlayerPrefs.shows(PlayerButton.SEEK)) SeekDisc(true, step, 50.dp) { onSeekBy(step) }
            if (series) EpisodeStep(Ti.SkipNext, "Next episode", hasNext, 44.dp) { onNext() }
        }

        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!live) {
                TimeText(fmtTime(shownPos))
                SeekBar(progress, bufFrac, accent, onScrub, onScrubEnd, Modifier.weight(1f).padding(horizontal = 10.dp))
                TimeText(
                    if (showRemaining) "-" + fmtTime((dur - shownPos).coerceAtLeast(0L)) else fmtTime(dur),
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(remember { MutableInteractionSource() }, FocusRing) { onToggleRemaining() }.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            } else Spacer(Modifier.weight(1f))
            BarAction(Ti.Maximize, "Full screen", onFullscreen)
        }
    }
}


/** Search online subtitles for the video that is playing, pick a language and tap a result to download it and switch it on. */
@Composable
private fun ColumnScope.OpenSubsPanel(ctx: PlayCtx, onAttach: (SubtitleTrack) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val query = remember(ctx.videoId, ctx.title.id) { OpenSubtitles.queryFor(ctx) }
    val langs = OpenSubtitles.languages
    var results by remember { mutableStateOf<List<OsSubtitle>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<Long?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, langs, reload) {
        results = null; error = null
        try {
            results = OpenSubtitles.search(query, langs)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn’t search online subtitles"
            results = emptyList()
        }
    }
    SheetLabel("Languages")
    SheetGrid((OpenSubtitles.commonLanguages + langs).distinct(), 4) { code, m ->
        PlChip(code.uppercase(), code in langs, { OpenSubtitles.toggleLanguage(code) }, m)
    }
    SheetLabel(
        if (query.isEpisode) "${query.title} · episode ${query.episode}" else query.title
    )
    val res = results
    val err = error
    when {
        res == null -> PanelHint("Searching online subtitles…")
        err != null -> {
            PanelHint(err)
            SheetRow("Try again", null, false, Ti.Refresh) { reload++ }
        }
        res.isEmpty() -> PanelHint("No subtitles found for these languages. Try another language.")
        else -> res.take(40).forEach { r ->
            val sub = listOfNotNull(
                OpenSubtitles.languageName(r.language),
                if (r.downloads > 0) "${r.downloads} downloads" else null,
                if (r.hearingImpaired) "Hearing impaired" else null,
                if (r.trusted) "Trusted" else null,
                if (r.machineMade) "Machine translated" else null
            ).joinToString(" · ")
            SheetRow(r.title, sub, busy == r.fileId, if (OpenSubtitles.cachedTrack(r) != null) Ti.Check else Ti.Download) {
                if (busy == null) scope.launch {
                    busy = r.fileId
                    try {
                        val t = OpenSubtitles.download(r)
                        onAttach(t)
                        Toast.makeText(context, "Subtitles added", Toast.LENGTH_SHORT).show()
                        onDone()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(context, e.message ?: "Couldn’t download that subtitle", Toast.LENGTH_LONG).show()
                    }
                    busy = null
                }
            }
        }
    }
    PanelHint("Downloads are saved on this phone and reused.")
}