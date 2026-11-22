package app.speeltafel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

enum class PageKind { Unknown, Site, Game }

/** The way the user chose to be told it is their turn; see TurnAlerts. */
enum class AlertMode { None, Active, Periodic }

/** Whether the site shows the page to a signed-in visitor; unknown until the page says so. */
enum class Auth { Unknown, In, Out }

data class PageError(val description: String, val url: String)

data class Player(
    val id: String,
    val name: String,
    val color: String,
    val score: String,
    val active: Boolean,
    /** Thinking time left, as the site shows it. */
    val timer: String,
    val avatar: String,
)

enum class ActionTone { Primary, Secondary, Alert }

/**
 * A button from the table's status bar that the shell shows natively. [glyph] is "undo" or
 * "redo" for the site's icon-only buttons, which carry no text of their own.
 */
data class BarAction(
    val id: String,
    val label: String,
    val disabled: Boolean,
    val tone: ActionTone,
    val glyph: String,
)

/**
 * The table's status bar: what the player is asked to do, and the buttons for it.
 * [native] is false when the bar holds something that cannot be shown as plain text and buttons;
 * the page's own bar is on screen then and the shell draws none.
 */
data class StatusBar(
    val title: String,
    val actions: List<BarAction>,
    /** Id of the site's "go to my next table" control, when it is offered, and the text on it (often none). */
    val next: String,
    val nextLabel: String,
    /** Set while the site is processing a move. */
    val busy: String,
    val native: Boolean,
) {
    companion object {
        val Empty = StatusBar("", emptyList(), "", "", "", native = false)

        fun fromJson(o: JSONObject?): StatusBar {
            if (o == null) return Empty
            val arr = o.optJSONArray("actions")
            return StatusBar(
                title = o.optString("title"),
                actions = List(arr?.length() ?: 0) {
                    val a = arr!!.optJSONObject(it)
                    BarAction(
                        id = a?.optString("id").orEmpty(),
                        label = a?.optString("label").orEmpty(),
                        disabled = a?.optBoolean("disabled") == true,
                        tone = when (a?.optString("tone")) {
                            "alert" -> ActionTone.Alert
                            "secondary" -> ActionTone.Secondary
                            else -> ActionTone.Primary
                        },
                        glyph = a?.optString("glyph").orEmpty(),
                    )
                },
                next = o.optString("next"),
                nextLabel = o.optString("nextLabel"),
                busy = o.optString("busy"),
                native = o.optBoolean("native"),
            )
        }
    }
}

data class GameState(
    val gameName: String,
    val tableId: String,
    val title: String,
    val stateName: String,
    val myTurn: Boolean,
    val spectator: Boolean,
    val me: String,
    val players: List<Player>,
    /** The site's turn header, e.g. "It's your turn!", and the clock next to it. */
    val turnText: String,
    val clock: String,
    val bar: StatusBar,
    /**
     * The site's layout for this table: [mobile] stacks the player panels above the board,
     * [desktop] puts them beside it. The shell lists the players itself only in the first.
     */
    val mobile: Boolean,
    val desktop: Boolean,
    /** False while the site still covers the table with its own loading screen. */
    val ready: Boolean,
) {
    /** True when the page is in a layout the native table screen has a form for. */
    val supported: Boolean get() = mobile || desktop

    companion object {
        fun fromJson(o: JSONObject): GameState {
            val arr = o.optJSONArray("players")
            val players = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optJSONObject(i) ?: continue
                        add(
                            Player(
                                id = p.optString("id"),
                                name = p.optString("name"),
                                color = p.optString("color"),
                                score = p.optString("score"),
                                active = p.optBoolean("active"),
                                timer = p.optString("timer"),
                                avatar = p.optString("avatar"),
                            )
                        )
                    }
                }
            }
            return GameState(
                gameName = o.optString("gameName"),
                tableId = o.optString("tableId"),
                title = o.optString("title"),
                stateName = o.optString("stateName"),
                myTurn = o.optBoolean("myTurn"),
                spectator = o.optBoolean("spectator"),
                me = o.optString("me"),
                players = players,
                turnText = o.optString("turnText"),
                clock = o.optString("clock"),
                bar = StatusBar.fromJson(o.optJSONObject("bar")),
                mobile = o.optBoolean("mobile"),
                desktop = o.optBoolean("desktop"),
                ready = o.optBoolean("ready", true),
            )
        }
    }
}

