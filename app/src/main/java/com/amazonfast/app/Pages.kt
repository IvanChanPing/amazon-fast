package com.amazonfast.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.SingletonImageLoader
import coil3.decode.BlackholeDecoder
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Home, search with suggestions, results and You, laid out like Amazon's own app.

/** Big heading with an arrow at the right that leads to all of it. */
@Composable
internal fun Head(name: String, tap: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (tap != null) Modifier.clickable(role = Role.Button, onClick = tap) else Modifier).padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(name, 21.sp, bold = true, m = Modifier.weight(1f))
        if (tap != null) Drawn(RIGHT, 21.dp)
    }
}

@Composable
private fun Block(w: Dp?, h: Dp, round: Dp = 4.dp) = Box((if (w == null) Modifier.fillMaxWidth() else Modifier.width(w)).height(h).background(Wait, RoundedCornerShape(round)))

// ---- home ----

private val SHOPS = listOf( // addresses that stand on Amazon's own home page
    Triple("Today's Deals", "/gp/goldbox", 0xFFCC0C39), Triple("Prime Video", "/gp/video/storefront", 0xFF1A7CFF), Triple("Best Sellers", "/gp/bestsellers/", 0xFF00674B),
    Triple("Haul", "/haul/store", 0xFF0F9D0A), Triple("New Releases", "/gp/new-releases/", 0xFF232F3E), Triple("Outlet", "/outlet", 0xFF7A3FF2),
)

