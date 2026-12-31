package com.amazonfast.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONArray

private const val DETAILS = 4 // list places before it: head, photos, price, buy

/**
 * Product page, in the order of Amazon's own app (pictures, 2026-12-31): title, photos with heart and share, colours and sizes, price, delivery, Add to Cart,
 * then Product details, Explore (other products) and Customer reviews, with a bar to slide between them.
 * What the list already knew is shown at once and stays where it is; everything that arrives later goes below it, so nothing jumps.
 */
@Composable
internal fun Detail(s: Shop, page: Page.Detail) {
    val fresh = s.products[page.asin]
    val held = remember { arrayOfNulls<Product>(1) } // another size or colour: the old one stays, paler, until the new one is there
    if (fresh != null) held[0] = fresh
    val p = held[0]
    val from = page.from
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    Smooth("product", list)
    val photos = p?.photos?.ifEmpty { null } ?: listOfNotNull(from?.photo?.ifEmpty { null }?.let(::large))
    val pager = rememberPagerState { photos.size }
    val last = remember { arrayOf(from?.photo ?: "") }
    val before = remember(photos.firstOrNull()) { last[0].also { last[0] = photos.firstOrNull() ?: "" } } // first photo shown until now; the new one fades in over it
    val parts = p?.parts ?: emptyList()
    val rows = p?.related ?: emptyList()
    val said = p?.opinions

    // Parts that open and close. The first blocks grow and shrink with the part; the rest of a long one joins the list once it is open.
    val states = remember { HashMap<String, MutableTransitionState<Boolean>>() }
    fun state(n: Int) = states.getOrPut("$n ${parts[n].id}") { MutableTransitionState(n < 2) }
    val heads = remember(parts) { parts.map { firstBlocks(it.blocks) } }
    fun rest(n: Int) = if (state(n).targetState && state(n).isIdle) parts[n].blocks.size - heads[n] else 0
    val films = p?.films ?: emptyList()
    val explore = DETAILS + (if (parts.isEmpty()) 0 else 1 + parts.indices.sumOf { 1 + rest(it) }) + if (films.isEmpty()) 0 else 1
    val reviews = explore + if (rows.isEmpty()) 0 else 1 + rows.size

    LaunchedEffect(page.asin, fresh?.done) {
        if (fresh?.done != true) return@LaunchedEffect
        snapshotFlow {
            val at = list.layoutInfo
            if (list.firstVisibleItemIndex == 0) 0 else ((at.visibleItemsInfo.lastOrNull()?.index ?: 0) + 1) * 10 / at.totalItemsCount.coerceAtLeast(1) + 1
        }.distinctUntilChanged().collect { if (it > 0) s.seen(page.asin, it / 10f) }
    }
    LaunchedEffect(page.asin) { if (pager.currentPage > 0) pager.scrollToPage(0) }
    val place = remember { Place() }
    val shown = s.zoom?.takeIf { it.from === place }?.at
    LaunchedEffect(shown) { if (shown != null && shown != pager.currentPage) pager.scrollToPage(shown) } // the page follows the photo viewer

    // As in Amazon's app: past the button, scrolling down puts Add to Cart where the bottom bar stands, scrolling up brings the bar back.
    val telling = s.busy == page.asin || s.added == page.asin || s.productNote.isNotEmpty()
    val pill by remember(telling) { derivedStateOf { list.firstVisibleItemIndex >= DETAILS && (telling || !list.lastScrolledBackward) } }
    LaunchedEffect(pill) { s.barAway = pill }

    val bar = with(LocalDensity.current) { 53.dp.roundToPx() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(14.dp, 14.dp, 14.dp, 80.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("head") {
                Column {
                    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            val maker = if (p == null) "" else p.brand.ifEmpty { from?.brand?.ifEmpty { null }?.let { "Brand: $it" } ?: "" }
                            Soft(maker) { if (it.isNotEmpty()) T(it, 14.sp, Link, lines = 1, m = Modifier.clickable(role = Role.Button) { s.brand(it, p?.brandUrl ?: "") }.padding(vertical = 7.dp)) }
                        }
                        Stars(from?.rating?.ifEmpty { null } ?: p?.rating ?: "", from?.reviews?.ifEmpty { null } ?: p?.reviews ?: "", Link)
                    }
                    val whole = p?.title ?: ""
                    val short = from?.title ?: ""
                    Soft(if (short.isEmpty() || (whole.length > short.length && whole.contains(short, true))) whole.ifEmpty { "Loading..." } else short, Modifier.padding(top = 6.dp)) { T(it, 15.sp) } // a list may know only a part of the title
                    if (p != null && p.badge.isNotEmpty()) T(p.badge, 12.sp, Color.White, m = Modifier.appear().padding(top = 6.dp).background(Color(0xFF232F3E), RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
            item("photos") {
                Column {
                    if (photos.isEmpty()) Box(Modifier.breathe().bleed().height(380.dp).background(Wait)) else HorizontalPager(
                        pager, Modifier.bleed().height(380.dp).standsAt(place),
                        flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = glide(280)),
                    ) { n ->
                        photos.getOrNull(n)?.let { url ->
                            val m = Modifier.fillMaxSize().away(place, n) { s.zoom }.clickable(null, null) { if (p != null) s.zoom = Zoom(photos, n, place) } // growing is its answer to the finger
                            if (n == 0) Photo(url, m.flies(page.fly), before) else Photo(url, m)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(48.dp)) { // at most five round dots, the one of now black, the last one small if more follow; at the right heart and share
                        if (photos.size > 1) Row(Modifier.align(Alignment.Center).appear(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                            val start = (pager.currentPage - 2).coerceIn(0, (photos.size - 5).coerceAtLeast(0))
                            repeat(minOf(5, photos.size)) {
                                val n = start + it
                                val color by animateColorAsState(if (n == pager.currentPage) Ink else Color(0xFF949494), glide(220), label = "dot colour")
                                val size by animateDpAsState(if ((it == 4 && n < photos.lastIndex) || (it == 0 && n > 0)) 6.dp else 9.dp, glide(220), label = "dot")
                                Box(Modifier.size(9.dp), Alignment.Center) { Box(Modifier.size(size).background(color, CircleShape)) }
                            }
                        }
                        Row(Modifier.align(Alignment.CenterEnd)) {
                            Tap("Add to a list", HEART, 25.dp, 46.dp) { s.heart(page.asin) }
                            Tap("Share", SHARE, 23.dp, 46.dp) { share(ctx, from?.title ?: p?.title ?: "", "https://www.amazon.com/dp/${page.asin}") }
                        }
                    }
                }
            }
            item("price") {
                val clear by animateFloatAsState(if (p != null && fresh == null) .4f else 1f, glide(200), label = "price")
                val chart = parts.indexOfFirst { it.id == "sizeChart" }
                val toGuide = { // opens the part "Size guide" further down and goes there
                    state(chart).targetState = true
                    scope.launch { list.glideTo(DETAILS + 1 + (0 until chart).sumOf { 1 + rest(it) }, bar) }
                    Unit
                }
                Column(Modifier.bleed()) {
                    Box(Modifier.fillMaxWidth().height(5.dp).background(Color(0xFFF0F2F2)))
                    Shown((p == null || (p.choices.isEmpty() && !p.done)) && (from?.dots?.size ?: 0) > 1) { // the list knew that there are colours: their place, so that the price does not jump down later
                        Column(Modifier.breathe().padding(14.dp), Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(130.dp, 18.dp).background(Wait, RoundedCornerShape(4.dp)))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { repeat(3) { Box(Modifier.size(106.dp, 200.dp).background(Wait, RoundedCornerShape(12.dp))) } }
                        }
                    }
                    if (p != null && p.choices.isNotEmpty()) Column(Modifier.appear().padding(vertical = 14.dp), Arrangement.spacedBy(20.dp)) {
                        p.choices.forEachIndexed { n, c -> Choices(c, page.asin, 14.dp, if (n == p.choices.lastIndex && chart >= 0) toGuide else null) { s.choose(it) } }
                    }
                    Shown(p?.terms?.finder == true) { // grey line over the whole width: Amazon's own questions about your size
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { s.onAmazon(page.asin, "Find your size") }.background(Color(0xFFF0F2F2)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            T("Find your size", 15.sp, bold = true, m = Modifier.weight(1f))
                            Drawn(RIGHT, 16.dp)
                        }
                    }
                    Offered(s, page.asin, p, from, Modifier.graphicsLayer { alpha = clear }.padding(14.dp, 10.dp, 14.dp, 0.dp))
                }
            }
            item("buy") {
                Column(Modifier.padding(vertical = 6.dp)) {
                    Buy(s, page.asin, fresh)
                    val late = p?.terms?.late ?: ""
                    Shown(late.isNotEmpty()) { // blue and round, "Add to Saturday's delivery": that orders at once, so it is pressed on Amazon's own page
                        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(44.dp).clickable(role = Role.Button) { s.onAmazon(page.asin, late) }.background(Color(0xFF0562FF), CircleShape), Alignment.Center) { T(lastOf(late), 15.sp, Color.White, lines = 1) }
                    }
                    Shown(p != null && p.others.isNotEmpty()) { // white line with a thin frame: opens the list of all sellers
                        val shape = RoundedCornerShape(8.dp)
                        Row(Modifier.padding(top = 12.dp).fillMaxWidth().clickable(role = Role.Button) { s.sellers(page.asin) }.border(1.dp, Edge, shape).padding(14.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                                T("Other sellers on Amazon", 15.sp, bold = true)
                                T(lastOf(p?.others ?: ""), 14.sp, Link)
                            }
                            Drawn(RIGHT, 16.dp, Grey)
                        }
                    }
                }
            }
            if (parts.isNotEmpty()) {
                item("details") { Heading("Product details") }
                parts.forEachIndexed { n, part ->
                    val key = "$n ${part.id}"
                    val open = state(n)
                    item("part $key") {
                        Column(Modifier.appear()) {
                            PartHead(part.title, open.targetState) { open.targetState = !open.targetState }
                            AnimatedVisibility(open, enter = expandVertically(glide(300), Alignment.Top) + fadeIn(glide(260)), exit = shrinkVertically(glide(260), Alignment.Top) + fadeOut(glide(200))) {
                                Column(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(8.dp)) { part.blocks.take(heads[n]).forEach { OneBlock(it) } }
                            }
                        }
                    }
                    if (rest(n) > 0) itemsIndexed(part.blocks.drop(heads[n]), { i, _ -> "block $key $i" }, { _, b -> b.k }) { _, b -> OneBlock(b) }
                }
            }
            if (films.isNotEmpty()) item("films") { Films(films) { s.film = it } }
            if (rows.isNotEmpty()) {
                item("explore") { Heading("Explore") }
                itemsIndexed(rows, { n, _ -> "row $n" }) { n, r -> OtherProducts(s, r, "row ${page.n} $n") { i, fly -> s.open(i.asin, i, fly) } }
            }
            if (said != null) {
                item("reviews") { Heading("Customer reviews") }
                opinions(said, p.done, { s.signIn() }) { s.allReviews(page.asin) }
            }
            if (p != null && p.path.isNotEmpty()) item("path") { // the shelves this product stands on, each leads to Amazon's page of it
                Column(Modifier.appear().padding(top = 12.dp), Arrangement.spacedBy(6.dp)) {
                    T("You are here", 15.sp, bold = true)
                    p.path.forEachIndexed { n, w -> T("   ".repeat(n) + (if (n > 0) "›  " else "") + w.name, 14.sp, Link, m = Modifier.clickable(role = Role.Button) { s.follow(w.url, w.name) }.padding(vertical = 5.dp)) }
                }
            }
            if (p?.done != true && s.productNote.isEmpty()) item("waiting") { // where the parts below will stand
                Column(move().breathe().padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
                    listOf(.55f to 24.dp, 1f to 14.dp, .9f to 14.dp, .7f to 14.dp, 1f to 120.dp).forEach { (w, h) -> Box(Modifier.fillMaxWidth(w).height(h).background(Wait, RoundedCornerShape(4.dp))) }
                }
            }
        }

        val past by remember { derivedStateOf { list.firstVisibleItemIndex >= DETAILS - 1 } } // past colours and price, which it would cover
        val here by remember(explore, reviews, said != null) {
            derivedStateOf {
                val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.offset + it.size > bar }?.index ?: 0 // first one below the bar
                when { // the end of the page is the reviews, even if their heading is not at the top
                    said != null && (at >= reviews || !list.canScrollForward) -> "Reviews"
                    at >= explore -> "Explore"
                    at >= DETAILS -> "Details"
                    else -> ""
                }
            }
        }
        Shown(past, Modifier.align(Alignment.TopCenter), slideInVertically(glide(220)) { -it } + fadeIn(glide(160)), slideOutVertically(glide(200)) { -it } + fadeOut(glide(200))) {
            JumpBar(
                here,
                listOfNotNull("Top" to 0, ("Details" to DETAILS).takeIf { parts.isNotEmpty() }, ("Explore" to explore).takeIf { rows.isNotEmpty() }, ("Reviews" to reviews).takeIf { said != null }),
            ) { scope.launch { list.glideTo(it, if (it == 0) 0 else bar) } }
        }
        Shown(pill, Modifier.align(Alignment.BottomCenter), slideInVertically(glide(200)) { it } + fadeIn(glide(140)), slideOutVertically(glide(200)) { it } + fadeOut(glide(200))) {
            Column(Modifier.fillMaxWidth().background(Color.White)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
                Box(Modifier.padding(12.dp, 8.dp)) { Buy(s, page.asin, fresh, false) }
            }
        }
    }
}

