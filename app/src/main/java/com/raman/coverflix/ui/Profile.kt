@file:OptIn(ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.border
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.ExternalApiPrefs
import com.raman.coverflix.data.AniList
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import com.raman.coverflix.data.Addons
import com.raman.coverflix.data.OpenSubtitles
import com.raman.coverflix.data.Cloudstream
import com.raman.coverflix.data.CsPlugin
import com.raman.coverflix.data.CsRepo
import com.raman.coverflix.data.ListStatus
import com.raman.coverflix.data.TrackerAccount
import com.raman.coverflix.data.SourceHealth
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.UserProfile
import kotlinx.coroutines.launch

private const val MAX_PROFILES = 6

internal class SettingItem(
    val icon: ImageVector, val title: String, val subtitle: String, val tone: Int = 0,
    val value: String? = null, val chevron: Boolean = true, val onClick: () -> Unit
)

/** Which page of the Profile tab is open: null = the profile itself, "settings" and its sub-pages above it. Kept globally so it survives opening Appearance and coming back. */
private object ProfileNav { var page by mutableStateOf<String?>(null) }

private fun parentOf(p: String?): String? = when {
    p == null || p == "settings" -> null // Settings sits right above the Profile page (the tab's root)
    p.startsWith("repo:") || p.startsWith("nuvio:") || p.startsWith("ani:") -> "sources"
    else -> "settings"
}

private fun depthOf(p: String?): Int = when {
    p == null -> 0
    p == "settings" -> 1
    p.startsWith("repo:") || p.startsWith("nuvio:") || p.startsWith("ani:") -> 3
    else -> 2
}

/** Jump straight to a Profile sub-page (used by "Connect account", "Open Sources", manga settings). */
fun openProfilePage(page: String?) { ProfileNav.page = page }

/**
 * Profile tab. The profile itself (avatar, who's watching, library) is the root; the gear in its top bar opens
 * Settings, whose sub-pages (accounts, sources, manga, data, about) open one level further in.
 */
@Composable
fun ProfileScreen(
    data: AppData, onOpen: (Title) -> Unit, onAppearance: () -> Unit = {}, onSwitchProfile: () -> Unit = {},
    onManga: (MangaRoute) -> Unit = {}
) {
    val page = ProfileNav.page
    // Tabs stay composed while hidden, so only react to Back while this tab is the visible one.
    BackHandler(enabled = page != null && LocalRouteActive.current) { ProfileNav.page = parentOf(page) }
    val listState = rememberLazyListState() // hoisted so the profile keeps its scroll position while Settings is open
    // Settings keeps its place while one of its pages is open, and starts at the top when opened afresh.
    val settingsState = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(page) { if (page == null) settingsState.scrollToItem(0) }
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (depthOf(targetState) > depthOf(initialState)) {
                (slideInHorizontally(tween(FlixMotion.ms(280), easing = FlixMotion.Standard)) { it / 6 } +
                        fadeIn(tween(FlixMotion.ms(200)))) togetherWith fadeOut(tween(FlixMotion.ms(110)))
            } else {
                fadeIn(tween(FlixMotion.ms(200))) togetherWith
                        (slideOutHorizontally(tween(FlixMotion.ms(240), easing = FlixMotion.Standard)) { it / 6 } +
                                fadeOut(tween(FlixMotion.ms(130))))
            }
        },
        label = "profilePage"
    ) { p ->
        val back = { ProfileNav.page = parentOf(p) }
        when {
            p == null -> ProfileHome(data, onOpen, onSwitchProfile, listState = listState) { ProfileNav.page = it }
            p == "settings" -> SettingsPage(data, onAppearance, back, settingsState) { ProfileNav.page = it }
            p == "accounts" -> AccountsPage(data, back)
            p == "sources" -> SourcesPage(data, back) { ProfileNav.page = it }
            p == "streaming" -> StreamingPage(data, back)
            p == "manga" -> MangaSettingsPage(data, back)
            p == "manga_sources" -> MangaSourcesPage(data, onManga, back)
            p == "manga_extensions" -> MangaExtensionsScreen(data, back)
            p == "data" -> DataPage(data, back)
            p == "security" -> SecurityPage(data, back)
            p == "privacy" -> PrivacyPage(back)
            p == "player" -> PlayerSettingsPage(back)
            p == "subtitles" -> SubtitleSettingsPage(back)
            p == "notifications" -> NotificationsPage(back)
            p.startsWith("repo:") -> RepoPage(data, p.removePrefix("repo:").toIntOrNull() ?: -1, back)
            p.startsWith("nuvio:") -> NuvioRepoPage(data, p.removePrefix("nuvio:").toIntOrNull() ?: -1, back)
            p.startsWith("ani:") -> AniRepoPage(data, p.removePrefix("ani:").toIntOrNull() ?: -1, back)
            p == "developer" -> DeveloperPage(back)
            p == "m3u" -> M3uPage(back)
            else -> AboutPage(back)
        }
    }
}

