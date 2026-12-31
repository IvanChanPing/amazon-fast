package com.amazonfast.app

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * One of Amazon's real pages in Android's own web engine, the way Amazon's app shows it too. Usually it lies unseen under our screens and
 * only tells us what the page says (assets/engine.js). For sign-in and checkout it is shown to the person as it is.
 * The engine keeps its own browser name and runs the page's scripts untouched, Amazon's robot check included.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
class Engine(
    ctx: Context,
    val name: String,
    private val onState: (Engine, JSONObject) -> Unit,
    private val onProblem: (Engine, String) -> Unit,
) : FrameLayout(ctx) {
    companion object {
        private val awake = HashSet<Engine>() // pages that still have something to do; when there is none, the timers of all pages stand still

        var tester = "" // set only when a program and not a person uses the app (am start --es agent NAME); Amazon wants such a visitor to say its name
    }

    private var web: WebView? = null
    private val script = ctx.assets.open("engine.js").bufferedReader().use { it.readText() }
    /** What this page belongs to is on the screen, so its buttons may be pressed any moment: it does not rest. Waking it first made "Add to Cart" up to 4 s slower. */
    var needed = false
        set(yes) {
            if (field == yes) return
            field = yes
            if (yes) {
                if (this in awake) return // at work already, perhaps still loading
                wake()
            }
            settle(if (yes || last?.has("ms") == true) 1500 else 120_000)
        }
    private val rest = Runnable { stand() }
    private var restBy = 0L // while it is about to rest: the latest moment for it
    private val sleep = Runnable {
        if (!shown) {
            web?.visibility = View.INVISIBLE
            restBy = SystemClock.uptimeMillis() + 20_000
            postDelayed(rest, 6000)
        }
    }
    private val reader = java.util.concurrent.Executors.newSingleThreadExecutor() // one thread, so messages keep their order
    var shown = false
        private set
    var last: JSONObject? = null
        private set
    var startedAt = 0L
        private set

    init {
        gate()
        make()
    }

    private fun make() {
        val w = WebView(context)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            blockNetworkImage = !shown // unseen pages need no pictures, our screens load their own
            if (tester.isNotEmpty()) userAgentString += " Agent/$tester"
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true) // bank checks inside checkout are frames of another site
        val amazon = setOf("https://www.amazon.com")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addWebMessageListener(w, "fastOut", amazon) { _, message, _, mainFrame, _ ->
                if (mainFrame) message.data?.let { reader.execute { val o = JSONObject(it); post { got(o) } } } // a product is up to 100 KB: not on the drawing thread
            }
            WebViewCompat.addDocumentStartJavaScript(w, script, amazon)
        } else {
            Diag.note("$name: this web engine is too old")
            post { onProblem(this, "Android System WebView on this phone is too old. Update it in the Play Store.") }
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val stay = request.url.scheme == "https" || request.url.scheme == "http"
                if (!stay) Diag.note("$name: did not open a ${request.url.scheme} link")
                return !stay
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!request.isForMainFrame) return
                Diag.note("$name: error ${error.errorCode} ${error.description}")
                onProblem(this@Engine, "No connection to Amazon (${error.description}).")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (!request.isForMainFrame) return
                Diag.note("$name: http ${response.statusCode}") // the page itself tells us too (status in engine.js), once it is there
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Diag.note("$name: page process gone, crash=${detail.didCrash()}")
                removeAllViews()
                view.destroy()
                removeCallbacks(rest)
                restBy = 0
                awake -= this@Engine
                last = null
                make()
                onProblem(this@Engine, "The page was closed by Android. Please try again.")
                return true
            }
        }
        addView(w, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        web = w
    }

    private fun got(o: JSONObject) {
        val t = o.optString("t")
        if (t == "start") {
            fresh = true
            Diag.note("$name: arriving ${o.optString("path")} after ${SystemClock.uptimeMillis() - startedAt} ms")
            last = null
            return
        }
        if (!fresh) return // the page before, still talking
        if (t == "menu" || t == "photo" || t == "place") { // an answer to run(), not the state of the page
            onState(this, o)
            return
        }
        val first = last?.optJSONArray("ms") == null
        last = o
        val left = if (needed) 0L else restBy - SystemClock.uptimeMillis()
        if (left > 0) { // something new still came: a little more time
            removeCallbacks(rest)
            postDelayed(rest, minOf(left, 6000L))
        }
        if (first && o.optJSONArray("ms") != null) {
            Diag.note("$name: $t ${o.optString("path")} page times first byte, text, scripts, all = ${o.optJSONArray("ms")}${if (o.has("helper")) ", assistant " + o.optJSONArray("helper") else ""}")
            settle(1500)
        }
        onState(this, o)
    }

    private var asked = ""
    private var fresh = false
    private var repeated = false

    /** Amazon put another page in between, such as its browser check. Asks once more for what we wanted. False = that was done already. */
    fun repeat(): Boolean {
        if (repeated || asked.isEmpty()) return false
        load(asked)
        repeated = true
        return true
    }

    /** The person has gone down this far in our screen (0..1), so let the unseen page load what stands there. */
    fun reveal(part: Float) {
        wake()
        web?.evaluateJavascript("window.fastReveal&&fastReveal($part)", null)
        settle(10_000)
    }

    /** The person has come to big picture `n` of the home page. */
    fun swipe(n: Int) {
        wake()
        web?.evaluateJavascript("window.fastSwipe&&fastSwipe($n)", null)
        settle(10_000)
    }

    fun load(url: String) {
        asked = url
        fresh = false
        repeated = false
        last = null
        startedAt = SystemClock.uptimeMillis()
        wake()
        web?.loadUrl(url)
        settle(120_000) // a page that never gets complete must rest some time too
    }

    /** Presses the page's own button. `then` gets false if the page has no such button. */
    fun press(what: String, id: String? = null, then: (Boolean) -> Unit) {
        wake()
        val quoted = id?.let { JSONObject.quote(it) } ?: "null"
        web?.evaluateJavascript("window.fastDo?fastDo(${JSONObject.quote(what)},$quoted):''") { r -> then(r == "\"$what\"") }
        settle(12_000)
    }

    /** Asks the page for something; the answer comes as a message. `then` hears whether the page took the question. */
    fun run(script: String, then: (Boolean) -> Unit) {
        wake()
        web?.evaluateJavascript(script) { r -> then(r == "\"ok\"") }
        settle(30_000)
    }

    fun lookAgain() {
        web?.evaluateJavascript("window.fastScan&&fastScan()", null)
    }

    fun show(yes: Boolean) {
        shown = yes
        web?.settings?.blockNetworkImage = !yes
        gate()
        wake()
        if (!yes) settle(1500)
    }

    fun back(): Boolean {
        val w = web ?: return false
        if (!w.canGoBack()) return false
        w.goBack()
        return true
    }

    // An unseen page must not cost drawing time once it has arrived, and must never take a touch, the keyboard or a screen reader.
    private fun wake() {
        removeCallbacks(sleep)
        removeCallbacks(rest)
        restBy = 0
        val w = web ?: return
        w.visibility = View.VISIBLE
        if (awake.add(this)) {
            w.onResume()
            w.resumeTimers()
        }
    }

    /**
     * Android's web engine does not care that a view is invisible: the page goes on moving its pictures and running its timers. So a page that has
     * said all it had to say is told to rest, as a browser does with a tab in the background. What it holds stays, and wake() starts it again.
     */
    private fun stand() {
        restBy = 0
        if (shown || needed) return
        if (last?.has("ms") != true && SystemClock.uptimeMillis() - startedAt < 120_000) { // still loading: its scripts are needed until it is complete
            postDelayed(rest, 3000)
            return
        }
        if (!awake.remove(this)) return
        web?.onPause()
        if (awake.isEmpty()) web?.pauseTimers() // stops them for all pages, so only when no other page is at work
        Diag.note("$name: page rests, still at work: ${awake.map { it.name }}")
    }

    /** The app is closed: without this the pages would go on in the background. */
    fun end() {
        removeCallbacks(sleep)
        removeCallbacks(rest)
        awake -= this
        removeAllViews()
        web?.destroy()
        web = null
        reader.shutdown()
    }

    private fun settle(ms: Long) {
        removeCallbacks(sleep)
        postDelayed(sleep, ms)
    }

    private fun gate() {
        descendantFocusability = if (shown) FOCUS_AFTER_DESCENDANTS else FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility = if (shown) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = !shown

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = !shown
}
