package com.utilityapps.pdfx.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import kotlinx.coroutines.launch

/** 3-screen intro. Show while !settings.onboarded; call onDone() (and set onboarded=true via SettingsStore.update). */
@Composable
fun Onboarding(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val pages = listOf(
        Triple(Icons.Default.Lock, R.string.ob1_title, R.string.ob1_body),
        Triple(Icons.Default.Build, R.string.ob2_title, R.string.ob2_body),
        Triple(Icons.Default.Search, R.string.ob3_title, R.string.ob3_body),
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val (icon, title, body) = pages[i]
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(24.dp))
                Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
        val last = pager.currentPage == pages.lastIndex
        Button({ if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(if (last) R.string.ob_start else R.string.ob_next))
        }
        if (!last) TextButton(onDone, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ob_skip)) }
    }
}
