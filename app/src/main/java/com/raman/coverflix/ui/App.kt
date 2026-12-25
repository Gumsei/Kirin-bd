package com.raman.coverflix.ui

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.activity.compose.BackHandler
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.zIndex
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.derivedStateOf
import com.raman.coverflix.data.MediaCollection
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.CompositionLocalProvider
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.Crossfade
import androidx.compose.ui.unit.IntOffset
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PersonRef
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.PlaybackSession
import com.raman.coverflix.data.Prefs
import com.raman.coverflix.data.Title

sealed interface Route {
    data object Tabs : Route
    data object Appearance : Route
    data object Downloads : Route
    data class Detail(val title: Title, val resume: Boolean = false) : Route
    data class Collection(val c: MediaCollection) : Route
    data class Manga(val screen: MangaRoute) : Route
    data class Schedule(val unused: Boolean = true) : Route
    data class Person(val ref: PersonRef) : Route
    data class Sources(val screen: SourceScreen) : Route
}

/** False while a screen is covered by another one (or a tab is hidden): autoplaying carousels and trailers pause. */
val LocalRouteActive = compositionLocalOf { true }

/** False while a page is still animating in: it holds back heavy work until the motion has finished. */
val LocalNavSettled = compositionLocalOf { true }

/** Sign-in redirects (coverflix://anilist, coverflix://mal) arrive here from MainActivity. */
object AuthRedirect {
    var pending by mutableStateOf<Uri?>(null)
}

/** Bumped by MainActivity.onStart: launch and every return to the app trigger a (throttled) anime-list sync. */
object TrackerSignals {
    var started by mutableIntStateOf(0)
    /** Set by MainActivity.onStop; used by the profile lock to decide whether to ask for the PIN again. */
    @Volatile var stoppedAt: Long = 0L
}

/**
 * The screen the viewer left, kept in memory for as long as the process lives. When the activity is rebuilt while the
 * process is still running (reopened after Back, recreated by Android, launcher tapped while it sat in the background),
 * the app comes back exactly as it was: same tab, same pages, same video in the same mode at the same second, playing if
 * it was playing. Once the process is gone this is empty, and a fresh launch starts normally (see PlaybackSession).
 */
private object LiveState {
    class Snap(val tab: Int, val routes: List<Pair<Route, Int>>, val watch: WatchSession?)
    var snap: Snap? = null
    fun take(): Snap? = snap.also { snap = null }
}

/** A notification was tapped: the title to open once the app is on screen (set by MainActivity). */
object OpenRequest {
    var pending by mutableStateOf<Title?>(null)
}

/** One screen above the tabs. Identity (not data equality) so the same title can be opened twice. */
private class NavEntry(val route: Route, val tab: Int, shown: Boolean = false) {
    val p = Animatable(if (shown) 1f else 0f)
    var closing by mutableStateOf(false)
}

private data class Tab(val label: String, val icon: ImageVector?, val iconSolid: ImageVector?, val isProfile: Boolean = false)

/** One Tabler icon family for every destination (24dp, same stroke weight). */
private val tabs = listOf(
    Tab("Movies", Ti.LuClapperboard, Ti.LuClapperboardFilled),
    Tab("Anime", Ti.LuSparkles, Ti.LuSparklesFilled),
    Tab("Manga", Ti.LuBook, Ti.LuBookFilled),
    // The last destination is the active profile's avatar in an accent ring; Settings lives in the Profile tab's top bar.
    Tab("Profile", null, null, isProfile = true)
)

