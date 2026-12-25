<div align="center">
  <img src="docs/icon.png" alt="" width="96">
  <h1>Streak Saver RS</h1>
  <p>Keep your TikTok streaks going with scheduled messages from your Android phone.</p>
  <p>
    <a href="https://github.com/sxvuj/tiktok-streak-saver-rs/releases/latest"><img src="docs/images/button-download.png" alt="Download the APK" height="40"></a>
    &nbsp;
    <a href="https://sxvuj.github.io/tiktok-streak-saver-rs/"><img src="docs/images/button-website.png" alt="Visit the website" height="40"></a>
  </p>
  <p><strong>English</strong> | <a href="README.id.md">Bahasa Indonesia</a></p>
</div>

![The Today screen on a phone, surrounded by cards for the daily send time, the friends list, and run history](docs/images/promo.png)

Streak Saver RS sends a short message to the friends and group chats that you choose.
You sign in to TikTok once inside the app. After that, the app runs on your schedule, even when
your phone is in your pocket.

> [!NOTE]
> This is not an official TikTok or Google product. Automating a TikTok account might break
> TikTok's Terms of Service. Use the app at your own risk.

## Features

- **Scheduled runs:** Send every 1 to 23 hours, or once a day at a time that you choose.
- **Friends and groups:** Turn each chat on or off, and import or export your list.
- **Your messages:** Send one message, or pick from an editable list of 49 built-in phrases.
- **Run history:** See what was sent, what failed, and why. Retry only the failed chats.
- **Private by design:** The app has no ads, no analytics, and no developer server.
- **Material 3 interface:** Use dynamic color, light theme, or dark theme.

To see every screen, visit the [website](https://sxvuj.github.io/tiktok-streak-saver-rs/#screens).

## Get started

You need a phone with Android 7.0 (API level 24) or later and a TikTok account. Root access
isn't required.

1. [Download and install the APK](guides/install.md).
2. In **Settings**, tap **Log in to TikTok**, and sign in.
3. In **Friends**, tap **Add friend** or **Add group**. Enter the exact username or group name.
4. In **Settings > Automation**, turn on **Background automation**, and choose a schedule.
5. In **Today**, tap **Run now** to check that everything works.

For every setting and screen, see [Use the app](guides/use.md).

## Before you rely on it

- **"Sent" isn't a delivery receipt.** It means that TikTok's web page showed the message as
  sent. For a streak that matters to you, check the chat in TikTok.
- **TikTok can change its website at any time.** Sending might fail until the app is updated.
  **History** shows the step that failed.
- **Battery savers can stop background runs.** In **Settings > Reliability**, allow all three
  items.
- **Business Suite inbox support isn't confirmed.** For details, see
  [Business Suite inbox](guides/use.md#business-suite-inbox).

## Build from source

The app has a Rust core and a Kotlin user interface that uses Jetpack Compose. To run the Rust
checks, use the following commands:

```bash
git clone https://github.com/sxvuj/tiktok-streak-saver-rs.git
cd tiktok-streak-saver-rs
cargo test --workspace
```

To build the APK, see [Build and release](guides/build.md).

## Contribute

Contributions are welcome. Read the [contributing guide](CONTRIBUTING.md) and the
[code of conduct](CODE_OF_CONDUCT.md) before you open a pull request.

## Get help

- To report a problem, [open an issue](https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new?template=bug_report.yml).
  Attach the file from **Settings > Diagnostics > Send logs**.
- To report a security problem, see the [security policy](SECURITY.md).
- To see what changed in each version, read the [changelog](CHANGELOG.md).

## License

Streak Saver RS is available under the [MIT License](LICENSE). It's derived from
[Jon2G/TiktokStreakSaver](https://github.com/Jon2G/TiktokStreakSaver), a .NET MAUI app under the
same license.

## Acknowledgments

- [Jon2G/TiktokStreakSaver](https://github.com/Jon2G/TiktokStreakSaver): the original app,
  including the TikTok automation scripts and the behavior that the Rust core reproduces.
- [eulfn/streak-tiktok](https://github.com/eulfn/streak-tiktok): the multi-page redesign and
  stability work that the original app builds on.
- [RusdiEneri](https://github.com/RusdiEneri/TiktokStreakSaver): the login guard and inbox
  viewport fixes that were ported upstream.
- [erkamyaman/rust-anything](https://github.com/erkamyaman/rust-anything): the parity-first
  Android JNI profile that structures the port.
- [AZenith](https://github.com/Liliya2727/AZenith) by Zexshia: the floating bottom bar and
  frosted look are inspired by it, and the transitions are adapted from its source under the
  [Apache License 2.0](licenses/AZenith-Apache-2.0.txt).
- [Specter](https://github.com/dpejoh/specter) by dpejoh: inspiration for the blend of
  Material 3 Expressive and frosted glass.
- [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex): the typeface, under
  the [SIL Open Font License 1.1](licenses/GoogleSansFlex-OFL.txt).

TikTok is a trademark of ByteDance Ltd. Android and Google are trademarks of Google LLC.
