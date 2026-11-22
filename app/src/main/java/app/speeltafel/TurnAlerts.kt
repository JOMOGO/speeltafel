package app.speeltafel

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Decides when to tell the user it is their turn.
 *
 * The signal is the one the site itself gives a tab that is open in the background: it puts a
 * small triangle in front of the page title while a table is waiting for the user. Nothing here
 * asks the site anything; the page stays open and this only watches its title.
 *
 * One alert per absence: once the user has been told, nothing more is said until they have
 * been back in the app, except when the list of tables shows a table that was not waiting before.
 */
class TurnWatch(private val alert: (games: List<String>) -> Unit, private val log: (String) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var foreground = true
    private var titleMark = false
    private var alerted = false
    private var knownTurnIds: Set<String> = emptySet()
    private var games: List<String> = emptyList()

    /** Null until a page has said either way; kept across page loads. */
    var waiting: Boolean? = null
        private set

    // The site animates the mark and a loading page has none for a moment, so "not waiting"
    // is only believed after the mark has been gone for a while.
    private val clear = Runnable {
        if (!titleMark && waiting != false) {
            waiting = false
            log("waiting -> false")
        }
    }

    fun onForeground() {
        foreground = true
        alerted = false
    }

    fun onBackground() {
        foreground = false
        // A table that was already waiting when the user left is not news.
        alerted = waiting == true
    }

    /** [tableGame] is the game's name when the page is a table, for the alert's text. */
    fun onTitle(title: String, tableGame: String?) {
        titleMark = hasWaitingMark(title)
        handler.removeCallbacks(clear)
        if (!titleMark) {
            handler.postDelayed(clear, CLEAR_AFTER_MS)
            return
        }
        if (waiting == true) return
        waiting = true
        log("waiting -> true (${if (foreground) "app in view" else "app in background"})")
        if (!foreground && !alerted) {
            alerted = true
            alert(listOfNotNull(tableGame).ifEmpty { games })
        }
    }

    /** The user's tables as just read from the site's list page. */
    fun onTables(tables: List<TableItem>) {
        val mine = tables.filter { it.myTurn }
        val ids = mine.map { it.id }.toSet()
        val added = ids - knownTurnIds
        knownTurnIds = ids
        games = mine.map { it.game }.filter { it.isNotEmpty() }.distinct()
        if (added.isNotEmpty() && !foreground) {
            alerted = true
            alert(mine.filter { it.id in added }.map { it.game }.filter { it.isNotEmpty() }.distinct())
        }
    }

    companion object {
        private const val CLEAR_AFTER_MS = 15_000L

        /** The site's "a table is waiting" mark: one of four small triangles before the title. */
        fun hasWaitingMark(title: String): Boolean = title.trimStart().firstOrNull()?.let { it in '◢'..'◥' } == true
    }
}

/**
 * The user's switch for turn alerts and what hangs off it: the notification permission, the
 * alert itself, and whichever of the two ways of noticing a turn the user chose. Only one of
 * the two ever runs:
 *  - [AlertMode.Active]: a service keeps the app, and with it the open page, running in the
 *    background; the app asks the site nothing itself.
 *  - [AlertMode.Periodic]: nothing keeps running; Android starts a check now and then, in which
 *    the app asks the site itself (see TurnCheck.kt).
 */