/**
 * The part with the price, as on Amazon's page: "Customers usually keep this item." in a green frame with a thick left side, a thin line, the red "Limited time deal",
 * -43% and the price with the blue "365-day low price" beside it, "List Price" struck out with an (i), prime sign, delivery with the day in bold and the time that is left
 * in green, the green leaf "Shorter shipping distance", the place, and how many are left.
 */
@Composable
private fun Offered(s: Shop, asin: String, p: Product?, from: Item?, m: Modifier) = Column(m, Arrangement.spacedBy(8.dp)) {
    val t = p?.terms
    val keep = t?.keep ?: ""
    Shown(keep.isNotEmpty()) {
        val shape = RoundedCornerShape(8.dp)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(shape).border(2.dp, Green, shape)) {
            Box(Modifier.width(14.dp).fillMaxHeight().background(Green))
            T(lastOf(keep), 16.sp, m = Modifier.padding(18.dp, 14.dp))
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
    val deal = t?.deal ?: ""
    Shown(deal.isNotEmpty()) { T(lastOf(deal), 16.sp, Color.White, true, 1, Modifier.background(Red, RoundedCornerShape(4.dp)).padding(9.dp, 5.dp)) }
    Row(Modifier.heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        if (p != null && p.savings.isNotEmpty()) T(p.savings, 30.sp, Red, m = Modifier.padding(end = 10.dp).appear())
        Soft(p?.price?.ifEmpty { null } ?: from?.price ?: "") { Price(it, 36.sp, 16.sp) }
        if (t != null && t.low.isNotEmpty()) T(t.low, 14.sp, Sky, lines = 1, m = Modifier.padding(start = 10.dp).appear().border(1.dp, Sky, CircleShape).padding(11.dp, 5.dp))
    }
    if (p != null && p.typical.isNotEmpty()) Row(Modifier.appear().clickable(t?.why?.isNotEmpty() == true, role = Role.Button) { s.info = Info("", p.terms.why) }, verticalAlignment = Alignment.CenterVertically) {
        BasicText(struck("${t?.before?.ifEmpty { null } ?: "Typical price"}: ${p.typical}"), style = words(14.sp, Grey))
        if (t?.why?.isNotEmpty() == true) Box(Modifier.padding(start = 6.dp).size(15.dp).background(Grey, CircleShape).semantics { contentDescription = "What this price means" }, Alignment.Center) { T("i", 10.sp, Color.White, true) }
    }
    if (t?.prime == true) Box(Modifier.appear()) { Prime(t.fast, 17.sp) }
    val lines = t?.lines?.ifEmpty { null } ?: listOf(listOf((p?.delivery?.ifEmpty { null } ?: from?.delivery ?: "") to ""))
    if (lines[0][0].first.isNotEmpty()) Soft(lines, Modifier.appear()) { all ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { all.forEach { l -> BasicText(said(l), style = words(15.sp)) } }
    }
    val leaf = t?.leaf ?: ""
    Shown(leaf.isNotEmpty()) {
        Row(Modifier.clickable(role = Role.Button) { s.info = Info(leaf, t?.leafSays?.removePrefix(leaf)?.trim() ?: "", true) }.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Drawn(LEAF, 20.dp, Green)
            T(lastOf(leaf), 15.sp)
            Drawn(DOWN, 14.dp)
        }
    }
    if (p != null && s.place.isNotEmpty()) Row(Modifier.appear().clickable(role = Role.Button) { s.placing = true }.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Drawn(PIN, 20.dp)
        T("Deliver to ${s.place}", 15.sp, Link, lines = 1)
    }
    if (p != null && p.availability.isNotEmpty()) Soft(p.availability, Modifier.appear()) { T(it, 18.sp, if (it.startsWith("In Stock")) Green else Red) }
}

private val Sky = Color(0xFF1569E6) // the blue of Amazon's pills about the price

/** One delivery line: the day in bold, the time that is left in green. */
private fun said(line: List<Pair<String, String>>) = buildAnnotatedString {
    line.forEachIndexed { n, (words, how) ->
        val w = if (n == 0) words.trimStart() else words
        when (how) {
            "b" -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(w) }
            "g" -> withStyle(SpanStyle(color = Color(0xFF067D62))) { append(w) }
            else -> append(w)
        }
    }
}

