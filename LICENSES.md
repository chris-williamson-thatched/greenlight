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
