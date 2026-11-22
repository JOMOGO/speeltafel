package app.speeltafel

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.core.app.NotificationManagerCompat
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/*
 * The second way to be told it is your turn: the app asks the site itself now and then, also
 * when it is closed. It exists because Android shows a permanent notification for an app that
 * stays running, and some people would rather have none.
 *
 * This is the one place where the app talks to the site outside a page the user is looking at,
 * and only when the user has chosen this way. What it does is kept as small as it can be:
 *  - one request per check, for the same table-list page the app itself shows, and nothing else;
 *  - sent as what it is: this app's own user agent, the session the user has in the app;
 *  - no redirect is followed: being sent elsewhere means signed out, and the checks stop;
 *  - of the answer only "which of my tables are waiting for me" is taken. The rest (which
 *    holds the page's tokens) is not parsed, kept or logged; reading stops once that part is in.
 */

/** Whether the app is on screen. A check is pointless while the user is looking at it. */
object AppVisibility {
    @Volatile
    var visible = false
}

object TurnCheckSchedule {
    /** The repeating job. From [MIN_PERIOD] minutes up it is the only one, and every run of it checks. */
    private const val JOB_ID = 7301

    /**
     * For intervals shorter than Android repeats by itself: a job that runs once and sets up
     * its own next run. The repeating job stays scheduled beside it and only steps in when
     * this chain has fallen behind or has been lost.
     */
    internal const val SOONER_ID = 7302

    /** The shortest period Android accepts for a repeating job, in minutes. */
    internal const val MIN_PERIOD = 15

    /**
     * How often to check, in minutes: the choices the user is offered. Android treats every
     * interval as a wish, not a clock; a sleeping phone runs a check later, and the shorter
     * the interval the more often that happens.
     */
    val INTERVALS = listOf(5, 10, 15, 20, 30, 45, 60)
    const val DEFAULT_MINUTES = 30

    /**
     * What one check costs, measured on the network side. It is the same whether or not
     * reading stops early, because the whole compressed page has arrived by then.
     */
    private const val CHECK_KB = 332

    /** The data a day of checks uses at this interval; shown to the user with each choice. */
    fun dataPerDayMb(minutes: Int): Int = ((24 * 60 / minutes) * CHECK_KB / 1024.0).roundToInt()

    /** True for the intervals that need the chain of one-off jobs. */
    fun isChained(minutes: Int): Boolean = minutes < MIN_PERIOD

    /** The period of the repeating job for this interval, in minutes. */
    internal fun periodMinutes(minutes: Int): Int = maxOf(minutes, MIN_PERIOD)

    /** A job runs a little off its time; a check this close to being due is not put off again. */
    private const val SLACK_MS = 30_000L

    /**
     * How long a check still has to wait when checks are [minutes] apart, in milliseconds;
     * zero when it is due. Never checked before, or a clock that was set back, counts as due.
     */
    internal fun waitMillis(now: Long, lastCheckAt: Long, minutes: Int): Long {
        val sinceLast = now - lastCheckAt
        if (lastCheckAt <= 0 || sinceLast < 0) return 0
        val left = minutes * 60_000L - sinceLast
        return if (left <= SLACK_MS) 0 else left
    }

    private const val EXTRA_MINUTES = "minutes"

    private fun scheduler(context: Context) = context.getSystemService(JobScheduler::class.java)

    private fun service(context: Context) = ComponentName(context, TurnCheckService::class.java)

    /** True when the chain's next run is waiting, whatever its interval. */
    fun isArmed(context: Context): Boolean = scheduler(context).getPendingJob(SOONER_ID) != null

