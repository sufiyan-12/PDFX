package com.utilityapps.pdfx.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

/** What a reorderable row gets: [handle] starts a drag at once (put it on a grip icon); the whole row also drags after a long press. */
class ReorderScope(val dragging: Boolean, val handle: Modifier)

/** Column whose rows the user drags to reorder; [onMove] is called with adjacent indices as the row passes its neighbours. */
@Composable
fun <T : Any> ReorderColumn(items: List<T>, key: (T) -> Any, onMove: (Int, Int) -> Unit, spacing: Dp = 12.dp, row: @Composable ReorderScope.(Int, T) -> Unit) {
    val gap = with(LocalDensity.current) { spacing.toPx() }
    val heights = remember { mutableStateMapOf<Any, Int>() }
    var dragKey by remember { mutableStateOf<Any?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val list by rememberUpdatedState(items)
    val move by rememberUpdatedState(onMove)
    fun drag(dy: Float) {
        offset += dy
        val k = dragKey ?: return
        var i = list.indexOfFirst { key(it) == k }
        while (i < list.lastIndex) { val h = (heights[key(list[i + 1])] ?: break) + gap; if (offset < h / 2) break; move(i, i + 1); offset -= h; i++ }
        while (i > 0) { val h = (heights[key(list[i - 1])] ?: break) + gap; if (offset > -h / 2) break; move(i, i - 1); offset += h; i-- }
    }
    val end = { dragKey = null; offset = 0f }
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.forEachIndexed { i, item ->
            val k = key(item)
            key(k) {
                val active = dragKey == k
                val start: (Offset) -> Unit = { dragKey = k; offset = 0f }
                Column(
                    Modifier.onSizeChanged { heights[k] = it.height }
                        .zIndex(if (active) 1f else 0f)
                        .graphicsLayer { translationY = if (active) offset else 0f }
                        .then(if (active) Modifier.shadow(8.dp, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) else Modifier)
                        .pointerInput(k) { detectDragGesturesAfterLongPress(start, end, end) { c, d -> c.consume(); drag(d.y) } },
                ) {
                    ReorderScope(active, Modifier.pointerInput(k) { detectDragGestures(start, end, end) { c, d -> c.consume(); drag(d.y) } }).row(i, item)
                }
            }
        }
    }
}

/**
 * Long-press-and-drag reordering for a LazyVerticalGrid. Put [modifier] on the grid and [itemModifier] on each item
 * (keyed exactly like the grid items); [onMove] swaps two indices as the dragged item passes over another one.
 */
class GridReorder(private val state: LazyGridState, private val onMove: (Int, Int) -> Unit) {
    var dragKey by mutableStateOf<Any?>(null); private set
    private var origin = Offset.Zero // item top-left when picked up, in grid coordinates
    private var total = Offset.Zero

    fun displacement(key: Any): Offset {
        if (key != dragKey) return Offset.Zero
        val now = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return Offset.Zero
        return origin + total - Offset(now.offset.x.toFloat(), now.offset.y.toFloat())
    }

    fun start(at: Offset) {
        val hit = state.layoutInfo.visibleItemsInfo.firstOrNull { at.x.toInt() in it.offset.x until it.offset.x + it.size.width && at.y.toInt() in it.offset.y until it.offset.y + it.size.height } ?: return
        dragKey = hit.key; origin = Offset(hit.offset.x.toFloat(), hit.offset.y.toFloat()); total = Offset.Zero
    }

    fun drag(by: Offset) {
        val k = dragKey ?: return
        total += by
        val items = state.layoutInfo.visibleItemsInfo
        val cur = items.firstOrNull { it.key == k } ?: return
        val centre = origin + total + Offset(cur.size.width / 2f, cur.size.height / 2f)
        val target = items.firstOrNull { it.key != k && centre.x.toInt() in it.offset.x until it.offset.x + it.size.width && centre.y.toInt() in it.offset.y until it.offset.y + it.size.height }
        if (target != null) onMove(cur.index, target.index)
    }

    fun end() { dragKey = null; total = Offset.Zero }

    /** Scroll speed (px per drag event) when the dragged item nears the top/bottom edge. */
    fun edgeScroll(): Float {
        val k = dragKey ?: return 0f
        val cur = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == k } ?: return 0f
        val y = origin.y + total.y
        val h = state.layoutInfo.viewportSize.height
        return when { y + cur.size.height > h - 40 -> 24f; y < 40 -> -24f; else -> 0f }
    }
}

@Composable
fun rememberGridReorder(state: LazyGridState, onMove: (Int, Int) -> Unit): GridReorder {
    val move by rememberUpdatedState(onMove)
    return remember(state) { GridReorder(state) { a, b -> move(a, b) } }
}

@Composable
fun Modifier.gridReorder(r: GridReorder, state: LazyGridState): Modifier {
    val scope = rememberCoroutineScope()
    return pointerInput(r) {
        detectDragGesturesAfterLongPress(onDragStart = r::start, onDragEnd = r::end, onDragCancel = r::end) { c, d ->
            c.consume(); r.drag(d)
            r.edgeScroll().takeIf { it != 0f }?.let { s -> scope.launch { state.scrollBy(s) } }
        }
    }
}

fun Modifier.gridItem(r: GridReorder, key: Any): Modifier = zIndex(if (r.dragKey == key) 1f else 0f)
    .graphicsLayer { val d = r.displacement(key); translationX = d.x; translationY = d.y; if (r.dragKey == key) { scaleX = 1.05f; scaleY = 1.05f } }
