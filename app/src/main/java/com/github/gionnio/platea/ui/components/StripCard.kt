package com.github.gionnio.platea.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.ui.theme.PlateaType
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/** What a [StripCard] shows; empty parts are simply left out. */
data class StripCardContent(
    val title: String,
    /** Picture of the narrow card; null: the wide one, cropped. */
    val tallUrl: String?,
    val wideUrl: String?,
    val logoUrl: String? = null,
    val kicker: String? = null,
    val headline: String? = null,
    val meta: String? = null,
    val overview: String? = null,
    val progress: Float? = null,
    val played: Boolean = false,
    /** Number in the corner (new episodes). */
    val badge: String? = null,
    /** Title and second line on the narrow card (episodes). */
    val caption: Pair<String, String?>? = null,
    /** Second line of the label under the card while its row is at rest; null: no label. */
    val label: String? = null,
    /** Shown with a play icon when the card starts playback; null: it opens a page, which needs no label. */
    val action: String? = null,
)

private val Shape = RoundedCornerShape(12.dp)

/** One card of a [Strip]: a poster that opens into a wide picture with logo, details and plot. */
@Composable
fun StripCard(
    content: StripCardContent,
    /** Only the cards near the cursor carry the wide picture and the texts. */
    near: Boolean,
    focused: Boolean,
    wideness: () -> Float,
    wideWidth: Dp,
    height: Dp,
    active: () -> Float = { 1f },
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().clip(Shape).background(PlateaColors.Placeholder)) {
            if (content.tallUrl != null) {
                AsyncImage(sized(content.tallUrl, 174.dp, height), contentDescription = content.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (content.wideUrl != null && (near || content.tallUrl == null)) {
                AsyncImage(
                    sized(content.wideUrl, wideWidth, height),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (content.tallUrl != null) Modifier.graphicsLayer { alpha = (wideness() * 1.6f).coerceAtMost(1f) } else Modifier),
                )
            }
            content.caption?.let { (title, sub) ->
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to PlateaColors.Ground.copy(alpha = 0.92f))))
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .graphicsLayer { alpha = (1f - wideness() * 2.5f).coerceIn(0f, 1f) }
                        .padding(start = 11.dp, end = 8.dp, bottom = 11.dp),
                ) {
                    Text(title, style = PlateaType.CardTitle.copy(fontWeight = FontWeight.Bold, lineHeight = 14.sp), color = PlateaColors.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    sub?.let { Text(it, style = PlateaType.CardSub, color = PlateaColors.TextSecondary, maxLines = 1, modifier = Modifier.padding(top = 2.dp)) }
                }
            }
            if (near) WideText(content, wideness)
            Corner(content)
            content.progress?.let { p ->
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.4f)),
                ) {
                    Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(PlateaColors.Gold))
                }
            }
        }
        if (focused) Box(Modifier.fillMaxSize().border(BorderStroke(2.5.dp, PlateaColors.Text), Shape))
        if (content.label != null) {
            Column(Modifier.below(6.dp).graphicsLayer { alpha = (1f - active() * 2f).coerceIn(0f, 1f) }) {
                Text(content.title, style = PlateaType.CardTitle, color = PlateaColors.TextCard, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(content.label, style = PlateaType.CardSub, color = PlateaColors.TextMeta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
        }
    }
}

@Composable
private fun BoxScope.WideText(
    content: StripCardContent,
    wideness: () -> Float,
) {
    // Texts come in during the second half of the opening, when there is room for them
    val fade = Modifier.graphicsLayer { alpha = ((wideness() - 0.5f) * 2f).coerceIn(0f, 1f) }
    Box(fade.fillMaxSize().background(Brush.horizontalGradient(0f to PlateaColors.Ground.copy(alpha = 0.94f), 0.4f to PlateaColors.Ground.copy(alpha = 0.78f), 0.85f to Color.Transparent)))
    Column(
        fade
            .align(Alignment.BottomStart)
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .padding(start = 18.dp, bottom = if (content.progress != null) 22.dp else 15.dp)
            .width(328.dp),
    ) {
        content.kicker?.let { Text(it, style = PlateaType.CardSub.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), color = PlateaColors.Gold, modifier = Modifier.padding(bottom = 7.dp)) }
        if (content.caption == null) {
            LogoOrTitle(content.logoUrl, content.title, maxWidth = 180.dp, height = 58.dp, modifier = Modifier.padding(bottom = 4.dp))
        } else {
            Text(content.title, style = PlateaType.RowTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.ExtraBold), color = PlateaColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        content.headline?.let { Text(it, style = PlateaType.Meta.copy(fontWeight = FontWeight.Bold), color = PlateaColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
        content.meta?.let { Text(withMarks(it), style = PlateaType.Meta, color = PlateaColors.TextCard, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
        content.overview?.let {
            Text(it, style = PlateaType.Body.copy(fontSize = 11.sp, lineHeight = 15.5.sp), color = PlateaColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
        }
    }
    content.action?.let {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier =
                fade
                    .align(Alignment.BottomEnd)
                    .padding(end = 13.dp, bottom = if (content.progress != null) 22.dp else 13.dp)
                    .clip(CircleShape)
                    .background(PlateaColors.Ground.copy(alpha = 0.8f))
                    .padding(start = 8.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = PlateaColors.Text, modifier = Modifier.size(13.dp))
            Text(it, style = PlateaType.CardSub.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = PlateaColors.Text, maxLines = 1)
        }
    }
}

@Composable
private fun BoxScope.Corner(content: StripCardContent) {
    val place = Modifier.align(Alignment.TopEnd).padding(7.dp)
    when {
        content.played ->
            Box(place.size(18.dp).clip(CircleShape).background(PlateaColors.Ground.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = PlateaColors.Text, modifier = Modifier.size(11.dp))
            }
        content.badge != null ->
            Text(
                content.badge,
                style = PlateaType.Badge.copy(fontWeight = FontWeight.ExtraBold),
                color = PlateaColors.Ground,
                modifier = place.clip(RoundedCornerShape(5.dp)).background(PlateaColors.Gold).padding(horizontal = 6.dp, vertical = 2.dp),
            )
    }
}

/** The title's logo, or its name when there is none. */
@Composable
fun LogoOrTitle(
    logoUrl: String?,
    title: String,
    maxWidth: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 22.sp,
) {
    var failed by remember(logoUrl) { mutableStateOf(logoUrl == null) }
    if (failed) {
        Text(
            title,
            style = PlateaType.HeroTitle.copy(fontSize = fontSize, lineHeight = fontSize * 1.12f),
            color = PlateaColors.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    } else {
        AsyncImage(
            model = logoUrl,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            onError = { failed = true },
            modifier = modifier.widthIn(max = maxWidth).heightIn(max = height).height(height),
        )
    }
}

/** An image request with a fixed size: cards change width while they move and must not reload or stay blurred. */
@Composable
internal fun sized(
    url: String,
    width: Dp,
    height: Dp,
): ImageRequest {
    val context = LocalContext.current
    val density = LocalDensity.current
    return remember(url, width, height) {
        with(density) {
            ImageRequest
                .Builder(context)
                .data(url)
                .size(width.roundToPx(), height.roundToPx())
                .scale(Scale.FILL)
                .precision(Precision.INEXACT)
                .build()
        }
    }
}

/** Star and check marks in gold, the rest as is. */
fun withMarks(text: String): AnnotatedString =
    buildAnnotatedString {
        text.forEach { c -> if (c == '★' || c == '✓') withStyle(SpanStyle(color = PlateaColors.Gold)) { append(c) } else append(c) }
    }

/** Current minute, for "ends at" texts. */
@Composable
fun currentMinute(): LocalTime {
    val now by produceState(LocalTime.now()) {
        while (true) {
            value = LocalTime.now()
            delay(((60 - value.second) * 1000L).coerceAtLeast(1000L))
        }
    }
    return now
}

private val HourMinute = DateTimeFormatter.ofPattern("HH:mm")

fun endTime(
    now: LocalTime,
    minutes: Int,
): String = now.plusMinutes(minutes.toLong()).format(HourMinute)

/** Draws the content right below its parent box, without taking space in it. */
private fun Modifier.below(gap: Dp) =
    layout { measurable, constraints ->
        val placeable = measurable.measure(Constraints(maxWidth = constraints.maxWidth))
        layout(placeable.width, 0) { placeable.place(0, constraints.maxHeight + gap.roundToPx()) }
    }
