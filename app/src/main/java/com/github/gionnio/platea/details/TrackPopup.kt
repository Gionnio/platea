package com.github.gionnio.platea.details

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.github.gionnio.platea.R
import com.github.gionnio.platea.data.ChosenStreams
import com.github.gionnio.platea.data.model.TrackIndex
import com.github.gionnio.platea.ui.components.DialogDim
import com.github.gionnio.platea.ui.components.POPUP_DIM
import com.github.gionnio.platea.ui.components.PopupBottom
import com.github.gionnio.platea.ui.components.PopupRow
import com.github.gionnio.platea.ui.components.popupSurface
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.ui.theme.PlateaDimens
import com.github.gionnio.platea.ui.theme.PlateaType
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

private val COLUMN_WIDTH = 206.dp
private val SINGLE_WIDTH = 250.dp
private val GAP = 8.dp

/** Where a [TrackPopup] opens. */
sealed interface PopupPlace {
    /** Right above the Audio and Subtitles buttons of the player. */
    data object AbovePlayerButtons : PopupPlace

    /** Under the button that opened it, given its bounds on the screen. */
    data class Under(
        val button: Rect,
    ) : PopupPlace

    /** In the middle: opened from a menu, there is no button to hang from. */
    data object Center : PopupPlace
}

/** One choice of the popup: a real track or a special subtitle mode (none, forced only). */
private data class TrackOption(
    val index: Int,
    val title: String,
    val detail: String?,
    val selected: Boolean,
)

