package app.speeltafel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which part of a table the page shows (board, player panels, log column), as the bridge reports
 * it, what a tap on the avatars, Chat or Log asks for (one open at a time, in the desktop layout
 * and in the phone layout), and what back does.
 */
class TableViewTest {
    private val players = """[{"id":"1","name":"a"},{"id":"2","name":"b"}]"""

    private fun game(layout: String, view: String?, chat: String = "null"): GameState {
        val viewPart = if (view == null) "" else ""","view":"$view""""
        return GameState.fromJson(JSONObject("""{"gameName":"x","$layout":true,"players":$players,"chat":$chat$viewPart}"""))
    }

    private val desktopChat = """{"chat":true,"chatOpen":false,"log":true,"logMode":"column","logOpen":false}"""
    private val desktopLogShown = """{"chat":true,"chatOpen":false,"log":true,"logMode":"column","logOpen":true}"""
    private val phoneChat = """{"chat":true,"chatOpen":false,"log":true,"logMode":"window","logOpen":false}"""

    @Test
    fun viewFromTheBridge() {
        assertEquals(TableView.Board, TableView.fromBridge("board"))
        assertEquals(TableView.Panels, TableView.fromBridge("panels"))
        assertEquals(TableView.Log, TableView.fromBridge("log"))
        assertEquals(TableView.Board, TableView.fromBridge(""))
        assertEquals(TableView.Board, TableView.fromBridge("sidebar"))
    }

    @Test
    fun aReportWithoutViewShowsTheBoard() {
        val g = game("desktop", view = null)
        assertEquals(TableView.Board, g.view)
        assertFalse(g.panelsOpen)
        assertEquals(TableBack.Leave, g.backStep())
    }

    @Test
    fun avatarsToggleThePanelsInBothLayouts() {
        for (layout in listOf("mobile", "desktop")) {
            val board = game(layout, "board")
            assertTrue(layout, board.panelsToggle)
            assertEquals(layout, listOf(TableStep.ShowPanels), board.stepsForPanels())
            val panels = game(layout, "panels")
            assertTrue(layout, panels.panelsOpen)
            assertEquals(layout, listOf(TableStep.ShowBoard), panels.stepsForPanels())
        }
    }

    @Test
    fun fromTheLogColumnTheAvatarsShowThePanels() {
        val g = game("desktop", "log", desktopLogShown)
        assertFalse(g.panelsOpen)
        assertTrue(g.chat.logOpen)
        // The panels replace the log column by themselves.
        assertEquals(listOf(TableStep.ShowPanels), g.stepsForPanels())
    }

    @Test
    fun fromThePanelsLogShowsTheLogColumn() {
        assertEquals(listOf(TableStep.OpenLog), game("desktop", "panels", desktopChat).stepsForLog())
        assertEquals(listOf(TableStep.CloseLog), game("desktop", "log", desktopLogShown).stepsForLog())
    }

    @Test
    fun oneOpenAtATime() {
        val chatOpen = """{"chat":true,"chatOpen":true,"log":true,"logMode":"column","logOpen":false}"""
        // The chat window would cover the log or the panels: it is closed first.
        assertEquals(listOf(TableStep.CloseChat, TableStep.OpenLog), game("desktop", "board", chatOpen).stepsForLog())
        assertEquals(listOf(TableStep.CloseChat, TableStep.ShowPanels), game("desktop", "board", chatOpen).stepsForPanels())
        assertEquals(listOf(TableStep.CloseChat), game("desktop", "board", chatOpen).stepsForChat())
        // Chat from the log column or the panels shows the board under the chat window.
        assertEquals(listOf(TableStep.ShowBoard, TableStep.OpenChat), game("desktop", "log", desktopLogShown).stepsForChat())
        assertEquals(listOf(TableStep.ShowBoard, TableStep.OpenChat), game("desktop", "panels", desktopChat).stepsForChat())
        assertEquals(listOf(TableStep.OpenChat), game("desktop", "board", desktopChat).stepsForChat())
    }

    @Test
    fun oneOpenAtATimeWithALogWindowInTheDesktopLayout() {
        // A desktop layout that offers the log as a window after all.
        val logOpen = """{"chat":true,"chatOpen":false,"log":true,"logMode":"window","logOpen":true}"""
        val logClosed = """{"chat":true,"chatOpen":false,"log":true,"logMode":"window","logOpen":false}"""
        assertEquals(listOf(TableStep.CloseLog, TableStep.OpenChat), game("desktop", "board", logOpen).stepsForChat())
        assertEquals(listOf(TableStep.CloseLog, TableStep.ShowPanels), game("desktop", "board", logOpen).stepsForPanels())
        assertEquals(listOf(TableStep.ShowBoard, TableStep.OpenLog), game("desktop", "panels", logClosed).stepsForLog())
        assertEquals(listOf(TableStep.CloseLog), game("desktop", "board", logOpen).stepsForLog())
    }