/**
 * Amazon's size guide: at the left the kinds of sizes in bold, beside them the sizes to swipe sideways; IN and CM change the numbers if Amazon has both.
 * The size Amazon recommends (only for people who are signed in) stands in a black frame with "Recommended" above it.
 */
@Composable
private fun SizeTable(b: Block) {
    var cm by rememberSaveable(b.a) { mutableStateOf(false) }
    val rows = remember(b, cm) { JSONArray(if (cm && b.b.isNotEmpty()) b.b else b.a).let { a -> (0 until a.length()).map { r -> a.getJSONArray(r).let { l -> (0 until l.length()).map(l::getString) } } }.filter { it.size > 1 } }
    if (rows.isEmpty()) return
    val best = rows[0].indexOfFirst { it.startsWith("*") }
    val cap = if (best > 0) 26.dp else 0.dp
    val row = rememberScrollState()
    var at by remember { mutableIntStateOf(0) } // where the recommended size stands; the table opens there, with one size before it
    val before = with(LocalDensity.current) { 64.dp.roundToPx() }
    LaunchedEffect(at > 0) { if (at > 0) row.scrollTo((at - before).coerceAtLeast(0)) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (b.b.isNotEmpty()) Row(Modifier.border(1.dp, Color(0xFF888C8C), RoundedCornerShape(8.dp))) {
            listOf("IN" to false, "CM" to true).forEach { (name, on) ->
                val ground by animateColorAsState(if (cm == on) Color(0xFFEDF8FF) else Color.White, glide(200), label = "unit")
                Box(Modifier.size(54.dp, 36.dp).clickable(role = Role.RadioButton) { cm = on }.clip(RoundedCornerShape(8.dp)).background(ground).then(if (cm == on) Modifier.border(2.dp, Link, RoundedCornerShape(8.dp)) else Modifier), Alignment.Center) { T(name, 14.sp, bold = cm == on) }
            }
        }
        Row {
            Column(Modifier.padding(top = cap).width(118.dp)) { rows.forEach { Box(Modifier.height(46.dp), Alignment.CenterStart) { T(it[0], 14.sp, bold = true, lines = 2) } } }
            Box(Modifier.padding(top = cap).size(1.dp, 46.dp * rows.size).background(Edge))
            Row(Modifier.horizontalScroll(row)) {
                for (n in 1 until rows.maxOf { it.size }) {
                    val shape = RoundedCornerShape(10.dp)
                    Column((if (n == best) Modifier.onPlaced { at = it.positionInParent().x.toInt() }.border(2.dp, Ink, shape).clip(shape) else Modifier).width(IntrinsicSize.Max).widthIn(min = 64.dp)) {
                        if (best > 0) Box(Modifier.fillMaxWidth().height(cap).background(if (n == best) Ink else Color.Transparent).padding(horizontal = 10.dp), Alignment.Center) { if (n == best) T("Recommended", 13.sp, Color.White, true, 1) }
                        rows.forEachIndexed { r, l ->
                            Box(Modifier.fillMaxWidth().height(46.dp).drawBehind { if (r < rows.lastIndex) drawRect(Edge, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }.padding(horizontal = 12.dp), Alignment.Center) { T((l.getOrNull(n) ?: "").removePrefix("*"), 15.sp, lines = 1) }
                        }
                    }
                }
            }
        }
    }
}

/** How many blocks open and close together with their part: about one screen and a half of them. */
private fun firstBlocks(all: List<Block>): Int {
    var high = 0
    all.forEachIndexed { n, b ->
        if (high > 1000) return n
        high += if (b.k == "img") 300 else maxOf(b.a.length / 45, b.b.length / 26) * 19 + 28
    }
    return all.size
}

/**
 * The yellow Add to Cart button, or what stands in its place: "Pre-order now" for things that are not out yet, a grey box if Amazon does not have it, a
 * pale button if a size is wanted first, and the red box only if something failed. Under the price, at the bottom once that one is out of sight, and in
 * the quick look.
 */
@Composable
internal fun Buy(s: Shop, asin: String, p: Product?, choose: Boolean = true) {
    val open = p?.choices?.firstOrNull { c -> c.options.size > 1 && c.now.isEmpty() && c.options.none { it.on } }?.name ?: ""
    val kind = when {
        s.busy == asin -> "button"
        s.productNote.isNotEmpty() -> "failed"
        p != null && p.done && !p.canAdd -> if (p.early) "early" else if (p.offers.isNotEmpty()) "offers" else if (p.gone) "gone" else if (open.isNotEmpty()) "choose" else "none"
        s.added == asin -> "added"
        else -> "button"
    }
    AnimatedContent(
        kind, Modifier.fillMaxWidth(),
        transitionSpec = { (fadeIn(glide(220)) togetherWith fadeOut(glide(140))).using(SizeTransform(false) { _, _ -> glide(260) }) }, label = "buy",
    ) { k ->
        when (k) {
            "failed" -> Failed("PRODUCT FAILED", lastOf(s.productNote), { s.productFallback(asin) }) { s.again(asin) }
            "early" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                YellowButton("Pre-order now") { s.preorder(asin) }
                T("Opens Amazon's own page, where you place the order.", 12.5f.sp, Grey, m = Modifier.fillMaxWidth(), center = true)
            }
            "offers" -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                WhiteButton(lastOf(p?.offers ?: "")) { s.sellers(asin) }
                T("Amazon does not sell it itself. Tap to compare the sellers.", 12.5f.sp, Grey, m = Modifier.fillMaxWidth(), center = true)
            }
            "gone" -> Column(Modifier.fillMaxWidth().background(Color(0xFFF0F2F2), RoundedCornerShape(8.dp)).padding(14.dp), Arrangement.spacedBy(6.dp)) {
                T("Not available right now", 16.sp, bold = true)
                T("Another size or color may be.", 13.5f.sp, Grey)
                T("Look again", 14.sp, Link, m = Modifier.clickable(role = Role.Button) { s.again(asin) }.padding(vertical = 5.dp))
            }
            "choose" -> YellowButton("Choose a ${lastOf(open).lowercase()} first", false) { }
            "none" -> Failed("NO ADD TO CART", "Amazon's page has no Add to Cart button for this one.", { s.productFallback(asin) }) { s.again(asin) }
            "added" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(s.addedNote, 15.sp, if (s.addedNote.startsWith("Amazon")) Red else Green, true, m = Modifier.fillMaxWidth(), center = true)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WhiteButton("Add another", Modifier.weight(1f)) { s.add(asin) }
                    YellowButton("Go to cart", m = Modifier.weight(1f)) { s.openCart() }
                }
            }
            else -> {
                val adding = s.busy == asin
                val many = (s.amounts[asin] ?: 1).coerceAtMost(p?.most ?: 1)
                Column {
                    Shown(choose && p?.canAdd == true && p.most > 1) { Amount(many, p?.most ?: 1, !adding) { s.amounts[asin] = it } }
                    YellowButton(if (adding) "Adding..." else if (p == null || !p.canAdd) "Loading..." else if (p.early) "Pre-order: Add to Cart" else if (many > 1) "Add $many to Cart" else "Add to Cart", !adding && p?.canAdd == true) { s.add(asin, many) }
                }
            }
        }
    }
}

