package com.raman.coverflix

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.content.Intent
import com.raman.coverflix.ui.AuthRedirect
import com.raman.coverflix.ui.CoverFlixApp
import com.raman.coverflix.ui.CoverFlixTheme
import com.raman.coverflix.ui.FlixUiPrefs
import com.raman.coverflix.ui.TrackerSignals

class MainActivity : ComponentActivity() {
    private var readerKey = 0

    companion object {
        /** Foreground activity; CloudStream plugins' Cloudflare solver needs a real window to run its WebView in. */
        @Volatile
        var current: java.lang.ref.WeakReference<android.app.Activity>? = null
    }

    // The chosen app language is applied to the activity's resources before the first frame.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.raman.coverflix.ui.Lang.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        current = java.lang.ref.WeakReference(this)
        com.raman.coverflix.data.CrashGuard.activity = java.lang.ref.WeakReference(this)
    }

    override fun onPause() {
        if (current?.get() === this) current = null
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before anything else: one failed request / plugin / frame must never close the app.
        com.raman.coverflix.data.CrashGuard.install(applicationContext)
        com.raman.coverflix.data.CrashGuard.activity = java.lang.ref.WeakReference(this)
        // Load the user's appearance settings before the first frame. Bar icon colours follow the theme (see CoverFlixTheme).
        FlixUiPrefs.init(applicationContext)
        // Mobile / TV layout: the saved choice + device detection (also notes a launch from the TV home screen).
        com.raman.coverflix.ui.FlixLayout.init(this, intent)
        com.raman.coverflix.ui.PlayerPrefs.init(applicationContext)
        com.raman.coverflix.data.Imdb.init(applicationContext)
        // Release / trending / new-episode alerts: a periodic background check (no-op if already scheduled or turned off).
        com.raman.coverflix.ui.ReleaseNotifier.schedule(applicationContext)
        com.raman.coverflix.manga.MangaUpdateWorker.schedule(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleAuth(intent)
        handleOpen(intent)
        setContent {
            CoverFlixTheme {
                CoverFlixApp()
                com.raman.coverflix.ui.KirinStrikeOverlay()
            }
        }
    }

    // The app is dark only: bar icons stay white after rotation, full screen, picture-in-picture or a dialog.
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.raman.coverflix.ui.keepBarIconsLight(window)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) com.raman.coverflix.ui.keepBarIconsLight(window)
    }

    // Every return to the app lets the anime lists catch up (throttled in AppData.autoSync).
    override fun onStart() {
        super.onStart()
        TrackerSignals.started++
        com.raman.coverflix.ui.DownloadStore.resumePending(this)
    }

    override fun onStop() {
        TrackerSignals.stoppedAt = System.currentTimeMillis()
        super.onStop()
    }

    // TV: a remote press while nothing holds focus (the focused item just went away) is handed to the top screen
    // instead of being lost, so the app never looks frozen to the remote.
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        // The manga reader takes volume keys / remote arrows while it is open.
        com.raman.coverflix.ui.ReaderKeys.handler?.let { handler ->
            val code = event.keyCode
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                if (handler(code)) { readerKey = code; return true }
            } else if (readerKey == code && event.action == android.view.KeyEvent.ACTION_UP) {
                readerKey = 0 // swallow the matching release too, so the volume panel never pops up
                return true
            }
        }
        if (event.action == android.view.KeyEvent.ACTION_DOWN && com.raman.coverflix.ui.FlixLayout.isTv &&
            com.raman.coverflix.ui.isRemoteNavKey(event.keyCode) && !com.raman.coverflix.ui.TvFocus.hasFocus
        ) {
            if (com.raman.coverflix.ui.TvFocus.rescue()) return true
        }
        return super.dispatchKeyEvent(event)
    }

    // Pressing Home / switching apps while a video plays shrinks it into a floating window (if enabled in Settings → Player).
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Many TV boxes have no picture-in-picture; Home there should just leave the app.
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        com.raman.coverflix.ui.PipHost.enter?.invoke()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.raman.coverflix.ui.PipHost.inPip = isInPictureInPictureMode
    }

    // singleTask: the browser hands the coverflix:// sign-in redirect to the running instance.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        com.raman.coverflix.ui.FlixLayout.init(this, intent)
        handleAuth(intent)
        handleOpen(intent)
    }

    /** A tapped release / trending / anime notification carries the title to open. */
    private fun handleOpen(intent: Intent?) {
        if (intent == null) return
        val raw = intent.getStringExtra(com.raman.coverflix.ui.ReleaseNotifier.EXTRA_OPEN) ?: return
        intent.removeExtra(com.raman.coverflix.ui.ReleaseNotifier.EXTRA_OPEN)   // not again on recreation
        runCatching { com.raman.coverflix.data.Title.fromJson(org.json.JSONObject(raw)) }.getOrNull()
            ?.let { com.raman.coverflix.ui.OpenRequest.pending = it }
    }

    private fun handleAuth(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "coverflix") AuthRedirect.pending = uri
    }
}
