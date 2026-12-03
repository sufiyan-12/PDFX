package com.utilityapps.pdfx.ui.home

import com.utilityapps.pdfx.ui.components.cardEntrance
import com.utilityapps.pdfx.ui.NAV_SPACE
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import com.utilityapps.pdfx.data.LibraryRepo
import com.utilityapps.pdfx.ui.library.FileSheet
import com.utilityapps.pdfx.ui.library.FileSheets
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.library.uri
import com.utilityapps.pdfx.ui.theme.PdfxTheme

internal fun ToolCategory.titleRes() = when (this) {
    ToolCategory.SCAN -> R.string.cat_scan; ToolCategory.ORGANIZE -> R.string.cat_organize; ToolCategory.OPTIMIZE -> R.string.cat_optimize
    ToolCategory.CONVERT_TO -> R.string.cat_convert_to; ToolCategory.CONVERT_FROM -> R.string.cat_convert_from; ToolCategory.EDIT -> R.string.cat_edit
    ToolCategory.SIGN_FORMS -> R.string.cat_sign; ToolCategory.SECURITY -> R.string.cat_security; ToolCategory.OCR -> R.string.cat_ocr; ToolCategory.IMAGE -> R.string.cat_image
}

// Fixed hue per category; shown at low alpha behind the icon, label always present so colour is never the only cue.
internal fun ToolCategory.tint() = Color(when (this) {
    ToolCategory.SCAN -> 0xFFC62828; ToolCategory.ORGANIZE -> 0xFF1565C0; ToolCategory.OPTIMIZE -> 0xFF2E7D32
    ToolCategory.CONVERT_TO -> 0xFFEF6C00; ToolCategory.CONVERT_FROM -> 0xFF6A1B9A; ToolCategory.EDIT -> 0xFF00838F
    ToolCategory.SIGN_FORMS -> 0xFFAD1457; ToolCategory.SECURITY -> 0xFF37474F; ToolCategory.OCR -> 0xFF4E342E; ToolCategory.IMAGE -> 0xFF558B2F
})

private val QUICK = listOf("Scan", "ImagesToPdf", "TextToPdf", "Merge", "Split", "Compress", "PdfToImages")

/** Hero + search, 4x2 quick actions (last = More sheet), Open PDF, recents. Tools are injected so App.kt owns the registry. */
@Composable
fun HomeScreen(
    tools: List<ToolItem>,
    recents: List<LibFile>,
    onTool: (String) -> Unit,
    onOpenFile: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    onPro: () -> Unit = {},
    repo: LibraryRepo,
    onChanged: () -> Unit = {},
) {
    var fileSheet by remember { mutableStateOf<Pair<FileSheet, LibFile>?>(null) }
    val folders by produceState(emptyList<String>(), fileSheet) { value = repo.folders() }
    var query by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(false) }
    val shown = remember(tools, query) { searchTools(tools, query) }
    val quick = remember(tools) { QUICK.mapNotNull { id -> tools.firstOrNull { it.id == id } } }
    val byCat = remember(tools) { tools.groupBy { it.category } }
    val scroll = rememberScrollState()
    Column(modifier) {
        // Top bar: menu (all tools), search, Pro. While searching, menu and Pro collapse so the field takes the full width.
        val focus = LocalFocusManager.current
        var focused by remember { mutableStateOf(false) }
        val searching = focused || query.isNotEmpty()
        // Pinned; a shadow only below the bar fades in over the first 40dp of scrolling (read in the draw phase, so no recomposition).
        Box(Modifier.fillMaxWidth().zIndex(1f).drawBehind {
            val t = (scroll.value / 40.dp.toPx()).coerceIn(0f, 1f)
            if (t > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .12f * t), Color.Transparent), startY = size.height, endY = size.height + 10.dp.toPx()), topLeft = Offset(0f, size.height), size = Size(size.width, 10.dp.toPx()))
        }.background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(!searching, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                IconButton({ more = true }) { Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.home2_menu)) }
            }
            ToolSearchField(query, { query = it }, Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                leading = if (searching) ({ IconButton({ query = ""; focus.clearFocus() }) { Icon(painterResource(R.drawable.ic_tf_arrow_back), stringResource(R.string.ui_back)) } }) else null,
                trailing = if (searching) ({ IconButton({ query = "" }) { Icon(painterResource(R.drawable.ic_sv_close), stringResource(R.string.cd_close)) } }) else null)
            AnimatedVisibility(!searching, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                IconButton(onPro) { Icon(painterResource(R.drawable.ic_fs_crown), stringResource(R.string.home2_pro), tint = Color(0xFFF2A900)) }
            }
        }
        }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 30.dp + NAV_SPACE + 80.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (query.isNotBlank()) {
                if (shown.isEmpty()) Text(stringResource(R.string.home_no_tools), color = MaterialTheme.colorScheme.onSurfaceVariant)
                shown.forEach { ToolRow(it) { onTool(it.id) } }
            } else {
                if (recents.isNotEmpty()) {
                    Column(Modifier.cardEntrance(0).padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.home_recent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    // Bleeds to the screen edge so the row visibly scrolls.
                    LazyRow(Modifier.layout { m, c -> val p = m.measure(c.copy(maxWidth = c.maxWidth + 16.dp.roundToPx())); layout(c.maxWidth, p.height) { p.place(0, 0) } },
                        horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 2.dp)) { items(recents, key = { it.path }) { f -> RecentCard(f, { fileSheet = FileSheet.ROW to f }) { onOpenFile(f.uri()) } } }
                    }
                }
                Box(Modifier.cardEntrance(1)) { ToolCard(stringResource(R.string.home2_top_picks), MaterialTheme.colorScheme.primary, quick.size) {
                    (quick + null).chunked(4).forEachIndexed { r, row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEachIndexed { i, t ->
                                if (t != null) QuickTile(t.label, t.icon, t.category.tint(), Modifier.weight(1f), r * 4 + i) { onTool(t.id) }
                                else QuickTile(stringResource(R.string.home2_more), R.drawable.ic_organize, MaterialTheme.colorScheme.primary, Modifier.weight(1f), r * 4 + i) { more = true }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } }
                Box(Modifier.cardEntrance(2)) { CategoryCard(R.string.home2_compress_optimize, byCat[ToolCategory.OPTIMIZE], onTool) }
                Row(Modifier.cardEntrance(3), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CodeCard(R.string.home2_scan_qr, R.drawable.ic_qr, Modifier.weight(1f)) { onTool("QrScan") }
                    CodeCard(R.string.home2_scan_barcode, R.drawable.ic_barcode, Modifier.weight(1f)) { onTool("QrScan:bar") }
                }
                Box(Modifier.cardEntrance(4)) { CategoryCard(R.string.home2_convert_to, byCat[ToolCategory.CONVERT_TO], onTool) }
                Box(Modifier.cardEntrance(5)) { CategoryCard(R.string.home2_convert_from, byCat[ToolCategory.CONVERT_FROM], onTool) }
                Box(Modifier.cardEntrance(6)) { CategoryCard(R.string.home2_image_tools, byCat[ToolCategory.IMAGE], onTool) }
                Column(Modifier.cardEntrance(7).fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Image(painterResource(R.drawable.ic_logo), null, Modifier.size(44.dp))
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.fs_ob_tagline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
    if (more) PdfxSheet({ more = false }, stringResource(R.string.home2_more_title), tall = true) {
        var q by remember { mutableStateOf("") }
        ToolSearchField(q, { q = it })
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            ToolSections(tools, q) { more = false; onTool(it) }
        }
    }
    FileSheets(fileSheet, { fileSheet = it }, repo, folders, { onOpenFile(it.uri()) }, onChanged)
}

@Composable
private fun QuickTile(label: String, icon: Int, tint: Color, modifier: Modifier, seed: Int = 0, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedIconTile(icon, tint, 56.dp, seed)
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Tile whose icon gently bobs and pulses; seed staggers neighbours so the grid ripples instead of moving in lockstep. */
@Composable
private fun AnimatedIconTile(icon: Int, tint: Color, size: Dp, seed: Int) {
    val t = rememberInfiniteTransition(label = "icon")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse, StartOffset(seed * 140 % 1800)), label = "p")
    Box(Modifier.size(size).background(Brush.linearGradient(listOf(tint.copy(alpha = 0.26f), tint.copy(alpha = 0.08f))), RoundedCornerShape(size / 3.2f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size / 2).graphicsLayer {
            translationY = -3.dp.toPx() * p; scaleX = 1f + 0.1f * p; scaleY = scaleX; rotationZ = (p - 0.5f) * 8f
        }, tint = tint)
    }
}

