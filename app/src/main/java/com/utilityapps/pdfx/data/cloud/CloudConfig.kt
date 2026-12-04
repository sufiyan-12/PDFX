package com.utilityapps.pdfx.data.cloud

/**
 * ALL cloud keys live here. Replace each "YOUR_..." placeholder (steps: docs/CLOUD_AND_AUTH.md).
 * While a placeholder is left, that provider shows "not configured" instead of crashing.
 * Google Drive needs no key here: Play services matches package + SHA-1 against the Android OAuth client of the Firebase project.
 * Redirect URI registered with Dropbox and OneDrive:  com.utilityapps.pdfx:/oauth/<dropbox|onedrive>
 */
object CloudConfig {
    /** Dropbox App Console > App key (no secret needed, PKCE). */
    const val DROPBOX_APP_KEY = "YOUR_DROPBOX_APP_KEY"
    /** Entra ID (Azure) > App registration > Application (client) ID. */
    const val MS_CLIENT_ID = "YOUR_AZURE_APPLICATION_CLIENT_ID"

    const val REDIRECT_SCHEME = "com.utilityapps.pdfx" // must match the intent-filter in AndroidManifest.xml
    fun redirectUri(k: CloudKind) = "$REDIRECT_SCHEME:/oauth/${k.slug}"

    fun clientId(k: CloudKind) = when (k) { CloudKind.GOOGLE -> ""; CloudKind.DROPBOX -> DROPBOX_APP_KEY; CloudKind.ONEDRIVE -> MS_CLIENT_ID }
    fun configured(k: CloudKind) = k == CloudKind.GOOGLE || !clientId(k).startsWith("YOUR_")
}
