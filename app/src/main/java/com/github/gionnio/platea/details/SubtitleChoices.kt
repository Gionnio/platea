package com.github.gionnio.platea.details

import com.github.gionnio.platea.data.model.TrackIndex
import com.github.gionnio.platea.util.isForcedTrack
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

/**
 * What the subtitle list offers. "Forced only" and the forced track itself would show the same subtitles twice, so
 * the track is left out when it is the only one and "forced only" is certain to find it, whatever the language
 * preferences: same language as the audio, or no language at all (see StreamChoiceService.findForcedTrack).
 */
data class SubtitleChoices(
    /** The file has forced subtitles: offer "forced only". */
    val forcedOnly: Boolean,
    val tracks: List<MediaStream>,
    /** Index of the track in use, [TrackIndex.DISABLED] or [TrackIndex.ONLY_FORCED]. */
    val selected: Int,
) {
    companion object {
        private val NO_LANGUAGE = setOf("", "und", "unknown", "undetermined", "mul", "zxx")

        fun isForced(s: MediaStream) = s.isForcedTrack

        fun of(
            streams: List<MediaStream>,
            audioIndex: Int?,
            subtitleIndex: Int,
        ): SubtitleChoices {
            val subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }
            val forced = subtitles.filter { it.isForcedTrack }
            val audioLanguage = streams.firstOrNull { it.type == MediaStreamType.AUDIO && it.index == audioIndex }?.language
            val same =
                forced.singleOrNull()?.takeIf { f ->
                    val language = f.language.orEmpty().lowercase()
                    (language in NO_LANGUAGE || language == audioLanguage?.lowercase()) && subtitles.none { it !== f && isSigns(it) }
                }
            return SubtitleChoices(
                forcedOnly = forced.isNotEmpty(),
                tracks = subtitles.filter { it !== same },
                selected =
                    when {
                        subtitleIndex == TrackIndex.ONLY_FORCED || (same != null && subtitleIndex == same.index) -> TrackIndex.ONLY_FORCED
                        subtitleIndex < 0 -> TrackIndex.DISABLED
                        else -> subtitleIndex
                    },
            )
        }

        /** "Signs & songs" tracks: "forced only" may pick them before the forced one. */
        private fun isSigns(s: MediaStream) = (s.title ?: s.displayTitle).orEmpty().let { it.contains("signs", true) || it.contains("songs", true) }
    }
}
