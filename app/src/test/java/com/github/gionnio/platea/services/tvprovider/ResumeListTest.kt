package com.github.gionnio.platea.services.tvprovider

import com.github.gionnio.platea.data.model.BaseItem
import org.jellyfin.sdk.model.UUID
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
class ResumeListTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun item(
        type: BaseItemKind,
        name: String,
        series: String? = null,
        season: Int? = null,
        episode: Int? = null,
    ) = BaseItem(
        BaseItemDto(
            id = UUID.randomUUID(),
            type = type,
            mediaType = MediaType.VIDEO,
            name = name,
            seriesName = series,
            parentIndexNumber = season,
            indexNumber = episode,
            runTimeTicks = 25 * 60 * 10_000_000L,
        ),
    )

    @Test
    fun `an episode goes by its series and number`() {
        val entry = ResumeList.entry(item(BaseItemKind.EPISODE, "Pilot", "Some series", 2, 5))!!
        assertEquals("Some series", entry.title)
        assertEquals("S2:E5", entry.episode)
        assertEquals(25 * 60 * 1000L, entry.duration)
        assertEquals(0L, entry.position)
    }

    @Test
    fun `only films and episodes are listed`() {
        assertEquals("", ResumeList.entry(item(BaseItemKind.MOVIE, "Some film"))!!.episode)
        assertNull(ResumeList.entry(item(BaseItemKind.AUDIO, "Some song")))
        assertNull(ResumeList.entry(item(BaseItemKind.EPISODE, "No series")))
    }

    @Test
    fun `what is saved is read back, and cleared`() {
        val items = List(6) { item(BaseItemKind.MOVIE, "Film $it") }
        ResumeList.save(context, items)
        assertEquals(listOf("Film 0", "Film 1", "Film 2", "Film 3"), ResumeList.read(context).map { it.title })
        ResumeList.clear(context)
        assertEquals(emptyList<ResumeList.Entry>(), ResumeList.read(context))
    }
}