/** "Quantity: 1" with an arrow, a white field over the whole width as in Amazon's app. A tap unrolls the numbers under it in one row to swipe; choosing one rolls them up again. */
@Composable
private fun Amount(now: Int, most: Int, on: Boolean, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, glide(260), label = "arrow")
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(50.dp).clickable(on, role = Role.Button) { open = !open }.background(Color.White, shape).border(1.dp, Color(0xFF888C8C), shape).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            T("Quantity:", 16.sp)
            Rolling(now.toString(), Modifier.weight(1f)) { T(it, 16.sp) }
            Drawn(RIGHT, 16.dp, Grey, 2.6f, m = Modifier.graphicsLayer { rotationZ = turn })
        }
        Shown(open && on) {
            LazyRow(Modifier.padding(top = 8.dp), rememberLazyListState((now - 3).coerceAtLeast(0)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(most) { n ->
                    val mine = n + 1 == now
                    val wide by animateDpAsState(if (mine) 2.dp else 1.dp, glide(200), label = "frame")
                    val color by animateColorAsState(if (mine) Link else Edge, glide(200), label = "frame colour")
                    Box(
                        Modifier.widthIn(min = 46.dp).height(44.dp).clickable(role = Role.RadioButton) {
                            pick(n + 1)
                            open = false
                        }.border(wide, color, shape).padding(horizontal = 8.dp),
                        Alignment.Center,
                    ) { T("${n + 1}", 16.sp, bold = mine) }
                }
            }
        }
    }
}

