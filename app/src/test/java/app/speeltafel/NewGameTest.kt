package app.speeltafel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The new-game screen's logic (NewGame.kt): which view the page gets, how a command is judged
 * from the bridge's reports, and what happens after a command that did not work.
 */
class NewGameTest {
    private fun panel(json: String) = GamePanel.fromJson(JSONObject(json))!!

    /** A played game's page with every part; [extra] replaces or adds fields. */
    private fun quickPlay(extra: String = ""): GamePanel = panel(
        """{"game":"g","status":"quick-play","native":true,"tags":[],"favorite":{"native":false},
            "start":{"label":"Start","disabled":false,"native":false},
            "kind":{"label":"PLAY","open":false,"native":false},
            "mode":{"label":"REAL-TIME","open":false,"native":false},
            "players":{"label":"2","taken":1,"free":1,"open":false,"native":false},
            "speed":{"segments":4,"index":2,"label":"Normal","duration":"","any":false,"native":false,"anyNative":false},
            "options":{"open":true,"more":false,"native":false,"items":[
               {"key":"opt:0","kind":"choice","group":"Board","label":"Random","description":"","checked":null,"any":true,"open":false,"native":false,"anyNative":false},
               {"key":"opt:1","kind":"bool","group":"","label":"Confirmed","description":"","checked":true,"any":false,"open":false,"native":false,"anyNative":false}]},
            "waiting":{"title":"","toggle":"Show 3 tables","count":3,"open":false,"items":[],"native":false}
            $extra}"""
    )

    private fun last(command: String, part: String, outcome: String, seq: Int, changed: Boolean? = null) =
        ""","last":{"command":"$command","part":"$part","outcome":"$outcome","changed":${changed ?: "null"},"seq":$seq}"""

    // ---- which view ----

    @Test
    fun viewFollowsThePage() {
        val p = quickPlay()
        assertEquals(PanelView.Native, panelView(p, "g", waitedOut = false))
        // Another game's report (the page that is being left) does not count.
        assertEquals(PanelView.Loading, panelView(p, "other", waitedOut = false))
        assertEquals(PanelView.Page, panelView(p, "other", waitedOut = true))
        // Nothing yet: wait, then the page.
        assertEquals(PanelView.Loading, panelView(null, "g", waitedOut = false))
        assertEquals(PanelView.Page, panelView(null, "g", waitedOut = true))
        // A state the app does not know (searching for players, say): the page at once.
        assertEquals(PanelView.Page, panelView(panel("""{"game":"g","status":"searching","native":false}"""), "g", false))
        // A known state without its buttons yet: still loading.
        assertEquals(PanelView.Loading, panelView(panel("""{"game":"g","status":"quick-play","native":false}"""), "g", false))
        // A usable page wins over the wait having run out.
        assertEquals(PanelView.Native, panelView(p, "g", waitedOut = true))
    }

    // ---- values ----

    @Test
    fun valuesOfParts() {
        val p = quickPlay()
        assertEquals("PLAY", partValue(p, "kind", null))
        assertEquals("REAL-TIME", partValue(p, "mode", null))
        assertEquals("2", partValue(p, "players", null))
        assertEquals("2", partValue(p, "speed", null))
        assertEquals("false", partValue(p, "speedAny", null))
        assertEquals("true", partValue(p, "opt:0:any", null))
        assertEquals("Confirmed|true", partValue(p, "opt:1", null))
        assertEquals("false", partValue(p, "tables", null))
        assertEquals("true", partValue(null, "favorite", true))
        assertNull(partValue(p, "opt:9", null))
        assertNull(partValue(null, "kind", null))
        assertEquals("Random", partLabel(p, "opt:0:any"))
        assertEquals("Normal", partLabel(p, "speedAny"))
        assertEquals("", partLabel(p, "start"))
    }

    // ---- judging ----

    @Test
    fun failedAnswersShowThePage() {
        for (outcome in listOf("stale", "missing", "nothing", "unknown", "disabled", "busy", "failed")) {
            val cmd = PanelCommand(5, PanelAction.Toggle, "speedAny", "false")
            val p = quickPlay(last("panelToggle", "speedAny", outcome, 5))
            assertEquals(outcome, Verdict.Reveal, judge(cmd, p, partValue(p, "speedAny", null), 100))
        }
    }

