package com.amazonfast.app

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val CHECK = "M4 12.5L9.5 18L20 6"
private val Orange = Color(0xFFC45500)

/**
 * The cart, laid out as in Amazon's app: the tabs Cart, Lists, Buy Again on wood under the search field, subtotal, the yellow checkout button that stays at
 * the top while the list moves, the gift tick, a card per product, what was saved for later, and rows of other products.
 * Everything comes from Amazon's own cart page (cart() in engine.js); a part that Amazon leaves out is not drawn. Every button presses Amazon's own one.
 * Amazon's app draws the tabs itself too, and each of them opens a page of the website.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InCart(s: Shop) {
    val c = s.cart
    val full = c != null && c.items.isNotEmpty()
    val list = rememberLazyListState()
    Smooth("cart", list)
    val end by remember { derivedStateOf { list.layoutInfo.let { at -> if ((at.visibleItemsInfo.lastOrNull()?.index ?: 0) >= at.totalItemsCount - 3) at.totalItemsCount else 0 } } } // near the end: how many there are, so that it asks again when more have come
    LaunchedEffect(end, c?.more?.size) { if (end > 0 && c != null) s.cartSeen() }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 16.dp)) {
        item("tabs") { CartTabs(s, "Cart") }
        if (full) items(c.notes, key = { "note $it" }) { Box(move().padding(start = 12.dp, end = 12.dp, top = 12.dp)) { Notice(it) { s.cartFallback() } } }
        item("sum") {
            Column(Modifier.animateItem(glide(220), glide(280), glide(160)).padding(start = 12.dp, end = 12.dp, top = 14.dp), Arrangement.spacedBy(10.dp)) {
                Soft(if (full) "full" else if (c != null) "empty" else if (s.cartNote.isEmpty()) "waiting" else "", Modifier.fillMaxWidth()) { state ->
                    when (state) {
                        "waiting" -> Column(Modifier.breathe(), Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(190.dp, 26.dp).background(Wait, RoundedCornerShape(4.dp)))
                            Box(Modifier.fillMaxWidth().height(44.dp).background(Wait, CircleShape))
                            repeat(2) { Box(Modifier.fillMaxWidth().height(190.dp).background(Wait, RoundedCornerShape(6.dp))) }
                        }
                        "empty" -> T("Your cart is empty.", 20.sp, bold = true)
                        "full" -> if (c != null) Column {
                            T("Shopping Cart", 25.sp, bold = true)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T("Subtotal ", 21.sp)
                                Rolling(c.subtotal) { Price(it, 23.sp, 13.sp, true) }
                                T("Fees & taxes calculated at checkout", 12.5.sp, Grey, lines = 2, m = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
                val why = lastOf(s.cartNote)
                Shown(s.cartNote.isNotEmpty()) { Failed("CART FAILED", why, { s.cartFallback() }) { s.loadCart() } }
                Shown(s.signedIn == false) { WhiteButton("Sign in to see your own cart") { s.signIn() } }
            }
        }
        if (full) stickyHeader("checkout") { // stays at the top edge; white behind it, so that nothing shines through
            Box(Modifier.animateItem(glide(220), glide(280), glide(160)).fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp)) {
                val n = c.buying ?: s.count ?: c.items.size
                YellowButton("Proceed to checkout ($n ${if (n == 1) "item" else "items"})", c.checkout && n > 0 && s.busy.isEmpty()) { s.checkout() }
            }
        }
        if (full && c.hint.isNotEmpty()) item("hint") { T(c.hint, 14.sp, Green, m = move().padding(horizontal = 12.dp).padding(bottom = 8.dp)) }
        if (full && c.buying != null) item("aside") { T(if (c.buying == 0) "Tick a product to check out." else "Products without a tick move to \"Saved for later\" when you check out.", 14.sp, Grey, m = move().padding(horizontal = 12.dp).padding(bottom = 8.dp)) }
        if (full && c.gift != null) item("gift") {
            Row(move().fillMaxWidth().clickable(role = Role.Checkbox) { s.gift() }.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Tick(c.gift, s.busy == GIFT)
                T("Send as a gift. Include custom message", 15.sp)
            }
        }
        if (full && (c.select.isNotEmpty() || c.sorts.isNotEmpty())) item("choose") { Box(move()) { SelectRow(s, c) } }
        val heads = c?.groups.orEmpty().associateBy { it.id }
        val shown = HashSet<String>() // every heading once, whatever the order of the products
        c?.items.orEmpty().forEach { i ->
            heads[i.group]?.let { g -> if (shown.add(g.id)) item("group ${g.id}") { GroupHead(s, g, move()) } }
            item(i.id) { CartLine(s, i, false, Modifier.animateItem(glide(220), glide(280), glide(200))) }
        }
        if (c != null && c.saved.isNotEmpty()) {
            item("saved head") { T("Saved for later (${c.saved.size})", 20.sp, bold = true, m = move().padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 4.dp)) }
            items(c.saved, key = { "saved ${it.id}" }) { i -> CartLine(s, i, true, Modifier.animateItem(glide(220), glide(280), glide(200))) }
        }
        items(c?.more ?: emptyList(), key = { "more ${it.title}" }) { r ->
            Box(move().padding(horizontal = 12.dp).padding(top = 18.dp)) { OtherProducts(s, r, "cart row ${r.title}") { i, fly -> s.open(i.asin, i, fly) } }
        }
    }
    SortWindow(s, c?.sorts.orEmpty())
    }
}

/** Cart, Lists, Buy Again, Keep shopping for on the wooden ground right under the search field, with a black line under the open one. They can be swiped and move away with the list. */
@Composable
internal fun CartTabs(s: Shop, now: String) {
    val row = rememberScrollState(if (now == "Cart" || now == "Lists") 0 else Int.MAX_VALUE) // the open one is in sight
    Row(Modifier.fillMaxWidth().wood().horizontalScroll(row)) {
        listOf("Cart" to "", "Lists" to "/hz/wishlist/ls", "Buy Again" to "/gp/buyagain", "Keep shopping for" to "/mh/").forEach { (name, path) ->
            Column(Modifier.clickable(name != now, role = Role.Tab) { s.cartTab(name, path) }.width(IntrinsicSize.Max).padding(horizontal = 18.dp)) {
                T(name, 16.sp, lines = 1, m = Modifier.padding(top = 9.dp, bottom = 6.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (name == now) Ink else Color.Transparent))
                Spacer(Modifier.height(9.dp))
            }
        }
    }
}

