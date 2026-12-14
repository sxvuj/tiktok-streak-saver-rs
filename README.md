<div align="center">

<img src="docs/icon.png" alt="Streak Saver RS app icon" width="120" height="120"/>

# Streak Saver RS

**Keep your TikTok streaks alive automatically. A Rust rewrite of Streak Saver for Android, with a rounded Material 3 app on top.**

<p>
  <a href="https://github.com/sxvuj/tiktok-streak-saver-rs/releases/latest"><img height="42" alt="Download the latest APK" src="https://img.shields.io/badge/📥_Download-Latest_APK-0B57D0?style=for-the-badge&logo=android&logoColor=white"></a>
  <a href="https://sxvuj.github.io/tiktok-streak-saver-rs/"><img height="42" alt="Open the website" src="https://img.shields.io/badge/🌐_Open-Website-1A1A1A?style=for-the-badge"></a>
  <a href="CHANGELOG.md"><img height="42" alt="Read the changelog" src="https://img.shields.io/badge/📝_Read-Changelog-007B73?style=for-the-badge"></a>
  <a href="https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new?template=bug_report.yml"><img height="42" alt="Report a bug" src="https://img.shields.io/badge/🐞_Report-a_Bug-B3261E?style=for-the-badge&logo=github&logoColor=white"></a>
</p>

<p>
  <a href="https://github.com/sxvuj/tiktok-streak-saver-rs/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/sxvuj/tiktok-streak-saver-rs?style=flat-square&label=release&color=0B57D0"></a>
  <a href="https://github.com/sxvuj/tiktok-streak-saver-rs/actions/workflows/android-release.yml"><img alt="Build" src="https://img.shields.io/github/actions/workflow/status/sxvuj/tiktok-streak-saver-rs/android-release.yml?style=flat-square&label=build"></a>
  <img alt="Android 7.0+" src="https://img.shields.io/badge/Android-7.0%2B_(API_24)-3DDC84?style=flat-square&logo=android&logoColor=white">
  <img alt="ABIs" src="https://img.shields.io/badge/ABI-arm64--v8a_%7C_armeabi--v7a_%7C_x86__64-555?style=flat-square">
  <img alt="Rust core" src="https://img.shields.io/badge/core-Rust-B7410E?style=flat-square&logo=rust&logoColor=white">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/UI-Kotlin_%2B_Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white">
  <img alt="Root not required" src="https://img.shields.io/badge/Root-Not_Required-success?style=flat-square">
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/License-MIT-blue?style=flat-square"></a>
</p>

</div>

---

## 📸 Visual Tour & Screenshots

<div align="center">
  <img src="docs/images/showcase.png" width="100%" alt="Streak Saver RS screens: Friends list with per-chat switches, Settings with the Verify and Log out buttons, Today with the daily gauge, run History in dark theme, and the frosted glass floating bottom bar"/>
</div>

<div align="center">
  <img src="docs/images/showcase-tilt.png" width="100%" alt="Five phones leaning on a diagonal: Today, Friends and Settings in light and dark, History, and the name popup"/>
  <br>
  <img src="docs/images/showcase-lineup.png" width="100%" alt="A lineup of five phones on a grid: History, Today, Settings, the Friends menu and Colors"/>
</div>

<details>
<summary><b>All screenshots (light and dark)</b></summary>
<br>

| Today | Friends | History | Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home.png" width="200" alt="Today screen"/> | <img src="docs/screenshots/friends.png" width="200" alt="Friends screen"/> | <img src="docs/screenshots/history.png" width="200" alt="History screen"/> | <img src="docs/screenshots/settings.png" width="200" alt="Settings screen"/> |
| <img src="docs/screenshots/home-dark.png" width="200" alt="Today screen, dark theme"/> | <img src="docs/screenshots/friends-dark.png" width="200" alt="Friends screen, dark theme"/> | <img src="docs/screenshots/history-dark.png" width="200" alt="History screen, dark theme"/> | <img src="docs/screenshots/settings-dark.png" width="200" alt="Settings screen, dark theme"/> |

