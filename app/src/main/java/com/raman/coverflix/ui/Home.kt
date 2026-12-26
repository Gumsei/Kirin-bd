@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.raman.coverflix.ui

import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.pow
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.rememberUpdatedState
import com.raman.coverflix.data.Kind
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.MediaCollection
import com.raman.coverflix.data.RowStyle
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.kindLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared "hero + rows" page used by Movies and Anime: stretchy hero on top, rows below, glass top bar. */
@Composable
fun HeroFeed(
    listState: LazyListState,
    title: String, subtitle: String, icon: ImageVector,
    refreshing: Boolean, onRefresh: () -> Unit,
    topActions: @Composable (solid: Float) -> Unit,
    hero: @Composable (height: Dp, stretch: HeroStretchState, scrollOffset: () -> Int) -> Unit,
    content: LazyListScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val heroHeight = (LocalConfiguration.current.screenHeightDp * FlixDims.HERO_SCREEN_FRACTION).dp.coerceIn(FlixDims.heroMin, FlixDims.heroMax)
    val heroPx = with(density) { heroHeight.toPx() }
    val refreshPx = with(density) { 64.dp.toPx() }

    // Overscroll at the top stretches the hero. Letting go past the threshold refreshes the feed.
    val stretch = rememberHeroStretchState(
        maxStretch = 200.dp,
        onRelease = { px -> if (px >= refreshPx && !refreshing) onRefresh() }
    ) { !listState.canScrollBackward }

    val scrollOffset: () -> Int = { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else 0 }
    // 0 over the hero, 1 once the hero has scrolled away: drives the top bar's solid background.
    val barProgress by remember(heroPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else ((listState.firstVisibleItemScrollOffset - heroPx * 0.5f) / (heroPx * 0.3f)).coerceIn(0f, 1f)
        }
    }
    val pullVisible by remember { derivedStateOf { stretch.stretchPx > 8f } }

    Box(Modifier.fillMaxSize()) {
        val spinnerShown = refreshing || pullVisible
        val glassHaze = dev.chrisbanes.haze.rememberHazeState()
        val canBlur = android.os.Build.VERSION.SDK_INT >= 31 && !FlixLayout.isTv
        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(stretch.nestedScrollConnection)
                // Recorded for blurring only while the spinner is on screen, so normal scrolling costs nothing extra.
                .then(if (canBlur && spinnerShown) Modifier.hazeSource(glassHaze) else Modifier),
            state = listState, contentPadding = PaddingValues(bottom = (if (FlixLayout.isTv) 56.dp else 150.dp) + LocalMiniInset.current)
        ) {
            item(key = "hero") { hero(heroHeight, stretch, scrollOffset) }
            content()
        }

        ProgressiveBlurEdge(top = true, height = 100.dp, modifier = Modifier.align(Alignment.TopCenter), alpha = { barProgress })
        FlixTopBar(
            title, barProgress, Modifier.align(Alignment.TopCenter),
            scrollPx = { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else Int.MAX_VALUE / 2 }
        ) { topActions(barProgress) }

        // Appears as you overpull (grows with the stretch) and spins while the feed refreshes.
        if (spinnerShown) {
            androidx.compose.foundation.layout.Box(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp).size(48.dp)
                    .graphicsLayer {
                        val s = if (refreshing) 1f else (0.5f + 0.5f * (stretch.stretchPx / refreshPx)).coerceIn(0f, 1f)
                        scaleX = s; scaleY = s
                        alpha = if (refreshing) 1f else (stretch.stretchPx / refreshPx).coerceIn(0f, 1f)
                    }
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .then(
                        if (canBlur) Modifier.hazeEffect(
                            glassHaze,
                            dev.chrisbanes.haze.HazeStyle(
                                backgroundColor = cs.background,
                                tints = listOf(dev.chrisbanes.haze.HazeTint(cs.surfaceContainerHigh.copy(alpha = 0.42f))),
                                blurRadius = 24.dp, noiseFactor = 0.02f
                            )
                        ) else Modifier.background(cs.surfaceContainerHigh.copy(alpha = 0.72f))
                    )
                    .border(0.75.dp, Color.White.copy(alpha = 0.16f), androidx.compose.foundation.shape.CircleShape),
                Alignment.Center
            ) {
                FlixSpinner(
                    Modifier.size(24.dp), color = cs.primary, strokeWidth = 2.5.dp,
                    progress = if (refreshing) null else (stretch.stretchPx / refreshPx).coerceIn(0f, 1f)
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    data: AppData, listState: LazyListState, onOpen: (Title) -> Unit,
    onCollection: (MediaCollection) -> Unit = {}, onDownloads: () -> Unit = {}, onResume: (Title) -> Unit = onOpen
) {
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    BackHandler(enabled = searching) { searching = false }
    LaunchedEffect(data.tmdbKey, data.addons.size) { data.loadHome() }
    val hero = data.heroItems
    val continuingMovies = continueItems(data, ContinueScope.MOVIES)
    val continuingSeries = continueItems(data, ContinueScope.SERIES)
    val pager = rememberPagerState(pageCount = { hero.size })
    val visible = data.rowOrder.filter { data.rowStyles[it] != RowStyle.HERO && data.rows[it]?.isNotEmpty() == true }

    Box(Modifier.fillMaxSize()) {
    HeroFeed(
        listState, "Movies", "Movies, series & more", Ti.Play,
        refreshing = data.refreshing, onRefresh = { data.refreshHome() },
        topActions = { solid ->
            GlassIconButton(Ti.Download, "Downloads", onDownloads, solid = solid)
            GlassIconButton(Ti.Search, "Search movies", { searching = true }, solid = solid)
        },
        hero = { h, stretch, off -> HeroPager(hero, h, stretch, off, pager, data, onOpen) }
    ) {
        if (continuingMovies.isNotEmpty()) item(key = "continue-movies") { ContinueRow(continuingMovies, data, ContinueScope.MOVIES, onResume) }
        if (continuingSeries.isNotEmpty()) item(key = "continue-series") { ContinueRow(continuingSeries, data, ContinueScope.SERIES, onResume) }
        if (data.languageCollections.isNotEmpty()) item(key = "langChips") {
            val langs = data.languageCollections
            BrowseChips("Browse by language", langs.map { it.title }) { onCollection(langs[it]) }
        }
        visible.forEachIndexed { index, name ->
            item(key = name) {
                SectionRow(
                    name, data.rows[name].orEmpty(), onOpen,
                    style = data.rowStyles[name] ?: RowStyle.POSTER,
                    isSaved = { data.isWatched(it) },
                    onToggle = { data.toggleWatch(it) },
                    onSeeAll = data.rowMore[name]?.let { c -> { onCollection(c) } }
                )
            }
            if (index == 5 && data.genreCollections.isNotEmpty()) item(key = "genreChips") {
                val gs = data.genreCollections
                BrowseChips("Browse by genre", gs.map { it.title }) { onCollection(gs[it]) }
            }
        }
        if (data.rowsLoading && visible.isEmpty()) {
            item { SkeletonRow() }
            item { SkeletonRow(landscape = true) }
            item { SkeletonRow() }
        }
        if (data.loadFailed && !data.rowsLoading) item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Note("Couldn’t load the feed. Check your connection and try again.")
                BouncyButton("Retry", Ti.Refresh, { data.refreshHome() })
            }
        }
    }
    if (searching) SearchOverlay { SearchScreen(data, SearchScope.MOVIES, onBack = { searching = false }, onOpen = onOpen) }
    }
}

