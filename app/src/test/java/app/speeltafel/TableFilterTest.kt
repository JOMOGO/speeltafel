package app.speeltafel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TableFilterTest {
    private fun table(id: String, game: String, myTurn: Boolean = false) =
        TableItem(id, "", game, emptyList(), "", myTurn, "", emptyList(), "play")

    @Test
    fun noFilterWithOneGame() {
        val tables = listOf(table("1", "Azul"), table("2", "Azul"), table("3", ""))
        val f = TableFilter.of(tables, "")
        assertTrue(f.options.isEmpty())
        assertEquals("", f.selected)
        assertEquals(tables, f.shown)
    }

    @Test
    fun noFilterWithoutTables() {
        val f = TableFilter.of(emptyList(), "Azul")
        assertTrue(f.options.isEmpty())
        assertEquals("", f.selected)
        assertTrue(f.shown.isEmpty())
    }

    @Test
    fun countsPerGameOrderedByName() {
        val tables = listOf(
            table("1", "carcassonne"),
            table("2", "Azul"),
            table("3", "Carcassonne"),
            table("4", "Azul"),
            table("5", "Azul"),
            table("6", "Barrage"),
        )
        val f = TableFilter.of(tables, "")
        assertEquals(
            listOf(
                GameCount("Azul", 3),
                GameCount("Barrage", 1),
                GameCount("Carcassonne", 1),
                GameCount("carcassonne", 1),
            ),
            f.options,
        )
        assertEquals(tables, f.shown)
    }

    @Test
    fun emptyNameHasNoChoiceAndShowsUnderAllOnly() {
        val tables = listOf(table("1", "Azul"), table("2", " "), table("3", "Barrage"), table("4", ""))
        val all = TableFilter.of(tables, "")
        assertEquals(listOf(GameCount("Azul", 1), GameCount("Barrage", 1)), all.options)
        assertEquals(4, all.shown.size)
        assertEquals(listOf("1"), TableFilter.of(tables, "Azul").shown.map { it.id })
        // An empty name is not a choice.
        assertEquals("", TableFilter.of(tables, " ").selected)
        assertEquals(4, TableFilter.of(tables, " ").shown.size)
    }

    @Test
    fun choiceKeepsOrderAndTurnSplit() {
        val tables = listOf(
            table("1", "Azul", myTurn = true),
            table("2", "Barrage", myTurn = true),
            table("3", "Azul"),
            table("4", "Azul", myTurn = true),
        )
        val f = TableFilter.of(tables, "Azul")
        assertEquals("Azul", f.selected)
        assertEquals(listOf("1", "3", "4"), f.shown.map { it.id })
        assertEquals(listOf("1", "4"), f.shown.filter { it.myTurn }.map { it.id })
    }

    @Test
    fun nameMatchesTrimmed() {
        val tables = listOf(table("1", " Azul "), table("2", "Azul"), table("3", "Barrage"))
        val f = TableFilter.of(tables, "Azul")
        assertEquals(GameCount("Azul", 2), f.options.first())
        assertEquals(listOf("1", "2"), f.shown.map { it.id })
    }

    @Test
    fun choiceThatIsGoneFallsBackToAll() {
        val tables = listOf(table("1", "Azul"), table("2", "Barrage"))
        val f = TableFilter.of(tables, "Carcassonne")
        assertEquals("", f.selected)
        assertEquals(tables, f.shown)
    }

    @Test
    fun choiceFallsBackToAllWhenOnlyOneGameIsLeft() {
        val tables = listOf(table("1", "Azul"), table("2", ""))
        val f = TableFilter.of(tables, "Azul")
        assertTrue(f.options.isEmpty())
        assertEquals("", f.selected)
        assertEquals(tables, f.shown)
    }
}
