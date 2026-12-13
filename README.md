# Greenlight

Greenlight is a **3D review tool for PICO headsets, not a model viewer**. You load a 3D asset and review it in space:

- **Explode** the model into its parts and **slice** it with a section plane.
- **Measure** between points, and attach voice or typed notes to a part.
- **AI review cards**: a Claude model proposes findings (for example, two parts that clash). Nothing counts until a human presses **Keep**.
- **Stamp** the asset *Greenlit* or *Not greenlit*. The verdict and the kept findings export as a **GitHub issue** through a small Worker.

Built for the "Build with AI" PICO contest. App id `ai.thatched.greenlight`, version 1.0.0.

- Demo film: TODO (link added when the film is public)
- Tagged release: TODO (link and tag added at publish time)

## Versions (read from the build files)

| Part | Version | Where |
|---|---|---|
| PICO Spatial SDK (BOM) | 6.3.4 | `gradle/libs.versions.toml` (`spatialBom`) |
| PICO emulator / OS image | 6.3.0 (AVD `greenlight63`) | `PLAN.md` |
| Gradle | 8.13 (wrapper) | `gradle/wrapper/gradle-wrapper.properties` |
| Android Gradle Plugin | 8.13.2 | `gradle/libs.versions.toml` |
| Kotlin | 2.1.20 | `gradle/libs.versions.toml` |
| JDK | 17 or newer; built with 21 (Kotlin/Java target 11) | `app/build.gradle.kts` |
| Android SDK | compileSdk 35, minSdk 35, targetSdk 35; build-tools 35.0.0 | `app/build.gradle.kts` |
| ABI | arm64-v8a only | `app/build.gradle.kts` |

The PICO SDK artifacts come from the public Maven repository `artifact.bytedance.com/repository/Volcengine` (set in `settings.gradle.kts`), so the build needs network access the first time.

## Build (one command)

1. Install JDK 17+ and the Android SDK (platform 35, build-tools 35.0.0).
2. Point Gradle at the SDK: `export ANDROID_HOME=<path to Android SDK>` (or put `sdk.dir=<path>` in `local.properties`).
3. Run:

```sh
./scripts/release.sh
```

This runs a clean `assembleRelease`, copies the APK to `dist/greenlight-v1.0.0.apk` and writes its SHA-256 to `dist/SHA256SUMS`. The release is signed with the Android debug key; no store key and no API key is in the repo. To check a download: `shasum -a 256 -c dist/SHA256SUMS`. The build is reproducible: the git commit id is left out of the APK (`vcsInfo.include = false`), so a fresh clone built with the same toolchain gives the same SHA-256 (checked: fresh clone -> `./scripts/release.sh` -> `shasum -a 256 -c dist/SHA256SUMS` OK). A different JDK or build-tools version can change the bytes.

Debug build instead: `./gradlew :app:assembleDebug` (output `app/build/outputs/apk/debug/`).

## Install on the PICO emulator

Start the PICO emulator (AVD with the 6.3.0 image), then:

```sh
adb -s emulator-5554 install -r dist/greenlight-v1.0.0.apk
adb -s emulator-5554 shell monkey -p ai.thatched.greenlight 1
```

## First-run smoke test

1. Launch the app. The gallery shows four demo models (Antique Camera, Lantern, Sheen Chair, Filter Bottle). They are bundled in the APK, so nothing is downloaded.
2. Open **Filter Bottle**. The model appears in the portal and the control window shows the Part row.
3. Move the **Explode** slider: the parts separate.
4. Turn on the **section** tool: a plane cuts the model, and the bracket running into the filter core shows as a planted defect.
5. Open **AI review** and press **Run AI review**. With no Worker set up the app runs in offline mode: it shows recorded Claude replies bundled in `assets/ai-review/` and marks them as recorded. Press **Keep** on the *Mount bracket* card.
6. Press and hold **Hold to greenlight**, then **Confirm**. The verdict reads *Greenlit*.
7. Press **Export 1 issue**. Offline, the issue is saved as Markdown to `/sdcard/Android/data/ai.thatched.greenlight/files/exports/FilterBottle.md`; check with `adb shell ls` on that folder.

The same steps can be scripted on the emulator with `pico-cli interact` (every button carries an accessibility label).

## Screenshots

| | |
|---|---|
| ![Shared Space: review window beside the model on the floor](docs/screenshots/01-shared-space.jpg) | ![Section cut: hidden bracket before and after the fix](docs/screenshots/04-hidden-bracket-before-after.jpg) |
| ![Greenlit and exported](docs/screenshots/06-greenlit-export.jpg) | ![Settings opened in front, Greenlight live behind it](docs/screenshots/07-second-app-beside.jpg) |

## Spatial layout

