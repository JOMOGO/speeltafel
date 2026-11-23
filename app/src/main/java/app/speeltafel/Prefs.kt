package app.speeltafel

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("speeltafel", Context.MODE_PRIVATE)

    var originalView: Boolean
        get() = sp.getBoolean(KEY_ORIGINAL, false)
        set(value) = sp.edit().putBoolean(KEY_ORIGINAL, value).apply()

    /** The switches and choices under More → Display; one the user never changed has its default. */
    val display: DisplaySettings
        get() = DisplaySettings.read(
            flag = { key -> if (sp.contains(key)) sp.getBoolean(key, false) else null },
            text = { key -> sp.getString(key, null) },
        )

    fun setDisplay(option: DisplayOption, on: Boolean) {
        sp.edit().putBoolean(option.key, on).apply()
    }

    fun setDisplay(choice: DisplayChoice, value: ChoiceValue) {
        sp.edit().putString(choice.key, value.code).apply()
    }

    /** The language of the app's own texts; English until the user picks another, also on a phone set to Dutch. */
    var language: Language
        get() = Language.fromCode(sp.getString(KEY_LANGUAGE, null))
        set(value) {
            // Written at once: the activity is rebuilt right after, and reads it while it starts.
            sp.edit().putString(KEY_LANGUAGE, value.code).commit()
        }

    /** The user's choice to be told when it is their turn, which keeps the app running in the background. */
    var turnAlerts: Boolean
        get() = sp.getBoolean(KEY_TURN_ALERTS, false)
        set(value) = sp.edit().putBoolean(KEY_TURN_ALERTS, value).apply()

    /** True once the user has answered the one-time question about turn alerts, either way. */
    var turnAlertsAsked: Boolean
        get() = sp.getBoolean(KEY_TURN_ALERTS_ASKED, false)
        set(value) = sp.edit().putBoolean(KEY_TURN_ALERTS_ASKED, value).apply()

    /** How the user chose to be told it is their turn: [MODE_ACTIVE], [MODE_PERIODIC], or empty when never chosen. */
    var alertMode: String
        get() = sp.getString(KEY_ALERT_MODE, "").orEmpty()
        set(value) = sp.edit().putString(KEY_ALERT_MODE, value).apply()

    /** How often the background check runs, in minutes; one of [TurnCheckSchedule.INTERVALS]. */
    var checkMinutes: Int
        get() = sp.getInt(KEY_CHECK_MINUTES, TurnCheckSchedule.DEFAULT_MINUTES)
            .takeIf { it in TurnCheckSchedule.INTERVALS } ?: TurnCheckSchedule.DEFAULT_MINUTES
        set(value) = sp.edit().putInt(KEY_CHECK_MINUTES, value).apply()

    /** The address the site's table list was last read from in the app; the background check asks for the same one. */
    var tablesUrl: String
        get() = sp.getString(KEY_TABLES_URL, "").orEmpty()
        set(value) = sp.edit().putString(KEY_TABLES_URL, value).apply()

    /** The tables that were already waiting for the user at the last look, so only new ones are announced. */
    val knownWaiting: Set<String>
        get() = sp.getStringSet(KEY_KNOWN_WAITING, emptySet()).orEmpty().toSet()

    /** True when the next background check should only take stock, without announcing anything. */
    val seedNext: Boolean
        get() = sp.getBoolean(KEY_SEED_NEXT, false)

    /** What the last background check found, as a time and counts; shown on the diagnostics screen. */
    val lastCheck: String
        get() = sp.getString(KEY_LAST_CHECK, "").orEmpty()

    /**
     * Stores what is now known to be waiting. Written at once: a background check may be the
     * only thing the process was started for, and it can be gone a moment later.
     */
    fun rememberWaiting(ids: Set<String>, seedNext: Boolean = false) {
        sp.edit().putStringSet(KEY_KNOWN_WAITING, ids).putBoolean(KEY_SEED_NEXT, seedNext).commit()
    }

    /** When the last background check ran, as clock time in milliseconds; zero when there was none. */
    val lastCheckAt: Long
        get() = sp.getLong(KEY_LAST_CHECK_AT, 0)

    fun noteCheck(summary: String) {
        sp.edit().putString(KEY_LAST_CHECK, summary).putLong(KEY_LAST_CHECK_AT, System.currentTimeMillis()).commit()
    }

    /** True once the user has been offered, after switching alerts on, to hide Android's keep-running notification. */
    var hideOffered: Boolean
        get() = sp.getBoolean(KEY_HIDE_OFFERED, false)
        set(value) = sp.edit().putBoolean(KEY_HIDE_OFFERED, value).apply()

    /**
     * How many times in a row keeping the app running was started without the app surviving
     * the next few seconds. Written at once, not in the background: it has to be on disk
     * before a crash.
     */
    var startStrikes: Int
        get() = sp.getInt(KEY_START_STRIKES, 0)
        set(value) {
            sp.edit().putInt(KEY_START_STRIKES, value).commit()
        }

    companion object {
        /** The app stays running and watches the open page; it asks the site nothing itself. */
        const val MODE_ACTIVE = "active"

        /** The app asks the site now and then, also when it is closed. */
        const val MODE_PERIODIC = "periodic"

        private const val KEY_ALERT_MODE = "alert_mode"
        private const val KEY_CHECK_MINUTES = "check_minutes"
        private const val KEY_TABLES_URL = "tables_url"
        private const val KEY_KNOWN_WAITING = "known_waiting"
        private const val KEY_SEED_NEXT = "seed_next"
        private const val KEY_LAST_CHECK = "last_check"
        private const val KEY_LAST_CHECK_AT = "last_check_at"
        private const val KEY_HIDE_OFFERED = "hide_offered"
        private const val KEY_START_STRIKES = "start_strikes"
        private const val KEY_ORIGINAL = "original_view"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_TURN_ALERTS = "turn_alerts"
        private const val KEY_TURN_ALERTS_ASKED = "turn_alerts_asked"
    }
}
