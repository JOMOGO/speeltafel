package app.speeltafel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.speeltafel.ActionTone
import app.speeltafel.BarAction
import app.speeltafel.ChatState
import app.speeltafel.GameState
import app.speeltafel.LogMode
import app.speeltafel.Player
import app.speeltafel.R
import app.speeltafel.StatusBar
import app.speeltafel.TableItem

/*
 * Room in the table header: back takes 48 dp, chat, log and "more" 40 dp each (168 dp in all).
 * The player strip overlaps its avatars: about 90 dp with three players and a one-digit score
 * (measured), about 110 dp with four players and a two-digit score. STRIP_ALL_PLAYERS is the
 * knob if the title gets too little room.
 */

/**
 * Top of the table screen on a tall screen (a phone upright, a tablet), one row high so the board
 * gets the room: the game, whose turn it is with the clock, the players as small avatars with the
 * active ones lit, and the user's own score. Tapping the avatars shows the site's player panels in
 * place of the board, and back. Replaces the site's own top bar.
 */
@Composable
fun GameTopBar(
    game: GameState?,
    gameTitle: String,
    panelsOpen: Boolean,
    onBack: () -> Unit,
    onTogglePanels: () -> Unit,
    onChat: () -> Unit,
    onLog: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val myTurn = game?.myTurn == true
    Surface(color = if (myTurn) scheme.primaryContainer else scheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack)
            GameTitle(game, gameTitle, Modifier.weight(1f))
            if (game != null && game.players.isNotEmpty()) {
                PlayerStrip(game, panelsOpen, onTogglePanels)
            }
            ChatButtons(game?.chat ?: ChatState.None, onChat, onLog)
            MoreButton(onMore)
        }
    }
}

/**
 * Bottom of the table screen on a tall screen: what the player is asked to do and the buttons
 * for it. Only drawn when the site's status bar is plain text and buttons. When the bar holds
 * nothing for the user to do (see [StatusBar.onlySiteHelp]) it folds to one line, and a tap on
 * the status text unfolds it; the site's "next table" control stays on that line as an arrow.
 * A control that only leads back to the list of tables is not drawn at all (see
 * [StatusBar.offersNext]).
 */
@Composable
fun GameActionBar(
    bar: StatusBar,
    myTurn: Boolean,
    onAction: (BarAction) -> Unit,
    onNextTable: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val foldable = bar.onlySiteHelp(myTurn)
    // Folded again whenever the bar becomes foldable anew.
    var unfolded by remember(foldable) { mutableStateOf(false) }
    val folded = foldable && !unfolded
    // Folded with the "next table" arrow in it, the arrow sets the line's height; less padding
    // keeps the bar about as low as a folded bar of text alone.
    val vertical = if (folded && bar.nextAsArrow(folded = true)) 2.dp else 6.dp
    Surface(color = scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                Modifier.padding(start = 16.dp, end = 8.dp, top = vertical, bottom = vertical),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    StatusLine(
                        bar = bar,
                        foldable = foldable,
                        folded = folded,
                        onFold = { unfolded = !unfolded },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!folded && bar.busy.isEmpty() && hasButtons(bar)) {
                        Spacer(Modifier.height(6.dp))
                        BarButtons(bar, onAction, onNextTable)
                    }
                }
                NextTableArrow(bar, folded, onNextTable)
            }
        }
    }
}

/**
 * The whole table header on a low screen (a phone on its side), as one bar over the full width so
 * the board keeps all the height there is: back, the game, the status text with its buttons, the
 * players (in the site's phone layout only; its desktop layout shows its own panels beside the
 * board) and "more". With a status bar the shell cannot draw, the middle stays empty and the page
 * shows its own.
 */
@Composable
fun GameWideBar(
    game: GameState?,
    gameTitle: String,
    panelsOpen: Boolean,
    onBack: () -> Unit,
    onTogglePanels: () -> Unit,
    onChat: () -> Unit,
    onLog: () -> Unit,
    onMore: () -> Unit,
    onAction: (BarAction) -> Unit,
    onNextTable: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val myTurn = game?.myTurn == true
    val bar = game?.bar
    Surface(color = if (myTurn) scheme.primaryContainer else scheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack)
            GameTitle(game, gameTitle, Modifier.widthIn(max = 200.dp))
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (bar != null && bar.native && game?.supported == true) {
                    WideStatus(bar, myTurn, onAction, onNextTable)
                }
            }
            if (game != null && game.mobile && game.players.isNotEmpty()) {
                PlayerStrip(game, panelsOpen, onTogglePanels)
            }
            ChatButtons(game?.chat ?: ChatState.None, onChat, onLog)
            MoreButton(onMore)
        }
    }
}

