package com.amazonfast.app

import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.ext.SdkExtensions
import android.widget.photopicker.EmbeddedPhotoPickerFeatureInfo
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.photopicker.embedded.compose.EmbeddedPhotoPicker
import androidx.photopicker.embedded.compose.rememberEmbeddedPhotoPickerState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// The phone's own photo picker inside a sheet of ours, as in the Claude app. Half the screen high it is only the photos; pulled up,
// the picker's search field and tabs appear. Height, movement, corners, head and accent colour are ours, the rest is the phone's.
// The picker lies on top of everything in our window, so nothing of ours may overlap it: the head stands above it, and the head is higher than the corners.

private const val HALF = .52f // of the screen, when it opens
private val ROUND = 20.dp

/** Two looks to choose from: the wooden bar with Amazon's yellow, or the light blue of Amazon's "a" logo (measured in the picture, light at the top). */
private const val WOOD = false
private val LogoTop = Color(0xFF36C9FA)
private val LogoLow = Color(0xFF2B82F7)
private val Logo = Color(0xFF32AEF9)

/** The photo sheet is open. `got` = the photo that was tapped; `failed` = the picker inside the sheet does not run, so the big one is opened instead. */
class Album(val got: (Uri) -> Unit, val failed: (Throwable) -> Unit) {
    var open by mutableStateOf(true)
    var full by mutableStateOf(false)
    internal var settle by mutableIntStateOf(0) // the finger let go: glide to the nearer stop
}

/** Android 14 with the photo picker of 2024 or newer. Older phones get the separate window. */
internal fun albumFits() = Build.VERSION.SDK_INT >= 34 && SdkExtensions.getExtensionVersion(34) >= 15

@RequiresApi(34)
@RequiresExtension(34, 15)
@Composable
internal fun AlbumSheet(s: Shop, a: Album) {
    val since = remember { SystemClock.uptimeMillis() }
    val picker = rememberEmbeddedPhotoPickerState(
        onUriPermissionGranted = { all ->
            all.firstOrNull()?.let {
                if (a.open) {
                    Diag.note("photo sheet: photo taken after ${SystemClock.uptimeMillis() - since} ms, pulled up ${a.full}")
                    a.open = false
                    a.got(it)
                }
            }
        },
        onUriPermissionRevoked = {},
        onSelectionComplete = { a.open = false },
        onError = {
            if (a.open) {
                Diag.note("photo sheet: FAILED, the big picker opens instead: $it".take(300))
                a.open = false
                a.failed(it)
            } else Diag.note("photo sheet: closed") // the picker calls its own ending an error as well ("a session that has already been closed")
        },
    )
    val look = remember {
        EmbeddedPhotoPickerFeatureInfo.Builder().setMimeTypes(listOf("image/*")).setMaxSelectionLimit(1)
            .setAccentColor((if (WOOD) Gold else Logo).toArgb().toLong() and 0xFFFFFF).setThemeNightMode(Configuration.UI_MODE_NIGHT_NO).build()
    }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val top = WindowInsets.statusBars.getTop(density) + with(density) { 8.dp.toPx() }
        val half = screen * (1f - HALF)
        val y = remember { Animatable(screen) }
        LaunchedEffect(a.open, a.full, a.settle, screen) {
            if (a.open) {
                picker.isExpanded = a.full // this alone brings or takes away the picker's search field and tabs
                y.animateTo(if (a.full) top else half, glide(340))
            } else {
                y.animateTo(screen, tween(240))
                if (s.album === a) s.album = null
            }
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .6f * ((screen - y.value) / (screen - half)).coerceIn(0f, 1f)) }.pointerInput(a) { detectTapGestures { a.open = false } })
        Column( // moved, never made higher or lower: every change of size would go to the picker's own process
            Modifier.offset { IntOffset(0, y.value.roundToInt()) }.fillMaxWidth().height(with(density) { (screen - top).toDp() }).clip(RoundedCornerShape(ROUND, ROUND)).background(Color.White)
                .pointerInput(Unit) { detectTapGestures { } }
                .draggable(
                    rememberDraggableState { by -> if (a.open) scope.launch { y.snapTo((y.value + by).coerceIn(top, screen)) } }, Orientation.Vertical,
                    onDragStopped = { speed ->
                        val to = y.value + speed * .15f
                        if (to > (half + screen) / 2) a.open = false else {
                            a.full = to < (top + half) / 2
                            a.settle++
                        }
                    },
                ),
        ) {
            val ink = if (WOOD) Ink else Color.White
            Box(Modifier.fillMaxWidth().then(if (WOOD) Modifier.ground(s) else Modifier.background(Brush.verticalGradient(listOf(LogoTop, LogoLow)))).height(52.dp)) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(36.dp, 4.dp).background(ink.copy(alpha = if (WOOD) .55f else .85f), CircleShape))
                T("Choose a photo", 17.sp, ink, true, m = Modifier.align(Alignment.Center).padding(top = 6.dp))
                Box(Modifier.align(Alignment.CenterEnd).padding(top = 6.dp)) { Tap("Close", CROSS, 15.dp, color = ink) { a.open = false } }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Shown(picker.surfacePackage == null, enter = fadeIn(glide(120)), exit = fadeOut(tween(500))) { // three in a row like the photos, until the picker has drawn itself over them
                    Column(Modifier.breathe(), Arrangement.spacedBy(2.dp)) {
                        repeat(4) { Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { repeat(3) { Box(Modifier.weight(1f).aspectRatio(1f).background(Wait)) } } }
                    }
                }
                EmbeddedPhotoPicker(state = picker, modifier = Modifier.fillMaxSize(), embeddedPhotoPickerFeatureInfo = look)
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}
