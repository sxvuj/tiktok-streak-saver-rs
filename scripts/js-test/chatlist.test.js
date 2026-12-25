// Fake TikTok DM page with a realistic chat list: it scrolls, only part of it is rendered at a time
// (virtualized), older chats load late (lazy loading) and a clicked chat opens after a delay (slow
// phone). Covers the 1.3.1 bug where friends that were really in the list came back as
// "User not found in chat list".
// Usage: node chatlist.test.js ../../crates/streak-saver-core/assets/tiktok_automation.js
const fs = require('fs');
const { JSDOM } = require('jsdom');

const SCRIPT = fs.readFileSync(process.argv[2], 'utf8');
const ROW = 72;          // px per chat row
const VIEW = 648;        // px of visible list (9 rows)

function escapeJs(s) {
  return s.replace(/\\/g, '\\\\').replace(/'/g, "\\'").replace(/"/g, '\\"').replace(/\n/g, '\\n');
}
function render(user, msg, isGroup, displayName) {
  return SCRIPT.replace('[UserName]', escapeJs(user)).replace('[Message]', escapeJs(msg))
    .replace('[IsGroup]', isGroup ? 'true' : 'false').replace('[DisplayName]', escapeJs(displayName || ''));
}

// opts: count, virtual (bool), overscan, firstBatch, batch, loadDelay, clickDelay, wrapper (bool),
//       blankHeaderWhileLoading (bool), names (fn i -> nickname), changedHeader (bool),
//       newLayout (bool: header read from data-e2e parts, as TikTok has it since 25 Dec 2026),
//       groups (chat indexes), idText (fn username -> header text), memberInThread (username)
function makePage(opts) {
  const count = opts.count;
  const chats = [];
  for (let i = 0; i < count; i++) {
    chats.push({ username: 'user' + i, name: opts.names ? opts.names(i) : 'Nick ' + i });
  }
  const dom = new JSDOM(`<!doctype html><body>
    <div id="side"><div id="list"><div id="spacer"></div></div></div>
    <div id="panel">
      <div data-e2e="chat-header" id="header"></div>
      <div id="thread"></div>
      <div class="DraftEditor-root"><div class="DraftEditor-editorContainer"><div id="box" contenteditable="true" role="textbox"></div></div></div>
      <div data-e2e="message-send" id="send">send</div>
    </div></body>`, { url: 'https://www.tiktok.com/messages?lang=en', runScripts: 'outside-only' });
  const w = dom.window, d = w.document;

  let now = 0, seq = 0; const timers = [];
  w.setTimeout = (fn, ms) => { timers.push({ at: now + (ms || 0), seq: seq++, fn }); return seq; };
  function advance(ms) {
    const end = now + ms;
    for (;;) {
      timers.sort((a, b) => a.at - b.at || a.seq - b.seq);
      if (!timers.length || timers[0].at > end) break;
      const t = timers.shift(); now = t.at; t.fn();
    }
    now = end;
  }
  w.DataTransfer = class { constructor() { this.d = {}; } setData(k, v) { this.d[k] = v; } getData(k) { return this.d[k] || ''; } };
  w.ClipboardEvent = class extends w.Event { constructor(t, i) { super(t, i); this.clipboardData = i.clipboardData; } };

  const box = d.getElementById('box');
  const thread = d.getElementById('thread');
  const header = d.getElementById('header');
  const list = d.getElementById('list');
  const state = { open: -1, sent: chats.map(() => []), results: [], log: [], clicks: 0 };

  class ContentState { constructor(t) { this.t = t; } static createFromText(t) { return new ContentState(t); } }
  class EditorState {
    constructor(c) { this.c = c; }
    getCurrentContent() { return this.c; }
    static push(s, c) { return new EditorState(c); }
    static moveFocusToEnd(s) { return s; }
  }
  const draft = {
    editor: box,
    props: { editorState: new EditorState(new ContentState('')), onChange(s) { this.editorState = s; box.textContent = s.getCurrentContent().t; } },
    focus() {},
    _onPaste(e) { box.textContent += e.clipboardData.getData('text/plain'); },
  };
  box['__reactFiber$x1'] = { stateNode: null, return: { stateNode: draft, return: null } };
  d.execCommand = (cmd, _ui, val) => {
    if (cmd === 'delete') box.textContent = '';
    if (cmd === 'insertText') box.textContent += val;
    return true;
  };
  d.getElementById('send').addEventListener('click', () => {
    const t = box.textContent;
    if (!t || state.open < 0) return;
    state.sent[state.open].push(t);
    const p = d.createElement('p'); p.textContent = t; thread.appendChild(p);
    box.textContent = '';
  });

  // TikTok renamed the chat header: chats still open, but none of the known selectors match.
  if (opts.changedHeader) {
    header.removeAttribute('data-e2e');
    header.setAttribute('class', 'css-1abc-DivTitleBar');
  }

  // Optional wrapper whose data-e2e also contains "conversation" (a broad selector matches it).
  if (opts.wrapper) list.setAttribute('data-e2e', 'conversation-list');

  // ── Scrollable list model ──
  let loaded = Math.min(count, opts.firstBatch || count);
  let top = 0;
  let loading = false;
  const maxTop = () => Math.max(0, loaded * ROW - VIEW);
  Object.defineProperty(list, 'clientHeight', { get: () => VIEW });
  Object.defineProperty(list, 'scrollHeight', { get: () => loaded * ROW });
  Object.defineProperty(list, 'scrollTop', {
    get: () => top,
    set: v => {
      top = Math.max(0, Math.min(maxTop(), Math.round(v)));
      renderRows();
      maybeLoadMore();
    },
  });
  list.scrollTo = (o) => { list.scrollTop = typeof o === 'object' ? o.top : o; };
  function maybeLoadMore() {
    if (loading || loaded >= count) return;
    if (top + VIEW >= loaded * ROW - ROW) {
      loading = true;
      w.setTimeout(() => {
        loaded = Math.min(count, loaded + (opts.batch || 20));
        loading = false;
        renderRows();
      }, opts.loadDelay || 0);
    }
  }
  function openChatNewLayout(i) {
    header.removeAttribute('data-e2e');
    header.innerHTML = '';
    const part = (tag, e2e, text) => {
      const el = d.createElement(tag); el.setAttribute('data-e2e', e2e); el.textContent = text; return el;
    };
    header.appendChild(part('img', 'top-chat-avatar', ''));
    header.appendChild(part('p', 'dm-new-chat-nickname', chats[i].name));
    if (!(opts.groups || []).includes(i)) {
      const text = opts.idText ? opts.idText(chats[i].username) : '@' + chats[i].username;
      header.appendChild(part('p', 'chat-uniqueid', text));
    }
    thread.setAttribute('data-e2e', 'dm-new-message-list');
    thread.innerHTML = '';
    // A message can name its sender with the same label the header uses.
    if (opts.memberInThread) thread.appendChild(part('p', 'chat-uniqueid', '@' + opts.memberInThread));
    state.sent[i].forEach(t => { const p = d.createElement('p'); p.textContent = t; thread.appendChild(p); });
    box.textContent = '';
  }
  function openChat(i) {
    state.open = i;
    if (opts.newLayout) return openChatNewLayout(i);
    header.innerHTML = '';
    const a = d.createElement('a'); a.setAttribute('href', '/@' + chats[i].username); a.textContent = chats[i].name; header.appendChild(a);
    thread.innerHTML = '';
    state.sent[i].forEach(t => { const p = d.createElement('p'); p.textContent = t; thread.appendChild(p); });
    box.textContent = '';
  }
  function makeRow(i) {
    const el = d.createElement('div');
    el.setAttribute('data-e2e', 'dm-new-conversation-item');
    const n = d.createElement('p'); n.textContent = chats[i].name; el.appendChild(n);
    const m = d.createElement('p'); m.textContent = 'last message ' + (i % 7); el.appendChild(m);
    el.addEventListener('click', () => {
      state.clicks++;
      if (opts.blankHeaderWhileLoading) header.innerHTML = '';
      w.setTimeout(() => openChat(i), opts.clickDelay || 300);
    });
    return el;
  }
  function renderRows() {
    let from = 0, to = loaded;
    if (opts.virtual) {
      const os = opts.overscan == null ? 3 : opts.overscan;
      from = Math.max(0, Math.floor(top / ROW) - os);
      to = Math.min(loaded, Math.ceil((top + VIEW) / ROW) + os);
    }
    // Keyed like React: rows that stay in range keep their DOM node, rows out of range are removed.
    for (const k of Object.keys(rows)) {
      const i = +k;
      if (i < from || i >= to) { rows[k].remove(); delete rows[k]; }
    }
    for (let i = from; i < to; i++) {
      if (!rows[i]) rows[i] = makeRow(i);
      list.appendChild(rows[i]); // keeps document order
    }
  }
  const rows = {};
  renderRows();

  w.StreakApp = {
    log: m => state.log.push(m),
    logFor: (tok, m) => state.log.push(m),
    result: (tok, user, ok, err) => state.results.push({ tok, user, ok, err, at: now }),
    onMessageSent: (user, ok, err) => state.results.push({ tok: null, user, ok, err, at: now }),
  };
  function inject(token, user, msg, displayName, isGroup) {
    w.eval("window.__streakToken='" + token + "';" + render(user, msg, !!isGroup, displayName));
  }
  return { w, d, state, advance, inject, chats, list, get now() { return now; } };
}

