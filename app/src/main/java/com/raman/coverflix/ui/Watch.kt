@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.StreamLang
import com.raman.coverflix.data.Title
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where the video is on screen.
 *  - [INLINE]: the watch page. Video on top (16:9), details, sources and episodes underneath.
 *  - [FULL]: landscape, immersive, the full control set.
 *  - [MINI]: a bar docked above the bottom navigation; the app stays fully usable behind it.
 */
internal enum class WatchMode { INLINE, FULL, MINI }

/**
 * One viewing session. The engine (PlayerScreen) publishes what is going on into it, the three presentations (watch page,
 * full screen, mini bar) read it, and the page talks back through the two request fields. It outlives every mode change,
 * so going full screen or minimising never restarts the stream.
 */
@Stable
internal class WatchSession(
    val url: String, val title: String, val ctx: PlayCtx?, val startAt: Long,
    /** Load the stream but don't start it (the paused mini player shown after a fresh launch). */
    startPaused: Boolean = false
) {
    var mode by mutableStateOf(WatchMode.INLINE)
    /** True until the viewer presses Play: every player built for this session (failover included) starts paused. */
    var holdPaused by mutableStateOf(startPaused)
    /** Last known position of the stream on screen, and whether it was playing when the app went away. */
    @Volatile var lastPos: Long = startAt
    @Volatile var resumePlaying: Boolean = !startPaused

    /** The same session rebuilt for a new activity in the same process: same stream, second, mode and corner. */
    fun rebuilt(): WatchSession = WatchSession(nowUrl, title, now, lastPos, startPaused = !resumePlaying).also {
        it.mode = mode
        it.corner = corner
    }

    /** Docking corner of the mini player: bit 0 = right, bit 1 = bottom (3 = bottom-right). */
    var corner by mutableIntStateOf(3)

    // Published by the engine.
    var player by mutableStateOf<ExoPlayer?>(null)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(true)
    var ready by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var videoHeight by mutableIntStateOf(0)
    var now by mutableStateOf(ctx)
    var nowUrl by mutableStateOf(url)
    var episodes by mutableStateOf<PlayerEpisodes?>(null)
    var about by mutableStateOf(PlayerAbout())

    // Requests from the watch page to the engine: a panel name (SOURCES, AUDIO, SUBTITLES, SPEED, SLEEP, EXTERNAL, MORE, PIP) or an episode.
    var panelRequest by mutableStateOf<String?>(null)
    var episodeRequest by mutableStateOf<PlayerEpisode?>(null)
}

/** Extra bottom room screens should leave while the mini bar is showing, so the last row is never hidden behind it. */
internal val LocalMiniInset = compositionLocalOf { 0.dp }

private val MiniMargin = 12.dp

/**
 * Hosts the player for the whole session. The player composable keeps one position in the tree, and only its size and
 * place change between the three modes, so the stream is never rebuilt when the viewer expands, minimises or rotates.
 *
 * Back: full screen → watch page → mini player. Swipe the video down to minimise, up to go full screen. The mini player
 * is a small floating video: drag it to any corner, tap to expand, fling it off the screen edge (or press ✕) to close.
 */