/** White bar at the top once you are past the photos: Top, Details, Explore, Reviews; the thick orange line slides to the one you are in (picture of
 *  2026-12-30 1:59: Top is a narrow grey-green cell with a small arrow over its word). */
@Composable
private fun JumpBar(now: String, places: List<Pair<String, Int>>, go: (Int) -> Unit) {
    val at = places.indexOfFirst { it.first == now }
    val x by animateFloatAsState(at.coerceAtLeast(0).toFloat(), glide(260), label = "line")
    val there by animateFloatAsState(if (at >= 0) 1f else 0f, glide(200), label = "line there")
    Column(Modifier.fillMaxWidth().shadow(3.dp).background(Color.White)) {
        Row(Modifier.fillMaxWidth().height(52.dp).drawBehind {
            val top = 96.dp.toPx()
            val each = (size.width - top) / (places.size - 1).coerceAtLeast(1)
            val high = 4.dp.toPx()
            drawRect(Orange, Offset(top + each * (x - 1), size.height - high), Size(each, high), alpha = there)
        }) {
            places.forEach { (name, to) ->
                val on = name == now
                val color by animateColorAsState(if (on) Orange else Ink, glide(200), label = "name")
                if (name == "Top") Column(Modifier.width(96.dp).fillMaxHeight().clickable(role = Role.Button) { go(to) }.background(Color(0xFFF5F7F4)), Arrangement.Center, Alignment.CenterHorizontally) {
                    Drawn(UP, 15.dp, Color(0xFF565959), 3f)
                    T(name, 13.sp)
                } else Box(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button) { go(to) }, Alignment.Center) { T(name, 16.sp, color, on, 1) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
    }
}

private val Orange = Color(0xFFE65D17)

@Composable
private fun Heading(name: String) {
    Column(Modifier.appear().padding(top = 14.dp)) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(Hair))
        T(name, 21.sp, bold = true, m = Modifier.padding(top = 14.dp))
    }
}

