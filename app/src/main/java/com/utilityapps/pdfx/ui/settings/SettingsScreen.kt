package com.utilityapps.pdfx.ui.settings

import com.utilityapps.pdfx.ui.components.cardEntrance
import com.utilityapps.pdfx.ui.NAV_SPACE
import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.DEFAULT_NAME_PATTERN
import com.utilityapps.pdfx.data.formatFileName
import com.utilityapps.pdfx.ui.auth.AccountSheet
import com.utilityapps.pdfx.ui.auth.ProfileRow
import com.utilityapps.pdfx.ui.components.*
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import com.utilityapps.pdfx.ui.pro.Gold
import com.utilityapps.pdfx.ui.pro.LocalPro
import com.utilityapps.pdfx.ui.pro.ProChip
import com.utilityapps.pdfx.ui.pro.ProStore
import com.utilityapps.pdfx.ui.theme.colors

private fun clearCache(c: Context) = c.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
private fun cacheSize(c: Context) = c.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

private enum class SRow { THEME, PAGE, DPI, COMPRESSION, PATTERN, CACHE, PRIVACY, ABOUT, PRO, ACCOUNT }

private fun themeName(m: ThemeMode) = when (m) {
    ThemeMode.SYSTEM -> R.string.fs_theme_system; ThemeMode.LIGHT -> R.string.fs_theme_light; ThemeMode.DARK -> R.string.fs_theme_dark
    ThemeMode.BLACK -> R.string.fs_theme_black; ThemeMode.PURPLE -> R.string.fs_theme_purple; ThemeMode.CORAL -> R.string.fs_theme_coral
    ThemeMode.OCEAN -> R.string.fs_theme_ocean; ThemeMode.AURORA -> R.string.fs_theme_aurora
}
private fun qualityName(q: Quality) = when (q) { Quality.LOW -> R.string.q_low; Quality.MEDIUM -> R.string.q_medium; Quality.HIGH -> R.string.q_high }
private fun sizeName(p: PageSize) = when (p) { PageSize.A4 -> R.string.size_a4; PageSize.LETTER -> R.string.size_letter; PageSize.FIT -> R.string.size_fit }

