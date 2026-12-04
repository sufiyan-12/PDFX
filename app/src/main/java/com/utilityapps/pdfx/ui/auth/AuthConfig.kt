package com.utilityapps.pdfx.ui.auth

import android.content.Context
import com.utilityapps.pdfx.R

/**
 * Sign-in keys (steps: docs/CLOUD_AND_AUTH.md). While a placeholder stays, that button shows a friendly "not configured" message.
 */
object AuthConfig {
    /** Google Cloud > Credentials > OAuth client of type "Web application" (NOT the Android one). Its Android twin must exist with your SHA-1. */
    const val GOOGLE_WEB_CLIENT_ID = "1071533646283-4v0buect14lbv1vvt88bqmmro6kdbh07.apps.googleusercontent.com"

    val googleConfigured get() = !GOOGLE_WEB_CLIENT_ID.startsWith("YOUR_")
}