/** Name of a part with an arrow at the right; a tap opens or closes it and the arrow turns over. */
@Composable
private fun PartHead(name: String, open: Boolean, tap: () -> Unit) {
    val turn by animateFloatAsState(if (open) -180f else 0f, glide(260), label = "arrow")
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tap).padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
            T(name, 20.sp, bold = true, m = Modifier.weight(1f))
            Drawn(DOWN, 18.dp, m = Modifier.graphicsLayer { rotationZ = turn })
        }
    }
}

@Composable
private fun OneBlock(b: Block) {
    when (b.k) {
        "h" -> T(b.a, 15.sp, bold = true, m = Modifier.padding(top = 4.dp))
        "li" -> Row {
            T("•  ", 14.sp)
            T(b.a, 14.sp)
        }
        "row" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                T(b.a, 14.sp, bold = true, m = Modifier.weight(.42f))
                T(b.b, 14.sp, m = Modifier.weight(.58f))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Hair))
        }
        "table" -> SizeTable(b)
        "img" -> Photo(b.a, Modifier.fillMaxWidth().heightIn(min = 160.dp), scale = ContentScale.FillWidth)
        else -> T(b.a, 14.sp)
    }
}

/** Videos about the product: first picture with a white triangle, length and title; a tap plays it full screen in our own player. */
@Composable
private fun Films(all: List<Film>, play: (Film) -> Unit) {
    Column(Modifier.appear().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
        T("Videos", 17.sp, bold = true)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(all, { it.url }) { f ->
                Column(Modifier.width(200.dp).clickable(role = Role.Button) { play(f) }, Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(200.dp, 113.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
                        Photo(f.photo, Modifier.fillMaxSize(), scale = ContentScale.Crop)
                        Box(Modifier.align(Alignment.Center).size(44.dp).background(Color(0x99000000), CircleShape), Alignment.Center) { Drawn("M8 5L19 12L8 19Z", 24.dp, Color.White, fill = true) }
                        if (f.long.isNotEmpty()) T(f.long, 12.sp, Color.White, m = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp))
                    }
                    T(f.title, 13.sp, lines = 2)
                }
            }
        }
    }
}

