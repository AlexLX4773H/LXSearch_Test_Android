package com.example.lxsearch.ui.searchview

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.fillScale
import com.example.lxsearch.core.maxPan
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.ui.image.AppImageLoader
import com.example.lxsearch.ui.image.imageModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_ZOOM = 5f
private const val SIDE_ZONE = 0.35f

/** Double-tap does nothing when filling the screen would zoom less than this (normal-shaped pages). */
private const val MIN_FILL_ZOOM = 1.05f

/** Duration of the double-tap zoom in/out animation. */
private const val FILL_ZOOM_MILLIS = 200

/** Duration of a page turn triggered by a tap (swipes use the pager's own fling). */
private const val TAP_TURN_MILLIS = 180

/**
 * Full-screen image reader for a folder of images or a .cbz/.zip.
 *
 * Reading order is left-to-right: the next page sits to the RIGHT, so tapping the right side or
 * swiping towards the left moves forward; tapping the left side goes back. The centre toggles the
 * overlay. Pinch zooms up to 5×; a double tap in the centre zooms a wide or narrow page just enough
 * to fill the screen (and back), without delaying side taps.
 */
@Composable
fun ReaderScreen(
    sourcePath: String,
    startEntry: String?,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pages by remember(sourcePath) { mutableStateOf<List<LocalMedia.Page>?>(null) }
    var error by remember(sourcePath) { mutableStateOf<String?>(null) }

    LaunchedEffect(sourcePath) {
        val result = withContext(Dispatchers.IO) { runCatching { LocalMedia.pages(File(sourcePath)) } }
        result.onSuccess { pages = it }.onFailure { error = it.message ?: "Could not open $sourcePath" }
    }

    HideSystemBars()

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        val loaded = pages
        when {
            error != null -> CenterMessage(error!!, Error)
            loaded == null -> CircularProgressIndicator(color = Primary, modifier = Modifier.align(Alignment.Center))
            loaded.isEmpty() -> CenterMessage("No images found in ${File(sourcePath).name}", Color.White)
            else -> {
                val startIndex = remember(loaded) {
                    loaded.indexOfFirst { it.name == startEntry }.coerceAtLeast(0)
                }
                ReaderPager(
                    title = File(sourcePath).name,
                    pages = loaded,
                    startIndex = startIndex,
                    onBack = onBack,
                    onOpenFolder = { onOpenFolder(LocalMedia.readerFolder(sourcePath)) },
                )
            }
        }
    }
}

@Composable
private fun ReaderPager(
    title: String,
    pages: List<LocalMedia.Page>,
    startIndex: Int,
    onBack: () -> Unit,
    onOpenFolder: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = startIndex) { pages.size }
    val scope = rememberCoroutineScope()
    val imageLoader = AppImageLoader.get(LocalContext.current)
    var showOverlay by remember { mutableStateOf(true) }
    var currentZoom by remember { mutableFloatStateOf(1f) }

    // True while a tap-triggered turn animates. Swiping is switched off meanwhile: otherwise the
    // pager treats a touch during the animation as "stop scrolling", snaps back and swallows the tap,
    // so fast repeated taps would lose pages.
    var tapTurning by remember { mutableStateOf(false) }
    var turnToken by remember { mutableIntStateOf(0) }

    // Step from targetPage, not currentPage, so each quick tap advances one more page even while
    // the previous turn is still animating.
    fun step(delta: Int) {
        val page = pagerState.targetPage + delta
        if (page !in pages.indices) return
        val token = ++turnToken
        tapTurning = true
        scope.launch {
            try {
                pagerState.animateScrollToPage(page, animationSpec = tween(TAP_TURN_MILLIS, easing = FastOutSlowInEasing))
            } finally {
                if (token == turnToken) tapTurning = false
            }
        }
    }

    HorizontalPager(
        state = pagerState,
        userScrollEnabled = currentZoom <= 1f && !tapTurning,
        beyondViewportPageCount = 1,
        key = { pages[it].key },
        modifier = Modifier.fillMaxSize(),
    ) { index ->
        ZoomablePage(
            model = pages[index].imageModel(),
            imageLoader = imageLoader,
            description = pages[index].name,
            isCurrent = pagerState.currentPage == index,
            onZoomChanged = { if (pagerState.currentPage == index) currentZoom = it },
            // Left-to-right reading: right side = next page, left side = previous.
            onTapLeft = { step(-1) },
            onTapRight = { step(+1) },
            onTapCenter = { showOverlay = !showOverlay },
        )
    }

    ReaderOverlay(
        visible = showOverlay,
        title = title,
        pageName = pages.getOrNull(pagerState.currentPage)?.name.orEmpty(),
        pagerState = pagerState,
        onBack = onBack,
        onOpenFolder = onOpenFolder,
    )
}

