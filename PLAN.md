# PDFX — Master Plan (final, adopted 2026-12-02)

## Adaptations to the repo as it is today (these override §6.2 / §7 below where they conflict)
- **Phase 0 done:** `:app:compileDebugKotlin` is green on main; Batch 2 edit tools compile. Image tools (L1–L3) exist as `Tool.ConvertImage`.
- **Single module kept for now.** The app is ~1.4k lines; Gradle modularization (§6.2) is deferred until after v1.0 RC. Instead, agents own **packages/files** under `com.utilityapps.pdfx`: new code goes in NEW files in the agent's own package. Shared files (`ui/App.kt` Tool enum + Home, `ui/ToolScreen.kt`, `engine/PdfEngine.kt`, `build.gradle.kts`, `libs.versions.toml`, `AndroidManifest.xml`) are edited ONLY by the manager during merge; agents list the needed one-line additions in `docs/CHANGE_REQUESTS.md` (append-only) or in their final report.
- **No Hilt.** Tool registry stays the `Tool` enum; manager merges additions.
- **Room: yes** (library/recents/FTS) — add via manager-owned toml.
- **Agents:** M (manager/integrator = A0+A7), A1 Organize/Optimize/Security engine, A2 Library/Settings/Theme/Home UX, A3 Edit/Annotate/Forms/Redact, A4 Viewer, A5 Scan/OCR, A6 Convert/Image tools. A8 QA is folded into each agent's unit tests.
- **UX rule (user requirement): super simple, modern Material 3.** Home = search bar + Recent row + category-grouped tool grid + centre Scan button; every tool = pick → one short options screen with sane defaults → result. No jargon, ≤2 taps to start any tool.

---

> Supersedes `PDFX build plan` (derived from `PDF_Toolkit_Android_Build_Plan.md`). Everything already marked `[x]` there stays `[x]` here.
> Last updated: 2026-12-02
> Scope: every **offline-feasible** feature found in iLovePDF, Adobe Scan, CamScanner, Xodo (and the Smallpdf/Acrobat overlap). Anything that needs a server stays out of v1.

---

## 0. Where we are right now (read this first)

| Item | State | Action before anything else |
|---|---|---|
| Milestones 1–4 (skeleton, viewer, core engine, ML Kit scan) | Done | — |
| Milestone 9 "Edit tools Batch 2" | **Written, not compiled** | **Compile and fix this first.** No parallel agents until `main` builds green. Otherwise every agent inherits a broken base. |
| Milestone 5 vs 11 | **Conflict:** M5 says Recents in Room, M11 says SharedPreferences JSON, "no Room" | **Decision: use Room.** The library needs folders, tags and full-text search over OCR text (FTS4). SharedPreferences can't do that. Merge M5 and M11 into one milestone. |
| Image tools | **Conflict:** the matrix says `[x] image compress/resize/convert`, M12 says `[ ]` | Check the code. Mark what exists `[x]` and leave rotate/crop `[ ]`. |
| Jobs run in the UI coroutine scope | Known shortcut | Fixed in Phase 1 (WorkManager job system). Every new tool must use it. |
| Single Gradle module | OK so far | **Has to change before parallel agents.** One module means every agent edits the same files. See §6.2. |

---

## 1. Product definition

**One line:** a fast, private, offline PDF and scanner app. Your files never leave the phone.

**Positioning against competitors:**
- iLovePDF, Smallpdf, Adobe and CamScanner process many features in the cloud, need an account, or lock them behind a subscription. PDFX does **everything on-device**, with no account and no upload. That's the main thing we sell, especially for ID documents (Aadhaar, PAN, bank statements).
- Use "Works offline. Your documents never leave your phone." as the Play listing hook.

**Hard rules (carried over, plus new ones):**
1. Kotlin, Jetpack Compose, Material 3. All PDF code lives behind `engine-api` (the swap point for Pdfium later).
2. Permissive licences only: Apache-2.0, MIT, BSD. **No AGPL or GPL** (iText, MuPDF, Ghostscript, qpdf-GPL builds are all out).
3. No `MANAGE_EXTERNAL_STORAGE` and no `READ_MEDIA_*`. Use SAF, the Photo Picker and the ML Kit scanner. `CAMERA` is requested only at runtime, only for the custom CameraX modes.
4. Inputs are copied to `cacheDir`. Outputs go to cache, then Share or Save-as (`CreateDocument`) or the app library. **Originals are never modified.**
5. All PDF work runs on `Dispatchers.IO`, inside a WorkManager job. Every `PDDocument` is closed with `use {}`. PdfBox uses `MemoryUsageSetting.setupTempFileOnly()`.
6. **No network needed for any core feature.** If something needs a one-time model download (ML Kit translation, for example), the UI says so and the rest of the app works without it.
7. New: **no new permission without a written decision** in §10.

---

## 2. Research summary: what the competitors ship

| App | Main strengths we copy offline | What we skip (online/server) |
|---|---|---|
| **iLovePDF** (30+ tools) | Merge, split (incl. "smart" split), compress, repair, OCR, organize, rotate, remove/extract pages, page numbers, watermark, crop, edit, forms, sign, protect/unlock, redact, compare, scan to PDF, PDF↔JPG, workflows | Office↔PDF at full fidelity, PDF/A with validation, web-to-PDF from a URL, AI summarize/translate in the cloud, e-sign requests |
| **Adobe Scan** | Auto edge-detect capture, capture types (document, whiteboard, book, ID card, business card), book mode that splits two pages, curvature correction, OCR, QR scan, business card → contacts, high-speed scan, print, default file-name pattern, save originals to gallery, password, compress, combine | Adobe cloud storage, Acrobat hand-offs |
| **CamScanner** | Batch mode, filters ("magic color", noise removal), ID card and passport modes, **ID photo maker** with country presets, book scanning, folders, password-locked folders, export to PDF, JPG or TXT, e-signature, watermark | Cloud sync, fax, links to shared docs |
| **Xodo** | Viewer quality (single, two-page and cover modes, TOC, user bookmarks, tabs, search, reader/reflow mode), annotations (highlight, underline, strike, ink, notes, stamps), stylus support, fill and sign, create fillable forms, flatten, redact, crop, compress, compare | Drive sync, real-time collaboration, Office export |

Two platform developments change what's possible offline:
- **ML Kit Document Scanner.** It runs fully on-device and needs **no CAMERA permission**. It offers three modes (`BASE`, `BASE_WITH_FILTER`, `FULL` with ML stain and shadow removal), a page limit, gallery import, and JPEG and/or PDF output. It needs roughly 1.7 GB+ RAM, so keep the CameraX fallback.
- **Jetpack `androidx.pdf` 1.0.0-beta01** (Aug 2026). It adds `EditablePdfViewerFragment`, which gives annotations (via `androidx.ink`: highlighter, pen, eraser, undo and redo) and form filling (text, dropdowns, checkboxes, radios). Licence is Apache-2.0. That could give us the viewer, annotate and forms work cheaply. **Spike it in Wave 1** (§7) and check its minSdk and SDK-extension requirements against our minSdk. Fall back to PdfBox plus our own overlay on older devices.

