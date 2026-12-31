package com.amazonfast.app

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * "Choose your location": small window in the middle, opened by the white round button with the pin beside the search field on the home page. It shows where
 * Amazon delivers to now and takes a ZIP code. Prices and delivery days depend on it; without a choice Amazon guesses the place from the connection.
 * fastPlace() in engine.js asks Amazon with the same two requests as the window on its own page; then the home page and the cart load again.
 */
@Composable
internal fun PlaceWindow(s: Shop) {
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.fillMaxSize().imePadding()) {
        Shown(s.placing, Modifier.fillMaxSize(), fadeIn(glide(180)), fadeOut(glide(180))) { Box(Modifier.fillMaxSize().background(Color(0x80000000)).pointerInput(Unit) { detectTapGestures { s.placing = false } }) }
        Shown(s.placing, Modifier.align(Alignment.Center), fadeIn(glide(200)) + scaleIn(glide(240), .9f), fadeOut(glide(160)) + scaleOut(glide(180), .94f)) {
            var zip by remember { mutableStateOf("") }
            val here = remember { FocusRequester() }
            LaunchedEffect(Unit) { here.requestFocus() }
            Column(Modifier.width(310.dp).shadow(8.dp, shape).clip(shape).background(Color.White)) {
                Row(Modifier.fillMaxWidth().height(54.dp).background(Color(0xFFF0F1F1)).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Choose your location", 16.sp, bold = true, m = Modifier.weight(1f))
                    Tap("Close", CROSS, 14.dp) { s.placing = false }
                }
                Column(Modifier.padding(18.dp), Arrangement.spacedBy(12.dp)) {
                    if (s.place.isNotEmpty()) T("Now delivering to ${s.place}", 15.sp)
                    T("Prices and delivery days depend on the place.", 13.sp, Grey)
                    val go = { if (zip.length == 5) s.deliverTo(zip) }
                    Box(Modifier.fillMaxWidth().height(44.dp).border(1.dp, Color(0xFF888C8C), RoundedCornerShape(6.dp)).padding(horizontal = 12.dp), Alignment.CenterStart) {
                        if (zip.isEmpty()) T("ZIP code", 17.sp, Grey)
                        BasicTextField(
                            zip, { t -> zip = t.filter { it in '0'..'9' }.take(5) },
                            Modifier.fillMaxWidth().focusRequester(here).semantics { contentDescription = "ZIP code" },
                            textStyle = TextStyle(Ink, 17.sp, fontFamily = Look.text), singleLine = true, cursorBrush = SolidColor(Teal),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }),
                        )
                    }
                    Shown(s.placeNote.isNotEmpty()) { T(lastOf(s.placeNote), 14.sp, Red) }
                    YellowButton(if (s.placeBusy) "One moment..." else "Deliver here", zip.length == 5 && !s.placeBusy) { go() }
                }
            }
        }
    }
}
