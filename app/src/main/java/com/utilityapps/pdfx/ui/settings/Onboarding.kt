package com.utilityapps.pdfx.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import kotlinx.coroutines.launch

/** 3-screen intro on the hero gradient. Show while !settings.onboarded; call onDone() (and set onboarded=true via SettingsStore.update). */
@Composable
fun Onboarding(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val pages = listOf(
        Triple(R.drawable.ic_lock, R.string.ob1_title, R.string.ob1_body),
        Triple(R.drawable.ic_organize, R.string.ob2_title, R.string.ob2_body),
        Triple(R.drawable.ic_search, R.string.ob3_title, R.string.ob3_body),
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxSize().background(PdfxTheme.colors.hero).systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.padding(top = 16.dp).size(72.dp))
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val (icon, title, body) = pages[i]
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(icon), null, Modifier.size(88.dp), tint = Color.White)
                Spacer(Modifier.height(24.dp))
                Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, color = Color.White, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
            }
        }
        Row(Modifier.padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(pages.size) { Box(Modifier.size(8.dp).clip(CircleShape).background(if (it == pager.currentPage) PdfxTheme.colors.primary else Color.White.copy(alpha = 0.35f))) }
        }
        val last = pager.currentPage == pages.lastIndex
        PrimaryButton(stringResource(if (last) R.string.ob_start else R.string.ob_next), { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } })
        if (!last) TextButton(onDone, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ob_skip), color = Color.White) }
    }
}
