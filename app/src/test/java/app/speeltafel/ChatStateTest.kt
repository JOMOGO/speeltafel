package app.speeltafel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatStateTest {
    private fun parse(json: String) = ChatState.fromJson(JSONObject(json))

    @Test
    fun phoneLayoutWithBothWindows() {
        val c = parse("""{"chat":true,"chatOpen":true,"unread":0,"log":true,"logMode":"window","logOpen":false}""")
        assertTrue(c.chat)
        assertTrue(c.chatOpen)
        assertEquals(LogMode.Window, c.logMode)
        assertTrue(c.log)
        assertFalse(c.logOpen)
        assertTrue(c.anyOpen)
    }

    @Test
    fun desktopLayoutLogIsAColumn() {
        val c = parse("""{"chat":true,"chatOpen":false,"unread":3,"log":true,"logMode":"column","logOpen":true}""")
        assertEquals(LogMode.Column, c.logMode)
        assertTrue(c.logOpen)
        assertEquals(3, c.unread)
    }

    @Test
    fun nothingFoundMeansNoButtonsAndNothingOpen() {
        val c = parse("""{"chat":false,"chatOpen":true,"unread":5,"log":false,"logMode":"","logOpen":true}""")
        assertFalse(c.chat)
        assertFalse(c.chatOpen)
        assertEquals(0, c.unread)
        assertFalse(c.log)
        assertFalse(c.logOpen)
        assertFalse(c.anyOpen)
    }

    @Test
    fun missingOrUnknownPartsAreNone() {
        assertEquals(ChatState.None, ChatState.fromJson(null))
        assertEquals(LogMode.None, parse("""{"logMode":"sidebar","logOpen":true}""").logMode)
        assertEquals(0, parse("""{"chat":true,"unread":-2}""").unread)
    }

    @Test
    fun gameWithoutChatPart() {
        val g = GameState.fromJson(JSONObject("""{"gameName":"x","players":[]}"""))
        assertEquals(ChatState.None, g.chat)
        val h = GameState.fromJson(JSONObject("""{"gameName":"x","chat":{"chat":true,"logMode":"window"}}"""))
        assertTrue(h.chat.chat)
        assertTrue(h.chat.log)
    }
}
