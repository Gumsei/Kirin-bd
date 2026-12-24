package com.raman.coverflix.ui

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.ExternalApiPrefs
import com.raman.coverflix.data.PlaybackSession

/** Holds the page and, while the site's own fullscreen button is in use, the video view it hands us. */
private class EmbedHolder {
    var view: View? = null
    var callback: WebChromeClient.CustomViewCallback? = null

    fun exit(box: FrameLayout) {
        val v = view ?: return
        view = null
        box.removeView(v)
        callback?.onCustomViewHidden()
        callback = null
    }
}

/** The website (External API) player, living in the same rectangle as the normal player on the watch page. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbedPlayer(session: WatchSession, data: AppData) {
    val context = LocalContext.current
    val url = session.nowUrl
    val episodes = rememberPlayerEpisodes(session.now, data)
    val about = rememberPlayerAbout(session.now, data)
    val holder = remember { EmbedHolder() }
    val box = remember { FrameLayout(context) }
    val web = remember {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    request.url.scheme != "https"
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    if (holder.view != null) { callback.onCustomViewHidden(); return }
                    holder.view = view
                    holder.callback = callback
                    box.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    session.mode = WatchMode.FULL
                }

                override fun onHideCustomView() {
                    holder.exit(box)
                    if (session.mode == WatchMode.FULL) session.mode = WatchMode.INLINE
                }
            }
            box.addView(this, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    // There is no ExoPlayer here: tell the watch page the video is up.
    SideEffect {
        session.ready = true
        session.buffering = false
        session.playing = true
        session.failed = false
        session.episodes = episodes
        session.about = about
    }
    LaunchedEffect(Unit) { PlaybackSession.clear(context.applicationContext) }
    LaunchedEffect(url) { web.loadUrl(url) }
    // Back or swipe out of full screen also ends the site's own fullscreen.
    LaunchedEffect(session.mode) { if (session.mode != WatchMode.FULL) holder.exit(box) }
    // Another episode picked on the watch page.
    LaunchedEffect(session.episodeRequest) {
        val req = session.episodeRequest?.request ?: return@LaunchedEffect
        session.episodeRequest = null
        val c = session.now ?: return@LaunchedEffect
        val code = Regex("S(\\d+)E(\\d+)").find(req.label) ?: return@LaunchedEffect
        val (season, episode) = code.destructured
        val id = c.title.id.takeIf { !c.title.src.startsWith("http") && it.matches(Regex("[0-9]{1,12}|tt[0-9]{5,12}")) }
            ?: req.id.substringBefore(':')
        val next = ExternalApiPrefs.tvUrl(context, id, season.toInt(), episode.toInt())
        if (next == null) {
            Toast.makeText(context, "The website player can't open this episode", Toast.LENGTH_SHORT).show()
        } else {
            holder.exit(box)
            session.now = c.copy(videoId = req.id, label = req.label)
            session.nowUrl = next
        }
    }
    DisposableEffect(Unit) {
        val lifecycle = (context as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) web.onPause()
            else if (e == Lifecycle.Event.ON_START) web.onResume()
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            holder.exit(box)
            CookieManager.getInstance().flush()
            box.removeAllViews()
            web.stopLoading()
            web.destroy()
        }
    }
    AndroidView({ box }, Modifier.fillMaxSize())
}