/** The Settings page: grouped by what you use it for. Heavier groups open their own page. */
@Composable
private fun SettingsPage(
    data: AppData, onAppearance: () -> Unit, onBack: (() -> Unit)?,
    listState: androidx.compose.foundation.lazy.LazyListState, onPage: (String) -> Unit
) {
    val ctx = LocalContext.current
    val anime = listOf(data.aniAccount, data.malAccount).count { it != null }
    val me = data.activeProfile
    PageScaffold("Settings", "Make KIRIN yours", onBack, listState) {
        item {
            val cs = MaterialTheme.colorScheme
            var layoutDialog by remember { mutableStateOf(false) }
            if (layoutDialog) LayoutPickerDialog(onDone = { layoutDialog = false })
            var languageDialog by remember { mutableStateOf(false) }
            if (languageDialog) LanguageDialog(onDismiss = { languageDialog = false })
            Row(
                Modifier.fillMaxWidth().flixCard().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfilePic(me, 56.dp, circle = true, ring = false)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(me.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${data.watchlist.size} saved · ${data.addons.size + data.csRepos.size} sources · $anime account${if (anime == 1) "" else "s"}",
                        Modifier.padding(top = 2.dp), color = cs.mutedText, style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            SettingsGroup(
                "Personalise",
                listOf(
                    SettingItem(
                        if (FlixLayout.isTv) Ti.DeviceTv else Ti.DeviceMobile, "Layout", "Mobile or TV interface",
                        value = FlixLayout.summary
                    ) { layoutDialog = true },
                    SettingItem(
                        Ti.Palette, "Appearance", "Accent color, cards and fonts",
                        value = null, onClick = onAppearance
                    ),
                    SettingItem(
                        Ti.Language, "Language", "Choose the language KIRIN is shown in",
                        value = languageSummary()
                    ) { languageDialog = true }
                ),
                top = 24.dp, horizontal = 0.dp
            )
            SettingsGroup(
                "Playback",
                listOf(
                    SettingItem(Ti.Adjustments, "Player", "Controls, gestures, buttons, episodes") { onPage("player") },
                    SettingItem(Ti.Captions, "Subtitles", "Fonts, outline, shadow, spacing and position") { onPage("subtitles") },
                    SettingItem(Ti.Bolt, "Streaming", "Auto-resolve, quality and source health") { onPage("streaming") }
                ),
                top = 24.dp, horizontal = 0.dp
            )
            NotifyPrefs.init(ctx)
            SettingsGroup(
                "Stay in the loop",
                listOf(
                    SettingItem(
                        Ti.Bell, "Notifications", "New releases, trending titles and new anime episodes",
                        value = if (NotifyPrefs.enabled && ReleaseNotifier.permitted(ctx)) "On" else "Off"
                    ) { onPage("notifications") }
                ),
                top = 24.dp, horizontal = 0.dp
            )
            SettingsGroup(
                "Accounts & sync",
                listOf(
                    SettingItem(
                        Ti.ListCheck, "Anime accounts", "Sync your list with AniList & MyAnimeList",
                        value = if (anime > 0) "$anime connected" else "Not connected"
                    ) { onPage("accounts") }
                ),
                top = 24.dp, horizontal = 0.dp
            )
            SettingsGroup(
                "Content & sources",
                listOf(
                    SettingItem(
                        Ti.Puzzle, "Sources", "CloudStream, Aniyomi, Nuvio and Stremio",
                        value = (data.addons.size + data.csRepos.size + data.aniRepos.size + data.nuvioRepos.size).takeIf { it > 0 }?.toString()
                    ) { onPage("sources") }
                ),
                top = 24.dp, horizontal = 0.dp
            )
            SettingsGroup(
                "Manga",
                listOf(
                    SettingItem(Ti.Book, "Manga sources", "Browse, pin and configure installed sources") { onPage("manga_sources") },
                    SettingItem(Ti.Puzzle, "Manga extensions", "Repositories, install and update") { onPage("manga_extensions") },
                    SettingItem(Ti.Adjustments, "Manga settings", "Reader, library, downloads and backup") { onPage("manga") }
                ),
                top = 24.dp, horizontal = 0.dp
            )
            SettingsGroup(
                "Storage & privacy",
                listOf(
                    SettingItem(
                        Ti.Lock, "Security", "Profile lock, 18+ content",
                        value = if (me.locked) "Locked" else null
                    ) { onPage("security") },
                    SettingItem(Ti.Database, "Data & storage", "Cache, search history, continue watching") { onPage("data") },
                    SettingItem(Ti.InfoCircle, "Privacy policy", "What stays on your device") { onPage("privacy") }
                ),
                top = 24.dp, horizontal = 0.dp
            )
            SettingsGroup(
                "About",
                listOf(
                    SettingItem(Ti.Share, "Report a bug", "Send us what went wrong, with device details", chevron = false) {
                        sendBugReport(ctx)
                    },
                    SettingItem(
                        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(com.raman.coverflix.R.drawable.ic_github),
                        "About developer", "Developer card, UPI support and GitHub"
                    ) { onPage("developer") },
                    SettingItem(Ti.InfoCircle, "About KIRIN", "Version, updates and feedback") { onPage("about") }
                ),
                top = 24.dp, horizontal = 0.dp
            )
        }
        item { SettingsFooter() }
    }
}

@Composable
private fun ProfileHome(
    data: AppData, onOpen: (Title) -> Unit, onSwitchProfile: () -> Unit,
    onBack: (() -> Unit)? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    onPage: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val me = data.activeProfile
    var editing by remember { mutableStateOf<UserProfile?>(null) }
    var creating by remember { mutableStateOf(false) }
    var unlocking by remember { mutableStateOf<UserProfile?>(null) }

    val ls = listState
    // Same logic as the other tabs' top bar: 0 over the header, 1 once it has scrolled away (drives the gear's solid background).
    val barStartPx = with(androidx.compose.ui.platform.LocalDensity.current) { 90.dp.toPx() }
    val barProgress by remember(barStartPx) {
        androidx.compose.runtime.derivedStateOf {
            if (ls.firstVisibleItemIndex > 0) 1f
            else ((ls.firstVisibleItemScrollOffset - barStartPx) / (barStartPx * 1.2f)).coerceIn(0f, 1f)
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().blurSource(LocalHaze.current), state = ls, contentPadding = PaddingValues(bottom = 140.dp)) {
            item {
                val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val bannerH = topInset + 176.dp
                val (c1, c2) = bannerColors(me)
                Box(Modifier.fillMaxWidth()) {
                    ProfileBanner(me, Modifier.fillMaxWidth().height(bannerH + 48.dp))
                    Column(
                        Modifier.fillMaxWidth().padding(top = bannerH - 86.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.bounceClick { editing = me }, contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(156.dp).clip(CircleShape)
                                    .background(Brush.radialGradient(listOf(c1.copy(alpha = 0.40f), Color.Transparent)))
                            )
                            Box(
                                Modifier.size(124.dp).border(2.dp, Brush.sweepGradient(listOf(c1, c2, c1)), CircleShape).padding(6.dp),
                                Alignment.Center
                            ) { ProfilePic(me, 112.dp, circle = true, ring = false) }
                            Box(
                                Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 20.dp).size(32.dp)
                                    .clip(CircleShape).background(cs.surfaceContainerHighest)
                                    .border(1.dp, cs.background, CircleShape),
                                Alignment.Center
                            ) { Icon(Ti.Pencil, "Edit profile", Modifier.size(16.dp), tint = cs.onSurface) }
                        }
                        Text(
                            me.name, Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.5).sp), fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (data.profiles.size > 1) "${data.profiles.size} profiles on this device" else "Your profile",
                            Modifier.padding(top = 2.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge
                        )
                        if (me.bio.isNotBlank()) Text(
                            me.bio, Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp), color = cs.onSurface.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis
                        )
                        // one glass stat card with hairline dividers
                        Row(
                            Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp).fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer.copy(alpha = 0.7f))
                                .border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                                .padding(vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val stats = listOf(
                                "${data.watchlist.size}" to "Saved",
                                "${data.progress.size}" to "Watching",
                                "${data.addons.size}" to "Addons"
                            )
                            stats.forEachIndexed { i, (v, l) ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(l, color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                }
                                if (i < stats.lastIndex) Box(Modifier.width(1.dp).height(28.dp).background(cs.outlineVariant.copy(alpha = 0.4f)))
                            }
                        }
                        Row(
                            Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BouncyButton("Edit profile", Ti.Pencil, { editing = me }, Modifier.weight(1f))
                            if (data.profiles.size > 1) {
                                BouncyButton("Switch", Ti.User, onSwitchProfile, Modifier.weight(1f), filled = false)
                            }
                        }
                    }
                }
            }

            if (me.covers.isNotEmpty()) item {
                SectionHeader("Favourites", Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowItems(me.covers.distinct(), key = { it }) { url ->
                        Box(
                            Modifier.width(112.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(18.dp))
                                .background(cs.surfaceContainerHighest)
                        ) {
                            coil.compose.AsyncImage(url, "Favourite cover", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }

            item {
                SectionHeader("Who’s watching", Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    rowItems(data.profiles.toList().distinctBy { it.id }, key = { it.id }) { p ->
                        val active = p.id == data.activeProfileId
                        Column(
                            Modifier.width(80.dp).bounceClick { if (active) editing = p else if (p.locked) unlocking = p else data.switchProfile(p.id) },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ProfilePic(p, 72.dp, selected = active, circle = active)
                            Text(
                                p.name, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (active) cs.primary else cs.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                    if (data.profiles.size < MAX_PROFILES) item {
                        Column(Modifier.width(80.dp).bounceClick { creating = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(72.dp).clip(RoundedCornerShape(34)).background(cs.surfaceContainerHighest),
                                Alignment.Center
                            ) { Icon(Ti.Plus, "Add profile", Modifier.size(30.dp), tint = cs.onSurfaceVariant) }
                            Text(
                                "Add", Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    if (data.watchlist.isEmpty()) "My list" else "My list · ${data.watchlist.size}",
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 12.dp)
                )
                if (data.watchlist.isEmpty()) {
                    Row(
                        Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
                            .background(cs.surfaceContainer).padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(18.dp)).background(cs.primaryContainer), Alignment.Center) {
                            Icon(Ti.Bookmark, null, tint = cs.onPrimaryContainer)
                        }
                        Text(
                            "Nothing here yet. Tap Add to my list on any title, or long-press a poster, to keep it here.",
                            Modifier.padding(start = 14.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    // null = everything; otherwise one status (Plan to watch, Watching, On hold, Completed, …).
                    var pick by remember { mutableStateOf<ListStatus?>(null) }
                    val counts = ListStatus.entries.associateWith { st -> data.watchlist.count { data.statusOf(it) == st } }
                    val shown = pick?.takeIf { (counts[it] ?: 0) > 0 }
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "all") { FlixChip("All ${data.watchlist.size}", shown == null, { pick = null }) }
                        rowItems(ListStatus.entries.filter { (counts[it] ?: 0) > 0 }, key = { it.name }) { st ->
                            FlixChip("${st.label} ${counts[st]}", shown == st, { pick = st })
                        }
                    }
                    LazyRow(
                        Modifier.padding(top = 14.dp), contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems(data.watchlist.filter { shown == null || data.statusOf(it) == shown }.distinctBy { it.key }, key = { it.key }) {
                            PosterCard(it, onClick = { onOpen(it) }, saved = true, onLongClick = { data.listTarget = it })
                        }
                    }
                }
            }
            if (data.library.isNotEmpty()) item {
                val present = ListStatus.entries.filter { st -> data.library.any { it.status == st } }
                var sel by remember { mutableStateOf<ListStatus?>(null) }
                val cur = sel?.takeIf { it in present } ?: present.first()
                SectionHeader("My anime list · ${data.library.size}", Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems(present, key = { it.name }) { st ->
                        FlixChip("${st.label} ${data.library.count { it.status == st }}", st == cur, { sel = st })
                    }
                }
                LazyRow(
                    Modifier.padding(top = 14.dp), contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems(data.library.filter { it.status == cur }.distinctBy { it.title.key }, key = { it.title.key }) { e ->
                        PosterCard(e.title, onClick = { onOpen(e.title) }, saved = false)
                    }
                }
            }
            if (data.recent.isNotEmpty()) item {
                SectionHeader("Recently viewed", Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowItems(data.recent.toList().distinctBy { it.key }, key = { it.key }) { PosterCard(it, onClick = { onOpen(it) }) }
                }
            }
        }
        ProgressiveBlurEdge(top = true, height = 100.dp, modifier = Modifier.align(Alignment.TopCenter), alpha = { barProgress })
        // Pinned top bar (title + the app's own settings gear); the gear goes from glass to solid as you scroll.
        FlixTopBar(
            "Profile", barProgress, Modifier.align(Alignment.TopCenter),
            scrollPx = { if (ls.firstVisibleItemIndex == 0) ls.firstVisibleItemScrollOffset else Int.MAX_VALUE / 2 },
            leading = if (onBack != null) ({ GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = barProgress) }) else null
        ) {
            GlassIconButton(
                androidx.compose.ui.graphics.vector.ImageVector.vectorResource(com.raman.coverflix.R.drawable.ic_settings),
                "Settings", { onPage("settings") }, solid = barProgress
            )
        }
    }

    unlocking?.let { pr ->
        PinEntryDialog(
            "Enter PIN", "${pr.name} is locked", { data.checkPin(pr.id, it) }, { unlocking = null },
            { unlocking = null; data.switchProfile(pr.id) }
        )
    }
    if (creating) ProfileEditorDialog(data, null, onDismiss = { creating = false }, onSaved = { data.switchProfile(it.id) })
    editing?.let { ProfileEditorDialog(data, it, onDismiss = { editing = null }) }
}

@Composable
internal fun PageScaffold(
    title: String, subtitle: String, onBack: (() -> Unit)?,
    state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    // TV: settings read as a centred column (like Google TV's), not rows stretched edge to edge of the screen.
    val tv = FlixLayout.isTv
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val side = if (tv) ((screenW - 80 - 760) / 2).coerceAtLeast(40).dp else 20.dp
    LazyColumn(
        Modifier.fillMaxSize().blurSource(LocalHaze.current).statusBarsPadding(),
        state = state,
        contentPadding = PaddingValues(start = side, end = side, top = if (tv) 28.dp else 12.dp, bottom = if (tv) 48.dp else 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = 1f)
                Column(Modifier.padding(start = if (onBack != null) 14.dp else 4.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = (-0.4).sp), fontWeight = FontWeight.Bold)
                    if (subtitle.isNotBlank()) Text(subtitle, color = cs.mutedText, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        content()
    }
}

@Composable
private fun ListCard(title: String, subtitle: String?, onRemove: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().flixCard()
            .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(
                subtitle, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall
            )
        }
        FlixChip("Remove", false, onRemove)
    }
}

@Composable
internal fun InfoCard(text: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().flixCard().padding(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(Ti.InfoCircle, null, Modifier.size(22.dp), tint = cs.primary)
        Text(text, Modifier.padding(start = 12.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

private fun openUrl(ctx: android.content.Context, url: String) {
    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun clipboardText(ctx: android.content.Context): String? =
    (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
        ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

@Composable
private fun SourcesPage(data: AppData, onBack: () -> Unit, onPage: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var csUrl by remember { mutableStateOf("") }
    var csBusy by remember { mutableStateOf(false) }
    var csMsg by remember { mutableStateOf<String?>(null) }
    var anUrl by remember { mutableStateOf("") }
    var anBusy by remember { mutableStateOf(false) }
    var anMsg by remember { mutableStateOf<String?>(null) }
    var nvUrl by remember { mutableStateOf("") }
    var nvBusy by remember { mutableStateOf(false) }
    var nvMsg by remember { mutableStateOf<String?>(null) }
    var adUrl by remember { mutableStateOf("") }
    var adBusy by remember { mutableStateOf(false) }
    var adMsg by remember { mutableStateOf<String?>(null) }
    PageScaffold("Sources", "", onBack) {
        // 1 · CloudStream repositories
        item { SourceHeader("CloudStream", data.csRepos.size) }
        items(data.csRepos.toList().size) { i ->
            val r = data.csRepos.getOrNull(i) ?: return@items
            SourceRow(r.name, data.csInstalledCount(r).takeIf { it > 0 }?.let { "$it installed" }, { onPage("repo:$i") }) { data.removeCsRepo(r) }
        }
        item {
            SourceAddField(csUrl, { csUrl = it }, "Repository link or code", csBusy, csMsg, { clipboardText(ctx)?.let { csUrl = it.trim() } }) {
                if (!csBusy && csUrl.isNotBlank()) scope.launch {
                    csBusy = true; csMsg = null
                    runCatching { Cloudstream.resolve(csUrl) }
                        .onSuccess { data.addCsRepo(it); csUrl = ""; csMsg = "Added ${it.name}" }
                        .onFailure { csMsg = it.message ?: "Couldn’t read that repository" }
                    csBusy = false
                }
            }
        }

        // 2 · Aniyomi extension repositories
        item { SourceHeader("Aniyomi extensions", data.aniRepos.size) }
        items(data.aniRepos.toList().size) { i ->
            val r = data.aniRepos.getOrNull(i) ?: return@items
            SourceRow(r.name, data.aniInstalledCount(r).takeIf { it > 0 }?.let { "$it installed" }, { onPage("ani:$i") }) { data.removeAniRepo(r) }
        }
        item {
            SourceAddField(anUrl, { anUrl = it }, "Repository link", anBusy, anMsg, { clipboardText(ctx)?.let { anUrl = it.trim() } }) {
                if (!anBusy && anUrl.isNotBlank()) scope.launch {
                    anBusy = true; anMsg = null
                    runCatching { com.raman.coverflix.ani.AniRepos.resolve(anUrl) }
                        .onSuccess { data.addAniRepo(it); anUrl = ""; anMsg = "Added ${it.name}" }
                        .onFailure { anMsg = it.message ?: "Couldn’t read that repository" }
                    anBusy = false
                }
            }
        }

        // 3 · Nuvio plugin repositories
        item { SourceHeader("Nuvio plugins", data.nuvioRepos.size) }
        items(data.nuvioRepos.toList().size) { i ->
            val r = data.nuvioRepos.getOrNull(i) ?: return@items
            SourceRow(r.name, data.nuvioInstalledCount(r).takeIf { it > 0 }?.let { "$it installed" }, { onPage("nuvio:$i") }) { data.removeNuvioRepo(r) }
        }
        item {
            SourceAddField(nvUrl, { nvUrl = it }, "Manifest or repository link", nvBusy, nvMsg, { clipboardText(ctx)?.let { nvUrl = it.trim() } }) {
                if (!nvBusy && nvUrl.isNotBlank()) scope.launch {
                    nvBusy = true; nvMsg = null
                    runCatching { com.raman.coverflix.nuvio.NuvioRepos.resolve(nvUrl) }
                        .onSuccess { data.addNuvioRepo(it); nvUrl = ""; nvMsg = "Added ${it.name}" }
                        .onFailure { nvMsg = it.message ?: "Couldn’t read that repository" }
                    nvBusy = false
                }
            }
        }

        // 4 · Nuvio / Stremio addons
        item { SourceHeader("Nuvio / Stremio addons", data.addons.size) }
        items(data.addons.toList().size) { i ->
            val a = data.addons.getOrNull(i) ?: return@items
            SourceRow(
                a.name, a.version.takeIf { it.isNotBlank() }?.let { "v$it" }, null,
                extra = if (a.configurable) ({ FlixChip("Configure", false, { openUrl(ctx, a.base + "/configure") }) }) else null
            ) { data.removeAddon(a) }
        }
        item {
            SourceAddField(adUrl, { adUrl = it }, "manifest.json or stremio:// link", adBusy, adMsg, { clipboardText(ctx)?.let { adUrl = it.trim() } }) {
                if (!adBusy && adUrl.isNotBlank()) scope.launch {
                    adBusy = true; adMsg = null
                    runCatching { Addons.install(adUrl) }
                        .onSuccess { data.addAddon(it); adUrl = ""; adMsg = "Installed ${it.name}" }
                        .onFailure { adMsg = it.message ?: "Couldn’t install that addon" }
                    adBusy = false
                }
            }
        }
    }
}

/** Small caps section title with a count on the right; the only label the Sources page needs. */
@Composable
private fun SourceHeader(title: String, count: Int) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title.uppercase(), Modifier.weight(1f), color = cs.mutedText,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp
        )
        if (count > 0) Text("$count", color = cs.mutedText, style = MaterialTheme.typography.labelMedium)
    }
}

/** One repository or addon: its name, how many of its plugins are installed, and Remove. Tapping opens the repo when [onOpen] is set. */
@Composable
private fun SourceRow(title: String, detail: String?, onOpen: (() -> Unit)?, extra: (@Composable () -> Unit)? = null, onRemove: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer)
            .let { if (onOpen != null) it.bounceClick { onOpen() } else it }
            .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        }
        extra?.invoke()
        Spacer(Modifier.width(6.dp))
        FlixChip("Remove", false, onRemove)
    }
}

/** One input per source type: shows Paste while empty and Add once there is a link. A message appears only after an attempt. */
@Composable
private fun SourceAddField(
    value: String, onChange: (String) -> Unit, hint: String, busy: Boolean, message: String?,
    onPaste: () -> Unit, onAdd: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column {
        TextField(
            value, onChange, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(hint) }, shape = RoundedCornerShape(24.dp),
            trailingIcon = {
                Box(Modifier.padding(end = 8.dp)) {
                    if (value.isBlank()) FlixChip("Paste", false, onPaste)
                    else FlixChip(if (busy) "Adding…" else "Add", true, onAdd)
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = cs.surfaceContainerHighest, unfocusedContainerColor = cs.surfaceContainerHighest,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
            )
        )
        message?.let { Text(it, Modifier.padding(start = 16.dp, top = 6.dp), color = cs.tertiary, style = MaterialTheme.typography.bodySmall) }
    }
}

// ───── Streaming ─────

private class HealthRow(val key: String, val name: String, val rec: SourceHealth.Record?)

/** Every source Reikai knows about, grouped in the same order as the Sources page: plugins and addons you installed plus anything that has been tried. */
private fun healthGroups(data: AppData): List<Pair<String, List<HealthRow>>> {
    val all = SourceHealth.all()
    val prefixes = listOf("CloudStream · " to "CloudStream", "Aniyomi · " to "Aniyomi", "Nuvio · " to "Nuvio plugins")
    val order = compareByDescending<HealthRow> { it.rec?.plays ?: 0 }.thenBy { it.name.lowercase() }
    val out = ArrayList<Pair<String, List<HealthRow>>>()
    for ((prefix, label) in prefixes) {
        val rows = all.filterKeys { it.startsWith(prefix) }.map { (k, r) -> HealthRow(k, k.removePrefix(prefix), r) }.sortedWith(order)
        if (rows.isNotEmpty()) out += label to rows
    }
    val plugin = prefixes.map { it.first }
    val addonRows = (data.addons.map { it.name } + all.keys.filter { k -> plugin.none { k.startsWith(it) } })
        .distinct().map { HealthRow(it, it, all[it]) }.sortedWith(order)
    if (addonRows.isNotEmpty()) out += "Nuvio / Stremio addons" to addonRows
    return out
}

@Composable
private fun HealthLine(row: HealthRow) {
    val cs = MaterialTheme.colorScheme
    val r = row.rec
    val (label, bg, fg) = when {
        SourceHealth.isSkippable(row.key) -> Triple("Failing", cs.errorContainer, cs.onErrorContainer)
        r == null || (r.checkedAt == 0L && r.plays == 0) -> Triple("Untested", cs.surfaceContainerHighest, cs.onSurfaceVariant)
        r.errors > 0 || r.playFails > 0 -> Triple("Unstable", cs.tertiaryContainer, cs.onTertiaryContainer)
        r.avgMs > 8_000 -> Triple("Slow", cs.surfaceContainerHighest, cs.onSurface)
        else -> Triple("Working", cs.primaryContainer, cs.onPrimaryContainer)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(row.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        if (r != null && r.avgMs > 0) Text("%.1fs".format(r.avgMs / 1000.0), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.width(10.dp))
        InfoPill(label, bg, fg)
    }
}

/** Streaming: how Play picks a stream, the quality target and cache, a health check for every source, and subtitles. */
@Composable
private fun StreamingPage(data: AppData, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var externalEnabled by remember { mutableStateOf(ExternalApiPrefs.isEnabled(context)) }
    var movieTemplate by remember { mutableStateOf(ExternalApiPrefs.movieTemplate(context)) }
    var tvTemplate by remember { mutableStateOf(ExternalApiPrefs.tvTemplate(context)) }
    var tick by remember { mutableIntStateOf(0) } // health is not Compose state: bump to re-read
    var testing by remember { mutableStateOf(false) }
    LaunchedEffect(testing) { while (testing) { delay(1_200); tick++ } }
    val groups = remember(tick, data.addons.size) { healthGroups(data) }
    PageScaffold("Streaming", "", onBack) {
        item { SourceHeader("External streaming API", 0) }
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SwitchRow(
                    "Use external API for movies and TV",
                    "When enabled, KIRIN opens the configured player inside the app instead of searching installed sources.",
                    externalEnabled
                ) {
                    externalEnabled = it
                    ExternalApiPrefs.setEnabled(context, it)
                }
                Text("Movie player URL template", Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
                Text("Use {id} for the TMDB or IMDb ID.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                ProfileField(movieTemplate, { movieTemplate = it }, "https://bingeapi.st/embed/movie/{id}")
                Text("TV episode URL template", Modifier.padding(top = 12.dp), fontWeight = FontWeight.Bold)
                Text("Use {id}, {season} and {episode}. The URL must be HTTPS.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                ProfileField(tvTemplate, { tvTemplate = it }, "https://bingeapi.st/embed/tv/{id}/{season}/{episode}")
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlixChip("Save templates", true, {
                        if (ExternalApiPrefs.saveTemplates(context, movieTemplate, tvTemplate)) {
                            Toast.makeText(context, "External API templates saved", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Check both HTTPS URL templates and their placeholders", Toast.LENGTH_LONG).show()
                        }
                    })
                    FlixChip("BingeAPI defaults", false, {
                        ExternalApiPrefs.restoreDefaults(context)
                        movieTemplate = ExternalApiPrefs.movieTemplate(context)
                        tvTemplate = ExternalApiPrefs.tvTemplate(context)
                    })
                }
            }
        }
        item { SourceHeader("Playback", 0) }
        item { PlaybackSettings(data) }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "SOURCE HEALTH", Modifier.weight(1f), color = MaterialTheme.colorScheme.mutedText,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp
                )
                FlixChip(if (testing) "Testing…" else "Test all", false, {
                    if (!testing) scope.launch { testing = true; try { data.testSources() } finally { testing = false; tick++ } }
                })
                Spacer(Modifier.width(6.dp))
                FlixChip("Reset", false, { SourceHealth.reset(); data.clearStreamCache(); tick++ })
            }
        }
        groups.forEach { (label, rows) ->
            item(key = "health:$label") {
                Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(
                        label, Modifier.padding(top = 10.dp, bottom = 2.dp), color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
                    )
                    rows.forEach { HealthLine(it) }
                }
            }
        }
        item { SourceHeader("Online subtitles", 0) }
        item { OnlineSubtitlesSettings() }
    }
}

/** Online subtitles: which languages to search and what to include. No account or key is needed. */
@Composable
private fun OnlineSubtitlesSettings() {
    Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Languages", fontWeight = FontWeight.Bold)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (OpenSubtitles.commonLanguages + OpenSubtitles.languages).distinct().forEach { c ->
                FlixChip(c.uppercase(), c in OpenSubtitles.languages, { OpenSubtitles.toggleLanguage(c) })
            }
        }
        SwitchRow("Include hearing-impaired subtitles", "Turn off to hide results with sound descriptions.", OpenSubtitles.includeHearingImpaired) {
            OpenSubtitles.updateIncludeHearingImpaired(it)
        }
        SwitchRow("Add subtitles to offline downloads", "Saves the best match in your first language with the video.", OpenSubtitles.offlineAuto) {
            OpenSubtitles.updateOfflineAuto(it)
        }
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = { onChange(it) })
    }
}