| Message editor | Live log popup | Colors | Diagnostics card |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/messages.png" width="200" alt="Message editor with the random list"/> | <img src="docs/screenshots/live-log.png" width="200" alt="Live log popup"/> | <img src="docs/screenshots/colors.png" width="200" alt="Colors screen with System (Dynamic) and nine basic colors"/> | <img src="docs/screenshots/settings-diagnostics.png" width="200" alt="Diagnostics card in Settings"/> |

| Name popup | Name popup, dark | Friends menu | Bar over scrolled text |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/popup-name.png" width="200" alt="Edit name popup over a blurred, dimmed Settings screen"/> | <img src="docs/screenshots/popup-name-dark.png" width="200" alt="Edit name popup, dark theme"/> | <img src="docs/screenshots/menu.png" width="200" alt="Friends menu with Import list, Export list and Remove all"/> | <img src="docs/screenshots/settings-scrolled.png" width="200" alt="Settings scrolled, with the frosted bottom bar over the text"/> |

</details>

> [!NOTE]
> The screenshots are taken automatically by CI on an Android emulator ([`scripts/screenshots/`](scripts/screenshots)) using made-up demo data. Every name in them is invented.

---

## Overview

**Streak Saver RS** sends a short message to the TikTok friends and group chats you choose, on a schedule, so a forgotten day is much less likely to break a streak. You sign in to TikTok once inside the app; after that a **background run** opens TikTok messages in a hidden WebView, finds each chat and sends the message, even while your phone sits in your pocket.

All scheduling and decision logic (who is due, retries, the three-strikes rule, history, the message deck) lives in a **Rust core**. The Android app is a thin **Kotlin and Jetpack Compose** shell around it, designed after the Fitbit (Google Health) app: rounded Google Sans Flex text, big gauges, pill buttons and spring motion.

