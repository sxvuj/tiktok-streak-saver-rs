// Fake TikTok DM page that runs tiktok_automation.js under a virtual clock. Covers the 1.3.0 bugs:
// two messages in one bubble, a stale script typing after the app moved on, and success reported
// for a message that was never sent. Also a direct message going into a group chat.
// Usage: node automation.test.js ../../crates/streak-saver-core/assets/tiktok_automation.js
const fs = require('fs');
const { JSDOM } = require('jsdom');

const SCRIPT = fs.readFileSync(process.argv[2], 'utf8');

function escapeJs(s) {
  return s.replace(/\\/g, '\\\\').replace(/'/g, "\\'").replace(/"/g, '\\"').replace(/\n/g, '\\n');
}
function render(user, msg, isGroup) {
  return SCRIPT.replace('[UserName]', escapeJs(user)).replace('[Message]', escapeJs(msg)).replace('[IsGroup]', isGroup ? 'true' : 'false').replace('[DisplayName]', '');
}

function makePage(opts) {
  const chats = opts.chats; // [{username, name, isGroup, draft}]
  const url = opts.url || 'https://www.tiktok.com/messages?lang=en';
  const dom = new JSDOM(`<!doctype html><body>
    <div id="list"></div>
    <div id="panel">
      <div data-e2e="chat-header" id="header"></div>
      <div id="thread"></div>
      <div class="DraftEditor-root"><div class="DraftEditor-editorContainer"><div id="box" contenteditable="true" role="textbox"></div></div></div>
      <div data-e2e="message-send" id="send">send</div>
    </div></body>`, { url, runScripts: 'outside-only' });
  const w = dom.window, d = w.document;

  // Virtual clock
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

  // Missing browser APIs in jsdom
  w.DataTransfer = class { constructor() { this.d = {}; } setData(k, v) { this.d[k] = v; } getData(k) { return this.d[k] || ''; } };
  w.ClipboardEvent = class extends w.Event { constructor(t, i) { super(t, i); this.clipboardData = i.clipboardData; } };

  const box = d.getElementById('box');
  const thread = d.getElementById('thread');
  const header = d.getElementById('header');
  const state = { open: -1, sent: chats.map(() => []), drafts: chats.map(c => c.draft || ''), log: [], results: [] };

  // Minimal Draft.js-like classes
  class ContentState { constructor(t) { this.t = t; } static createFromText(t) { return new ContentState(t); } }
  class EditorState {
    constructor(c) { this.c = c; }
    getCurrentContent() { return this.c; }
    static push(s, c) { return new EditorState(c); }
    static moveFocusToEnd(s) { return s; }
  }
  const draft = {
    editor: box,
    props: opts.noEditorState ? {} : {
      editorState: new EditorState(new ContentState('')),
      onChange(s) { this.editorState = s; setBox(s.getCurrentContent().t); },
    },
    focus() {},
    _onPaste(e) { setBox(box.textContent + e.clipboardData.getData('text/plain')); },
  };
  box['__reactFiber$x1'] = { stateNode: null, return: { stateNode: draft, return: null } };
  function setBox(t) {
    box.textContent = t;
    if (state.open >= 0) state.drafts[state.open] = t;
  }
  d.execCommand = (cmd, _ui, val) => {
    if (cmd === 'delete') setBox('');
    if (cmd === 'insertText') setBox(box.textContent + val);
    return true;
  };

  function doSend() {
    const t = box.textContent;
    if (!t || state.open < 0) return;
    // previewOnly: the box empties and only the chat list repeats the text.
    if (opts.previewOnly) {
      setBox('');
      list.children[state.open].querySelector('span').textContent = t;
      return;
    }
    state.sent[state.open].push(t);
    const p = d.createElement('p'); p.textContent = t; thread.appendChild(p);
    // emojiImages: the bubble is split into spans and the emoji is an image without text.
    if (opts.emojiImages) p.innerHTML = '<span>api </span><span>nyala</span><img>';
    // slowClear: the bubble shows at once but the box only empties much later (slow phone).
    if (opts.slowClear) w.setTimeout(() => setBox(''), opts.slowClear); else setBox('');
  }
  d.getElementById('send').addEventListener('click', () => { if (!opts.brokenButton) doSend(); });
  box.addEventListener('keydown', e => { if (e.key === 'Enter' && opts.enterWorks) doSend(); });

  function openChat(i) {
    state.open = i;
    const c = chats[i];
    header.innerHTML = '';
    if (c.isGroup) {
      header.textContent = c.name + ' 3 members';
    } else {
      const a = d.createElement('a'); a.setAttribute('href', '/@' + c.username); a.textContent = c.name; header.appendChild(a);
    }
    thread.innerHTML = '';
    // Every incoming group message has the sender's avatar, linking to that member's profile.
    (c.members || []).forEach(m => { const a = d.createElement('a'); a.setAttribute('href', '/@' + m); thread.appendChild(a); });
    state.sent[i].forEach(t => { const p = d.createElement('p'); p.textContent = t; thread.appendChild(p); });
    box.textContent = state.drafts[i];
  }
  const list = d.getElementById('list');
  chats.forEach((c, i) => {
    const el = d.createElement('div');
    el.setAttribute('data-e2e', 'conversation-item');
    el.textContent = c.name;
    el.appendChild(d.createElement('span'));
    el.addEventListener('click', () => w.setTimeout(() => openChat(i), 300));
    list.appendChild(el);
  });

  w.StreakApp = {
    log: m => state.log.push(m),
    logFor: (tok, m) => state.log.push('[' + tok + '] ' + m),
    result: (tok, user, ok, err) => state.results.push({ tok, user, ok, err, at: now }),
    onMessageSent: (user, ok, err) => state.results.push({ tok: null, user, ok, err, at: now }),
  };
  function inject(token, user, msg, isGroup) {
    w.eval((token === null ? '' : "window.__streakToken='" + token + "';") + render(user, msg, isGroup));
  }
  return { w, d, state, advance, inject, openChat, chats, get now() { return now; } };
}

