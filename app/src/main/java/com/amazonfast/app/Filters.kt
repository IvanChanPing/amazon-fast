package com.amazonfast.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// How filters look and move in Amazon's own app: five pictures and videos 7 and 8 of 2026-12-30.
// A tap on a choice only marks it blue. "Show results" loads them all together; opened again, the chosen ones are still blue.

private const val STAR = "M12 1.6L15.2 8.6L22.8 9.4L17.1 14.5L18.7 22L12 18.2L5.3 22L6.9 14.5L1.2 9.4L8.8 8.6Z"
private const val TICK = "M3 12.5L9.5 19L21 4"
private val StarRating = Regex("^(\\d) Stars? & Up$")
private val Spots = mapOf(
    "black" to 0xFF1D1D1F, "brown" to 0xFF7B4A2A, "beige" to 0xFFC8BE96, "white" to 0xFFFFFFFF, "ivory" to 0xFFF6F0DC, "grey" to 0xFF8E9296, "gray" to 0xFF8E9296, "silver" to 0xFFC4C8CC,
    "blue" to 0xFF2D63C8, "navy" to 0xFF1C2B55, "green" to 0xFF3C8B3E, "red" to 0xFFD0232E, "pink" to 0xFFF29BBE, "purple" to 0xFF7B3FA0, "orange" to 0xFFF0822A, "yellow" to 0xFFF7D43A, "gold" to 0xFFCFA64A,
)

