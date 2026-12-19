package com.example.lxsearch.ui.searchview

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.ui.image.AppImageLoader
import com.example.lxsearch.ui.image.imageModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val SIDE_ZONE = 0.35f

/**
 * Full-screen image reader for a folder of images or a .cbz/.zip.
 *
 * Reading order is right-to-left: the next page sits to the LEFT, so tapping the left side or
 * swiping towards the right moves forward; tapping the right side goes back.
 */
@Composable
fun ReaderScreen(
    sourcePath: String,
    startEntry: String?,
    onBack: () -> Unit,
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
) {
    val pagerState = rememberPagerState(initialPage = startIndex) { pages.size }
    val scope = rememberCoroutineScope()
    val imageLoader = AppImageLoader.get(LocalContext.current)
    var showOverlay by remember { mutableStateOf(true) }
    var currentZoom by remember { mutableFloatStateOf(1f) }

    fun goTo(page: Int) {
        if (page in pages.indices) scope.launch { pagerState.animateScrollToPage(page) }
    }

    HorizontalPager(
        state = pagerState,
        reverseLayout = true,
        userScrollEnabled = currentZoom <= 1f,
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
            onTapLeft = { goTo(pagerState.currentPage + 1) },
            onTapRight = { goTo(pagerState.currentPage - 1) },
            onTapCenter = { showOverlay = !showOverlay },
        )
    }

    ReaderOverlay(
        visible = showOverlay,
        title = title,
        pagerState = pagerState,
        onBack = onBack,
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
    val context = LocalContext.current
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
        val maxX = size.width * (s - 1f) / 2f
        val maxY = size.height * (s - 1f) / 2f
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    fun setZoom(newScale: Float, newOffset: Offset) {
        scale = newScale
        offset = clampOffset(newOffset, newScale)
        onZoomChanged(newScale)
    }

    // Leaving a page resets its zoom, so coming back shows the whole page.
    LaunchedEffect(isCurrent) {
        if (!isCurrent && scale != 1f) setZoom(1f, Offset.Zero)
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
                            val newScale = (scale * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                            setZoom(newScale, if (newScale == 1f) Offset.Zero else offset + event.calculatePan())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tap ->
                        val x = tap.x / this.size.width
                        when {
                            x < SIDE_ZONE -> onTapLeft()
                            x > 1f - SIDE_ZONE -> onTapRight()
                            else -> onTapCenter()
                        }
                    },
                    onDoubleTap = { tap ->
                        if (scale > 1f) {
                            setZoom(1f, Offset.Zero)
                        } else {
                            val center = Offset(this.size.width / 2f, this.size.height / 2f)
                            setZoom(DOUBLE_TAP_ZOOM, (center - tap) * (DOUBLE_TAP_ZOOM - 1f))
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
    pagerState: PagerState,
    onBack: () -> Unit,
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
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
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