const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond });
  console.log((cond ? 'PASS ' : 'FAIL ') + name + (cond ? '' : '  -> ' + JSON.stringify(detail)));
}
const people = () => [
  { username: 'aaron', name: 'Aaron' },
  { username: 'vae', name: 'Vae' },
  { username: 'dea', name: 'Dea' },
  { username: 'bantal', name: 'Bantal' },
  { username: 'aiska', name: 'Aiska', draft: 'leftover api' },
  { username: 'ambon', name: 'Ambon' },
  { name: 'grup baru 9c', isGroup: true },
];

// 1. Normal send replaces a leftover draft, one clean bubble
{
  const p = makePage({ chats: people() });
  p.inject('t1', 'aiska', 'apinya nyala', false);
  p.advance(60000);
  check('1 draft replaced: one bubble with only the message', JSON.stringify(p.state.sent[4]) === '["apinya nyala"]', p.state.sent[4]);
  check('1 reported success once with token', p.state.results.length === 1 && p.state.results[0].ok && p.state.results[0].tok === 't1', p.state.results);
  check('1 no other chat got a message', p.state.sent.every((s, i) => i === 4 || s.length === 0), p.state.sent);
}

// 2. Race: a stale script (given up on) must stop; only the new target gets a message
{
  const p = makePage({ chats: people() });
  p.inject('A', 'ambon', 'msg for ambon', false);
  p.advance(1500); // A is mid-scan (the name pass finds a friend within a few seconds now)
  p.inject('B', 'dea', 'msg for dea', false); // replaces token
  p.advance(120000);
  check('2 stale script sent nothing', p.state.sent[5].length === 0, p.state.sent[5]);
  check('2 new target got exactly its message', JSON.stringify(p.state.sent[2]) === '["msg for dea"]', p.state.sent[2]);
  check('2 only the current token reported', p.state.results.length === 1 && p.state.results[0].tok === 'B', p.state.results);
  check('2 no bubble anywhere has two messages', p.state.sent.flat().every(t => t === 'msg for dea'), p.state.sent);
}

// 3. Send does nothing at all: failure, box emptied, no false success
{
  const p = makePage({ chats: people(), brokenButton: true, enterWorks: false });
  p.inject('t3', 'vae', 'streak', false);
  p.advance(120000);
  check('3 reports failure', p.state.results.length === 1 && !p.state.results[0].ok, p.state.results);
  check('3 failure says not sent', /did not send/.test((p.state.results[0] || {}).err || ''), p.state.results);
  check('3 box left empty (no leftover to merge later)', p.state.drafts[1] === '', p.state.drafts[1]);
  check('3 nothing sent', p.state.sent[1].length === 0, p.state.sent[1]);
}

