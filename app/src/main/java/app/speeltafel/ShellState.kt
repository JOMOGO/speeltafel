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
 * "redo" for the site's icon-only buttons, which carry no text of their own. [help] marks the
 * site's own controls for when another player is not playing: not part of the game.
 */
data class BarAction(
    val id: String,
    val label: String,
    val disabled: Boolean,
    val tone: ActionTone,
    val glyph: String,
    val help: Boolean = false,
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
    /** Where the "next table" control leads, as far as the bridge can tell. */
    val nextKind: NextKind = NextKind.Unknown,
) {
    /**
     * True when the site offers a control that may lead to another table. One that only leads
     * back to the list of tables is left out everywhere: the shell's back arrow does that already.
     * When it cannot be told, the control is shown rather than a real next table hidden.
     */
    val offersNext: Boolean get() = next.isNotEmpty() && nextKind != NextKind.List

    /**
     * True when the bar holds nothing for the user to do: it is not their turn and every
     * control in it is one of the site's help controls or "next table". The shell then folds the
     * buttons away behind the status line. Buttons of the game itself are never folded away.
     */
    fun onlySiteHelp(myTurn: Boolean): Boolean =
        !myTurn && busy.isEmpty() && actions.all { it.help } && (actions.isNotEmpty() || offersNext)

    /**
     * Where the site's "go to my next table" control goes. As an arrow at the right of the bar
     * when the site gives it no text, and always while the bar is [folded], so it stays in reach
     * after a move of the user's own (that is when the bar folds). Otherwise, labelled and
     * unfolded, it is a button among the others.
     */
    fun nextAsArrow(folded: Boolean): Boolean = offersNext && (folded || nextLabel.isEmpty())

    /** The labelled "next table" control is shown as a button among the bar's buttons. */
    fun nextAsButton(folded: Boolean): Boolean = offersNext && nextLabel.isNotEmpty() && !folded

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
                        help = a?.optBoolean("help") == true,
                    )
                },
                next = o.optString("next"),
                nextLabel = o.optString("nextLabel"),
                busy = o.optString("busy"),
                native = o.optBoolean("native"),
                nextKind = NextKind.fromBridge(o.optString("nextKind")),
            )
        }
    }
}

/** Where the site's "next table" control leads: another table, only back to the list, or not known. */
enum class NextKind {
    Table, List, Unknown;

    companion object {
        /** Anything but the bridge's two known answers, a missing field included, is [Unknown]. */
        fun fromBridge(value: String): NextKind = when (value) {
            "table" -> Table
            "list" -> List
            else -> Unknown
        }
    }
}

/** Where the table's log is: the site's log window, or a column of the page (its desktop layout). */
enum class LogMode { None, Window, Column }

/**
 * Which part of the table the page shows under the native bars, one at a time: the board, the
 * site's player panels, or the log (only where the log is a column of the page, the site's
 * desktop layout). Kept by the bridge and read from its report.
 */
enum class TableView {
    Board, Panels, Log;

    companion object {
        /** Anything but the bridge's known answers, a missing field included, is the board. */
        fun fromBridge(value: String): TableView = when (value) {
            "panels" -> Panels
            "log" -> Log
            else -> Board
        }
    }
}

/** What back does on a table, in this order: close the chat, close the log, show the board, leave. */
enum class TableBack { CloseChat, CloseLog, ShowBoard, Leave }

/** One command to the page for a tap on the table header's Chat, Log or avatars (see [GameState]). */
enum class TableStep { OpenChat, CloseChat, OpenLog, CloseLog, ShowPanels, ShowBoard }

/**
 * The table chat and the game log as the bridge found them, for the shell's Chat and Log
 * buttons. Each button is only shown for what was found. [unread] is the site's count of new
 * chat messages, 0 when it shows none.
 */
