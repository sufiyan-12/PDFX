# PDFX ads plan (AdMob)

Principle: a document tool is used under time pressure and with private files. Ads must never sit between the user and their document.

## Formats and placement

| Format | Where | Rules |
|---|---|---|
| Adaptive banner | Bottom of **Home** and **Files** tabs only (Scaffold `bottomBar`, floating nav sits above it) | Fades in, collapses on failure, 4 dp gap from content. Never in viewer, camera, scan or any tool flow |
| Interstitial | Right after a tool flow is closed back to Home | At least 3 completed tool runs since the last one, 3 min cooldown, max 2 per session and 4 per day, never in the first 3 launches, none in the first 24 h after install, never on app start, never from the viewer |
| Rewarded | Opt-in button in the Pro dialog when a locked tool was tapped | "Watch an ad to use once": runs that one action. Only offered when an ad is already loaded |
| Native (optional, not wired) | File list, one per ~8 rows | `AdsConfig.NATIVE` test id is reserved. Copy `NativeAdCard` from AmpereCharge when wanted |

## Consent and privacy

- Google UMP SDK: `AdsManager.gatherConsent()` runs once per process, only after onboarding. Nothing initializes or loads before `canRequestAds()`.
- Content rating capped at PG. `AdsManager.showPrivacyOptions()` exists; add a Settings row when `privacyOptionsRequired` is true (EEA requirement, not yet in the UI).
- Play Console: update Data safety (advertising ID, ad interaction), and the privacy policy text ("documents are processed on-device" stays true; ads SDK collects its own data).
- Pro (any plan, or the debug fake) means: no consent form needed for ads, no SDK init, no preloads, no banner.

## Code map

- `ads/AdsConfig.kt`: all ids and caps (currently Google test ids).
- `ads/AdsManager.kt`: consent, SDK init, interstitial and rewarded preload, cap logic (`allowed(...)`).
- `ads/AdBanner.kt`, `ads/RewardedGate.kt`: composables.
- `App.kt`: calls `maybeShowInterstitial` when a ToolRun screen closes; `ToolScreen` calls `onToolRunCompleted()` when results appear.
- Manifest holds the AdMob `APPLICATION_ID` (test id).

## Before release

1. Create the AdMob app and 3 ad units (banner, interstitial, rewarded). Put ids in `AdsConfig` and the app id in `AndroidManifest.xml` and `AdsConfig.APP_ID`.
2. Never click your own live ads; use test devices.
3. Add the privacy options row in Settings.
4. Check the interstitial caps on a device (they are not unit-tested; `AdsManager.allowed` is pure and easy to test).
