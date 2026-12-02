package com.utilityapps.pdfx

import com.utilityapps.pdfx.engine.render.PageText
import com.utilityapps.pdfx.engine.render.clampZoom
import com.utilityapps.pdfx.engine.render.findAll
import com.utilityapps.pdfx.engine.render.firstHitFrom
import com.utilityapps.pdfx.engine.render.rectOf
import com.utilityapps.pdfx.engine.render.renderWidth
import com.utilityapps.pdfx.engine.render.wordAt
import com.utilityapps.pdfx.engine.render.wrapIndex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerMathTest {
    // "ab cd": each char 0.1 wide, space is a zero box
    private val pt = PageText("ab cd", floatArrayOf(0f, 0f, .1f, .1f, .1f, 0f, .2f, .1f, 0f, 0f, 0f, 0f, .3f, 0f, .4f, .1f, .4f, 0f, .5f, .1f))

    @Test fun zoomClamp() { assertEquals(1f, clampZoom(.3f)); assertEquals(5f, clampZoom(9f)); assertEquals(2f, clampZoom(2f)) }

    @Test fun renderWidthBounded() {
        assertEquals(1000, renderWidth(1000, 1f))
        assertEquals(1280, renderWidth(1000, 1.2f))
        assertEquals(2560, renderWidth(1000, 5f))
        assertEquals(3000, renderWidth(3000, 5f))
    }

    @Test fun findIgnoresCaseNoOverlap() {
        assertEquals(listOf(0..1, 2..3), findAll("aAaa", "aa"))
        assertEquals(emptyList<IntRange>(), findAll("abc", ""))
    }

    @Test fun hitsStartAtReadersPage() {
        assertEquals(2, firstHitFrom(listOf(0, 1, 4, 4), 3))
        assertEquals(0, firstHitFrom(listOf(0, 1), 5))
        assertEquals(2, wrapIndex(0, 3, -1)); assertEquals(0, wrapIndex(2, 3, 1))
    }

    @Test fun rectUnionAndWord() {
        assertArrayEquals(floatArrayOf(0f, 0f, .2f, .1f), rectOf(pt, 0..1)!!, 1e-6f)
        assertNull(rectOf(pt, 2..2))
        assertEquals(3..4, wordAt(pt, .45f, .05f))
        assertNull(wordAt(pt, .9f, .9f))
    }
}
