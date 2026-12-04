package com.utilityapps.pdfx.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.ui.settings.ThemeMode
import com.utilityapps.pdfx.ui.pro.Gold
import com.utilityapps.pdfx.ui.pro.LocalPro
import com.utilityapps.pdfx.ui.pro.ProStore

private val LocalPdfxColors = staticCompositionLocalOf { ThemeMode.LIGHT.colors(false) }

/** Brand colours the Material scheme has no slot for (hero gradient). Use PdfxTheme.colors.hero for headers. */
object PdfxTheme {
    val colors: PdfxColors @Composable get() = LocalPdfxColors.current
}

@Composable
fun PDFXTheme(mode: ThemeMode = ThemeMode.SYSTEM, dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val base = mode.colors(isSystemInDarkTheme())
    // Dynamic colour only re-tints primary, so every theme keeps its own hero gradient and surfaces.
    val dyn = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val ctx = LocalContext.current
        if (base.isDark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else null
    val p = base.copy(primary = dyn?.primary ?: base.primary, onPrimary = dyn?.onPrimary ?: base.onPrimary)
    val scheme = (if (p.isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.primary, onPrimary = p.onPrimary, primaryContainer = p.surfaceVariant, onPrimaryContainer = p.text,
        secondaryContainer = p.surfaceVariant, onSecondaryContainer = p.text,
        tertiary = p.accent, onTertiary = Color.White, tertiaryContainer = p.surfaceVariant, onTertiaryContainer = p.text,
        background = p.background, onBackground = p.text, surface = p.surface, onSurface = p.text,
        surfaceVariant = p.surfaceVariant, onSurfaceVariant = p.textSecondary,
        surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerHighest = p.surfaceVariant, surfaceContainerLow = p.background,
        outline = p.outline, outlineVariant = p.outline, error = p.danger,
    )
    // Pro: selected chips/bubbles (secondaryContainer) turn gold-tinted app-wide.
    val pro = ProStore.isPro
    val tinted = if (pro) scheme.copy(secondaryContainer = Gold.Mid.copy(alpha = if (p.isDark) .30f else .28f).compositeOver(p.surface), onSecondaryContainer = p.text) else scheme
    CompositionLocalProvider(LocalPdfxColors provides p, LocalPro provides pro) {
        MaterialTheme(tinted, shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)), typography = Typography, content = content)
    }
}
