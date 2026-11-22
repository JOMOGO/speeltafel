package app.speeltafel

import app.speeltafel.TurnCheck.Outcome
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.Reader
import java.io.StringReader

/**
 * What the background check takes from the site's table-list page, on made-up pages shaped
 * like the real one: the user's id first, the block with the user's tables somewhere after it,
 * and a long tail the check should never need.
 */
class TurnCheckTest {
    private val me = "30000301"

    private fun page(tables: String, tail: String = ",\"game_list\":[{\"name\":\"x\"}]"): String =
        "<html><script>var a = 1; globalUserInfos = {\"id\":\"$me\",\"name\":\"Test\"," +
            "\"table_infos\":{\"tables\":$tables,\"tableorder\":[]}$tail};</script></html>"

    private fun table(game: String, myTurn: String, other: String = "0") =
        "{\"game_name\":\"$game\",\"players\":{\"$me\":{\"myturn\":\"$myTurn\"},\"30000302\":{\"myturn\":\"$other\"}}}"

    /** Hands the text out a few characters at a time, as a slow connection would. */
    private class Drip(private val text: String, private val step: Int) : Reader() {
        private var at = 0
        override fun read(buffer: CharArray, offset: Int, length: Int): Int {
            if (at >= text.length) return -1
            val n = minOf(step, length, text.length - at)
            text.toCharArray(buffer, offset, at, at + n)
            at += n
            return n
        }

        override fun close() = Unit
    }

    @Test
    fun `finds the tables that wait for the user`() {
        val html = page("{\"111\":${table("alpha", "1")},\"222\":${table("beta", "0", other = "1")}}")
        assertEquals(Outcome.Read(mapOf("111" to "alpha"), tables = 2), TurnCheck.read(StringReader(html)))
    }

    @Test
    fun `gives the same answer however the page arrives`() {
        val html = page("{\"111\":${table("alpha", "1")},\"222\":${table("beta", "1")}}")
        val whole = TurnCheck.read(StringReader(html))
        for (step in listOf(1, 2, 3, 7, 13, 64)) {
            assertEquals("in pieces of $step", whole, TurnCheck.read(Drip(html, step)))
        }
        assertEquals(Outcome.Read(mapOf("111" to "alpha", "222" to "beta"), tables = 2), whole)
    }

    @Test
    fun `stops reading once the tables are in`() {
        val tail = ",\"game_list\":[" + "{\"name\":\"filler\"},".repeat(20_000) + "{}]"
        val html = page("{\"111\":${table("alpha", "1")}}", tail)
        var asked = 0
        val counting = object : Reader() {
            private val inner = StringReader(html)
            override fun read(buffer: CharArray, offset: Int, length: Int): Int =
                inner.read(buffer, offset, minOf(length, 1024)).also { if (it > 0) asked += it }

            override fun close() = Unit
        }
        assertEquals(Outcome.Read(mapOf("111" to "alpha"), tables = 1), TurnCheck.read(counting))
        assert(asked < 4096) { "read $asked of ${html.length} characters" }
    }

    @Test
    fun `no tables at all is an answer, not a failure`() {
        // With no tables the site sends an empty list where the tables would be.
        assertEquals(Outcome.Read(emptyMap(), tables = 0), TurnCheck.read(StringReader(page("[]"))))
    }

    @Test
    fun `braces inside texts do not end the block early`() {
        val odd = "{\"game_name\":\"al}pha\",\"note\":\"a \\\"quoted\\\" } {\",\"players\":{\"$me\":{\"myturn\":\"1\"}}}"
        assertEquals(Outcome.Read(mapOf("111" to "al}pha"), tables = 1), TurnCheck.read(StringReader(page("{\"111\":$odd}"))))
    }

    @Test
    fun `a page without the expected data is unreadable`() {
        assertEquals(Outcome.Unreadable, TurnCheck.read(StringReader("<html>Login to continue</html>")))
        assertEquals(Outcome.Unreadable, TurnCheck.read(StringReader("globalUserInfos = {\"id\":\"$me\",\"name\":\"Test\"};")))
        // Cut off in the middle of the block.
        val html = page("{\"111\":${table("alpha", "1")}}")
        assertEquals(Outcome.Unreadable, TurnCheck.read(StringReader(html.substring(0, html.indexOf("players")))))
    }

