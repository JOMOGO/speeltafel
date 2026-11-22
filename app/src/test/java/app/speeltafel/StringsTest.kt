package app.speeltafel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every text of the app exists in English (the default) and in Dutch, under the same name and
 * with the same placeholders, so neither language ever shows a missing or broken text.
 */
class StringsTest {
    private val english = read("values")
    private val dutch = read("values-nl")

    @Test
    fun bothFilesHaveTexts() {
        assertTrue("no texts found in values/strings.xml", english.size > 50)
        assertTrue("no texts found in values-nl/strings.xml", dutch.size > 50)
    }

    @Test
    fun sameNames() {
        assertEquals("only in English", emptySet<String>(), english.keys - dutch.keys)
        assertEquals("only in Dutch", emptySet<String>(), dutch.keys - english.keys)
    }

    @Test
    fun samePlaceholders() {
        for ((name, texts) in english) {
            val other = dutch[name] ?: continue // reported by sameNames
            assertEquals("quantities of $name", texts.keys, other.keys)
            for ((quantity, text) in texts) {
                assertEquals("placeholders of $name$quantity", placeholders(text), placeholders(other.getValue(quantity)))
            }
        }
    }

    /** Name to texts; a plain string has one text under "", plurals one per quantity. */
    private fun read(folder: String): Map<String, Map<String, String>> {
        // Gradle runs unit tests from the module folder; an IDE may run them from the project.
        val file = listOf("src/main/res/$folder/strings.xml", "app/src/main/res/$folder/strings.xml")
            .map(::File).firstOrNull { it.isFile }
            ?: error("$folder/strings.xml not found from ${File("").absolutePath}")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val texts = LinkedHashMap<String, Map<String, String>>()
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            texts[node.tagName + ":" + name] = when (node.tagName) {
                "string" -> mapOf("" to node.textContent)
                "plurals", "string-array" -> {
                    val items = node.getElementsByTagName("item")
                    (0 until items.length).associate {
                        val item = items.item(it) as Element
                        "[" + item.getAttribute("quantity").ifEmpty { it.toString() } + "]" to item.textContent
                    }
                }
                else -> error("unexpected <${node.tagName}> in $folder/strings.xml")
            }
        }
        return texts
    }

    private val placeholder = Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[a-zA-Z%]")

    /** The format placeholders in a text, sorted; "%%" is a plain percent sign and not counted. */
    private fun placeholders(text: String): List<String> =
        placeholder.findAll(text).map { it.value }.filter { it != "%%" }.sorted().toList()
}
