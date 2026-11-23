/*
 * Speeltafel bridge. Injected at document start into every frame of the
 * site's pages. It reads generic, game-independent state and relays it to the
 * native shell. It never sends game actions on its own, never calls the site's
 * endpoints itself, never reads the page's tokens or credentials and never
 * touches the login form. The clicks it makes are relayed taps from the
 * native screens on the page's own links and buttons, with one exception the
 * user asked for: it answers the site's "stay signed in?" question itself
 * (see isStayConnected).
 *
 * Everything that reads site internals is wrapped so that a site update
 * degrades the shell to a plain browser view instead of breaking the page.
 */
function speeltafelBridge(SPT_CSS, SPT_BOOT) {
  'use strict';
  if (window.__speeltafel) return;

  // A table can be the top page or sit in an iframe inside a shell page, so the bridge runs in
  // every frame of the site. Each frame speaks for itself: the top frame reports the page, the
  // frame that owns the game object reports the game.
  const isTop = window.top === window.self;
  /** Tables are served under /<number>/<game>, replays under /archive/. */
  const GAME_PATH = /^\/(\d+\/[^/]+|archive\/)/;
  const SITE_HOST = /(^|\.)boardgamearena\.com$/;

  const native = window.SpeeltafelNative;
  const root = document.documentElement;
  const state = {
    original: !!(SPT_BOOT && SPT_BOOT.original),
    kind: 'unknown',
    hosted: false,
    lastPage: '',
    lastGame: '',
    lastTables: 'null',
    tablesCounts: '',     // the counts of the last read of the tables page, to tell when they hold still
    tablesSince: 0,       // since when they have
    tablesLatched: false, // this page has shown its real list once (see tablesReady)
    tablesContent: '',    // the cards as last read, to tell when the page has filled them in
    tablesScrolls: 0,     // passes over the tables page to have it draw its cards (see scrollTablesIntoView)
    tablesScrolling: false, // a pass is under way
    tablesScrolledAt: 0,  // when the last pass ended
    lastSig: '',
    lastGames: '',
    lastToasts: '[]',
    nativeToasts: false,  // the site's pop-up messages are being shown natively
    nativeGame: false,    // this document is a table shown with the native table screen
    nativeActions: false, // its status bar is drawn natively
    // Which part of the table the page shows: 'board', 'panels' (the site's player panels) or
    // 'log' (the log column of the site's desktop layout). One at a time, in place of the board.
    view: 'board',
    layoutKey: '',        // the layout the game last fitted its board to (see refitOnLayoutChange)
    resizes: 0,           // for the diagnostics: resize events sent for that
    menu: false,          // the site's own in-game menu bar is asked for
    nativeChat: false,    // the shell shows its own Chat button: the site's folded one is hidden
    nativeLog: false,     // the same for the log window
    chatPress: '',        // for the diagnostics: what the last Chat or Log press did
    lastPanel: 'null',
    panelMenu: null,      // a menu of the game page the user opened through the shell
    panelLast: null,      // what the last command for the game page did (codes only)
  };

  function post(msg) {
    try {
      if (native) native.postMessage(JSON.stringify(msg));
    } catch (e) {
      /* channel gone; nothing to do */
    }
  }

  /** Runs fn and returns its value, or null when it throws or yields undefined. */
  function attempt(fn) {
    try {
      const v = fn();
      return v === undefined ? null : v;
    } catch (e) {
      return null;
    }
  }

  /** First candidate that yields a usable value, with the index that won. */
  function firstOf(candidates) {
    for (let i = 0; i < candidates.length; i++) {
      const v = attempt(candidates[i]);
      if (v !== null) return { value: v, via: i };
    }
    return { value: null, via: -1 };
  }

  /** Text as shown. Icon markup is skipped: an SVG's <title> would otherwise leak into it. */
  function text(el) {
    if (!el) return '';
    let out = '';
    const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT, {
      acceptNode: (node) => (node.parentElement && node.parentElement.closest('svg')
        ? NodeFilter.FILTER_REJECT
        : NodeFilter.FILTER_ACCEPT),
    });
    while (walker.nextNode()) out += walker.currentNode.nodeValue;
    return out.replace(/\s+/g, ' ').trim();
  }

  // ---- shell classes and stylesheet -------------------------------------

  function applyShell() {
    root.classList.add('spt-app');
    root.classList.toggle('spt-original', state.original);
    root.classList.toggle('spt-game', state.kind === 'game');
    root.classList.toggle('spt-site', state.kind === 'site');
    root.classList.toggle('spt-host', state.hosted); // top page that only wraps a table frame
    root.classList.toggle('spt-frame', !isTop);
    // Native table screen: the shell draws the bars, the page shows the board.
    root.classList.toggle('spt-native', state.nativeGame);
    root.classList.toggle('spt-actions', state.nativeGame && state.nativeActions);
    root.classList.toggle('spt-panels', state.nativeGame && state.view === 'panels');
    root.classList.toggle('spt-logview', state.nativeGame && state.view === 'log');
    root.classList.toggle('spt-menu', state.nativeGame && state.menu);
    root.classList.toggle('spt-chat', state.nativeGame && state.nativeChat);
    root.classList.toggle('spt-log', state.nativeGame && state.nativeLog);
    // The site's page for one game: the shell has its own screen for it and shows the page only
    // for a part of it or for reference, without the site's header, footer and chat button.
    root.classList.toggle('spt-gamepanel', onGamePanel());
    if (!document.getElementById('spt-style')) {
      const style = document.createElement('style');
      style.id = 'spt-style';
      style.textContent = SPT_CSS;
      (document.head || root).appendChild(style);
    }
    refitOnLayoutChange();
  }

  function desktopLayout() {
    return !!document.body && document.body.classList.contains('desktop_version');
  }

  /**
   * In the site's desktop layout the shell takes the right column out of the board's way, which
   * changes the width the game has. Games fit their board to the window on its resize event, so
   * the event a browser would send is sent once for each change, while the board is in view (a
   * board that is out of view has no width to fit to). The phone layout keeps its width and gets
   * none.
   */
  function refitOnLayoutChange() {
    const desktop = desktopLayout();
    const key = [desktop, state.nativeGame, state.original, state.view].join(',');
    if (key === state.layoutKey) return;
    state.layoutKey = key;
    // Without the shell's rules (original view, or not a native table) the page shows the board.
    const boardShown = state.original || !state.nativeGame || state.view === 'board';
    if (!desktop || !boardShown || !gameInstance()) return;
    state.resizes++;
    setTimeout(() => attempt(() => window.dispatchEvent(new Event('resize'))), 0);
  }

  /**
   * Shows one part of the table in place of the others: 'board', 'panels', or 'log' (only where
   * the log is a column of the page). Anything else is the board.
   */
  function setView(view) {
    state.view = view === 'panels' || (view === 'log' && logColumn()) ? view : 'board';
    applyShell();
    window.scrollTo(0, 0);
  }

  // ---- generic game state ------------------------------------------------

  /** The game page object, when this is a table and the framework has set it up. */
  function gameInstance() {
    const g = window.gameui;
    return g && typeof g === 'object' && g.gamedatas ? g : null;
  }

  function childFrames() {
    return Array.from(document.getElementsByTagName('iframe'));
  }

  /** The bridge instance inside a child frame, when that frame is same-origin and has one. */
  function childBridge(frame) {
    return attempt(() => frame.contentWindow.__speeltafel);
  }

  /** True when this page is only the shell around a table running in a child frame. */
  function hostsGameFrame() {
    for (const frame of childFrames()) {
      if (attempt(() => !!frame.contentWindow.gameui.gamedatas) === true) return true;
      const url = attempt(() => new URL(frame.src, location.href));
      if (url && SITE_HOST.test(url.hostname) && GAME_PATH.test(url.pathname)) return true;
    }
    return false;
  }

  /** Displayed, judged by its own styles up to (not including) root; root itself may be hidden by us. */
  function shown(el, root) {
    for (let node = el; node && node !== root && node.nodeType === 1; node = node.parentElement) {
      const cs = getComputedStyle(node);
      if (cs.display === 'none' || cs.visibility === 'hidden') return false;
    }
    return true;
  }

  /** True when every element inside carries text: nothing that is only an icon or sprite. */
  function plain(el) {
    for (const child of el.querySelectorAll('*')) {
      if (child.tagName !== 'BR' && !child.textContent.trim()) return false;
    }
    return true;
  }

  /**
   * The status bar of a table: what the player is asked to do and the buttons for it. `native`
   * says whether all of it can be shown as native text and buttons. If anything in the bar is an
   * icon, a sprite or a control this code does not know, the page's own bar must be shown instead.
   */
  function readBar() {
    const bar = document.getElementById('page-title');
    const titleEl = document.getElementById('pagemaintitletext');
    const actionsEl = document.getElementById('generalactions');
    if (!bar || !titleEl) return { title: '', actions: [], next: '', nextLabel: '', nextKind: '', busy: '', native: false };

    const known = new Set();
    const actions = [];
    let unknown = false;
    for (const el of actionsEl ? Array.from(actionsEl.children) : []) {
      if (!shown(el, bar)) continue;
      const isButton = (el.tagName === 'A' || el.tagName === 'BUTTON') &&
        (el.classList.contains('bgabutton') || el.classList.contains('action-button'));
      if (!isButton || !el.id || !plain(el) || !text(el)) {
        unknown = true;
        continue;
      }
      known.add(el);
      actions.push({
        id: el.id,
        label: text(el),
        disabled: el.classList.contains('disabled'),
        tone: el.classList.contains('bgabutton_red') ? 'alert'
          : el.classList.contains('bgabutton_gray') ? 'secondary' : 'primary',
        glyph: '',
      });
    }
    // Controls the site itself puts in every table's bar, as seen on a real table: help when a
    // player is not playing, skipping that player, and undo / redo (icons only, so the shell
    // names those itself).
    for (const [id, tone, glyph, help] of BAR_SITE_CONTROLS) {
      const el = document.getElementById(id);
      if (!el || !bar.contains(el) || !shown(el, bar)) continue;
      if (!glyph && (!plain(el) || !text(el))) continue; // left for the catch-all below
      known.add(el);
      actions.push({ id: id, label: text(el), disabled: false, tone: tone, glyph: glyph, help: help });
    }

    // "Go to my next table": a site control that sits in the same bar. It comes in an
    // icon-only and a labelled variant, so its text is carried along like any other button's.
    const next = Array.from(bar.querySelectorAll('#gotonexttable_wrap a')).find((a) => a.id && shown(a, bar));
    // Accounted for even when it only leads back to the list: it is on show in the page, and
    // the shell hides it itself.
    if (next) known.add(next);

    // Everything else on show in the bar must be a part this code has seen and accounted for.
    // Anything more (undo, skip, a game's own widgets, clickable images or counters) is not
    // mapped, and then the page's own bar has to stay on screen.
    const mapped = Array.from(known);
    for (const el of bar.querySelectorAll('*')) {
      if (unknown) break;
      if (!shown(el, bar) || BAR_PARTS.has(el.id)) continue;
      if (el.closest(BAR_SUBTREES)) continue; // decoration, or text already judged by plain()
      if (mapped.some((m) => m === el || m.contains(el))) continue;
      const wrapper = el.tagName === 'DIV' && !el.id && !el.className &&
        el.parentElement && el.parentElement.id === 'maintitlebar_content';
      if (!wrapper) unknown = true;
    }
    const busyWrap = document.getElementById('gameaction_status_wrap');
    return {
      title: text(titleEl),
      actions: actions,
      next: next ? next.id : '',
      nextLabel: next ? text(next) : '',
      nextKind: next ? (attempt(() => nextKind(next)) || '') : '',
      busy: busyWrap && shown(busyWrap, bar) ? (text(document.getElementById('gameaction_status')) || '...') : '',
      native: plain(titleEl) && !unknown,
    };
  }

  /**
   * Where the site's "go to my next table" control leads: 'table', 'list' (only back to the list
   * of tables) or '' when that cannot be told. Both of its variants link to the same address
   * (/play), which decides on the server, so the address says nothing. The site words its own
   * label from the page's count of turn-based tables where the user is to play
   * (gameui.number_of_tb_table_its_your_turn, read by its updatePageTitle); that count decides
   * here too. Seen on a real table: the "inactive player" variant with a count of 0 leads back
   * to the list. With a count above 0 it is taken to lead to a table (not yet seen). The other
   * variant, or no count, is unknown, and the shell then shows the control.
   */
  function nextKind(next) {
    if (next.id !== 'go_to_next_table_inactive_player') return '';
    const count = attempt(() => window.gameui.number_of_tb_table_its_your_turn);
    if (typeof count !== 'number') return '';
    if (count > 0) return 'table';
    // The count may only be set when the page loads. The table page around this frame has its
    // own copy of the user's tables; if another table waits there, do not hide anything. This
    // table is left out: that copy may date from before the user's own move here.
    const self = attempt(() => window.gameui.table_id);
    const around = window.top === window ? null : attempt(() => countTurnFlags(window.top, self));
    return typeof around === 'number' && around > 0 ? '' : 'list';
  }

  /** Containers of the status bar, as seen on a real table. */
  const BAR_PARTS = new Set([
    'pagemaintitle_wrap', 'maintitlebar_content', 'synchronous_notif_icon', 'active_player_statusbar',
    'pagemaintitletext', 'generalactions', 'gotonexttable_wrap', 'undoredo_wrap', 'gameaction_status_wrap',
  ]);
  const BAR_SUBTREES = '#active_player_statusbar, #pagemaintitletext, #gameaction_status_wrap';
  /**
   * [element id, tone, glyph, help]: the site's own extra controls in the bar. `help` marks the
   * ones about another player not playing, which are not part of the game; the shell may fold
   * those away. Undo and redo are part of the user's own move and never are.
   */
  const BAR_SITE_CONTROLS = [
    ['undo_button', 'secondary', 'undo', false],
    ['redo_button', 'secondary', 'redo', false],
    ['not_playing_help', 'secondary', '', true],
    ['ai_not_playing', 'secondary', '', true],
    ['skip_player_turn', 'alert', '', true],
  ];

  function readScore(gui, bga, id, player) {
    const r = firstOf([
      () => bga.playerPanels.getScoreCounter(Number(id)).getValue(),
      () => gui.scoreCtrl[id].getValue(),
      () => {
        const el = document.getElementById('player_score_' + id);
        return el ? text(el) : undefined;
      },
      () => player.score,
    ]);
    return r.value === null ? '' : String(r.value);
  }

  function readGame() {
    const gui = gameInstance();
    if (!gui) return null;
    const bga = gui.bga && typeof gui.bga === 'object' ? gui.bga : null;
    const data = gui.gamedatas;
    const via = {};

    const me = firstOf([() => bga.players.getCurrentPlayerId(), () => gui.player_id]);
    via.me = me.via;

    const active = firstOf([
      () => bga.players.getActivePlayerIds(),
      () => gui.getActivePlayers(),
      () => {
        const a = gui.getActivePlayerId();
        return a == null ? [] : [a];
      },
      () => {
        const a = data.gamestate.active_player;
        return a == null ? [] : [a];
      },
    ]);
    via.active = active.via;
    const activeSet = new Set((Array.isArray(active.value) ? active.value : []).map(String));

    const myTurn = firstOf([
      () => bga.players.isCurrentPlayerActive(),
      () => gui.isCurrentPlayerActive(),
      () => (me.value == null ? undefined : activeSet.has(String(me.value))),
    ]);
    via.myTurn = myTurn.via;

    const spectator = firstOf([
      () => bga.players.isCurrentPlayerSpectator(),
      () => gui.isSpectator,
    ]);

    const stateName = firstOf([
      () => bga.states.getCurrentMainStateName(),
      () => data.gamestate.name,
    ]);
    via.state = stateName.via;

    const playerMap = data.players && typeof data.players === 'object' ? data.players : {};
    const order = Array.isArray(data.playerorder) && data.playerorder.length
      ? data.playerorder.map(String)
      : Object.keys(playerMap);
    const players = [];
    for (const id of order) {
      const p = playerMap[id];
      if (!p) continue;
      players.push({
        id: String(id),
        name: String(p.name || p.player_name || ''),
        color: String(p.color || p.player_color || ''),
        score: readScore(gui, bga, id, p),
        active: activeSet.has(String(id)),
        timer: text(document.getElementById('timeToThink_' + id)),
        avatar: String(attempt(() => document.getElementById('avatar_' + id).src) || ''),
      });
    }

    const turnEl = document.getElementById('its_your_turn');
    const loader = document.getElementById('loader_mask');
    const params = new URLSearchParams(location.search);
    return {
      // The site covers a table with its own loading screen until the game is set up.
      ready: !loader || getComputedStyle(loader).display === 'none',
      gameName: String(attempt(() => gui.game_name) || location.pathname.split('/').filter(Boolean).pop() || ''),
      tableId: String(attempt(() => gui.table_id) || params.get('table') || ''),
      title: text(document.getElementById('pagemaintitletext')),
      stateName: stateName.value === null ? '' : String(stateName.value),
      myTurn: myTurn.value === true,
      spectator: spectator.value === true,
      me: me.value === null ? '' : String(me.value),
      players: players,
      turnText: turnEl && laidOutOrHiddenByShell(turnEl) ? text(turnEl) : '',
      clock: text(document.getElementById('reflexiontime_value')),
      bar: readBar(),
      // Which of its two layouts the site uses here. Seen: the phone layout on an upright
      // screen, the desktop layout (board with the player panels beside it) on a screen on
      // its side. The native table screen has a form for each.
      mobile: !!document.body && document.body.classList.contains('mobile_version'),
      desktop: !!document.body && document.body.classList.contains('desktop_version'),
      chat: attempt(readChat),
      view: state.view,
      via: via,
    };
  }

  /** The turn header lives in the top bar, which the shell hides; judge it by its own styles. */
  function laidOutOrHiddenByShell(el) {
    return shown(el, document.getElementById('topbar'));
  }

  // ---- the table's chat and log ------------------------------------------

  /*
   * The site docks small windows at the bottom of a table (#chatbar > #chatbar_inner >
   * #chatbardock): the table chat (#chatwindow_table_<table>) and the game log
   * (#chatwindow_tablelog_<table>), besides private chats. Folded, each shows a part
   * #chatwindowcollapsed_<suffix>: in the site's phone layout the round buttons on the board,
   * in its desktop layout the bar "Chat at this table" (the desktop layout hides the log window
   * and shows the log in the right column, #logs_wrap, instead). Unfolded, the window shows
   * #chatwindowexpanded_<suffix> over the board, with a title bar #chatwindowlogstitlebar_<suffix>;
   * the phone layout keeps the collapsed part displayed then. shell.css hides the collapsed part
   * of both windows by visibility, folded or not, so it keeps its box and still counts here.
   * The shell's own Chat and Log buttons press those parts; it never reads the messages.
   */

  /**
   * Displayed by its own and its parents' display, and laid out. Visibility is not judged: the
   * shell hides the folded windows with it, and they must still count as found.
   */
  function displayed(el) {
    if (!el) return false;
    for (let n = el; n && n.nodeType === 1; n = n.parentElement) {
      if (getComputedStyle(n).display === 'none') return false;
    }
    return laidOut(el);
  }

  /** The table's own docked window of a kind ('table' or 'tablelog'), when the page has one. */
  function chatWindow(kind) {
    const table = attempt(() => gameInstance().table_id);
    if (table === null || table === '') return null;
    const w = document.getElementById('chatwindow_' + kind + '_' + table);
    return w && w.classList.contains('chatwindowtype_' + kind) ? w : null;
  }

  /** A part of a docked window, by the site's naming: <part>_<what follows "chatwindow_">. */
  function chatPart(w, part) {
    return document.getElementById(part + '_' + w.id.slice('chatwindow_'.length));
  }

  /** The window is unfolded: its expanded part is displayed. */
  function windowOpen(w) {
    return displayed(chatPart(w, 'chatwindowexpanded'));
  }

  /** The site shows this window, folded or unfolded, so there is something to press. */
  function windowUsable(w) {
    return !!w && (displayed(chatPart(w, 'chatwindowcollapsed')) || windowOpen(w));
  }

  /** The site's count of new messages on a window, when it shows one with only digits; else 0. */
  function unreadCount(w) {
    for (const part of ['chatMindownewmsgcount', 'chatwindownewmsgcount']) {
      const el = chatPart(w, part);
      if (!displayed(el)) continue;
      const digits = (el.textContent || '').trim();
      if (/^\d{1,4}$/.test(digits)) return Number(digits);
    }
    return 0;
  }

  /**
   * The log in the right column, in the site's desktop layout (#right-side > #right-side-second-part
   * > #logs_wrap). Judged by the site's own display only, not by its box: the shell keeps the
   * column out of sight while the board shows (shell.css), and the log is still there to show.
   */
  function logColumn() {
    if (!desktopLayout()) return null;
    const wrap = document.getElementById('logs_wrap');
    const side = document.getElementById('right-side');
    if (!wrap || !side || !side.contains(wrap)) return null;
    for (let n = wrap; n && n.nodeType === 1; n = n.parentElement) {
      if (getComputedStyle(n).display === 'none') return null;
    }
    return wrap;
  }

  /**
   * What the shell needs for its Chat and Log buttons: whether each is there, whether it is
   * open, and the number of new chat messages. Counts and states only. A log column is open
   * while the shell shows it in place of the board.
   */
  function readChat() {
    const chat = chatWindow('table');
    const log = chatWindow('tablelog');
    const hasChat = windowUsable(chat);
    const logWindow = windowUsable(log);
    const column = logWindow ? null : logColumn();
    return {
      chat: hasChat,
      chatOpen: hasChat && windowOpen(chat),
      unread: hasChat ? unreadCount(chat) : 0,
      log: logWindow || !!column,
      logMode: logWindow ? 'window' : column ? 'column' : '',
      logOpen: logWindow ? windowOpen(log) : column ? state.view === 'log' : false,
    };
  }

  /**
   * The user tapped the shell's Chat or Log button (or back while one is open): bring the
   * window to the state asked for, by pressing the site's own control. A no-op when it is in
   * that state already, since the shell's view of it can be half a second old.
   */
  function setChat(arg) {
    const which = arg && arg.which === 'log' ? 'log' : 'chat';
    const open = !!(arg && arg.open);
    const w = chatWindow(which === 'log' ? 'tablelog' : 'table');
    if (!windowUsable(w)) {
      // Desktop layout: the log is a column of the page; show it in place of the board, and back.
      if (which !== 'log' || !logColumn() || (state.view === 'log') === open) return;
      setView(open ? 'log' : 'board');
      state.chatPress = 'log column ' + (open ? 'shown' : 'hidden');
      return;
    }
    if (windowOpen(w) === open) return;
    // Folded, the window shows only its collapsed part, and that is what unfolds it. Unfolded,
    // the site's phone layout hides the collapse icon; then the title bar folds it. The collapsed
    // part is out of sight (shell.css) but still displayed, and a script's click reaches it.
    const parts = open ? ['chatwindowcollapsed'] : ['chatwindowcollapse', 'chatwindowlogstitlebar', 'chatwindowcollapsed'];
    for (const part of parts) {
      const el = chatPart(w, part);
      if (!displayed(el)) continue;
      el.click();
      state.chatPress = which + ' ' + (open ? 'open' : 'close') + ' via ' + part + ' -> ' +
        (windowOpen(w) ? 'open' : 'closed');
      return;
    }
    state.chatPress = which + ' ' + (open ? 'open' : 'close') + ': nothing to press';
  }

  // ---- the user's tables ("games in progress" page) ------------------------

  function laidOut(el) {
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }

  /** In how many of the user's tables the page's own data says it is the user's turn. */
  function countTurnFlags(win, skipTable) {
    const info = (win || window).globalUserInfos;
    const tables = info.table_infos.tables;
    const me = String(info.id);
    let n = 0;
    for (const id in tables) {
      if (skipTable && String(id) === String(skipTable)) continue;
      if (String(attempt(() => tables[id].players[me].myturn)) === '1') n++;
    }
    return n;
  }

  function cssUrl(value) {
    const m = /url\(["']?([^"')]+)["']?\)/.exec(value || '');
    return m ? m[1] : '';
  }

  function tableIdOf(link) {
    return attempt(() => new URL(link.href, location.href).searchParams.get('table'));
  }

  /**
   * The tables on the site's own "games in progress" page, for the native list. Texts are taken
   * as the page shows them. Anchored on the page's component class names; the page keeps
   * zero-size copies for other layouts, so only laid-out elements count.
   */
  function readTables() {
    if (!isTop || location.pathname.indexOf('/gameinprogress') !== 0) return null;
    const cards = Array.from(document.querySelectorAll('.bga-table-list-item')).filter(laidOut);
    const me = attempt(() => String(window.globalUserInfos.id));
    const known = attempt(() => window.globalUserInfos.table_infos.tables) || {};
    const byId = new Map();
    for (const card of cards) {
      const link = card.querySelector('a[href*="table="]');
      const id = link ? tableIdOf(link) : null;
      if (!id) continue;
      const sectionEl = card.closest('[id^="section-"]');
      const section = sectionEl ? sectionEl.id.replace('section-', '') : '';
      const earlier = byId.get(id);
      if (earlier) {
        // The page lists a table that waits for the user a second time under its own kind.
        if (earlier.section === 'waiting' && section) earlier.section = section;
        continue;
      }
      const details = card.querySelector('.bga-table-list-item__details');
      const nameEl = card.querySelector('.bga-table-list-item__game-name');
      const lines = [];
      if (details) {
        for (const child of details.children) {
          if (child === nameEl || child.classList.contains('bga-table-list-item__status-mode-icon')) continue;
          const t = text(child);
          if (t) lines.push(t);
        }
      }
      const flag = attempt(() => known[id].players[me].myturn);
      const box = card.querySelector('.bga-table-list-item__game-box > div');
      byId.set(id, {
        id: String(id),
        // The address the page's own link to this table has; a table that has not started
        // may live somewhere else than a running one.
        url: String(link.href || ''),
        game: text(nameEl),
        lines: lines,
        info: text(card.querySelector('.bga-table-list-item__progress-bar')),
        myTurn: flag !== null ? String(flag) === '1' : !!(details && details.querySelector('.text-red-600')),
        box: box ? cssUrl(getComputedStyle(box).backgroundImage) : '',
        players: Array.from(card.querySelectorAll('.bga-table-list-item__players-list a.playername')).map((a) => {
          const img = a.parentElement ? a.parentElement.querySelector('img') : null;
          return { name: text(a), avatar: img ? String(img.src || '') : '' };
        }),
        section: section,
      });
    }
    // The page's headings tell a list that is really empty (headings, no cards) apart from a
    // page that has not been drawn yet or that this code can no longer read (neither).
    const sections = document.querySelectorAll('[id^="section-"]').length;
    // The page's own data, compared with what is drawn: the tables in the data that have no card
    // yet, and the cards for tables the data does not list. Counts only; -1 without the data.
    const data = tablesInData();
    const dataIds = data > 0 ? Object.keys(known) : [];
    return {
      cards: cards.length,
      sections: sections,
      data: data,
      missing: data < 0 ? -1 : dataIds.filter((id) => !byId.has(String(id))).length,
      extra: data < 0 ? -1 : Array.from(byId.keys()).filter((id) => dataIds.indexOf(id) < 0).length,
      // Passes over the page to have the site draw its cards (see scrollTablesIntoView).
      scrolls: state.tablesScrolls,
      tables: Array.from(byId.values()),
    };
  }

  /**
   * How many tables the page's own data lists for the user, -1 when that data is not there. The
   * page holds it from the start, before it draws a single card; with no tables at all the site
   * sends an empty list there instead of an object. Read by name; only the number of entries is
   * taken.
   */
  function tablesInData() {
    const tables = attempt(() => window.globalUserInfos.table_infos.tables);
    if (tables === null || typeof tables !== 'object') return -1;
    return Array.isArray(tables) ? tables.length : Object.keys(tables).length;
  }

  /** How long the counts must hold still before a read that the page's data does not back is taken. */
  const TABLES_SETTLE_MS = 3000;

  /**
   * Whether a read of the tables page is the page's real list ("ready") rather than a page that
   * is still drawing it. Reloaded, the page shows its headings for about a second before the
   * cards: read then, the list looks empty while it is not. The page's own data says which
   * tables there are, so:
   *  - a card drawn for every table in the data, and the cards read the same as half a second
   *    before: ready (cards the data does not list do not hold it back). The page fills in a
   *    card's lines a moment after drawing it (seen: the line under the progress bar), and a
   *    list taken in between would make the cards jump once;
   *  - no tables in the data, none drawn, headings drawn and the page loaded: ready, and really
   *    empty;
   *  - tables in the data but none drawn: not ready (the shell keeps the list it has, and shows
   *    the page itself if this lasts);
   *  - anything else (the data cannot be read, or some of its tables have no card): ready once
   *    the counts have held still for a few seconds after the page finished loading.
   * Once ready, the page stays ready, so a table that ends while the page is open still leaves
   * the list; an empty read after that is still only taken once it has held still.
   * Counts only; the time is kept in the bridge and never sent.
   */
  function tablesReady(t) {
    if (!t) return false;
    const parsed = t.tables.length;
    const shape = [t.cards, t.sections, parsed, t.data, t.missing, t.extra, document.readyState].join(':');
    const now = Date.now();
    if (shape !== state.tablesCounts) {
      state.tablesCounts = shape;
      state.tablesSince = now;
    }
    const settled = document.readyState === 'complete' && now - state.tablesSince >= TABLES_SETTLE_MS &&
      (t.sections > 0 || t.cards > 0 || t.data >= 0);
    // The cards as read now, against the read before (this runs once per tick).
    const content = JSON.stringify(t.tables);
    const steady = content === state.tablesContent;
    state.tablesContent = content;
    // Tables in the data without a card while the page has not yet been passed over in full (see
    // scrollTablesIntoView): the site has not drawn them yet, and a list taken now would miss them.
    const undrawn = t.data > 0 && t.missing > 0 &&
      (state.tablesScrolling || state.tablesScrolls < TABLES_SCROLL_PASSES);
    let ready;
    if (undrawn) ready = false;
    else if (parsed > 0 && t.data > 0 && t.missing === 0 && (steady || state.tablesLatched)) ready = true;
    else if (parsed === 0 && t.data === 0 && t.sections > 0 && document.readyState === 'complete') ready = true;
    else if (parsed === 0 && t.data > 0 && !state.tablesLatched) ready = false;
    else if (parsed > 0 && state.tablesLatched) ready = true;
    else ready = settled;
    if (ready) state.tablesLatched = true;
    return ready;
  }

  /** How many times the tables page is passed over, at most, while it still lacks cards. */
  const TABLES_SCROLL_PASSES = 2;
  /** How long the page stays at each step of a pass, so the site sees the part come into view. */
  const TABLES_SCROLL_STEP_MS = 150;
  /** How long after a pass the next one may start, for cards the site draws late. */
  const TABLES_SCROLL_GAP_MS = 1500;

  /**
   * The site draws a table card only once its place on the page has come into view (seen on a
   * low screen, a phone turned sideways: with only the first section in view, the cards of the
   * sections below were not drawn, also not after ten seconds). The page lies under the app's own
   * screens, so nobody scrolls it there. While the page's own data lists tables that have no
   * card, the page is scrolled down a screen at a time, staying a moment at each step, and then
   * back to where it was. Nothing is pressed; it is what a visitor scrolling the page does. At
   * most TABLES_SCROLL_PASSES passes per page, not in the original view (the page is the user's
   * then), and only once the page has loaded. Counts and positions only.
   */
  function scrollTablesIntoView(t) {
    if (!t || state.original || state.tablesScrolling) return;
    if (!(t.data > 0 && t.missing > 0)) return;
    if (state.tablesScrolls >= TABLES_SCROLL_PASSES || document.readyState !== 'complete') return;
    if (state.tablesScrolls > 0 && Date.now() - state.tablesScrolledAt < TABLES_SCROLL_GAP_MS) return;
    const scroller = document.scrollingElement || root;
    const from = window.scrollY;
    const page = location.href;
    state.tablesScrolling = true;
    let y = 0;
    const step = () => {
      // Left the page, or the user asked for the page as it is: stop where it is.
      if (location.href !== page || state.original) {
        state.tablesScrolling = false;
        return;
      }
      const bottom = Math.max(0, scroller.scrollHeight - window.innerHeight);
      // Every table has its card now (the site keeps a drawn card when it scrolls out of view
      // again, seen on the emulator): the rest of the pass is not needed.
      const now = attempt(readTables);
      if (y > bottom || (now && now.missing === 0)) {
        window.scrollTo(0, from);
        window.dispatchEvent(new Event('scroll'));
        state.tablesScrolls++;
        state.tablesScrolledAt = Date.now();
        state.tablesScrolling = false;
        return;
      }
      window.scrollTo(0, y);
      window.dispatchEvent(new Event('scroll'));
      y += Math.max(100, Math.round(window.innerHeight * 0.8));
      setTimeout(step, TABLES_SCROLL_STEP_MS);
    };
    step();
  }

  // ---- the games catalogue (lobby page) --------------------------------------

  /**
   * The site's games catalogue, which the lobby page already holds, for the native games
   * screen. Public catalogue data plus the user's own favourite / recently-played marks.
   */
  function readGames() {
    if (!isTop) return null;
    const list = attempt(() => window.globalUserInfos.game_list);
    if (!Array.isArray(list) || !list.length) return null;
    return list.map((g) => {
      const counts = Array.isArray(g.player_numbers) ? g.player_numbers.filter((n) => typeof n === 'number') : [];
      return {
        n: String(g.name || ''),
        t: String(g.display_name_en || g.name || ''),
        f: g.favorite ? 1 : 0,
        p: g.premium ? 1 : 0,
        b: g.status === 'beta' ? 1 : 0,
        lo: counts.length ? Math.min.apply(null, counts) : 0,
        hi: counts.length ? Math.max.apply(null, counts) : 0,
        d: typeof g.average_duration === 'number' ? g.average_duration : 0,
        r: typeof g.games_played_recent === 'number' ? g.games_played_recent : 0,
        l: g.last_played ? 1 : 0,
        // version stamp of the box image; part of the image address the site itself uses
        x: String(attempt(() => g.media.box.en) || ''),
        // For the new-game screen. Only these named fields of a catalogue entry are read; the
        // user's own ranking, last table and saved preferences in the same entry are left alone.
        pn: counts,
        tu: g.has_tutorial === true ? 1 : 0,
        dn: typeof g.default_num_players === 'number' ? g.default_num_players : 0,
        pa: typeof g.player_number_advice === 'number' ? g.player_number_advice : 0,
        // What these two strings mean is not known yet; carried as they are, kept short.
        rt: typeof g.realtime === 'string' ? g.realtime.slice(0, 16) : '',
        tb: typeof g.turnbased === 'string' ? g.turnbased.slice(0, 16) : '',
        w: typeof g.weight === 'number' ? g.weight : -1,
        tg: Array.isArray(g.tags) ? g.tags.filter((t) => typeof t === 'number').slice(0, 24) : [],
      };
    }).filter((g) => g.n !== '');
  }

  // ---- the site's page for one game (/gamepanel) ----------------------------

  /*
   * The page a game opens on. Seen in two states: for a game the user never played, a banner and
   * the two big buttons "Learn" and "Play" (status "initial"); for a game played before, the
   * site's panel to start a new game (status "quick-play"): a menu for the kind of game, one for
   * real-time or turn-based, Start, the number of players, the speed, the game's options, and the
   * tables waiting for players. The page is built with Svelte and has no ids or page object for
   * any of it, so it is read from the DOM. Only the site's component class names serve as
   * anchors (bga-*, panel-block--*), never the build hashes (svelte-*) or layout utility classes,
   * which change between releases. They are all here, so a change on the site is mended here.
   *
   * Texts are read for display in the shell only. The diagnostics get states and counts.
   */
  const PANEL = {
    root: '.bga-game-panel',
    statusPrefix: 'bga-game-panel--status-',
    buttons: '.panel-block--buttons',
    learn: '.panel-block--buttons__learn',
    play: '.panel-block--buttons__play',
    kind: '.panel-block--buttons__status-select',
    action: '.panel-block--buttons__action-button',
    button: '.bga-button',
    dropdown: '.bga-dropdown',
    dropdownButton: '.bga-dropdown-button',
    dropdownValue: '.bga-dropdown-button-value',
    modeValue: '.bga-game-mode-dropdown__option-selected',
    config: '.bga-panel-table-configuration',
    playerRow: '.bga-panel-table-configuration__player-row',
    slots: '.bga-lobby-player-slots',
    slotTaken: '.bga-lobby-player-slot--type-player',
    slotFree: '.bga-lobby-player-slot--type-free',
    speed: '.bga-lobby-speed-selector',
    speedSegment: '.bga-lobby-speed-selector__segment',
    speedSlider: '.bga-lobby-speed-selector__slider',
    toggle: '.bga-toggle',
    toggleOn: 'bga-toggle--on',
    toggleWrap: '.bga-toggle--wrap',
    optionForm: '.bga-game-option-form',
    optionChoice: '.bga-game-option-item-choice__selector',
    optionBool: '.bga-game-option-item-bool',
    checkbox: '.bga-checkbox',
    optionDescription: '.bga-game-option-messages__option-description',
    collapseIcon: '.bga-collapse-icon',
    tableStatus: '.bga-panel-table-status',
    sectionTitle: '.bga-page-section__title',
    sectionContent: '.bga-page-section__content',
    tableItem: '.bga-table-list-item',
    tableDetails: '.bga-table-list-item__details',
    tableName: '.bga-table-list-item__game-name',
    tag: '.bga-filter-tag',
    buttonHolder: '.bga-button-holder',
    buttonPlus: '.bga-button-plus',
    // Everything below the panel: the game's information, rankings, links ("more about this game").
    content: '.bga-game-panel__content-wrapper',
    // An open menu has not been seen yet: these are guesses, judged in the diagnostics.
    menuList: '[role="listbox"], [role="menu"], [class*="dropdown-menu"], [class*="dropdown__menu"], ' +
      '[class*="dropdown-list"], [class*="dropdown-content"], [class*="dropdown-options"]',
    menuItem: '[role="option"], [role="menuitem"], li, button, a',
  };
  /** The page states the shell knows how to show. Anything else: the page itself. */
  const PANEL_STATES = new Set(['initial', 'quick-play']);
  /**
   * Parts on which a relayed tap was seen to do what it should on the real page. A tap passed on
   * by a script is not a real one to the page, and menus, switches and the speed bar may not
   * answer it. Reported per part as `native`, for the diagnostics only: the shell tries every
   * part itself, checks the next report, and shows the page for a part that did not answer.
   */
  const PANEL_PROVEN = new Set([]);
  /** Anything a user could operate; a caption holds none of these. */
  const PANEL_CONTROLS = 'a, button, input, select, textarea, [role="button"], .bga-toggle, .bga-dropdown';

  function onGamePanel() {
    return isTop && location.pathname.indexOf('/gamepanel') === 0;
  }

  function proven(part) {
    return PANEL_PROVEN.has(part);
  }

  /** The suffix of the panel's status class ("initial", "quick-play"), or ''. */
  function panelStatusOf(root) {
    const cls = Array.from(root.classList).find((c) => c.indexOf(PANEL.statusPrefix) === 0);
    return cls ? cls.slice(PANEL.statusPrefix.length) : '';
  }

  /** The text of an element that is only text (a heading, a caption): no controls, not long. */
  function caption(el) {
    if (!el || el.matches(PANEL_CONTROLS) || el.querySelector(PANEL_CONTROLS)) return '';
    const t = text(el);
    return t.length <= 120 ? t : '';
  }

  /**
   * A caption beside a control that has no anchor of its own (the speed's heading, an option's
   * group title): going up from el, at most `levels` steps and not past `stop`, the nearest
   * sibling on that side that is only text. Siblings without text (decoration) are passed over;
   * one that holds controls ends the search, so a caption is never taken from another part.
   */
  function besideCaption(el, stop, side, levels) {
    for (let n = el, i = 0; n && n !== stop && i < levels; n = n.parentElement, i++) {
      const sib = side === 'before' ? n.previousElementSibling : n.nextElementSibling;
      if (!sib) continue;
      if (sib.matches(PANEL_CONTROLS) || sib.querySelector(PANEL_CONTROLS)) return '';
      const t = caption(sib);
      if (t) return t;
    }
    return '';
  }

  /**
   * The nearest ancestor of el (at most `levels` up, not past `stop`) that holds a switch and
   * no other option than el's own: the row a switch belongs to.
   */
  function rowWithToggle(el, stop, levels) {
    for (let n = el.parentElement, i = 0; n && n !== stop && i < levels; n = n.parentElement, i++) {
      if (!n.querySelector(PANEL.toggle)) continue;
      const options = n.querySelectorAll(PANEL.optionChoice + ', ' + PANEL.optionBool).length;
      return options <= 1 ? n : null;
    }
    return null;
  }

  /** The element a tap on a site switch goes to: its clickable wrapper when it has one. */
  function toggleTarget(toggle) {
    return toggle.closest(PANEL.toggleWrap) || toggle;
  }

  function toggleOn(toggle) {
    return toggle ? toggle.classList.contains(PANEL.toggleOn) : null;
  }

  /**
   * Whether a site checkbox is ticked: by its ARIA state, else by a class that says so. null
   * when neither is there; how the site marks it has not been seen yet.
   */
  function checkboxState(box) {
    if (!box) return null;
    const aria = box.getAttribute('aria-checked') || box.getAttribute('aria-pressed');
    if (aria === 'true') return true;
    if (aria === 'false') return false;
    const cls = Array.from(box.classList).join(' ');
    if (/(--|-|_)(checked|on|selected|active)\b/.test(cls)) return true;
    if (/(--|-|_)(unchecked|off)\b/.test(cls)) return false;
    return null;
  }

  function disabledEl(el) {
    return !!el && (el.disabled === true || el.classList.contains('disabled') ||
      el.getAttribute('aria-disabled') === 'true' || /--disabled\b/.test(el.className || ''));
  }

  /** Where the speed bar's handle is: the index of the segment under its middle, or -1. */
  function speedIndex(segments, slider) {
    if (!slider || !segments.length) return -1;
    const r = slider.getBoundingClientRect();
    const x = r.left + r.width / 2;
    return segments.findIndex((s) => {
      const b = s.getBoundingClientRect();
      return x >= b.left && x < b.right;
    });
  }

  /** Every part of the page this code knows, as elements; null when the panel is not there. */
  function panelParts() {
    const root = document.querySelector(PANEL.root);
    if (!root) return null;
    const buttons = root.querySelector(PANEL.buttons);
    const config = root.querySelector(PANEL.config);
    const p = { root: root, buttons: buttons, config: config };
    p.learn = buttons ? buttons.querySelector(PANEL.learn) : null;
    p.play = buttons ? buttons.querySelector(PANEL.play) : null;
    const kindWrap = buttons ? buttons.querySelector(PANEL.kind) : null;
    p.kind = kindWrap ? kindWrap.querySelector(PANEL.dropdown) || kindWrap : null;
    p.mode = buttons ? Array.from(buttons.querySelectorAll(PANEL.dropdown))
      .find((d) => !(kindWrap && kindWrap.contains(d)) && !!d.querySelector(PANEL.modeValue)) || null : null;
    const action = buttons ? buttons.querySelector(PANEL.action) : null;
    p.start = action ? action.querySelector(PANEL.button) : null;

    p.players = config ? Array.from(config.querySelectorAll(PANEL.playerRow))
      .map((row) => row.querySelector(PANEL.dropdown)).find(Boolean) || null : null;
    p.slots = config ? config.querySelector(PANEL.slots) : null;

    p.speed = config ? config.querySelector(PANEL.speed) : null;
    p.speedRow = p.speed ? rowWithToggle(p.speed, config, 4) : null;
    p.speedAny = p.speedRow ? p.speedRow.querySelector(PANEL.toggle) : null;
    p.segments = p.speed ? Array.from(p.speed.querySelectorAll(PANEL.speedSegment)).filter(laidOut) : [];

    p.form = (config || root).querySelector(PANEL.optionForm);
    p.options = p.form ? Array.from(p.form.querySelectorAll(PANEL.optionChoice + ', ' + PANEL.optionBool)) : [];

    p.waiting = root.querySelector(PANEL.tableStatus);
    const waitIcon = p.waiting ? p.waiting.querySelector(PANEL.sectionContent + ' ' + PANEL.collapseIcon) : null;
    p.waitingRow = waitIcon ? waitIcon.parentElement : null;
    p.waitingItems = p.waiting ? Array.from(p.waiting.querySelectorAll(PANEL.tableItem)).filter(laidOut) : [];

    // The header of the options ("Custom options"): the other fold-out row in the panel.
    const optIcon = config ? Array.from(config.querySelectorAll(PANEL.collapseIcon))
      .find((i) => !(p.waiting && p.waiting.contains(i)) && !(p.form && p.form.contains(i))) : null;
    p.optionsRow = optIcon ? optIcon.parentElement : null;

    const plus = root.querySelector(PANEL.buttonPlus);
    const holder = plus ? plus.closest(PANEL.buttonHolder) : null;
    p.favorite = holder ? Array.from(holder.querySelectorAll(PANEL.button)).find((b) => b !== plus) || null : null;
    return p;
  }

  /** One option of the game, as elements: the control, its "any value" switch, its texts. */
  function optionParts(p, el) {
    const stop = p.form;
    let block = null;
    // Up to six levels: on the real page the option's control sits in wrappers of its own, and
    // four levels stopped short of the block that holds its description and group title.
    for (let n = el.parentElement, i = 0; n && n !== stop && i < 6; n = n.parentElement, i++) {
      if (n.querySelectorAll(PANEL.optionChoice + ', ' + PANEL.optionBool).length > 1) break;
      if (n.querySelector(PANEL.optionDescription)) {
        block = n;
        break;
      }
    }
    const row = rowWithToggle(el, stop, 3);
    return {
      el: el,
      bool: el.matches(PANEL.optionBool),
      any: row ? row.querySelector(PANEL.toggle) : null,
      description: block ? block.querySelector(PANEL.optionDescription) : null,
      group: besideCaption(el, stop, 'before', 6),
    };
  }

  /** The element a part's key names, for the commands; null when it is not on the page. */
  function partElement(p, part) {
    const m = /^opt:(\d+)(:any)?$/.exec(part);
    if (m) {
      const el = p.options[Number(m[1])];
      if (!el) return null;
      return m[2] ? optionParts(p, el).any : el;
    }
    const j = /^join:(\d+)$/.exec(part);
    if (j) return p.waitingItems[Number(j[1])] || null;
    const map = {
      learn: p.learn, play: p.play, start: p.start, favorite: p.favorite, kind: p.kind, mode: p.mode,
      players: p.players, speed: p.speed, speedAny: p.speedAny, options: p.optionsRow || p.form,
      tables: p.waiting, info: p.root.querySelector(PANEL.content),
    };
    return map[part] || null;
  }

  /** The text a part shows, as the shell read it; what a command is checked against. */
  function partLabel(p, part) {
    if (part === 'kind' || part === 'players') {
      const d = partElement(p, part);
      return d ? text(d.querySelector(PANEL.dropdownValue)) : '';
    }
    if (part === 'mode') return p.mode ? text(p.mode.querySelector(PANEL.modeValue)) : '';
    if (part === 'speed' || part === 'speedAny') return p.speedRow ? besideCaption(p.speedRow, p.config, 'before', 3) : '';
    const m = /^opt:(\d+)/.exec(part);
    if (m) return p.options[Number(m[1])] ? text(p.options[Number(m[1])]) : '';
    if (part === 'tables') return p.waitingRow ? text(p.waitingRow) : '';
    if (part === 'options') return p.optionsRow ? text(p.optionsRow) : '';
    const el = partElement(p, part);
    return el ? text(el) : '';
  }

  function buttonPart(name, el) {
    if (!el || !displayed(el)) return null;
    return { label: text(el), disabled: disabledEl(el), native: proven(name) };
  }

  function selectPart(p, name) {
    const el = partElement(p, name);
    if (!el || !displayed(el)) return null;
    return { label: partLabel(p, name), open: !!state.panelMenu && state.panelMenu.part === name, native: proven(name) };
  }

  /**
   * A menu of the page the user opened through the shell (see panelMenu): the list and its
   * choices. The menus' choices are only in the page once a menu is open, and the bridge never
   * opens one on its own. Which elements make up an open menu has not been seen yet; the list is
   * the first one on show that was not there before the menu was opened.
   */
  function menuList() {
    const m = state.panelMenu;
    if (!m) return null;
    const lists = Array.from(document.querySelectorAll(PANEL.menuList)).filter((l) => displayed(l) && !m.before.has(l));
    const owner = attempt(() => partElement(panelParts(), m.part));
    return lists.find((l) => owner && owner.contains(l)) || lists[0] || null;
  }

  function menuItems(list) {
    if (!list) return [];
    const all = Array.from(list.querySelectorAll(PANEL.menuItem)).filter(displayed);
    // Only the outermost: a button inside a list item is part of that item.
    return all.filter((el) => !all.some((other) => other !== el && other.contains(el)));
  }

  function readMenu() {
    const m = state.panelMenu;
    if (!m) return null;
    const list = menuList();
    if (m.closing && !list) {
      state.panelMenu = null;
      return null;
    }
    return {
      part: m.part,
      found: !!list,
      items: menuItems(list).slice(0, 40).map((el) => {
        const cls = Array.from(el.classList).join(' ');
        return {
          label: text(el),
          selected: el.getAttribute('aria-selected') === 'true' || el.getAttribute('aria-checked') === 'true' ||
            /(--|-|_)(selected|active|checked|current)\b/.test(cls),
          disabled: disabledEl(el),
        };
      }),
      native: proven('menu'),
    };
  }

  /**
   * The site's page for one game, for the shell's own new-game screen. `native` is false when
   * the panel or its row of buttons is missing or the page is in a state this code does not
   * know; the shell shows the page then. Each part has its own `native`: whether a relayed tap
   * is known to work on it.
   */
  function readPanel() {
    const game = new URLSearchParams(location.search).get('game') || '';
    const p = panelParts();
    if (!p) return { game: game, status: '', native: false };
    const raw = panelStatusOf(p.root);
    const known = PANEL_STATES.has(raw);
    const out = {
      game: game,
      status: known ? raw : raw ? 'other' : '',
      native: known && !!p.buttons,
      tags: Array.from(p.root.querySelectorAll(PANEL.tag)).filter(laidOut).map(text).filter(Boolean).slice(0, 12),
      favorite: p.favorite ? { native: proven('favorite') } : null,
      learn: buttonPart('learn', p.learn),
      play: buttonPart('play', p.play),
      start: buttonPart('start', p.start),
      kind: selectPart(p, 'kind'),
      mode: selectPart(p, 'mode'),
      players: null,
      speed: null,
      options: null,
      waiting: null,
      menu: readMenu(),
      last: state.panelLast,
    };
    const players = selectPart(p, 'players');
    if (players) {
      players.taken = p.slots ? p.slots.querySelectorAll(PANEL.slotTaken).length : 0;
      players.free = p.slots ? p.slots.querySelectorAll(PANEL.slotFree).length : 0;
      out.players = players;
    }
    if (p.speed && displayed(p.speed)) {
      out.speed = {
        segments: p.segments.length,
        index: speedIndex(p.segments, p.speed.querySelector(PANEL.speedSlider)),
        label: partLabel(p, 'speed'),
        duration: p.speedRow ? besideCaption(p.speedRow, p.config, 'after', 3) : '',
        any: toggleOn(p.speedAny),
        native: proven('speed'),
        anyNative: proven('speedAny'),
      };
    }
    if (p.form || p.optionsRow) {
      out.options = {
        open: !!p.form && displayed(p.form),
        // A control in the header besides the fold-out (a "+"): what it does is not known.
        more: !!p.optionsRow && !!p.optionsRow.parentElement &&
          Array.from(p.optionsRow.parentElement.children).some((c) => c !== p.optionsRow && displayed(c)),
        items: p.options.filter(displayed).map((el) => {
          const o = optionParts(p, el);
          const i = p.options.indexOf(el);
          return {
            key: 'opt:' + i,
            kind: o.bool ? 'bool' : 'choice',
            group: o.group,
            label: text(el),
            description: o.description ? text(o.description) : '',
            checked: o.bool ? checkboxState(el.querySelector(PANEL.checkbox)) : null,
            any: toggleOn(o.any),
            open: !!state.panelMenu && state.panelMenu.part === 'opt:' + i,
            native: proven(o.bool ? 'optBool' : 'optChoice'),
            anyNative: proven('optAny'),
          };
        }),
        native: proven('options'),
      };
    }
    if (p.waiting && displayed(p.waiting)) {
      const toggle = p.waitingRow ? text(p.waitingRow) : '';
      const digits = /\d+/.exec(toggle);
      out.waiting = {
        title: caption(p.waiting.querySelector(PANEL.sectionTitle)),
        toggle: toggle,
        count: digits ? Number(digits[0]) : null,
        open: p.waitingItems.length > 0,
        // Keys by position: the tables' numbers do not leave the bridge.
        items: p.waitingItems.slice(0, 20).map((item, i) => {
          const details = item.querySelector(PANEL.tableDetails);
          const lines = [];
          if (details) {
            for (const child of details.children) {
              if (child.matches(PANEL.tableName)) continue;
              const t = text(child);
              if (t) lines.push(t);
            }
          }
          const join = Array.from(item.querySelectorAll('button, ' + PANEL.button)).find((b) => displayed(b) && text(b));
          return { key: 'join:' + i, lines: lines, join: join ? text(join) : '' };
        }),
        native: proven('tables'),
      };
    }
    return out;
  }

  /** What changes when a press on Start and the like did something: the address and the state. */
  function panelSignature(part) {
    const p = attempt(panelParts);
    // Path and query only: Start is a link to "#", and a "#" added to the address is no change.
    const sig = [location.pathname + location.search, p ? panelStatusOf(p.root) : '', p && p.buttons ? p.buttons.className : ''];
    // The favourite button goes nowhere: what changes is how it looks, so its classes and those
    // of everything inside it count (structure only, no text).
    if (part === 'favorite' && p && p.favorite) {
      sig.push([p.favorite].concat(Array.from(p.favorite.querySelectorAll('*')))
        .map((el) => el.getAttribute('class') || '').join('|'));
    }
    return JSON.stringify(sig);
  }

  /**
   * A full press at the middle of an element, for the speed bar, which may follow the pointer
   * rather than clicks.
   */
  function pressAt(el) {
    const r = el.getBoundingClientRect();
    const at = {
      bubbles: true, cancelable: true, composed: true, button: 0,
      clientX: r.left + r.width / 2, clientY: r.top + r.height / 2,
      pointerId: 1, pointerType: 'touch', isPrimary: true,
    };
    el.dispatchEvent(new PointerEvent('pointerdown', at));
    el.dispatchEvent(new MouseEvent('mousedown', at));
    el.dispatchEvent(new PointerEvent('pointerup', at));
    el.dispatchEvent(new MouseEvent('mouseup', at));
    el.dispatchEvent(new MouseEvent('click', at));
  }

  function closeMenuByKey() {
    const target = document.activeElement || document.body;
    for (const t of [target, document]) {
      t.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
    }
  }

  /**
   * Commands from the shell's new-game screen. Each one carries what the shell read for the part
   * (its key and text, and its state); the part is read again and nothing is pressed unless it
   * still is what the user saw. The result is a code ('pressed', 'stale', 'missing', 'nothing',
   * 'unknown', 'disabled'), reported with the next panel report.
   */
  const PANEL_COMMANDS = {
    /** Opens or closes the page's menu of a part: kind, mode, players or opt:<n>. */
    panelMenu: (p, a, part) => {
      if (!/^(kind|mode|players|opt:\d+)$/.test(part)) return 'missing';
      const el = partElement(p, part);
      if (!el || (part.indexOf('opt:') === 0 && el.matches(PANEL.optionBool))) return 'missing';
      if (partLabel(p, part) !== String(a.label || '')) return 'stale';
      const button = el.matches(PANEL.dropdownButton) ? el : el.querySelector(PANEL.dropdownButton) || el;
      const m = state.panelMenu;
      if (a.open) {
        if (m && m.part === part && !m.closing) return 'nothing';
        if (m) return 'busy'; // another menu is open; it is closed first
        const before = new Set(Array.from(document.querySelectorAll(PANEL.menuList)).filter(displayed));
        state.panelMenu = { part: part, before: before, closing: false };
        button.click();
        return 'pressed';
      }
      if (!m || m.part !== part) return 'nothing';
      m.closing = true;
      // Nothing seen open: no press, which could open the menu rather than close it.
      if (!menuList()) {
        state.panelMenu = null;
        return 'nothing';
      }
      button.click();
      // A press on the menu's own button did not fold it: try the key a keyboard user would.
      setTimeout(() => {
        if (state.panelMenu === m && menuList()) closeMenuByKey();
        setTimeout(tick, 150);
      }, 250);
      return 'pressed';
    },
    /** Picks a choice from the open menu of a part, by its position and its text. */
    panelPick: (p, a, part) => {
      const m = state.panelMenu;
      if (!m || m.part !== part || m.closing) return 'nothing';
      if (partLabel(p, part) !== String(a.label || '')) return 'stale';
      const item = menuItems(menuList())[Number(a.index)];
      if (!item || text(item) !== String(a.item || '')) return 'stale';
      if (disabledEl(item)) return 'disabled';
      m.closing = true;
      item.click();
      return 'pressed';
    },
    /** Sets one of the page's switches: speedAny, opt:<n>:any, or the checkbox of opt:<n>. */
    panelToggle: (p, a, part) => {
      const el = partElement(p, part);
      if (!el || !/^(speedAny|opt:\d+(:any)?)$/.test(part)) return 'missing';
      const label = part === 'speedAny' ? partLabel(p, 'speed') : partLabel(p, part.replace(/:any$/, ''));
      if (label !== String(a.label || '')) return 'stale';
      const isBox = /^opt:\d+$/.test(part);
      if (isBox && !el.matches(PANEL.optionBool)) return 'missing';
      const on = isBox ? checkboxState(el.querySelector(PANEL.checkbox)) : toggleOn(el);
      if (on === null) return 'unknown';
      if (on === !!a.on) return 'nothing';
      (isBox ? el : toggleTarget(el)).click();
      return 'pressed';
    },
    /** Moves the speed bar from the segment the shell saw it on to another one. */
    panelSpeed: (p, a) => {
      if (!p.speed) return 'missing';
      const from = speedIndex(p.segments, p.speed.querySelector(PANEL.speedSlider));
      if (p.segments.length !== Number(a.segments) || from !== Number(a.from)) return 'stale';
      const to = p.segments[Number(a.to)];
      if (!to) return 'missing';
      if (Number(a.to) === from) return 'nothing';
      pressAt(to);
      return 'pressed';
    },
    /** Folds the list of waiting tables ('tables') or the options ('options') open or shut. */
    panelSection: (p, a, part) => {
      const row = part === 'tables' ? p.waitingRow : part === 'options' ? p.optionsRow : null;
      if (!row) return 'missing';
      const open = part === 'tables' ? p.waitingItems.length > 0 : !!p.form && displayed(p.form);
      if (open === !!a.open) return 'nothing';
      row.click();
      return 'pressed';
    },
    /** Scrolls the page to a part, for when the shell shows the page itself for that part. */
    panelReveal: (p, a, part) => {
      // From here the user works on the page itself: a menu the shell opened is theirs now, and
      // the shell's record of it would only block the next menu.
      state.panelMenu = null;
      const el = partElement(p, part);
      if (!el) return 'missing';
      el.scrollIntoView({ block: part === 'info' ? 'start' : 'center' });
      return 'scrolled';
    },
    /** Presses learn, play, start, favorite or join:<n>, by the user's own tap in the shell. */
    panelPress: (p, a, part) => {
      if (!/^(learn|play|start|favorite|join:\d+)$/.test(part)) return 'missing';
      let el = partElement(p, part);
      if (!el || !displayed(el)) return 'missing';
      if (part.indexOf('join:') === 0) {
        el = Array.from(el.querySelectorAll('button, ' + PANEL.button)).find((b) => displayed(b) && text(b)) || null;
        if (!el) return 'missing';
      }
      if (part !== 'favorite' && text(el) !== String(a.label || '')) return 'stale';
      if (disabledEl(el)) return 'disabled';
      el.click();
      return 'pressed';
    },
  };

  function panelCommand(name, arg) {
    const a = arg && typeof arg === 'object' ? arg : {};
    const part = String(a.part || '');
    const p = attempt(panelParts);
    // Taken before the press, so a page that answers at once is not missed.
    const before = name === 'panelPress' ? panelSignature(part) : '';
    const outcome = p ? attempt(() => PANEL_COMMANDS[name](p, a, part)) || 'failed' : 'missing';
    // `seq` is the shell's number for this command, echoed so it can tell this answer from the
    // answer to an earlier command on the same part.
    const seq = typeof a.seq === 'number' ? a.seq : -1;
    const last = { command: name, part: part, outcome: outcome, changed: null, seq: seq };
    state.panelLast = last;
    if (name === 'panelPress' && outcome === 'pressed') {
      // Whether the page went anywhere after the press: the shell shows the page when not.
      setTimeout(() => {
        last.changed = panelSignature(part) !== before;
        tick();
      }, 3000);
    }
    tick();
    setTimeout(tick, 200);
  }

  // ---- the site's pop-up messages ------------------------------------------

  const TOAST_BUTTONS = 'a.bga-button, button.bga-button';

  function toastElements() {
    return Array.from(document.querySelectorAll('.bga-toast-holder .bga-toast'));
  }

  /**
   * The site's pop-up messages ("Stay connected?" and the like), for native display. `native`
   * is false for a message that holds more than text and plain buttons; the page shows that one.
   */
  const handledToasts = new WeakSet();

  /**
   * The site's question whether to stay signed in "in this web browser". In an app the answer
   * is yes, so the shell gives it instead of showing the question; this is the one click the
   * bridge makes that is not a relayed tap, at the user's request. It is pinned to exactly this
   * message as seen on the site (the site's own flag, the title and both button texts), so
   * nothing else can be accepted by it. In another site language the texts differ, the rule
   * does not match, and the question is shown as usual.
   */
  function isStayConnected(toast) {
    if (state.original) return false; // "original view" promises a page the app leaves alone
    if (attempt(() => window.globalUserInfos.ask_stay_connected) !== true) return false;
    const buttons = Array.from(toast.querySelectorAll(TOAST_BUTTONS)).map(text);
    return text(toast.children[0]) === 'Stay connected?' &&
      buttons.length === 2 && buttons[0] === 'Stay connected' && buttons[1] === 'Dismiss';
  }

  function readToasts() {
    return toastElements().filter((toast) => {
      if (handledToasts.has(toast)) return false;
      if (!isStayConnected(toast)) return true;
      handledToasts.add(toast);
      toast.querySelectorAll(TOAST_BUTTONS)[0].click();
      return false;
    }).map((toast) => {
      const buttons = Array.from(toast.querySelectorAll(TOAST_BUTTONS));
      const paragraphs = Array.from(toast.querySelectorAll('p')).map(text).filter(Boolean);
      const otherControls = Array.from(toast.querySelectorAll('a, button, input, select, textarea'))
        .filter((el) => !buttons.includes(el));
      return {
        title: text(toast.children[0]),
        body: paragraphs,
        buttons: buttons.map((b) => ({
          label: text(b),
          tone: b.classList.contains('bga-button--red') ? 'alert'
            : b.classList.contains('bga-button--blue') ? 'primary' : 'secondary',
        })),
        closable: !!toast.querySelector('[role="button"]'),
        native: paragraphs.length > 0 && otherControls.length === 0 &&
          buttons.every((b) => plain(b) && text(b) !== ''),
      };
    });
  }

  /** The user tapped a native copy of a message button (or its close cross, button -1). */
  function pressToastButton(arg) {
    // Same list, in the same order, as the one sent to the shell.
    const toast = arg ? toastElements().filter((t) => !handledToasts.has(t))[arg.index] : null;
    if (!toast) return;
    if (arg.button < 0) {
      const close = toast.querySelector('[role="button"]');
      if (close) close.click();
      return;
    }
    const button = toast.querySelectorAll(TOAST_BUTTONS)[arg.button];
    if (button && text(button) === String(arg.label || '')) button.click();
  }

  // ---- change detection --------------------------------------------------

  function tick() {
    const hasGame = !!gameInstance();
    // Any other frame of the site (not a table) is none of our business.
    if (!isTop && !hasGame && !GAME_PATH.test(location.pathname)) return;

    state.hosted = isTop && !hasGame && hostsGameFrame();
    state.kind = hasGame || state.hosted || !isTop ? 'game' : (document.body ? 'site' : 'unknown');
    // The log is shown in place of the board only while it is a column of the page; in the
    // phone layout (the screen turned upright) it is a window again, and the board comes back.
    if (state.view === 'log' && !logColumn()) state.view = 'board';
    const game = hasGame ? attempt(readGame) : null;
    state.nativeGame = !!game && (game.mobile || game.desktop);
    state.nativeActions = state.nativeGame && game.bar.native;
    // The site's folded chat and log windows make way for the shell's buttons only once the
    // shell has been told it can show them (in this same report).
    state.nativeChat = state.nativeGame && !!game.chat && game.chat.chat;
    state.nativeLog = state.nativeGame && !!game.chat && game.chat.logMode === 'window';
    applyShell();

    if (isTop) {
      // The site marks the page for a signed-in or a signed-out visitor; the shell only shows
      // its own screens to a signed-in one.
      const body = document.body;
      const auth = !body ? '' : body.classList.contains('logged_user') ? 'in'
        : body.classList.contains('not_logged_user') ? 'out' : '';
      const page = JSON.stringify({ url: location.href, title: document.title, kind: state.kind, auth: auth });
      if (page !== state.lastPage) {
        state.lastPage = page;
        post({ t: 'page', url: location.href, title: document.title, kind: state.kind, auth: auth });
      }
      // The site's own pop-up messages. The shell shows them natively when it can; while it
      // does, the page's copy is hidden (spt-toasts) so the message is not on screen twice.
      const toasts = attempt(readToasts) || [];
      // Hidden in the page while every message on show is either drawn natively or was the
      // sign-in question the shell has just answered.
      state.nativeToasts = toastElements().length > 0 && toasts.every((t) => t.native);
      root.classList.toggle('spt-toasts', state.nativeToasts);
      const toastsJson = JSON.stringify(toasts);
      if (toastsJson !== state.lastToasts) {
        state.lastToasts = toastsJson;
        post({ t: 'toasts', d: toasts });
      }
      // For the diagnostics screen: the page's own "it is your turn" signals, as states and
      // counts only, so a real turn change shows which of them move while the page stays open.
      const sig = JSON.stringify({
        anim: attempt(() => window.mainsite.bAnimatePageTitle) === true,
        data: attempt(countTurnFlags),
        cards: Array.from(document.querySelectorAll('.bga-table-list-item')).filter(laidOut)
          .filter((c) => !!c.querySelector('.bga-table-list-item__details .text-red-600')).length,
        hidden: document.hidden,
        // The site keeps its own idea of an inactive browser; what that does to a page left
        // open for hours is not known, so it is recorded next to the rest.
        inactive: attempt(() => window.mainsite.bInactiveBrowser) === true,
        connected: attempt(() => window.mainsite.centrifuge_is_connected) === true,
      });
      if (sig !== state.lastSig) {
        state.lastSig = sig;
        post({ t: 'turnsig', d: JSON.parse(sig) });
      }
      // The catalogue is large and does not change while the page is open: send it once per
      // page, and again only if its size or the number of favourites changes. Every signed-in
      // page of the site holds it, so the native games screen needs no page of its own.
      const catalogue = state.kind === 'site' ? attempt(() => window.globalUserInfos.game_list) : null;
      const gamesKey = Array.isArray(catalogue) && catalogue.length
        ? catalogue.length + ':' + catalogue.filter((g) => g.favorite).length
        : '';
      if (gamesKey && gamesKey !== state.lastGames) {
        state.lastGames = gamesKey;
        post({ t: 'games', d: attempt(readGames) });
      }
      const tables = state.kind === 'site' ? attempt(readTables) : null;
      // Sent also while not ready, for the counts; the shell takes the list only once it is.
      if (tables) {
        tables.ready = !!attempt(() => tablesReady(tables));
        attempt(() => scrollTablesIntoView(tables));
      } else {
        // Off the tables page (the site may change pages without loading a new document): a
        // return to it starts over.
        state.tablesCounts = '';
        state.tablesContent = '';
        state.tablesLatched = false;
        state.tablesScrolls = 0;
      }
      const tablesJson = JSON.stringify(tables);
      if (tablesJson !== state.lastTables) {
        state.lastTables = tablesJson;
        post({ t: 'tables', d: tables });
      }
      // The page of one game, for the shell's new-game screen; null anywhere else.
      const panel = state.kind === 'site' && onGamePanel() ? attempt(readPanel) : null;
      const panelJson = JSON.stringify(panel);
      if (panelJson !== state.lastPanel) {
        state.lastPanel = panelJson;
        post({ t: 'panel', d: panel });
      }
    }

    if (hasGame) {
      const json = JSON.stringify(game);
      if (json !== state.lastGame) {
        state.lastGame = json;
        post({ t: 'game', g: game });
      }
    } else if (state.lastGame) {
      state.lastGame = '';
    }
  }

  // ---- diagnostics ---------------------------------------------------------

  const PROBE_SELECTORS = [
    '#ebd-body', '#overall-content', '#topbar', '#topbar_content', '#page-title',
    '#pagemaintitletext', '#generalactions', '#maintitlebar_content', '#gameaction_status_wrap',
    '#page-content', '#main-content', '#game_play_area', '#game_play_area_wrap',
    '#left-side', '#left-side-wrapper', '#right-side', '#right-side-first-part',
    '#right-side-second-part', '#player_boards', '.player-board', '#logs', '#logs_wrap',
    '#chatbar', '.chatwindow', '#overall-footer', '#upperrightmenu', '#ingame_menu',
    '#connect_status', '.bgabutton', '.action-button', 'header', 'nav', 'footer',
    'meta[name="viewport"]',
  ];
  const PROBE_GLOBALS = [
    'gameui', 'dojo', 'g_archive_mode', 'g_replayFrom', 'g_gamethemeurl', 'g_sitecore',
    'mainsite', 'globalUserInfos', 'bgaConfig', 'io',
  ];
  const PROBE_GUI_KEYS = [
    'bga', 'gamedatas', 'player_id', 'table_id', 'game_name', 'isSpectator',
    'isCurrentPlayerActive', 'getActivePlayerId', 'getActivePlayers', 'scoreCtrl',
    'notifqueue', 'statusBar', 'playerPanels', 'players', 'states', 'actions',
    'interface_min_width', 'default_viewport', 'onScreenWidthChange',
  ];

  /** Player and table ids show up inside element ids and class names; keep them out of reports. */
  function mask(s) {
    return String(s == null ? '' : s).replace(/\d{4,}/g, 'N');
  }

  /** What the bridge managed to read, without the values: no names, scores or ids. */
  function gameShape() {
    const g = attempt(readGame);
    if (!g) return null;
    return {
      players: g.players.length,
      namesFilled: g.players.filter((p) => p.name !== '').length,
      scoresFilled: g.players.filter((p) => p.score !== '').length,
      coloursValid: g.players.filter((p) => /^[0-9a-f]{6}$/i.test(p.color)).length,
      activePlayers: g.players.filter((p) => p.active).length,
      hasMe: g.me !== '',
      hasTitle: g.title !== '',
      hasStateName: g.stateName !== '',
      hasTableId: g.tableId !== '',
      myTurn: g.myTurn,
      spectator: g.spectator,
      timersFilled: g.players.filter((p) => p.timer !== '').length,
      avatarsFilled: g.players.filter((p) => p.avatar !== '').length,
      hasTurnText: g.turnText !== '',
      hasClock: g.clock !== '',
      mobile: g.mobile,
      desktop: g.desktop,
      bar: {
        native: g.bar.native,
        hasTitle: g.bar.title !== '',
        actions: g.bar.actions.length,
        actionsDisabled: g.bar.actions.filter((a) => a.disabled).length,
        actionsHelp: g.bar.actions.filter((a) => a.help).length,
        hasNext: g.bar.next !== '',
        nextKind: g.bar.nextKind,
        busy: g.bar.busy !== '',
      },
      chat: g.chat,
      view: g.view,
      via: g.via,
    };
  }

  /**
   * How the site lays out the board and the right column, and what the shell's view makes of it:
   * for each part its box, display, position, float, flex, widths, margins, overflow, visibility
   * and zoom, and whether an inline style sets its width. CSS keywords and numbers only.
   */
  function layoutShape() {
    if (!gameInstance()) return null;
    const out = {
      view: state.view,
      layoutKey: state.layoutKey,
      resizes: state.resizes,
      scrollY: Math.round(window.scrollY || 0),
      parts: {},
    };
    for (const id of ['leftright_page_wrapper', 'left-side-wrapper', 'left-side', 'page-content',
      'game_play_area_wrap', 'game_play_area', 'right-side', 'right-side-first-part', 'player_boards',
      'right-side-second-part', 'logs_wrap', 'logs']) {
      const el = document.getElementById(id);
      if (!el) {
        out.parts[id] = null;
        continue;
      }
      const cs = getComputedStyle(el);
      out.parts[id] = {
        box: boxOf(el),
        display: cs.display,
        position: cs.position,
        float: cs.cssFloat,
        flex: cs.flexGrow + ' ' + cs.flexShrink + ' ' + cs.flexBasis,
        width: cs.width,
        minWidth: cs.minWidth,
        maxWidth: cs.maxWidth,
        height: cs.height,
        margin: cs.marginTop + ' ' + cs.marginRight + ' ' + cs.marginBottom + ' ' + cs.marginLeft,
        overflow: cs.overflowX + '/' + cs.overflowY,
        visibility: cs.visibility,
        zoom: cs.zoom,
        transform: cs.transform === 'none' ? '' : 'yes',
        inlineWidth: el.style.width !== '',
        inlineMargin: el.style.marginLeft !== '' || el.style.marginRight !== '',
      };
    }
    return out;
  }

  /** Counts only, for the diagnostics report. */
  function tablesShape() {
    const t = attempt(readTables);
    if (!t) return null;
    return {
      cards: t.cards,
      sections: t.sections,
      // How many tables the page's own data lists, and whether the last read counted as the
      // page's real list (see tablesReady).
      data: t.data,
      missing: t.missing,
      extra: t.extra,
      latched: state.tablesLatched,
      scrolls: state.tablesScrolls,
      parsed: t.tables.length,
      withGameName: t.tables.filter((x) => x.game !== '').length,
      withPlayers: t.tables.filter((x) => x.players.length > 0).length,
      withBoxImage: t.tables.filter((x) => x.box !== '').length,
      myTurn: t.tables.filter((x) => x.myTurn).length,
    };
  }

  /** Structure only: tags, ids, classes and boxes. No text content is collected. */
  function outline(el, depth, maxDepth, out) {
    if (out.length > 700) return;
    const tag = el.tagName.toLowerCase();
    if (tag === 'script' || tag === 'style' || tag === 'link' || tag === 'noscript') return;
    const cls = Array.from(el.classList).slice(0, 5).join('.');
    const r = el.getBoundingClientRect();
    let line = '  '.repeat(depth) + tag + mask((el.id ? '#' + el.id : '') + (cls ? '.' + cls : '')) +
      ' [' + Math.round(r.left) + ',' + Math.round(r.top) + ' ' + Math.round(r.width) + 'x' + Math.round(r.height) + ']';
    if (depth <= 4) {
      const cs = getComputedStyle(el);
      line += ' ' + cs.display + '/' + cs.position;
      if (cs.zoom && cs.zoom !== '1') line += ' zoom=' + cs.zoom;
      if (cs.transform && cs.transform !== 'none') line += ' transform';
      if (cs.overflowY !== 'visible') line += ' ovY=' + cs.overflowY;
    }
    line += ' kids=' + el.children.length;
    out.push(line);
    if (depth >= maxDepth || el.id === 'game_play_area') return;
    const kids = el.children;
    const n = Math.min(kids.length, 30);
    for (let i = 0; i < n; i++) outline(kids[i], depth + 1, maxDepth, out);
    if (kids.length > n) out.push('  '.repeat(depth + 1) + '... +' + (kids.length - n));
  }

  /** Masked id and classes of an element: structure only. */
  function tagOf(el) {
    const cls = Array.from(el.classList).slice(0, 4).join('.');
    return el.tagName.toLowerCase() + mask((el.id ? '#' + el.id : '') + (cls ? '.' + cls : ''));
  }

  function boxOf(el) {
    const r = el.getBoundingClientRect();
    return Math.round(r.left) + ',' + Math.round(r.top) + ' ' + Math.round(r.width) + 'x' + Math.round(r.height);
  }

  /**
   * What keeps [el] out of sight, if anything. Visibility is inherited but a child can override
   * it, so only the element's own value counts; display:none on any ancestor always hides. A
   * zero-size ancestor that clips is reported apart, since a fixed-position child escapes it.
   */
  function hiddenBy(el) {
    for (let n = el; n && n.nodeType === 1; n = n.parentElement) {
      if (getComputedStyle(n).display === 'none') return tagOf(n) + ' display:none';
    }
    const cs = getComputedStyle(el);
    if (cs.visibility !== 'visible') return 'own visibility:' + cs.visibility;
    if (cs.opacity === '0') return 'own opacity:0';
    const r = el.getBoundingClientRect();
    if (r.width === 0 || r.height === 0) return 'own box empty';
    if (r.bottom <= 0 || r.right <= 0 || r.top >= window.innerHeight || r.left >= window.innerWidth) return 'outside viewport';
    return null;
  }

  /** The nearest ancestor with no room that clips its content, for an element that is not fixed. */
  function clippedBy(el) {
    if (getComputedStyle(el).position === 'fixed') return null;
    for (let n = el.parentElement; n && n.nodeType === 1; n = n.parentElement) {
      const cs = getComputedStyle(n);
      const r = n.getBoundingClientRect();
      if ((r.height === 0 || r.width === 0) && cs.overflow !== 'visible') return tagOf(n) + ' zero size, overflow ' + cs.overflow;
      if (cs.position === 'fixed') return null;
    }
    return null;
  }

  /**
   * Where the table's log and chat are and whether they can be seen: for each, counts, the chain
   * of parents (ids and classes, masked), visibility and box. Plus every element whose id or
   * class names a chat or log, as structure. No text and no input values are read.
   */
  function logChatShape() {
    const out = {};
    for (const s of ['#logs', '#logs_wrap', '#chatbar', '.chatwindow']) {
      const all = attempt(() => Array.from(document.querySelectorAll(s))) || [];
      out[s] = {
        count: all.length,
        items: all.slice(0, 4).map((el) => {
          const cs = getComputedStyle(el);
          const chain = [];
          for (let n = el.parentElement; n && n !== document.documentElement; n = n.parentElement) chain.push(tagOf(n));
          return {
            el: tagOf(el),
            display: cs.display,
            visibility: cs.visibility,
            position: cs.position,
            box: boxOf(el),
            hiddenBy: hiddenBy(el),
            clippedBy: clippedBy(el),
            inRightSide: !!el.closest('#right-side'),
            inRightSideSecond: !!el.closest('#right-side-second-part'),
            children: el.children.length,
            inputs: el.querySelectorAll('input, textarea').length,
            parents: chain,
          };
        }),
      };
    }
    out.logRows = attempt(() => document.querySelectorAll('#logs > *').length);
    out.logRowsClassed = attempt(() => document.querySelectorAll('#logs .log').length);
    out.chatInputs = attempt(() => document.querySelectorAll('.chatwindow input, .chatwindow textarea, #chatbar input, #chatbar textarea').length);
    // Each docked chat window: its kind (from its class), whether it is open, how many rows it
    // holds and whether its new-message marker is showing. The marker's number is a count.
    out.windows = (attempt(() => Array.from(document.querySelectorAll('.chatwindow'))) || []).map((w) => {
      const kind = (Array.from(w.classList).find((c) => c.indexOf('chatwindowtype_') === 0) || '').slice(15);
      const suffix = w.id.replace(/^chatwindow_/, '');
      const expanded = document.getElementById('chatwindowexpanded_' + suffix);
      const zone = document.getElementById('chatwindowlogs_zone_' + suffix);
      const marks = Array.from(w.querySelectorAll('.chatwindownewmsgcount')).map((m) => {
        const digits = (m.textContent || '').replace(/\D/g, '');
        return tagOf(m) + ' ' + getComputedStyle(m).display + (digits ? ' n=' + digits : '');
      });
      return {
        el: tagOf(w),
        kind: kind,
        box: boxOf(w),
        collapsedClass: w.classList.contains('collapsed'),
        expanded: expanded ? tagOf(expanded) + ' ' + getComputedStyle(expanded).display + ' [' + boxOf(expanded) + ']' : null,
        rows: zone ? zone.children.length : null,
        inputs: w.querySelectorAll('input, textarea').length,
        newMessageMarks: marks,
        writingNow: w.querySelectorAll('.is_writing_now').length,
      };
    });
    const named = [];
    const all = attempt(() => Array.from(document.querySelectorAll('[id*="chat" i], [class*="chat" i], [id*="log" i]'))) || [];
    for (const el of all) {
      if (named.length >= 120) break;
      if (el.closest('#logs')) continue; // the rows of the log itself
      if (/^(dockedlog_|logtr_)/.test(el.id)) continue; // rows of a chat window, counted above
      const cs = getComputedStyle(el);
      const hidden = hiddenBy(el);
      named.push(tagOf(el) + ' [' + boxOf(el) + '] ' + cs.display + '/' + cs.visibility + '/' + cs.position +
        (hidden ? ' hidden(' + hidden + ')' : '') + (el.closest('#right-side') ? ' in#right-side' : '') +
        ' kids=' + el.children.length);
    }
    out.named = named;
    out.namedTotal = all.length;
    out.parts = attempt(chatPartsShape);
    out.state = attempt(readChat);
    out.lastPress = state.chatPress;
    return out;
  }

  /**
   * The displayed parts of the table's chat and log windows, as structure: masked ids and
   * classes, box, display and visibility, and the pointer the site gives them. No text is read.
   */
  function chatPartsShape() {
    const out = {};
    for (const w of document.querySelectorAll('.chatwindowtype_table, .chatwindowtype_tablelog')) {
      const lines = [];
      const walk = (el, depth) => {
        if (lines.length > 30 || depth > 3) return;
        const cs = getComputedStyle(el);
        if (cs.display === 'none') return;
        lines.push('  '.repeat(depth) + tagOf(el) + ' [' + boxOf(el) + '] ' + cs.display + '/' + cs.visibility +
          ' cursor=' + cs.cursor + ' kids=' + el.children.length);
        for (const kid of el.children) {
          if (/^(dockedlog_|logtr_)/.test(kid.id) || kid.classList.contains('chatwindowlogs_zone')) continue;
          walk(kid, depth + 1);
        }
      };
      walk(w, 0);
      out[mask(w.id)] = lines;
    }
    return out;
  }

  /**
   * Where a link leads, as structure: same site or not, the path with every run of digits masked,
   * the names of its parameters (no values), and whether it is the page with the user's tables.
   */
  function hrefShape(raw) {
    if (raw == null) return null;
    const s = String(raw).trim();
    if (s === '' || s === '#') return { raw: s };
    if (/^javascript:/i.test(s)) return { raw: 'javascript:' };
    const u = attempt(() => new URL(s, location.href));
    if (!u) return { raw: 'unparsed' };
    return {
      sameSite: SITE_HOST.test(u.hostname),
      path: u.pathname.replace(/\d+/g, 'N'),
      params: Array.from(u.searchParams.keys()).map(mask),
      hash: u.hash ? 'yes' : '',
      tablesPage: u.pathname.indexOf('/gameinprogress') === 0,
      tablePage: u.pathname.indexOf('/table') === 0 || u.searchParams.has('table'),
    };
  }

  /**
   * The site's "go to my next table" control, as structure: each link in it with its masked id
   * and classes, whether it is on show, whether it carries a label (never the label itself), and
   * the shape of its address. Plus the counts that decide where it leads, and the verdict.
   */
  function nextShape() {
    const wrap = document.getElementById('gotonexttable_wrap');
    const bar = document.getElementById('page-title');
    const out = { wrap: wrap ? tagOf(wrap) : null };
    if (wrap) {
      out.wrapShown = shown(wrap, bar);
      out.links = Array.from(wrap.querySelectorAll('a')).slice(0, 6).map((a) => ({
        el: tagOf(a),
        shown: shown(a, bar),
        labelled: text(a).trim() !== '',
        icon: !!a.querySelector('i, svg, img'),
        href: hrefShape(a.getAttribute('href')),
      }));
    }
    out.count = attempt(() => {
      const n = window.gameui.number_of_tb_table_its_your_turn;
      return typeof n === 'number' ? n : typeof n;
    });
    out.turnFlagsHere = attempt(countTurnFlags);
    out.turnFlagsTopOthers = window.top === window ? null
      : attempt(() => countTurnFlags(window.top, window.gameui.table_id));
    const b = attempt(readBar);
    out.read = b ? { next: mask(b.next), labelled: b.nextLabel !== '', kind: b.nextKind } : null;
    return out;
  }

  /**
   * A site page (not a table) as structure, for designing native screens for it: the laid-out
   * blocks, every link and button with where it leads, hidden dialogs and menus, and the names
   * of the page's data fields. Boxes are in page coordinates (scroll included). Masked ids and
   * classes, address shapes, counts and booleans only: no text, names or values are collected.
   */
  function panelShape() {
    if (!isTop || state.kind !== 'site' || !document.body) return null;
    const sy = window.scrollY || 0;
    const pageBox = (el) => {
      const r = el.getBoundingClientRect();
      return Math.round(r.left) + ',' + Math.round(r.top + sy) + ' ' + Math.round(r.width) + 'x' + Math.round(r.height);
    };
    const scroller = document.scrollingElement || document.documentElement;
    const out = {
      path: location.pathname.replace(/\d+/g, 'N'),
      params: Array.from(new URLSearchParams(location.search).keys()).map(mask),
      viewport: window.innerWidth + 'x' + window.innerHeight,
      pageHeight: scroller ? scroller.scrollHeight : null,
      scrollY: Math.round(sy),
    };
    // Laid-out blocks, single-child wrappers with the same box folded into their child.
    const lines = [];
    const walk = (el, depth) => {
      if (lines.length >= 260) return;
      const tag = el.tagName.toLowerCase();
      if (tag === 'script' || tag === 'style' || tag === 'link' || tag === 'noscript' || tag === 'svg') return;
      const cs = getComputedStyle(el);
      if (cs.display === 'none') return;
      const r = el.getBoundingClientRect();
      const fixed = cs.position === 'fixed' || cs.position === 'sticky';
      if ((r.width === 0 || r.height === 0) && !fixed && el.children.length === 0) return;
      const kids = Array.from(el.children);
      const only = kids.length === 1 ? kids[0].getBoundingClientRect() : null;
      const folded = only && Math.round(only.width) === Math.round(r.width) &&
        Math.round(only.height) === Math.round(r.height) && !fixed;
      if (!folded) {
        let line = '  '.repeat(depth) + tagOf(el) + ' [' + pageBox(el) + ']';
        if (cs.position !== 'static' && cs.position !== 'relative') line += ' ' + cs.position;
        if (cs.visibility !== 'visible') line += ' vis=' + cs.visibility;
        if (cs.overflowX === 'auto' || cs.overflowX === 'scroll') line += ' scrollX';
        const links = el.querySelectorAll('a').length;
        const buttons = el.querySelectorAll('button, [role="button"]').length;
        const inputs = el.querySelectorAll('input, select, textarea').length;
        const imgs = el.querySelectorAll('img').length;
        line += ' kids=' + kids.length + (links ? ' a=' + links : '') + (buttons ? ' b=' + buttons : '') +
          (inputs ? ' in=' + inputs : '') + (imgs ? ' img=' + imgs : '');
        if (Array.from(el.childNodes).some((n) => n.nodeType === 3 && n.nodeValue.trim())) line += ' txt';
        lines.push(line);
      }
      if (depth >= 16 || r.height < 30 || kids.length > 40) return;
      for (const kid of kids) walk(kid, folded ? depth : depth + 1);
    };
    walk(document.body, 0);
    out.blocks = lines;
    // Every link and button: where it is, whether it shows, how it looks and where it leads.
    const controls = Array.from(document.querySelectorAll('a, button, [role="button"], input, select'));
    out.controlsTotal = controls.length;
    out.controls = controls.filter((el) => laidOut(el) || getComputedStyle(el).position === 'fixed').slice(0, 140).map((el) => {
      const h = el.tagName === 'A' ? hrefShape(el.getAttribute('href')) : null;
      let where = '';
      if (h) {
        where = h.raw !== undefined ? ' href=' + h.raw
          : ' ' + (h.sameSite ? '' : 'OTHER-SITE ') + h.path + (h.params.length ? '?' + h.params.join('&') : '') +
            (h.hash ? '#' : '');
      }
      const extra = [];
      if (el.tagName === 'INPUT') extra.push('type=' + el.type);
      if (el.getAttribute('aria-haspopup')) extra.push('popup');
      if (el.hasAttribute('aria-expanded')) extra.push('expanded=' + el.getAttribute('aria-expanded'));
      if (el.getAttribute('target')) extra.push('target');
      if (el.disabled || el.classList.contains('disabled')) extra.push('disabled');
      if (el.querySelector('img, svg, i')) extra.push('icon');
      if (text(el) !== '') extra.push('labelled');
      return tagOf(el) + ' [' + pageBox(el) + ']' + (shown(el, null) ? '' : ' HIDDEN') + where +
        (extra.length ? ' ' + extra.join(' ') : '');
    });
    // Dialogs, menus and pop-ups that are in the page already, shown or not.
    const pop = Array.from(document.querySelectorAll(
      '[role="dialog"], [role="menu"], [role="listbox"], [aria-modal], [class*="modal" i], [class*="dialog" i], ' +
      '[class*="dropdown" i], [class*="popup" i], [class*="popover" i]'));
    out.popupsTotal = pop.length;
    out.popups = pop.slice(0, 40).map((el) => tagOf(el) + ' [' + pageBox(el) + '] ' +
      (hiddenBy(el) || 'shown') + ' a=' + el.querySelectorAll('a').length +
      ' b=' + el.querySelectorAll('button, [role="button"]').length);
    // Field names and kinds of one catalogue entry (public game data; no values). The page's
    // account objects are left alone: they hold the site's tokens.
    const kind = (v) => (Array.isArray(v) ? 'array' : v === null ? 'null' : typeof v);
    const entry = attempt(() => window.globalUserInfos.game_list[0]);
    out.gameListEntry = entry && typeof entry === 'object'
      ? Object.keys(entry).slice(0, 120).map((k) => mask(k) + ':' + attempt(() => kind(entry[k])))
      : null;
    // Names of the page's own globals, without touching their values.
    out.windowNames = attempt(() => Object.keys(window)
      .filter((k) => /^(g_|game|panel|bga|mainsite|globalUserInfos|dojo|vue|__|app|lobby|table)/i.test(k))
      .slice(0, 80));
    return out;
  }

  /**
   * What readPanel made of the game page, as states, found or not, and counts: no texts. Plus,
   * while a menu is open through the shell, the structure of what the bridge takes for its list.
   */
  function panelReadShape() {
    if (!onGamePanel()) return null;
    const p = attempt(panelParts);
    const d = attempt(readPanel);
    if (!p || !d) return { panel: !!p, read: !!d };
    const opts = d.options ? d.options.items : [];
    const list = attempt(menuList);
    return {
      status: d.status,
      statusClass: mask(panelStatusOf(p.root)),
      native: d.native,
      found: {
        buttons: !!p.buttons, config: !!p.config, learn: !!d.learn, play: !!d.play, start: !!d.start,
        kind: !!d.kind, mode: !!d.mode, players: !!d.players, slots: !!p.slots, speed: !!d.speed,
        speedAny: !!p.speedAny, form: !!p.form, optionsRow: !!p.optionsRow, waiting: !!d.waiting,
        waitingRow: !!p.waitingRow, favorite: !!d.favorite,
      },
      proven: Array.from(PANEL_PROVEN),
      counts: {
        tags: d.tags ? d.tags.length : 0,
        options: opts.length,
        choices: opts.filter((o) => o.kind === 'choice').length,
        bools: opts.filter((o) => o.kind === 'bool').length,
        boolsKnown: opts.filter((o) => o.kind === 'bool' && o.checked !== null).length,
        optionSwitches: opts.filter((o) => o.any !== null).length,
        optionSwitchesOn: opts.filter((o) => o.any === true).length,
        withDescription: opts.filter((o) => o.description !== '').length,
        withGroup: opts.filter((o) => o.group !== '').length,
        segments: d.speed ? d.speed.segments : null,
        speedIndex: d.speed ? d.speed.index : null,
        slotsTaken: d.players ? d.players.taken : null,
        slotsFree: d.players ? d.players.free : null,
        waitingCount: d.waiting ? d.waiting.count : null,
        waitingItems: d.waiting ? d.waiting.items.length : null,
        waitingJoins: d.waiting ? d.waiting.items.filter((i) => i.join !== '').length : null,
        menuItems: d.menu ? d.menu.items.length : null,
        menuSelected: d.menu ? d.menu.items.filter((i) => i.selected).length : null,
      },
      flags: {
        startDisabled: d.start ? d.start.disabled : null,
        speedLabel: d.speed ? d.speed.label !== '' : null,
        speedDuration: d.speed ? d.speed.duration !== '' : null,
        speedAnyOn: d.speed ? d.speed.any : null,
        optionsOpen: d.options ? d.options.open : null,
        optionsMore: d.options ? d.options.more : null,
        waitingTitle: d.waiting ? d.waiting.title !== '' : null,
        menuPart: d.menu ? mask(d.menu.part) : null,
        menuFound: d.menu ? d.menu.found : null,
      },
      menuList: list ? {
        el: tagOf(list),
        role: list.getAttribute('role'),
        insideOwner: !!attempt(() => partElement(p, state.panelMenu.part).contains(list)),
        parents: (() => {
          const chain = [];
          for (let n = list.parentElement; n && n !== document.body && chain.length < 8; n = n.parentElement) chain.push(tagOf(n));
          return chain;
        })(),
        items: menuItems(list).slice(0, 12).map((el) => tagOf(el) + (el.getAttribute('role') ? ' role=' + el.getAttribute('role') : '') +
          (el.getAttribute('aria-selected') ? ' aria-selected=' + el.getAttribute('aria-selected') : '')),
      } : null,
      // The first option's ancestors up to the form, for mending the reading of its group title
      // and description: per level the element, how many options it holds, whether it holds a
      // description, and its previous sibling (with or without controls). Structure only.
      optionChain: (() => {
        const el = p.options[0];
        if (!el || !p.form) return null;
        const chain = [];
        for (let n = el; n && n !== p.form && chain.length < 10; n = n.parentElement) {
          const sib = n.previousElementSibling;
          chain.push(tagOf(n) + ' options=' + n.querySelectorAll(PANEL.optionChoice + ', ' + PANEL.optionBool).length +
            ' desc=' + !!n.querySelector(PANEL.optionDescription) +
            ' prev=' + (sib ? tagOf(sib) + (sib.matches(PANEL_CONTROLS) || sib.querySelector(PANEL_CONTROLS) ? ' controls' : '') +
              (text(sib) ? ' text' : '') : '-'));
        }
        return chain;
      })(),
      // Every on-show element that looks like a menu, for when the guess above misses.
      menuCandidates: (attempt(() => Array.from(document.querySelectorAll(PANEL.menuList + ', [class*="dropdown" i]'))
        .filter(displayed).slice(0, 30).map((el) => tagOf(el) + ' [' + boxOf(el) + ']')) || []),
      last: d.last,
    };
  }

  /** The new catalogue fields as shapes: how many games have each, and the kinds of values. */
  function catalogueShape() {
    const list = attempt(() => window.globalUserInfos.game_list);
    if (!Array.isArray(list)) return null;
    const distinct = (field) => {
      const seen = new Map();
      for (const g of list) {
        const v = g[field];
        const key = typeof v === 'string' ? 'string:' + v.slice(0, 8) : typeof v;
        seen.set(key, (seen.get(key) || 0) + 1);
        if (seen.size > 8) break;
      }
      return Array.from(seen.entries()).map(([k, n]) => k + ' x' + n);
    };
    const weights = list.map((g) => g.weight).filter((w) => typeof w === 'number');
    return {
      count: list.length,
      hasTutorial: list.filter((g) => g.has_tutorial === true).length,
      realtime: distinct('realtime'),
      turnbased: distinct('turnbased'),
      weightMin: weights.length ? Math.min.apply(null, weights) : null,
      weightMax: weights.length ? Math.max.apply(null, weights) : null,
      // The kinds of the elements of the tags lists (number, string, object), not the tags.
      tagKinds: Array.from(new Set(list.slice(0, 50).flatMap((g) => (Array.isArray(g.tags)
        ? g.tags.slice(0, 3).map((t) => (Array.isArray(t) ? 'array' : t === null ? 'null' : typeof t))
        : [typeof g.tags])))),
    };
  }

  function probe(depth) {
    const selectors = {};
    for (const s of PROBE_SELECTORS) {
      selectors[s] = attempt(() => document.querySelectorAll(s).length);
    }
    const globals = {};
    for (const g of PROBE_GLOBALS) globals[g] = typeof window[g];

    const gui = attempt(() => (window.gameui && typeof window.gameui === 'object' ? window.gameui : null));
    let guiInfo = null;
    if (gui) {
      guiInfo = { has: {}, gamedatasKeys: attempt(() => Object.keys(gui.gamedatas)), bgaKeys: attempt(() => Object.keys(gui.bga)) };
      for (const k of PROBE_GUI_KEYS) guiInfo.has[k] = attempt(() => typeof gui[k]) || 'undefined';
      guiInfo.gamestateKeys = attempt(() => Object.keys(gui.gamedatas.gamestate));
      guiInfo.playerKeys = attempt(() => Object.keys(Object.values(gui.gamedatas.players)[0]));
    }

    const lines = [];
    if (document.body) outline(document.body, 0, depth || 6, lines);
    const viewport = document.querySelector('meta[name="viewport"]');
    const frames = childFrames().map((frame) => {
      const bridge = childBridge(frame);
      const url = attempt(() => new URL(frame.src, location.href));
      return {
        id: mask(frame.id),
        src: url ? mask(url.origin + url.pathname) : null,
        reachable: !!bridge,
        probe: bridge ? attempt(() => bridge.probe(depth)) : null,
      };
    });
    return {
      frame: isTop ? 'top' : 'child',
      // A site page as structure, first so it survives a report that is cut off.
      panel: attempt(panelShape),
      // The game page as the new-game screen reads it, and the new catalogue fields.
      panelRead: attempt(panelReadShape),
      catalogue: attempt(catalogueShape),
      // Up front, so it survives when a long report is cut off: the "next table" control of
      // this frame and of the frames below it.
      next: attempt(nextShape),
      nextInFrames: childFrames().map((frame) => attempt(() => childBridge(frame).nextShape())),
      // Also up front: the board and the right column, here and in the frames below.
      layout: attempt(layoutShape),
      layoutInFrames: childFrames().map((frame) => attempt(() => childBridge(frame).layoutShape())),
      logChat: attempt(logChatShape),
      url: mask(location.origin + location.pathname),
      kind: state.kind,
      hosted: state.hosted,
      original: state.original,
      styleApplied: !!document.getElementById('spt-style') &&
        getComputedStyle(root).getPropertyValue('--spt-probe').trim() === '1',
      userAgent: navigator.userAgent,
      viewport: {
        innerWidth: window.innerWidth,
        innerHeight: window.innerHeight,
        dpr: window.devicePixelRatio,
        meta: viewport ? viewport.getAttribute('content') : null,
      },
      htmlClass: mask(root.className),
      htmlTheme: root.getAttribute('data-theme'),
      bodyId: document.body ? document.body.id : null,
      bodyClass: document.body ? mask(document.body.className) : null,
      globals: globals,
      gameui: guiInfo,
      game: gameShape(),
      tables: tablesShape(),
      games: attempt(() => { const g = readGames(); return g ? { count: g.length, favourites: g.filter((x) => x.f).length } : null; }),
      selectors: selectors,
      outline: lines,
      frames: frames,
    };
  }

  // ---- commands from the native shell -------------------------------------

  /** The native shell can only reach the top frame; pass a command on to the frames below. */
  function forward(name, arg) {
    for (const frame of childFrames()) {
      const bridge = childBridge(frame);
      if (bridge) attempt(() => bridge.command(name, arg));
    }
  }

  /**
   * The user tapped a native copy of a status-bar button: press the page's own button. Only
   * buttons in the status bar qualify, and only if the button still reads what the user saw.
   */
  function pressBarButton(arg) {
    const bar = document.getElementById('page-title');
    const el = arg && arg.id ? document.getElementById(String(arg.id)) : null;
    if (!bar || !el || !bar.contains(el) || !shown(el, bar)) return;
    if (el.classList.contains('disabled') || text(el) !== String(arg.label || '')) return;
    el.click();
  }

  window.__speeltafel = {
    version: 1,
    command: function (name, arg) {
      if (name === 'probe') {
        post({ t: 'probe', data: attempt(() => probe(arg)) || { error: 'probe failed' } });
      } else if (name === 'openTable') {
        // Sent when the user taps a table in the native list: follow the page's own link.
        const link = Array.from(document.querySelectorAll('.bga-table-list-item a[href*="table="]'))
          .filter(laidOut)
          .find((a) => tableIdOf(a) === String(arg));
        if (link) link.click();
      } else if (name === 'toast') {
        pressToastButton(arg);
      } else if (Object.prototype.hasOwnProperty.call(PANEL_COMMANDS, name)) {
        // The game page is always the top page.
        if (onGamePanel()) panelCommand(name, arg);
      } else if (name === 'original') {
        state.original = !!arg;
        applyShell();
        forward(name, arg);
      } else if (name === 'action' || name === 'view' || name === 'menu' || name === 'chat') {
        // Meant for the document that owns the table; from the top page, pass it down.
        if (!gameInstance()) {
          forward(name, arg);
        } else if (name === 'chat') {
          setChat(arg);
          tick(); // report the new state at once rather than on the next round
        } else if (name === 'view') {
          setView(String(arg));
          tick(); // the shell reads the view from the report: send it at once
        } else if (name === 'menu') {
          state.menu = !!arg;
          applyShell();
          window.scrollTo(0, 0);
        } else {
          pressBarButton(arg);
        }
      }
    },
    probe: probe,
    nextShape: nextShape,
    layoutShape: layoutShape,
  };

  applyShell();
  document.addEventListener('DOMContentLoaded', tick);
  window.addEventListener('load', tick);
  document.addEventListener('visibilitychange', tick);
  setInterval(tick, 500);
}
