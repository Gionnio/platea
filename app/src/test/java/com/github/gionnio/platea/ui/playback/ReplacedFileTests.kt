package com.github.gionnio.platea.ui.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.github.gionnio.platea.data.model.TrackIndex
import com.github.gionnio.platea.test.TestTracks
import com.github.gionnio.platea.ui.nav.Destination
import com.github.gionnio.platea.ui.successResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackInfoResponse
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A film replaced on the server, which still describes the old file: 2 audio and 35 subtitle tracks, now 1 and 1. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
class ReplacedFileTests : PlaybackViewModelTestBase() {
    private fun described(
        container: String = "mkv",
        subtitleCodec: String = "subrip",
    ): MediaSourceInfo {
        val source = TestTracks.Builder().addVideo().addAudio(2).addSubtitle(35).buildMediaSourceInfo()
        return source.copy(
            container = container,
            mediaStreams =
                source.mediaStreams!!.map {
                    it.copy(
                        codec =
                            when (it.type) {
                                MediaStreamType.AUDIO -> "aac"
                                MediaStreamType.SUBTITLE -> subtitleCodec
                                else -> "hevc"
                            },
                    )
                },
        )
    }

    private val newFile = TestTracks.Builder().addVideo().addAudio().addSubtitle().buildForExoPlayer().toTracks()

    private fun missing(
        index: Int?,
        type: MediaStreamType,
        source: MediaSourceInfo = described(),
    ) = TrackSelectionUtils.isMissingFromFile(index, type, source, newFile)

    @Test
    fun `Tracks beyond those in the file are missing`() {
        Assert.assertTrue(missing(21, MediaStreamType.SUBTITLE))
        Assert.assertTrue(missing(2, MediaStreamType.AUDIO))
    }

    @Test
    fun `Tracks the file has, no track and unreadable formats are not missing`() {
        Assert.assertFalse(missing(3, MediaStreamType.SUBTITLE))
        Assert.assertFalse(missing(1, MediaStreamType.AUDIO))
        Assert.assertFalse(missing(null, MediaStreamType.SUBTITLE))
        Assert.assertFalse(missing(TrackIndex.DISABLED, MediaStreamType.SUBTITLE))
        // The player may just not expose these: the server can still help
        Assert.assertFalse(missing(21, MediaStreamType.SUBTITLE, described(container = "ts")))
        Assert.assertFalse(missing(21, MediaStreamType.SUBTITLE, described(subtitleCodec = "hdmv_text")))
    }

    private suspend fun TestScope.play(source: MediaSourceInfo): PlaybackViewModel {
        setupPreferences {}
        coEvery { mockUserLibraryApi.getItem(movie.id) } returns successResponse(movie)
        coEvery { mockMediaInfoApi.getPostedPlaybackInfo(any(), any()) } returns
            successResponse(PlaybackInfoResponse(mediaSources = listOf(source), playSessionId = playSessionId))
        every { mockApi.createUrl(any(), any(), any(), any()) } returns "http://localhost:8096/videos/master.m3u8"
        coEvery { mockStreamChoiceService.chooseSource(any(), any()) } returns source
        coEvery { mockStreamChoiceService.chooseAudioStream(any(), any(), any(), any(), any()) } returns source.mediaStreams!![1]
        coEvery { mockStreamChoiceService.chooseSubtitleStream(any(), any(), any(), any(), any(), any()) } returns source.mediaStreams!![21]
        every { mockPlayer.applicationLooper } returns Looper.getMainLooper()
        every { mockPlayer.currentTracks } returns newFile
        every { mockPlayer.trackSelectionParameters } returns TrackSelectionParameters.Builder().build()
        return createViewModel(Destination.Playback(movie.id, 0L))
    }

    private fun TestScope.tracksArrive() {
        val listeners = mutableListOf<Player.Listener>()
        verify { mockPlayer.addListener(capture(listeners)) }
        listeners.filterIsInstance<TracksChangedListener>().last().onTracksChanged(newFile)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        testScheduler.advanceUntilIdle()
    }

    @Test
    fun `A replaced file stays in direct play without the lost subtitles`() =
        runTest(testDispatcher) {
            val viewModel = play(described())
            tracksArrive()

            coVerify(exactly = 1) { mockMediaInfoApi.getPostedPlaybackInfo(any(), any()) }
            verify(exactly = 1) { mockPlayer.setMediaItem(any(), any<Long>()) }
            verify(atLeast = 1) { mockPlayer.trackSelectionParameters = any() }
            Assert.assertEquals(PlayMethod.DIRECT_PLAY, viewModel.state.value.currentPlayback?.playMethod)
        }

    @Test
    fun `Subtitles the player cannot find in other containers are still asked to the server`() =
        runTest(testDispatcher) {
            play(described(container = "ts"))
            tracksArrive()

            coVerify(exactly = 2) { mockMediaInfoApi.getPostedPlaybackInfo(any(), any()) }
        }

    private val subtitle = Uri.parse("http://localhost:8096/Videos/1/Subtitles/21/0/Stream.subrip")
    private val withSubtitle =
        MediaItem
            .Builder()
            .setUri("http://localhost:8096/videos/master.m3u8")
            .setSubtitleConfigurations(
                listOf(MediaItem.SubtitleConfiguration.Builder(subtitle).setMimeType(MimeTypes.APPLICATION_SUBRIP).build()),
            ).build()

    private fun refused() = HttpDataSource.InvalidResponseCodeException(500, null, null, emptyMap(), DataSpec(subtitle), ByteArray(0))

    @Test
    fun `A subtitle file is given up after two refusals, later for network errors`() {
        every { mockPlayer.currentMediaItem } returns withSubtitle
        var lost = 0
        val watch = SideSubtitleWatch({ mockPlayer }) { lost++ }

        watch.onError(Uri.parse("http://localhost:8096/videos/1.ts"), refused())
        watch.onError(Uri.parse("http://localhost:8096/videos/1.ts"), refused())
        watch.onError(subtitle, refused())
        Assert.assertEquals(0, lost)
        watch.onError(subtitle, refused())
        Assert.assertEquals(1, lost)

        repeat(SideSubtitleWatch.NETWORK_LIMIT - 1) { watch.onError(subtitle, IOException("timeout")) }
        Assert.assertEquals(1, lost)
        watch.onError(subtitle, IOException("timeout"))
        Assert.assertEquals(2, lost)
    }

    @Test
    fun `Without its subtitle file the title goes on from the same point`() =
        runTest(testDispatcher) {
            val viewModel = play(described())
            every { mockPlayer.currentMediaItem } returns withSubtitle
            every { mockPlayer.currentPosition } returns 77_000L

            viewModel.dropSideSubtitle()
            testScheduler.advanceUntilIdle()

            val items = mutableListOf<MediaItem>()
            verify { mockPlayer.setMediaItem(capture(items), 77_000L) }
            Assert.assertEquals(withSubtitle.localConfiguration!!.uri, items.last().localConfiguration!!.uri)
            Assert.assertTrue(items.last().localConfiguration!!.subtitleConfigurations.isEmpty())
            Assert.assertEquals(TrackIndex.DISABLED, viewModel.state.value.currentPlayback?.subtitleIndex)
            coVerify(exactly = 1) { mockMediaInfoApi.getPostedPlaybackInfo(any(), any()) }
        }
}