/** Settings: a PDFX Pro banner and grouped rows; every row opens a bottom sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(store: SettingsStore, modifier: Modifier = Modifier) {
    val s by store.settings.collectAsState()
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<SRow?>(null) }
    var cacheVersion by remember { mutableIntStateOf(0) }
    val cache = remember(cacheVersion) { Formatter.formatShortFileSize(ctx, cacheSize(ctx)) }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "1.0" }
    fun upd(f: (Settings) -> Settings) = store.update(f)

    @Composable fun row(icon: Int, label: Int, value: String?, r: SRow) =
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { open = r }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (value != null) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Icon(painterResource(R.drawable.ic_fs_chevron), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }

    Column(modifier.verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 30.dp + NAV_SPACE), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.titleLarge)
        val pro = LocalPro.current
        val onBanner = if (pro) Gold.Ink else Color.White
        ProfileRow({ open = SRow.ACCOUNT })
        Row(Modifier.cardEntrance(0).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (pro) Gold.gradient else PdfxTheme.colors.hero).clickable { ProStore.showDialog() }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(painterResource(R.drawable.ic_fs_crown), null, Modifier.size(32.dp), tint = onBanner)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.fs_pro), color = onBanner, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(stringResource(if (pro) R.string.pro_active else R.string.fs_pro_sub), color = onBanner.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (pro) ProChip() else Icon(painterResource(R.drawable.ic_fs_chevron), null, tint = onBanner)
        }
        Card(Modifier.cardEntrance(1), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)), shape = RoundedCornerShape(20.dp)) {
            row(R.drawable.ic_fs_palette, R.string.fs_appearance, stringResource(themeName(s.theme)), SRow.THEME)
            row(R.drawable.ic_document, R.string.settings_page_size, stringResource(sizeName(s.pageSize)), SRow.PAGE)
            row(R.drawable.ic_image_size, R.string.settings_dpi, "${s.dpi} DPI", SRow.DPI)
            row(R.drawable.ic_compress, R.string.settings_compression, stringResource(qualityName(s.compression)), SRow.COMPRESSION)
            row(R.drawable.ic_fs_edit, R.string.settings_name_pattern, null, SRow.PATTERN)
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_layers), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.fs_autosave), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Switch(s.autoSave, { upd { c -> c.copy(autoSave = it) } })
            }
        }
        Card(Modifier.cardEntrance(2), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)), shape = RoundedCornerShape(20.dp)) {
            row(R.drawable.ic_folder, R.string.fs_storage, cache, SRow.CACHE)
            row(R.drawable.ic_lock, R.string.fs_privacy, null, SRow.PRIVACY)
            row(R.drawable.ic_info, R.string.fs_about, "v$version", SRow.ABOUT)
            if (ProStore.showDebugToggle) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_fs_crown), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.pro_debug_toggle_sub), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(ProStore.debugFake, ProStore::setDebugFake)
            }
        }
    }

    val close = { open = null }
    when (open) {
        SRow.THEME -> PdfxSheet(close, stringResource(R.string.fs_appearance), tall = true) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 4) {
                ThemeMode.entries.forEach { m ->
                    val c = m.colors(false)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { upd { it.copy(theme = m) } }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(c.hero).border(if (m == s.theme) 3.dp else 1.dp, if (m == s.theme) c.primary else c.outline, CircleShape), Alignment.BottomEnd) {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(c.primary), Alignment.Center) {
                                if (m == s.theme) Icon(painterResource(R.drawable.ic_fs_check), null, Modifier.size(14.dp), tint = c.onPrimary)
                            }
                        }
                        Text(stringResource(themeName(m)), style = MaterialTheme.typography.labelSmall, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_dynamic), Modifier.weight(1f))
                Switch(s.dynamicColor, { upd { c -> c.copy(dynamicColor = it) } })
            }
        }
        SRow.PAGE -> ChoiceSheet(stringResource(R.string.settings_page_size), PageSize.entries, s.pageSize, { ctx.getString(sizeName(it)) }, { upd { c -> c.copy(pageSize = it) } }, close)
        SRow.DPI -> ChoiceSheet(stringResource(R.string.settings_dpi), DPI_CHOICES, s.dpi, { "$it DPI" }, { upd { c -> c.copy(dpi = it) } }, close)
        SRow.COMPRESSION -> ChoiceSheet(stringResource(R.string.settings_compression), Quality.entries, s.compression, { ctx.getString(qualityName(it)) }, { upd { c -> c.copy(compression = it) } }, close)
        SRow.PATTERN -> PdfxSheet(close, stringResource(R.string.settings_name_pattern)) {
            OutlinedTextField(s.namePattern, { v -> upd { it.copy(namePattern = v) } }, Modifier.fillMaxWidth(), singleLine = true,
                supportingText = { Text(stringResource(R.string.settings_name_example, formatFileName(s.namePattern))) },
                trailingIcon = { TextButton({ upd { it.copy(namePattern = DEFAULT_NAME_PATTERN) } }) { Text(stringResource(R.string.reset)) } })
            Spacer(Modifier.height(8.dp))
            PrimaryButton(stringResource(R.string.ok), close)
        }
        SRow.CACHE -> ConfirmSheet(stringResource(R.string.fs_storage), stringResource(R.string.fs_clear_cache_msg), stringResource(R.string.settings_clear_cache),
            { clearCache(ctx); cacheVersion++ }, close, danger = true)
        SRow.PRIVACY -> PdfxSheet(close, stringResource(R.string.fs_privacy)) { Text(stringResource(R.string.fs_offline_line)) }
        SRow.ABOUT -> PdfxSheet(close, stringResource(R.string.app_name)) {
            var taps by remember { mutableIntStateOf(0) }
            var code by remember { mutableStateOf("") }
            var bad by remember { mutableStateOf(false) }
            Text(stringResource(R.string.fs_version, version), Modifier.clickable { taps++ }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.fs_offline_line), Modifier.padding(top = 8.dp))
            if (taps >= 7) { // hidden reviewer unlock, see ProConfig.REVIEW_CODE_SHA256
                Spacer(Modifier.height(12.dp))
                if (ProStore.isPro) Text(stringResource(R.string.review_unlocked))
                else {
                    OutlinedTextField(code, { code = it; bad = false }, Modifier.fillMaxWidth(), singleLine = true, isError = bad,
                        label = { Text(stringResource(R.string.review_code)) })
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(stringResource(R.string.review_unlock), { bad = !ProStore.redeemReviewCode(code) })
                }
            }
        }
        SRow.PRO -> PdfxSheet(close, stringResource(R.string.fs_pro)) { Text(stringResource(R.string.fs_pro_sub)) } // UI only, no billing
        SRow.ACCOUNT -> AccountSheet(close)
        null -> {}
    }
}
