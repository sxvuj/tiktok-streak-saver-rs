// TikTok Message Automation Script
// This script is injected into the TikTok WebView to automate messaging

(function () {
    var userName = '[UserName]';
    var message = '[Message]';
    var isGroup = '[IsGroup]' === 'true';
    var found = false;
    var chatIndex = 0;
    var chatItems = [];
    var maxScrollAttempts = 50;
    var scrollAttempts = 0;
    var checkedUsernames = {};
    var newItemsFound = 0;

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

    var findChatItems = function () {
        // Primary: current TikTok DM selectors
        var items = document.querySelectorAll("[data-e2e*='dm-new-conversation-item'], [data-e2e*='conversation-item'], [data-e2e*='conversation']");
        if (items.length > 0) {
            log('[FIND] Found ' + items.length + ' items via: conversation selectors');
            return items;
        }

        // Fallback selectors — TikTok periodically renames data-e2e values.
        // Keep these specific. Broad class/role matches click the wrong row.
        var fallbacks = [
            "a[href*='/messages/']",
            "[data-e2e*='chat-list-item']",
            "[data-e2e*='chat-item']",
            "[class*='ConversationItem']",
            "[class*='conversation-item']"
        ];
        for (var i = 0; i < fallbacks.length; i++) {
            try {
                items = document.querySelectorAll(fallbacks[i]);
                if (items.length > 0) {
                    log('[FIND] Found ' + items.length + ' items via fallback: ' + fallbacks[i]);
                    return items;
                }
            } catch (e) { }
        }

        log('[FIND] WARNING: No chat items found with any selector');
        return [];
    };

    var findChatListContainer = function () {
        if (chatItems.length > 0) {
            var parent = chatItems[0].parentElement;
            while (parent && parent !== document.body) {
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

    // ── Scroll & Retry ───────────────────────────────────────────────────────

    var scrollAndRetry = function () {
        scrollAttempts++;
        if (scrollAttempts > maxScrollAttempts) {
            log('[SCROLL] Max scroll attempts reached (' + maxScrollAttempts + ')');
            reportError('User not found in chat list');
            return;
        }
        var container = findChatListContainer();
        if (!container) {
            log('[SCROLL] No scrollable chat container found');
            reportError('User not found in chat list');
            return;
        }
        var prevScrollTop = container.scrollTop;
        var prevCount = chatItems.length;
        // Scroll by one viewport height, not to the bottom — TikTok's virtualized
        // list recycles DOM nodes and jumping to scrollHeight skips conversations.
        container.scrollTop += container.clientHeight * 3;
        log('[SCROLL] Scrolling chat list (attempt ' + scrollAttempts + '/' + maxScrollAttempts + ', scrolling by ' + (container.clientHeight * 3) + 'px)...');
        later(function () {
            chatItems = findChatItems();
            log('[SCROLL] After scroll: ' + chatItems.length + ' items, scrollTop: ' + container.scrollTop + ' (was ' + prevScrollTop + ')');

            if (container.scrollTop <= prevScrollTop) {
                log('[SCROLL] Scroll did not move — end of list');
                reportError('User not found in chat list');
                return;
            }

            // After scrolling, clicking items near the top scrolls the sidebar
            // back up, undoing our scroll. Only check items from the lower portion
            // of the list where new content from the scroll appears.
            // Use max(0, prevCount - 5) to catch a few overlapping items for safety.
            var startFrom = Math.max(0, prevCount - 15);
            newItemsFound = 0;
            log('[SCROLL] Scanning from item ' + (startFrom + 1) + '/' + chatItems.length + ' (known: ' + Object.keys(checkedUsernames).length + ' users)');
            chatIndex = startFrom;
            checkNextChat();
        }, 2000);
    };

    // ── Username Detection ───────────────────────────────────────────────────

    var findCurrentChatUsername = function () {
        var chatHeader = document.querySelector('[data-e2e="chat-header"]') ||
            document.querySelector('[class*="ChatHeader"]') ||
            document.querySelector('[class*="chatHeader"]') ||
            document.querySelector('[class*="DivChatHeader"]');

        if (chatHeader) {
            var headerLink = chatHeader.querySelector('a[href*="/@"]');
            if (headerLink) {
                var href = headerLink.getAttribute('href') || '';
                var match = href.match(/\/@([^\/]+)/);
                return match ? match[1] : '';
            }
            log('[HEADER] ChatHeader found but no a[href*="/@"] link inside it');
        } else {
            log('[HEADER] No ChatHeader element found on page');
        }

        // Fallback: any profile link in the chat panel area
        var links = document.querySelectorAll('[class*="StyledLink"]');
        for (var i = 0; i < links.length; i++) {
            var link = links[i];
            var parent = link.closest('[data-e2e]');
            var parentAttr = parent ? parent.getAttribute('data-e2e') : '';

            if (!parentAttr || parentAttr === 'chat-header') {
                var href = link.getAttribute('href') || '';
                var match = href.match(/\/@([^\/]+)/);
                if (match && match[1]) {
                    return match[1];
                }
            }
        }

        // Last resort: any a[href*="/@"] in the chat panel (right side), not in nav or chat list
        var allProfileLinks = document.querySelectorAll('a[href*="/@"]');
        for (var j = 0; j < allProfileLinks.length; j++) {
            var pLink = allProfileLinks[j];
            // Skip links inside the chat list sidebar
            if (pLink.closest('[data-e2e*="conversation-item"]') || pLink.closest('[data-e2e*="chat-list"]') || pLink.closest('[data-e2e*="dm-new-conversation"]')) continue;
            // Skip links in the nav bar (these are the logged-in user's own profile)
            if (pLink.closest('[data-e2e*="nav-"]') || pLink.closest('[data-e2e="profile-icon"]') || pLink.closest('nav')) continue;
            var href = pLink.getAttribute('href') || '';
            var match = href.match(/\/@([^\/]+)/);
            if (match && match[1]) {
                log('[HEADER] Found username via last-resort profile link: ' + match[1]);
                return match[1];
            }
        }

        return '';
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
                    reportSuccess();
                } else if (tries >= 10) {
                    log('[VERIFY] Message box emptied; the bubble text was not found but TikTok took the message');
                    reportSuccess();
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
                reportError('Message input not found');
                return;
            }
            var bubblesBefore = countBubbles(messageInput);
            log('[CHAT] Found message input, typing...');
            typeMessage(messageInput, function (ok) {
                if (!ok) {
                    reportError('Could not type the message');
                    return;
                }
                sendAndVerify(messageInput, bubblesBefore);
            });
        }, 10);
    };

    var searchForUserInCurrentChat = function () {
        var currentName;
        if (isGroup) {
            currentName = findCurrentChatName();
            log('[CHAT] Current chat: "' + (currentName || '(DM)').substring(0, 50) + '" (group target: "' + userName + '")');
        } else {
            currentName = findCurrentChatUsername();
            log('[CHAT] Current chat username: "' + currentName + '" (target: "' + userName + '")');
        }

        if (currentName) {
            checkedUsernames[currentName.toLowerCase()] = true;
        }

        if (isTargetUser(currentName)) {
            found = true;
            log('[CHAT] MATCH — Found ' + (isGroup ? 'group' : 'target user'));
            sendMessageViaButton();
            return true;
        }

        return false;
    };

    var checkNextChat = function () {
        if (found || chatIndex >= chatItems.length) {
            if (!found) {
                log('[CHAT] Exhausted ' + chatItems.length + ' visible items (' + newItemsFound + ' new), trying scroll...');
                scrollAndRetry();
            }
            return;
        }

        var chatItem = chatItems[chatIndex];

        // Optimization: Detect type from list item before clicking to avoid unnecessary loads
        var itemAvatars = chatItem.querySelectorAll('img');
        var itemLinks = chatItem.querySelectorAll('a[href*="/@"]');

        if (isGroup) {
            // If searching for a group, but the list item has a clear profile link, it's a DM
            if (itemLinks.length > 0) {
                log('[CHAT] Item ' + (chatIndex + 1) + ' has profile link, skipping DM...');
                chatIndex++;
                later(checkNextChat, 10);
                return;
            }
        } else {
            // DM mode only pre-click optimization
            for (var i = 0; i < itemLinks.length; i++) {
                var href = itemLinks[i].getAttribute('href') || '';
                var match = href.match(/\/@([^\/]+)/);
                if (match && match[1]) {
                    var inlineUsername = match[1].toLowerCase().trim();
                    if (checkedUsernames[inlineUsername]) {
                        chatIndex++;
                        later(checkNextChat, 10);
                        return;
                    }
                    if (isTargetUser(match[1])) {
                        log('[CHAT] MATCH — Found @' + match[1] + ' in item ' + (chatIndex + 1) + ' (pre-click)');
                        chatItem.click();
                        found = true;
                        later(sendMessageViaButton, 1500);
                        return;
                    }
                    break;
                }
            }
        }

        log('[CHAT] Clicking item ' + (chatIndex + 1) + '/' + chatItems.length);
        chatItem.click();

        later(function () {
            var currentName;
            if (isGroup) {
                // Group mode: get header text, skip DMs (which have profile links)
                currentName = findCurrentChatName();
                if (currentName) {
                    log('[CHAT] Current chat: "' + currentName.substring(0, 50) + '" (group target: "' + userName + '")');
                } else {
                    // Has a profile link — this is a DM, skip it
                    var dmUser = findCurrentChatUsername();
                    log('[CHAT] Skipping DM: @' + dmUser);
                    if (dmUser) checkedUsernames[dmUser.toLowerCase()] = true;
                    chatIndex++;
                    checkNextChat();
                    return;
                }
            } else {
                // DM mode: get username from header
                currentName = findCurrentChatUsername();
                log('[CHAT] Current chat username: "' + currentName + '" (target: "' + userName + '")');
            }

            var nameKey = currentName ? currentName.toLowerCase().trim() : '';

            if (nameKey && checkedUsernames[nameKey]) {
                chatIndex++;
                checkNextChat();
                return;
            }

            if (nameKey) {
                checkedUsernames[nameKey] = true;
                newItemsFound++;
            }

            if (isTargetUser(currentName)) {
                found = true;
                log('[CHAT] MATCH — Found ' + (isGroup ? 'group' : 'target user') + ': "' + currentName + '"');
                sendMessageViaButton();
                return;
            }

            chatIndex++;
            checkNextChat();
        }, 1500);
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
                    checkNextChat();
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
                        checkNextChat();
                        return;
                    }

                    log('[CHECKPOINT-10S] Still zero items after 10s, running full diagnostics again...');
                    dumpFullDiagnostics();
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