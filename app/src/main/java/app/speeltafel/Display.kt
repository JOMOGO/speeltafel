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

/**
 * The state of every display switch. Only what the user changed is held; anything else has its
 * default, so a switch added later starts at its default for everyone.
 */
class DisplaySettings private constructor(private val values: Map<DisplayOption, Boolean>) {
    constructor() : this(emptyMap())

    operator fun get(option: DisplayOption): Boolean = values[option] ?: option.default

    /** A copy with [option] set to [on]; the other switches stay as they are. */
    fun with(option: DisplayOption, on: Boolean): DisplaySettings = DisplaySettings(values + (option to on))

    override fun equals(other: Any?): Boolean =
        other is DisplaySettings && DisplayOption.entries.all { this[it] == other[it] }

    override fun hashCode(): Int = DisplayOption.entries.map { this[it] }.hashCode()

    companion object {
        /** Reads every switch through [stored], which gives the stored value for a key, or null when there is none. */
        fun read(stored: (String) -> Boolean?): DisplaySettings =
            DisplaySettings(DisplayOption.entries.mapNotNull { option -> stored(option.key)?.let { option to it } }.toMap())
    }
}
