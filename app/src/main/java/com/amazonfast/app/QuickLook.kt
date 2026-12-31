package com.amazonfast.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * The quick look: a white sheet that slides up from below over the darkened list, after a tap on the eye button of a photo. Photos to swipe, title,
 * stars, price, sizes and colours, the first points about the product, the buy button, and a way to the whole page. It closes by the cross, a tap
 * beside it, Back, or a pull downwards; the sheet follows the finger.
 */
@Composable
internal fun QuickLook(s: Shop, q: Quick) = Sheet(q.open, { q.open = false }, { if (s.quick === q) s.quick = null }) { Glance(s, q) }

/** What Amazon says behind the small (i) of a price or behind "Shorter shipping distance": white panel at the bottom, as high as its words, with a white cross above it. */
@Composable
internal fun InfoPanel(s: Shop, i: Info) = Sheet(i.open, { i.open = false }, { if (s.info === i) s.info = null }, true) {
    if (i.title.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (i.leaf) Drawn(LEAF, 24.dp, Green)
        T(i.title, 20.sp, bold = true)
    }
    T(i.text, 16.sp)
}

/** A white sheet from below over the darkened page, 88 % high, with a small grey bar to pull it by and a cross; `low` = only as high as what is in it. `shut` = it is to close, `gone` = it has. */
@Composable
internal fun Sheet(open: Boolean, shut: () -> Unit, gone: () -> Unit, low: Boolean = false, body: @Composable ColumnScope.() -> Unit) {
    val up by rememberUpdatedState(open)
    val close by rememberUpdatedState(shut)
    val t = remember { Animatable(1f) } // 1 = below the screen, 0 = up
    val high = remember { intArrayOf(1) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(open) {
        if (open) t.animateTo(0f, glide(340)) else {
            t.animateTo(1f, tween(240))
            gone()
        }
    }
    fun move(by: Float) {
        if (up) scope.launch { t.snapTo((t.value + by / high[0]).coerceIn(0f, 1f)) }
    }
    fun release(speed: Float) {
        if (!up) return
        if (t.value > .2f || speed > 1500f) close() else scope.launch { t.animateTo(0f, glide(240)) }
    }
    val pull = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { // pulled down a little and now up again: first the sheet, then its content
                if (available.y >= 0f || t.value == 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                move(available.y)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { // the content is at its top and the finger goes on
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                move(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (t.value == 0f) return Velocity.Zero
                release(available.y)
                return available
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .6f * (1f - t.value)) }.pointerInput(Unit) { detectTapGestures { close() } })
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(if (low) Modifier else Modifier.fillMaxHeight(.88f)).onSizeChanged { high[0] = it.height.coerceAtLeast(1) }.graphicsLayer { translationY = t.value * size.height }
                .nestedScroll(pull).then(if (low) Modifier else Modifier.clip(RoundedCornerShape(14.dp, 14.dp)).background(Color.White)).pointerInput(Unit) { detectTapGestures { } },
        ) {
            if (low) {
                Box(Modifier.align(Alignment.End).padding(end = 6.dp)) { Tap("Close", CROSS, 22.dp, 52.dp, Color.White) { close() } }
                Column(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(18.dp, 20.dp), Arrangement.spacedBy(16.dp), content = body)
            } else {
                Box(Modifier.fillMaxWidth().height(44.dp).draggable(rememberDraggableState { move(it) }, Orientation.Vertical, onDragStopped = { release(it) })) {
                    Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(36.dp, 4.dp).background(Edge, CircleShape))
                    Box(Modifier.align(Alignment.CenterEnd)) { Tap("Close", CROSS, 15.dp) { close() } }
                }
                body()
            }
        }
    }
}

