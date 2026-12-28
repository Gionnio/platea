package com.github.gionnio.platea.details

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.gionnio.platea.PlaybackEvents
import com.github.gionnio.platea.data.ChosenStreams
import com.github.gionnio.platea.data.ItemPlaybackRepository
import com.github.gionnio.platea.data.model.BaseItem
import com.github.gionnio.platea.data.model.Person
import com.github.gionnio.platea.data.model.Trailer
import com.github.gionnio.platea.services.NavigationManager
import com.github.gionnio.platea.services.StreamChoiceService
import com.github.gionnio.platea.services.TrailerService
import com.github.gionnio.platea.services.UserPreferencesService
import com.github.gionnio.platea.services.WatchedService
import com.github.gionnio.platea.ui.nav.Destination
import com.github.gionnio.platea.util.PlateaDispatchers
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber

data class PlateaMovieState(
    val movie: BaseItem? = null,
    val loading: Boolean = true,
    /** Set when the movie cannot be loaded at all (server unreachable…). */
    val error: String? = null,
    val chosen: ChosenStreams? = null,
    val trailers: List<Trailer> = emptyList(),
    val people: List<Person> = emptyList(),
    /** Collections that contain the movie (sagas). */
    val collections: List<BaseItem> = emptyList(),
    /** Titles of the first collection, in release order. */
    val saga: List<BaseItem> = emptyList(),
)

/**
 * Movie page: the movie, the tracks Platea will play, trailers, cast and the collections it belongs to. Only what the page shows
 * (Wholphin's MovieViewModel also fetched similar titles, Seerr suggestions, extras and delete rights).
 */
@HiltViewModel(assistedFactory = PlateaMovieViewModel.Factory::class)
class PlateaMovieViewModel
    @AssistedInject
    constructor(
        private val api: ApiClient,
        private val navigationManager: NavigationManager,
        private val itemPlaybackRepository: ItemPlaybackRepository,
        private val streamChoiceService: StreamChoiceService,
        private val userPreferencesService: UserPreferencesService,
        private val watchedService: WatchedService,
        @param:ApplicationContext private val context: Context,
        private val trailerService: TrailerService,
        @Assisted val movieId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(movieId: UUID): PlateaMovieViewModel
        }

        private val _state = MutableStateFlow(PlateaMovieState())
        val state: StateFlow<PlateaMovieState> = _state

        init {
            load(everything = true)
            // Progress and watched mark, once the server has recorded where playback stopped
            viewModelScope.launch { PlaybackEvents.stopped.drop(1).collect { load(everything = false) } }
        }

        /** @param everything false: only the movie and its tracks (trailers and cast do not change) */
        fun load(everything: Boolean) {
            viewModelScope.launch(PlateaDispatchers.IO) {
                runCatching {
                    val movie = BaseItem(api.libraryApi.getItem(movieId).content)
                    val chosen = itemPlaybackRepository.getSelectedTracks(movieId, movie, userPreferencesService.getCurrent())
                    _state.update { it.copy(movie = movie, chosen = chosen, loading = false, error = null) }
                    if (everything) {
                        // Cast from the data the movie already carries: no request per person
                        _state.update { it.copy(people = movie.data.people.orEmpty().map { p -> Person.fromDto(context, p, api) }) }
                        // Only trailers stored on the server: online ones would open another app
                        launch {
                            val collections = api.itemCollections(movieId)
                            _state.update { it.copy(collections = collections) }
                            collections.firstOrNull()?.let { c -> loadSaga(c.id) }
                        }
                        launch { runCatching { trailerService.getLocalTrailers(movie) }.onSuccess { local -> _state.update { it.copy(trailers = local) } } }
                    }
                }.onFailure { e ->
                    Timber.w(e, "Movie %s", movieId)
                    _state.update { it.copy(loading = false, error = if (it.movie == null) e.localizedMessage ?: e.javaClass.simpleName else null) }
                }
            }
        }

        private suspend fun loadSaga(collectionId: UUID) {
            runCatching {
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            parentId = collectionId,
                            sortBy = listOf(ItemSortBy.PREMIERE_DATE),
                            sortOrder = listOf(SortOrder.ASCENDING),
                            enableUserData = true,
                        ),
                    ).content.items
                    .map { BaseItem(it) }
            }.onSuccess { items -> _state.update { it.copy(saga = items.distinctBy { i -> i.id }) } }
                .onFailure { Timber.w(it, "Titles of collection %s", collectionId) }
        }

        fun setWatched(played: Boolean) =
            viewModelScope.launch(PlateaDispatchers.IO) {
                runCatching { watchedService.setWatched(movieId, played) }.onFailure { Timber.w(it) }
                load(everything = false)
            }

        fun saveTrackSelection(
            type: MediaStreamType,
            trackIndex: Int,
        ) {
            val movie = _state.value.movie ?: return
            val playback = _state.value.chosen?.itemPlayback
            viewModelScope.launch(PlateaDispatchers.IO) {
                runCatching {
                    val prefs = userPreferencesService.getCurrent()
                    val plc = streamChoiceService.getPlaybackLanguageChoice(movie.data)
                    val saved = itemPlaybackRepository.saveTrackSelection(item = movie, itemPlayback = playback, trackIndex = trackIndex, type = type)
                    _state.update { it.copy(chosen = itemPlaybackRepository.getChosenItemFromPlayback(movie, saved, plc, prefs)) }
                }.onFailure { Timber.w(it, "Track selection") }
            }
        }

        fun navigateTo(destination: Destination) = navigationManager.navigateTo(destination)
    }