/** White box with a blue edge, thick at the left: something Amazon wants to say about the cart. A tap opens Amazon's own cart page, where it is explained. */
@Composable
private fun Notice(words: String, tap: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(role = Role.Button, onClick = tap).clip(shape).background(Color.White).border(2.dp, Link, shape), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(12.dp).fillMaxHeight().background(Link))
        T(words, 16.sp, bold = true, m = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp))
        Drawn(RIGHT, 16.dp, m = Modifier.padding(end = 14.dp))
    }
}

/** "Select all" in blue, the box "Sort: Recently added" with an arrow, a round share button. What Amazon does not offer is left out. */
@Composable
private fun SelectRow(s: Shop, c: Cart) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (c.select.isNotEmpty()) Box((if (s.busy == "all") Modifier.breathe() else Modifier).height(44.dp).clickable(role = Role.Button) { s.selectAll() }, Alignment.CenterStart) { Soft(if (c.select == "all") "Select all" else "Deselect all") { T(it, 16.sp, Link, lines = 1) } }
        }
        if (c.sorts.isNotEmpty()) Row(Modifier.widthIn(max = 180.dp).clickable(role = Role.Button) { s.sorting = true }.border(1.dp, Color(0xFF888C8C), shape).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            T("Sort: ${c.sorts.firstOrNull { it.on }?.name ?: ""}", 15.sp, lines = 2, m = Modifier.weight(1f, false))
            Drawn(DOWN, 14.dp, w = 3f)
        }
        Round("Share all", SHARE) { share(ctx, "My cart", c.items.joinToString("\n") { "https://www.amazon.com/dp/${it.asin}" }) }
    }
}

