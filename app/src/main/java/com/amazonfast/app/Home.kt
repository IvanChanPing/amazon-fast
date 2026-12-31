package com.amazonfast.app

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.animation.ValueAnimator
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

// The parts of the home page. Amazon changes that page every day, so nothing here knows a section by its name: engine.js says what is in a section
// (words, pictures and their shape, a film, a countdown), and that alone decides which of these parts draws it. See `Section` at the end.

private const val PLAY = "M8 5V19L19 12Z"
private const val PAUSE = "M8.5 6V18M15.5 6V18"
private const val LOUD = "M4 9.5V14.5H7.5L12 18.5V5.5L7.5 9.5ZM15.5 9a4.5 4.5 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11"
private const val MUTED = "M4 9.5V14.5H7.5L12 18.5V5.5L7.5 9.5ZM16 9.5L21 14.5M21 9.5L16 14.5"
private const val ROUNDS = 60 // the row of big pictures goes round; this is how often it can

/** Which big picture stands at this place of the row that goes round. */
internal fun List<Card>.round(at: Int) = if (isEmpty()) null else this[at % size]

/** Amazon's curve for the way to the next big picture. */
private val Swing = Easing { if (it < .5f) 4 * it * it * it else 1 - (2 - 2 * it).let { r -> r * r * r } / 2 }

/**
 * Tall pictures with words on them, 245 wide. They follow the rules of Amazon's own page (its scripts "rotation-orchestrator" and "single-video-card"):
 * the next one after 4 s, one time round and back to the first, then they stay; a finger on them ends it for good; a running film is waited for, see
 * [Run.holds]. After the last one the row runs back through all of them to the first. The films are fetched at the start. Nothing moves by itself while the row is mostly out of sight (`seen`), or on a phone whose animations are switched off.
 */
@Composable
internal fun BigRow(s: Shop, big: List<Card>, row: LazyListState, now: Card?, seen: Boolean, half: Boolean) {
    val calm = remember { !ValueAnimator.areAnimatorsEnabled() }
    val front by rememberUpdatedState(now)
    val ctx = LocalContext.current
    val size = with(LocalDensity.current) { IntSize(245.dp.roundToPx(), 330.dp.roundToPx()) }
    val held by row.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(held) { if (held) s.rowOver = true }
    var back by remember { mutableStateOf(false) } // on the way back to the first one: no film starts in passing
    val films = remember(big) { big.map { it.film }.filter { it.isNotEmpty() }.distinct() }
    LaunchedEffect(films) {
        if (!calm) withContext(Dispatchers.IO) {
            for (url in films) {
                ensureActive()
                val clip = Clip(ctx, url)
                val ok = clip.ahead()
                if (clip.fetched > 0 || !ok) Diag.note("home film: ${clip.fetched / 1024} KB fetched beforehand${if (ok) "" else ", FAILED"}")
            }
        }
    }
    LaunchedEffect(s.rowOver, big.size, seen) {
        var rest = 4300L
        while (!s.rowOver && big.size > 2 && seen && !calm) {
            delay(rest)
            rest = 4000 // from here on without the 0.3 s of the way
            withFrameNanos { } // waits here while the app is not on the screen
            while (front?.film?.let { s.runs[it] }?.holds() == true) delay(100)
            for (n in 1..2) { // the next two must be there, so that no empty one comes in
                val url = big.round(row.firstVisibleItemIndex + n)?.photo ?: ""
                if (url.isNotEmpty()) SingletonImageLoader.get(ctx).execute(ImageRequest.Builder(ctx).data(url).memoryCacheKey(url).size(size.width, size.height).build())
            }
            if (s.top != Page.Home || row.isScrollInProgress) continue
            if (row.firstVisibleItemIndex % big.size < big.size - 1) row.turn() else {
                back = true
                try {
                    row.first(big.size - 1)
                } finally {
                    back = false
                }
                s.rowOver = true
                Diag.note("home: big pictures went round once")
            }
        }
    }
    var still by remember { mutableStateOf(false) } // the person stopped the films
    LazyRow(Modifier.appear(), row, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // The round is part of the key: when Amazon sends more pictures, the one in front stays where it is.
        items(if (big.size > 1) big.size * ROUNDS else big.size, { "${if (big.size > 1) it / big.size else 3} ${big[it % big.size].key}" }) { i ->
            val c = big[i % big.size]
            BigPicture(c, s.runs.getOrPut(c.film) { Run() }, c == now && s.top == Page.Home && half && !calm && !back, still, { still = it }) { url, name ->
                s.rowOver = true
                s.follow(url, name)
            }
        }
    }
}

