package com.example.lxsearch.core

import kotlin.math.hypot

/**
 * Decides whether pages are in color or black and white, from a small thumbnail's ARGB pixels.
 * Pure code so it runs in unit tests; the Android side only decodes the thumbnail.
 *
 * Each pixel's chroma (Cb/Cr) is compared with the page's average chroma rather than with pure
 * gray, so a uniform tint (yellowed paper, sepia scans) doesn't make a black-and-white page count
 * as color. The thresholds are starting points, to be tuned on real galleries.
 */
object ColorCheck {

    /** Thumbnails are decoded with their short side at about this size; plenty to judge color. */
    const val THUMBNAIL_SHORT_SIDE_PX = 128

    /** A pixel is colored when its chroma is this far (0–255 scale) from the page's average chroma. */
    const val CHROMA_DEVIATION = 18.0

    /** A page is color when at least this share of its pixels is colored; small logos stay below it. */
    const val MIN_COLORED_PIXEL_FRACTION = 0.10

    fun isColorPage(pixels: IntArray): Boolean {
        if (pixels.isEmpty()) return false
        val cb = DoubleArray(pixels.size)
        val cr = DoubleArray(pixels.size)
        var sumCb = 0.0
        var sumCr = 0.0
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            cb[i] = -0.168736 * r - 0.331264 * g + 0.5 * b
            cr[i] = 0.5 * r - 0.418688 * g - 0.081312 * b
            sumCb += cb[i]
            sumCr += cr[i]
        }
        val meanCb = sumCb / pixels.size
        val meanCr = sumCr / pixels.size
        val colored = pixels.indices.count { hypot(cb[it] - meanCb, cr[it] - meanCr) > CHROMA_DEVIATION }
        return colored >= pixels.size * MIN_COLORED_PIXEL_FRACTION
    }

    /** At least half of the pages that could be checked are color. */
    fun isColorGallery(colorPages: Int, checkedPages: Int): Boolean =
        checkedPages > 0 && colorPages * 2 >= checkedPages
}
