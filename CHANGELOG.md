# Changelog

All notable changes to Streak Saver RS are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses [Semantic Versioning](https://semver.org/).

## [Unreleased]

A new look for the app icon, the GitHub page, and the website.

### Changed
- **New app icon:** a flame with a chat bubble and a check mark, on a white background. The themed and notification icons match it.
- The README is shorter, has one promo image, and links to new guides in `guides/`.
- The website was redesigned. It now holds the screenshots.
- Release text uses plain sentence case headings.

## [1.6.5] - 2026-12-25

TikTok changed its messages page: the readable class names the app used to find the chat header are gone, so no friend could be recognised and nothing was sent.

### Fixed
- **Nothing was sent after TikTok's page change.** The open chat's `@username` is now read from the header's `chat-uniqueid` part, ignoring anything inside the messages themselves. Group titles are read from the new header too.
- **Every friend could be reported "not found" and switched off** when headers could not be read. The run now ends early with its own error, with no failure strike for any chat, and logs how the page is built (no message text).
- With "Skip chats that can't be found" turned off, the chats after the first failure were missing from History. They are now listed as not attempted.

## [1.6.3] - 2026-12-15

Handling for accounts that TikTok sends to the Business Suite inbox, and two schedule hints from upstream v2.3.0. Upstream's switch to alarm-clock alarms was left out, because Android would treat every run as your next alarm ("Do Not Disturb until next alarm" would end there).

### Added
- **Business Suite inbox handling.** TikTok sends some accounts from the normal messages page to `/business-suite/messages` ([upstream issue #35](https://github.com/Jon2G/TiktokStreakSaver/issues/35)). The app used to wait there until it timed out. It now tries the page, and when it cannot read it, ends the run with a message that says what to do. No chat gets a failure strike for this. The Live Log records how that page is built, without message text. **Sending from the Business Suite inbox is not confirmed to work:** it has not been tried on an account that gets it.
- A warning in Settings when the fixed daily time is after 9:00 PM, because hourly retries would run past midnight (upstream v2.3.0).
- "Retry ·" before the next run on Today when the armed alarm is an hourly retry (upstream v2.3.0).

### Fixed
- **The schedule could stop after a run that was skipped with no retry**, such as an expired login. The alarm that started the run was used up and no new one was armed until the app was opened.

## [1.6.2] - 2026-12-09

A fix for the last message of a run getting lost although History said it was sent.

### Fixed
- **The last or only message of a run could be cut off.** TikTok was closed as soon as that chat reported "sent", about a second after send was pressed. In the reported case History listed a message that never arrived, and closing this early is the most likely reason. TikTok now stays open 15 more seconds before the run ends.

### Added
- **A `[CHECK]` line in the log for every send,** saying whether the message was seen in the open chat and not only somewhere on the page, such as the chat list preview. It changes nothing about what counts as sent. It collects the evidence needed before the app can rely on that check.

### Known limits
- The app reads TikTok's web page and cannot ask TikTok whether a message arrived. For a streak that matters, look at the chat.

## [1.6.1] - 2026-12-08

A fix for a friend's direct message going into a group chat.

### Fixed
- **A direct message could be sent into a group and counted as sent.** When the open chat had no profile link in its header, which is how a group looks, the app took the first profile link anywhere on the page. Message avatars link to their sender, so a group where that friend had written passed as the friend's own chat. The friend got nothing, History said sent, and no retry followed. A friend's chat is now recognized only by the profile link in the chat header.

## [1.6.0] - 2026-12-06

Button animations. Every button now moves like the buttons in the Android 17 quick settings, and the rest of the interface picks up the motion of the AZenith manager app. Today and the run notification also agree again on what is waiting to be sent. No screens or features were added or removed, and which chats a run sends to, and how it sends them, is unchanged.

### Added
- **Press motion on every button.** Buttons, chips, icon buttons, rows, cards, switches, the bottom bar and popup buttons dip quickly when touched and bounce back on a spring (stiffness 420, damping 0.64) with a short haptic tick. A very quick tap still shows the full bounce. Android's own touch feedback setting turns the tick off.
- **Shape morphing.** Pill buttons soften toward a squircle while held. Buttons that toggle (the Live Log filters and the color tiles) are rounder while off and squarer while on.
- **Neighbors react.** Buttons that share a row lean about 2.5 dp away from the one being pressed.
- **Icon pop.** A friend's avatar and the filter icon swell and settle when they are switched.
- **Back gesture preview on popups.** While the back gesture is held, the popup shrinks, rounds off and the page behind it clears a little. Letting go early springs it back. Completing the gesture closes it with a small bounce. This needs a phone and Android version that report back gesture progress; the back button closes popups as before.

### Changed
- **AZenith motion**, ported from its Apache 2.0 source: tabs fade and scale when switching, the Colors and Messages screens slide in and out, texts that change blur into the new value, bottom bar icons pop in when selected, and cards and lists expand and reorder on a slow, soft spring.
- With Android's Remove animations setting on, the button springs have no overshoot.
- **Popups have no outline any more.** The thin line around a popup is gone. A popup is now just the frosted surface over the blurred page with its soft shadow, like the Android 17 volume panel. The floating bottom bar keeps its hairline.

### Fixed
- **Button presses no longer lag.** The corners of a pressed button were recalculated while the button was being composed, so every frame of a tap or a bounce rebuilt the whole button (label, ripple and all), about 30 times per tap. The corner shape is now read while the button is drawn, so a press only moves the corners and the scale and nothing is rebuilt. This covers every pill, chip, icon button, toggle, menu item and bottom bar tab.
- **Popups really morph out of the button now.** Since 1.5.4 the tapped element was meant to turn into its popup, but it stayed on screen and the popup started as an empty shape: the element was drawn straight to the screen instead of into the picture the popup uses. Now the button, card or row is gone while its popup is open, its color and shape turn into the popup, and on close the popup turns back into it, following it if it has moved.
- A menu takes the place of the button it grows from, and a dialog opened from a menu item grows from that same button.
- A long press that ends in a popup morphs from the button too, and a scroll no longer counts as the tap a popup grows from.
- **Today and the run notification no longer contradict each other.** After midnight and before the daily run, Today said "26 still to message" while Run now answered "Nothing to send, everyone is up to date." Today counts the calendar day, but a run skips a chat whose last message still lasts until the next regular run. Today now says when those chats go out ("26 go out at 3:30 AM") with a line saying why Run now has nothing to send yet, and the notification says "Nothing to send now. All 26 are due at the 3:30 AM run." When only some chats are waiting, Today says how many can be sent now.
- **A fixed daily time no longer shows a minute early** (3:29 AM for 3:30). A run that is already armed at 3:29 keeps that time until it fires, and the run after it is armed on the exact time.

## [1.5.4] - 2026-12-04

A critical fix for chats that stayed unmessaged while the app said everything was up to date, and popups that now morph out of the button you tap and back into it. Also carries everything from 1.5.1 to 1.5.3 below: real frosted glass, colored icon buttons, a corrected chat counter and calmer spacing.

### Fixed
- **A chat could wait about 34 hours for its next message.** A scheduled run skipped any chat that had been messaged "recently" without checking when the next scheduled run comes, so a chat messaged in the evening (by Run now or a late retry) was skipped at 03:30 and only reached a day later. In the reported case Today said "1 still to message" while Run now said "Nothing to send". A chat is now skipped only when its last message lasts until the next scheduled run. Covered by new tests, including the exact fixed 03:30 case and a day-long simulation of the longest gap.
- **Popups morph out of the tapped button and back.** The tapped button, card or row is recorded as a picture. The popup starts exactly on it, with its size and corner radius, and grows to its place on a slow spring without bounce (stiffness 400), like AZenith. Closing plays the same motion backwards and ends on the button. A popup opened without a tapped element grows from the last touch point.

### Changed
- The Live Log writes when the next scheduled run is due at the start of each run, so a log sent from Settings explains why a chat was skipped.
- The README banner reads the app version from `Cargo.toml`, and the screenshots were retaken on 1.5.4.
- GitHub Release text is now generated by `scripts/release-notes.sh` in the style of the PixelBoard releases: summary, short sections, a Downloads table with real file sizes, and Requirements.

## [1.5.3] - 2026-12-03

1.5.2 was tested on a phone and several things still felt unfinished: the chat counter looked wrong, colored buttons sat too close to each other, the popup animation was odd and the Credits block did not belong in Settings. This release works through that list, using AZenith's own source code (Apache 2.0) as the reference this time instead of screen recordings.

### Fixed
- **The chat counter no longer looks wrong.** The big gauge on Today said "of 25 chats" while 26 chats existed, because it only counts chats that are turned on (the Friends tab already said "25 of 26 turned on"). The gauge now says "of 25 turned on", and when some chats are off a line under it says how many chats there are in total and how many are turned off. The three-strikes rule turns a chat off after three failed runs in a row, so check the Friends tab for the one that is off.
- **Colored buttons no longer touch each other.** On Friends the Turn all on and Turn all off chips and the three dots button sat right against the search field (2 dp). There is now 12 dp between the tabs, the search field, the chips and the list. The three Today tiles are always the same height (Success today used to be taller), and the avatar on the Settings account card has a solid circle again instead of a letter floating on the teal card.
- **Menus open next to their button, not on top of it.** The Friends menu used to cover the bottom of the search field. It now opens 8 dp below the three dots, or above them when there is no room below.
- **Popup animation follows AZenith.** A popup is now a card that already sits in its final place and scales up from 10 percent around the exact point that was tapped (300 ms, emphasized decelerate), fading in over the first part, and scales back into that point when it closes (200 ms, emphasized accelerate). The previous version slid the card from the tapped element, overshot on a spring and hid the text behind a veil, which is what looked odd.
- **Late runs are easier to spot and fix.** When exact alarms are off, Android may start a scheduled run many minutes late. Today now says so in red with an Allow exact alarms button that opens the right Android screen, and every scheduled run writes how late its alarm was and whether exact alarms were allowed to the Live Log, so a log sent from Settings shows the cause. The send engine itself (Rust core, TikTok script, service and scheduler) is unchanged since 1.3.2.

### Removed
- The Credits block in Settings. The credits stay in the README on GitHub.

## [1.5.2] - 2026-12-02

1.5.1 still did not blur anything: page text was sharp behind the bottom bar and showed through the popups, popups grew a surface under text that already had its final size, and some icon buttons were plain gray. This release rebuilds the glass and the popup animation and colors every icon button.

### Fixed
- **Frosted glass really blurs now.** The bottom bar was only a tint over sharp text because the copy of the page it was meant to blur was recorded empty: `drawContent()` inside `GraphicsLayer.record` draws to the screen, not into the layer, so the blurred strip had nothing in it (found by drawing thumbnails of the recorded layers on the emulator). The page is now recorded into the layer for real, and the strip behind the bar is drawn by the page itself, in the same draw pass, so it is always the current frame. The popups no longer try to blur their own background: the whole page behind a popup is blurred (up to 16 dp) and dimmed, and the popup is a nearly opaque surface (96 to 97 percent) on top, which is what frosted glass looks like. Before Android 12 there is no blur; the bar and popups get a solid color.
- **Menus are fully opaque.** The Friends menu no longer shows ghost text of the list behind it.
- **Popup animation matches AZenith and the Android 16 quick settings.** A popup is one layer now: surface and content scale together from the size and place of the tapped element up to the popup's real place, on a spring, while it fades in over the first third. Before, the surface grew under text that was already full size and clipped it. Closing plays it backwards into the tapped element. The scrim comes up fast, before the popup is half open, and the corners round off while it grows.
- **The fade under the bottom bar sat on top of the blur.** It now only covers the gap below the bar, so the bar's blur is visible.
- **Icon buttons have a color.** The pencil next to your name (amber), the three dots in Friends (blue), Clear search, Back in the message editor, and Edit and Delete on each message (blue and red) are round tinted buttons with colored icons instead of bare gray icons. The arrow on History runs is blue.

### Changed
- The screenshot job now also captures the bar over scrolled text, a popup while it opens and once it is open, and the Friends menu, in light and dark.
- README showcase images were redrawn in the style of the Nothing OS 5.0 promo images (tilted phones, a tile grid and a lineup).

## [1.5.1] - 2026-12-02

The glass in 1.5.0 was not real frosted glass, and some text was unreadable in dark mode. This release puts frosted glass only where it belongs (the bottom bar and the popups), turns everything else back into plain Material 3 Expressive, and fixes the dark mode text.

### Changed
- **Frosted glass is now frosted, and only on the bottom bar and the popups.** A heavy backdrop blur under a nearly opaque tint (about 90 to 96 percent), so what is behind only shows as a soft wash of color. It is deliberately not liquid glass: no clear see-through panes and no highlight edge. Older than Android 12 gets a solid color instead of the blur.
- **Cards, rows and tiles are solid Material 3 containers again**, with large rounded corners, in the style of the Fitbit / Google Health app. The colored glow behind the screens is gone.
- **Floating bottom bar, AZenith style.** One floating glass capsule holds the four tabs. The selected tab is a solid primary pill that opens sideways to show its name; the others are quiet tonal tiles. A soft fade under the bar keeps page text from running into it.

### Fixed
- **Black text in dark mode.** Compose's default text color is black, and only cards and surfaces replace it, so screen titles, empty states and other text drawn straight on the page were unreadable on the dark background. The theme now gives all text the on-background color.
- **Bottom bar animation.** Four separate blurred pills, each redrawing the whole screen, are replaced by one blurred capsule, which is lighter to animate. The tab name now opens sideways on a spring instead of being clipped by a resizing box, and the bar slides without fading so its blur stays intact.

## [1.5.0] - 2026-12-01

A frosted glass redesign: floating bottom bar, popups that grow out of the button you tapped, a Colors screen, and colored buttons everywhere. "Stats for nerds" is gone; the live log does that job.

### Added
- **Frosted glass look blended with Material 3 Expressive.** Cards are translucent over a soft color glow, with larger rounded corners and a light edge. On Android 12 and newer the bottom bar and the popups blur what is behind them; older versions get a solid tint instead.
- **Floating bottom bar.** Four separate glass pills with a gap between them, no bar behind them. The selected tab grows into a wider pill with its name. Screens scroll behind the bar, and it slides away in the message editor and on the Colors screen.
- **Popup animation like the Android 16 Quick Settings tiles.** Dialogs, the Friends menu and the live log grow out of the button you tapped, with a springy open and a faster close back into it. Tapping outside or pressing back closes them.
- **Colors screen** (Settings > Appearance > Colors). Choose **System (Dynamic)** (Material You, Android 12 and newer) or one of nine basic colors: Blue, Cyan, Green, Yellow, Orange, Red, Pink, Purple, Grey. Tapping a basic color while System (Dynamic) is on switches it off and applies the color.
- **Diagnostics card** in Settings with the live log, Send logs and Report a bug.
- Credits to AZenith (by Zexshia) and Specter (by dpejoh) in About and in the README.

### Changed
- **The live log is a popup** instead of a bottom sheet. Its Copy button is blue-gray and Clear is red.
- **Every tappable word is a colored button now.** Open, Edit, Source code, Original app, Show another, Turn all on, Turn all off, Copy, Clear, Discard and the dialog buttons (Cancel, Save, Apply, Done, Reset, Delete and so on) each have their own container color instead of plain text. History's Clear button is red.
- The About card in Settings lists the credits with their own links.

### Removed
- **Stats for nerds** (the floating frame rate and memory panel). The live log covers what it was used for.

### Fixed
- **App logo on the GitHub page had tiny black corners.** The icon was saved without transparency; it now has clean transparent rounded corners.

## [1.4.0] - 2026-12-01

Smoother motion, layout fixes, colored session buttons, a "Stats for nerds" panel with one-tap bug reports, and a fully documented README with emulator screenshots.

### Added
- **Stats for nerds** (Settings > Stats for nerds). A floating panel over every screen with frame rate, slowest frame and jank, memory, run progress, session, schedule and the last lines of the live app log. Drag it anywhere, collapse it, or open the full log.
- **Live log.** The whole log of the session in a sheet that follows new lines, with a warnings-and-errors filter, Copy and Clear. Everything the run service, the scheduler, the receivers and the TikTok page script report ends up here.
- **Send logs.** Writes one text file with device details, app settings, recorded crashes, the app log (including earlier sessions and background runs) and this app's logcat, and opens the share sheet with it attached. It never contains your TikTok login or cookies.
- **Report a bug** opens a GitHub issue form with the app version, Android version and phone already filled in.
- Crashes are written to the log before the app closes, so the next report includes them.
- README screenshots are taken by CI on an emulator with made-up demo data (`scripts/screenshots/`). The demo mode only exists in debug builds.

### Fixed
- **Lag when tapping fast.** Every tab switch rebuilt the screen and replayed all card entrances, count-ups and the gauge sweep, and taps faster than a transition stacked several screens on top of each other. Each tab now animates in once; coming back shows it right away, and quick tab hopping swaps screens without stacking transitions.
- Switches, the chat order and the interval stepper answer the tap at once instead of after a disk round trip. Pressing + quickly no longer loses steps, and quick toggles are stored in order.
- Snackbars no longer queue up for many seconds after several quick taps: a new one replaces the old one.
- A second tap on Check (updates) while a check runs no longer starts another one.
- **Text cut off by rounded corners.** Settings rows clipped to a rounded shape with no side padding, so the corners shaved the first letters of titles and the edge of switches. Rows now keep their text clear of the corners.
- Display cutouts (notches, punch holes) are kept clear, also in landscape.
- Rows of buttons wrap onto a second line on narrow screens instead of squeezing a label until it is cut off, and pill buttons grow with large font sizes.
- **Verify and Log out had no color.** They were unfilled outlined buttons on the teal session card. Verify is now a filled teal button and Log out a red-tinted one, both with icons. Outlined buttons elsewhere got a tinted outline.

## [1.3.2] - 2026-11-30

Fixes friends being reported as "User not found in chat list" even though their username never changed.

### Fixed
- **"User not found in chat list" for friends who are really there.** TikTok only renders the chats near the visible part of the list. The search (inherited unchanged from the original app) scrolled three screens at a time and then only looked at the last 15 rows, so whole stretches of the list were never checked. On a simulated 60 chat list, friends sitting at rows 12 to 23 and 39 to 47 were never found, every run. Which friends were hit depended only on where their chat sat in the list, not on their username. The list is now walked from the top in steps smaller than one screen and every row is looked at; a test sweeps all 60 positions and finds every friend.
- The search always starts from the top of the list. Before, if the previous friend left the list scrolled down, a friend near the top was "not found".
- After clicking a chat the script waits until the chat header actually changes (up to 4 seconds, then clicks once more) instead of a fixed 1.5 seconds, so a slow phone no longer reads the previous chat's name and passes over the friend.
- A broad fallback selector could take the whole chat list as "chat number 1"; the scan then found no scroll container and gave up after the first screen. Wrappers are now ignored.
- Opening a chat that scrolls the sidebar no longer makes the scan skip the rows below it.
- A profile link with a query string (`/@name?lang=en`) no longer breaks the username match.

### Changed
- **Faster search.** The script first opens only the chats whose row shows the friend's saved nickname or username (usually one click), and only if that fails opens every chat in the list, for friends who changed their nickname. The message is still only sent after the open chat's @username matches.
- "Not found" now says how far the search got, for example `User not found in chat list (checked 54 chats, end of list)`, so the history shows whether the whole list was searched.
- A "not found" chat is retried once (on a fresh page) instead of twice. Each try already scans the whole list twice; the extra full scans were what used up a run's 40 minutes so the chats after it never got a turn.
- **Chats a run did not reach are listed in the history.** When a run stops early (40 minute limit, stopped by you, TikTok not loading) the remaining chats show as `Not attempted: ...` (or `Run ended during this chat: ...` for the one in progress) instead of being left out, and they count as failed so the scheduled retry picks them up. They do not count toward the three-strikes auto-disable.
- One attempt at one chat may take up to 10 minutes (was 6), since a full scan of a long list on a slow phone can take several minutes. The 45 second no-progress timeout is unchanged.

## [1.3.1] - 2026-11-29

Fixes the sending problems found after testing 1.3.0, the drifting schedule and the release without an APK.

### Fixed
- **Two messages in one bubble.** 1.1 added a 90 second limit per chat that the original app never had. A friend far down the chat list takes longer than that to find, so the app gave up and injected a new script while the old one was still scanning. Both then typed into the same chat box, and with random messages each one typed a different phrase. Now:
  - every script gets a token and stops itself the moment the app moves on, so only one script can ever type;
  - the box is filled with exactly the message (through the editor's own state) instead of pasting onto whatever was already there, and it is checked before sending;
  - a retry of the same chat sends the same message instead of drawing a new random one.
- **Chats failing one after another with "Max retries exceeded for unmatched callback target".** That was the late answer of the timed-out script arriving while the app was on the next chat and being counted against it. Answers from old scripts are now ignored.
- **"Timed out waiting for TikTok" on long chat lists.** The limit now only runs out after 45 seconds without any progress from the script (each chat it opens counts), with a 6 minute ceiling per attempt.
- **History saying a message was sent when it was not.** The script reported success one second after clicking send, without looking. It now reports success only when TikTok took the message (the box empties), and also looks for the new bubble. If the send button does nothing it presses Enter, and if that does nothing either it reports "TikTok did not send the message" and empties the box so the text cannot stick to a later message.
- **Messages could go to the wrong chat** if a click opened another conversation. The open chat is now checked against the target before anything is typed.
- After a failed chat the TikTok page is reloaded before the next one, so a list scrolled to the bottom no longer makes the following friends "not found". The app also waits 3 seconds between chats like the original.
- **Schedule moving later every day.** Interval runs were counted from when the previous run *finished* (and a 1 hour retry replaced the normal slot), so each run pushed the next one later. The next run is now the previous slot plus the interval, and a retry no longer moves the normal slot; a retry that would land near the normal run is merged into it. Changing the schedule settings starts the rhythm fresh.
- A chat that only got its message on an hourly retry is no longer skipped at the next regular run. The "already messaged" window for interval schedules is now half the interval (11.5 hours for 23), down from the interval minus one hour, which with the new fixed rhythm would have skipped such chats until the run after (about 45 hours). A missed slot (phone off) makes the catch-up run the new slot.
- A script error (for example a group name with an apostrophe) ends the attempt with "Script error" right away instead of going silent until the timeout.
- If a click sent the message but the box empties slowly, the script no longer presses Enter and sends a second copy.
- Once the script presses send, the per-attempt time limit is lifted, so a slow confirmation can no longer be counted as a failure and sent again on the retry.
- If TikTok stops loading or logs out in the middle of a run, the chats already sent are kept in one history entry instead of the run being listed as skipped.
- The notification now says the actual time of a retry instead of "in 1 hour".
- **Release without an APK.** The workflow only built releases for tags starting with `v`; the 1.3.0 release was tagged `1.3.0`. Tags with or without the `v` now both build, and a manual run can attach an APK to an existing release (see README, "Releasing").

### Changed
- A run may take up to 40 minutes (was 25) before it stops itself.

## [1.3.0] - 2026-11-28

Rounded text, real motion, and a dynamic color (Material You) option.

### Added
- Settings > Appearance > Dynamic color: on Android 12 and newer the app takes its colors from your wallpaper (Material You / Monet), including the gauge, the group badges and the stat tiles. Off by default, which keeps the blue Fitbit palette. The setting is kept on the phone only. A row of palette swatches previews the current colors.
- `scripts/make-fonts.py`, which rebuilds the bundled font files from the Google Sans Flex variable font.

### Changed
- Rounded text: the bundled Google Sans Flex instances are now cut with the font's roundness axis at its maximum (ROND 100), the soft terminals Google uses in Google Health and other recent Google apps. Same weights and file names as before.
- Motion throughout, using spring animations tuned to the Material 3 Expressive motion scheme:
  - Fade-through between the bottom bar tabs, and a horizontal slide into and out of the message editor; the bottom bar slides away while the editor is open.
  - Cards and rows enter with a short stagger (fade, rise and grow) when a screen opens.
  - Friends, groups, history runs and messages fade in and out and glide to their new places when they are added, removed, searched or switched between Friends and Groups.
  - The segmented controls (Friends/Groups, Single/Random, chat order) have a sliding indicator.
  - Numbers count up (today's gauge, stat tiles, success rate); short labels roll to their new value (interval hours, fixed time, "Stop" to "Stopping", status pills, the random message example).
  - The gauge sweeps up from empty, follows changes on a soft spring, and bounces when it reaches 100%.
  - Cards, buttons and the segmented control shrink slightly while pressed and spring back.
  - The Add friend button collapses to an icon while you scroll the list.
  - Nav icons switch from outlined to rounded with a small pop when selected.
  - Expandable history runs open and close smoothly with a rotating arrow; Settings sub-options expand and collapse instead of popping.
  - Switching dynamic color or light/dark glides every color to the new palette.
- Slightly larger corner radii to match the rounded type.
- Turned-off chats are dimmed in the Friends list.

### Fixed
- The built-in palette now defines its inverse colors, so the "Discard" button on the unsaved changes bar is blue instead of Material's default purple.
- Ripples on settings rows and list cards are clipped to their rounded shape.

## [1.2.0] - 2026-11-28

A full redesign in the style of the Fitbit app, editable random messages, and signing and permission clean-up after a Play Protect report.

### Added
- Message editor (Settings > Edit messages, or Today > Edit messages). Switch between one fixed message and a random list. The list can be added to, edited, deleted from, edited as plain text (one message per line) and reset to the 49 built-in phrases. Changes are a draft until Save, with Discard and a prompt before leaving. Messages are trimmed, cut at 280 characters, de-duplicated and capped at 200, and the app says how many were left out.
- The editable list is stored in the Rust core (`random_messages` in settings) and used by background runs, not only the screen. An empty list falls back to your single message.
- SHA-256 checksum file next to every release APK, and the signing certificate fingerprint in the build summary.

### Changed
- New look after the Fitbit (Google Health) app: blue neutral palette with teal and amber accents, thick 270 degree gauge, large rounded cards, pill buttons, scalloped badges and a bottom bar with a pill indicator.
- Google Sans Flex in heavy weights (Black, ExtraBold, Bold) for all text. Licensed under the SIL Open Font License 1.1.
- Tabs are now Today, Friends, History and Settings (were Home, Chats, History and Profile).
- Release APKs are signed with the v2 and v3 schemes (v1 is not used at minSdk 24) and no longer embed the dependency-metadata block.

### Removed
- The `USE_EXACT_ALARM` permission, which is meant for alarm and calendar apps. Exact alarms now need the user-granted `SCHEDULE_EXACT_ALARM` (Settings > Exact alarms). Without it, runs can start a few minutes late.

### Notes
- Play Protect: the cause of the "Harmful app blocked" report on 1.0.0 is not known. For v1.1.1 the only known difference between the build that installed fine and the one that was blocked is the signing certificate. See the Play Protect section of the README for what is known, what the changes above do and do not guarantee, and how to appeal.

## [1.1.1] - 2026-11-24

First version published on the GitHub Releases page, so the in-app update check now has something to find.

### Fixed
- The keyboard covered the Message field and the content under it. Android 15 no longer resizes the window for the keyboard, so every tab now makes room for it itself.
- With random messages on, Home still showed an editable text box that was ignored. It now shows a switch and an example phrase (with "Show another") instead, and the box only appears when random messages are off.
- A blank message was silently ignored while the box looked empty. The box now says so, and the last saved message keeps being used until you type a new one.
- The update check reported a failure when the repository had no release yet. It now says you have the latest version, and failures name the reason (for example GitHub rate limiting).

### Changed
- Home has a Random messages switch next to the message, in addition to the one in Profile.

## [1.1.0] - 2026-11-23

The app is now usable on its own: the placeholder screens are replaced and the background service records what it does.

### Added
- Home, Chats, History and Profile screens in Material 3 with light and dark themes.
- Friends and groups: search, per-chat switch, add, edit, delete, Turn all on / off, and import or export of the list as JSON. The importer accepts differently cased keys, wrapped lists and several date formats.
- History: success ring, run log with per-chat failures, Retry failed, Export log and Clear. Skipped runs (offline, logged out, page did not load) are recorded with the reason.
- Live run progress and a Stop button on Home and in the notification.
- Update check on Home and Profile, with a banner when a newer release exists.
- Shortcuts to battery optimization, exact alarm and notification settings.
- `scripts/make-keystore.sh` creates the release keystore and prints the `gh secret set` commands.

### Fixed
- The service never wrote history or per-chat counters. It now runs the tested Rust `RunSession`, so sent counts, failures, last-sent times and the three-strikes auto-disable are saved after every chat.
- The first alarm was never armed after enabling automation, and a run with nothing to send stopped without arming the next one. Every run now ends by arming the next alarm.
- The "already messaged today" check used the UTC calendar day, which skipped a whole run with the 23 hour interval. It now uses an elapsed-time window.
- A fixed daily time was read as UTC. It now uses the phone's local time zone, and is recomputed when the time zone changes.
- The dashboard "next run" was computed on screen as now plus the interval. It now shows the stored alarm time.
- Alarms are restored after an app update as well as after a reboot, and when the app is opened and the alarm is missing.
- The login page is now inset from the status and navigation bars, which Android 15 no longer does automatically.

### Changed
- Removed the `REQUEST_INSTALL_PACKAGES` and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permissions and the unused FileProvider.
- Release tags now fail in CI unless the permanent signing secrets are set. Branch and pull request builds still use a throwaway key.
- A run is stopped after 25 minutes, and a chat that does not answer within 90 seconds counts as a failed attempt.

## [1.0.0] - 2026-11-22

First release of Streak Saver RS, a Rust rewrite and fork of [Jon2G/TiktokStreakSaver](https://github.com/Jon2G/TiktokStreakSaver).

### Added
- Pure Rust core (`streak-saver-core`) for scheduling, session handling, run planning, message pool and JSON storage.
- Android app (Kotlin and Jetpack Compose) with an Android JNI bridge into the Rust core.
- Foreground service that opens TikTok messages in a headless WebView and sends the streak message to each enabled friend or group.
- Scheduling: run interval of 1 to 23 hours or a fixed daily time, a 1 hour retry when the device is offline, rescheduling after reboot, and an optional early run when the battery gets low (at most once per day).
- Built-in pool of 49 randomized streak phrases.
- Launcher icon: adaptive flame icon with a themed (monochrome) variant for Android 13 and newer.
- Standalone CLI (`streak-saver-cli`) for managing data on a desktop and replaying the parity test cases.
- Release workflow: signed Release APK built by GitHub Actions and attached to the GitHub Release page.

### Changed
- Package name is `com.sxvuj.streaksaver`, so the app installs next to the original app instead of replacing it.
- App name is "Streak Saver RS".
- The built-in update check points at this repository's releases.
- Version numbering starts at 1.0.0 (the upstream app is at 2.2.0).
