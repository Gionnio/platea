package com.github.gionnio.platea.details

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.github.gionnio.platea.R
import com.github.gionnio.platea.data.model.BaseItem
import com.github.gionnio.platea.home.Badge
import com.github.gionnio.platea.home.HeroButton
import com.github.gionnio.platea.home.ThemeIcon
import com.github.gionnio.platea.ui.PlateaError
import com.github.gionnio.platea.ui.PlateaLoading
import com.github.gionnio.platea.ui.components.ActionMenu
import com.github.gionnio.platea.ui.components.Ambient
import com.github.gionnio.platea.ui.components.ExpandableOverview
import com.github.gionnio.platea.ui.components.MenuAction
import com.github.gionnio.platea.ui.components.Strip
import com.github.gionnio.platea.ui.components.StripCard
import com.github.gionnio.platea.ui.components.StripCardContent
import com.github.gionnio.platea.ui.components.StripSize
import com.github.gionnio.platea.ui.components.WatchedToggle
import com.github.gionnio.platea.ui.components.currentMinute
import com.github.gionnio.platea.ui.components.endTime
import com.github.gionnio.platea.ui.components.sized
import com.github.gionnio.platea.ui.components.stripKeys
import com.github.gionnio.platea.ui.components.withMarks
import com.github.gionnio.platea.ui.nav.Destination
import com.github.gionnio.platea.ui.restoreFocus
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.ui.theme.PlateaDimens
import com.github.gionnio.platea.ui.theme.PlateaType
import kotlin.math.abs
import kotlinx.coroutines.delay

private val EpisodeSize = StripSize(width = 146.dp, wide = 363.dp, height = 204.dp)

/**
 * Platea series page: backdrop, logo, resume or play the next episode (or start it over), season tabs and
 * the episodes of the selected season, theme song while the page is open.
 */