    /**
     * Kept across restarts of the phone, as the user is told when choosing this. Returns false
     * when Android refuses the schedule; that must never take the app down with it.
     *
     * What is already scheduled at this interval is left alone: scheduling it again starts its
     * wait over, and the app asks for this every time it is opened. A different interval
     * replaces it.
     */
    fun schedule(context: Context, minutes: Int): Boolean {
        val jobs = scheduler(context)
        return try {
            val period = periodMinutes(minutes) * 60_000L
            if (jobs.getPendingJob(JOB_ID)?.intervalMillis != period) {
                val repeating = JobInfo.Builder(JOB_ID, service(context))
                    .setPeriodic(period)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build()
                if (jobs.schedule(repeating) != JobScheduler.RESULT_SUCCESS) return false
            }
            if (!isChained(minutes)) {
                jobs.cancel(SOONER_ID)
                true
            } else if (jobs.getPendingJob(SOONER_ID)?.extras?.getInt(EXTRA_MINUTES) == minutes) {
                true
            } else {
                armNext(context, minutes)
            }
        } catch (e: RuntimeException) {
            Log.w("Speeltafel", "Android refused the background check: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    /**
     * The delay to ask Android for so that the chain's next run comes about [minutes] later.
     * The delay is only the least Android waits: it wakes such a job together with others, up
     * to three quarters of the delay later. Measured on an idle emulator, a five-minute delay
     * ran after eight and three quarter minutes three times out of five. So less is asked
     * for, such that the latest moment is the interval itself. A run that comes sooner than
     * that finds the check not due yet and waits out the rest (see [waitMillis]).
     */
    internal fun chainDelayMillis(minutes: Int): Long = minutes * 60_000L * 4 / 7

    /**
     * Sets up the chain's next run, at least [delayMillis] from now, in place of one that
     * was waiting. No latest time is given: that would make Android run it without a network.
     */
    fun armNext(context: Context, minutes: Int, delayMillis: Long = chainDelayMillis(minutes)): Boolean = try {
        scheduler(context).schedule(
            JobInfo.Builder(SOONER_ID, service(context))
                .setMinimumLatency(delayMillis)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setExtras(PersistableBundle().apply { putInt(EXTRA_MINUTES, minutes) })
                .build()
        ) == JobScheduler.RESULT_SUCCESS
    } catch (e: RuntimeException) {
        Log.w("Speeltafel", "Android refused the next background check: ${e.javaClass.simpleName}: ${e.message}")
        false
    }

    /** Stops all checking: nothing of it stays scheduled. */
    fun cancel(context: Context) {
        scheduler(context).cancel(JOB_ID)
        scheduler(context).cancel(SOONER_ID)
    }
}

class TurnCheckService : JobService() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }

    override fun onStartJob(params: JobParameters): Boolean {
        val prefs = Prefs(this)
        if (!prefs.turnAlerts || prefs.alertMode != Prefs.MODE_PERIODIC) {
            TurnCheckSchedule.cancel(this) // a job left over from another setting must not keep asking
            return false
        }
        val minutes = prefs.checkMinutes
        val chained = TurnCheckSchedule.isChained(minutes)
        val ownRun = params.jobId == TurnCheckSchedule.SOONER_ID
        if (ownRun && !chained) return false // left over from a shorter interval; it is not set up again

        // Leaving without a check must not end the chain: its job runs once only. The repeating
        // job sets it up again when it is missing, and leaves a waiting one its time.
        fun keepChain(delayMillis: Long) {
            if (chained && (ownRun || !TurnCheckSchedule.isArmed(this))) {
                TurnCheckSchedule.armNext(this, minutes, delayMillis)
            }
        }
        if (chained) {
            // The repeating job between two runs of the chain, or a run of the chain that
            // Android started early: nothing to do yet. The chain waits out what is left.
            val wait = TurnCheckSchedule.waitMillis(System.currentTimeMillis(), prefs.lastCheckAt, minutes)
            if (wait > 0) {
                keepChain(wait)
                Log.d("Speeltafel", "turn check: not due for ${wait / 1000}s (job ${params.jobId})")
                return false
            }
        }
        if (AppVisibility.visible) {
            keepChain(TurnCheckSchedule.chainDelayMillis(minutes))
            Log.d("Speeltafel", "turn check: skipped, app in view (job ${params.jobId})")
            return false
        }
        val url = prefs.tablesUrl.takeIf(Site::isSiteLink) ?: Site.TABLES
        // Both come from the WebView library, which is set up on this (the main) thread.
        val cookies = CookieManager.getInstance().getCookie(url)
        val userAgent = WebSettings.getDefaultUserAgent(this)
        // Android can start both jobs in the same moment, each finding a check due. One check
        // answers for both; the one that runs sets up the chain when it is done.
        if (!TurnCheck.begin()) {
            Log.d("Speeltafel", "turn check: already running (job ${params.jobId})")
            return false
        }
        thread(name = "turn-check") {
            try {
                val signedIn = TurnCheck.run(applicationContext, prefs, url, cookies, userAgent)
                jobFinished(params, false)
                // Only now, with this run reported as finished: setting up a job under the
                // number of one that is still running stops the running one. And only if
                // checking is still wanted; it may have been switched off or changed meanwhile.
                val current = prefs.checkMinutes
                if (signedIn && prefs.turnAlerts && prefs.alertMode == Prefs.MODE_PERIODIC && TurnCheckSchedule.isChained(current)) {
                    TurnCheckSchedule.armNext(applicationContext, current)
                }
            } finally {
                TurnCheck.end()
            }
        }
        return true
    }

    /**
     * Android broke a check off, for instance because the network went. The chain's job is
     * asked for again, or it would end here; the repeating one comes back by itself. A job the
     * app took away itself (switched off, signed out, another interval) is never asked for again.
     */
    override fun onStopJob(params: JobParameters?): Boolean {
        if (params?.jobId != TurnCheckSchedule.SOONER_ID) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || params.stopReason != JobParameters.STOP_REASON_CANCELLED_BY_APP
    }
}

internal object TurnCheck {
    private const val TAG = "Speeltafel"