const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond });
  console.log((cond ? 'PASS ' : 'FAIL ') + name + (cond ? '' : '  -> ' + JSON.stringify(detail)));
}
function sentOnlyTo(p, i, msg) {
  return JSON.stringify(p.state.sent[i]) === JSON.stringify([msg]) &&
    p.state.sent.every((s, j) => j === i || s.length === 0);
}
function run(p, ms) { p.advance(ms || 8 * 60 * 1000); return p.state.results[0] || {}; }

// A. Virtualized list (only ~15 rows in the DOM), friend 25 rows down.
{
  const p = makePage({ count: 60, virtual: true });
  p.inject('a', 'user25', 'api', 'Nick 25');
  const r = run(p);
  check('A virtualized list: friend 25 rows down is found', r.ok && sentOnlyTo(p, 25, 'api'), [r, p.state.log.slice(-5)]);
}

// B. Same, friend far down at row 52.
{
  const p = makePage({ count: 60, virtual: true });
  p.inject('b', 'user52', 'api', 'Nick 52');
  const r = run(p);
  check('B virtualized list: friend at row 52 is found', r.ok && sentOnlyTo(p, 52, 'api'), [r, p.state.log.slice(-5)]);
}

// C. Lazy loading: 20 chats at first, 20 more 3 s after reaching the bottom (slow network).
{
  const p = makePage({ count: 60, virtual: false, firstBatch: 20, batch: 20, loadDelay: 3000 });
  p.inject('c', 'user47', 'api', 'Nick 47');
  const r = run(p);
  check('C lazy loading: friend in the third batch is found', r.ok && sentOnlyTo(p, 47, 'api'), [r, p.state.log.slice(-5)]);
}

