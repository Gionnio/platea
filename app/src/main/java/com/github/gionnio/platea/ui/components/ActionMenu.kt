package com.github.gionnio.platea.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.ui.theme.PlateaType

/** One choice of an [ActionMenu]. */
data class MenuAction(
    val label: String,
    /** Shows the play icon (play, resume, start over). */
    val play: Boolean = false,
    val onClick: () -> Unit,
)

/** Long-press menu: title, optional subtitle, a list of choices; the first one gets the focus. */
@Composable
fun ActionMenu(
    title: String,
    subtitle: String?,
    actions: List<MenuAction>,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    // The menu opens while OK is still held (long press): ignore the release of that key and any repeat,
    // otherwise it would click the first option. Only a fresh key press arms the menu.
    var armed by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        DialogDim(POPUP_DIM)
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier =
                Modifier
                    .onPreviewKeyEvent { event ->
                        if (armed) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            armed = true
                            false
                        } else {
                            // Swallow the held/released OK of the long press
                            event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                        }
                    }.width(270.dp)
                    .popupSurface(),
        ) {
            Column(Modifier.padding(start = 11.dp, end = 11.dp, top = 6.dp, bottom = 7.dp)) {
                Text(title, style = PlateaType.CardTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = PlateaColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, style = PlateaType.CardSub, color = PlateaColors.TextMeta, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            actions.forEachIndexed { i, action ->
                PopupRow(
                    title = action.label,
                    icon = if (action.play) Icons.Filled.PlayArrow else null,
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                    onClick = action.onClick,
                )
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
