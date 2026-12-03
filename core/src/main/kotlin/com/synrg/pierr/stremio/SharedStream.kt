package com.synrg.pierr.stremio

import com.synrg.pierr.data.SavedStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The source a title was last played with, carried through the Stremio account so another device
 * resumes it with the same one. Stremio drops fields it doesn't know (on the item and in its
 * state) and refuses other collections, so it travels as a hidden library item of its own:
 * `_id` "pierr-stream:<imdb id>", type "other", removed (Stremio's clients don't show it), with
 * the source as JSON in its name. One per title, overwritten by the newest play.
 */
object SharedStream {
    const val PREFIX = "pierr-stream:"

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Serializable
    private data class Payload(val v: Int = 1, val video: String, val stream: SavedStream)

    /** Worth sharing: a link or a torrent, not a file that only exists on this device. */
    fun shareable(stream: SavedStream?): Boolean {
        stream ?: return false
        val url = stream.url
        if (url != null && (url.startsWith("file:") || url.startsWith("content:"))) return false
        return url != null || stream.infoHash != null
    }

    /** The hidden item for [imdb], saying [videoId] ("tt…" or "tt…:season:episode") played with [stream]. */
    fun item(imdb: String, videoId: String, stream: SavedStream, nowIso: String): JsonObject = buildJsonObject {
        put("_id", PREFIX + imdb)
        put("name", json.encodeToString(Payload.serializer(), Payload(video = videoId, stream = stream)))
        put("type", "other")
        put("poster", "")
        put("posterShape", "poster")
        put("removed", true)
        put("temp", false)
        put("_ctime", nowIso)
        put("_mtime", nowIso)
        putJsonObject("state") {
            put("lastWatched", nowIso)
            put("timeWatched", 0)
            put("timeOffset", 0)
            put("overallTimeWatched", 0)
            put("timesWatched", 0)
            put("flaggedWatched", 0)
            put("duration", 0)
            put("noNotif", true)
        }
    }

    /** From the library's items: imdb id -> (video id, source). */
    fun read(items: List<JsonObject>): Map<String, Pair<String, SavedStream>> = items.mapNotNull { o ->
        val id = (o["_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
        if (!id.startsWith(PREFIX)) return@mapNotNull null
        val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
        val payload = runCatching { json.decodeFromString(Payload.serializer(), name) }.getOrNull() ?: return@mapNotNull null
        id.removePrefix(PREFIX) to (payload.video to payload.stream)
    }.toMap()
}
