package app.speeltafel

import android.net.Uri

object Site {
    const val HOME = "https://boardgamearena.com/"

    /** The site's page listing the user's tables; the native table list is fed from it. */
    const val TABLES = HOME + "gameinprogress"

    /** The site's lobby; it holds the games catalogue the native games screen is fed from. */
    const val LOBBY = HOME + "lobby"

    /**
     * The title of a table's page reads "<game> • <site>", with the current prompt put in
     * front when it is the user's turn. The game's name is the part just before the site's.
     */
    fun gameFromTitle(pageTitle: String): String {
        val parts = pageTitle.split('•').map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size >= 2) parts[parts.size - 2] else ""
    }

    /** True for an https address on the site itself; used before following an address read from a page. */
    fun isSiteLink(url: String): Boolean {
        val uri = Uri.parse(url)
        return uri.scheme == "https" && isInApp(uri.host)
    }

    /** True for addresses where the site shows a table: its table page, a game, or a replay. */
    fun isTablePath(path: String): Boolean =
        path.startsWith("/tableview") || path.startsWith("/archive/") || GAME_PATH.containsMatchIn(path)

    private val GAME_PATH = Regex("""^/\d+/[^/]+""")

    /** The site's own page for one game: description, rules, and its buttons to start playing. */
    fun gamePage(name: String): String = HOME + "gamepanel?game=" + Uri.encode(name)

    /** Origins the bridge is injected into and may post messages from. */
    val BRIDGE_ORIGINS = setOf("https://boardgamearena.com", "https://*.boardgamearena.com")

    /** Top-level navigations to these hosts stay in the app; anything else opens in the browser. */
    fun isInApp(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "boardgamearena.com" || h.endsWith(".boardgamearena.com")
    }

    /**
     * Where each "Login with ..." button on the site's login page goes first, as observed in the
     * app: host and path prefix. The round trip has to finish in the WebView that started it, so
     * these must not be handed to the browser. Matching on the path as well keeps ordinary links
     * to the same sites (the footer's social links) opening outside the app.
     */
    private val SIGN_IN_ENTRIES = listOf(
        "accounts.google.com" to "/o/oauth2/",
        "www.facebook.com" to "/dialog/oauth",
        "m.facebook.com" to "/dialog/oauth",
        "appleid.apple.com" to "/auth/authorize",
        "discord.com" to "/oauth2/authorize",
        "account.asmodee.net" to "/main/v2/oauth/authorize",
    )

    /**
     * Images the native screens may fetch themselves: only the site's static media host, as seen
     * in the pages (game boxes, avatars). These requests carry no cookies or account data.
     */
    fun isStaticImage(url: String): Boolean {
        val uri = Uri.parse(url)
        return uri.scheme == "https" && uri.host?.lowercase() == "x.boardgamearena.net"
    }

    /**
     * True for the site's own address a sign-in provider sends the user back to. Seen in the
     * sign-in request itself, as the address it names to return to:
     * /account/oauth2/callback.html on the site's host. What comes back with it is not looked at.
     */
    fun isSignInReturn(uri: Uri): Boolean =
        isInApp(uri.host) && uri.path.orEmpty().contains("/oauth2/callback")

    fun isSignInEntry(host: String?, path: String?): Boolean {
        val h = host?.lowercase() ?: return false
        val p = path ?: return false
        return SIGN_IN_ENTRIES.any { (entryHost, prefix) -> h == entryHost && p.startsWith(prefix) }
    }
}