@Composable
fun PlateaSeriesDetails(
    destination: Destination.MediaItem,
    modifier: Modifier = Modifier,
    viewModel: PlateaSeriesViewModel =
        hiltViewModel<PlateaSeriesViewModel, PlateaSeriesViewModel.Factory>(
            creationCallback = { it.create(destination.itemId, destination.initialEpisodeId) },
        ),
    details: PlateaDetailsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val themePlaying by viewModel.themePlaying.collectAsState()
    val prediction by details.prediction.collectAsState()
    val memory = viewModel.focusMemory

    // Coming back from the player: progress and watched marks have changed
    var resumed by remember { mutableStateOf(false) }
    var firstResume by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        if (!firstResume) viewModel.load()
        firstResume = false
        resumed = true
        onPauseOrDispose {
            resumed = false
            viewModel.stopTheme()
        }
    }
    // The theme plays while the page is open (it is resolved after the series loads)
    LaunchedEffect(state.theme, resumed) { if (resumed && state.theme != null) viewModel.playTheme() }

    val next = state.next
    LaunchedEffect(next?.id, state.nextChosen?.audioStream?.index, state.nextChosen?.subtitleStream?.index) {
        if (next != null) details.predict(next.id, state.nextChosen)
    }

    var menuFor by remember { mutableStateOf<BaseItem?>(null) }
    // The button the track popup hangs from; null when it was opened from the menu of an episode
    var tracksButton by remember { mutableStateOf<Rect?>(null) }

    Box(modifier.fillMaxSize().background(PlateaColors.Ground)) {
        val series = state.series
        if (series == null) {
            if (state.error != null) PlateaError(state.error) { viewModel.load(firstTime = true) } else PlateaLoading()
            return@Box
        }

        val picture = viewModel.backdrop(series)
        Ambient(picture)

        val playFocus = remember { FocusRequester() }
        val seasonsFocus = remember { FocusRequester() }
        val episodesFocus = remember { FocusRequester() }
        val castFocus = remember { FocusRequester() }
        val manySeasons = state.seasons.size > 1
        // The cast is below the screen: the page moves up while the cursor is there
        var castFocused by remember { mutableStateOf(false) }
        val shift by animateFloatAsState(if (castFocused) 1f else 0f, tween(320), label = "cast")
        FadedBackdrop(picture, Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = 1f - 0.85f * shift })
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = -CastShift.toPx() * shift }.holdScroll()) {
            // Theme song chip
            if (state.theme != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = PlateaDimens.SafeTop, end = PlateaDimens.SafeHorizontal)
                            .clip(RoundedCornerShape(50))
                            .background(PlateaColors.Surface.copy(alpha = 0.85f))
                            .border(BorderStroke(0.5.dp, PlateaColors.Avatar), RoundedCornerShape(50))
                            .padding(start = 1.dp, end = 11.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    ThemeIcon(themePlaying)
                    Spacer(Modifier.width(7.dp))
                    Text(stringResource(R.string.platea_theme), style = PlateaType.Chip.copy(fontWeight = FontWeight.SemiBold), color = PlateaColors.Text)
                }
            }
            Hero(series, next, state, prediction, details, viewModel, memory, playFocus, tracksOpen = state.tracksItem != null && tracksButton != null) { item, button ->
                tracksButton = button
                viewModel.openTracks(item)
            }
            if (manySeasons) {
                SeasonTabs(state, viewModel, Modifier.padding(top = 258.dp), current = seasonsFocus, up = playFocus, down = episodesFocus)
            } else {
                Row(Modifier.fillMaxWidth().padding(start = PlateaDimens.SafeHorizontal, end = PlateaDimens.SafeHorizontal, top = 266.dp)) {
                    state.seasons.firstOrNull()?.let { SeasonCount(state, it) }
                }
            }
            Box(Modifier.padding(top = 300.dp)) {
                Episodes(
                    state,
                    viewModel,
                    memory,
                    Modifier
                        .focusRequester(episodesFocus)
                        .focusProperties {
                            up = if (manySeasons) seasonsFocus else playFocus
                            if (state.people.isNotEmpty()) down = castFocus
                        },
                    onLongClick = { menuFor = it },
                )
            }
            if (state.people.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 514.dp).graphicsLayer { alpha = 1f - shift },
                ) {
                    Text(stringResource(R.string.platea_cast), style = PlateaType.CardSub, color = PlateaColors.TextSecondary)
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = PlateaColors.TextSecondary, modifier = Modifier.size(14.dp))
                }
                // Laid out below the visible page
                Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).padding(top = 560.dp).onFocusChanged { castFocused = it.hasFocus }) {
                    Text(stringResource(R.string.platea_cast), style = PlateaType.RowTitle, color = PlateaColors.Text, modifier = Modifier.padding(start = PlateaDimens.SafeHorizontal, bottom = 14.dp))
                    LazyRow(
                        contentPadding = PaddingValues(start = PlateaDimens.SafeHorizontal, end = PlateaDimens.SafeHorizontal, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.focusProperties { up = episodesFocus }.focusRequester(castFocus).focusGroup(),
                    ) {
                        items(state.people.distinctBy { it.id }.take(20), key = { it.id }) { person ->
                            PersonCard(person, Modifier.restoreFocus(memory, "person:${person.id}")) {
                                memory.remember("person:${person.id}")
                                viewModel.openPerson(person)
                            }
                        }
                    }
                }
            }
        }
    }

    // Long press on an episode
    menuFor?.let { ep ->
        val resume = ep.resumeMs > 0 && !ep.played
        ActionMenu(
            title = "${ep.data.indexNumber ?: ""}. ${ep.name.orEmpty()}",
            subtitle = viewModel.code(ep),
            actions =
                buildList {
                    if (resume) {
                        add(MenuAction(stringResource(R.string.platea_resume_left, viewModel.timeLeft(ep)), play = true) { menuFor = null; memory.remember("episodes"); viewModel.play(ep) })
                        add(MenuAction(stringResource(R.string.platea_start_over), play = true) { menuFor = null; memory.remember("episodes"); viewModel.play(ep, fromStart = true) })
                    } else {
                        add(MenuAction(stringResource(R.string.platea_play), play = true) { menuFor = null; memory.remember("episodes"); viewModel.play(ep, fromStart = true) })
                    }
                    add(MenuAction(stringResource(R.string.platea_audio_subtitles)) { menuFor = null; tracksButton = null; viewModel.openTracks(ep) })
                    add(
                        MenuAction(stringResource(if (ep.played) R.string.platea_mark_unwatched else R.string.platea_mark_watched)) {
                            menuFor = null
                            viewModel.setEpisodeWatched(ep, !ep.played)
                        },
                    )
                },
            onDismiss = { menuFor = null },
        )
    }

    val tracksItem = state.tracksItem
    val tracksChosen = state.tracksChosen
    if (tracksItem != null && tracksChosen != null) {
        TrackPopup(
            chosen = tracksChosen,
            place = tracksButton?.let { PopupPlace.Under(it) } ?: PopupPlace.Center,
            onSelect = { type, index -> viewModel.saveTrackSelection(type, index) },
            onDismiss = viewModel::closeTracks,
        )
    }
}