/** A heading on a picture, its lines close together as on Amazon's page. */
@Composable
private fun Title(s: String, size: TextUnit, color: Color, lines: Int) = BasicText(s, style = words(size, color, true).copy(lineHeight = size * 1.12f), maxLines = lines, overflow = TextOverflow.Ellipsis)

/** One picture further. */
private suspend fun LazyListState.turn() {
    val next = layoutInfo.visibleItemsInfo.firstOrNull { it.offset > 4 } ?: return
    scroll {
        var gone = 0f
        animate(0f, next.offset.toFloat(), animationSpec = tween(300, easing = Swing)) { v, _ -> gone += scrollBy(v - gone) }
    }
    scrollToItem(next.index)
}

/** Back over `many` pictures, in the same time as one step forward. */
private suspend fun LazyListState.first(many: Int) {
    val at = layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstVisibleItemIndex } ?: return
    val to = at.index - many
    val way = many * (at.size + layoutInfo.mainAxisItemSpacing) + firstVisibleItemScrollOffset
    scroll {
        var gone = 0f
        animate(0f, -way.toFloat(), animationSpec = tween(300, easing = Swing)) { v, _ -> gone += scrollBy(v - gone) }
    }
    scrollToItem(to)
}

/**
 * One big picture: small line, heading, and what Amazon put on it: a film (round black button at the bottom right), up to four products in
 * white tiles, a small sign such as "Join Prime" with the small print under it.
 */
@Composable
private fun BigPicture(c: Card, run: Run, front: Boolean, still: Boolean, stop: (Boolean) -> Unit, go: (String, String) -> Unit) {
    val ctx = LocalContext.current
    var wide by remember(c.photo) { mutableStateOf(false) } // a small lying picture, a logo for example: shown whole on its own colour, never blown up
    val ground by produceState(Pale, c.face) { tintOf(ctx, c.face)?.let { value = it } }
    val color = if (if (wide || c.photo.isEmpty()) ground.luminance() < .45f else c.light) Color.White else Ink
    val top = c.items.isNotEmpty() && c.film.isNotEmpty() // the products fill the bottom, so the round button goes up
    Box(Modifier.size(245.dp, 330.dp).clickable { go(c.url, c.title) }.clip(RoundedCornerShape(14.dp)).background(if (wide || c.photo.isEmpty()) ground else Pale)) {
        if (c.photo.isNotEmpty()) Photo(c.photo, if (wide) Modifier.align(Alignment.Center).fillMaxWidth().padding(16.dp) else Modifier.fillMaxSize(), scale = if (wide) ContentScale.Fit else ContentScale.Crop, at = if (wide) Alignment.Center else Alignment.TopCenter) { wide = it > 1.15f } // the free room for the words is at its top
        if (c.end.isNotEmpty() && (run.half || run.over)) Photo(c.end, Modifier.fillMaxSize(), scale = ContentScale.Crop) // stays when the film has ended
        if (c.film.isNotEmpty() && front && !still && !run.over) Moving(c.film, run = run, loops = c.loops)
        Column(Modifier.padding(start = 14.dp, top = 12.dp, end = if (top) 44.dp else 14.dp)) {
            if (c.sub.isNotEmpty()) T(c.sub, 15.sp, color, lines = 1)
            Title(c.title, if (c.items.isEmpty()) 26.sp else 23.sp, color, if (c.items.isEmpty()) 3 else 2)
            if (c.under.isNotEmpty()) T(c.under, 15.sp, color, lines = 2)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) {
            c.items.chunked(2).forEach { two ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    two.forEach { w ->
                        Photo(w.photo, Modifier.weight(1f).height(98.dp).clickable { go(w.url, w.name) }.semantics { contentDescription = w.name }.clip(RoundedCornerShape(8.dp)).background(Color.White).padding(6.dp))
                    }
                }
            }
            if (c.sign.isNotEmpty()) Photo(c.sign, Modifier.size(100.dp, 34.dp))
            if (c.note.isNotEmpty() && c.items.isEmpty()) T(c.note, 11.sp, color, lines = 2, m = Modifier.padding(end = 44.dp))
            if (c.ad) T("Sponsored", 11.sp, color)
        }
        val rests = still || run.over
        if (c.film.isNotEmpty()) Box(
            Modifier.align(if (top) Alignment.TopEnd else Alignment.BottomEnd).padding(10.dp).size(if (top) 28.dp else 34.dp).clickable(role = Role.Button) {
                if (run.over) run.again(c.loops)
                stop(!rests)
            }.semantics { contentDescription = if (rests) "Play" else "Pause" }.background(Ink, CircleShape),
            Alignment.Center,
        ) { Drawn(if (rests) PLAY else PAUSE, if (top) 15.dp else 18.dp, Color.White, 2.6f, rests) }
    }
}

