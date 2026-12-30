package com.raman.coverflix.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import com.raman.coverflix.cs.BrowserSession
import com.raman.coverflix.cs.CsHost
import com.raman.coverflix.cs.CsResolver
import com.raman.coverflix.cs.RequestTrail
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.Title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Marks a title that came from browsing a CloudStream source: [Title.id] is then that source's page url. */
const val CS_SRC = "csbrowse:"

/** The pages of the source browser. */
sealed interface SourceScreen {
    data object Providers : SourceScreen
    data class Provider(val name: String) : SourceScreen
    data class Item(val title: Title) : SourceScreen
}

/** Opens the source browser; the logo in the top bar calls it. */
val LocalOpenSources = staticCompositionLocalOf<() -> Unit> { {} }

/** Runs a plugin call off the main thread. Null when it fails or takes too long; [onError] says why. */
private suspend fun <T> plugin(ms: Long = 180_000L, onError: (String) -> Unit = {}, block: suspend () -> T?): T? {
    val result = withTimeoutOrNull(ms) {
        withContext(Dispatchers.IO) {
            // Marks these requests as the viewer's own visit, which may show a verification box.
            BrowserSession.sourcePage.incrementAndGet()
            try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure<T?>(e)
            } finally {
                BrowserSession.sourcePage.decrementAndGet()
            }
        }
    }
    if (result == null) onError("It took too long to answer.")
    else result.exceptionOrNull()?.let { onError("${it.javaClass.simpleName}: ${it.message.orEmpty().take(300)}") }
    return result?.getOrNull()
}

/** A list from a source that keeps growing: [fetch] gets a page and says whether there is another. */
private class Feed(
    val name: String, first: List<Title>, hasNext: Boolean,
    private val fetch: suspend (Int) -> Pair<List<Title>, Boolean>?
) {
    val items = mutableStateListOf<Title>().apply { addAll(first) }
    var loading by mutableStateOf(false)
    var stalled by mutableStateOf(false)
    var end by mutableStateOf(!hasNext)
    private var page = 1

    suspend fun more() {
        if (loading || end) return
        loading = true
        stalled = false
        // "finally": a row scrolled off screen cancels its request, which must not leave it stuck on loading.
        try {
            val next = fetch(page + 1)
            if (next == null) {
                stalled = true
                return
            }
            page++
            val fresh = next.first.filter { n -> items.none { it.id == n.id } }
            items.addAll(fresh)
            if (fresh.isEmpty() || !next.second) end = true
        } finally {
            loading = false
        }
    }
}

/** Asks [feed] for more whenever [nearEnd] is true. */
@Composable
private fun KeepLoading(feed: Feed, nearEnd: () -> Boolean) {
    LaunchedEffect(feed) { snapshotFlow { nearEnd() to feed.items.size }.collect { if (it.first) feed.more() } }
}

private fun toTitle(api: MainAPI, r: SearchResponse): Title {
    val movie = r.type == TvType.Movie || r.type == TvType.AnimeMovie
    return Title(r.url, if (movie) Kind.MOVIE else Kind.SERIES, r.name, poster = r.posterUrl, src = CS_SRC + api.name)
}

@Composable
fun SourcesScreen(
    screen: SourceScreen, onGo: (SourceScreen) -> Unit, onBack: () -> Unit,
    onPlay: (String, String, PlayCtx?) -> Unit
) {
    val context = LocalContext.current
    // Null while the installed plugins are still loading.
    var apis by remember { mutableStateOf<List<MainAPI>?>(null) }
    LaunchedEffect(Unit) {
        val host = CsHost.get(context)
        plugin(60_000L) { host.ensureLoaded() }
        apis = host.apis().distinctBy { it.name }.sortedBy { it.name.lowercase() }
    }
    val heading = when (screen) {
        SourceScreen.Providers -> "Sources"
        is SourceScreen.Provider -> screen.name
        is SourceScreen.Item -> screen.title.name
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = 1f)
            Text(
                heading, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        val list = apis
        if (list == null) Loading()
        else when (screen) {
            SourceScreen.Providers -> ProviderList(list, onGo)
            is SourceScreen.Provider -> list.firstOrNull { it.name == screen.name }
                ?.let { ProviderHome(it, onGo) } ?: Note("This source is no longer installed.")
            is SourceScreen.Item -> list.firstOrNull { it.name == screen.title.src.removePrefix(CS_SRC) }
                ?.let { ItemPage(it, screen.title, onPlay) } ?: Note("This source is no longer installed.")
        }
    }
}

