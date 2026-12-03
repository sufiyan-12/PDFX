package com.utilityapps.pdfx.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Bumped by the tab host each time a tab becomes the current one; 0 means "never shown yet". */
val LocalEntrance = compositionLocalOf { 0 }

/** Cards rise and fade in one after another (staggered by [index]) every time their tab opens. */
fun Modifier.cardEntrance(index: Int): Modifier = composed {
    val tick = LocalEntrance.current
    val p = remember { Animatable(if (tick > 0) 0f else 1f) }
    LaunchedEffect(tick) {
        if (tick == 0) return@LaunchedEffect
        p.snapTo(0f)
        delay(index.coerceAtMost(8) * 45L)
        p.animateTo(1f, spring(dampingRatio = .75f, stiffness = 300f))
    }
    graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1f - p.value) * 36.dp.toPx() }
}
