package com.utilityapps.pdfx.ads

import com.utilityapps.pdfx.BuildConfig

/**
 * All ad ids and caps in one place. Debug builds use Google's public TEST ids (safe to click); release builds use the real PDFX ad units.
 * Never click live ads yourself. The manifest APPLICATION_ID is set per build type in app/build.gradle.kts and must match APP_ID.
 */
object AdsConfig {
    val APP_ID = if (BuildConfig.DEBUG) "ca-app-pub-3940256099942544~3347511713" else "ca-app-pub-4757376107194600~8634761697"
    val BANNER = if (BuildConfig.DEBUG) "ca-app-pub-3940256099942544/9214589741" else "ca-app-pub-4757376107194600/7297629292"
    val INTERSTITIAL = if (BuildConfig.DEBUG) "ca-app-pub-3940256099942544/1033173712" else "ca-app-pub-4757376107194600/9561277666"
    val REWARDED = if (BuildConfig.DEBUG) "ca-app-pub-3940256099942544/5224354917" else "ca-app-pub-4757376107194600/6935114328"

    // Interstitial caps (see docs/ADS_PLAN.md).
    const val RUNS_BETWEEN_INTERSTITIALS = 3   // completed tool runs needed before one can show
    const val MIN_LAUNCHES = 4                 // never during the first 3 sessions
    const val MIN_GAP_MS = 3 * 60_000L         // cooldown between interstitials
    const val MAX_PER_DAY = 4
    const val MAX_PER_SESSION = 2
    const val INSTALL_GRACE_MS = 24 * 60 * 60_000L
}
