package app.speeltafel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which list the tables screen shows and when it says "no tables": the list on screen is the last
 * one the bridge called ready, a page still drawing its list never empties it, and before any
 * list was read the screen shows a placeholder.
 */
class TablesViewTest {
    private fun table(id: String, game: String = "Azul", myTurn: Boolean = false) =
        TableItem(id, "", game, emptyList(), "", myTurn, "", emptyList(), "play")

    // ---- TablesView.of ----

    @Test
    fun coldStartShowsPlaceholderNotNoTables() {
        val v = TablesView.of(emptyList(), known = false, fresh = false, chosen = "")
        assertEquals(TablesContent.Loading, v.content)
        assertTrue(v.refreshing)
        assertFalse(v.dropChoice)
    }

    @Test
    fun keptListStaysWhileThePageIsReadAgain() {
        val tables = listOf(table("1", myTurn = true), table("2"))
        val v = TablesView.of(tables, known = true, fresh = false, chosen = "")
        assertEquals(TablesContent.List, v.content)
        assertTrue(v.refreshing)
        assertEquals(tables, v.filter.shown)
    }

    @Test
    fun freshListIsNotRefreshing() {
        val v = TablesView.of(listOf(table("1")), known = true, fresh = true, chosen = "")
        assertEquals(TablesContent.List, v.content)
        assertFalse(v.refreshing)
    }

    @Test
    fun noTablesOnlyOnceAnEmptyListWasRead() {
        val read = TablesView.of(emptyList(), known = true, fresh = true, chosen = "")
        assertEquals(TablesContent.Empty, read.content)
        assertFalse(read.refreshing)
        // Known to be empty and being read again: still "no tables", with the thin bar.
        val again = TablesView.of(emptyList(), known = true, fresh = false, chosen = "")
        assertEquals(TablesContent.Empty, again.content)
        assertTrue(again.refreshing)
    }

    @Test
    fun choiceIsKeptWhileTheListIsTheKeptOne() {
        // The kept list has no Barrage table, but it is not the page's word yet.
        val tables = listOf(table("1", "Azul"), table("2", "Carcassonne"))
        val v = TablesView.of(tables, known = true, fresh = false, chosen = "Barrage")
        assertFalse(v.dropChoice)
        assertEquals("", v.filter.selected)
        assertEquals(tables, v.filter.shown)
    }

    @Test
    fun choiceIsKeptBeforeAnyListWasRead() {
        assertFalse(TablesView.of(emptyList(), known = false, fresh = false, chosen = "Azul").dropChoice)
    }

    @Test
    fun choiceGoneFromAFreshListIsDroppedAtOnce() {
        val tables = listOf(table("1", "Azul"), table("2", "Carcassonne"))
        assertTrue(TablesView.of(tables, known = true, fresh = true, chosen = "Barrage").dropChoice)
        // No tables left at all, read from the page: dropped too.
        assertTrue(TablesView.of(emptyList(), known = true, fresh = true, chosen = "Azul").dropChoice)
    }

    @Test
    fun choiceStillThereIsKept() {
        val tables = listOf(table("1", "Azul"), table("2", "Carcassonne"), table("3", "Azul"))
        val v = TablesView.of(tables, known = true, fresh = true, chosen = "Azul")
        assertFalse(v.dropChoice)
        assertEquals("Azul", v.filter.selected)
        assertEquals(listOf("1", "3"), v.filter.shown.map { it.id })
    }

    @Test
    fun noChoiceNothingToDrop() {
        assertFalse(TablesView.of(listOf(table("1")), known = true, fresh = true, chosen = "").dropChoice)
    }

    // ---- TableRead.fromJson: what the bridge sends ----

    private fun read(ready: Boolean?, data: Int?, sections: Int, ids: List<String> = emptyList()): JSONObject {
        val tables = JSONArray()
        for (id in ids) tables.put(JSONObject().put("id", id).put("game", "Azul").put("lines", JSONArray()))
        return JSONObject().apply {
            put("cards", ids.size)
            put("sections", sections)
            data?.let { put("data", it) }
            ready?.let { put("ready", it) }
            put("tables", tables)
        }
    }

    @Test
    fun pageStillDrawingIsNotReady() {
        // Headings drawn, no cards yet, while the page's data lists two tables.
        val r = TableRead.fromJson(read(ready = false, data = 2, sections = 3))
        assertNotNull(r)
        assertFalse(r!!.ready)
        assertTrue(r.tables.isEmpty())
        assertEquals(2, r.data)
    }

    @Test
    fun readyAndEmptyIsTakenAsEmpty() {
        val r = TableRead.fromJson(read(ready = true, data = 0, sections = 2))!!
        assertTrue(r.ready)
        assertTrue(r.tables.isEmpty())
    }

    @Test
    fun readyListIsTaken() {
        val r = TableRead.fromJson(read(ready = true, data = 2, sections = 2, ids = listOf("11", "12")))!!
        assertTrue(r.ready)
        assertEquals(listOf("11", "12"), r.tables.map { it.id })
    }

    @Test
    fun withoutTheBridgesWordNothingIsReady() {
        val r = TableRead.fromJson(read(ready = null, data = null, sections = 2, ids = listOf("11")))!!
        assertFalse(r.ready)
        assertEquals(-1, r.data)
    }

    @Test
    fun noPageIsNoRead() {
        assertNull(TableRead.fromJson(null))
    }

    @Test
    fun eachTableOnceAndOnlyWithAnId() {
        // The list keys its cards by id; a key twice would be an error there.
        val r = TableRead.fromJson(read(ready = true, data = 3, sections = 1, ids = listOf("11", "", "12", "11")))!!
        assertEquals(listOf("11", "12"), r.tables.map { it.id })
    }

    @Test
    fun sameReadGivesAnEqualList() {
        // An unchanged list compares equal, so taking it again changes nothing on screen.
        val a = TableRead.fromJson(read(ready = true, data = 2, sections = 2, ids = listOf("11", "12")))!!.tables
        val b = TableRead.fromJson(read(ready = true, data = 2, sections = 2, ids = listOf("11", "12")))!!.tables
        assertEquals(a, b)
    }
}