/** The status text and its buttons on one line, wrapping to a second only when they do not fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WideStatus(
    bar: StatusBar,
    myTurn: Boolean,
    onAction: (BarAction) -> Unit,
    onNextTable: () -> Unit,
) {
    val foldable = bar.onlySiteHelp(myTurn)
    var unfolded by remember(foldable) { mutableStateOf(false) }
    val folded = foldable && !unfolded
    Row(verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            FlowRow(
                Modifier.weight(1f).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusLine(
                    bar = bar,
                    foldable = foldable,
                    folded = folded,
                    onFold = { unfolded = !unfolded },
                    modifier = Modifier.align(Alignment.CenterVertically).padding(end = 6.dp),
                    singleLine = true,
                )
                if (!folded && bar.busy.isEmpty()) {
                    BarButtonItems(bar, onAction, onNextTable)
                }
            }
        }
        NextTableArrow(bar, folded, onNextTable)
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
    }
}

@Composable
private fun MoreButton(onMore: () -> Unit) {
    HeaderButton(rememberVectorPainter(Icons.Filled.MoreVert), stringResource(R.string.more), onClick = onMore)
}

/**
 * The table chat and the game log, each only when the page has it. Each press opens or closes
 * the site's own window (or, for a log that is a column of the page, scrolls to it and back);
 * a tint says it is open, by the page's own account.
 */
@Composable
private fun ChatButtons(chat: ChatState, onChat: () -> Unit, onLog: () -> Unit) {
    if (chat.chat) {
        val unread = if (chat.unread > 0) {
            pluralStringResource(R.plurals.game_chat_unread, chat.unread, chat.unread)
        } else {
            ""
        }
        HeaderButton(
            icon = painterResource(R.drawable.ic_chat),
            description = listOf(stringResource(R.string.game_chat), unread).filter { it.isNotEmpty() }.joinToString(", "),
            clickLabel = stringResource(if (chat.chatOpen) R.string.game_chat_close else R.string.game_chat_open),
            selected = chat.chatOpen,
            badge = chat.unread,
            onClick = onChat,
        )
    }
    if (chat.log) {
        val column = chat.logMode == LogMode.Column
        HeaderButton(
            icon = painterResource(R.drawable.ic_history),
            description = stringResource(R.string.game_log),
            clickLabel = stringResource(
                when {
                    column && chat.logOpen -> R.string.game_log_hide
                    column -> R.string.game_log_show
                    chat.logOpen -> R.string.game_log_close
                    else -> R.string.game_log_open
                }
            ),
            selected = chat.logOpen,
            onClick = onLog,
        )
    }
}

/** Width of the icon buttons at the right of the table header; narrower than usual to leave the title room. */
private val HEADER_BUTTON_WIDTH = 40.dp

/**
 * An icon button of the table header: 40 dp wide and the bar's full 48 dp high. [selected] tints
 * it, as the avatars are tinted while the player panels show; [badge] puts a count on it.
 */
