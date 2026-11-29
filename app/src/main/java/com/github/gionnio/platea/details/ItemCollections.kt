package com.github.gionnio.platea.details

import com.github.gionnio.platea.data.model.BaseItem
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.ItemFields
import timber.log.Timber
import java.util.UUID

/** The collections that contain a title (Jellyfin 12 endpoint); empty when there are none or the call fails. */
internal suspend fun ApiClient.itemCollections(itemId: UUID): List<BaseItem> =
    runCatching {
        libraryApi
            .getItemCollections(itemId = itemId, fields = listOf(ItemFields.PRIMARY_IMAGE_ASPECT_RATIO))
            .content.items
            .map { BaseItem(it) }
    }.getOrElse {
        Timber.w(it, "Collections of %s", itemId)
        emptyList()
    }

private val collectionSuffix = Regex("""\s*(-\s*)?(Collezione|Collection|Saga)\s*$""", RegexOption.IGNORE_CASE)

/** "Alien - Collezione" → "Alien": the card already says it is a collection. */
internal fun BaseItem.collectionTitle(): String {
    val full = name.orEmpty()
    return full.replace(collectionSuffix, "").ifBlank { full }
}