@Composable
internal fun WatchOverlay(
    session: WatchSession, data: AppData, miniBottom: Dp,
    onClose: () -> Unit, onOpenTitle: (Title) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val mode = session.mode
    val full = mode == WatchMode.FULL
    val inPip = PipHost.inPip
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val listState = rememberLazyListState()

    // 1 = open (page or full screen), 0 = minimised. A new session grows out of its mini corner.
    val open = remember(session) { Animatable(0f) }
    LaunchedEffect(mode) {
        open.animateTo(if (mode == WatchMode.MINI) 0f else 1f, spring(dampingRatio = 1f, stiffness = 380f))
    }
    // Where the mini player has been dragged to, relative to its docked corner.
    val ox = remember(session) { Animatable(0f) }
    val oy = remember(session) { Animatable(0f) }

    val collapse: () -> Unit = {
        session.mode = if (session.mode == WatchMode.FULL) WatchMode.INLINE else WatchMode.MINI
    }
    // Registered before the player, so the player's own panels and dialogs get Back first.
    BackHandler(enabled = mode != WatchMode.MINI) { collapse() }

    // Orientation and system bars follow the mode.
    DisposableEffect(mode, phone) {
        val w = activity?.window
        if (activity != null && w != null) {
            runCatching {
                val c = WindowCompat.getInsetsController(w, w.decorView)
                when (mode) {
                    WatchMode.FULL -> {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        c.hide(WindowInsetsCompat.Type.systemBars())
                    }
                    WatchMode.INLINE -> {
                        activity.requestedOrientation =
                            if (phone) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        c.show(WindowInsetsCompat.Type.systemBars())
                    }
                    WatchMode.MINI -> {
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        c.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
                if (mode != WatchMode.FULL) {
                    keepBarIconsLight(w)
                    // A brightness swipe in full screen only lasts for full screen.
                    val lp = w.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    w.attributes = lp
                }
            }
        }
        onDispose { }
    }
    // Session over: hand the window back exactly as it was.
    DisposableEffect(Unit) {
        onDispose {
            val w = activity?.window
            if (activity != null && w != null) runCatching {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
                WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars())
                keepBarIconsLight(w)
            }
        }
    }
    // The screen stays on while something is playing, in every mode.
    DisposableEffect(session.playing) {
        val w = activity?.window
        if (session.playing) w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    // Turning the phone sideways on the watch page goes full screen, like every video app. After leaving full screen
    // the phone has to come back upright once before it can trigger again, so Back never bounces straight back in.
    DisposableEffect(mode, phone) {
        if (mode != WatchMode.INLINE || !phone) return@DisposableEffect onDispose { }
        var armed = false
        var since = 0L
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                val upright = o <= 30 || o >= 330
                val sideways = o in 60..120 || o in 240..300
                if (upright) { armed = true; since = 0L }
                else if (sideways && armed) {
                    val autoRotate = runCatching {
                        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                    }.getOrDefault(false)
                    if (!autoRotate) { since = 0L; return }
                    val t = android.os.SystemClock.elapsedRealtime()
                    if (since == 0L) since = t
                    else if (t - since > 600L) { since = 0L; armed = false; session.mode = WatchMode.FULL }
                } else since = 0L
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pxW = with(density) { maxWidth.toPx() }
        val pxH = with(density) { maxHeight.toPx() }
        val sTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val sBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val inlineH = minOf(maxWidth * 9f / 16f, maxHeight * 0.62f)
        val topPx = with(density) { sTop.toPx() }
        val inlineHpx = with(density) { inlineH.toPx() }
        val miniW = minOf(maxWidth * 0.52f, 220.dp)
        val miniWpx = with(density) { miniW.toPx() }
        val miniHpx = miniWpx * 9f / 16f
        val marginPx = with(density) { MiniMargin.toPx() }
        val bottomPx = with(density) { (sBottom + miniBottom).toPx() }
        // The four docking corners: bit 0 = right, bit 1 = bottom.
        fun baseX(corner: Int) = if (corner and 1 != 0) pxW - marginPx - miniWpx else marginPx
        fun baseY(corner: Int) = if (corner and 2 != 0) pxH - bottomPx - miniHpx - marginPx else topPx + marginPx
        val dockY = baseY(session.corner)
        val travelPx = (dockY - topPx).coerceAtLeast(1f)

        val pageShown by remember { derivedStateOf { open.value > 0.001f } }

        // ── Watch page: everything under the video ──
        if (!full && !inPip && pageShown) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val p = open.value.coerceIn(0f, 1f)
                        alpha = p
                        translationY = (1f - p) * 48.dp.toPx()
                    }
                    .background(cs.background)
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                WatchPage(session, data, listState, topInset = sTop + inlineH, onOpenTitle = onOpenTitle)
            }
        }

        // ── The player: same place in the tree in every mode, only its rectangle changes ──
        val place: Modifier = if (full || inPip) Modifier.fillMaxSize() else Modifier
            .offset {
                val p = open.value.coerceIn(0f, 1f)
                val mx = baseX(session.corner) + ox.value
                val my = baseY(session.corner) + oy.value
                IntOffset((mx * (1f - p)).roundToInt(), (my + (topPx - my) * p).roundToInt())
            }
            .layout { m, _ ->
                val p = open.value.coerceIn(0f, 1f)
                val w = (miniWpx + (pxW - miniWpx) * p).roundToInt().coerceAtLeast(1)
                val h = (miniHpx + (inlineHpx - miniHpx) * p).roundToInt().coerceAtLeast(1)
                val pl = m.measure(Constraints.fixed(w, h))
                layout(w, h) { pl.place(0, 0) }
            }
        val gestures: Modifier = when {
            inPip || full -> Modifier
            mode == WatchMode.MINI -> Modifier
                .pointerInput(session) { detectTapGestures(onTap = { session.mode = WatchMode.INLINE }) }
                .pointerInput(session, pxW, pxH, bottomPx) {
                    var vx = 0f
                    var vy = 0f
                    detectDragGestures(
                        onDragStart = { vx = ox.value; vy = oy.value },
                        onDragEnd = {
                            val c = session.corner
                            val absX = baseX(c) + vx
                            val absY = baseY(c) + vy
                            val offLeft = absX < -miniWpx * 0.4f
                            val offRight = absX > pxW - miniWpx * 0.6f
                            if (offLeft || offRight) onClose()
                            else {
                                val right = absX + miniWpx / 2f > pxW / 2f
                                val bottom = absY + miniHpx / 2f > pxH / 2f
                                val nc = (if (right) 1 else 0) or (if (bottom) 2 else 0)
                                val rx = absX - baseX(nc)
                                val ry = absY - baseY(nc)
                                session.corner = nc
                                scope.launch {
                                    ox.snapTo(rx); oy.snapTo(ry)
                                    launch { ox.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 380f)) }
                                    oy.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 380f))
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                launch { ox.animateTo(0f) }
                                oy.animateTo(0f)
                            }
                        }
                    ) { change, drag ->
                        change.consume()
                        vx += drag.x
                        vy += drag.y
                        val x = vx
                        val y = vy
                        scope.launch { ox.snapTo(x); oy.snapTo(y) }
                    }
                }
            else -> Modifier.pointerInput(session, travelPx) {
                var cur = 1f
                var up = 0f
                val rise = 72.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { cur = open.value; up = 0f },
                    onDragEnd = {
                        when {
                            cur < 0.8f -> session.mode = WatchMode.MINI
                            up > rise && cur > 0.98f -> session.mode = WatchMode.FULL
                            else -> scope.launch { open.animateTo(1f, spring(dampingRatio = 1f, stiffness = 500f)) }
                        }
                    },
                    onDragCancel = { scope.launch { open.animateTo(1f, spring(dampingRatio = 1f, stiffness = 500f)) } }
                ) { change, dy ->
                    change.consume()
                    if (dy < 0f && cur >= 0.999f) up -= dy
                    cur = (cur - dy / travelPx).coerceIn(0f, 1f)
                    val target = cur
                    scope.launch { open.snapTo(target) }
                }
            }
        }
        Box(
            place
                .graphicsLayer {
                    val p = open.value.coerceIn(0f, 1f)
                    if (!full && !inPip && p < 0.999f) {
                        shape = RoundedCornerShape((14f * (1f - p)).dp)
                        clip = true
                        shadowElevation = 14.dp.toPx() * (1f - p)
                    }
                }
                .background(Color.Black)
                .then(gestures)
        ) {
            val embed = session.now?.embed == true
            if (embed) EmbedPlayer(session, data) else PlayerScreen(session, data, collapse)
            // A WebView swallows touches, so the mini player needs its own layer to be tapped and dragged.
            if (embed && mode == WatchMode.MINI) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { session.mode = WatchMode.INLINE } })
            if (mode == WatchMode.MINI && !inPip) MiniControls(session, onClose)
        }
    }
}

