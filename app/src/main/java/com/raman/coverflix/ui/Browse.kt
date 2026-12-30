package com.raman.coverflix.ui

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.CollectionTab
import com.raman.coverflix.data.MediaCollection
import com.raman.coverflix.data.RowStyle
import com.raman.coverflix.data.Title
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import com.raman.coverflix.data.ListStatus

/**
 * "Browse by language / genre / category": chips flow over two rows (balanced by label length) inside one
 * horizontal scroller, so a long list reads like a tidy shelf instead of one endless line.
 */
@Composable
fun BrowseChips(title: String, labels: List<String>, onClick: (Int) -> Unit) {
    val rows = remember(labels) {
        if (labels.size <= 5) listOf(labels.indices.toList())
        else {
            val a = ArrayList<Int>(); val b = ArrayList<Int>()
            var la = 0; var lb = 0
            labels.forEachIndexed { i, l -> if (la <= lb) { a.add(i); la += l.length + 4 } else { b.add(i); lb += l.length + 4 } }
            listOf(a, b)
        }
    }
    Column(Modifier.padding(top = FlixDims.sectionGap)) {
        SectionHeaderRow(title)
        Column(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = FlixDims.screenPad),
            verticalArrangement = Arrangement.spacedBy(FlixDims.small)
        ) {
            rows.forEach { idx ->
                Row(horizontalArrangement = Arrangement.spacedBy(FlixDims.small)) {
                    idx.forEach { i -> FlixChip(labels[i], false, { onClick(i) }) }
                }
            }
        }
    }
}

private class Pager(val tab: CollectionTab) {
    val items = mutableStateListOf<Title>()
    var loading by mutableStateOf(false)
    var end by mutableStateOf(false)
    var failed by mutableStateOf(false)
    /** The last request for more didn't get through. It is not the end of the list, so it can be tried again. */
    var stalled by mutableStateOf(false)
    private var page = 1

    suspend fun next() {
        if (loading || end) return
        loading = true
        stalled = false
        failed = false
        // "finally": a cancelled request must never leave the pager stuck on loading.
        try {
            var errors = 0
            var repeats = 0
            while (true) {
                // Not softLoad: it turns an error into an empty list, which would look like the end of the list.
                val got = withTimeoutOrNull(15_000) {
                    try {
                        tab.load(page)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
                if (got == null) {
                    if (++errors == 3) {
                        stalled = items.isNotEmpty()
                        failed = items.isEmpty()
                        return
                    }
                    delay(1_000L * errors)
                    continue
                }
                if (got.isEmpty()) {
                    end = true
                    failed = items.isEmpty()
                    return
                }
                page++
                val fresh = got.distinctBy { it.key }.filter { n -> items.none { it.key == n.key } }
                if (fresh.isNotEmpty()) {
                    items.addAll(fresh)
                    return
                }
                // A page of titles already shown (popularity order shifts between pages): go on to the next one.
                if (++repeats == 5) {
                    end = true
                    return
                }
            }
        } finally {
            loading = false
        }
    }
}

/** Full page for one language / genre: tabs on top, endless poster grid below. */
@Composable
fun CollectionScreen(c: MediaCollection, data: AppData, onBack: () -> Unit, onOpen: (Title) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var tabIdx by remember(c) { mutableIntStateOf(0) }
    // Each tab keeps its own list and scroll position, so going back to one doesn't load it all again.
    val pagers = remember(c) { c.tabs.map { Pager(it) } }
    val grids = remember(c) { c.tabs.map { LazyGridState() } }
    val pager = pagers[tabIdx]
    val grid = grids[tabIdx]
    // Collected one at a time, so scrolling while a page is on its way doesn't cancel it.
    LaunchedEffect(pager) {
        snapshotFlow {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            // An empty tab always wants its first page, whatever the grid last looked like.
            val wanted = pager.items.isEmpty() || last >= grid.layoutInfo.totalItemsCount - 9
            wanted to pager.items.size
        }.collect { if (it.first) pager.next() }
    }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = 1f)
            Column(Modifier.padding(start = 14.dp)) {
                Text(c.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Text(c.subtitle, color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        if (c.tabs.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(c.tabs) { i, t -> FlixChip(t.label, tabIdx == i, { tabIdx = i }) }
            }
        }
        when {
            pager.failed -> Note("Nothing to show here right now. Check your connection and try another tab.")
            pager.items.isEmpty() -> Loading()
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(112.dp), state = grid,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(pager.items.distinctBy { it.key }, key = { it.key }) { t ->
                    PosterCard(
                        t, onClick = { onOpen(t) }, width = 112.dp, saved = data.isWatched(t),
                        onLongClick = { data.toggleWatch(t) }
                    )
                }
                if (pager.loading) item(span = { GridItemSpan(maxLineSpan) }) { Loading(Modifier.fillMaxWidth().padding(20.dp)) }
                else if (pager.stalled) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        FlixChip("Retry", false, { scope.launch { pager.next() } })
                    }
                }
            }
        }
    }
}

