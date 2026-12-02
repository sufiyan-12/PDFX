package com.utilityapps.pdfx.ui.settings

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import com.utilityapps.pdfx.data.DEFAULT_NAME_PATTERN
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Quality { LOW, MEDIUM, HIGH }
enum class PageSize { A4, LETTER, FIT }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val compression: Quality = Quality.MEDIUM,
    val dpi: Int = 150,
    val pageSize: PageSize = PageSize.A4,
    val namePattern: String = DEFAULT_NAME_PATTERN,
    val onboarded: Boolean = false,
)

val DPI_CHOICES = listOf(100, 150, 200, 300)

// shortcut: SharedPreferences + StateFlow instead of DataStore (no new dependency); fine for a few flags.
class SettingsStore(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("pdfx_settings", Context.MODE_PRIVATE)
    private val _s = MutableStateFlow(read())
    val settings: StateFlow<Settings> get() = _s

    private fun <E : Enum<E>> enumOf(k: String, d: E, all: Array<E>) = all.firstOrNull { it.name == p.getString(k, null) } ?: d

    private fun read(): Settings {
        val d = Settings()
        return Settings(
            enumOf("theme", d.theme, ThemeMode.entries.toTypedArray()), p.getBoolean("dynamic", d.dynamicColor),
            enumOf("compression", d.compression, Quality.entries.toTypedArray()), p.getInt("dpi", d.dpi),
            enumOf("pageSize", d.pageSize, PageSize.entries.toTypedArray()),
            p.getString("pattern", null) ?: d.namePattern, p.getBoolean("onboarded", false),
        )
    }

    fun update(f: (Settings) -> Settings) {
        val s = f(_s.value)
        p.edit().putString("theme", s.theme.name).putBoolean("dynamic", s.dynamicColor).putString("compression", s.compression.name)
            .putInt("dpi", s.dpi).putString("pageSize", s.pageSize.name).putString("pattern", s.namePattern)
            .putBoolean("onboarded", s.onboarded).apply()
        _s.value = s
    }
}

/** Use: val s by store.settings.collectAsState(); PDFXTheme(darkTheme = s.isDark(), dynamicColor = s.dynamicColor) { ... } */
@Composable
fun Settings.isDark(): Boolean = when (theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