@Composable
fun CoverFlixApp() {
    val ctx = LocalContext.current
    com.raman.coverflix.data.Extras.init(ctx)
    val data = remember { AppData(Prefs(ctx.applicationContext)) }
    remember { DownloadFolder.init(ctx) }
    val haze = rememberHazeState()
    // Process still alive (app was only in the background): come back exactly as it was left.
    val live = remember { LiveState.take().takeIf { data.onboarded } }
    // Process was gone: a video left open last time waits in the mini player, paused, once the app has started normally.
    var cold by remember { mutableStateOf(if (live == null) PlaybackSession.load(ctx.applicationContext).takeIf { data.onboarded } else null) }
    // "Who's watching?" is the first thing you see on every launch, like other streaming apps (survives rotation).
    // Coming back to a live process skips it (the profile lock below still asks again after the chosen time away).
    // Settings -> "Hide profile picker": skip it, unless this profile has a PIN lock (then the PIN is still asked).
    val skipPicker = com.raman.coverflix.data.Extras.hidePicker && data.onboarded && !data.activeProfile.locked
    var picking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(live == null && !skipPicker) }
    // First launch ever: full-screen tutorial + profile creation instead of the picker.
    var onboarding by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!data.onboarded) }
    // Boot animation plays once per launch on top of everything; the app is already composed underneath it.
    var booting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(live == null) }
    // Screens above the tabs. The tabs themselves stay composed underneath, so going back is instant
    // and every scroll position, carousel and loaded row is exactly where you left it.
    val stack = remember { mutableStateListOf<NavEntry>().also { l -> live?.routes?.forEach { (r, t) -> l.add(NavEntry(r, t, shown = true)) } } }
    // The video (watch page, full screen or mini bar) lives above the stack and survives navigating underneath it.
    var watch by remember { mutableStateOf(live?.watch) }
    val watchCovers = watch?.let { it.mode != WatchMode.MINI } == true
    // A fresh launch always opens on Movies.
    var tab by remember { mutableIntStateOf(live?.tab ?: 0) }
    // Leaving (activity rebuilt, Back-exit, Android reclaiming the window): remember everything for the same process.
    // Declared before the video, so the player has already stored its position when this runs.
    DisposableEffect(Unit) {
        onDispose {
            LiveState.snap = LiveState.Snap(
                tab,
                // A detail page opened from "Continue watching" must not start the video a second time when rebuilt.
                stack.filter { !it.closing }.map { e -> (e.route.let { r -> if (r is Route.Detail && r.resume) r.copy(resume = false) else r }) to e.tab },
                watch?.rebuilt()
            )
        }
    }
    // Fresh launch: once onboarding / "Who's watching?" are done, the last video appears in the mini player, paused.
    // Only for the profile that was watching it, so nobody else's progress gets written.
    LaunchedEffect(picking, onboarding) {
        val c = cold ?: return@LaunchedEffect
        if (picking || onboarding) return@LaunchedEffect
        cold = null
        if (watch == null && (c.profile < 0 || c.profile == data.activeProfileId)) {
            watch = WatchSession(c.url, c.title, c.ctx, c.pos, startPaused = true).also { it.mode = WatchMode.MINI }
        }
    }
    LaunchedEffect(data.activeProfileId) {
        com.raman.coverflix.manga.MangaPrefs.init(ctx)
        com.raman.coverflix.manga.MangaStore.load(ctx, data.activeProfileId)
    }
    val bg = MaterialTheme.colorScheme.background
    var barHidden by remember { mutableStateOf(false) }
    val scrollConn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -10f) barHidden = true else if (available.y > 10f) barHidden = false
                return Offset.Zero
            }
        }
    }
    val top = stack.lastOrNull { !it.closing }
    LaunchedEffect(tab, top) { barHidden = false }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun push(r: Route) {
        // A search box underneath keeps its focus, so its keyboard would follow onto the new page.
        // Not on TV, where focus is what the remote moves around.
        if (!FlixLayout.isTv) {
            keyboard?.hide()
            focusManager.clearFocus()
        }
        // A title found by browsing a source opens that source's page, also from "continue watching" and the library.
        val route = if (r is Route.Detail && r.title.src.startsWith(CS_SRC)) Route.Sources(SourceScreen.Item(r.title)) else r
        stack.add(NavEntry(route, tab))
    }
    fun pop() { stack.lastOrNull { !it.closing }?.closing = true }
    fun goProfile(page: String) { stack.clear(); openProfilePage(page); tab = 3; watch?.mode = WatchMode.MINI }
    val open: (Title) -> Unit = { title -> data.addRecent(title); push(Route.Detail(title)) }
    // Tapping a "continue watching" card goes straight back into the show at the right episode and second.
    val resumeTitle: (Title) -> Unit = { title -> data.addRecent(title); push(Route.Detail(title, resume = true)) }
    // On TV a video goes straight to full screen (Back still steps to the watch page, then the mini player).
    fun play(url: String, name: String, pc: PlayCtx?) {
        watch = WatchSession(url, name, pc, 0L).also { if (FlixLayout.isTv) it.mode = WatchMode.FULL }
    }
    /** Closing the player on purpose: the saved session ends here, so the next launch starts at home like normal. */
    fun closeWatch() { PlaybackSession.clear(ctx.applicationContext); watch = null }

    // Double-press Back to exit, on every tab. Registered before everything else, so it has the lowest priority:
    // search bars, profile pages, detail screens, the watch page and its panels all get Back first.
    val activity = ctx as? android.app.Activity
    var exitArmed by remember { mutableStateOf(false) }
    val atRoot = top == null && !picking && !onboarding && !booting && (watch == null || watch?.mode == WatchMode.MINI)
    // First start (or first start after this update): ask Mobile or TV once the boot animation is done.
    val askLayout = !booting && !onboarding && !FlixLayout.chosen
    val tv = FlixLayout.isTv
    LaunchedEffect(exitArmed) { if (exitArmed) { delay(2_000); exitArmed = false } }
    BackHandler(enabled = atRoot) {
        if (exitArmed) activity?.finish() else exitArmed = true
    }
    BackHandler(enabled = top != null) { pop() }

    // A tapped notification opens its title (after the picker, which sits on top anyway).
    val openReq = OpenRequest.pending
    LaunchedEffect(openReq) {
        if (openReq != null) {
            watch?.let { if (it.mode != WatchMode.MINI) it.mode = WatchMode.MINI }
            tab = if (openReq.kind == com.raman.coverflix.data.Kind.ANIME) 1 else 0
            open(openReq)
            OpenRequest.pending = null
        }
    }
    // Live TV (Settings -> Live TV): a tapped channel starts in the normal player, same as a movie or an episode.
    val liveReq = com.raman.coverflix.data.LivePlay.pending
    LaunchedEffect(liveReq) {
        if (liveReq != null) {
            // The playlist's own headers (User-Agent, Referer ...) travel with the stream, like in any IPTV player.
            val live = com.raman.coverflix.data.PlayCtx(
                com.raman.coverflix.data.Title("live:" + liveReq.url, com.raman.coverflix.data.Kind.MOVIE, liveReq.name),
                liveReq.url, liveReq.name, liveReq.headers
            )
            play(liveReq.url, liveReq.name, live)
            com.raman.coverflix.data.LivePlay.pending = null
        }
    }
    // Ask once for permission to post release / trending / airing alerts, after the first screens are out of the way.
    LaunchedEffect(picking, onboarding, booting) {
        if (!picking && !onboarding && !booting) {
            delay(1_200)
            runCatching { activity?.let { ReleaseNotifier.askPermissionOnce(it) } }
        }
    }

    // Back from an AniList / MyAnimeList sign-in.
    val redirect = AuthRedirect.pending
    LaunchedEffect(redirect) {
        if (redirect != null) {
            val msg = data.handleAuthRedirect(redirect)
            if (msg.isNotBlank()) Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            goProfile("accounts")
            // Cleared last: this is the effect's key, so changing it earlier cancels the sign-in half way.
            AuthRedirect.pending = null
        }
    }
    // Quietly sync the anime lists a moment after launch, and again (at most every 10 min) when the app is reopened.
    val started = TrackerSignals.started
    // Profile lock: coming back after being away longer than the chosen time shows the picker (and PIN) again.
    LaunchedEffect(started) {
        val away = TrackerSignals.stoppedAt
        if (away > 0L && data.activeProfile.locked && System.currentTimeMillis() - away >= data.relockSeconds * 1000L) picking = true
    }
    LaunchedEffect(started) {
        delay(2_500)
        runCatching { data.autoSync(force = started <= 1) }
    }
    // Changes made offline (e.g. episodes watched on a plane) are written as soon as connectivity returns.
    DisposableEffect(Unit) {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { data.onNetworkAvailable() }
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(cb) } }
    }

    var pendingUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    // Update checks are switched off for now: they would offer the original project's releases, not this fork's.

    CompositionLocalProvider(
        LocalHaze provides haze, LocalHapticFeedback provides rememberFlixHapticFeedback(),
        LocalOpenSources provides { push(Route.Sources(SourceScreen.Providers)) },
        LocalMiniInset provides 0.dp,
        // TV: every plain clickable shows the white focus ring instead of a ripple nobody can see from the couch.
        LocalIndication provides (if (tv) FocusRing else LocalIndication.current)
    ) {
        // Screens fully hidden under an opaque page (a details page, the full-screen player) are skipped when drawing:
        // a TV box then renders one screen per frame instead of two or three stacked heavy ones.
        val stackCovers by remember { derivedStateOf { stack.any { !it.closing && it.p.value > 0.999f } } }
        val playerCovers = watch?.mode == WatchMode.FULL
        Box(Modifier.fillMaxSize().background(bg).onFocusChanged { TvFocus.hasFocus = it.hasFocus }) {
            Box(
                Modifier.fillMaxSize().nestedScroll(scrollConn)
                    .graphicsLayer { alpha = if (stackCovers || playerCovers) 0f else 1f }
            ) {
                TabsHost(
                    data, tab, { tab = it }, active = top == null && !watchCovers && !picking && !onboarding && !booting && !askLayout,
                    onOpen = open,
                    onResume = resumeTitle,
                    onSchedule = { push(Route.Schedule()) },
                    onCollection = { push(Route.Collection(it)) },
                    onManga = { push(Route.Manga(it)) },
                    onMangaSources = { goProfile("manga_sources") },
                    onAccounts = { goProfile("accounts") },
                    onAppearance = { push(Route.Appearance) },
                    onDownloads = { push(Route.Downloads) },
                    onSwitchProfile = { picking = true },
                    barHidden = barHidden
                )
            }
            val shown = stack.toList()
            shown.forEachIndexed { idx, e ->
                key(e) {
                    NavLayer(
                        e, active = e === top && !watchCovers && !askLayout, bg = bg, onRemove = { stack.remove(e) },
                        hidden = { playerCovers || shown.subList(idx + 1, shown.size).any { !it.closing && it.p.value > 0.999f } }
                    ) {
                        when (val r = e.route) {
                            Route.Tabs -> Unit
                            Route.Appearance -> TabTheme(3) { AppearanceScreen(onBack = { pop() }) }
                            Route.Downloads -> TabTheme(e.tab) { DownloadsScreen(onBack = { pop() }, onPlay = { url, name, pc -> play(url, name, pc) }) }
                            is Route.Schedule -> TabTheme(1) { ScheduleScreen(data, onBack = { pop() }, onOpen = open) }
                            is Route.Detail -> DetailScreen(
                                r.title, data, onBack = { pop() }, onOpen = open, autoResume = r.resume,
                                onPlay = { url, name, pc -> play(url, name, pc) },
                                onSources = { goProfile("sources") },
                                onPerson = { push(Route.Person(it)) }
                            )
                            is Route.Sources -> TabTheme(e.tab) {
                                SourcesScreen(
                                    r.screen, onGo = { push(Route.Sources(it)) }, onBack = { pop() },
                                    onPlay = { url, name, pc -> play(url, name, pc) }
                                )
                            }
                            is Route.Person -> TabTheme(e.tab) { PersonScreen(r.ref, data, onBack = { pop() }, onOpen = open) }
                            is Route.Collection -> TabTheme(e.tab) { CollectionScreen(r.c, data, onBack = { pop() }, onOpen = open) }
                            is Route.Manga -> TabTheme(2) {
                                val openManga = { next: MangaRoute ->
                                    // Migration finishing replaces the search screen, so Back doesn't return to it.
                                    if (r.screen is MangaRoute.Search && r.screen.migrateFrom != null) pop()
                                    push(Route.Manga(next))
                                }
                                when (val screen = r.screen) {
                                    is MangaRoute.Source -> MangaSourceScreen(data, screen, openManga, onBack = { pop() })
                                    is MangaRoute.Search -> MangaSearchScreen(data, screen, openManga, onBack = { pop() })
                                    is MangaRoute.Details -> MangaDetailScreen(screen.key, openManga, onBack = { pop() })
                                    is MangaRoute.Reader -> MangaReaderScreen(screen.key, screen.chapterUrl, onBack = { pop() })
                                    MangaRoute.Extensions -> MangaExtensionsScreen(data, onBack = { pop() })
                                }
                            }
                        }
                    }
                }
            }
            // Bottom nav is covered by detail screens; on the tabs the mini bar sits just above it.
            val miniBottom by animateDpAsState(
                if (top != null) 0.dp else if (tv) 24.dp else if (barHidden) 80.dp else 108.dp, spring(dampingRatio = 1f, stiffness = 400f), label = "miniBottom"
            )
            watch?.let { s ->
                key(s) {
                    // The mini player stays reachable from the tabs with the remote, so it never blocks focus.
                    val reading = (top?.route as? Route.Manga)?.screen is MangaRoute.Reader && s.mode == WatchMode.MINI
                    Box(Modifier.fillMaxSize().offset(x = if (reading) 10_000.dp else 0.dp).tvLayer(active = s.mode != WatchMode.MINI && !askLayout, block = false)) {
                        WatchOverlay(s, data, miniBottom, onClose = { closeWatch() }, onOpenTitle = { t -> s.mode = WatchMode.MINI; open(t) })
                    }
                }
            }
            AnimatedVisibility(
                visible = exitArmed, modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 2 }, exit = fadeOut(tween(200))
            ) {
                val pill = RoundedCornerShape(50)
                Text(
                    "Press back again to exit",
                    Modifier.navigationBarsPadding().padding(bottom = if (tv) 40.dp else if (watch != null) 184.dp else 120.dp)
                        .shadow(10.dp, pill).clip(pill).background(Color(0xE6111113)).border(0.5.dp, Color.White.copy(alpha = 0.12f), pill)
                        .padding(horizontal = 20.dp, vertical = 11.dp),
                    color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                )
            }
            data.listTarget?.let { t -> ListStatusDialog(data, t, onClose = { data.listTarget = null }) }
            data.trackTarget?.let { t ->
                TrackDialog(data, t, onClose = { data.trackTarget = null }, onConnect = { goProfile("accounts") })
            }
            if (onboarding) OnboardingScreen(data) { data.completeOnboarding(); onboarding = false; picking = false }
            else if (picking) WhoIsWatching(data) { picking = false }
            if (booting) ReikaiBootSplash { booting = false }
            if (!booting && !picking && !onboarding && !askLayout) pendingUpdate?.let { ReikaiUpdateDialog(it) { pendingUpdate = null } }
            if (askLayout) LayoutPickerDialog(onDone = { })
            // One question at a time: the folder is asked after the layout, the tutorial and the profile picker.
            else if (!booting && !picking && !onboarding && !DownloadFolder.asked) DownloadFolderDialog()
        }
    }
}

