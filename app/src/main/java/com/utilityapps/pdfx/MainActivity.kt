package com.utilityapps.pdfx

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.utilityapps.pdfx.data.cloud.CloudConfig
import com.utilityapps.pdfx.data.cloud.CloudManager
import com.utilityapps.pdfx.engine.PdfEngine
import com.utilityapps.pdfx.files.clearCache
import com.utilityapps.pdfx.ui.App
import com.utilityapps.pdfx.ui.Screen
import com.utilityapps.pdfx.ui.Tool
import com.utilityapps.pdfx.ui.theme.PDFXTheme

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf<Screen>(Screen.Home)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Single splash: the app logo pops up and fades, then the splash fades away over the app.
        installSplashScreen().setOnExitAnimationListener { splash ->
            splash.iconView.animate().scaleX(1.25f).scaleY(1.25f).alpha(0f).setDuration(300).start()
            splash.view.animate().alpha(0f).setStartDelay(120).setDuration(250).withEndAction { splash.remove() }.start()
        }
        super.onCreate(savedInstanceState)
        PdfEngine.init(this)
        if (savedInstanceState == null) {
            clearCache()
            route(intent)
        } else {
            // Process death: reopen the tool; its file list is restored from cache by ToolScreen.
            val tool = savedInstanceState.getString(KEY_TOOL)?.let { name -> Tool.entries.find { it.name == name } }
            if (tool != null) screen = Screen.ToolRun(tool) else route(intent)
        }
        enableEdgeToEdge()
        setContent { App(screen) { screen = it } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        (screen as? Screen.ToolRun)?.let { outState.putString(KEY_TOOL, it.tool.name) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        route(intent)
    }

    /** "Open with" and share-sheet entry points. */
    private fun route(i: Intent) {
        i.data?.takeIf { it.scheme == CloudConfig.REDIRECT_SCHEME }?.let { CloudManager.get(this).handleRedirect(it); return } // cloud OAuth redirect
        val uris = when (i.action) {
            Intent.ACTION_VIEW -> listOfNotNull(i.data)
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }
        if (uris.isEmpty()) return
        // Debug builds only: `-e debug_tool Split` opens that tool on the given file (device testing from adb).
        val debugTool = i.getStringExtra("debug_tool")?.takeIf { applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 }
        if (debugTool != null) { screen = Screen.ToolRun(Tool.valueOf(debugTool), uris); return }
        screen = if (i.type?.startsWith("image/") == true) Screen.ToolRun(Tool.ImagesToPdf, uris) else Screen.Viewer(uris.first())
    }

    private companion object { const val KEY_TOOL = "tool" }
}