@Composable
private fun ProviderList(apis: List<MainAPI>, onGo: (SourceScreen) -> Unit) {
    if (apis.isEmpty()) {
        Note("No CloudStream sources installed yet. Add a repository in Settings, then install a source from it.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 150.dp)) {
        items(apis) { api ->
            Column(Modifier.fillMaxWidth().clickable { onGo(SourceScreen.Provider(api.name)) }.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(api.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "CloudStream • ${api.lang}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** A source's own home rows, with a search box that swaps them for results. */
@Composable
private fun ProviderHome(api: MainAPI, onGo: (SourceScreen) -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<Feed?>(null) }
    var searching by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<Feed?>(null) }
    val rows = remember { mutableStateListOf<Feed>() }
    var loadingRows by remember { mutableStateOf(true) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }

    LaunchedEffect(api.name, attempt) {
        if (loaded) return@LaunchedEffect
        rows.clear()
        error = null
        RequestTrail.clear()
        loadingRows = true
        if (api.hasMainPage) {
            for (data in api.mainPage) {
                suspend fun page(n: Int) = plugin(onError = { error = it }) {
                    api.getMainPage(n, MainPageRequest(data.name, data.data, data.horizontalImages))
                }
                val res = page(1) ?: continue
                res.items.forEach { section ->
                    val titles = section.list.map { toTitle(api, it) }.distinctBy { it.id }
                    if (titles.isNotEmpty()) rows.add(Feed(section.name, titles, res.hasNext) { n ->
                        page(n)?.let { next ->
                            val same = next.items.firstOrNull { it.name == section.name } ?: next.items.singleOrNull()
                            same?.list.orEmpty().map { toTitle(api, it) }.distinctBy { it.id } to next.hasNext
                        }
                    })
                }
            }
        }
        loadingRows = false
        loaded = true
    }

    fun search() {
        val q = query.trim()
        focus.clearFocus()
        if (q.isEmpty()) {
            results = null
            return
        }
        searching = true
        scope.launch {
            var why: String? = null
            suspend fun page(n: Int) = plugin { api.search(q, n) }
                ?.let { r -> r.items.map { toTitle(api, it) }.distinctBy { it.id } to r.hasNext }
            // Plugins implement only one of the search calls.
            val paged = page(1)?.takeIf { it.first.isNotEmpty() }
            val plain = if (paged != null) null else
                plugin(onError = { why = it }) { api.search(q) } ?: plugin { api.quickSearch(q) }
            results = if (paged != null) Feed("", paged.first, paged.second) { page(it) }
            else Feed("", plain.orEmpty().map { toTitle(api, it) }.distinctBy { it.id }, false) { null }
            if (results?.items?.isEmpty() == true) error = why
            searching = false
        }
    }

    OutlinedTextField(
        query, { query = it; if (it.isBlank()) results = null },
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        placeholder = { Text("Search ${api.name}") }, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() })
    )
    val found = results
    val open = expanded
    BackHandler(enabled = open != null) { expanded = null }
    when {
        searching -> Loading()
        found != null && found.items.isEmpty() -> Note("No results from this source." + error?.let { "\n\n$it" }.orEmpty())
        found != null -> FeedGrid(found, onGo)
        open != null -> {
            FlixChip("✕  ${open.name}", true, { expanded = null }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            FeedGrid(open, onGo)
        }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 150.dp)) {
            items(rows) { feed ->
                val state = rememberLazyListState()
                KeepLoading(feed) { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 4 }
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(
                        "${feed.name}  →",
                        Modifier.fillMaxWidth().clickable { expanded = feed }.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(feed.items, key = { it.id }) { t -> PosterCard(t, onClick = { onGo(SourceScreen.Item(t)) }, width = 112.dp) }
                        if (feed.loading) item { Loading(Modifier.width(80.dp).padding(top = 60.dp)) }
                    }
                }
            }
            if (loadingRows) item { Loading() }
            else if (rows.isEmpty()) item {
                Column {
                    Note(
                        "This source’s home page didn’t load. " +
                            (error ?: if (api.hasMainPage) "It returned nothing." else "It doesn’t have one, so search it instead.") +
                            "\n\nRequests:\n" + RequestTrail.text().ifBlank { "none recorded" }
                    )
                    FlixChip("Retry", false, { loaded = false; attempt++ }, Modifier.padding(horizontal = 24.dp))
                }
            }
        }
    }
}