/** Over the floating video: play / pause in the middle, ✕ top-right, a hairline of progress along the bottom. */
@Composable
private fun MiniControls(session: WatchSession, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val prog by animateFloatAsState(session.progress, tween(450), label = "miniProg")
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
        Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).bounceClick(onClose)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
            Alignment.Center
        ) { Icon(Ti.X, "Close player", Modifier.size(15.dp), tint = Color.White) }
        // TV: the mini player can't be tapped open, so it gets an expand button the remote can reach.
        if (FlixLayout.isTv) Box(
            Modifier.align(Alignment.TopStart).padding(6.dp).size(26.dp).bounceClick { session.mode = WatchMode.FULL }
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
            Alignment.Center
        ) { Icon(Ti.Maximize, "Open player", Modifier.size(15.dp), tint = Color.White) }
        if (session.now?.embed != true) {
        val toggle: () -> Unit = {
            val p = session.player
            if (p != null) {
                if (p.isPlaying) p.pause() else {
                    if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
                    p.play()
                }
            }
        }
        Box(
            Modifier.align(Alignment.Center).size(40.dp).bounceClick(toggle).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
            Alignment.Center
        ) {
            if (session.buffering && !session.ready) FlixSpinner(Modifier.size(20.dp), Color.White, strokeWidth = 2.dp)
            else Icon(if (session.playing) Ti.Pause else Ti.Play, if (session.playing) "Pause" else "Play", Modifier.size(20.dp), tint = Color.White)
        }
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.5.dp).background(Color.White.copy(alpha = 0.2f)))
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(prog.coerceIn(0f, 1f)).height(2.5.dp).background(cs.primary))
    }
}

