package com.utilityapps.pdfx.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.rewarded.OnUserEarnedRewardListener
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardItem
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAd
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAdEventCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.utilityapps.pdfx.ui.pro.ProStore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * UMP consent, one-time SDK init, interstitial and rewarded preloading. Singleton (no DI in this app); App calls [gatherConsent] once.
 * Nothing loads before consent allows it, and nothing loads or shows for Pro users.
 */
object AdsManager {
    private lateinit var app: Context
    private lateinit var consent: ConsentInformation
    private val initStarted = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())

    private var sdkReady by mutableStateOf(false)
    /** The gate for every ad composable and load: consent given, SDK up, user not Pro. */
    val canShowAds: Boolean get() = sdkReady && !ProStore.isPro

    var privacyOptionsRequired by mutableStateOf(false); private set
    var rewardedReady by mutableStateOf(false); private set

    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var loadingI = false
    private var loadingR = false

    // Session/frequency state. shortcut: SharedPreferences ints/longs, not a DB; fine for caps.
    private val prefs get() = app.getSharedPreferences("pdfx_ads", Context.MODE_PRIVATE)
    private var runsSinceAd = 0
    private var shownThisSession = 0

    /** Call once per process, after onboarding, from an Activity context. */
    fun gatherConsent(activity: Activity) {
        if (!::app.isInitialized) {
            app = activity.applicationContext
            consent = UserMessagingPlatform.getConsentInformation(app)
            prefs.edit().putInt("launches", prefs.getInt("launches", 0) + 1).apply()
        }
        consent.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            { UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { refresh() } },
            { refresh() },
        )
        refresh() // consent from a previous launch may already allow ads
    }

    fun showPrivacyOptions(activity: Activity) = UserMessagingPlatform.showPrivacyOptionsForm(activity) { refresh() }

    private fun refresh() {
        privacyOptionsRequired = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (consent.canRequestAds() && initStarted.compareAndSet(false, true)) {
            Thread { // init off the main thread (can ANR)
                val cfg = RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_PG).build()
                MobileAds.initialize(app, InitializationConfig.Builder(AdsConfig.APP_ID).setRequestConfiguration(cfg).build()) {
                    main.post { sdkReady = true; preloadInterstitial(); preloadRewarded() }
                }
            }.start()
        }
    }

    // ---- interstitial -------------------------------------------------------------------------------------------
    /** Count one finished tool run (results produced). Does not show anything. */
    fun onToolRunCompleted() { runsSinceAd++ }

    private fun preloadInterstitial() {
        if (interstitial != null || loadingI || !canShowAds) return
        loadingI = true
        InterstitialAd.load(AdRequest.Builder(AdsConfig.INTERSTITIAL).build(), object : AdLoadCallback<InterstitialAd> {
            override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad; loadingI = false }
            override fun onAdFailedToLoad(adError: LoadAdError) { loadingI = false }
        })
    }

    /**
     * Call at a natural break only (a tool flow was just closed back to Home). Shows at most one ad when the caps allow;
     * never from the viewer, camera or mid-flow.
     */
    fun maybeShowInterstitial(activity: Activity) {
        if (!::app.isInitialized || !canShowAds) return
        val ad = interstitial ?: return preloadInterstitial()
        val now = System.currentTimeMillis()
        val p = prefs
        val today = now / DAY_MS
        val shownToday = if (p.getLong("day", 0) == today) p.getInt("today", 0) else 0
        val installedAt = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).firstInstallTime }.getOrDefault(now)
        if (!allowed(runsSinceAd, p.getLong("last", 0), now, p.getInt("launches", 0), shownToday, installedAt, shownThisSession)) return
        interstitial = null; runsSinceAd = 0; shownThisSession++
        p.edit().putLong("last", now).putLong("day", today).putInt("today", shownToday + 1).apply()
        ad.adEventCallback = object : InterstitialAdEventCallback {
            override fun onAdDismissedFullScreenContent() = preloadInterstitial()
            override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) = preloadInterstitial()
        }
        ad.show(activity)
    }

    // ---- rewarded -----------------------------------------------------------------------------------------------
    fun preloadRewarded() {
        if (rewarded != null || loadingR || !canShowAds) return
        loadingR = true
        RewardedAd.load(AdRequest.Builder(AdsConfig.REWARDED).build(), object : AdLoadCallback<RewardedAd> {
            override fun onAdLoaded(ad: RewardedAd) { rewarded = ad; loadingR = false; rewardedReady = true }
            override fun onAdFailedToLoad(adError: LoadAdError) { loadingR = false }
        })
    }

    /** Opt-in only (Pro dialog). [onEarned] runs on the main thread only when the SDK reports the reward as earned. */
    fun showRewarded(activity: Activity, onEarned: () -> Unit) {
        val ad = rewarded ?: return
        rewarded = null; rewardedReady = false
        ad.adEventCallback = object : RewardedAdEventCallback {
            override fun onAdDismissedFullScreenContent() = preloadRewarded()
            override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) = preloadRewarded()
        }
        ad.show(activity, object : OnUserEarnedRewardListener {
            override fun onUserEarnedReward(reward: RewardItem) { main.post(onEarned) }
        })
    }

    private const val DAY_MS = 86_400_000L

    /** Pure cap logic, unit-testable. */
    internal fun allowed(runs: Int, lastAt: Long, now: Long, launches: Int, shownToday: Int, installedAt: Long, shownSession: Int) =
        runs >= AdsConfig.RUNS_BETWEEN_INTERSTITIALS && launches >= AdsConfig.MIN_LAUNCHES && now - lastAt >= AdsConfig.MIN_GAP_MS &&
            shownToday < AdsConfig.MAX_PER_DAY && now - installedAt >= AdsConfig.INSTALL_GRACE_MS && shownSession < AdsConfig.MAX_PER_SESSION
}
