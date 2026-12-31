package com.amazonfast.app

import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.graphics.Typeface
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.concurrent.thread

private const val THEIRS = "com.amazon.mShop.android.shopping"

/**
 * The look of Amazon's own app: its fonts, its light wooden bar with the round search field, and its bottom bar. Sizes and colours are measured
 * on the pictures of 2026-12-30 (1080 px wide = 360 dp). The fonts are not part of this app: they are read from Amazon's app if it is
 * on the phone; without it everything stays in the phone's own font.
 */
internal object Look {
    var text by mutableStateOf<FontFamily?>(null)
        private set
    var bold by mutableStateOf<FontFamily?>(null)
        private set
    var heavy by mutableStateOf<FontFamily?>(null)
        private set

    fun load(ctx: Context) {
        val keep = ctx.getSharedPreferences("look", Context.MODE_PRIVATE)
        thread(name = "fonts") {
            runCatching {
                val theirs = ctx.packageManager.getResourcesForApplication(THEIRS)
                val known = keep.getString("fonts", null)?.split('\n')?.filter { it.isNotEmpty() }
                val all = known ?: fonts(theirs.assets)
                fun pick(vararg wanted: String): FontFamily? {
                    val name = wanted.firstNotNullOfOrNull { w -> all.filter { Regex(w, RegexOption.IGNORE_CASE).containsMatchIn(it.substringAfterLast('/')) }.minByOrNull { it.length } } ?: return null
                    return FontFamily(Typeface.createFromAsset(theirs.assets, name))
                }
                val slanted = "(?!.*(ital|_it|mono|cond|arab))"
                text = pick("^$slanted.*ember.*(rg|regular)", "^$slanted.*ember.*(lt|light|medium|md)")
                bold = pick("^$slanted.*ember.*(bd|bold)", "^$slanted.*ember.*(he|heavy)")
                heavy = pick("^$slanted.*ember.*(modern|display).*(he|heavy|bd|bold)", "^$slanted.*ember.*(he|heavy)", "^$slanted.*ember.*(bd|bold)")
                if (known == null) {
                    keep.edit().putString("fonts", all.joinToString("\n")).apply()
                    Diag.note("fonts in Amazon's app: ${all.take(40)}")
                }
                Diag.note("fonts used: text ${text != null}, bold ${bold != null}, headings ${heavy != null}")
            }.onFailure {
                keep.edit().remove("fonts").apply() // Amazon's app may have been updated
                Diag.note("fonts: phone's own (${it.javaClass.simpleName})")
            }
        }
    }

    /** Font files in the asset folders, three folders deep; only names without a dot can be folders. */
    private fun fonts(a: AssetManager): List<String> {
        val out = mutableListOf<String>()
        var looked = 0
        fun walk(dir: String, deep: Int) {
            if (looked++ > 400) return
            for (n in a.list(dir) ?: return) {
                val path = if (dir.isEmpty()) n else "$dir/$n"
                if (n.endsWith(".ttf", true) || n.endsWith(".otf", true)) out += path else if (deep < 3 && '.' !in n) walk(path, deep + 1)
            }
        }
        walk("", 0)
        return out
    }
}

// Line drawings in a field of 24 x 24, after Amazon's own icons.
internal const val SEARCH = "M10 3.5a6.5 6.5 0 1 0 .01 0ZM15 15L21 21"
internal const val BACK = "M21 12H4M11 4.5L3.5 12L11 19.5"
internal const val PIN = "M12 21.5C8 16.5 5.5 13.2 5.5 9.8a6.5 6.5 0 0 1 13 0C18.5 13.2 16 16.5 12 21.5ZM9.6 9.8a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0"
internal const val MIC = "M12 3a3.5 3.5 0 0 1 3.5 3.5V11a3.5 3.5 0 0 1 -7 0V6.5A3.5 3.5 0 0 1 12 3ZM5 10.5a7 7 0 0 0 14 0M12 17.5V21"
internal const val HOUSE = "M3 10.5L12 3.5L21 10.5V20L15 21V14.5H9V21L3 20Z"
internal const val PERSON = "M12 3a4.7 4.7 0 1 0 .01 0ZM8 13.5H16C18.5 13.5 19.6 15.5 20 20C15 22 9 22 4 20C4.4 15.5 5.5 13.5 8 13.5Z"
internal const val TROLLEY = "M1 4.5H4.5L9.5 17H19L23 9.5"
internal const val WHEELS = "M9 21a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0ZM16.4 21a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0Z"
internal const val LINES = "M3 5H21M3 12H21M3 19H21"
internal const val SLIDERS = "M2 8H13M19 8H22M2 16H5M11 16H22M13 8a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M5 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0"
internal const val DOWN = "M5 9L12 16L19 9"
internal const val RIGHT = "M9 5L16 12L9 19"
internal const val UP = "M5 15L12 8L19 15"
internal const val CROSS = "M5 5L19 19M19 5L5 19"
internal const val HEART = "M12 20.5C5.2 15.2 2.5 12 2.5 8.4A5 5 0 0 1 12 6A5 5 0 0 1 21.5 8.4C21.5 12 18.8 15.2 12 20.5Z"
internal const val LEAF = "M3 21C4.5 18.5 6 17 8 15.5M6.5 17.5C4 11 8 4.5 20.5 3C21.5 12.5 16 19.5 6.5 17.5ZM8 15.5C10.5 13 12.5 11 15 9"
internal const val CLOCK = "M4.5 7.5A9 9 0 1 1 3 12M3.5 3.5V8.5H8.5M12 7.5V12.5L15.5 14.5"
internal const val CAMERA = "M13.5 4H6.5A3 3 0 0 0 3.5 7V17.5A3 3 0 0 0 6.5 20.5H17.5A3 3 0 0 0 20.5 17.5V11M8.3 12.5a3.7 3.7 0 1 0 7.4 0a3.7 3.7 0 1 0 -7.4 0" // with SPARK in its open corner
internal const val SPARK = "M19.3 1L20.6 4.2L23.8 5.5L20.6 6.8L19.3 10L18 6.8L14.8 5.5L18 4.2Z" // star with four points
internal const val CORNER = "M19 19L6 6M6 15V6H15"

