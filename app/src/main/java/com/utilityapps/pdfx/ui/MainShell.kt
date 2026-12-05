package com.utilityapps.pdfx.ui

import com.utilityapps.pdfx.ui.components.LocalEntrance
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import com.utilityapps.pdfx.data.LibraryRepo
import com.utilityapps.pdfx.ui.home.HomeScreen
import com.utilityapps.pdfx.ui.home.ToolItem
import com.utilityapps.pdfx.ui.home.ToolsScreen
import com.utilityapps.pdfx.ui.library.LibraryScreen
import com.utilityapps.pdfx.ui.settings.SettingsScreen
import com.utilityapps.pdfx.ui.settings.SettingsStore
import com.utilityapps.pdfx.ads.AdBanner
import com.utilityapps.pdfx.ui.pro.Gold
import com.utilityapps.pdfx.ui.pro.LocalPro

/** Five tabs: Home, Files, Scan, Tools, Settings. Scan opens the scan flow instead of selecting a tab. */
@Composable
fun MainShell(
    tools: List<ToolItem>,
    repo: LibraryRepo,
    settings: SettingsStore,
    onTool: (String) -> Unit,
    onOpenFile: (Uri) -> Unit,
    onCloud: () -> Unit = {},
    tabState: androidx.compose.runtime.MutableIntState = rememberSaveable { mutableIntStateOf(0) },
) {
    var tab by tabState
    var recents by remember { mutableStateOf(emptyList<LibFile>()) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(tab, version) { recents = repo.list(recentsOnly = true, limit = 20).filter { java.io.File(it.path).exists() }.take(10) }
    val tabs = listOf(R.string.nav_home to R.drawable.ic_home, R.string.nav_files to R.drawable.ic_folder, R.string.nav_scan to R.drawable.ic_camera, R.string.nav_tools to R.drawable.ic_organize, R.string.nav_settings to R.drawable.ic_settings)
    var from by remember { mutableIntStateOf(tab) }
    var loaded by remember { mutableStateOf(setOf(tab)) }
    LaunchedEffect(tab) { loaded += tab }
    LaunchedEffect(Unit) { for (i in listOf(3, 1, 4)) { delay(500); loaded += i } }
    // Every tab now sits on the plain page background, so a light page needs dark status icons.
    val view = LocalView.current
    val lightBar = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(lightBar) {
        val c = WindowCompat.getInsetsController((view.context as android.app.Activity).window, view)
        c.isAppearanceLightStatusBars = lightBar
        onDispose { c.isAppearanceLightStatusBars = false }
    }
    var navVisible by remember { mutableStateOf(true) }
    LaunchedEffect(tab) { navVisible = true }
    // Swiping up (content moves forward) collapses the bar; swiping back down expands it.
    val hider = remember {
        object : NestedScrollConnection {
            var run = 0f // distance scrolled in the current direction, so slow drags still trigger
            // Only content that actually moved counts: on a page too short to scroll the bar never hides (it could not be brought back).
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y * run < 0f) run = 0f
                run += consumed.y
                if (run < -40f) navVisible = false else if (run > 40f) navVisible = true
                return Offset.Zero
            }
        }
    }
    // Banner only on Home and Files (never viewer/camera/tool flows); as bottomBar it shrinks the content so the floating nav sits above it.
    Scaffold(bottomBar = { if (tab == 0 || tab == 1) AdBanner() }) { pad ->
        Box(Modifier.fillMaxSize().nestedScroll(hider)) {
            val m = Modifier.padding(pad)
            // Tabs stay composed once visited (and are pre-warmed one by one), so switching only measures and draws.
            KeepAlive(0, tab, from, loaded) { HomeScreen(tools, recents, onTool, onOpenFile, m, repo = repo, onChanged = { version++ }, onCloud = onCloud) }
            KeepAlive(1, tab, from, loaded) { LibraryScreen(repo, onOpenFile, m.padding(bottom = NAV_SPACE), onScan = { onTool("Scan") }, onImagesToPdf = { onTool("ImagesToPdf") }, onCloud = onCloud) }
            KeepAlive(3, tab, from, loaded) { ToolsScreen(tools, onTool, m) }
            KeepAlive(4, tab, from, loaded) { SettingsScreen(settings, m) }
            val show by animateFloatAsState(if (navVisible) 1f else 0f, tween(280), label = "navShow")
            if (show > 0f) GlassNav(tabs, tab, { from = tab; tab = it }, { onTool("Scan") }, Modifier.padding(bottom = pad.calculateBottomPadding()).align(Alignment.BottomCenter).graphicsLayer {
                alpha = show; scaleX = .6f + .4f * show; scaleY = scaleX; transformOrigin = TransformOrigin(.5f, 1f); translationY = (1f - show) * 24.dp.toPx()
            })
        }
    }
}

