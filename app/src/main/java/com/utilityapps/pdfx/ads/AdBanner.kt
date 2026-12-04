package com.utilityapps.pdfx.ads

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize
import com.google.android.libraries.ads.mobile.sdk.banner.AdView
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError

/**
 * Anchored adaptive banner. Draws nothing until consent allows ads (and never for Pro), reserves its height up front
 * (no layout jump), fades in on load and collapses if loading fails. Only used on Home and Files.
 */
@Composable
fun AdBanner(modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current || !AdsManager.canShowAds) return
    var failed by remember { mutableStateOf(false) }
    if (failed) return
    BoxWithConstraints(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(top = 4.dp), // gap from tappable content above (policy)
        contentAlignment = Alignment.Center,
    ) {
        val context = LocalContext.current
        val widthDp = maxWidth.value.toInt()
        val adSize = remember(widthDp) { AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp) }
        val adView = remember { AdView(context) }
        var loaded by remember { mutableStateOf(false) }
        val alpha by animateFloatAsState(if (loaded) 1f else 0f, tween(400), label = "adFade")
        AndroidView(factory = { adView }, modifier = Modifier.fillMaxWidth().height(adSize.height.dp).alpha(alpha))
        LaunchedEffect(adSize) {
            adView.loadAd(BannerAdRequest.Builder(AdsConfig.BANNER, adSize).build(), object : AdLoadCallback<BannerAd> {
                override fun onAdLoaded(ad: BannerAd) { loaded = true }
                override fun onAdFailedToLoad(adError: LoadAdError) { failed = true }
            })
        }
        DisposableEffect(Unit) { onDispose { adView.destroy() } }
    }
}
