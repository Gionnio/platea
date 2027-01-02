package com.github.gionnio.platea.details

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.github.gionnio.platea.R
import com.github.gionnio.platea.data.ChosenStreams
import com.github.gionnio.platea.data.model.BaseItem
import com.github.gionnio.platea.data.model.Person
import com.github.gionnio.platea.home.HeroButton
import com.github.gionnio.platea.services.TrailerService
import com.github.gionnio.platea.ui.PlateaError
import com.github.gionnio.platea.ui.PlateaLoading
import com.github.gionnio.platea.ui.components.Ambient
import com.github.gionnio.platea.ui.components.ExpandableOverview
import com.github.gionnio.platea.ui.components.LogoOrTitle
import com.github.gionnio.platea.ui.components.WatchedToggle
import com.github.gionnio.platea.ui.components.currentMinute
import com.github.gionnio.platea.ui.components.endTime
import com.github.gionnio.platea.ui.components.withMarks
import com.github.gionnio.platea.ui.nav.Destination
import com.github.gionnio.platea.ui.restoreFocus
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.ui.theme.PlateaDimens
import com.github.gionnio.platea.ui.theme.PlateaType
import java.util.Locale
import org.jellyfin.sdk.model.api.BaseItemKind

/**
 * Platea movie page: full-screen backdrop, logo, actions, technical sheet with the real playback decision,
 * cast. Built on Wholphin's [MovieViewModel] (tracks, trailers, people).
 */
