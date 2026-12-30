package com.amazonfast.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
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

private const val ARROW = "M4 12H20M13 5L20 12L13 19"

/** Big heading with an arrow at the right that leads to all of it. */
@Composable
internal fun Head(name: String, tap: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (tap != null) Modifier.clickable(role = Role.Button, onClick = tap) else Modifier).padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(name, 21.sp, bold = true, m = Modifier.weight(1f))
        if (tap != null) Drawn(ARROW, 24.dp)
    }
}

@Composable
private fun Block(w: Dp?, h: Dp, round: Dp = 4.dp) = Box((if (w == null) Modifier.fillMaxWidth() else Modifier.width(w)).height(h).background(Wait, RoundedCornerShape(round)))

// ---- home ----

private val SHOPS = listOf( // addresses that stand on Amazon's own home page
    Triple("Today's Deals", "/gp/goldbox", 0xFFCC0C39), Triple("Prime Video", "/gp/video/storefront", 0xFF1A7CFF), Triple("Best Sellers", "/gp/bestsellers/", 0xFF00674B),
    Triple("Haul", "/haul/store", 0xFF0F9D0A), Triple("New Releases", "/gp/new-releases/", 0xFF232F3E), Triple("Outlet", "/outlet", 0xFF7A3FF2),
)

/** The shop buttons under the search field. They float over the page and slip behind the field while it is moved towards its end. */
@Composable
internal fun Shops(s: Shop) {
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items(SHOPS) { (name, url, color) ->
            Box(Modifier.height(34.dp).clickable(role = Role.Button) { s.follow(url, name) }.shadow(3.dp, RoundedCornerShape(9.dp)).background(Color(color)).padding(horizontal = 12.dp), Alignment.Center) { T(name, 15.sp, Color.White, true, 1) }
        }
    }
}

/** Average colour of the upper edge of a picture, read from a very small copy of it. */
private suspend fun tintOf(ctx: Context, url: String): Color? = withContext(Dispatchers.Default) {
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
    val row = rememberLazyListState()
    val half = with(LocalDensity.current) { 122.dp.toPx() }
    val now by remember(big) { derivedStateOf { big.getOrNull(row.firstVisibleItemIndex + if (row.firstVisibleItemScrollOffset > half) 1 else 0)?.items?.get(0)?.photo ?: "" } }
    val ctx = LocalContext.current
    LaunchedEffect(now) { if (now.isNotEmpty()) tintOf(ctx, now)?.let { s.tint = it } }
    val down by remember { derivedStateOf { (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 12) && !list.lastScrolledBackward } }
    LaunchedEffect(down) { s.homeDown = down }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item("top") { Box(Modifier.fillMaxWidth().height(barHigh() + 50.dp).homeTop(s)) } // bar and shop buttons float over it
        if (s.homeNote.isNotEmpty()) item("failed") { Box(Modifier.padding(horizontal = 14.dp)) { Failed("HOME FAILED", s.homeNote, { s.homeFallback() }) { s.reloadHome() } } }
        if (big.isNotEmpty()) item("big") {
            LazyRow(Modifier.appear(), row, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(big, { it.items[0].photo }) { c -> BigPicture(c) { s.follow(c.items[0].url, c.title) } }
            }
        }
        if (cards != null && s.signedIn == false) item("sign in") {
            Column(Modifier.appear().padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp)) {
                T("Sign in for the best experience", 21.sp, bold = true)
                YellowButton("Sign in securely") { s.signIn() }
            }
        }
        items(small, { "${it.title} ${it.items[0].photo}" }) { c -> Box(Modifier.animateItem(glide(240), null, null)) { PictureCard(c) { url, name -> s.follow(url, name) } } }
        if (cards == null && s.homeNote.isEmpty()) item("waiting") {
            Column(Modifier.breathe().padding(horizontal = 14.dp), Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { repeat(2) { Block(245.dp, 330.dp, 14.dp) } }
                Block(180.dp, 24.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { repeat(2) { Box(Modifier.weight(1f)) { Block(null, 160.dp, 12.dp) } } }
            }
        }
    }
}

