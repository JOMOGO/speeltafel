package app.speeltafel.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.speeltafel.ActionTone
import app.speeltafel.AlertMode
import app.speeltafel.Auth
import app.speeltafel.BarAction
import app.speeltafel.Browser
import app.speeltafel.BuildConfig
import app.speeltafel.PageError
import app.speeltafel.PageKind
import app.speeltafel.R
import app.speeltafel.ShellState
import app.speeltafel.SignInWindow
import app.speeltafel.Site
import app.speeltafel.SiteToast
import app.speeltafel.TableItem
import app.speeltafel.ToastButton
import app.speeltafel.TurnAlerts
import app.speeltafel.TurnCheckSchedule
import kotlinx.coroutines.delay

/**
 * The app's own screens. Switching between them is native and loads nothing: the tables come
 * from the site's table-list page, and the games catalogue is held by every signed-in page.
 */
private enum class Tab(val label: Int, val icon: ImageVector) {
    Tables(R.string.nav_tables, Icons.AutoMirrored.Filled.List),
    Games(R.string.nav_play, Icons.Filled.PlayArrow),
}

/** Width of the table's side column: enough for the status text and its buttons. */
private val SIDE_PANEL = 280.dp
private val SIDE_PANEL_ROOMY = 340.dp

@Composable
fun ShellApp(browser: Browser, alerts: TurnAlerts) {
    val state = browser.state
    SpeeltafelTheme {
        val view = LocalView.current
        // Turn alerts need Android's permission to notify; ask for it when the user switches
        // them on, and leave the switch off when it is refused.
        val notificationPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted -> alerts.onPermissionResult(granted) }
        // Switches alerts on in the way the user picked, asking Android's permission first if needed.
        val enableAlerts = { mode: AlertMode, minutes: Int ->
            if (alerts.hasPermission()) {
                alerts.enable(mode, minutes)
            } else {
                alerts.awaitPermissionFor(mode, minutes)
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        // There are two ways to be told; the user picks one, and neither is picked for them.
        var chooseWay by remember { mutableStateOf(false) }
        val setTurnAlerts = { on: Boolean ->
            when {
                !on -> alerts.disable()
                // Switching back on uses the way picked before; the first time it has to be picked.
                state.alertMode != AlertMode.None -> enableAlerts(state.alertMode, state.checkMinutes)
                else -> chooseWay = true
            }
        }
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        var showMore by remember { mutableStateOf(false) }
        var showDiagnostics by remember { mutableStateOf(false) }

        val path = remember(state.url) { Uri.parse(state.url).path.orEmpty() }
        // There is no address bar, so the shell says so whenever the page is not the game site
        // itself, for instance while typing a password at a sign-in provider.
        val outsideHost = remember(state.url) { Uri.parse(state.url).host?.takeUnless { Site.isInApp(it) } }
        val onTablesPage = path.startsWith("/gameinprogress")
        val tablePath = Site.isTablePath(path)
        val onTable = state.pageKind == PageKind.Game
        val gameUi = onTable && !state.originalView

        var tab by rememberSaveable { mutableStateOf(Tab.Tables) }
        // True while the page itself is the screen: a page that has no native screen, which the
        // user went to from one (a game's own page, the site's start page).
        var webPage by remember { mutableStateOf(false) }
        // Set when the user asks to see the page under a native screen, for a message from the
        // site that could not be drawn natively. Ends on leaving the page.
        var peekWeb by remember { mutableStateOf(false) }
        LaunchedEffect(state.url) { peekWeb = false }
        // The site's messages are drawn natively when every one of them is plain text and buttons.
        val nativeToasts = !state.originalView && state.toasts.isNotEmpty() && state.toasts.all { it.native }

        // The table list falls back to the site's page when that page loaded but could not be read.
        var tablesUnreadable by remember { mutableStateOf(false) }
        LaunchedEffect(state.url, state.loading, state.tablesFresh) {
            if (state.tablesFresh) {
                tablesUnreadable = false
            } else if (onTablesPage && !state.loading) {
                delay(8_000)
                tablesUnreadable = true
            }
        }

        // While a table is being set up the site shows its own loading screen; the shell covers
        // it. The cover lifts when the table is ready, and also when it turns out there is no
        // table to wait for (a table that has not started lives at the same address) or when
        // it simply takes too long.
        var opening by remember { mutableStateOf<TableItem?>(null) }
        var coverExpired by remember { mutableStateOf(false) }
        LaunchedEffect(state.url) {
            coverExpired = false
            if (tablePath) {
                delay(25_000)
                coverExpired = true
            } else {
                opening = null
            }
        }
        LaunchedEffect(state.url, state.loading, onTable) {
            if (tablePath && !state.loading && !onTable) {
                delay(6_000)
                coverExpired = true
            }
        }
        val tableCover = tablePath && outsideHost == null && !state.originalView && state.auth != Auth.Out &&
            state.error == null && !coverExpired && state.game?.ready != true

        // The app's own screens show to a signed-in user on the site's pages; a table, a page
        // the user asked for, the login pages and anything outside the site show as they are.
        val nativeSite = !state.originalView && state.auth != Auth.Out && outsideHost == null &&
            state.error == null && !onTable && !tablePath && !webPage && !peekWeb
        val showTables = nativeSite && tab == Tab.Tables && onTablesPage && !tablesUnreadable
        val showGames = nativeSite && tab == Tab.Games
        // Whenever the site lands on its table list, the app's own list takes over again.
        LaunchedEffect(onTablesPage) {
            if (onTablesPage && webPage) {
                webPage = false
                tab = Tab.Tables
            }
        }
        // Where the page itself is the screen, the page being left stays in the WebView until
        // the new one arrives. Cover that, until the new page reports in or has finished loading.
        val pageCover = !state.originalView && state.auth != Auth.Out && outsideHost == null &&
            state.error == null && !tableCover && !showTables && !showGames &&
            state.loading && state.pageKind == PageKind.Unknown

        // What the page is asked to show under the native table bars. Reset on leaving the table.
        var panelsOpen by remember { mutableStateOf(false) }
        var siteMenuOpen by remember { mutableStateOf(false) }
        val setPanels = { open: Boolean ->
            panelsOpen = open
            browser.showPanels(open)
        }
        LaunchedEffect(gameUi) {
            if (!gameUi) {
                panelsOpen = false
                siteMenuOpen = false
            }
        }

        val selectTab = { target: Tab ->
            tab = target
            webPage = false
            peekWeb = false
            when {
                // Without the app's own screens (original view, or not signed in) a tab is a
                // link to the site's page for it.
                state.originalView || state.auth == Auth.Out ->
                    browser.load(if (target == Tab.Tables) Site.TABLES else Site.LOBBY)
                // The table list is read from its own page; the games catalogue needs no page.
                target == Tab.Tables && (!onTablesPage || tablesUnreadable) -> browser.load(Site.TABLES)
            }
        }
        // Leaving a table goes to the list of tables. The page's history cannot be relied on for
        // that: the site opens a table without leaving the list behind as a history entry.
        val leaveTable = {
            tab = Tab.Tables
            webPage = false
            opening = null
            browser.load(Site.TABLES)
        }

        // Back, least specific first; a handler registered later wins.
        // 1. On pages the shell does not manage (login, sign-in providers, original view): history.
        BackHandler(
            enabled = state.canGoBack && (state.auth != Auth.In || outsideHost != null || state.originalView),
        ) { browser.goBack() }
        // 2. From a page the user went to from a native screen: back to that screen.
        BackHandler(enabled = webPage && !onTable && !state.originalView) { selectTab(tab) }
        // 3. From the games screen: back to the start screen.
        BackHandler(enabled = showGames) { selectTab(Tab.Tables) }
        // 4. On a table: first from the player panels to the board, then leave the table.
        BackHandler(enabled = gameUi || tableCover) { if (panelsOpen) setPanels(false) else leaveTable() }
        // 5. In the sign-in window: back within it, then out of it.
        BackHandler(enabled = state.signInWindow != null) {
            val window = state.signInWindow?.webView
            if (window != null && window.canGoBack()) window.goBack() else browser.closeSignInWindow()
        }

        DisposableEffect(gameUi) {
            view.keepScreenOn = gameUi
            onDispose { view.keepScreenOn = false }
        }

        val myTurn = gameUi && state.game?.myTurn == true
        LaunchedEffect(myTurn) {
            if (myTurn) {
                view.performHapticFeedback(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                    else HapticFeedbackConstants.LONG_PRESS
                )
            }
        }

        val gameTitle = remember(state.title, state.game?.gameName, opening) {
            Site.gameFromTitle(state.title).ifEmpty { opening?.game.orEmpty() }.ifEmpty { state.game?.gameName.orEmpty() }
        }
        val onTableBack = { if (panelsOpen) setPanels(false) else leaveTable() }
        val onAction = { action: BarAction -> browser.pressAction(action.id, action.label) }
        val onNextTable = { state.game?.bar?.let { browser.pressAction(it.next, it.nextLabel) }; Unit }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .imePadding()
            ) {
                // Chosen by the room there is, not by orientation. With little height (a phone on
                // its side) or a lot of width (a tablet), the tabs become a rail at the side, and a
                // table's controls a column beside the board instead of bars above and below it.
                val wide = maxHeight < 500.dp || maxWidth >= 840.dp
                val rail = maxWidth >= 600.dp
                val tableLayout = gameUi || tableCover
                val sideTable = tableLayout && wide
                // The tabs lead to the app's own screens, which exist only for a signed-in user
                // on the site: on the login pages and at a sign-in provider they would only
                // lead away from what the user is doing.
                val showNav = state.auth != Auth.Out && outsideHost == null
                // A phone on its side has little width to spare for the column; a tablet has plenty.
                val pageWidth = maxWidth - if (maxWidth >= 1100.dp) SIDE_PANEL_ROOMY else SIDE_PANEL
                val bar = state.game?.bar

                Column(Modifier.fillMaxSize()) {
                    when {
                        gameUi && !sideTable -> GameTopBar(
                            game = state.game,
                            gameTitle = gameTitle,
                            panelsOpen = panelsOpen,
                            onBack = onTableBack,
                            onTogglePanels = { setPanels(!panelsOpen) },
                            onMore = { showMore = true },
                        )
                        outsideHost != null -> OutsideBar(
                            host = outsideHost,
                            onClose = { browser.load(Site.HOME + "account") },
                        )
                        else -> Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                    }

                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        if (rail && !tableLayout && showNav) {
                            SideNav(tab = tab, onSelect = selectTab, onMore = { showMore = true })
                        }
                        Box(
                            if (sideTable) Modifier.width(pageWidth).fillMaxHeight()
                            else Modifier.weight(1f).fillMaxHeight()
                        ) {
                            // The WebView stays attached and running under any native screen: it
                            // is the data source, and the page must keep receiving live updates.
                            AndroidView(
                                factory = {
                                    browser.detachFromParent()
                                    browser.webView
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (showGames) {
                                GamesScreen(
                                    games = state.games,
                                    onOpen = {
                                        webPage = true
                                        browser.load(Site.gamePage(it.name))
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (showTables) {
                                TablesScreen(
                                    tables = state.tables,
                                    refreshing = !state.tablesFresh,
                                    onOpen = {
                                        opening = it
                                        browser.openTable(it)
                                    },
                                    onReload = browser::reload,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            // A message from the site that cannot be drawn natively is showing in
                            // the page under a native screen: offer a look at the page.
                            if ((showTables || showGames) && state.toasts.isNotEmpty() && !nativeToasts) {
                                NoticeBanner(
                                    text = stringResource(R.string.notice_site),
                                    action = stringResource(R.string.notice_show),
                                    onAction = { peekWeb = true },
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                                )
                            }
                            // The app's own one-time question, in the same form as the site's
                            // messages: on the table list only, signed in, never over a table.
                            if (showTables && state.tablesFresh && state.auth == Auth.In &&
                                !state.alertsAsked && !state.turnAlerts && state.toasts.isEmpty()
                            ) {
                                SiteToastCard(
                                    toast = SiteToast(
                                        title = stringResource(R.string.alerts_ask_title),
                                        body = listOf(
                                            stringResource(R.string.alerts_ask_body),
                                            stringResource(R.string.alerts_ask_cost),
                                        ),
                                        buttons = listOf(
                                            ToastButton(stringResource(R.string.alerts_ask_yes), ActionTone.Primary),
                                            ToastButton(stringResource(R.string.alerts_ask_no), ActionTone.Secondary),
                                        ),
                                        closable = false,
                                        native = true,
                                    ),
                                    onButton = { if (it == 0) chooseWay = true else alerts.markAsked() },
                                    onClose = {},
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 480.dp),
                                )
                            }
                            // Once, after alerts were switched on: Android shows a notification
                            // for an app it keeps running, and only the user can switch that off.
                            if (showTables && state.turnAlerts && state.alertMode == AlertMode.Active &&
                                !state.hideOffered && !state.activeNoticeHidden && state.toasts.isEmpty()
                            ) {
                                SiteToastCard(
                                    toast = SiteToast(
                                        title = stringResource(R.string.alerts_hide_ask_title),
                                        body = listOf(stringResource(R.string.alerts_hide_ask_body)),
                                        buttons = listOf(
                                            ToastButton(stringResource(R.string.alerts_hide_ask_yes), ActionTone.Primary),
                                            ToastButton(stringResource(R.string.alerts_hide_ask_no), ActionTone.Secondary),
                                        ),
                                        closable = false,
                                        native = true,
                                    ),
                                    onButton = {
                                        alerts.markHideOffered()
                                        if (it == 0) alerts.openBackgroundNotificationSettings()
                                    },
                                    onClose = {},
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 480.dp),
                                )
                            }
                            if (nativeToasts) {
                                val toast = state.toasts.first()
                                SiteToastCard(
                                    toast = toast,
                                    onButton = { browser.pressToast(0, it, toast.buttons[it].label) },
                                    onClose = { browser.pressToast(0, -1, "") },
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 480.dp),
                                )
                            }
                            if (pageCover) {
                                Surface(
                                    Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
                                    color = MaterialTheme.colorScheme.background,
                                ) {
                                    Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                }
                            }
                            // Page progress only where the page itself is what the user looks at.
                            if (state.loading && !showTables && !showGames && !pageCover) {
                                LinearProgressIndicator(
                                    progress = { state.progress / 100f },
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                )
                            }
                            state.error?.let { ErrorPane(it, onRetry = browser::reload) }
                        }
                        if (sideTable) {
                            GameSidePanel(
                                game = state.game,
                                gameTitle = gameTitle,
                                panelsOpen = panelsOpen,
                                onBack = onTableBack,
                                onTogglePanels = { setPanels(!panelsOpen) },
                                onMore = { showMore = true },
                                onAction = onAction,
                                onNextTable = onNextTable,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }

                    when {
                        imeVisible -> Unit
                        // Native status bar, when the site's bar is plain text and buttons.
                        // Otherwise the page shows its own bar and only the system bar gets room.
                        gameUi && !sideTable && state.game?.supported == true && bar != null && bar.native ->
                            GameActionBar(bar = bar, onAction = onAction, onNextTable = onNextTable)
                        tableLayout || rail || !showNav ->
                            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                        else -> BottomNav(tab = tab, onSelect = selectTab, onMore = { showMore = true })
                    }
                }

                // Over everything, bars included, so nothing of the page shows while it sets up.
                if (tableCover) {
                    TableOpening(
                        table = opening,
                        onCancel = leaveTable,
                        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
                    )
                }
                state.signInWindow?.let { window ->
                    SignInWindowScreen(window, onClose = browser::closeSignInWindow, modifier = Modifier.fillMaxSize())
                }
            }
        }

        if (showMore) {
            MoreSheet(
                state = state,
                // The site's in-game menu sits in the bar the native table screen hides.
                siteMenuOpen = siteMenuOpen.takeIf { gameUi && state.game?.supported == true },
                onSiteMenu = {
                    siteMenuOpen = it
                    browser.showSiteMenu(it)
                    showMore = false
                },
                onSiteHome = {
                    showMore = false
                    webPage = true
                    browser.load(Site.HOME)
                },
                onDismiss = { showMore = false },
                onReload = browser::reload,
                onTurnAlerts = { on ->
                    if (on && state.alertMode == AlertMode.None) showMore = false // the choice comes up next
                    setTurnAlerts(on)
                },
                onChooseWay = {
                    showMore = false
                    chooseWay = true
                },
                onHideActiveNotice = {
                    showMore = false
                    alerts.openBackgroundNotificationSettings()
                },
                onOriginalChange = browser::setOriginalView,
                onDiagnostics = {
                    showMore = false
                    showDiagnostics = true
                },
            )
        }
        if (chooseWay) {
            AlertWayDialog(
                // Preselected only when changing an earlier choice; a first choice starts empty.
                current = if (state.turnAlerts) state.alertMode else AlertMode.None,
                currentMinutes = state.checkMinutes,
                onChoose = { mode, minutes ->
                    chooseWay = false
                    enableAlerts(mode, minutes)
                },
                onDismiss = { chooseWay = false },
            )
        }
        if (showDiagnostics) {
            DiagnosticsDialog(
                state = state,
                onMeasure = browser::requestProbe,
                onDismiss = { showDiagnostics = false },
            )
        }
    }
}

@Composable
private fun BottomNav(tab: Tab, onSelect: (Tab) -> Unit, onMore: () -> Unit) {
    NavigationBar {
        for (item in Tab.entries) {
            NavigationBarItem(
                selected = item == tab,
                onClick = { onSelect(item) },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(stringResource(item.label)) },
            )
        }
        NavigationBarItem(
            selected = false,
            onClick = onMore,
            icon = { Icon(Icons.Filled.Menu, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_more)) },
        )
    }
}

/** The same tabs as a rail at the side, for screens with little height or a lot of width. */
@Composable
private fun SideNav(tab: Tab, onSelect: (Tab) -> Unit, onMore: () -> Unit) {
    NavigationRail(windowInsets = WindowInsets(0, 0, 0, 0)) {
        for (item in Tab.entries) {
            NavigationRailItem(
                selected = item == tab,
                onClick = { onSelect(item) },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(stringResource(item.label)) },
            )
        }
        NavigationRailItem(
            selected = false,
            onClick = onMore,
            icon = { Icon(Icons.Filled.Menu, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_more)) },
        )
    }
}

