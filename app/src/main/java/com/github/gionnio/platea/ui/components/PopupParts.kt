package com.github.gionnio.platea.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.ui.theme.PlateaType

// What the small windows of the interface share: the track popup and the long-press menu.

/** How much the page behind a popup steps back. */
const val POPUP_DIM = 0.4f

private val PopupTop = Color(0xFF342326)
val PopupBottom = Color(0xFF1A1214)

/** Gold dark enough to be read on the white row under the cursor. */
private val GoldOnWhite = Color(0xFF8A5D1C)

fun Modifier.popupSurface(): Modifier {
    val shape = RoundedCornerShape(16.dp)
    return background(Brush.verticalGradient(listOf(PopupTop, PopupBottom)), shape)
        .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), shape)
        .padding(8.dp)
}

/** Sets how dark the screen behind the current dialog gets; to be called inside its content. */
@Composable
fun DialogDim(amount: Float) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(amount) }
}

/** One line of a popup: icon, title, optional detail. White only under the cursor; gold when it is the choice in use. */
@Composable
fun PopupRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = if (selected) PlateaColors.Gold else PlateaColors.Text,
                focusedContainerColor = PlateaColors.Text,
                focusedContentColor = PlateaColors.Ground,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 32.dp).padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Box(Modifier.size(13.dp)) {
                icon?.let {
                    val tint =
                        when {
                            !selected && focused -> PlateaColors.Ground
                            !selected -> PlateaColors.Text
                            focused -> GoldOnWhite
                            else -> PlateaColors.Gold
                        }
                    Icon(it, contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = PlateaType.CardTitle.copy(fontSize = 11.5.sp, fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                detail?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = PlateaType.CardSub, color = if (focused) PlateaColors.Ground.copy(alpha = 0.7f) else PlateaColors.TextMeta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