@Composable
private fun ColumnScope.Glance(s: Shop, q: Quick) {
    val fresh = s.products[q.asin]
    val held = remember { arrayOfNulls<Product>(1) } // another size or colour: the old one stays, paler, until the new one is there
    if (fresh != null) held[0] = fresh
    val p = held[0]
    val photos = p?.photos?.ifEmpty { null } ?: listOfNotNull(q.from.photo.ifEmpty { null }?.let(::large))
    val last = remember { arrayOf(q.from.photo) }
    val known = if (q.asin == q.from.asin) q.from else null // what the card says is only true for the colour of the card
    val before = remember(photos.firstOrNull()) { last[0].also { last[0] = photos.firstOrNull() ?: "" } }
    val pager = rememberPagerState { photos.size }
    LaunchedEffect(q.asin) { if (pager.currentPage > 0) pager.scrollToPage(0) }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 14.dp), Arrangement.spacedBy(9.dp)) {
        val place = remember { Place() }
        val shown = s.zoom?.takeIf { it.from === place }?.at
        LaunchedEffect(shown) { if (shown != null && shown != pager.currentPage) pager.scrollToPage(shown) } // the sheet follows the photo viewer
        HorizontalPager(pager, Modifier.fillMaxWidth().height(270.dp).standsAt(place), flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = glide(280))) { n ->
            photos.getOrNull(n)?.let { Photo(it, Modifier.fillMaxSize().away(place, n) { s.zoom }.clickable(null, null) { if (p != null) s.zoom = Zoom(photos, n, place) }, if (n == 0) before else "") }
        }
        Row(Modifier.fillMaxWidth().height(12.dp), Arrangement.Center, Alignment.CenterVertically) {
            if (photos.size > 1) Row(Modifier.appear()) {
                repeat(photos.size) {
                    val on = it == pager.currentPage
                    val wide by animateDpAsState(if (on) 16.dp else 7.dp, glide(220), label = "dot")
                    val color by animateColorAsState(if (on) Teal else Edge, glide(220), label = "dot colour")
                    Box(Modifier.padding(horizontal = 3.5f.dp).size(wide, 7.dp).background(color, CircleShape))
                }
            }
        }
        val title = if (q.asin == q.from.asin && q.from.title.length >= (p?.title?.length ?: 0)) q.from.title else p?.title?.ifEmpty { null } ?: q.from.title
        Soft(title) { T(it, 16.sp, lines = 3) }
        Stars(p?.rating?.ifEmpty { null } ?: known?.rating ?: "", p?.reviews?.ifEmpty { null } ?: known?.reviews ?: "", Link)
        Column(Modifier.waits(p != null && fresh == null), Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p != null && p.savings.isNotEmpty()) T(p.savings + "  ", 23.sp, Red, m = Modifier.appear())
                Soft(p?.price?.ifEmpty { null } ?: known?.price ?: "") { Price(it, 28.sp, 14.sp) }
            }
            val delivery = p?.delivery?.ifEmpty { null } ?: known?.delivery ?: ""
            if (delivery.isNotEmpty()) Soft(delivery) { T(it, 14.sp) }
            if (p != null) Column(Modifier.appear(), Arrangement.spacedBy(9.dp)) {
                if (p.availability.isNotEmpty()) T(p.availability, 15.sp, if (p.availability.startsWith("In Stock")) Green else Red)
                p.choices.forEach { c -> Choices(c, q.asin) { s.glance(q, it) } }
                val points = remember(p) { p.parts.flatMap { it.blocks }.filter { it.k == "li" }.take(6) }
                if (points.isNotEmpty()) T("About this item", 17.sp, bold = true, m = Modifier.padding(top = 6.dp))
                points.forEach { b ->
                    Row {
                        T("•  ", 14.sp)
                        T(b.a, 14.sp)
                    }
                }
            }
        }
        if (p == null && s.productNote.isEmpty()) Column(Modifier.breathe(), Arrangement.spacedBy(10.dp)) {
            listOf(.5f, .9f, .75f).forEach { Box(Modifier.fillMaxWidth(it).height(15.dp).background(Wait, RoundedCornerShape(4.dp))) }
        }
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { s.open(q.asin, q.from.takeIf { it.asin == q.asin }) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T("See all details", 16.sp, Link, m = Modifier.weight(1f))
            Drawn(RIGHT, 15.dp, Link, 2.6f)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
    Box(Modifier.navigationBarsPadding().padding(12.dp, 8.dp)) { Buy(s, q.asin, fresh) }
}
