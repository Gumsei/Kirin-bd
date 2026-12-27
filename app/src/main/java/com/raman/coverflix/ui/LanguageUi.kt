package com.raman.coverflix.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.raman.coverflix.R

/** Where the Settings footer sends people. */
object CommunityLinks {
    const val GITHUB = "https://github.com/${UpdateConfig.OWNER}/${UpdateConfig.REPO}"
    const val TELEGRAM = "https://t.me/kirin_chat_T"
}

/** What the Language row in Settings shows on its right. */
@Composable
fun languageSummary(): String {
    val tag = LangPrefs.tag
    return if (tag.isBlank()) "System default" else AppLanguages.find(tag)?.native ?: tag
}

/** Settings → Language. Picking one restarts the screen so every string reloads. */
@Composable
fun LanguageDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val tag = LangPrefs.tag
    FlixDialog(onDismiss = onDismiss, title = "App language", subtitle = "KIRIN will be shown in the language you pick.") {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            DialogOption(
                "System default", tag.isBlank(), { onDismiss(); applyLanguage(ctx, "") },
                subtitle = Lang.current(ctx).native, icon = Ti.Language
            )
            AppLanguages.all.forEach { l ->
                DialogOption(
                    l.native, tag.equals(l.tag, ignoreCase = true), { onDismiss(); applyLanguage(ctx, l.tag) },
                    subtitle = l.english.takeIf { it != l.native }
                )
            }
        }
    }
}

/** Bottom of Settings: the mascot, a line about the app, and round links to the GitHub repo and the Telegram channel. */
@Composable
fun SettingsFooter(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().alpha(0.55f).padding(top = 28.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painterResource(R.drawable.ic_mascot), null, Modifier.size(88.dp).kirinHold(),
            contentScale = ContentScale.Fit, colorFilter = KirinMode.artFilter
        )
        Text(
            "KIRIN · made for late-night watching", Modifier.padding(top = 10.dp, start = 24.dp, end = 24.dp),
            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
        )
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FooterLink(R.drawable.ic_brand_github, "GitHub", CommunityLinks.GITHUB)
            FooterLink(R.drawable.ic_brand_telegram, "Telegram", CommunityLinks.TELEGRAM)
        }
    }
}

/** Round, solid-glyph link button (same look as the Otavue footer). */
@Composable
private fun FooterLink(icon: Int, label: String, url: String) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(cs.surfaceContainerHigh)
            .bounceClick { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
        Alignment.Center
    ) {
        Icon(painterResource(icon), tr(label), Modifier.size(20.dp), tint = cs.onSurface)
    }
}
