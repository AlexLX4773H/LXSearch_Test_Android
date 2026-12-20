package com.example.lxsearch.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorCheckTest {

    private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** A thumbnail made of [count] pixels of each colour, in order. */
    private fun page(vararg parts: Pair<Int, Int>): IntArray =
        parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()

    @Test
    fun aGrayPageIsNotColor() {
        val grays = IntArray(256) { v -> rgb(v, v, v) }
        assertFalse(ColorCheck.isColorPage(grays))
    }

    @Test
    fun aSepiaTintedBlackAndWhitePageIsNotColor() {
        // Yellowed paper, brownish ink and mid tones: one tint at different brightness.
        val sepia = page(rgb(240, 228, 196) to 80, rgb(40, 36, 30) to 10, rgb(140, 132, 113) to 10)
        assertFalse(ColorCheck.isColorPage(sepia))
    }

    @Test
    fun aPageOfSkinAndBlueIsColor() {
        val colorful = page(rgb(220, 180, 150) to 50, rgb(80, 120, 220) to 50)
        assertTrue(ColorCheck.isColorPage(colorful))
    }

    @Test
    fun aGrayPageWithASmallRedLogoIsNotColor() {
        val logo = page(rgb(128, 128, 128) to 97, rgb(220, 30, 30) to 3)
        assertFalse(ColorCheck.isColorPage(logo))
    }

    @Test
    fun aWhitePageWithSomeSkinToneIsColor() {
        val mostlyWhite = page(rgb(255, 255, 255) to 85, rgb(220, 180, 150) to 15)
        assertTrue(ColorCheck.isColorPage(mostlyWhite))
    }

    @Test
    fun anEmptyThumbnailIsNotColor() {
        assertFalse(ColorCheck.isColorPage(IntArray(0)))
    }

    @Test
    fun aGalleryIsColorWhenAtLeastHalfItsCheckedPagesAre() {
        assertTrue(ColorCheck.isColorGallery(colorPages = 3, checkedPages = 5))
        assertFalse(ColorCheck.isColorGallery(colorPages = 2, checkedPages = 5))
        assertTrue(ColorCheck.isColorGallery(colorPages = 1, checkedPages = 2))
        assertFalse(ColorCheck.isColorGallery(colorPages = 0, checkedPages = 0))
    }
}
