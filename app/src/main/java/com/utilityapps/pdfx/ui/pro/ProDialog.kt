package com.utilityapps.pdfx.ui.pro

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ads.RewardedGate
import com.utilityapps.pdfx.ads.findActivity
import com.utilityapps.pdfx.ui.theme.PdfxTheme

private class Benefit(val icon: Int, val title: Int, val sub: Int)

/** Display order; the sheet shows the first three and "Explore more" reveals the rest. */
private val Benefits = listOf(
    Benefit(R.drawable.ic_pro_shield, R.string.pro_b_ads, R.string.pro_b_ads_s),
    Benefit(R.drawable.ic_ocr, R.string.pro_b_ocr, R.string.pro_b_ocr_s),
    Benefit(R.drawable.ic_redact, R.string.pro_b_redact, R.string.pro_b_redact_s),
    Benefit(R.drawable.ic_replace_text, R.string.pro_b_edit, R.string.pro_b_edit_s),
    Benefit(R.drawable.ic_permissions, R.string.pro_b_protect, R.string.pro_b_protect_s),
    Benefit(R.drawable.ic_merge, R.string.pro_b_batch, R.string.pro_b_batch_s),
    Benefit(R.drawable.ic_pro_cloud, R.string.pro_b_cloud, R.string.pro_b_cloud_s),
)

/** Paywall bottom sheet: gold header, benefits, plan cards (monthly / yearly side by side, lifetime below), gold CTA, restore. Same behaviour as the AmpereX sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProDialog(request: ProRequest) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val isPro = ProStore.isPro
    val dark = PdfxTheme.colors.isDark
    val accent = Gold.accent(dark)
    val plans = ProStore.plans
    val subs = plans.filter { it.kind != PlanKind.LIFETIME }
    val lifetime = plans.firstOrNull { it.kind == PlanKind.LIFETIME }
    var selected by remember(plans) { mutableStateOf(subs.lastOrNull() ?: lifetime) } // yearly (best value) preselected
    var restoring by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val dismiss = ProStore::dismiss

    ModalBottomSheet(
        onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surface, dragHandle = null, sheetGesturesEnabled = false,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            // Header and benefits scroll; the CTA, restore and fine print stay pinned underneath.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Header(isPro, dismiss)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).animateContentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Benefits.take(if (more) Benefits.size else 3).forEach { BenefitRow(it, accent) }
                    if (!more) Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { more = true }.padding(vertical = 4.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.pro_explore_more), style = MaterialTheme.typography.labelLarge, color = accent)
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(8.dp))
                    when {
                        isPro -> Unit
                        ProStore.unavailable -> Note(stringResource(R.string.pro_unavailable))
                        plans.isEmpty() -> Note(stringResource(R.string.pro_loading))
                        else -> {
                            if (subs.isNotEmpty()) {
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    subs.forEach { p ->
                                        PlanCard(p, p == selected, best = subs.size > 1 && p == subs.last(), save = savings(p, plans), compact = true, accent = accent,
                                            onClick = { selected = p }, modifier = Modifier.weight(1f).fillMaxHeight())
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                            lifetime?.let { p -> PlanCard(p, p == selected, best = false, save = null, compact = false, accent = accent, onClick = { selected = p }, modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) }
                        }
                    }
                    if (ProStore.pending) Note(stringResource(R.string.pro_pending))
                }
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(8.dp))
                if (isPro) {
                    GoldButton(stringResource(R.string.pro_done), true, dismiss)
                    TextButton({ manage(ctx) }) { Text(stringResource(R.string.pro_manage), color = accent) }
                } else {
                    GoldButton(
                        when (selected?.kind) {
                            PlanKind.LIFETIME -> stringResource(R.string.pro_buy_lifetime, selected?.price.orEmpty())
                            null -> stringResource(R.string.pro_subscribe_pro)
                            else -> stringResource(R.string.pro_subscribe)
                        },
                        selected != null && !ProStore.pending,
                    ) { val p = selected; if (activity != null && p != null) ProStore.buy(activity, p) }
                    if (request.feature.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        RewardedGate(accent = accent, onEarned = {
                            Toast.makeText(ctx, R.string.pro_unlocked_once, Toast.LENGTH_LONG).show()
                            ProStore.grantPass(request.feature); dismiss(); request.action() // feature free for ProConfig.REWARD_PASS_MS
                        })
                    }
                    Box(Modifier.height(40.dp).clickable(enabled = !restoring) {
                        restoring = true
                        ProStore.refresh { found ->
                            restoring = false
                            Toast.makeText(ctx, if (found) R.string.pro_restore_found else R.string.pro_restore_none, Toast.LENGTH_LONG).show()
                        }
                    }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        if (restoring) CircularProgressIndicator(Modifier.size(22.dp), color = accent, strokeWidth = 2.dp)
                        else Text(stringResource(R.string.pro_restore), style = MaterialTheme.typography.labelLarge)
                    }
                    Text(stringResource(if (selected?.kind == PlanKind.LIFETIME) R.string.pro_terms_lifetime else R.string.pro_terms), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private fun manage(ctx: android.content.Context) =
    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** Yearly price divided by 12 in the plan's currency, e.g. "₹60.00"; null for other plans. */
