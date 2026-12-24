package com.raman.coverflix.ui

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.raman.coverflix.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.log10
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The GitHub repository releases are published to. Change these if the repo moves. */
object UpdateConfig {
    const val OWNER = "raman-codes-6368"
    const val REPO = "Reikai"
    const val RELEASES_PAGE = "https://github.com/$OWNER/$REPO/releases/latest"
    const val LATEST_API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
}

data class UpdateInfo(
    val versionName: String,
    val tag: String,
    val title: String,
    val notes: String,
    val apkUrl: String?,
    val apkSize: Long,
    val pageUrl: String
)

sealed interface UpdateResult {
    data class Available(val info: UpdateInfo) : UpdateResult
    data class UpToDate(val installed: String) : UpdateResult
    data class Failed(val reason: String) : UpdateResult
}

/** Update preferences: automatic check switch, last check time and the version the user chose to skip. */
object UpdatePrefs {
    private const val PREFS = "reikai_update_prefs"
    private var sp: android.content.SharedPreferences? = null

    var autoCheck by mutableStateOf(true)
        private set

    private fun prefs(context: Context): android.content.SharedPreferences =
        sp ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also {
            sp = it
            autoCheck = it.getBoolean("auto_check", true)
        }

    fun init(context: Context) { prefs(context) }

    fun setAutoCheck(context: Context, on: Boolean) {
        autoCheck = on
        prefs(context).edit().putBoolean("auto_check", on).apply()
    }

    fun lastCheck(context: Context): Long = prefs(context).getLong("last_check", 0L)
    fun setLastCheck(context: Context, t: Long) { prefs(context).edit().putLong("last_check", t).apply() }
    fun skipped(context: Context): String? = prefs(context).getString("skipped_version", null)
    fun setSkipped(context: Context, v: String?) { prefs(context).edit().putString("skipped_version", v).apply() }
}

object UpdateChecker {

    fun installedVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty().ifBlank { "0" }

    private fun parts(v: String): List<Int> =
        v.trim().trimStart('v', 'V').substringBefore('-').substringBefore('+')
            .split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    fun isNewer(remote: String, local: String): Boolean {
        val r = parts(remote)
        val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Asks GitHub for the latest published release. Never throws. */
    suspend fun check(context: Context, ignoreSkipped: Boolean = true): UpdateResult = withContext(Dispatchers.IO) {
        val installed = installedVersion(context)
        try {
            val conn = (URL(UpdateConfig.LATEST_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "Reikai-Updater/$installed")
            }
            try {
                when (val code = conn.responseCode) {
                    200 -> Unit
                    404 -> return@withContext UpdateResult.Failed("No release has been published yet")
                    403, 429 -> return@withContext UpdateResult.Failed("GitHub is rate-limiting requests. Try again in a few minutes")
                    else -> return@withContext UpdateResult.Failed("GitHub replied with HTTP $code")
                }
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                if (json.optBoolean("draft") || json.optBoolean("prerelease")) return@withContext UpdateResult.UpToDate(installed)
                val tag = json.optString("tag_name")
                if (tag.isBlank()) return@withContext UpdateResult.Failed("The latest release has no version tag")
                val remote = tag.trimStart('v', 'V')
                if (!isNewer(remote, installed)) return@withContext UpdateResult.UpToDate(installed)
                if (ignoreSkipped && UpdatePrefs.skipped(context) == remote) return@withContext UpdateResult.UpToDate(installed)

                var apkUrl: String? = null
                var apkSize = 0L
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    val apks = (0 until assets.length()).map { assets.getJSONObject(it) }
                        .filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
                    val pick = apks.firstOrNull { it.optString("name").contains(abi, ignoreCase = true) }
                        ?: apks.firstOrNull { it.optString("name").contains("universal", ignoreCase = true) }
                        ?: apks.firstOrNull { !it.optString("name").contains("debug", ignoreCase = true) }
                        ?: apks.firstOrNull()
                    if (pick != null) {
                        apkUrl = pick.optString("browser_download_url").ifBlank { null }
                        apkSize = pick.optLong("size", 0L)
                    }
                }
                UpdateResult.Available(
                    UpdateInfo(
                        versionName = remote,
                        tag = tag,
                        title = json.optString("name").ifBlank { "KIRIN $remote" },
                        notes = json.optString("body").trim(),
                        apkUrl = apkUrl,
                        apkSize = apkSize,
                        pageUrl = json.optString("html_url").ifBlank { UpdateConfig.RELEASES_PAGE }
                    )
                )
            } finally {
                conn.disconnect()
            }
        } catch (_: java.net.UnknownHostException) {
            UpdateResult.Failed("No internet connection")
        } catch (_: java.net.SocketTimeoutException) {
            UpdateResult.Failed("The connection timed out")
        } catch (e: Exception) {
            UpdateResult.Failed(e.message ?: "Couldn't check for updates")
        }
    }

    /** Throttled launch-time check: null when it isn't time yet, the user opted out, or nothing new was released. */
    suspend fun autoCheck(context: Context): UpdateInfo? {
        if (!UpdatePrefs.autoCheck) return null
        val now = System.currentTimeMillis()
        if (now - UpdatePrefs.lastCheck(context) < UpdateConfig.AUTO_CHECK_INTERVAL_MS) return null
        val result = check(context, ignoreSkipped = true)
        if (result !is UpdateResult.Failed) UpdatePrefs.setLastCheck(context, now)
        return (result as? UpdateResult.Available)?.info
    }
}

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Running(val fraction: Float, val downloaded: Long, val total: Long) : DownloadState
    data class Done(val file: File) : DownloadState
    data class Error(val reason: String) : DownloadState
}

