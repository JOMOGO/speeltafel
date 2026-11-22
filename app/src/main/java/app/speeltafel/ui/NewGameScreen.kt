package app.speeltafel.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.speeltafel.GameInfo
import app.speeltafel.GamePanel
import app.speeltafel.NewGameFlow
import app.speeltafel.OptionKind
import app.speeltafel.PanelAction
import app.speeltafel.PanelMenu
import app.speeltafel.PanelOption
import app.speeltafel.PanelStatus
import app.speeltafel.R

/**
 * What the new-game screen asks of the page. Every one of them is only ever called from the
 * user's own tap on the screen; ShellApp sends the command and checks the answer (see NewGame.kt).
 */
class NewGameActions(
    /** Opens the page's menu of a part ("kind", "mode", "players", "opt:<n>"). */
    val openMenu: (part: String) -> Unit,
    /** Closes the menu shown as the app's own list. */
    val closeMenu: (part: String) -> Unit,
    /** Picks the choice at a position, which reads a text, from the open menu. */
    val pick: (part: String, index: Int, item: String, selected: Boolean) -> Unit,
    /** Sets a switch or checkbox ("speedAny", "opt:<n>", "opt:<n>:any"). */
    val toggle: (part: String, on: Boolean) -> Unit,
    /** Moves the speed bar to a segment. */
    val speed: (to: Int) -> Unit,
    /** Folds "tables" or "options" open or shut. */
    val section: (part: String, open: Boolean) -> Unit,
    /** Presses "learn", "play", "start", "favorite" or "join:<n>". */
    val press: (part: String, label: String) -> Unit,
    /** Shows the page on a part. */
    val reveal: (part: String) -> Unit,
    /** Shows the page for reference. */
    val about: () -> Unit,
)

/**
 * The app's own screen for the site's page of one game: the game from the catalogue at the top,
 * then, for a game never played, Learn and Play, and for a game played before the site's panel
 * to start a table: kind, mode, players, speed, options, waiting tables, and Start fixed at the
 * bottom. With a lot of width or little height the header and Start go left, the settings right.
 *
 * [panel] is the page as the bridge reads it; while it is not usable the header shows with a
 * spinner. A part the user had to change on the page ([NewGameFlow.viaPage]) is a row that
 * shows its value and leads to the page.
 */
@Composable
fun NewGameScreen(
    game: GameInfo?,
    panel: GamePanel?,
    flow: NewGameFlow,
    wide: Boolean,
    /** The scroll position of the settings, kept by the caller so it outlasts a look at the page. */
    scroll: ScrollState,
    onBack: () -> Unit,
    onMore: () -> Unit,
    actions: NewGameActions,
    modifier: Modifier = Modifier,
) {
    val ready = panel?.usable == true
    val quickPlay = ready && panel?.status == PanelStatus.QuickPlay
    Surface(
        // The page underneath must not receive touches meant for this screen.
        modifier = modifier.pointerInput(Unit) { detectTapGestures { } },
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize()) {
            NewGameTopBar(onBack = onBack, onMore = onMore)
            // While a command waits for the page's answer, every control waits with it.
            Box(Modifier.fillMaxWidth().height(3.dp)) {
                if (flow.busy) LinearProgressIndicator(Modifier.fillMaxSize())
            }
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.weight(0.42f).fillMaxHeight()) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            GameHeader(game, panel, flow, actions)
                        }
                        if (quickPlay) StartBar(panel!!, flow, actions)
                    }
                    VerticalDivider()
                    Column(Modifier.weight(0.58f).fillMaxHeight().verticalScroll(scroll)) {
                        Body(panel, flow, actions)
                    }
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                    GameHeader(game, panel, flow, actions)
                    HorizontalDivider()
                    Body(panel, flow, actions)
                }
                if (quickPlay) StartBar(panel!!, flow, actions)
            }
        }
    }
    if (ready) MenuSheet(panel!!, flow, actions)
}

@Composable
private fun NewGameTopBar(onBack: () -> Unit, onMore: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(
                stringResource(R.string.newgame_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
                maxLines = 1,
            )
            IconButton(onClick = onMore) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
            }
        }
    }
}

/**
 * The slim bar over the page while it is shown for one part or for reference: the only way
 * back is to the app's own overview.
 */
