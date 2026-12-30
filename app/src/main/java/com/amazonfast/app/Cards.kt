package com.amazonfast.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// What product cards share, in results and in stores: the colour dots, which change the card itself, and the white round eye button on the photo,
// which opens the quick look (QuickLook.kt).

private const val EYE = "M1.5 12C5 6.8 8.4 5 12 5C15.6 5 19 6.8 22.5 12C19 17.2 15.6 19 12 19C8.4 19 5 17.2 1.5 12ZM8.7 12a3.3 3.3 0 1 0 6.6 0a3.3 3.3 0 1 0 -6.6 0"

/** A card as it stands now. `item` = what it shows, `wait` = the tapped colour is still on its way, `pick` = a dot was tapped. */
internal class Painted(val item: Item, val wait: Boolean, val failed: Boolean, val pick: (Dot) -> Unit)

/** Another colour is another product at Amazon: ring and name change at once, its photo and price come as soon as its page has been read unseen. */
@Composable
internal fun painted(s: Shop, i: Item): Painted {
    var at by rememberSaveable(i.asin) { mutableStateOf(i.asin) }
    val dot = if (at == i.asin) null else i.dots.firstOrNull { it.asin == at }
    val p = if (dot == null) null else s.products[at]
    val item = when {
        dot == null -> i
        p == null || p.photos.isEmpty() -> i.copy(asin = at, color = dot.name)
        else -> i.copy(
            asin = at, color = dot.name, title = if (p.title.isEmpty() || i.title.contains(p.title, true) || p.title.contains(i.title, true)) i.title else p.title, photo = p.photos[0],
            price = p.price.ifEmpty { if (p.done) "" else i.price }, typical = p.typical, off = if (i.off.isEmpty()) "" else p.savings, delivery = p.delivery.ifEmpty { i.delivery }, badge = "",
        )
    }
    LaunchedEffect(at) { if (at != i.asin) s.peek(at) } // also when the card comes back on screen before its colour had come
    val wait = dot != null && p?.photos.isNullOrEmpty()
    return Painted(item, wait, wait && s.failed(at)) { d ->
        at = d.asin
        if (d.asin != i.asin) s.peek(d.asin)
    }
}

/** A colour as a web page writes it: #B6B0C1 or rgb(182, 176, 193). */
private fun css(c: String): Color? = runCatching {
    if (c.startsWith("#")) Color(android.graphics.Color.parseColor(c)) else Regex("\\d+").findAll(c).map { it.value.toInt() }.toList().let { Color(it[0], it[1], it[2]) }
}.getOrNull()

/** "Color: Grey" and the row of round dots to swipe; the chosen one has a black ring that grows round it. `open` = for dots whose product is not known. */
@Composable
internal fun Colours(c: Painted, open: () -> Unit) {
    val i = c.item
    if (i.color.isNotEmpty()) Row {
        T("Color: ", 14.sp, Grey)
        Soft(i.color) { T(it, 14.sp, bold = true, lines = 1) }
    }
    if (i.dots.isNotEmpty()) Row(Modifier.fillMaxWidth().height(34.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        val known = i.dots.any { it.asin == i.asin }
        i.dots.forEach { d ->
            val on = d.asin.isNotEmpty() && (if (known) d.asin == i.asin else d.on)
            val ring by animateFloatAsState(if (on) 1f else 0f, glide(220), label = "ring")
            Box(
                Modifier.size(31.dp).clickable(role = Role.RadioButton) { if (d.asin.isEmpty()) open() else c.pick(d) }.semantics { contentDescription = d.name }
                    .drawBehind { if (ring > 0f) drawCircle(Ink, 13.dp.toPx() * (.75f + .25f * ring), alpha = ring, style = Stroke(1.6f.dp.toPx())) },
                Alignment.Center,
            ) {
                Box(Modifier.size(20.dp).clip(CircleShape).background(css(d.c) ?: Pale).border(1.dp, Color(0xFF6F7373), CircleShape)) {
                    if (d.photo.isNotEmpty()) Photo(d.photo, Modifier.fillMaxSize(), scale = ContentScale.Crop)
                }
            }
        }
    }
    Shown(c.failed) { T("THIS COLOR DID NOT LOAD. Tap it again.", 12.sp, Red, true) }
}

/** Paler while the new colour is on its way. */
@Composable
internal fun Modifier.waits(on: Boolean): Modifier {
    val a by animateFloatAsState(if (on) .4f else 1f, glide(200), label = "waits")
    return graphicsLayer { alpha = a }
}

/** Words or a price on a card: only a card with colours can change, so only that one pays for the movement. */
@Composable
internal fun OnCard(c: Painted, now: String, body: @Composable (String) -> Unit) = if (c.item.dots.isEmpty()) body(now) else Box(Modifier.waits(c.wait)) { Soft(now) { body(it) } }

/** The photo on a card. When another one comes, it fades in over the old one. */
@Composable
internal fun CardPhoto(url: String, m: Modifier) {
    val last = remember { arrayOf(url) }
    val before = remember(url) { last[0].also { last[0] = url } }
    Photo(url, m, if (before == url) "" else before)
}

/** White round button with an eye, at the lower left of a photo: opens the quick look. */
@Composable
internal fun Eye(s: Shop, i: Item, m: Modifier) {
    Box(m.padding(6.dp).size(35.dp).clickable(role = Role.Button) { s.glance(i) }.shadow(2.dp, CircleShape).background(Color.White).semantics { contentDescription = "Quick look" }, Alignment.Center) {
        Drawn(EYE, 20.dp, w = 1.8f)
    }
}
