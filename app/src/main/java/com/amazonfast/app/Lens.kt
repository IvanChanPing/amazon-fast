package com.amazonfast.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.io.File

// Searching with a picture, after Amazon's own "lens ai" page (picture of 2026-12-30). The picture goes to Amazon's own photo search on its
// website (/stylesnap, engine.js fastPhoto). It answers with places in the picture and product numbers; our normal results page then shows those
// products. Tried for real on 2026-12-30: boots gave boots, a charger gave chargers. The names Amazon gives the things are often wrong ("bag" for
// a charger), so they are not shown. No permission is needed: the phone's own picture chooser, camera and Google's barcode window do that part.

private const val SEND = "M13 3.5H6.5A3 3 0 0 0 3.5 6.5V17.5A3 3 0 0 0 6.5 20.5H17.5A3 3 0 0 0 20.5 17.5V13M3.5 17L9 11L16 20.5M13 17L16.5 13.5L20.5 17M18.5 10V2.5M15.5 5.5L18.5 2.5L21.5 5.5"
private const val BARS = "M3 8V5.5A2.5 2.5 0 0 1 5.5 3H8M16 3H18.5A2.5 2.5 0 0 1 21 5.5V8M21 16V18.5A2.5 2.5 0 0 1 18.5 21H16M8 21H5.5A2.5 2.5 0 0 1 3 18.5V16M8 8.5V15.5M12 8.5V15.5M16 8.5V15.5"
private const val HELP = "M12 2.5a9.5 9.5 0 1 0 .01 0ZM9.3 9.5A2.8 2.8 0 1 1 13 12.1C12.2 12.5 12 13 12 14M12 17.2V17.4"

/** Not bigger than 1000 in either direction and the right way up. */
private fun small(ctx: Context, uri: Uri): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val most = maxOf(info.size.width, info.size.height)
        if (most > 1000) d.setTargetSize((info.size.width * 1000 / most).coerceAtLeast(1), (info.size.height * 1000 / most).coerceAtLeast(1))
    }
    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = (maxOf(o.outWidth, o.outHeight) / 1000).coerceAtLeast(1) })
}

@Composable
internal fun LensPage(s: Shop) {
    val ctx = LocalContext.current
    val file = remember { File(ctx.cacheDir, "photos/look.jpg").also { it.parentFile?.mkdirs() } }
    val shot = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.photos", file) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) s.look { small(ctx, u) } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) s.look { small(ctx, shot) } }
    fun start(what: String, go: () -> Unit) {
        runCatching(go).onFailure {
            Diag.note("photo search: $what did not open: $it".take(200))
            Toast.makeText(ctx, "The $what did not open..", Toast.LENGTH_LONG).show()
        }
    }
    Column(Modifier.fillMaxSize().evening().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().padding(top = 26.dp)) {
            Row(Modifier.align(Alignment.Center)) {
                T("lens ", 25.sp, Color.White)
                T("ai", 25.sp, Color.White, true)
                Drawn(SPARK, 13.dp, Color.White, fill = true)
            }
            Box(Modifier.align(Alignment.CenterEnd)) { Tap("How it works", HELP, 21.dp, color = Color.White) { s.page("Photo search", "/visual-search/help/stylesnap") } }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp), Alignment.Center) {
            Soft(s.seen, Modifier.fillMaxSize(), Alignment.Center) { photo -> if (photo == null) Example() else Seen(s, photo) }
        }
        val why = lastOf(s.lensNote)
        Soft(
            when {
                s.lensNote.isNotEmpty() -> "failed"
                s.seen == null -> "Find it with an image"
                s.lensBusy -> "Looking at your photo..."
                else -> "Tap what you are looking for"
            },
            Modifier.fillMaxWidth(), Alignment.Center,
        ) { say ->
            if (say != "failed") T(say, 25.sp, Color.White, true, center = true, m = Modifier.fillMaxWidth())
            else Column(Modifier.fillMaxWidth().background(Red, RoundedCornerShape(8.dp)).padding(14.dp), Arrangement.spacedBy(8.dp)) {
                T("PHOTO SEARCH FAILED", 19.sp, Color.White, true)
                T(why, 15.sp, Color.White)
                Box(Modifier.fillMaxWidth().height(42.dp).clickable(role = Role.Button) { s.lookAgain() }.background(Color.White, CircleShape), Alignment.Center) { T("Try again", 15.sp, Red, true) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 46.dp), Arrangement.SpaceEvenly) {
            Door("Photo", SEND) {
                val window = { start("picture chooser") { choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
                if (albumFits()) s.album = Album({ u ->
                    val photo = lazy { small(ctx, u) } // read once: the sheet is gone by the time of a second try
                    s.look { photo.value }
                }) { window() } else window()
            }
            Door("Camera", SEARCH) { start("camera app") { camera.launch(shot) } }
            Door("Barcode", BARS) {
                start("barcode scanner") {
                    val kinds = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8).build()
                    GmsBarcodeScanning.getClient(ctx, kinds).startScan()
                        .addOnSuccessListener { b -> b.rawValue?.let { s.barcode(it) } }
                        .addOnFailureListener { s.noBarcode(it) }
                }
            }
        }
    }
}