@Composable
internal fun Drawn(d: String, size: Dp = 24.dp, color: Color = Ink, w: Float = 2f, fill: Boolean = false, m: Modifier = Modifier) {
    val p = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(m.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) { drawPath(p, color, style = if (fill) Fill else Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

@Composable
internal fun Tap(name: String, d: String, size: Dp = 22.dp, box: Dp = 44.dp, color: Color = Ink, tap: () -> Unit) {
    Box(Modifier.size(box).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = name }, Alignment.Center) { Drawn(d, size, color) }
}

private val Wood = Color(0xFFEDBC82)
private val Grain = listOf(3f to 0xFFEAB97F, 5f to 0xFFEFC088, 2f to 0xFFEBB77D, 6f to 0xFFEDBA81, 3f to 0xFFF0C18A, 4f to 0xFFEBB87F) // width in dp, colour

/** The light wooden stripes behind the search field. */
internal fun Modifier.wood(there: () -> Float = { 1f }) = drawBehind {
    val on = there()
    if (on == 0f) return@drawBehind
    drawRect(Wood, alpha = on)
    var x = 0f
    var n = 0
    while (x < size.width) {
        val (w, c) = Grain[n++ % Grain.size]
        drawRect(Color(c), Offset(x, 0f), Size(w.dp.toPx(), size.height), alpha = on)
        x += (w + 3f).dp.toPx()
    }
}

/**
 * Behind the search field: wood. On the home page its own coloured top; as soon as that has gone, or the page is moved towards its end, a thin white
 * veil, through which the page still shines. It stays while the page is moved back up, so that nothing runs through the clock and the field.
 */
@Composable
internal fun Modifier.ground(s: Shop): Modifier {
    val oak = animateFloatAsState(if (s.top == Page.Home) 0f else 1f, glide(240), label = "wood")
    val veil = animateFloatAsState(if (s.top == Page.Home && (s.homeDown || s.homeAway)) .87f else 0f, glide(170), label = "veil")
    return wood { oak.value }.drawBehind { if (veil.value > 0f) drawRect(Color.White, alpha = veil.value) }
}

/** The coloured top of the home page itself, under bar and shop buttons; it takes the colour of the big picture and scrolls away with the page. */
@Composable
internal fun Modifier.homeTop(s: Shop): Modifier {
    val on = animateFloatAsState(if (s.tint != null) 1f else 0f, glide(260), label = "home colour there")
    val tint = animateColorAsState(s.tint ?: Wood, glide(300), label = "home colour")
    return wood().drawBehind { drawRect(Brush.verticalGradient(listOf(tint.value, lerp(tint.value, Color.White, .25f))), alpha = on.value) }
}

/** Height of the bar with the search field, status bar included. */
@Composable
internal fun barHigh() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 60.dp

/** Back arrow (not on the four tabs of the bottom bar) and the round white search field: magnifier, text, camera with a star, microphone. It stays in place while pages change under it. */
@Composable
internal fun TopBar(s: Shop) {
    val typing = s.top == Page.Typing
    val words = if (s.top !is Page.Store && s.stack.any { it is Page.Results }) s.label.ifEmpty { s.query } else ""
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 10.dp, top = 9.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Shown(tabOf(s.top) < 0, enter = fadeIn(glide(200)) + expandHorizontally(glide(200)), exit = fadeOut(glide(140)) + shrinkHorizontally(glide(200))) {
            Tap("Back", BACK) { s.back() }
        }
        Row(
            Modifier.padding(start = 6.dp).weight(1f).height(44.dp).clip(CircleShape).background(Color.White).border(1.dp, Color(0xFF6D7F83), CircleShape)
                .then(if (typing) Modifier else Modifier.clickable { s.startTyping() }).padding(start = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Drawn(SEARCH, 20.dp)
            Box(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Soft(typing, Modifier.fillMaxWidth()) { on -> if (on) Field(s) else Soft(words) { T(it.ifEmpty { "Search Amazon" }, 17.sp, if (it.isEmpty()) Grey else Ink, lines = 1) } }
            }
            Soft(typing && s.typed.isNotEmpty(), at = Alignment.CenterEnd) { full -> if (full) Tap("Clear", CROSS, 14.dp) { s.typing("") } else Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp, 44.dp).clickable(role = Role.Button) { s.openLens() }.semantics { contentDescription = "Search with a photo or barcode" }, Alignment.Center) {
                    Drawn(CAMERA, 23.dp)
                    Drawn(SPARK, 23.dp, fill = true)
                }
                Microphone { s.search(it) }
            } }
        }
        Shown(s.top == Page.Home, enter = fadeIn(glide(200)) + expandHorizontally(glide(200)), exit = fadeOut(glide(140)) + shrinkHorizontally(glide(200))) { // white and round, with a pin
            Box(Modifier.padding(start = 8.dp).size(44.dp).clickable(role = Role.Button) {
                s.placeNote = ""
                s.placing = true
            }.semantics { contentDescription = "Choose your location" }.background(Color.White, CircleShape).border(1.dp, Color(0xFF6D7F83), CircleShape), Alignment.Center) { Drawn(PIN, 22.dp) }
        }
    }
}

