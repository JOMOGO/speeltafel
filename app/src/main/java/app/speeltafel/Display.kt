package app.speeltafel

import androidx.annotation.StringRes

/**
 * The switches under More → Display: what the app's own screens show. Each has the name it is
 * stored under, its title and explanation in the dialog, and the value it has until the user
 * changes it. A new switch is one more entry here, plus its texts and the place that reads it.
 */
enum class DisplayOption(
    val key: String,
    @StringRes val title: Int,
    @StringRes val hint: Int,
    val default: Boolean,
) {
    /** The row under each card on My tables with the players' avatars and names. */
    TablePlayers(
        key = "display_table_players",
        title = R.string.display_table_players,
        hint = R.string.display_table_players_hint,
        default = true,
    ),
}

/** One of the values a [DisplayChoice] can take: the code it is stored under and its name in the dialog. */
interface ChoiceValue {
    val code: String

    @get:StringRes
    val label: Int
}

/**
 * The choices under More → Display that take one of several values, shown above the switches.
 * Each has the name it is stored under, its title, its values in the order they are offered,
 * and the value it has until the user picks another. A stored code that is not one of [options]
 * counts as [default].
 */
enum class DisplayChoice(
    val key: String,
    @StringRes val title: Int,
    val options: List<ChoiceValue>,
    val default: ChoiceValue,
) {
    /** Light or dark for the app's own screens, or whatever Android is set to. */
    Theme(
        key = "display_theme",
        title = R.string.display_theme,
        options = ThemeChoice.entries,
        default = ThemeChoice.DEFAULT,
    ),
}

/** The colours of the app's own screens. The site's pages are not affected. */
enum class ThemeChoice(override val code: String, @StringRes override val label: Int) : ChoiceValue {
    System("system", R.string.display_theme_system),
    Light("light", R.string.display_theme_light),
    Dark("dark", R.string.display_theme_dark),
    ;

    /** Whether the app's own screens are dark, given whether Android itself is in dark mode. */
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }

    companion object {
        /** Follows Android, as the app did before there was a choice. */
        val DEFAULT = System
    }
}

/**
 * The state of every display switch and choice. Only what the user changed is held; anything
 * else has its default, so a setting added later starts at its default for everyone.
 */
class DisplaySettings private constructor(
    private val flags: Map<DisplayOption, Boolean>,
    private val choices: Map<DisplayChoice, String>,
) {
    constructor() : this(emptyMap(), emptyMap())

    operator fun get(option: DisplayOption): Boolean = flags[option] ?: option.default

    operator fun get(choice: DisplayChoice): ChoiceValue =
        choices[choice]?.let { code -> choice.options.firstOrNull { it.code == code } } ?: choice.default

    /** The chosen theme; [DisplayChoice.Theme] only ever holds a [ThemeChoice]. */
    val theme: ThemeChoice get() = this[DisplayChoice.Theme] as ThemeChoice

    /** A copy with [option] set to [on]; everything else stays as it is. */
    fun with(option: DisplayOption, on: Boolean): DisplaySettings = DisplaySettings(flags + (option to on), choices)

    /** A copy with [choice] set to [value]; everything else stays as it is. */
    fun with(choice: DisplayChoice, value: ChoiceValue): DisplaySettings {
        require(value in choice.options) { "${value.code} is not a value of ${choice.name}" }
        return DisplaySettings(flags, choices + (choice to value.code))
    }

    override fun equals(other: Any?): Boolean =
        other is DisplaySettings &&
            DisplayOption.entries.all { this[it] == other[it] } &&
            DisplayChoice.entries.all { this[it] == other[it] }

    override fun hashCode(): Int =
        (DisplayOption.entries.map { this[it] } + DisplayChoice.entries.map { this[it].code }).hashCode()

    companion object {
        /**
         * Reads every setting: [flag] gives the stored value of a switch's key and [text] that of
         * a choice's key, each null when nothing is stored.
         */
        fun read(flag: (String) -> Boolean?, text: (String) -> String?): DisplaySettings = DisplaySettings(
            DisplayOption.entries.mapNotNull { option -> flag(option.key)?.let { option to it } }.toMap(),
            DisplayChoice.entries.mapNotNull { choice -> text(choice.key)?.let { choice to it } }.toMap(),
        )
    }
}