// 4. Button broken but Enter works: success
{
  const p = makePage({ chats: people(), brokenButton: true, enterWorks: true });
  p.inject('t4', 'aaron', 'yo streak', false);
  p.advance(120000);
  check('4 Enter fallback sends', JSON.stringify(p.state.sent[0]) === '["yo streak"]', p.state.sent[0]);
  check('4 success reported', p.state.results.length === 1 && p.state.results[0].ok, p.state.results);
}

// 5. Group target
{
  const p = makePage({ chats: people() });
  p.inject('t5', 'grup baru 9c', 'api 🔥', true);
  p.advance(120000);
  check('5 group got the message', JSON.stringify(p.state.sent[6]) === '["api 🔥"]', p.state.sent[6]);
  check('5 success reported', p.state.results.length === 1 && p.state.results[0].ok, p.state.results);
}

// 6. Not in the list: clean failure
{
  const p = makePage({ chats: people() });
  p.inject('t6', 'nobody', 'x', false);
  p.advance(200000);
  check('6 not found reported', p.state.results.length === 1 && /^User not found in chat list/.test(p.state.results[0].err), p.state.results);
  check('6 nothing sent', p.state.sent.every(s => s.length === 0), p.state.sent);
}

// 7. No editor-state access: paste fallback still replaces the draft
{
  const p = makePage({ chats: people(), noEditorState: true });
  p.inject('t7', 'aiska', 'apiii', false);
  p.advance(120000);
  check('7 paste fallback: one clean bubble', JSON.stringify(p.state.sent[4]) === '["apiii"]', p.state.sent[4]);
}

// 8. Retry of the same chat after a failed attempt: no doubled text
{
  const p = makePage({ chats: people(), brokenButton: true, enterWorks: false });
  p.inject('r1', 'dea', 'first try', false);
  p.advance(120000);
  // fix the button, then the app retries with the same message
  p.d.getElementById('send').replaceWith(p.d.getElementById('send').cloneNode(true));
  p.d.getElementById('send').addEventListener('click', () => {
    const box = p.d.getElementById('box'); const t = box.textContent;
    if (t) { p.state.sent[2].push(t); box.textContent = ''; p.state.drafts[2] = ''; }
  });
  p.inject('r2', 'dea', 'first try', false);
  p.advance(120000);
  check('8 retry sends exactly one copy', JSON.stringify(p.state.sent[2]) === '["first try"]', p.state.sent[2]);
}

// 9. Legacy path without a token still works (console testing)
{
  const p = makePage({ chats: people() });
  p.inject(null, 'vae', 'hi', false);
  p.advance(60000);
  check('9 tokenless run works', JSON.stringify(p.state.sent[1]) === '["hi"]' && p.state.results[0].ok, [p.state.sent[1], p.state.results]);
}

// 10. Slow box clear after a working click: no second copy through Enter
{
  const p = makePage({ chats: people(), enterWorks: true, slowClear: 9000 });
  p.inject('t10', 'dea', 'once only', false);
  p.advance(120000);
  check('10 slow clear: exactly one copy sent', JSON.stringify(p.state.sent[2]) === '["once only"]', p.state.sent[2]);
  check('10 slow clear: success reported', p.state.results.length === 1 && p.state.results[0].ok, p.state.results);
}

// 11. Name with an apostrophe on a page with no chats: reports instead of dying silently
{
  const p = makePage({ chats: [] });
  p.inject('t11', "squad's chat", 'x', true);
  p.advance(60000);
  check('11 apostrophe name: failure reported', p.state.results.length === 1 && !p.state.results[0].ok, p.state.results);
}

// A group above the friend in the list, where that friend has written. The friend's row shows the
// nickname, not the @username, so every chat is opened from the top.
const groupAbove = () => [
  { name: 'grup kelas', isGroup: true, members: ['someone', 'galan789'] },
  { name: 'grup lain', isGroup: true, members: ['galan789'] },
  { username: 'galan789', name: 'Fannntzy' },
];

// 12. A DM target must never match a group because a member's avatar links to that person
{
  const p = makePage({ chats: groupAbove() });
  p.inject('t12', 'galan789', 'kuy api', false);
  p.advance(200000);
  check('12 no group got the direct message', p.state.sent[0].length === 0 && p.state.sent[1].length === 0, p.state.sent);
  check('12 the friend got it', JSON.stringify(p.state.sent[2]) === '["kuy api"]', p.state.sent);
  check('12 success reported once', p.state.results.length === 1 && p.state.results[0].ok, p.state.results);
}