class TurnAlerts(
    private val activity: ComponentActivity,
    private val state: ShellState,
    private val prefs: Prefs,
) {
    val watch = TurnWatch(alert = ::alert, log = ::note)
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

    private val handler = Handler(Looper.getMainLooper())

    init {
        Notifications.ensureChannels(activity)
        // Safety net for Android versions this was never run on: if keeping the app running
        // made the app die twice in a row, stop trying, or the app could never be opened again.
        if (prefs.turnAlerts && prefs.startStrikes >= 2) {
            prefs.turnAlerts = false
            prefs.startStrikes = 0
            state.alertsFailed = true
        }
        // Alerts switched on before there was a choice of ways were the keep-running kind.
        if (prefs.turnAlerts && prefs.alertMode.isEmpty()) prefs.alertMode = Prefs.MODE_ACTIVE
        state.turnAlerts = prefs.turnAlerts
        state.alertMode = when (prefs.alertMode) {
            Prefs.MODE_ACTIVE -> AlertMode.Active
            Prefs.MODE_PERIODIC -> AlertMode.Periodic
            else -> AlertMode.None
        }
        state.checkMinutes = prefs.checkMinutes
        state.alertsAsked = prefs.turnAlertsAsked
        state.hideOffered = prefs.hideOffered
        state.activeNoticeHidden = activeNoticeHidden()
        state.lastCheck = prefs.lastCheck
    }

    /**
     * True when the user has switched the keep-running notification off in Android's settings.
     * Only the user can: whatever the app asks for, Android shows that notification for an app
     * it keeps running, until the user says otherwise.
     */
    private fun activeNoticeHidden(): Boolean =
        activity.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(Notifications.CHANNEL_BACKGROUND)?.importance == NotificationManager.IMPORTANCE_NONE

    fun markHideOffered() {
        prefs.hideOffered = true
        state.hideOffered = true
    }

    fun hasPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

    /** The way and interval the user picked while Android's permission question is still open. */
    private var pendingMode = AlertMode.None
    private var pendingMinutes = TurnCheckSchedule.DEFAULT_MINUTES

    /** Remembers the choice for [onPermissionResult], when the permission has to be asked first. */
    fun awaitPermissionFor(mode: AlertMode, minutes: Int) {
        pendingMode = mode
        pendingMinutes = minutes
    }

    /**
     * Call with the permission in hand; see [onPermissionResult] for the way there.
     * [minutes] is how often to check, and only matters for [AlertMode.Periodic].
     */
    fun enable(mode: AlertMode, minutes: Int) {
        if (mode == AlertMode.None) return
        // Only a different interval for checks that were already running: what is remembered
        // about waiting tables stays, or a table that starts waiting meanwhile would be missed.
        val onlyInterval = state.turnAlerts && state.alertMode == AlertMode.Periodic && mode == AlertMode.Periodic
        prefs.turnAlerts = true
        prefs.alertMode = if (mode == AlertMode.Periodic) Prefs.MODE_PERIODIC else Prefs.MODE_ACTIVE
        prefs.checkMinutes = minutes
        state.turnAlerts = true
        state.alertMode = mode
        state.checkMinutes = prefs.checkMinutes
        state.alertsBlocked = false
        state.alertsFailed = false
        markAsked()
        if (mode == AlertMode.Periodic && !onlyInterval) {
            // What is waiting at this moment is not news. Take stock from the list when it is
            // on screen; otherwise the first check only takes stock and announces nothing.
            if (state.tablesFresh) prefs.rememberWaiting(waitingIds(state.tables))
            else prefs.rememberWaiting(emptySet(), seedNext = true)
        }
        runChosenWay()
    }

    fun disable() {
        prefs.turnAlerts = false
        state.turnAlerts = false
        stopService()
        TurnCheckSchedule.cancel(activity)
    }

    /** Starts the chosen way and makes sure the other one is not running. */
    private fun runChosenWay() {
        if (state.alertMode == AlertMode.Periodic) {
            stopService()
            if (!TurnCheckSchedule.schedule(activity, state.checkMinutes)) {
                disable()
                state.alertsFailed = true
            }
        } else {
            TurnCheckSchedule.cancel(activity)
            startService()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) {
            enable(pendingMode, pendingMinutes)
        } else {
            disable()
            markAsked()
            state.alertsBlocked = true
        }
        pendingMode = AlertMode.None
    }

    /** The user's tables as just read from the site's list page in the app. */
    fun onTables(tables: List<TableItem>, pageUrl: String) {
        watch.onTables(tables)
        // The background check asks for the very address the app's own list came from.
        val address = pageUrl.substringBefore('?').substringBefore('#')
        if (Site.isSiteLink(address) && address != prefs.tablesUrl) prefs.tablesUrl = address
        // What the user has in front of them now is not news later.
        if (state.turnAlerts && state.alertMode == AlertMode.Periodic) prefs.rememberWaiting(waitingIds(tables))
    }

    private fun waitingIds(tables: List<TableItem>): Set<String> = tables.filter { it.myTurn }.map { it.id }.toSet()

    fun markAsked() {
        prefs.turnAlertsAsked = true
        state.alertsAsked = true
    }

    /** The app came into view: this is the only moment the service may be started. */
    fun onStart() {
        watch.onForeground()
        NotificationManagerCompat.from(activity).cancel(Notifications.TURN_ID)
        state.activeNoticeHidden = activeNoticeHidden() // may have changed in Android's settings
        state.lastCheck = prefs.lastCheck
        if (!state.turnAlerts) {
            TurnCheckSchedule.cancel(activity) // a check left scheduled must never keep asking
            return
        }
        if (hasPermission()) {
            runChosenWay()
        } else {
            // Taken away in Android's settings since it was switched on.
            disable()
            state.alertsBlocked = true
        }
    }

    fun onStop() = watch.onBackground()

    /** Without the activity there is no page to watch, so the service must not outlive it. */
    fun onDestroy() = stopService()

    private var serviceStarted = false

    /**
     * Started once, not on every return to the app: starting it again would post its
     * notification again after the user has swiped it away.
     */
    private fun startService() {
        if (serviceStarted) return
        serviceStarted = true
        // Counted until the app has survived the start for a few seconds; see init.
        prefs.startStrikes += 1
        handler.postDelayed(clearStrikes, 4_000)
        ContextCompat.startForegroundService(activity, Intent(activity, KeepAliveService::class.java))
    }

    private val clearStrikes = Runnable { prefs.startStrikes = 0 }

    private fun stopService() {
        serviceStarted = false
        handler.removeCallbacks(clearStrikes)
        prefs.startStrikes = 0
        activity.stopService(Intent(activity, KeepAliveService::class.java))
    }

    /** Android's own page for the keep-running notification, where the user can switch it off. */
    fun openBackgroundNotificationSettings() {
        runCatching {
            activity.startActivity(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, Notifications.CHANNEL_BACKGROUND)
            )
        }
    }

    /** From watching the open page, which is the keep-running way; the other way announces from its own check. */
    private fun alert(games: List<String>) {
        if (!state.turnAlerts || state.alertMode != AlertMode.Active || !hasPermission()) return
        note("alert shown")
        @Suppress("MissingPermission") // checked by hasPermission() above
        NotificationManagerCompat.from(activity).notify(Notifications.TURN_ID, Notifications.turn(activity, games))
    }

    /**
     * Keeps a short history for the diagnostics screen, so the first real turn change shows
     * which of the page's signals moved. Holds states and counts only, never names.
     */
    fun note(event: String) {
        val line = "${clock.format(Date())} $event"
        Log.i(TAG, "turn signal: $event")
        state.turnSignals.add(line)
        while (state.turnSignals.size > 40) state.turnSignals.removeAt(0)
    }

    private companion object {
        const val TAG = "Speeltafel"
    }
}

