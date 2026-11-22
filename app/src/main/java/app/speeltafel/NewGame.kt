package app.speeltafel

/*
 * The logic of the new-game screen (ui/NewGameScreen.kt), kept free of Compose so it can be
 * tested on its own.
 *
 * Nobody has seen the site's menus, switches and speed bar answer a tap passed on by a script.
 * So the screen tries every part itself and checks the bridge's next report: a part that did
 * what was asked shows its new value; a part that did not is handed to the page itself, and
 * stays "change it on the page" for as long as this page is open.
 */

/** What the app shows for the site's page of one game. */
enum class PanelView {
    /** The page has not said yet what it is: the catalogue's header with a spinner. */
    Loading,

    /** The app's own new-game screen. */
    Native,

    /** The page itself, as before there was a screen for it. */
    Page,
}

/**
 * Which view the page of [game] gets. The app's own screen as soon as the bridge reports the
 * page in a state it knows, for the game that was opened; the page itself when the page is in a
 * state the app does not know, or when nothing usable came within the wait ([waitedOut]).
 */
fun panelView(panel: GamePanel?, game: String, waitedOut: Boolean): PanelView = when {
    panel != null && panel.usable && panel.game == game -> PanelView.Native
    panel != null && panel.status == PanelStatus.Other -> PanelView.Page
    waitedOut -> PanelView.Page
    else -> PanelView.Loading
}

/** The kinds of command the new-game screen sends, each with its own way of checking the answer. */
enum class PanelAction { OpenMenu, CloseMenu, Pick, Toggle, Speed, Section, Press }

/**
 * A command on its way. [before] is the part's value when it was sent (see [partValue]); for a
 * pick, [selectedAlready] says the choice was the one already chosen, so no change is expected.
 */
data class PanelCommand(
    val seq: Int,
    val action: PanelAction,
    val part: String,
    val before: String?,
    val selectedAlready: Boolean = false,
)

enum class Verdict {
    /** No answer yet. */
    Waiting,

    /** The page did what was asked. */
    Done,

    /** The menu opened and its choices could be read: show them. */
    MenuReady,

    /** It did not work, or cannot be told: show the page on this part. */
    Reveal,
}

object PanelTiming {
    /** How long a menu, switch or the speed bar gets to answer. */
    const val STEP_MS = 2_000L

    /** A press: the bridge says after 3 s whether the page went anywhere. */
    const val PRESS_MS = 5_000L
}

/** Every answer of the bridge except "pressed" means the command did not do what was asked. */
private val SUCCESS_OUTCOMES = setOf("pressed")

/**
 * The value of [part] on the page, as text to compare before and after a command; null when the
 * part is not on the page or its state cannot be told. [favorite] is the catalogue's flag, the only
 * way the app learns whether the game is a favourite.
 */
fun partValue(panel: GamePanel?, part: String, favorite: Boolean?): String? {
    if (part == "favorite") return favorite?.toString()
    if (panel == null) return null
    val option = Regex("""^opt:(\d+)(:any)?$""").find(part)
    if (option != null) {
        val item = panel.options?.items?.firstOrNull { it.key == "opt:" + option.groupValues[1] } ?: return null
        return if (option.groupValues[2].isNotEmpty()) item.any?.toString() else item.label + "|" + item.checked
    }
    return when (part) {
        "kind" -> panel.kind?.label
        "mode" -> panel.mode?.label
        "players" -> panel.players?.label
        "speed" -> panel.speed?.index?.takeIf { it >= 0 }?.toString()
        "speedAny" -> panel.speed?.any?.toString()
        "tables" -> panel.waiting?.open?.toString()
        "options" -> panel.options?.open?.toString()
        else -> null
    }
}

/**
 * The text of [part] as the bridge read it, which a command carries so the bridge can check the
 * part is still what the user saw; "" for parts the bridge does not check by text.
 */
fun partLabel(panel: GamePanel?, part: String): String {
    if (panel == null) return ""
    val option = Regex("""^opt:(\d+)""").find(part)
    if (option != null) return panel.options?.items?.firstOrNull { it.key == "opt:" + option.groupValues[1] }?.label.orEmpty()
    return when (part) {
        "kind" -> panel.kind?.label
        "mode" -> panel.mode?.label
        "players" -> panel.players?.label
        "speed", "speedAny" -> panel.speed?.label
        else -> null
    }.orEmpty()
}

