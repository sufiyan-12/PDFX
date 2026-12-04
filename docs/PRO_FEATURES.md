# PDFX Pro: feature research and gating

Competitor survey is from general product knowledge (Adobe Acrobat, Xodo, Smallpdf, WPS Office, iLovePDF, Foxit), not a live check of their current pricing pages. Re-verify before marketing claims.

## What competitors put behind Pro (ranked by how often it appears and how much users pay for it)

| # | Pro feature | Seen in | In PDFX? | PDFX tier |
|---|---|---|---|---|
| 1 | Remove ads | WPS, Xodo, iLovePDF, Foxit | Done (ads are new) | **Pro** |
| 2 | OCR / searchable PDF | Acrobat, Smallpdf, iLovePDF, WPS, Foxit | Yes (C3/C4). Plain text extract free | Extract text **free**, searchable PDF output **Pro** (gated) |
| 3 | Edit existing text | Acrobat, Foxit, WPS, Xodo | Yes (ReplaceText) | **Pro** (gated) |
| 4 | Redact | Acrobat, Foxit | Yes (Redact) | **Pro** (gated) |
| 5 | Convert PDF to Word/Excel/PPT and back | Acrobat, Smallpdf, iLovePDF, WPS | In progress (other agent) | Free with limits TBD by that work |
| 6 | Unlimited batch / bigger files | Smallpdf, iLovePDF (free = 1-2 tasks/hour) | Yes (merge, images to PDF) | Free up to 10 files per batch, unlimited **Pro** (gated) |
| 7 | Password and permissions (restrict print/copy/edit) | Acrobat, Foxit, Smallpdf | Yes (Lock, Permissions) | Lock (open password) free, Permissions **Pro** (gated) |
| 8 | Sanitize / strip hidden data | Acrobat | Yes (Sanitize) | **Pro** (gated) |
| 9 | Stamps | Acrobat, Xodo, Foxit | Yes (Stamp) | **Pro** (gated) |
| 10 | Cloud sync / drive integration | Acrobat, Xodo, WPS, Smallpdf | In progress (other agent) | **Pro** flag only: `ProConfig.CLOUD_SYNC_PRO`, read `ProStore.isPro` |
| 11 | E-sign (own signature) | Acrobat, Smallpdf, Foxit | Yes (Sign) | Free (it is the viral hook) |
| 12 | Compress to target size | Smallpdf, iLovePDF | Yes (Compress) | Free |
| 13 | Watermark | Smallpdf, iLovePDF, Foxit | Yes (Watermark) | Free |
| 14 | Request signatures from others, AI chat/summaries, collaboration/comments, cross-device sync | Acrobat, Smallpdf | No | Not planned: needs a backend |
| 15 | Priority support, early features | Most | n/a | Marketing text only |

## Where gating lives (all in code)

- `ui/pro/ProConfig.kt`: `PRO_TOOLS`, `FREE_BATCH_LIMIT`, `SEARCHABLE_PDF_PRO`, `CLOUD_SYNC_PRO`, Play product ids.
- Pro tools open the Pro dialog from `App.kt` (`onTool`); the dialog offers a rewarded ad for one free use.
- Batch cap: `ToolScreen.add()`. Searchable chip: `ToolScreen.setSearchable()` (covers the scan, camera and image options).
- Locked tools show a small gold crown in tool lists (`ToolRow`).
- Ads are never loaded or shown when `ProStore.isPro` (`AdsManager.canShowAds`).

## Pro look and feel (one value, `LocalPro`, provided by `PDFXTheme`)

- Home: gold crown disc replaces the outline crown; upsell card hidden.
- Nav: gold ring on the Scan button and gold-tinted selected tab bubble.
- Material `secondaryContainer` (selected chips etc.) is gold-tinted app-wide.
- Settings: banner turns gold with a PRO chip.

## Not done (kept realistic)

- Compress/OCR/watermark per-day limits, batch limits for tools that were not touched, and server-side receipt validation. Entitlement is trusted from the local Play Billing query (fine for a no-backend app; revisit if piracy matters).
- Watermark and compress stay free on purpose: they are the acquisition tools.
