package com.amazonfast.app

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged

// A brand's store, laid out like in Amazon's own app (eight pictures of 2026-12-30, 2:44 to 2:46), and Amazon's
// best seller lists, which are built from the same rows and cards. Everything that comes, goes or changes here moves.

internal const val SHARE = "M15.5 5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0M2.9 12a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0M15.5 19a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0M8.2 10.6L15.8 6.4M8.2 13.4L15.8 17.6"
private const val UPLOAD = "M8 9.5H5V21H19V9.5H16M12 15V2.5M8 6.5L12 2.5L16 6.5"
private const val PLAY = "M8 5L19 12L8 19Z"

/** The phone's own share window. */
internal fun share(ctx: Context, name: String, url: String) {
    runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, url), null)) }
        .onFailure { Diag.note("share: ${it.javaClass.simpleName}") }
}

/** For every entry of the page: glides to a new place, fades in when it comes and out when it goes. */
private fun LazyItemScope.move() = Modifier.animateItem(glide(240), glide(260), tween(160))

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StorePage(s: Shop, page: Page.Store) {
    val got = s.shelves[page.url]
    val held = remember { arrayOfNulls<Shelves>(1) } // the last one shown: picture, name and menu stay while another page of the store loads
    if (got != null) held[0] = got
    val frame = held[0]
    val root = frame?.menu?.url ?: ""
    val you = frame?.you ?: ""
    val first = root.isEmpty() || samePage(page.url, root)
    val list = rememberLazyListState()
    val ctx = LocalContext.current
    Smooth("store", list)
    val bar = if (you.isNotEmpty()) 2 else 1 // place of the white bar in the page

    val shown = remember { arrayOf(page.url) }
    LaunchedEffect(page.url) { // another page of the store starts right under the bar
        if (shown[0] != page.url && list.firstVisibleItemIndex > bar) list.scrollToItem(bar)
        shown[0] = page.url
    }
    LaunchedEffect(page.url, got?.done, got?.left) {
        if (got?.done != true) return@LaunchedEffect
        snapshotFlow {
            val at = list.layoutInfo
            if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) 0 else ((at.visibleItemsInfo.lastOrNull()?.index ?: 0) + 1) * 10 / at.totalItemsCount.coerceAtLeast(1) + 1
        }.distinctUntilChanged().collect { if (it > 0) s.shelfSeen(page.url, it / 10f) }
    }

    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 20.dp)) {
        if (you.isNotEmpty()) item("tabs") { Tabs(move(), page.url == you, { s.turn(root.ifEmpty { page.url }) }) { s.turn(you) } }
        item("hero") {
            Box(move().fillMaxWidth(), Alignment.Center) {
                val shape = frame?.heroShape ?: 0f
                if (frame != null && frame.hero.isNotEmpty()) Photo(frame.hero, Modifier.appear().fillMaxWidth().aspectRatio(if (shape > 0) shape else 5f).background(Pale), scale = ContentScale.Crop)
                else T(frame?.title?.ifEmpty { null } ?: page.name, 21.sp, bold = true, center = true, lines = 2, m = Modifier.appear().padding(horizontal = 20.dp, vertical = 17.dp))
            }
        }
        stickyHeader("bar") { StoreBar(s, page, frame, first, root) }

        got?.parts?.forEachIndexed { n, part ->
            val key = "${page.url} $n"
            if (part.title.isNotEmpty()) item("$key title") {
                Box(move().padding(top = 16.dp, bottom = 6.dp)) { Head(part.title, if (part.url.isEmpty()) null else ({ s.follow(part.url, part.title) })) }
            }
            when (part.kind) {
                "tiles" -> lines(part.spots).forEachIndexed { r, line ->
                    item("$key line $r") {
                        Row(move().fillMaxWidth().padding(horizontal = 12.5.dp, vertical = 5.dp), Arrangement.spacedBy(8.dp)) {
                            line.forEachIndexed { k, spot -> Tile(s, spot, "store${page.n} $n $r $k", Modifier.weight(1f)) }
                            if (line.size == 1 && line[0].half) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                "row" -> item("$key row") {
                    val high = if (part.items.any { it.add }) 400.dp else if (part.items.any { it.dots.isNotEmpty() }) 340.dp else 312.dp
                    LazyRow(move().padding(vertical = 5.dp), contentPadding = PaddingValues(horizontal = 10.5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(part.items, { it.asin }) { i -> Goods(s, i, "store${page.n} $n ${i.asin}", Modifier.width(156.dp).height(high), 147) }
                    }
                }
                "one" -> part.items.forEach { i -> item("$key ${i.asin}") { Box(move()) { Wide(s, i, "store${page.n} $n ${i.asin}") } } }
                else -> part.items.chunked(2).forEach { two ->
                    item("$key ${two[0].asin}") {
                        Row(move().fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 10.5.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                            two.forEach { i -> Goods(s, i, "store${page.n} $n ${i.asin}", Modifier.weight(1f).fillMaxHeight(), 180) }
                            if (two.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (s.shelfNote.isNotEmpty() && got == null) item("failed") { Box(move().padding(14.dp)) { Failed("STORE PAGE FAILED", s.shelfNote, { s.storeFallback() }) { s.fetchShelf(page.url) } } }
        else if (got?.done != true || got.left > 0) item("waiting") {
            Column(move().breathe().padding(12.5.dp), Arrangement.spacedBy(10.dp)) {
                (if (got == null) listOf(167, 167, 230) else listOf(167)).forEach { Box(Modifier.fillMaxWidth().height(it.dp).background(Wait, RoundedCornerShape(4.dp))) }
            }
        } else item("end") {
            Column(move().fillMaxWidth().padding(top = 34.dp, bottom = 30.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                if (!first) Row(Modifier.clickable(role = Role.Button) { s.turn(root) }.padding(10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    T("Back to home", 16.sp, Link)
                    Drawn(RIGHT, 13.dp, Link, 3f)
                }
                val shape = RoundedCornerShape(7.dp)
                Row(Modifier.size(130.dp, 34.dp).clickable(role = Role.Button) { share(ctx, frame?.title ?: page.name, page.url) }.shadow(1.dp, shape).background(Color.White).border(1.dp, Edge, shape), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    Drawn(UPLOAD, 17.dp)
                    T("Share", 14.sp)
                }
                T("Share this page with your friends.", 15.sp)
            }
        }
    }
}

/** Halves go two by two into a line, everything else has a line of its own. */
private fun lines(all: List<Spot>): List<List<Spot>> {
    val out = mutableListOf<List<Spot>>()
    for (spot in all) {
        val last = out.lastOrNull()
        if (spot.half && last != null && last.size == 1 && last[0].half) out[out.lastIndex] = listOf(last[0], spot) else out.add(listOf(spot))
    }
    return out
}

/** "Home" and "For You", half the width each; the blue line glides to the one that is open. */
@Composable
private fun Tabs(m: Modifier, second: Boolean, home: () -> Unit, you: () -> Unit) {
    val x by animateFloatAsState(if (second) 1f else 0f, glide(260), label = "tab line")
    Row(m.fillMaxWidth().height(40.dp).background(Color.White).drawBehind {
        drawRect(Color(0xFF888C8C), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        drawRect(Link, Offset(size.width / 2 * x, size.height - 3.dp.toPx()), Size(size.width / 2, 3.dp.toPx()))
    }) {
        listOf(Triple("Home", !second, home), Triple("For You", second, you)).forEach { (name, on, tap) ->
            val color by animateColorAsState(if (on) Link else Ink, glide(200), label = "tab name")
            Box(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab, onClick = tap), Alignment.Center) { T(name, 18.sp, color, on, 1) }
        }
    }
}

/** White bar that stays at the top: menu, search, and at the right share, or "Home" on any page but the first. Menu and search field unroll under it. */
@Composable
private fun StoreBar(s: Shop, page: Page.Store, frame: Shelves?, first: Boolean, root: String) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().shadow(3.dp).background(Color.White)) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (frame?.menu != null && frame.menu.options.isNotEmpty()) Box(Modifier.appear()) {
                Turning(s.storeMenu, "Menu", LINES) {
                    s.storeSearch = false
                    s.storeMenu = !s.storeMenu
                }
            }
            if (frame != null && frame.brand.isNotEmpty()) Box(Modifier.appear()) {
                Turning(s.storeSearch, "Search in this store", SEARCH) {
                    s.storeMenu = false
                    s.storeSearch = !s.storeSearch
                }
            }
            Spacer(Modifier.weight(1f))
            AnimatedContent(first, transitionSpec = { fadeIn(glide(220)) togetherWith fadeOut(tween(140)) }, contentAlignment = Alignment.CenterEnd, label = "right side") { home ->
                if (home) Tap("Share", SHARE) { share(ctx, frame?.title ?: page.name, page.url) }
                else Row(Modifier.height(44.dp).clickable(role = Role.Button) { s.turn(root) }.padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    T("Home", 14.5.sp)
                    Drawn(HOUSE, 19.dp)
                }
            }
        }
        Shown(s.storeSearch) { Within(s, frame?.brand ?: "") }
        Shown(s.storeMenu) {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
                frame?.menu?.let { m ->
                    if (page.url.contains("/stores/")) Entry(m.name, 0, first) { s.turn(m.url) }
                    m.options.forEach { Branch(s, it, page.url, 0) }
                }
            }
        }
    }
}

/** An icon that turns into a cross while its part is unrolled. */
@Composable
private fun Turning(open: Boolean, name: String, icon: String, tap: () -> Unit) {
    AnimatedContent(open, transitionSpec = { fadeIn(glide(200)) togetherWith fadeOut(tween(120)) }, label = name) { on -> Tap(if (on) "Close" else name, if (on) CROSS else icon, if (on) 17.dp else 21.dp, tap = tap) }
}

/** One page in the menu and, after a tap on its arrow, the pages under it. */
@Composable
private fun Branch(s: Shop, f: Filter, here: String, deep: Int) {
    var open by remember { mutableStateOf(f.options.any { samePage(it.url, here) }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Entry(f.name, deep, samePage(f.url, here)) { s.turn(f.url) } }
        if (f.options.isNotEmpty()) {
            val turn by animateFloatAsState(if (open) -180f else 0f, glide(260), label = "arrow")
            Box(Modifier.size(52.dp, 44.dp).clickable(role = Role.Button) { open = !open }, Alignment.Center) { Drawn(DOWN, 15.dp, Grey, 2.6f, m = Modifier.graphicsLayer { rotationZ = turn }) }
        }
    }
    if (f.options.isNotEmpty()) Shown(open) { Column { f.options.forEach { Branch(s, it, here, deep + 1) } } }
}

@Composable
private fun Entry(name: String, deep: Int, here: Boolean, tap: () -> Unit) {
    val color by animateColorAsState(if (here) Link else Ink, glide(200), label = "page name")
    Box(Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button, onClick = tap).padding(start = (17 + 18 * deep).dp, end = 8.dp), Alignment.CenterStart) { T(name, 15.5.sp, color, here, 1) }
}

/** Search field of a store: only this brand's things, shown in our normal results. */
@Composable
private fun Within(s: Shop, brand: String) {
    var words by remember { mutableStateOf("") }
    val here = remember { FocusRequester() }
    LaunchedEffect(Unit) { here.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 9.dp).height(42.dp).border(1.dp, Color(0xFF6D7F83), CircleShape).padding(start = 15.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            val faint by animateFloatAsState(if (words.isEmpty()) 1f else 0f, glide(140), label = "hint")
            T("Search all $brand", 15.sp, Grey.copy(alpha = faint), lines = 1)
            BasicTextField(
                words, { words = it }, Modifier.fillMaxWidth().focusRequester(here), textStyle = TextStyle(Ink, 15.sp, fontFamily = Look.text), singleLine = true, cursorBrush = SolidColor(Teal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { s.searchBrand(words, brand) }),
            )
        }
        Tap("Search", SEARCH, 18.dp, 38.dp) { s.searchBrand(words, brand) }
    }
}

private val InLink = Regex("/dp/([A-Z0-9]{10})")

/** A picture, a video or words over the full or half width; a product shows its price under the photo. */
@Composable
private fun Tile(s: Shop, t: Spot, fly: String, m: Modifier) {
    val asin = InLink.find(t.url)?.groupValues?.get(1)
    val film = { s.film = Film(t.name, t.film, t.photo, "") }
    val tap: (() -> Unit)? = when {
        asin != null && t.goods -> ({ s.open(asin, Item(asin, t.name, t.price, "", "", "", "", "", t.photo, false), fly) })
        t.url.isNotEmpty() -> ({ s.follow(t.url, t.name) })
        t.film.isNotEmpty() -> film
        else -> null
    }
    val touch = if (tap != null) m.clickable(role = Role.Button, onClick = tap) else m
    if (t.goods) Column(touch, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
        Ahead(t.photo)
        Photo(t.photo, Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp).flies(fly))
        Box(Modifier.heightIn(min = 30.dp)) { if (t.price.isNotEmpty()) Price(t.price, 18.sp, 11.sp) }
    } else Box(touch, Alignment.Center) {
        var shape by remember(t.photo) { mutableFloatStateOf(t.shape) }
        if (t.photo.isNotEmpty()) Photo(t.photo, Modifier.fillMaxWidth().aspectRatio(if (shape > 0f) shape else 1.78f).background(Pale), scale = ContentScale.Crop) { if (shape == 0f && it > 0f) shape = it }
        else if (t.film.isNotEmpty()) Box(Modifier.fillMaxWidth().aspectRatio(1.78f).background(Color.Black))
        if (t.words.isNotEmpty()) T(t.words, if (t.words.length < 60) 21.sp else 15.sp, center = true, m = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 22.dp))
        if (t.film.isNotEmpty()) Box(Modifier.size(50.dp).clickable(role = Role.Button, onClick = film).background(Color(0x99000000), CircleShape), Alignment.Center) { Drawn(PLAY, 27.dp, Color.White, fill = true) }
    }
}

/** Label on a photo, as in Amazon's app: orange for best sellers and ranks, dark grey for "Purchased ...". */
@Composable
private fun Label(name: String, m: Modifier) {
    if (name.isEmpty()) return
    val ground = if (name == "Best Seller" || name.startsWith("#")) Color(0xFFCB4300) else if (name.contains("deal", true)) Red else Color(0xFF494D4D)
    T(name, 12.5.sp, Color.White, lines = 1, m = m.padding(4.dp).background(ground, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
}

/** Product card of a store: photo on grey, colour with its dots, title, stars, price, delivery, Add to cart. */
@Composable
private fun Goods(s: Shop, i: Item, fly: String, m: Modifier, high: Int) {
    val shape = RoundedCornerShape(4.dp)
    Column(m.clickable { s.open(i.asin, i, fly) }.clip(shape).border(1.dp, Hair, shape)) {
        Box(Modifier.fillMaxWidth().height(high.dp).background(Pale), Alignment.Center) {
            Ahead(i.photo)
            Photo(i.photo, Modifier.fillMaxSize().padding(8.dp).flies(fly))
            Label(i.badge, Modifier.align(Alignment.TopStart))
        }
        Column(Modifier.padding(8.dp), Arrangement.spacedBy(3.dp)) {
            if (i.color.isNotEmpty()) Row {
                T("Color: ", 14.sp, Grey)
                T(i.color, 14.sp, bold = true, lines = 1)
            }
            if (i.dots.isNotEmpty()) Row(Modifier.padding(vertical = 3.dp), Arrangement.spacedBy(9.dp)) {
                i.dots.take(5).forEach { d -> css(d)?.let { Box(Modifier.size(18.dp).background(it, CircleShape).border(1.dp, Color(0xFF6F7373), CircleShape)) } }
            }
            T(i.title, 14.sp, lines = 2)
            if (i.rating.isNotEmpty()) Stars(i.rating, if (i.reviews.isEmpty()) "" else "(${i.reviews})")
            if (i.bought.isNotEmpty()) T(i.bought, 12.sp, Grey, lines = 1)
            if (i.price.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                if (i.off.isNotEmpty()) T(i.off + " ", 19.sp, Red)
                Price(i.price, 21.sp, 12.sp)
            } else T("See options", 14.sp, Link)
            if (i.delivery.isNotEmpty()) T(i.delivery, 12.5.sp, lines = 2)
            if (i.add) IntoCart(s, i, Modifier.fillMaxWidth().padding(top = 5.dp))
        }
    }
}

/** A colour as a web page writes it: #B6B0C1 or rgb(182, 176, 193). */
private fun css(c: String): Color? = runCatching {
    if (c.startsWith("#")) Color(android.graphics.Color.parseColor(c)) else Regex("\\d+").findAll(c).map { it.value.toInt() }.toList().let { Color(it[0], it[1], it[2]) }
}.getOrNull()

/** One product over the full width, as under "You recently viewed": photo at the left, all it says at the right. */
@Composable
private fun Wide(s: Shop, i: Item, fly: String) {
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.padding(horizontal = 11.dp, vertical = 6.dp).fillMaxWidth().height(IntrinsicSize.Min).clickable { s.open(i.asin, i, fly) }.clip(shape).border(1.dp, Edge, shape)) {
        Box(Modifier.width(156.dp).heightIn(min = 200.dp).fillMaxHeight().background(Pale), Alignment.Center) {
            Ahead(i.photo)
            Photo(i.photo, Modifier.size(140.dp, 180.dp).flies(fly))
            Label(i.badge, Modifier.align(Alignment.TopStart))
        }
        Column(Modifier.weight(1f).padding(10.dp, 14.dp), Arrangement.spacedBy(5.dp)) {
            T(i.title, 15.sp, lines = 3)
            Stars(i.rating, i.reviews)
            if (i.bought.isNotEmpty()) T(i.bought, 13.sp, Grey)
            if (i.price.isNotEmpty()) Price(i.price, 24.sp, 13.sp)
            if (i.delivery.isNotEmpty()) T(i.delivery, 13.5.sp, bold = true, lines = 2)
            if (i.add) IntoCart(s, i, Modifier.width(120.dp))
        }
    }
}

/** Yellow Add to cart on a card. Its words change softly; if it fails, the reason stands under it in red. */
@Composable
private fun IntoCart(s: Shop, i: Item, m: Modifier) {
    val mine = s.tried == i.asin
    val done = mine && s.added == i.asin
    Column(m, Arrangement.spacedBy(4.dp)) {
        val ground by animateColorAsState(if (done) Color(0xFFD5F0DC) else Gold, glide(220), label = "ground")
        Box(Modifier.fillMaxWidth().height(32.dp).clickable(s.busy.isEmpty(), role = Role.Button) { s.add(i.asin) }.background(ground, CircleShape), Alignment.Center) {
            AnimatedContent(if (s.busy == i.asin) "Adding..." else if (done) "Added" else "Add to cart", transitionSpec = { fadeIn(glide(200)) togetherWith fadeOut(tween(120)) }, contentAlignment = Alignment.Center, label = "words") { T(it, 13.5.sp, lines = 1) }
        }
        Shown(mine && s.productNote.isNotEmpty()) { T("NOT ADDED. ${s.productNote}", 12.sp, Red, true, 4) }
    }
}
