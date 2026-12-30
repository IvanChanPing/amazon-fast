package com.amazonfast.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The Menu tab, laid out like Amazon's own (four pictures of 2026-12-30): shortcuts, square tiles, categories that open one at a time.
// The small pictures are the ones Amazon uses there. Addresses stand as links on Amazon's own pages.
// Everything below the first six categories comes live from the website's own menu (engine.js fastMenu) and is kept for the next start.

private const val WHOLE_FOODS = "/alm/storefront?almBrandId=VUZHIFdob2xlIEZvb2Rz"
private const val FRESH = "/alm/storefront?almBrandId=QW1hem9uIEZyZXNo"
private const val MEDICAL = "Medical Care & Pharmacy"

/** `pic` 0 = Amazon's own picture is not known, a plain coloured tile with the name stands in. */
private class Go(val name: String, val url: String, val pic: Int = 0)
private class Shelf(val name: String, val pic: Int, val url: String, val goes: List<Go>)

private val SHORT = listOf("Orders" to "", "Lists" to "/hz/wishlist/ls", "Buy Again" to "/gp/buyagain", "Whole Foods Market" to WHOLE_FOODS, "Account" to "/gp/css/homepage.html", "Browsing History" to "/gp/history")

private val TILES = listOf(
    Go("Same-Day", "/fmc/ssd-storefront/", R.drawable.tile_sameday_word), Go("Whole Foods Market", WHOLE_FOODS, R.drawable.tile_wholefoods), Go("One Medical", "https://health.amazon.com/prime", R.drawable.tile_onemedical),
    Go("Amazon Business", "/business/register/org/landing", R.drawable.tile_business), Go("Haul", "/haul/store"), Go("Amazon Fresh", FRESH, R.drawable.tile_fresh),
    Go("Prime Video", "/gp/video/storefront", R.drawable.tile_primevideo), Go("Amazon Music", "https://music.amazon.com", R.drawable.tile_music),
)

private val SHELVES = listOf(
    Shelf("Prime", R.drawable.row_prime, "", listOf(
        Go("Prime", "/prime", R.drawable.tile_prime), Go("Same-Day Delivery", "/fmc/ssd-storefront/", R.drawable.tile_sameday), Go("Prime Video", "/gp/video/storefront", R.drawable.tile_primevideo),
        Go("Amazon Music", "https://music.amazon.com", R.drawable.tile_music), Go("Uber Eats with Prime", "/prime/offer/embedded/uber/prime-deal"), Go("Amazon Photos", "/b?node=13234696011"),
    )),
    Shelf("Customer Service", R.drawable.row_service, "/hz/contact-us/foresight/hubgateway", emptyList()),
    Shelf(MEDICAL, R.drawable.row_medical, "", listOf(
        Go("One Medical", "https://health.amazon.com/prime", R.drawable.tile_onemedical), Go("Amazon Pharmacy", "https://pharmacy.amazon.com/"), Go("All health services", "https://health.amazon.com/"),
    )),
    Shelf("Gifting & Registry", R.drawable.row_gifting, "", listOf(
        Go("Gift Cards", "/gp/browse.html?node=2238192011", R.drawable.tile_giftcards), Go("Registry & Gift List", "/registries", R.drawable.tile_registry), Go("Gift Shop", "/gcx/-/gfhz/connections/", R.drawable.tile_giftshop),
        Go("Amazon Custom", "/gp/browse.html?node=11032013011", R.drawable.tile_custom), Go("Baby Registry", "/baby-reg/homepage/"), Go("Wedding Registry", "/wedding/home/"),
    )),
    Shelf("Deals & Savings", R.drawable.row_deals, "", listOf(
        Go("Today's Deals", "/gp/goldbox"), Go("Coupons", "/coupons"), Go("Haul", "/haul/store"), Go("Outlet", "/outlet"), Go("Amazon Resale", "/b?node=10158976011"),
        Go("Subscribe & Save", "/b?node=15283820011"), Go("Second Chance", "/amsc"), Go("Trade-In", "/tradein"),
    )),
    Shelf("Groceries & Stores", R.drawable.row_groceries, "", listOf(
        Go("Grocery", "/fmc/learn-more", R.drawable.tile_grocery), Go("Amazon Fresh", FRESH, R.drawable.tile_fresh), Go("Whole Foods Market", WHOLE_FOODS, R.drawable.tile_wholefoods),
    )),
)