// D. Slow phone: a clicked chat takes 2.5 s to open (old script waited a fixed 1.5 s).
{
  const p = makePage({ count: 12, virtual: false, clickDelay: 2500 });
  p.inject('d', 'user6', 'api', 'Nick 6');
  const r = run(p);
  check('D slow click: friend is found and nobody else gets the message', r.ok && sentOnlyTo(p, 6, 'api'), [r, p.state.sent.map(s => s.length), p.state.log.slice(-5)]);
}

// E. Slow phone and the header goes blank while the next chat loads.
{
  const p = makePage({ count: 12, virtual: false, clickDelay: 2500, blankHeaderWhileLoading: true });
  p.inject('e', 'user9', 'api', 'Nick 9');
  const r = run(p);
  check('E blank header while loading: friend is found', r.ok && sentOnlyTo(p, 9, 'api'), [r, p.state.log.slice(-5)]);
}

// F. A wrapper element also matches the broad "conversation" selector.
{
  const p = makePage({ count: 40, virtual: true, wrapper: true });
  p.inject('f', 'user30', 'api', 'Nick 30');
  const r = run(p);
  check('F wrapper with conversation in data-e2e: friend is found', r.ok && sentOnlyTo(p, 30, 'api'), [r, p.state.log.slice(-5)]);
}

// G. List left scrolled down by the previous friend: a friend near the top is still found.
{
  const p = makePage({ count: 60, virtual: true });
  p.list.scrollTop = 40 * ROW;
  p.inject('g', 'user2', 'api', 'Nick 2');
  const r = run(p);
  check('G list left scrolled down: friend near the top is found', r.ok && sentOnlyTo(p, 2, 'api'), [r, p.state.log.slice(-5)]);
}

// H. Display-name shortcut: friend found with few clicks.
{
  const p = makePage({ count: 60, virtual: true });
  p.inject('h', 'user40', 'api', 'Nick 40');
  const r = run(p);
  check('H display name: friend at row 40 found with at most 3 clicks', r.ok && p.state.clicks <= 3, [r, p.state.clicks]);
}

// I. Display name changed since import: still found by clicking through.
{
  const p = makePage({ count: 30, virtual: true });
  p.inject('i', 'user20', 'api', 'Old Nickname');
  const r = run(p);
  check('I stale display name: friend still found', r.ok && sentOnlyTo(p, 20, 'api'), [r, p.state.log.slice(-5)]);
}