/** The shop buttons under the search field: six in colour, then the other links that Amazon's page has in that row today. They float over the page and slip behind the field while it is moved towards its end. */
@Composable
internal fun Shops(s: Shop) {
    val more = remember(s.shops) {
        fun path(u: String) = u.substringAfter("amazon.com").substringBefore("?").trimEnd('/')
        s.shops.filter { l -> SHOPS.none { path(it.second) == path(l.url) } }.map { Triple(it.name, it.url, 0xFF37475A) }
    }
    val veil = animateFloatAsState(if (s.homeAway) .87f else 0f, glide(170), label = "veil under the shop buttons")
    LazyRow(Modifier.fillMaxWidth().drawBehind { if (veil.value > 0f) drawRect(Color.White, alpha = veil.value) }, contentPadding = PaddingValues(10.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items(SHOPS + more) { (name, url, color) ->
            Box(Modifier.height(34.dp).clickable(role = Role.Button) { s.follow(url, name) }.shadow(3.dp, RoundedCornerShape(9.dp)).background(Color(color)).padding(horizontal = 12.dp), Alignment.Center) { T(name, 15.sp, Color.White, true, 1) }
        }
    }
}

/** Average colour of the upper edge of a picture, read from a very small copy of it. */
internal suspend fun tintOf(ctx: Context, url: String): Color? = withContext(Dispatchers.Default) {
    val got = SingletonImageLoader.get(ctx).execute(ImageRequest.Builder(ctx).data(url).size(32).allowHardware(false).memoryCacheKey("tint $url").build())
    val b = (got as? SuccessResult)?.image?.toBitmap() ?: return@withContext null
    val high = (b.height / 6).coerceAtLeast(1)
    val all = IntArray(b.width * high).also { b.getPixels(it, 0, b.width, 0, 0, b.width, high) }
    fun part(shift: Int) = all.sumOf { it shr shift and 255 } / all.size
    Color(part(16), part(8), part(0))
}

@Composable
internal fun HomePage(s: Shop) {
    val list = rememberLazyListState()
    Smooth("home", list)
    val cards = s.cards
    val big = remember(cards) { cards.orEmpty().filter { it.big } }
    val small = remember(cards) { cards.orEmpty().filter { !it.big } }
    val row = rememberSaveable(big.isEmpty(), saver = LazyListState.Saver) { LazyListState(if (big.size > 1) big.size * 3 else 0) } // three rounds in, so that it can be swiped both ways
    val half = with(LocalDensity.current) { 122.dp.toPx() }
    val now by remember(big, row) { derivedStateOf { big.round(row.firstVisibleItemIndex + if (row.firstVisibleItemScrollOffset > half) 1 else 0) } }
    val ctx = LocalContext.current
    val face = now?.face ?: ""
    LaunchedEffect(face) { if (face.isNotEmpty()) tintOf(ctx, face)?.let { s.tint = it } }
    val down by remember { derivedStateOf { (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 12) && !list.lastScrolledBackward } }
    LaunchedEffect(down) { s.homeDown = down }
    val edge = with(LocalDensity.current) { 50.dp.toPx() }
    val away by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > edge } }
    LaunchedEffect(away) { s.homeAway = away }
    val under = with(LocalDensity.current) { barHigh().toPx() }
    fun part() = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "big" }?.let { (minOf(it.offset + it.size, list.layoutInfo.viewportEndOffset) - maxOf(it.offset.toFloat(), under)) / it.size } ?: 0f
    val most by remember(under) { derivedStateOf { part() > .6f } } // so much of the big pictures must be seen for them to change by themselves
    val enough by remember(under) { derivedStateOf { part() >= .5f } } // and so much for a film to run
    val end by remember { derivedStateOf { list.layoutInfo.let { at -> if ((at.visibleItemsInfo.lastOrNull()?.index ?: 0) >= at.totalItemsCount - 3) at.totalItemsCount else 0 } } } // near the end: how many there are, so that it asks again when more have come
    LaunchedEffect(end, small.size) { if (end > 0 && small.isNotEmpty()) s.homeSeen() }
    val far by remember(big, row) { derivedStateOf { big.isNotEmpty() && (row.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) % big.size >= big.size - 2 } }
    LaunchedEffect(far, big.size) { if (far) s.bigSeen(big.size) }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item("top") { Box(Modifier.fillMaxWidth().height(barHigh() + 50.dp).homeTop(s)) } // bar and shop buttons float over it
        if (s.homeNote.isNotEmpty()) item("failed") { Box(move().padding(horizontal = 14.dp)) { Failed("HOME FAILED", s.homeNote, { s.homeFallback() }) { s.reloadHome() } } }
        if (big.isNotEmpty()) item("big") { BigRow(s, big, row, now, most, enough) }
        if (cards != null && s.signedIn == false) item("sign in") {
            Column(move().padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp)) {
                T("Sign in for the best experience", 21.sp, bold = true)
                YellowButton("Sign in securely") { s.signIn() }
                if (s.joinUrl.isNotEmpty()) T("Create an account", 15.sp, Teal, m = Modifier.clickable(role = Role.Button) { s.join() }.padding(vertical = 4.dp))
            }
        }
        items(small, { it.key }) { c -> Box(move()) { Section(c) { url, name -> s.follow(url, name) } } }
        if (cards == null && s.homeNote.isEmpty()) item("waiting") {
            Column(move().breathe().padding(horizontal = 14.dp), Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { repeat(2) { Block(245.dp, 330.dp, 14.dp) } }
                Block(180.dp, 24.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { repeat(2) { Box(Modifier.weight(1f)) { Block(null, 160.dp, 12.dp) } } }
            }
        }
    }
}

/** The pictures of a section: one large, up to four in a square, more than that to swipe through. All in the shape that Amazon gave the first. */
@Composable
internal fun Tiles(c: Card, go: (String, String) -> Unit) {
    val shape = c.items[0].shape.coerceIn(.6f, 3f)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (c.items.size <= 4) {
            c.items.chunked(2).forEach { two ->
                Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) {
                    two.forEach { WayTile(it, shape, Modifier.weight(1f)) { go(it.url, it.name.ifEmpty { c.title }) } }
                    if (two.size == 1 && c.items.size > 1) Spacer(Modifier.weight(1f))
                }
            }
        } else LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(c.items, { it.photo }) { WayTile(it, shape, Modifier.width(140.dp)) { go(it.url, it.name.ifEmpty { c.title }) } }
        }
    }
}