/** Anime tab: same layout as Movies. Hero on top, then your AniList / MAL shelves, genre chips and the feed rows. */
@Composable
fun AnimeScreen(
    data: AppData, listState: LazyListState, onOpen: (Title) -> Unit,
    onCollection: (MediaCollection) -> Unit, onAccounts: () -> Unit, onDownloads: () -> Unit = {},
    onResume: (Title) -> Unit = onOpen, onSchedule: () -> Unit = {}
) {
    LaunchedEffect(Unit) { data.loadAnime(); data.autoSync() } // pull the latest AniList / MyAnimeList lists (throttled)
    val genres = remember { com.raman.coverflix.data.Feeds.animeGenres }
    val hero = data.animeHero
    val pager = rememberPagerState(pageCount = { hero.size })
    val visible = data.animeOrder.filter { data.animeRows[it]?.isNotEmpty() == true }
    var searching by remember { mutableStateOf(false) }
    BackHandler(enabled = searching) { searching = false }

    Box(Modifier.fillMaxSize()) {
        HeroFeed(
            listState, "Anime", "Trending, seasonal & your lists", Ti.Sparkles,
            refreshing = data.animeRefreshing, onRefresh = { data.refreshAnime() },
            topActions = { solid ->
                GlassIconButton(Ti.CalendarEvent, "Airing schedule", onSchedule, solid = solid)
                GlassIconButton(Ti.Download, "Downloads", onDownloads, solid = solid)
                GlassIconButton(Ti.Search, "Search anime", { searching = true }, solid = solid)
            },
            hero = { h, stretch, off -> HeroPager(hero, h, stretch, off, pager, data, onOpen, preferPoster = true) }
        ) {
            // Planning lists stay per service; "Continue watching" is one shared list.
            val aniPlanning = data.library.filter { it.fromAni && it.status == ListStatus.PLANNING }
            val malPlanning = data.library.filter { it.fromMal && it.status == ListStatus.PLANNING }
            if (!data.trackerConnected) item(key = "connect") { ConnectAnimeCard(data, onAccounts) }
            item(key = "schedule") { ScheduleBanner(onSchedule) }
            val continuing = continueItems(data, ContinueScope.ANIME)
            if (continuing.isNotEmpty()) item(key = "continue") { ContinueRow(continuing, data, ContinueScope.ANIME, onResume) }
            listOf("AniList" to aniPlanning, "MyAnimeList" to malPlanning).forEach { (service, planning) ->
                if (planning.isNotEmpty()) item(key = "planning-$service") {
                    SectionRow(
                        "Plan to watch · $service", planning.take(24).map { it.title }, onOpen,
                        isSaved = { data.isWatched(it) }, onToggle = { data.toggleWatch(it) }
                    )
                }
            }
            item(key = "genres") {
                BrowseChips("Browse by genre", genres.map { it.name }) { i ->
                    onCollection(com.raman.coverflix.data.Feeds.anime(genres[i]))
                }
            }
            if (visible.isEmpty()) {
                item { SkeletonRow(landscape = true) }
                item { SkeletonRow() }
                item { SkeletonRow(landscape = true) }
            }
            itemsIndexed(visible.distinct(), key = { _, n -> n }) { _, name ->
                SectionRow(
                    name, data.animeRows[name].orEmpty(), onOpen,
                    style = data.animeStyles[name] ?: RowStyle.POSTER,
                    isSaved = { data.isWatched(it) }, onToggle = { data.toggleWatch(it) },
                    onSeeAll = data.animeCollections[name]?.let { c -> { onCollection(c) } }
                )
            }
        }
        if (searching) SearchOverlay { SearchScreen(data, SearchScope.ANIME, onBack = { searching = false }, onOpen = onOpen) }
    }
}

/** Shown while no AniList / MyAnimeList account is connected: one tap per service goes straight to its sign-in page. */
/** Entry point to the airing schedule: what is releasing today and through the week. */
@Composable
private fun ScheduleBanner(onSchedule: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(cs.surfaceContainer).bounceClick(onSchedule).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(cs.primaryContainer), Alignment.Center) {
            Icon(Ti.CalendarEvent, null, Modifier.size(24.dp), tint = cs.onPrimaryContainer)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text("Airing schedule", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("New episodes releasing today and this week", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Ti.ChevronRight, null, tint = cs.onSurfaceVariant)
    }
}

@Composable
private fun ConnectAnimeCard(data: AppData, onAccounts: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun signIn(service: String, label: String) {
        val url = data.signInUrl(service)
        if (url == null) {
            // This build has no OAuth client id for the service: the Accounts page explains it.
            android.widget.Toast.makeText(ctx, "$label sign-in isn’t available in this build", android.widget.Toast.LENGTH_LONG).show()
            onAccounts()
        } else runCatching {
            ctx.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    Column(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(cs.surfaceContainer).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(cs.primaryContainer), Alignment.Center) {
                Icon(Ti.ListCheck, null, Modifier.size(24.dp), tint = cs.onPrimaryContainer)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Sync your anime list", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Sign in to keep your lists up to date", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Triple("anilist", "AniList", Color(0xFF3DB4F2)), Triple("mal", "MyAnimeList", Color(0xFF2E51A2))).forEach { (svc, label, tint) ->
                Row(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(50)).background(tint.copy(alpha = 0.18f))
                        .border(0.75.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .bounceClick { signIn(svc, label) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
                ) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(tint))
                    Text(label, Modifier.padding(start = 8.dp), color = cs.onSurface, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}
