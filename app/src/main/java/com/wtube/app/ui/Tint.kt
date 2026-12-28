package com.wtube.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Size
import coil3.toBitmap
import coil3.transform.Transformation
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SOFT_WIDTH = 64
private const val SOFT_HEIGHT = 36
private const val SOFT_RADIUS = 3

/**
 * A deep, muted version of the thumbnail's main colour. The watch page and the mini player take
 * it, so whatever colour is on screen comes from the video being played.
 */
@Composable
fun rememberTint(url: String, brightness: Float = 0.16f): Color {
    val context = LocalContext.current
    val tint by produceState(Panel, url, brightness) { value = tintOf(context, url, brightness) ?: Panel }
    return tint
}

/** The picture blurred wide, to sit behind other things. */
@Composable
fun SoftImage(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .size(SOFT_WIDTH, SOFT_HEIGHT)
            .allowHardware(false)
            .transformations(SoftBlur)
            .build()
    }
    AsyncImage(request, null, modifier, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
}

/**
 * A blur that works on every Android version: the picture is shrunk to a few dozen points, those
 * are averaged, and drawing it large again does the rest.
 */
private object SoftBlur : Transformation() {
    override val cacheKey = "wtube.soft"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = SOFT_WIDTH
        val h = SOFT_HEIGHT
        var pixels = IntArray(w * h)
        Bitmap.createScaledBitmap(input, w, h, true).getPixels(pixels, 0, w, 0, 0, w, h)
        // Three passes of a box blur come close to a Gaussian one.
        repeat(3) { pixels = averaged(pixels, w, h) }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun averaged(source: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(source.size)
        for (y in 0 until h) for (x in 0 until w) {
            var red = 0
            var green = 0
            var blue = 0
            var count = 0
            for (dy in -SOFT_RADIUS..SOFT_RADIUS) for (dx in -SOFT_RADIUS..SOFT_RADIUS) {
                val pixel = source[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                red += android.graphics.Color.red(pixel)
                green += android.graphics.Color.green(pixel)
                blue += android.graphics.Color.blue(pixel)
                count++
            }
            out[y * w + x] = android.graphics.Color.rgb(red / count, green / count, blue / count)
        }
        return out
    }
}

private suspend fun tintOf(context: Context, url: String, brightness: Float): Color? {
    if (url.isEmpty()) return null
    val request = ImageRequest.Builder(context).data(url).size(64).allowHardware(false).build()
    val image = SingletonImageLoader.get(context).execute(request).image ?: return null
    return withContext(Dispatchers.Default) {
        val small = Bitmap.createScaledBitmap(image.toBitmap(), 32, 18, false)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        muted(pixels, brightness)
    }
}

/** Vivid pixels count for more, so a colourful subject beats a grey backdrop. */
private fun muted(pixels: IntArray, brightness: Float): Color {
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
    hsv[2] = brightness
    return Color(android.graphics.Color.HSVToColor(hsv))
}