/** Audio and subtitles of a title, side by side: used by the pages, where one button opens both. */
@Composable
fun TrackPopup(
    chosen: ChosenStreams,
    place: PopupPlace,
    onSelect: (MediaStreamType, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val subtitle =
        when {
            chosen.itemPlayback?.subtitleIndex == TrackIndex.ONLY_FORCED -> TrackIndex.ONLY_FORCED
            chosen.subtitlesDisabled || chosen.subtitleStream == null -> TrackIndex.DISABLED
            else -> chosen.subtitleStream.index
        }
    TrackPopup(
        streams = chosen.source.mediaStreams.orEmpty(),
        audioIndex = chosen.audioStream?.index,
        subtitleIndex = subtitle,
        types = listOf(MediaStreamType.AUDIO, MediaStreamType.SUBTITLE),
        place = place,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

/**
 * Small list of tracks next to the button that opened it, leaving the rest of the screen in sight.
 * With one type it closes on the choice; with both it stays open, so audio and subtitles can be set together.
 *
 * @param audioIndex selected audio track
 * @param subtitleIndex selected subtitle track, or [TrackIndex.DISABLED]/[TrackIndex.ONLY_FORCED]
 * @param onSelect type (AUDIO/SUBTITLE) and track index, or one of the two special values above for subtitles
 */
@Composable
fun TrackPopup(
    streams: List<MediaStream>,
    audioIndex: Int?,
    subtitleIndex: Int,
    types: List<MediaStreamType>,
    place: PopupPlace,
    onSelect: (MediaStreamType, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // The film stays as bright as it is; a page steps back a little
        DialogDim(if (place == PopupPlace.AbovePlayerButtons) 0f else POPUP_DIM)
        TrackPopupContent(streams, audioIndex, subtitleIndex, types, place, onSelect, onDismiss)
    }
}

@Composable
internal fun TrackPopupContent(
    streams: List<MediaStream>,
    audioIndex: Int?,
    subtitleIndex: Int,
    types: List<MediaStreamType>,
    place: PopupPlace,
    onSelect: (MediaStreamType, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val single = types.size == 1
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(140)) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = if (single) SINGLE_WIDTH else COLUMN_WIDTH * 2 + 29.dp
        val density = LocalDensity.current
        val position: Modifier
        val room =
            when (place) {
                PopupPlace.AbovePlayerButtons -> {
                    // The buttons sit in the middle of a 54 dp row and are 42 dp high
                    val bottom = PlateaDimens.SafeTop + 48.dp + GAP
                    position = Modifier.align(Alignment.BottomStart).padding(start = PlateaDimens.SafeHorizontal, bottom = bottom)
                    270.dp
                }

                is PopupPlace.Under -> {
                    val x = with(density) { place.button.left.toDp() }.coerceAtMost(maxWidth - PlateaDimens.SafeHorizontal - width)
                    val y = with(density) { place.button.bottom.toDp() } + GAP
                    position = Modifier.offset(x, y)
                    maxHeight - y - PlateaDimens.SafeTop
                }

                PopupPlace.Center -> {
                    position = Modifier.align(Alignment.Center)
                    300.dp
                }
            }
        Row(
            modifier =
                position
                    .graphicsLayer {
                        alpha = shown.value
                        translationY = (1f - shown.value) * 8.dp.toPx() * (if (place == PopupPlace.AbovePlayerButtons) 1 else -1)
                    }.width(width)
                    .heightIn(max = room)
                    .popupSurface(),
        ) {
            types.forEachIndexed { i, type ->
                if (i > 0) Spacer(Modifier.width(12.dp))
                TrackColumn(
                    title = stringResource(if (type == MediaStreamType.AUDIO) R.string.platea_tech_audio else R.string.platea_tech_subtitles),
                    options = if (type == MediaStreamType.AUDIO) audioOptions(streams, audioIndex) else subtitleOptions(streams, audioIndex, subtitleIndex),
                    takesFocus = i == 0,
                    modifier = Modifier.weight(1f),
                ) { index ->
                    onSelect(type, index)
                    if (single) onDismiss()
                }
            }
        }
    }
}

@Composable
private fun audioOptions(
    streams: List<MediaStream>,
    selected: Int?,
): List<TrackOption> =
    streams.filter { it.type == MediaStreamType.AUDIO }.map { a ->
        TrackOption(a.index, trackTitle(a), TrackFormat.audioName(a), a.index == selected)
    }

@Composable
private fun subtitleOptions(
    streams: List<MediaStream>,
    audioIndex: Int?,
    selected: Int,
): List<TrackOption> {
    val choices = SubtitleChoices.of(streams, audioIndex, selected)
    val forced = stringResource(R.string.platea_tag_forced)
    val external = stringResource(R.string.platea_tag_external)
    return buildList {
        if (choices.forcedOnly) {
            add(TrackOption(TrackIndex.ONLY_FORCED, stringResource(R.string.platea_forced_only), stringResource(R.string.platea_forced_only_detail), choices.selected == TrackIndex.ONLY_FORCED))
        }
        add(TrackOption(TrackIndex.DISABLED, stringResource(R.string.platea_none), null, choices.selected == TrackIndex.DISABLED))
        choices.tracks.forEach { s ->
            val detail = listOfNotNull(TrackFormat.subtitleFormat(s).ifBlank { null }, forced.takeIf { SubtitleChoices.isForced(s) }, external.takeIf { s.isExternal })
            add(TrackOption(s.index, trackTitle(s), detail.joinToString(" · "), choices.selected == s.index))
        }
    }
}

@Composable
private fun trackTitle(s: MediaStream): String =
    listOfNotNull(TrackFormat.language(s.language), TrackFormat.extraTitle(s)).joinToString(" · ").ifBlank { stringResource(R.string.platea_unknown_language) }

@Composable
private fun TrackColumn(
    title: String,
    options: List<TrackOption>,
    takesFocus: Boolean,
    modifier: Modifier = Modifier,
    onPick: (Int) -> Unit,
) {
    val current = remember { FocusRequester() }
    val start = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    if (takesFocus) {
        LaunchedEffect(Unit) { runCatching { current.requestFocus() } }
    }
    Column(modifier) {
        Text(
            title,
            style = PlateaType.CardSub.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = PlateaColors.TextMeta,
            modifier = Modifier.padding(start = 11.dp, top = 5.dp, bottom = 6.dp),
        )
        Box {
            LazyColumn(
                state = list,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                // Coming from the other column the cursor lands on the track in use
                modifier = Modifier.focusProperties { onEnter = { runCatching { current.requestFocus() } } }.focusGroup(),
            ) {
                items(options, key = { it.index }) { option ->
                    PopupRow(
                        title = option.title,
                        detail = option.detail,
                        icon = if (option.selected) Icons.Filled.Check else null,
                        selected = option.selected,
                        modifier = if (options.indexOf(option) == start) Modifier.focusRequester(current) else Modifier,
                    ) { onPick(option.index) }
                }
            }
            // More tracks further down: the last line fades out
            if (list.canScrollForward) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, PopupBottom))),
                )
            }
        }
    }
}
