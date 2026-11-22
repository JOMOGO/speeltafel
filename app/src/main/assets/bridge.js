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
    lastSig: '',
    lastGames: '',
    lastToasts: '[]',
    nativeToasts: false,  // the site's pop-up messages are being shown natively
    nativeGame: false,    // this document is a table shown with the native table screen
    nativeActions: false, // its status bar is drawn natively
    view: 'board',        // 'board' or 'panels': which part of the table the page shows
    menu: false,          // the site's own in-game menu bar is asked for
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
    root.classList.toggle('spt-menu', state.nativeGame && state.menu);
    if (!document.getElementById('spt-style')) {
      const style = document.createElement('style');
      style.id = 'spt-style';
      style.textContent = SPT_CSS;
      (document.head || root).appendChild(style);
    }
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
    if (!bar || !titleEl) return { title: '', actions: [], next: '', nextLabel: '', busy: '', native: false };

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
    for (const [id, tone, glyph] of BAR_SITE_CONTROLS) {
      const el = document.getElementById(id);
      if (!el || !bar.contains(el) || !shown(el, bar)) continue;
      if (!glyph && (!plain(el) || !text(el))) continue; // left for the catch-all below
      known.add(el);
      actions.push({ id: id, label: text(el), disabled: false, tone: tone, glyph: glyph });
    }

    // "Go to my next table": a site control that sits in the same bar. It comes in an
    // icon-only and a labelled variant, so its text is carried along like any other button's.
    const next = Array.from(bar.querySelectorAll('#gotonexttable_wrap a')).find((a) => a.id && shown(a, bar));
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
      busy: busyWrap && shown(busyWrap, bar) ? (text(document.getElementById('gameaction_status')) || '...') : '',
      native: plain(titleEl) && !unknown,
    };
  }

  /** Containers of the status bar, as seen on a real table. */
  const BAR_PARTS = new Set([
    'pagemaintitle_wrap', 'maintitlebar_content', 'synchronous_notif_icon', 'active_player_statusbar',
    'pagemaintitletext', 'generalactions', 'gotonexttable_wrap', 'undoredo_wrap', 'gameaction_status_wrap',
  ]);
  const BAR_SUBTREES = '#active_player_statusbar, #pagemaintitletext, #gameaction_status_wrap';
  /** [element id, tone, glyph]: the site's own extra controls in the bar. */
  const BAR_SITE_CONTROLS = [
    ['undo_button', 'secondary', 'undo'],
    ['redo_button', 'secondary', 'redo'],
    ['not_playing_help', 'secondary', ''],
    ['ai_not_playing', 'secondary', ''],
    ['skip_player_turn', 'alert', ''],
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
      via: via,
    };
  }

  /** The turn header lives in the top bar, which the shell hides; judge it by its own styles. */
  function laidOutOrHiddenByShell(el) {
    return shown(el, document.getElementById('topbar'));
  }

  // ---- the user's tables ("games in progress" page) ------------------------

  function laidOut(el) {
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }

  /** In how many of the user's tables the page's own data says it is the user's turn. */
  function countTurnFlags() {
    const info = window.globalUserInfos;
    const tables = info.table_infos.tables;
    const me = String(info.id);
    let n = 0;
    for (const id in tables) {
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
    return { cards: cards.length, sections: sections, tables: Array.from(byId.values()) };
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
      };
    }).filter((g) => g.n !== '');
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
    const game = hasGame ? attempt(readGame) : null;
    state.nativeGame = !!game && (game.mobile || game.desktop);
    state.nativeActions = state.nativeGame && game.bar.native;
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
      const tablesJson = JSON.stringify(tables);
      if (tablesJson !== state.lastTables) {
        state.lastTables = tablesJson;
        post({ t: 'tables', d: tables });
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
        hasNext: g.bar.next !== '',
        busy: g.bar.busy !== '',
      },
      via: g.via,
    };
  }

  /** Counts only, for the diagnostics report. */
  function tablesShape() {
    const t = attempt(readTables);
    if (!t) return null;
    return {
      cards: t.cards,
      sections: t.sections,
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
      } else if (name === 'original') {
        state.original = !!arg;
        applyShell();
        forward(name, arg);
      } else if (name === 'action' || name === 'view' || name === 'menu') {
        // Meant for the document that owns the table; from the top page, pass it down.
        if (!gameInstance()) {
          forward(name, arg);
        } else if (name === 'view') {
          state.view = arg === 'panels' ? 'panels' : 'board';
          applyShell();
          window.scrollTo(0, 0);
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
  };

  applyShell();
  document.addEventListener('DOMContentLoaded', tick);
  window.addEventListener('load', tick);
  document.addEventListener('visibilitychange', tick);
  setInterval(tick, 500);
}