// 13. Same, when a group is still open from the chat before
{
  const p = makePage({ chats: groupAbove() });
  p.openChat(1);
  p.inject('t13', 'galan789', 'kuy api', false);
  p.advance(200000);
  check('13 open group got nothing', p.state.sent[1].length === 0, p.state.sent);
  check('13 the friend got it', JSON.stringify(p.state.sent[2]) === '["kuy api"]', p.state.sent);
}

// 14. Friend with no DM in the list, only shared groups: report not found, send nothing
{
  const p = makePage({ chats: groupAbove().slice(0, 2) });
  p.inject('t14', 'galan789', 'kuy api', false);
  p.advance(200000);
  check('14 not found reported', p.state.results.length === 1 && /^User not found in chat list/.test(p.state.results[0].err), p.state.results);
  check('14 nothing sent', p.state.sent.every(s => s.length === 0), p.state.sent);
}

// 15-18. The log-only check says where the message was seen and never changes the result
const seen = p => p.state.log.some(l => l.includes('[CHECK] The message shows in the open chat'));
const notSeen = p => p.state.log.some(l => l.includes('[CHECK] The message was NOT seen'));
[
  ['15 normal send', {}, 'kuy api', seen],
  ['16 only the chat list shows it', { previewOnly: true }, 'kuy api', notSeen],
  ['17 split bubble with emoji image', { emojiImages: true }, 'api nyala \u{1F525}', seen],
].forEach(([name, opts, text, expected]) => {
  const p = makePage(Object.assign({ chats: people() }, opts));
  p.inject('c', 'dea', text, false);
  p.advance(120000);
  check(name + ': logged correctly', expected(p), p.state.log.filter(l => /CHECK|VERIFY/.test(l)));
  check(name + ': still reported once as sent', p.state.results.length === 1 && p.state.results[0].ok, p.state.results);
});
{
  const p = makePage({ chats: people() });
  p.state.sent[2].push('kuy api');
  p.inject('c18', 'dea', 'kuy api', false);
  p.advance(120000);
  check('18 same text already in the chat: the new copy is seen', seen(p), p.state.log.filter(l => /CHECK|VERIFY/.test(l)));
}

// 19-22. The Business Suite inbox some accounts are sent to (upstream issue #35)
const business = 'https://www.tiktok.com/business-suite/messages?lang=en&from=homepage';
const businessError = p => p.state.results.length === 1 && !p.state.results[0].ok &&
  /^Business Suite inbox/.test(p.state.results[0].err);
{
  const p = makePage({ chats: [], url: business });
  p.inject('b19', 'dea', 'x', false);
  p.advance(25000);
  check('19 empty page: still waiting after 25s', p.state.results.length === 0, p.state.results);
  p.advance(60000);
  check('19 empty page: reported as Business Suite inbox', businessError(p), p.state.results);
  check('19 page structure logged', p.state.log.some(l => l.includes('[BUSINESS] iframes:')), p.state.log);
}
{
  // Rows exist but no chat header can be read
  const p = makePage({ chats: people(), url: business });
  p.d.getElementById('header').remove();
  p.inject('b20', 'aiska', 'x', false);
  p.advance(100000);
  check('20 unreadable header: reported as Business Suite inbox', businessError(p), p.state.results);
  check('20 nothing sent', p.state.sent.every(s => s.length === 0), p.state.sent);
}
{
  // Same building blocks as the normal inbox: sending works as usual
  const p = makePage({ chats: people(), url: business });
  p.inject('b21', 'dea', 'kuy api', false);
  p.advance(120000);
  check('21 readable Business page: sent once', JSON.stringify(p.state.sent[2]) === '["kuy api"]' && p.state.results[0].ok, [p.state.sent, p.state.results]);
}
{
  const p = makePage({ chats: people(), url: business });
  p.inject('b22', 'nobody', 'x', false);
  p.advance(200000);
  check('22 readable Business page: missing friend is still "not found"', p.state.results.length === 1 && /^User not found in chat list/.test(p.state.results[0].err), p.state.results);
}

const failed = results.filter(r => !r.ok).length;
console.log(`\n${results.length - failed}/${results.length} passed`);
process.exit(failed ? 1 : 0);