@Composable
fun PlateaMovieDetails(
    destination: Destination.MediaItem,
    modifier: Modifier = Modifier,
    viewModel: PlateaMovieViewModel =
        hiltViewModel<PlateaMovieViewModel, PlateaMovieViewModel.Factory>(
            creationCallback = { it.create(destination.itemId) },
        ),
    details: PlateaDetailsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val movie = state.movie
    val chosen = state.chosen
    val prediction by details.prediction.collectAsState()
    LaunchedEffect(movie?.id, chosen?.source?.id, chosen?.audioStream?.index, chosen?.subtitleStream?.index) {
        if (movie != null) details.predict(movie.id, chosen)
    }

    // Platea: every return to the page reads the movie again (as the series page does). A page kept in the back
    // stack otherwise shows the tracks of a file that was remuxed meanwhile.
    var firstResume by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        if (!firstResume) viewModel.load(everything = false)
        firstResume = false
        onPauseOrDispose { }
    }

    var showTracks by remember { mutableStateOf(false) }
    var tracksButton by remember { mutableStateOf(Rect.Zero) }

    Box(modifier.fillMaxSize().background(PlateaColors.Ground)) {
        if (movie == null) {
            if (state.loading) PlateaLoading() else PlateaError(state.error) { viewModel.load(everything = true) }
            return@Box
        }
        val playFocus = remember { FocusRequester() }
        LaunchedEffect(movie.id) {
            if (!details.focusMemory.restoring || details.focusMemory.key == "play") {
                playFocus.requestWhenReady()
                details.focusMemory.key = null
            }
        }
        val memory = details.focusMemory

        val picture = details.backdrop(movie)
        Ambient(picture)
        FadedBackdrop(picture, Modifier.align(Alignment.TopEnd))

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = PlateaDimens.SafeHorizontal, top = 30.dp).width(450.dp),
        ) {
            LogoOrTitle(details.logo(movie), movie.name.orEmpty(), maxWidth = 280.dp, height = 60.dp, fontSize = 28.sp)
            val rating = movie.data.communityRating?.let { "★ " + String.format(Locale.ITALY, "%.1f", it) }
            val ends = details.minutesLeft(movie)?.let { stringResource(R.string.ends_at, endTime(currentMinute(), it)) }
            Text(withMarks((details.meta(movie) + listOfNotNull(rating, ends)).joinToString(" · ")), style = PlateaType.Meta, color = PlateaColors.TextCard, maxLines = 1, softWrap = false)
            prediction?.let { PredictionPill(it, details.predictionText(it)) }
            movie.data.overview?.let { ExpandableOverview(it, 420.dp, maxLines = 3) }
        }

        // Actions, at a fixed height: the cards below never move with the length of the plot
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = PlateaDimens.SafeHorizontal, top = 236.dp),
            ) {
                val resumeMs = movie.resumeMs
                if (resumeMs > 0) {
                    HeroButton(
                        label = stringResource(R.string.platea_resume_left, details.timeLeft(movie)),
                        primary = true,
                        modifier = Modifier.focusRequester(playFocus),
                    ) {
                        memory.remember("play")
                        viewModel.navigateTo(Destination.Playback(movie.id, resumeMs))
                    }
                    HeroButton(stringResource(R.string.platea_from_start), primary = false, modifier = Modifier.restoreFocus(memory, "start")) {
                        memory.remember("start")
                        viewModel.navigateTo(Destination.Playback(movie.id, 0))
                    }
                } else {
                    HeroButton(stringResource(R.string.platea_play), primary = true, modifier = Modifier.focusRequester(playFocus)) {
                        memory.remember("play")
                        viewModel.navigateTo(Destination.Playback(movie.id, 0))
                    }
                }
                state.trailers.firstOrNull()?.let { trailer ->
                    HeroButton(stringResource(R.string.platea_trailer), primary = false, modifier = Modifier.restoreFocus(memory, "trailer")) {
                        memory.remember("trailer")
                        TrailerService.onClick(context, trailer, viewModel::navigateTo)
                    }
                }
                HeroButton(
                    stringResource(R.string.platea_audio_subtitles),
                    primary = false,
                    open = showTracks,
                    modifier = Modifier.onGloballyPositioned { tracksButton = it.boundsInRoot() },
                ) {
                    showTracks = true
                }
                WatchedToggle(movie.played, stringResource(R.string.platea_watched)) { viewModel.setWatched(it) }
                state.collections.take(2).forEach { c ->
                    HeroButton(stringResource(R.string.platea_collection_named, c.collectionTitle()), primary = false, modifier = Modifier.restoreFocus(memory, "collection:${c.id}")) {
                        memory.remember("collection:${c.id}")
                        viewModel.navigateTo(Destination.MediaItem(c.id, BaseItemKind.BOX_SET))
                    }
                }
            }

        // Saga, cast and technical sheet side by side
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = PlateaDimens.SafeHorizontal, end = PlateaDimens.SafeHorizontal, top = 320.dp).fillMaxWidth().height(193.dp),
        ) {
            if (state.saga.size > 1) {
                val index = state.saga.indexOfFirst { it.id == movie.id }
                Cell(
                    state.collections.firstOrNull()?.collectionTitle().orEmpty(),
                    if (index >= 0) stringResource(R.string.platea_position, index + 1, state.saga.size) else null,
                    Modifier.width(292.dp),
                ) {
                    LazyRow(
                        state = rememberLazyListState((index - 1).coerceIn(0, (state.saga.size - 3).coerceAtLeast(0))),
                        contentPadding = PaddingValues(horizontal = 15.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                    ) {
                        items(state.saga, key = { it.id }) { title ->
                            SagaPoster(title, details.poster(title), current = title.id == movie.id, Modifier.restoreFocus(memory, "saga:${title.id}")) {
                                if (title.id != movie.id) {
                                    memory.remember("saga:${title.id}")
                                    viewModel.navigateTo(Destination.MediaItem(title.id, title.type))
                                }
                            }
                        }
                    }
                }
            }
            if (state.people.isNotEmpty()) {
                Cell(stringResource(R.string.platea_cast), null, Modifier.weight(1f)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 15.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.people.distinctBy { it.id }.take(20), key = { it.id }) { person ->
                            PersonCard(person, Modifier.restoreFocus(memory, "person:${person.id}")) {
                                memory.remember("person:${person.id}")
                                viewModel.navigateTo(Destination.MediaItem(person.id, BaseItemKind.PERSON))
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (chosen != null) TechSheet(chosen, details, Modifier.width(262.dp))
        }
    }

    if (showTracks && movie != null && chosen != null) {
        TrackPopup(
            chosen = chosen,
            place = PopupPlace.Under(tracksButton),
            onSelect = { type, index -> viewModel.saveTrackSelection(type, index) },
            onDismiss = { showTracks = false },
        )
    }
}

/** Rounded panel of the details page: title, optional note on the right, content. */
@Composable
private fun Cell(
    title: String,
    note: String?,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f)).padding(top = 13.dp, bottom = 6.dp)) {
        Row(Modifier.padding(start = 15.dp, end = 15.dp, bottom = 9.dp)) {
            Text(title, style = PlateaType.CardTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = PlateaColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            note?.let { Text(it, style = PlateaType.CardSub, color = PlateaColors.TextSecondary) }
        }
        content()
    }
}