data class ChatState(
    val chat: Boolean,
    val chatOpen: Boolean,
    val unread: Int,
    val logMode: LogMode,
    val logOpen: Boolean,
) {
    val log: Boolean get() = logMode != LogMode.None

    /** The chat or the log is open (for a log column: shown in place of the board). */
    val anyOpen: Boolean get() = chatOpen || logOpen

    companion object {
        val None = ChatState(chat = false, chatOpen = false, unread = 0, logMode = LogMode.None, logOpen = false)

        fun fromJson(o: JSONObject?): ChatState {
            if (o == null) return None
            val chat = o.optBoolean("chat")
            val logMode = when (o.optString("logMode")) {
                "window" -> LogMode.Window
                "column" -> LogMode.Column
                else -> LogMode.None
            }
            return ChatState(
                chat = chat,
                chatOpen = chat && o.optBoolean("chatOpen"),
                unread = if (chat) o.optInt("unread").coerceAtLeast(0) else 0,
                logMode = logMode,
                logOpen = logMode != LogMode.None && o.optBoolean("logOpen"),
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
     * [desktop] puts them in a column beside it. In both the shell shows the board alone and
     * puts the panels (and, in the second, the log) in its place on request ([view]).
     */
    val mobile: Boolean,
    val desktop: Boolean,
    /** False while the site still covers the table with its own loading screen. */
    val ready: Boolean,
    val chat: ChatState = ChatState.None,
    val view: TableView = TableView.Board,
) {
    /** True when the page is in a layout the native table screen has a form for. */
    val supported: Boolean get() = mobile || desktop

    /** The player panels show in place of the board. */
    val panelsOpen: Boolean get() = view == TableView.Panels

    /** The avatars in the header switch between the board and the player panels. */
    val panelsToggle: Boolean get() = supported && players.isNotEmpty()

    /*
     * A tap on Chat, Log or the avatars opens or closes that one. In the site's desktop layout
     * they are also open one at a time, so the header never has two of its buttons tinted and the
     * chat window does not cover the log or the panels shown in place of the board: a tap on a
     * closed one first closes whatever else is open (the log view and the panels replace each
     * other by themselves). The phone layout keeps the plain toggles it always had.
     */

    /** The commands for a tap on Chat. */
    fun stepsForChat(): List<TableStep> = when {
        chat.chatOpen -> listOf(TableStep.CloseChat)
        !desktop -> listOf(TableStep.OpenChat)
        else -> buildList {
            if (chat.logOpen && chat.logMode == LogMode.Window) add(TableStep.CloseLog)
            if (view != TableView.Board) add(TableStep.ShowBoard)
            add(TableStep.OpenChat)
        }
    }

    /** The commands for a tap on Log. */
    fun stepsForLog(): List<TableStep> = when {
        chat.logOpen -> listOf(TableStep.CloseLog)
        !desktop -> listOf(TableStep.OpenLog)
        else -> buildList {
            if (chat.chatOpen) add(TableStep.CloseChat)
            if (panelsOpen && chat.logMode == LogMode.Window) add(TableStep.ShowBoard)
            add(TableStep.OpenLog)
        }
    }

    /** The commands for a tap on the avatars. */
    fun stepsForPanels(): List<TableStep> = when {
        panelsOpen -> listOf(TableStep.ShowBoard)
        !desktop -> listOf(TableStep.ShowPanels)
        else -> buildList {
            if (chat.chatOpen) add(TableStep.CloseChat)
            if (chat.logOpen && chat.logMode == LogMode.Window) add(TableStep.CloseLog)
            add(TableStep.ShowPanels)
        }
    }

    /**
     * What back does now: first close what is open over or in place of the board (the chat
     * window, the log as a window or as the view, the panels), then leave the table.
     */
    fun backStep(): TableBack = when {
        chat.chatOpen -> TableBack.CloseChat
        chat.logOpen -> TableBack.CloseLog
        view != TableView.Board -> TableBack.ShowBoard
        else -> TableBack.Leave
    }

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
                chat = ChatState.fromJson(o.optJSONObject("chat")),
                view = TableView.fromBridge(o.optString("view")),
            )
        }
    }
}

data class TablePlayer(val name: String, val avatar: String)

/** One choice of the game filter on the tables screen: a game's name and how many tables are of it. */
data class GameCount(val game: String, val count: Int)

/**
 * The tables screen's filter by game, worked out from the tables shown. [options] has one entry
 * per game, ordered by name, and is empty when there is nothing to choose between (fewer than
 * two games). [selected] is the game in effect, "" for all. [shown] is the tables it lets
 * through, in their own order.
 */