/** The small window "Sort" in the middle: grey head with a cross, one line for each way; the chosen one pale blue with a blue edge, thick at the left. */
@Composable
private fun SortWindow(s: Shop, all: List<Filter>) {
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.fillMaxSize()) {
        Shown(s.sorting, Modifier.fillMaxSize(), fadeIn(glide(180)), fadeOut(glide(180))) { Box(Modifier.fillMaxSize().background(Color(0x80000000)).pointerInput(Unit) { detectTapGestures { s.sorting = false } }) }
        Shown(s.sorting, Modifier.align(Alignment.Center), fadeIn(glide(200)) + scaleIn(glide(240), .9f), fadeOut(glide(160)) + scaleOut(glide(180), .94f)) {
            Column(Modifier.width(230.dp).shadow(8.dp, shape).clip(shape).background(Color.White)) {
                Row(Modifier.fillMaxWidth().height(54.dp).background(Color(0xFFF0F1F1)).padding(start = 22.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Sort", 16.sp, bold = true, m = Modifier.weight(1f))
                    Tap("Close", CROSS, 14.dp) { s.sorting = false }
                }
                all.forEach { o ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
                    Row(Modifier.fillMaxWidth().height(48.dp).clickable(role = Role.RadioButton) { s.sort(o.name) }.background(if (o.on) Color(0xFFEDF8FF) else Color.White).then(if (o.on) Modifier.border(1.dp, Link) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(4.dp).fillMaxHeight().background(if (o.on) Link else Color.Transparent))
                        T(o.name, 16.sp, lines = 1, m = Modifier.padding(horizontal = 14.dp))
                    }
                }
            }
        }
    }
}

/** Heading between the products, "Electronics & Media ... 10 items", with a tick box for all products under it. */
@Composable
private fun GroupHead(s: Shop, g: CartGroup, m: Modifier) {
    Row(m.fillMaxWidth().then(if (g.on == null) Modifier else Modifier.clickable(role = Role.Checkbox) { s.group(g.id) }).padding(horizontal = 12.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (g.on != null) Tick(g.on, s.busy == g.id)
        T(g.name, 21.sp, bold = true, lines = 2, m = Modifier.weight(1f))
        if (g.count.isNotEmpty()) T(g.count, 15.sp, Grey, lines = 1)
    }
}

/** White circle with a dark grey edge, 32 dp, for share. */
@Composable
private fun Round(name: String, icon: String, tap: () -> Unit) {
    Box(Modifier.size(40.dp).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = name }, Alignment.Center) {
        Box(Modifier.size(33.dp).background(Color.White, CircleShape).border(1.dp, Color(0xFF888C8C), CircleShape), Alignment.Center) { Drawn(icon, 16.dp) }
    }
}

/** Amazon's photos have a white ground. Laid over the grey card like a slide, the white disappears. */
private fun Modifier.slide() = drawWithContent {
    drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { blendMode = BlendMode.Multiply })
    drawContent()
    drawContext.canvas.restore()
}

/** Square tick box, 22 dp: blue with a white tick when on, white with a grey edge when off. It breathes while Amazon has not answered yet. */
@Composable
private fun Tick(on: Boolean, busy: Boolean, m: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Box((if (busy) m.breathe() else m).size(22.dp).background(if (on) Link else Color.White, shape).border(1.dp, if (on) Link else Color(0xFF888C8C), shape), Alignment.Center) { if (on) Drawn(CHECK, 16.dp, Color.White, 3f) }
}