/** Slide-and-fade entrance / exit for one screen above the tabs: a single cheap transform, no re-composition. */
@Composable
private fun NavLayer(
    e: NavEntry, active: Boolean, bg: Color, onRemove: () -> Unit, hidden: () -> Boolean = { false },
    content: @Composable () -> Unit
) {
    val hiddenNow = androidx.compose.runtime.rememberUpdatedState(hidden)
    val covered by remember { derivedStateOf { hiddenNow.value() } }
    var settled by remember { mutableStateOf(e.p.value >= 1f) }
    LaunchedEffect(e.closing) {
        if (e.closing) {
            e.p.animateTo(0f, tween(260, easing = FlixMotion.Exit))
            onRemove()
        } else if (e.p.value < 1f) {
            // Let the new page compose, measure and draw once before the clock starts. Otherwise that slow first frame
            // is counted as animation time: the card opens a little, freezes, then jumps to full size.
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            e.p.animateTo(1f, tween(380, easing = FlixMotion.Enter))
            settled = true
        }
    }
    val origin = remember { androidx.compose.ui.graphics.TransformOrigin(TapOrigin.x, TapOrigin.y) }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val v = e.p.value
                transformOrigin = origin
                scaleX = 0.90f + 0.10f * v; scaleY = scaleX
                clip = v < 0.999f
                shape = RoundedCornerShape(32.dp * (1f - v).coerceIn(0f, 1f))
                // Solid within the first third, and faded as ONE layer: fading each child separately let the tabs show
                // through the artwork and gradients, which looked like flicker. The tiny floor keeps the warm-up frames drawn.
                alpha = if (covered) 0f else (v / 0.35f).coerceIn(if (e.closing) 0f else 0.01f, 1f)
            }
            .background(bg)
            .tvLayer(active)
    ) {
        CompositionLocalProvider(LocalRouteActive provides active, LocalNavSettled provides settled) { content() }
    }
}