data class TableFilter(val options: List<GameCount>, val selected: String, val shown: List<TableItem>) {
    companion object {
        /**
         * The filter for [tables] with [chosen] picked ("" for all). A table without a game name
         * gets no choice of its own and shows only under all. A choice that is not among the
         * options (its game has no tables any more, or there is no filter) falls back to all.
         */
        fun of(tables: List<TableItem>, chosen: String): TableFilter {
            val counts = tables.map { it.game.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
            val options = if (counts.size < 2) {
                emptyList()
            } else {
                counts.map { (game, count) -> GameCount(game, count) }
                    .sortedWith(compareBy<GameCount, String>(String.CASE_INSENSITIVE_ORDER) { it.game }.thenBy { it.game })
            }
            val selected = chosen.trim().takeIf { c -> options.any { it.game == c } }.orEmpty()
            val shown = if (selected.isEmpty()) tables else tables.filter { it.game.trim() == selected }
            return TableFilter(options, selected, shown)
        }
    }
}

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

        /**
         * The tables of a read, each once: the list keys its cards by id, and a key that shows
         * twice is an error there. An entry without an id is left out.
         */
        fun listFromJson(o: JSONObject?): List<TableItem> {
            val arr = o?.optJSONArray("tables") ?: return emptyList()
            val seen = HashSet<String>()
            return buildList {
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    if (t.optString("id").let { it.isEmpty() || !seen.add(it) }) continue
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

/**
 * One read of the site's tables page, as the bridge sends it (see readTables and tablesReady in
 * bridge.js). [ready] is the bridge's word that this is the page's real list, not a page that is
 * still drawing it: only then does it replace the list the shell has. The counts are for the log.
 */
data class TableRead(
    val ready: Boolean,
    val tables: List<TableItem>,
    val cards: Int,
    val sections: Int,
    /** How many tables the page's own data lists; -1 when the bridge could not read that. */
    val data: Int,
    /** Tables in that data without a card, and cards for tables not in it; -1 without the data. */
    val missing: Int = -1,
    val extra: Int = -1,
    /** How often the bridge has scrolled the page over to have the site draw its cards. */
    val scrolls: Int = -1,
) {
    companion object {
        /** Null when the bridge read no tables page at all. */
        fun fromJson(d: JSONObject?): TableRead? {
            if (d == null) return null
            return TableRead(
                ready = d.optBoolean("ready"),
                tables = TableItem.listFromJson(d),
                cards = d.optInt("cards"),
                sections = d.optInt("sections"),
                data = d.optInt("data", -1),
                missing = d.optInt("missing", -1),
                extra = d.optInt("extra", -1),
                scrolls = d.optInt("scrolls", -1),
            )
        }
    }
}

/** What the tables screen shows in place of the list, or the list. */
enum class TablesContent {
    /** No list has been read yet since the app started: a quiet placeholder, never "no tables". */
    Loading,

    /** The site's page was read and the user really has no tables. */
    Empty,

    /** The tables. */
    List,
}

/**
 * What the tables screen shows, worked out from the list the shell has. The list shown is always
 * the last one taken from the page ([TableRead.ready]); while the page is being read again it
 * stays as it is, with only a thin bar to say so ([refreshing]).
 */
data class TablesView(
    val content: TablesContent,
    val refreshing: Boolean,
    val filter: TableFilter,
    /**
     * The chosen game has no tables in a list just taken from the page: the choice is to be
     * dropped (back to all). Never while the list is the kept one, and never before a list was read.
     */
    val dropChoice: Boolean,
) {
    companion object {
        /**
         * [tables] is the list the shell has; [known] is true once a list was taken from the page
         * since the app started (an empty one included); [fresh] is true when that list is from the
         * page that is loaded now; [chosen] is the game filtered on, "" for all.
         */
        fun of(tables: List<TableItem>, known: Boolean, fresh: Boolean, chosen: String): TablesView {
            val filter = TableFilter.of(tables, chosen)
            val content = when {
                tables.isNotEmpty() -> TablesContent.List
                known -> TablesContent.Empty
                else -> TablesContent.Loading
            }
            return TablesView(
                content = content,
                refreshing = !fresh,
                filter = filter,
                dropChoice = fresh && known && chosen.isNotBlank() && filter.selected.isEmpty(),
            )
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
    /** Every player count the game allows, as the catalogue lists them. */
    val playerCounts: List<Int> = emptyList(),
    val hasTutorial: Boolean = false,
    /** The catalogue's default and advised number of players; 0 when it gives none. */
    val defaultPlayers: Int = 0,
    val advisedPlayers: Int = 0,
    /** The catalogue's fields for real-time and turn-based play, as given; what they mean is not known yet. */
    val realtime: String = "",
    val turnBased: String = "",
    /** The catalogue's weight, -1 when it gives none; its scale is not known yet. */
    val weight: Double = -1.0,
    /** The catalogue's tags, when they are numbers. */
    val tags: List<Int> = emptyList(),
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
                        playerCounts = g.optJSONArray("pn").ints(),
                        hasTutorial = g.optInt("tu") == 1,
                        defaultPlayers = g.optInt("dn"),
                        advisedPlayers = g.optInt("pa"),
                        realtime = g.optString("rt"),
                        turnBased = g.optString("tb"),
                        weight = g.optDouble("w", -1.0).takeUnless { it.isNaN() } ?: -1.0,
                        tags = g.optJSONArray("tg").ints(),
                    )
                )
            }
        }

        private fun org.json.JSONArray?.ints(): List<Int> = buildList {
            if (this@ints == null) return@buildList
            for (i in 0 until this@ints.length()) {
                val v = this@ints.opt(i)
                if (v is Number) add(v.toInt())
            }
        }
    }
}

