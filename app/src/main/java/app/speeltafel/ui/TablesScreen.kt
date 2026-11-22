package app.speeltafel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.speeltafel.R
import app.speeltafel.Site
import app.speeltafel.TableItem
import app.speeltafel.TablePlayer
import coil.compose.AsyncImage

/**
 * The user's tables as a native list, fed by the site's own "games in progress" page that stays
 * loaded underneath. Tables waiting for the user come first.
 */
@Composable
fun TablesScreen(
    tables: List<TableItem>,
    /** True while the list shown is the kept one and the site's page is still being read. */
    refreshing: Boolean,
    onOpen: (TableItem) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mine = remember(tables) { tables.filter { it.myTurn } }
    val others = remember(tables) { tables.filterNot { it.myTurn } }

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
                if (refreshing && tables.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxSize())
            }
            if (tables.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (refreshing) {
                        CircularProgressIndicator()
                    } else {
                        Text(
                            stringResource(R.string.tables_none),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                return@Column
            }
            LazyVerticalGrid(
                // One column on a phone, more on wider screens.
                columns = GridCells.Adaptive(minSize = 320.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (mine.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader(stringResource(R.string.tables_my_turn), mine.size)
                    }
                    items(mine, key = { it.id }) { TableCard(it, onClick = { onOpen(it) }) }
                }
                if (others.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader(stringResource(R.string.tables_waiting), others.size)
                    }
                    items(others, key = { it.id }) { TableCard(it, onClick = { onOpen(it) }) }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Row(Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun TableCard(table: TableItem, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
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
        if (table.players.isNotEmpty()) {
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
