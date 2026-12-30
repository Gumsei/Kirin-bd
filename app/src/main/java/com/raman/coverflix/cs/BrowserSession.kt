package com.raman.coverflix.cs

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.raman.coverflix.MainActivity
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Cloudflare for plugins. The person passes the check once in a visible box; that browser is then kept,
 * blank and idle, until the app closes, and blocked requests are made from inside it.
 */
object BrowserSession {
    private class Reply(val status: Int, val type: String, val body: String)

    /** Above zero while the source page is loading something. Only then may the verification box appear. */
    val sourcePage = java.util.concurrent.atomic.AtomicInteger(0)

    private val sessions = ConcurrentHashMap<String, WebView>()
    private val waiting = ConcurrentHashMap<String, Pair<CountDownLatch, Array<Reply?>>>()
    private val cancelledUntil = ConcurrentHashMap<String, Long>()
    private val main = Handler(Looper.getMainLooper())

    /** True once the real page is showing: not blank, not still loading, not a challenge. */
    private const val PASSED_JS =
        "(function(){return location.protocol==='https:'&&document.readyState==='complete'" +
            "&&!window._cf_chl_opt&&!/just a moment/i.test(document.title)})()"

    internal class Bridge {
        @JavascriptInterface
        fun done(id: String, status: Int, type: String, body: String) {
            val slot = waiting[id] ?: return
            slot.second[0] = Reply(status, type, body)
            slot.first.countDown()
        }
    }

    private fun blocked(code: Int, body: String) =
        (code == 403 || code == 503) && (body.contains("Just a moment") || body.contains("_cf_chl_opt"))

    val interceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != 403 && response.code != 503) return@Interceptor response
        val peek = runCatching { response.peekBody(100_000L).string() }.getOrDefault("")
        val challenge = response.header("cf-mitigated") == "challenge" || blocked(response.code, peek)
        // Never during a search across all sources, and never on the main thread (it would deadlock).
        if (!challenge || CfClearance.searchDepth.get() > 0 || Looper.myLooper() == Looper.getMainLooper()) {
            return@Interceptor response
        }
        // Background link searches never prompt and never queue: a site not verified yet is simply skipped.
        val reply = runCatching {
            if (sourcePage.get() > 0) through(request)
            else sessions[request.url.host]?.let { fetch(it, request) }?.takeIf { !blocked(it.status, it.body) }
        }.getOrNull() ?: return@Interceptor response
        response.close()
        RequestTrail.add("${reply.status} ${request.url.host} in the verified browser, ${reply.body.length} chars")
        val type = reply.type.ifBlank { "text/html; charset=utf-8" }
        response.newBuilder().code(reply.status).message("From browser")
            .removeHeader("Content-Encoding").removeHeader("Content-Length").header("Content-Type", type)
            .body(reply.body.toResponseBody(type.toMediaType())).build()
    }

    /** One at a time, so several blocked requests share a single verification box. */
    @Synchronized
    private fun through(request: Request): Reply? {
        val host = request.url.host
        sessions[host]?.let { web ->
            val reply = fetch(web, request)
            if (reply != null && !blocked(reply.status, reply.body)) return reply
            // The site wants a new check.
            sessions.remove(host)
            main.post { web.destroy() }
        }
        if ((cancelledUntil[host] ?: 0L) > System.currentTimeMillis()) return null
        val web = verify(request.url.toString(), host)
        if (web == null) {
            RequestTrail.add("Verification not completed for $host")
            cancelledUntil[host] = System.currentTimeMillis() + 30_000L
            return null
        }
        sessions[host] = web
        return fetch(web, request)
    }

    /** The request, made by the verified page itself, so it carries the same browser and cookies. */
    private fun fetch(web: WebView, request: Request): Reply? {
        val id = java.util.UUID.randomUUID().toString()
        val slot = CountDownLatch(1) to arrayOfNulls<Reply>(1)
        waiting[id] = slot
        val headers = JSONObject()
        listOf("Accept", "Content-Type", "X-Requested-With", "Authorization").forEach { name ->
            request.header(name)?.let { headers.put(name, it) }
        }
        request.body?.contentType()?.let { headers.put("Content-Type", it.toString()) }
        val options = JSONObject().put("method", request.method).put("headers", headers).put("credentials", "include")
        request.body?.let { body -> options.put("body", Buffer().also { body.writeTo(it) }.readUtf8()) }
        val js = "fetch(${JSONObject.quote(request.url.toString())},$options)" +
            ".then(function(r){return r.text().then(function(t){" +
            "KirinSession.done('$id',r.status,r.headers.get('content-type')||'',t)})})" +
            ".catch(function(){KirinSession.done('$id',0,'','')})"
        main.post { web.evaluateJavascript(js, null) }
        slot.first.await(30, TimeUnit.SECONDS)
        waiting.remove(id)
        return slot.second[0]?.takeIf { it.status in 100..599 }
    }

    /** Shows the site in a box until its check passes. Returns the browser to keep, or null if given up. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun verify(url: String, host: String): WebView? {
        val latch = CountDownLatch(1)
        var result: WebView? = null
        var close: (() -> Unit)? = null
        main.post {
            val activity: Activity? = MainActivity.current?.get()
            if (activity == null || activity.isFinishing) {
                latch.countDown()
                return@post
            }
            val web = WebView(activity)
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
            // The browser's own identity, unchanged: an edited one can leave the check spinning forever.
            val agent = web.settings.userAgentString
            web.addJavascriptInterface(Bridge(), "KirinSession")
            web.webViewClient = WebViewClient()

            val dp = activity.resources.displayMetrics.density
            val dialog = Dialog(activity)
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#17171A"))
                val pad = (16 * dp).toInt()
                setPadding(pad, pad, pad, pad)
            }
            box.addView(TextView(activity).apply {
                text = "Site verification\n$host is checking your browser. Tap the box if one appears."
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(0, 0, 0, (12 * dp).toInt())
            })
            box.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (420 * dp).toInt()))
            box.addView(Button(activity).apply {
                text = "Cancel"
                setOnClickListener { dialog.dismiss() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER
            })
            dialog.setContentView(box)
            dialog.setCanceledOnTouchOutside(false)

            var passed = false
            var closed = false
            val poll = object : Runnable {
                override fun run() {
                    if (closed) return
                    web.evaluateJavascript(PASSED_JS) { value ->
                        if (value == "true" && !closed) {
                            passed = true
                            dialog.dismiss()
                        }
                    }
                    main.postDelayed(this, 700)
                }
            }
            dialog.setOnDismissListener {
                closed = true
                box.removeView(web)
                if (passed) {
                    CfClearance.userAgent = agent
                    CookieManager.getInstance().flush()
                    // A blank page on the same address: fetches still work, and the site's scripts stop running.
                    web.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, finished: String) {
                            if (result == null) {
                                result = view
                                latch.countDown()
                            }
                        }
                    }
                    web.loadDataWithBaseURL("https://$host/", "<html></html>", "text/html", "utf-8", null)
                } else {
                    web.destroy()
                    latch.countDown()
                }
            }
            close = { if (dialog.isShowing) dialog.dismiss() }
            dialog.show()
            dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            web.loadUrl(url)
            main.postDelayed(poll, 1_000)
        }
        if (!latch.await(100, TimeUnit.SECONDS)) main.post { close?.invoke() }
        return result
    }
}
