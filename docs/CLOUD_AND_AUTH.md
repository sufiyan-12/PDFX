# Cloud storage and sign-in

Competitor notes are from product knowledge of the public apps, not re-verified in a browser this session.

## What competitors do

| Feature | Acrobat | Xodo | WPS Office | Foxit |
|---|---|---|---|---|
| Google Drive / Dropbox / OneDrive browse + open | Yes (plus Adobe cloud, Box) | Yes (Drive, Dropbox, OneDrive, Box) | Yes (Drive, Dropbox, OneDrive, own WPS Cloud) | Yes (Drive, Dropbox, OneDrive, Box, SharePoint) |
| Several accounts per provider | Yes | Yes | Yes | Yes |
| Edit and save back to the same file | Yes | Yes (sync on save) | Yes | Yes |
| "Save to cloud" after an action | Yes | Yes | Yes | Yes |
| Auto-sync / auto-upload | Adobe cloud | Pro (Xodo Drive / auto-sync) | WPS Cloud | Pro |
| Sign-in | Adobe ID, Google, Facebook, Apple | Google/Xodo account | Google, Facebook, WPS account | Foxit ID, Google |
| Guest use | Limited | Yes | Yes | Yes |
| Where gated | Cloud features partly free, sync/collab paid | Multi-account/sync paid | Cloud quota + ads removal | Pro |

Common pattern: a "Cloud" entry on the Files tab listing accounts, a folder browser, tap opens, long-press/menu offers upload and delete, and a "Save to..." step after export. Sign-in is optional and mostly unlocks sync.

## What PDFX implements

- Google Drive uses only `drive.file`: browse/open/overwrite files PDFX saved; any other Drive file opens via the Android system picker.
- `data/cloud`: `CloudProvider` (list, download, upload, delete), Google Drive v3, Dropbox API v2, OneDrive via Microsoft Graph over plain `HttpURLConnection`, no SDKs, no client secrets. Dropbox and OneDrive: OAuth2 code flow with PKCE in the system browser, tokens refresh automatically. Google Drive: Play services `AuthorizationClient` (Google blocks custom-scheme redirects for new Android clients), which also refreshes tokens silently per account.
- `ui/cloud`: Cloud screen (Files tab cloud icon, and "Open from cloud" in the add menu): accounts with connect/disconnect, folder browser, tap a PDF to open it, Word/Excel/PowerPoint go to their converter tool, images to Images to PDF, delete per file. "Save to cloud" in the file action sheet and in every tool result sheet.
- Pro hook: `CloudPro.requirePro` in `ui/cloud/CloudOps.kt` (wired to `ProStore` in `App.kt`, switched off by `ProConfig.CLOUD_SYNC_PRO = false`). Gates: connecting a second account, auto-upload of finished results to an account root. Auto-upload stops if Pro lapses; a failed auto-upload shows a toast.
- Errors: offline and expired-session failures show a plain message (`cloudError` in `CloudOps.kt`); a revoked refresh token asks the user to reconnect.
- `ui/auth`: Google (Credential Manager, Sign in with Google) and "Continue as guest". Offered once after onboarding, and from the profile row at the top of Settings (avatar, name, email, sign out). Profile stored locally in `AuthStore` (SharedPreferences), no backend.
- Without keys everything builds and runs; each button shows a "not configured" message.

Limits: Drive `drive.file` can only overwrite files this app created (tagged with `appProperties pdfx=1`), so saving over a file you opened from Drive creates a copy. Uploads are single in-memory requests for Drive/Dropbox (fine below ~50 MB), chunked for OneDrive. Tokens are in app-private SharedPreferences, excluded from backup.

## Setup checklist

Application id `com.utilityapps.pdfx`. Redirect URIs (scheme declared in `AndroidManifest.xml`): `com.utilityapps.pdfx:/oauth/dropbox`, `com.utilityapps.pdfx:/oauth/onedrive`. Google needs none.

SHA-1 fingerprints (`./gradlew signingReport`):
- debug (this machine's `~/.android/debug.keystore`): `50:3A:14:E6:7C:5D:EC:02:51:44:B7:40:6D:EF:C7:FA:0A:4D:BE:6E`
- upload key (`~/pdfx-signing/pdfx-upload.jks`): `1C:AE:BB:0E:68:A1:93:2C:1D:5D:75:DC:68:77:D6:14:37:E9:2D:F7`
- Play App Signing key: Play Console > Test and release > App integrity (Play re-signs store installs with it).

### 1. Google (Sign in with Google + Drive), project `modified-silo-516617-f3`
1. Firebase console > Project settings > your Android app > **Add fingerprint**: all three SHA-1s above. This creates the Android OAuth clients. Re-download `google-services.json` into `app/` (it should then list `client_type: 1` entries; today it only has the web client, so Google sign-in fails with a developer error).
2. Google Cloud console (same project) > APIs & Services > Library: enable **Google Drive API**.
3. OAuth consent screen (Google Auth Platform) > Data access: add `.../auth/drive.file` (non-sensitive, no security assessment). Branding: app name, support email, logo, privacy policy URL (`docs/privacy-policy.html` once hosted).
4. PDFX deliberately does not request `drive.readonly` (restricted scope: paid security assessment). The in-app Drive browser shows only files PDFX saved; other Drive files open through the system picker (Files > Add > Open a PDF > Drive), which needs no scope. Publish the consent screen to Production; brand verification for a non-sensitive scope is light.
5. `AuthConfig.GOOGLE_WEB_CLIENT_ID` already holds the web client from `google-services.json`. Nothing to set in `CloudConfig` for Google.

### 2. Dropbox App Console
1. dropbox.com/developers/apps > Create app > Scoped access > **Full Dropbox**.
2. Permissions tab: enable `files.metadata.read`, `files.content.read`, `files.content.write`, `account_info.read`, then Submit.
3. Settings tab: under OAuth 2 Redirect URIs add exactly `com.utilityapps.pdfx:/oauth/dropbox` (PKCE allows custom schemes). Copy **App key** into `CloudConfig.DROPBOX_APP_KEY`. No secret is used.
4. Development status allows 500 users; apply for production before release.

### 3. Microsoft Entra ID (Azure) for OneDrive
1. entra.microsoft.com > App registrations > New registration. Supported account types: **Accounts in any organizational directory and personal Microsoft accounts**.
2. Authentication > Add a platform > **Mobile and desktop applications** > custom redirect URI `com.utilityapps.pdfx:/oauth/onedrive`. Set "Allow public client flows" to Yes.
3. API permissions > Microsoft Graph > Delegated: `Files.ReadWrite`, `User.Read`, `offline_access`.
4. Copy **Application (client) ID** into `CloudConfig.MS_CLIENT_ID`. Publisher verification is needed only for organisation accounts that block unverified apps.

### 4. Wire-up in the repo
- `data/cloud/CloudConfig.kt`: Dropbox app key and Microsoft client id. While a `YOUR_...` placeholder remains, that button says "not configured".
- `ui/auth/AuthConfig.kt`: Google web client id (set).
- Pro: `ProConfig.CLOUD_SYNC_PRO` turns the cloud gates on or off.
- Privacy policy and data-safety form: mention the Google profile (name, email, photo, kept on device) and cloud file access (files are only transferred between the device and the user's own cloud account).
