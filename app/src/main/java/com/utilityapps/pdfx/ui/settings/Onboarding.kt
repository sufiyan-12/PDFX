package com.utilityapps.pdfx.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.pro.Gold
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import kotlinx.coroutines.launch

private val Ink = Color(0xFF212121)
private val Sub = Color(0xFF5F5F5F)

/** One pastel page: background gradient, an illustration, and copy. */
private class ObPage(val top: Color, val bottom: Color, val title: Int, val body: Int, val art: @Composable () -> Unit)

/** 4-screen intro. Show while !settings.onboarded; call onDone() (and set onboarded=true via SettingsStore.update). */
@Composable
fun Onboarding(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val pages = listOf(
        ObPage(Color(0xFFFFB3CC), Color(0xFFFFF1F6), R.string.ob_a_title, R.string.ob_a_body) { StackArt() },
        ObPage(Color(0xFFFFE2A8), Color(0xFFFFF7E3), R.string.ob_b_title, R.string.ob_b_body) { ToolsArt() },
        ObPage(Color(0xFFB5EEE4), Color(0xFFEAFBF8), R.string.ob_c_title, R.string.ob_c_body) { PrivacyArt() },
        ObPage(Color(0xFFD7C6F6), Color(0xFFF6F0FF), R.string.ob_d_title, R.string.ob_d_body) { ProArt() },
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Box(modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
            val p = pages[i]
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.top, p.bottom))).systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { p.art() }
                Text(stringResource(p.title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Ink, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(p.body), style = MaterialTheme.typography.bodyLarge, color = Sub, textAlign = TextAlign.Center)
                Spacer(Modifier.height(190.dp)) // room for the dots and button drawn on top
            }
        }
        if (!last) TextButton(onDone, Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(8.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.ob_skip), color = Sub) }
        Column(Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(horizontal = 24.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(pages.size) { Box(Modifier.height(8.dp).width(if (it == pager.currentPage) 22.dp else 8.dp).clip(CircleShape).background(if (it == pager.currentPage) PdfxTheme.colors.primary else Color.Black.copy(alpha = 0.15f))) }
            }
            PrimaryButton(stringResource(if (last) R.string.ob_start else R.string.ob_next), { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } })
            // Onboarding is where a paywall converts best; offer the plans without blocking the free path.
            if (last) TextButton({ onDone(); com.utilityapps.pdfx.ui.pro.ProStore.showDialog() }, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.ob_see_pro), color = com.utilityapps.pdfx.ui.pro.Gold.accent(false), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun StackArt() {
    val red = PdfxTheme.colors.primary
    Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(150.dp, 190.dp).rotate(-10f).shadow(8.dp, RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .7f), RoundedCornerShape(20.dp)))
        Box(Modifier.size(150.dp, 190.dp).rotate(8f).shadow(8.dp, RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .85f), RoundedCornerShape(20.dp)))
        Column(Modifier.size(160.dp, 200.dp).shadow(12.dp, RoundedCornerShape(22.dp)).background(Color.White, RoundedCornerShape(22.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.background(red, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 6.dp)) { Text("PDF", color = Color.White, fontWeight = FontWeight.Bold) }
            repeat(4) { Box(Modifier.fillMaxWidth(if (it == 3) .6f else 1f).height(8.dp).background(red.copy(alpha = .18f), CircleShape)) }
        }
    }
}

@Composable
private fun ToolsArt() {
    val tiles = listOf(
        R.drawable.ic_camera to R.string.ob_tile_scan, R.drawable.ic_convert to R.string.ob_tile_convert, R.drawable.ic_fs_edit to R.string.ob_tile_edit,
        R.drawable.ic_merge to R.string.ob_tile_merge, R.drawable.ic_compress to R.string.ob_tile_compress, R.drawable.ic_fs_more to R.string.ob_tile_more,
    )
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        tiles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { (icon, label) ->
                    Column(Modifier.size(92.dp).shadow(6.dp, RoundedCornerShape(20.dp)).background(Color.White, RoundedCornerShape(20.dp)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(icon), null, Modifier.size(30.dp), tint = PdfxTheme.colors.primary)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = Ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(text: String, tint: Color, border: Color) {
    Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).border(1.dp, border, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Ink)
        Icon(painterResource(R.drawable.ic_fs_check), null, Modifier.size(20.dp), tint = tint)
    }
}

@Composable
private fun PrivacyArt() {
    val teal = Color(0xFF1B9C85)
    Column(Modifier.widthIn(max = 320.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(120.dp).shadow(10.dp, CircleShape).background(Brush.linearGradient(listOf(Color(0xFF3DD6B5), teal)), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(56.dp), tint = Color.White)
        }
        Spacer(Modifier.height(6.dp))
        CheckRow(stringResource(R.string.ob_chk_offline), teal, Color(0xFFCFF3EC))
        CheckRow(stringResource(R.string.ob_chk_noaccount), teal, Color(0xFFCFF3EC))
        CheckRow(stringResource(R.string.ob_chk_private), teal, Color(0xFFCFF3EC))
    }
}

@Composable
private fun ProArt() {
    Column(Modifier.widthIn(max = 320.dp).shadow(10.dp, RoundedCornerShape(24.dp)).background(Color(0xFFFFFAEB), RoundedCornerShape(24.dp)).border(1.dp, Gold.Light, RoundedCornerShape(24.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(64.dp).background(Gold.gradient, CircleShape), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_fs_crown), null, Modifier.size(32.dp), tint = Gold.Ink) }
        Text(stringResource(R.string.ob_pro_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Gold.Dark)
        listOf(R.string.ob_pro_1, R.string.ob_pro_2, R.string.ob_pro_3, R.string.ob_pro_4).forEach {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_fs_check), null, Modifier.size(18.dp), tint = Gold.Dark)
                Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = Ink)
            }
        }
    }
}
