package com.github.gionnio.platea.details

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.gionnio.platea.R
import com.github.gionnio.platea.data.ChosenStreams
import com.github.gionnio.platea.data.ItemPlaybackRepository
import com.github.gionnio.platea.data.model.BaseItem
import com.github.gionnio.platea.data.model.Person
import com.github.gionnio.platea.home.PlateaThemeSongs
import com.github.gionnio.platea.home.ThemeRef
import com.github.gionnio.platea.services.ImageUrlService
import com.github.gionnio.platea.services.NavigationManager
import com.github.gionnio.platea.services.StreamChoiceService
import com.github.gionnio.platea.services.UserPreferencesService
import com.github.gionnio.platea.services.WatchedService
import com.github.gionnio.platea.ui.FocusMemory
import com.github.gionnio.platea.ui.nav.Destination
import com.github.gionnio.platea.util.PlateaDispatchers
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.MediaStreamType
import timber.log.Timber

data class SeasonUi(
    val id: UUID,
    val number: Int?,
    val label: String,
    /** Every episode of the season watched. */
    val played: Boolean = false,
)

data class PlateaSeriesState(
    val series: BaseItem? = null,
    val error: String? = null,
    val meta: List<String> = emptyList(),
    val seasons: List<SeasonUi> = emptyList(),
    /** Episode the main button plays: the one in progress or the next one, else the first. */
    val next: BaseItem? = null,
    val nextChosen: ChosenStreams? = null,
    val badges: List<String> = emptyList(),
    /** Every episode, season after season (specials last); null while loading. */
    val episodes: List<BaseItem>? = null,
    /** Selected episode, an index in [episodes]: its season is the selected one. */
    val cursor: Int = 0,
    val people: List<Person> = emptyList(),
    val theme: ThemeRef? = null,
    /** Episode whose audio and subtitles panel is open. */
    val tracksItem: BaseItem? = null,
    val tracksChosen: ChosenStreams? = null,
    /** Collections that contain the series. */
    val collections: List<BaseItem> = emptyList(),
) {
    val selectedSeason: Int
        get() = episodes?.getOrNull(cursor)?.data?.seasonId?.let { id -> seasons.indexOfFirst { it.id == id } } ?: -1

    fun episodesOf(season: SeasonUi) = episodes.orEmpty().filter { it.data.seasonId == season.id }
}

