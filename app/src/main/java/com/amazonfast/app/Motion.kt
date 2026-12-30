package com.amazonfast.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.launch
import kotlin.math.abs

/** All movement in the app. Every one runs for a fixed time on this curve (quick start, soft end); Compose's own defaults are never used. */
internal val Ease = CubicBezierEasing(.2f, 0f, 0f, 1f)
internal fun <T> glide(ms: Int = 260): TweenSpec<T> = tween(ms, easing = Ease)

/** Opens downwards and fades in, closes the same way at an even pace (on the quick-start curve it was gone after two pictures). Its own function, so that it can stand in any row, column or box. */
@Composable
internal fun Shown(
    on: Boolean, m: Modifier = Modifier,
    enter: EnterTransition = fadeIn(glide()) + expandVertically(glide(), Alignment.Top),
    exit: ExitTransition = fadeOut(tween(240)) + shrinkVertically(tween(260), Alignment.Top),
    body: @Composable () -> Unit,
) {
    AnimatedVisibility(on, m, enter, exit) { body() }
}

/** One word, line or small part that changes: the old one fades out, the new one fades in, and the room for it glides to its new size. */
@Composable
internal fun <S> Soft(now: S, m: Modifier = Modifier, at: Alignment = Alignment.TopStart, body: @Composable (S) -> Unit) {
    AnimatedContent(now, m, { (fadeIn(glide(220)) togetherWith fadeOut(tween(130))).using(SizeTransform(false) { _, _ -> glide(240) }) }, at, "soft") { body(it) }
}

/** For the entries of a list: glides to a new place, fades in when it comes and out when it goes. Scrolling does not set it off. */
internal fun LazyItemScope.move() = Modifier.animateItem(glide(240), glide(260), tween(160))

/** The last text that said something, so that a box still says it while it goes away. */
@Composable
internal fun lastOf(now: String): String {
    val kept = remember { arrayOf(now) }
    if (now.isNotEmpty()) kept[0] = now
    return kept[0]
}

private fun String.number() = filter { it.isDigit() }.toLongOrNull() ?: 0

/** A number that rolls up when it grows and down when it shrinks. */
@Composable
internal fun Rolling(s: String, m: Modifier = Modifier, draw: @Composable (String) -> Unit) {
    AnimatedContent(
        s, m,
        transitionSpec = {
            val up = if (targetState.number() >= initialState.number()) 1 else -1
            (slideInVertically(glide(200)) { it * up } + fadeIn(glide(200)) togetherWith slideOutVertically(glide(200)) { -it * up } + fadeOut(glide(140)))
                .using(SizeTransform { _, _ -> glide(200) })
        },
        contentAlignment = Alignment.Center, label = "number",
    ) { draw(it) }
}

/** Fades in what arrives later, in its own place, once. Scrolling away and back does not repeat it. */
@Composable
internal fun Modifier.appear(): Modifier {
    var seen by rememberSaveable { mutableStateOf(false) }
    val a = remember { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(Unit) {
        seen = true
        a.animateTo(1f, glide(200))
    }
    return graphicsLayer { alpha = a.value }
}

/** Grows from nothing to full once, for the bars of the star ratings. */
@Composable
internal fun growOnce(): () -> Float {
    var seen by rememberSaveable { mutableStateOf(false) }
    val a = remember { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(Unit) {
        seen = true
        a.animateTo(1f, glide(600))
    }
    return { a.value }
}

/** Slow breathing of the grey blocks that stand where something is still loading. */
@Composable
internal fun Modifier.breathe(): Modifier {
    val a = rememberInfiniteTransition("waiting").animateFloat(1f, .45f, infiniteRepeatable(tween(700), RepeatMode.Reverse), "waiting")
    return graphicsLayer { alpha = a.value }
}

/** Everything that can be tapped gives way a little under the finger (4 % smaller) and comes back. */
internal object Press : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1
}

private class PressNode(private val from: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val grow = Animatable(1f)

    override fun onAttach() {
        coroutineScope.launch {
            from.interactions.collect { // one after the other, so that a quick tap is seen too
                when (it) {
                    is PressInteraction.Press -> grow.animateTo(.96f, glide(80))
                    is PressInteraction.Release, is PressInteraction.Cancel -> grow.animateTo(1f, glide(180))
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val k = grow.value
        if (k == 1f) drawContent() else scale(k) { this@draw.drawContent() }
    }
}

/**
 * Slides through the page to this item and lets it rest `below` pixels under the top edge. Amazon's app does the same for its Details /
 * Explore / Reviews tabs, but draws only 1 to 3 pictures of it (recording, all 251 frames, 2026-12-30). Very far away: starts two screens before it.
 */
internal suspend fun LazyListState.glideTo(index: Int, below: Int) {
    fun left(): Float { // still to go; exact once the item is on screen, before that estimated from the items there
        val seen = layoutInfo.visibleItemsInfo
        seen.firstOrNull { it.index == index }?.let { return (it.offset - below).toFloat() }
        if (seen.isEmpty()) return 0f
        val step = seen.sumOf { it.size } / seen.size + layoutInfo.mainAxisItemSpacing
        val near = if (index > seen.last().index) seen.last() else seen.first()
        return (near.offset + (index - near.index) * step - below).toFloat()
    }
    val high = layoutInfo.viewportSize.height
    val far = left()
    if (abs(far) > high * 3) scrollToItem(index, if (far > 0) -below - high * 2 else high * 2 - below)
    var past = 0f
    scroll {
        animate(0f, 1f, animationSpec = tween(450, easing = Ease)) { now, _ ->
            scrollBy(left() * if (past >= 1f) 1f else (now - past) / (1f - past))
            past = now
        }
    }
    scrollToItem(index, -below)
}
