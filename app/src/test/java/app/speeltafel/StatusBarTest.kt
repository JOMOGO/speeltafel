package app.speeltafel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBarTest {
    private fun action(id: String, help: Boolean = false, glyph: String = "") =
        BarAction(id, "label", disabled = false, tone = ActionTone.Secondary, glyph = glyph, help = help)

    private fun bar(
        vararg actions: BarAction,
        next: String = "",
        nextLabel: String = "",
        busy: String = "",
        kind: NextKind = NextKind.Unknown,
    ) = StatusBar("title", actions.toList(), next, nextLabel, busy, native = true, nextKind = kind)

    @Test
    fun foldsWhenOnlySiteHelpWhileWaiting() {
        assertTrue(bar(action("not_playing_help", help = true), next = "gotonext").onlySiteHelp(myTurn = false))
        assertTrue(bar(next = "gotonext").onlySiteHelp(myTurn = false))
    }

    @Test
    fun neverFoldsOnOwnTurn() {
        assertFalse(bar(action("not_playing_help", help = true)).onlySiteHelp(myTurn = true))
    }

    @Test
    fun neverFoldsGameButtonsOrUndo() {
        assertFalse(bar(action("not_playing_help", help = true), action("pass")).onlySiteHelp(myTurn = false))
        assertFalse(bar(action("undo_button", glyph = "undo")).onlySiteHelp(myTurn = false))
    }

    @Test
    fun nothingToFoldOrBusy() {
        assertFalse(bar().onlySiteHelp(myTurn = false))
        assertFalse(bar(action("ai_not_playing", help = true), busy = "...").onlySiteHelp(myTurn = false))
    }

    @Test
    fun foldsWithLabelledNextTable() {
        assertTrue(bar(next = "gotonext", nextLabel = "Next table").onlySiteHelp(myTurn = false))
    }

    @Test
    fun nextTableStaysAsArrowWhileFolded() {
        val icon = bar(next = "gotonext")
        val labelled = bar(next = "gotonext", nextLabel = "Next table")
        assertTrue(icon.nextAsArrow(folded = true))
        assertTrue(labelled.nextAsArrow(folded = true))
        assertFalse(icon.nextAsButton(folded = true))
        assertFalse(labelled.nextAsButton(folded = true))
    }

    @Test
    fun nextTableUnfoldedAsBefore() {
        val icon = bar(next = "gotonext")
        val labelled = bar(next = "gotonext", nextLabel = "Next table")
        assertTrue(icon.nextAsArrow(folded = false))
        assertFalse(icon.nextAsButton(folded = false))
        assertFalse(labelled.nextAsArrow(folded = false))
        assertTrue(labelled.nextAsButton(folded = false))
    }

    @Test
    fun noNextTableNoArrow() {
        val none = bar(action("not_playing_help", help = true), nextLabel = "stray text")
        for (folded in listOf(true, false)) {
            assertFalse(none.nextAsArrow(folded))
            assertFalse(none.nextAsButton(folded))
        }
    }

    @Test
    fun nextToAnotherTableAsBefore() {
        val icon = bar(next = "gotonext", kind = NextKind.Table)
        val labelled = bar(next = "gotonext", nextLabel = "Next table", kind = NextKind.Table)
        assertTrue(labelled.onlySiteHelp(myTurn = false))
        assertTrue(icon.nextAsArrow(folded = true))
        assertTrue(labelled.nextAsArrow(folded = true))
        assertFalse(labelled.nextAsButton(folded = true))
        assertTrue(icon.nextAsArrow(folded = false))
        assertFalse(labelled.nextAsArrow(folded = false))
        assertTrue(labelled.nextAsButton(folded = false))
    }

    @Test
    fun backToTheListIsNeverShown() {
        for (label in listOf("", "Back to the list")) {
            val list = bar(next = "gotonext", nextLabel = label, kind = NextKind.List)
            assertFalse(list.offersNext)
            for (folded in listOf(true, false)) {
                assertFalse(list.nextAsArrow(folded))
                assertFalse(list.nextAsButton(folded))
            }
        }
    }

    @Test
    fun backToTheListAloneIsJustTheStatusLine() {
        // Nothing else in the bar: not foldable, so no chevron and no buttons.
        assertFalse(bar(next = "gotonext", nextLabel = "Back to the list", kind = NextKind.List).onlySiteHelp(myTurn = false))
        assertFalse(bar(next = "gotonext", kind = NextKind.List).onlySiteHelp(myTurn = false))
    }

    @Test
    fun backToTheListWithHelpStillFoldsForTheHelp() {
        val withHelp = bar(action("not_playing_help", help = true), next = "gotonext", nextLabel = "Back", kind = NextKind.List)
        assertTrue(withHelp.onlySiteHelp(myTurn = false))
        for (folded in listOf(true, false)) {
            assertFalse(withHelp.nextAsArrow(folded))
            assertFalse(withHelp.nextAsButton(folded))
        }
    }

    @Test
    fun unknownDestinationIsShown() {
        val labelled = bar(next = "gotonext", nextLabel = "Something", kind = NextKind.Unknown)
        assertTrue(labelled.offersNext)
        assertTrue(labelled.onlySiteHelp(myTurn = false))
        assertTrue(labelled.nextAsArrow(folded = true))
        assertTrue(labelled.nextAsButton(folded = false))
        assertTrue(bar(next = "gotonext").nextAsArrow(folded = false))
    }

    @Test
    fun bridgeAnswerParsing() {
        assertEquals(NextKind.Table, NextKind.fromBridge("table"))
        assertEquals(NextKind.List, NextKind.fromBridge("list"))
        assertEquals(NextKind.Unknown, NextKind.fromBridge(""))
        assertEquals(NextKind.Unknown, NextKind.fromBridge("something new"))
    }

    @Test
    fun missingKindFromBridgeIsUnknownAndShown() {
        val old = StatusBar.fromJson(JSONObject("""{"title":"t","actions":[],"next":"gotonext","nextLabel":"x","native":true}"""))
        assertEquals(NextKind.Unknown, old.nextKind)
        assertTrue(old.nextAsArrow(folded = true))
        val list = StatusBar.fromJson(JSONObject("""{"title":"t","actions":[],"next":"gotonext","nextLabel":"x","nextKind":"list","native":true}"""))
        assertEquals(NextKind.List, list.nextKind)
        assertFalse(list.nextAsArrow(folded = true))
        assertFalse(list.onlySiteHelp(myTurn = false))
    }
}