/** Black at the top, dark blue to violet at the bottom, a red shine at the left and a pale one in the lower left corner. */
private fun Modifier.evening() = drawBehind {
    drawRect(Brush.verticalGradient(0f to Color.Black, .42f to Color(0xFF02020C), .68f to Color(0xFF0B0A45), 1f to Color(0xFF3D2FB8)))
    drawRect(Brush.radialGradient(listOf(Color(0x99750A55), Color.Transparent), Offset(0f, size.height * .78f), size.width * .62f))
    drawRect(Brush.radialGradient(listOf(Color(0xB3A79BD0), Color.Transparent), Offset(size.width * .04f, size.height), size.width * .5f))
}

/** White round button with its word under it. */
@Composable
private fun Door(name: String, icon: String, tap: () -> Unit) {
    Column(Modifier.clickable(role = Role.Button, onClick = tap), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(38.dp).background(Color.White, CircleShape), Alignment.Center) { Drawn(icon, 19.dp) }
        T(name, 13.sp, Color.White, m = Modifier.padding(top = 5.dp))
    }
}

/** Amazon's example: plant in a yellow pot, the found pot as a small card at the left edge; the card floats a little. */
@Composable
private fun Example() {
    val up by rememberInfiniteTransition("example").animateFloat(-1f, 1f, infiniteRepeatable(tween(1900, easing = Ease), RepeatMode.Reverse), "example")
    BoxWithConstraints(Modifier.widthIn(max = 260.dp).fillMaxHeight(), Alignment.Center) {
        val w = minOf(maxWidth, maxHeight * (604f / 671f))
        Box(Modifier.size(w, w * (671f / 604f))) {
            Image(painterResource(R.drawable.lens_example), null, Modifier.fillMaxSize().clip(RoundedCornerShape(w * .09f)), contentScale = ContentScale.Crop)
            Image(
                painterResource(R.drawable.lens_found), null,
                Modifier.offset(x = w * (-34f / 604f), y = w * (183f / 604f)).size(w * (184f / 604f), w * (196f / 604f)).graphicsLayer { translationY = up * 3.dp.toPx() }.clip(RoundedCornerShape(w * .03f)),
            )
        }
    }
}

/** The person's own picture. While Amazon looks: a light line runs over it. Then white corner marks and a breathing dot on every thing it found. */
@Composable
private fun Seen(s: Shop, photo: ImageBitmap) {
    val t = rememberInfiniteTransition("photo")
    val line by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = Ease), RepeatMode.Reverse), "line")
    val dot by t.animateFloat(.75f, 1.15f, infiniteRepeatable(tween(800, easing = Ease), RepeatMode.Reverse), "dot")
    val found = s.found
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val ratio = photo.width / photo.height.toFloat()
        val w = minOf(maxWidth, maxHeight * ratio)
        Box(Modifier.appear().size(w, w / ratio).clip(RoundedCornerShape(20.dp))) {
            Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Canvas(
                Modifier.fillMaxSize().pointerInput(found) {
                    detectTapGestures { p ->
                        val at = Offset(p.x / size.width, p.y / size.height)
                        found?.filter { it.box.contains(at) }?.minByOrNull { it.box.width * it.box.height }?.let { s.choose(it) } // the smallest thing under the finger
                    }
                },
            ) {
                if (s.lensBusy) {
                    drawRect(Color(0x33000000))
                    val y = size.height * line
                    val half = 34.dp.toPx()
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x66FFFFFF), Color.Transparent), y - half, y + half), Offset(0f, y - half), Size(size.width, half * 2))
                    drawLine(Color.White, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                }
                found?.forEach { f ->
                    val r = Rect(f.box.left * size.width, f.box.top * size.height, f.box.right * size.width, f.box.bottom * size.height)
                    corners(r)
                    drawCircle(Color(0x55FFFFFF), 9.dp.toPx() * dot, r.center)
                    drawCircle(Color.White, 9.dp.toPx() * dot, r.center, style = Stroke(2.5.dp.toPx()))
                }
            }
        }
    }
}

private fun DrawScope.corners(r: Rect) {
    val l = minOf(20.dp.toPx(), r.width / 3, r.height / 3)
    val b = 3.dp.toPx()
    fun two(x: Float, y: Float, dx: Float, dy: Float) {
        drawLine(Color.White, Offset(x, y), Offset(x + dx, y), b, StrokeCap.Round)
        drawLine(Color.White, Offset(x, y), Offset(x, y + dy), b, StrokeCap.Round)
    }
    two(r.left + b, r.top + b, l, l)
    two(r.right - b, r.top + b, -l, l)
    two(r.left + b, r.bottom - b, l, -l)
    two(r.right - b, r.bottom - b, -l, -l)
}