@Composable
private fun Hero(
    series: BaseItem,
    next: BaseItem?,
    state: PlateaSeriesState,
    prediction: PlaybackPrediction?,
    details: PlateaDetailsViewModel,
    viewModel: PlateaSeriesViewModel,
    memory: com.github.gionnio.platea.ui.FocusMemory,
    playFocus: FocusRequester,
    /** The track popup of the button is on screen. */
    tracksOpen: Boolean,
    onTracks: (BaseItem, Rect) -> Unit,
) {
    LaunchedEffect(next?.id) {
        if (next != null && (!memory.restoring || memory.key == "play")) {
            playFocus.requestWhenReady()
            if (memory.key == "play") memory.key = null
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.padding(start = PlateaDimens.SafeHorizontal, top = 30.dp).width(450.dp),
    ) {
        var logoFailed by remember(series.id) { mutableStateOf(false) }
        Box(Modifier.height(PlateaDimens.HeroLogoHeight), contentAlignment = Alignment.CenterStart) {
            if (!logoFailed) {
                AsyncImage(
                    model = viewModel.logo(series),
                    contentDescription = series.name,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = Modifier.widthIn(max = 300.dp).fillMaxHeight(),
                )
            } else {
                Text(series.name.orEmpty(), style = PlateaType.HeroTitle, color = PlateaColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(withMarks(state.meta.joinToString(" · ")), style = PlateaType.Meta, color = PlateaColors.TextCard, maxLines = 1, softWrap = false)
        if (state.badges.isNotEmpty() || prediction != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                state.badges.forEach { Badge(it) }
                prediction?.let {
                    Spacer(Modifier.width(3.dp))
                    PredictionPill(it, details.predictionText(it))
                }
            }
        }
        series.data.overview?.let { ExpandableOverview(it, 420.dp) }
    }
    // At a fixed height, so the seasons and the episodes below never move with the length of the plot
        // The buttons may be wider than the text column: let the row extend to the right instead of squeezing them
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = PlateaDimens.SafeHorizontal, top = 212.dp).wrapContentWidth(align = Alignment.Start, unbounded = true),
            ) {
            if (next != null) {
                val code = viewModel.code(next)
                if (next.resumeMs > 0 && !next.played) {
                    HeroButton(stringResource(R.string.platea_resume_episode, code), primary = true, modifier = Modifier.focusRequester(playFocus)) {
                        memory.remember("play")
                        viewModel.play(next, fromButton = true)
                    }
                    HeroButton(stringResource(R.string.platea_from_start), primary = false, modifier = Modifier.restoreFocus(memory, "start")) {
                        memory.remember("start")
                        viewModel.play(next, fromStart = true, fromButton = true)
                    }
                } else {
                    HeroButton(stringResource(R.string.platea_play_episode, code), primary = true, modifier = Modifier.focusRequester(playFocus)) {
                        memory.remember("play")
                        viewModel.play(next, fromStart = true, fromButton = true)
                    }
                }
                var bounds by remember { mutableStateOf(Rect.Zero) }
                HeroButton(
                    stringResource(R.string.platea_audio_subtitles),
                    primary = false,
                    open = tracksOpen,
                    modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() },
                ) { onTracks(next, bounds) }
            }
            // Watched refers to the episode on the play button, not to the whole series
            // (whole seasons: long press on a season tab)
            if (next != null) {
                androidx.compose.runtime.key(next.id) {
                    WatchedToggle(next.played, stringResource(R.string.platea_watched)) { viewModel.setEpisodeWatched(next, it) }
                }
            }
            // The collection the series belongs to (the page has no room for a row of cards)
            state.collections.firstOrNull()?.let { c ->
                HeroButton(stringResource(R.string.platea_collection_named, c.collectionTitle()), primary = false, modifier = Modifier.restoreFocus(memory, "collection")) {
                    memory.remember("collection")
                    viewModel.openCollection(c)
                }
            }
        }
}