@Composable
private fun WayTile(w: Way, shape: Float, m: Modifier, tap: () -> Unit) {
    Column(m.clickable(onClick = tap), Arrangement.spacedBy(4.dp)) {
        Photo(w.photo, Modifier.fillMaxWidth().aspectRatio(shape).clip(RoundedCornerShape(12.dp)).background(Pale))
        if (w.off.isNotEmpty()) T(w.off, 12.sp, Color.White, true, 1, Modifier.background(Color(0xFFCC0C39), RoundedCornerShape(3.dp)).padding(6.dp, 3.dp))
        if (w.sub.isNotEmpty()) T(w.sub, 12.sp, Grey, lines = 1)
        if (w.name.isNotEmpty()) T(w.name, 14.sp, lines = 2)
        if (w.price.isNotEmpty()) Price(w.price, 18.sp, 11.sp)
    }
}

// ---- typing in the search field ----

/** Nothing typed: earlier searches with a clock and a cross. While typing: Amazon's suggestions with a small picture; the corner arrow only puts the words in the field. */
@Composable
internal fun TypingPage(s: Shop) {
    val empty = s.typed.isBlank()
    LazyColumn(Modifier.fillMaxSize().imePadding()) {
        val old = s.recent.filter { empty || it.startsWith(s.typed.trim(), true) }.take(if (empty) 12 else 2)
        items(old, { "old $it" }) { w ->
            Line(Modifier.animateItem(glide(180), glide(220), glide(120)), { s.search(w) }, { Drawn(CLOCK, 19.dp, Grey, 1.7f) }, w, "") { Tap("Forget", CROSS, 12.dp, 40.dp) { s.forget(w) } }
        }
        if (!empty) items(s.hints, { "hint ${it.words}" }) { h ->
            Line(
                Modifier.animateItem(glide(180), glide(220), glide(120)), { s.search(h.words) },
                { if (h.photo.isNotEmpty()) Photo(h.photo, Modifier.size(28.dp).clip(RoundedCornerShape(3.dp)).background(Pale)) else Drawn(SEARCH, 17.dp) },
                h.words, s.typed.trim(),
            ) { Tap("Use these words", CORNER, 14.dp, 40.dp, Grey) { s.typing(h.words + " ") } }
        }
    }
}

@Composable
private fun Line(m: Modifier, tap: () -> Unit, start: @Composable () -> Unit, w: String, typed: String, end: @Composable () -> Unit) {
    Column(m.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(42.dp).clickable(onClick = tap).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(28.dp), Alignment.Center) { start() }
            val say = buildAnnotatedString { // what is typed stays thin, what Amazon adds is bold
                val thin = if (typed.isNotEmpty() && w.startsWith(typed, true)) typed.length else 0
                append(w.take(thin))
                withStyle(SpanStyle(fontFamily = Look.bold, fontWeight = if (Look.bold == null) FontWeight.Bold else FontWeight.Normal)) { append(w.drop(thin)) }
            }
            BasicText(say, Modifier.weight(1f).padding(horizontal = 12.dp), words(15.sp), maxLines = 1)
            end()
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hair))
    }
}

// ---- results ----