/** Light tinted-gradient surface with faint concentric rings in the corner as an infographic backdrop. */
@Composable
private fun GradientCard(tint: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val surface = MaterialTheme.colorScheme.surface
    val body: @Composable () -> Unit = {
        Column(Modifier.background(Brush.linearGradient(listOf(tint.copy(alpha = 0.16f), tint.copy(alpha = 0.04f)))).drawBehind {
            for (i in 1..3) drawCircle(tint.copy(alpha = 0.07f), radius = 28.dp.toPx() * i, center = Offset(size.width, 0f), style = Stroke(1.5.dp.toPx()))
            // Dot grid bottom-left and rising bars bottom-right: purely decorative chart motifs.
            val d = 10.dp.toPx()
            for (x in 0 until 6) for (y in 0 until 3) drawCircle(tint.copy(alpha = 0.12f), 1.5.dp.toPx(), Offset(12.dp.toPx() + x * d, size.height - 12.dp.toPx() - y * d))
            val bw = 7.dp.toPx()
            listOf(10, 18, 14, 26).forEachIndexed { i, f ->
                val h = f.dp.toPx()
                drawRoundRect(tint.copy(alpha = 0.10f), Offset(size.width - 20.dp.toPx() - (3 - i) * (bw + 4.dp.toPx()), size.height - 10.dp.toPx() - h), androidx.compose.ui.geometry.Size(bw, h), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            }
        }, content = content)
    }
    val colors = CardDefaults.cardColors(containerColor = surface)
    val border = BorderStroke(1.dp, tint.copy(alpha = 0.25f))
    if (onClick != null) Card(onClick, modifier, shape = shape, colors = colors, elevation = CardDefaults.cardElevation(0.dp), border = border) { body() }
    else Card(modifier, shape = shape, colors = colors, elevation = CardDefaults.cardElevation(0.dp), border = border) { body() }
}

@Composable
private fun ToolCard(title: String, tint: Color, count: Int, content: @Composable ColumnScope.() -> Unit) {
    GradientCard(tint, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home2_tool_count, count), Modifier.background(tint.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = tint)
            }
            content()
        }
    }
}

/** All tools of one category, four per row. */
@Composable
private fun CategoryCard(@StringRes title: Int, items: List<ToolItem>?, onTool: (String) -> Unit) {
    if (items.isNullOrEmpty()) return
    ToolCard(stringResource(title), items.first().category.tint(), items.size) {
        items.chunked(4).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEachIndexed { i, t -> QuickTile(t.label, t.icon, t.category.tint(), Modifier.weight(1f), r * 4 + i) { onTool(t.id) } }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CodeCard(@StringRes title: Int, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    GradientCard(ToolCategory.SCAN.tint(), modifier, onClick) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedIconTile(icon, ToolCategory.SCAN.tint(), 56.dp, 0)
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }
}