/** Tall picture with its words on it, 245 wide. */
@Composable
private fun BigPicture(c: Card, tap: () -> Unit) {
    val url = c.items[0].photo
    val ctx = LocalContext.current
    var wide by remember(url) { mutableStateOf(false) } // a small lying picture, a logo for example: shown whole on its own colour, never blown up
    val ground by produceState(Pale, url) { tintOf(ctx, url)?.let { value = it } }
    val color = if (if (wide) ground.luminance() < .45f else c.light) Color.White else Ink
    Box(Modifier.size(245.dp, 330.dp).clickable(onClick = tap).clip(RoundedCornerShape(14.dp)).background(if (wide) ground else Pale)) {
        Photo(url, if (wide) Modifier.align(Alignment.Center).fillMaxWidth().padding(16.dp) else Modifier.fillMaxSize(), scale = if (wide) ContentScale.Fit else ContentScale.Crop) { wide = it > 1.15f }
        Column(Modifier.padding(14.dp, 12.dp)) {
            T(c.title, 26.sp, color, true, 3)
            T(c.sub, 15.sp, color, lines = 2)
        }
    }
}

/** A heading and pictures under it: four in a square, more than that to swipe through. */
@Composable
private fun PictureCard(c: Card, go: (String, String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (c.title.isNotEmpty()) Head(c.title, if (c.url.isNotEmpty()) ({ go(c.url, c.title) }) else null)
        if (c.ad) T("Sponsored", 12.sp, Grey, m = Modifier.padding(horizontal = 14.dp))
        if (c.items.size <= 4) {
            c.items.chunked(2).forEach { two ->
                Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) {
                    two.forEach { WayTile(it, Modifier.weight(1f)) { go(it.url, it.name.ifEmpty { c.title }) } }
                    if (two.size == 1 && c.items.size > 1) Spacer(Modifier.weight(1f))
                }
            }
        } else LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(c.items, { it.photo }) { WayTile(it, Modifier.width(140.dp)) { go(it.url, it.name.ifEmpty { c.title }) } }
        }
    }
}