    @Test
    fun anAnswerToAnotherCommandIsNotThisOne() {
        val cmd = PanelCommand(6, PanelAction.Toggle, "speedAny", "false")
        // An earlier failure on the same part, not yet replaced by the answer to this command.
        val p = quickPlay(last("panelToggle", "speedAny", "stale", 5))
        assertEquals(Verdict.Waiting, judge(cmd, p, "false", 100))
    }

    @Test
    fun aSwitchCountsOnlyWhenItsValueChanged() {
        val cmd = PanelCommand(7, PanelAction.Toggle, "opt:1", "Confirmed|true")
        val pressed = quickPlay(last("panelToggle", "opt:1", "pressed", 7))
        assertEquals(Verdict.Waiting, judge(cmd, pressed, "Confirmed|true", 500))
        assertEquals(Verdict.Done, judge(cmd, pressed, "Confirmed|false", 600))
        // Pressed, but nothing changed within the time: the page takes over.
        assertEquals(Verdict.Reveal, judge(cmd, pressed, "Confirmed|true", PanelTiming.STEP_MS))
        // No answer at all within the time: the same.
        assertEquals(Verdict.Reveal, judge(cmd, quickPlay(), "Confirmed|true", PanelTiming.STEP_MS + 1))
    }

    @Test
    fun aMenuOpensOnlyWithReadableChoices() {
        val cmd = PanelCommand(8, PanelAction.OpenMenu, "mode", "REAL-TIME")
        val open = quickPlay(
            last("panelMenu", "mode", "pressed", 8) +
                ""","menu":{"part":"mode","found":true,"native":false,"items":[{"label":"REAL-TIME","selected":true},{"label":"TURN-BASED"}]}"""
        )
        assertEquals(Verdict.MenuReady, judge(cmd, open, "REAL-TIME", 300))
        val notFound = quickPlay(last("panelMenu", "mode", "pressed", 8) + ""","menu":{"part":"mode","found":false,"items":[]}""")
        assertEquals(Verdict.Waiting, judge(cmd, notFound, "REAL-TIME", 300))
        assertEquals(Verdict.Reveal, judge(cmd, notFound, "REAL-TIME", PanelTiming.STEP_MS))
        val blank = quickPlay(last("panelMenu", "mode", "pressed", 8) + ""","menu":{"part":"mode","found":true,"items":[{"label":" "}]}""")
        assertEquals(Verdict.Reveal, judge(cmd, blank, "REAL-TIME", PanelTiming.STEP_MS))
    }

    @Test
    fun aPickCountsWhenTheMenuClosedWithTheNewValue() {
        val cmd = PanelCommand(9, PanelAction.Pick, "mode", "REAL-TIME")
        val stillOpen = quickPlay(
            last("panelPick", "mode", "pressed", 9) + ""","menu":{"part":"mode","found":true,"items":[{"label":"x"}]}"""
        )
        assertEquals(Verdict.Waiting, judge(cmd, stillOpen, "REAL-TIME", 300))
        val closed = quickPlay(last("panelPick", "mode", "pressed", 9))
        assertEquals(Verdict.Waiting, judge(cmd, closed, "REAL-TIME", 300))
        assertEquals(Verdict.Done, judge(cmd, closed, "TURN-BASED", 300))
        assertEquals(Verdict.Reveal, judge(cmd, closed, "REAL-TIME", PanelTiming.STEP_MS))
        // Picking the choice that was already chosen changes nothing, and that is fine.
        assertEquals(Verdict.Done, judge(cmd.copy(selectedAlready = true), closed, "REAL-TIME", 300))
    }

    @Test
    fun closingAMenu() {
        val cmd = PanelCommand(10, PanelAction.CloseMenu, "kind", "PLAY")
        assertEquals(Verdict.Done, judge(cmd, quickPlay(last("panelMenu", "kind", "pressed", 10)), "PLAY", 300))
        // Seen closed already by the bridge: what was asked.
        assertEquals(Verdict.Done, judge(cmd, quickPlay(last("panelMenu", "kind", "nothing", 10)), "PLAY", 300))
        val stuck = quickPlay(last("panelMenu", "kind", "pressed", 10) + ""","menu":{"part":"kind","found":true,"items":[]}""")
        assertEquals(Verdict.Waiting, judge(cmd, stuck, "PLAY", 300))
        assertEquals(Verdict.Reveal, judge(cmd, stuck, "PLAY", PanelTiming.STEP_MS))
    }

