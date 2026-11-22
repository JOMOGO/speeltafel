package app.speeltafel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayTest {
    @Test
    fun playersOnTableCardsAreShownByDefault() {
        assertTrue(DisplayOption.TablePlayers.default)
        assertTrue(DisplaySettings()[DisplayOption.TablePlayers])
    }

    @Test
    fun nothingStoredGivesEveryDefault() {
        val settings = DisplaySettings.read { null }
        for (option in DisplayOption.entries) assertEquals(option.name, option.default, settings[option])
        assertEquals(DisplaySettings(), settings)
    }

    @Test
    fun storedValueWins() {
        val settings = DisplaySettings.read { key -> if (key == DisplayOption.TablePlayers.key) false else null }
        assertFalse(settings[DisplayOption.TablePlayers])
        assertNotEquals(DisplaySettings(), settings)
    }

    @Test
    fun readAsksForTheOptionsOwnKeys() {
        val asked = mutableListOf<String>()
        DisplaySettings.read { asked += it; null }
        assertEquals(DisplayOption.entries.map { it.key }, asked)
    }

    @Test
    fun changingOneLeavesTheRest() {
        val before = DisplaySettings()
        for (option in DisplayOption.entries) {
            val after = before.with(option, !option.default)
            assertEquals(!option.default, after[option])
            for (other in DisplayOption.entries - option) assertEquals(other.name, before[other], after[other])
            // The original is not changed.
            assertEquals(option.default, before[option])
            // And back again.
            assertEquals(before, after.with(option, option.default))
        }
    }

    @Test
    fun keysAreUniqueAndKeptApartFromOtherSettings() {
        val keys = DisplayOption.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        for (key in keys) assertTrue(key, key.startsWith("display_") && key.length > "display_".length)
    }

    @Test
    fun everySwitchHasItsOwnTexts() {
        val texts = DisplayOption.entries.flatMap { listOf(it.title, it.hint) }
        assertEquals(texts.size, texts.toSet().size)
        for (text in texts) assertNotEquals(0, text)
    }
}
