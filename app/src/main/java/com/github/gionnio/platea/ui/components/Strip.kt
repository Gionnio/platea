package com.github.gionnio.platea.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/** Card sizes of a [Strip]: every card is [width] wide, the selected one [wide]. */
data class StripSize(
    val width: Dp,
    val wide: Dp,
    val height: Dp,
)

/** Follows [target] with one float: everything that moves in a strip (or in a stack of rows) is computed from it. */
@Composable
fun animatedPosition(target: Int): State<Float> {
    val position = remember { Animatable(target.toFloat()) }
    LaunchedEffect(target) {
        val distance = target - position.value
        // Far jumps (another season, back to the start) only show their last stretch
        if (abs(distance) > 3f) position.snapTo(target - sign(distance) * 2f)
        position.animateTo(target.toFloat(), spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow))
    }
    return position.asState()
}

/**
 * A row of cards whose selected one is always at the left margin and wider than the others. The cards are not
 * focusable: the owner holds the cursor and handles the keys ([stripKeys]), so the selection survives leaving
 * the page and the whole movement happens in the layout phase.
 *
 * @param rest sizes while the row is not the active one
 * @param active 0 at rest, 1 when the row is the active one (read during layout)
 */
@Composable
fun <T> Strip(
    items: List<T>,
    selected: Int,
    itemKey: (T) -> Any,
    size: StripSize,
    gap: Dp,
    start: Dp,
    modifier: Modifier = Modifier,
    rest: StripSize = size,
    active: () -> Float = { 1f },
    item: @Composable (item: T, index: Int, wideness: () -> Float) -> Unit,
) {
    if (items.isEmpty()) return
    val position by animatedPosition(selected)
    val base by remember { derivedStateOf { floor(position).toInt() } }
    val first = (min(base, selected) - 1).coerceIn(0, items.lastIndex)
    val last = (max(base, selected) + 8).coerceIn(first, items.lastIndex)
    Layout(
        modifier = modifier,
        content = {
            for (i in first..last) {
                key(itemKey(items[i])) {
                    Box { item(items[i], i) { max(0f, 1f - abs(i - position)) * active() } }
                }
            }
        },
    ) { measurables, constraints ->
        val a = active()
        val p = position
        val narrow = lerp(rest.width.toPx(), size.width.toPx(), a)
        val wide = lerp(rest.wide.toPx(), size.wide.toPx(), a)
        val height = lerp(rest.height.toPx(), size.height.toPx(), a).roundToInt()
        val gapPx = gap.toPx()

        fun width(i: Int) = lerp(narrow, wide, max(0f, 1f - abs(i - p)))
        val anchor = floor(p).toInt()
        val anchorX = start.toPx() - (p - anchor) * (narrow + gapPx)

        fun x(i: Int): Float {
            var x = anchorX
            if (i >= anchor) for (j in anchor until i) x += width(j) + gapPx else for (j in i until anchor) x -= width(j) + gapPx
            return x
        }
        val placeables = measurables.mapIndexed { n, m -> m.measure(Constraints.fixed(width(first + n).roundToInt(), height)) }
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { n, placeable -> placeable.place(x(first + n).roundToInt(), 0) }
        }
    }
}

/**
 * Remote keys of a cursor held by the owner. [onMove] returns false to let the focus leave in that direction.
 * OK acts on release, a held OK is the long press.
 */
fun Modifier.stripKeys(
    onMove: (Key) -> Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
): Modifier =
    composed {
        var pressed by remember { mutableStateOf(false) }
        onFocusChanged { if (!it.isFocused) pressed = false }
            .onKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> down && onMove(event.key)
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        when {
                            down && event.nativeKeyEvent.repeatCount == 0 -> pressed = true
                            down && pressed -> {
                                pressed = false
                                onLongClick()
                            }
                            !down && pressed -> {
                                pressed = false
                                onClick()
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
    }

