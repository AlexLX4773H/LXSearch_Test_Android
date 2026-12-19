package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomMathTest {

    private val viewW = 1080
    private val viewH = 2400

    @Test
    fun wideImageFillsHeight() {
        val fitted = fittedSize(2000, 1000, viewW, viewH)!!
        assertEquals(1080f, fitted.width, 0.01f)
        assertEquals(540f, fitted.height, 0.01f)
        assertEquals(2400f / 540f, fillScale(2000, 1000, viewW, viewH, 5f), 0.01f)
    }

    @Test
    fun narrowImageFillsWidth() {
        assertEquals(3.6f, fillScale(500, 4000, viewW, viewH, 5f), 0.01f)
    }

    @Test
    fun sameAspectNeedsNoZoom() {
        assertEquals(1f, fillScale(540, 1200, viewW, viewH, 5f), 0.001f)
    }

    @Test
    fun veryWideIsCapped() {
        assertEquals(5f, fillScale(10000, 500, viewW, viewH, 5f), 0.001f)
    }

    @Test
    fun unknownSizesGiveOne() {
        assertEquals(1f, fillScale(0, 0, viewW, viewH, 5f), 0.001f)
        assertEquals(1f, fillScale(2000, 1000, 0, 0, 5f), 0.001f)
    }

    @Test
    fun panAtFillScaleOnlyAlongTheLongSide() {
        val s = fillScale(2000, 1000, viewW, viewH, 5f)
        val (maxX, maxY) = maxPan(s, 2000, 1000, viewW, viewH)
        assertTrue(maxX > 0f)
        assertEquals(0f, maxY, 0.5f)
    }

    @Test
    fun panFallsBackToViewWhenImageUnknown() {
        val (maxX, maxY) = maxPan(2f, 0, 0, viewW, viewH)
        assertEquals(540f, maxX, 0.01f)
        assertEquals(1200f, maxY, 0.01f)
    }
}
