package app.speeltafel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.speeltafel.GameInfo
import app.speeltafel.R

enum class GameFilter(val label: Int) {
    All(R.string.games_all),
    Favorites(R.string.games_favorites),
    Played(R.string.games_played),
}

/**
 * The games catalogue as a native, searchable grid. Every signed-in page of the site holds the
 * catalogue, so this screen needs no page of its own. Tapping a game opens the new-game screen.
 * The search, the filter and the scroll position ([grid]) are kept by the caller, so they are
 * still there when the user comes back from a game.
 */
@Composable
fun GamesScreen(
    /** Empty while the catalogue has not been read from the site yet. */
    games: List<GameInfo>,
    query: String,
    onQuery: (String) -> Unit,
    filter: GameFilter,
    onFilter: (GameFilter) -> Unit,
    grid: LazyGridState,
    onOpen: (GameInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasFavorites = remember(games) { games.any { it.favorite } }
    val hasPlayed = remember(games) { games.any { it.lastPlayed } }

    // Favourites first, then by how much a game is played; a search orders by name.
    val shown = remember(games, query, filter) {
        val needle = query.trim()
        games.asSequence()
            .filter {
                when (filter) {
                    GameFilter.All -> true
                    GameFilter.Favorites -> it.favorite
                    GameFilter.Played -> it.lastPlayed
                }
            }
            .filter { needle.isEmpty() || it.title.contains(needle, ignoreCase = true) }
            .sortedWith(
                if (needle.isEmpty()) compareByDescending<GameInfo> { it.favorite }.thenByDescending { it.recent }
                else compareBy { it.title.lowercase() }
            )
            .toList()
    }

    Surface(
        // The page underneath must not receive touches meant for this screen.
        modifier = modifier.pointerInput(Unit) { detectTapGestures { } },
        color = MaterialTheme.colorScheme.background,
    ) {
        if (games.isEmpty()) {
            Column(Modifier.fillMaxSize()) {
                ScreenTitle(Modifier.padding(start = 20.dp, top = 16.dp))
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            return@Surface
        }
        LazyVerticalGrid(
            // Two tiles across on a phone, more on wider screens.
            state = grid,
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Title, search and filters scroll away with the tiles: on a screen with little
            // height (a phone on its side) they would otherwise leave no room for the games.
            item(key = "#header", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    ScreenTitle(Modifier.padding(start = 4.dp, bottom = 12.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.games_search)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { onQuery("") }) {
                                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.close))
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (option in GameFilter.entries) {
                            if (option == GameFilter.Favorites && !hasFavorites) continue
                            if (option == GameFilter.Played && !hasPlayed) continue
                            FilterChip(
                                selected = filter == option,
                                onClick = { onFilter(option) },
                                label = { Text(stringResource(option.label)) },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            pluralStringResource(R.plurals.games_count, shown.size, shown.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(shown, key = { it.name }) { game -> GameTile(game, onClick = { onOpen(game) }) }
        }
    }
}

@Composable
private fun ScreenTitle(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.nav_play),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = modifier,
    )
}

@Composable
private fun GameTile(game: GameInfo, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
    ) {
        Box {
            SiteImage(
                url = game.boxUrl,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(10.dp),
            )
            if (game.favorite) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = stringResource(R.string.games_favorites),
                    tint = scheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            Text(
                game.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                gameFacts(game),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (game.premium || game.beta) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (game.premium) Badge(stringResource(R.string.games_premium))
                    if (game.beta) Badge(stringResource(R.string.games_beta))
                }
            }
        }
    }
}

@Composable
internal fun Badge(label: String) {
    val scheme = MaterialTheme.colorScheme
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = scheme.onSecondaryContainer,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(scheme.secondaryContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun gameFacts(game: GameInfo): String {
    val players = when {
        game.maxPlayers <= 0 -> ""
        game.minPlayers == game.maxPlayers -> pluralStringResource(R.plurals.games_players, game.maxPlayers, game.maxPlayers)
        else -> stringResource(R.string.games_players_range, game.minPlayers, game.maxPlayers)
    }
    val time = if (game.duration > 0) stringResource(R.string.games_minutes, game.duration) else ""
    return listOf(players, time).filter { it.isNotEmpty() }.joinToString("  ·  ")
}
