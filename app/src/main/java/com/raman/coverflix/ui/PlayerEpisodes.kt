package com.raman.coverflix.ui

import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.raman.coverflix.data.Addons
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Episode
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.Tmdb
import com.raman.coverflix.data.toTitle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal data class PlayerEpisode(val name: String, val still: String?, val code: String, val request: StreamReq, val number: Int = 0)

internal data class EpisodeTab(val id: Int, val name: String)

/**
 * [tabs] are the seasons, [shown] the episodes of the selected one and [order] the run that previous / next walk
 * (every season for series; the current season for anime that has its own AniList entry per season).
 */
internal class PlayerEpisodes(
    val tabs: List<EpisodeTab>, val selected: Int, val shown: List<PlayerEpisode>, val order: List<PlayerEpisode>,
    val loading: Boolean, val select: (Int) -> Unit
) {
    private fun index(videoId: String) = order.indexOfFirst { it.request.id == videoId }
    fun previous(videoId: String): PlayerEpisode? = index(videoId).let { if (it > 0) order[it - 1] else null }
    fun next(videoId: String): PlayerEpisode? = index(videoId).let { if (it >= 0) order.getOrNull(it + 1) else null }
}

private val NoEpisodes = PlayerEpisodes(emptyList(), 0, emptyList(), emptyList(), false) {}

/** Null-safe for movies, live streams and downloads: they get an empty list and no episode buttons. */
@Composable
internal fun rememberPlayerEpisodes(ctx: PlayCtx?, data: AppData): PlayerEpisodes {
    if (ctx == null || (ctx.streamType != "series" && ctx.streamType != "anime")) return NoEpisodes
    val t = ctx.title
    if (t.src.startsWith(CS_SRC)) return sourceEpisodes(ctx)
    val prefix = ctx.label.substringBefore(" · ")
    val seasonal = t.kind == Kind.ANIME && (t.src == AniList.SRC || t.malId.isNotBlank())
    return key(t.key) {
        if (seasonal) {
            val state = rememberAnimeSeasons(t, data, enabled = true)
            if (state.phase == AnimeSeasonsState.Phase.FAILED) flatEpisodes(ctx, data, prefix)
            else {
                fun of(id: Int): List<PlayerEpisode> {
                    val entry = state.chain.firstOrNull { it.id == id } ?: return emptyList()
                    return state.episodesOf(id).filter { !it.unaired }.map { e ->
                        val label = listOfNotNull(prefix, state.labelOf(id), "E${e.number}").joinToString(" · ")
                        PlayerEpisode(
                            e.title ?: "Episode ${e.number}", e.still, "E${e.number}",
                            StreamReq("anime", e.videoId, label, e.number, entry.toTitle()), e.number
                        )
                    }
                }
                val tabs = if (state.chain.size > 1) state.chain.map { EpisodeTab(it.id, state.labelOf(it.id) ?: it.displayName) } else emptyList()
                PlayerEpisodes(
                    tabs, state.selectedId, of(state.selectedId), of(state.root?.id ?: 0),
                    state.phase == AnimeSeasonsState.Phase.LOADING || state.isLoading(state.selectedId)
                ) { state.select(it) }
            }
        } else flatEpisodes(ctx, data, prefix)
    }
}

