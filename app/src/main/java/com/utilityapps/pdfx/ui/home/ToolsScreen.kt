package com.utilityapps.pdfx.ui.home

import android.content.Context
import com.utilityapps.pdfx.ui.components.cardEntrance
import com.utilityapps.pdfx.ui.NAV_SPACE
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.components.IconTile
import com.utilityapps.pdfx.ui.pro.CrownBadge
import com.utilityapps.pdfx.ui.pro.LocalPro
import com.utilityapps.pdfx.ui.pro.ProConfig

private fun Context.toolPrefs() = getSharedPreferences("tools", Context.MODE_PRIVATE)

/** Tools tab: every tool in collapsible category cards, with search and a list/grid switch. */
@Composable
fun ToolsScreen(tools: List<ToolItem>, onTool: (String) -> Unit, modifier: Modifier = Modifier) {
    val prefs = LocalContext.current.toolPrefs()
    var q by remember { mutableStateOf("") }
    var grid by remember { mutableStateOf(prefs.getBoolean("grid", false)) }
    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.nav_tools), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            IconButton({ grid = !grid; prefs.edit().putBoolean("grid", grid).apply() }) {
                Icon(painterResource(if (grid) R.drawable.ic_view_list else R.drawable.ic_view_grid), stringResource(if (grid) R.string.fs_view_list else R.string.fs_view_grid))
            }
        }
        ToolSearchField(q, { q = it })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 30.dp + NAV_SPACE)) { ToolSections(tools, q, onTool, grid) }
    }
}

@Composable
internal fun ToolSearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, placeholder: Int = R.string.home_search) {
    TextField(value, onChange, modifier.fillMaxWidth().heightIn(min = 56.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
        placeholder = { Text(stringResource(placeholder)) }, leadingIcon = leading ?: { Icon(painterResource(R.drawable.ic_search), null) }, trailingIcon = trailing,
        colors = TextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
}

@Composable
internal fun ToolRow(t: ToolItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        IconTile(t.icon, MaterialTheme.colorScheme.primary, 40.dp)
        Text(t.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (t.id in ProConfig.PRO_TOOLS && !LocalPro.current) CrownBadge(20.dp)
    }
}

@Composable
private fun ToolTile(t: ToolItem, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            IconTile(t.icon, MaterialTheme.colorScheme.primary, 48.dp)
            if (t.id in ProConfig.PRO_TOOLS && !LocalPro.current) CrownBadge(16.dp, Modifier.align(Alignment.TopEnd))
        }
        Text(t.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Collapsible category cards (open/closed is remembered per category); a non-blank query filters and force-expands. */
@Composable
internal fun ToolSections(tools: List<ToolItem>, query: String, onTool: (String) -> Unit, grid: Boolean = false) {
    val prefs = LocalContext.current.toolPrefs()
    val shown = remember(tools, query) { searchTools(tools, query) }
    if (shown.isEmpty()) Text(stringResource(R.string.home_no_tools), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        shown.groupBy { it.category }.toSortedMap().entries.forEachIndexed { idx, (cat, items) ->
            var open by remember(cat.name) { mutableStateOf(prefs.getBoolean("open_${cat.name}", false)) }
            val expanded = open || query.isNotBlank()
            val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
            Card(Modifier.cardEntrance(idx).fillMaxWidth(), RoundedCornerShape(20.dp), CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), CardDefaults.cardElevation(0.dp), BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { open = !open; prefs.edit().putBoolean("open_${cat.name}", open).apply() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconTile(items.first().icon, MaterialTheme.colorScheme.primary, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(cat.titleRes()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(pluralStringResource(R.plurals.home2_tools_count, items.size, items.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(painterResource(R.drawable.ic_home2_chevron), stringResource(if (expanded) R.string.home2_collapse else R.string.home2_expand), Modifier.rotate(turn))
                }
                AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    if (grid) Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                        items.chunked(4).forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { ToolTile(it, Modifier.weight(1f)) { onTool(it.id) } }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) { items.forEach { ToolRow(it) { onTool(it.id) } } }
                }
            }
        }
    }
}