@Composable
private fun ZoomablePage(
    model: Any,
    imageLoader: ImageLoader,
    description: String,
    isCurrent: Boolean,
    onZoomChanged: (Float) -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Decoded image size, known once loaded; drives double-tap fill zoom and pan limits.
    var imageSize by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingCenterTap by remember { mutableStateOf<Job?>(null) }
    // Running double-tap zoom animation, and the scale it is heading to (equals scale when idle).
    var zoomAnim by remember { mutableStateOf<Job?>(null) }
    var zoomTarget by remember { mutableFloatStateOf(1f) }
    // Always decode at the image's full resolution (never downsampled to the view size), so pages
    // stay crisp both at fit-to-screen and when zoomed in.
    val request = remember(model) {
        ImageRequest.Builder(context)
            .data(model)
            .size(Size.ORIGINAL)
            .precision(Precision.EXACT)
            .build()
    }

    fun clampOffset(raw: Offset, s: Float): Offset {
        val (maxX, maxY) = maxPan(s, imageSize.width, imageSize.height, size.width, size.height)
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    fun setZoom(newScale: Float, newOffset: Offset) {
        scale = newScale
        zoomTarget = newScale
        offset = clampOffset(newOffset, newScale)
        onZoomChanged(newScale)
    }

    // Quick animated zoom from the current scale/offset to the target. Both ends are within the pan
    // limits, which grow linearly with scale, so the in-between frames are too.
    fun animateZoomTo(targetScale: Float, targetOffset: Offset) {
        val startScale = scale
        val startOffset = offset
        val endOffset = clampOffset(targetOffset, targetScale)
        val zoomingIn = targetScale > 1f
        zoomTarget = targetScale
        zoomAnim?.cancel()
        // Disable pager swipes as soon as a zoom-in starts; re-enable only once fully back at fit.
        if (zoomingIn) onZoomChanged(targetScale)
        zoomAnim = scope.launch {
            try {
                animate(0f, 1f, animationSpec = tween(FILL_ZOOM_MILLIS, easing = FastOutSlowInEasing)) { t, _ ->
                    scale = lerp(startScale, targetScale, t)
                    offset = lerp(startOffset, endOffset, t)
                }
            } finally {
                if (!zoomingIn && zoomTarget == targetScale) onZoomChanged(scale)
            }
        }
    }

    // Double-tap in the centre: zoom just enough to fill the screen (wide or narrow pages), or back to fit.
    // Decides from the target, so a double-tap during the animation reverses it.
    fun toggleFillZoom(tap: Offset) {
        if (zoomTarget > 1f) {
            animateZoomTo(1f, Offset.Zero)
            return
        }
        val fill = fillScale(imageSize.width, imageSize.height, size.width, size.height, MAX_ZOOM)
        if (fill <= MIN_FILL_ZOOM) return // already fills the screen
        val center = Offset(size.width / 2f, size.height / 2f)
        animateZoomTo(fill, (center - tap) * (fill - 1f))
    }

    // Leaving a page resets its zoom (no animation), so coming back shows the whole page.
    LaunchedEffect(isCurrent) {
        if (!isCurrent) {
            zoomAnim?.cancel()
            if (scale != 1f) setZoom(1f, Offset.Zero)
        }
        if (isCurrent) onZoomChanged(scale)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            // Pinch / pan. Only consumes events while zooming, so single-finger swipes at 1x reach the pager.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (zoom != 1f || pan != Offset.Zero) {
                                // A pinch or pan takes over from a running double-tap zoom.
                                zoomAnim?.cancel()
                                val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                                setZoom(newScale, if (newScale == 1f) Offset.Zero else offset + pan)
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                // No onDoubleTap here: that would delay every tap. Side taps fire at once; a centre tap
                // waits one double-tap timeout to see whether a second centre tap follows.
                val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
                detectTapGestures(
                    onTap = { tap ->
                        val x = tap.x / this.size.width
                        when {
                            x < SIDE_ZONE -> onTapLeft()
                            x > 1f - SIDE_ZONE -> onTapRight()
                            pendingCenterTap?.isActive == true -> {
                                pendingCenterTap?.cancel()
                                pendingCenterTap = null
                                toggleFillZoom(tap)
                            }
                            else -> pendingCenterTap = scope.launch {
                                delay(doubleTapTimeout)
                                onTapCenter()
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            imageLoader = imageLoader,
            contentDescription = description,
            contentScale = ContentScale.Fit,
            onSuccess = { state ->
                val drawable = state.result.drawable
                imageSize = IntSize(drawable.intrinsicWidth, drawable.intrinsicHeight)
            },
            // High-quality filtering keeps large pages sharp when scaled down to fit the screen.
            filterQuality = FilterQuality.High,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

@Composable
private fun ReaderOverlay(
    visible: Boolean,
    title: String,
    pageName: String,
    pagerState: PagerState,
    onBack: () -> Unit,
    onOpenFolder: () -> Unit,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .safeDrawingPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        pageName,
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onOpenFolder) {
                    Icon(Icons.Filled.DriveFolderUpload, "Open folder", tint = Primary)
                }
                Text(
                    "${pagerState.currentPage + 1} / ${pagerState.pageCount}",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun CenterMessage(text: String, color: Color) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Immersive mode while the reader is on screen; bars come back on swipe and when leaving. */
@Composable
private fun HideSystemBars() {
    val view = LocalView.current
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(activity) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