/** One product: photo on grey at the left (with a tick box in its corner if Amazon has one), all lines at the right, buttons under both. */
@Composable
private fun CartLine(s: Shop, i: CartItem, saved: Boolean, m: Modifier) {
    val fly = "cart ${i.id}"
    val ctx = LocalContext.current
    val open = { s.open(i.asin, Item(i.asin, i.title, i.price, "", "", "", "", "", i.photo, false), fly) }
    Column(m.padding(horizontal = 12.dp, vertical = 5.dp).fillMaxWidth().background(Pale, RoundedCornerShape(8.dp)).padding(8.dp), Arrangement.spacedBy(10.dp)) {
        Row {
            Box(Modifier.size(128.dp)) {
                Photo(i.photo, Modifier.fillMaxSize().clickable(onClick = open).padding(4.dp).slide().flies(fly))
                if (i.tick != null) Box(
                    Modifier.size(44.dp).clickable(role = Role.Checkbox) { s.change(i, "tick") }.semantics { contentDescription = "Buy this one now"; stateDescription = if (i.tick) "on" else "off" }.padding(4.dp),
                ) { Tick(i.tick, s.busy == i.id) }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp), Arrangement.spacedBy(3.dp)) {
                T(i.title, 15.sp, lines = 2, m = Modifier.clickable(onClick = open))
                if (i.by.isNotEmpty()) T(i.by, 13.sp, Grey, lines = 1)
                i.facts.forEach { Fact(it) }
                if (i.deal.isNotEmpty()) T(i.deal, 13.sp, Red, bold = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (i.off.isNotEmpty()) T(i.off, 16.sp, Color.White, lines = 1, m = Modifier.background(Red, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
                    Price(i.price, 22.sp, 12.sp, true)
                }
                if (i.was.isNotEmpty()) BasicText(struck(i.was), style = words(13.sp, Grey))
                if (i.unit.isNotEmpty()) T(i.unit, 13.sp, Grey)
                if (i.prime) Prime()
                if (i.delivery.isNotEmpty()) BasicText(strong(i.delivery, i.day), style = words(13.sp))
                if (i.returns.isNotEmpty()) T(i.returns, 13.sp, Link)
                if (i.stock.isNotEmpty()) T(i.stock, 13.sp, if (i.few) Red else Green)
                i.options.forEach { T(it, 13.sp, Grey) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (saved) Small("Move to cart") { s.change(i, "back") } else Row(Modifier.background(Color.White, CircleShape).border(3.dp, Gold, CircleShape), verticalAlignment = Alignment.CenterVertically) {
                Step("-", if (i.quantity == "1") "Delete" else "One less") { s.change(i, "less") }
                Box(if (s.busy == i.id) Modifier.breathe() else Modifier) { Rolling(i.quantity, Modifier.widthIn(min = 28.dp)) { T(it, 16.sp, bold = true, center = true) } }
                Step("+", "One more") { s.change(i, "more") }
            }
            Small("Delete") { s.change(i, if (saved) "drop" else "delete") }
            if (i.save) Small("Save") { s.change(i, "save") }
            Round("Share", SHARE) { share(ctx, i.title, "https://www.amazon.com/dp/${i.asin}") }
        }
    }
}

/** A line such as "10K+ bought in past month"; "#1 Best Seller in ..." has its first words in white on an orange box. */
@Composable
private fun Fact(line: String) {
    val first = Regex("^#\\d+ (Best Seller|New Release)").find(line)?.value ?: ""
    if (first.isEmpty()) T(line, 13.sp) else Row(verticalAlignment = Alignment.CenterVertically) {
        T(first, 13.sp, Color.White, lines = 1, m = Modifier.background(Orange, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
        T(line.removePrefix(first).trim(), 13.sp, Grey, lines = 1, m = Modifier.padding(start = 6.dp))
    }
}

/** Amazon's prime sign: orange tick, "prime" in blue, and behind it "Two-Day" if Amazon says so. */
@Composable
internal fun Prime(after: String = "", size: TextUnit = 15.sp) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    Drawn(CHECK, 12.dp, Color(0xFFFF6A00), 4f)
    T("prime", size, Color(0xFF1A7CFF), true, 1)
    if (after.isNotEmpty()) T(after, size, bold = true, lines = 1, m = Modifier.padding(start = 4.dp))
}

/** "Typical price: $23.98" with the number struck through. */
internal fun struck(line: String): AnnotatedString = buildAnnotatedString {
    val at = line.indexOf('$').coerceAtLeast(0)
    append(line.take(at))
    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(line.drop(at)) }
}

/** The day of the delivery in bold inside its sentence. */
private fun strong(line: String, part: String): AnnotatedString = buildAnnotatedString {
    append(line)
    val at = if (part.isEmpty()) -1 else line.indexOf(part)
    if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), at, at + part.length)
}

/** Small white, fully round button with a dark grey edge: Delete, Save, Move to cart. */
@Composable
private fun Small(name: String, tap: () -> Unit) {
    Box(Modifier.height(40.dp).clickable(role = Role.Button, onClick = tap), Alignment.Center) {
        Box(Modifier.height(33.dp).background(Color.White, CircleShape).border(1.dp, Color(0xFF888C8C), CircleShape).padding(horizontal = 13.dp), Alignment.Center) { T(name, 14.sp, lines = 1) }
    }
}

@Composable
private fun Step(sign: String, name: String, tap: () -> Unit) {
    Box(Modifier.size(42.dp, 40.dp).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = name }, Alignment.Center) { T(sign, 20.sp) }
}