internal val NAV_SPACE = 80.dp

@Composable
private fun KeepAlive(index: Int, current: Int, from: Int, loaded: Set<Int>, content: @Composable () -> Unit) {
    if (index !in loaded) return
    var tick by remember { mutableIntStateOf(if (index == current) 1 else 0) }
    var counted by remember { mutableStateOf(false) } // the initial tab's first entrance is already covered by tick = 1
    LaunchedEffect(index == current) { if (index == current && counted) tick++ else counted = true }
    // Fade-through (old fades out before the new fades in) plus a short slide: the new tab enters from the side it lies on, the old one leaves towards its side.
    val p by animateFloatAsState(if (index == current) 1f else 0f, tween(260), label = "tabShow")
    val dir = Integer.signum(if (index == current) index - from else index - current)
    Box(
        Modifier.layout { m, c ->
            if (index == current || p > 0f) m.measure(c).let { q -> layout(q.width, q.height) { q.place(0, 0) } } else layout(0, 0) {}
        }.graphicsLayer { alpha = ((p - .35f) / .65f).coerceIn(0f, 1f); translationX = dir * (1f - p) * 48.dp.toPx() },
    ) { CompositionLocalProvider(LocalEntrance provides tick) { content() } }
}

/** Floating white capsule nav: Scan sits inside it as a circle, and a bubble slides behind the selected tab. */
@Composable
private fun GlassNav(tabs: List<Pair<Int, Int>>, selected: Int, onTab: (Int) -> Unit, onScan: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
        Box(Modifier.fillMaxWidth().height(68.dp).shadow(12.dp, CircleShape).clip(CircleShape).background(cs.surface).border(1.dp, cs.outline.copy(alpha = .12f), CircleShape)) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, (label, icon) ->
                    if (i == 2) {
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(54.dp).clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(cs.primary, cs.tertiary)))
                                    .then(if (LocalPro.current) Modifier.border(2.5.dp, Gold.gradient, CircleShape) else Modifier) // gold ring when Pro
                                    .clickable(onClickLabel = stringResource(label), onClick = onScan),
                                contentAlignment = Alignment.Center,
                            ) { Icon(painterResource(icon), null, tint = cs.onPrimary, modifier = Modifier.size(28.dp)) }
                        }
                    } else {
                        val sel = selected == i
                        val tint by animateColorAsState(if (sel) cs.primary else cs.onSurfaceVariant, label = "tint")
                        // Bouncy pop on selection: the bubble springs in from 0 with overshoot.
                        val pop by animateFloatAsState(if (sel) 1f else 0f, spring(dampingRatio = .35f, stiffness = 500f), label = "pop")
                        Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(label)) { onTab(i) }, contentAlignment = Alignment.Center) {
                            Box(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 8.dp).graphicsLayer { scaleX = pop; scaleY = pop; alpha = pop.coerceIn(0f, 1f) }.clip(CircleShape).background(if (LocalPro.current) Gold.Mid.copy(alpha = .28f) else cs.primary.copy(alpha = .14f)))
                            Column(Modifier.graphicsLayer { scaleX = 1f + .12f * pop; scaleY = scaleX }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(painterResource(icon), null, tint = tint)
                                Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = tint)
                            }
                        }
                    }
                }
            }
        }
    }
}
