package com.amazonfast.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Colours of Amazon's own app, read from the pictures of 2026-12-30.
internal val Ink = Color(0xFF0F1111)
internal val Grey = Color(0xFF565959)
internal val Link = Color(0xFF2162A1)
internal val Teal = Color(0xFF007185)
internal val Gold = Color(0xFFFFD814)
internal val StarOn = Color(0xFFFF6201)
internal val Red = Color(0xFFCC0C39)
internal val Green = Color(0xFF0B7B3C)
internal val Hair = Color(0xFFE7E9EC)
internal val Pale = Color(0xFFF7F7F7)
internal val Edge = Color(0xFFD5D9DA)
internal val Wait = Color(0xFFE3E5EA) // grey blocks while something is loading

@Composable
internal fun T(s: String, size: TextUnit = 14.sp, color: Color = Ink, bold: Boolean = false, lines: Int = Int.MAX_VALUE, m: Modifier = Modifier, center: Boolean = false) {
    BasicText(s, m, words(size, color, bold, center), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

/** Amazon's fonts if they were found: the narrow heavy one for headings from 17 sp on, its bold and its normal one. */
internal fun words(size: TextUnit, color: Color = Ink, bold: Boolean = false, center: Boolean = false): TextStyle {
    val font = if (bold) (if (size.value >= 17f) Look.heavy else null) ?: Look.bold ?: Look.text else Look.text
    val weight = if (bold && (font == null || font === Look.text)) FontWeight.Bold else FontWeight.Normal
    return TextStyle(color, size, weight, fontFamily = font, lineHeight = size * 1.35f, textAlign = if (center) TextAlign.Center else TextAlign.Start)
}

@OptIn(ExperimentalSharedTransitionApi::class)
private class Flight(val all: SharedTransitionScope, val page: AnimatedVisibilityScope)

private val LocalFlight = staticCompositionLocalOf<Flight?> { null }

/** Two photos with the same name on two pages are one photo: it flies from its old place and size to the new one. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.flies(name: String): Modifier {
    val f = LocalFlight.current
    if (f == null || name.isEmpty()) return this
    return with(f.all) { this@flies.sharedElement(rememberSharedContentState(name), f.page, boundsTransform = { _, _ -> glide(360) }) }
}

internal fun tabOf(p: Page) = when (p) {
    Page.Home -> 0
    Page.Account -> 1
    Page.InCart -> 2
    Page.Menu -> 3
    else -> -1
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Screens(s: Shop) {
    val keep = rememberSaveableStateHolder()
    val page = s.top
    CompositionLocalProvider(LocalIndication provides Press) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
            Column(Modifier.fillMaxSize()) {
                val high = barHigh()
                val low = high - 60.dp // status bar only
                Box(Modifier.weight(1f).fillMaxWidth()) {
                SharedTransitionLayout(Modifier.fillMaxSize()) {
                    AnimatedContent(
                        Pair(page, s.stack.size), Modifier.fillMaxSize(),
                        transitionSpec = {
                            val (a, deepA) = initialState
                            val (b, deepB) = targetState
                            val deeper = deepB >= deepA
                            val move = when {
                                (deeper && b is Page.Detail && b.fly.isNotEmpty()) || (!deeper && a is Page.Detail && a.fly.isNotEmpty()) -> // the photo flies, the rest fades round it
                                    fadeIn(glide(300)) togetherWith fadeOut(glide(220))
                                a == Page.Typing || b == Page.Typing -> fadeIn(glide(200)) togetherWith fadeOut(glide(160))
                                tabOf(a) >= 0 && tabOf(b) >= 0 -> {
                                    val to = if (tabOf(b) > tabOf(a)) 1 else -1
                                    slideInHorizontally(glide(280)) { it / 4 * to } + fadeIn(glide(240)) togetherWith slideOutHorizontally(glide(280)) { -it / 4 * to } + fadeOut(glide(160))
                                }
                                deeper -> slideInHorizontally(glide(320)) { it } togetherWith slideOutHorizontally(glide(320)) { -it / 4 } + fadeOut(glide(320), .6f)
                                else -> slideInHorizontally(glide(320)) { -it / 4 } + fadeIn(glide(320), .6f) togetherWith slideOutHorizontally(glide(320)) { it }
                            }
                            move.targetContentZIndex = deepB.toFloat() // the deeper page lies on top, coming and going
                            move.using(null)
                        },
                        contentKey = { it.first.key }, label = "page",
                    ) { state ->
                        val p = state.first
                        CompositionLocalProvider(LocalFlight provides Flight(this@SharedTransitionLayout, this@AnimatedContent)) {
                            Box(Modifier.fillMaxSize().background(Color.White).padding(top = if (p == Page.Home) 0.dp else if (p == Page.Lens) low else high)) { // the home page goes on behind the bar
                                keep.SaveableStateProvider(p.key) {
                                    when (p) {
                                        is Page.Home -> HomePage(s)
                                        is Page.Typing -> TypingPage(s)
                                        is Page.Menu -> MenuPage(s)
                                        is Page.Results -> Results(s, p.list)
                                        is Page.Store -> StorePage(s, p)
                                        is Page.Lens -> LensPage(s)
                                        is Page.Detail -> Detail(s, p)
                                        is Page.InCart -> InCart(s)
                                        is Page.Account -> YouPage(s)
                                        is Page.Web -> Unit // Amazon's page lies here, in front of us
                                    }
                                }
                            }
                        }
                    }
                }
                    Shown(page == Page.Home && !s.homeDown, Modifier.padding(top = high), slideInVertically(glide(200)) { -it } + fadeIn(glide(170)), slideOutVertically(glide(140)) { -it } + fadeOut(glide(120))) { Shops(s) }
                    FilterPage(s, Modifier.padding(top = high))
                    AnimatedContent( // the bar lies over the page; only its field and buttons take the finger
                        if (page is Page.Web || page == Page.Lens) page else null, Modifier.fillMaxWidth().ground(s),
                        transitionSpec = { (fadeIn(glide(220)) togetherWith fadeOut(glide(220))).using(SizeTransform { _, _ -> glide(240) }) }, label = "bar",
                    ) { p -> if (p is Page.Web) WebBar(p) { s.closeWeb() } else if (p == Page.Lens) Spacer(Modifier.fillMaxWidth().height(low)) else TopBar(s) }
                }
                Shown(page !is Page.Web && page != Page.Typing && page != Page.Lens && !s.panelOpen && !(page is Page.Detail && s.barAway)) { BottomBar(s) }
                Spacer(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding())
            }
            s.quick?.let { key(it) { QuickLook(s, it) } }
            s.market?.let { key(it) { SellerSheet(s, it) } }
            s.album?.let { if (albumFits()) key(it) { AlbumSheet(s, it) } }
            s.zoom?.let { key(it) { Viewer(it) { s.zoom = null } } }
            val film = remember { arrayOfNulls<Film>(1) } // stays while the player slides away
            s.film?.let { film[0] = it }
            Shown(s.film != null, Modifier.fillMaxSize(), slideInVertically(glide(320)) { it }, slideOutVertically(tween(260)) { it }) { film[0]?.let { key(it) { Player(it) { s.film = null } } } }
        }
    }
}

/** The bar above Amazon's own page: a close cross, what it is, and that it is really amazon.com. */
@Composable
private fun WebBar(p: Page.Web, close: () -> Unit) {
    val failed = p.why == "fallback" // big and red: we are only here because our own screen failed
    val color = if (failed) Color.White else Ink
    Row((if (failed) Modifier.background(Red) else Modifier).fillMaxWidth().statusBarsPadding().height(BAR.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap("Close", CROSS, color = color, tap = close)
        Column(Modifier.padding(start = 8.dp)) {
            T(p.title, 18.sp, color, true, 1)
            T(if (failed) "This is Amazon's web page, only to test the rest" else "Amazon's own page", 13.sp, color, failed, 1)
        }
    }
}

private val Money = Regex("^(\\D*)([\\d,]+)(?:\\.(\\d+))?(.*)$")

/** "$9.99" as Amazon writes it: small sign, big number, small cents. */
@Composable
internal fun Price(p: String, big: TextUnit, small: TextUnit) {
    val m = Money.find(p)
    if (m == null) {
        if (p.isNotEmpty()) T(p, big)
        return
    }
    Row(Modifier.semantics(true) { contentDescription = p }) {
        T(m.groupValues[1], small, m = Modifier.padding(top = 3.dp))
        T(m.groupValues[2], big)
        T(m.groupValues[3], small, m = Modifier.padding(top = 3.dp))
    }
}

private fun star(x: Float, r: Float): Path {
    val out = Path()
    for (k in 0 until 10) {
        val a = PI / 5 * k - PI / 2
        val q = if (k % 2 == 0) r else r * .45f
        val px = x + (q * cos(a)).toFloat()
        val py = r + (q * sin(a)).toFloat()
        if (k == 0) out.moveTo(px, py) else out.lineTo(px, py)
    }
    out.close()
    return out
}

@Composable
internal fun Stars(rating: String, reviews: String, color: Color = Grey) {
    if (rating.isEmpty()) return
    val part = (rating.toFloatOrNull() ?: 0f) / 5f
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(rating, 13.sp)
        Spacer(Modifier.width(5.dp))
        Canvas(Modifier.size(70.dp, 14.dp)) {
            val r = size.height / 2
            val five = List(5) { star(size.height * it + r, r) }
            five.forEach { drawPath(it, Edge) }
            clipRect(right = size.width * part) { five.forEach { drawPath(it, StarOn) } }
        }
        if (reviews.isNotEmpty()) T(reviews, 13.sp, color, m = Modifier.padding(start = 6.dp))
    }
}

private val Cut = Regex("(/images/I/[^/]+?)\\.(?:_[^/]*_\\.)?(\\w+)$")

/** Address of the same photo as the product page shows it, big. */
internal fun large(photo: String) = photo.replace(Cut, "\$1._AC_UF894,1000_QL80_.\$2")

/** Fetches the big photo while its small one is on the screen, so that it is there before anybody taps. */
@Composable
internal fun Ahead(photo: String) {
    val ctx = LocalPlatformContext.current
    LaunchedEffect(photo) { if (photo.isNotEmpty()) SingletonImageLoader.get(ctx).execute(ImageRequest.Builder(ctx).data(large(photo)).memoryCacheKey(large(photo)).build()) }
}

@Composable
internal fun Photo(url: String, m: Modifier, before: String = "", scale: ContentScale = ContentScale.Fit, drawn: () -> Unit = {}, shape: (Float) -> Unit = {}) { // `shape` hears width : height, `drawn` that there is something to see
    val ctx = LocalPlatformContext.current
    val ask = remember(url, before) { // `before` = a smaller copy already on screen; it stays until this one is ready and then turns into it
        ImageRequest.Builder(ctx).data(url.ifEmpty { null }).memoryCacheKey(url.ifEmpty { null }).placeholderMemoryCacheKey(before.ifEmpty { null }).crossfade(180).build()
    }
    AsyncImage(
        ask, null, m, contentScale = scale,
        onLoading = { if (it.painter != null) drawn() },
        onSuccess = {
            drawn()
            val r = it.result.image.width / it.result.image.height.coerceAtLeast(1).toFloat()
            shapes[url] = r
            shape(r)
        },
        onError = { if (url.isNotEmpty()) Diag.note("photo failed: ${it.result.throwable}".take(200)) },
    )
}

/** Amazon's round yellow button. Its words and its colour change softly. */
@Composable
internal fun YellowButton(label: String, on: Boolean = true, m: Modifier = Modifier, tap: () -> Unit) {
    val color by animateColorAsState(if (on) Gold else Color(0xFFF0E6B0), glide(200), label = "yellow")
    Box(m.fillMaxWidth().height(44.dp).clickable(on, role = Role.Button, onClick = tap).background(color, CircleShape), Alignment.Center) {
        AnimatedContent(
            label, transitionSpec = { (fadeIn(glide(200)) togetherWith fadeOut(glide(120))).using(SizeTransform { _, _ -> glide(200) }) },
            contentAlignment = Alignment.Center, label = "words",
        ) { T(it, 15.sp, lines = 1) }
    }
}

/** The white round button with a thin grey edge, for the less important choice. */
@Composable
internal fun WhiteButton(label: String, m: Modifier = Modifier, tap: () -> Unit) {
    Box(m.fillMaxWidth().height(44.dp).clickable(role = Role.Button, onClick = tap).background(Color.White, CircleShape).border(1.dp, Color(0xFF888C8C), CircleShape), Alignment.Center) { T(label, 15.sp) }
}

/** A failure, impossible to miss: solid red box, white capitals, the exact reason, Try again, and going on with
 *  Amazon's own page only so that the rest can be tested; that page then carries a red banner. */
@Composable
internal fun Failed(title: String, why: String, goOn: () -> Unit, again: () -> Unit) {
    Column(Modifier.appear().fillMaxWidth().background(Red, RoundedCornerShape(8.dp)).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        T(title, 20.sp, Color.White, true)
        T(why, 15.sp, Color.White)
        Box(Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button, onClick = again).background(Color.White, CircleShape), Alignment.Center) { T("Try again", 15.sp, Red, true) }
        Box(Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button, onClick = goOn).border(2.dp, Color.White, CircleShape), Alignment.Center) {
            T("Go on with Amazon's page", 15.sp, Color.White, true)
        }
    }
}