---

## 3. Master feature matrix

**Legend.**
- Status: `[x]` coded, `[~]` written but not compiled or partial, `[ ]` planned, `[-]` out (reason given).
- Priority: **P0** = v1.0 must-have, **P1** = v1.0 target, **P2** = v1.1–1.2, **P3** = R&D or later.
- Seen in: IL = iLovePDF, AS = Adobe Scan, CS = CamScanner, XO = Xodo.
- Owner: agent workstream from §7.

### A. Scan and capture — owner `A5-Scan`

| # | Feature | Seen in | Offline approach / library | Pri | Status |
|---|---|---|---|---|---|
| A1 | Auto edge-detect document scan, multi-page, crop/rotate/reorder | AS CS IL | ML Kit Document Scanner, `SCANNER_MODE_FULL` | P0 | [x] |
| A2 | Filters: grayscale, auto-enhance, shadow/stain removal | AS CS | ML Kit FULL mode | P0 | [x] |
| A3 | Import gallery images into a scan | AS CS | ML Kit gallery import + Photo Picker | P0 | [x] |
| A4 | Camera to PDF (manual capture) | all | CameraX | P0 | [x] |
| A5 | ID-card mode (front and back on one A4) | AS CS | Compose two crops onto one page | P0 | [x] |
| A6 | QR / barcode scan | AS CS | ML Kit Barcode (FOSS flavor: ZXing, Apache-2.0) | P1 | [x] |
| A7 | Add pages to an existing scan / rescan one page | AS CS | Scanner → merge / replace-page | P1 | [ ] |
| A8 | File-name pattern (`Scan_{yyyy-MM-dd}_{HHmm}`) | AS | Settings template | P1 | [ ] |
| A9 | Scan output choice: PDF, JPG(s), TXT (OCR) | CS | Existing engine tools chained | P1 | [ ] |
| A10 | Capture-type picker: Document, Whiteboard, Book, ID card, Business card | AS CS | ML Kit for Document. Custom CameraX screen for the rest | P1 | [ ] |
| A11 | Book mode: one shot → two pages, split at gutter | AS CS | Detect the gutter (column-darkness profile, or center by default) and split | P1 | [ ] |
| A12 | Whiteboard enhance | AS CS | ColorMatrix: white-balance, contrast stretch, background whitening | P2 | [ ] |
| A13 | Batch / continuous auto-capture | CS AS | CameraX ImageAnalysis: capture when the frame is stable and edges are found | P2 | [ ] |
| A14 | Passport / ID photo maker (country presets, background colour, print sheet) | CS | ML Kit Subject/Selfie Segmentation + size presets (India 35×45 mm, US 2×2 in, …) → 4×6 print sheet | P2 | [ ] |
| A15 | Business card → contact | AS | OCR + ML Kit Entity Extraction → `ContactsContract.Intents.Insert` (no permission) | P2 | [ ] |
| A16 | Save original images to gallery (opt-in) | AS | MediaStore insert (no permission on API 29+) | P3 | [ ] |
| A17 | Page curvature / dewarp for books | AS | OpenCV (Apache-2.0) dewarp. R&D: watch APK size and 16 KB pages | P3 | [ ] |
| A18 | Tap actions on detected email/phone/URL | AS | Entity Extraction on OCR text | P3 | [ ] |

### B. Viewer / reader — owner `A4-Viewer`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| B1 | Open from VIEW/SEND intents, lazy pages, vertical scroll | all | PdfRenderer | P0 | [x] |
| B2 | Pinch and double-tap zoom, crisp re-render at zoom | all | Tile re-render at zoom level, bitmap pool | P0 | [ ] |
| B3 | Page jump + thumbnail strip/grid | XO | Low-DPI thumbnail cache | P0 | [ ] |
| B4 | In-document search with highlighted hits, next/prev | XO | androidx.pdf search API, or Pdfium text (FOSS fallback: PdfBox text positions) | P0 | [ ] |
| B5 | Text selection and copy | XO | androidx.pdf selection | P0 | [ ] |
| B6 | Open password-protected PDFs | all | Prompt → PdfBox decrypt to temp → render (never saved) | P0 | [ ] |
| B7 | Print | AS XO | `PrintManager` + `PrintDocumentAdapter` streaming the file (no permission) | P0 | [ ] |
| B8 | Share / open-with / "Edit with tool…" from viewer | all | Tool picker bottom sheet | P0 | [ ] |
| B9 | Remember last page, keep screen on | XO | Room `ViewState` | P1 | [ ] |
| B10 | Document outline (TOC) navigation | XO | PdfBox `PDDocumentOutline` | P1 | [ ] |
| B11 | Night / sepia mode | XO | ColorMatrix on rendered bitmaps | P1 | [ ] |
| B12 | Clickable links (internal jumps + external URLs) | XO | Link annotations → hit-test map | P2 | [ ] |
| B13 | View modes: single, two-page, cover, horizontal paging | XO | LazyRow/HorizontalPager variants | P2 | [ ] |
| B14 | User bookmarks | XO | Room | P2 | [ ] |
| B15 | Reader/reflow mode (text-only, adjustable font) | XO | Extracted text (OCR text for scans) | P2 | [ ] |
| B16 | Read aloud | — | Android `TextToSpeech` (offline voices; Hindi supported on most devices) | P2 | [ ] |
| B17 | Multiple open docs (tabs) | XO | Recent-docs switcher | P3 | [ ] |
| B18 | Measurement tools | XO | — | P3 | [-] niche, skip for now |

### C. Organize — owner `A1-Organize`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| C1 | Merge | all | PdfBox `PDFMergerUtility` (temp-file mode) | P0 | [x] |
| C2 | Split by ranges / extract pages / remove pages | IL | PdfBox | P0 | [x] |
| C3 | Organize: rotate, delete, reorder (visual grid, drag and drop) | IL XO | PdfBox | P0 | [x] |
| C4 | Rotate all, reverse order, resize page size | IL | PdfBox | P0 | [x] |
| C5 | Split modes: every N pages, odd/even, by file size, by top-level bookmarks ("smart split") | IL | PdfBox + outline | P1 | [ ] |
| C6 | Insert blank page / insert pages from another PDF or images at a position | IL XO | PdfBox | P1 | [ ] |
| C7 | Duplicate page | XO | PdfBox `importPage` | P1 | [ ] |
| C8 | N-up (2/4/6/9 per sheet) | IL | Render each page as an XObject (`LayerUtility`) and place it in a grid | P1 | [ ] |
| C9 | Interleave merge (duplex scan fix: A1,B1,A2,B2…, with optional reverse B) | — | PdfBox | P2 | [ ] |
| C10 | Mixed-file merge (PDF + images + text in one go) | IL | Convert each to PDF, then merge | P2 | [ ] |
| C11 | Booklet imposition (print & fold) | — | Page order + 2-up | P3 | [ ] |