@Composable
private fun SagaPoster(
    title: BaseItem,
    imageUrl: String?,
    current: Boolean,
    focusModifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(containerColor = PlateaColors.Placeholder, focusedContainerColor = PlateaColors.Placeholder),
            border =
                ClickableSurfaceDefaults.border(
                    border = if (current) Border(BorderStroke(PlateaDimens.FocusBorder, PlateaColors.Gold), shape = shape) else Border.None,
                    focusedBorder = Border(BorderStroke(PlateaDimens.FocusBorder, PlateaColors.Text), shape = shape),
                ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = focusModifier.size(80.dp, 118.dp),
        ) {
            AsyncImage(model = imageUrl, contentDescription = title.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Text(
            withMarks(listOfNotNull(title.data.productionYear?.toString(), if (title.played) "✓" else null).joinToString(" ")),
            style = PlateaType.CardSub,
            color = if (current) PlateaColors.Gold else PlateaColors.TextSecondary,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

/** What the file really is, from the streams Platea will play. */
@Composable
private fun TechSheet(
    chosen: ChosenStreams,
    details: PlateaDetailsViewModel,
    modifier: Modifier,
) {
    Cell(stringResource(R.string.platea_tech_sheet_title), null, modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 15.dp)) {
            details.techCells(chosen).forEach { cell ->
                Row {
                    Text(cell.label, style = PlateaType.Meta.copy(fontSize = 10.sp), color = PlateaColors.TextMeta, modifier = Modifier.width(62.dp))
                    Text(
                        cell.value,
                        style = PlateaType.Meta.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End),
                        color = PlateaColors.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun PredictionPill(
    p: PlaybackPrediction,
    text: String,
) {
    val color =
        when (p.method) {
            PlaybackPrediction.Method.DIRECT_PLAY -> PlateaColors.OkGreen
            PlaybackPrediction.Method.REMUX -> PlateaColors.Gold
            PlaybackPrediction.Method.TRANSCODE -> Color(0xFFF87171)
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .clip(RoundedCornerShape(50))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        if (p.method == PlaybackPrediction.Method.DIRECT_PLAY) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = color, modifier = Modifier.size(10.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = PlateaType.Chip.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1)
    }
}

/** Portrait as tall as the saga posters, so the name sits on the same line as their year. */
@Composable
internal fun PersonCard(
    person: Person,
    focusModifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(88.dp)) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(containerColor = PlateaColors.Placeholder, focusedContainerColor = PlateaColors.Placeholder),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(PlateaDimens.FocusBorder, PlateaColors.Text), shape = shape)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = focusModifier.size(88.dp, 118.dp),
        ) {
            AsyncImage(model = person.imageUrl, contentDescription = person.name, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.5f), modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(5.dp))
        Text(
            person.name.orEmpty(),
            style = PlateaType.CardSub.copy(fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold),
            color = if (focused) Color.White else PlateaColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            person.role.orEmpty(),
            style = PlateaType.CardSub.copy(fontSize = PlateaType.CardSub.fontSize * 0.9f),
            color = PlateaColors.TextTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
