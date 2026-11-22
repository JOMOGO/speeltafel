package app.speeltafel.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.speeltafel.DisplayOption
import app.speeltafel.DisplaySettings
import app.speeltafel.R
import app.speeltafel.Site
import app.speeltafel.TableFilter
import app.speeltafel.TableItem
import app.speeltafel.TablePlayer
import app.speeltafel.TablesContent
import app.speeltafel.TablesView
import coil.compose.AsyncImage

/**
 * The user's tables as a native list, fed by the site's own "games in progress" page that stays
 * loaded underneath. Tables waiting for the user come first.
 *
 * The list on screen is the last one taken from the page. Reading the page again (back from a
 * table, Refresh, back to this tab) leaves it as it is under a thin bar; when the new list comes,
 * only what changed moves, as every card and heading has a key of its own.
 */
@Composable
fun TablesScreen(
    /** The list the shell has; see [TablesView.of] for [known] and [fresh]. */
    tables: List<TableItem>,
    known: Boolean,
    fresh: Boolean,
    /**
     * The game the list is filtered on, "" for all. Kept by the caller: this screen leaves the
     * composition whenever a table is open, and the choice must outlast that.
     */
    gameFilter: String,
    onGameFilter: (String) -> Unit,
    /** Kept by the caller for the same reason, so the list is where it was on coming back. */
    grid: LazyGridState,
    /** The user's display switches (More → Display). */
    display: DisplaySettings,
    onOpen: (TableItem) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = remember(tables, known, fresh, gameFilter) { TablesView.of(tables, known, fresh, gameFilter) }
    val filter = view.filter
    val mine = remember(filter) { filter.shown.filter { it.myTurn } }
    val others = remember(filter) { filter.shown.filterNot { it.myTurn } }
    val showPlayers = display[DisplayOption.TablePlayers]
    // A game that has no tables left in a list just taken from the page is no longer a choice:
    // back to all. A page that is still drawing its list never gets that far (see TableRead).
    LaunchedEffect(view.dropChoice) {
        if (view.dropChoice) onGameFilter("")
    }

    Surface(
        // The page underneath must not receive touches meant for this screen.
        modifier = modifier.pointerInput(Unit) { detectTapGestures { } },
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.nav_tables),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onReload) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.action_reload))
                }
            }
            // Room is always kept for the line, so the list does not jump when a refresh ends.
            Box(Modifier.fillMaxWidth().height(3.dp)) {
                if (view.refreshing) LinearProgressIndicator(Modifier.fillMaxSize())
            }
            when (view.content) {
                TablesContent.Loading -> {
                    LoadingPlaceholder()
                    return@Column
                }
                TablesContent.Empty -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.tables_none),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    return@Column
                }
                TablesContent.List -> Unit
            }
            LazyVerticalGrid(
                // One column on a phone, more on wider screens.
                columns = GridCells.Adaptive(minSize = 320.dp),
                state = grid,
                contentPadding = PaddingValues(start = LIST_SIDE_PADDING, end = LIST_SIDE_PADDING, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Every entry has a key of its own, so a new list that is the same leaves all of
                // it in place, and a table that changes turn is the only card that moves.
                // Scrolls away with the list, as the filters on the games screen do: on a screen
                // with little height (a phone on its side) it would otherwise take the room.
                if (filter.options.isNotEmpty()) {
                    item(key = "#filter", span = { GridItemSpan(maxLineSpan) }) {
                        GameFilterRow(filter, total = tables.size, onSelect = onGameFilter)
                    }
                }
                // Moves slide; nothing fades, so an entry that stays never flickers.
                if (mine.isNotEmpty()) {
                    item(key = "#mine", span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader(
                            stringResource(R.string.tables_my_turn),
                            mine.size,
                            Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                        )
                    }
                    items(mine, key = { "t:" + it.id }) {
                        TableCard(it, showPlayers, { onOpen(it) }, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                    }
                }
                if (others.isNotEmpty()) {
                    item(key = "#others", span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader(
                            stringResource(R.string.tables_waiting),
                            others.size,
                            Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                        )
                    }
                    items(others, key = { "t:" + it.id }) {
                        TableCard(it, showPlayers, { onOpen(it) }, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                    }
                }
            }
        }
    }
}