/** A silent film that fills its place and starts again at the end, with the phone's own player. Until it runs, the still picture under it is seen. */
@Composable
internal fun Moving(url: String, name: String = "home film", pause: Boolean = false, sound: Boolean = false, run: Run? = null, loops: Int = 0) {
    val seen by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!seen.isAtLeast(Lifecycle.State.RESUMED)) return // nothing runs behind another app
    val player = remember(url) { MediaPlayer() }
    val ctx = LocalContext.current
    val clip = remember(url) { Clip(ctx, url) }
    DisposableEffect(url) {
        onDispose {
            run?.rests()
            player.setOnErrorListener(null)
            player.setOnCompletionListener(null)
            player.setOnInfoListener(null)
            thread(name = "clip end") { // not on the drawing thread: the player waits for its last piece of film
                clip.close()
                runCatching { player.release() }
                Diag.note("$name: ${clip.fetched / 1024} KB fetched")
            }
        }
    }
    var runs by remember(url) { mutableStateOf(false) }
    LaunchedEffect(runs, pause, sound) {
        if (runs) runCatching {
            player.setVolume(if (sound) 1f else 0f, if (sound) 1f else 0f)
            if (pause) player.pause() else player.start()
        }
    }
    if (run != null) LaunchedEffect(runs) { // counts the rounds; the last one is not joined to another
        if (runs) runCatching {
            if (loops > 0) run.starts()
            val all = player.duration
            var last = player.currentPosition
            while (true) {
                val at = player.currentPosition
                if (at < last - all / 2) {
                    run.rounds++
                    run.rests()
                    Diag.note("$name: round ${run.rounds} of $loops")
                }
                if (loops > 0 && run.rounds >= loops - 1 && player.isLooping) player.isLooping = false
                if (at > all / 2) run.half = true
                run.at = at
                last = at
                delay(200)
            }
        }
    }
    AndroidView(
        { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                        runCatching {
                            player.setSurface(Surface(t))
                            player.setVolume(0f, 0f)
                            player.isLooping = run == null || loops == 0 || run.rounds < loops - 1
                            if (run != null) player.setOnCompletionListener {
                                run.rests()
                                run.over = true
                                Diag.note("$name: over after $loops rounds")
                            }
                            player.setOnVideoSizeChangedListener { _, vw, vh -> if (vw > 0 && vh > 0) setTransform(filling(width.toFloat(), height.toFloat(), vw.toFloat(), vh.toFloat())) }
                            player.setOnPreparedListener {
                                if (run != null && run.at > 0) it.seekTo(run.at)
                                it.start()
                            }
                            player.setOnInfoListener { _, what, _ -> (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START).also { if (it && !runs) {
                                runs = true
                                Diag.note("$name: plays")
                            } } }
                            player.setOnErrorListener { _, what, extra ->
                                Diag.note("$name: failed $what $extra") // the still picture stays
                                true
                            }
                            thread(name = "clip start") {
                                runCatching {
                                    player.setDataSource(clip)
                                    player.prepareAsync()
                                }.onFailure { Diag.note("$name: ${it.javaClass.simpleName}") }
                            }
                        }.onFailure { Diag.note("$name: ${it.javaClass.simpleName}") }
                    }

                    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = Unit
                    override fun onSurfaceTextureDestroyed(t: SurfaceTexture) = true
                    override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit
                }
            }
        },
        Modifier.fillMaxSize(), update = { it.alpha = if (runs) 1f else 0f },
    )
}