// ---- the site's page for one game, for the new-game screen (see readPanel in bridge.js) ----

/** Which state the site's page for one game is in. Only [Initial] and [QuickPlay] have a native form. */
enum class PanelStatus {
    /** A game the user never played: banner and the buttons Learn and Play. */
    Initial,

    /** A game played before: the site's panel to start a new game. */
    QuickPlay,

    /** A state the bridge does not know; the page itself is shown. */
    Other,

    /** No status found on the panel. */
    None;

    companion object {
        fun fromBridge(value: String): PanelStatus = when (value) {
            "initial" -> Initial
            "quick-play" -> QuickPlay
            "" -> None
            else -> Other
        }
    }
}

/**
 * A button of the page (Learn, Play, Start). [native] (here and on the other parts) is true once a
 * relayed tap on this part was seen to work on the real page; the new-game screen does not hide
 * anything on it, it tries each part and checks the answer (see NewGame.kt).
 */
data class PanelButton(val label: String, val disabled: Boolean, val native: Boolean)

/** One of the page's menus as it shows: its current value, and whether it is open through the shell. */
data class PanelSelect(val label: String, val open: Boolean, val native: Boolean)

data class PanelPlayers(
    val label: String,
    /** Seats taken and seats free, as the page shows them. */
    val taken: Int,
    val free: Int,
    val open: Boolean,
    val native: Boolean,
)

/**
 * The speed bar: how many segments it has and which one the handle is on (-1 when that cannot be
 * told), with the page's heading and duration when they could be found ("" otherwise). [any] is
 * the page's switch beside it, null when not found.
 */
data class PanelSpeed(
    val segments: Int,
    val index: Int,
    val label: String,
    val duration: String,
    val any: Boolean?,
    val native: Boolean,
    val anyNative: Boolean,
)

enum class OptionKind { Choice, Bool, Unknown }

/**
 * One of the game's options. [key] is the part's key for commands ("opt:<n>", by position on the
 * page); with [label] it is what a command is checked against. [checked] is for a [OptionKind.Bool]
 * and null when it cannot be told; [any] is the switch beside the option, null when not found.
 */
data class PanelOption(
    val key: String,
    val kind: OptionKind,
    val group: String,
    val label: String,
    val description: String,
    val checked: Boolean?,
    val any: Boolean?,
    val open: Boolean,
    val native: Boolean,
    val anyNative: Boolean,
)

/** The options block: folded open or not, whether its header holds more than the fold-out ([more]). */
data class PanelOptions(val open: Boolean, val more: Boolean, val items: List<PanelOption>, val native: Boolean)

/** A table waiting for players, keyed by position ("join:<n>"); its number stays in the page. */
data class WaitingTable(val key: String, val lines: List<String>, val join: String)