/** One row of other products to swipe through: photo, title, stars, price. "Sponsored" stays written where Amazon writes it. */
@Composable
internal fun OtherProducts(s: Shop, r: Others, name: String, tap: (Item, String) -> Unit) {
    Column(Modifier.appear().padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(r.title, 17.sp, bold = true, m = Modifier.weight(1f, false))
            if (r.ad) T("Sponsored", 12.sp, Grey, m = Modifier.padding(start = 8.dp))
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(r.items, { it.asin }) { i ->
                val fly = "$name ${i.asin}"
                Column(Modifier.width(150.dp).clickable { tap(i, fly) }, Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(150.dp).background(Pale, RoundedCornerShape(6.dp)).padding(6.dp)) {
                        Ahead(i.photo)
                        Photo(i.photo, Modifier.fillMaxSize().flies(fly))
                        Eye(s, i, Modifier.align(Alignment.BottomStart).offset((-6).dp, 6.dp))
                    }
                    T(i.title, 13.sp, Link, lines = 3)
                    Stars(i.rating, "")
                    Price(i.price, 19.sp, 11.sp)
                }
            }
        }
    }
}

/** One review as in Amazon's app: name, stars + orange "Verified Purchase", bold title, date, photos to swipe, text cut after 8 lines with "Read more". */
@Composable
private fun OneReview(r: Review) {
    var whole by remember { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    Column(Modifier.appear().padding(top = 6.dp), Arrangement.spacedBy(4.dp)) {
        T(r.name, 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Stars(r.stars, "")
            if (r.verified) T("Verified Purchase", 12.sp, Color(0xFFC45500), true, m = Modifier.padding(start = 8.dp))
        }
        if (r.title.isNotEmpty()) T(r.title, 15.sp, bold = true)
        if (r.date.isNotEmpty()) T(r.date, 13.sp, Grey)
        if (r.photos.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(r.photos) { Photo(it, Modifier.size(110.dp).clip(RoundedCornerShape(6.dp)), scale = ContentScale.Crop) }
        }
        BasicText(
            r.body, Modifier.animateContentSize(if (whole) glide() else snap()), words(14.sp), { if (!whole) cut = it.hasVisualOverflow },
            TextOverflow.Ellipsis, maxLines = if (whole) Int.MAX_VALUE else 8,
        )
        if (cut && !whole) T("Read more", 14.sp, Teal, m = Modifier.clickable(role = Role.Button) { whole = true }.padding(vertical = 8.dp))
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(1.dp).background(Edge))
    }
}

