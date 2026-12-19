package com.example.lxsearch.core

import kotlin.math.max
import kotlin.math.min

/** On-screen width/height of an image drawn with ContentScale.Fit inside a view. */
data class FittedSize(val width: Float, val height: Float)

/** Size of an [imageW]×[imageH] image fitted (ContentScale.Fit) into a [viewW]×[viewH] view; null if any size is unknown. */
fun fittedSize(imageW: Int, imageH: Int, viewW: Int, viewH: Int): FittedSize? {
    if (imageW <= 0 || imageH <= 0 || viewW <= 0 || viewH <= 0) return null
    val fit = min(viewW.toFloat() / imageW, viewH.toFloat() / imageH)
    return FittedSize(imageW * fit, imageH * fit)
}

/**
 * Zoom (relative to fit) at which the image just fills the view: a wide page fills the height, a
 * narrow one fills the width. 1 when the image already fills the view or sizes are unknown;
 * never more than [maxZoom].
 */
fun fillScale(imageW: Int, imageH: Int, viewW: Int, viewH: Int, maxZoom: Float): Float {
    val fitted = fittedSize(imageW, imageH, viewW, viewH) ?: return 1f
    return max(viewW / fitted.width, viewH / fitted.height).coerceIn(1f, maxZoom)
}

/**
 * How far a zoomed image may be panned from centre on each axis, so its edges never move inside
 * the view (no black bars). Falls back to the whole view when the image size is unknown.
 */
fun maxPan(scale: Float, imageW: Int, imageH: Int, viewW: Int, viewH: Int): Pair<Float, Float> {
    val fitted = fittedSize(imageW, imageH, viewW, viewH) ?: FittedSize(viewW.toFloat(), viewH.toFloat())
    return max(0f, (fitted.width * scale - viewW) / 2f) to max(0f, (fitted.height * scale - viewH) / 2f)
}
