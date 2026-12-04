package com.utilityapps.pdfx.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.utilityapps.pdfx.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.ui.theme.PdfxTheme

/** Every picker, menu, confirm and option form in the app is one of these. Opens sized to content, scrolls if taller than the screen; [tall] is kept for callers but no longer changes anything. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfxSheet(onDismiss: () -> Unit, title: String? = null, tall: Boolean = false, closable: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (closable) Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onDismiss) { Icon(painterResource(R.drawable.ic_sv_close), stringResource(R.string.cd_close)) }
            } else if (title != null) Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

data class SheetAction(@DrawableRes val icon: Int, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/** Icon + label rows; tapping runs the action and closes the sheet. */
@Composable
fun ActionSheet(title: String?, actions: List<SheetAction>, closable: Boolean = false, onDismiss: () -> Unit) = PdfxSheet(onDismiss, title, closable = closable) {
    actions.forEach { a ->
        val tint = if (a.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip12().clickable { onDismiss(); a.onClick() }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(painterResource(a.icon), null, tint = tint)
            Text(a.label, color = tint, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Radio list; [sub] is an optional second line ("Bigger size, better quality"). Selecting closes the sheet. */
@Composable
fun <T> ChoiceSheet(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, onDismiss: () -> Unit, sub: ((T) -> String?)? = null) = PdfxSheet(onDismiss, title) {
    options.forEach { o ->
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip12().clickable { onSelect(o); onDismiss() }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(o == selected, null, Modifier.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(label(o), style = MaterialTheme.typography.bodyLarge)
                sub?.invoke(o)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** Title + message + confirm/cancel, as a sheet (replaces AlertDialog). */
@Composable
fun ConfirmSheet(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false) = PdfxSheet(onDismiss, title) {
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
    PrimaryButton(confirm, { onDismiss(); onConfirm() }, danger = danger)
}

/** Red to light-red brand button. [danger] keeps the flat error colour. */
@Composable
fun GradientButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val brush = when {
        !enabled -> SolidColor(cs.onSurface.copy(alpha = 0.12f))
        danger -> SolidColor(cs.error)
        else -> Brush.horizontalGradient(listOf(cs.primary, lerp(cs.primary, Color.White, 0.38f)))
    }
    val fg = if (!enabled) cs.onSurface.copy(alpha = 0.38f) else if (danger) cs.onError else cs.onPrimary
    Row(
        modifier.heightIn(min = 52.dp).clip(CircleShape).background(brush).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) { CompositionLocalProvider(LocalContentColor provides fg) { content() } }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) {
    GradientButton(onClick, modifier.fillMaxWidth(), enabled, danger) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

/** Rounded coloured square holding a tool/category icon. */
@Composable
fun IconTile(@DrawableRes icon: Int, tint: Color, size: Dp = 52.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(tint.copy(alpha = 0.14f), RoundedCornerShape(size / 3.2f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size / 2), tint = tint)
    }
}

/** Header strip filled with the theme's hero gradient; content is drawn on top in white. */
@Composable
fun HeroBox(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(PdfxTheme.colors.hero, RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)), content = content)
}

private fun Modifier.clip12() = this.then(Modifier.clip(RoundedCornerShape(12.dp)))
