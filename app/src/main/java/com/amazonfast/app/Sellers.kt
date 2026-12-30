package com.amazonfast.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * "Other sellers on Amazon": everybody who sells this product, in the same sheet as the quick look. Each one with condition, price, delivery, who
 * ships it, who sells it with their rating, and an Add to Cart button of its own. Opened from the line under Add to Cart, or from the white button
 * that stands there when Amazon itself does not have it. The list is Amazon's own one, read from its unseen page.
 */
@Composable
internal fun SellerSheet(s: Shop, m: Market) {
    Sheet(m.open, { m.open = false }, { if (s.market === m) s.market = null }) {
        T("Other sellers on Amazon", 19.sp, bold = true, m = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 4.dp))
        if (m.title.isNotEmpty()) T(m.title, 13.sp, Grey, lines = 1, m = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp))
        val list = m.list
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 14.dp)) {
            if (m.note.isNotEmpty()) item("failed") { Box(move().padding(14.dp)) { Failed("OTHER SELLERS FAILED", m.note, { s.offers(m.asin) }) { s.sellers(m.asin) } } }
            if (list == null && m.note.isEmpty()) items(3) { Box(move().breathe().padding(14.dp, 7.dp).fillMaxWidth().height(150.dp).background(Wait, RoundedCornerShape(6.dp))) }
            if (list != null && list.isEmpty()) item("none") { T(m.say.ifEmpty { "Nobody else sells it right now." }, 15.sp, m = move().padding(14.dp)) }
            items(list ?: emptyList(), { it.n }) { o -> Seller(s, m, o, move()) }
            if (m.more) item("more") { Box(move().padding(14.dp)) { WhiteButton("See more sellers") { s.moreSellers() } } }
        }
        Shown(m.added.isNotEmpty()) {
            Column(Modifier.navigationBarsPadding()) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
                Box(Modifier.padding(12.dp, 8.dp)) { YellowButton("Go to cart") { s.openCart() } }
            }
        }
    }
}

/** One seller. The button turns green and says "Added" once Amazon has put it into the cart. */
@Composable
private fun Seller(s: Shop, m: Market, o: Offer, at: Modifier) {
    Column(at.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Edge))
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                T(o.state, 15.sp, bold = true)
                Price(o.price, 26.sp, 13.sp)
                if (o.delivery.isNotEmpty()) T(o.delivery, 14.sp)
                if (o.note.isNotEmpty()) T(o.note, 13.sp, Grey, lines = 4)
                if (o.from.isNotEmpty()) Named("Ships from", o.from)
                if (o.by.isNotEmpty()) Named("Sold by", o.by)
                if (o.rating.isNotEmpty()) Stars(o.rating, "")
                if (o.say.isNotEmpty()) T(o.say, 12.5.sp, Grey)
            }
            if (o.can) {
                val done = m.tag(o) in m.added
                val busy = s.busy == m.tag(o)
                val ground by animateColorAsState(if (done) Color(0xFFD5F0DC) else Gold, glide(220), label = "ground")
                Box(Modifier.width(112.dp).height(38.dp).clickable(s.busy.isEmpty() && !done, role = Role.Button) { s.addOffer(m, o) }.background(ground, CircleShape), Alignment.Center) {
                    AnimatedContent(if (busy) "Adding..." else if (done) "Added" else "Add to Cart", transitionSpec = { fadeIn(glide(200)) togetherWith fadeOut(tween(120)) }, contentAlignment = Alignment.Center, label = "words") { T(it, 14.sp, lines = 1) }
                }
            }
        }
    }
}

@Composable
private fun Named(name: String, who: String) {
    Row {
        T(name, 13.sp, Grey, m = Modifier.width(76.dp))
        T(who, 13.sp, lines = 2)
    }
}