/** Seasons as numbers, so long series fit on one line: moving onto one brings the row to its episodes. */
@Composable
private fun SeasonTabs(
    state: PlateaSeriesState,
    viewModel: PlateaSeriesViewModel,
    modifier: Modifier,
    /** Reaches the season the cursor of the episodes is in. */
    current: FocusRequester,
    up: FocusRequester,
    down: FocusRequester,
) {
    var menuFor by remember { mutableStateOf<SeasonUi?>(null) }
    menuFor?.let { season ->
        ActionMenu(
            title = season.title(),
            subtitle = null,
            actions =
                listOf(
                    MenuAction(stringResource(if (season.played) R.string.platea_season_mark_unwatched else R.string.platea_season_mark_watched)) {
                        menuFor = null
                        viewModel.setSeasonWatched(season, !season.played)
                    },
                ),
            onDismiss = { menuFor = null },
        )
    }
    // The current season stays on the line, so the cursor can always go back to it
    val line = rememberLazyListState()
    LaunchedEffect(state.selectedSeason) {
        if (state.selectedSeason >= 0 && line.layoutInfo.visibleItemsInfo.none { it.index == state.selectedSeason }) line.scrollToItem(state.selectedSeason)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().then(modifier).padding(horizontal = PlateaDimens.SafeHorizontal),
    ) {
        Text(stringResource(R.string.platea_seasons_title), style = PlateaType.CardTitle.copy(fontWeight = FontWeight.Bold), color = PlateaColors.Text)
        Spacer(Modifier.width(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            state = line,
            // Always entered on the current season: another one would move the episodes
            modifier = Modifier.weight(1f).focusProperties { onEnter = { current.requestFocus() } }.focusGroup(),
        ) {
            itemsIndexed(state.seasons.distinctBy { it.id }, key = { _, s -> s.id }) { i, season ->
                val isSelected = i == state.selectedSeason
                Surface(
                    onClick = { runCatching { down.requestFocus() } },
                    onLongClick = { menuFor = season },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            // Selected season: gold, white only under the cursor
                            containerColor = PlateaColors.Surface.copy(alpha = 0.5f),
                            contentColor = if (isSelected) PlateaColors.Gold else PlateaColors.Text,
                            focusedContainerColor = PlateaColors.Text,
                            focusedContentColor = PlateaColors.Ground,
                        ),
                    border =
                        ClickableSurfaceDefaults.border(
                            border = Border(BorderStroke(1.dp, if (isSelected) PlateaColors.Gold else Color.White.copy(alpha = 0.18f)), shape = RoundedCornerShape(50)),
                            focusedBorder = Border.None,
                        ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    modifier =
                        Modifier
                            .height(27.dp)
                            .widthIn(min = 36.dp)
                            .then(if (isSelected) Modifier.focusRequester(current) else Modifier)
                            .focusProperties { this.down = down; this.up = up }
                            .onFocusChanged { if (it.isFocused) viewModel.selectSeason(i) },
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxHeight().widthIn(min = 36.dp).padding(horizontal = 9.dp),
                    ) {
                        Text(season.label, style = PlateaType.CardTitle)
                        if (season.played) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(9.dp))
                    }
                }
            }
        }
        state.seasons.getOrNull(state.selectedSeason)?.let {
            Spacer(Modifier.width(12.dp))
            SeasonCount(state, it, withName = false)
        }
    }
}

/** "Stagione 3": numbers alone are enough only in the row of seasons. */
@Composable
private fun SeasonUi.title(): String = number?.takeIf { it > 0 }?.let { stringResource(R.string.platea_season, it) } ?: label