/**
 * A question to the user as a card at the bottom: a native copy of one of the site's pop-up
 * messages (its buttons then press the page's own), or the app's own question in the same form.
 */
@Composable
private fun SiteToastCard(
    toast: SiteToast,
    onButton: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = scheme.surface,
        shape = MaterialTheme.shapes.large,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    toast.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (toast.closable) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
                    }
                } else {
                    Spacer(Modifier.height(48.dp))
                }
            }
            toast.body.forEachIndexed { i, line ->
                Text(
                    line,
                    style = if (i == 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                    color = if (i == 0) scheme.onSurface else scheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp, top = if (i == 0) 0.dp else 4.dp),
                )
            }
            if (toast.buttons.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    toast.buttons.forEachIndexed { i, button ->
                        ToneButton(button.label, button.tone) { onButton(i) }
                    }
                }
            }
        }
    }
}

/**
 * The choice between the two ways of being told it is your turn, each with what it costs.
 * Nothing is selected until the user selects it, unless they are changing an earlier choice.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertWayDialog(
    current: AlertMode,
    currentMinutes: Int,
    onChoose: (AlertMode, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember { mutableStateOf(current) }
    var minutes by remember { mutableIntStateOf(currentMinutes) }
    // Laid out by hand: the stock dialog grows taller than a phone on its side and leaves its
    // buttons out of reach. Here the options scroll and the buttons always stay in view.
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } } // a tap beside the dialog closes it
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 520.dp).pointerInput(Unit) { detectTapGestures { } },
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = 6.dp,
            ) {
                Column(Modifier.padding(top = 24.dp, bottom = 8.dp)) {
                    Text(
                        stringResource(R.string.alerts_way_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        WayOption(
                            selected = picked == AlertMode.Active,
                            title = stringResource(R.string.alerts_way_active),
                            body = stringResource(R.string.alerts_way_active_body),
                            onClick = { picked = AlertMode.Active },
                        )
                        WayOption(
                            selected = picked == AlertMode.Periodic,
                            title = stringResource(R.string.alerts_way_periodic),
                            body = stringResource(R.string.alerts_way_periodic_body),
                            onClick = { picked = AlertMode.Periodic },
                        ) {
                            // How often, with what that costs: shown once this way is picked.
                            Text(
                                stringResource(R.string.alerts_interval_label),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (option in TurnCheckSchedule.INTERVALS) {
                                    FilterChip(
                                        selected = minutes == option,
                                        onClick = { minutes = option },
                                        label = { Text(intervalLabel(option)) },
                                        // The tick makes the selected one plain; colour alone is
                                        // hard to tell apart on the highlighted option.
                                        leadingIcon = if (minutes == option) {
                                            {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                            Text(
                                stringResource(
                                    R.string.alerts_interval_cost,
                                    TurnCheckSchedule.dataPerDayMb(minutes),
                                    intervalLabel(minutes),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (TurnCheckSchedule.isChained(minutes)) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    stringResource(R.string.alerts_interval_short),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { onChoose(picked, minutes) }, enabled = picked != AlertMode.None) {
                            Text(stringResource(R.string.alerts_ask_yes))
                        }
                    }
                }
            }
        }
    }
}

/** One of the ways to choose from; [settings] are shown under its text while it is the selected one. */
@Composable
private fun WayOption(
    selected: Boolean,
    title: String,
    body: String,
    onClick: () -> Unit,
    settings: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) scheme.primaryContainer else scheme.surface,
        border = BorderStroke(1.dp, if (selected) scheme.primary else scheme.outlineVariant),
    ) {
        Row(Modifier.padding(12.dp)) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(body, style = MaterialTheme.typography.bodySmall)
                if (selected && settings != null) {
                    Spacer(Modifier.height(10.dp))
                    settings()
                }
            }
        }
    }
}