/** The waiting time and the tables waiting for players. [count] is the number the page gives, null when none. */
data class PanelWaiting(
    val title: String,
    val toggle: String,
    val count: Int?,
    val open: Boolean,
    val items: List<WaitingTable>,
    val native: Boolean,
)

data class PanelMenuItem(val label: String, val selected: Boolean, val disabled: Boolean)

/**
 * A menu of the page the user opened through the shell. [found] is false while the bridge cannot
 * find the list that opened; a pick goes by an item's position and its text both.
 */
data class PanelMenu(val part: String, val found: Boolean, val items: List<PanelMenuItem>, val native: Boolean) {
    /** Position of the first item that reads [label] exactly, or -1. */
    fun indexOf(label: String): Int = if (label.isEmpty()) -1 else items.indexOfFirst { it.label == label }
}

/**
 * What the last command for the game page did: a code from the bridge ("pressed", "stale",
 * "missing", "nothing", "unknown", "disabled", "busy", "scrolled", "failed"). After a press,
 * [changed] says whether the page went anywhere within a few seconds; null until then.
 */
data class PanelResult(
    val command: String,
    val part: String,
    val outcome: String,
    val changed: Boolean?,
    /** The shell's number for the command this answers; -1 when the command carried none. */
    val seq: Int = -1,
)

/**
 * The site's page for one game, as the bridge read it. A part is null when it is not on the page.
 */
