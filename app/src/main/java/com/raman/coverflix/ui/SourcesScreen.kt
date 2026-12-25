package com.raman.coverflix.ui

import android.widget.Toast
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import com.raman.coverflix.cs.CsHost
import com.raman.coverflix.cs.CsResolver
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

/** Runs a plugin call off the main thread. Null when it fails or takes too long: plugins break often. */
private suspend fun <T> plugin(ms: Long = 25_000L, block: suspend () -> T?): T? = withTimeoutOrNull(ms) {
    withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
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
    var results by remember { mutableStateOf<List<Title>?>(null) }
    var searching by remember { mutableStateOf(false) }
    val rows = remember { mutableStateListOf<Pair<String, List<Title>>>() }
    var loadingRows by remember { mutableStateOf(true) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(api.name) {
        if (loaded) return@LaunchedEffect
        rows.clear()
        if (api.hasMainPage) {
            for (page in api.mainPage) {
                val res = plugin { api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages)) }
                res?.items?.forEach { section ->
                    val titles = section.list.map { toTitle(api, it) }.distinctBy { it.id }
                    if (titles.isNotEmpty()) rows.add(section.name to titles)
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
            // Plugins implement only one of these three.
            val found = plugin { api.search(q) } ?: plugin { api.search(q, 1)?.items } ?: plugin { api.quickSearch(q) }
            results = found.orEmpty().map { toTitle(api, it) }.distinctBy { it.id }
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
    when {
        searching -> Loading()
        found != null && found.isEmpty() -> Note("No results from this source.")
        found != null -> LazyVerticalGrid(
            columns = GridCells.Adaptive(112.dp), modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(found, key = { it.id }) { t -> PosterCard(t, onClick = { onGo(SourceScreen.Item(t)) }, width = 112.dp) }
        }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 150.dp)) {
            items(rows) { (name, titles) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(name, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(titles, key = { it.id }) { t -> PosterCard(t, onClick = { onGo(SourceScreen.Item(t)) }, width = 112.dp) }
                    }
                }
            }
            if (loadingRows) item { Loading() }
            else if (rows.isEmpty()) item { Note("This source has no home page right now. Try searching it.") }
        }
    }
}

private class Ep(val label: String, val name: String, val data: String, val dub: String)

private fun episodesOf(lr: LoadResponse): List<Ep> {
    fun ep(e: com.lagradost.cloudstream3.Episode, index: Int, dub: String): Ep {
        val number = e.episode ?: (index + 1)
        val code = e.season?.let { "S${it}E$number" } ?: "E$number"
        return Ep(code, e.name.orEmpty(), e.data, dub)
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
        onPlay(
            stream.url, label,
            PlayCtx(
                shown, ep.data, label, stream.headers, subtitles = stream.subtitles, fileIdx = stream.fileIdx,
                source = stream.addon, alternates = all.filter { it.url != stream.url }
            )
        )
    }

    fun fetch(ep: Ep) {
        if (fetching != null) return
        fetching = ep
        scope.launch {
            val links = plugin(30_000L) { CsResolver.links(api, ep.data, ep.dub) }.orEmpty()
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
