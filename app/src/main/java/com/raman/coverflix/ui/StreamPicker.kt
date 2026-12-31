@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Extras
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.StreamLang
import com.raman.coverflix.data.StreamSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.raman.coverflix.data.SubtitleTrack
import com.raman.coverflix.data.Title
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.fillMaxSize

/**
 * Full-screen stream picker: blurred artwork behind, the title's logo art up top, source and quality
 * filters, then streams grouped by source. Results appear live as each addon answers.
 */
@Composable
fun StreamPickerSheet(
    data: AppData, req: StreamReq, title: Title, onClose: () -> Unit,
    /** Auto-resolve: find, check and pick the best stream without showing the list (the viewer can still choose by hand). */
    auto: Boolean = false,
    /** Language already chosen (next episode in the player); null asks first. */
    preset: StreamLang? = null,
    onPick: (Stream, List<SubtitleTrack>, StreamLang) -> Unit
) {
    // "Skip the audio language question" (Settings -> Player): go straight to the streams with "Any language".
    var lang by remember(req) { mutableStateOf(preset ?: if (Extras.skipLanguagePrompt) StreamLang.ANY else null) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        MonoTheme {
            val chosen = lang
            if (chosen == null) LanguageScreen(title, req.type == "anime" || title.kind == Kind.ANIME, onClose) { lang = it }
            else StreamsFullScreen(data, req, title, auto, chosen, onClose) { st, subs -> onPick(st, subs, chosen) }
        }
    }
}

/** Asked before any source is searched. */
@Composable
private fun LanguageScreen(title: Title, anime: Boolean, onClose: () -> Unit, onChoose: (StreamLang) -> Unit) {
    val hide = setOf(StreamLang.SUBBED, StreamLang.DUBBED)
    val original = title.originalLang
    fun isOriginal(l: StreamLang) = l != StreamLang.ANY && original.isNotBlank() &&
            (l.code.equals(original.take(2), true) || (original.length > 3 && l.code.equals(original.substringBefore('-'), true)))
    // The language the content was made in comes first and is marked "(Original)".
    val options = (StreamLang.entries - hide).sortedWith(compareBy({ if (isOriginal(it)) 0 else if (it == StreamLang.ANY) 2 else 1 }))
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(12.dp)) { GlassIconButton(Ti.ArrowLeft, "Back", onClose) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text("Choose audio language", Modifier.padding(top = 8.dp, bottom = 20.dp), color = Color.White.copy(alpha = 0.72f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { l -> FlixChip(if (isOriginal(l)) "${l.label} (Original)" else l.label, false, { onChoose(l) }) }
            }
        }
    }
}