/**
 * The four tabs. Each one stays composed once visited (state, scroll and carousels survive tab switches and
 * detail pages); switching only cross-fades, and hidden tabs are measured at zero size so they cost nothing.
 */
@Composable
private fun TabsHost(
    data: AppData, tab: Int, onTab: (Int) -> Unit, active: Boolean,
    onOpen: (Title) -> Unit, onResume: (Title) -> Unit, onSchedule: () -> Unit,
    onCollection: (MediaCollection) -> Unit, onManga: (MangaRoute) -> Unit,
    onMangaSources: () -> Unit, onAccounts: () -> Unit,
    onAppearance: () -> Unit, onSwitchProfile: () -> Unit, onDownloads: () -> Unit,
    barHidden: Boolean = false
) {
    val homeState = rememberLazyListState()
    val animeState = rememberLazyListState()
    val mangaState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var profileMenu by remember { mutableStateOf(false) }
    val pickTab: (Int) -> Unit = { profileMenu = false; onTab(it) }
    val goProfile: (String?) -> Unit = { page ->
        profileMenu = false
        openProfilePage(page)
        onTab(tabs.lastIndex)
    }
    val visited = remember { mutableListOf(tab) }
    if (tab !in visited) visited.add(tab)
    val displayed = visited.toList()
    val selectedIndex = displayed.indexOf(tab)

    val haze = LocalHaze.current
    val tv = FlixLayout.isTv
    // TV: one requester per rail item, so Back (and entering the rail) lands on the current tab.
    val railFocus = remember { List(tabs.size) { androidx.compose.ui.focus.FocusRequester() } }
    var contentFocused by remember { mutableStateOf(false) }
    // TV: Back from inside a tab first moves to the side menu, like Google TV; from the menu it exits as usual.
    BackHandler(enabled = tv && active && contentFocused) { runCatching { railFocus[tab].requestFocus() } }
    Box(Modifier.fillMaxSize().tvLayer(active)) {
      Box(
          Modifier.fillMaxSize().padding(start = if (tv) TvRailWidth else 0.dp)
              // The blur source re-records the whole page every frame; TV has no glass bar to feed, so it is skipped.
              .then(if (haze != null && !tv) Modifier.hazeSource(haze) else Modifier)
              .then(
                  if (tv) Modifier.onFocusChanged { contentFocused = it.hasFocus }
                      // Right from the menu returns to the card that was focused before, not the nearest one.
                      .focusGroup().focusRestorer()
                  else Modifier
              )
      ) {
        // Every visited tab stays composed (scroll, carousels and loaded rows survive),
        // but only the selected one is measured and placed. Switching is instant: no cross-fade, no re-measure of
        // hidden lists, no half-transparent frames while two heavy screens are drawn on top of each other.
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                displayed.forEach { i ->
                    key(i) {
                        Box(Modifier.fillMaxSize().graphicsLayer()) {
                            CompositionLocalProvider(LocalRouteActive provides (active && i == tab)) {
                                TabTheme(i) {
                                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                        when (i) {
                                            0 -> HomeScreen(data, homeState, onOpen, onCollection, onDownloads, onResume)
                                            1 -> AnimeScreen(data, animeState, onOpen, onCollection, onAccounts, onDownloads, onResume, onSchedule)
                                            2 -> MangaScreen(data, mangaState, onManga, onMangaSources)
                                            else -> ProfileScreen(data, onOpen, onAppearance, onSwitchProfile, onManga)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val placeable = measurables[selectedIndex].measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
      }
        TabTheme(tab) {
            if (tv) {
                FlixSideRail(tab, onTab, data.activeProfile, railFocus, Modifier.align(Alignment.CenterStart).zIndex(3f))
            } else {
                ProgressiveBlurEdge(top = false, height = 150.dp, modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f))
                // Dim the page behind the Profile menu; a tap on it, or Back, closes the menu.
                AnimatedVisibility(
                    profileMenu, Modifier.zIndex(2.5f), enter = fadeIn(tween(180)), exit = fadeOut(tween(140))
                ) {
                    BackHandler { profileMenu = false }
                    Box(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { profileMenu = false }
                    )
                }
                FlixBottomBar(
                    tab, pickTab, data.activeProfile, barHidden && !profileMenu,
                    onProfileTap = { profileMenu = !profileMenu },
                    modifier = Modifier.align(Alignment.BottomCenter).zIndex(3f)
                )
                // Three pills rise from the Profile tab, one after the other: Profile, Settings, Live TV.
                Column(
                    Modifier.align(Alignment.BottomEnd).zIndex(3f).navigationBarsPadding()
                        .padding(end = 24.dp, bottom = FlixDims.navHeight + 22.dp),
                    horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileMenuItem(profileMenu, 2, "Live TV", Ti.DeviceTv) { goProfile("m3u") }
                    ProfileMenuItem(profileMenu, 1, "Settings", Ti.Adjustments) { goProfile("settings") }
                    ProfileMenuItem(profileMenu, 0, "Profile", Ti.User) { goProfile(null) }
                }
            }
        }
    }
}

/** One pill of the Profile menu. It rises and fades in a little after the one below it, and drops away quickly. */
@Composable
private fun ProfileMenuItem(visible: Boolean, order: Int, label: String, icon: ImageVector, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val delay = order * 55
    val shape = RoundedCornerShape(50)
    AnimatedVisibility(
        visible,
        enter = fadeIn(tween(180, delayMillis = delay)) +
            slideInVertically(tween(280, delayMillis = delay, easing = FlixMotion.Enter)) { it / 2 } +
            scaleIn(tween(280, delayMillis = delay, easing = FlixMotion.Enter), initialScale = 0.85f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)),
        exit = fadeOut(tween(110)) + slideOutVertically(tween(150)) { it / 3 }
    ) {
        Row(
            Modifier.clip(shape).background(cs.surfaceContainerHighest).border(0.5.dp, Color.White.copy(alpha = 0.12f), shape)
                .bounceClick(Haptic.CLICK, onClick).padding(start = 12.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.16f)), Alignment.Center) {
                Icon(icon, null, Modifier.size(19.dp), tint = cs.primary)
            }
            Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/**
 * Floating capsule glass bar: graphite tint over a real Haze blur (API 31+, opaque graphite below that), a hairline
 * translucent rim and one restrained shadow. A single dark-accent capsule slides behind the selected destination;
 * its icon takes the accent colour and its label turns bright. Inactive items are plain muted icon + label.
 * The Profile destination shows the active profile's avatar inside a round accent-coloured ring.
 */
@Composable
private fun FlixBottomBar(
    selected: Int, onSelect: (Int) -> Unit, profile: com.raman.coverflix.data.UserProfile, collapsed: Boolean,
    onProfileTap: () -> Unit = {}, modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val haze = LocalHaze.current
    val accent by animateColorAsState(cs.primary, tween(250, easing = FlixMotion.Standard), label = "navAccent")
    val shape = RoundedCornerShape(FlixDims.navRadius)
    val blur = android.os.Build.VERSION.SDK_INT >= 31
    val graphite = cs.surfaceContainer
    val idle = Color.White.copy(alpha = 0.50f)
    // Scroll down: the bar shrinks to a slim icon-only capsule; scroll up (or switch tab): it grows back.
    val cRaw by animateFloatAsState(if (collapsed) 1f else 0f, spring(dampingRatio = 1f, stiffness = 420f), label = "navCollapse")
    val c = cRaw.coerceIn(0f, 1f) // spring overshoot would give negative sizes / fractions > 1 and crash
    val barHeight = FlixDims.navHeight - (FlixDims.navHeight - 54.dp) * c
    val widthFraction = 1f - 0.36f * c
    val glass = HazeStyle(
        backgroundColor = graphite,
        tints = listOf(HazeTint(graphite.copy(alpha = 0.78f))),
        blurRadius = 24.dp, noiseFactor = 0.02f
    )

    Box(
        modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 19.dp, vertical = 6.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            Modifier.widthIn(max = 440.dp).fillMaxWidth(widthFraction).height(barHeight)
                .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
                .clip(shape)
                .then(if (haze != null && blur) Modifier.hazeEffect(haze, glass) else Modifier)
                .background(graphite.copy(alpha = if (blur && haze != null) 0f else 0.97f))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
        ) {
            val inset = 5.dp
            val slot = (maxWidth - inset * 2) / tabs.size
            // BitChord-style indicator: one spring, stretching along its travel while it still has ground to cover.
            var drag by remember { mutableFloatStateOf(0f) }
            val target = selected + drag
            val idx by animateFloatAsState(target, spring(dampingRatio = 0.72f, stiffness = 320f), label = "navPill")
            val lag = kotlin.math.abs(target - idx).coerceIn(0f, 1f)
            val current by androidx.compose.runtime.rememberUpdatedState(selected)
            val select by androidx.compose.runtime.rememberUpdatedState(onSelect)
            val slotPx by androidx.compose.runtime.rememberUpdatedState(with(androidx.compose.ui.platform.LocalDensity.current) { slot.toPx() })
            Box(
                Modifier.offset { IntOffset((inset + slot * idx).roundToPx(), 0) }.width(slot).fillMaxHeight()
                    .padding(vertical = inset)
                    .graphicsLayer { scaleX = 1f + lag * 0.16f; scaleY = 1f - lag * 0.08f }
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.14f))
            )
            Row(
                Modifier.fillMaxSize().padding(horizontal = inset).pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragCancel = { drag = 0f },
                        onDragEnd = {
                            val to = kotlin.math.round(current + drag).toInt().coerceIn(0, tabs.lastIndex)
                            drag = 0f
                            if (to != current) select(to)
                        }
                    ) { _, dx -> drag = (drag + dx / slotPx).coerceIn(-current.toFloat(), (tabs.lastIndex - current).toFloat()) }
                }
            ) {
                tabs.forEachIndexed { i, tab ->
                    val sel = i == selected
                    val iconTint by animateColorAsState(if (sel) accent else idle, tween(250, easing = FlixMotion.Standard), label = "navIcon")
                    val labelTint by animateColorAsState(if (sel) accent else idle, tween(250, easing = FlixMotion.Standard), label = "navLabel")
                    val lift by animateFloatAsState(if (sel) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "navLift")
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50))
                            .semantics { role = Role.Tab; this.selected = sel }
                            .bounceClick(if (sel) Haptic.TICK else Haptic.CLICK) {
                                // Profile opens a small menu (Profile, Settings, Live TV) instead of switching straight away.
                                if (tab.isProfile) onProfileTap() else if (!sel) onSelect(i)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.size(28.dp).graphicsLayer { val sc = 1f + 0.06f * lift; scaleX = sc; scaleY = sc }, Alignment.Center) {
                            if (tab.isProfile) {
                                // Avatar in a round ring in the accent colour (dimmer while another tab is selected).
                                val ringAlpha by animateFloatAsState(if (sel) 1f else 0.65f, tween(250, easing = FlixMotion.Standard), label = "navRing")
                                Box(
                                    Modifier.size(28.dp).border(2.dp, accent.copy(alpha = ringAlpha), CircleShape).padding(3.dp),
                                    Alignment.Center
                                ) { ProfilePic(profile, 22.dp, circle = true, ring = false) }
                            } else {
                                val outline = tab.icon!!
                                val solid = tab.iconSolid!!
                                Crossfade(sel, animationSpec = tween(160), label = "navIconFill") { isOn ->
                                    Icon(if (isOn) solid else outline, tab.label, Modifier.size(24.dp), tint = iconTint)
                                }
                            }
                        }
                        // label folds away with the collapse (height + fade), leaving the icon centred
                        Box(
                            Modifier.padding(top = 3.dp * (1f - c)).height(16.dp * (1f - c)).graphicsLayer { alpha = 1f - c }
                                .clip(RoundedCornerShape(0.dp)),
                            Alignment.TopCenter
                        ) {
                            Text(
                                tab.label, maxLines = 1, softWrap = false, color = labelTint,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}


/** Collapsed width of the TV side rail; the tab content is inset by this much. */
private val TvRailWidth = 80.dp
private val TvRailExpanded = 236.dp

/**
 * TV navigation: a slim icon rail on the left that widens with labels while it holds focus (Google TV style).
 * Focused item = solid white pill with dark content; the current tab keeps an accent tint. OK / click switches tab.
 */
@Composable
private fun FlixSideRail(
    selected: Int, onSelect: (Int) -> Unit, profile: com.raman.coverflix.data.UserProfile,
    itemFocus: List<androidx.compose.ui.focus.FocusRequester>, modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var railFocused by remember { mutableStateOf(false) }
    val w by animateDpAsState(if (railFocused) TvRailExpanded else TvRailWidth, spring(dampingRatio = 1f, stiffness = 520f), label = "railWidth")
    val scrim by animateFloatAsState(if (railFocused) 1f else 0f, tween(200), label = "railScrim")
    Box(
        modifier.fillMaxHeight().width(w)
            .background(
                Brush.horizontalGradient(
                    0f to Color.Black,
                    0.55f to Color.Black.copy(alpha = 0.55f + 0.4f * scrim),
                    1f to Color.Black.copy(alpha = 0.85f * scrim)
                )
            )
            .onFocusChanged { railFocused = it.hasFocus }
    ) {
        Column(
            Modifier.fillMaxHeight().padding(horizontal = 16.dp, vertical = 28.dp)
                // Entering the menu lands on the current tab first time, then on wherever it was left.
                .focusGroup().focusRestorer(itemFocus[selected]),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
        ) {
            tabs.forEachIndexed { i, tab ->
                val sel = i == selected
                val src = remember { MutableInteractionSource() }
                val focused by src.collectIsFocusedAsState()
                val bgc by animateColorAsState(
                    when { focused -> Color.White; sel -> cs.primary.copy(alpha = 0.22f); else -> Color.Transparent },
                    tween(140), label = "railItemBg"
                )
                val fg = when { focused -> Color.Black; sel -> cs.primary; else -> Color.White.copy(alpha = 0.62f) }
                Row(
                    Modifier.height(48.dp).then(if (railFocused) Modifier.fillMaxWidth() else Modifier.width(48.dp))
                        .focusRequester(itemFocus[i])
                        .clip(RoundedCornerShape(50)).background(bgc)
                        .semantics { role = Role.Tab; this.selected = sel }
                        .clickable(interactionSource = src, indication = null) { if (!sel) onSelect(i) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(24.dp), Alignment.Center) {
                        if (tab.isProfile) {
                            Box(Modifier.size(24.dp).border(1.5.dp, fg, CircleShape).padding(2.dp), Alignment.Center) {
                                ProfilePic(profile, 20.dp, circle = true, ring = false)
                            }
                        } else {
                            Icon(if (sel || focused) tab.iconSolid!! else tab.icon!!, tab.label, Modifier.size(24.dp), tint = fg)
                        }
                    }
                    if (railFocused) Text(
                        tab.label, Modifier.padding(start = 14.dp), color = fg, maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.titleSmall, fontWeight = if (sel || focused) FontWeight.Bold else FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