Greenlight uses the two PICO Shared Space containers for what each does best: the part lives in a 3D **Stage**, the review controls live in a 2D **Window**. Nothing is full-screen, so other apps share the space with it.

| Container | What it holds | Where it opens (from the user's head) | Why there |
|---|---|---|---|
| Stage (3D) | The model at true scale (1 model unit = 1 m), its parts, the section plane, measure points | about 1.7 m away, 0.85 m left of centre (~30 degrees), base at 0.95 m (`MODEL_POS`) | Far enough to see a 1 m chair whole, off-axis so it never sits behind the Window |
| Window (2D) | Dashboard: model picker, part list, section and explode sliders, AI findings, verdict, export | about 0.86 m ahead, centre at 1.62 m, eye height (`PANEL_POS`) | Inside the comfortable reading range (0.75-1.5 m) and within about 15 degrees of straight ahead |
| Section and explode handles | Two small 3D handles you can drag directly | 0.9 m ahead at 1.2 m, 0.32 m each side (`PORTAL_POS`) | Within arm's reach, below the text so they never cover it |

**First run and focus.** Before a model is open, the findings column shows one short line: *Open a model, then run AI review*. Opening a model places it in the Stage; the part list says *tap a part to pick it* and the measure row says *Click two points to measure*, so each tool explains itself where it is used. The picked part glows in the lime highlight colour (gently pulsing) in the Stage and named in the Part row of the Window, so focus is always visible in both places.

**Input.** Every action works with the PICO pointer: controller ray and trigger, or hand ray and pinch, which the system delivers as the same pointer events (tested on the emulator with the controller ray; hand input is untested until we have a headset). Parts, handles and buttons react to the pointer hover and tap; sliders in the Window give the same result as dragging the 3D handles. Every button also carries an accessibility label, which is how `pico-cli interact` drives the app on the emulator.

**Move, resize, second app.** The Window has a grab bar at the top (move) and a corner handle (resize). The app keeps the new size and place (`PanelLayout`) and logs `WINDOW_MOVE_END` and `WINDOW_RESIZE_END`. Opening another app (for example Settings) opens it in front of the Window in the same Shared Space (move either one to see both); Greenlight stays live behind it, and on return the Stage and the Window are where they were.

## Troubleshooting

- `INSTALL_FAILED_UPDATE_INCOMPATIBLE`: an older build with another signature is installed. Run `adb uninstall ai.thatched.greenlight` and install again.
- The model does not appear: wait for the gallery chip to show *ready* (first load takes a few seconds on the emulator), then tap it again.
- AI review says offline: expected without a Worker; recorded replies are used. For live replies, set up the Worker below.
- Gradle says the SDK is missing: set `sdk.dir` in `local.properties` or export `ANDROID_HOME`.
- The SHA-256 differs from `dist/SHA256SUMS` on another machine: the release is signed with the local Android debug key (`~/.android/debug.keystore`), which is different on every machine, so only the signature block changes. Compare contents with `unzip -lv` (CRC column) and the certificate with `apksigner verify --print-certs`.

## AI Worker (bring your own key)

The AI review and the GitHub export go through a Cloudflare Worker in `worker/`. The app never holds a key. The Worker holds `ANTHROPIC_API_KEY` and `GITHUB_TOKEN` as secrets.

- Copy `worker/.dev.vars.example` to `worker/.dev.vars` (git-ignored) and put your own key in it. The example file only holds fake values and local stub URLs.
- Local run with stubs (no network, no key): see `worker/README.md`.
- The debug build reaches a local Worker at `http://10.0.2.2:8787` (emulator host alias; the debug manifest allows plain http). A release build needs an `https` Worker URL, so the AI and export features need a deployed Worker. Deploying is up to you: `wrangler secret put ANTHROPIC_API_KEY`.

## Tests

```sh
./gradlew test            # unit tests
cd worker && npm install && npx tsc --noEmit
```

The voice-note test needs the Vosk small English model unpacked at `../voskdl/vosk-model-small-en-us-0.15` and is skipped when it is missing.

## Licences

Code: MIT (`LICENSE`). Bundled models and every dependency: `LICENSES.md`.

## How AI agents built it

See `agent-logs/README.md`.

## AI tools used

- Claude Code (Anthropic) running Claude Opus and Claude Sonnet models wrote, tested and reviewed the code, tests and docs; a separate Claude judge agent checked each milestone.
- PICO CLI (`pico-cli`) installed, launched and drove the app on the emulator for tests, screenshots and the film capture.
- The in-app review cards call Claude Opus 5.5 (`claude-opus-5-5`) through the Worker; offline mode replays recorded replies.
- Text models from other vendors (Amazon Ergo, Moonshot Kimi) scored mock entries during development; they wrote no code.
