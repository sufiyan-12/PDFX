package com.utilityapps.pdfx.engine.render

/** Text of one page; [boxes] holds 4 floats (left, top, right, bottom) per char as 0..1 page fractions, all-zero for separators. */
class PageText(val text: String, val boxes: FloatArray)

const val MIN_ZOOM = 1f
const val MAX_ZOOM = 5f

fun clampZoom(z: Float) = z.coerceIn(MIN_ZOOM, MAX_ZOOM)

/** Bitmap width to request: steps of 256 px so we don't re-render on every pinch frame, capped so memory stays bounded. */
fun renderWidth(viewPx: Int, zoom: Float, cap: Int = 2560): Int {
    if (zoom <= 1f) return viewPx
    val q = ((viewPx * zoom).toInt() + 255) / 256 * 256
    return minOf(q, maxOf(cap, viewPx))
}

/** Case-insensitive, non-overlapping matches in reading order. */
fun findAll(text: String, query: String): List<IntRange> {
    if (query.isEmpty()) return emptyList()
    val out = ArrayList<IntRange>()
    var i = text.indexOf(query, 0, ignoreCase = true)
    while (i >= 0) { out += i until i + query.length; i = text.indexOf(query, i + query.length, ignoreCase = true) }
    return out
}

/** Index of the first hit on or after [page] (hits sorted by page), so "next" starts where the reader is; wraps to 0. */
fun firstHitFrom(hitPages: List<Int>, page: Int): Int = hitPages.indexOfFirst { it >= page }.let { if (it < 0) 0 else it }

fun wrapIndex(i: Int, size: Int, delta: Int) = if (size == 0) 0 else ((i + delta) % size + size) % size

/** Union of the char boxes in [r] as [left, top, right, bottom] fractions, or null if none are visible. */
fun rectOf(pt: PageText, r: IntRange): FloatArray? {
    var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var rr = 0f; var b = 0f; var any = false
    for (i in r) {
        if (i < 0 || i * 4 + 3 >= pt.boxes.size) continue
        val k = i * 4
        if (pt.boxes[k + 2] <= pt.boxes[k]) continue
        any = true
        l = minOf(l, pt.boxes[k]); t = minOf(t, pt.boxes[k + 1]); rr = maxOf(rr, pt.boxes[k + 2]); b = maxOf(b, pt.boxes[k + 3])
    }
    return if (any) floatArrayOf(l, t, rr, b) else null
}

/** Word under the point ([x], [y] are page fractions), or null. */
fun wordAt(pt: PageText, x: Float, y: Float, tol: Float = 0.01f): IntRange? {
    val n = pt.boxes.size / 4
    val hit = (0 until n).firstOrNull { i ->
        val k = i * 4
        pt.boxes[k + 2] > pt.boxes[k] && !pt.text[i].isWhitespace() &&
            x >= pt.boxes[k] - tol && x <= pt.boxes[k + 2] + tol && y >= pt.boxes[k + 1] - tol && y <= pt.boxes[k + 3] + tol
    } ?: return null
    var s = hit; var e = hit
    while (s > 0 && !pt.text[s - 1].isWhitespace()) s--
    while (e < pt.text.length - 1 && !pt.text[e + 1].isWhitespace()) e++
    return s..e
}

val NIGHT_MATRIX = floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)
val SEPIA_MATRIX = floatArrayOf(.393f, .769f, .189f, 0f, 0f, .349f, .686f, .168f, 0f, 0f, .272f, .534f, .131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