The app id is `com.sxvuj.streaksaver`, which is different from the original app, so **both can be installed side by side**. This project is derived from [Jon2G/TiktokStreakSaver](https://github.com/Jon2G/TiktokStreakSaver) (a .NET MAUI app) under its MIT License. It is not affiliated with TikTok or ByteDance.

**Website:** [sxvuj.github.io/tiktok-streak-saver-rs](https://sxvuj.github.io/tiktok-streak-saver-rs/) has the app tour, install steps (including what to do if Play Protect blocks the APK) and the FAQ, in English and Indonesian.

---

## ✨ Key Features

### 1. 🔥 Automatic streak runs
- **Interval or fixed time:** every 1 to 23 hours (default 23), or once a day at a fixed local time.
- **Keeps its rhythm:** the next run is counted from the planned slot, not from when the last run finished, so the schedule never drifts later.
- **Survives reboots:** the alarm is restored after a restart, an app update or a time zone change.
- **Offline retry:** no network when a run is due means the run is skipped and retried an hour later. Today marks an armed retry with **Retry ·**.
- **Late time warning:** Settings warns when the fixed time is after 9:00 PM, because hourly retries would run past midnight.
- **Low battery run:** an optional early run when the battery gets low, at most once a day.

### 2. 👥 Friends and groups
- **Two tabs** with search, a switch per chat, add, edit, delete and Turn all on / off.
- **Import and export** the list as JSON, including lists exported from the original app.
- **Chat order:** mixed, friends first or groups first.
- **Safety nets:** bounded retries per chat, and a chat that cannot be found is turned off after three failed runs in a row.

### 3. 💬 Messages
- **Single message** of your own, or a **random list** that starts with 49 built-in phrases and is fully editable: add, edit, delete, edit as plain text or reset.
- A **shuffled deck** gives every chat a different message and repeats none until the whole list has been used.

### 4. 📊 Today and History
- **Today:** a gauge of how many chats got their message today, **Run now / Stop** with live progress, totals, the next scheduled run and the last run. Before the daily run it says when the chats still waiting go out.
- **History:** an all-time success gauge, every run with the failures per chat, **Retry failed**, Export log and Clear. Skipped runs (offline, logged out) are listed with the reason.

### 5. 🎨 Rounded Material 3 design
- **Google Sans Flex** with its roundness axis turned all the way up, in heavy weights.
- **Android 17 style buttons.** Everything you can tap dips and bounces back with a haptic tick, pills soften into squircles, neighbors in a row lean away, and popups follow the back gesture.
- **AZenith style motion:** tabs that fade and scale, screens that slide, text that blurs into its new value, soft expanding cards. Plus staggered cards, count-up numbers and a gauge that sweeps and bounces at 100%.
- **Frosted glass, only where it belongs.** The floating bottom bar and the popups are frosted glass: a real backdrop blur under a nearly opaque tint on Android 12 and newer (a solid color on older versions). Cards, rows and buttons are plain Material 3 Expressive containers in the style of the Fitbit / Google Health app.
- **Popups that grow out of what you tapped.** Dialogs, menus and the live log expand from the button that opened them and shrink back into it, like the Android 16 Quick Settings tiles.
- **Colors screen.** Pick **System (Dynamic)** (Material You / Monet on Android 12 and newer) or one of nine basic colors: Blue, Cyan, Green, Yellow, Orange, Red, Pink, Purple or Grey.
- **Light and dark** themes.

### 6. 🤓 Live log and one-tap bug reports
- A **live log** popup with everything the app and the TikTok page script report, as it happens.
- **Send logs** builds a single report file to attach to an issue. See [Live log & bug reports](#-live-log--bug-reports).

### 7. 🦀 Rust core, private by design
- **No analytics, ads or developer servers.** Your list, settings and history stay in the app's private storage as JSON, written atomically. Auto backup is off.
- **16 KB page aligned** native libraries for Android 15 and 16.

> [!NOTE]
> TikTok can change its web app at any time. When it does, sending may fail until the page script is updated. The History tab and the live log show exactly which step failed, which makes a fix much faster.

---

## 🚀 How to Keep a Streak Going

1. Open **Settings**, tap **Log in to TikTok** on the session card and sign in once in the in-app browser.
2. Go to **Friends** and add your streak chats with **+ Add friend** / **+ Add group** (use the exact @username, or the group name), or import a list from the **⋮ menu**. If TikTok shows a different nickname for a friend, enter it in **Display name**: the run then finds that chat much faster.
3. In **Settings > Automation**, switch on **Background automation**, then pick an interval or **Send at a fixed time**.
4. Optional: open **Settings > Messages > Edit messages** and choose **Random list** so every chat gets a different message.
5. Tap **Run now** on **Today** once to watch a run and make sure everything works.

> [!IMPORTANT]
> **"Sent" is what TikTok's web page showed, not a receipt from TikTok.** The app cannot ask TikTok's servers whether a message arrived. For a streak you really care about, look at the chat in TikTok now and then. A friend who changes their @username is no longer found: update the name under **Friends**.

> [!TIP]
> Phones with aggressive battery savers (Xiaomi, Oppo, vivo, Huawei, LG with custom ROMs) kill background apps. Allow the three shortcuts under **Settings > Reliability**: *Battery optimization*, *Exact alarms* and *Notifications*. Without exact alarms, Android 12 and newer may refuse to start a background run at all, and the run is then listed as skipped.

---

## 🏢 Business Suite Inbox

TikTok sends some accounts from the normal messages page to a separate **Business Suite** inbox ([upstream issue #35](https://github.com/Jon2G/TiktokStreakSaver/issues/35)). Support for it is **not confirmed**: it has not been tried on an account that gets it.

- The app tries the page, with the same rule as everywhere else: nothing is typed until the open chat matches the chat you chose.
- If it cannot read the page, the run is skipped with instructions, and no chat is counted as failed.
- **Possible workaround:** in the TikTok app open **Inbox**, tap the three dots, then **Switch inbox type > Personal** ([TikTok's help page](https://ads.tiktok.com/resources/help/article/how-to-switch-from-the-professional-inbox-to-personal-inbox?lang=en)). This removes the business inbox features, and it is not confirmed to change the web page.
- If this happens to you, **Send logs** and [open an issue](https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new?template=bug_report.yml). The log records how the page is built, which is what support needs.

---

## 🤓 Live Log & Bug Reports

### Where to find it
- **Settings > Diagnostics > Live log > Open.** The log grows out of the button as a popup and follows new lines. Filter to warnings and errors, **Copy** it or **Clear** it.
- It shows the lines from the run service, the scheduler and the TikTok page script, colored by level.
- After each send, a `[CHECK]` line says whether the message was seen in the open chat. It is information only and does not change what History records.

### Sending logs
1. Open **Settings > Diagnostics** (or the live log popup) and tap **Send logs**.
2. Share the file to yourself (Telegram, WhatsApp, email, Drive) or straight into an issue.
3. Tap **Report a bug**: a GitHub issue form opens with your app version, Android version and phone already filled in. Drag the log file into it.

The report contains device and build details, a summary of your settings, recorded crashes, the app log (including earlier sessions and background runs) and this app's logcat.

> [!IMPORTANT]
> The log file **never** contains your TikTok login, cookies or session tokens. It **does** contain the usernames of the chats you message, so check it before posting it publicly.

---

## ⚙️ Settings Screen

- **TikTok session card:** **Log in to TikTok**, **Verify** the session, **Log out**, and the name shown for your account.
- **Automation:** **Background automation** on or off, an interval in hours or **Send at a fixed time** (your phone's local time, with a warning after 9:00 PM).
- **Messages:** **Random messages** on or off and **Edit messages** (the message editor).
- **Chat order:** Mixed, Friends first or Groups first.
- **Skip chats that can't be found:** keep going when a chat is missing instead of stopping the run.
- **Send early when the battery is low:** one run before the phone dies if today's messages are still due.
- **Reliability:** shortcuts to Battery optimization, Exact alarms and Notifications, each with its current state.
- **Appearance > Colors:** System (Dynamic) or one of nine basic colors.
- **Diagnostics:** the live log, Send logs and Report a bug.
- **About:** version, update check, source code and the original app.

---

## 📲 Installation Guide

### Option A: Download the APK (recommended)
1. Open the [latest release](https://github.com/sxvuj/tiktok-streak-saver-rs/releases/latest).
2. Download `StreakSaver-RS-vX.Y.Z.apk`.
3. Allow installs from your browser or file manager when Android asks, then open the APK.

> [!TIP]
> Every release also has a `.sha256` file. Check that the download is complete and unaltered:
> ```text
> sha256sum -c StreakSaver-RS-vX.Y.Z.apk.sha256
> ```

### Option B: Install with adb
```bash
adb install -r StreakSaver-RS-vX.Y.Z.apk
```

### Option C: Build it yourself
See [Building & Releasing](#%EF%B8%8F-building--releasing). Pull requests and branch builds also produce a test APK under **Actions > Android Build and Release > Artifacts**.

**Updates:** the app checks this repository's latest release on Today and in **Settings > About > Check**. A newer release shows a banner that opens the release page; install the new APK over the old one. This works because every release is signed with the same permanent key.

---

## 🔄 Moving From the Original App

1. In the original Streak Saver, export your friends list.
2. In Streak Saver RS, open **Friends > ⋮ > Import list** and pick the file.
3. The importer accepts different key casing, wrapped lists and dates with or without a time zone, and reports how many chats were added, already there or unreadable.

If a file is rejected, please [open an issue](https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new?template=bug_report.yml) with a sample (remove the usernames first).

---

## 🧠 How It Works

```text
Alarm fires (or you tap Run now)
   -> AlarmReceiver starts StreakService (foreground, with a progress notification)
   -> checks the network and the TikTok session (problems are logged in History)
   -> RustCore RunSession plans the run: enabled chats, skipping anyone messaged recently
   -> a headless WebView loads tiktok.com/messages
      (some accounts land on the Business Suite inbox instead, see above)
   -> for each chat: inject the page script, report the result back to RunSession
      (retries, counters and the three-strikes rule are handled in Rust)
   -> after the last message, TikTok stays open 15 more seconds so the upload can finish
   -> RunSession writes the history entry
   -> the next alarm is always armed (interval, fixed time, or a 1 hour retry after errors)
```

A chat is skipped only when the message it already has lasts until the next regular run. The run asks "if I skip this chat now, will the next scheduled run still reach it inside the streak window?", using the real time of the next scheduled run and the time between regular runs (the interval, or a day for a fixed time), with 30 minutes of slack. So a manual run in the evening never makes the early-morning run skip a chat (that used to leave it almost 34 hours without a message), while an hourly retry still skips chats that the regular run just sent. It is measured in elapsed time, not calendar days. The Today gauge does count calendar days, so after midnight a chat can have no message "today" and still not be due. Today and the notification of a run that finds nothing to send then name the run it goes out in, worked out with this same rule.

---

## 📁 Project Structure

```text
tiktok-streak-saver-rs/
├── crates/
│   ├── streak-saver-core/      # Pure Rust engine: models, message deck, scheduler, run session,
│   │                           # page scripts, storage, update check (no unsafe, no unwrap)
│   ├── streak-saver-jni/       # JNI cdylib libstreak_saver_jni.so, 16 KB page aligned
│   └── streak-saver-cli/       # Desktop CLI: friends, next run, simulate a run, stats, parity replay
├── android/app/src/main/java/com/sxvuj/streaksaver/
│   ├── ui/                     # Compose screens, AppModel, motion, glass, popups, live log
│   ├── data/                   # StreakRepo, models, DebugLog, update checker
│   ├── service/                # StreakService (runs), Scheduler (alarms), notifications
│   └── receiver/               # Alarm, boot and low battery receivers
├── scripts/
│   ├── js-test/                # Page script tests on a fake TikTok page (Node)
│   ├── screenshots/            # Emulator screenshots with demo data, used by CI
│   ├── release-notes.sh        # Builds the GitHub Release text from CHANGELOG.md
│   ├── smoke-test.sh           # Emulator smoke test: install, open every tab, check for crashes
│   ├── make-keystore.sh        # Creates the release signing key and prints the secrets to set
│   └── make-fonts.py           # Builds the rounded Google Sans Flex instances
├── rust-anything/              # Migration plan and recorded behavior cases for parity checks
├── docs/                       # Icon, showcase image and screenshots for this README, plus the
│                               # GitHub Pages website (index.html and assets/, served from /docs)
├── .github/
│   ├── workflows/android-release.yml  # CI: checks, native build, signed APK, smoke test,
│   │                                  # screenshots, GitHub Release
│   └── ISSUE_TEMPLATE/         # Bug report form (filled in by the app's Report a bug button)
├── CHANGELOG.md
└── LICENSE
```

---

## 🛠️ Building & Releasing

### 1. Rust checks
```bash
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
cargo run -p streak-saver-cli -- parity-verify --cases rust-anything/cases.jsonl
```

### 2. Native libraries for Android
```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk

RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" cargo ndk \
  -t arm64-v8a -t armeabi-v7a -t x86_64 \
  -o android/app/src/main/jniLibs \
  build --release -p streak-saver-jni
```

### 3. Release APK
You need JDK 17, the Android SDK (API 35) and Gradle 8.9. Without a signing key the APK is unsigned and Android will not install it.
```bash
export KEYSTORE_PATH=/absolute/path/to/release.jks
export KEYSTORE_PASSWORD=...
export KEY_ALIAS=streaksaver
export KEY_PASSWORD=...

cd android
gradle assembleRelease   # output: android/app/build/outputs/apk/release/
```

### 4. Screenshots
CI does this on every pull request (job **screenshots**, artifact **screenshots**). Locally, with an emulator running:
```bash
cd android && gradle assembleDebug && cd ..
scripts/screenshots/take-screenshots.sh android/app/build/outputs/apk/debug/app-debug.apk
```
The script loads made-up demo data with `adb shell run-as` and turns on a screenshot mode that only debug builds have, then captures every screen in light and dark. To refresh this README, copy the PNGs into `docs/screenshots/` and rebuild the banner:
```bash
cp screenshots/*.png docs/screenshots/
python3 scripts/screenshots/make-showcase.py .
```

### 5. CLI
```bash
cargo run -p streak-saver-cli -- --help
cargo run -p streak-saver-cli -- --data-dir ./data add-friend --id 1 --username someone
cargo run -p streak-saver-cli -- --data-dir ./data next-run
```

### 6. Publishing a release (maintainers)
Releases are built by GitHub Actions, never by hand.

1. **One time:** run `./scripts/make-keystore.sh` and add the four secrets it prints (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) under **Settings > Secrets and variables > Actions**. Back up the keystore; a lost key means users can no longer update.
2. Bump `versionName` and `versionCode` in `android/app/build.gradle.kts` and `version` in the root `Cargo.toml`. CI fails if they disagree.
3. Add a `## [X.Y.Z] - date` section to `CHANGELOG.md`: a one line summary, then `### Added`, `### Changed` and `### Fixed` lists. `scripts/release-notes.sh` turns it into the release text, in the style of the PixelBoard releases, and adds the Downloads table and Requirements.
4. Merge to `main`, then tag and push:
```bash
git tag vX.Y.Z
git push origin vX.Y.Z
```

> [!TIP]
> Creating the release on the GitHub website works too: choose **Create a new tag** `vX.Y.Z` on `main` *after* the version bump is merged. If a release ended up without an APK, open **Actions > Android Build and Release > Run workflow**, pick `main` and type the tag in *release_tag*.

Tag builds refuse to run without the signing secrets. Branch and pull request builds use the same key when the secrets exist and a throwaway key otherwise; never hand out a throwaway-key APK as a release.

---

## 📋 Compatibility Matrix

| Property | Details |
| :--- | :--- |
| **Android version** | 7.0 (API 24) or newer, target API 35 |
| **Architectures** | `arm64-v8a`, `armeabi-v7a`, `x86_64` |
| **Root** | Not required |
| **App id** | `com.sxvuj.streaksaver` (installs next to the original app) |
| **Permissions** | Internet, network state, notifications, foreground service (data sync), wake lock, exact alarms, boot completed |
| **Page size** | 16 KB aligned native libraries (Android 15 and 16 ready) |
| **TikTok** | Web app at tiktok.com/messages, signed in once in the app. [Business Suite inbox](#-business-suite-inbox) not confirmed |
| **Tested on** | Android emulator API 34 in CI; real phones up to Android 16 |

### Differences from the original app

| | Original (Jon2G) | Streak Saver RS |
| :--- | :--- | :--- |
| **Language** | C# on .NET MAUI | Rust core with a Kotlin and Compose shell |
| **App id** | `com.jon2g.tiktokstreaksaver` | `com.sxvuj.streaksaver` |
| **App name** | Streak Saver | Streak Saver RS |
| **Version** | 2.3.0 | started at 1.0.0 (now 1.6.3) |
| **Platforms** | Android, experimental iOS | Android |
| **Update source** | Jon2G releases | this repository's releases |

---

## 🛡️ Play Protect

<details>
<summary><b>"Harmful app blocked" on install: what is known</b></summary>
<br>

Version 1.0.0 was blocked by Google Play Protect on at least one phone ("Harmful app blocked"), while a build from CI was not. Play Protect does not say why, and this project cannot reproduce it, so what follows is what is known and what is only a guess.

**What it is not.** The signature of the release APK is valid (`apksigner verify` passes in CI). A broken signature produces "App not installed" or a parse error, not "Harmful app blocked". Google describes "Harmful App Blocked" as a classification: the app was identified as a Potentially Harmful Application, based on Google's scanning, behavior and reputation signals.

**Why the release and the CI build differed.** For v1.1.1 both builds came from the same commit, so code and manifest were the same. The CI build that installed fine was signed with a throwaway key; the release was signed with the permanent key (certificate SHA-256 `8D4536A2...CBC5EF2`). The signing certificate is the one known difference (the delivery path and the time of the scan are the others). Google does not say whether certificates are a signal, so this is an observation, not an explanation.

**How to tell.** Pull request builds that use the repository secrets are signed with the permanent key, so installing one is a direct test. If it is blocked too, the certificate is the problem and a new key is worth trying. If not, the cause was specific to that one file.

**Hygiene since 1.2.0.** `USE_EXACT_ALARM` (reserved for alarm and calendar apps) was removed; the app asks for `SCHEDULE_EXACT_ALARM` only. Releases are signed with the v2 and v3 schemes, and the encrypted dependency-metadata block is no longer embedded. None of this is a guaranteed fix: the app still needs a foreground service, a boot receiver and a WebView with JavaScript.

**If it still happens:**
1. Compare the APK with the `.sha256` file on the release page.
2. Tap "More details" on the warning, then "Install anyway".
3. Appeal to Google at [support.google.com/googleplay/android-developer/contact/protectappeals](https://support.google.com/googleplay/android-developer/contact/protectappeals) with the package name `com.sxvuj.streaksaver`, the version and the signing certificate SHA-256 from the build job summary.
4. [Open an issue](https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new?template=bug_report.yml) with your Android version and the exact wording of the warning.

**A separate mechanism in Indonesia.** Since 30 September 2026 Google's Android developer verification applies to users in Indonesia, Brazil, Singapore and Thailand: on certified devices, apps from unregistered developers can only be installed through adb or an advanced flow. That is a different block with a different message. See the [Android developer verification announcement](https://android-developers.googleblog.com/2026/06/android-developer-verification.html).

</details>

---

## 👤 Developer & Maintainer

**sxvuj**
- GitHub: [@sxvuj](https://github.com/sxvuj)
- Repository: [sxvuj/tiktok-streak-saver-rs](https://github.com/sxvuj/tiktok-streak-saver-rs)
- Bugs and ideas: [Issues](https://github.com/sxvuj/tiktok-streak-saver-rs/issues)

---

## 🙏 Acknowledgements & Credits

- **[Jon2G/TiktokStreakSaver](https://github.com/Jon2G/TiktokStreakSaver):** the original app this project is based on, including the TikTok automation scripts and the behavior the Rust core reproduces.
- **[eulfn/streak-tiktok](https://github.com/eulfn/streak-tiktok):** the multi-page redesign and stability work the upstream app builds on.
- **[RusdiEneri](https://github.com/RusdiEneri/TiktokStreakSaver):** the login guard and inbox viewport fixes ported upstream.
- **[erkamyaman/rust-anything](https://github.com/erkamyaman/rust-anything):** the parity-first Android JNI profile used to structure the port.
- **[Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex):** the typeface, used under the SIL Open Font License 1.1 (see `licenses/GoogleSansFlex-OFL.txt`). The visual design follows the Fitbit (Google Health) app; no assets from it are included.
- **[AZenith](https://github.com/Liliya2727/AZenith) (by Zexshia):** the floating, separated glass bottom bar and the frosted look are inspired by its interface, and the press, text, icon, list and screen transitions are adapted from its Apache 2.0 licensed source (see `licenses/AZenith-Apache-2.0.txt`).
- **[Specter](https://github.com/dpejoh/specter) (by dpejoh):** inspiration for the Material 3 Expressive and frosted glass blend. Thank you both.
- **[Akshayykadam/PixelBoard](https://github.com/Akshayykadam/PixelBoard):** the README layout this page follows.

---

## ⚖️ Legal Disclaimer

> [!CAUTION]
> Streak Saver RS automates your own TikTok account. Read this before using it.

1. **Educational project.** This app is provided for educational purposes, as is, without warranty of any kind.
2. **Not affiliated.** It is not affiliated with, endorsed by or connected to TikTok, ByteDance or Google.
3. **Terms of Service.** Automating an account may break TikTok's Terms of Service and can lead to restrictions. Use it responsibly and at your own risk.
4. **No liability.** The authors are not responsible for any action taken against your account or for lost streaks.
5. **Your data stays yours.** The app has no analytics, ads or servers of its own. It talks only to TikTok (through its WebView) and to GitHub (for the update check).
6. **License.** Released under the [MIT License](LICENSE). The original work is copyright (c) 2024 jon2g and the Rust rewrite is copyright (c) 2026 sxvuj.

---

<div align="center">
<sub>Made with 🦀 Rust and 💙 Jetpack Compose · If it saved a streak, a ⭐ helps others find it.</sub>
</div>