    sealed interface Outcome {
        /** [waiting] maps table id to game name, for the tables where it is the user's turn. */
        data class Read(val waiting: Map<String, String>, val tables: Int) : Outcome
        data object SignedOut : Outcome
        data object Unreadable : Outcome
        data class Failed(val why: String) : Outcome
    }

    private val busy = AtomicBoolean(false)

    /** Claims the one check that may run at a time; false when one is running already. */
    fun begin(): Boolean = busy.compareAndSet(false, true)

    fun end() = busy.set(false)

    /** Returns false when the user turned out to be signed out, which ends the checks. */
    fun run(context: Context, prefs: Prefs, url: String, cookies: String?, userAgent: String): Boolean {
        val main = Handler(Looper.getMainLooper())
        // The site may renew the session with its answer; that has to reach the app's cookie
        // store, or the user could find themselves signed out.
        val outcome = fetch(url, cookies, userAgent) { cookie ->
            main.post { CookieManager.getInstance().setCookie(url, cookie) }
        }
        val stored = CountDownLatch(1)
        main.post {
            CookieManager.getInstance().flush()
            stored.countDown()
        }
        stored.await(3, TimeUnit.SECONDS)

        val note = when (outcome) {
            is Outcome.Read -> {
                val games = newlyWaiting(outcome.waiting, prefs.knownWaiting, prefs.seedNext)
                if (games.isNotEmpty()) notify(context, games)
                prefs.rememberWaiting(outcome.waiting.keys)
                "read: tables=${outcome.tables} waiting=${outcome.waiting.size} announced=${games.size}"
            }
            Outcome.SignedOut -> {
                TurnCheckSchedule.cancel(context)
                "signed out; checks stopped until the app is opened again"
            }
            Outcome.Unreadable -> "answer could not be read"
            is Outcome.Failed -> "failed (${outcome.why})"
        }
        prefs.noteCheck(SimpleDateFormat("dd-MM HH:mm", Locale.ROOT).format(Date()) + " " + note)
        Log.i(TAG, "turn check: $note")
        return outcome != Outcome.SignedOut
    }

    /**
     * The games to announce: tables that wait for the user now and did not at the last look.
     * [takingStock] is the first check after this way was switched on, which announces nothing.
     */
    internal fun newlyWaiting(waiting: Map<String, String>, known: Set<String>, takingStock: Boolean): List<String> =
        if (takingStock) emptyList() else waiting.filterKeys { it !in known }.values.toList()

    private fun notify(context: Context, games: List<String>) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        Notifications.ensureChannels(context)
        // The answer names games by the site's internal name; that is all there is to go on here.
        val names = games.filter { it.isNotEmpty() }.map { it.replaceFirstChar(Char::titlecase) }.distinct()
        @Suppress("MissingPermission") // areNotificationsEnabled() covers it
        manager.notify(Notifications.TURN_ID, Notifications.turn(context, names))
    }

