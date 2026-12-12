# Bundled 3D models: licences (build kind: SELL)

The app ships four demo models in `app/src/main/assets/gallery/`. All four are CC0-1.0 (public domain dedication), so they are allowed in a product we sell. CC0 does not require credit; the gallery still shows "CC0 · <author>" for each model.

Upstream LICENSE files are copied verbatim into `../evidence/M3/licenses/` (first three) and `../evidence/M4/licenses/` (FilterBottle). Upstream metadata files (README, metadata.json) are CC-BY-4.0 and are not shipped. All upstream licences exclude logos and trademarks.

## AntiqueCamera.glb
- Model: Antique Camera
- Source: https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/AntiqueCamera
- Author / credit: Maximillan Kamps / UX3D
- Licence: CC0-1.0
- Our edits: none (shipped as downloaded).
- Note: upstream lists a UX3D trademark notice. The UX3D name appears only as an author credit, never as our branding.

## Lantern.glb
- Model: Lantern
- Source: https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/Lantern
- Author / credit: sbtron / Microsoft
- Licence: CC0-1.0
- Our edits: none (shipped as downloaded).

## SheenChair.glb
- Model: Sheen Chair
- Source: https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/SheenChair
- Author / credit: Eric Chadwick / Wayfair
- Licence: CC0-1.0
- Our edits: none (shipped as downloaded).

## FilterBottle.glb
- Model: Filter bottle (review demo), made by us from the Khronos "Water Bottle" sample
- Source: https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/WaterBottle (GLB: `glTF-Binary/WaterBottle.glb`)
- Author / credit: Microsoft (base Water Bottle, (c) 2017, Public); internal parts and edits by Thatched
- Licence: CC0-1.0 (base). Our edits are also released as CC0-1.0.
- Our edits: moved the origin to the bottom centre; renamed the shell node `Bottle_Shell`; added three internal parts (`Pump_Base`, `Filter_Core`, `Mount_Bracket`) with their own plain materials; textures reduced from 2048 px to 1024 px; licence written into the GLB `asset.copyright` and `asset.extras`. `Mount_Bracket` deliberately runs 10 mm into `Filter_Core` (a planted review defect for the section tool demo).
- Rebuild: `tools/make-defect-asset.sh` (details in `../evidence/M4/defect-asset.md`).

## diff-v1.glb (fixture and bundled asset)
- Model: Filter bottle, revision 1 (M6 revision-diff demo); byte-identical glTF content to `FilterBottle.glb`
- Source / author: as `FilterBottle.glb` above (Microsoft base, edits by Thatched)
- Licence: CC0-1.0. Our edits are also released as CC0-1.0.
- Ships in: `core/testing/fixtures/diff-v1.glb`, `app/src/main/assets/gallery/diff-v1.glb`
- Rebuild: `python3 -I tools/make-diff-fixtures.py app/src/main/assets/gallery/FilterBottle.glb core/testing/fixtures`

## diff-v2.glb (fixture and bundled asset)
- Model: Filter bottle, revision 2 (M6 revision-diff demo), derived from `diff-v1.glb`
- Source / author: as `FilterBottle.glb` above (Microsoft base, edits by Thatched)
- Licence: CC0-1.0. Our edits are also released as CC0-1.0.
- Our edits (glTF node edits only, no new mesh data): `Bottle_Shell` scaled 1.1; `Pump_Base` moved 4 cm down; added `Cap_Ring`, `Side_Clip`, `Drip_Tray` (new nodes reusing the existing meshes); `Mount_Bracket` removed from the scene.
- Ships in: `core/testing/fixtures/diff-v2.glb`, `app/src/main/assets/gallery/diff-v2.glb`
- Rebuild: same command as `diff-v1.glb`

# Code dependencies and other assets (checked against the Gradle and Worker files, 2026-12-09)

No GPL, AGPL or non-commercial licence is used. Versions are in `gradle/libs.versions.toml`, `app/build.gradle.kts`, `core/data/build.gradle.kts` and `worker/package.json`.

| Dependency | Version | Licence | Ships in APK |
|---|---|---|---|
| Greenlight source | 1.0.0 | MIT (`LICENSE`) | yes |
| PICO Spatial SDK (`com.pico.spatial.*`, BOM) | 6.3.4 | PICO's own SDK terms for apps on its platform; the exact licence text is not published in the SDK docs and is unconfirmed (see Open items) | yes |
| AndroidX (core-ktx, appcompat, annotation, Room, DataStore, Compose tooling) | see toml | Apache-2.0 | yes |
| Koin (`io.insert-koin`) | 4.0.4 | Apache-2.0 | yes |
| kotlinx-coroutines, kotlinx-serialization | 1.8.1, 1.7.3 | Apache-2.0 | yes |
| Kotlin standard library | 2.1.20 | Apache-2.0 | yes |
| Vosk (`vosk-android` 0.3.47; desktop jar 0.3.38 for tests only) | see left | Apache-2.0 | yes (android) |
| JNA (`net.java.dev.jna`) | 5.13.0 | dual LGPL-2.1-or-later / Apache-2.0; we use it under Apache-2.0 | yes |
| JUnit 4, AndroidX test, Espresso | 4.13.2, 1.3.0, 3.7.0 | EPL-1.0 (JUnit), Apache-2.0 (others) | no (tests only) |
| ktlint plugin, detekt, Kover (build tools) | 12.2.0, 1.23.8, 0.9.1 | MIT, Apache-2.0, Apache-2.0 | no (build only) |
| Gradle wrapper | 8.13 | Apache-2.0 | no |
| Worker: zod | 4.6.7 | MIT | no (Worker only) |
| Worker: wrangler, workers-types | 4.171.1, 5.20261207.1 | MIT/Apache-2.0 dual (wrangler), Apache-2.0 / MIT | no (Worker only) |
| Worker: TypeScript | 5.6.3 | Apache-2.0 | no (Worker only) |
| Vosk small English model (`vosk-model-small-en-us-0.15`) | 0.15 | Apache-2.0 | no: not bundled in the APK; tests read it from `../voskdl` |

## Other assets
- App icons and `box.usdz` (`app/src/main/res/drawable/icon_3d_*`, `mipmap-xxxhdpi/ic_spatial_launcher.png`, `assets/box.usdz`): they came with the PICO Spatial project template (the earliest commit of `box.usdz` is the kill-test spike). Their licence is unconfirmed (see Open items).
- Test audio `core/data/src/test/resources/note-bracket.wav`: recorded by us, test only, not shipped.

## Open items before a public release
- PICO SDK terms and the template assets above: confirm the licence from the PICO developer portal or the PICO-Spatial-SDK-Samples repository, or replace the template icons and `box.usdz` with our own. Not confirmed from public docs.