/** "30 min", "2 uur": how an interval of the background check is named. */
@Composable
private fun intervalLabel(minutes: Int): String =
    if (minutes < 60) stringResource(R.string.interval_minutes, minutes)
    else stringResource(R.string.interval_hours, minutes / 60)

/** A one-line notice at the bottom with a single action. */
@Composable
private fun NoticeBanner(text: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        color = scheme.inverseSurface,
        contentColor = scheme.inverseOnSurface,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 4.dp,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onAction) { Text(action, color = scheme.inversePrimary) }
        }
    }
}

/**
 * The window the site opened for signing in with another account, over the whole app: which
 * site it is showing, a way out, and the window's own page. The page that opened it stays
 * alive underneath.
 */
@Composable
private fun SignInWindowScreen(window: SignInWindow, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            OutsideBar(host = window.host, onClose = onClose)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(window) {
                    AndroidView(
                        factory = {
                            (window.webView.parent as? ViewGroup)?.removeView(window.webView)
                            window.webView
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (window.loading) {
                    LinearProgressIndicator(
                        progress = { window.progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                    )
                }
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/** Names the site the WebView is showing while it is somewhere other than the game site. */
@Composable
private fun OutsideBar(host: String, onClose: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
            }
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = host,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).padding(end = 16.dp),
            )
        }
    }
}

