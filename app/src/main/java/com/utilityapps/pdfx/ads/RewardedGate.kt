package com.utilityapps.pdfx.ads

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R

internal tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Opt-in "watch an ad to use this once" button. Renders only when a rewarded ad is loaded (so never for Pro or without consent).
 * [onEarned] runs only after the SDK reports the reward as earned.
 */
@Composable
fun RewardedGate(onEarned: () -> Unit, modifier: Modifier = Modifier, accent: androidx.compose.ui.graphics.Color) {
    val activity = LocalContext.current.findActivity() ?: return
    LaunchedEffect(AdsManager.canShowAds) { AdsManager.preloadRewarded() } // startup preload is skipped for Pro and not retried after no-fill
    if (!AdsManager.rewardedReady || !AdsManager.canShowAds) return
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedButton({ AdsManager.showRewarded(activity, onEarned) }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(50)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_pro_play), null, tint = accent)
                Text(stringResource(R.string.pro_watch_ad))
            }
        }
        Text(stringResource(R.string.pro_watch_ad_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}