data class GamePanel(
    val game: String,
    val status: PanelStatus,
    /** False when the panel or its row of buttons is missing, or the state is not known. */
    val native: Boolean,
    val tags: List<String>,
    /** Whether the page's favourite button was found; whether it is on is not known yet. */
    val favorite: Boolean,
    val favoriteNative: Boolean,
    val learn: PanelButton?,
    val play: PanelButton?,
    val start: PanelButton?,
    val kind: PanelSelect?,
    val mode: PanelSelect?,
    val players: PanelPlayers?,
    val speed: PanelSpeed?,
    val options: PanelOptions?,
    val waiting: PanelWaiting?,
    val menu: PanelMenu?,
    val last: PanelResult?,
) {
    /** True when the shell can draw its own screen for the page at all. */
    val usable: Boolean get() = native && (status == PanelStatus.Initial || status == PanelStatus.QuickPlay)

    companion object {
        fun fromJson(o: JSONObject?): GamePanel? {
            if (o == null) return null
            val tags = o.optJSONArray("tags")
            return GamePanel(
                game = o.optString("game"),
                status = PanelStatus.fromBridge(o.optString("status")),
                native = o.optBoolean("native"),
                tags = List(tags?.length() ?: 0) { tags!!.optString(it) }.filter { it.isNotEmpty() },
                favorite = o.optJSONObject("favorite") != null,
                favoriteNative = o.optJSONObject("favorite")?.optBoolean("native") == true,
                learn = button(o.optJSONObject("learn")),
                play = button(o.optJSONObject("play")),
                start = button(o.optJSONObject("start")),
                kind = select(o.optJSONObject("kind")),
                mode = select(o.optJSONObject("mode")),
                players = o.optJSONObject("players")?.let {
                    PanelPlayers(
                        label = it.optString("label"),
                        taken = it.optInt("taken").coerceAtLeast(0),
                        free = it.optInt("free").coerceAtLeast(0),
                        open = it.optBoolean("open"),
                        native = it.optBoolean("native"),
                    )
                },
                speed = o.optJSONObject("speed")?.let {
                    val segments = it.optInt("segments").coerceAtLeast(0)
                    PanelSpeed(
                        segments = segments,
                        index = it.optInt("index", -1).takeIf { i -> i in 0 until segments } ?: -1,
                        label = it.optString("label"),
                        duration = it.optString("duration"),
                        any = it.optBool("any"),
                        native = it.optBoolean("native"),
                        anyNative = it.optBoolean("anyNative"),
                    )
                },
                options = o.optJSONObject("options")?.let { opts ->
                    val items = opts.optJSONArray("items")
                    PanelOptions(
                        open = opts.optBoolean("open"),
                        more = opts.optBoolean("more"),
                        items = buildList {
                            for (i in 0 until (items?.length() ?: 0)) {
                                val opt = items!!.optJSONObject(i) ?: continue
                                val kind = when (opt.optString("kind")) {
                                    "choice" -> OptionKind.Choice
                                    "bool" -> OptionKind.Bool
                                    else -> OptionKind.Unknown
                                }
                                add(
                                    PanelOption(
                                        key = opt.optString("key"),
                                        kind = kind,
                                        group = opt.optString("group"),
                                        label = opt.optString("label"),
                                        description = opt.optString("description"),
                                        checked = if (kind == OptionKind.Bool) opt.optBool("checked") else null,
                                        any = opt.optBool("any"),
                                        open = opt.optBoolean("open"),
                                        native = opt.optBoolean("native"),
                                        anyNative = opt.optBoolean("anyNative"),
                                    )
                                )
                            }
                        },
                        native = opts.optBoolean("native"),
                    )
                },
                waiting = o.optJSONObject("waiting")?.let { w ->
                    val items = w.optJSONArray("items")
                    PanelWaiting(
                        title = w.optString("title"),
                        toggle = w.optString("toggle"),
                        count = w.optIntOrNull("count"),
                        open = w.optBoolean("open"),
                        items = buildList {
                            for (i in 0 until (items?.length() ?: 0)) {
                                val t = items!!.optJSONObject(i) ?: continue
                                val lines = t.optJSONArray("lines")
                                add(
                                    WaitingTable(
                                        key = t.optString("key"),
                                        lines = List(lines?.length() ?: 0) { lines!!.optString(it) },
                                        join = t.optString("join"),
                                    )
                                )
                            }
                        },
                        native = w.optBoolean("native"),
                    )
                },
                menu = o.optJSONObject("menu")?.let { m ->
                    val items = m.optJSONArray("items")
                    PanelMenu(
                        part = m.optString("part"),
                        found = m.optBoolean("found"),
                        items = buildList {
                            for (i in 0 until (items?.length() ?: 0)) {
                                val item = items!!.optJSONObject(i) ?: continue
                                add(PanelMenuItem(item.optString("label"), item.optBoolean("selected"), item.optBoolean("disabled")))
                            }
                        },
                        native = m.optBoolean("native"),
                    )
                },
                last = o.optJSONObject("last")?.let {
                    PanelResult(
                        it.optString("command"), it.optString("part"), it.optString("outcome"), it.optBool("changed"),
                        seq = (it.opt("seq") as? Number)?.toInt() ?: -1,
                    )
                },
            )
        }

        private fun button(o: JSONObject?): PanelButton? =
            o?.let { PanelButton(it.optString("label"), it.optBoolean("disabled"), it.optBoolean("native")) }

        private fun select(o: JSONObject?): PanelSelect? =
            o?.let { PanelSelect(it.optString("label"), it.optBoolean("open"), it.optBoolean("native")) }

        /** A true or false the bridge may also send as null for "cannot be told". */
        private fun JSONObject.optBool(key: String): Boolean? = when (val v = opt(key)) {
            is Boolean -> v
            else -> null
        }

        private fun JSONObject.optIntOrNull(key: String): Int? = when (val v = opt(key)) {
            is Number -> v.toInt().takeIf { it >= 0 }
            else -> null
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
     * that is loaded now. Only a read the bridge calls ready replaces it (see [TableRead]), so a
     * page that is still drawing its list never empties it. [tablesKnown] is true once any list
     * was taken since the app started, an empty one included; it is not reset by a page load.
     */
    var tables by mutableStateOf<List<TableItem>>(emptyList())
    var tablesFresh by mutableStateOf(false)
    var tablesKnown by mutableStateOf(false)

    /** The games catalogue; every signed-in page holds it, so it is kept once read. */
    var games by mutableStateOf<List<GameInfo>>(emptyList())

    /** The site's own pop-up messages showing in the page right now. */
    var toasts by mutableStateOf<List<SiteToast>>(emptyList())

    /** The site's page for one game as the bridge reads it; null on any other page. */
    var panel by mutableStateOf<GamePanel?>(null)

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

    /** The user's switches for what the app's own screens show (More → Display). */
    var display by mutableStateOf(DisplaySettings())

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
        panel = null
    }
}
