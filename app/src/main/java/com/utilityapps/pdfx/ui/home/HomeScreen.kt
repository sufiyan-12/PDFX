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
import com.utilityapps.pdfx.ui.pro.CrownBadge
import com.utilityapps.pdfx.ui.pro.LocalPro
import com.utilityapps.pdfx.ui.pro.ProStore
import com.utilityapps.pdfx.ui.pro.ProUpsellCard

internal fun ToolCategory.titleRes() = when (this) {
    ToolCategory.SCAN -> R.string.cat_scan; ToolCategory.ORGANIZE -> R.string.cat_organize; ToolCategory.OPTIMIZE -> R.string.cat_optimize
    ToolCategory.CONVERT_TO -> R.string.cat_convert_to; ToolCategory.CONVERT_FROM -> R.string.cat_convert_from; ToolCategory.EDIT -> R.string.cat_edit
    ToolCategory.SIGN_FORMS -> R.string.cat_sign; ToolCategory.SECURITY -> R.string.cat_security; ToolCategory.OCR -> R.string.cat_ocr; ToolCategory.IMAGE -> R.string.cat_image
}

private val QUICK = listOf("Scan", "ImagesToPdf", "TextToPdf", "Merge", "Split", "Compress", "PdfToImages")

/** Hero + search, 4x2 quick actions (last = More sheet), Open PDF, recents. Tools are injected so App.kt owns the registry. */
@Composable
fun HomeScreen(
    tools: List<ToolItem>,
    recents: List<LibFile>,
    onTool: (String) -> Unit,
    onOpenFile: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    onPro: () -> Unit = ProStore::showDialog,
    repo: LibraryRepo,
    onChanged: () -> Unit = {},
    onCloud: () -> Unit = {},
) {
    var fileSheet by remember { mutableStateOf<Pair<FileSheet, LibFile>?>(null) }
    val folders by produceState(emptyList<String>(), fileSheet) { value = repo.folders() }
    var query by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(false) }
    val shown = remember(tools, query) { searchTools(tools, query) }
    val quick = remember(tools) { QUICK.mapNotNull { id -> tools.firstOrNull { it.id == id } } }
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
                IconButton(onPro) { if (LocalPro.current) CrownBadge(28.dp) else Icon(painterResource(R.drawable.ic_fs_crown), stringResource(R.string.home2_pro), tint = Color(0xFFD4AF37)) }
            }
        }
        }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 30.dp + NAV_SPACE + 80.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (query.isNotBlank()) {
                if (shown.isEmpty()) Text(stringResource(R.string.home_no_tools), color = MaterialTheme.colorScheme.onSurfaceVariant)
                shown.forEach { ToolRow(it) { onTool(it.id) } }
            } else {
                CloudCard(Modifier.cardEntrance(0), onCloud)
                ProUpsellCard()
                if (recents.isNotEmpty()) {
                    Column(Modifier.cardEntrance(0).padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.home_recent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    // Bleeds to the screen edge so the row visibly scrolls.
                    LazyRow(Modifier.layout { m, c -> val p = m.measure(c.copy(maxWidth = c.maxWidth + 16.dp.roundToPx())); layout(c.maxWidth, p.height) { p.place(0, 0) } },
                        horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 2.dp)) { items(recents, key = { it.path }) { f -> RecentCard(f, { fileSheet = FileSheet.ROW to f }, Modifier.width(104.dp), aspect = 1f) { onOpenFile(f.uri()) } } }
                    }
                }
                Box(Modifier.cardEntrance(1)) { ToolCard(stringResource(R.string.home2_top_picks)) {
                    (quick + null).chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { t ->
                                if (t != null) QuickTile(t.label, t.icon, Modifier.weight(1f)) { onTool(t.id) }
                                else QuickTile(stringResource(R.string.home2_more), R.drawable.ic_organize, Modifier.weight(1f)) { more = true }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } }
                Row(Modifier.cardEntrance(2), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CodeCard(R.string.home2_scan_qr, R.drawable.ic_qr, Modifier.weight(1f)) { onTool("QrScan") }
                    CodeCard(R.string.home2_scan_barcode, R.drawable.ic_barcode, Modifier.weight(1f)) { onTool("QrScan:bar") }
                }
            }
        }
    }
    if (more) PdfxSheet({ more = false }, stringResource(R.string.home2_more_title), tall = true) {
        var q by remember { mutableStateOf("") }
        ToolSearchField(q, { q = it })
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            ToolSections(tools, q, onTool = { more = false; onTool(it) })
        }
    }
    FileSheets(fileSheet, { fileSheet = it }, repo, folders, { onOpenFile(it.uri()) }, onChanged)
}

@Composable
private fun QuickTile(label: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(icon, 56.dp)
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}

/** One neutral tile style for every tool: colour is reserved for the primary accent, so the grid stays calm. */
@Composable
private fun IconTile(icon: Int, size: Dp) {
    Box(Modifier.size(size).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), RoundedCornerShape(size / 3.2f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.primary)
    }
}

/** Flat section: bold label above a white card with a hairline border, no decoration. */
@Composable
private fun ToolCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** Entry to cloud storage at the top of Home. */
@Composable
private fun CloudCard(modifier: Modifier, onClick: () -> Unit) {
    Card(onClick, modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)), elevation = CardDefaults.cardElevation(0.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(R.drawable.ic_cloud, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.v2_cloud_card_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.v2_cloud_card_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_v2_chev_right), null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Secondary action: a compact one-line button-card instead of a tall hero tile. */
@Composable
private fun CodeCard(@StringRes title: Int, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick, modifier, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon, 40.dp)
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
