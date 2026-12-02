package com.utilityapps.pdfx.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.data.formatFileName
import com.utilityapps.pdfx.data.DEFAULT_NAME_PATTERN

private fun clearCache(c: Context) = c.cacheDir.listFiles()?.forEach { it.deleteRecursively() }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(store: SettingsStore, modifier: Modifier = Modifier) {
    val s by store.settings.collectAsState()
    val ctx = LocalContext.current
    val cleared = stringResource(R.string.settings_cache_cleared)
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineMedium)

        Section(R.string.settings_theme)
        Chips(ThemeMode.entries, s.theme, { store.update { c -> c.copy(theme = it) } }) {
            stringResource(when (it) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark; else -> R.string.theme_system })
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_dynamic), Modifier.weight(1f))
            Switch(s.dynamicColor, { store.update { c -> c.copy(dynamicColor = it) } })
        }

        Section(R.string.settings_compression)
        Chips(Quality.entries, s.compression, { store.update { c -> c.copy(compression = it) } }) {
            stringResource(when (it) { Quality.LOW -> R.string.q_low; Quality.MEDIUM -> R.string.q_medium; Quality.HIGH -> R.string.q_high })
        }
        Section(R.string.settings_dpi)
        Chips(DPI_CHOICES, s.dpi, { store.update { c -> c.copy(dpi = it) } }) { "$it" }
        Section(R.string.settings_page_size)
        Chips(PageSize.entries, s.pageSize, { store.update { c -> c.copy(pageSize = it) } }) {
            stringResource(when (it) { PageSize.A4 -> R.string.size_a4; PageSize.LETTER -> R.string.size_letter; PageSize.FIT -> R.string.size_fit })
        }

        Section(R.string.settings_name_pattern)
        OutlinedTextField(
            s.namePattern, { v -> store.update { it.copy(namePattern = v) } }, Modifier.fillMaxWidth(), singleLine = true,
            supportingText = { Text(stringResource(R.string.settings_name_example, formatFileName(s.namePattern))) },
            trailingIcon = { TextButton({ store.update { it.copy(namePattern = DEFAULT_NAME_PATTERN) } }) { Text(stringResource(R.string.reset)) } },
        )

        Spacer(Modifier.height(8.dp))
        OutlinedButton({ clearCache(ctx); Toast.makeText(ctx, cleared, Toast.LENGTH_SHORT).show() }, Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.settings_clear_cache))
        }
        Text(stringResource(R.string.privacy_line), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Section(res: Int) = Text(stringResource(res), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(items: List<T>, selected: T, onSelect: (T) -> Unit, label: @Composable (T) -> String) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }, Modifier.heightIn(min = 48.dp)) }
    }
}