/** Film ad at the top of the results, as in Amazon's app: from edge to edge, silent, round dark buttons for pause and sound at the lower right; under it the product in a thin frame. */
@Composable
internal fun FilmAd(s: Shop, f: AdFilm, m: Modifier) {
    var still by remember(f.url) { mutableStateOf(false) }
    var sound by remember(f.url) { mutableStateOf(false) }
    val i = f.item
    val open = { s.open(i.asin, i, "film ad") }
    Column(m, Arrangement.spacedBy(6.dp)) {
        Box(Modifier.layout { it, room -> // the list has a margin of 6 dp, the film goes over it
            val more = 12.dp.roundToPx()
            val film = it.measure(room.offset(horizontal = more))
            layout(film.width - more, film.height) { film.place(-more / 2, 0) }
        }.fillMaxWidth().aspectRatio(16 / 9f).clickable(onClick = open).background(Ink).semantics { contentDescription = "Film: ${i.title}" }) {
            if (f.photo.isNotEmpty()) Photo(f.photo, Modifier.fillMaxSize(), scale = ContentScale.Crop)
            Moving(f.url, "results film", still, sound)
            Row(Modifier.align(Alignment.BottomEnd).padding(10.dp), Arrangement.spacedBy(8.dp)) {
                Dark(if (still) "Play" else "Pause", if (still) PLAY else PAUSE, still) { still = !still }
                if (f.sound) Dark(if (sound) "Sound off" else "Sound on", if (sound) LOUD else MUTED) { sound = !sound }
            }
        }
        val shape = RoundedCornerShape(8.dp)
        Row(Modifier.fillMaxWidth().clickable(onClick = open).border(1.dp, Color(0xFFD5D9DA), shape).padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Photo(i.photo, Modifier.size(92.dp).flies("film ad"))
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                T(i.title, 15.sp, lines = 3)
                if (i.rating.isNotEmpty()) Stars(i.rating, if (i.reviews.isEmpty()) "" else "(${i.reviews})")
                T("Sponsored", 11.sp, Grey, m = Modifier.align(Alignment.End))
            }
        }
    }
}

/** Round dark button with a white sign on a film. */
@Composable
private fun Dark(name: String, sign: String, fill: Boolean = false, tap: () -> Unit) {
    Box(Modifier.size(34.dp).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = name }.background(Color(0xB30F1111), CircleShape), Alignment.Center) { Drawn(sign, 18.dp, Color.White, 2.2f, fill) }
}

/** Fills the whole place and cuts off what sticks out at the sides and the bottom, instead of stretching the film: exactly like the still picture. */
private fun filling(w: Float, h: Float, vw: Float, vh: Float): Matrix {
    val k = maxOf(w / vw, h / vh)
    return Matrix().apply { setScale(vw * k / w, vh * k / h, w / 2, 0f) }
}

/** Tall picture cards to swipe, with their words on the picture. */
@Composable
private fun TallCards(c: Card, go: (String, String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(c.items, { it.photo }) { w ->
            Box(Modifier.fillParentMaxWidth(.76f).aspectRatio(w.shape.coerceIn(.55f, .9f)).clickable { go(w.url, w.name) }.clip(RoundedCornerShape(14.dp)).background(Pale)) {
                Photo(w.photo, Modifier.fillMaxSize(), scale = ContentScale.Crop)
                val color = if (w.light) Color.White else Ink
                Column(Modifier.padding(14.dp, 12.dp)) {
                    if (w.sub.isNotEmpty()) T(w.sub, 16.sp, color, lines = 1)
                    Title(w.name, 23.sp, color, 3)
                }
            }
        }
    }
}

