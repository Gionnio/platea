package com.github.gionnio.platea.library

import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import com.github.gionnio.platea.PlateaPreferences
import com.github.gionnio.platea.preferences.AppPreferences
import com.github.gionnio.platea.preferences.PlateaLibraryOrder
import com.sun.net.httpserver.HttpServer
import io.mockk.every
import io.mockk.mockk
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.flowOf
import org.jellyfin.sdk.createJellyfin
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.api.client.util.ApiSerializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibraryOrderTest {
    private val library = List(1300) { BaseItemDto(id = UUID(0, it.toLong()), type = BaseItemKind.MOVIE, mediaType = MediaType.VIDEO, name = "Title $it") }
    private val asked = CopyOnWriteArrayList<Map<String, String>>()

    /** Start index the server fails on, once. */
    @Volatile private var failAt = -1
    private lateinit var server: HttpServer

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call ->
            val query =
                call.requestURI.query
                    .orEmpty()
                    .split("&")
                    .groupBy({ it.substringBefore("=").lowercase() }, { it.substringAfter("=") })
                    .mapValues { it.value.joinToString(",") }
            val from = query["startindex"]?.toInt()
            if (from == null || from == failAt) {
                failAt = if (from == failAt) -1 else failAt
                call.sendResponseHeaders(500, -1)
            } else {
                asked += query
                val page = library.drop(from).take(query.getValue("limit").toInt())
                val body = ApiSerializer.json.encodeToString(BaseItemDtoQueryResult.serializer(), BaseItemDtoQueryResult(page, library.size, from)).toByteArray()
                call.responseHeaders.add("Content-Type", "application/json")
                call.sendResponseHeaders(200, body.size.toLong())
                call.responseBody.write(body)
            }
            call.close()
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun open(preferences: AppPreferences): PlateaLibraryViewModel {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val api =
            createJellyfin {
                this.context = context
                clientInfo = ClientInfo("t", "1")
                deviceInfo = DeviceInfo("t", "t")
            }.createApi(baseUrl = "http://127.0.0.1:${server.address.port}")
        val store = mockk<DataStore<AppPreferences>> { every { data } returns flowOf(preferences) }
        return PlateaLibraryViewModel(
            context,
            api,
            mockk(relaxed = true) {
                every { currentUserDto } returns null
                every { currentUser } returns null
            },
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            store,
            mockk(relaxed = true),
            UUID(1, 1),
            CollectionType.MOVIES,
        )
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!condition()) {
            assertTrue("timed out", System.currentTimeMillis() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `without a choice a library opens by title, complete`() {
        val vm = open(AppPreferences.getDefaultInstance())
        waitFor { vm.state.value.items.size == library.size }
        assertEquals(LibrarySort.TITLE, vm.state.value.sort)
        assertEquals(library.map { it.id }, vm.state.value.items.map { it.id })
        assertTrue(asked.all { it["sortby"]!!.startsWith("SortName") })
        assertEquals(listOf("0", "120", "620", "1120"), asked.map { it["startindex"] })
    }

    @Test
    fun `the order chosen in the settings is used`() {
        val vm = open(PlateaPreferences.LibraryOrder.setter(AppPreferences.getDefaultInstance(), PlateaLibraryOrder.LIBRARY_BY_ADDED))
        waitFor { vm.state.value.items.isNotEmpty() }
        assertEquals(LibrarySort.ADDED, vm.state.value.sort)
        assertTrue(asked.all { it["sortby"]!!.startsWith("DateCreated") && it["startindex"] == "0" })
    }

    @Test
    fun `a failed block is asked again while scrolling`() {
        failAt = 620
        val vm = open(AppPreferences.getDefaultInstance())
        waitFor { vm.state.value.items.size == 620 && failAt == -1 }
        waitFor {
            vm.onVisible(610)
            vm.state.value.items.size == library.size
        }
        assertEquals(library.map { it.id }, vm.state.value.items.map { it.id })
    }

    @Test
    fun `every choice of the settings has its order`() {
        val pref = PlateaPreferences.LibraryOrder
        val orders =
            (0..3).map { i ->
                val saved = pref.setter(AppPreferences.getDefaultInstance(), pref.indexToValue(i))
                assertEquals(i, pref.valueToIndex(pref.getter(saved)))
                LibrarySort.of(pref.getter(saved))
            }
        assertEquals(listOf(LibrarySort.TITLE, LibrarySort.ADDED, LibrarySort.YEAR, LibrarySort.RATING), orders)
    }
}
