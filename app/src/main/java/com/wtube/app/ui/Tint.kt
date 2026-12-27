package com.wtube.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A deep, muted version of the thumbnail's main colour. The watch page and the mini player take
 * it, so whatever colour is on screen comes from the video being played.
 */
@Composable
fun rememberTint(url: String): Color {
    val context = LocalContext.current
    val tint by produceState(Panel, url) { value = tintOf(context, url) ?: Panel }
    return tint
}

private suspend fun tintOf(context: Context, url: String): Color? {
    if (url.isEmpty()) return null
    val request = ImageRequest.Builder(context).data(url).size(64).allowHardware(false).build()
    val image = SingletonImageLoader.get(context).execute(request).image ?: return null
    return withContext(Dispatchers.Default) {
        val small = Bitmap.createScaledBitmap(image.toBitmap(), 32, 18, false)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        muted(pixels)
    }
}

/** Vivid pixels count for more, so a colourful subject beats a grey backdrop. */
private fun muted(pixels: IntArray): Color {
    val hsv = FloatArray(3)
    var red = 0f
    var green = 0f
    var blue = 0f
    var total = 0f
    for (pixel in pixels) {
        android.graphics.Color.colorToHSV(pixel, hsv)
        val weight = hsv[1] * hsv[2] + 0.02f
        red += android.graphics.Color.red(pixel) * weight
        green += android.graphics.Color.green(pixel) * weight
        blue += android.graphics.Color.blue(pixel) * weight
        total += weight
    }
    android.graphics.Color.RGBToHSV((red / total).toInt(), (green / total).toInt(), (blue / total).toInt(), hsv)
    hsv[1] = min(hsv[1], 0.55f)
    // Always dark enough for white text.
    hsv[2] = 0.16f
    return Color(android.graphics.Color.HSVToColor(hsv))
}