/**
 * Keeps the app's process running while it is not in view, so the open page stays connected
 * like a browser tab left open. It does nothing itself. It is started only from the visible
 * activity, stops with the task and is not restarted: it must never run without a page.
 */
class KeepAliveService : Service() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, Notifications.ACTIVE_ID, Notifications.active(this), type)
        return START_NOT_STICKY
    }
}

object Notifications {
    const val ACTIVE_ID = 1
    const val TURN_ID = 2

    /** The category of the notification Android wants while the app is kept running. */
    const val CHANNEL_BACKGROUND = "background"
    private const val CHANNEL_TURN = "turn"
    private const val CHANNEL_ACTIVE_OLD = "active"

    /**
     * Also renames the categories into the language picked in the app: Android keeps a category's
     * name as it was last given. Every text here is taken in that language, whoever asks (the
     * activity, a service, or the background check).
     */
    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val texts = Lang.wrap(context)
        // An earlier version showed the keep-running notification in a category of its own
        // with a normal importance; a category's importance cannot be taken down afterwards,
        // so it is replaced.
        manager.deleteNotificationChannel(CHANNEL_ACTIVE_OLD)
        // The user wants nothing shown while there is nothing to tell, so this category asks
        // for the least Android offers. Android decides what it actually does with it.
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_BACKGROUND, texts.getString(R.string.channel_active), NotificationManager.IMPORTANCE_MIN,
            ).apply { setShowBadge(false) }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_TURN, texts.getString(R.string.channel_turn), NotificationManager.IMPORTANCE_HIGH)
        )
    }

    /** The notification Android requires for keeping the app running. */
    fun active(context: Context): Notification {
        val texts = Lang.wrap(context)
        return NotificationCompat.Builder(context, CHANNEL_BACKGROUND)
            .setSmallIcon(R.drawable.ic_stat_die)
            .setContentTitle(texts.getString(R.string.alerts_active_title))
            .setContentText(texts.getString(R.string.alerts_active_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .build()
    }

    fun turn(context: Context, games: List<String>): Notification {
        val texts = Lang.wrap(context)
        return NotificationCompat.Builder(context, CHANNEL_TURN)
            .setSmallIcon(R.drawable.ic_stat_die)
            .setContentTitle(texts.getString(R.string.your_turn))
            .setContentText(games.joinToString(", ").ifEmpty { texts.getString(R.string.alerts_turn_generic) })
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(context))
            .build()
    }

    /** Brings the existing activity back; a second one would mean a second page and session. */
    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
