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

This runs a clean `assembleRelease`, copies the APK to `dist/greenlight-v1.0.0.apk` and writes its SHA-256 to `dist/SHA256SUMS`. The release is signed with the Android debug key; no store key and no API key is in the repo. To check a download: `shasum -a 256 -c dist/SHA256SUMS`. The SHA-256 changes if the build environment changes, so compare an APK you build to the released one only on the same tagged commit and toolchain.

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
5. Open **AI review**. Without a Worker the panel says offline; with one you get cards. Press **Keep** on a card, then **Stamp** the asset. A GitHub issue body is produced.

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

Claude (Anthropic) models wrote and reviewed the code through Claude Code; the in-app review cards call a Claude model through the Worker. Text-model critics from other vendors (Ergo, Kimi) scored mock entries during development.