@Composable
private fun SeasonCount(
    state: PlateaSeriesState,
    season: SeasonUi,
    withName: Boolean = true,
) {
    val episodes = remember(state.episodes, season.id) { state.episodesOf(season) }
    if (episodes.isEmpty()) return
    val seen = episodes.count { it.played }
    if (withName) {
        Text(season.title(), style = PlateaType.CardTitle.copy(fontWeight = FontWeight.Bold), color = PlateaColors.Text)
        Spacer(Modifier.width(12.dp))
    }
    Text(
        listOfNotNull(
            pluralStringResource(R.plurals.platea_episodes, episodes.size, episodes.size),
            if (seen == episodes.size) stringResource(R.string.platea_all_seen) else if (seen > 0) stringResource(R.string.platea_seen_count, seen) else null,
        ).joinToString(" · "),
        style = PlateaType.CardTitle,
        color = PlateaColors.TextSecondary,
    )
}

/** One row with the episodes of every season: the cursor lives in the view model, so it survives the player. */
@Composable
private fun Episodes(
    state: PlateaSeriesState,
    viewModel: PlateaSeriesViewModel,
    memory: com.github.gionnio.platea.ui.FocusMemory,
    modifier: Modifier,
    onLongClick: (BaseItem) -> Unit,
) {
    val episodes = state.episodes ?: return
    if (episodes.isEmpty()) {
        Text(stringResource(R.string.platea_no_episodes), style = PlateaType.Body, color = PlateaColors.TextMeta, modifier = Modifier.padding(start = PlateaDimens.SafeHorizontal))
        return
    }
    var focused by remember { mutableStateOf(false) }
    val restore = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // Opened on an episode, or back from one that was played
        if (memory.key == "episodes") {
            runCatching { restore.requestFocus() }
            memory.key = null
        }
    }
    val now = currentMinute()
    val cursor = state.cursor
    val current = episodes.getOrNull(cursor)
    Strip(
        items = episodes,
        selected = cursor,
        itemKey = { it.id },
        size = EpisodeSize,
        gap = 14.dp,
        start = PlateaDimens.SafeHorizontal,
        modifier =
            modifier
                .fillMaxWidth()
                .focusRequester(restore)
                .onFocusChanged { focused = it.isFocused }
                .stripKeys(
                    onMove = { key ->
                        when (key) {
                            Key.DirectionLeft -> viewModel.move(-1)
                            Key.DirectionRight -> viewModel.move(1)
                            else -> return@stripKeys false
                        }
                        true
                    },
                    onClick = {
                        current?.let {
                            memory.remember("episodes")
                            viewModel.play(it, fromStart = it.played)
                        }
                    },
                    onLongClick = { current?.let(onLongClick) },
                ).focusable(),
    ) { ep, i, wideness ->
        val name = "${ep.data.indexNumber ?: ""}. ${ep.name.orEmpty()}"
        StripCard(
            content =
                StripCardContent(
                    title = name,
                    tallUrl = null,
                    wideUrl = viewModel.still(ep),
                    meta = listOfNotNull(viewModel.episodeMeta(ep), viewModel.minutesLeft(ep)?.let { stringResource(R.string.ends_at, endTime(now, it)) }).joinToString(" · "),
                    overview = ep.data.overview,
                    progress = if (ep.played) null else viewModel.progress(ep),
                    played = ep.played,
                    caption = name to viewModel.episodeMeta(ep),
                ),
            near = abs(i - cursor) <= 1,
            focused = focused && i == cursor,
            wideness = wideness,
            wideWidth = EpisodeSize.wide,
            height = EpisodeSize.height,
        )
    }
}

/** How far the page moves up to show the cast. */
private val CastShift = 230.dp

/** The page moves by itself: "bring into view" requests of the focused elements stop here. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.holdScroll(): Modifier =
    bringIntoViewResponder(
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect = Rect.Zero

            override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
        },
    )


/** Asks for the focus until it is given: on the first frame the button may not be ready yet. */
internal suspend fun FocusRequester.requestWhenReady() {
    // One frame later, or the button would have the focus without being drawn as focused
    withFrameNanos { }
    repeat(30) {
        if (runCatching { requestFocus() }.getOrDefault(false)) return
        delay(50)
    }
}

/** Backdrop at the top right, faded on the left and at the bottom. */
@Composable
internal fun FadedBackdrop(
    url: String?,
    modifier: Modifier = Modifier,
) {
    if (url == null) return
    AsyncImage(
        model = sized(url, 600.dp, 338.dp),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier =
            modifier
                .size(600.dp, 338.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.38f to Color.Black), blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
    )
}
