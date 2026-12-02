package com.utilityapps.pdfx.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import com.utilityapps.pdfx.ui.components.HeroBox
import com.utilityapps.pdfx.ui.components.IconTile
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
) {
    var query by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onOpenFile) }
    val shown = remember(tools, query) { searchTools(tools, query) }
    val quick = remember(tools) { QUICK.mapNotNull { id -> tools.firstOrNull { it.id == id } } }
    val onHero = androidx.compose.ui.graphics.Color.White
    Column(modifier.verticalScroll(rememberScrollState())) {
        HeroBox(Modifier.fillMaxWidth()) {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 44.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(painterResource(R.drawable.ic_logo), null, Modifier.size(32.dp))
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = onHero)
                }
                Text(stringResource(R.string.home2_headline), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = onHero)
                Text(stringResource(R.string.home2_subtitle), style = MaterialTheme.typography.bodyMedium, color = onHero.copy(alpha = 0.8f))
            }
        }
        // Offset pulls the search field up over the hero's rounded bottom edge.
        Column(Modifier.offset(y = (-28).dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ToolSearchField(query, { query = it })
            if (query.isNotBlank()) {
                if (shown.isEmpty()) Text(stringResource(R.string.home_no_tools), color = MaterialTheme.colorScheme.onSurfaceVariant)
                shown.forEach { ToolRow(it) { onTool(it.id) } }
            } else {
                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(2.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (quick + null).chunked(4).forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { t ->
                                    if (t != null) QuickTile(t.label, t.icon, t.category.tint(), Modifier.weight(1f)) { onTool(t.id) }
                                    else QuickTile(stringResource(R.string.home2_more), R.drawable.ic_organize, MaterialTheme.colorScheme.primary, Modifier.weight(1f)) { more = true }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                FilledTonalButton({ open.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(painterResource(R.drawable.ic_folder), null, Modifier.padding(end = 8.dp))
                    Text(stringResource(R.string.home_open_pdf), style = MaterialTheme.typography.titleMedium)
                }
                if (recents.isNotEmpty()) {
                    Text(stringResource(R.string.home_recent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(recents, key = { it.path }) { f -> RecentCard(f) { onOpenFile(f.uri()) } } }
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
}

@Composable
private fun QuickTile(label: String, icon: Int, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(icon, tint, 56.dp)
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}