private fun perMonth(p: ProPlan): String? = if (p.kind != PlanKind.YEARLY || p.currency.isEmpty()) null else runCatching {
    java.text.NumberFormat.getCurrencyInstance().apply { currency = java.util.Currency.getInstance(p.currency) }.format(p.micros / 12 / 1_000_000.0)
}.getOrNull()

/** Percent saved by yearly vs 12 x monthly. */
private fun savings(p: ProPlan, all: List<ProPlan>): Int? {
    val monthly = all.firstOrNull { it.kind == PlanKind.MONTHLY } ?: return null
    if (p.kind != PlanKind.YEARLY || monthly.micros <= 0) return null
    return (100 - p.micros * 100 / (monthly.micros * 12)).toInt().takeIf { it in 1..99 }
}

@Composable
private fun GoldButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().height(52.dp), enabled = enabled, shape = RoundedCornerShape(50), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight().background(Gold.gradient, RoundedCornerShape(50)).let { if (enabled) it else it.background(Color.White.copy(alpha = .45f), RoundedCornerShape(50)) }, contentAlignment = Alignment.Center) {
            Text(text, color = Gold.Ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** Close button, faint gold rings and sparkles around a gold crown, two-line title with the last word in gold. */
@Composable
private fun Header(isPro: Boolean, onClose: () -> Unit) {
    val accent = Gold.accent(PdfxTheme.colors.isDark)
    val ringColor = Gold.Mid
    Box(Modifier.fillMaxWidth().drawBehind { drawProArt(ringColor) }) {
        Box(
            Modifier.align(Alignment.TopEnd).padding(12.dp).size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_sv_close), stringResource(R.string.pro_done), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CrownBadge(48.dp)
            Spacer(Modifier.height(12.dp))
            val words = stringResource(R.string.pro_upgrade).trim().split(" ")
            Text(
                buildAnnotatedString { append(words.dropLast(1).joinToString(" ") + " "); withStyle(SpanStyle(color = accent)) { append(words.last()) } },
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            Text(stringResource(if (isPro) R.string.pro_active else R.string.pro_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** Rings and sparkles radiating from the crown (centre is 40 dp below the top: 16 padding + half of 48). */
private fun DrawScope.drawProArt(color: Color) {
    val c = Offset(size.width / 2, 40.dp.toPx())
    listOf(56, 92, 132, 180).forEachIndexed { i, r -> drawCircle(color.copy(alpha = .16f - i * .035f), r.dp.toPx(), c, style = Stroke(1.dp.toPx())) }
    listOf(Triple(-120f, -20f, 3f), Triple(110f, -40f, 4f), Triple(-80f, 50f, 2.5f), Triple(150f, 30f, 2.5f), Triple(-150f, 70f, 2f))
        .forEach { (dx, dy, r) -> drawCircle(color.copy(alpha = .35f), r.dp.toPx(), Offset(c.x + dx.dp.toPx(), c.y + dy.dp.toPx())) }
}

@Composable
private fun BenefitRow(b: Benefit, accent: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Gold.Mid.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(b.icon), null, Modifier.size(22.dp), tint = accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(b.title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(b.sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(4.dp))

/** Flat bordered card; selected = animated gold sweep border + faint gold tint. [best] floats a "Save %" pill on the top border. */
@Composable
private fun PlanCard(plan: ProPlan, selected: Boolean, best: Boolean, save: Int?, compact: Boolean, accent: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(when (plan.kind) { PlanKind.LIFETIME -> R.string.pro_lifetime; PlanKind.YEARLY -> R.string.pro_yearly; PlanKind.MONTHLY -> R.string.pro_monthly })
    val shape = RoundedCornerShape(16.dp)
    val sec = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight().padding(top = 4.dp).clip(shape)
                .background(if (selected) Gold.Mid.copy(alpha = .10f) else MaterialTheme.colorScheme.surface)
                .then(if (selected) Modifier.sweepBorder(Gold.Mid, 16.dp, 2.dp) else Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), shape))
                .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(16.dp),
        ) {
            if (compact) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = sec)
                Spacer(Modifier.height(2.dp))
                Text(plan.price, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                perMonth(plan)?.let { Text(stringResource(R.string.pro_per_month, it), style = MaterialTheme.typography.bodySmall, color = sec) }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = sec)
                    Text(stringResource(R.string.pro_lifetime_sub), style = MaterialTheme.typography.bodySmall, color = sec)
                }
                Text(plan.price, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        if (best && save != null) Text(
            stringResource(R.string.pro_save, save), color = Gold.Ink, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 8.dp).clip(CircleShape).background(Gold.gradient).padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** Selected-card border: a bright gold arc travelling round a dim gold ring . */
@Composable
private fun Modifier.sweepBorder(color: Color, radius: Dp, width: Dp): Modifier {
    val angle by rememberInfiniteTransition(label = "sweep").animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "sweep")
    return drawWithContent {
        drawContent()
        val w = width.toPx()
        val ring = Path().apply {
            fillType = PathFillType.EvenOdd
            addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius.toPx())))
            addRoundRect(RoundRect(w, w, size.width - w, size.height - w, CornerRadius((radius.toPx() - w).coerceAtLeast(0f))))
        }
        clipPath(ring) {
            drawRect(color.copy(alpha = .3f))
            rotate(angle, center) { drawCircle(Brush.sweepGradient(listOf(Color.Transparent, Color.Transparent, color, Color.Transparent), center), size.maxDimension, center) }
        }
    }
}