    @Test
    fun oneOpenAtATimeInThePhoneLayout() {
        val chatOpen = """{"chat":true,"chatOpen":true,"log":true,"logMode":"window","logOpen":false}"""
        val logOpen = """{"chat":true,"chatOpen":false,"log":true,"logMode":"window","logOpen":true}"""
        // Chat and log are both windows of the site; whatever else is open is closed first.
        assertEquals(listOf(TableStep.ShowBoard, TableStep.OpenChat), game("mobile", "panels", phoneChat).stepsForChat())
        assertEquals(listOf(TableStep.CloseLog, TableStep.OpenChat), game("mobile", "board", logOpen).stepsForChat())
        assertEquals(listOf(TableStep.ShowBoard, TableStep.OpenLog), game("mobile", "panels", phoneChat).stepsForLog())
        assertEquals(listOf(TableStep.CloseChat, TableStep.OpenLog), game("mobile", "board", chatOpen).stepsForLog())
        assertEquals(listOf(TableStep.CloseChat, TableStep.ShowPanels), game("mobile", "board", chatOpen).stepsForPanels())
        assertEquals(listOf(TableStep.CloseLog, TableStep.ShowPanels), game("mobile", "board", logOpen).stepsForPanels())
        // From the board with nothing open, only that one opens; an open one only closes.
        assertEquals(listOf(TableStep.OpenChat), game("mobile", "board", phoneChat).stepsForChat())
        assertEquals(listOf(TableStep.OpenLog), game("mobile", "board", phoneChat).stepsForLog())
        assertEquals(listOf(TableStep.CloseChat), game("mobile", "board", chatOpen).stepsForChat())
        assertEquals(listOf(TableStep.CloseLog), game("mobile", "board", logOpen).stepsForLog())
    }

    @Test
    fun backClosesTheChatOverThePanelsInThePhoneLayoutBeforeThePanels() {
        // Should the site still show the chat over the panels (opened inside the page), back
        // closes the chat first, then shows the board.
        val chatOpen = """{"chat":true,"chatOpen":true,"log":true,"logMode":"window","logOpen":false}"""
        assertEquals(TableBack.CloseChat, game("mobile", "panels", chatOpen).backStep())
        assertEquals(TableBack.ShowBoard, game("mobile", "panels", phoneChat).backStep())
    }

    @Test
    fun noToggleWithoutPlayersOrInAnUnknownLayout() {
        val none = GameState.fromJson(JSONObject("""{"gameName":"x","desktop":true,"players":[]}"""))
        assertFalse(none.panelsToggle)
        val unknown = GameState.fromJson(JSONObject("""{"gameName":"x","players":$players}"""))
        assertFalse(unknown.panelsToggle)
    }

    @Test
    fun backClosesTheChatFirst() {
        val chatOpen = """{"chat":true,"chatOpen":true,"log":true,"logMode":"column","logOpen":true}"""
        assertEquals(TableBack.CloseChat, game("desktop", "log", chatOpen).backStep())
    }

    @Test
    fun backClosesTheLogColumnThenLeaves() {
        assertEquals(TableBack.CloseLog, game("desktop", "log", desktopLogShown).backStep())
        assertEquals(TableBack.Leave, game("desktop", "board", desktopChat).backStep())
    }

    @Test
    fun backClosesTheLogWindowInThePhoneLayout() {
        val logOpen = """{"chat":true,"chatOpen":false,"log":true,"logMode":"window","logOpen":true}"""
        assertEquals(TableBack.CloseLog, game("mobile", "board", logOpen).backStep())
    }

    @Test
    fun backFromThePanelsShowsTheBoard() {
        assertEquals(TableBack.ShowBoard, game("desktop", "panels", desktopChat).backStep())
        assertEquals(TableBack.ShowBoard, game("mobile", "panels", phoneChat).backStep())
    }

    @Test
    fun aLogViewTheBridgeDoesNotCallOpenStillGoesBackToTheBoard() {
        // Should the report ever say "log" without the log open, back still shows the board
        // before it leaves the table.
        assertEquals(TableBack.ShowBoard, game("desktop", "log", desktopChat).backStep())
    }
}