/** "S1E3" for a label of "Show · S1E3"; null when the label adds nothing to the title. */
private fun episodeCode(ctx: PlayCtx?): String? {
    if (ctx == null) return null
    val name = ctx.title.name
    return ctx.label.removePrefix("$name · ").removePrefix(name).trim().takeIf { it.isNotBlank() }
}

private fun qualityLabel(h: Int): String = when {
    h >= 2160 -> "4K"
    h >= 1080 -> "1080p"
    h >= 720 -> "720p"
    h >= 480 -> "480p"
    else -> "${h}p"
}

// ─────────────────────────────── Watch page ───────────────────────────────

/**
 * Everything under the inline video, laid out like the details page: title and episode, rating / year / runtime / status
 * pills, what is playing (quality, source, language), quick actions, Up next, the story, every episode, trailers, cast,
 * relations, "More like this" and the info table.
 */
@Composable
private fun WatchPage(
    session: WatchSession, data: AppData, listState: LazyListState, topInset: Dp, onOpenTitle: (Title) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val c = session.now
    val t = c?.title
    val about = session.about
    val detail = about.detail
    val eps = session.episodes
    val live = c == null
    val isShow = c != null && (c.streamType == "series" || c.streamType == "anime")
    val nextEp = if (c != null && eps != null) eps.next(c.videoId) else null
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The website has its own source, audio, subtitle and speed controls inside the player.
    val embed = c?.embed == true
    val canSwitch = !embed && c != null && c.streamType.isNotBlank() && !c.title.src.startsWith(CS_SRC)
    val canDownload = !embed && c != null && session.nowUrl.startsWith("http") && !session.nowUrl.startsWith("http://127.0.0.1")
    val ask: (String) -> Unit = { name -> if (session.player != null) session.panelRequest = name }
    val play: (PlayerEpisode) -> Unit = { e ->
        FlixHaptics.perform(view, Haptic.CLICK)
        session.player?.pause()
        session.episodeRequest = e
    }
    val openUrl: (String) -> Unit = { u ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val pad = 20.dp
    val pageScope = rememberCoroutineScope()
    var compact by remember { mutableStateOf(compactEpisodes(context)) }
    val overview = t?.overview.orEmpty()
    val genres = detail?.genres.orEmpty()
    val hasEpisodes = isShow && eps != null && (eps.shown.isNotEmpty() || eps.loading || eps.tabs.isNotEmpty())
    // Index of the "Episodes" header in the list below (title, actions, up next?, autoplay?, about?).
    val episodesIndex = 2 + (if (nextEp != null) 1 else 0) + (if (isShow && !embed) 1 else 0) +
        (if (overview.isNotBlank() || genres.isNotEmpty()) 1 else 0)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(top = topInset),
        contentPadding = PaddingValues(bottom = navBottom + 36.dp)
    ) {
        // Title block.
        item {
            Column(Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 16.dp)) {
                Text(
                    t?.name ?: session.title, color = cs.onSurface, fontSize = 22.sp, lineHeight = 27.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                val ep = listOfNotNull(episodeCode(c), about.episodeTitle).joinToString("  •  ")
                if (ep.isNotBlank()) Text(
                    ep, Modifier.padding(top = 4.dp), color = cs.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (t != null) {
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rememberShownRating(t)?.let { r -> if (r.imdb) ImdbBadge(r.value, Modifier.padding(end = 4.dp)) else RatingPill(r.value) }
                        if (t.year.isNotBlank()) InfoPill(t.year, cs.surfaceContainerHigh, cs.onSurface.copy(alpha = 0.9f))
                        detail?.runtime?.takeIf { it.isNotBlank() }?.let { InfoPill(it, cs.surfaceContainerHigh, cs.onSurface.copy(alpha = 0.9f)) }
                        StatusPill(detail?.status?.takeIf { it.isNotBlank() } ?: t.status)
                    }
                }
                Row(
                    Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    if (live) WpTag("LIVE", null, accent = true)
                    if (session.videoHeight > 0) WpTag(qualityLabel(session.videoHeight), null)
                    c?.source?.takeIf { it.isNotBlank() }?.let { WpTag(it, Ti.Server) }
                    c?.language?.let { StreamLang.of(it) }?.takeIf { it != StreamLang.ANY }?.let { WpTag(it.label, Ti.Headphones) }
                    if (session.failed) WpTag("Can’t play", Ti.InfoCircle, accent = true)
                }
                detail?.tagline?.takeIf { it.isNotBlank() }?.let {
                    Text(it, Modifier.padding(top = 12.dp), color = cs.onSurfaceVariant, fontSize = 14.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                }
            }
        }

        // Quick actions.
        item {
            Row(
                Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()).padding(horizontal = pad),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WpAction(Ti.Maximize, "Full screen") { session.mode = WatchMode.FULL }
                if (hasEpisodes) WpAction(Ti.LayoutGrid, "Episodes") {
                    FlixHaptics.perform(view, Haptic.TICK)
                    pageScope.launch { runCatching { listState.animateScrollToItem(episodesIndex) } }
                }
                if (canSwitch) WpAction(Ti.Server, "Sources") { ask("SOURCES") }
                if (!embed) {
                    WpAction(Ti.Headphones, "Audio") { ask("AUDIO") }
                    WpAction(Ti.Captions, "Subtitles") { ask("SUBTITLES") }
                    WpAction(Ti.PlayerForward, "Speed") { ask("SPEED") }
                    WpAction(Ti.PictureInPicture, "Pop out") { ask("PIP") }
                    WpAction(Ti.Moon, "Sleep timer") { ask("SLEEP") }
                }
                if (canDownload) WpAction(Ti.Download, "Download") { c?.let { DownloadStore.start(context, it, session.nowUrl) } }
                if (!embed) WpAction(Ti.ExternalLink, "External player") { ask("EXTERNAL") }
                if (t != null) WpAction(Ti.InfoCircle, "Details") { onOpenTitle(t) }
            }
        }

        // Up next + autoplay.
        if (nextEp != null) item {
            val still = nextEp.still ?: t?.backdrop ?: t?.poster
            Row(
                Modifier.padding(start = pad, end = pad, top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(cs.surfaceContainer).clickable { play(nextEp) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(112.dp).height(63.dp).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh), Alignment.Center) {
                    if (still != null) AsyncImage(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                        Icon(Ti.Play, null, Modifier.size(16.dp), tint = Color.White)
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("UP NEXT", color = cs.primary, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp)
                    Text(nextEp.code, Modifier.padding(top = 2.dp), color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(nextEp.name, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (isShow && !embed) item {
            Row(Modifier.padding(horizontal = pad, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Autoplay next episode", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Plays the next episode when this one ends", color = cs.onSurfaceVariant, fontSize = 12.sp)
                }
                WpToggle(PlayerPrefs.autoNext) { PlayerPrefs.updateAutoNext(it) }
            }
        }

        // The story.
        if (overview.isNotBlank() || genres.isNotEmpty()) item {
            var expanded by remember(t?.key) { mutableStateOf(false) }
            Column(
                Modifier.padding(start = pad, end = pad, top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(cs.surfaceContainer).clickable { expanded = !expanded }.animateContentSize().padding(16.dp)
            ) {
                Text("About", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (overview.isNotBlank()) Text(
                    overview, Modifier.padding(top = 6.dp), color = cs.onSurface.copy(alpha = 0.82f), fontSize = 14.sp, lineHeight = 21.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis
                )
                if (genres.isNotEmpty()) Row(
                    Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) { genres.forEach { WpTag(it, null) } }
                if (overview.length > 180) Text(
                    if (expanded) "Show less" else "More", Modifier.padding(top = 8.dp), color = cs.primary,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        // Every episode of the show.
        if (hasEpisodes && eps != null) {
            item {
                Row(Modifier.padding(start = pad, end = pad, top = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("Episodes", Modifier.padding(top = 22.dp, bottom = 12.dp))
                    if (eps.shown.isNotEmpty()) Text("  ${eps.shown.size}", Modifier.padding(top = 10.dp), color = cs.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (eps.shown.isNotEmpty()) FlixChip(
                        if (compact) "List" else "Compact", compact,
                        { compact = !compact; saveCompactEpisodes(context, compact); FlixHaptics.perform(view, Haptic.TICK) },
                        Modifier.padding(top = 10.dp)
                    )
                }
            }
            if (eps.tabs.isNotEmpty()) item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    items(eps.tabs) { tab -> PlChip(tab.name, tab.id == eps.selected, { eps.select(tab.id) }) }
                }
            }
            if (eps.shown.isEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), Alignment.Center) {
                    if (eps.loading) FlixSpinner(Modifier.size(30.dp), strokeWidth = 2.5.dp)
                    else Text("No episodes found", color = cs.onSurfaceVariant, fontSize = 14.sp)
                }
            } else if (compact) item {
                // Numbered boxes; the one playing is filled with the accent colour.
                val byNumber = eps.shown.filter { it.number > 0 }.distinctBy { it.number }
                val current = byNumber.firstOrNull { c != null && it.request.id == c.videoId }?.number
                if (byNumber.size == eps.shown.size) EpisodeGrid(
                    byNumber.map { it.number }, current = current, box = 50.dp,
                    modifier = Modifier.padding(horizontal = pad, vertical = 4.dp)
                ) { n -> byNumber.firstOrNull { it.number == n }?.let { e -> if (n != current) play(e) } }
                else EpisodeGrid(
                    eps.shown.indices.map { it + 1 }, current = eps.shown.indexOfFirst { c != null && it.request.id == c.videoId }.takeIf { it >= 0 }?.plus(1),
                    box = 50.dp, modifier = Modifier.padding(horizontal = pad, vertical = 4.dp)
                ) { n -> eps.shown.getOrNull(n - 1)?.let { e -> if (c == null || e.request.id != c.videoId) play(e) } }
            } else items(eps.shown) { e ->
                val now = c != null && e.request.id == c.videoId
                WpEpisodeRow(e, now, t?.backdrop ?: t?.poster) { if (!now) play(e) }
            }
        }

        // Trailers.
        detail?.videos?.takeIf { it.isNotEmpty() }?.let { vids ->
            item {
                SectionHeader("Trailers", Modifier.padding(start = pad, top = 26.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(vids) { v ->
                        Column(Modifier.width(236.dp).bounceClick(Haptic.CLICK) { openUrl(v.url) }) {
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
                                color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                            )
                            Text(v.type, Modifier.padding(start = 2.dp), color = cs.onSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Cast.
        detail?.cast?.takeIf { it.isNotEmpty() }?.let { cast ->
            item {
                SectionHeader("Cast", Modifier.padding(start = pad, top = 26.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(cast) { m ->
                        Column(Modifier.width(90.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(78.dp).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.08f)), Alignment.Center) {
                                Text(
                                    m.name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() },
                                    color = cs.onSurface.copy(alpha = 0.8f), fontSize = 22.sp, fontWeight = FontWeight.Black
                                )
                                if (m.photo != null) AsyncImage(m.photo, m.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                            Text(
                                m.name, Modifier.padding(top = 8.dp), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                m.role.ifBlank { " " }, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                color = cs.onSurfaceVariant, fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        // Related entries (anime).
        detail?.relations?.takeIf { it.isNotEmpty() }?.let { rel ->
            item {
                SectionHeader("Relations", Modifier.padding(start = pad, top = 26.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(rel) { (label, title) ->
                        Column(Modifier.width(112.dp).bounceClick { onOpenTitle(title) }) {
                            AsyncImage(
                                title.poster, title.name,
                                Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh),
                                contentScale = ContentScale.Crop
                            )
                            Text(title.name, Modifier.padding(top = 8.dp), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(label, color = cs.onSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // More like this.
        detail?.similar?.takeIf { it.isNotEmpty() }?.let { sim ->
            item {
                SectionRow(
                    "More like this", sim, onOpenTitle,
                    isSaved = { data.isWatched(it) }, onToggle = { data.toggleWatch(it) }
                )
            }
        }

        // Info table, as on the details page.
        item {
            val shownRating = if (t != null) rememberShownRating(t) else null
            val rows = buildList {
                detail?.info?.let { addAll(it) }
                if (t != null && detail?.info.isNullOrEmpty()) {
                    if (t.year.isNotBlank()) add("Year" to t.year)
                    (detail?.status?.takeIf { it.isNotBlank() } ?: t.status).takeIf { it.isNotBlank() }?.let { add("Status" to it) }
                    detail?.runtime?.takeIf { it.isNotBlank() }?.let { add("Runtime" to it) }
                }
                shownRating?.let { add((if (it.imdb) "IMDb rating" else "Rating") to "★ ${"%.1f".format(it.value)}") }
                detail?.genres?.takeIf { it.isNotEmpty() }?.let { add("Genres" to it.joinToString(", ")) }
            }.distinctBy { it.first }
            if (rows.isNotEmpty()) Column(Modifier.padding(horizontal = pad)) {
                SectionHeader("Details", Modifier.padding(top = 26.dp, bottom = 12.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainerHigh.copy(alpha = 0.48f))
                        .border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
                ) {
                    rows.forEachIndexed { i, (label, value) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.Top) {
                            Text(label, Modifier.width(112.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
                            Text(value, Modifier.weight(1f), color = cs.onSurface, textAlign = TextAlign.End, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (i < rows.lastIndex) Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(cs.outlineVariant.copy(alpha = 0.35f)))
                    }
                }
            }
        }
    }
}

/** Small info pill: quality, source, language, genre. */
@Composable
private fun WpTag(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, accent: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(if (accent) cs.primary.copy(alpha = 0.18f) else cs.surfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(13.dp), tint = if (accent) cs.primary else cs.onSurfaceVariant)
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = if (accent) cs.primary else cs.onSurface.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Icon + label pill in the quick-action row. */
@Composable
private fun WpAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.height(40.dp).bounceClick(onClick).clip(shape).background(cs.surfaceContainer).border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = cs.onSurface)
        Text(label, Modifier.padding(start = 8.dp), color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun WpToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(if (checked) accent else Color(0xFF3A3B46), tween(180), label = "wpToggleBg")
    val x by animateDpAsState(if (checked) 20.dp else 2.dp, tween(180), label = "wpToggleX")
    Box(
        Modifier.width(44.dp).height(26.dp).clip(RoundedCornerShape(50)).background(bg).clickable { onChange(!checked) },
        Alignment.CenterStart
    ) {
        Box(Modifier.offset(x = x).size(22.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun WpEpisodeRow(e: PlayerEpisode, now: Boolean, fallbackArt: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val art = e.still ?: fallbackArt
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 2.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (now) cs.primary.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.5.dp, if (now) cs.primary else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(116.dp).height(65.dp).clip(RoundedCornerShape(10.dp)).background(cs.surfaceContainerHigh), Alignment.Center) {
            if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (now) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
                NowPlayingBars(cs.primary)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                if (now) "${e.code}  •  NOW PLAYING" else e.code, color = if (now) cs.primary else cs.onSurfaceVariant,
                fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
            Text(
                e.name, Modifier.padding(top = 2.dp), color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
