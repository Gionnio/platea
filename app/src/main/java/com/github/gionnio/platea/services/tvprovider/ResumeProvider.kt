package com.github.gionnio.platea.services.tvprovider

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.core.content.edit
import com.github.gionnio.platea.MainActivity
import com.github.gionnio.platea.data.model.BaseItem
import com.github.gionnio.platea.services.IntentService
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.extensions.ticks
import org.json.JSONArray
import org.json.JSONObject

/**
 * The first titles to go on watching, for Platea Home to show on the TV's home screen.
 *
 * It answers from a small list kept on the TV, so it needs neither the network nor the rest of Platea. Only Platea Home
 * gets it: to any other app the list looks empty.
 */
class ResumeProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val cursor = MatrixCursor(COLUMNS)
        val context = context ?: return cursor
        if (callingPackage != PLATEA_HOME) return cursor
        ResumeList.read(context).forEach { entry ->
            cursor.addRow(
                arrayOf<Any>(
                    entry.title,
                    entry.episode,
                    entry.position,
                    entry.duration,
                    Intent(PLAYBACK)
                        .setComponent(ComponentName(context, MainActivity::class.java))
                        .putExtra("itemId", entry.id)
                        .putExtra(IntentService.INTENT_RESUME, true)
                        .toUri(Intent.URI_INTENT_SCHEME),
                ),
            )
        }
        return cursor
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private companion object {
        const val PLATEA_HOME = "io.github.gionnio.plateahome"
        const val PLAYBACK = "com.github.gionnio.platea.PLAYBACK"
        val COLUMNS = arrayOf("title", "episode", "position", "duration", "intent")
    }
}

/**
 * The list behind [ResumeProvider]
 *
 * It belongs to one profile at a time: with another one, or none, it starts again from empty.
 */
object ResumeList {
    private const val MAX = 4

    data class Entry(
        val id: String,
        val title: String,
        val episode: String,
        val position: Long,
        val duration: Long,
    )

    private fun prefs(context: Context) = context.getSharedPreferences("resume_list", Context.MODE_PRIVATE)

    /**
     * Whose titles may be listed: a user's ID, or null for nobody (signed out, or behind a PIN). A change empties the list.
     */
    @Synchronized
    fun setOwner(
        context: Context,
        userId: String?,
    ) {
        if (prefs(context).getString("owner", null) == userId.orEmpty()) return
        prefs(context).edit { putString("owner", userId.orEmpty()) }
        write(context, emptyList())
    }

    /**
     * Saves the titles of a user, unless the list has gone to another one in the meantime
     */
    @Synchronized
    fun save(
        context: Context,
        userId: String,
        items: List<BaseItem>,
    ) {
        if (prefs(context).getString("owner", userId) != userId) return
        write(context, items.mapNotNull(::entry).take(MAX))
    }

    fun entry(item: BaseItem): Entry? {
        val title = item.title?.takeIf { it.isNotBlank() } ?: return null
        if (item.type != BaseItemKind.EPISODE && item.type != BaseItemKind.MOVIE) return null
        val season = item.data.parentIndexNumber
        val number = item.data.indexNumber
        return Entry(
            id = item.id.toString(),
            title = title,
            episode = if (item.type == BaseItemKind.EPISODE && season != null && number != null) "S$season:E$number" else "",
            position = item.resumeMs,
            duration =
                item.data.runTimeTicks
                    ?.ticks
                    ?.inWholeMilliseconds ?: 0,
        )
    }

    private fun write(
        context: Context,
        entries: List<Entry>,
    ) {
        val json =
            JSONArray(
                entries.map {
                    JSONObject()
                        .put("id", it.id)
                        .put("title", it.title)
                        .put("episode", it.episode)
                        .put("position", it.position)
                        .put("duration", it.duration)
                },
            ).toString()
        if (json == prefs(context).getString("items", "[]")) return
        prefs(context).edit { putString("items", json) }
        context.contentResolver.notifyChange(Uri.parse("content://${context.packageName}.resume/items"), null)
    }

    fun read(context: Context): List<Entry> =
        runCatching {
            val json = JSONArray(prefs(context).getString("items", "[]"))
            List(json.length()) { i ->
                json.getJSONObject(i).let {
                    Entry(it.getString("id"), it.getString("title"), it.getString("episode"), it.getLong("position"), it.getLong("duration"))
                }
            }
        }.getOrDefault(emptyList())
}