/** While a list moves: how long each picture took, and how many a second the screen shows. Only the summary goes in the log. */
@Composable
internal fun Smooth(name: String, l: LazyListState) {
    val moving = l.isScrollInProgress
    val view = LocalView.current
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        var n = 0
        var slow = 0
        var worst = 0L
        val from = withFrameNanos { it }
        var before = from
        try {
            while (true) withFrameNanos {
                val gap = it - before
                before = it
                n++
                if (gap > 20_000_000) slow++
                if (gap > worst) worst = gap
            }
        } finally {
            if (n > 10) Diag.note("scroll $name: $n pictures, average ${(before - from) / n / 100_000 / 10.0} ms, over 20 ms: $slow, longest ${worst / 1_000_000} ms, screen ${view.display?.refreshRate} Hz")
        }
    }
}

/** One row of colours or sizes; the chosen one has a blue frame, at once when tapped. */
@Composable
internal fun Choices(c: Choice, chosen: String, choose: (String) -> Unit) {
    val here = c.options.any { it.asin == chosen }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            T("${c.name.replaceFirstChar { it.uppercase() }}: ", 14.sp)
            Soft(c.options.find { it.asin == chosen }?.label ?: c.now) { T(it, 14.sp, bold = true) }
        }
        if (c.options.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(c.options) { o ->
                val on = if (here) o.asin == chosen else o.on
                val shape = RoundedCornerShape(8.dp)
                val wide by animateDpAsState(if (on) 2.dp else 1.dp, glide(200), label = "frame")
                val color by animateColorAsState(if (on) Link else Edge, glide(200), label = "frame colour")
                Box(
                    Modifier.clickable(!on) { choose(o.asin) }.clip(shape).border(wide, color, shape).semantics { contentDescription = o.label }.padding(10.dp),
                    Alignment.Center,
                ) {
                    if (o.photo.isNotEmpty()) Column(Modifier.width(76.dp), Arrangement.spacedBy(4.dp)) {
                        Photo(o.photo, Modifier.size(76.dp))
                        T(o.label, 12.sp, lines = 1)
                    } else Column {
                        T(o.label, 14.sp, bold = o.note.isNotEmpty(), lines = 1)
                        if (o.note.isNotEmpty()) T(o.note, 12.sp, Grey, lines = 2, m = Modifier.widthIn(max = 110.dp))
                    }
                }
            }
        }
    }
}

