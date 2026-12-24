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
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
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
            // No Android long-press menu: holding means 2x speed.
            setOnLongClickListener { true }
            isHapticFeedbackEnabled = false
            // Runs inside every frame of the page, before the site's own scripts.
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(this, TOUCH_SCRIPT, setOf("*"))
            }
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

/** Hold for 2x, tap the middle to pause, and no long-press popup on the website player. */
private val TOUCH_SCRIPT = """
(function () {
  if (window.__reikaiTouch) return;
  window.__reikaiTouch = true;
  var lockUntil = 0, timer = null, start = null, held = null, oldRate = 1, badge = null;
  var proto = HTMLMediaElement.prototype, play = proto.play, pause = proto.pause;
  // While locked, the site can't toggle playback (it can still show or hide its controls).
  proto.play = function () { return Date.now() < lockUntil ? Promise.resolve() : play.call(this); };
  proto.pause = function () { if (Date.now() >= lockUntil) pause.call(this); };
  function lock() { lockUntil = Date.now() + 450; }
  // Big layers are the video surface; buttons, sliders and menu rows are small and left alone.
  function surface(el) {
    if (!el || !el.getBoundingClientRect) return false;
    var r = el.getBoundingClientRect();
    return r.width * r.height > innerWidth * innerHeight * 0.5;
  }
  function middle(x, y) {
    return x > innerWidth * 0.35 && x < innerWidth * 0.65 && y > innerHeight * 0.3 && y < innerHeight * 0.7;
  }
  function boost(target) {
    var v = document.querySelector('video');
    if (!v || v.paused) return;
    held = v;
    oldRate = v.playbackRate;
    v.playbackRate = 2;
    badge = document.createElement('div');
    badge.textContent = '2\u00d7 speed';
    badge.style.cssText = 'position:fixed;top:8px;left:50%;transform:translateX(-50%);z-index:2147483647;' +
      'background:rgba(0,0,0,.7);color:#fff;font:bold 13px sans-serif;padding:6px 12px;border-radius:20px;pointer-events:none';
    (document.fullscreenElement || document.documentElement).appendChild(badge);
    // Stops the site's own long-press timer.
    if (window.PointerEvent) target.dispatchEvent(new PointerEvent('pointercancel', { bubbles: true }));
    target.dispatchEvent(new Event('touchcancel', { bubbles: true }));
  }
  function release() {
    clearTimeout(timer);
    if (!held) return false;
    held.playbackRate = oldRate;
    held = null;
    if (badge) badge.remove();
    lock();
    return true;
  }
  function down(e) {
    if (!e.isTrusted) return;
    release();
    start = null;
    if (e.touches.length !== 1 || !surface(e.target)) return;
    var t = e.touches[0], target = e.target;
    start = { x: t.clientX, y: t.clientY, at: Date.now() };
    timer = setTimeout(function () { boost(target); }, 350);
  }
  function move(e) {
    if (!start || held) return;
    var t = e.touches[0];
    if (Math.abs(t.clientX - start.x) > 12 || Math.abs(t.clientY - start.y) > 12) {
      clearTimeout(timer);
      start = null;
    }
  }
  function up(e) {
    if (!e.isTrusted) return;
    if (release()) { e.stopImmediatePropagation(); if (e.cancelable) e.preventDefault(); }
    else if (start && !middle(start.x, start.y)) lock();
    start = null;
  }
  // pointerup fires before touchend, so the lock has to be in place by then.
  function pointerUp(e) {
    if (!e.isTrusted || !start) return;
    if (held || !middle(start.x, start.y)) lock();
  }
  var opts = { capture: true, passive: false };
  window.addEventListener('touchstart', down, opts);
  window.addEventListener('touchmove', move, opts);
  window.addEventListener('touchend', up, opts);
  window.addEventListener('touchcancel', function (e) { if (e.isTrusted) { release(); start = null; } }, opts);
  window.addEventListener('pointerup', pointerUp, opts);
  window.addEventListener('contextmenu', function (e) { e.preventDefault(); e.stopImmediatePropagation(); }, opts);
})();
""".trimIndent()