    @Test
    fun aPressWaitsForThePageToMove() {
        val cmd = PanelCommand(11, PanelAction.Press, "start", null)
        val pressed = quickPlay(last("panelPress", "start", "pressed", 11))
        // The bridge only knows after 3 seconds; that is not too late.
        assertEquals(Verdict.Waiting, judge(cmd, pressed, null, 3_500))
        assertEquals(Verdict.Done, judge(cmd, quickPlay(last("panelPress", "start", "pressed", 11, changed = true)), null, 3_100))
        assertEquals(Verdict.Reveal, judge(cmd, quickPlay(last("panelPress", "start", "pressed", 11, changed = false)), null, 3_100))
        assertEquals(Verdict.Reveal, judge(cmd, pressed, null, PanelTiming.PRESS_MS))
        // The page left, or went into a state of its own: the app follows the page.
        assertEquals(Verdict.Done, judge(cmd, null, null, 500))
        assertEquals(Verdict.Done, judge(cmd, panel("""{"game":"g","status":"searching","native":false}"""), null, 500))
        // A disabled or changed button is not pressed.
        assertEquals(Verdict.Reveal, judge(cmd, quickPlay(last("panelPress", "start", "stale", 11)), null, 100))
    }

    @Test
    fun theHeartCountsWhenTheCatalogueFlips() {
        val cmd = PanelCommand(12, PanelAction.Press, "favorite", "false")
        val pressed = quickPlay(last("panelPress", "favorite", "pressed", 12))
        assertEquals(Verdict.Waiting, judge(cmd, pressed, "false", 1_000))
        assertEquals(Verdict.Done, judge(cmd, pressed, "true", 1_000))
    }

    // ---- what follows ----

    @Test
    fun aFailedPartIsLeftToThePage() {
        val cmd = PanelCommand(13, PanelAction.Speed, "speed", "2")
        val flow = NewGameFlow().send(cmd)
        assertTrue(flow.busy)
        val after = flow.judged(cmd, Verdict.Reveal)
        assertFalse(after.busy)
        assertEquals(NewGameView.PagePart, after.view)
        assertEquals("speed", after.part)
        assertTrue(after.viaPage("speed"))
        assertFalse(after.viaPage("speedAny"))
        // Back to the overview: the part stays on the page.
        val back = after.overview()
        assertEquals(NewGameView.Overview, back.view)
        assertTrue(back.viaPage("speed"))
    }

    @Test
    fun aMenuThatOpenedIsShownAndClosedAfterAPick() {
        val open = PanelCommand(14, PanelAction.OpenMenu, "kind", "PLAY")
        val shown = NewGameFlow().send(open).judged(open, Verdict.MenuReady)
        assertEquals("kind", shown.sheet)
        assertFalse(shown.busy)
        val pick = PanelCommand(15, PanelAction.Pick, "kind", "PLAY")
        val picking = shown.send(pick)
        assertEquals("kind", picking.sheet) // the list stays up while the pick is checked
        val done = picking.judged(pick, Verdict.Done)
        assertNull(done.sheet)
        assertEquals(NewGameView.Overview, done.view)
        assertTrue(done.manual.isEmpty())
    }

    @Test
    fun aVerdictOnAnOldCommandChangesNothing() {
        val a = PanelCommand(16, PanelAction.Toggle, "speedAny", "false")
        val b = PanelCommand(17, PanelAction.Section, "tables", "false")
        val flow = NewGameFlow().send(b)
        assertEquals(flow, flow.judged(a, Verdict.Reveal))
        assertEquals(flow, flow.judged(b, Verdict.Waiting))
    }

    @Test
    fun aboutShowsThePageWithoutLeavingAPartToIt() {
        val about = NewGameFlow().about()
        assertEquals(NewGameView.About, about.view)
        assertTrue(about.manual.isEmpty())
        assertEquals(NewGameView.Overview, about.overview().view)
    }

    @Test
    fun theAnswerCarriesItsNumber() {
        assertEquals(11, quickPlay(last("panelPress", "start", "pressed", 11)).last!!.seq)
        assertEquals(-1, panel("""{"last":{"outcome":"pressed"}}""").last!!.seq)
    }
}