private fun colorOf(rgb: String) = Regex("\\d+").findAll(rgb.substringBefore(")")).map { it.value.toInt() }.toList().let { if (rgb.startsWith("rgb") && it.size >= 3) Color(it[0], it[1], it[2]) else null }

/** Coloured band with a picture and a clock that runs down: white number tiles with hr, min, sec under them. On a wide picture the clock stands in its right half, as on Amazon's page. */
@Composable
private fun Countdown(c: Card, go: (String, String) -> Unit) {
    val left by produceState(c.ends - System.currentTimeMillis(), c.ends) {
        while (value > 0) {
            delay(1000 - System.currentTimeMillis() % 1000)
            value = c.ends - System.currentTimeMillis()
        }
    }
    val ground = colorOf(c.ground) ?: Pale
    val color = if (ground.luminance() < .45f) Color.White else Ink
    val w = c.items[0]
    val clock = @Composable { m: Modifier ->
        val sec = left / 1000
        val parts = listOfNotNull(if (sec >= 86400) sec / 86400 to "day" else null, sec / 3600 % 24 to "hr", sec / 60 % 60 to "min", sec % 60 to "sec")
        if (left > 0) Row(m) {
            parts.forEachIndexed { i, (n, unit) ->
                if (i > 0) T(":", 25.sp, color, m = Modifier.padding(horizontal = 4.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(36.dp, 38.dp).background(Color.White, RoundedCornerShape(2.dp)), Alignment.Center) { T(n.toString().padStart(2, '0'), 25.sp, lines = 1) }
                    T(unit, 11.sp, color)
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().clickable { go(w.url, w.name.ifEmpty { c.title }) }.semantics { contentDescription = w.name }.background(ground).padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (c.title.isNotEmpty()) T(c.title, 18.sp, color, true, 2, Modifier.padding(horizontal = 14.dp))
        if (w.shape > 2.2f) Box(Modifier.size(280.dp, 90.dp)) {
            Photo(w.photo, Modifier.fillMaxSize())
            clock(Modifier.padding(start = 120.dp, top = 25.dp))
        } else {
            Photo(w.photo, Modifier.fillMaxWidth().heightIn(max = 260.dp))
            clock(Modifier.padding(vertical = 8.dp))
        }
    }
}

/** A section with words only: its links as round-edged buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordLinks(c: Card, go: (String, String) -> Unit) {
    FlowRow(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        c.items.forEach { w ->
            Box(Modifier.heightIn(min = 38.dp).clickable(role = Role.Button) { go(w.url, w.name) }.border(1.dp, Color(0xFFD5D9D9), RoundedCornerShape(19.dp)).padding(14.dp, 9.dp), Alignment.Center) { T(w.name, 14.sp, lines = 1) }
        }
    }
}

/** Any section under the big pictures. What is in it decides how it is drawn, so a kind that Amazon invents tomorrow is drawn too. */
@Composable
internal fun Section(c: Card, go: (String, String) -> Unit) {
    if (c.ends > 0 && c.items[0].photo.isNotEmpty()) return Countdown(c, go)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (c.title.isNotEmpty()) Head(c.title, if (c.url.isNotEmpty()) ({ go(c.url, c.title) }) else null)
        if (c.sub.isNotEmpty()) T(c.sub, 14.sp, Grey, lines = 2, m = Modifier.padding(horizontal = 14.dp))
        if (c.ad) T("Sponsored", 12.sp, Grey, m = Modifier.padding(horizontal = 14.dp))
        when {
            c.items.all { it.photo.isEmpty() } -> WordLinks(c, go)
            c.items.size > 1 && c.items.all { it.shape < .85f && it.price.isEmpty() } -> TallCards(c, go)
            else -> Tiles(c, go)
        }
        c.foot?.let { f -> T(f.name, 14.sp, Teal, m = Modifier.clickable(role = Role.Button) { go(f.url, f.name) }.padding(14.dp, 4.dp)) }
    }
}
