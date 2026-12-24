package com.raman.coverflix.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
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
import kotlin.math.roundToInt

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

/** Brightness (left) and volume (right) swipes, called by the page script. Full screen only. */
private class SwipeGesture(private val context: Context, private val web: WebView, private val session: WatchSession) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var left = false
    private var base = 0f

    @JavascriptInterface
    fun start(leftSide: Boolean): Boolean {
        if (session.mode != WatchMode.FULL) return false
        left = leftSide
        base = if (leftSide) brightness() else
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
        return true
    }

    /** [change] is the swipe distance as a share of the screen. Returns the new level in percent. */
    @JavascriptInterface
    fun drag(change: Float): Int {
        if (session.mode != WatchMode.FULL) return -1
        val level = (base + change).coerceIn(0f, 1f)
        if (left) web.post {
            val window = (context as? Activity)?.window ?: return@post
            if (session.mode == WatchMode.FULL) window.attributes = window.attributes.apply { screenBrightness = level.coerceAtLeast(0.01f) }
        } else {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).roundToInt(), 0) }
        }
        return (level * 100).roundToInt()
    }

    private fun brightness(): Float {
        val own = (context as? Activity)?.window?.attributes?.screenBrightness ?: -1f
        if (own >= 0f) return own
        return runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }
            .getOrDefault(0.5f).coerceIn(0f, 1f)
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
            addJavascriptInterface(SwipeGesture(context, this, session), "ReikaiGesture")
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

