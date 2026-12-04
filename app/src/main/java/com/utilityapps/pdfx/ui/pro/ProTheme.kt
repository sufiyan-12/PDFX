package com.utilityapps.pdfx.ui.pro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utilityapps.pdfx.R

/** True when the user is Pro. Provided once by PDFXTheme, so any composable can read it without plumbing. */
val LocalPro = compositionLocalOf { false }

/** Gold palette (Pro is gold everywhere, independent of the selected theme). Dark text sits on gold. */
object Gold {
    val Mid = Color(0xFFD4AF37)
    val Light = Color(0xFFF5D76E)
    val Dark = Color(0xFFB8860B)
    val Ink = Color(0xFF2B1D00) // text/icons on gold
    val gradient get() = Brush.linearGradient(listOf(Light, Mid, Dark))
    /** Gold readable as text/icons on a light (Dark) or dark (Light) surface. */
    fun accent(isDark: Boolean) = if (isDark) Light else Dark
}

/** Small gold crown disc, e.g. beside the brand/title when Pro or on a locked tool. */
@Composable
fun CrownBadge(size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(Gold.gradient), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_fs_crown), null, Modifier.size(size * 0.62f), tint = Gold.Ink)
    }
}

/** Gold "PRO" pill. */
@Composable
fun ProChip(modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).background(Gold.gradient).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.pro_chip), color = Gold.Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
    }
}

/** Home upsell for non-Pro users; renders nothing for Pro. */
@Composable
fun ProUpsellCard(modifier: Modifier = Modifier) {
    if (LocalPro.current) return
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Gold.gradient).clickable { ProStore.showDialog() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Gold.Ink.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_fs_crown), null, Modifier.size(24.dp), tint = Gold.Ink)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.pro_upsell_title), color = Gold.Ink, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.pro_upsell_sub), color = Gold.Ink.copy(alpha = .8f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Renders the Pro dialog whenever [ProStore.request] is set. Put once inside PDFXTheme. */
@Composable
fun ProHost() {
    val r = ProStore.request ?: return
    ProDialog(r)
}
