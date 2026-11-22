package app.speeltafel.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.speeltafel.ActionTone
import app.speeltafel.BarAction
import app.speeltafel.GameState
import app.speeltafel.Player
import app.speeltafel.R
import app.speeltafel.StatusBar
import app.speeltafel.TableItem

/**
 * Top of the table screen on a tall screen: the game, whose turn it is with the clock, and
 * every player with score and thinking time. Replaces the site's own top bar and the player
 * panels' headers.
 */
@Composable
fun GameTopBar(
    game: GameState?,
    gameTitle: String,
    panelsOpen: Boolean,
    onBack: () -> Unit,
    onTogglePanels: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val myTurn = game?.myTurn == true
    Surface(color = if (myTurn) scheme.primaryContainer else scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)) {
            GameHeader(game, gameTitle, panelsOpen, onBack, onTogglePanels, onMore)
            val players = game?.players.orEmpty()
            if (players.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    items(players, key = { it.id }) { player ->
                        PlayerChip(player, isMe = player.id == game?.me, onClick = onTogglePanels)
                    }
                }
            }
        }
    }
}

/**
 * Bottom of the table screen on a tall screen: what the player is asked to do and the buttons
 * for it, as large native controls. Only drawn when the site's status bar is plain text and
 * buttons.
 */
@Composable
fun GameActionBar(
    bar: StatusBar,
    onAction: (BarAction) -> Unit,
    onNextTable: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
            StatusContent(
                bar, onAction, onNextTable,
                Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            )
        }
    }
}

/**
 * The same controls as one column beside the board, for a screen that is wide or not tall
 * (a phone on its side, a tablet): header, players, and the status text with its buttons at
 * the bottom. With the two bars above and below, a phone on its side would have half its
 * height left for the board.
 */
@Composable
fun GameSidePanel(
    game: GameState?,
    gameTitle: String,
    panelsOpen: Boolean,
    onBack: () -> Unit,
    onTogglePanels: () -> Unit,
    onMore: () -> Unit,
    onAction: (BarAction) -> Unit,
    onNextTable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val myTurn = game?.myTurn == true
    Surface(modifier, color = scheme.surfaceContainer) {
        Column(Modifier.fillMaxSize()) {
            Surface(color = if (myTurn) scheme.primaryContainer else scheme.surfaceContainer) {
                GameHeader(game, gameTitle, panelsOpen, onBack, onTogglePanels, onMore)
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // In the site's desktop layout its own player panels are in view beside the board
                // as well; the list here still shows at a glance whose turn it is, and the
                // column has the room.
                for (player in game?.players.orEmpty()) {
                    PlayerRow(player, isMe = player.id == game?.me)
                }
            }
            val bar = game?.bar
            if (bar != null && bar.native && game?.supported == true) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                StatusContent(
                    bar, onAction, onNextTable,
                    Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun GameHeader(
    game: GameState?,
    gameTitle: String,
    panelsOpen: Boolean,
    onBack: () -> Unit,
    onTogglePanels: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val myTurn = game?.myTurn == true
    Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Column(Modifier.weight(1f)) {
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
        if (game?.mobile == true) {
            IconButton(onClick = onTogglePanels) {
                Icon(
                    if (panelsOpen) Icons.Filled.Close else Icons.Filled.Person,
                    contentDescription = stringResource(
                        if (panelsOpen) R.string.game_show_board else R.string.game_show_panels
                    ),
                )
            }
        }
        IconButton(onClick = onMore) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
        }
    }
}

/** The status text (or "busy") with the buttons under it, and the site's "next table" control. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusContent(
    bar: StatusBar,
    onAction: (BarAction) -> Unit,
    onNextTable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (bar.busy.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(bar.busy, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                if (bar.title.isNotEmpty()) {
                    Text(bar.title, style = MaterialTheme.typography.bodyLarge)
                }
                val labelledNext = bar.next.isNotEmpty() && bar.nextLabel.isNotEmpty()
                if (bar.actions.isNotEmpty() || labelledNext) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (action in bar.actions) {
                            val label = when (action.glyph) {
                                "undo" -> stringResource(R.string.game_undo)
                                "redo" -> stringResource(R.string.game_redo)
                                else -> action.label
                            }
                            ToneButton(label, action.tone, !action.disabled) { onAction(action) }
                        }
                        // The labelled variant of "next table" reads better as a button.
                        if (labelledNext) ToneButton(bar.nextLabel, ActionTone.Secondary, onClick = onNextTable)
                    }
                }
            }
        }
        if (bar.next.isNotEmpty() && bar.nextLabel.isEmpty()) {
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onClick = onNextTable) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.game_next_table),
                )
            }
        }
    }
}

@Composable
private fun PlayerChip(player: Player, isMe: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (player.active) scheme.primary else scheme.surface,
        contentColor = if (player.active) scheme.onPrimary else scheme.onSurface,
        border = if (player.active) null else BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerAvatar(player)
            Spacer(Modifier.width(6.dp))
            Text(
                player.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.widthIn(max = 110.dp),
            )
            PlayerFigures(player, dim = (if (player.active) scheme.onPrimary else scheme.onSurfaceVariant))
        }
    }
}

/** One player as a full-width row, for the side column. */
@Composable
private fun PlayerRow(player: Player, isMe: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (player.active) scheme.primary else scheme.surface,
        contentColor = if (player.active) scheme.onPrimary else scheme.onSurface,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayerAvatar(player)
            Spacer(Modifier.width(8.dp))
            Text(
                player.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            PlayerFigures(player, dim = (if (player.active) scheme.onPrimary else scheme.onSurfaceVariant))
        }
    }
}

/** The avatar, wearing the player's colour as a ring. */
@Composable
private fun PlayerAvatar(player: Player) {
    Box(
        Modifier
            .size(28.dp)
            .background(playerColor(player.color, MaterialTheme.colorScheme.outlineVariant), CircleShape)
            .padding(2.dp)
    ) {
        SiteImage(url = player.avatar, modifier = Modifier.size(24.dp).clip(CircleShape))
    }
}

/** Score and thinking time, when the site shows them. */
@Composable
private fun PlayerFigures(player: Player, dim: Color) {
    if (player.score.isNotEmpty()) {
        Spacer(Modifier.width(6.dp))
        Text(player.score, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
    if (player.timer.isNotEmpty()) {
        Spacer(Modifier.width(6.dp))
        Text(player.timer, style = MaterialTheme.typography.labelSmall, color = dim.copy(alpha = 0.85f))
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

/** A native copy of one of the site's buttons, in the colour role the site gave it. */
@Composable
internal fun ToneButton(label: String, tone: ActionTone, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    when (tone) {
        ActionTone.Secondary -> FilledTonalButton(onClick = onClick, enabled = enabled) { Text(label) }
        ActionTone.Alert -> Button(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError),
        ) { Text(label) }
        ActionTone.Primary -> Button(onClick = onClick, enabled = enabled) { Text(label) }
    }
}