/** Auto-resolve, failover, quality target, stream cache and what the app has learned about each source. */
@Composable
private fun PlaybackSettings(data: AppData) {
    val cs = MaterialTheme.colorScheme
    var tick by remember { mutableIntStateOf(0) } // health / cache are not Compose state: bump to re-read
    val cacheMb = remember(tick) { PlayerEngine.cacheBytes() / (1024 * 1024) }
    Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
        SwitchRow(
            "Auto-resolve", "Press Play and KIRIN searches every source at once, checks the best links and starts one. No list to scroll.",
            data.autoResolve
        ) { data.updateAutoResolve(it) }
        SwitchRow(
            "Switch automatically if a stream fails", "A dead link, a torrent with no peers or 20 s of buffering moves on to the next-best stream at the same spot.",
            data.autoFailover
        ) { data.updateAutoFailover(it) }
        SwitchRow(
            "Allow torrents in Auto-resolve", "Torrents start slower and upload while they download. Direct links are always tried first.",
            data.autoTorrents
        ) { data.updateAutoTorrents(it) }
        Text("Preferred quality", Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
        Text(
            "The highest resolution Auto-resolve aims for. Lower is faster to start and kinder to mobile data.",
            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
        )
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Best available", 2160 to "4K", 1080 to "1080p", 720 to "720p", 480 to "480p").forEach { (q, label) ->
                FlixChip(label, data.preferredQuality == q, { data.updatePreferredQuality(q) })
            }
        }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Stream cache", fontWeight = FontWeight.Bold)
                Text("$cacheMb MB on disk · makes rewinding and recovering from a stall instant", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            FlixChip("Clear", false, { PlayerEngine.clearCache(); data.clearStreamCache(); tick++ })
        }
    }
}

