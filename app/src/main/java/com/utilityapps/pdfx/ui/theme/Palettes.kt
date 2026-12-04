package com.utilityapps.pdfx.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.utilityapps.pdfx.ui.settings.ThemeMode

/** One theme's colours. hero* drive the gradient header; the rest map onto Material 3 roles in Theme.kt. */
@Immutable
data class PdfxColors(
    val isDark: Boolean, val primary: Color, val onPrimary: Color, val heroStart: Color, val heroEnd: Color,
    val background: Color, val surface: Color, val surfaceVariant: Color, val text: Color, val textSecondary: Color,
    val outline: Color, val danger: Color = Color(0xFFD32F2F), val accent: Color = primary,
) {
    val hero get() = Brush.linearGradient(listOf(heroStart, heroEnd))
}

private fun c(v: Long) = Color(v)

// Brand palette: PDF red #C62828 on light grey, red-to-magenta hero gradient; lighter red #EF5350 is the dark primary.
private val TealLight = PdfxColors(false, c(0xFFC62828), Color.White, c(0xFFC62828), c(0xFFB0197A), c(0xFFF5F5F5), Color.White, c(0xFFE8E8E8), c(0xFF212121), c(0xFF666666), c(0xFFDCDCDC), accent = c(0xFFB0197A))
private val TealDark = PdfxColors(true, c(0xFFEF5350), c(0xFF3B0A0A), c(0xFF8E1B1B), c(0xFF8A1665), c(0xFF141414), c(0xFF1C1C1E), c(0xFF262628), c(0xFFEEEEEE), c(0xFFA0A0A5), c(0xFF38383B), accent = c(0xFFE0409A))
private val Black = TealDark.copy(heroStart = c(0xFF8E1B1B), heroEnd = c(0xFF8A1665), background = Color.Black, surface = c(0xFF0A0A0A), surfaceVariant = c(0xFF171717), outline = c(0xFF262626))
private val Purple = PdfxColors(false, c(0xFF6C4DE0), Color.White, c(0xFF4B2FB8), c(0xFF8B6CF0), c(0xFFF7F4FF), Color.White, c(0xFFEBE5FB), c(0xFF1D1633), c(0xFF5D5675), c(0xFFDDD5F3))
private val Coral = PdfxColors(false, c(0xFFF2573F), Color.White, c(0xFFD9412C), c(0xFFFF8A65), c(0xFFFFF6F3), Color.White, c(0xFFFCE4DE), c(0xFF2B1511), c(0xFF7A5148), c(0xFFF3D5CD))
private val Ocean = PdfxColors(true, c(0xFF4FA3FF), c(0xFF002B52), c(0xFF0A2540), c(0xFF145DA0), c(0xFF0A1622), c(0xFF112233), c(0xFF1A3047), c(0xFFE6EEF7), c(0xFF9AB0C6), c(0xFF243C55))
private val Aurora = PdfxColors(true, c(0xFFB69CFF), c(0xFF2A1565), c(0xFF1C1244), c(0xFF4B2E9A), c(0xFF120E22), c(0xFF1B1633), c(0xFF2A2248), c(0xFFECE8F9), c(0xFFADA6C8), c(0xFF372E5C))

fun ThemeMode.colors(systemDark: Boolean): PdfxColors = when (this) {
    ThemeMode.SYSTEM -> if (systemDark) TealDark else TealLight
    ThemeMode.LIGHT -> TealLight
    ThemeMode.DARK -> TealDark
    ThemeMode.BLACK -> Black
    ThemeMode.PURPLE -> Purple
    ThemeMode.CORAL -> Coral
    ThemeMode.OCEAN -> Ocean
    ThemeMode.AURORA -> Aurora
}
