package com.utilityapps.pdfx.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.LibFile
import com.utilityapps.pdfx.data.LibraryRepo
import com.utilityapps.pdfx.ui.library.LibraryScreen
import com.utilityapps.pdfx.ui.library.uri
import com.utilityapps.pdfx.ui.settings.SettingsScreen
import com.utilityapps.pdfx.ui.settings.SettingsStore

private fun ToolCategory.titleRes() = when (this) {
    ToolCategory.SCAN -> R.string.cat_scan; ToolCategory.ORGANIZE -> R.string.cat_organize; ToolCategory.OPTIMIZE -> R.string.cat_optimize
    ToolCategory.CONVERT_TO -> R.string.cat_convert_to; ToolCategory.CONVERT_FROM -> R.string.cat_convert_from; ToolCategory.EDIT -> R.string.cat_edit
    ToolCategory.SIGN_FORMS -> R.string.cat_sign; ToolCategory.SECURITY -> R.string.cat_security; ToolCategory.OCR -> R.string.cat_ocr; ToolCategory.IMAGE -> R.string.cat_image
}

// Fixed hue per category; shown at low alpha behind the icon, label always present so colour is never the only cue.
private fun ToolCategory.tint() = Color(when (this) {
    ToolCategory.SCAN -> 0xFFC62828; ToolCategory.ORGANIZE -> 0xFF1565C0; ToolCategory.OPTIMIZE -> 0xFF2E7D32
    ToolCategory.CONVERT_TO -> 0xFFEF6C00; ToolCategory.CONVERT_FROM -> 0xFF6A1B9A; ToolCategory.EDIT -> 0xFF00838F
    ToolCategory.SIGN_FORMS -> 0xFFAD1457; ToolCategory.SECURITY -> 0xFF37474F; ToolCategory.OCR -> 0xFF4E342E; ToolCategory.IMAGE -> 0xFF558B2F
})

/** Search + Recent row + category-grouped grid. Tools are injected so App.kt owns the registry. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    tools: List<ToolItem>,
    recents: List<LibFile>,
    onTool: (String) -> Unit,
    onOpenFile: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onOpenFile) }
    val shown = remember(tools, query) { searchTools(tools, query) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.ic_logo), null, Modifier.size(36.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            FilledTonalButton({ open.launch(arrayOf("application/pdf")) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.home_open_pdf)) }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text(stringResource(R.string.home_search)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) })
        if (query.isBlank() && recents.isNotEmpty()) {
            Text(stringResource(R.string.home_recent), style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(recents, key = { it.path }) { f -> RecentCard(f) { onOpenFile(f.uri()) } }
            }
        }
        if (shown.isEmpty()) Text(stringResource(R.string.home_no_tools), color = MaterialTheme.colorScheme.onSurfaceVariant)
        shown.groupBy { it.category }.toSortedMap().forEach { (cat, items) ->
            Text(stringResource(cat.titleRes()), style = MaterialTheme.typography.titleMedium)
            items.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { ToolTile(it, cat.tint(), Modifier.weight(1f)) { onTool(it.id) } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(88.dp)) // room for the centre Scan button
    }
}

@Composable
private fun ToolTile(t: ToolItem, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 48.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).background(tint.copy(alpha = 0.15f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(t.icon), null, tint = tint)
        }
        Text(t.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * Whole main shell: bottom nav Home/Files/Settings with a centre Scan button.
 * Call from App.kt's Screen.Home branch. Record opened files yourself via repo.record(...) in onOpenFile if not already.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(
    tools: List<ToolItem>,
    repo: LibraryRepo,
    settings: SettingsStore,
    onTool: (String) -> Unit,
    onOpenFile: (Uri) -> Unit,
    onScan: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var recents by remember { mutableStateOf(emptyList<LibFile>()) }
    LaunchedEffect(tab) { recents = repo.list(recentsOnly = true, limit = 20).filter { java.io.File(it.path).exists() }.take(10) }
    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(text = { Text(stringResource(R.string.nav_scan)) }, icon = { Icon(painterResource(R.drawable.ic_ocr), null) }, onClick = onScan)
        },
        floatingActionButtonPosition = FabPosition.End,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(painterResource(R.drawable.ic_home), null) }, label = { Text(stringResource(R.string.nav_home)) })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(painterResource(R.drawable.ic_folder), null) }, label = { Text(stringResource(R.string.nav_files)) })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(painterResource(R.drawable.ic_settings), null) }, label = { Text(stringResource(R.string.nav_settings)) })
            }
        },
    ) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            0 -> HomeScreen(tools, recents, onTool, onOpenFile, m)
            1 -> LibraryScreen(repo, onOpenFile, m)
            else -> SettingsScreen(settings, m)
        }
    }
}