/** Which push notifications to get. Mirrors Android's per-channel switches, plus a "Check now" for impatient people. */
@Composable
private fun NotificationsPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val n = NotifyPrefs
    LaunchedEffect(Unit) { n.init(ctx) }
    // Re-read when coming back from the system dialog / settings page.
    var permitted by remember { mutableStateOf(ReleaseNotifier.permitted(ctx)) }
    val owner = ctx as? androidx.lifecycle.LifecycleOwner
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) permitted = ReleaseNotifier.permitted(ctx)
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }
    PageScaffold("Notifications", "Know the moment something worth watching lands", onBack) {
        if (!permitted) item {
            Column(Modifier.fillMaxWidth().flixCard().padding(16.dp)) {
                Text("Notifications are blocked", fontWeight = FontWeight.Bold)
                Text(
                    "Android isn’t letting KIRIN post alerts yet. Allow them to get new releases, trending titles and new episodes.",
                    Modifier.padding(top = 2.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                )
                FlixChip("Allow notifications", true, {
                    (ctx as? android.app.Activity)?.let { ReleaseNotifier.requestPermission(it) }
                }, Modifier.padding(top = 12.dp))
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top = if (permitted) 0.dp else 16.dp).flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SwitchRow("Notifications", "Checked every few hours in the background. Each title is announced once.", n.enabled) {
                    n.updateEnabled(ctx, it)
                    if (it && !ReleaseNotifier.permitted(ctx)) (ctx as? android.app.Activity)?.let { a -> ReleaseNotifier.requestPermission(a) }
                }
                if (n.enabled) {
                    SwitchRow("New releases", "Movies the day they land on streaming, and new series premieres.", n.releases) { n.updateReleases(ctx, it) }
                    SwitchRow("Trending now", "When a title climbs into today’s top 3.", n.trending) { n.updateTrending(ctx, it) }
                    SwitchRow(
                        "New anime episodes", "Every new episode of anime on your list, plus premieres of popular new shows.",
                        n.anime
                    ) { n.updateAnime(ctx, it) }
                }
            }
        }
        if (n.enabled && permitted) item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp).flixCard().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Check now", fontWeight = FontWeight.Bold)
                    Text("Look for anything new right away.", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                FlixChip("Check", false, {
                    ReleaseNotifier.checkNow(ctx)
                    Toast.makeText(ctx, "Checking for new releases…", Toast.LENGTH_SHORT).show()
                })
            }
        }
    }
}

@Composable
internal fun SubtitleSettingsPage(onBack: () -> Unit) {
    PageScaffold("Subtitles", "How captions look on every video", onBack) { subtitleSettingsItems() }
}

