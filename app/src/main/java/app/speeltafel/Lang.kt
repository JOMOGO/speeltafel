package app.speeltafel

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** The languages the app's own texts come in. Each is offered under its own name. */
enum class Language(val code: String) {
    English("en"),
    Dutch("nl");

    val locale: Locale get() = Locale.forLanguageTag(code)

    companion object {
        /** What the app speaks until the user picks something else, whatever language Android is in. */
        val DEFAULT = English

        /** The stored choice; nothing stored, or something unknown, is the default. */
        fun fromCode(code: String?): Language = entries.firstOrNull { it.code == code } ?: DEFAULT
    }
}

/**
 * Gives the app's own texts in the language the user picked in the app.
 *
 * Only the resources of the returned context change. Nothing process-wide is touched: no default
 * locale and no shared configuration, so the WebView, and with it what the site gets to see,
 * stays exactly as it was. The site's pages follow the user's account on the site.
 */
object Lang {
    /**
     * A context whose resources are in [language]. The override holds the locale only, so the
     * screen size, orientation, night mode and font size still follow the device.
     */
    fun wrap(context: Context, language: Language = Prefs(context).language): Context {
        val override = Configuration().apply {
            fontScale = 0f // "not set": the device's own font size stays in force
            setLocale(language.locale)
        }
        return context.createConfigurationContext(override)
    }
}
