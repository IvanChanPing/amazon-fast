package com.amazonfast.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.os.SystemClock
import android.widget.MediaController
import android.widget.VideoView
import kotlinx.coroutines.launch

/**
 * Full-screen photos, as in Amazon's app: wooden bar with CANCEL, white ground, small photos at the bottom with a black line under the one shown.
 * More than Amazon's: the tapped photo grows out of its place in the page and goes back into it, and the black line follows the finger.
 * Two fingers or a double tap enlarge. Opened by tapping a photo on the product page (Shop.zoom), closed by CANCEL or Back.
 */
@Composable
internal fun Viewer(s: Shop, z: Zoom) {
    val t = remember { Animatable(0f) } // 0 = still in the page, 1 = fills the screen
    LaunchedEffect(z.open) {
        t.animateTo(if (z.open) 1f else 0f, glide(if (z.open) 340 else 280))
        if (!z.open) s.zoom = null
    }
    val pager = rememberPagerState(z.at) { z.photos.size }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { z.at = it } }
    var here by remember { mutableStateOf(Rect.Zero) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().drawBehind { drawRect(Color.White, alpha = t.value) }.pointerInput(Unit) { detectTapGestures { } }) {
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = t.value }.wood().statusBarsPadding().height(60.dp), Alignment.CenterEnd) {
            Box(Modifier.clickable(role = Role.Button) { z.open = false }.padding(20.dp, 16.dp)) { T("CANCEL", 14.sp) }
        }
        HorizontalPager(
            pager,
            Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { here = it.boundsInRoot() }.graphicsLayer {
                val k = t.value
                if (here.width > 0f && z.from.width > 0f) {
                    val small = z.from.width / here.width
                    scaleX = small + (1f - small) * k
                    scaleY = scaleX
                    translationX = (z.from.center.x - here.center.x) * (1f - k)
                    translationY = (z.from.center.y - here.center.y) * (1f - k)
                } else alpha = k
            },
            flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = glide(280)), beyondViewportPageCount = 1,
        ) { n -> Zoomable(z.photos[n]) }
        val sideways = rememberScrollState()
        val wide = with(LocalDensity.current) { 51.dp.roundToPx() }
        LaunchedEffect(pager.currentPage) { sideways.animateScrollTo((pager.currentPage - 2).coerceAtLeast(0) * wide, glide(260)) }
        Row(
            Modifier.fillMaxWidth().graphicsLayer { alpha = t.value }.horizontalScroll(sideways).drawBehind {
                val line = 5.dp.toPx()
                drawRect(Color.Black, Offset((pager.currentPage + pager.currentPageOffsetFraction) * wide, size.height - line), Size(wide.toFloat(), line))
            }.padding(bottom = 10.dp),
        ) {
            z.photos.forEachIndexed { n, url ->
                Box(Modifier.size(51.dp, 46.dp).clickable(role = Role.Button) { scope.launch { pager.animateScrollToPage(n, animationSpec = glide(320)) } }, Alignment.Center) { Photo(url, Modifier.size(31.dp, 41.dp)) }
            }
        }
        Spacer(Modifier.height(14.dp).navigationBarsPadding())
    }
}

/** A product video, full screen on black, with the phone's own player (it can read Amazon's video addresses itself). Closed by the cross or Back. */
@Composable
internal fun Player(f: Film, close: () -> Unit) {
    var note by remember { mutableStateOf("Loading the video...") }
    val failed = note.startsWith("VIDEO")
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }, Alignment.Center) {
        AndroidView(
            { ctx ->
                VideoView(ctx).apply {
                    val from = SystemClock.uptimeMillis()
                    setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                    setOnPreparedListener {
                        note = ""
                        Diag.note("video: plays after ${SystemClock.uptimeMillis() - from} ms")
                        start()
                    }
                    setOnErrorListener { _, what, extra ->
                        note = "VIDEO FAILED: the phone's player could not open it ($what, $extra)."
                        Diag.note("video: failed $what $extra")
                        true
                    }
                    setVideoPath(f.url)
                }
            },
            Modifier.fillMaxWidth(), onRelease = { it.stopPlayback() },
        )
        if (note.isNotEmpty()) T(note, 16.sp, if (failed) Color(0xFFFF8A8A) else Color.White, failed, m = Modifier.padding(24.dp), center = true)
        Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tap("Close", CROSS, color = Color.White, tap = close)
            T(f.title, 15.sp, Color.White, lines = 2, m = Modifier.padding(start = 8.dp, end = 16.dp))
        }
    }
}

@Composable
private fun Zoomable(url: String) {
    var k by remember { mutableFloatStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    fun held(o: Offset, by: Float, w: Int, h: Int) = Offset(o.x.coerceIn(-w * (by - 1) / 2, w * (by - 1) / 2), o.y.coerceIn(-h * (by - 1) / 2, h * (by - 1) / 2))
    fun to(big: Float) = scope.launch {
        val k0 = k
        val move0 = move
        animate(0f, 1f, animationSpec = glide(260)) { a, _ ->
            k = k0 + (big - k0) * a
            move = move0 * (1f - a)
        }
    }
    Photo(
        url,
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val e = awaitPointerEvent()
                    if (e.changes.count { it.pressed } >= 2 || k > 1f) { // otherwise the finger turns the page
                        k = (k * e.calculateZoom()).coerceIn(1f, 5f)
                        move = held(move + e.calculatePan(), k, size.width, size.height)
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (e.changes.any { it.pressed })
                if (k > 1f && k < 1.08f) to(1f)
            }
        }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { to(if (k > 1f) 1f else 2.5f) }) }.graphicsLayer {
            scaleX = k
            scaleY = k
            translationX = move.x
            translationY = move.y
        },
    )
}
