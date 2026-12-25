// TikTok Message Automation Script
// This script is injected into the TikTok WebView to automate messaging

(function () {
    var userName = '[UserName]';
    var message = '[Message]';
    var isGroup = '[IsGroup]' === 'true';
    // Nickname saved when the friend was imported. Only used to decide which chats to open first;
    // the message is only sent after the open chat's @username (or group name) matches.
    var displayName = '[DisplayName]';
    if (displayName === '[Display' + 'Name]') displayName = '';
    var found = false;
    var chatItems = [];
    var checkedUsernames = {};

    // ── Run token ────────────────────────────────────────────────────────────
    // The app sets window.__streakToken right before injecting this script and clears or replaces
    // it when it gives up on this attempt (timeout, stop, next chat). Every delayed step checks
    // alive() first, so a script that was given up on stops instead of typing into whatever chat
    // happens to be open. Two scripts typing into one box is what put two messages in one bubble.
    var myToken = (typeof window.__streakToken === 'string') ? window.__streakToken : '';
    var finished = false;

    var alive = function () {
        return !finished && (myToken === '' || window.__streakToken === myToken);
    };

    var later = function (fn, ms) {
        setTimeout(function () {
            if (!alive()) return;
            try {
                fn();
            } catch (e) {
                // Without this a thrown error would end the script silently and the app would only
                // notice after its silence timeout.
                reportError('Script error: ' + (e && e.message ? e.message : e));
            }
        }, ms);
    };

    var log = function (msg) {
        if (typeof StreakApp == 'undefined') {
            console.log(msg);
            return;
        }
        if (!alive()) return;
        // logFor also tells the app this attempt is still making progress (its watchdog only
        // fires after a stretch of silence, so long chat lists are not cut off).
        if (myToken && typeof StreakApp.logFor === 'function') {
            StreakApp.logFor(myToken, msg);
        } else {
            StreakApp.log(msg);
        }
    };

    // Compares text the way it shows in the chat box: whitespace and zero-width characters do not
    // count, because Draft.js renders line breaks as separate blocks.
    var squash = function (text) {
        return (text || '').replace(/[\s\u200B-\u200D\uFEFF]/g, '');
    };

    // ── Environment & Diagnostics ────────────────────────────────────────────

    var dumpEnvironment = function () {
        log('=== FULL ENVIRONMENT DUMP ===');
        log('[ENV] User Agent: ' + navigator.userAgent);
        log('[ENV] Platform: ' + navigator.platform);
        log('[ENV] Page URL: ' + window.location.href);
        log('[ENV] Page Title: ' + document.title);
        log('[ENV] Document Ready: ' + document.readyState);
        log('[ENV] Total DOM elements: ' + document.querySelectorAll('*').length);
        log('[ENV] Viewport: ' + window.innerWidth + 'x' + window.innerHeight);
        log('[ENV] Screen: ' + screen.width + 'x' + screen.height);

        log('[DOM] <html>: ' + (document.documentElement ? 'YES' : 'NO'));
        log('[DOM] <body>: ' + (document.body ? 'YES' : 'NO'));
        log('[DOM] Elements with id: ' + document.querySelectorAll('[id]').length);
        log('[DOM] Elements with class: ' + document.querySelectorAll('[class]').length);
        log('[DOM] Elements with data-e2e: ' + document.querySelectorAll('[data-e2e]').length);

        // TikTok-specific structure checks
        log('[TIKTOK] #app: ' + (document.getElementById('app') ? 'YES' : 'NO'));
        log('[TIKTOK] [id*="app"]: ' + document.querySelectorAll('[id*="app"]').length);
        log('[TIKTOK] [class*="messages"]: ' + document.querySelectorAll('[class*="messages"]').length);
        log('[TIKTOK] [class*="Messages"]: ' + document.querySelectorAll('[class*="Messages"]').length);
        log('[TIKTOK] [class*="chat"]: ' + document.querySelectorAll('[class*="chat"]').length);
        log('[TIKTOK] [class*="Chat"]: ' + document.querySelectorAll('[class*="Chat"]').length);
        log('[TIKTOK] [class*="conversation"]: ' + document.querySelectorAll('[class*="conversation"]').length);
        log('[TIKTOK] [class*="Conversation"]: ' + document.querySelectorAll('[class*="Conversation"]').length);
        log('[TIKTOK] [contenteditable]: ' + document.querySelectorAll('[contenteditable]').length);

        // Framework detection
        log('[FRAMEWORK] window.React: ' + (typeof window.React !== 'undefined' ? 'YES' : 'NO'));
        log('[FRAMEWORK] __REACT_DEVTOOLS_GLOBAL_HOOK__: ' + (typeof window.__REACT_DEVTOOLS_GLOBAL_HOOK__ !== 'undefined' ? 'YES' : 'NO'));
        log('[FRAMEWORK] __NEXT_DATA__: ' + (typeof window.__NEXT_DATA__ !== 'undefined' ? 'YES' : 'NO'));

        log('=== END ENVIRONMENT DUMP ===');
    };

    var dumpDataE2eValues = function () {
        var allE2e = document.querySelectorAll('[data-e2e]');
        var uniqueVals = {};
        for (var i = 0; i < allE2e.length; i++) {
            var val = allE2e[i].getAttribute('data-e2e');
            if (val) uniqueVals[val] = true;
        }
        var keys = Object.keys(uniqueVals);
        log('[DATA-E2E] Total elements: ' + allE2e.length + ', Unique values: ' + keys.length);

        var chunk = [];
        for (var j = 0; j < keys.length; j++) {
            chunk.push(keys[j]);
            if (chunk.length >= 15 || j === keys.length - 1) {
                log('[DATA-E2E] ' + chunk.join(', '));
                chunk = [];
            }
        }
    };

    var searchUsernameInDom = function () {
        log('[USERNAME-SEARCH] Hunting for: ' + userName);
        // A text-node walk instead of an XPath built from the name: a name with an apostrophe
        // made the XPath invalid and threw.
        var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
        var hits = [];
        var textNode = walker.nextNode();
        while (textNode && hits.length < 5) {
            if ((textNode.nodeValue || '').indexOf(userName) !== -1 && textNode.parentNode) {
                hits.push(textNode.parentNode);
            }
            textNode = walker.nextNode();
        }
        var hitIndex = 0;
        var result = { iterateNext: function () { return hits[hitIndex++] || null; } };
        var node = result.iterateNext();
        var foundNodes = 0;

        while (node && foundNodes < 5) {
            foundNodes++;
            var current = node;
            var path = [];
            var foundE2e = null;

            for (var k = 0; k < 8 && current && current !== document.body; k++) {
                path.unshift(current.tagName);
                if (current.hasAttribute && current.hasAttribute('data-e2e')) {
                    foundE2e = current.getAttribute('data-e2e');
                    break;
                }
                current = current.parentNode;
            }

            if (foundE2e) {
                log('[USERNAME-SEARCH] Found inside data-e2e="' + foundE2e + '" (tags: ' + path.join('>') + ')');
            } else {
                log('[USERNAME-SEARCH] Found text, no data-e2e parent. Tags: ' + path.join('>'));
            }

            node = result.iterateNext();
        }

        if (foundNodes === 0) {
            log('[USERNAME-SEARCH] CRITICAL: "' + userName + '" not found anywhere in DOM!');
        }
    };

    var dumpFullDiagnostics = function () {
        dumpEnvironment();
        log('=== PAGE DIAGNOSTICS START ===');
        dumpDataE2eValues();
        searchUsernameInDom();

        // Log visible body text length to detect empty/blocked pages
        var bodyText = (document.body && document.body.innerText) || '';
        log('[PAGE] Body text length: ' + bodyText.length + ' chars');
        if (bodyText.length < 200) {
            log('[PAGE] Body text (short page): ' + bodyText.substring(0, 200));
        }

        // Check for common TikTok error/block indicators
        var errorIndicators = ['captcha', 'verify', 'blocked', 'suspended', 'error', 'login'];
        for (var i = 0; i < errorIndicators.length; i++) {
            if (bodyText.toLowerCase().indexOf(errorIndicators[i]) !== -1) {
                log('[PAGE] WARNING: Body contains "' + errorIndicators[i] + '"');
            }
        }

        log('=== PAGE DIAGNOSTICS END ===');
    };

    // ── Chat Item Discovery ──────────────────────────────────────────────────

    // Most specific first. TikTok periodically renames data-e2e values, so a few fallbacks stay,
    // but a broad match must never pick the list itself as a "chat".
    var ITEM_SELECTORS = [
        "[data-e2e='dm-new-conversation-item']",
        "[data-e2e*='conversation-item']",
        "[data-e2e*='chat-list-item']",
        "[data-e2e*='chat-item']",
        "a[href*='/messages/']",
        "[class*='ConversationItem']",
        "[class*='conversation-item']",
        "[data-e2e*='conversation']"
    ];
    var lastItemSelector = '';

    var findChatItems = function () {
        for (var i = 0; i < ITEM_SELECTORS.length; i++) {
            var matches;
            try {
                matches = document.querySelectorAll(ITEM_SELECTORS[i]);
            } catch (e) {
                continue;
            }
            if (!matches.length) continue;
            // An element that contains another match is a wrapper (for example the whole list), not
            // a chat row. Taking it as row 1 made the script look for the scroll container above the
            // list, find none and give up after the first screen.
            var rows = [];
            for (var j = 0; j < matches.length; j++) {
                if (!matches[j].querySelector(ITEM_SELECTORS[i])) rows.push(matches[j]);
            }
            if (rows.length) {
                if (lastItemSelector !== ITEM_SELECTORS[i]) {
                    lastItemSelector = ITEM_SELECTORS[i];
                    log('[FIND] Chat rows via ' + ITEM_SELECTORS[i]);
                }
                return rows;
            }
        }
        log('[FIND] WARNING: No chat items found with any selector');
        return [];
    };

    // ── Business Suite inbox ─────────────────────────────────────────────────
    // TikTok sends some accounts from /messages to /business-suite/messages (upstream issue #35).
    // That page is not the one this script was written for. The script still tries it with the same
    // rule as everywhere else (nothing is typed until the chat header names the target), but when it
    // cannot read the page at all it says so instead of blaming each friend, who would otherwise be
    // switched off after three failed runs. It also writes down how the page is built, so support
    // can be written from a real log. No message text is included in that description.
    var BUSINESS_ERROR = 'Business Suite inbox: this app cannot read it yet';
    var identifiedAChat = false;

    var onBusinessInbox = function () {
        return window.location.pathname.indexOf('/business-suite/') === 0;
    };

    var reportBusinessInbox = function () {
        log('[BUSINESS] Page: ' + window.location.pathname);
        var frames = document.querySelectorAll('iframe');
        log('[BUSINESS] iframes: ' + frames.length);
        for (var f = 0; f < frames.length && f < 10; f++) {
            log('[BUSINESS] iframe src: ' + (frames[f].getAttribute('src') || '(none)').split(/[?#]/)[0].substring(0, 120));
        }
        log('[BUSINESS] contenteditable: ' + document.querySelectorAll('[contenteditable]').length +
            ', textarea: ' + document.querySelectorAll('textarea').length);
        dumpDataE2eValues();
        dumpClassNames('[BUSINESS]', /chat|message|conversation|inbox|session|contact|editor|input|send/i);
        reportError(BUSINESS_ERROR);
    };

    // The Business Suite page is heavier than the normal inbox, so it gets 20 more seconds.
    var waitForBusinessRows = function (triesLeft) {
        later(function () {
            chatItems = findChatItems();
            if (chatItems.length > 0) {
                startScan(chatItems);
            } else if (triesLeft > 1) {
                waitForBusinessRows(triesLeft - 1);
            } else {
                reportBusinessInbox();
            }
        }, 5000);
    };

    // ── Unreadable chat header ───────────────────────────────────────────────
    // When chats are clicked but none of them ever shows a header this script knows, the page has
    // changed. Calling every friend "not found" would switch their chats off after three runs, so
    // this ends with its own error and writes down how the page is built. No message text.
    var HEADER_ERROR = 'Could not read the chat header (TikTok may have changed its page)';
    var BLIND_OPEN_LIMIT = 3;     // opened chats and never any header
    var NAMELESS_OPEN_LIMIT = 8;  // headers, but never a username (higher: groups have none)
    var headerSeen = false;
    var usernameRead = false;

    var describeNode = function (el) {
        var text = el.tagName.toLowerCase();
        var e2e = el.getAttribute('data-e2e');
        if (e2e) text += '[' + e2e + ']';
        var cls = (el.getAttribute('class') || '').trim();
        if (cls) text += '.' + cls.split(/\s+/).join('.').substring(0, 70);
        return text;
    };

    // An element and its parents, nearest first. Tags, data-e2e and class names only.
    var chainOf = function (el) {
        var parts = [];
        while (el && el !== document.body && parts.length < 7) {
            parts.push(describeNode(el));
            el = el.parentElement;
        }
        return parts.join(' < ');
    };

    var reportUnreadableHeader = function () {
        log('[HEADER-DIAG] Page: ' + window.location.pathname);
        var boxes = document.querySelectorAll('[contenteditable="true"], textarea');
        log('[HEADER-DIAG] message boxes: ' + boxes.length);
        for (var b = 0; b < boxes.length && b < 3; b++) {
            log('[HEADER-DIAG] box: ' + chainOf(boxes[b]));
        }
        var links = document.querySelectorAll('a[href*="/@"]');
        log('[HEADER-DIAG] profile links: ' + links.length);
        var shown = 0;
        for (var i = 0; i < links.length && shown < 12; i++) {
            if (links[i].closest('nav, [data-e2e^="nav-"], [data-e2e^="collapsed-following"]')) continue;
            log('[HEADER-DIAG] link: ' + chainOf(links[i]));
            shown++;
        }
        ['chat-uniqueid', 'dm-new-chat-nickname'].forEach(function (name) {
            var found = headerParts(name);
            if (found.length) {
                log('[HEADER-DIAG] ' + name + ': ' + chainOf(found[0]));
                log('[HEADER-DIAG] ' + name + ' reads "' + plainText(found[0]).substring(0, 40) + '"');
            }
        });
        dumpDataE2eValues();
        dumpClassNames('[HEADER-DIAG]', /chat|message|conversation|header|nickname|title|editor|input|send/i);
        reportError(HEADER_ERROR);
    };

    var dumpClassNames = function (tag, pattern) {
        var names = {};
        var classed = document.querySelectorAll('[class]');
        for (var i = 0; i < classed.length; i++) {
            var parts = (classed[i].getAttribute('class') || '').split(/\s+/);
            for (var j = 0; j < parts.length; j++) {
                if (pattern.test(parts[j])) names[parts[j].substring(0, 60)] = true;
            }
        }
        var list = Object.keys(names).slice(0, 60);
        for (var k = 0; k < list.length; k += 10) {
            log(tag + ' classes: ' + list.slice(k, k + 10).join(', '));
        }
    };

    var findChatListContainer = function (rows) {
        if (rows && rows.length > 0) {
            var parent = rows[0].parentElement;
            while (parent && parent !== document.body && parent !== document.documentElement) {
                if (parent.scrollHeight > parent.clientHeight + 10) {
                    return parent;
                }
                parent = parent.parentElement;
            }
        }
        var candidates = document.querySelectorAll('[class*="ChatList"], [class*="chatList"], [class*="conversation-list"]');
        for (var i = 0; i < candidates.length; i++) {
            if (candidates[i].scrollHeight > candidates[i].clientHeight + 10) {
                return candidates[i];
            }
        }
        return null;
    };

    // ── Scanning the chat list ───────────────────────────────────────────────
    //
    // TikTok renders only the chats near the visible part of the list (virtualized) and loads older
    // chats when the bottom is reached. The old scan jumped three screens at a time and then only
    // looked at the last 15 rows, so whole stretches of the list were never checked and a friend who
    // happened to sit there was reported as "not found" every run. Now the list is walked from the
    // top in steps smaller than one screen, and every row is looked at.
    //
    // Pass 1 opens only rows whose text shows the friend's display name or username (fast, usually
    // finds the friend with one click). Pass 2 opens every row that was not opened yet, for friends
    // whose nickname changed. Nothing is ever sent before the open chat's @username is confirmed.

    var container = null;
    var pass = 1;
    var rowNames = {};       // row text -> chat name it opened ('' when it showed no name)
    var rowsSeen = {};
    var rowsSeenCount = 0;
    var passSeen = {};       // rows looked at in the current pass
    var opened = 0;
    var scrollSteps = 0;
    var MAX_SCROLL_STEPS = 400;

    var rowKey = function (row) {
        return squash(row.textContent).toLowerCase();
    };

    // On 25 Dec 2026 TikTok dropped the readable class names ("ChatHeader") this script went by.
    // The header is now read from its data-e2e parts. The message list is always left out: a
    // message there can name its sender, and in a group that sender is not the chat.
    var MESSAGE_AREA = '[data-e2e="dm-new-message-list"], [data-e2e="dm-new-chat-item"]';

    var headerParts = function (name) {
        var all = document.querySelectorAll('[data-e2e="' + name + '"]');
        var parts = [];
        for (var i = 0; i < all.length; i++) {
            if (!all[i].closest(MESSAGE_AREA)) parts.push(all[i]);
        }
        return parts;
    };

    var plainText = function (el) {
        return (el.textContent || '').replace(/[\u200B-\u200F\u2066-\u2069\uFEFF]/g, '').trim();
    };

    // The @username in a chat-uniqueid element, or '' unless it is unmistakably one username.
    var usernameIn = function (el) {
        var link = el.closest('a[href*="/@"]') || el.querySelector('a[href*="/@"]');
        var match = link && (link.getAttribute('href') || '').match(/\/@([^\/?#]+)/);
        var linked = match ? match[1] : '';
        var text = plainText(el).replace(/^@/, '');
        if (!/^[A-Za-z0-9._]+$/.test(text)) return linked;
        if (linked && linked.toLowerCase() !== text.toLowerCase()) return '';
        return text;
    };

    // null when the header has no chat-uniqueid, '' when it cannot be trusted.
    var headerUsername = function () {
        var ids = headerParts('chat-uniqueid');
        if (!ids.length) return null;
        var name = usernameIn(ids[0]);
        for (var i = 1; i < ids.length; i++) {
            if (usernameIn(ids[i]).toLowerCase() !== name.toLowerCase()) return '';
        }
        return name;
    };

    // The older header, found by class name. Kept in case TikTok puts it back.
    var findChatHeader = function () {
        return document.querySelector('[data-e2e="chat-header"]') ||
            document.querySelector('[class*="ChatHeader"]') ||
            document.querySelector('[class*="chatHeader"]') ||
            document.querySelector('[class*="DivChatHeader"]');
    };

    // What the header shows right now, without logging (used while waiting for a chat to open).
    var headerSignature = function () {
        var parts = headerParts('chat-uniqueid').concat(headerParts('dm-new-chat-nickname'));
        if (parts.length) {
            var shown = parts.map(plainText);
            return shown.join('') === '' ? '' : shown.join('|');
        }
        var header = findChatHeader();
        if (!header) return '';
        var link = header.querySelector('a[href*="/@"]');
        var text = squash(header.textContent);
        if (!link && !text) return '';
        return (link ? link.getAttribute('href') : '') + '|' + text;
    };

    var currentChatName = function () {
        return isGroup ? findCurrentChatName() : findCurrentChatUsername();
    };

    var rowProfileName = function (row) {
        var links = row.querySelectorAll('a[href*="/@"]');
        for (var i = 0; i < links.length; i++) {
            var match = (links[i].getAttribute('href') || '').match(/\/@([^\/?#]+)/);
            if (match && match[1]) return match[1];
        }
        return '';
    };

    var rowLooksLikeTarget = function (row) {
        var text = (row.textContent || '').toLowerCase();
        var dn = displayName.toLowerCase().trim();
        var un = userName.toLowerCase().trim();
        return (dn !== '' && text.indexOf(dn) !== -1) || (un !== '' && text.indexOf(un) !== -1);
    };

    // Clicks a row and waits until the header shows another chat. The old fixed 1.5 s wait read the
    // previous chat's header on slow phones, so the friend's row was passed over.
    var openRow = function (row, done) {
        var before = headerSignature();
        if (before !== '') headerSeen = true;
        var clicks = 0;
        var waited = 0;
        var click = function () {
            clicks++;
            row.click();
        };
        var poll = function () {
            waited += 250;
            var sig = headerSignature();
            if (sig !== '') headerSeen = true;
            // The nickname can render before the username: wait a little for both.
            var halfDrawn = !isGroup && waited < 2500 &&
                headerParts('dm-new-chat-nickname').length > 0 && !headerUsername();
            if (sig !== '' && sig !== before && !halfDrawn) {
                // Give the header one more moment to finish rendering.
                later(function () {
                    done(currentChatName());
                }, 300);
                return;
            }
            if (waited >= (clicks === 1 ? 4000 : 3000)) {
                if (clicks < 2 && row.isConnected) {
                    log('[CHAT] Chat did not change, clicking again');
                    click();
                    waited = 0;
                    later(poll, 250);
                    return;
                }
                // Still the same header: this row is most likely the chat that was already open.
                done(sig === '' ? '' : currentChatName());
                return;
            }
            later(poll, 250);
        };
        click();
        later(poll, 250);
    };

    var notFound = function (reason) {
        if (onBusinessInbox() && !identifiedAChat) {
            reportBusinessInbox();
            return;
        }
        log('[SCAN] Not found after ' + rowsSeenCount + ' chats (' + opened + ' opened): ' + reason);
        reportError('User not found in chat list (checked ' + rowsSeenCount + ' chats, ' + reason + ')');
    };

    // Looks at every chat row on screen, then calls onDone() if the target was not among them.
    var scanVisible = function (onDone) {
        var rows = findChatItems();
        var i = 0;
        var requeries = 0;
        var next = function () {
            if (found) return;
            if (i >= rows.length) {
                // Opening a chat can make TikTok re-render the list, replacing row elements. Look
                // once more for rows on screen that this pass has not looked at yet.
                var fresh = [];
                if (requeries < 3) {
                    var again = findChatItems();
                    for (var r = 0; r < again.length; r++) {
                        var k = rowKey(again[r]);
                        if (k && !passSeen[k]) fresh.push(again[r]);
                    }
                }
                if (fresh.length) {
                    requeries++;
                    rows = fresh;
                    i = 0;
                    next();
                    return;
                }
                onDone();
                return;
            }
            var row = rows[i++];
            if (!row.isConnected) {
                next();
                return;
            }
            var key = rowKey(row);
            if (!key) {
                next();
                return;
            }
            passSeen[key] = true;
            if (!rowsSeen[key]) {
                rowsSeen[key] = true;
                rowsSeenCount++;
            }
            if (Object.prototype.hasOwnProperty.call(rowNames, key)) {
                next();
                return;
            }

            // A row that links to a profile tells us who it is without opening it.
            var inline = rowProfileName(row);
            if (inline) {
                if (isGroup) {
                    rowNames[key] = ''; // a DM, never the group
                    next();
                    return;
                }
                if (!isTargetUser(inline)) {
                    rowNames[key] = inline;
                    checkedUsernames[inline.toLowerCase()] = true;
                    next();
                    return;
                }
            } else if (pass === 1 && !rowLooksLikeTarget(row)) {
                next();
                return;
            }

            var pos = container ? container.scrollTop : 0;
            opened++;
            log('[CHAT] Opening "' + (row.textContent || '').trim().substring(0, 30) + '" (pass ' + pass + ', ' + rowsSeenCount + ' chats seen)');
            openRow(row, function (name) {
                rowNames[key] = name || '';
                if (name) identifiedAChat = true;
                if (name) checkedUsernames[name.toLowerCase().trim()] = true;
                log('[CHAT] Open chat: "' + (name || '').substring(0, 40) + '" (target: "' + userName + '")');
                if (isTargetUser(name)) {
                    found = true;
                    log('[CHAT] MATCH: found ' + (isGroup ? 'group' : 'target user') + ' "' + name + '"');
                    sendMessageViaButton();
                    return;
                }
                // Three chats opened and none could be named: this page cannot be read.
                if (onBusinessInbox() && !identifiedAChat && opened >= 3) {
                    reportBusinessInbox();
                    return;
                }
                if (name && !isGroup) usernameRead = true;
                if ((!headerSeen && opened >= BLIND_OPEN_LIMIT) ||
                    (!isGroup && !usernameRead && opened >= NAMELESS_OPEN_LIMIT)) {
                    reportUnreadableHeader();
                    return;
                }
                // Opening a chat can scroll the sidebar; put it back so no row is skipped.
                if (container && container.isConnected && container.scrollTop !== pos) {
                    container.scrollTop = pos;
                }
                later(next, 50);
            });
        };
        next();
    };

    // Scrolls down by most of one screen. Calls back with true when the list moved, false at the
    // real end (after giving TikTok time to load older chats).
    var stepDown = function (callback) {
        if (container && !container.isConnected) {
            container = findChatListContainer(findChatItems());
        }
        if (!container) {
            callback(false, 'list does not scroll');
            return;
        }
        if (++scrollSteps > MAX_SCROLL_STEPS) {
            callback(false, 'scroll limit reached');
            return;
        }
        var before = container.scrollTop;
        var step = Math.max(100, Math.floor(container.clientHeight * 0.8));
        container.scrollTop = before + step;
        log('[SCROLL] Step ' + scrollSteps + ' (pass ' + pass + '): ' + before + ' -> ' + container.scrollTop + 'px, ' + rowsSeenCount + ' chats seen');
        var waited = 0;
        var poll = function () {
            waited += 500;
            if (container.scrollTop > before) {
                later(function () {
                    callback(true);
                }, 300);
                return;
            }
            // At the bottom. Older chats may still be loading on a slow connection.
            if (waited >= 8000) {
                callback(false, 'end of list');
                return;
            }
            if (waited % 2000 === 0) {
                log('[SCROLL] At the bottom, waiting for older chats (' + (waited / 1000) + 's)');
                container.scrollTop = before + step;
            }
            later(poll, 500);
        };
        later(poll, 500);
    };

    var scrollToTop = function (callback) {
        if (!container) {
            callback();
            return;
        }
        container.scrollTop = 0;
        later(function () {
            if (container.scrollTop > 0) container.scrollTop = 0;
            later(callback, 500);
        }, 500);
    };

    var sweep = function () {
        scanVisible(function () {
            stepDown(function (moved, reason) {
                if (found) return;
                if (moved) {
                    sweep();
                    return;
                }
                if (pass === 1) {
                    pass = 2;
                    passSeen = {};
                    log('[SCAN] Name pass done (' + rowsSeenCount + ' chats, ' + opened + ' opened), now opening every chat');
                    scrollToTop(sweep);
                    return;
                }
                notFound(reason);
            });
        });
    };

    var startScan = function (rows) {
        container = findChatListContainer(rows);
        log('[SCAN] ' + rows.length + ' chats on screen, list ' + (container ? 'scrolls' : 'does not scroll') +
            (displayName ? ', display name "' + displayName + '"' : ''));
        // Always start at the top: the previous friend may have left the list scrolled down.
        scrollToTop(sweep);
    };

    // ── Username Detection ───────────────────────────────────────────────────

    // The @username of the open chat, taken only from the chat header. A direct message has a
    // profile link there and a group does not (see detect_groups.js). Never look elsewhere on the
    // page: message avatars link to their sender, so in a group any member's link would make the
    // group pass as that person's direct message.
    var findCurrentChatUsername = function () {
        var shown = headerUsername();
        if (shown !== null) {
            log('[HEADER] Username in header: "' + shown + '"');
            return shown;
        }
        if (headerParts('dm-new-chat-nickname').length) {
            log('[HEADER] No username in the chat header (a group, or still loading)');
            return '';
        }
        var header = findChatHeader();
        if (!header) {
            log('[HEADER] No ChatHeader element found on page');
            return '';
        }
        var headerLink = header.querySelector('a[href*="/@"]');
        if (!headerLink) {
            log('[HEADER] No profile link in the chat header (a group, or still loading)');
            return '';
        }
        var match = (headerLink.getAttribute('href') || '').match(/\/@([^\/?#]+)/);
        return match ? match[1] : '';
    };

    var isTargetUser = function (currentName) {
        if (!currentName || !userName) return false;
        if (isGroup) {
            // Substring match for group names (may contain emoji/extra text)
            return currentName.toLowerCase().trim().indexOf(userName.toLowerCase().trim()) !== -1;
        }
        return currentName.toLowerCase().trim() === userName.toLowerCase().trim();
    };

    // Get the header text for group matching (no profile link needed)
    var findCurrentChatName = function () {
        var nicknames = headerParts('dm-new-chat-nickname');
        var ids = headerParts('chat-uniqueid');
        if (nicknames.length || ids.length) {
            // An @ or a username means a direct message, whatever else the header says.
            if (headerUsername() || ids.some(function (id) { return plainText(id).charAt(0) === '@'; })) {
                log('[HEADER] Detected as DM (has a username)');
                return '';
            }
            var title = nicknames.length ? plainText(nicknames[0]) : '';
            log('[HEADER] Treating as a group (no username): "' + title.substring(0, 30) + '"');
            return title;
        }
        var header = document.querySelector('[data-e2e="chat-header"]') ||
            document.querySelector('[class*="ChatHeader"]') ||
            document.querySelector('[class*="chatHeader"]') ||
            document.querySelector('[class*="DivChatHeader"]');
        if (!header) {
            log('[HEADER] No chat header found');
            return '';
        }

        var headerText = (header.textContent || '').trim();
        var profileLink = header.querySelector('a[href*="/@"]');
        
        // Group-specific markers from detect_groups.js
        var hasGroupClass = !!header.querySelector('[class*="group"], [class*="Group"], [class*="member"], [class*="Member"]');
        var memberMatch = headerText.match(/(\d+)\s*member/i);
        var avatars = header.querySelectorAll('img');

        log('[HEADER] Detect: profileLink=' + !!profileLink + ', groupClass=' + hasGroupClass + ', memberMatch=' + !!memberMatch + ', avatars=' + avatars.length);

        if (profileLink) {
            log('[HEADER] Detected as DM (has profile link)');
            return '';
        }

        if (hasGroupClass || memberMatch || avatars.length > 1) {
            log('[HEADER] Detected as GROUP via markers: "' + headerText.substring(0, 30) + '"');
            return headerText;
        }

        // Conservative fallback: if there is NO profile link, we treat it as a potential group
        log('[HEADER] Treating as potential group (no profile link): "' + headerText.substring(0, 30) + '"');
        return headerText;
    };

    // ── Message Input & Sending ──────────────────────────────────────────────

    var findMessageInput = function () {
        var editor = document.querySelector('[class*="DraftEditor-editorContainer"] [contenteditable="true"]') ||
            document.querySelector('[class*="DraftEditor-root"] [contenteditable="true"]') ||
            document.querySelector('div[contenteditable="true"][role="textbox"]') ||
            document.querySelector('div[contenteditable="true"]');

        return editor;
    };

    var findDraftEditor = function (messageInput) {
        var key = Object.keys(messageInput).find(function (k) {
            return k.startsWith('__reactFiber$') || k.startsWith('__reactInternalInstance$');
        });

        if (!key) {
            log('[DRAFT] React fiber not found on input element');
            return null;
        }

        var current = messageInput[key];
        var depth = 0;

        while (current) {
            depth++;
            if (current.stateNode && current.stateNode.editor) {
                log('[DRAFT] Found Draft.js editor at fiber depth ' + depth);
                return current.stateNode;
            }
            current = current.return;
        }

        log('[DRAFT] Draft editor instance not found (walked ' + depth + ' fiber nodes)');
        return null;
    };

    var boxText = function (messageInput) {
        return squash(messageInput ? messageInput.textContent : '');
    };

    // Replaces the whole content of the Draft.js editor through its own state, so nothing that was
    // already in the box (a draft, half of an earlier attempt) can end up in front of the message.
    var setViaEditorState = function (draftEditor, text) {
        try {
            var props = draftEditor && draftEditor.props;
            var state = props && props.editorState;
            if (!state || typeof props.onChange !== 'function') return false;
            var EditorState = state.constructor;
            var content = state.getCurrentContent();
            var ContentState = content && content.constructor;
            if (!EditorState || typeof EditorState.push !== 'function' ||
                typeof EditorState.moveFocusToEnd !== 'function' ||
                !ContentState || typeof ContentState.createFromText !== 'function') {
                return false;
            }
            var next = EditorState.push(state, ContentState.createFromText(text), 'insert-characters');
            props.onChange(EditorState.moveFocusToEnd(next));
            return true;
        } catch (e) {
            log('[TYPE] Editor state update failed: ' + e.message);
            return false;
        }
    };

    var selectAllIn = function (messageInput) {
        messageInput.focus();
        var selection = window.getSelection();
        var range = document.createRange();
        range.selectNodeContents(messageInput);
        selection.removeAllRanges();
        selection.addRange(range);
    };

    var clearBox = function (messageInput, draftEditor, callback) {
        if (boxText(messageInput) === '') {
            callback(true);
            return;
        }
        if (!setViaEditorState(draftEditor, '')) {
            selectAllIn(messageInput);
            document.execCommand('delete', false, null);
        }
        later(function () {
            if (boxText(messageInput) === '') {
                callback(true);
                return;
            }
            // One more try the plain way.
            selectAllIn(messageInput);
            document.execCommand('delete', false, null);
            later(function () {
                callback(boxText(messageInput) === '');
            }, 300);
        }, 300);
    };

    var pasteInto = function (messageInput, draftEditor) {
        if (draftEditor && typeof draftEditor._onPaste === 'function') {
            draftEditor.focus();
            var dataTransfer = new DataTransfer();
            dataTransfer.setData('text/plain', message);
            try {
                draftEditor._onPaste(new ClipboardEvent('paste', {
                    bubbles: true,
                    cancelable: true,
                    clipboardData: dataTransfer
                }));
                return true;
            } catch (e) {
                log('[TYPE] _onPaste error: ' + e.message);
            }
        }
        return false;
    };

    // Puts exactly `message` in the box and nothing else, then calls back with true. Calls back
    // with false when the box could not be made to hold exactly the message; in that case the box
    // is left empty when possible, so nothing half-typed gets sent later.
    var typeMessage = function (messageInput, callback) {
        var want = squash(message);
        var draftEditor = findDraftEditor(messageInput);
        var holdsMessage = function () {
            return boxText(messageInput) === want;
        };
        var giveUp = function () {
            clearBox(messageInput, draftEditor, function () {
                callback(false);
            });
        };

        if (setViaEditorState(draftEditor, message)) {
            log('[TYPE] Set the message through the editor state');
        }

        later(function () {
            if (holdsMessage()) {
                callback(true);
                return;
            }
            log('[TYPE] Box holds "' + (messageInput.textContent || '').substring(0, 60) + '", clearing and pasting');
            clearBox(messageInput, draftEditor, function (cleared) {
                if (!cleared) {
                    log('[TYPE] Could not clear the message box');
                    callback(false);
                    return;
                }
                pasteInto(messageInput, draftEditor);
                later(function () {
                    if (holdsMessage()) {
                        callback(true);
                        return;
                    }
                    clearBox(messageInput, draftEditor, function (clearedAgain) {
                        if (!clearedAgain) {
                            callback(false);
                            return;
                        }
                        log('[TYPE] Falling back to execCommand');
                        messageInput.click();
                        selectAllIn(messageInput);
                        document.execCommand('insertText', false, message);
                        later(function () {
                            if (holdsMessage()) {
                                callback(true);
                            } else {
                                log('[TYPE] Box holds "' + (messageInput.textContent || '').substring(0, 60) + '" instead of the message');
                                giveUp();
                            }
                        }, 400);
                    });
                }, 400);
            });
        }, 400);
    };

    var findSendButton = function (messageInput) {
        var exact = document.querySelector('[data-e2e="message-send"]');
        if (exact) return exact;
        // Look for a send control next to the box first, so an unrelated "send" elsewhere on the
        // page is never clicked.
        var scope = messageInput;
        for (var i = 0; i < 6 && scope && scope !== document.body; i++) {
            scope = scope.parentElement;
            if (!scope) break;
            var near = scope.querySelector('[data-e2e*="send"], [data-e2e*="Send"]');
            if (near) return near;
        }
        return document.querySelector('[data-e2e*="send"]') ||
            document.querySelector('[data-e2e*="Send"]') ||
            document.querySelector('button[type="submit"]');
    };

    var pressEnter = function (messageInput) {
        messageInput.focus();
        var opts = { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true };
        messageInput.dispatchEvent(new KeyboardEvent('keydown', opts));
        messageInput.dispatchEvent(new KeyboardEvent('keypress', opts));
        messageInput.dispatchEvent(new KeyboardEvent('keyup', opts));
    };

    var clickSend = function (messageInput) {
        var sendBtn = findSendButton(messageInput);
        if (sendBtn) {
            log('[SEND] Clicking send (' + (sendBtn.getAttribute('data-e2e') || sendBtn.tagName) + ')');
            sendBtn.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
            return true;
        }
        log('[SEND] No send button found, pressing Enter');
        pressEnter(messageInput);
        return false;
    };

    // Counts text nodes outside the box that read exactly like the message (the new bubble).
    var countBubbles = function (messageInput) {
        var want = squash(message);
        if (!want || !document.body) return 0;
        var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
        var count = 0;
        var node = walker.nextNode();
        while (node) {
            if (!messageInput.contains(node) && squash(node.nodeValue) === want) count++;
            node = walker.nextNode();
        }
        return count;
    };

    // ── Open-chat check (log only) ───────────────────────────────────────────
    // countBubbles also matches the preview line in the chat list, so it cannot prove the message
    // is in the chat. This count leaves the chat list out. It only writes to the log for now: it
    // has to be seen working on real phones before a result may depend on it.

    // The text of an element as a reader sees it: emoji drawn as images count through their alt.
    var shownText = function (el) {
        if (el.nodeType === 3) return el.nodeValue || '';
        if (el.tagName === 'IMG') return el.getAttribute('alt') || '';
        var out = '';
        for (var c = el.firstChild; c; c = c.nextSibling) out += shownText(c);
        return out;
    };

    // Emoji are ignored when there is other text, because TikTok may draw them without any text.
    var bubbleKey = function (text) {
        var plain = squash(text);
        var noEmoji = plain.replace(/[☀-➿️⃣]|[\uD83C-\uD83E][\uDC00-\uDFFF]/g, '');
        return noEmoji || plain;
    };

    // "chat-item" is deliberately not listed: it may be a message in the open chat.
    var CHAT_LIST_ROWS = "[data-e2e*='conversation-item'], [data-e2e*='chat-list-item'], " +
        "[class*='ConversationItem'], [class*='conversation-item']";

    var countInOpenChat = function (messageInput) {
        var want = bubbleKey(message);
        if (!want || !document.body) return 0;
        var count = 0;
        // Returns true when el or something inside it matched, so wrappers are not counted too.
        var visit = function (el) {
            if (el === messageInput || el.matches(CHAT_LIST_ROWS)) return false;
            var inside = false;
            for (var c = el.firstElementChild; c; c = c.nextElementSibling) {
                if (visit(c)) inside = true;
            }
            if (inside) return true;
            if (el.contains(messageInput)) return false;
            if ((el.textContent || '').length > message.length * 2 + 16) return false;
            if (bubbleKey(shownText(el)) !== want) return false;
            count++;
            return true;
        };
        visit(document.body);
        return count;
    };

    var inChatBefore = 0;

    // Waits up to 5 seconds for the message to show in the open chat, logs the answer, goes on.
    var logOpenChatCheck = function (messageInput, done) {
        var tries = 0;
        var look = function () {
            tries++;
            if (countInOpenChat(messageInput) > inChatBefore) {
                log('[CHECK] The message shows in the open chat');
                done();
            } else if (tries >= 10) {
                log('[CHECK] The message was NOT seen in the open chat (still counted as sent)');
                done();
            } else {
                later(look, 500);
            }
        };
        look();
    };

    // Sends what is in the box and reports success only once TikTok has taken the message: the
    // box empties when a message is sent and keeps its text when it is not.
    var sendAndVerify = function (messageInput, bubblesBefore) {
        if (myToken && typeof StreakApp !== 'undefined' && typeof StreakApp.sending === 'function') {
            StreakApp.sending(myToken);
        }
        var usedButton = clickSend(messageInput);
        var checks = 0;

        var waitForEmptyBox = function (onEmpty, onStillFull, maxChecks) {
            var poll = function () {
                checks++;
                if (boxText(messageInput) === '') {
                    onEmpty();
                } else if (checks >= maxChecks) {
                    onStillFull();
                } else {
                    later(poll, 500);
                }
            };
            later(poll, 500);
        };

        var confirmBubble = function () {
            var tries = 0;
            var look = function () {
                tries++;
                if (countBubbles(messageInput) > bubblesBefore) {
                    log('[VERIFY] Message box emptied and the new bubble is on the page');
                    logOpenChatCheck(messageInput, reportSuccess);
                } else if (tries >= 10) {
                    log('[VERIFY] Message box emptied; the bubble text was not found but TikTok took the message');
                    logOpenChatCheck(messageInput, reportSuccess);
                } else {
                    later(look, 500);
                }
            };
            look();
        };

        var notSent = function () {
            log('[VERIFY] Message is still in the box, TikTok did not send it');
            var draftEditor = findDraftEditor(messageInput);
            clearBox(messageInput, draftEditor, function () {
                reportError('TikTok did not send the message');
            });
        };

        waitForEmptyBox(confirmBubble, function () {
            if (countBubbles(messageInput) > bubblesBefore) {
                // The click did send (the bubble is there) but the box has not emptied yet. Pressing
                // Enter now would send a second copy.
                log('[VERIFY] New bubble is on the page although the box is still full; not pressing Enter');
                clearBox(messageInput, findDraftEditor(messageInput), function () {
                    reportSuccess();
                });
                return;
            }
            if (!usedButton) {
                notSent();
                return;
            }
            log('[SEND] Box still full after clicking send, pressing Enter');
            checks = 0;
            pressEnter(messageInput);
            waitForEmptyBox(confirmBubble, notSent, 8);
        }, 12);
    };

    // ── Result Reporting ─────────────────────────────────────────────────────

    var report = function (success, errorMessage) {
        if (!alive()) return;
        log(success ? '[RESULT] SUCCESS — Message sent to ' + userName : '[RESULT] FAIL — ' + errorMessage);
        finished = true;
        if (typeof StreakApp === 'undefined') return;
        if (myToken && typeof StreakApp.result === 'function') {
            StreakApp.result(myToken, userName, success, success ? '' : errorMessage);
        } else {
            StreakApp.onMessageSent(userName, success, success ? '' : errorMessage);
        }
    };

    var reportSuccess = function () {
        report(true, '');
    };

    var reportError = function (errorMessage) {
        report(false, errorMessage);
    };

    // ── Chat Processing ──────────────────────────────────────────────────────

    // Checks that the open chat really is the target before anything is typed, so a slow or missed
    // click never sends the message to the wrong person.
    var confirmTargetOpen = function (onConfirmed, triesLeft) {
        var name = isGroup ? findCurrentChatName() : findCurrentChatUsername();
        if (name && isTargetUser(name)) {
            onConfirmed();
            return;
        }
        if (triesLeft <= 0) {
            reportError('Could not open the chat (open chat: ' + (name ? '"' + name.substring(0, 40) + '"' : 'none') + ')');
            return;
        }
        later(function () {
            confirmTargetOpen(onConfirmed, triesLeft - 1);
        }, 500);
    };

    var sendMessageViaButton = function () {
        confirmTargetOpen(function () {
            var messageInput = findMessageInput();
            if (!messageInput) {
                log('[CHAT] Message input NOT found on page');
                if (onBusinessInbox()) {
                    reportBusinessInbox();
                    return;
                }
                reportError('Message input not found');
                return;
            }
            var bubblesBefore = countBubbles(messageInput);
            inChatBefore = countInOpenChat(messageInput);
            log('[CHAT] Found message input, typing...');
            typeMessage(messageInput, function (ok) {
                if (!ok) {
                    if (onBusinessInbox()) {
                        reportBusinessInbox();
                        return;
                    }
                    reportError('Could not type the message');
                    return;
                }
                sendAndVerify(messageInput, bubblesBefore);
            });
        }, 10);
    };


    // ── Initialization with Checkpoint Retries ───────────────────────────────

    var init = function () {
        try {
            if (userName.startsWith('@')) {
                userName = userName.substring(1);
            }

            log('[INIT] Starting automation initialization...');
            dumpEnvironment();
            log('[INIT] Target user: ' + userName);

            // Pre-check: if the target chat is already open (e.g. when re-injecting between friends)
            var preCheckName = isGroup ? findCurrentChatName() : findCurrentChatUsername();
            if (preCheckName && isTargetUser(preCheckName)) {
                log('[INIT] Target ' + (isGroup ? 'group' : 'chat') + ' already open: ' + preCheckName);
                found = true;
                later(sendMessageViaButton, 500);
                return;
            }

            log('[INIT] Waiting 4s for page stabilization...');
            later(function () {
                // ── Checkpoint: 4 seconds ──
                log('[CHECKPOINT-4S] Checking for chat items (attempt 1)...');
                chatItems = findChatItems();
                log('[CHECKPOINT-4S] Found ' + chatItems.length + ' chat items');

                if (chatItems.length > 0) {
                    log('[CHECKPOINT-4S] Items found, starting chat scan');
                    startScan(chatItems);
                    return;
                }

                // Zero items — run diagnostics and retry
                log('[CHECKPOINT-4S] Zero items found, running full diagnostics...');
                dumpFullDiagnostics();
                log('[CHECKPOINT-4S] Scheduling retry in 6 more seconds...');

                later(function () {
                    // ── Checkpoint: 10 seconds total ──
                    log('[CHECKPOINT-10S] Checking for chat items (attempt 2 after 10s total)...');
                    chatItems = findChatItems();
                    log('[CHECKPOINT-10S] Found ' + chatItems.length + ' chat items');

                    if (chatItems.length > 0) {
                        log('[CHECKPOINT-10S] Items found on retry, starting chat scan');
                        startScan(chatItems);
                        return;
                    }

                    log('[CHECKPOINT-10S] Still zero items after 10s, running full diagnostics again...');
                    dumpFullDiagnostics();
                    if (onBusinessInbox()) {
                        log('[CHECKPOINT-10S] Business Suite inbox, waiting longer');
                        waitForBusinessRows(4);
                        return;
                    }
                    log('[CHECKPOINT-10S] Giving up - reporting error');
                    reportError('No chat items found after 10s wait');

                }, 6000);

            }, 4000);

        } catch (e) {
            log('[INIT] EXCEPTION: ' + e.message);
            reportError('Error: ' + e.message);
        }
    };

    // Start the automation
    init();
})();