### D. Optimize — owner `A1-Organize`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| D1 | Compress (presets + target size) | all | Image re-encode + downscale | P0 | [x] |
| D2 | Compress upgrade: images inside form XObjects, soft-mask images, dedupe identical images, drop unused resources | IL | Recursive resource walk | P1 | [ ] |
| D3 | Repair | IL | PdfBox lenient parse → re-save; fallback: rasterize readable pages | P0 | [x] |
| D4 | Grayscale | — | — | P1 | [x] |
| D5 | Flatten (rasterize) | XO | — | P1 | [x] |
| D6 | Strip metadata | — | — | P1 | [x] |
| D7 | Sanitize: remove JavaScript, attachments, links, annotations, form fields (each optional) | — | PdfBox | P1 | [ ] |
| D8 | Linearize (fast web view) | — | PdfBox can't write linearized files | — | [-] |

### E. Convert to PDF — owner `A6-Convert`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| E1 | Images → PDF (page size, margins, fit, orientation) | all | — | P0 | [x] |
| E2 | Scan / camera → PDF | all | — | P0 | [x] |
| E3 | **Text (.txt) → PDF** | — | **Android `PdfDocument` + `StaticLayout`** so Hindi/Devanagari is shaped correctly (PdfBox doesn't do OpenType shaping; see §6.6) | P1 | [ ] |
| E4 | HTML file (local) → PDF | IL | Offline `WebView` + `createPrintDocumentAdapter` → write to file | P2 | [ ] |
| E5 | Markdown → PDF | — | commonmark-java (BSD-2) → HTML → E4 | P2 | [ ] |
| E6 | DOCX → PDF (basic fidelity: paragraphs, headings, bold/italic, lists, tables, images) | IL | Parse OOXML (zip + XmlPullParser) → HTML → E4. Show a "layout may differ" note | P3 | [ ] |
| E7 | XLSX / PPTX → PDF | IL | Needs an Office layout engine | — | [-] |
| E8 | Web page by URL → PDF | IL | Needs network | — | [-] online |

### F. Convert from PDF — owner `A6-Convert`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| F1 | PDF → JPG/PNG (DPI, page range) | all | — | P0 | [x] |
| F2 | Extract embedded images | — | — | P1 | [x] |
| F3 | PDF → plain text (no OCR) | — | — | P1 | [x] |
| F4 | PDF → OCR text | AS CS | — | P1 | [x] |
| F5 | PDF → long image (all pages stitched vertically) | — | Render + stitch, with a height cap and auto-split | P2 | [ ] |
| F6 | PDF → DOCX (reflowed text + images, basic) | IL CS | PdfBox text positions → paragraphs → hand-written minimal OOXML (no Apache POI; too heavy) | P2 | [ ] |
| F7 | PDF → PPTX (one slide per page image; visually exact, not editable) | IL | Minimal OOXML writer | P2 | [ ] |
| F8 | PDF → HTML / Markdown (text) | — | Text extraction | P3 | [ ] |
| F9 | PDF → XLSX (table detection) | IL | Ruling-line + text-alignment heuristics. Experimental | P3 | [ ] |
| F10 | PDF → PDF/A-2b (best effort, **not validated**) | IL | Embed fonts, sRGB OutputIntent, XMP. No validator (veraPDF isn't viable on device) | P3 | [ ] |

### G. Edit — owner `A3-Edit`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| G1 | Text watermark (opacity, angle, tile) | IL CS | — | P0 | [~] |
| G2 | Page numbers (position, format "Page {n} of {N}", start, range) | IL | — | P0 | [~] |
| G3 | Crop (per page / all, visual handles) | IL XO | CropBox | P0 | [~] |
| G4 | Sign (draw / type / image) | all | — | P0 | [~] |
| G5 | Add text | IL | — | P0 | [~] |
| G6 | Header / footer | — | — | P1 | [~] |
| G7 | Metadata editor | — | — | P1 | [~] |
| G8 | Image watermark / image stamp / logo | IL | PdfBox `PDImageXObject` | P1 | [ ] |
| G9 | Shapes: rectangle, ellipse, line, arrow | IL XO | Content stream | P1 | [ ] |
| G10 | Stamps: Approved, Paid, Draft, Confidential, date stamp, custom | XO | Templates → G8 | P2 | [ ] |
| G11 | "Edit existing text" (cover-and-replace: white box + new text in closest font) | IL XO | Honest label: "Replace text". True reflow editing is out of reach | P2 | [ ] |
| G12 | Page background colour / image | — | Content stream prepend | P3 | [ ] |
| G13 | Bates numbering | — | G2 variant | P3 | [ ] |
| G14 | Add hyperlink to region | — | Link annotation | P3 | [ ] |

### H. Annotate and review — owner `A3-Edit`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| H1 | Highlight / underline / strikeout (snap to text) | XO | `EditablePdfViewerFragment` (androidx.pdf) if the spike passes, else PdfBox markup annots + own overlay | P1 | [ ] |
| H2 | Freehand ink (pen, highlighter), eraser, undo/redo | XO | `androidx.ink` | P1 | [ ] |
| H3 | Sticky notes / comments | XO | PDF Text annotations | P1 | [ ] |
| H4 | Shape annotations | XO | Square/Circle/Line annots | P2 | [ ] |
| H5 | Annotation list panel (jump, delete) | XO | — | P2 | [ ] |
| H6 | Stylus support (palm rejection, pressure) | XO | androidx.ink | P2 | [ ] |
| H7 | Flatten annotations into page content | XO | PdfBox appearance streams → flatten | P1 | [ ] |
| H8 | **Compare two PDFs** (text diff + visual overlay diff) | IL XO | Text: PdfBox extract → Myers diff. Visual: render both → pixel diff heat-map | P2 | [ ] |

### I. Forms and signatures — owner `A3-Edit`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| I1 | Fill AcroForms (text, checkbox, radio, dropdown, list) | IL XO | androidx.pdf form filling, or PdfBox `PDAcroForm` with generated Compose form UI | P1 | [ ] |
| I2 | Flatten form | XO | PdfBox `acroForm.flatten()` | P1 | [ ] |
| I3 | Saved signatures and initials library | XO CS | Encrypted app storage (Tink / EncryptedFile) | P1 | [ ] |
| I4 | Auto date field next to signature | — | — | P2 | [ ] |
| I5 | Create fillable fields | XO | PdfBox widget creation | P3 | [ ] |
| I6 | Digital certificate signature (PKCS#7 / PAdES-B, user's .p12) | — | PdfBox signing + BouncyCastle (MIT) | P3 | [ ] |
| I7 | Verify existing signatures | — | PdfBox + BouncyCastle | P3 | [ ] |
| I8 | XFA forms | — | Not supported by PdfBox/pdfium. Show a clear message | — | [-] |
| I9 | Request signatures from others | IL | Needs a server | — | [-] online |

### J. Security and privacy — owner `A1-Organize` (engine) + `A2-Library` (app lock)

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| J1 | Lock (AES-256 default) | all | — | P0 | [x] |
| J2 | Unlock (user knows the password) | all | — | P0 | [x] |
| J3 | Permissions: restrict print / copy / edit (owner password) | IL | PdfBox `AccessPermission` | P1 | [ ] |
| J4 | **Redact** by area, by search term, by pattern (Aadhaar, PAN, phone, email, IFSC, card numbers) | IL XO | **Safe method:** rasterize affected pages → black boxes → replace the page. The text under the box is really gone. Optional "keep rest of page as vector" later | P1 | [ ] |
| J5 | Secure wipe of temp/cache after each job + on app start | — | — | P1 | [ ] |
| J6 | App lock (biometric / device credential) | CS | `BiometricPrompt` | P2 | [ ] |
| J7 | Locked folder in library | CS | Same gate + encrypted folder | P2 | [ ] |

### K. OCR and on-device intelligence — owner `A5-Scan`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| K1 | OCR → text | AS CS IL | ML Kit Text Recognition v2 (Latin, **Devanagari**, Chinese, Japanese, Korean) | P0 | [x] |
| K2 | OCR → searchable PDF (invisible text layer) | AS IL | Text render mode 3 under the image | P0 | [x] |
| K3 | Index OCR text into library search (FTS) | — | Room FTS4 | P1 | [ ] |
| K4 | More OCR languages (Tamil, Bengali, Urdu, Arabic…) | — | Tesseract4Android (Apache-2.0) + downloadable traineddata | P3 | [ ] |
| K5 | Auto-name scans (detected title/date) | — | Heuristics on OCR lines | P3 | [ ] |
| K6 | Translate document text offline | IL (cloud) | ML Kit on-device Translation. **Model download needs network once**; label it | P3 | [ ] |
| K7 | Summarize | IL (cloud) | ML Kit GenAI Summarization (Gemini Nano) **only on supported devices**. Hidden elsewhere. Verify availability before committing | P3 | [ ] |

### L. Image tools — owner `A6-Convert`

| # | Feature | Approach | Pri | Status |
|---|---|---|---|---|
| L1 | Compress image (quality / target KB, e.g. "under 50 KB" for Indian govt forms) | Binary search on quality + downscale | P1 | [?] verify |
| L2 | Resize (px, %, cm at DPI, common presets) | — | P1 | [?] verify |
| L3 | Convert JPG ↔ PNG ↔ WebP, HEIC → JPG | `ImageDecoder` (API 28+) | P1 | [?] verify |
| L4 | Rotate / flip / crop | — | P1 | [ ] |
| L5 | Remove EXIF / location | ExifInterface | P2 | [ ] |
| L6 | Images → single collage / grid | Canvas | P3 | [ ] |

### M. File library — owner `A2-Library`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| M1 | Recent files (opened + created) | all | Room | P0 | [ ] |
| M2 | App library: files the app created, in `filesDir/library` | AS CS | Room index | P1 | [ ] |
| M3 | Folders, rename, move, duplicate, delete, multi-select | CS | — | P1 | [ ] |
| M4 | Favorites / starred | XO | — | P1 | [ ] |
| M5 | Search by name **and content** (text + OCR) | CS | FTS4 | P1 | [ ] |
| M6 | Sort / filter (date, size, name, type), grid/list | all | — | P1 | [ ] |
| M7 | "Watched folders": user grants a folder via `OpenDocumentTree`, persisted URI, app lists PDFs in it | — | SAF tree, no storage permission | P2 | [ ] |
| M8 | File info (pages, size, PDF version, encryption, producer) | XO | — | P2 | [ ] |
| M9 | Trash (30-day) | — | — | P3 | [ ] |
| M10 | Tags | — | — | P3 | [ ] |

### N. Output, sharing, workflow — owner `A0-Core` (shell) + `A7-Platform`

| # | Feature | Seen in | Approach | Pri | Status |
|---|---|---|---|---|---|
| N1 | Result screen: Open / Share / Save-as / Save to library | all | — | P0 | [x] partial |
| N2 | **"Continue with another tool"** (chain output into the next tool) | IL | Result → tool picker with output pre-filled | P0 | [ ] |
| N3 | Batch: apply one tool to many files (compress 20 PDFs, lock 5) | IL | Job fan-out, one ZIP or multiple outputs | P1 | [ ] |
| N4 | Share-in: receive files from other apps → "What do you want to do?" sheet | all | SEND / SEND_MULTIPLE filters | P0 | [x] partial |
| N5 | Save multiple outputs as ZIP | IL | `java.util.zip` | P1 | [ ] |
| N6 | App shortcuts (Scan, Merge, Compress) + Quick Settings tile "Scan" | — | ShortcutManager, TileService | P2 | [ ] |
| N7 | Offline **Workflows** (saved pipeline e.g. Scan → OCR → Compress → Lock) | IL | Serialize tool chain + options | P3 | [ ] |
| N8 | Home-screen widget (Scan, Recent) | — | Glance | P3 | [ ] |

### O. App-level — owner `A2-Library` + `A7-Platform`

| # | Feature | Pri | Status |
|---|---|---|---|
| O1 | Theme: light/dark/system, Material You dynamic colour | P0 | [ ] |
| O2 | Languages: English, Hindi (then Marathi, Tamil, Bengali, Urdu) | P1 | [ ] |
| O3 | Settings: default compression, output DPI, page size, file-name pattern, default save folder (persisted SAF tree), clear cache | P1 | [ ] |
| O4 | Onboarding (3 screens, "everything stays on your phone") | P2 | [ ] |
| O5 | AdMob + UMP consent + Play Billing "Pro" behind `Monetization` interface (no-op in `foss` flavor) | P1 | [ ] |
| O6 | In-app review prompt after N successful jobs | P2 | [ ] |
| O7 | Crash reporting: opt-in only (privacy promise) | P2 | [ ] |

### P. Explicitly out (online / server / licence)

Cloud storage sync, account system, e-sign request workflows, fax, web-URL to PDF, full-fidelity Word/Excel/PowerPoint ↔ PDF, validated PDF/A, cloud AI chat with PDF, real-time collaboration. **Reason:** they need a backend or AGPL/commercial engines, which breaks rules 1.2 and 1.6. Revisit after v1.0 as an optional, clearly labelled "online tools" section, if ever.

**Count:** about 120 features. v1.0 = all P0 + P1 (~65). The rest ships in v1.1–v1.3.

---

## 4. Strategy

### 4.1 Product strategy
1. **Privacy as the product.** Every screen that touches a file shows a small "Processed on device" chip. No login, ever.
2. **India-first details** that global apps miss: Hindi UI, Devanagari OCR, "compress to under X KB" presets for govt/exam portals (20 KB, 50 KB, 100 KB, 200 KB, 500 KB, 1 MB), passport photo presets, Aadhaar/PAN redaction patterns, ID-card one-page mode.
3. **Tool chaining.** The app should beat iLovePDF's web flow: one output feeds straight into the next tool, without re-picking files.
4. **Speed on low-end devices.** Target a 3 GB RAM, Android 10 phone. A 100-page merge must not OOM.

### 4.2 Technical strategy
- **Engine-first, UI thin.** Every feature is a `Tool` in `engine-*` with a generic UI shell. Most tools need no custom screen, only an options form.
- **Platform first, PdfBox second.** Use platform/Jetpack (PdfRenderer, androidx.pdf, PdfDocument, PrintManager, ML Kit) where it exists, because it's smaller and maintained by Google. Use PdfBox for structural editing.
- **Pdfium swap point stays.** If PdfRenderer search or selection is insufficient on old APIs, add `engine-pdfium` (BSD-3) behind the same `PdfRenderEngine` interface.
- **Flavors:** `play` (ML Kit, AdMob, Billing) and `foss` (ZXing, Tesseract, no ads, no GMS). ML Kit is **not** open source; keep every ML Kit call behind an interface in `engine-ml`.

### 4.3 Monetization strategy (unchanged model, clearer rules)
- Free: every tool works. Ads: banner on Home/Library only, an interstitial **after** a successful job at most every 3 jobs, never during a job.
- Pro (one-time + yearly): no ads, batch mode > 3 files, workflows, OCR languages pack, ID photo maker sheets, unlimited saved signatures, app lock.
- Don't paywall core trust features (unlock your own file, redact).

### 4.4 Release phasing

| Release | Content | Gate |
|---|---|---|
| **v1.0** | All P0 + P1 | Corpus test pass, 500-page low-RAM run, 16 KB page-size check, Data safety form "no data collected" (except ads SDK declarations) |
| v1.1 | Viewer P2, annotations P2, compare, PDF→DOCX/PPTX, HTML/MD→PDF | — |
| v1.2 | ID photo maker, business cards, batch capture, watched folders, workflows | — |
| v1.3+ | P3 R&D: dewarp, digital certificates, PDF/A, on-device translate/summarize, Tesseract | — |

---

## 5. Design

### 5.1 Information architecture

```
Bottom navigation (4 + centre action)
├── Home (Tools)    → search bar, "Recent files" row, tool grid grouped by category
├── Files (Library) → Recents | Library folders | Watched folders | Favorites
├── [ Scan ]        → large centre FAB → ML Kit scanner (long-press: capture-type picker)
├── Viewer          → opened from anywhere, not a tab
└── Settings
```

Home categories (in this order, based on usage across competitors): **Scan · Organize · Compress & Optimize · Convert to PDF · Convert from PDF · Edit · Sign & Forms · Security · OCR · Image tools**.

### 5.2 Standard tool flow (one shell for all ~65 v1 tools)

```
Tool card → Input picker → Options sheet → Run (progress, cancellable, survives backgrounding)
          → Result screen: [Open] [Share] [Save as…] [Save to library] [Continue with… ▸]
```

- **Input picker:** SAF `OpenMultipleDocuments` (PDF), Photo Picker (images), Library, or "from scanner". It respects the tool's `InputSpec` (min/max files, types).
- **Options sheet:** generated from the tool's options form. Live preview where cheap (page-1 thumbnail for watermark, crop, page numbers, N-up).
- **Progress:** "Page 37 of 120", cancel button, foreground notification if the user leaves.
- **Result:** before/after size for compress, page count, a thumbnail. Chaining chips show the 4 most likely next tools.

### 5.3 Screens list

| Screen | Notes |
|---|---|
| Home | Search across tool names + keywords (Hindi keywords too: "जोड़ें" → Merge) |
| Tool shell (picker / options / progress / result) | Generic, one implementation |
| Page organizer grid | Drag-to-reorder, multi-select rotate/delete/extract/duplicate, insert |
| Viewer | Top bar: search, TOC, more. Bottom: page slider. FAB: annotate/edit |
| Annotate / Edit canvas | Toolbar: highlight, pen, text, shape, sign, stamp, eraser, undo/redo |
| Sign pad | Draw / Type (3 script fonts) / Image. Save to library |
| Form fill | Inline on page, or a list mode for small screens |
| Redact | Mark areas + "Find & redact" + pattern presets. Preview, then Apply (irreversible warning) |
| Compare | Side-by-side or overlay slider, change list |
| Library | Folders, grid/list, sort, multi-select actions |
| Capture-type camera (CameraX) | Mode chips: Book, Whiteboard, Business card, ID photo |
| Settings | Grouped: Output, Scan, Appearance, Language, Privacy, Pro, About |

### 5.4 Design system
- Material 3, dynamic colour on Android 12+. Brand fallback seed colour, e.g. deep red `#C62828` for a PDF identity. Check contrast in both themes.
- Category colours (tinted icon containers) so the grid scans fast. Each icon also has a text label, so colour is never the only cue.
- Type: Roboto Flex / system, plus Noto Sans Devanagari for Hindi.
- Components in `core-ui`: `ToolCard`, `FileRow`, `PageThumb`, `OptionsSheet`, `ProgressCard`, `ResultCard`, `ChainChips`, `EmptyState`, `ErrorState(retry, details)`, `PasswordDialog`, `ProBadge`.
- States every screen must design for: empty, loading, progress, success, error (with a plain-language cause: wrong password, corrupt file, not enough space, file too large), cancelled.

### 5.5 Accessibility and i18n
- TalkBack labels on every icon, page thumbnails announced "Page 3 of 12", 48 dp touch targets, font scaling to 200 % without clipping.
- All strings in resources. Each feature module owns its own `strings.xml` (en + hi). Plurals for page counts. Hindi numerals optional in settings.

---

## 6. Architecture

### 6.1 Layer diagram

```mermaid
flowchart TD
  subgraph UI["UI (Compose)"]
    APP[":app shell / nav / DI"]
    FEAT[":feature:* screens"]
    CUI[":core:ui design system"]
  end
  subgraph DOMAIN["Domain"]
    REG["Tool registry (Set<Tool>)"]
    JOBS[":core:jobs JobRunner + WorkManager"]
  end
  subgraph ENGINE["Engine (no Android UI)"]
    API[":engine:api interfaces + options + errors"]
    PB[":engine:pdfbox structural ops"]
    RD[":engine:render PdfRenderer / androidx.pdf / (pdfium later)"]
    ML[":engine:ml ML Kit (play) / ZXing+Tesseract (foss)"]
    OOX[":engine:convert OOXML + WebView print + PdfDocument text"]
  end
  subgraph DATA["Data"]
    STO[":core:storage SAF, cache, FileProvider, library files"]
    DB[":core:database Room + FTS"]
    PREF[":core:prefs DataStore"]
  end
  APP --> FEAT --> CUI
  FEAT --> REG --> API
  FEAT --> JOBS --> API
  PB & RD & ML & OOX -.implement.-> API
  JOBS --> STO
  FEAT --> DB & PREF
```

### 6.2 Gradle modules (needed for parallel agents)

```
:app                    shell, NavHost, Hilt entry, flavors, manifest (A0 only)
:core:common            Result types, dispatchers, logging, LocalFile
:core:ui                theme, components, icons (A0, then A2 for additions via PR)
:core:storage           SAF import/export, cache dirs, FileProvider, secure wipe
:core:database          Room: recents, library, folders, bookmarks, FTS (A2)
:core:prefs             DataStore settings (A2)
:core:jobs              JobRunner, WorkManager worker, progress, notifications (A7)
:core:monetization      Ads/Billing/UMP interfaces + play/foss impls (A7)
:engine:api             Tool, ToolSpec, options, errors, PdfRenderEngine, OcrEngine… (A0, frozen)
:engine:pdfbox          organize, optimize, security, edit, forms, redact (A1, A3)
:engine:render          rendering, text search/selection, thumbnails (A4)
:engine:ml              scanner, OCR, barcode, entity, segmentation (A5)
:engine:convert         text/html/md/docx→pdf, pdf→docx/pptx/long-image, image tools (A6)
:feature:home           (A0)
:feature:toolshell      generic picker/options/progress/result + chaining (A0)
:feature:viewer         (A4)
:feature:organizer      page grid (A1)
:feature:annotate       annotate/edit canvas, sign pad, forms, redact UI, compare UI (A3)
:feature:scan           scanner launch, CameraX capture types, ID photo (A5)
:feature:library        files, folders, search (A2)
:feature:settings       (A2)
:feature:imagetools     (A6)
:testing:corpus         test PDFs + golden helpers (A8)
```

**Why:** each agent owns whole modules, so there are almost no merge conflicts. Module-local `strings.xml`, `AndroidManifest.xml` and DI modules merge automatically. Build caching also makes agent builds faster.

### 6.3 Core contracts (`:engine:api`, frozen in Wave 0)

```kotlin
enum class ToolCategory { SCAN, ORGANIZE, OPTIMIZE, CONVERT_TO, CONVERT_FROM, EDIT, SIGN_FORMS, SECURITY, OCR, IMAGE }
enum class Tier { FREE, PRO }

sealed interface InputSpec {
    data class Pdfs(val min: Int = 1, val max: Int = 1) : InputSpec
    data class Images(val min: Int = 1, val max: Int = 100) : InputSpec
    data class Files(val mimeTypes: List<String>, val min: Int = 1, val max: Int = 1) : InputSpec
    data object None : InputSpec            // e.g. scanner, blank PDF
}

data class ToolSpec(
    val id: String,                         // "organize.merge" — stable, used in analytics-free deep links & workflows
    val category: ToolCategory,
    @StringRes val title: Int,
    @StringRes val description: Int,
    @DrawableRes val icon: Int,
    val input: InputSpec,
    val outputMime: String,                 // "application/pdf", "image/jpeg", "application/zip", ...
    val tier: Tier = Tier.FREE,
    val keywords: List<String> = emptyList(),
    val minSdk: Int = 24,
)

interface Tool<O : ToolOptions> {
    val spec: ToolSpec
    val optionsSerializer: KSerializer<O>   // options persisted to a file for WorkManager (Data is capped at 10 KB)
    fun defaultOptions(): O
    suspend fun execute(ctx: JobContext, inputs: List<LocalFile>, options: O): ToolOutcome
}

@Serializable sealed interface ToolOptions

interface JobContext {
    val workDir: File                       // private temp dir, wiped after job
    fun progress(done: Int, total: Int, label: String? = null)
    suspend fun requestPassword(file: LocalFile): String?   // suspends job, UI prompts, null = cancel
    fun ensureActive()                      // throws on cancel
}

sealed interface ToolOutcome {
    data class Success(val outputs: List<LocalFile>, val stats: Map<String, String> = emptyMap()) : ToolOutcome
    data class Failure(val error: PdfError) : ToolOutcome
}

sealed interface PdfError {
    data object WrongPassword : PdfError
    data object Corrupt : PdfError
    data object OutOfMemory : PdfError
    data object NoSpace : PdfError
    data object Cancelled : PdfError
    data class Unsupported(val reason: String) : PdfError   // e.g. XFA
    data class Unknown(val cause: Throwable) : PdfError
}

// UI side, in :feature:toolshell
interface ToolUi<O : ToolOptions> {
    val toolId: String
    @Composable fun Options(options: O, onChange: (O) -> Unit, preview: PreviewSource)
}
```

**Registry via Hilt multibinding.** Each module adds its tools with `@Binds @IntoSet`. Nobody edits a central list, so parallel agents don't collide:

```kotlin
@Module @InstallIn(SingletonComponent::class)
abstract class OrganizeToolsModule {
    @Binds @IntoSet abstract fun merge(t: MergeTool): Tool<*>
    @Binds @IntoSet abstract fun split(t: SplitTool): Tool<*>
}
```

Home builds its grid from `Set<Tool<*>>` grouped by `category`. Tools whose `minSdk` > device or whose engine is missing in the flavor are hidden.

### 6.4 Job system (`:core:jobs`) — fixes the "jobs in UI scope" shortcut
- `JobRunner.enqueue(toolId, inputs, options)` copies inputs into `cache/jobs/{jobId}/in`, writes `options.json`, and enqueues a `CoroutineWorker`. It's expedited, and promoted to a foreground notification for jobs > ~5 s. Declare the foreground-service type Play accepts for this use (`dataSync`) and fill in the Play FGS declaration.
- Progress goes through `setProgress` → `Flow<JobState>` observed by the UI. Survives rotation and process death. Results land in `cache/jobs/{jobId}/out`, and the result screen re-attaches by `jobId`.
- Password prompts: the worker pauses with state `NeedsPassword(fileId)`. The UI answers through an in-memory `PasswordBroker` (never persisted). If the process died, the job restarts and asks again.
- Cleanup: job dirs older than 24 h are wiped on app start. "Clear cache" in settings.

### 6.5 Storage
- `LocalFile(file: File, displayName: String, mime: String, size: Long, pages: Int?)`.
- Import: SAF `Uri` → stream copy to cache, checking free space first (`StatFs`).
- Export: `CreateDocument` (single), `OpenDocumentTree` persisted folder (batch / default folder), or the library (`filesDir/library/{folder}`).
- Sharing: FileProvider `content://` URIs with `FLAG_GRANT_READ_URI_PERMISSION`.

### 6.6 Engine implementation notes (the hard parts)
- **Memory:** `PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())`. Render at a bounded size (max 2× screen width, or ≤ 300 DPI for export). Reuse bitmaps via a pool. `RGB_565` for thumbnails. Catch `OutOfMemoryError` per page → retry at lower DPI → else `PdfError.OutOfMemory`.
- **Hindi / complex scripts in PDF output:** PdfBox 2.x writes glyphs without OpenType shaping, so Devanagari conjuncts and matras come out wrong.
  - New documents (text→PDF, reports): use Android `PdfDocument` + `StaticLayout`. The platform shapes text correctly.
  - Overlay on existing PDFs (watermark, header/footer, add text, stamps in Hindi): use `Paint.getTextPath()` to get the **shaped outline** as a `Path`, then write it into the PdfBox content stream as vector curves (moveTo/lineTo/curveTo, fill). The result is correct and scalable, but not selectable as text, which is acceptable for overlays.
  - Latin-only text can keep using PdfBox `PDType0Font` with embedded Noto (selectable).
- **Redaction:** rasterize only pages that contain redactions, at 200–300 DPI, draw opaque boxes on the bitmap, and replace the page content with the image. Then strip metadata, annotations and the text layer for those pages. Show a clear warning that redacted pages become images.
- **Compress:** walk every resource dictionary recursively (pages, form XObjects, annotations' appearance streams). Handle SMask by recompressing the base image and keeping the mask. Dedupe identical images by hash. Report before/after.
- **Search (viewer):** prefer androidx.pdf / PdfRenderer text APIs. Fallback: PdfBox `PDFTextStripper` with text positions, cached per page.
- **HTML→PDF offline:** off-screen `WebView` loads a local file or string → `createPrintDocumentAdapter` → custom `LayoutResultCallback`/`WriteResultCallback` (the shim must live in package `android.print` because their constructors are package-private) → `ParcelFileDescriptor` to the output file. Must run on the main thread. Wrap it in a suspend function.
- **OOXML writers:** minimal hand-written DOCX/PPTX (zip of `[Content_Types].xml`, rels, `document.xml`/slides). Avoid Apache POI (huge, method-count heavy, reflection).
- **Native libs:** any native code (pdfium, OpenCV, Tesseract) must be 16 KB page-size aligned (NDK r27+/`-Wl,-z,max-page-size=16384`). Check with the zipalign/`check_elf_alignment` step in CI.
- **R8:** keep rules for PdfBox (fonts/CMaps resources, reflection in `PDFontFactory`), kotlinx.serialization, BouncyCastle (if I6 ships).

### 6.7 Testing strategy
- **Corpus** (`:testing:corpus`, ~40 files): encrypted RC4-40/AES-128/AES-256, owner-only password, broken xref, 500+ pages, scanned image-only, AcroForm, XFA, Hindi/RTL text, huge single image (12000×12000), PDF 2.0, linearized, files with JavaScript/attachments, annotations from Acrobat/Xodo, 0-byte, and non-PDF renamed `.pdf`.
- **Engine tests:** instrumented (`androidTest`) on an emulator for anything that touches Android graphics. Pure-JVM for parsers, OOXML writers, diff, options serialization.
- **Golden tests:** render page 1 of the output → perceptual hash vs a stored golden. Tolerance-based, so minor anti-aliasing changes don't fail.
- **Property checks per tool:** output opens, page count as expected, no input file modified (hash before/after), job dir cleaned.
- **Device matrix before release:** low-end 3 GB Android 10, mid Android 13, Pixel on latest Android with 16 KB pages enabled, one tablet.

---

## 7. Multi-agent parallel build plan

### 7.1 Agents and ownership

| Agent | Workstream | Owns (may edit) | Must not edit |
|---|---|---|---|
| **A0-Core** (integrator / architect) | Wave 0 refactor, contracts, toolshell, home, merging, CI | `:app`, `:engine:api`, `:core:common`, `:core:ui`, `:feature:home`, `:feature:toolshell`, `gradle/libs.versions.toml`, `settings.gradle.kts`, CI | — |
| **A1-Organize** | Sections C, D, J1–J5 engine side, organizer UI | `:engine:pdfbox/organize`, `/optimize`, `/security`, `:feature:organizer` | api, app |
| **A2-Library** | Sections M, O1–O3, O4, J6–J7, recents, settings, i18n review | `:core:database`, `:core:prefs`, `:feature:library`, `:feature:settings` | engine |
| **A3-Edit** | Sections G, H, I + redact/compare UI | `:engine:pdfbox/edit`, `/forms`, `/annotate`, `/redact`, `/compare`, `:feature:annotate` | api, viewer internals |
| **A4-Viewer** | Section B, `PdfRenderEngine`, androidx.pdf spike | `:engine:render`, `:feature:viewer` | pdfbox |
| **A5-Scan** | Sections A, K | `:engine:ml`, `:feature:scan` | pdfbox |
| **A6-Convert** | Sections E, F, L | `:engine:convert`, `:feature:imagetools` | pdfbox (except via api) |
| **A7-Platform** | Jobs, notifications, monetization, flavors, shortcuts/tile, N3, N5, N6 | `:core:jobs`, `:core:storage`, `:core:monetization` | features |
| **A8-QA** | Corpus, golden harness, device runs, R8/16 KB checks, Play listing and Data safety draft | `:testing:*`, `docs/qa/` | production code (files bugs instead) |

Shared-file rule: only **A0** edits `libs.versions.toml`, `settings.gradle.kts` and `:engine:api`. Other agents add requests to `docs/CHANGE_REQUESTS.md` (append-only, one line each). A0 batches them daily. A0 adds **all known dependencies up front** in Wave 0 so agents rarely need to ask.

### 7.2 Waves

```
Phase 0  (A0 alone, serial)       Compile Batch 2 → green main. Record decisions in §10.
Phase 1  (A0 alone, serial)       Modularize, freeze engine-api v1, toolshell, registry, JobRunner interface,
                                  core-ui components, corpus skeleton, CI (build + unit + lint).  → tag `contracts-v1`
Phase 2  (parallel: A1…A8)        Wave 1 = all P0 + P1 rows assigned per §3.
                                  A4 starts with the androidx.pdf spike (2 days) and reports to A3:
                                  "use EditablePdfViewerFragment for H1–H3/I1: yes/no + minSdk".
Phase 3  (A0 + A8)                Integration, chaining across tools, full corpus run, perf runs → v1.0 RC
Phase 4  (parallel again)         Wave 2 = P2 rows. Same ownership.
Phase 5                           P3 R&D items as spikes, one agent each, behind feature flags.
```

Dependencies inside Wave 1 (everything else is independent):
- A3 H1–H3/I1 waits for A4's spike verdict (A3 starts with G8–G10 and J4 redact meanwhile).
- K3 (OCR into search) needs A2's FTS table. A2 ships the schema on day 1.
- N3 batch needs A7's `JobRunner` fan-out. Tools don't change for batch.

### 7.3 Working protocol for agents
1. Each agent works in its **own git worktree and branch** `agent/<id>/<feature>`, rebased on `main` daily.
2. Small PRs: one tool or one screen per PR. A0 merges after CI is green.
3. **Definition of done per tool:**
   - Implements `Tool` + `ToolUi`, registered with `@IntoSet`, appears on Home automatically.
   - Corpus tests pass: output opens, page count is right, input is unchanged, temp is cleaned, the password path works, cancel works mid-job.
   - No new permission. No network call. No AGPL/GPL dependency.
   - Strings in en + hi, content descriptions, empty/error states.
   - `CHANGELOG` line and matrix row in this file flipped to `[x]`.
4. Contract changes: if `engine-api` truly needs a change, the agent stops and files a change request. A0 bumps to `contracts-v1.1` and notifies everyone. Agents never edit api locally "for now".
5. Blocked > 1 hour on another agent's work → stub behind an interface and keep going.

### 7.4 Agent briefing template (JSON, one per agent)

```json
{
  "agent_id": "A1-Organize",
  "project": "PDFX offline PDF toolkit (Android, Kotlin, Compose, M3)",
  "base_tag": "contracts-v1",
  "branch_prefix": "agent/A1",
  "read_first": ["PDFX_Master_Plan.md §1, §3.C, §3.D, §3.J, §6.3, §6.6, §7.3"],
  "owns_paths": [":engine:pdfbox/organize", ":engine:pdfbox/optimize", ":engine:pdfbox/security", ":feature:organizer"],
  "must_not_edit": [":engine:api", ":app", "gradle/libs.versions.toml", "settings.gradle.kts"],
  "tasks": [
    {"id": "C5", "title": "Split modes: every N, odd/even, by size, by bookmarks", "priority": "P1"},
    {"id": "C6", "title": "Insert blank page / pages from other PDF or images", "priority": "P1"},
    {"id": "C7", "title": "Duplicate page", "priority": "P1"},
    {"id": "C8", "title": "N-up 2/4/6/9 per sheet", "priority": "P1"},
    {"id": "D2", "title": "Compress upgrade: form XObjects, SMask, dedupe", "priority": "P1"},
    {"id": "D7", "title": "Sanitize: JS, attachments, links, annots, fields", "priority": "P1"},
    {"id": "J3", "title": "Permissions (owner password restrictions)", "priority": "P1"},
    {"id": "J4", "title": "Redact engine (raster-safe) — UI by A3", "priority": "P1"},
    {"id": "J5", "title": "Secure temp wipe helper", "priority": "P1"}
  ],
  "rules": [
    "PdfBox MemoryUsageSetting.setupTempFileOnly(); close every PDDocument with use {}",
    "Never modify inputs; write only to JobContext.workDir",
    "Call ctx.ensureActive() and ctx.progress() per page",
    "No new permissions, no network, permissive licences only"
  ],
  "definition_of_done": "PDFX_Master_Plan.md §7.3 item 3",
  "report_back": "PR links + updated matrix rows + any CHANGE_REQUESTS lines"
}
```

Make one copy per agent (A0–A8), changing `owns_paths`, `tasks` (take the rows from §3 by owner) and `read_first`.

---

## 8. Revised milestones (replaces the old 1–13 list)

| # | Milestone | Owner(s) | Status |
|---|---|---|---|
| 1 | Skeleton, nav, theme, intent filters, FileProvider | — | [x] |
| 2 | File layer + basic viewer | — | [x] |
| 3 | Engine core: merge, split, organize, compress, img↔pdf, lock/unlock | — | [x] |
| 4 | ML Kit scan | — | [x] |
| 5 | **Phase 0:** compile + fix Edit Batch 2; resolve Room vs SharedPreferences and image-tools status | A0 | [ ] |
| 6 | **Phase 1:** modularize, `engine-api` v1, registry, toolshell, JobRunner interface, CI, corpus skeleton | A0 | [ ] |
| 7 | WorkManager jobs, notifications, process-death safety, batch fan-out | A7 | [ ] |
| 8 | Viewer P0/P1 (zoom, search, select, jump, TOC, print, password, night) + androidx.pdf spike | A4 | [ ] |
| 9 | Organize/optimize/security P1 (C5–C8, D2, D7, J3–J5) | A1 | [ ] |
| 10 | Edit/annotate/forms/sign P1 (G1–G9, H1–H3, H7, I1–I3) + redact UI | A3 | [ ] |
| 11 | Library, recents, settings, theme, Hindi (Room + FTS) | A2 | [ ] |
| 12 | Scan P1 (A7–A11) + OCR indexing (K3) | A5 | [ ] |
| 13 | Convert & image tools P1 (E3, L1–L4) | A6 | [ ] |
| 14 | Monetization: AdMob + UMP + Billing behind interface, foss no-op | A7 | [ ] |
| 15 | Hardening: corpus on devices, 500-page low-RAM run, 16 KB check, R8 rules, Play listing + Data safety | A8 + A0 | [ ] |
| 16 | **v1.0 release** | A0 | [ ] |
| 17 | Wave 2 (P2) | all | [ ] |
| 18 | P3 spikes | as assigned | [ ] |

---

## 9. Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Batch 2 doesn't compile, and agents fork from a broken base | High | Phase 0 gate: no fan-out until `main` is green |
| Hindi text renders broken in PdfBox overlays | High (core market) | §6.6 text-to-path technique; golden tests with Hindi corpus |
| OOM on low-end devices with large PDFs | High | Temp-file mode, bounded DPI, per-page OOM retry, 3 GB test device |
| androidx.pdf is beta / needs a newer SDK extension | Medium | Spike first. Keep the PdfBox overlay fallback. Gate by runtime capability |
| ML Kit scanner unavailable (no Play services, < 1.7 GB RAM, foss flavor) | Medium | CameraX + manual crop fallback path always present |
| Redaction leaves recoverable text | Critical (trust) | Raster method only in v1. Test: extract text from output = none in redacted areas |
| Merge conflicts between agents | Medium | Module ownership, multibinding registry, A0-only shared files |
| APK size creep (OpenCV, Tesseract, fonts) | Medium | Optional features as on-demand modules (Play Feature Delivery) or foss-only. Fonts subset |
| Play policy: foreground service type, Data safety with AdMob | Medium | A8 drafts declarations early. Ads only after UMP consent |
| Users expect Word/Excel conversion | Medium | Clear "basic layout" labels. Roadmap note. PDF→DOCX basic covers most "edit my PDF text" needs |

---

## 10. Decisions log

| Date | Decision | Why |
|---|---|---|
| 2026-12-02 | Room (not SharedPreferences) for recents/library | Folders, FTS over OCR text, bookmarks |
| 2026-12-02 | Modularize before parallel agents | Ownership, fewer conflicts, faster builds |
| 2026-12-02 | Hilt `@IntoSet` tool registry | Agents add tools without touching shared files |
| 2026-12-02 | Raster-based redaction for v1 | Guaranteed removal; vector-safe redaction is complex |
| 2026-12-02 | Hindi overlays via `Paint.getTextPath()` → PDF vector paths | PdfBox lacks OpenType shaping |
| 2026-12-02 | HTML/MD/TXT → PDF moved from `[-]` to planned | Feasible offline with WebView print / PdfDocument |
| 2026-12-02 | PDF→DOCX/PPTX basic moved from `[-]` to P2 | Feasible with hand-written OOXML at basic fidelity |
| Open | minSdk (affects androidx.pdf editing + ImageDecoder HEIC) | Decide after A4 spike |
| Open | Pro price points (INR) | Before milestone 14 |
| Open | Hilt vs manual DI (if the project doesn't use Hilt yet) | Phase 1 |

---

## 11. Known shortcuts still open (from the old plan)
- Compress only re-encodes top-level page images and skips soft-mask images → fixed by **D2**.
- Viewer has no zoom or search → fixed by **B2–B5**.
- Jobs run in the UI coroutine scope → fixed by **milestone 7** (§6.4).
- Config changes handled in the manifest instead of ViewModels → move state to ViewModels + `SavedStateHandle` during Phase 1, then remove `configChanges`.