@Composable
private fun HeaderButton(
    icon: Painter,
    description: String,
    onClick: () -> Unit,
    clickLabel: String? = null,
    selected: Boolean = false,
    badge: Int = 0,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .width(HEADER_BUTTON_WIDTH)
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (selected) this.selected = true
            }
            .clickable(
                interactionSource = null,
                indication = ripple(bounded = false, radius = 20.dp),
                onClickLabel = clickLabel,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(if (selected) scheme.secondaryContainer else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            BadgedBox(
                badge = {
                    if (badge > 0) {
                        Badge {
                            Text(if (badge > 99) stringResource(R.string.game_badge_many) else badge.toString())
                        }
                    }
                },
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (selected) scheme.onSecondaryContainer else LocalContentColor.current,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** The game's name with the site's turn header and clock under it. */
@Composable
private fun GameTitle(game: GameState?, gameTitle: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val myTurn = game?.myTurn == true
    Column(modifier) {
        Text(
            gameTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val header = listOfNotNull(
            game?.turnText?.takeIf { it.isNotEmpty() },
            game?.clock?.takeIf { it.isNotEmpty() },
        ).joinToString("  ·  ")
        if (header.isNotEmpty()) {
            Text(
                header,
                style = MaterialTheme.typography.labelLarge,
                color = if (myTurn) scheme.primary else scheme.onSurfaceVariant,
                fontWeight = if (myTurn) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** More players than this and the strip shows only those to move, so the title keeps its room. */
private const val STRIP_ALL_PLAYERS = 4
private const val STRIP_MAX_ACTIVE = 3

/**
 * The players as small overlapping avatars, the ones to move lit and the rest dimmed, followed by
 * the user's own score. Only the user's own: the site's player panels have everyone's. In the
 * site's phone layout a tap shows those panels in place of the board, and a tint says they are
 * showing; in its desktop layout they are in view beside the board already and the strip does
 * nothing.
 */
@Composable
private fun PlayerStrip(game: GameState, panelsOpen: Boolean, onTogglePanels: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val players = game.players
    val shown = if (players.size <= STRIP_ALL_PLAYERS) players else players.filter { it.active }.take(STRIP_MAX_ACTIVE)
    val hidden = players.size - shown.size
    // A spectator has no score of their own.
    val myScore = players.firstOrNull { it.id == game.me && !game.spectator }?.score.orEmpty()
    val shape = RoundedCornerShape(20.dp)
    var modifier = Modifier.padding(horizontal = 2.dp).height(40.dp).clip(shape)
    if (game.mobile) {
        if (panelsOpen) modifier = modifier.background(scheme.secondaryContainer, shape)
        modifier = modifier.clickable(
            onClickLabel = stringResource(if (panelsOpen) R.string.game_show_board else R.string.game_show_panels),
            onClick = onTogglePanels,
        )
    }
    Row(
        modifier.padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        // Overlapping: five players fit in about 90 dp.
        horizontalArrangement = Arrangement.spacedBy((-6).dp),
    ) {
        for (player in shown) {
            if (player.active) {
                // Lit: drawn on top, with a ring in the theme's accent around the player's colour.
                Box(
                    Modifier
                        .zIndex(1f)
                        .background(scheme.surface, CircleShape)
                        .border(2.dp, scheme.primary, CircleShape)
                        .padding(2.dp)
                ) {
                    PlayerAvatar(player, size = 24.dp)
                }
            } else {
                PlayerAvatar(player, size = 22.dp, modifier = Modifier.alpha(0.45f))
            }
        }
        if (hidden > 0) {
            Text(
                stringResource(R.string.game_more_players, hidden),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        if (myScore.isNotEmpty()) {
            val description = stringResource(R.string.game_my_score, myScore)
            Text(
                myScore,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .semantics { contentDescription = description },
            )
        }
    }
}

private fun hasButtons(bar: StatusBar) = bar.actions.isNotEmpty() || bar.nextAsButton(folded = false)

/**
 * The status text, or "busy". When the bar can fold, the text carries an arrow and a tap on it
 * folds or unfolds the buttons; folded, it keeps to one line.
 */
@Composable
private fun StatusLine(
    bar: StatusBar,
    foldable: Boolean,
    folded: Boolean,
    onFold: () -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
) {
    if (bar.busy.isNotEmpty()) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(bar.busy, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    val label = stringResource(if (folded) R.string.game_bar_unfold else R.string.game_bar_fold)
    Row(
        if (foldable) modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = label, onClick = onFold)
        else modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (bar.title.isNotEmpty()) {
            Text(
                bar.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (folded || singleLine) 1 else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (foldable) {
            Icon(
                if (folded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.padding(start = 4.dp).size(20.dp),
            )
        }
    }
}

/** The bar's buttons in rows that wrap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BarButtons(bar: StatusBar, onAction: (BarAction) -> Unit, onNextTable: () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BarButtonItems(bar, onAction, onNextTable)
        }
    }
}

/** The buttons themselves, for a flow row that holds them. */
@Composable
private fun BarButtonItems(bar: StatusBar, onAction: (BarAction) -> Unit, onNextTable: () -> Unit) {
    for (action in bar.actions) {
        val label = when (action.glyph) {
            "undo" -> stringResource(R.string.game_undo)
            "redo" -> stringResource(R.string.game_redo)
            else -> action.label
        }
        ToneButton(label, action.tone, !action.disabled, compact = true) { onAction(action) }
    }
    // The labelled variant of "next table" reads better as a button. Only drawn unfolded.
    if (bar.nextAsButton(folded = false)) {
        ToneButton(bar.nextLabel, ActionTone.Secondary, compact = true, onClick = onNextTable)
    }
}

/** Size of the "next table" arrow in a folded bar, small enough to keep the bar one line high. */
private val FOLDED_ARROW_SIZE = 32.dp

/**
 * The site's "next table" control as an arrow at the right of the bar: its icon-only variant,
 * and while the bar is folded either variant, smaller then. The site's text, when it gives one,
 * is what a screen reader says.
 */
@Composable
private fun NextTableArrow(bar: StatusBar, folded: Boolean, onNextTable: () -> Unit) {
    if (!bar.nextAsArrow(folded)) return
    val description = bar.nextLabel.ifEmpty { stringResource(R.string.game_next_table) }
    Spacer(Modifier.width(8.dp))
    if (folded) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            FilledTonalIconButton(onClick = onNextTable, modifier = Modifier.size(FOLDED_ARROW_SIZE)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = description,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    } else {
        FilledTonalIconButton(onClick = onNextTable) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = description)
        }
    }
}

/** The avatar, wearing the player's colour as a ring. */
@Composable
private fun PlayerAvatar(player: Player, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .background(playerColor(player.color, MaterialTheme.colorScheme.outlineVariant), CircleShape)
            .padding(2.dp)
    ) {
        SiteImage(url = player.avatar, modifier = Modifier.fillMaxSize().clip(CircleShape))
    }
}

/** The site gives player colours as six hex digits; anything else falls back. */
private fun playerColor(hex: String, fallback: Color): Color {
    val digits = hex.trim().removePrefix("#")
    val rgb = if (digits.length == 6) digits.toLongOrNull(16) else null
    return if (rgb == null) fallback else Color(0xFF000000 or rgb)
}

/**
 * Shown instead of the page while a table is being set up, so the site's own loading screen
 * never comes into view. [table] is the list entry that was tapped, when the table was opened
 * from the list.
 */
@Composable
fun TableOpening(table: TableItem?, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.pointerInput(Unit) { detectTapGestures { } },
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(Modifier.fillMaxSize()) {
            IconButton(onClick = onCancel, modifier = Modifier.padding(4.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (table != null && table.box.isNotEmpty()) {
                    SiteImage(
                        url = table.box,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.height(16.dp))
                }
                Text(
                    table?.game?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.table_opening),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                CircularProgressIndicator()
            }
        }
    }
}

/** Height and padding of a button in the table's status bar: smaller than usual, still easy to hit. */
private val COMPACT_BUTTON_HEIGHT = 36.dp
private val COMPACT_BUTTON_PADDING = PaddingValues(horizontal = 14.dp, vertical = 6.dp)

/**
 * A native copy of one of the site's buttons, in the colour role the site gave it. [compact] is
 * the table bar's size: 36 dp high, with a long label wrapping rather than being cut off.
 */
@Composable
internal fun ToneButton(
    label: String,
    tone: ActionTone,
    enabled: Boolean = true,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val modifier = if (compact) Modifier.heightIn(min = COMPACT_BUTTON_HEIGHT) else Modifier
    val padding = if (compact) COMPACT_BUTTON_PADDING else ButtonDefaults.ContentPadding
    val text: @Composable () -> Unit = {
        Text(
            label,
            style = if (compact) MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 16.sp)
            else MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
    when (tone) {
        ActionTone.Secondary -> FilledTonalButton(
            onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = padding,
        ) { text() }
        ActionTone.Alert -> Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            contentPadding = padding,
            colors = ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError),
        ) { text() }
        ActionTone.Primary -> Button(
            onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = padding,
        ) { text() }
    }
}