@Composable
private fun PlayerSettingsPage(onBack: () -> Unit) {
    val p = PlayerPrefs
    val ctx = androidx.compose.ui.platform.LocalContext.current
    PageScaffold("Player", "How videos play and what you see", onBack) {
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SwitchRow("Autoplay next episode", "Start the next one when an episode ends.", p.autoNext) { p.updateAutoNext(it) }
                SwitchRow("Details while paused", "Show the You’re watching card after a few seconds.", p.pauseInfo) { p.updatePauseInfo(it) }
                SwitchRow("Picture in picture", "Shrink the video into a floating window when you leave the app.", p.autoPip) { p.updateAutoPip(it) }
                ChoiceRow("Hide controls after", listOf(2000 to "2s", 3500 to "3.5s", 5000 to "5s", 8000 to "8s"), p.hideAfterMs) { p.updateHideAfter(it) }
                ChoiceRow("Seek step", listOf(5, 10, 15, 30).map { it to "${it}s" }, p.seekSeconds) { p.updateSeekSeconds(it) }
                ChoiceRow("Intro skip button", listOf(0 to "Off", 60 to "60s", 85 to "85s", 90 to "90s"), p.skipSeconds) { p.updateSkipSeconds(it) }
                ChoiceRow("Default speed", listOf(0.75f, 1f, 1.25f, 1.5f, 2f).map { it to it.toString().removeSuffix(".0") + "×" }, p.speed) { p.updateSpeed(it) }
                ChoiceRow("Default aspect", listOf(0 to "Fit", 1 to "Zoom", 2 to "Stretch"), p.aspect) { p.updateAspect(it) }
                val apps = remember { ExternalPlayer.installed(ctx) }
                ChoiceRow("External player button", listOf("" to "Ask each time") + apps.map { it.packageName to it.label }, p.externalPlayer) { p.updateExternalPlayer(it) }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SwitchRow("Swipe for brightness and volume", "Left side brightness, right side volume.", p.swipeLevels) { p.updateSwipeLevels(it) }
                SwitchRow("Swipe to seek", "Drag sideways across the video.", p.swipeSeek) { p.updateSwipeSeek(it) }
                SwitchRow("Double-tap to seek", "Double-tap the left or right edge.", p.doubleTapSeek) { p.updateDoubleTapSeek(it) }
                SwitchRow("Hold for 2× speed", "Press and hold the video.", p.holdSpeed) { p.updateHoldSpeed(it) }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SwitchRow("Button labels", "Show text beside the player’s bottom icons.", p.buttonLabels) { p.updateButtonLabels(it) }
                PlayerButton.entries.forEach { b ->
                    SwitchRow(b.label, "Show this button in the player.", p.shows(b)) { p.setShown(b, it) }
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceRow(title: String, choices: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Text(title, Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
    FlowRow(Modifier.padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { (value, label) -> FlixChip(label, selected == value, { onPick(value) }) }
    }
}

@Composable
private fun SourceLabel(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 6.dp), color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
}

@Composable
private fun RepoPage(data: AppData, index: Int, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val repo = data.csRepos.getOrNull(index)
    var plugins by remember(index) { mutableStateOf<List<CsPlugin>?>(null) }
    var failed by remember(index) { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var busy by remember(index) { mutableStateOf(setOf<String>()) }
    var note by remember(index) { mutableStateOf<String?>(null) }
    fun key(p: CsPlugin) = p.internalName.ifBlank { p.name }
    fun install(p: CsPlugin) {
        val r = repo ?: return
        if (key(p) in busy) return
        busy = busy + key(p)
        scope.launch {
            runCatching { data.installCsPlugin(r, p) }
                .onSuccess { n -> note = "${p.name}: $n source${if (n == 1) "" else "s"} ready" }
                .onFailure { note = it.message ?: "Couldn’t install ${p.name}" }
            busy = busy - key(p)
        }
    }
    // Install all: one plugin at a time (parallel installs fight over the plugin loader), with live progress.
    var bulk by remember(index) { mutableStateOf<Pair<Int, Int>?>(null) } // done to total, null when idle
    fun installAll(list: List<CsPlugin>) {
        val r = repo ?: return
        if (bulk != null || list.isEmpty()) return
        bulk = 0 to list.size
        scope.launch {
            var ok = 0
            var sources = 0
            list.forEachIndexed { i, p ->
                busy = busy + key(p)
                try {
                    sources += data.installCsPlugin(r, p)
                    ok++
                } catch (e: kotlinx.coroutines.CancellationException) {
                    busy = busy - key(p); bulk = null; throw e
                } catch (_: Throwable) {
                }
                busy = busy - key(p)
                bulk = (i + 1) to list.size
            }
            val failedCount = list.size - ok
            note = "Installed $ok of ${list.size} plugin${if (list.size == 1) "" else "s"} · $sources source${if (sources == 1) "" else "s"} ready" +
                    if (failedCount > 0) " · $failedCount failed" else ""
            bulk = null
        }
    }
    LaunchedEffect(index, repo?.url) {
        if (repo != null) {
            val r = runCatching { Cloudstream.plugins(repo) }
            plugins = r.getOrNull(); failed = r.isFailure
        }
    }
    PageScaffold(repo?.name ?: "Repository", plugins?.let { "${it.size} plugins" } ?: "Loading…", onBack) {
        // Top of the page: everything in the repo that isn't installed yet (or has an update), in one tap.
        val all = plugins
        if (repo != null && all != null) {
            val missing = all.filter { it.working && data.csInstalledVersion(repo, it).let { v -> v == null || v < it.version } }
            val progress = bulk
            item {
                when {
                    progress != null -> Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.primaryContainer).padding(16.dp)
                    ) {
                        Text(
                            "Installing ${minOf(progress.first + 1, progress.second)} of ${progress.second}…",
                            color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold
                        )
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { if (progress.second == 0) 0f else progress.first / progress.second.toFloat() },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(50)),
                            color = cs.primary, trackColor = cs.onPrimaryContainer.copy(alpha = 0.15f)
                        )
                    }
                    missing.isNotEmpty() -> BouncyButton(
                        "Install all · ${missing.size} plugin${if (missing.size == 1) "" else "s"}", Ti.Download,
                        { installAll(missing) }, Modifier.fillMaxWidth(), vPad = 16.dp
                    )
                    all.isNotEmpty() -> Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Ti.Check, null, Modifier.size(20.dp), tint = cs.primary)
                        Text("All plugins installed", Modifier.padding(start = 10.dp), color = cs.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { InfoCard("Install a plugin to search its source whenever you press Play. Plugins are third-party code from this repository.") }
        item { ProfileField(filter, { filter = it }, "Search plugins") }
        note?.let { n -> item { Text(n, color = cs.tertiary, style = MaterialTheme.typography.bodySmall) } }
        val list = plugins
        when {
            failed -> item { Note("Couldn’t load this repository’s plugin list.") }
            list == null -> item { Loading() }
            else -> {
                val shown = list.filter { filter.isBlank() || it.name.contains(filter, true) || it.language.contains(filter, true) }
                val todo = repo?.let { r -> shown.filter { it.working && data.csInstalledVersion(r, it) == null } }.orEmpty()
                // While searching: install just the matches.
                if (filter.isNotBlank() && todo.isNotEmpty() && bulk == null) item {
                    BouncyButton(
                        "Install ${todo.size} shown plugin${if (todo.size == 1) "" else "s"}", Ti.Plus,
                        { installAll(todo) }, Modifier.fillMaxWidth(), filled = false, vPad = 14.dp
                    )
                }
                items(shown.size) { i ->
                    val pl = shown[i]
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(pl.name, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("v${pl.version}", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        if (pl.description.isNotBlank()) Text(
                            pl.description, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (pl.language.isNotBlank()) InfoPill(pl.language.uppercase(), cs.primaryContainer, cs.onPrimaryContainer)
                            pl.types.take(4).forEach { InfoPill(it, cs.surfaceContainerHighest, cs.onSurface) }
                            if (!pl.working) InfoPill("Down", cs.errorContainer, cs.onErrorContainer)
                        }
                        val have = repo?.let { data.csInstalledVersion(it, pl) }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            when {
                                key(pl) in busy -> Text("Installing…", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                                have == null -> FlixChip("Install", true, { install(pl) })
                                have < pl.version -> FlixChip("Update", true, { install(pl) })
                                else -> Text("Installed", color = cs.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                            if (have != null) FlixChip("Remove", false, { repo?.let { data.uninstallCsPlugin(it, pl) } })
                        }
                    }
                }
            }
        }
    }
}

/** A Nuvio repository: its scrapers, with install / update / remove. */
@Composable
private fun NuvioRepoPage(data: AppData, index: Int, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val repo = data.nuvioRepos.getOrNull(index)
    var loaded by remember(index) { mutableStateOf<List<com.raman.coverflix.nuvio.NuvioScraper>?>(null) }
    var failed by remember(index) { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var busy by remember(index) { mutableStateOf(setOf<String>()) }
    var note by remember(index) { mutableStateOf<String?>(null) }
    var bulk by remember(index) { mutableStateOf<Pair<Int, Int>?>(null) }
    fun install(s: com.raman.coverflix.nuvio.NuvioScraper) {
        val r = repo ?: return
        if (s.id in busy) return
        busy = busy + s.id
        scope.launch {
            runCatching { data.installNuvioScraper(r, s) }
                .onSuccess { note = "${s.name} is ready" }
                .onFailure { note = it.message ?: "Couldn’t install ${s.name}" }
            busy = busy - s.id
        }
    }
    fun installAll(list: List<com.raman.coverflix.nuvio.NuvioScraper>) {
        val r = repo ?: return
        if (bulk != null || list.isEmpty()) return
        bulk = 0 to list.size
        scope.launch {
            var ok = 0
            list.forEachIndexed { i, s ->
                busy = busy + s.id
                try { data.installNuvioScraper(r, s); ok++ } catch (e: kotlinx.coroutines.CancellationException) { bulk = null; throw e } catch (_: Throwable) { }
                busy = busy - s.id
                bulk = (i + 1) to list.size
            }
            note = "Installed $ok of ${list.size} scraper${if (list.size == 1) "" else "s"}" + if (ok < list.size) " · ${list.size - ok} failed" else ""
            bulk = null
        }
    }
    LaunchedEffect(index, repo?.url) {
        if (repo != null) {
            val r = runCatching { com.raman.coverflix.nuvio.NuvioRepos.scrapers(repo) }
            loaded = r.getOrNull(); failed = r.isFailure
        }
    }
    PageScaffold(repo?.name ?: "Repository", loaded?.let { "${it.size} scrapers" } ?: "Loading…", onBack) {
        val all = loaded
        if (repo != null && all != null) {
            val missing = all.filter { it.enabled && data.nuvioInstalledVersion(repo, it).let { v -> v == null || v != it.version } }
            val progress = bulk
            item {
                when {
                    progress != null -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.primaryContainer).padding(16.dp)) {
                        Text("Installing ${minOf(progress.first + 1, progress.second)} of ${progress.second}…", color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { if (progress.second == 0) 0f else progress.first / progress.second.toFloat() },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(50)),
                            color = cs.primary, trackColor = cs.onPrimaryContainer.copy(alpha = 0.15f)
                        )
                    }
                    missing.isNotEmpty() -> BouncyButton(
                        "Install all · ${missing.size} scraper${if (missing.size == 1) "" else "s"}", Ti.Download,
                        { installAll(missing) }, Modifier.fillMaxWidth(), vPad = 16.dp
                    )
                    all.isNotEmpty() -> Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Ti.Check, null, Modifier.size(20.dp), tint = cs.primary)
                        Text("All scrapers installed", Modifier.padding(start = 10.dp), color = cs.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { InfoCard("Install a scraper to search its source whenever you press Play. Scrapers are third-party code from this repository.") }
        item { ProfileField(filter, { filter = it }, "Search scrapers") }
        note?.let { n -> item { Text(n, color = cs.tertiary, style = MaterialTheme.typography.bodySmall) } }
        val list = loaded
        when {
            failed -> item { Note("Couldn’t load this repository’s scraper list.") }
            list == null -> item { Loading() }
            else -> {
                val shown = list.filter { filter.isBlank() || it.name.contains(filter, true) || it.languages.any { l -> l.contains(filter, true) } }
                items(shown.size) { i ->
                    val sc = shown[i]
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(sc.name, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("v${sc.version}", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        if (sc.description.isNotBlank()) Text(
                            sc.description, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            sc.languages.take(3).forEach { InfoPill(it.uppercase(), cs.primaryContainer, cs.onPrimaryContainer) }
                            sc.types.take(3).forEach { InfoPill(it, cs.surfaceContainerHighest, cs.onSurface) }
                            if (!sc.enabled) InfoPill("Down", cs.errorContainer, cs.onErrorContainer)
                        }
                        val have = repo?.let { data.nuvioInstalledVersion(it, sc) }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            when {
                                sc.id in busy -> Text("Installing…", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                                have == null -> FlixChip("Install", true, { install(sc) })
                                have != sc.version -> FlixChip("Update", true, { install(sc) })
                                else -> Text("Installed", color = cs.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                            if (have != null) FlixChip("Remove", false, { repo?.let { data.uninstallNuvioScraper(it, sc) } })
                        }
                    }
                }
            }
        }
    }
}

/** An Aniyomi extension repository: its extensions, with install / update / remove. */
@Composable
private fun AniRepoPage(data: AppData, index: Int, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val repo = data.aniRepos.getOrNull(index)
    var loaded by remember(index) { mutableStateOf<List<com.raman.coverflix.ani.AniExt>?>(null) }
    var failed by remember(index) { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var busy by remember(index) { mutableStateOf(setOf<String>()) }
    var note by remember(index) { mutableStateOf<String?>(null) }
    var bulk by remember(index) { mutableStateOf<Pair<Int, Int>?>(null) }
    fun install(e: com.raman.coverflix.ani.AniExt) {
        val r = repo ?: return
        if (e.pkg in busy) return
        busy = busy + e.pkg
        scope.launch {
            runCatching { data.installAniExt(r, e) }
                .onSuccess { n -> note = "${e.name}: $n source${if (n == 1) "" else "s"} ready" }
                .onFailure { note = it.message ?: "Couldn’t install ${e.name}" }
            busy = busy - e.pkg
        }
    }
    fun installAll(list: List<com.raman.coverflix.ani.AniExt>) {
        val r = repo ?: return
        if (bulk != null || list.isEmpty()) return
        bulk = 0 to list.size
        scope.launch {
            var ok = 0
            list.forEachIndexed { i, e ->
                busy = busy + e.pkg
                try { data.installAniExt(r, e); ok++ } catch (x: kotlinx.coroutines.CancellationException) { bulk = null; throw x } catch (_: Throwable) { }
                busy = busy - e.pkg
                bulk = (i + 1) to list.size
            }
            note = "Installed $ok of ${list.size} extension${if (list.size == 1) "" else "s"}" + if (ok < list.size) " · ${list.size - ok} failed" else ""
            bulk = null
        }
    }
    LaunchedEffect(index, repo?.url) {
        if (repo != null) {
            val r = runCatching { com.raman.coverflix.ani.AniRepos.extensions(repo) }
            loaded = r.getOrNull(); failed = r.isFailure
        }
    }
    PageScaffold(repo?.name ?: "Repository", loaded?.let { "${it.size} extensions" } ?: "Loading…", onBack) {
        val all = loaded?.filter { !it.nsfw || com.raman.coverflix.data.AdultGate.allowed }
        if (repo != null && all != null) {
            val missing = all.filter { data.aniInstalledCode(repo, it).let { v -> v == null || v < it.code } }
            val progress = bulk
            item {
                when {
                    progress != null -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.primaryContainer).padding(16.dp)) {
                        Text("Installing ${minOf(progress.first + 1, progress.second)} of ${progress.second}…", color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { if (progress.second == 0) 0f else progress.first / progress.second.toFloat() },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(50)),
                            color = cs.primary, trackColor = cs.onPrimaryContainer.copy(alpha = 0.15f)
                        )
                    }
                    missing.isNotEmpty() -> BouncyButton(
                        "Install all · ${missing.size} extension${if (missing.size == 1) "" else "s"}", Ti.Download,
                        { installAll(missing) }, Modifier.fillMaxWidth(), vPad = 16.dp
                    )
                    all.isNotEmpty() -> Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Ti.Check, null, Modifier.size(20.dp), tint = cs.primary)
                        Text("All extensions installed", Modifier.padding(start = 10.dp), color = cs.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { InfoCard("Install an extension to search its sources whenever you press Play. Extensions are third-party code from this repository.") }
        item { ProfileField(filter, { filter = it }, "Search extensions") }
        note?.let { n -> item { Text(n, color = cs.tertiary, style = MaterialTheme.typography.bodySmall) } }
        when {
            failed -> item { Note("Couldn’t load this repository’s extension list.") }
            all == null -> item { Loading() }
            else -> {
                val shown = all.filter { filter.isBlank() || it.name.contains(filter, true) || it.lang.contains(filter, true) }
                items(shown.size) { i ->
                    val ex = shown[i]
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(ex.name, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("v${ex.version}", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (ex.lang.isNotBlank()) InfoPill(ex.lang.uppercase(), cs.primaryContainer, cs.onPrimaryContainer)
                            if (ex.sources.size > 1) InfoPill("${ex.sources.size} sources", cs.surfaceContainerHighest, cs.onSurface)
                            if (ex.nsfw) InfoPill("18+", cs.errorContainer, cs.onErrorContainer)
                        }
                        val have = repo?.let { data.aniInstalledCode(it, ex) }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            when {
                                ex.pkg in busy -> Text("Installing…", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                                have == null -> FlixChip("Install", true, { install(ex) })
                                have < ex.code -> FlixChip("Update", true, { install(ex) })
                                else -> Text("Installed", color = cs.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                            if (have != null) FlixChip("Remove", false, { repo?.let { data.uninstallAniExt(it, ex) } })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountsPage(data: AppData, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var signingIn by remember { mutableStateOf<String?>(null) }
    signingIn?.let { svc ->
        val url = remember(svc) { data.signInUrl(svc) }
        if (url != null) TrackerSignInDialog(
            label = if (svc == "anilist") "AniList" else "MyAnimeList", url = url,
            onDismiss = { signingIn = null },
            onRedirect = { uri ->
                signingIn = null
                scope.launch {
                    val m = data.handleAuthRedirect(uri)
                    if (m.isNotBlank()) { msg = m; Toast.makeText(ctx, m, Toast.LENGTH_LONG).show() }
                }
            }
        )
    }
    PageScaffold("Anime accounts", "AniList & MyAnimeList sync", onBack) {
        item {
            InfoCard(
                "Connect an account to keep your anime list in sync. Your list is pulled when you connect and when you open the app; " +
                        "changes (status, episodes, score) and episodes you finish watching are written to every connected account, " +
                        "and queued if you’re offline."
            )
        }
        item {
            AccountCard("anilist", "AniList", "AL", Color(0xFF3DB4F2), data.aniAccount, data, { msg = it }) { signingIn = it }
        }
        item {
            AccountCard("mal", "MyAnimeList", "MAL", Color(0xFF2E51A2), data.malAccount, data, { msg = it }) { signingIn = it }
        }
        if (data.trackerConnected) item {
            val waiting = data.pending.size
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp)) {
                Text("Your list", fontWeight = FontWeight.Bold)
                Text(
                    "${data.library.size} anime" + if (waiting > 0) " · $waiting change${if (waiting == 1) "" else "s"} waiting to sync" else "",
                    color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                )
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ListStatus.entries.forEach { st ->
                        val n = data.library.count { it.status == st }
                        if (n > 0) InfoPill("${st.label} $n", cs.primaryContainer, cs.onPrimaryContainer)
                    }
                    val favs = data.library.count { it.favourite }
                    if (favs > 0) InfoPill("Favourites $favs", cs.primaryContainer, cs.onPrimaryContainer)
                }
                BouncyButton(if (data.syncing) "Syncing…" else "Sync now", Ti.Refresh, {
                    if (!data.syncing) scope.launch { msg = data.syncTrackers(manual = true).ifBlank { null } }
                }, Modifier.fillMaxWidth().padding(top = 14.dp), vPad = 16.dp)
                if (data.trackerConnected) BouncyButton("Export list to my accounts", null, {
                    if (!data.syncing) scope.launch { msg = data.syncTrackers(manual = true, exportMissing = true).ifBlank { null } }
                }, Modifier.fillMaxWidth().padding(top = 8.dp), filled = false, vPad = 14.dp)
                Text(
                    "Export also writes anime that are only on this device or on your other account to each connected account.",
                    Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall
                )
            }
        }
        msg?.let { m -> item { Text(m, color = cs.tertiary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 6.dp)) } }
    }
}

private fun syncedAgo(t: Long?): String =
    if (t == null || t <= 0L) "Not synced yet"
    else "Last synced " + android.text.format.DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS)

@Composable
private fun AccountCard(
    service: String, label: String, short: String, tint: Color, account: TrackerAccount?, data: AppData,
    onMsg: (String) -> Unit, onSignIn: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val configured = data.isConfigured(service)
    val error = data.syncErrors[service]
    val waiting = data.pending.count { it.service == service }
    val daysLeft = account?.takeIf { service == "anilist" && !it.expired && it.expires > 0 }
        ?.let { ((it.expires - System.currentTimeMillis()) / 86_400_000L).toInt() }
    Column(
        Modifier.fillMaxWidth().flixCard().padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(if (account?.avatar != null) 50 else 16))
                    .background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f)))),
                Alignment.Center
            ) {
                if (account?.avatar != null) coil.compose.AsyncImage(
                    account.avatar, "${account.name} profile picture", Modifier.size(48.dp),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                ) else Text(short, color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    if (account != null && account.name.isNotBlank()) account.name else label,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        account == null && !configured -> "$label · not available in this build"
                        account == null -> "$label · not connected"
                        account.expired -> "$label · session expired"
                        else -> "$label · connected"
                    },
                    color = when {
                        account == null -> cs.onSurfaceVariant
                        account.expired -> cs.error
                        else -> cs.primary
                    },
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        if (account != null) {
            Text(
                syncedAgo(data.lastSync[service]) + if (waiting > 0) " · $waiting change${if (waiting == 1) "" else "s"} waiting" else "",
                Modifier.padding(top = 12.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
            if (daysLeft != null && daysLeft in 0..14) Text(
                "This sign-in expires in ${if (daysLeft == 0) "less than a day" else "$daysLeft days"}. Reconnect to renew it.",
                Modifier.padding(top = 4.dp), color = cs.tertiary, style = MaterialTheme.typography.bodySmall
            )
            if (error != null) Text(error, Modifier.padding(top = 4.dp), color = cs.error, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (account.expired || (daysLeft != null && daysLeft in 0..14)) BouncyButton(
                    "Reconnect", Ti.User, { if (configured) onSignIn(service) else onMsg("$label sign-in isn’t available in this build") },
                    Modifier.weight(1f), vPad = 14.dp
                )
                BouncyButton("Disconnect", null, {
                    val dropped = data.disconnect(service)
                    onMsg("Disconnected from $label" + if (dropped > 0) ". $dropped unsynced change${if (dropped == 1) " was" else "s were"} discarded." else "")
                }, Modifier.weight(1f), filled = false, vPad = 14.dp)
            }
        } else {
            Text(
                if (configured) "Sign in on $label’s own page with your $label account. KIRIN never sees your password."
                else "Sign-in for $label isn’t set up in this build yet. The developer adds the app’s OAuth client ID when building (see the README).",
                Modifier.padding(top = 12.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
            BouncyButton("Connect $label", Ti.User, {
                if (configured) onSignIn(service) else Toast.makeText(ctx, "$label sign-in isn’t available in this build", Toast.LENGTH_LONG).show()
            }, Modifier.fillMaxWidth().padding(top = 12.dp), filled = configured, vPad = 16.dp)
        }
    }
}

@Composable
private fun DataPage(data: AppData, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val me = data.activeProfile
    fun done(text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
    PageScaffold("Data & storage", "For ${me.name}", onBack) {
        item {
            SettingsGroup(
                "Feed",
                listOf(SettingItem(Ti.Refresh, "Refresh feed", "Clear cached rows and reload", 0, chevron = false) {
                    data.clearCache(); done("Feed cache cleared")
                }),
                top = 0.dp, horizontal = 0.dp
            )
            SettingsGroup(
                "This profile",
                listOf(
                    SettingItem(Ti.History, "Clear search history", "${data.history.size} saved searches", 1, chevron = false) {
                        data.clearHistory(); done("Search history cleared")
                    },
                    SettingItem(Ti.Play, "Clear continue watching", "${data.progress.size} in progress", 2, chevron = false) {
                        data.progress.toList().forEach { data.removeProgress(it) }; done("Continue watching cleared")
                    }
                ),
                top = 18.dp, horizontal = 0.dp
            )
        }
    }
}

private const val DEVELOPER_NAME = "Raman Singh"
private const val DEVELOPER_UPI_ID = "raman6369@fam"
private const val DEVELOPER_GITHUB = "https://github.com/raman-codes-6368"
private const val DEVELOPER_IMAGE_URL = "https://github.com/raman-codes-6368.png"
private const val DEVELOPER_EMAIL = "880ramansingh@gmail.com"

private fun upiPayString(upiId: String, name: String): String =
    "upi://pay?pa=$upiId&pn=${java.net.URLEncoder.encode(name, "UTF-8")}&cu=INR"

private fun qrBitmap(content: String, sizePx: Int = 512): android.graphics.Bitmap {
    val hints = mapOf(
        com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.H,
        com.google.zxing.EncodeHintType.MARGIN to 0
    )
    val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(content, com.google.zxing.BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.RGB_565)
    for (x in 0 until sizePx) for (y in 0 until sizePx)
        bmp.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bmp
}

@Composable
private fun DeveloperPage(onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var qr by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(Unit) {
        qr = kotlinx.coroutines.withContext<androidx.compose.ui.graphics.ImageBitmap?>(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { qrBitmap(upiPayString(DEVELOPER_UPI_ID, DEVELOPER_NAME)).asImageBitmap() }.getOrNull()
        }
    }
    PageScaffold("About developer", "The person behind KIRIN", onBack) {
        item {
            Column(
                Modifier.fillMaxWidth().flixCard().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    coil.compose.AsyncImage(
                        model = coil.request.ImageRequest.Builder(ctx).data(DEVELOPER_IMAGE_URL).crossfade(true).build(),
                        contentDescription = "Developer profile",
                        modifier = Modifier.size(72.dp).clip(CircleShape).border(2.dp, cs.primary, CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(DEVELOPER_NAME, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Independent Developer", color = cs.mutedText, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Box(
                    Modifier.padding(top = 20.dp).size(200.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp),
                    Alignment.Center
                ) {
                    val bmp = qr
                    if (bmp != null) androidx.compose.foundation.Image(bmp, "UPI QR code", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Text(
                    "SUPPORT VIA UPI", Modifier.padding(top = 14.dp), color = cs.primary,
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp
                )
                Row(
                    Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).background(cs.surfaceContainerHigh)
                        .clickable {
                            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("UPI ID", DEVELOPER_UPI_ID))
                            Toast.makeText(ctx, "UPI ID copied: $DEVELOPER_UPI_ID", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(DEVELOPER_UPI_ID, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Icon(androidx.compose.ui.res.painterResource(com.raman.coverflix.R.drawable.ic_copy_custom), "Copy UPI ID", Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                }
            }
        }
        item {
            SettingsGroup(
                "Find me online",
                listOf(
                    SettingItem(
                        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(com.raman.coverflix.R.drawable.ic_github),
                        "GitHub profile", "raman-codes-6368"
                    ) { openUrl(ctx, DEVELOPER_GITHUB) }
                ),
                top = 12.dp, horizontal = 0.dp
            )
        }
    }
}

@Composable
private fun AboutPage(onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = remember { UpdateChecker.installedVersion(ctx) }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var updateToShow by remember { mutableStateOf<UpdateInfo?>(null) }
    PageScaffold("About", "KIRIN", onBack) {
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer)
                    .border(0.75.dp, CardBorderColor.copy(alpha = 0.7f), RoundedCornerShape(24.dp)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(com.raman.coverflix.R.drawable.reikai_logo), null,
                    colorFilter = KirinMode.artFilter, modifier = Modifier.size(88.dp)
                )
                Text("KIRIN", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Text("Version $version", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                Text(
                    "Movies, series, anime and manga in one Material 3 Expressive app.",
                    Modifier.padding(top = 12.dp), color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        item {
            SettingsGroup(
                "App information",
                listOf(
                    SettingItem(Ti.InfoCircle, "Version", "Installed build", value = "v$version", chevron = false) {},
                    SettingItem(
                        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(com.raman.coverflix.R.drawable.ic_feedback),
                        "For feedback", DEVELOPER_EMAIL, chevron = false
                    ) {
                        runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$DEVELOPER_EMAIL"))
                                    .putExtra(Intent.EXTRA_SUBJECT, "KIRIN app feedback")
                            )
                        }
                    },
                    SettingItem(
                        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(com.raman.coverflix.R.drawable.ic_updates),
                        "Check for updates",
                        when {
                            checking -> "Checking GitHub…"
                            status != null -> status!!
                            else -> "v$version · tap to check"
                        }
                    ) {
                        if (!checking) {
                            checking = true
                            scope.launch {
                                when (val r = UpdateChecker.check(ctx, ignoreSkipped = false)) {
                                    is UpdateResult.Available -> { status = "Version ${r.info.versionName} is available"; updateToShow = r.info }
                                    is UpdateResult.UpToDate -> status = "v${r.installed} · You're up to date"
                                    is UpdateResult.Failed -> status = r.reason
                                }
                                checking = false
                            }
                        }
                    }
                ),
                top = 12.dp, horizontal = 0.dp
            )
        }
        item {
            SettingsGroup(
                "Community",
                listOf(
                    SettingItem(
                        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(com.raman.coverflix.R.drawable.ic_reddit),
                        "Join our subreddit", "Official community on Reddit · r/ReikaiApp"
                    ) { openUrl(ctx, CommunityLinks.REDDIT) },
                    SettingItem(
                        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(com.raman.coverflix.R.drawable.ic_github),
                        "KIRIN on GitHub", "Source code, releases and issues"
                    ) { openUrl(ctx, CommunityLinks.GITHUB) }
                ),
                top = 12.dp, horizontal = 0.dp
            )
        }
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 8.dp)) {
                SwitchRow(
                    "Check automatically",
                    if (UpdatePrefs.autoCheck) "Looks for new GitHub releases when the app opens." else "Off",
                    UpdatePrefs.autoCheck
                ) { UpdatePrefs.setAutoCheck(ctx, it) }
            }
        }
        item {
            InfoCard(
                "This product uses the TMDB API but is not endorsed or certified by TMDB. KIRIN does not host any media; " +
                        "streams come from the addons you install."
            )
        }
    }
    updateToShow?.let { ReikaiUpdateDialog(it) { updateToShow = null } }
}

@Composable
private fun Stat(value: String, label: String, icon: ImageVector, tone: Int, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = tonePair(tone)
    Column(
        modifier.clip(RoundedCornerShape(26.dp)).background(cs.surfaceContainer.copy(alpha = 0.92f)).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(bg), Alignment.Center) {
            Icon(icon, null, Modifier.size(19.dp), tint = fg)
        }
        Text(value, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        Text(label, color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun tonePair(tone: Int): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (tone.mod(3)) {
        0 -> cs.primaryContainer to cs.onPrimaryContainer
        1 -> cs.secondaryContainer to cs.onSecondaryContainer
        else -> cs.tertiaryContainer to cs.onTertiaryContainer
    }
}

/** grouped list: one bordered card per category, hairline dividers between rows, accent-tinted icon chips. */
@Composable
internal fun SettingsGroup(
    label: String, items: List<SettingItem>,
    top: androidx.compose.ui.unit.Dp = 24.dp, horizontal: androidx.compose.ui.unit.Dp = 20.dp
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = horizontal).padding(top = top)) {
        Text(
            label.uppercase(), Modifier.padding(start = 8.dp, bottom = 10.dp), color = cs.mutedText,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp
        )
        Column(Modifier.fillMaxWidth().flixCard()) {
            items.forEachIndexed { i, it ->
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = it.onClick).padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(16.dp)).background(cs.primary.copy(alpha = 0.12f)),
                        Alignment.Center
                    ) { Icon(it.icon, null, Modifier.size(22.dp), tint = cs.primary) }
                    Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
                        Text(it.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            it.subtitle, Modifier.padding(top = 2.dp), color = cs.mutedText,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (it.value != null) Text(
                        it.value, Modifier.clip(RoundedCornerShape(50)).background(cs.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
                    )
                    if (it.chevron) Icon(Ti.ChevronRight, null, Modifier.padding(start = 6.dp).size(20.dp), tint = cs.mutedText)
                }
                if (i < items.lastIndex) Box(
                    Modifier.padding(start = 74.dp, end = 16.dp).fillMaxWidth().height(0.75.dp).background(Color.White.copy(alpha = 0.07f))
                )
            }
        }
    }
}

@Composable
internal fun ProfileField(value: String, onChange: (String) -> Unit, hint: String) {
    val cs = MaterialTheme.colorScheme
    TextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(hint) }, shape = RoundedCornerShape(24.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = cs.surfaceContainerHighest, unfocusedContainerColor = cs.surfaceContainerHighest,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
        )
    )
}

private enum class EditTab(val label: String) { AVATAR("Avatar"), BANNER("Banner"), COVERS("Covers") }

private const val MAX_COVERS = 6

/**
 * Create ([existing] = null) or edit a profile. Live preview on top, then name + bio and three tabs:
 * Avatar (emoji or anime character art), Banner (gradient or anime art) and Covers (pin up to six favourite anime).
 * Edit also offers Delete when more than one profile exists.
 */
@Composable
internal fun ProfileEditorDialog(
    data: AppData, existing: UserProfile?, onDismiss: () -> Unit, onSaved: (UserProfile) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    var draft by remember { mutableStateOf(existing ?: UserProfile(-1, "", data.profiles.size % AvatarStyles.size)) }
    var tab by remember { mutableStateOf(EditTab.AVATAR) }
    var characters by remember { mutableStateOf(draft.avatarUrl.isNotBlank()) }
    var artBanner by remember { mutableStateOf(draft.bannerUrl.isNotBlank()) }
    fun save() {
        val saved = if (existing == null) data.addProfile(draft) else draft.also { data.updateProfile(it) }
        onSaved(saved)
        onDismiss()
    }
    FlixDialog(
        onDismiss,
        actions = {
            if (existing != null && data.profiles.size > 1) {
                DialogButton("Delete", { data.deleteProfile(existing.id); onDismiss() }, danger = true)
                Spacer(Modifier.weight(1f))
            }
            DialogButton("Cancel", onDismiss)
            DialogButton("Save", ::save, primary = true, enabled = draft.name.isNotBlank())
        }
    ) {
        Column(Modifier.padding(bottom = 4.dp)) {
            Box(Modifier.fillMaxWidth().height(180.dp)) {
                ProfileBanner(draft, Modifier.fillMaxWidth().height(124.dp), fade = cs.surfaceContainerHigh, fadeStrength = 0.55f)
                ProfilePic(draft, 100.dp, Modifier.align(Alignment.BottomCenter), selected = true)
            }
            Column(Modifier.padding(horizontal = 24.dp)) {
                DialogTitle(
                    if (existing == null) "New profile" else "Edit profile",
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp, bottom = 14.dp)
                )
                ProfileField(draft.name, { draft = draft.copy(name = it.take(16)) }, "Name")
                Spacer(Modifier.height(8.dp))
                ProfileField(draft.bio, { draft = draft.copy(bio = it.take(80)) }, "Bio (optional)")
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditTab.entries.forEach { t -> FlixChip(t.label, tab == t, { tab = t }) }
                }
                Spacer(Modifier.height(14.dp))
                when (tab) {
                    EditTab.AVATAR -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlixChip("Emoji", !characters, { characters = false })
                            FlixChip("Anime characters", characters, { characters = true })
                        }
                        Spacer(Modifier.height(12.dp))
                        if (!characters) FlowRow(
                            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AvatarStyles.indices.forEach { i ->
                                ProfileAvatar(
                                    i, 52.dp, Modifier.bounceClick { draft = draft.copy(avatar = i, avatarUrl = "") },
                                    selected = draft.avatarUrl.isBlank() && i == draft.avatar
                                )
                            }
                        } else ImagePicker(
                            AniList.PickKind.CHARACTER, setOf(draft.avatarUrl), 68.dp, 68.dp, "Search characters"
                        ) { draft = draft.copy(avatarUrl = it) }
                    }
                    EditTab.BANNER -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlixChip("Gradient", !artBanner, { artBanner = false })
                            FlixChip("Anime art", artBanner, { artBanner = true })
                        }
                        Spacer(Modifier.height(12.dp))
                        if (!artBanner) FlowRow(
                            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val auto = draft.copy(bannerStyle = -1)
                            (listOf(-1) + BannerStyles.indices).forEach { i ->
                                val (f, t) = if (i < 0) bannerColors(auto) else BannerStyles[i].let { it.from to it.to }
                                val sel = draft.bannerUrl.isBlank() && draft.bannerStyle == i
                                Box(
                                    Modifier.width(82.dp).height(46.dp).clip(RoundedCornerShape(16.dp))
                                        .background(Brush.linearGradient(listOf(f, t)))
                                        .then(if (sel) Modifier.border(3.dp, cs.primary, RoundedCornerShape(16.dp)) else Modifier)
                                        .bounceClick { draft = draft.copy(bannerStyle = i, bannerUrl = "") },
                                    Alignment.Center
                                ) { if (i < 0) Text("Auto", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
                            }
                        } else {
                            if (draft.bannerUrl.isNotBlank()) FlixChip("Remove banner art", false, { draft = draft.copy(bannerUrl = "") })
                            ImagePicker(AniList.PickKind.BANNER, setOf(draft.bannerUrl), 150.dp, 62.dp, "Search anime") { draft = draft.copy(bannerUrl = it) }
                        }
                    }
                    EditTab.COVERS -> {
                        Text(
                            "Pin up to $MAX_COVERS anime covers to your profile · ${draft.covers.size}/$MAX_COVERS",
                            Modifier.fillMaxWidth().padding(bottom = 10.dp), color = cs.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge
                        )
                        ImagePicker(AniList.PickKind.COVER, draft.covers.toSet(), 78.dp, 117.dp, "Search anime") { url ->
                            draft = draft.copy(
                                covers = if (url in draft.covers) draft.covers - url
                                else if (draft.covers.size < MAX_COVERS) draft.covers + url else draft.covers
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                var pinDlg by remember { mutableStateOf<String?>(null) } // "set" | "remove"
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHighest)
                        .clickable { pinDlg = if (draft.locked) "remove" else "set" }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (draft.locked) Ti.Lock else Ti.LockOpen, null, Modifier.size(22.dp), tint = cs.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Profile lock", fontWeight = FontWeight.Bold)
                        Text(
                            if (draft.locked) "A PIN is needed to open this profile" else "Ask for a PIN to open this profile",
                            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(if (draft.locked) "On" else "Off", color = cs.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                }
                if (draft.locked) Text(
                    "Change PIN", Modifier.padding(top = 8.dp, start = 6.dp).clickable { pinDlg = "set" },
                    color = cs.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge
                )
                when (pinDlg) {
                    "set" -> PinSetDialog(onDismiss = { pinDlg = null }, onSet = { pin ->
                        val (h, sl) = com.raman.coverflix.data.ProfileLock.hash(pin)
                        draft = draft.copy(pinHash = h, pinSalt = sl); pinDlg = null
                    })
                    "remove" -> PinEntryDialog(
                        "Turn off lock", "Enter the current PIN",
                        { com.raman.coverflix.data.ProfileLock.verify(it, draft.pinHash, draft.pinSalt) },
                        { pinDlg = null },
                        { draft = draft.copy(pinHash = "", pinSalt = ""); pinDlg = null }
                    )
                }
            }
        }
    }
}

/**
 * Searchable grid of AniList art (character portraits, anime banners or covers). Empty search lists the most popular.
 * [selected] urls get a ring; tapping a tile calls [onPick].
 */
@Composable
internal fun ImagePicker(
    kind: AniList.PickKind, selected: Set<String>, tileW: Dp, tileH: Dp, hint: String, onPick: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var q by remember(kind) { mutableStateOf("") }
    var items by remember(kind) { mutableStateOf<List<AniList.ImagePick>>(emptyList()) }
    var page by remember(kind) { mutableIntStateOf(1) }
    var loading by remember(kind) { mutableStateOf(true) }
    var loadingMore by remember(kind) { mutableStateOf(false) }
    var failed by remember(kind) { mutableStateOf(false) }
    var more by remember(kind) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(kind, q) {
        loading = true; failed = false
        if (q.isNotBlank()) delay(450) // debounce typing
        val r = runCatching { AniList.pickImages(kind, q, 1) }
        items = r.getOrDefault(emptyList()); failed = r.isFailure
        page = 1; more = items.isNotEmpty(); loading = false
    }
    Column(Modifier.fillMaxWidth()) {
        ProfileField(q, { q = it }, hint)
        Spacer(Modifier.height(12.dp))
        when {
            loading -> Loading(Modifier.fillMaxWidth().padding(24.dp))
            failed -> Text("Couldn’t reach AniList. Check your connection and try again.", color = cs.error, style = MaterialTheme.typography.bodySmall)
            items.isEmpty() -> Text("Nothing found.", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            else -> {
                FlowRow(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items.forEach { pick ->
                        val sel = pick.url in selected
                        val shape = RoundedCornerShape(16.dp)
                        Box(
                            Modifier.size(tileW, tileH).clip(shape).background(cs.surfaceContainerHighest)
                                .then(if (sel) Modifier.border(3.dp, cs.primary, shape) else Modifier)
                                .bounceClick { onPick(pick.url) }
                        ) {
                            coil.compose.AsyncImage(
                                pick.url, pick.label, Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop, alignment = Alignment.TopCenter
                            )
                        }
                    }
                }
                if (more) Box(Modifier.fillMaxWidth().padding(top = 12.dp), Alignment.Center) {
                    FlixChip(if (loadingMore) "Loading…" else "Load more", false, {
                        if (!loadingMore) scope.launch {
                            loadingMore = true
                            runCatching { AniList.pickImages(kind, q, page + 1) }.onSuccess { n ->
                                items = (items + n).distinctBy { it.url }; page += 1; more = n.isNotEmpty()
                            }
                            loadingMore = false
                        }
                    })
                }
            }
        }
    }
}

/** Full-screen "Who's watching?" picker shown on launch when there is more than one profile. */
@Composable
fun WhoIsWatching(data: AppData, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var shown by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var unlocking by remember { mutableStateOf<UserProfile?>(null) }
    // Back must not slip past the picker (and a locked profile behind it).
    BackHandler(enabled = true) { }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    val p by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, flixSpring(0.6f, 420f), label = "pickerPop")
    Box(
        // TV: the picker takes the remote straight away (the tabs underneath refuse focus while it is up).
        Modifier.fillMaxSize().tvOverlay().background(cs.background)
            .scrimClickable { },
        Alignment.Center
    ) {
        Column(
            Modifier.statusBarsPadding().padding(24.dp)
                .graphicsLayer { val s = 0.92f + 0.08f * p; scaleX = s; scaleY = s },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Who’s watching?", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(32.dp))
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(24.dp), maxItemsInEachRow = if (FlixLayout.isTv) 6 else 3
            ) {
                data.profiles.toList().forEach { pr ->
                    Column(
                        Modifier.width(96.dp).bounceClick { if (pr.locked) unlocking = pr else { data.switchProfile(pr.id); onDone() } },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ProfilePic(pr, 96.dp, selected = pr.id == data.activeProfileId)
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (pr.locked) Icon(Ti.Lock, "Locked", Modifier.padding(end = 4.dp).size(14.dp), tint = cs.onSurfaceVariant)
                            Text(
                                pr.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                if (data.profiles.size < MAX_PROFILES) Column(
                    Modifier.width(96.dp).bounceClick { creating = true }, horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(96.dp).clip(RoundedCornerShape(34)).background(cs.surfaceContainerHighest), Alignment.Center) {
                        Icon(Ti.Plus, "Add profile", Modifier.size(36.dp), tint = cs.onSurfaceVariant)
                    }
                    Text(
                        "Add profile", Modifier.padding(top = 10.dp), color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
    unlocking?.let { pr ->
        PinEntryDialog(
            "Enter PIN", "${pr.name} is locked", { data.checkPin(pr.id, it) }, { unlocking = null },
            { unlocking = null; data.switchProfile(pr.id); onDone() }
        )
    }
    if (creating) ProfileEditorDialog(data, null, onDismiss = { creating = false }, onSaved = { data.switchProfile(it.id); onDone() })
}

/** Emails/shares a bug report prefilled with app and device details (no account or server involved). */
private fun sendBugReport(ctx: android.content.Context) {
    val v = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    val body = "What happened:\n\n\nWhat I expected:\n\n\n---\nCoverFlix $v\n" +
            "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n" +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "KIRIN bug report ($v)")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching { ctx.startActivity(Intent.createChooser(i, "Send bug report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, "No app available to send the report", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun SecurityPage(data: AppData, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val me = data.activeProfile
    var dlg by remember { mutableStateOf<String?>(null) } // set | remove | adult-on | adult-pin | adult-age
    val relockOptions = listOf(0 to "Only on launch", 60 to "After 1 min away", 300 to "After 5 min away")
    PageScaffold("Security", "For ${me.name}", onBack) {
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SwitchRow(
                    "Profile lock", "Ask for a $PIN_DIGITS-digit PIN to open ${me.name}. Other profiles can't be opened without it.",
                    me.locked
                ) { dlg = if (me.locked) "remove" else "set" }
                if (me.locked) {
                    Text(
                        "Change PIN", Modifier.padding(bottom = 10.dp).clickable { dlg = "set" },
                        color = cs.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            if (me.locked) {
                SectionHeader("Lock again", Modifier.padding(start = 8.dp, end = 20.dp, top = 24.dp, bottom = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    relockOptions.forEach { (sec, label) ->
                        FlixChip(label, data.relockSeconds == sec, { data.updateRelockSeconds(sec) })
                    }
                }
            }
            Column(Modifier.padding(top = 24.dp).fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
                SwitchRow(
                    "18+ content", "Include adult titles in search and browse. Off by default, and set separately for each profile.",
                    data.adultUnlocked
                ) { on -> if (!on) data.updateAdultUnlocked(false) else dlg = "adult-age" }
            }
            InfoCard("Your PIN is never stored, only a salted hash of it, and only on this device. If you forget it, the only reset is clearing KIRIN's storage in Android Settings, which also removes all profiles.")
        }
    }
    when (dlg) {
        "set" -> PinSetDialog(onDismiss = { dlg = null }, onSet = { data.setProfilePin(me.id, it); dlg = null })
        "remove" -> PinEntryDialog(
            "Turn off lock", "Enter the current PIN", { data.checkPin(me.id, it) }, { dlg = null },
            { data.setProfilePin(me.id, null); dlg = null }
        )
        "adult-age" -> FlixDialog(
            { dlg = null }, title = "Are you 18 or older?",
            subtitle = "18+ titles can include nudity and mature themes. This only changes ${me.name}'s profile.",
            actions = {
                DialogButton("Not now", { dlg = null })
                DialogButton("I'm 18 or older", {
                    if (me.locked) dlg = "adult-pin" else { data.updateAdultUnlocked(true); dlg = null }
                }, primary = true)
            }
        )
        "adult-pin" -> PinEntryDialog(
            "Enter PIN", "Confirm it's you to unlock 18+", { data.checkPin(me.id, it) }, { dlg = null },
            { data.updateAdultUnlocked(true); dlg = null }
        )
    }
}

private const val PIN_DIGITS = com.raman.coverflix.data.ProfileLock.PIN_LENGTH

@Composable
private fun PrivacyPage(onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    PageScaffold("Privacy policy", "What stays on your device", onBack) {
        item {
            val sections = listOf(
                "On your device" to "Your watchlist, watch history, continue watching, settings and profiles are stored on your device. KIRIN needs no account of its own, and has no ads. It does not sell, rent or share your data.",
                "Profile lock" to "A profile PIN is stored only as a salted hash on your device. It is never sent anywhere.",
                "AniList & MyAnimeList (optional)" to "If you connect them, sign-in tokens are stored encrypted on your device and used only to sync your anime list with those services. Disconnect any time in Settings › Anime accounts.",
                "Third-party services" to "KIRIN reads public movie and anime information from TMDB and AniList. Streams come from addons and sources you install yourself, and they connect to their own websites; their privacy policies apply to them.",
                "Bug reports" to "A report contains what you write plus the app version and device model. You choose which app sends it.",
                "Deleting your data" to "Clear storage for KIRIN in Android Settings, or use Settings › Data & storage to clear history and continue watching."
            )
            sections.forEach { (h, t) ->
                Column(Modifier.padding(bottom = 18.dp)) {
                    Text(h, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Text(t, Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}