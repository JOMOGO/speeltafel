package app.speeltafel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading the bridge's report on the site's page for one game (readPanel in bridge.js). */
class GamePanelTest {
    private fun parse(json: String) = GamePanel.fromJson(JSONObject(json))!!

    /** A played game's page, in the shape the bridge sends it; the texts are made up. */
    private val quickPlay = """
        {"game":"somegame","status":"quick-play","native":true,"tags":["Tag A","","Tag B"],
         "favorite":{"native":false},"learn":null,"play":null,
         "start":{"label":"Start","disabled":false,"native":false},
         "kind":{"label":"PLAY","open":false,"native":false},
         "mode":{"label":"REAL-TIME","open":true,"native":false},
         "players":{"label":"2","taken":1,"free":1,"open":false,"native":false},
         "speed":{"segments":4,"index":2,"label":"Game speed: Normal","duration":"~32 min","any":false,
                  "native":false,"anyNative":false},
         "options":{"open":true,"more":true,"native":false,"items":[
            {"key":"opt:0","kind":"choice","group":"Setup","label":"Random board","description":"Each player ...",
             "checked":null,"any":true,"open":false,"native":false,"anyNative":false},
            {"key":"opt:1","kind":"choice","group":"Edition","label":"2019 edition","description":"",
             "checked":true,"any":true,"open":false,"native":false,"anyNative":false},
            {"key":"opt:2","kind":"bool","group":"","label":"Confirmed moves","description":"",
             "checked":true,"any":false,"open":false,"native":false,"anyNative":false}]},
         "waiting":{"title":"Expected waiting time: a few seconds","toggle":"Show 3 tables waiting for players",
                    "count":3,"open":false,"items":[],"native":false},
         "menu":{"part":"mode","found":true,"native":false,"items":[
            {"label":"REAL-TIME","selected":true,"disabled":false},
            {"label":"TURN-BASED","selected":false,"disabled":false}]},
         "last":{"command":"panelMenu","part":"mode","outcome":"pressed","changed":null}}
    """.trimIndent()

    @Test
    fun quickPlayPageWithEveryPart() {
        val p = parse(quickPlay)
        assertEquals("somegame", p.game)
        assertEquals(PanelStatus.QuickPlay, p.status)
        assertTrue(p.usable)
        assertEquals(listOf("Tag A", "Tag B"), p.tags)
        assertTrue(p.favorite)
        assertFalse(p.favoriteNative)
        assertNull(p.learn)
        assertNull(p.play)
        assertEquals(PanelButton("Start", disabled = false, native = false), p.start)
        assertEquals("PLAY", p.kind!!.label)
        assertTrue(p.mode!!.open)
        assertEquals(PanelPlayers("2", taken = 1, free = 1, open = false, native = false), p.players)

        val s = p.speed!!
        assertEquals(4, s.segments)
        assertEquals(2, s.index)
        assertEquals(false, s.any)
        assertEquals("~32 min", s.duration)

        val o = p.options!!
        assertTrue(o.open)
        assertTrue(o.more)
        assertEquals(3, o.items.size)
        assertEquals(OptionKind.Choice, o.items[0].kind)
        assertEquals("Setup", o.items[0].group)
        // A checkbox state only means something for an on/off option.
        assertNull(o.items[1].checked)
        assertEquals(OptionKind.Bool, o.items[2].kind)
        assertEquals(true, o.items[2].checked)
        assertEquals(false, o.items[2].any)

        val w = p.waiting!!
        assertEquals(3, w.count)
        assertFalse(w.open)
        assertTrue(w.items.isEmpty())

        val m = p.menu!!
        assertEquals("mode", m.part)
        assertTrue(m.found)
        assertEquals(0, m.indexOf("REAL-TIME"))
        assertEquals(1, m.indexOf("TURN-BASED"))
        assertEquals(-1, m.indexOf("real-time"))
        assertEquals(-1, m.indexOf(""))

        assertEquals(PanelResult("panelMenu", "mode", "pressed", null), p.last)
    }

    @Test
    fun initialPageHasOnlyLearnAndPlay() {
        val p = parse(
            """{"game":"other","status":"initial","native":true,"tags":[],"favorite":null,
                "learn":{"label":"Learn","disabled":false,"native":false},
                "play":{"label":"Play","disabled":false,"native":false},
                "start":null,"kind":null,"mode":null,"players":null,"speed":null,"options":null,
                "waiting":null,"menu":null,"last":null}"""
        )
        assertEquals(PanelStatus.Initial, p.status)
        assertTrue(p.usable)
        assertEquals("Learn", p.learn!!.label)
        assertEquals("Play", p.play!!.label)
        assertFalse(p.favorite)
        assertNull(p.start)
        assertNull(p.kind)
        assertNull(p.players)
        assertNull(p.speed)
        assertNull(p.options)
        assertNull(p.waiting)
        assertNull(p.menu)
        assertNull(p.last)
    }