private fun LazyListScope.opinions(o: Opinions, done: Boolean, signIn: () -> Unit, all: () -> Unit) {
    item("rating") {
        val grown = growOnce()
        Column(Modifier.appear(), Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = all), verticalAlignment = Alignment.CenterVertically) {
                Stars(o.rating, "")
                T("  ${o.rating} out of 5", 16.sp, m = Modifier.weight(1f))
                Drawn(RIGHT, 16.dp, Grey)
            }
            if (o.total.isNotEmpty()) T("${o.total} global ratings", 14.sp, Grey)
            o.bars.forEach { (stars, part) -> // one line per star: name, orange bar that grows once, share
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("$stars star", 13.sp, Link, m = Modifier.width(48.dp))
                    Box(Modifier.weight(1f).height(18.dp).clip(RoundedCornerShape(4.dp)).background(Hair).drawBehind {
                        drawRoundRect(StarOn, size = Size(size.width * part / 100f * grown(), size.height), cornerRadius = CornerRadius(4.dp.toPx()))
                    })
                    T("$part%", 13.sp, Link, m = Modifier.width(44.dp).padding(start = 8.dp))
                }
            }
        }
    }
    if (o.say.isNotEmpty()) item("say") {
        Column(Modifier.appear(), Arrangement.spacedBy(6.dp)) {
            T("Customers say", 17.sp, bold = true)
            T(o.say, 14.sp)
            T("Written by Amazon's AI from the text of customer reviews", 12.sp, Grey)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(o.topics) { t ->
                    val good = t.mood == "Positive"
                    T("${t.name.replaceFirstChar { it.uppercase() }} (${t.count})", 13.sp, if (good) Green else Grey, m = Modifier.border(1.dp, Edge, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
    }
    items(o.list) { OneReview(it) }
    item("all reviews") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (o.signIn && o.list.isEmpty()) {
                T("Amazon shows the single reviews only to people who are signed in.", 14.sp)
                YellowButton("Sign in to see customer reviews", tap = signIn)
            } else {
                if (o.list.isEmpty() && done) T("No single reviews were found on Amazon's page.", 13.sp, Grey)
                WhiteButton("All reviews on Amazon's own page", tap = all)
            }
        }
    }
}
