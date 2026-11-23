package app.speeltafel

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONException
import org.json.JSONObject

/**
 * Owns the single WebView that shows the real site, plus the bridge between
 * the page and the native shell.
 *
 * Lines this class holds on purpose: the user agent is left at the WebView
 * default; credentials are typed only into pages served by the site or by the
 * sign-in provider the user chose, and the bridge is never injected into a
 * provider's page or into the sign-in window; nothing here talks to the site
 * outside the page the user is looking at.
 */
class Browser(
    private val activity: ComponentActivity,
    val state: ShellState,
    private val prefs: Prefs,
    private val alerts: TurnAlerts,
) {
    val webView: WebView = WebView(activity)

    private val bridgeJs = activity.assets.open("bridge.js").bufferedReader().use { it.readText() }
    private val shellCss = activity.assets.open("shell.css").bufferedReader().use { it.readText() }
    private var scriptHandler: ScriptHandler? = null
    private val documentStartSupported =
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            // The site opens "Login with Google" and the like in a window of its own and keeps
            // its login page alive behind it; see onCreateWindow for what is done with one.
            setSupportMultipleWindows(true)
            // Let every window request reach onCreateWindow, also one that did not come from a
            // tap in the page (a tap on one of the app's own screens that is passed on to the
            // page is not a tap as far as the page is concerned). The rules there decide: the
            // site's own pages load in place as before, anything else needs a real tap.
            javaScriptCanOpenWindowsAutomatically = true
            // Pinch to zoom: on a table the page is only the board, which the site scales down
            // to fit a phone. The native bars sit outside the WebView and do not zoom along.
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        // Without explicit match-parent params a WebView counts as "wrap content" and reports a
        // viewport height of zero to the page: anything sized in vh/dvh, such as the site's
        // table page, then collapses to nothing.
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        )
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        webView.webViewClient = client
        webView.webChromeClient = chrome

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                webView, "SpeeltafelNative", Site.BRIDGE_ORIGINS,
            ) { _, message, _, isMainFrame, _ ->
                message.data?.let { onBridgeMessage(it, isMainFrame) }
            }
        } else {
            Log.w(TAG, "WebView too old for the message channel; running as a plain browser")
        }
        installScript()
    }

    private fun bridgeScript(): String {
        val boot = JSONObject().put("original", state.originalView)
        return "(function(){\n$bridgeJs\nspeeltafelBridge(${JSONObject.quote(shellCss)}, $boot);\n})();"
    }

    /** (Re)registers the document-start script so new pages boot with the current settings. */
    private fun installScript() {
        if (!documentStartSupported) return
        scriptHandler?.remove()
        scriptHandler = WebViewCompat.addDocumentStartJavaScript(webView, bridgeScript(), Site.BRIDGE_ORIGINS)
    }

    /**
     * Debug aid for maintaining the navigation rules: keep every top-level navigation in the
     * WebView and log where it goes (host and path only, never the query string).
     */
    var observeAll = false

    /** Debug log of a top-level navigation: where to, never with what. */
    private fun logNav(where: String, uri: Uri, request: WebResourceRequest) {
        if (!BuildConfig.DEBUG) return
        // Names of the parameters only, plus where a sign-in is told to come back to; values
        // such as tokens and codes are never logged.
        val names = runCatching { uri.queryParameterNames.sorted() }.getOrDefault(emptyList())
        val back = runCatching { uri.getQueryParameter("redirect_uri") }.getOrNull()
            ?.let { Uri.parse(it) }?.let { " returns-to=${it.host}${it.path}" }.orEmpty()
        Log.d(
            TAG,
            "nav[$where] ${uri.scheme}://${uri.host}${uri.path} redirect=${request.isRedirect} " +
                "gesture=${request.hasGesture()} params=$names$back"
        )
    }

    /**
     * True from the first step of a third-party sign-in until one of the site's own pages loads
     * again. The provider may pass through hosts of its own on the way, and any step handed to
     * the browser would finish the sign-in there instead of here.
     */
    private var signingIn = false

    private val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val uri = request.url
            val web = uri.scheme == "https" || uri.scheme == "http"
            logNav("page", uri, request)
            if (observeAll && web) return false
            if (web && Site.isInApp(uri.host)) {
                note(state.hostsInApp, uri.host)
                return false
            }
            if (web && (signingIn || Site.isSignInEntry(uri.host, uri.path))) {
                signingIn = true
                note(state.hostsInApp, uri.host)
                return false
            }
            note(state.hostsExternal, uri.host ?: uri.scheme)
            openExternal(uri)
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            state.loading = true
            state.error = null
            state.url = url
            state.resetPage()
            val host = Uri.parse(url).host
            note(state.hostsInApp, host)
            if (Site.isInApp(host)) {
                signingIn = false
                if (!documentStartSupported) view.evaluateJavascript(bridgeScript(), null)
            }
        }

        override fun onPageFinished(view: WebView, url: String) {
            state.loading = false
            state.canGoBack = view.canGoBack()
            CookieManager.getInstance().flush()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            state.url = url
            state.canGoBack = view.canGoBack()
            if (Site.isInApp(Uri.parse(url).host)) signingIn = false
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                state.error = PageError(error.description?.toString().orEmpty(), request.url.toString())
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // The WebView is unusable after this; rebuild the whole shell rather than crash.
            Log.w(TAG, "WebView renderer gone (crashed=${detail.didCrash()}); recreating")
            activity.recreate()
            return true
        }
    }

    private val chrome = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            state.progress = newProgress
        }

        /**
         * The page asks for a window of its own. What becomes of it is decided by the first
         * address it goes to (see [windowClient]); until then it exists but is not shown.
         */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
            if (BuildConfig.DEBUG) Log.d(TAG, "page asked for a new window: dialog=$isDialog gesture=$isUserGesture")
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            pendingWindow?.let(::destroyWindow)
            val window = newWindow()
            pendingWindow = window
            pendingByUser = isUserGesture
            // A window that never goes anywhere is not kept around.
            handler.removeCallbacks(dropPendingWindow)
            handler.postDelayed(dropPendingWindow, 5_000)
            transport.webView = window
            resultMsg.sendToTarget()
            return true
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            state.title = title.orEmpty()
            // The site marks the title of an open tab while a table waits for the user. Taken
            // here rather than through the bridge, whose timers slow down in the background.
            val path = Uri.parse(view.url.orEmpty()).path.orEmpty()
            val tableGame = if (Site.isTablePath(path)) Site.gameFromTitle(state.title).ifEmpty { null } else null
            alerts.watch.onTitle(state.title, tableGame)
        }
    }

    // ---- windows the page opens itself ------------------------------------------------

    private val handler = Handler(Looper.getMainLooper())

    /** A window the page asked for that has not gone anywhere yet, so it is not shown yet. */
    private var pendingWindow: WebView? = null

    /**
     * Whether that window was asked for by a tap in the page. A tap on one of the app's own
     * screens that is passed on to the page does not count as one.
     */
    private var pendingByUser = false
    private val dropPendingWindow = Runnable { pendingWindow?.let(::destroyWindow) }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWindow(): WebView = WebView(activity).apply {
        // Explicit full size, for the same reason as the main WebView: without it the page is
        // told its viewport has no height.
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        )
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        overScrollMode = View.OVER_SCROLL_NEVER
        // No bridge and no message channel here: this window shows a sign-in provider's pages.
        webViewClient = windowClient
        webChromeClient = windowChrome
    }

    private val windowClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val uri = request.url
            val web = uri.scheme == "https" || uri.scheme == "http"
            logNav("window", uri, request)

            // Already accepted as the sign-in window: the whole round trip stays inside it.
            state.signInWindow?.takeIf { it.webView === view }?.let { window ->
                if (!web) {
                    openExternal(uri)
                    return true
                }
                if (Site.isSignInReturn(uri)) window.returned = true
                return false
            }
            if (view !== pendingWindow) return true

            // The first address decides what this window is.
            pendingWindow = null
            handler.removeCallbacks(dropPendingWindow)
            when {
                // One of the site's own pages: no window, it loads in the app's page, as it did
                // before windows were supported. This holds for passed-on taps as well.
                web && Site.isInApp(uri.host) -> {
                    handler.post { destroyWindow(view) }
                    load(uri.toString())
                }
                // Anything that leaves the site needs a tap in the page itself.
                !pendingByUser -> handler.post { destroyWindow(view) }
                web && Site.isSignInEntry(uri.host, uri.path) -> {
                    state.signInWindow = SignInWindow(view).also { it.host = uri.host.orEmpty() }
                    return false
                }
                else -> {
                    handler.post { destroyWindow(view) }
                    openExternal(uri)
                }
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            state.signInWindow?.takeIf { it.webView === view }?.let {
                val uri = Uri.parse(url)
                it.host = uri.host.orEmpty()
                it.loading = true
                if (Site.isSignInReturn(uri)) it.returned = true
            }
        }

        override fun onPageFinished(view: WebView, url: String) {
            CookieManager.getInstance().flush()
            val window = state.signInWindow?.takeIf { it.webView === view } ?: return
            window.loading = false
            // The provider has sent the window back to the site. The site's page there only says
            // the window may be closed: do that for the user, after a moment in which that page
            // can do its work.
            if (window.returned && Site.isInApp(Uri.parse(url).host)) {
                handler.postDelayed({ if (state.signInWindow === window) closeSignInWindow() }, 1_500)
            }
        }
    }

    private val windowChrome = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            state.signInWindow?.takeIf { it.webView === view }?.progress = newProgress
        }

        /** The page in the window closed itself, as the site's sign-in does when it is done. */
        override fun onCloseWindow(window: WebView) {
            if (BuildConfig.DEBUG) Log.d(TAG, "window closed by its page")
            if (state.signInWindow?.webView === window) closeSignInWindow() else destroyWindow(window)
        }
    }

    /** Closes the sign-in window: asked for by its page, by the user, or because sign-in is done. */
    fun closeSignInWindow() {
        val window = state.signInWindow ?: return
        state.signInWindow = null
        handler.post { destroyWindow(window.webView) }
        // Closed without the provider sending the user back: nothing happened, nothing to do.
        if (!window.returned) return
        // The user was sent back to the site, which is where it sets its session. The page behind
        // may notice by itself; if it still shows a signed-out visitor on the same address a
        // moment later, load the app's start page once, where a session that was set shows.
        val urlAtClose = state.url
        handler.postDelayed({
            if (state.signInWindow == null && state.auth != Auth.In && !state.loading && state.url == urlAtClose) {
                load(Site.TABLES)
            }
        }, 2_500)
    }

    private fun destroyWindow(window: WebView) {
        if (pendingWindow === window) {
            pendingWindow = null
            handler.removeCallbacks(dropPendingWindow)
        }
        window.stopLoading()
        (window.parent as? ViewGroup)?.removeView(window)
        window.destroy()
    }

    // Must stay below the client declarations: properties initialise in source order, and a
    // WebView configured with a not-yet-created client hands every navigation to the browser.
    init {
        configure()
    }

    /**
     * A table may run in an iframe, so game state is accepted from any frame of the site (the
     * channel itself is limited to [Site.BRIDGE_ORIGINS]). Only the top frame may describe the page.
     */
    private fun onBridgeMessage(raw: String, isMainFrame: Boolean) {
        val msg = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            return
        }
        val type = msg.optString("t")
        if (!isMainFrame && type != "game") return
        when (type) {
            "page" -> {
                state.bridgeAlive = true
                state.pageKind = when (msg.optString("kind")) {
                    "game" -> PageKind.Game
                    "site" -> PageKind.Site
                    else -> PageKind.Unknown
                }
                state.auth = when (msg.optString("auth")) {
                    "in" -> Auth.In
                    "out" -> Auth.Out
                    else -> state.auth // a table frame's host page says nothing; keep what was known
                }
                // Signed in: a sign-in window that is still open has done its work.
                if (state.auth == Auth.In) closeSignInWindow()
                if (state.pageKind != PageKind.Game) state.game = null
            }
            "game" -> state.game = msg.optJSONObject("g")?.let(GameState::fromJson)
            "tables" -> {
                // Only the page's real list replaces the kept one: a page that is still drawing
                // its list (headings before cards) reads as empty while it is not. The bridge
                // tells the two apart (see TableRead).
                val read = TableRead.fromJson(msg.optJSONObject("d")) ?: return
                if (BuildConfig.DEBUG) {
                    Log.d(
                        TAG,
                        "tables: ready=${read.ready} data=${read.data} sections=${read.sections} " +
                            "cards=${read.cards} parsed=${read.tables.size} " +
                            "missing=${read.missing} extra=${read.extra} " +
                            "scrolls=${read.scrolls}",
                    )
                }
                if (read.ready) {
                    // Unchanged tables compare equal, so a list that did not change leaves the
                    // screen as it is.
                    state.tables = read.tables
                    state.tablesFresh = true
                    state.tablesKnown = true
                    alerts.onTables(state.tables, state.url)
                }
            }
            // Counts only, kept for the diagnostics screen: which of the page's own "your turn"
            // signals change while the page stays open.
            "turnsig" -> msg.optJSONObject("d")?.let { d ->
                alerts.note(
                    "page: title-flag=${d.optBoolean("anim")} data=${d.optInt("data", -1)} " +
                        "cards=${d.optInt("cards", -1)} hidden=${d.optBoolean("hidden")} " +
                        "site-inactive=${d.optBoolean("inactive")} connected=${d.optBoolean("connected")}"
                )
            }
            "toasts" -> state.toasts = SiteToast.listFromJson(msg.optJSONArray("d"))
            "panel" -> state.panel = GamePanel.fromJson(msg.optJSONObject("d"))
            "games" -> GameInfo.listFromJson(msg.optJSONArray("d")).takeIf { it.isNotEmpty() }?.let { state.games = it }
            // org.json escapes every slash; undo that so URLs in the report stay readable
            "probe" -> state.probe = msg.optJSONObject("data")?.toString(2)?.replace("\\/", "/")
        }
    }

    private fun note(list: MutableList<String>, host: String?) {
        if (host != null && host !in list) list.add(host)
    }

    private fun openExternal(uri: Uri) {
        Log.i(TAG, "Opening outside the app: ${uri.scheme}://${uri.host}")
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No app can open $uri")
        }
    }

    /** Sends a command to the bridge in the current page. */
    private fun command(name: String, arg: String = "null") {
        webView.evaluateJavascript(
            "window.__speeltafel&&window.__speeltafel.command(${JSONObject.quote(name)},$arg)", null,
        )
    }

    fun load(url: String) {
        // Known at once, so the shell can put the right native screen up before the page starts,
        // instead of leaving the page that is being left in view.
        state.url = url
        state.error = null
        state.loading = true
        state.resetPage()
        webView.loadUrl(url)
    }

    fun reload() {
        // The page stops being usable the moment a reload is asked for, not when it starts:
        // a tap in between must not be sent to a page that is on its way out.
        state.error = null
        state.loading = true
        state.resetPage()
        webView.reload()
    }

    fun goBack(): Boolean {
        if (!webView.canGoBack()) return false
        webView.goBack()
        return true
    }

    fun requestProbe() = command("probe")

    /**
     * The user tapped a button on the native copy of one of the site's messages: press the
     * page's own button. [button] is the button's position, or -1 for the close cross.
     */
    fun pressToast(index: Int, button: Int, label: String) = command(
        "toast", JSONObject().put("index", index).put("button", button).put("label", label).toString(),
    )

    /** The user tapped the native copy of a status-bar button: press the page's own button. */
    fun pressAction(id: String, label: String) =
        command("action", JSONObject().put("id", id).put("label", label).toString())

    /**
     * Which part of the table the page shows under the native bars. The bridge keeps it and
     * reports it back ([GameState.view]); the log is asked for with [showChat].
     */
    fun showView(view: TableView) = command(
        "view",
        JSONObject.quote(
            when (view) {
                TableView.Board -> "board"
                TableView.Panels -> "panels"
                TableView.Log -> "log"
            }
        ),
    )

    /**
     * Opens or closes the table chat ([log] false) or the game log ([log] true), by pressing the
     * site's own control for it; in the site's desktop layout, where the log is a column of the
     * page, the page shows the log in place of the board, and the board again.
     */
    fun showChat(log: Boolean, open: Boolean) =
        command("chat", JSONObject().put("which", if (log) "log" else "chat").put("open", open).toString())

    /** Shows or hides the site's own in-game menu bar on a table. */
    fun showSiteMenu(show: Boolean) = command("menu", show.toString())

    // ---- the site's page for one game (see GamePanel) ----------------------------------------
    // Each command carries what the shell read for the part: its key and text, and its state.
    // The bridge reads the part again and presses nothing unless it still is what the user saw.
    // [seq] numbers the command; the bridge echoes it with its answer (GamePanel.last).

    private fun panelCommand(name: String, seq: Int, part: String, fill: JSONObject.() -> Unit = {}) =
        command(name, JSONObject().put("seq", seq).put("part", part).apply(fill).toString())

    /** Opens or closes the page's menu of [part] ("kind", "mode", "players", "opt:<n>"), which reads [label]. */
    fun panelMenu(seq: Int, part: String, label: String, open: Boolean) =
        panelCommand("panelMenu", seq, part) { put("label", label).put("open", open) }

    /** Picks the choice at [index], which reads [item], from the open menu of [part]. */
    fun panelPick(seq: Int, part: String, label: String, index: Int, item: String) =
        panelCommand("panelPick", seq, part) { put("label", label).put("index", index).put("item", item) }

    /**
     * Sets a switch of the page to [on]: "speedAny" (beside the speed bar, [label] is the speed's
     * heading), "opt:<n>:any" (beside an option) or "opt:<n>" (an option's checkbox); [label] is
     * the option's text.
     */
    fun panelToggle(seq: Int, part: String, label: String, on: Boolean) =
        panelCommand("panelToggle", seq, part) { put("label", label).put("on", on) }

    /** Moves the speed bar of [segments] segments from segment [from] to segment [to]. */
    fun panelSpeed(seq: Int, segments: Int, from: Int, to: Int) =
        panelCommand("panelSpeed", seq, "speed") { put("segments", segments).put("from", from).put("to", to) }

    /** Folds the waiting tables ("tables") or the options ("options") open or shut. */
    fun panelSection(seq: Int, part: String, open: Boolean) =
        panelCommand("panelSection", seq, part) { put("open", open) }

    /** Scrolls the page to [part] ("info": the game's information), for when the page itself is shown for it. */
    fun panelReveal(seq: Int, part: String) = panelCommand("panelReveal", seq, part)

    /**
     * Presses "learn", "play", "start", "favorite" or "join:<n>" on the page, which reads [label].
     * Only ever from the user's own tap on the matching button of the new-game screen.
     */
    fun panelPress(seq: Int, part: String, label: String) =
        panelCommand("panelPress", seq, part) { put("label", label) }

    /**
     * The user tapped a table in the native list. With the list's page loaded, follow the page's
     * own link. While the list shown is still the kept one (the page is being re-read), go to the
     * address that link had when the list was read; an entry without a usable address waits for
     * the page, so the tap is dropped rather than sent somewhere the app made up.
     */
    fun openTable(table: TableItem) {
        val viaPage = state.tablesFresh
        if (BuildConfig.DEBUG) Log.d(TAG, "open table via ${if (viaPage) "the page's link" else "its address"}")
        when {
            viaPage -> command("openTable", JSONObject.quote(table.id))
            Site.isSiteLink(table.url) -> load(table.url)
        }
    }

    fun setOriginalView(enabled: Boolean) {
        prefs.originalView = enabled
        state.originalView = enabled
        installScript()
        command("original", enabled.toString())
    }

    fun detachFromParent() {
        (webView.parent as? ViewGroup)?.removeView(webView)
    }

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        pendingWindow?.let(::destroyWindow)
        state.signInWindow?.let {
            state.signInWindow = null
            destroyWindow(it.webView)
        }
        detachFromParent()
        webView.destroy()
    }

    private companion object {
        const val TAG = "Speeltafel"
    }
}
