package app.speeltafel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayTest {
    /** Settings as read from storage holding only [flags] and [texts]. */
    private fun stored(flags: Map<String, Boolean> = emptyMap(), texts: Map<String, String> = emptyMap()) =
        DisplaySettings.read(flag = { flags[it] }, text = { texts[it] })

    @Test
    fun playersOnTableCardsAreShownByDefault() {
        assertTrue(DisplayOption.TablePlayers.default)
        assertTrue(DisplaySettings()[DisplayOption.TablePlayers])
    }

    @Test
    fun nothingStoredGivesEveryDefault() {
        val settings = stored()
        for (option in DisplayOption.entries) assertEquals(option.name, option.default, settings[option])
        for (choice in DisplayChoice.entries) assertEquals(choice.name, choice.default, settings[choice])
        assertEquals(DisplaySettings(), settings)
    }

    @Test
    fun storedValueWins() {
        val settings = stored(flags = mapOf(DisplayOption.TablePlayers.key to false))
        assertFalse(settings[DisplayOption.TablePlayers])
        assertNotEquals(DisplaySettings(), settings)
    }

    @Test
    fun readAsksForTheOwnKeys() {
        val flags = mutableListOf<String>()
        val texts = mutableListOf<String>()
        DisplaySettings.read(flag = { flags += it; null }, text = { texts += it; null })
        assertEquals(DisplayOption.entries.map { it.key }, flags)
        assertEquals(DisplayChoice.entries.map { it.key }, texts)
    }

    @Test
    fun changingOneLeavesTheRest() {
        val before = DisplaySettings()
        for (option in DisplayOption.entries) {
            val after = before.with(option, !option.default)
            assertEquals(!option.default, after[option])
            for (other in DisplayOption.entries - option) assertEquals(other.name, before[other], after[other])
            for (choice in DisplayChoice.entries) assertEquals(choice.name, before[choice], after[choice])
            // The original is not changed.
            assertEquals(option.default, before[option])
            // And back again.
            assertEquals(before, after.with(option, option.default))
        }
        for (choice in DisplayChoice.entries) {
            for (value in choice.options) {
                val after = before.with(choice, value)
                assertEquals(value, after[choice])
                for (other in DisplayChoice.entries - choice) assertEquals(other.name, before[other], after[other])
                for (option in DisplayOption.entries) assertEquals(option.name, before[option], after[option])
                assertEquals(choice.default, before[choice])
            }
        }
    }

    @Test
    fun keysAreUniqueAndKeptApartFromOtherSettings() {
        val keys = DisplayOption.entries.map { it.key } + DisplayChoice.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        for (key in keys) assertTrue(key, key.startsWith("display_") && key.length > "display_".length)
    }

    @Test
    fun everySettingHasItsOwnTexts() {
        val texts = DisplayOption.entries.flatMap { listOf(it.title, it.hint) } + DisplayChoice.entries.map { it.title }
        assertEquals(texts.size, texts.toSet().size)
        for (text in texts) assertNotEquals(0, text)
        for (choice in DisplayChoice.entries) {
            val labels = choice.options.map { it.label }
            assertEquals(choice.name, labels.size, labels.toSet().size)
            for (label in labels) assertNotEquals(0, label)
        }
    }

    @Test
    fun everyChoiceHasItsDefaultAmongItsValuesAndUniqueCodes() {
        for (choice in DisplayChoice.entries) {
            assertTrue(choice.name, choice.default in choice.options)
            val codes = choice.options.map { it.code }
            assertEquals(choice.name, codes.size, codes.toSet().size)
            for (code in codes) assertTrue(choice.name, code.isNotEmpty())
        }
    }

    @Test
    fun aValueOfAnotherChoiceIsRefused() {
        val foreign = object : ChoiceValue {
            override val code = "elsewhere"
            override val label = 1
        }
        assertThrows(IllegalArgumentException::class.java) { DisplaySettings().with(DisplayChoice.Theme, foreign) }
    }

    @Test
    fun themeFollowsAndroidByDefault() {
        assertEquals(ThemeChoice.System, ThemeChoice.DEFAULT)
        assertEquals(ThemeChoice.System, DisplaySettings().theme)
        assertEquals(ThemeChoice.System, stored().theme)
    }

    @Test
    fun storedThemeIsKept() {
        for (theme in ThemeChoice.entries) {
            assertEquals(theme, stored(texts = mapOf(DisplayChoice.Theme.key to theme.code)).theme)
        }
        assertEquals(ThemeChoice.Dark, stored(texts = mapOf("display_theme" to "dark")).theme)
        assertEquals(ThemeChoice.Light, DisplaySettings().with(DisplayChoice.Theme, ThemeChoice.Light).theme)
    }

    @Test
    fun unknownStoredThemeFollowsAndroid() {
        for (code in listOf("", "night", "DARK", "Light", "auto")) {
            val settings = stored(texts = mapOf(DisplayChoice.Theme.key to code))
            assertEquals(code, ThemeChoice.System, settings.theme)
            assertEquals(code, DisplaySettings(), settings)
        }
    }

    @Test
    fun darkOrLightAsChosen() {
        for (systemDark in listOf(false, true)) {
            assertEquals(systemDark, ThemeChoice.System.isDark(systemDark))
            assertFalse(ThemeChoice.Light.isDark(systemDark))
            assertTrue(ThemeChoice.Dark.isDark(systemDark))
        }
    }

    @Test
    fun themeOffersSystemLightAndDarkInThatOrder() {
        assertEquals(listOf(ThemeChoice.System, ThemeChoice.Light, ThemeChoice.Dark), DisplayChoice.Theme.options)
    }
}