@Composable
internal fun MenuPage(s: Shop) {
    LaunchedEffect(Unit) { s.askMenu() }
    var open by rememberSaveable { mutableStateOf("") } // only one category is open at a time
    val live = remember(s.menu) {
        s.menu.filter { m -> m.options.isNotEmpty() && SHELVES.none { it.name == m.name } }.distinctBy { it.name }.map { m -> Shelf(m.name, 0, "", m.options.map { Go(it.name, it.url) }) }
    }
    val medical = remember(s.menu) { s.menu.firstOrNull { it.name == MEDICAL }?.options?.map { Go(it.name, it.url) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)) {
        item("shortcuts") {
            Column {
                Head("Your shortcuts")
                LazyRow(contentPadding = PaddingValues(12.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SHORT) { (name, url) -> Pill(name, false, false) { if (url.isEmpty()) s.orders() else s.page(name, url) } }
                }
            }
        }
        item("tiles") {
            Column(Modifier.padding(top = 14.dp)) {
                Head("Explore more for you")
                LazyRow(contentPadding = PaddingValues(12.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(TILES) { g -> Square(g, 58.dp, Modifier.clickable(role = Role.Button) { s.page(g.name, g.url) }) } }
            }
        }
        item("browse") { Box(Modifier.padding(top = 16.dp, bottom = 5.dp)) { Head("Browse by category") } }
        items(SHELVES + live, { it.name }) { c ->
            Column(move().padding(bottom = 9.dp)) {
                Category(c, open == c.name) { if (c.goes.isEmpty()) s.page(c.name, c.url) else open = if (open == c.name) "" else c.name }
                Shown(open == c.name) {
                    Column(Modifier.padding(top = 14.dp)) {
                        (if (c.name == MEDICAL) medical ?: c.goes else c.goes).forEach { g ->
                            Row(Modifier.fillMaxWidth().height(58.dp).clickable(role = Role.Button) { s.follow(g.url, g.name) }.padding(start = 27.dp, end = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                Square(g, 50.dp)
                                T(g.name, 16.sp, lines = 2)
                            }
                        }
                    }
                }
            }
        }
        if (s.menuNote.isNotEmpty()) item("note") {
            Row(move().fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clickable(role = Role.Button) { s.askMenu() }.background(Red, RoundedCornerShape(8.dp)).padding(14.dp)) { T(lastOf(s.menuNote) + " Tap to try again.", 15.sp, Color.White, true) }
        }
    }
}

/** Rounded row, 51 high: picture on light grey, name, arrow. Open: blue edge, light blue ground, the arrow turns up. */
@Composable
private fun Category(c: Shelf, open: Boolean, tap: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val edge by animateColorAsState(if (open) Color(0xFF1F5F9F) else Color(0xFF888C8C), glide(200), label = "edge")
    val ground by animateColorAsState(if (open) Color(0xFFEEF8FF) else Color.White, glide(200), label = "ground")
    val turn by animateFloatAsState(if (open) -180f else 0f, glide(260), label = "arrow")
    Row(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(51.dp).clickable(role = Role.Button, onClick = tap).clip(shape).background(ground).border(if (open) 2.dp else 1.dp, edge, shape), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(52.dp).fillMaxHeight().background(Color(0xFFF0F2F2)), Alignment.Center) {
            if (c.pic != 0) Image(painterResource(c.pic), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else T(c.name.take(1), 23.sp, Color(0xFF5C6B73), true)
        }
        T(c.name, 16.sp, lines = 1, m = Modifier.weight(1f).padding(start = 9.dp))
        if (c.goes.isEmpty()) Drawn(RIGHT, 16.dp, w = 2.6f) else Drawn(DOWN, 16.dp, w = 2.6f, m = Modifier.graphicsLayer { rotationZ = turn })
        Spacer(Modifier.width(17.dp))
    }
}

private val Plain = listOf(0xFF0A7D6C to 0xFF055A4D, 0xFF2F6FDB to 0xFF1B479A, 0xFFF08A2C to 0xFFD9600B, 0xFF7A3FF2 to 0xFF4A1FB0, 0xFF3D5673 to 0xFF22324A, 0xFFC93A5B to 0xFF94213D)

/** Square tile with round corners: Amazon's own picture, or the name in white on a colour of its own. */
@Composable
private fun Square(g: Go, size: Dp, m: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * .28f)
    if (g.pic != 0) Image(painterResource(g.pic), g.name, m.size(size).clip(shape), contentScale = ContentScale.Crop)
    else {
        val (a, b) = Plain[(g.name.hashCode() and Int.MAX_VALUE) % Plain.size]
        Box(m.size(size).clip(shape).background(Brush.linearGradient(listOf(Color(a), Color(b)))).padding(3.dp), Alignment.Center) { T(g.name, if (size > 55.dp && g.name.length < 8) 15.sp else 8.5.sp, Color.White, true, 3, center = true) }
    }
}