/** Touch handling on the website player: hold for 2x, double tap to seek, full-screen swipes, 1.5 s controls. */
private val TOUCH_SCRIPT = """
(function () {
  if (window.__reikaiTouch) return;
  window.__reikaiTouch = true;
  var lockUntil = 0, lastTouch = 0, g = null, lastTap = null, tapTimer = null, holdTimer = null, held = null, oldRate = 1;
  var badge = null, badgeTimer = null, swallowClickUntil = 0;
  var proto = HTMLMediaElement.prototype, play = proto.play, pause = proto.pause;
  proto.play = function () { return Date.now() < lockUntil ? Promise.resolve() : play.call(this); };
  proto.pause = function () { if (Date.now() >= lockUntil) pause.call(this); };

  // The site hides its controls with a timer started by a touch: cap that one at 1.5 s. Other timers are untouched.
  var later = window.setTimeout;
  window.setTimeout = function (fn, ms) {
    var args = Array.prototype.slice.call(arguments);
    if (Date.now() - lastTouch < 250 && ms > 1500 && ms <= 5000) args[1] = 1500;
    return later.apply(window, args);
  };

  function surface(el) {
    if (!el || !el.getBoundingClientRect) return false;
    var r = el.getBoundingClientRect();
    return r.width * r.height > innerWidth * innerHeight * 0.5;
  }
  function middle(x, y) {
    return x > innerWidth * 0.35 && x < innerWidth * 0.65 && y > innerHeight * 0.3 && y < innerHeight * 0.7;
  }
  function show(text, ms) {
    clearTimeout(badgeTimer);
    if (!badge) {
      badge = document.createElement('div');
      badge.style.cssText = 'position:fixed;top:8px;left:50%;transform:translateX(-50%);z-index:2147483647;' +
        'background:rgba(0,0,0,.7);color:#fff;font:bold 13px sans-serif;padding:6px 12px;border-radius:20px;pointer-events:none';
    }
    badge.textContent = text;
    (document.fullscreenElement || document.documentElement).appendChild(badge);
    if (ms) badgeTimer = later(hideBadge, ms);
  }
  function hideBadge() { if (badge) badge.remove(); }

  // Hands a finished single tap to the site, in the order a real tap arrives.
  function replay(tap) {
    var el = tap.target, x = tap.x, y = tap.y;
    lastTouch = Date.now();
    if (!middle(x, y)) lockUntil = Date.now() + 450;
    var base = { bubbles: true, cancelable: true, composed: true, view: window, clientX: x, clientY: y, button: 0 };
    function pointer(type) {
      el.dispatchEvent(new PointerEvent(type, Object.assign({ pointerId: 1, pointerType: 'touch', isPrimary: true }, base)));
    }
    function touch(type, down) {
      if (!window.Touch) return;
      var t = new Touch({ identifier: 1, target: el, clientX: x, clientY: y });
      el.dispatchEvent(new TouchEvent(type, { bubbles: true, cancelable: true, composed: true,
        touches: down ? [t] : [], targetTouches: down ? [t] : [], changedTouches: [t] }));
    }
    pointer('pointerdown'); touch('touchstart', true); pointer('pointerup'); touch('touchend', false);
    ['mousemove', 'mousedown', 'mouseup', 'click'].forEach(function (type) { el.dispatchEvent(new MouseEvent(type, base)); });
  }

  function release() {
    clearTimeout(holdTimer);
    if (!held) return;
    held.playbackRate = oldRate;
    held = null;
    hideBadge();
  }
  function down(e) {
    lastTouch = Date.now();
    release();
    g = null;
    swallowClickUntil = 0;
    if (e.touches.length !== 1 || !surface(e.target)) return;
    var t = e.touches[0];
    g = { x: t.clientX, y: t.clientY, target: e.target, moved: false, swipe: false, held: false };
    holdTimer = later(function () {
      var v = document.querySelector('video');
      if (!g || g.moved || !v || v.paused) return;
      g.held = true;
      held = v;
      oldRate = v.playbackRate;
      v.playbackRate = 2;
      show('2\u00d7 speed');
    }, 350);
  }
  function move(e) {
    if (!g || g.held) return;
    var t = e.touches[0], dx = t.clientX - g.x, dy = t.clientY - g.y;
    if (!g.moved && (Math.abs(dx) > 12 || Math.abs(dy) > 12)) {
      g.moved = true;
      clearTimeout(holdTimer);
      // Vertical swipe: left half is brightness, right half is volume. The app only accepts it in full screen.
      if (Math.abs(dy) > Math.abs(dx) && window.ReikaiGesture) {
        g.left = g.x < innerWidth / 2;
        g.swipe = window.ReikaiGesture.start(g.left);
      }
    }
    if (g.swipe) {
      var level = window.ReikaiGesture.drag((g.y - t.clientY) / (innerHeight * 0.8));
      if (level >= 0) show((g.left ? 'Brightness ' : 'Volume ') + level + '%', 800);
    }
  }
  function up(e) {
    lastTouch = Date.now();
    if (!g) return;
    var tap = g, now = Date.now();
    g = null;
    release();
    swallowClickUntil = now + 500;
    if (e.cancelable) e.preventDefault();
    if (tap.held || tap.moved) return;
    var side = tap.x < innerWidth * 0.4 ? -1 : tap.x > innerWidth * 0.6 ? 1 : 0;
    var v = document.querySelector('video');
    if (middle(tap.x, tap.y) || !side || !v) { replay(tap); return; }
    if (lastTap && lastTap.side === side && now - lastTap.at < 300) {
      // Double tap: seek here, so the site never hears about it and its controls stay hidden.
      clearTimeout(tapTimer);
      lastTap = { side: side, at: now };
      v.currentTime = Math.max(0, v.currentTime + side * 10);
      show(side > 0 ? '+10 s' : '\u221210 s', 700);
      return;
    }
    lastTap = { side: side, at: now };
    tapTimer = later(function () { replay(tap); }, 300);
  }
  function cancel() { release(); g = null; }

  // The site gets none of the real touches on the video surface, only the replayed single taps.
  var handlers = { touchstart: down, touchmove: move, touchend: up, touchcancel: cancel };
  ['pointerover', 'pointerenter', 'pointerdown', 'pointermove', 'pointerup', 'pointercancel', 'touchstart', 'touchmove',
    'touchend', 'touchcancel', 'mouseover', 'mouseenter', 'mousemove', 'mousedown', 'mouseup', 'click', 'dblclick'
  ].forEach(function (type) {
    window.addEventListener(type, function (e) {
      if (!e.isTrusted) return;
      var ours = g !== null;
      if (handlers[type]) handlers[type](e);
      var mine = ours || g !== null || (Date.now() < swallowClickUntil && surface(e.target)) ||
        ((type === 'pointerover' || type === 'pointerenter' || type === 'pointerdown') && e.pointerType === 'touch' && surface(e.target));
      if (mine) e.stopImmediatePropagation();
    }, { capture: true, passive: false });
  });
  window.addEventListener('contextmenu', function (e) { e.preventDefault(); e.stopImmediatePropagation(); }, true);
})();
""".trimIndent()
