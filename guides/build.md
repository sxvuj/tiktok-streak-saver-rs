# Build and release

This page shows you how to check the code, build the APK, update the images, and publish a
release.

## How it works

1. An alarm fires, or you tap **Run now**.
2. A foreground service checks the network and the TikTok session.
3. The Rust core plans the run: which chats are turned on and due.
4. A hidden WebView opens TikTok messages, and a page script sends each message.
5. The core records the result in the history and sets the next alarm.

A chat is skipped only when its latest message lasts until the next scheduled run. The core
measures this in elapsed time, not calendar days, with 30 minutes of slack.

## Project layout

| Path | Contents |
| :--- | :--- |
| `crates/streak-saver-core` | Rust engine: models, scheduler, run session, page scripts, storage |
| `crates/streak-saver-jni` | JNI library for Android |
| `crates/streak-saver-cli` | Desktop command-line tool for testing the core |
| `android/` | Kotlin and Jetpack Compose app |
| `scripts/` | Tests, screenshots, images, and release tools |
| `docs/` | Website, served by GitHub Pages, and images |
| `guides/` | The pages you're reading |

## Run the checks

```bash
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
cargo run -p streak-saver-cli -- parity-verify --cases rust-anything/cases.jsonl
```

## Build the APK

You need JDK 17, the Android SDK (API level 35), and Gradle 8.9.

1. Build the native libraries:

   ```bash
   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
   cargo install cargo-ndk

   RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" cargo ndk \
     -t arm64-v8a -t armeabi-v7a -t x86_64 \
     -o android/app/src/main/jniLibs \
     build --release -p streak-saver-jni
   ```

2. Set your signing key. Without a key, the APK is unsigned, and Android won't install it.

   ```bash
   export KEYSTORE_PATH=/absolute/path/to/release.jks
   export KEYSTORE_PASSWORD=YOUR_STORE_PASSWORD
   export KEY_ALIAS=streaksaver
   export KEY_PASSWORD=YOUR_KEY_PASSWORD
   ```

3. Build the APK:

   ```bash
   cd android
   gradle assembleRelease
   ```

The APK is in `android/app/build/outputs/apk/release/`.

## Use the command-line tool

```bash
cargo run -p streak-saver-cli -- --help
cargo run -p streak-saver-cli -- --data-dir ./data add-friend --id 1 --username someone
cargo run -p streak-saver-cli -- --data-dir ./data next-run
```

## Update the screenshots and images

The build workflow takes screenshots on an emulator for each pull request, with made-up demo data.
Download the `screenshots` artifact, and copy the PNG files into `docs/screenshots/`.

To rebuild the promo image, icons, and buttons, you need Python with Playwright, and Chrome or
Chromium:

```bash
python3 scripts/brand/make-icons.py
python3 scripts/brand/make-promo.py
python3 scripts/brand/make-buttons.py
python3 scripts/brand/make-web-screens.py
```

## Publish a release

These steps are for maintainers. GitHub Actions builds every release.

1. One time only: run `./scripts/make-keystore.sh`, and add the four secrets that it prints under
   **Settings > Secrets and variables > Actions**. Back up the keystore. If you lose it, users
   can't update the app.
2. Update `versionName` and `versionCode` in `android/app/build.gradle.kts`, and `version` in
   `Cargo.toml`. The build fails if the versions differ.
3. In `CHANGELOG.md`, add a section with the version and date.
4. Merge to `main`, and then push the tag:

   ```bash
   git tag vX.Y.Z
   git push origin vX.Y.Z
   ```

If a release has no APK, open **Actions > Android Build and Release**, select **Run workflow**,
and enter the tag in `release_tag`.

Tag builds fail without the signing secrets. Other builds use a temporary key when the secrets are
missing. Never publish an APK that's signed with a temporary key.