    internal fun fetch(url: String, cookies: String?, userAgent: String, storeCookie: (String) -> Unit): Outcome {
        if (cookies.isNullOrEmpty()) return Outcome.SignedOut
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            return Outcome.Failed("no connection")
        }
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Cookie", cookies)
            connection.setRequestProperty("Accept", "text/html")
            val status = connection.responseCode
            for ((name, values) in connection.headerFields) {
                if (name.equals("Set-Cookie", ignoreCase = true)) values.forEach(storeCookie)
            }
            if (status in 300..399) return Outcome.SignedOut
            if (status != 200) return Outcome.Failed("status $status")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use(::read)
        } catch (e: IOException) {
            return Outcome.Failed(e.javaClass.simpleName)
        } finally {
            connection.disconnect()
        }
    }

    private const val INFOS = "globalUserInfos"
    private const val TABLES = "\"table_infos\":"
    private val OWN_ID = Regex("\"id\"\\s*:\\s*\"?(\\d+)")
    private const val MAX_CHARS = 6_000_000

    /**
     * Takes from the page only the user's id and the block describing the user's tables, and
     * stops reading there. In the page that block comes before the long list of all games, so
     * the rest (two megabytes, with the page's tokens in it) is never read or held in memory.
     * It does not save data: on a normal connection the whole answer has arrived by then.
     */
    internal fun read(reader: Reader): Outcome {
        val text = StringBuilder(128 * 1024)
        val chunk = CharArray(16 * 1024)
        var infosAt = -1
        var blockAt = -1
        var blockEnd = -1
        val braces = Braces()
        var ended = false
        while (blockEnd < 0 && !ended && text.length < MAX_CHARS) {
            val before = text.length
            val n = reader.read(chunk)
            if (n < 0) ended = true else text.append(chunk, 0, n)

            if (infosAt < 0) {
                infosAt = text.indexOf(INFOS, maxOf(0, before - INFOS.length))
                if (infosAt < 0) continue
            }
            if (blockAt < 0) {
                val marker = text.indexOf(TABLES, maxOf(infosAt, before - TABLES.length))
                if (marker < 0) continue
                var at = marker + TABLES.length
                while (at < text.length && text[at].isWhitespace()) at++
                if (at >= text.length) continue // the block itself is in the next chunk
                if (text[at] != '{') return Outcome.Unreadable
                blockAt = at
            }
            blockEnd = braces.closingAt(text, blockAt)
        }
        if (infosAt < 0 || blockAt < 0 || blockEnd < 0) return Outcome.Unreadable
        // The user's own id is the first thing in the page's data.
        val me = OWN_ID.find(text, infosAt)?.takeIf { it.range.first < infosAt + 400 }?.groupValues?.get(1)
            ?: return Outcome.Unreadable

        val block = try {
            JSONObject(text.substring(blockAt, blockEnd + 1))
        } catch (e: JSONException) {
            return Outcome.Unreadable
        }
        // With no tables at all the site sends an empty list here, not an object.
        val tables = block.optJSONObject("tables")
        val waiting = LinkedHashMap<String, String>()
        var count = 0
        if (tables != null) {
            for (id in tables.keys()) {
                count++
                val table = tables.optJSONObject(id) ?: continue
                val mine = table.optJSONObject("players")?.optJSONObject(me)
                if (mine?.optString("myturn") == "1") waiting[id] = table.optString("game_name")
            }
        }
        return Outcome.Read(waiting, count)
    }

    /** Finds the brace that closes an object, across chunks of text that arrive one by one. */
    private class Braces {
        private var pos = -1
        private var depth = 0
        private var inString = false
        private var escaped = false

        /** The index of the closing brace of the object starting at [start], or -1 when the text ends first. */
        fun closingAt(text: CharSequence, start: Int): Int {
            if (pos < 0) pos = start
            while (pos < text.length) {
                val c = text[pos]
                if (inString) {
                    when {
                        escaped -> escaped = false
                        c == '\\' -> escaped = true
                        c == '"' -> inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> if (--depth == 0) return pos
                    }
                }
                pos++
            }
            return -1
        }
    }
}
