package com.github.gionnio.platea.details

import com.github.gionnio.platea.data.model.TrackIndex
import java.util.Locale
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleChoicesTest {
    private fun track(
        index: Int,
        language: String?,
        type: MediaStreamType = MediaStreamType.SUBTITLE,
        forced: Boolean = false,
        title: String? = null,
        codec: String? = null,
        channels: Int? = null,
        profile: String? = null,
    ) = MediaStream(
        type = type,
        language = language,
        isDefault = false,
        isForced = forced,
        isHearingImpaired = false,
        isInterlaced = false,
        index = index,
        isExternal = false,
        isTextSubtitleStream = true,
        supportsExternalStream = true,
        isOriginal = true,
        title = title,
        codec = codec,
        channels = channels,
        profile = profile,
    )

    private val audio = track(1, "ita", MediaStreamType.AUDIO)

    private fun SubtitleChoices.indexes() = tracks.map { it.index }

    @Test
    fun `the only forced track and forced only are one choice`() {
        val streams = listOf(audio, track(2, "ita", forced = true), track(3, "eng"))
        val choices = SubtitleChoices.of(streams, audioIndex = 1, subtitleIndex = 2)
        assertTrue(choices.forcedOnly)
        assertEquals(listOf(3), choices.indexes())
        assertEquals(TrackIndex.ONLY_FORCED, choices.selected)
        assertEquals(TrackIndex.ONLY_FORCED, SubtitleChoices.of(streams, 1, TrackIndex.ONLY_FORCED).selected)
    }

    @Test
    fun `a forced track without language is one choice too`() {
        assertEquals(emptyList<Int>(), SubtitleChoices.of(listOf(audio, track(2, null, forced = true)), 1, 2).indexes())
        assertEquals(emptyList<Int>(), SubtitleChoices.of(listOf(audio, track(2, "und", forced = true)), 1, 2).indexes())
    }

    @Test
    fun `a forced track in another language stays reachable`() {
        val choices = SubtitleChoices.of(listOf(audio, track(2, "eng", forced = true)), 1, 2)
        assertEquals(listOf(2), choices.indexes())
        assertEquals(2, choices.selected)
    }

    @Test
    fun `several forced tracks are all listed`() {
        val choices = SubtitleChoices.of(listOf(audio, track(2, "ita", forced = true), track(3, "eng", forced = true)), 1, 3)
        assertEquals(listOf(2, 3), choices.indexes())
        assertEquals(3, choices.selected)
    }

    @Test
    fun `a signs track keeps the forced one in the list`() {
        val choices = SubtitleChoices.of(listOf(audio, track(2, "ita", title = "Signs & Songs"), track(3, "ita", forced = true)), 1, 3)
        assertEquals(listOf(2, 3), choices.indexes())
    }

    @Test
    fun `without forced tracks only none and the tracks`() {
        val choices = SubtitleChoices.of(listOf(audio, track(2, "ita")), 1, TrackIndex.DISABLED)
        assertFalse(choices.forcedOnly)
        assertEquals(listOf(2), choices.indexes())
        assertEquals(TrackIndex.DISABLED, choices.selected)
        assertEquals(TrackIndex.DISABLED, SubtitleChoices.of(emptyList(), null, TrackIndex.UNSPECIFIED).selected)
    }

    @Test
    fun `audio tracks have the names people know`() {
        fun name(
            codec: String,
            channels: Int,
            profile: String? = null,
        ) = TrackFormat.audioName(track(1, "ita", MediaStreamType.AUDIO, codec = codec, channels = channels, profile = profile))
        assertEquals("Dolby Digital Plus 5.1", name("eac3", 6))
        assertEquals("Dolby Digital 5.1", name("ac3", 6))
        assertEquals("Dolby TrueHD Atmos 7.1", name("truehd", 8, "Dolby TrueHD + Dolby Atmos"))
        assertEquals("DTS-HD Master Audio 5.1", name("dts", 6, "DTS-HD MA"))
        assertEquals("AAC 2.0", name("aac", 2))
    }

    @Test
    fun `both variants of a language code have a name`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ITALIAN)
            assertEquals(listOf("Francese", "Francese", "Tedesco", "Tedesco", "Italiano", "Italiano"), listOf("fra", "fre", "deu", "ger", "ita", "it").map { TrackFormat.language(it) })
            assertEquals(null, TrackFormat.language("und"))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `titles that only repeat the language are left out`() {
        fun extra(
            language: String,
            title: String,
        ) = TrackFormat.extraTitle(track(1, language, title = title))
        assertEquals(listOf(null, null, null), listOf(extra("ita", "Italian"), extra("fra", "Français"), extra("ger", "German")))
        assertEquals("SDH", extra("eng", "SDH"))
        assertEquals("Italian", extra("eng", "Italian"))
    }
}