    @Test
    fun `the data figure shown with each interval follows from the measured cost of one check`() {
        // 332 KB per check: 288, 144, 96, 72, 48, 32 and 24 checks a day.
        assertEquals(listOf(5, 10, 15, 20, 30, 45, 60), TurnCheckSchedule.INTERVALS)
        assertEquals(listOf(93, 47, 31, 23, 16, 10, 8), TurnCheckSchedule.INTERVALS.map(TurnCheckSchedule::dataPerDayMb))
        assert(TurnCheckSchedule.DEFAULT_MINUTES in TurnCheckSchedule.INTERVALS)
    }

    @Test
    fun `the repeating job never asks Android for less than it accepts`() {
        // Android accepts nothing shorter than fifteen minutes for a repeating job.
        assertEquals(listOf(15, 15, 15, 20, 30, 45, 60), TurnCheckSchedule.INTERVALS.map(TurnCheckSchedule::periodMinutes))
        assertEquals(listOf(5, 10), TurnCheckSchedule.INTERVALS.filter(TurnCheckSchedule::isChained))
    }

    @Test
    fun `the delay asked for puts Android's latest moment at the interval itself`() {
        // Android may run a delayed job up to three quarters of the delay later.
        for (minutes in listOf(5, 10)) {
            val delay = TurnCheckSchedule.chainDelayMillis(minutes)
            val latest = delay + delay * 3 / 4
            assert(latest in (minutes * 60_000L - 1_000)..(minutes * 60_000L)) { "$minutes min: latest run after ${latest / 1000}s" }
            // A run at the latest moment is due at once; one at the earliest waits out the rest.
            val last = 1_000_000_000_000L
            assertEquals(0, TurnCheckSchedule.waitMillis(last + latest, last, minutes))
            assertEquals(minutes * 60_000L - delay, TurnCheckSchedule.waitMillis(last + delay, last, minutes))
        }
    }

    @Test
    fun `a check waits until the interval since the last one has passed`() {
        val minute = 60_000L
        val last = 1_000_000_000_000L
        // Just checked: the whole interval is left. Halfway: the rest of it.
        assertEquals(5 * minute, TurnCheckSchedule.waitMillis(last, last, 5))
        assertEquals(3 * minute, TurnCheckSchedule.waitMillis(last + 2 * minute, last, 5))
        assertEquals(7 * minute, TurnCheckSchedule.waitMillis(last + 3 * minute, last, 10))
        // Due, a little early (a job runs slightly off its time), and long overdue.
        assertEquals(0, TurnCheckSchedule.waitMillis(last + 5 * minute, last, 5))
        assertEquals(0, TurnCheckSchedule.waitMillis(last + 5 * minute - 20_000, last, 5))
        assertEquals(0, TurnCheckSchedule.waitMillis(last + 40 * minute, last, 5))
        // Never checked, or the clock was set back since: due, not a wait without end.
        assertEquals(0, TurnCheckSchedule.waitMillis(last, 0, 5))
        assertEquals(0, TurnCheckSchedule.waitMillis(last - 60 * minute, last, 5))
    }

    @Test
    fun `only tables that were not waiting before are announced`() {
        val waiting = mapOf("111" to "alpha", "222" to "beta")
        assertEquals(listOf("beta"), TurnCheck.newlyWaiting(waiting, known = setOf("111"), takingStock = false))
        assertEquals(emptyList<String>(), TurnCheck.newlyWaiting(waiting, known = setOf("111", "222"), takingStock = false))
        assertEquals(listOf("alpha", "beta"), TurnCheck.newlyWaiting(waiting, known = emptySet(), takingStock = false))
        // The first check after switching this way on only takes stock.
        assertEquals(emptyList<String>(), TurnCheck.newlyWaiting(waiting, known = emptySet(), takingStock = true))
    }
}