// J. Two people share a nickname: the one with the right @username gets it.
{
  const p = makePage({ count: 30, virtual: true, names: i => (i === 5 || i === 18) ? 'Same Name' : 'Nick ' + i });
  p.inject('j', 'user18', 'api', 'Same Name');
  const r = run(p);
  check('J shared nickname: only the right @username gets the message', r.ok && sentOnlyTo(p, 18, 'api'), [r, p.state.sent.map(s => s.length)]);
}

// K. Really not there: clean failure that says how far it looked.
{
  const p = makePage({ count: 50, virtual: true, firstBatch: 25, batch: 25, loadDelay: 2000 });
  p.inject('k', 'ghost', 'api', 'Ghost');
  const r = run(p);
  check('K missing friend: not found reported', !r.ok && /^User not found in chat list/.test(r.err || ''), r);
  check('K missing friend: error says how many chats were checked', /checked 50 chats/.test(r.err || ''), r);
  check('K missing friend: nothing sent', p.state.sent.every(s => s.length === 0), p.state.sent.map(s => s.length));
}

// L. Unknown header markup: chats open but cannot be named. Not "not found" (that would switch
// every friend off after three runs), nothing sent, and the page layout is written down.
{
  const p = makePage({ count: 30, virtual: true, changedHeader: true });
  p.inject('l', 'user5', 'api', 'Nick 5');
  const r = run(p);
  check('L unreadable header: its own error, not "not found"', !r.ok && /^Could not read the chat header/.test(r.err || ''), r);
  check('L unreadable header: gives up after three chats', p.state.clicks <= 6, p.state.clicks);
  check('L unreadable header: nothing sent', p.state.sent.every(s => s.length === 0), p.state.sent.map(s => s.length));
  const diag = p.state.log.filter(l => l.includes('[HEADER-DIAG]')).join('\n');
  check('L unreadable header: layout logged without names', /DivTitleBar/.test(diag) && !/user\d|Nick|last message/.test(diag), diag);
}

// M. New header: no chat-header and no ChatHeader class, the username is in chat-uniqueid.
{
  const p = makePage({ count: 40, virtual: true, newLayout: true, clickDelay: 1000 });
  p.inject('m', 'user25', 'api', 'user25');
  const r = run(p);
  check('M new header: friend is found and gets the message', r.ok && sentOnlyTo(p, 25, 'api'), [r, p.state.log.slice(-6)]);
}

// N. New header: a sender named in the messages of another chat is not that chat.
{
  const p = makePage({ count: 30, virtual: true, newLayout: true, memberInThread: 'user12' });
  p.inject('n', 'user12', 'api', 'user12');
  const r = run(p);
  check('N new header: a username inside the messages is ignored', r.ok && sentOnlyTo(p, 12, 'api'), [r, p.state.sent.map(s => s.length)]);
}

// O. New header, group: found by its title. A friend whose nickname contains it gets nothing.
{
  const p = makePage({ count: 30, virtual: true, newLayout: true, groups: [20],
    names: i => i === 3 ? 'best squad fan' : i === 20 ? 'best squad' : 'Nick ' + i });
  p.inject('o', 'best squad', 'api', 'best squad', true);
  const r = run(p);
  check('O new header: the group gets the message, not the similar friend', r.ok && sentOnlyTo(p, 20, 'api'), [r, p.state.sent.map(s => s.length), p.state.log.slice(-6)]);
}

// P. New header whose username text is not what is expected: stop, do not report "not found".
{
  const p = makePage({ count: 30, virtual: true, newLayout: true, idText: u => u + ' is active now' });
  p.inject('p', 'user20', 'api', 'user20');
  const r = run(p);
  check('P unexpected username text: header error after eight chats', !r.ok && /^Could not read the chat header/.test(r.err || '') && p.state.clicks <= 16, [r, p.state.clicks]);
  check('P unexpected username text: nothing sent', p.state.sent.every(s => s.length === 0), p.state.sent.map(s => s.length));
}

// Q. New header, friend not in the list: still an ordinary "not found".
{
  const p = makePage({ count: 20, virtual: true, newLayout: true });
  p.inject('q', 'ghost', 'api', 'ghost');
  const r = run(p);
  check('Q new header: a missing friend is still "not found"', !r.ok && /^User not found in chat list/.test(r.err || ''), r);
}

const failed = results.filter(r => !r.ok).length;
console.log(`\n${results.length - failed}/${results.length} passed`);
process.exit(failed ? 1 : 0);