@Composable
private fun ErrorPane(error: PageError, onRetry: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.error_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                error.description,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRetry) { Text(stringResource(R.string.error_retry)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(
    state: ShellState,
    /** Null when not on a table; otherwise whether the site's in-game menu bar is showing. */
    siteMenuOpen: Boolean?,
    onSiteMenu: (Boolean) -> Unit,
    onSiteHome: () -> Unit,
    onDismiss: () -> Unit,
    onReload: () -> Unit,
    onTurnAlerts: (Boolean) -> Unit,
    onChooseWay: () -> Unit,
    onHideActiveNotice: () -> Unit,
    onOriginalChange: (Boolean) -> Unit,
    onDiagnostics: () -> Unit,
) {
    // Opened at full height and scrollable: on a phone on its side the rows do not all fit.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            if (siteMenuOpen != null) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_site_menu)) },
                    supportingContent = { Text(stringResource(R.string.action_site_menu_hint)) },
                    leadingContent = { Icon(Icons.Filled.Menu, contentDescription = null) },
                    trailingContent = { Switch(checked = siteMenuOpen, onCheckedChange = onSiteMenu) },
                    modifier = Modifier.clickable { onSiteMenu(!siteMenuOpen) },
                )
            } else {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_site_home)) },
                    supportingContent = { Text(stringResource(R.string.action_site_home_hint)) },
                    leadingContent = { Icon(Icons.Filled.Home, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onSiteHome),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_reload)) },
                leadingContent = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                modifier = Modifier.clickable {
                    onReload()
                    onDismiss()
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.alerts_toggle)) },
                supportingContent = {
                    Text(
                        stringResource(
                            when {
                                state.alertsBlocked -> R.string.alerts_blocked
                                state.alertsFailed -> R.string.alerts_failed
                                !state.turnAlerts -> R.string.alerts_toggle_hint_off
                                state.alertMode == AlertMode.Periodic -> R.string.alerts_toggle_hint_periodic
                                else -> R.string.alerts_toggle_hint
                            }
                        )
                    )
                },
                leadingContent = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                trailingContent = { Switch(checked = state.turnAlerts, onCheckedChange = onTurnAlerts) },
                modifier = Modifier.clickable { onTurnAlerts(!state.turnAlerts) },
            )
            if (state.turnAlerts) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.alerts_way_row)) },
                    supportingContent = {
                        Text(
                            if (state.alertMode == AlertMode.Periodic) {
                                stringResource(R.string.alerts_way_periodic_every, intervalLabel(state.checkMinutes))
                            } else {
                                stringResource(R.string.alerts_way_active)
                            }
                        )
                    },
                    leadingContent = { Spacer(Modifier.width(24.dp)) },
                    modifier = Modifier.clickable(onClick = onChooseWay),
                )
            }
            // Android itself puts a notification up while the app is kept running, whatever
            // the app asks for; only the user can switch that off, in Android's own settings.
            if (state.turnAlerts && state.alertMode == AlertMode.Active) {
                ListItem(
                    headlineContent = {
                        Text(stringResource(if (state.activeNoticeHidden) R.string.alerts_hidden else R.string.alerts_hide))
                    },
                    supportingContent = {
                        Text(
                            stringResource(
                                if (state.activeNoticeHidden) R.string.alerts_hidden_hint else R.string.alerts_hide_hint
                            )
                        )
                    },
                    leadingContent = { Spacer(Modifier.width(24.dp)) },
                    modifier = Modifier.clickable(onClick = onHideActiveNotice),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_original)) },
                supportingContent = { Text(stringResource(R.string.action_original_hint)) },
                trailingContent = { Switch(checked = state.originalView, onCheckedChange = onOriginalChange) },
                modifier = Modifier.clickable { onOriginalChange(!state.originalView) },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_diagnostics)) },
                supportingContent = {
                    Text(stringResource(if (state.bridgeAlive) R.string.bridge_on else R.string.bridge_off))
                },
                leadingContent = { Icon(Icons.Filled.Info, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onDiagnostics),
            )
        }
    }
}

