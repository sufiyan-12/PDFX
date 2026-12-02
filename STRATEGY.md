# PDFX: ML Kit + CameraX strategy & project memory

Companion to `PLAN.md` (which tracks M1-M9 of the core app). This file covers the camera / ML track and records decisions so later sessions don't re-derive them. Work **one milestone at a time**: finish, test on device, tick the box, then start the next.

## Memory (current state, 2026-11-28)
- Done (PLAN.md M1-M4): Compose shell, SAF file layer, PdfRenderer viewer, PdfBox engine (merge/split/organize/compress/img->PDF/PDF->img/lock), ML Kit **Document Scanner** (`play-services-mlkit-document-scanner:16.0.0`).
- Stack: Kotlin 2.2.10, AGP 9.4.1, Compose BOM 2026.02.01, minSdk 26, targetSdk 37, PdfBox-Android 2.0.27.0 (Apache-2.0). Version catalog: `gradle/libs.versions.toml`.
- Layout: `engine/` (all PDF code), `files/` (SAF/cache/share), `ui/` (App, ToolScreen, ViewerScreen).
- Rules that still hold: PDF work on `Dispatchers.IO`, `PDDocument` always in `use {}`, inputs copied to cache, originals never modified, no AGPL libs, no storage-wide permissions.
- **Rule to revisit:** PLAN.md says "never request CAMERA". ML Kit's scanner needs no permission; CameraX does. Decision: request `CAMERA` **only** at the moment the user opens the custom camera (M-C1), never at startup, and keep the ML Kit scanner as the default scan path.

## Strategy
| Need | Tool | Why |
|---|---|---|
| Document scan (edges, crop, filters, multi-page) | ML Kit Document Scanner (done) | Zero permission, Google-maintained UI, outputs JPEG + PDF |
| Custom capture (ID card front/back, tall receipts, batch w/ own UI) | CameraX (`camera-core/-camera2/-lifecycle/-view`) | Full control, `ImageCapture` + `PreviewView` in `AndroidView` |
| OCR (copy text, searchable PDF) | ML Kit Text Recognition **bundled** (Latin + Devanagari) | Offline, no Play-services model download surprise; Devanagari covers Hindi |
| QR / barcode (optional) | ML Kit Barcode Scanning | Same pipeline as CameraX `ImageAnalysis` |
| Searchable PDF | PdfBox: page image + invisible text layer (render mode 3) | Keeps `engine/` as the only PDF code |

Pipeline: `capture (Scanner | CameraX) -> JPEG in cacheDir -> [OCR] -> engine.imagesToPdf(+text layer) -> share / save-as`.

## Milestones

### C1. CameraX capture screen (code done 2026-11-28, awaiting device test)
- [x] Catalog: CameraX 1.6.2 `camera-camera2, camera-lifecycle, camera-view` (core comes transitively).
- [x] `ui/CameraScreen.kt`: `LifecycleCameraController` + `PreviewView` in `AndroidView` (tap-to-focus/pinch-zoom built in), capture, flash toggle.
- [x] `CAMERA` requested on entry only; denied state points to "Scan to PDF".
- [x] JPEGs go to `cacheDir/in/camera_*` (wiped by `clearCache`); controller sets rotation, engine now applies EXIF orientation for all images.
- [x] Home tile "Camera to PDF" -> capture -> file list (remove / add more) -> Run -> existing images->PDF.
- [ ] Done when (device): 5 photos -> one PDF opens in the viewer; permission denial doesn't crash; rotate device mid-capture is OK.

### C2. Multi-page batch + page review (code done)
- [x] Per-page thumbnail (EXIF-aware), Up / Down / Retake / Remove on the Camera and Images to PDF lists.
- [x] Process-death safe: `ToolScreen` file list + camera state via `rememberSaveable`; `MainActivity` saves the open tool. Cache isn't wiped on restore.
- [ ] Done when (device): 20-page batch survives backgrounding and `adb shell am kill com.utilityapps.pdfx`.

### C3. ML Kit OCR (code done)
- [x] One bundled model: `text-recognition-devanagari:16.0.1` (also reads Latin), so no separate Latin model.
- [x] `engine/Ocr.kt`: blocking `recognize(bitmap)` via `Tasks.await`; recognizer is an app-lifetime singleton.
- [x] Tool "Extract text (OCR)": image or PDF -> selectable text, Copy, Share/Save `.txt`.
- [x] PDF pages rendered one at a time at <= 2000 px long edge, recycled after OCR.
- [ ] Done when (device): English + Hindi samples read correctly; 50-page PDF without OOM.

### C4. Searchable PDF output (code done)
- [x] `PdfEngine.imagesToPdf(..., searchable = true)`: invisible text (render mode NEITHER) per OCR word, horizontally scaled to the word box.
- [x] Fonts: Helvetica for Latin words, embedded subset of `assets/fonts/NotoSansDevanagari-Regular.ttf` (OFL, license alongside) for others.
- [x] "Searchable (OCR)" chip on Scan, Camera and Images to PDF (Scan then builds from the scanner's JPEGs).
- [x] Instrumented test `SearchablePdfTest`: rendered text image -> PDF -> `PDFTextStripper` finds the words.
- [ ] Done when (device): search/select works in Chrome / Drive; Hindi checked by eye (PdfBox doesn't shape Devanagari; invisible text maps back via ToUnicode).

### C5. Smart extras (code done)
- [x] QR/barcode: Google code scanner (`play-services-code-scanner`), not CameraX ImageAnalysis: no permission, no UI code. Copy; "Open link" only for http(s).
- [x] ID-card mode: "ID card: 2 per page" chip, images stacked two per A4 page.
- [x] Auto-name: `suggestName()` uses the first OCR line with >= 3 letters, else `scan` / `camera` / `images`.

### C6. Hardening (partly done)
- [x] R8 on for release; rules in `src/main/keepRules/rules.keep` (PdfBox kept whole, jp2 dontwarn). `assembleRelease` passes.
- [x] APK size: universal release 48 MB; ~11 MB per ABI is the OCR native lib. BouncyCastle PQC tables excluded (-4 MB). Ship as AAB so each device gets one ABI.
- [x] Tests: `TextLayerTest` (coordinate mapping, naming) unit; `SearchablePdfTest` instrumented.
- [ ] Device: release build smoke test (R8!), low-end 2 GB RAM run capture -> OCR -> PDF on 30 pages, run `connectedDebugAndroidTest`.
- [ ] Play Data safety answers: camera and photos processed on-device only; nothing collected or shared; OCR and code scanning are on-device (Play services may download the scanner modules).

## Order & dependencies
`C1 -> C2` ; `C3` independent ; `C4` needs `C3` ; `C5`/`C6` last. All written in code; remaining work is the device checks above.

## Known risks
- Release build is R8-shrunk but untested on a device; test it before upload.
- Rotated text gets axis-aligned boxes in the text layer (search works, highlight may be off).
- Code scanner and document scanner need Google Play services; devices without it see an error message.