/** Round white choice: words, or four stars, or the prime sign, with a round spot of colour in front of a colour. Blue edge when chosen. */
@Composable
private fun Pick(o: Filter, on: Boolean, tap: () -> Unit) {
    val edge by animateColorAsState(if (on) Link else Color(0xFF888C8C), glide(200), label = "edge")
    val ground by animateColorAsState(if (on) Color(0xFFEDF8FF) else Color.White, glide(200), label = "ground")
    Row(
        Modifier.height(32.dp).clickable(role = Role.Button, onClick = tap).background(ground, CircleShape).border(if (on) 2.dp else 1.dp, edge, CircleShape).padding(horizontal = 13.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        val stars = StarRating.find(o.name)?.groupValues?.get(1)?.toInt()
        val spot = Spots[o.name.lowercase()]
        when {
            stars != null -> {
                repeat(stars) { Drawn(STAR, 15.dp, Color(0xFFDE7921), fill = true) }
                T("& Up", 14.5.sp, lines = 1)
            }
            o.name.equals("Prime", true) || o.name.equals("Prime Eligible", true) -> {
                Drawn(TICK, 12.dp, Color(0xFFFF6A00), 4f)
                T("prime", 15.sp, Color(0xFF1A7CFF), true, 1)
            }
            else -> {
                if (spot != null) Box(Modifier.padding(end = 2.dp).size(20.dp).background(Color(spot), CircleShape).border(1.dp, Edge, CircleShape))
                T(o.name, 14.5.sp, lines = 1)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Picks(s: Shop, all: List<Filter>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    all.forEach { o -> key(o.url) { Pick(o, s.isOn(o)) { s.pick(o, all) } } }
}

/** One filter: white panel that unrolls downwards under the row of buttons, over the results, which stay where they are. */
@Composable
internal fun DropPanel(s: Shop) {
    val now = s.filters.firstOrNull { it.name == s.drop }
    val kept = remember { arrayOf<Filter?>(null) } // stays filled while it rolls up
    if (now != null) kept[0] = now
    Shown(now != null, enter = expandVertically(glide(230), Alignment.Top), exit = shrinkVertically(tween(280), Alignment.Top) + fadeOut(tween(110, 170))) { // rolls up in full view, fades only at the very end
        val f = kept[0]
        if (f != null) Column(Modifier.fillMaxWidth().shadow(4.dp).background(Color.White).pointerInput(Unit) { detectTapGestures { } }.animateContentSize(glide(240))) { key(f.name) { Column(Modifier.appear().padding(horizontal = 14.dp, vertical = 12.dp)) { // from one filter to the next the panel glides to its new height
            T(f.name, 15.5.sp, bold = true, m = Modifier.padding(bottom = 10.dp))
            Box(Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState())) { Picks(s, f.options) }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.SpaceBetween) {
                val some = f.options.any { s.isOn(it) }
                Quiet("Clear", some) { s.clear(f.options) }
                Quiet("Show results", some || s.changed, if (!s.changed && some) s.total else "") { s.show() }
            }
        } } }
    }
}

/** Grey and dead until something is chosen; then "Show results" is the yellow button and "Clear" a white one. */
@Composable
private fun Quiet(name: String, on: Boolean, say: String = "", tap: () -> Unit) {
    val ground by animateColorAsState(if (!on) Color(0xFFEFF1F1) else if (name == "Clear") Color.White else Gold, glide(200), label = "ground")
    Box(Modifier.height(34.dp).clickable(on, role = Role.Button, onClick = tap).background(ground, CircleShape).border(1.dp, if (on && name == "Clear") Color(0xFF888C8C) else Color.Transparent, CircleShape).padding(horizontal = 14.dp), Alignment.Center) {
        Soft(say.ifEmpty { name }, at = Alignment.Center) { T(it, 14.sp, if (on) Ink else Grey, lines = 1) }
    }
}

/**
 * All filters: under the wooden bar over the whole page. Left the names, right the choices of the chosen name. The strip with the yellow button
 * stands at the bottom at once; the page slides up from behind it and later down behind it, while the results turn grey.
 */
@Composable
internal fun FilterPage(s: Shop, m: Modifier) {
    val open = s.panelOpen && s.top is Page.Results
    val kept = remember { arrayOf<List<Filter>>(emptyList()) }
    val now = s.panel.ifEmpty { s.filters.filter { it.options.isNotEmpty() }.map { Filter(it.name, "", it.on, listOf(Filter("", "", false, it.options))) } } // without Amazon's list: from the buttons
    if (now.isNotEmpty()) kept[0] = now
    val rows = kept[0]
    var at by rememberSaveable { mutableStateOf("") }
    val row = rows.firstOrNull { it.name == at } ?: rows.firstOrNull()
    Box(m.fillMaxSize()) {
        Shown(open, Modifier.fillMaxSize(), fadeIn(glide(120)), fadeOut(tween(270))) { Box(Modifier.fillMaxSize().background(Color(0x24000000)).pointerInput(Unit) { detectTapGestures { s.closeFilters() } }) }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                Shown(open, Modifier.fillMaxSize(), slideInVertically(glide(300)) { it }, slideOutVertically(tween(270, easing = FastOutLinearInEasing)) { it }) {
                    Column(Modifier.fillMaxSize().background(Color.White)) {
                        Row(Modifier.fillMaxWidth().height(47.dp).padding(start = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            T("Filters", 16.5.sp, bold = true, m = Modifier.weight(1f))
                            Tap("Close", CROSS, 14.dp) { s.closeFilters() }
                        }
                        Hairline()
                        Row(Modifier.fillMaxSize()) {
                            LazyColumn(Modifier.width(120.dp).fillMaxHeight().background(Color(0xFFF5F9FA))) {
                                items(rows) { f -> Name(f.name, f === row, s.isOn(f)) { at = f.name } }
                            }
                            if (row != null) key(row.name) {
                                Column(Modifier.weight(1f).fillMaxHeight().appear().verticalScroll(rememberScrollState()).padding(start = 13.dp, end = 10.dp, top = 15.dp, bottom = 20.dp)) {
                                    T(row.name, 16.sp, bold = true, m = Modifier.padding(bottom = 6.dp))
                                    row.options.forEach { g ->
                                        if (g.name.isNotEmpty()) T(g.name, 13.5.sp, bold = true, m = Modifier.padding(top = 9.dp))
                                        Box(Modifier.padding(start = 3.dp, top = 8.dp)) { Picks(s, g.options) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Shown(open, enter = fadeIn(glide(80)), exit = fadeOut(tween(110, 180))) { // stands until the page is down behind it
                Column(Modifier.fillMaxWidth().background(Color.White).pointerInput(Unit) { detectTapGestures { } }) {
                    Hairline()
                    Box(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 12.dp), Alignment.CenterEnd) {
                        Shown(rows.any { s.isOn(it) }, Modifier.align(Alignment.CenterStart), fadeIn(glide(180)), fadeOut(tween(160))) { Quiet("Clear", true, "Clear all") { s.clear(s.filters + rows) } }
                        Box(Modifier.widthIn(min = 177.dp).height(34.dp).clickable(role = Role.Button) { s.show() }.background(Gold, CircleShape).padding(horizontal = 22.dp), Alignment.Center) {
                            Soft(if (s.changed) "Show results" else s.total.ifEmpty { "Show results" }, at = Alignment.Center) { T(it, 14.sp, lines = 1) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFDDE2E3)))

/** One name in the left column: the open one is white with blue bold words and a blue bar at its left edge; a small blue dot = something in it is chosen. */
@Composable
private fun Name(name: String, open: Boolean, some: Boolean, tap: () -> Unit) {
    val ground by animateColorAsState(if (open) Color.White else Color(0xFFF5F9FA), glide(180), label = "ground")
    val bar by animateColorAsState(if (open) Link else Color.Transparent, glide(180), label = "bar")
    Column(Modifier.fillMaxWidth().clickable(role = Role.Tab, onClick = tap).background(ground).drawBehind { drawRect(bar, Offset.Zero, Size(4.dp.toPx(), size.height)) }) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            T(name, 13.5.sp, if (open) Link else Color(0xFF333A3D), open, 2, Modifier.weight(1f))
            Shown(some, enter = fadeIn(glide(180)), exit = fadeOut(tween(160))) { Box(Modifier.size(6.dp).background(Link, CircleShape)) }
        }
        Hairline()
    }
}