/**
 * Shows what the bridge found on the current page. The report is safe to paste elsewhere:
 * it holds page structure and which fields could be read, never names, scores, ids or page text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiagnosticsDialog(state: ShellState, onMeasure: () -> Unit, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(Unit) { onMeasure() }
    val report = buildString {
        appendLine("app ${BuildConfig.VERSION_NAME}")
        appendLine("bridge: ${state.bridgeAlive}  kind: ${state.pageKind}")
        appendLine("hosts in app: ${state.hostsInApp.joinToString()}")
        appendLine("hosts sent to browser: ${state.hostsExternal.joinToString()}")
        appendLine("turn alerts: ${state.turnAlerts}  way: ${state.alertMode}  blocked: ${state.alertsBlocked}")
        appendLine("last background check: ${state.lastCheck.ifEmpty { "none" }}")
        appendLine("turn signals (states and counts only):")
        for (line in state.turnSignals) appendLine("  $line")
        appendLine()
        append(state.probe ?: stringResource(R.string.measuring))
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.action_diagnostics)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
                        }
                    },
                    actions = {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(report)) }) {
                            Text(stringResource(R.string.copy))
                        }
                    },
                )
            },
        ) { padding: PaddingValues ->
            SelectionContainer(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
            ) {
                Text(
                    report,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}