/** Cart: subtotal and yellow checkout button on top, then a card per item with - number + and Delete. A deleted line fades out and the others close up. */
@Composable
private fun InCart(s: Shop) {
    val c = s.cart
    val list = rememberLazyListState()
    Smooth("cart", list)
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(12.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("sum") {
            Column(Modifier.animateItem(glide(220), glide(280), glide(160)), Arrangement.spacedBy(10.dp)) {
                Soft(if (c != null && c.items.isNotEmpty()) "full" else if (c != null) "empty" else if (s.cartNote.isEmpty()) "waiting" else "", Modifier.fillMaxWidth()) { state ->
                    when (state) {
                        "waiting" -> Column(Modifier.breathe(), Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(190.dp, 26.dp).background(Wait, RoundedCornerShape(4.dp)))
                            Box(Modifier.fillMaxWidth().height(44.dp).background(Wait, CircleShape))
                            repeat(2) { Box(Modifier.fillMaxWidth().height(136.dp).background(Wait, RoundedCornerShape(6.dp))) }
                        }
                        "empty" -> T("Your cart is empty.", 20.sp, bold = true)
                        "full" -> if (c != null) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                T("Subtotal ", 20.sp)
                                Rolling(c.subtotal) { T(it, 20.sp, bold = true) }
                            }
                            val n = s.count ?: c.items.size
                            YellowButton("Proceed to checkout ($n ${if (n == 1) "item" else "items"})", c.checkout && s.busy.isEmpty()) { s.checkout() }
                        }
                    }
                }
                val why = lastOf(s.cartNote)
                Shown(s.cartNote.isNotEmpty()) { Failed("CART FAILED", why, { s.cartFallback() }) { s.loadCart() } }
                Shown(s.signedIn == false) { WhiteButton("Sign in to see your own cart") { s.signIn() } }
            }
        }
        items(c?.items ?: emptyList(), key = { it.id }) { i ->
            val fly = "cart ${i.id}"
            Row(Modifier.animateItem(glide(220), glide(280), glide(200)).fillMaxWidth().border(1.dp, Edge, RoundedCornerShape(8.dp)).padding(8.dp)) {
                Box(Modifier.size(120.dp).clickable { s.open(i.asin, Item(i.asin, i.title, i.price, "", "", "", "", "", i.photo, false), fly) }.background(Pale, RoundedCornerShape(6.dp)).padding(6.dp)) { Photo(i.photo, Modifier.fillMaxSize().flies(fly)) }
                Column(Modifier.weight(1f).padding(start = 12.dp), Arrangement.spacedBy(6.dp)) {
                    T(i.title, 15.sp, lines = 3, m = Modifier.clickable { s.open(i.asin, Item(i.asin, i.title, i.price, "", "", "", "", "", i.photo, false), fly) })
                    T(i.price, 18.sp, bold = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.border(3.dp, Gold, CircleShape), verticalAlignment = Alignment.CenterVertically) {
                            Step("-", "One less") { s.change(i, "less") }
                            Box(if (s.busy == i.id) Modifier.breathe() else Modifier) { Rolling(i.quantity, Modifier.widthIn(min = 28.dp)) { T(it, 16.sp, bold = true, center = true) } }
                            Step("+", "One more") { s.change(i, "more") }
                        }
                        Box(Modifier.height(44.dp).clickable(role = Role.Button) { s.change(i, "delete") }.padding(horizontal = 14.dp), Alignment.Center) { T("Delete", 14.sp, Link) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Step(sign: String, name: String, tap: () -> Unit) {
    Box(Modifier.size(44.dp, 40.dp).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = name }, Alignment.Center) { T(sign, 20.sp) }
}
