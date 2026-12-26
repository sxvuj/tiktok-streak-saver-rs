# Install Streak Saver RS

This page shows you how to install the app, check the download, update it, and move your list
from the original app.

## Requirements

| Item | Requirement |
| :--- | :--- |
| Android version | 7.0 (API level 24) or later |
| Architecture | `arm64-v8a`, `armeabi-v7a`, or `x86_64` |
| Root access | Not required |
| Account | A TikTok account that you sign in to inside the app |

The app asks for these permissions: internet, network state, notifications, foreground service
(data sync), wake lock, exact alarms, and start at boot.

## Install the APK

1. Open the [latest release](https://github.com/sxvuj/tiktok-streak-saver-rs/releases/latest).
2. Download the file named `StreakSaver-RS-vX.Y.Z.apk`.
3. Open the file. If Android asks, allow installs from your browser or file manager.

To install from a computer instead, run the following command:

```bash
adb install -r StreakSaver-RS-vX.Y.Z.apk
```

Replace `X.Y.Z` with the version that you downloaded.

## Check the download

Each release includes a `.sha256` file. To check that your download is complete and unaltered,
put both files in one folder, and run the following command:

```bash
sha256sum -c StreakSaver-RS-vX.Y.Z.apk.sha256
```

## Update the app

The app checks the latest release on **Today** and in **Settings > About > Check**. To update,
install the new APK over the old one. Your friends, messages, and settings are kept, because every
release is signed with the same key.

## Move from the original app

The app ID is `com.sxvuj.streaksaver`, so you can keep the original app installed.

1. In the original Streak Saver app, export your friends list.
2. In Streak Saver RS, open **Friends**, and tap the **More** menu.
3. Tap **Import list**, and select the file.

The app shows how many chats were added, already in the list, or unreadable.

| | Original by Jon2G | Streak Saver RS |
| :--- | :--- | :--- |
| Language | C# on .NET MAUI | Rust and Kotlin |
| App ID | `com.jon2g.tiktokstreaksaver` | `com.sxvuj.streaksaver` |
| Platforms | Android, experimental iOS | Android |
| Updates from | Jon2G releases | This repository's releases |

## Developer verification in Indonesia

Android developer verification is a check that Android runs when you install an app. Since
September 30, 2026, it applies in Brazil, Indonesia, Singapore, and Thailand. On certified devices, apps from
unregistered developers can be installed only with `adb` or through an advanced flow. For details,
see the
[announcement](https://android-developers.googleblog.com/2026/06/android-developer-verification.html).
