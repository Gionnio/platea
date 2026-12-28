package com.github.gionnio.platea.ui.components

import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.util.PlateaDispatchers
import kotlin.math.pow
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val cache = LruCache<String, Color>(200)

/** Page background tinted with the average colour of the selected title's picture, kept dark. */
@Composable
fun Ambient(imageUrl: String?) {
    val context = LocalContext.current
    var target by remember { mutableStateOf(imageUrl?.let { cache.get(it) } ?: PlateaColors.Ground) }
    LaunchedEffect(imageUrl) {
        if (imageUrl == null) return@LaunchedEffect
        cache.get(imageUrl)?.let {
            target = it
            return@LaunchedEffect
        }
        // Not while the cursor is running along a row
        delay(200)
        val color =
            withContext(PlateaDispatchers.IO) {
                val request = ImageRequest.Builder(context).data(imageUrl).size(48).allowHardware(false).build()
                (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.let { ambientColor(it.image.toBitmap()) }
            }
        if (color != null) {
            cache.put(imageUrl, color)
            target = color
        }
    }
    val color by animateColorAsState(target, tween(500), label = "ambient")
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.radialGradient(0f to color, 0.8f to PlateaColors.Ground, center = Offset(size.width * 0.75f, 0f), radius = size.width))
        },
    )
}

private fun ambientColor(bitmap: android.graphics.Bitmap): Color {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var r = 0L
    var g = 0L
    var b = 0L
    pixels.forEach {
        r += (it shr 16) and 0xFF
        g += (it shr 8) and 0xFF
        b += it and 0xFF
    }
    val top = maxOf(r, g, b, 1L).toDouble()

    fun channel(v: Long) = (78 * (v / top).pow(1.5)).toInt()
    return Color(channel(r), channel(g), channel(b))
}