@Composable
private fun StreamsFullScreen(
    data: AppData, req: StreamReq, title: Title, auto: Boolean, lang: StreamLang, onClose: () -> Unit,
    onPick: (Stream, List<SubtitleTrack>) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var streams by remember(req) { mutableStateOf<List<Stream>>(emptyList()) }
    var done by remember(req) { mutableStateOf(false) }
    var subs by remember(req) { mutableStateOf<List<SubtitleTrack>>(emptyList()) }
    var qFilter by remember(req) { mutableStateOf<Int?>(null) }
    var srcFilter by remember(req) { mutableStateOf<String?>(null) }
    var logo by remember(title.key) { mutableStateOf(com.raman.coverflix.data.Tmdb.cachedLogo(title)) }
    var manual by remember(req) { mutableStateOf(!auto) }
    var autoState by remember(req) { mutableStateOf(AppData.AutoState()) }

    LaunchedEffect(req) {
        // Already tested while the details page was open: play it without searching or waiting.
        val ready = if (auto) data.readyPick(req.type, req.id, req.episode) else null
        if (ready != null && lang.matches(ready.stream, title.name, title.kind == Kind.ANIME || req.type == "anime")) {
            onPick(ready.stream, ready.subtitles)
            return@LaunchedEffect
        }
        val subsJob = launch { subs = runCatching { data.subtitlesFor(req.type, req.id) }.getOrDefault(emptyList()) }
        if (auto) {
            val pick = data.resolveBest(
                req.type, req.id, title, req.episode,
                onList = { streams = it }, onState = { autoState = it }, cancelled = { manual }, lang = lang
            )
            if (pick != null && !manual) {
                // Subtitles come from other addons than the stream: give them a moment so they ride along.
                withTimeoutOrNull(1_500) { subsJob.join() }
                onPick(pick, subs)
                return@LaunchedEffect
            }
            // Nothing playable, or the viewer asked to choose: show the list (the search so far is cached, so it carries on).
            manual = true
        }
        data.streamsFlow(req.type, req.id, title, req.episode).collect { all ->
            // Nothing is hidden: streams tagged with the chosen language come first, the rest (often untagged) follow.
            streams = all.sortedByDescending { lang.matches(it, title.name, title.kind == Kind.ANIME || req.type == "anime") }
        }
        done = true
    }
    LaunchedEffect(title.key, data.tmdbKey) {
        if (logo == null && data.tmdbKey.isNotBlank() && !com.raman.coverflix.data.Tmdb.logoKnown(title)) {
            logo = com.raman.coverflix.data.Tmdb.logo(data.tmdbKey, title)
        }
    }

    val buckets = streams.map { qualityBucket(it.quality) }.distinct().sortedDescending()
    val addons = streams.map { it.addon }.distinct()
    val shown = streams.filter {
        (qFilter == null || qualityBucket(it.quality) == qFilter) && (srcFilter == null || it.addon == srcFilter)
    }
    val best = streams.firstOrNull { !it.external } ?: streams.firstOrNull()
    val groups = shown.groupBy { it.addon }
    val episodeLabel = req.label.substringAfter(" · ", "").takeIf { it.isNotBlank() }
    val art = title.backdrop ?: title.poster

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (art != null) coil.compose.AsyncImage(
            art, null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f }.blur(16.dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.55f), 0.35f to Color.Black.copy(alpha = 0.78f), 1f to Color.Black
                )
            )
        )
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Ti.ArrowLeft, "Back", onClose)
                Spacer(Modifier.weight(1f))
                if (!done) FlixSpinner(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
                else if (streams.isNotEmpty()) Text(
                    "${streams.size} streams", Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 5.dp),
                    color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(8.dp))
            }

            // Title art (or the name when the title has no logo), then the episode.
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (logo != null) coil.compose.AsyncImage(
                    logo, title.name, Modifier.height(86.dp).widthIn(max = 280.dp),
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit
                ) else Text(
                    title.name, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold
                )
                if (episodeLabel != null) Text(
                    episodeLabel, Modifier.padding(top = 10.dp), color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium
                )
            }

            if (manual && best != null) LazyRow(
                Modifier.padding(top = 14.dp), contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { FlixChip("⚡ Play best", true, { onPick(best, subs) }) }
            }
            if (manual && addons.size > 1) LazyRow(
                Modifier.padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { FlixChip("All sources", srcFilter == null, { srcFilter = null }) }
                items(addons) { a -> FlixChip(a, srcFilter == a, { srcFilter = if (srcFilter == a) null else a }) }
            }
            if (manual && buckets.size > 1) LazyRow(
                Modifier.padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { FlixChip("Any quality", qFilter == null, { qFilter = null }) }
                items(buckets) { b -> FlixChip(bucketLabel(b), qFilter == b, { qFilter = if (qFilter == b) null else b }) }
            }

            Spacer(Modifier.height(8.dp))
            when {
                !manual -> Column(
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    FlixSpinner(Modifier.size(52.dp), color = Color.White, strokeWidth = 3.5.dp)
                    Text(
                        autoState.phase, Modifier.padding(top = 18.dp), color = Color.White,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                    )
                    Text(
                        if (autoState.found == 0) "Asking ${autoState.sources.coerceAtLeast(1)} source${if (autoState.sources == 1) "" else "s"} at once"
                        else "${autoState.found} stream${if (autoState.found == 1) "" else "s"} found",
                        Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium
                    )
                    BouncyButton("Choose manually", Ti.Server, { manual = true }, Modifier.padding(top = 22.dp), filled = false)
                }
                streams.isEmpty() && !done -> Column(
                    Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    FlixSpinner(Modifier.size(44.dp), color = Color.White, strokeWidth = 3.dp)
                    Text("Finding sources…", Modifier.padding(top = 16.dp), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
                }
                streams.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
                    EmptyStreams(
                        "No streams found",
                        if (lang == StreamLang.ANY) "None of your addons or CloudStream sources returned a playable stream for this title."
                        else "No source listed a ${lang.label} stream for this title. Go back and choose another option."
                    )
                }
                shown.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
                    EmptyStreams("Nothing matches", "Try another quality or source filter.")
                }
                else -> LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groups.forEach { (addon, list) ->
                        item(key = "h:$addon") {
                            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(addon, Modifier.weight(1f, fill = false), color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("  ${list.size}", color = cs.mutedText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Light)
                            }
                        }
                        items(list.size, key = { "s:$addon:$it:${list[it].url}" }) { i ->
                            val st = list[i]
                            StreamCard(st, best = st === best && qFilter == null && srcFilter == null, current = false) { onPick(st, subs) }
                        }
                    }
                    if (!done) item {
                        Text(
                            "Still searching other sources…", Modifier.fillMaxWidth().padding(10.dp), textAlign = TextAlign.Center,
                            color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium
                        )
                    }
                    val times = com.raman.coverflix.cs.SearchTimes.last.toList().sortedBy { it.first }
                    if (times.isNotEmpty()) item(key = "times") {
                        Text(
                            "Last search times\n" + times.joinToString("\n") { "${it.first.removePrefix("CloudStream · ")}: ${it.second}" },
                            Modifier.padding(top = 20.dp), color = Color.White.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    item { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }
}

/**
 * The picker itself: header, quality / source filters and one card per stream. Shared by the bottom sheet on the
 * details page and the side panel inside the player. Results appear as every addon and CloudStream source answers.
 */
@Composable
fun StreamPickerContent(
    data: AppData, req: StreamReq, title: Title,
    onPick: (Stream, List<SubtitleTrack>) -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    currentUrl: String? = null,
    lang: StreamLang = StreamLang.ANY
) {
    val cs = MaterialTheme.colorScheme
    var streams by remember(req) { mutableStateOf<List<Stream>>(emptyList()) }
    var done by remember(req) { mutableStateOf(false) }
    var subs by remember(req) { mutableStateOf<List<SubtitleTrack>>(emptyList()) }
    var qFilter by remember(req) { mutableStateOf<Int?>(null) }
    var srcFilter by remember(req) { mutableStateOf<String?>(null) }

    LaunchedEffect(req) {
        launch { subs = runCatching { data.subtitlesFor(req.type, req.id) }.getOrDefault(emptyList()) }
        data.streamsFlow(req.type, req.id, title, req.episode).collect { all ->
            // Nothing is hidden: streams tagged with the chosen language come first, the rest (often untagged) follow.
            streams = all.sortedByDescending { lang.matches(it, title.name, title.kind == Kind.ANIME || req.type == "anime") }
        }
        done = true
    }

    val buckets = streams.map { qualityBucket(it.quality) }.distinct().sortedDescending()
    val addons = streams.map { it.addon }.distinct()
    val shown = streams.filter {
        (qFilter == null || qualityBucket(it.quality) == qFilter) && (srcFilter == null || it.addon == srcFilter)
    }
    // The list is already ranked best-first (StreamRank); the first playable one is the "best match".
    val best = streams.firstOrNull { !it.external } ?: streams.firstOrNull()

    Column(modifier) {
        // Header: title, muted subtitle, live count, close.
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sources", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    req.label, color = PlSecondary, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (!done) FlixSpinner(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
            else if (streams.isNotEmpty()) Text("${streams.size}", color = PlSecondary, style = MaterialTheme.typography.labelLarge)
            if (onClose != null) {
                Spacer(Modifier.width(10.dp))
                PlIconButton(Ti.X, "Close", onClose)
            }
        }

        // One filter strip: qualities, then sources.
        if (buckets.size > 1 || addons.size > 1) LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)
        ) {
            item { PlChip("All", qFilter == null && srcFilter == null, { qFilter = null; srcFilter = null }) }
            if (buckets.size > 1) items(buckets) { b -> PlChip(bucketLabel(b), qFilter == b, { qFilter = if (qFilter == b) null else b }) }
            if (buckets.size > 1 && addons.size > 1) item { Box(Modifier.width(1.dp).height(22.dp).background(Color(0x33FFFFFF))) }
            if (addons.size > 1) items(addons) { a -> PlChip(a, srcFilter == a, { srcFilter = if (srcFilter == a) null else a }) }
        }

        when {
            streams.isEmpty() && !done -> Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Loading(Modifier.padding(8.dp))
                Text("Asking your sources…", color = PlSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            streams.isEmpty() -> EmptyStreams("No streams found", "None of your addons or CloudStream sources returned a playable stream for this title.")
            shown.isEmpty() -> EmptyStreams("Nothing matches", "Try another quality or source filter.")
            else -> LazyColumn(
                Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown) { st ->
                    StreamCard(st, best = st === best && qFilter == null && srcFilter == null, current = st.url == currentUrl) { onPick(st, subs) }
                }
                if (!done) item {
                    Text(
                        "Still searching other sources…", Modifier.fillMaxWidth().padding(8.dp), textAlign = TextAlign.Center,
                        color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyStreams(head: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.16f)), Alignment.Center) {
            Icon(Ti.Server, null, Modifier.size(26.dp), tint = cs.primary)
        }
        Text(head, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(body, Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    }
}

/** One calm row per stream: quality, name, and a single line of facts. */
@Composable
private fun StreamCard(st: Stream, best: Boolean, current: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val name = remember(st) {
        st.name.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            .ifBlank { st.title.lines().firstOrNull()?.trim().orEmpty() }.ifBlank { st.addon }
    }
    // Many sources say nothing about the size. For a plain file link, ask the server (one byte) and show what it answers.
    val hasSize = remember(st) { SizeRx.containsMatchIn("${st.name}\n${st.title}") }
    val probed by produceState<String?>(StreamSize.cached(st.url), st.url) {
        if (!hasSize && value == null) value = StreamSize.of(st)
    }
    val facts = remember(st, probed) {
        (listOf(st.addon) + listOfNotNull(probed) + metaOf(st).take(3) + listOfNotNull(
            if (st.torrent) "Torrent" else null, if (st.external) "Browser" else null
        )).joinToString(" · ")
    }
    Row(
        Modifier.fillMaxWidth().bounceClick(Haptic.CLICK, onClick).clip(RoundedCornerShape(16.dp))
            .background(if (current) cs.primary.copy(alpha = 0.16f) else PlTile.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            badgeLabel(st.quality), Modifier.width(52.dp), color = if (current || best) cs.primary else Color.White,
            fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
        )
        Column(Modifier.weight(1f).padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(facts, color = PlSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current || best) Text(
            if (current) "Playing" else "Best", Modifier.padding(start = 10.dp), color = cs.primary,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
        )
    }
}

private fun qualityBucket(q: Int): Int = when {
    q >= 2160 -> 2160
    q >= 1440 -> 1440
    q >= 1080 -> 1080
    q >= 720 -> 720
    q > 0 -> 480
    else -> 0
}

private fun bucketLabel(b: Int): String = when (b) {
    2160 -> "4K"; 1440 -> "1440p"; 1080 -> "1080p"; 720 -> "720p"; 480 -> "SD"; else -> "Other"
}

private fun badgeLabel(q: Int): String = when (val b = qualityBucket(q)) {
    2160 -> "4K"; 1440 -> "2K"; 1080 -> "1080p"; 720 -> "720p"; 480 -> "SD"; else -> if (b == 0) "—" else "${b}p"
}

private val SizeRx = Regex("""(\d+(?:\.\d+)?)\s?(GB|MB|GiB|MiB)""", RegexOption.IGNORE_CASE)
private val SeedRx = Regex("""(?:👤|seeders?\s*:?|seeds?\s*:?)\s*(\d+)""", RegexOption.IGNORE_CASE)

/** Small facts pulled from the addon's free-form text: size, seeders, HDR, codec, audio, source. */
private fun metaOf(s: Stream): List<String> {
    val t = "${s.name}\n${s.title}"
    val out = ArrayList<String>()
    SizeRx.find(t)?.let { out += "${it.groupValues[1]} ${it.groupValues[2].uppercase().replace("IB", "B")}" }
    if (s.torrent) SeedRx.find(t)?.let { out += "${it.groupValues[1]} seeds" }
    fun has(rx: String) = Regex(rx, RegexOption.IGNORE_CASE).containsMatchIn(t)
    when {
        has("""dolby[\s.-]?vision|\bDV\b|\bDoVi\b""") -> out += "Dolby Vision"
        has("""HDR10\+""") -> out += "HDR10+"
        has("""\bHDR""") -> out += "HDR"
    }
    when {
        has("""\bAV1\b""") -> out += "AV1"
        has("""HEVC|x265|H\.?265""") -> out += "HEVC"
        has("""AVC|x264|H\.?264""") -> out += "H.264"
    }
    when {
        has("""atmos""") -> out += "Atmos"
        has("""DDP?\s?5\.1|5\.1|EAC3|DTS""") -> out += "5.1"
    }
    when {
        has("""remux""") -> out += "Remux"
        has("""blu-?ray|bdrip|brrip""") -> out += "BluRay"
        has("""web-?dl|webrip""") -> out += "WEB"
        has("""\bCAM\b|\bHDCAM\b|\bTS\b|telesync""") -> out += "CAM"
    }
    if (has("""multi[\s.-]?(audio|sub)|dual[\s.-]?audio""")) out += "Multi-audio"
    return out.distinct().take(6)
}