/**
 * What became of [cmd], [elapsedMs] after it was sent, judged from the latest report [panel] and
 * the part's value now ([now], see [partValue]).
 */
fun judge(cmd: PanelCommand, panel: GamePanel?, now: String?, elapsedMs: Long): Verdict {
    val last = panel?.last?.takeIf { it.seq == cmd.seq }
    // Closing a menu the bridge sees closed already is what was asked.
    if (cmd.action == PanelAction.CloseMenu && last?.outcome == "nothing" && panel?.menu?.part != cmd.part) return Verdict.Done
    if (last != null && last.outcome !in SUCCESS_OUTCOMES) return Verdict.Reveal
    val timedOut = elapsedMs >= if (cmd.action == PanelAction.Press) PanelTiming.PRESS_MS else PanelTiming.STEP_MS
    return when (cmd.action) {
        PanelAction.Press -> when {
            // The page went elsewhere or into a state of its own: the app follows the page.
            panel == null || !panel.usable -> Verdict.Done
            last?.changed == true -> Verdict.Done
            // The favourite button goes nowhere; the catalogue may say it changed sooner.
            cmd.part == "favorite" && now != null && now != cmd.before -> Verdict.Done
            last?.changed == false -> Verdict.Reveal
            timedOut -> Verdict.Reveal
            else -> Verdict.Waiting
        }
        PanelAction.OpenMenu -> {
            val menu = panel?.menu?.takeIf { it.part == cmd.part }
            when {
                menu != null && menu.found && menu.items.any { it.label.isNotBlank() } -> Verdict.MenuReady
                timedOut -> Verdict.Reveal
                else -> Verdict.Waiting
            }
        }
        PanelAction.CloseMenu -> when {
            last != null && panel?.menu?.part != cmd.part -> Verdict.Done
            timedOut -> Verdict.Reveal
            else -> Verdict.Waiting
        }
        PanelAction.Pick -> when {
            last != null && panel?.menu?.part != cmd.part && (cmd.selectedAlready || (now != null && now != cmd.before)) ->
                Verdict.Done
            timedOut -> Verdict.Reveal
            else -> Verdict.Waiting
        }
        PanelAction.Toggle, PanelAction.Speed, PanelAction.Section -> when {
            last != null && now != null && now != cmd.before -> Verdict.Done
            timedOut -> Verdict.Reveal
            else -> Verdict.Waiting
        }
    }
}

/** Where the new-game screen is: its own overview, or the page for one part, or the page for reference. */
enum class NewGameView { Overview, PagePart, About }

/**
 * The state of the new-game screen for one page. [manual] are the parts handed to the page: they
 * stay a row "change it on the page" until the page is left. [sheet] is the part whose menu is
 * shown as the app's own list. While [pending] is set every control waits.
 */
data class NewGameFlow(
    val view: NewGameView = NewGameView.Overview,
    val part: String = "",
    val manual: Set<String> = emptySet(),
    val pending: PanelCommand? = null,
    val sheet: String? = null,
) {
    val busy: Boolean get() = pending != null

    /** True when [part] is operated on the page itself rather than by the app. */
    fun viaPage(part: String): Boolean = part in manual

    /** [cmd] is sent; nothing else is until it is judged. */
    fun send(cmd: PanelCommand): NewGameFlow = copy(pending = cmd)

    /** The verdict on [cmd]. Ignored when another command is pending by now. */
    fun judged(cmd: PanelCommand, verdict: Verdict): NewGameFlow {
        if (pending != cmd || verdict == Verdict.Waiting) return this
        return when (verdict) {
            Verdict.Waiting -> this
            Verdict.MenuReady -> copy(pending = null, sheet = cmd.part)
            Verdict.Done -> copy(
                pending = null,
                sheet = if (cmd.action == PanelAction.Pick || cmd.action == PanelAction.CloseMenu) null else sheet,
            )
            Verdict.Reveal -> reveal(cmd.part).copy(pending = null)
        }
    }

    /** Shows the page on [part] and leaves that part to the page from now on. */
    fun reveal(part: String): NewGameFlow =
        copy(view = NewGameView.PagePart, part = part, manual = manual + part, sheet = null)

    /** Shows the page for reference ("more about this game"). */
    fun about(): NewGameFlow = copy(view = NewGameView.About, part = "info", sheet = null)

    /** Back from the page to the app's own overview. */
    fun overview(): NewGameFlow = copy(view = NewGameView.Overview, part = "")
}