/** Series page: series, seasons, the episode to resume, the episodes of one season, theme song. */
@HiltViewModel(assistedFactory = PlateaSeriesViewModel.Factory::class)
class PlateaSeriesViewModel
    @AssistedInject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val api: ApiClient,
        private val imageUrlService: ImageUrlService,
        private val navigationManager: NavigationManager,
        private val watchedService: WatchedService,
        private val itemPlaybackRepository: ItemPlaybackRepository,
        private val streamChoiceService: StreamChoiceService,
        private val userPreferencesService: UserPreferencesService,
        private val themeSongs: PlateaThemeSongs,
        @Assisted("series") val seriesId: UUID,
        @Assisted("episode") private val focusEpisodeId: UUID?,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(
                @Assisted("series") seriesId: UUID,
                @Assisted("episode") focusEpisodeId: UUID?,
            ): PlateaSeriesViewModel
        }

        private val _state = MutableStateFlow(PlateaSeriesState())
        val state: StateFlow<PlateaSeriesState> = _state

        val focusMemory = FocusMemory()
        val themePlaying = themeSongs.playing
        private var episodesJob: Job? = null

        init {
            // Opened on one episode ("Vai all'episodio"): the cursor goes on it, as when coming back from it
            if (focusEpisodeId != null) focusMemory.remember("episodes")
            load(firstTime = true)
            // Reload when the server has recorded where playback stopped
            viewModelScope.launch { com.github.gionnio.platea.PlaybackEvents.stopped.drop(1).collect { load() } }
        }

        /** First load, and again when coming back from the player (progress and watched marks change). */
        fun load(firstTime: Boolean = false) {
            if (firstTime) viewModelScope.launch(PlateaDispatchers.IO) { api.itemCollections(seriesId).let { c -> _state.update { it.copy(collections = c) } } }
            viewModelScope.launch(PlateaDispatchers.IO) {
                runCatching {
                    // A failed request ends up in onFailure below, not in the whole coroutine (it would close the app)
                    coroutineScope {
                    val seriesDeferred = async { BaseItem(api.libraryApi.getItem(seriesId).content) }
                    val seasonsDeferred = async { api.showApi.getSeasons(seriesId, enableUserData = true).content.items }
                    val next = nextEpisode()
                    val series = seriesDeferred.await()
                    val seasons =
                        seasonsDeferred.await().sortedBy { it.indexNumber == 0 }.map { s ->
                            SeasonUi(
                                id = s.id,
                                number = s.indexNumber,
                                label =
                                    when (s.indexNumber) {
                                        0 -> context.getString(R.string.platea_specials)
                                        null -> s.name.orEmpty()
                                        else -> s.indexNumber.toString()
                                    },
                                played = s.userData?.played == true,
                            )
                        }
                    _state.update {
                        it.copy(
                            series = series,
                            error = null,
                            meta = meta(series, seasons.count { s -> (s.number ?: 0) > 0 }),
                            seasons = seasons,
                            next = next,
                            badges = MediaBadges.of(context, next?.data),
                        )
                    }
                    next?.let { n -> _state.update { it.copy(nextChosen = chosenStreams(n)) } }
                    loadEpisodes(seasons)
                    if (firstTime) {
                        _state.update { it.copy(people = series.data.people.orEmpty().map { p -> Person.fromDto(context, p, api) }) }
                        val theme = themeSongs.resolve(seriesId)
                        _state.update { it.copy(theme = theme) }
                    }
                    }
                }.onFailure { e ->
                    Timber.w(e, "Series %s", seriesId)
                    if (_state.value.series == null) _state.update { it.copy(error = e.message ?: e.javaClass.simpleName) }
                }
            }
        }

        /** In progress or next up (Jellyfin's Next Up includes resumable episodes), else the first episode. */
        private suspend fun nextEpisode(): BaseItem? {
            val id =
                api.showApi
                    .getNextUp(seriesId = seriesId, limit = 1, enableResumable = true)
                    .content.items
                    .firstOrNull()
                    ?.id
                    ?: api.showApi
                        .getEpisodes(seriesId, limit = 1)
                        .content.items
                        .firstOrNull()
                        ?.id
                    ?: return null
            // Full item: media sources and streams for badges, tracks and the playback prediction
            return BaseItem(api.libraryApi.getItem(id).content)
        }

        fun moveTo(index: Int) = _state.update { if (it.episodes != null && index in it.episodes.indices) it.copy(cursor = index) else it }

        /** One episode back or forward, from the cursor itself: a key held down never loses a step. */
        fun move(step: Int) = moveTo(_state.value.cursor + step)

        /** Goes to a season: its next episode, or the first not watched, or the first. */
        fun selectSeason(index: Int) {
            val s = _state.value
            val season = s.seasons.getOrNull(index) ?: return
            val episodes = s.episodes ?: return
            if (index == s.selectedSeason) return
            val own = episodes.withIndex().filter { it.value.data.seasonId == season.id }
            val target = own.firstOrNull { it.value.id == s.next?.id } ?: own.firstOrNull { !it.value.played } ?: own.firstOrNull() ?: return
            moveTo(target.index)
        }

        /** Set when the main button starts playback: on return the cursor follows the new next episode. */
        private var followNext = false

        fun openCollection(collection: BaseItem) = navigationManager.navigateTo(Destination.MediaItem(collection.id, BaseItemKind.BOX_SET))

        /** All the episodes in one list, so the row goes on from one season to the next. */
        private fun loadEpisodes(
            seasons: List<SeasonUi>,
        ) {
            episodesJob?.cancel()
            episodesJob =
                viewModelScope.launch(PlateaDispatchers.IO) {
                    runCatching {
                        val order = seasons.withIndex().associate { it.value.id to it.index }
                        api.showApi
                            .getEpisodes(
                                seriesId,
                                fields = listOf(ItemFields.OVERVIEW, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO),
                                enableUserData = true,
                            ).content.items
                            .filter { it.seasonId in order }
                            .distinctBy { it.id }
                            .sortedBy { order.getValue(it.seasonId!!) }
                            .map { BaseItem(it) }
                    }.onSuccess { list ->
                        val follow = followNext
                        followNext = false
                        _state.update { s ->
                            val wanted =
                                when {
                                    s.episodes == null && focusEpisodeId != null -> focusEpisodeId
                                    s.episodes == null || follow -> s.next?.id
                                    else -> s.episodes.getOrNull(s.cursor)?.id
                                }
                            val index = list.indexOfFirst { it.id == wanted }.takeIf { it >= 0 } ?: list.indexOfFirst { !it.played }.coerceAtLeast(0)
                            s.copy(episodes = list, cursor = index)
                        }
                    }.onFailure { Timber.w(it, "Episodes of %s", seriesId) }
                }
        }

        fun play(
            item: BaseItem,
            fromStart: Boolean = false,
            fromButton: Boolean = false,
        ) {
            followNext = fromButton
            themeSongs.stopNow()
            navigationManager.navigateTo(Destination.Playback(item.id, if (fromStart) 0 else item.resumeMs))
        }

        fun setEpisodeWatched(
            item: BaseItem,
            played: Boolean,
        ) = viewModelScope.launch(PlateaDispatchers.IO) {
            runCatching { watchedService.setWatched(item.id, played) }.onFailure { Timber.w(it) }
            load()
        }

        /** Marks all the episodes of a season as watched or not (Jellyfin applies it to the children). */
        fun setSeasonWatched(
            season: SeasonUi,
            played: Boolean,
        ) = viewModelScope.launch(PlateaDispatchers.IO) {
            runCatching { watchedService.setWatched(season.id, played) }.onFailure { Timber.w(it) }
            load()
        }

        // --- Audio and subtitles ---

        private suspend fun chosenStreams(item: BaseItem): ChosenStreams? =
            runCatching { itemPlaybackRepository.getSelectedTracks(item.id, item, userPreferencesService.getCurrent()) }
                .onFailure { Timber.w(it, "Tracks of %s", item.id) }
                .getOrNull()

        /** Opens the panel for an episode (the list has no media streams: the full item is fetched). */
        fun openTracks(item: BaseItem) {
            viewModelScope.launch(PlateaDispatchers.IO) {
                val full =
                    if (item.id == _state.value.next?.id) {
                        _state.value.next!!
                    } else {
                        runCatching { BaseItem(api.libraryApi.getItem(item.id).content) }.getOrNull() ?: return@launch
                    }
                val chosen = if (full.id == _state.value.next?.id) _state.value.nextChosen ?: chosenStreams(full) else chosenStreams(full)
                _state.update { it.copy(tracksItem = full, tracksChosen = chosen) }
            }
        }

        fun closeTracks() = _state.update { it.copy(tracksItem = null, tracksChosen = null) }

        fun saveTrackSelection(
            type: MediaStreamType,
            trackIndex: Int,
        ) {
            val item = _state.value.tracksItem ?: return
            val playback = _state.value.tracksChosen?.itemPlayback
            viewModelScope.launch(PlateaDispatchers.IO) {
                val prefs = userPreferencesService.getCurrent()
                val plc = streamChoiceService.getPlaybackLanguageChoice(item.data)
                val result = itemPlaybackRepository.saveTrackSelection(item = item, itemPlayback = playback, trackIndex = trackIndex, type = type)
                val chosen = itemPlaybackRepository.getChosenItemFromPlayback(item, result, plc, prefs)
                _state.update {
                    it.copy(
                        tracksChosen = chosen,
                        nextChosen = if (item.id == it.next?.id) chosen else it.nextChosen,
                    )
                }
            }
        }

        // --- Theme song ---

        fun playTheme() = themeSongs.play(_state.value.theme)

        fun stopTheme() = themeSongs.stop()

        // --- Formatting ---

        fun backdrop(item: BaseItem) = imageUrlService.getOwnImageUrl(item, ImageType.BACKDROP, maxWidth = 1280)

        fun logo(item: BaseItem) = imageUrlService.getOwnImageUrl(item, ImageType.LOGO)

        fun still(episode: BaseItem) = imageUrlService.getItemImageUrl(episode, ImageType.PRIMARY, fillWidth = 726, useSeriesForPrimary = false)

        /** "S2:E5" */
        fun code(episode: BaseItem) = "S${episode.data.parentIndexNumber ?: 0}:E${episode.data.indexNumber ?: 0}"

        fun timeLeft(item: BaseItem): String {
            val runtime = item.data.runTimeTicks ?: 0
            val position = item.data.userData?.playbackPositionTicks ?: 0
            return duration((runtime - position).coerceAtLeast(0))
        }

        /** Minutes to the end of an episode, from where it was left. */
        fun minutesLeft(episode: BaseItem): Int? {
            val runtime = episode.data.runTimeTicks?.takeIf { it > 0 } ?: return null
            val position = if (episode.played) 0 else episode.data.userData?.playbackPositionTicks ?: 0
            return ((runtime - position).coerceAtLeast(0) / 600_000_000L).toInt()
        }

        fun openPerson(person: Person) = navigationManager.navigateTo(Destination.MediaItem(person.id, BaseItemKind.PERSON))

        fun episodeMeta(episode: BaseItem): String {
            val runtime = episode.data.runTimeTicks?.takeIf { it > 0 }
            val position = episode.data.userData?.playbackPositionTicks ?: 0
            return listOfNotNull(
                runtime?.let { duration(it) },
                if (runtime != null && position > 0 && episode.played.not()) context.getString(R.string.platea_time_left, timeLeft(episode)) else null,
            ).joinToString(" · ")
        }

        fun progress(episode: BaseItem): Float? {
            if (episode.played) return 1f
            val runtime = episode.data.runTimeTicks ?: return null
            val position = episode.data.userData?.playbackPositionTicks ?: 0
            return if (runtime > 0 && position > 0) position.toFloat() / runtime else null
        }

        private fun meta(
            series: BaseItem,
            seasonCount: Int,
        ): List<String> {
            val start = series.data.productionYear
            val end = series.data.endDate?.year
            return listOfNotNull(
                start?.let { if (end != null && end != it) "$it–$end" else it.toString() },
                seasonCount.takeIf { it > 0 }?.let { context.resources.getQuantityString(R.plurals.platea_seasons, it, it) },
                series.data.genres?.take(2)?.joinToString(", ")?.takeIf { it.isNotBlank() },
                series.data.officialRating?.substringAfter('-'),
                series.data.communityRating?.let { "★ " + String.format(java.util.Locale.ITALY, "%.1f", it) },
            )
        }

        private fun duration(ticks: Long): String {
            val totalMin = (ticks / 600_000_000L).toInt()
            val h = totalMin / 60
            val m = totalMin % 60
            return if (h > 0) "$h h $m min" else "$m min"
        }
    }