/** Endless poster grid for one [Feed]. */
@Composable
private fun FeedGrid(feed: Feed, onGo: (SourceScreen) -> Unit) {
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    KeepLoading(feed) { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 9 }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp), state = state, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(feed.items, key = { it.id }) { t -> PosterCard(t, onClick = { onGo(SourceScreen.Item(t)) }, width = 112.dp) }
        if (feed.loading) item(span = { GridItemSpan(maxLineSpan) }) { Loading() }
        else if (feed.stalled) item(span = { GridItemSpan(maxLineSpan) }) {
            FlixChip("Retry", false, { scope.launch { feed.more() } })
        }
    }
}

private class Ep(
    val label: String, val name: String, val data: String, val dub: String,
    val season: Int = 0, val number: Int = 0, val still: String? = null
)

/** Episode lists of sources already opened, so the player needn't ask for them again. Keyed by the show's page url. */
private val showCache = java.util.concurrent.ConcurrentHashMap<String, List<Ep>>()

private suspend fun sourceFor(context: android.content.Context, title: Title): MainAPI? {
    val host = CsHost.get(context)
    plugin(60_000L) { host.ensureLoaded() }
    return host.apis().firstOrNull { it.name == title.src.removePrefix(CS_SRC) }
}

private fun episodesOf(lr: LoadResponse): List<Ep> {
    fun ep(e: com.lagradost.cloudstream3.Episode, index: Int, dub: String): Ep {
        val number = e.episode ?: (index + 1)
        val code = e.season?.let { "S${it}E$number" } ?: "E$number"
        return Ep(code, e.name.orEmpty(), e.data, dub, e.season ?: 0, number, e.posterUrl)
    }
    return when (lr) {
        is MovieLoadResponse -> listOf(Ep("", "Play", lr.dataUrl, ""))
        is LiveStreamLoadResponse -> listOf(Ep("", "Play", lr.dataUrl, ""))
        is TvSeriesLoadResponse -> lr.episodes.mapIndexed { i, e -> ep(e, i, "") }
        is AnimeLoadResponse -> lr.episodes.flatMap { (status, eps) ->
            val dub = if (status.name == "None") "" else status.name
            eps.mapIndexed { i, e -> ep(e, i, dub) }
        }
        else -> emptyList()
    }
}

