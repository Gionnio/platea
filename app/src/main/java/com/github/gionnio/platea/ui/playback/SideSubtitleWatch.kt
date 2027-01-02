package com.github.gionnio.platea.ui.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.io.IOException

/**
 * Notices a subtitle file, loaded next to the video, that the server cannot give. The player would keep asking for
 * it while the video waits: after a few tries [onLost] is called, so the title can go on without it.
 */
@OptIn(UnstableApi::class)
class SideSubtitleWatch(
    private val player: () -> Player,
    private val onLost: () -> Unit,
) : AnalyticsListener {
    private var uri: Uri? = null
    private var failures = 0

    override fun onLoadError(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean,
    ) = onError(loadEventInfo.dataSpec.uri, error)

    fun onError(
        failed: Uri,
        error: IOException,
    ) {
        val wanted =
            player()
                .currentMediaItem
                ?.localConfiguration
                ?.subtitleConfigurations
                .orEmpty()
        if (wanted.none { it.uri == failed }) return
        if (uri != failed) {
            uri = failed
            failures = 0
        }
        failures++
        // An answer like 404 or 500 will not change; a slow network or a long extraction deserves more patience
        val limit = if (error is HttpDataSource.InvalidResponseCodeException) REFUSED_LIMIT else NETWORK_LIMIT
        if (failures >= limit) {
            uri = null
            onLost()
        }
    }

    companion object {
        const val REFUSED_LIMIT = 2
        const val NETWORK_LIMIT = 5
    }
}