/**
 * The one tab title style (Movies, Anime, Manga, Profile), Otavue-style: heavy white lettering with two thin red
 * brush strokes — a blade slashing up through the first letter and a tapered swoosh under the rest, both drawn
 * behind the text. Both strokes are drawn in quickly when the title appears.
 */
@Composable
fun FlixScreenTitle(text: String, modifier: Modifier = Modifier) {
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val ink = remember(text) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(text) { ink.animateTo(1f, tween(520, delayMillis = 120, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    Box(
        modifier.drawWithContent {
            val l = layout
            if (l == null || text.isEmpty() || l.lineCount == 0) { drawContent(); return@drawWithContent }
            val seed = text.hashCode()
            fun j(i: Int) = (((seed * 31 + i * 17) and 0xFF) / 255f) - 0.5f
            val w = l.size.width.toFloat().coerceAtMost(size.width)
            val g = l.getBoundingBox(0)
            val base = l.getLineBaseline(0)
            val capTop = base - (base - l.getLineTop(0)) * 0.72f
            val red = ReikaiRed.copy(alpha = 0.97f)
            val p = ink.value

            translate(left = 4.dp.toPx()) {
                // Underline swoosh (behind): starts under the first letter, sweeps right, thickest early, sharp tail.
                if (text.length > 1) {
                    val y = base + 3.5f.dp.toPx()
                    drawPath(
                        brushBlade(
                            Offset(g.left + g.width * 0.55f, y + 1.dp.toPx()), Offset(w + 4.dp.toPx(), y - 1.5f.dp.toPx()),
                            bow = -2.5f.dp.toPx(), thick = 3.2f.dp.toPx(), peak = 0.3f, upTo = ((p - 0.25f) / 0.75f).coerceIn(0f, 1f),
                            rough = 0.5f.dp.toPx(), j = ::j
                        ), red
                    )
                }
                // Slash (behind): low-left of the first letter up to its upper-right, thickest near the top.
                drawPath(
                    brushBlade(
                        Offset(g.left - 5.dp.toPx(), base - (base - capTop) * 0.18f),
                        Offset(g.right + 6.dp.toPx(), capTop + (base - capTop) * 0.22f),
                        bow = 1.dp.toPx(), thick = 3.6f.dp.toPx(), peak = 0.72f, upTo = (p / 0.6f).coerceIn(0f, 1f),
                        rough = 0.4f.dp.toPx(), j = { j(it + 90) }
                    ), red
                )
            }
            drawContent()
        }
    ) {
        Text(
            text, Modifier.padding(start = 4.dp, bottom = 7.dp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout = it },
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.Black,
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 6f)
            )
        )
    }
}

/**
 * A tapered brush blade along a gently bowed line from [a] to [b]: pointed at both ends, widest at [peak] (0..1),
 * with a little stable raggedness. [upTo] (0..1) draws only the first part, for the ink-in animation.
 */
internal fun brushBlade(
    a: Offset, b: Offset, bow: Float, thick: Float, peak: Float, upTo: Float, rough: Float, j: (Int) -> Float
): androidx.compose.ui.graphics.Path {
    val path = androidx.compose.ui.graphics.Path()
    if (upTo <= 0f) return path
    val dx = b.x - a.x; val dy = b.y - a.y
    val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val nx = -dy / len; val ny = dx / len
    val ctrl = Offset((a.x + b.x) / 2f + nx * bow, (a.y + b.y) / 2f + ny * bow)
    val exp = (kotlin.math.ln(0.5) / kotlin.math.ln(peak.toDouble())).toFloat()
    val steps = 24
    val upper = ArrayList<Offset>(steps + 1); val lower = ArrayList<Offset>(steps + 1)
    for (i in 0..steps) {
        val t = i / steps.toFloat() * upTo
        val u = 1f - t
        val x = u * u * a.x + 2 * u * t * ctrl.x + t * t * b.x
        val y = u * u * a.y + 2 * u * t * ctrl.y + t * t * b.y
        // Width profile: 0 at both ends, max at peak; the animated head stays blunt-ish so it reads as ink flowing.
        val half = thick / 2f * kotlin.math.sin(Math.PI * t.toDouble().pow(exp.toDouble())).toFloat().coerceAtLeast(0f)
        upper += Offset(x + nx * (half + j(i) * rough), y + ny * (half + j(i) * rough))
        lower += Offset(x - nx * (half + j(i + 50) * rough), y - ny * (half + j(i + 50) * rough))
    }
    path.moveTo(upper[0].x, upper[0].y)
    for (pt in upper.drop(1)) path.lineTo(pt.x, pt.y)
    for (pt in lower.asReversed()) path.lineTo(pt.x, pt.y)
    path.close()
    return path
}

/**
 * Top bar shared by the feed tabs (34dp logo, 25sp title, 42dp buttons), the tab name on the left and the actions on
 * the right. It eases in when a tab opens (slide + fade, buttons popping in one after
 * another) and the title cross-fades with a small vertical slide when it changes. The fade behind it comes from
 * [ProgressiveBlurEdge].
 */
@Composable
fun FlixTopBar(
    title: String, progress: Float,
    modifier: Modifier = Modifier, scrollPx: () -> Int = { 0 }, leading: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    // 0 → 1 once, when the bar first appears; drives the entrance of the bar, the logo and the buttons.
    val openSources = LocalOpenSources.current
    val enter = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { enter.animateTo(1f, tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val actionsPop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(140)
        actionsPop.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassButtonSize provides 42.dp) {
        Row(
            modifier.fillMaxWidth()
                // Scrolls away with the list (and fades as it leaves); comes straight back when you return to the top.
                .graphicsLayer {
                    val s = scrollPx().coerceAtLeast(0).toFloat()
                    translationY = -s - (1f - enter.value) * 14.dp.toPx()
                    alpha = (1f - s / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f) * enter.value
                }
                .statusBarsPadding()
                .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
            else {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(com.raman.coverflix.R.drawable.reikai_logo), null,
                    colorFilter = KirinMode.artFilter, modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClickLabel = "Sources") { openSources() }.graphicsLayer {
                        val s = 0.7f + 0.3f * enter.value
                        scaleX = s; scaleY = s; rotationZ = (1f - enter.value) * -12f
                    }
                )
                Spacer(Modifier.width(10.dp))
            }
            // Title: cross-fade with a short vertical slide.
            androidx.compose.animation.AnimatedContent(
                targetState = title, modifier = Modifier.weight(1f), label = "topBarTitle",
                transitionSpec = {
                    (fadeIn(tween(260, delayMillis = 60)) + slideInVertically(tween(300)) { it / 3 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(200)) { -it / 3 })
                }
            ) { current -> FlixScreenTitle(current, Modifier.fillMaxWidth()) }
            Row(
                Modifier.graphicsLayer {
                    val s = 0.6f + 0.4f * actionsPop.value
                    scaleX = s; scaleY = s; alpha = actionsPop.value.coerceIn(0f, 1f)
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) { actions() }
        }
    }
}

/** The 3-dot action row of a hero card: same widget as the details page (primary button + "···" that slides out the rest). */
@Composable
private fun heroActions(t: Title, data: AppData): List<DetailAction> {
    val saved = data.isWatched(t)
    return buildList {
        val myStatus = data.statusOf(t)
        add(
            DetailAction(
                myStatus?.let { "My list: ${it.label}" } ?: "Add to my list",
                myStatus?.let { listStatusIcon(it) } ?: Ti.Plus, saved
            ) { data.listTarget = t }
        )
        if (t.kind == Kind.ANIME) {
            val tr = data.trackFor(t)
            add(DetailAction(if (tr != null) "On your list: ${tr.status.label}" else "Add to AniList / MyAnimeList", Ti.ListCheck, tr != null) {
                data.trackTarget = t
            })
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun HeroPager(
    items: List<Title>, height: Dp, stretch: HeroStretchState, scrollOffset: () -> Int, pager: PagerState,
    data: AppData, onOpen: (Title) -> Unit, preferPoster: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val active = LocalRouteActive.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // ── TV: the hero is one focus stop. ◀ ▶ move between its buttons and, past the last one, to the next / previous
    //    title (like Google TV); it never auto-advances under the remote, and focus follows onto the new page.
    val tv = FlixLayout.isTv
    val heroFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var heroFocused by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    fun tvTurn(to: Int) {
        if (items.isEmpty()) return
        scope.launch {
            pager.animateScrollToPage(Math.floorMod(to, items.size))
            delay(60)
            runCatching { heroFocus.requestFocus() }
        }
    }
    // First time the tab is shown on TV, start on the hero's main button rather than the top-right toolbar.
    var tvStarted by remember { mutableStateOf(false) }
    LaunchedEffect(tv, active, items.isNotEmpty()) {
        if (!tv || !active || tvStarted || items.isEmpty()) return@LaunchedEffect
        delay(480)
        repeat(10) {
            if (heroFocused) { tvStarted = true; return@LaunchedEffect }
            runCatching { heroFocus.requestFocus() }
            delay(150)
        }
        tvStarted = true
    }
    Box(
        Modifier.fillMaxWidth()
            .heroStretchHeight(height) { stretch.stretchPx }
            .graphicsLayer { clip = true }
            .then(
                if (tv) Modifier
                    .onFocusChanged { heroFocused = it.hasFocus }
                    .onPreviewKeyEvent { e ->
                        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || items.size < 2) return@onPreviewKeyEvent false
                        when (e.key) {
                            androidx.compose.ui.input.key.Key.DirectionRight -> {
                                if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)) tvTurn(pager.currentPage + 1)
                                true
                            }
                            androidx.compose.ui.input.key.Key.DirectionLeft -> {
                                // On the first title, ◀ past the first button opens the side menu as usual.
                                if (pager.currentPage == 0) false
                                else { if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Left)) tvTurn(pager.currentPage - 1); true }
                            }
                            else -> false
                        }
                    }
                    .focusRequester(heroFocus)
                    .focusProperties {
                        onExit = {
                            val d = requestedFocusDirection
                            if (d == androidx.compose.ui.focus.FocusDirection.Right ||
                                (d == androidx.compose.ui.focus.FocusDirection.Left && pager.currentPage > 0)
                            ) cancelFocusChange()
                        }
                    }
                    .focusGroup()
                else Modifier
            )
    ) {
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().shimmer())
            return@Box
        }
        LaunchedEffect(items.size, FlixUiPrefs.heroAutoPlay, active, heroFocused) {
            while (active && items.size > 1 && FlixUiPrefs.heroAutoPlay && !(tv && heroFocused)) {
                delay(6_500)
                if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % items.size)
            }
        }
        val heroBuzz = rememberHaptic()
        val heroDragged = pager.interactionSource.collectIsDraggedAsState()
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage }.drop(1).collect { if (heroDragged.value) heroBuzz(Haptic.TICK) }
        }
        // TV: no swiping and no off-screen neighbours, so focus can never sit on a page that isn't showing.
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = if (tv) 0 else 1, userScrollEnabled = !tv) { page ->
            val t = items[page.coerceAtMost(items.lastIndex)]
            // TV heroes are wide: always the backdrop there, even on the poster-first anime tab.
            val picture = if (preferPoster && !tv) t.poster ?: t.backdrop else t.backdrop ?: t.poster
            // clipToBounds: the parallax / zoomed picture must never paint over the neighbouring hero card
            Box(Modifier.fillMaxSize().clipToBounds()) {
                AsyncImage(
                    model = picture, contentDescription = t.name,
                    contentScale = ContentScale.Crop,
                    alignment = if (picture == t.backdrop && (!preferPoster || tv)) Alignment.Center else Alignment.TopCenter,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(height)
                        .heroStretchZoom { stretch.stretchPx }
                        .graphicsLayer {
                            // The picture trails the page while swiping and drifts slower than the list.
                            val d = (page - pager.currentPage) - pager.currentPageOffsetFraction
                            translationX = -d * size.width * 0.3f
                            translationY = scrollOffset() * 0.5f
                            scaleX = 1.05f; scaleY = 1.05f
                        }
                )
                // status-bar scrim
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(150.dp)
                        .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent))
                )
                // long, soft fade into the page background
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.56f)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.3f to cs.background.copy(alpha = 0.14f),
                                0.55f to cs.background.copy(alpha = 0.5f),
                                0.78f to cs.background.copy(alpha = 0.88f),
                                1f to cs.background
                            )
                        )
                )
                Column(Modifier.align(Alignment.BottomStart).padding(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = 42.dp)) {
                    var logo by remember(t.key) { mutableStateOf(com.raman.coverflix.data.Tmdb.cachedLogo(t)) }
                    LaunchedEffect(t.key, data.tmdbKey) {
                        if (logo == null && data.tmdbKey.isNotBlank() && !com.raman.coverflix.data.Tmdb.logoKnown(t)) {
                            logo = com.raman.coverflix.data.Tmdb.logo(data.tmdbKey, t)
                        }
                    }
                    if (logo != null) {
                        AsyncImage(
                            model = logo, contentDescription = t.name,
                            contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                            modifier = Modifier.padding(top = 12.dp).height(84.dp).widthIn(max = 260.dp)
                        )
                    } else Text(
                        t.name, Modifier.padding(top = 10.dp), color = Color.White,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp,
                            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 3f), 16f)
                        ),
                        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    // meta line under the title: NEW / list status badges, rating chip, then type · year
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val tag = when {
                            t.isUpcoming -> "COMING SOON"
                            t.isNew -> "NEW"
                            else -> null
                        }
                        if (tag != null) {
                            Text(
                                tag, Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50)).background(cs.primary)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                color = cs.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black
                            )
                        }
                        val tr = if (t.kind == Kind.ANIME) data.trackFor(t) else null
                        if (tr != null) {
                            Text(
                                tr.status.label.uppercase(),
                                Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold
                            )
                        }
                        rememberShownRating(t)?.let { r ->
                            Row(
                                Modifier.padding(end = 10.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (r.imdb) ImdbBadge(r.value) else {
                                    Icon(Ti.Star, null, Modifier.size(13.dp), tint = cs.tertiary)
                                    Text(
                                        "%.1f".format(r.value), Modifier.padding(start = 4.dp), color = Color.White,
                                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        val meta = listOf(kindLabel(t.kind), t.year).filter { it.isNotBlank() }.joinToString("  ·  ")
                        Text(
                            meta, Modifier.weight(1f, fill = false), color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (t.overview.isNotBlank()) {
                        Text(
                            t.overview, Modifier.padding(top = 12.dp).widthIn(max = 460.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = Color.White.copy(alpha = 0.66f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Light
                        )
                    }
                    DetailActionRow(
                        "View details", null, { onOpen(t) }, heroActions(t, data),
                        Modifier.padding(top = 18.dp)
                    )
                }
            }
        }
        if (items.size > 1) HeroDots(
            count = items.size, current = pager.currentPage,
            running = active && FlixUiPrefs.heroAutoPlay && !pager.isScrollInProgress && !(tv && heroFocused),
            onSelect = { i -> scope.launch { pager.animateScrollToPage(i) } },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
        )
    }
}

/**
 * Hero page indicator: a dark glass capsule. Inactive pages are small dots; the current page stretches into a pill
 * whose white fill sweeps across in step with the auto-advance timer. Tap a dot to jump to that page.
 */
@Composable
private fun HeroDots(count: Int, current: Int, running: Boolean, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val fill = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(current, running) {
        fill.snapTo(0f)
        if (running) fill.animateTo(1f, androidx.compose.animation.core.tween(6_500, easing = androidx.compose.animation.core.LinearEasing))
        else fill.snapTo(1f)
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.32f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { i ->
            val on = current == i
            val w by animateDpAsState(if (on) 26.dp else 6.dp, androidx.compose.animation.core.spring(0.78f, 420f), label = "dotW")
            val a by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0.38f, androidx.compose.animation.core.tween(240), label = "dotA")
            Box(
                Modifier.width(w).height(6.dp).clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = if (on) 0.28f else a))
                    // Dots are for touch only: on TV they'd be invisible focus stops (◀ ▶ on the hero changes title).
                    .focusProperties { canFocus = !FlixLayout.isTv }
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { onSelect(i) }
            ) {
                if (on) Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).clip(RoundedCornerShape(50)).background(Color.White))
            }
        }
    }
}