/** Details and episodes as the source reports them; picking one asks it for links. */
@Composable
private fun ItemPage(api: MainAPI, title: Title, onPlay: (String, String, PlayCtx?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var response by remember { mutableStateOf<LoadResponse?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var dub by remember { mutableStateOf<String?>(null) }
    var fetching by remember { mutableStateOf<Ep?>(null) }
    var choices by remember { mutableStateOf<Pair<Ep, List<Stream>>?>(null) }

    LaunchedEffect(api.name, title.id, attempt) {
        if (response != null) return@LaunchedEffect
        failed = false
        response = plugin { api.load(title.id) }
        failed = response == null
    }

    fun play(ep: Ep, stream: Stream, all: List<Stream>) {
        val lr = response ?: return
        val label = listOf(lr.name, ep.label).filter { it.isNotBlank() }.joinToString(" · ")
        val shown = title.copy(name = lr.name, poster = lr.posterUrl ?: title.poster, overview = lr.plot.orEmpty())
        if (ep.label.isNotBlank()) showCache[title.id] = episodesOf(lr)
        onPlay(
            stream.url, label,
            PlayCtx(
                shown, ep.data, label, stream.headers, subtitles = stream.subtitles, fileIdx = stream.fileIdx,
                // A series gets the player's episode list, next button and autoplay.
                streamType = if (ep.label.isNotBlank()) "series" else "",
                source = stream.addon, alternates = all.filter { it.url != stream.url }
            )
        )
    }

    fun fetch(ep: Ep) {
        if (fetching != null) return
        fetching = ep
        scope.launch {
            val links = plugin(180_000L) { CsResolver.links(api, ep.data, ep.dub) }.orEmpty()
                .distinctBy { it.url }.sortedByDescending { it.quality }
            fetching = null
            if (links.isEmpty()) Toast.makeText(context, "No playable links from ${api.name}", Toast.LENGTH_SHORT).show()
            else choices = ep to links
        }
    }

    val lr = response
    if (lr == null) {
        if (failed) {
            Note("${api.name} couldn’t open this title.")
            FlixChip("Retry", false, { attempt++ }, Modifier.padding(horizontal = 24.dp))
        } else Loading()
        return
    }
    val all = remember(lr) { episodesOf(lr) }
    val dubs = remember(all) { all.map { it.dub }.distinct() }
    val current = dub ?: dubs.firstOrNull()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 150.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp)) {
                PosterCard(title.copy(poster = lr.posterUrl ?: title.poster), onClick = {}, width = 112.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(lr.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text(
                        listOfNotNull(lr.year?.toString(), api.name).joinToString(" • "),
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            val plot = lr.plot.orEmpty()
            if (plot.isNotBlank()) Text(plot, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
            if (dubs.size > 1) Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                dubs.forEach { d -> FlixChip(d.ifBlank { "Default" }, d == current, { dub = d }) }
            }
        }
        items(all.filter { it.dub == current }) { ep ->
            Row(
                Modifier.fillMaxWidth().clickable { fetch(ep) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (ep.label.isNotBlank()) Text(ep.label, Modifier.width(72.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(ep.name.ifBlank { "Episode" }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (fetching === ep) Text("Finding links…", style = MaterialTheme.typography.labelMedium)
            }
        }
        if (all.isEmpty()) item { Note("This source lists nothing to play here.") }
    }

    choices?.let { (ep, links) ->
        AlertDialog(
            onDismissRequest = { choices = null },
            title = { Text("Choose a link") },
            text = {
                LazyColumn {
                    items(links) { s ->
                        Column(Modifier.fillMaxWidth().clickable { choices = null; play(ep, s, links) }.padding(vertical = 10.dp)) {
                            Text(s.name, fontWeight = FontWeight.Bold)
                            if (s.title.isNotBlank()) Text(s.title, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choices = null }) { Text("Cancel") } }
        )
    }
}

/** The player's episode list for a show opened from a source. */
@Composable
internal fun sourceEpisodes(ctx: PlayCtx): PlayerEpisodes {
    val context = LocalContext.current
    val t = ctx.title
    val prefix = ctx.label.substringBefore(" · ")
    var all by remember(t.id) { mutableStateOf(showCache[t.id]) }
    var picked by remember(t.id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(t.id) {
        if (all != null) return@LaunchedEffect
        // Resumed after a restart: ask the source for the list again.
        val api = sourceFor(context, t)
        val loaded = api?.let { plugin { it.load(t.id) } }
        all = loaded?.let { episodesOf(it) }.orEmpty()
        if (loaded != null) showCache[t.id] = all.orEmpty()
    }
    val everything = all.orEmpty()
    // Stay with subbed or dubbed, whichever is playing.
    val dub = everything.firstOrNull { it.data == ctx.videoId }?.dub ?: everything.firstOrNull()?.dub
    val list = everything.filter { it.dub == dub }.sortedWith(compareBy<Ep>({ it.season }, { it.number }))
    val seasons = list.map { it.season }.distinct()
    val selected = picked ?: list.firstOrNull { it.data == ctx.videoId }?.season ?: seasons.firstOrNull() ?: 0
    fun item(e: Ep) = PlayerEpisode(
        e.name.ifBlank { "Episode ${e.number}" }, e.still,
        if (seasons.size > 1) "S${e.season} · E${e.number}" else "E${e.number}",
        StreamReq("series", e.data, "$prefix · ${e.label}", 0, t), e.number
    )
    return PlayerEpisodes(
        if (seasons.size > 1) seasons.map { EpisodeTab(it, "Season $it") } else emptyList(),
        selected, list.filter { it.season == selected }.map(::item), list.map(::item), all == null
    ) { picked = it }
}

/** Another episode was picked in the player: get its links from the same source and play the best one. */
@Composable
internal fun SourceEpisodeSwitch(req: StreamReq, title: Title, onClose: () -> Unit, onReady: (List<Stream>) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(req) {
        val api = sourceFor(context, title)
        val dub = showCache[title.id]?.firstOrNull { it.data == req.id }?.dub.orEmpty()
        val links = api?.let { plugin(180_000L) { CsResolver.links(it, req.id, dub) } }.orEmpty()
            .distinctBy { it.url }.sortedByDescending { it.quality }
        if (links.isEmpty()) {
            Toast.makeText(context, "No playable links for this episode", Toast.LENGTH_SHORT).show()
            onClose()
        } else onReady(links)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(req.label) },
        text = { Text("Finding links…") },
        confirmButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