    @Test
    fun unknownOrMissingStateIsNotUsable() {
        val other = parse("""{"game":"x","status":"other","native":false}""")
        assertEquals(PanelStatus.Other, other.status)
        assertFalse(other.usable)
        // Even a state the shell knows is not drawn natively when the bridge says the page is not.
        assertFalse(parse("""{"game":"x","status":"quick-play","native":false}""").usable)
        // A native page in a state the bridge does not name is not drawn either.
        assertFalse(parse("""{"game":"x","status":"searching","native":true}""").usable)
        val none = parse("""{"game":"x","status":"","native":false}""")
        assertEquals(PanelStatus.None, none.status)
        assertFalse(none.usable)
        assertNull(GamePanel.fromJson(null))
    }

    @Test
    fun missingFieldsGiveSafeDefaults() {
        val p = parse("""{}""")
        assertEquals("", p.game)
        assertEquals(PanelStatus.None, p.status)
        assertFalse(p.native)
        assertTrue(p.tags.isEmpty())
        assertFalse(p.favorite)

        val q = parse(
            """{"status":"quick-play","native":true,
                "speed":{"segments":3,"index":7},
                "players":{"taken":-1},
                "options":{"items":[{"kind":"slider"},{"kind":"bool"},null]},
                "waiting":{"count":null,"items":[{"key":"join:0"}]},
                "menu":{"part":"players","items":[{}]},
                "last":{"outcome":"stale","changed":true}}"""
        )
        // A handle off the bar, a missing switch: "cannot be told", not a guess.
        assertEquals(-1, q.speed!!.index)
        assertNull(q.speed!!.any)
        assertEquals("", q.speed!!.label)
        assertEquals(0, q.players!!.taken)
        assertEquals(listOf(OptionKind.Unknown, OptionKind.Bool), q.options!!.items.map { it.kind })
        assertNull(q.options!!.items[1].checked)
        assertNull(q.options!!.items[1].any)
        assertFalse(q.options!!.open)
        assertNull(q.waiting!!.count)
        assertEquals(WaitingTable("join:0", emptyList(), ""), q.waiting!!.items.single())
        assertFalse(q.menu!!.found)
        assertEquals(PanelMenuItem("", selected = false, disabled = false), q.menu!!.items.single())
        assertEquals(true, q.last!!.changed)
        assertEquals("", q.last!!.command)
    }

    @Test
    fun negativeOrOddCountsAreNotTrusted() {
        val p = parse("""{"waiting":{"count":-4},"speed":{"segments":-2,"index":0}}""")
        assertNull(p.waiting!!.count)
        assertEquals(0, p.speed!!.segments)
        assertEquals(-1, p.speed!!.index)
        // A state given as text is not a state.
        assertNull(parse("""{"speed":{"segments":4,"index":1,"any":"true"}}""").speed!!.any)
    }

    @Test
    fun catalogueEntryWithNewFields() {
        val games = GameInfo.listFromJson(
            JSONArray(
                """[{"n":"somegame","t":"Some Game","lo":2,"hi":4,"pn":[2,3,4],"tu":1,"dn":2,"pa":3,
                     "rt":"1","tb":"0","w":63.5,"tg":[12,"x",30]},
                    {"n":"older","t":"Older"}]"""
            )
        )
        val g = games[0]
        assertEquals(listOf(2, 3, 4), g.playerCounts)
        assertTrue(g.hasTutorial)
        assertEquals(2, g.defaultPlayers)
        assertEquals(3, g.advisedPlayers)
        assertEquals("1", g.realtime)
        assertEquals("0", g.turnBased)
        assertEquals(63.5, g.weight, 0.0)
        assertEquals(listOf(12, 30), g.tags)

        // A report from before these fields existed still reads, with neutral values.
        val h = games[1]
        assertTrue(h.playerCounts.isEmpty())
        assertFalse(h.hasTutorial)
        assertEquals(0, h.defaultPlayers)
        assertEquals("", h.realtime)
        assertEquals(-1.0, h.weight, 0.0)
        assertTrue(h.tags.isEmpty())
    }
}