/**
 * Before the first list has been read since the app started: the outline of a few cards, still,
 * under the thin bar. Not "no tables": that is not known yet.
 */
@Composable
private fun LoadingPlaceholder() {
    val description = stringResource(R.string.tables_loading)
    val block = MaterialTheme.colorScheme.surfaceContainer
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = LIST_SIDE_PADDING, vertical = 16.dp)
            .semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(3) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(block.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
            )
        }
    }
}

/** Room the list keeps at its sides, which the filter row scrolls through to the screen's edges. */
private val LIST_SIDE_PADDING = 16.dp

/**
 * One chip for all tables and one per game, with how many tables each has, in a row that
 * scrolls sideways. One choice at a time, as with the filters on the games screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameFilterRow(filter: TableFilter, total: Int, onSelect: (String) -> Unit) {
    // A choice made earlier may be far to the right; bring it into view on coming back.
    val selectedChip = remember { BringIntoViewRequester() }
    LaunchedEffect(filter.selected) {
        if (filter.selected.isNotEmpty()) selectedChip.bringIntoView()
    }
    Row(
        Modifier
            .bleed(LIST_SIDE_PADDING)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = LIST_SIDE_PADDING),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GameChip(stringResource(R.string.tables_all), total, selected = filter.selected.isEmpty()) { onSelect("") }
        for (option in filter.options) {
            val selected = option.game == filter.selected
            GameChip(
                option.game,
                option.count,
                selected = selected,
                modifier = if (selected) Modifier.bringIntoViewRequester(selectedChip) else Modifier,
            ) { onSelect(option.game) }
        }
    }
}

@Composable
private fun GameChip(label: String, count: Int, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        label = {
            Text(label, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            Text(
                count.toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        },
    )
}

/**
 * Lets the content run [horizontal] past the sides of its slot, for a row that scrolls sideways
 * inside a list with padding at its sides: the row then scrolls to the screen's edges.
 */
private fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val side = horizontal.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.maxWidth + 2 * side, maxWidth = constraints.maxWidth + 2 * side)
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-side, 0) }
}

@Composable
private fun SectionHeader(title: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun TableCard(table: TableItem, showPlayers: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (table.myTurn) scheme.primaryContainer else scheme.surfaceContainer,
            contentColor = if (table.myTurn) scheme.onPrimaryContainer else scheme.onSurface,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SiteImage(
                url = table.box,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        table.game,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    sectionLabel(table.section)?.let { label ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .background(scheme.surface.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (table.status.isNotEmpty()) {
                    Text(
                        table.status,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (table.myTurn) FontWeight.Bold else FontWeight.Normal,
                        color = if (table.myTurn) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                table.progress?.let { fraction ->
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.weight(1f).height(4.dp).clip(CircleShape),
                            trackColor = scheme.surface.copy(alpha = 0.7f),
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${(fraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (table.info.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        table.info,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // The divider goes with the row: switched off, the card ends under its own text.
        if (showPlayers && table.players.isNotEmpty()) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                for (player in table.players) PlayerTag(player)
            }
        }
    }
}

private fun sectionLabel(section: String): Int? = when (section) {
    "arena" -> R.string.tables_arena
    "tournament" -> R.string.tables_tournament
    else -> null
}

@Composable
private fun PlayerTag(player: TablePlayer) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SiteImage(url = player.avatar, modifier = Modifier.size(24.dp).clip(CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(player.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** An image from the site's static media host; anything else is left as a neutral block. */
@Composable
internal fun SiteImage(url: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val allowed = remember(url) { url.isNotEmpty() && Site.isStaticImage(url) }
    val block = modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
    if (allowed) {
        AsyncImage(model = url, contentDescription = null, contentScale = contentScale, modifier = block)
    } else {
        Box(block)
    }
}