@Composable
private fun Field(s: Shop) {
    var v by remember { mutableStateOf(TextFieldValue(s.typed, TextRange(s.typed.length))) }
    if (v.text != s.typed) v = TextFieldValue(s.typed, TextRange(s.typed.length)) // changed by the cross or by an arrow in the list
    val here = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { here.requestFocus() }
    if (v.text.isEmpty()) T("Search Amazon", 17.sp, Grey)
    BasicTextField(
        v,
        {
            v = it
            s.typing(it.text)
        },
        Modifier.fillMaxWidth().focusRequester(here).semantics { contentDescription = "Search box" },
        textStyle = TextStyle(Ink, 17.sp, fontFamily = Look.text), singleLine = true, cursorBrush = SolidColor(Teal),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            focus.clearFocus()
            s.search(s.typed)
        }),
    )
}

/** Opens the phone's own "speak now" window. */
@Composable
private fun Microphone(said: (String) -> Unit) {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(said)
    }
    Tap("Speak", MIC) {
        runCatching { ask.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }
            .onFailure { Toast.makeText(ctx, "This phone has no speech input.", Toast.LENGTH_LONG).show() }
    }
}

/** Home, you, cart with the number in it, menu. The black tab at the top edge slides to the one you are in. */
@Composable
internal fun BottomBar(s: Shop) {
    val at = when (s.top) {
        Page.Account -> 1
        Page.InCart -> 2
        Page.Menu -> 3
        else -> if (s.isMine(s.top)) 2 else 0 // Lists, Buy Again and Keep shopping for stand beside the cart
    }
    val x by animateFloatAsState(at.toFloat(), glide(240), label = "tab")
    Row(
        Modifier.fillMaxWidth().background(Color.White).clipToBounds().drawBehind {
            drawRect(Color(0xFFCDD5D7), size = Size(size.width, 1.dp.toPx()))
            val each = size.width / 4
            val r = 4.dp.toPx()
            drawRoundRect(Ink, Offset(each * (x + .5f) - 22.dp.toPx(), -r), Size(44.dp.toPx(), r + 4.7.dp.toPx()), CornerRadius(r))
        }.height(48.dp),
    ) {
        val part = Modifier.weight(1f).fillMaxHeight()
        Tab("Home", part, { s.tab(Page.Home) }) { Drawn(HOUSE, 23.dp) }
        Tab("Account", part, { s.tab(Page.Account) }) { Drawn(PERSON, 23.dp) }
        Tab("Cart", part, { s.tab(Page.InCart) }) {
            Box(contentAlignment = Alignment.TopCenter) {
                Drawn(TROLLEY, 27.dp)
                Drawn(WHEELS, 27.dp, fill = true)
                Rolling(s.count?.toString() ?: "", Modifier.padding(start = 6.dp).offset(y = (-3).dp)) { T(it, 11.sp, bold = true) }
            }
        }
        Tab("Menu", part, { s.tab(Page.Menu) }) { Drawn(LINES, 23.dp) }
    }
}

@Composable
private fun Tab(name: String, m: Modifier, tap: () -> Unit, icon: @Composable () -> Unit) {
    Box(m.clickable(role = Role.Tab, onClick = tap).semantics { contentDescription = name }, Alignment.Center) { icon() }
}
