@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.lazy.LazyRow
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.Episode
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun episodePrefs(c: Context) = c.getSharedPreferences("episode_view", Context.MODE_PRIVATE)
fun compactEpisodes(c: Context) = episodePrefs(c).getBoolean("compact", false)
fun saveCompactEpisodes(c: Context, on: Boolean) = episodePrefs(c).edit().putBoolean("compact", on).apply()

/** Square numbered boxes, one per episode. [current] is highlighted (the one playing). */
@Composable
fun EpisodeGrid(
    numbers: List<Int>, dimmed: Set<Int> = emptySet(), current: Int? = null, box: Dp = 56.dp,
    modifier: Modifier = Modifier.padding(top = 14.dp), onPick: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    // More than 100 boxes are split into ranges, opening on the one with the episode being watched.
    val blocks = remember(numbers) { numbers.chunked(100) }
    var block by remember(numbers) { mutableStateOf(blocks.indexOfFirst { current in it }.coerceAtLeast(0)) }
    Column(modifier.fillMaxWidth()) {
    if (blocks.size > 1) LazyRow(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(blocks.size) { i -> FlixChip("${blocks[i].first()} – ${blocks[i].last()}", i == block, { block = i }) }
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.getOrNull(block).orEmpty().forEach { n ->
            val now = n == current
            Box(
                Modifier.size(box).clip(RoundedCornerShape(14.dp))
                    .background(if (now) cs.primary else cs.surfaceContainerHigh)
                    .bounceClick { onPick(n) },
                Alignment.Center
            ) {
                Text(
                    "$n", fontWeight = FontWeight.Bold,
                    color = if (now) cs.onPrimary else cs.onSurface.copy(alpha = if (n in dimmed) 0.35f else 1f)
                )
            }
        }
    }
    }
}

private val EP_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

/** A series episode on the details page: still with the number on it, name, date / runtime, and the synopsis. */
@Composable
fun SeriesEpisodeRow(e: Episode, fallbackArt: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val upcoming = e.airDate?.let { d -> runCatching { LocalDate.parse(d).isAfter(LocalDate.now()) }.getOrDefault(false) } == true
    Column(
        Modifier.fillMaxWidth().clip(shape).background(cs.surfaceContainerHigh.copy(alpha = 0.48f))
            .border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), shape)
            .bounceClick(Haptic.CLICK, onClick).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val art = e.still ?: fallbackArt
            Box(
                Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(cs.onSurface.copy(alpha = 0.08f)),
                Alignment.Center
            ) {
                if (art != null) AsyncImage(art, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                if (e.still == null) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.35f)))
                Text(
                    "${e.number}", Modifier.align(Alignment.BottomStart).padding(6.dp)
                        .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(e.title.ifBlank { "Episode ${e.number}" }, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                val sub = listOfNotNull(
                    if (e.season == 0) "Special ${e.number}" else "S${e.season} • E${e.number}",
                    e.airDate?.let { d -> runCatching { LocalDate.parse(d).format(EP_DAY) }.getOrNull() },
                    e.runtime.takeIf { it > 0 }?.let { "${it}m" },
                    "Not aired yet".takeIf { upcoming }
                ).joinToString(" • ")
                Text(sub, color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(cs.onSurface.copy(alpha = 0.1f)), Alignment.Center) {
                Icon(if (upcoming) Ti.Clock else Ti.Play, null, Modifier.size(20.dp), tint = cs.onSurface)
            }
        }
        e.overview?.takeIf { it.isNotBlank() }?.let {
            Text(
                it, Modifier.padding(top = 10.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                maxLines = 3, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