@Composable
internal fun Results(s: Shop, r: Listing) {
    val list = rememberLazyListState()
    Smooth("results", list)
    val rows by remember { derivedStateOf { if (r.grid) r.items.chunked(2) else r.items.map { listOf(it) } } }
    val nearEnd by remember { derivedStateOf { rows.isNotEmpty() && (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= rows.size - 5 } }
    LaunchedEffect(nearEnd, r.searching, r.items.size) { if (nearEnd && !r.searching && s.list === r) s.more() }
    val ctx = LocalContext.current
    LaunchedEffect(r.searching, r.items.size) { // the big photos of all results, one after the other, onto the phone's storage
        if (!r.searching) r.items.toList().forEach {
            if (it.photo.isNotEmpty()) SingletonImageLoader.get(ctx).execute(ImageRequest.Builder(ctx).data(large(it.photo)).memoryCachePolicy(CachePolicy.DISABLED).decoderFactory(BlackholeDecoder.Factory()).build())
        }
    }
    // A list holds on to its first row by key. While it is empty that is the row of grey blocks, so the products would come in above the screen.
    val first = rows.firstOrNull()?.first()?.asin ?: ""
    val ideas = r.ideas.isNotEmpty() to (r.film != null)
    val before = remember { arrayOf<Any>(first, ideas) } // coming back from a product the list is there already and stays where it was
    SideEffect {
        if (before[0] != first || before[1] != ideas) {
            if (before[0] == "" || (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0)) list.requestScrollToItem(0)
            before[0] = first
            before[1] = ideas
        }
    }
    Column(Modifier.fillMaxSize()) {
        Loading(r.searching)
        Shown(r.filters.isNotEmpty()) {
            Column {
                LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp, 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item("all") {
                        val many = if (s.list === r) s.chosen() else 0
                        val wide by animateDpAsState(if (many > 0) 67.dp else 54.dp, glide(220), label = "all filters")
                        val edge by animateColorAsState(if (s.panelOpen || many > 0) Link else Color(0xFF888C8C), glide(200), label = "all filters edge")
                        Box(Modifier.size(wide, 34.dp).clickable(role = Role.Button) {
                            s.drop = ""
                            s.panelOpen = true
                        }.border(if (s.panelOpen || many > 0) 2.dp else 1.dp, edge, CircleShape)) { // as in Amazon's app: a blue spot with the number of chosen filters in front of the sliders
                            Shown(many > 0, Modifier.align(Alignment.CenterStart).padding(start = 7.dp), fadeIn(glide(200)), fadeOut(tween(160))) {
                                val said = lastOf(if (many > 0) "$many" else "")
                                Box(Modifier.size(20.dp).background(Link, CircleShape), Alignment.Center) { Rolling(said) { T(it, 13.sp, Color.White, true, 1) } }
                            }
                            Box(Modifier.align(Alignment.CenterEnd).padding(end = if (many > 0) 14.dp else 17.5f.dp)) { Drawn(SLIDERS, 19.dp) }
                        }
                    }
                    items(r.filters, { it.name }) { f -> Box(move()) { Pill(f.name, s.isOn(f), f.options.isNotEmpty(), s.drop == f.name) {
                        if (f.options.isEmpty()) { // a single one, prime for example: nothing to choose, so it loads at once
                            s.pick(f)
                            s.show()
                        } else if (s.drop == f.name) s.closeFilters() else s.drop = f.name
                    } } }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            r.film?.let { f -> item("film") { FilmAd(s, f, move()) } }
            if (r.ideas.isNotEmpty()) item("ideas") {
                LazyRow(Modifier.appear().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(r.ideas, { it.name }) { f -> Box(Modifier.height(38.dp).widthIn(min = 70.dp).clickable(role = Role.Button) { s.go(f.url) }.background(Color(0xFFF6F7F7), RoundedCornerShape(9.dp)).padding(horizontal = 13.dp), Alignment.Center) { T(f.name, 14.sp) } }
                }
            }
            items(rows, { it[0].asin }, { it.size }) { row ->
                if (r.grid) Row(move().height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
                    row.forEach { i -> Tile(s, i, Modifier.weight(1f).fillMaxHeight()) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                } else Result(s, row[0], move())
            }
            item("end") {
                val why = lastOf(r.note)
                Soft(if (r.note.isNotEmpty()) "failed" else if (r.nothing) "nothing" else if (!r.searching) "end" else if (r.items.isEmpty()) "first" else "more", move().fillMaxWidth()) { state ->
                    when (state) {
                        "failed" -> Box(Modifier.padding(10.dp)) { Failed("SEARCH FAILED", why, { s.searchFallback() }) { s.retry() } }
                        "nothing" -> Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 30.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                            val digits = r.query.length >= 8 && r.query.all { it.isDigit() }
                            T("No results", 21.sp, bold = true)
                            T(if (digits) "Amazon's website does not know this barcode number. A photo of the product finds it more often." else "Amazon found nothing for \"${r.label.ifEmpty { r.query }}\".", 15.sp, Grey, center = true)
                            WhiteButton("Search with a photo") { s.openLens() }
                        }
                        "end" -> T("End of the results.", 15.sp, Grey, center = true, m = Modifier.fillMaxWidth().padding(24.dp))
                        else -> Column(Modifier.breathe(), Arrangement.spacedBy(14.dp)) {
                            repeat(if (state == "first") 5 else 1) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Block(140.dp, 176.dp)
                                    Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) { listOf(180.dp to 22.dp, 96.dp to 14.dp, 120.dp to 26.dp, 96.dp to 10.dp, 70.dp to 10.dp).forEach { (w, h) -> Block(w, h) } }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (s.list === r) DropPanel(s)
        }
    }
}

/** Thin line under the bar, red running into yellow, for as long as something is loading. */
@Composable
private fun Loading(on: Boolean) = Shown(on, enter = fadeIn(glide(120)), exit = fadeOut(glide(300))) {
    val x by rememberInfiniteTransition("loading").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), "loading")
    Box(Modifier.fillMaxWidth().height(3.dp).drawBehind {
        val w = size.width
        drawRect(Brush.horizontalGradient(listOf(Color(0xFFE5254B), Color(0xFFFFB800), Color(0xFFE5254B)), x * w, x * w + w, TileMode.Repeated))
    })
}

/** Round filter button. While its choices are unrolled under it: blue edge, light blue ground, arrow up and a small point at its lower edge. */
@Composable
internal fun Pill(name: String, chosen: Boolean, more: Boolean, open: Boolean = false, tap: () -> Unit) {
    val on = chosen || open
    val edge by animateColorAsState(if (on) Link else Color(0xFF888C8C), glide(200), label = "edge")
    val ground by animateColorAsState(if (on) Color(0xFFEDF5FF) else Color.White, glide(200), label = "ground")
    val point by animateFloatAsState(if (open) 1f else 0f, glide(160), label = "point")
    val turn by animateFloatAsState(if (open) 180f else 0f, glide(220), label = "arrow")
    val peak = Modifier.drawBehind {
        if (point == 0f) return@drawBehind
        val c = size.width / 2
        val y = size.height - 1.dp.toPx()
        val h = 5.dp.toPx() * point
        drawLine(edge, Offset(c - 6.dp.toPx(), y), Offset(c, y + h), 2.dp.toPx())
        drawLine(edge, Offset(c, y + h), Offset(c + 6.dp.toPx(), y), 2.dp.toPx())
    }
    Row(Modifier.height(34.dp).then(peak).clickable(role = Role.Button, onClick = tap).background(ground, CircleShape).border(if (on) 2.dp else 1.dp, edge, CircleShape).padding(horizontal = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        T(name, 14.sp, lines = 1)
        if (more) Drawn(DOWN, 13.dp, edge, 3f, m = Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** One under the other: photo on grey at the left (140), text at the right, thin rounded frame. */
@Composable
private fun Result(s: Shop, i: Item, m: Modifier) {
    val c = painted(s, i)
    val now = c.item
    val open = { s.open(now.asin, now, "result ${i.asin}") }
    Row(m.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = open).clip(RoundedCornerShape(5.dp)).border(1.dp, Edge, RoundedCornerShape(5.dp))) {
        Box(Modifier.width(140.dp).heightIn(min = 176.dp).fillMaxHeight().background(Pale), Alignment.Center) {
            Ahead(now.photo)
            CardPhoto(now.photo, Modifier.size(128.dp, 164.dp).flies("result ${i.asin}"))
            Badge(now.badge, Modifier.align(Alignment.TopStart))
            Eye(s, now, Modifier.align(Alignment.BottomStart))
        }
        Facts(c, Modifier.weight(1f).padding(12.dp), 4, open)
    }
}

/** Two in a row, as Amazon shows clothes: tall photo on grey, text under it. */
@Composable
private fun Tile(s: Shop, i: Item, m: Modifier) {
    val c = painted(s, i)
    val now = c.item
    val open = { s.open(now.asin, now, "result ${i.asin}") }
    Column(m.clickable(onClick = open).clip(RoundedCornerShape(5.dp)).border(1.dp, Edge, RoundedCornerShape(5.dp))) {
        Box(Modifier.fillMaxWidth().height(230.dp).background(Pale), Alignment.Center) {
            Ahead(now.photo)
            CardPhoto(now.photo, Modifier.fillMaxSize().padding(8.dp).flies("result ${i.asin}"))
            Badge(now.badge, Modifier.align(Alignment.TopStart))
            Eye(s, now, Modifier.align(Alignment.BottomStart))
        }
        Facts(c, Modifier.padding(9.dp), 3, open)
    }
}

@Composable
private fun Badge(name: String, m: Modifier) {
    if (name.isEmpty()) return
    T(name, 12.sp, Color.White, m = m.padding(5.dp).background(if (name == "Best Seller") Color(0xFFC45500) else if (name.contains("deal", true)) Red else Color(0xFF232F3E), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun Facts(c: Painted, m: Modifier, lines: Int, open: () -> Unit) {
    val i = c.item
    Column(m, Arrangement.spacedBy(3.dp)) {
        Colours(c, open)
        if (i.sponsored) T("Sponsored", 12.sp, Grey)
        if (i.brand.isNotEmpty()) T(i.brand, 14.sp, bold = true, lines = 1)
        OnCard(c, i.title) { T(it, 14.sp, lines = lines) }
        Stars(i.rating, i.reviews)
        if (i.bought.isNotEmpty()) T(i.bought, 12.sp, Grey)
        OnCard(c, i.price) {
            if (it.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Price(it, 22.sp, 12.sp)
                if (i.typical.isNotEmpty() && i.typical != it) BasicText(i.typical, Modifier.padding(start = 6.dp), words(13.sp, Grey).copy(textDecoration = TextDecoration.LineThrough))
            } else T("See options", 14.sp, Link)
        }
        if (i.delivery.isNotEmpty()) T(i.delivery, 12.sp, Grey, lines = 3)
    }
}

// ---- you ----

/** You: greeting, round buttons, orders, buying again, and Amazon's account pages as a grey list. */
@Composable
internal fun YouPage(s: Shop) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item("hello") {
            Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).background(Hair, CircleShape), Alignment.Center) { Drawn(PERSON, 20.dp, Grey) }
                Soft(if (s.signedIn == true) "Hello${if (s.hello.isEmpty()) "" else ", " + s.hello}" else if (s.signedIn == false) "Hello" else "One moment...") { T(it, 17.sp, bold = true) }
            }
        }
        if (s.signedIn == false) item("sign in") {
            Column(move().padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp)) {
                YellowButton("Sign in") { s.signIn() }
                T("This opens Amazon's own sign-in page. Use your password and code; a passkey may not work here. This app does not read or store your password.", 13.sp, Grey)
            }
        }
        item("round") {
            LazyRow(move(), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(listOf("Orders" to "/gp/css/order-history", "Account" to "/gp/css/homepage.html", "Lists" to "/hz/wishlist/ls", "Customer Service" to "/gp/help/customer/display.html")) { (n, u) -> Pill(n, false, false) { s.page(n, u) } }
            }
        }
        item("orders") { Box(move()) { Head("Your Orders") { s.orders() } } }
        item("again") { Box(move()) { Head("Buy Again") { s.page("Buy Again", "/gp/buyagain") } } }
        item("settings") {
            Column(move(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Head("Account settings")
                Links(s, listOf("Your addresses" to "/a/addresses", "Your payments" to "/cpe/yourpayments/wallet", "Browsing history" to "/gp/history", "Digital content library" to "/hz/mycd/digital-console/contentlist/booksAll", "Everything in your account" to "/gp/css/homepage.html"))
            }
        }
    }
}

/** Grey rounded list with thin lines, as in Amazon's account settings; every line opens Amazon's own page. */
@Composable
private fun Links(s: Shop, all: List<Pair<String, String>>) {
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(shape).background(Color(0xFFF0F1F1)).border(1.dp, Edge, shape)) {
        all.forEachIndexed { n, (name, url) ->
            if (n > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
            Row(Modifier.fillMaxWidth().height(48.dp).clickable(role = Role.Button) { s.page(name, url) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                T(name, 16.sp, m = Modifier.weight(1f))
                Drawn(RIGHT, 15.dp, Grey)
            }
        }
    }
}
