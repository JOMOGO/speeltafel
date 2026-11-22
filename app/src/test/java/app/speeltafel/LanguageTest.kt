package app.speeltafel

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LanguageTest {
    @Test
    fun nothingStoredIsEnglish() {
        assertEquals(Language.English, Language.DEFAULT)
        assertEquals(Language.English, Language.fromCode(null))
        assertEquals(Language.English, Language.fromCode(""))
    }

    @Test
    fun unknownStoredValueIsEnglish() {
        assertEquals(Language.English, Language.fromCode("fr"))
        assertEquals(Language.English, Language.fromCode("NL"))
    }

    @Test
    fun storedChoiceIsKept() {
        for (language in Language.entries) assertEquals(language, Language.fromCode(language.code))
        assertEquals(Language.Dutch, Language.fromCode("nl"))
    }

    @Test
    fun deviceLanguageDoesNotDecide() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("nl-NL"))
            assertEquals(Language.English, Language.fromCode(null))
        } finally {
            Locale.setDefault(before)
        }
    }
}