@Composable
fun PageBackBar(onBack: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .height(48.dp)
                .clickable(onClick = onBack),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Text(
                stringResource(R.string.newgame_back_overview),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The game as the catalogue has it, so it is on screen at once; the page adds its tags and the heart. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameHeader(game: GameInfo?, panel: GamePanel?, flow: NewGameFlow, actions: NewGameActions) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            SiteImage(
                url = game?.boxUrl.orEmpty(),
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    game?.title.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (game != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(gameFacts(game), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (panel?.usable == true && panel.favorite) {
                        val on = game?.favorite == true
                        IconButton(
                            onClick = {
                                if (flow.viaPage("favorite")) actions.reveal("favorite") else actions.press("favorite", "")
                            },
                            enabled = !flow.busy,
                        ) {
                            Icon(
                                if (on) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = stringResource(if (on) R.string.newgame_favorite_remove else R.string.newgame_favorite_add),
                                tint = if (on) scheme.error else scheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (game?.premium == true) Badge(stringResource(R.string.games_premium))
                    if (game?.beta == true) Badge(stringResource(R.string.games_beta))
                }
            }
        }
        // The page's own tags, for display; one the catalogue badges already show is left out.
        val badges = listOfNotNull(
            stringResource(R.string.games_premium).takeIf { game?.premium == true },
            stringResource(R.string.games_beta).takeIf { game?.beta == true },
        )
        val tags = panel?.tags.orEmpty().filter { t -> badges.none { it.equals(t, ignoreCase = true) } }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tag in tags) {
                    Text(
                        tag,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .border(BorderStroke(1.dp, scheme.outlineVariant), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Body(panel: GamePanel?, flow: NewGameFlow, actions: NewGameActions) {
    when {
        panel?.usable != true -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        panel.status == PanelStatus.Initial -> Column {
            LearnPlay(panel, flow, actions)
            AboutRow(flow, actions)
        }
        else -> Column {
            Settings(panel, flow, actions)
            AboutRow(flow, actions)
        }
    }
}

/** A game never played: the page's two big buttons. */
@Composable
private fun LearnPlay(panel: GamePanel, flow: NewGameFlow, actions: NewGameActions) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        panel.learn?.let { b ->
            PressButton(
                text = stringResource(R.string.newgame_learn),
                part = "learn",
                enabled = !b.disabled,
                filled = false,
                flow = flow,
                onPress = { actions.press("learn", b.label) },
                onPage = { actions.reveal("learn") },
                modifier = Modifier.weight(1f),
            )
        }
        panel.play?.let { b ->
            PressButton(
                text = stringResource(R.string.newgame_play),
                part = "play",
                enabled = !b.disabled,
                filled = true,
                flow = flow,
                onPress = { actions.press("play", b.label) },
                onPage = { actions.reveal("play") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Start, fixed at the bottom of a played game's panel. */
@Composable
private fun StartBar(panel: GamePanel, flow: NewGameFlow, actions: NewGameActions) {
    val start = panel.start ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        PressButton(
            text = stringResource(R.string.newgame_start),
            part = "start",
            enabled = !start.disabled,
            filled = true,
            flow = flow,
            onPress = { actions.press("start", start.label) },
            onPage = { actions.reveal("start") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/**
 * One of the page's buttons that take the user somewhere. Shows that it is busy while the press
 * waits for the page; once handed to the page, it leads there instead.
 */
@Composable
private fun PressButton(
    text: String,
    part: String,
    enabled: Boolean,
    filled: Boolean,
    flow: NewGameFlow,
    onPress: () -> Unit,
    onPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onPageNow = flow.viaPage(part)
    val pressing = flow.pending?.let { it.action == PanelAction.Press && it.part == part } == true
    val content: @Composable () -> Unit = {
        if (pressing) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, maxLines = 1)
                if (onPageNow) Text(stringResource(R.string.newgame_on_page), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    val click = if (onPageNow) onPage else onPress
    val on = enabled && !flow.busy
    if (filled) {
        Button(onClick = click, enabled = on, modifier = modifier.heightIn(min = 52.dp)) { content() }
    } else {
        OutlinedButton(onClick = click, enabled = on, modifier = modifier.heightIn(min = 52.dp)) { content() }
    }
}

/** The panel of a game played before, as rows. */
@Composable
private fun Settings(panel: GamePanel, flow: NewGameFlow, actions: NewGameActions) {
    val enabled = !flow.busy
    panel.kind?.let {
        MenuRow(stringResource(R.string.newgame_kind), it.label, "kind", flow, actions)
    }
    panel.mode?.let {
        MenuRow(stringResource(R.string.newgame_mode), it.label, "mode", flow, actions)
    }
    panel.players?.let { p ->
        val seats = when {
            p.taken + p.free == 0 -> ""
            p.taken <= 1 -> stringResource(R.string.newgame_seats_you, p.free)
            else -> stringResource(R.string.newgame_seats, p.taken, p.free)
        }
        MenuRow(stringResource(R.string.newgame_players), p.label, "players", flow, actions, extra = seats)
    }
    panel.speed?.let { s ->
        if (flow.viaPage("speed") || s.index < 0 || s.segments <= 0) {
            PageRow(stringResource(R.string.newgame_speed), listOf(s.label, s.duration).filter { it.isNotBlank() }.joinToString(" · "), "speed", actions, enabled)
        } else {
            SpeedRow(s.segments, s.index, s.label, s.duration, enabled, actions)
        }
        s.any?.let { any ->
            if (flow.viaPage("speedAny")) {
                PageRow(stringResource(R.string.newgame_any), onOff(any), "speedAny", actions, enabled, indent = true)
            } else {
                SwitchRow(stringResource(R.string.newgame_any), any, enabled) { actions.toggle("speedAny", !any) }
            }
        }
    }
    panel.options?.let { o ->
        SectionTitle(stringResource(R.string.newgame_options))
        when {
            flow.viaPage("options") && !o.open ->
                PageRow(stringResource(R.string.newgame_options_show), "", "options", actions, enabled)
            !o.open -> NavRow(stringResource(R.string.newgame_options_show), "", enabled, trailingDown = true) {
                actions.section("options", true)
            }
            else -> for (item in o.items) OptionRow(item, flow, actions)
        }
    }
    panel.waiting?.let { w -> WaitingTables(w, flow, actions) }
}

@Composable
private fun onOff(on: Boolean): String = stringResource(if (on) R.string.newgame_on else R.string.newgame_off)

/** A part with a menu of the page: tap opens it, and its choices come up as the app's own list. */
@Composable
private fun MenuRow(title: String, value: String, part: String, flow: NewGameFlow, actions: NewGameActions, extra: String = "") {
    val shown = listOf(value, extra).filter { it.isNotBlank() }.joinToString(" · ")
    if (flow.viaPage(part)) {
        PageRow(title, shown, part, actions, !flow.busy)
    } else {
        NavRow(title, shown, !flow.busy) { actions.openMenu(part) }
    }
}

@Composable
private fun NavRow(title: String, value: String, enabled: Boolean, trailingDown: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (value.isNotBlank()) {
            { Text(value, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) }
        } else {
            null
        },
        trailingContent = {
            Icon(
                if (trailingDown) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
            )
        },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    )
}

/** A part left to the page: its value as the page shows it, and a way there. */
@Composable
private fun PageRow(title: String, value: String, part: String, actions: NewGameActions, enabled: Boolean, indent: Boolean = false) {
    val hint = stringResource(R.string.newgame_on_page)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(listOf(value, hint).filter { it.isNotBlank() }.joinToString(" · ")) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.clickable(enabled = enabled) { actions.reveal(part) }.padding(start = if (indent) 16.dp else 0.dp),
    )
}

@Composable
private fun SwitchRow(title: String, on: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = { Switch(checked = on, onCheckedChange = { onToggle() }, enabled = enabled) },
        modifier = Modifier.clickable(enabled = enabled, onClick = onToggle).padding(start = 16.dp),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** The speed bar as segments; the page's heading and duration under it. */
@Composable
private fun SpeedRow(segments: Int, index: Int, label: String, duration: String, enabled: Boolean, actions: NewGameActions) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.newgame_speed), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            for (i in 0 until segments) {
                val selected = i == index
                val description = stringResource(R.string.newgame_speed_segment, i + 1, segments)
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) scheme.primary else scheme.surfaceContainerHighest)
                        .clickable(enabled = enabled && !selected) { actions.speed(i) }
                        .semantics {
                            contentDescription = description
                            this.selected = selected
                        },
                )
            }
        }
        val caption = listOf(label, duration).filter { it.isNotBlank() }.joinToString(" · ")
        if (caption.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(caption, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
}

/** One of the game's options: a menu of choices or a checkbox, with its "any" switch beside. */
@Composable
private fun OptionRow(item: PanelOption, flow: NewGameFlow, actions: NewGameActions) {
    val enabled = !flow.busy
    val anyPart = item.key + ":any"
    val supporting: (@Composable () -> Unit)? = if (item.description.isNotBlank() || item.any != null) {
        {
            Column {
                if (item.description.isNotBlank()) {
                    Text(item.description, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                item.any?.let { any -> AnyChip(any, anyPart, item.label, flow, actions) }
            }
        }
    } else {
        null
    }
    val onPage = flow.viaPage(item.key) || item.kind == OptionKind.Unknown ||
        (item.kind == OptionKind.Bool && item.checked == null)
    val overline: (@Composable () -> Unit)? = if (item.group.isNotBlank()) {
        { Text(item.group) }
    } else {
        null
    }
    when {
        onPage -> ListItem(
            overlineContent = overline,
            headlineContent = {
                Text(
                    item.label + " · " + stringResource(R.string.newgame_on_page),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = supporting,
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            modifier = Modifier.clickable(enabled = enabled) { actions.reveal(item.key) },
        )
        item.kind == OptionKind.Bool -> {
            val checked = item.checked == true
            ListItem(
                overlineContent = overline,
                headlineContent = { Text(item.label) },
                leadingContent = { Checkbox(checked = checked, onCheckedChange = null, enabled = enabled) },
                supportingContent = supporting,
                modifier = Modifier.clickable(enabled = enabled) { actions.toggle(item.key, !checked) },
            )
        }
        else -> ListItem(
            overlineContent = overline,
            headlineContent = { Text(item.label, fontWeight = FontWeight.Medium) },
            supportingContent = supporting,
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            modifier = Modifier.clickable(enabled = enabled) { actions.openMenu(item.key) },
        )
    }
}

/** The page's switch beside an option: any value of it will do. */
@Composable
private fun AnyChip(any: Boolean, part: String, label: String, flow: NewGameFlow, actions: NewGameActions) {
    val text = stringResource(R.string.newgame_any)
    if (flow.viaPage(part)) {
        TextButton(onClick = { actions.reveal(part) }, enabled = !flow.busy) {
            Text(text + ": " + onOff(any) + " · " + stringResource(R.string.newgame_on_page))
        }
    } else {
        FilterChip(
            selected = any,
            onClick = { actions.toggle(part, !any) },
            enabled = !flow.busy,
            label = { Text(text) },
            leadingIcon = if (any) {
                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
            } else {
                null
            },
        )
    }
}

/** The tables waiting for players: a row that folds them open, and each with Join. */
@Composable
private fun WaitingTables(w: app.speeltafel.PanelWaiting, flow: NewGameFlow, actions: NewGameActions) {
    val enabled = !flow.busy
    val title = w.count?.let { pluralStringResource(R.plurals.newgame_waiting, it, it) } ?: w.toggle
    SectionTitle(stringResource(R.string.newgame_tables))
    if (flow.viaPage("tables")) {
        PageRow(title, w.title, "tables", actions, enabled)
    } else if (title.isNotBlank()) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = if (w.title.isNotBlank()) {
                { Text(w.title) }
            } else {
                null
            },
            trailingContent = {
                Icon(if (w.open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
            },
            modifier = Modifier.clickable(enabled = enabled) { actions.section("tables", !w.open) },
        )
    } else if (w.title.isNotBlank()) {
        ListItem(headlineContent = { Text(w.title) })
    }
    if (w.open) {
        for (t in w.items) {
            ListItem(
                headlineContent = { Text(t.lines.firstOrNull().orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = if (t.lines.size > 1) {
                    { Text(t.lines.drop(1).joinToString(" · "), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                } else {
                    null
                },
                trailingContent = if (t.join.isNotBlank()) {
                    {
                        PressButton(
                            text = stringResource(R.string.newgame_join),
                            part = t.key,
                            enabled = true,
                            filled = false,
                            flow = flow,
                            onPress = { actions.press(t.key, t.join) },
                            onPage = { actions.reveal(t.key) },
                        )
                    }
                } else {
                    null
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

@Composable
private fun ColumnScope.AboutRow(flow: NewGameFlow, actions: NewGameActions) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    NavRow(stringResource(R.string.newgame_about), "", enabled = !flow.busy, onClick = actions.about)
    Spacer(Modifier.height(16.dp))
}

/** The choices of a menu the page opened, as the app's own list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuSheet(panel: GamePanel, flow: NewGameFlow, actions: NewGameActions) {
    val part = flow.sheet ?: return
    val menu: PanelMenu = panel.menu?.takeIf { it.part == part } ?: return
    val title = when {
        part == "kind" -> stringResource(R.string.newgame_kind)
        part == "mode" -> stringResource(R.string.newgame_mode)
        part == "players" -> stringResource(R.string.newgame_players)
        else -> panel.options?.items?.firstOrNull { it.key == part }?.let { it.group.ifBlank { it.label } }.orEmpty()
    }
    ModalBottomSheet(
        onDismissRequest = { actions.closeMenu(part) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Box(Modifier.fillMaxWidth().height(3.dp)) {
                if (flow.busy) LinearProgressIndicator(Modifier.fillMaxSize())
            }
            menu.items.forEachIndexed { index, item ->
                val enabled = !item.disabled && !flow.busy && item.label.isNotBlank()
                ListItem(
                    headlineContent = { Text(item.label) },
                    leadingContent = { RadioButton(selected = item.selected, onClick = null, enabled = enabled) },
                    modifier = Modifier.clickable(enabled = enabled) { actions.pick(part, index, item.label, item.selected) },
                )
            }
        }
    }
}