@Composable
private fun WayTile(w: Way, m: Modifier, tap: () -> Unit) {
    Column(m.clickable(onClick = tap), Arrangement.spacedBy(4.dp)) {
        Photo(w.photo, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Pale))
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
    val ideas = r.ideas.isNotEmpty()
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
                        Box(Modifier.size(54.dp, 34.dp).clickable(role = Role.Button) {
                            s.drop = ""
                            s.panelOpen = true
                        }.border(if (s.panelOpen) 2.dp else 1.dp, if (s.panelOpen) Link else Color(0xFF888C8C), CircleShape), Alignment.Center) { Drawn(SLIDERS, 19.dp) }
                    }
                    items(r.filters, { it.name }) { f -> Pill(f.name, f.on, f.options.isNotEmpty(), s.drop == f.name) { if (f.options.isEmpty()) s.pick(f) else s.drop = if (s.drop == f.name) "" else f.name } }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (r.ideas.isNotEmpty()) item("ideas") {
                LazyRow(Modifier.appear().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(r.ideas, { it.name }) { f -> Box(Modifier.height(38.dp).widthIn(min = 70.dp).clickable(role = Role.Button) { s.go(f.url) }.background(Color(0xFFF6F7F7), RoundedCornerShape(9.dp)).padding(horizontal = 13.dp), Alignment.Center) { T(f.name, 14.sp) } }
                }
            }
            items(rows, { it[0].asin }, { it.size }) { row ->
                if (r.grid) Row(Modifier.animateItem(glide(240), null, null).height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
                    row.forEach { i -> Tile(i, Modifier.weight(1f).fillMaxHeight()) { s.open(i.asin, i, "result ${i.asin}") } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                } else Result(row[0], Modifier.animateItem(glide(240), null, null)) { s.open(row[0].asin, row[0], "result ${row[0].asin}") }
            }
            item("end") {
                if (r.note.isNotEmpty()) {
                    Box(Modifier.padding(10.dp)) { Failed("SEARCH FAILED", r.note, { s.searchFallback() }) { s.retry() } }
                } else if (r.nothing) {
                    Column(Modifier.appear().fillMaxWidth().padding(horizontal = 14.dp, vertical = 30.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                        val digits = r.query.length >= 8 && r.query.all { it.isDigit() }
                        T("No results", 21.sp, bold = true)
                        T(if (digits) "Amazon's website does not know this barcode number. A photo of the product finds it more often." else "Amazon found nothing for \"${r.label.ifEmpty { r.query }}\".", 15.sp, Grey, center = true)
                        WhiteButton("Search with a photo") { s.openLens() }
                    }
                } else if (r.searching) {
                    Column(Modifier.breathe(), Arrangement.spacedBy(14.dp)) {
                        repeat(if (r.items.isEmpty()) 5 else 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Block(140.dp, 176.dp)
                                Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) { listOf(180.dp to 22.dp, 96.dp to 14.dp, 120.dp to 26.dp, 96.dp to 10.dp, 70.dp to 10.dp).forEach { (w, h) -> Block(w, h) } }
                            }
                        }
                    }
                } else T("End of the results.", 15.sp, Grey, center = true, m = Modifier.fillMaxWidth().padding(24.dp))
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
        if (more) Drawn(DOWN, 13.dp, Grey, 3f, m = Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** One under the other: photo on grey at the left (140), text at the right, thin rounded frame. */
@Composable
private fun Result(i: Item, m: Modifier, tap: () -> Unit) {
    Row(m.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = tap).clip(RoundedCornerShape(5.dp)).border(1.dp, Edge, RoundedCornerShape(5.dp))) {
        Box(Modifier.width(140.dp).heightIn(min = 176.dp).fillMaxHeight().background(Pale), Alignment.Center) {
            Ahead(i.photo)
            Photo(i.photo, Modifier.size(128.dp, 164.dp).flies("result ${i.asin}"))
            Badge(i.badge, Modifier.align(Alignment.TopStart))
        }
        Facts(i, Modifier.weight(1f).padding(12.dp), 4)
    }
}

/** Two in a row, as Amazon shows clothes: tall photo on grey, text under it. */
@Composable
private fun Tile(i: Item, m: Modifier, tap: () -> Unit) {
    Column(m.clickable(onClick = tap).clip(RoundedCornerShape(5.dp)).border(1.dp, Edge, RoundedCornerShape(5.dp))) {
        Box(Modifier.fillMaxWidth().height(230.dp).background(Pale), Alignment.Center) {
            Ahead(i.photo)
            Photo(i.photo, Modifier.fillMaxSize().padding(8.dp).flies("result ${i.asin}"))
            Badge(i.badge, Modifier.align(Alignment.TopStart))
        }
        Facts(i, Modifier.padding(9.dp), 3)
    }
}

@Composable
private fun Badge(name: String, m: Modifier) {
    if (name.isEmpty()) return
    T(name, 12.sp, Color.White, m = m.padding(5.dp).background(if (name == "Best Seller") Color(0xFFC45500) else if (name.contains("deal", true)) Red else Color(0xFF232F3E), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun Facts(i: Item, m: Modifier, lines: Int) {
    Column(m, Arrangement.spacedBy(3.dp)) {
        if (i.sponsored) T("Sponsored", 12.sp, Grey)
        T(i.title, 14.sp, lines = lines)
        Stars(i.rating, i.reviews)
        if (i.bought.isNotEmpty()) T(i.bought, 12.sp, Grey)
        if (i.price.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Price(i.price, 22.sp, 12.sp)
            if (i.typical.isNotEmpty() && i.typical != i.price) BasicText(i.typical, Modifier.padding(start = 6.dp), words(13.sp, Grey).copy(textDecoration = TextDecoration.LineThrough))
        } else T("See options", 14.sp, Link)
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
                T(if (s.signedIn == true) "Hello${if (s.hello.isEmpty()) "" else ", " + s.hello}" else if (s.signedIn == false) "Hello" else "One moment...", 17.sp, bold = true)
            }
        }
        if (s.signedIn == false) item("sign in") {
            Column(Modifier.appear().padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp)) {
                YellowButton("Sign in") { s.signIn() }
                T("This opens Amazon's own sign-in page. Use your password and code; a passkey may not work here. This app does not read or store your password.", 13.sp, Grey)
            }
        }
        item("round") {
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(listOf("Orders" to "/gp/css/order-history", "Account" to "/gp/css/homepage.html", "Lists" to "/hz/wishlist/ls", "Customer Service" to "/gp/help/customer/display.html")) { (n, u) -> Pill(n, false, false) { s.page(n, u) } }
            }
        }
        item("orders") { Head("Your Orders") { s.orders() } }
        item("again") { Head("Buy Again") { s.page("Buy Again", "/gp/buyagain") } }
        item("settings") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
