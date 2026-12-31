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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import android.os.SystemClock
import android.widget.MediaController
import android.widget.VideoView
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.geometry.lerp as between

/**
 * Full-screen photos, as in Amazon's app: wooden bar with CANCEL, white ground, small photos at the bottom with a black line under the one shown.
 * More than Amazon's: the tapped photo grows out of its place in the page and goes back into it, and the black line follows the finger.
 * There is only ever one photo to be seen: the one in the page is not drawn while it is here (`away`), and this one starts exactly on it. Closing turns
 * it round from wherever it is.
 * Two fingers or a double tap enlarge. Opened by tapping a photo on the product page (Shop.zoom), closed by CANCEL, Back, or pulling the photo up or down.
 */
@Composable
internal fun Viewer(z: Zoom, gone: () -> Unit) {
    val t = remember { Animatable(0f) } // 0 = still in the page, 1 = fills the screen
    LaunchedEffect(z.open) {
        t.animateTo(if (z.open) 1f else 0f, glide(if (z.open) 340 else 280))
        if (!z.open) gone() // the photo in the page is drawn again in the same picture
    }
    val pager = rememberPagerState(z.at) { z.photos.size }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { z.at = it } }
    val here = remember { arrayOf(Rect.Zero) }
    val grip = remember { Grip() }
    val scope = rememberCoroutineScope()
    fun ground() = t.value * grip.ground
    Column(Modifier.fillMaxSize().drawBehind { drawRect(Color.White, alpha = ground()) }.pointerInput(Unit) { detectTapGestures { } }) {
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = ground() }.wood().statusBarsPadding().height(60.dp), Alignment.CenterEnd) {
            Box(Modifier.clickable(role = Role.Button) { z.open = false }.padding(20.dp, 16.dp)) { T("CANCEL", 14.sp) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().onPlaced { here[0] = Rect(it.positionInRoot(), it.size.toSize()) }) {
            HorizontalPager(
                pager,
                Modifier.fillMaxSize().graphicsLayer {
                    val k = t.value
                    val now = here[0]
                    val box = z.from.box
                    if (now.width <= 0f || box.width <= 0f) {
                        alpha = k
                        return@graphicsLayer
                    }
                    val r = shapes[z.photos[pager.currentPage]] // the photo decides how large it starts, not the box round it
                    val small = if (r == null) box.width / now.width else wide(r, box) / wide(r, now)
                    val at = box.center - now.center
                    scaleX = lerp(small, grip.small, k)
                    scaleY = scaleX
                    translationX = lerp(at.x, grip.pull.x, k)
                    translationY = lerp(at.y, grip.pull.y, k)
                    if (k < 1f) { // what the list or the bar cuts off in the page comes out while it grows
                        val open = between(z.from.seen, around(now.center + grip.pull, now.size * grip.small), k)
                        val mid = now.center + Offset(translationX, translationY)
                        clip = true
                        shape = Hole(Rect((open.topLeft - mid) / scaleX + now.size.half(), (open.bottomRight - mid) / scaleX + now.size.half()))
                    }
                },
                userScrollEnabled = z.open,
                flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = glide(280)), beyondViewportPageCount = 1,
            ) { n -> Zoomable(z.photos[n], z, grip) { t.value } }
        }
        val sideways = rememberScrollState()
        val wide = with(LocalDensity.current) { 51.dp.roundToPx() }
        LaunchedEffect(pager.currentPage) { sideways.animateScrollTo((pager.currentPage - 2).coerceAtLeast(0) * wide, glide(260)) }
        Row(
            Modifier.fillMaxWidth().graphicsLayer { alpha = ground() }.horizontalScroll(sideways).drawBehind {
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

/** Width : height of every photo that has been shown, by its address: the viewer has to know it in its first picture. */
internal val shapes = HashMap<String, Float>()

private fun wide(r: Float, box: Rect) = minOf(box.width, box.height * r) // of a photo that stands whole in this box
private fun around(c: Offset, s: Size) = Rect(c - s.half(), s)
private fun Size.half() = Offset(width / 2, height / 2)

private class Hole(val r: Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(r)
}

/** For the box in the page in which the photos stand. */
internal fun Modifier.standsAt(p: Place) = onGloballyPositioned {
    p.box = Rect(it.positionInRoot(), it.size.toSize())
    p.seen = it.boundsInRoot()
}

/** For photo `n` in that box: not to be seen while the viewer has it. It is still drawn, into nothing, so that its fade is over when it is needed again. */
internal fun Modifier.away(p: Place, n: Int, zoom: () -> Zoom?) = drawWithContent {
    val z = zoom()
    if (z == null || !z.there || z.from !== p || z.at != n) drawContent() else clipRect(0f, 0f, 0f, 0f) { this@drawWithContent.drawContent() }
}

/** The photo pulled out with one finger: it stays under the finger, gets smaller, and the page comes through. */
private class Grip {
    var pull by mutableStateOf(Offset.Zero)
    var small by mutableFloatStateOf(1f)
    val ground get() = 1f - ((1f - small) / .35f).coerceIn(0f, 1f)

    fun hold(gone: Offset, finger: Offset, high: Int) {
        small = 1f - .35f * (abs(gone.y) / high).coerceAtMost(1f)
        pull = gone + finger * (1f - small)
    }

    suspend fun back() {
        val p = pull
        val s = small
        animate(0f, 1f, animationSpec = glide(240)) { a, _ ->
            pull = p * (1f - a)
            small = s + (1f - s) * a
        }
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
private fun Zoomable(url: String, z: Zoom, grip: Grip, open: () -> Float) {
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
                val finger = awaitFirstDown(requireUnconsumed = false).position - Offset(size.width / 2f, size.height / 2f)
                var way = 0 // 1 = pulls the photo up or down, 2 = turns the page or enlarges
                var gone = Offset.Zero
                val speed = VelocityTracker()
                do {
                    val e = awaitPointerEvent()
                    if (way != 1 && (e.changes.count { it.pressed } >= 2 || k > 1f)) { // otherwise the finger turns the page
                        way = 2
                        k = (k * e.calculateZoom()).coerceIn(1f, 5f)
                        move = held(move + e.calculatePan(), k, size.width, size.height)
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    } else if (way != 2 && z.open) {
                        gone += e.calculatePan()
                        if (way == 0 && gone.getDistance() > viewConfiguration.touchSlop) way = if (abs(gone.y) > abs(gone.x) && e.changes.none { it.isConsumed }) 1 else 2
                        if (way == 1) {
                            e.changes.forEach {
                                speed.addPosition(it.uptimeMillis, it.position)
                                it.consume()
                            }
                            grip.hold(gone, finger, size.height)
                        }
                    }
                } while (e.changes.any { it.pressed })
                if (k > 1f && k < 1.08f) to(1f)
                if (way == 1 && z.open) if (abs(gone.y) > size.height * .15f || abs(speed.calculateVelocity().y) > 1000.dp.toPx()) z.open = false else scope.launch { grip.back() }
            }
        }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { to(if (k > 1f) 1f else 2.5f) }) }.graphicsLayer {
            val a = open() // on its way back it also loses what the fingers enlarged
            scaleX = 1f + (k - 1f) * a
            scaleY = scaleX
            translationX = move.x * a
            translationY = move.y * a
        },
        url, // the same photo as in the page is there at once
        drawn = { if (z.photos[z.at] == url) z.there = true },
    )
}