data class TablePlayer(val name: String, val avatar: String)

/** One of the user's tables, as the site's "games in progress" page lists it. */
data class TableItem(
    val id: String,
    /** The address the site's own link to this table has. */
    val url: String,
    val game: String,
    /** The card's text lines as shown by the site, e.g. progression and whose turn it is. */
    val lines: List<String>,
    val info: String,
    val myTurn: Boolean,
    val box: String,
    val players: List<TablePlayer>,
    /** Which heading the site files it under: play, arena, tournament ... */
    val section: String,
) {
    /** "Progression: 40%" as a fraction, when the card has such a line. */
    val progress: Float?
        get() = lines.firstNotNullOfOrNull { PERCENT.find(it)?.groupValues?.get(1)?.toFloatOrNull() }
            ?.let { (it / 100f).coerceIn(0f, 1f) }

    /** The line that says whose turn it is: the last one that is not the progression. */
    val status: String
        get() = lines.lastOrNull { !PERCENT.containsMatchIn(it) }.orEmpty()

    companion object {
        private val PERCENT = Regex("""(\d{1,3})\s*%""")

        fun listFromJson(o: JSONObject?): List<TableItem> {
            val arr = o?.optJSONArray("tables") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    val lines = t.optJSONArray("lines")
                    val players = t.optJSONArray("players")
                    add(
                        TableItem(
                            id = t.optString("id"),
                            url = t.optString("url"),
                            game = t.optString("game"),
                            lines = List(lines?.length() ?: 0) { lines!!.optString(it) },
                            info = t.optString("info"),
                            myTurn = t.optBoolean("myTurn"),
                            box = t.optString("box"),
                            players = List(players?.length() ?: 0) {
                                val p = players!!.optJSONObject(it)
                                TablePlayer(p?.optString("name").orEmpty(), p?.optString("avatar").orEmpty())
                            },
                            section = t.optString("section"),
                        )
                    )
                }
            }
        }
    }
}

/** A game from the site's catalogue, as the lobby page holds it. */
data class GameInfo(
    /** The site's internal name; also the key in its addresses. */
    val name: String,
    val title: String,
    val favorite: Boolean,
    val premium: Boolean,
    val beta: Boolean,
    val minPlayers: Int,
    val maxPlayers: Int,
    /** Average play time in minutes, 0 when unknown. */
    val duration: Int,
    /** How much the game was played lately; used to order by popularity. */
    val recent: Int,
    val lastPlayed: Boolean,
    private val boxStamp: String,
) {
    /** The box image as the site's own pages address it. */
    val boxUrl: String
        get() = "https://x.boardgamearena.net/data/gamemedia/$name/box/en_180.png" +
            if (boxStamp.isEmpty()) "" else "?h=$boxStamp"

    companion object {
        fun listFromJson(arr: org.json.JSONArray?): List<GameInfo> = buildList {
            if (arr == null) return@buildList
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                add(
                    GameInfo(
                        name = g.optString("n"),
                        title = g.optString("t"),
                        favorite = g.optInt("f") == 1,
                        premium = g.optInt("p") == 1,
                        beta = g.optInt("b") == 1,
                        minPlayers = g.optInt("lo"),
                        maxPlayers = g.optInt("hi"),
                        duration = g.optInt("d"),
                        recent = g.optInt("r"),
                        lastPlayed = g.optInt("l") == 1,
                        boxStamp = g.optString("x"),
                    )
                )
            }
        }
    }
}

data class ToastButton(val label: String, val tone: ActionTone)

