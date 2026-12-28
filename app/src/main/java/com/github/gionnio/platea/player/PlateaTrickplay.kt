package com.github.gionnio.platea.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.github.gionnio.platea.engine.TrickplayTiles
import com.github.gionnio.platea.ui.theme.PlateaColors
import org.jellyfin.sdk.model.api.TrickplayInfoDto

/** Jellyfin's trickplay thumbnails of the title being played, and the address of each sheet. */
class TrickplaySource(
    val info: TrickplayInfoDto,
    val sheetUrl: (Int) -> String,
)

/** The frame at [positionMs], cut out of its trickplay sheet. */
@Composable
fun TrickplayFrame(
    source: TrickplaySource,
    positionMs: Long,
    width: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val info = source.info
    val tile = TrickplayTiles.at(positionMs, info.interval, info.tileWidth, info.tileHeight, info.thumbnailCount) ?: return
    val context = LocalContext.current
    val url = remember(tile.sheet) { source.sheetUrl(tile.sheet) }
    val request =
        remember(url) {
            ImageRequest
                .Builder(context)
                .data(url)
                .size(coil3.size.Size.ORIGINAL)
                .build()
        }
    val painter = rememberAsyncImagePainter(model = request, contentScale = ContentScale.None)
    val height = width * (info.height.toFloat() / info.width.coerceAtLeast(1))
    val scale = with(LocalDensity.current) { width.toPx() / info.width }
    Box(
        modifier
            .size(width, height)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black)
            .then(if (selected) Modifier.border(BorderStroke(2.5.dp, PlateaColors.Text), RoundedCornerShape(8.dp)) else Modifier),
    ) {
        Canvas(Modifier.size(width, height)) {
            scale(scale, scale, pivot = Offset.Zero) {
                translate(left = -tile.column.toFloat() * info.width, top = -tile.row.toFloat() * info.height) {
                    with(painter) {
                        draw(Size(info.width * info.tileWidth.toFloat(), info.height * info.tileHeight.toFloat()))
                    }
                }
            }
        }
    }
}

/** The frames around [positionMs], the one to jump to larger in the middle: shown while looking for a scene. */
@Composable
fun TrickplayStrip(
    source: TrickplaySource,
    positionMs: Long,
    modifier: Modifier = Modifier,
) {
    val interval = source.info.interval.toLong().coerceAtLeast(1)
    val index = positionMs / interval
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
        modifier = modifier.requiredWidth(1200.dp),
    ) {
        for (i in index - 4..index + 4) {
            val selected = i == index
            val width = if (selected) 212.dp else 118.dp
            key(i) {
                // Past either end: an empty place keeps the chosen frame in the middle
                if (i < 0 || i >= source.info.thumbnailCount) {
                    Spacer(Modifier.width(width))
                } else {
                    TrickplayFrame(source, i * interval, width, Modifier.graphicsLayer { alpha = if (selected) 1f else 0.75f }, selected = selected)
                }
            }
        }
    }
}
