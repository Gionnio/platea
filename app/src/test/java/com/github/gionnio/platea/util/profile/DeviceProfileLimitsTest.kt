package com.github.gionnio.platea.util.profile

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaFormat
import android.util.Size
import androidx.test.core.app.ApplicationProvider
import com.github.gionnio.platea.engine.AudioCapabilities
import com.github.gionnio.platea.engine.DeviceCapabilities
import com.github.gionnio.platea.engine.DisplayCapabilities
import com.github.gionnio.platea.engine.ProfilePolicy
import com.github.gionnio.platea.engine.VideoCapabilities
import com.github.gionnio.platea.engine.capability.AndroidCapabilityService
import com.github.gionnio.platea.engine.profile.PlateaProfileBuilder
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DeviceProfileLimitsTest {
    private val hevc = MediaFormat.MIMETYPE_VIDEO_HEVC
    private val av1 = MediaFormat.MIMETYPE_VIDEO_AV1

    @After
    fun reset() = ShadowMediaCodecList.reset()

    private fun decoder(
        name: String,
        mime: String,
        width: Int,
        height: Int,
        hardware: Boolean,
    ) {
        val format =
            MediaFormat.createVideoFormat(mime, width, height).apply {
                setString("size-range", "2x2-${width}x$height")
                setString("alignment", "2x2")
                setString("block-size", "2x2")
            }
        val capabilities =
            MediaCodecInfoBuilder.CodecCapabilitiesBuilder
                .newBuilder()
                .setMediaFormat(format)
                .setProfileLevels(arrayOf())
                .setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatYUV420Flexible))
                .build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder
                .newBuilder()
                .setName(name)
                .setIsHardwareAccelerated(hardware)
                .setIsSoftwareOnly(!hardware)
                .setCapabilities(capabilities)
                .build(),
        )
    }

    private fun codecs() = MediaCodecCapabilitiesTest(ApplicationProvider.getApplicationContext())

    private fun engine() = runBlocking { AndroidCapabilityService(ApplicationProvider.getApplicationContext()).get() }

    @Test
    fun `the hardware decoder sets the largest picture`() {
        decoder("c2.hw.hevc", hevc, 1920, 1088, hardware = true)
        decoder("c2.android.hevc", hevc, 4096, 4096, hardware = false)
        assertEquals(Size(1920, 1088), codecs().getMaxResolution(hevc))
        assertEquals(1920 to 1088, engine().video.let { it.maxWidth to it.maxHeight })
    }

    @Test
    fun `a software decoder counts when it is the only one`() {
        decoder("c2.android.hevc", hevc, 4096, 4096, hardware = false)
        assertEquals(Size(4096, 4096), codecs().getMaxResolution(hevc))
        assertEquals(4096 to 4096, engine().video.let { it.maxWidth to it.maxHeight })
    }

    @Test
    fun `software AV1 does not count`() {
        decoder("c2.android.av1", av1, 2048, 2048, hardware = false)
        assertFalse(codecs().supportsAV1())
        assertFalse(engine().video.av1)
    }

    @Test
    fun `hardware AV1 counts`() {
        decoder("c2.hw.av1", av1, 3840, 2160, hardware = true)
        assertTrue(codecs().supportsAV1())
        assertTrue(engine().video.av1)
    }

    private fun DeviceProfile.audioLimit() = transcodingProfiles.single { it.type == DlnaProfileType.VIDEO }.maxAudioChannels

    @Test
    fun `converted videos keep their surround channels`() {
        val device =
            DeviceCapabilities(
                model = "x",
                firmware = "x",
                video = VideoCapabilities(true, true, true, true, true, false, false, false, emptyList(), 3840, 2160),
                display = DisplayCapabilities(true, true, true, true, emptyList()),
                audio = AudioCapabilities(true, true, true, false, false, false, 8),
                appliedOverrides = emptyList(),
                computedAtMillis = 0,
            )
        val policy =
            ProfilePolicy(
                maxBitrate = null,
                clientRendersImageSubtitles = true,
                clientRendersAss = true,
                softwareAudioDecoder = true,
                allowDolbyVisionEnhancementLayer = false,
                excludeDolbyVisionWithHdr10Plus = false,
                serverVersion = null,
            )
        assertEquals("8", PlateaProfileBuilder().build(device, policy).audioLimit())
        for (ac3 in listOf(true, false)) {
            assertEquals("8", upstream(downmix = false, ac3).audioLimit())
            assertEquals("2", upstream(downmix = true, ac3).audioLimit())
        }
    }

    private fun upstream(
        downmix: Boolean,
        preferAc3: Boolean,
    ) = createDeviceProfile(
        mediaTest = codecs(),
        maxBitrate = 100_000_000,
        isAC3Enabled = true,
        downMixAudio = downmix,
        assDirectPlay = true,
        pgsDirectPlay = true,
        dolbyVisionELDirectPlay = false,
        decodeAv1 = false,
        preferAc3ForSurround = preferAc3,
    )
}