@Composable
private fun flatEpisodes(ctx: PlayCtx, data: AppData, prefix: String): PlayerEpisodes {
    val t = ctx.title
    var all by remember { mutableStateOf<List<Episode>?>(null) }
    var picked by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        all = runCatching {
            when {
                t.src.startsWith("http") -> data.addonFor(t.src)?.let { Addons.metaDetail(it, t.type.ifBlank { "series" }, t.id).second }.orEmpty()
                    .let { eps ->
                        // Addon series without stills: borrow TMDB's (same as the details page).
                        val imdb = eps.firstOrNull()?.videoId?.substringBefore(':')?.takeIf { it.startsWith("tt") }
                        if (t.kind == Kind.SERIES && imdb != null) Tmdb.fillEpisodes(data.tmdbKey, imdb, eps) else eps
                    }
                t.kind == Kind.ANIME -> data.animeEpisodesFor(t.malId.ifBlank { t.id })
                data.tmdbKey.isNotBlank() -> {
                    val detail = Tmdb.detail(data.tmdbKey, t)
                    coroutineScope {
                        (1..detail.seasonCount).map { s ->
                            async { runCatching { Tmdb.season(data.tmdbKey, t.id, s, detail.imdbId) }.getOrDefault(emptyList()) }
                        }.awaitAll().flatten()
                    }
                }
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
            .filter { it.videoId.isNotBlank() }
            // Specials (season 0) go last.
            .sortedWith(compareBy<Episode>({ if (it.season == 0) Int.MAX_VALUE else it.season }, { it.number }))
    }
    val list = all.orEmpty()
    val seasons = list.map { it.season }.distinct()
    val current = list.firstOrNull { it.videoId == ctx.videoId }?.season ?: seasons.firstOrNull() ?: 1
    val selected = picked ?: current
    fun item(e: Episode) = PlayerEpisode(
        e.title.ifBlank { "Episode ${e.number}" }, e.still, if (seasons.size > 1 && e.season > 0) "S${e.season} · E${e.number}" else "E${e.number}",
        StreamReq(
            ctx.streamType, e.videoId, "$prefix · S${e.season}E${e.number}",
            if (ctx.streamType == "anime" && e.season == 1 && e.number > 0) e.number else 0, t
        ), e.number
    )
    return PlayerEpisodes(
        if (seasons.size > 1) seasons.map { EpisodeTab(it, if (it == 0) "Specials" else "Season $it") } else emptyList(),
        selected, list.filter { it.season == selected }.map(::item), list.map(::item), all == null
    ) { picked = it }
}

/** All episodes over the video, in a panel that slides in from the right. */
@Composable
internal fun EpisodeBrowser(
    visible: Boolean, episodes: PlayerEpisodes, currentId: String,
    onClose: () -> Unit, onPlay: (PlayerEpisode) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(visible, Modifier.fillMaxSize(), enter = fadeIn(tween(140)), exit = fadeOut(tween(140))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).scrimClickable { onClose() })
    }
    AnimatedVisibility(
        visible, Modifier.fillMaxSize(),
        enter = PlayerMotion.panelEnter,
        exit = PlayerMotion.panelExit
    ) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        val shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
        Column(
            Modifier.widthIn(max = 380.dp).fillMaxWidth(0.88f).fillMaxHeight()
                .clip(shape).background(PlSurface.copy(alpha = 0.97f))
                .scrimClickable { }
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Episodes", Modifier.weight(1f), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                PlIconButton(Ti.X, "Close", onClose)
            }
            if (episodes.tabs.isNotEmpty()) LazyRow(
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(episodes.tabs) { tab -> PlChip(tab.name, tab.id == episodes.selected, { episodes.select(tab.id) }) }
            }
            if (episodes.shown.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
                if (episodes.loading) FlixSpinner(Modifier.height(40.dp).width(40.dp), color = Color.White, strokeWidth = 3.dp)
                else Text("No episodes found", color = PlSecondary)
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(episodes.selected) {
                    listState.scrollToItem(episodes.shown.indexOfFirst { it.request.id == currentId }.coerceAtLeast(0))
                }
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp), state = listState,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(episodes.shown) { e ->
                        val now = e.request.id == currentId
                        val tapView = androidx.compose.ui.platform.LocalView.current
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(if (now) cs.primary.copy(alpha = 0.16f) else PlTile)
                                .border(1.5.dp, if (now) cs.primary else Color.Transparent, RoundedCornerShape(14.dp))
                                .clickable { FlixHaptics.perform(tapView, if (now) Haptic.TICK else Haptic.CLICK); if (now) onClose() else onPlay(e) }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (e.still != null || now) Box(Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(10.dp)), Alignment.Center) {
                                if (e.still != null) AsyncImage(e.still, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                                if (now) {
                                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)))
                                    NowPlayingBars(cs.primary)
                                }
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(if (now) "${e.code}  •  NOW PLAYING" else e.code, color = if (now) cs.primary else PlSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(e.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (!now) Icon(Ti.Play, null, Modifier.height(18.dp).width(18.dp), tint = Color.White)
                        }
                    }
                    item { Box(Modifier.height(12.dp)) }
                }
            }
        }
    }
    }
}

/** Three bouncing bars marking the episode that is playing. */
@Composable
internal fun NowPlayingBars(color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    Row(modifier.height(18.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        listOf(420, 580, 350).forEach { ms ->
            val h by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms), RepeatMode.Reverse), label = "bar")
            Box(Modifier.width(4.dp).fillMaxHeight(h).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}
