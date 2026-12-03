package com.utilityapps.pdfx.ui

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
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

/** Five tabs: Home, Files, Scan, Tools, Settings. Scan opens the scan flow instead of selecting a tab. */
@Composable
fun MainShell(
    tools: List<ToolItem>,
    repo: LibraryRepo,
    settings: SettingsStore,
    onTool: (String) -> Unit,
    onOpenFile: (Uri) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var recents by remember { mutableStateOf(emptyList<LibFile>()) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(tab, version) { recents = repo.list(recentsOnly = true, limit = 20).filter { java.io.File(it.path).exists() }.take(10) }
    val tabs = listOf(R.string.nav_home to R.drawable.ic_home, R.string.nav_files to R.drawable.ic_folder, R.string.nav_scan to R.drawable.ic_camera, R.string.nav_tools to R.drawable.ic_organize, R.string.nav_settings to R.drawable.ic_settings)
    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEachIndexed { i, (label, icon) ->
                NavigationBarItem(tab == i, { if (i == 2) onTool("Scan") else tab = i }, { Icon(painterResource(icon), null) }, label = { Text(stringResource(label)) })
            }
        }
    }) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            0 -> HomeScreen(tools, recents, onTool, onOpenFile, m, repo = repo, onChanged = { version++ })
            1 -> LibraryScreen(repo, onOpenFile, m, onScan = { onTool("Scan") }, onImagesToPdf = { onTool("ImagesToPdf") })
            3 -> ToolsScreen(tools, onTool, m)
            else -> SettingsScreen(settings, m)
        }
    }
}