/** One of the site's own pop-up messages, e.g. the question whether to stay logged in. */
data class SiteToast(
    val title: String,
    val body: List<String>,
    val buttons: List<ToastButton>,
    val closable: Boolean,
    /** False when the message holds more than text and plain buttons; the page shows it then. */
    val native: Boolean,
) {
    companion object {
        fun listFromJson(arr: org.json.JSONArray?): List<SiteToast> = List(arr?.length() ?: 0) { i ->
            val t = arr!!.optJSONObject(i)
            val body = t?.optJSONArray("body")
            val buttons = t?.optJSONArray("buttons")
            SiteToast(
                title = t?.optString("title").orEmpty(),
                body = List(body?.length() ?: 0) { body!!.optString(it) },
                buttons = List(buttons?.length() ?: 0) {
                    val b = buttons!!.optJSONObject(it)
                    ToastButton(
                        label = b?.optString("label").orEmpty(),
                        tone = when (b?.optString("tone")) {
                            "alert" -> ActionTone.Alert
                            "secondary" -> ActionTone.Secondary
                            else -> ActionTone.Primary
                        },
                    )
                },
                closable = t?.optBoolean("closable") == true,
                native = t?.optBoolean("native") == true,
            )
        }
    }
}

/**
 * A window the site's page opened itself for signing in with another account (Google and the
 * like). It is shown over the app while the page that opened it stays alive behind it, which
 * is what the site's sign-in expects.
 */
class SignInWindow(val webView: android.webkit.WebView) {
    var host by mutableStateOf("")
    var loading by mutableStateOf(true)
    var progress by mutableIntStateOf(0)

    /** True once the provider has sent the window back to the site. */
    var returned = false
}

/** Everything the native UI observes about the page in the WebView. */
class ShellState {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var error by mutableStateOf<PageError?>(null)

    /** True once the injected bridge has reported in for the current page. */
    var bridgeAlive by mutableStateOf(false)
    var pageKind by mutableStateOf(PageKind.Unknown)
    var auth by mutableStateOf(Auth.Unknown)
    var game by mutableStateOf<GameState?>(null)

    /**
     * The user's tables as last read from the site's page. Kept across page loads, so the
     * native list can show at once and refresh; [tablesFresh] says whether it is from the page
     * that is loaded now.
     */
    var tables by mutableStateOf<List<TableItem>>(emptyList())
    var tablesFresh by mutableStateOf(false)

    /** The games catalogue; every signed-in page holds it, so it is kept once read. */
    var games by mutableStateOf<List<GameInfo>>(emptyList())

    /** The site's own pop-up messages showing in the page right now. */
    var toasts by mutableStateOf<List<SiteToast>>(emptyList())

    /** The sign-in window, while one is open. */
    var signInWindow by mutableStateOf<SignInWindow?>(null)

    /** The user's switch for turn alerts, and the way of noticing a turn they chose with it. */
    var turnAlerts by mutableStateOf(false)
    var alertMode by mutableStateOf(AlertMode.None)

    /** How often the background check runs, in minutes, for [AlertMode.Periodic]. */
    var checkMinutes by mutableIntStateOf(TurnCheckSchedule.DEFAULT_MINUTES)

    /** What the last background check found (a time and counts), for the diagnostics screen. */
    var lastCheck by mutableStateOf("")

    /** True once the one-time question about turn alerts has been answered, either way. */
    var alertsAsked by mutableStateOf(false)

    /** True when Android refuses this app's notifications, so the switch cannot stay on. */
    var alertsBlocked by mutableStateOf(false)

    /** True when alerts were switched off because keeping the app running kept failing on this device. */
    var alertsFailed by mutableStateOf(false)

    /** True when the user has switched Android's keep-running notification off in Android's settings. */
    var activeNoticeHidden by mutableStateOf(false)

    /** True once the user has been offered to hide that notification, after switching alerts on. */
    var hideOffered by mutableStateOf(false)

    /** Recent changes in the signals turn alerts hang on, for the diagnostics screen. */
    val turnSignals = mutableStateListOf<String>()

    /** The user's switch to leave the page untouched. */
    var originalView by mutableStateOf(false)

    /** Last diagnostics report from the bridge, pretty-printed JSON. */
    var probe by mutableStateOf<String?>(null)

    /** Hosts seen for top-level navigations: in-app ones and ones sent to the browser. */
    val hostsInApp = mutableStateListOf<String>()
    val hostsExternal = mutableStateListOf<String>()

    fun resetPage() {
        bridgeAlive = false
        pageKind = PageKind.Unknown
        game = null
        tablesFresh = false
        toasts = emptyList()
    }
}