object UpdateInstaller {
    private fun targetFile(context: Context, version: String): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        return File(dir, "Reikai-$version.apk")
    }

    fun start(context: Context, info: UpdateInfo): Long {
        val url = info.apkUrl ?: throw IllegalStateException("This release has no APK attached")
        val target = targetFile(context, info.versionName)
        if (target.exists()) target.delete()
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle("KIRIN ${info.versionName}")
            .setDescription("Downloading update")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(target))
            .addRequestHeader("User-Agent", "Reikai-Updater")
        return dm.enqueue(req)
    }

    fun cancel(context: Context, id: Long) {
        runCatching { (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(id) }
    }

    fun progress(context: Context, id: Long, info: UpdateInfo): DownloadState {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return DownloadState.Error("The download was cancelled")
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 } ?: info.apkSize
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> DownloadState.Done(targetFile(context, info.versionName))
                DownloadManager.STATUS_FAILED -> DownloadState.Error("The download failed (code ${c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))})")
                else -> DownloadState.Running(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f, done, total)
            }
        }
        return DownloadState.Error("The download disappeared")
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun install(context: Context, file: File): Boolean {
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openReleasePage(context: Context, url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

fun formatSize(size: Long): String {
    if (size <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val group = (log10(size.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
    return String.format("%.1f %s", size / 1024.0.pow(group.toDouble()), units[group])
}

private fun plainNotes(md: String): String =
    md.lines().joinToString("\n") { line ->
        line.trim()
            .replace(Regex("^#{1,6}\\s*"), "")
            .replace(Regex("^[-*]\\s+"), "• ")
            .replace("**", "").replace("__", "").replace("`", "")
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
    }.replace(Regex("\\n{3,}"), "\n\n").trim()

/** Popup shown when a newer GitHub release exists: release notes, one-tap download and install, Later / Skip version. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReikaiUpdateDialog(info: UpdateInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var downloadId by remember { mutableStateOf<Long?>(null) }
    var state by remember { mutableStateOf<DownloadState>(DownloadState.Idle) }
    var waitingForPermission by remember { mutableStateOf(false) }
    var autoInstallStarted by remember { mutableStateOf(false) }

    fun startInstall(file: File) {
        if (!UpdateInstaller.canInstall(context)) {
            waitingForPermission = true
            Toast.makeText(context, "Allow KIRIN to install apps, then tap Install again", Toast.LENGTH_LONG).show()
            UpdateInstaller.openInstallPermissionSettings(context)
        } else if (!UpdateInstaller.install(context, file)) {
            state = DownloadState.Error("Couldn't open the installer")
        }
    }

    fun close() {
        if (state is DownloadState.Running) downloadId?.let { UpdateInstaller.cancel(context, it) }
        onDismiss()
    }

    LaunchedEffect(downloadId) {
        val id = downloadId ?: return@LaunchedEffect
        while (true) {
            val s = UpdateInstaller.progress(context, id, info)
            state = s
            if (s is DownloadState.Done) {
                if (!autoInstallStarted) { autoInstallStarted = true; startInstall(s.file) }
                break
            }
            if (s is DownloadState.Error) break
            delay(250)
        }
    }

    val s = state
    val hasApk = info.apkUrl != null
    val primaryText = when {
        !hasApk -> "View release"
        s is DownloadState.Running -> "Downloading…"
        s is DownloadState.Done || waitingForPermission -> "Install"
        s is DownloadState.Error -> "Try again"
        else -> "Update"
    }
    val size = if (info.apkSize > 0) " (${formatSize(info.apkSize)})" else ""
    FlixDialog(
        ::close,
        title = "KIRIN ${info.versionName} is out",
        subtitle = "You have ${UpdateChecker.installedVersion(context)}. The update downloads$size and installs over this version, keeping your library.",
        actions = {
            DialogButton("Later", ::close)
            DialogButton(
                primaryText,
                onClick = {
                    when {
                        s is DownloadState.Running -> Unit
                        !hasApk -> { UpdateInstaller.openReleasePage(context, info.pageUrl); onDismiss() }
                        s is DownloadState.Done -> startInstall(s.file)
                        else -> {
                            autoInstallStarted = false
                            state = DownloadState.Running(0f, 0L, info.apkSize)
                            runCatching { UpdateInstaller.start(context, info) }
                                .onSuccess { downloadId = it }
                                .onFailure { state = DownloadState.Error(it.message ?: "Couldn't start the download") }
                        }
                    }
                },
                primary = true, enabled = s !is DownloadState.Running
            )
        }
    ) {
        val notes = remember(info.notes) { plainNotes(info.notes) }
        if (notes.isNotBlank()) {
            DialogSection("What's new", first = true)
            Box(
                Modifier.fillMaxWidth().heightIn(max = 200.dp).clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceContainerHighest)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp)
            ) { Text(notes, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        }

        if (s is DownloadState.Running) {
            Spacer(Modifier.height(DialogGap))
            LinearWavyProgressIndicator(
                progress = { s.fraction }, modifier = Modifier.fillMaxWidth(),
                color = cs.primary, trackColor = cs.primary.copy(alpha = 0.18f)
            )
            Text(
                if (s.total > 0) "${formatSize(s.downloaded)} of ${formatSize(s.total)}" else "Starting download…",
                Modifier.padding(top = 8.dp), color = cs.mutedText, style = MaterialTheme.typography.labelMedium
            )
        } else if (s is DownloadState.Error) {
            Text(s.reason, Modifier.padding(top = 12.dp), color = cs.error, style = MaterialTheme.typography.bodySmall)
        }

        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DialogLink("Skip this version", {
                if (s !is DownloadState.Running) { UpdatePrefs.setSkipped(context, info.versionName); onDismiss() }
            })
            if (hasApk) DialogLink("Open release page", { UpdateInstaller.openReleasePage(context, info.pageUrl) })
        }
    }
}
