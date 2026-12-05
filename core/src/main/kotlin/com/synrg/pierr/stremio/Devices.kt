package com.synrg.pierr.stremio

import androidx.compose.runtime.Immutable
import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.ProgressEntry
import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.data.SettingsRepository
import com.synrg.pierr.downloads.DownloadItem
import com.synrg.pierr.downloads.DownloadStatus
import com.synrg.pierr.downloads.Downloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.util.UUID

/** Another Pierr signed in to the same Stremio account. [platform] is "android" or "windows". */
@Immutable
data class Device(val id: String, val name: String, val platform: String, val seen: Long) {
    val computer: Boolean get() = platform == "windows"
}

/**
 * "Download on…": the account's devices, and downloads one of them sends to another. No server of
 * its own: like [SharedStream], each record is a hidden library item (type "other", removed, so
 * Stremio's clients don't show it) with its JSON in the name, since Stremio drops unknown fields
 * and refuses other collections.
 *
 * - `pierr-device:<device id>`: a Pierr install, `{"v":1,"name","platform","seen","accepts"}`;
 *   written when it changes and at most once a day otherwise.
 * - `pierr-send:<device id>:<progress key>`: a download for that device ([Sent]); the device
 *   queues it on its next pull and writes it back with `done`. One per device and video, so a
 *   new send replaces the old one and the records don't pile up.
 *
 * Same format as Pierr for Windows (src/stremio/Devices.cpp).
 */
class Devices(
    private val account: StremioAccount,
    private val settings: SettingsRepository,
    private val downloads: Downloads,
    private val scope: CoroutineScope,
    private val platform: String,
    private val defaultName: () -> String,
) {
    /** A device's card in the account. */
    @Serializable
    data class Card(val v: Int = 1, val name: String = "", val platform: String = "", val seen: Long = 0, val accepts: Boolean = true)

    /** A download sent to a device: the video, what to show for it, and the source. */
    @Serializable
    data class Sent(
        val v: Int = 1,
        /** The sending device's name. */
        val from: String = "",
        val at: Long = 0,
        val done: Boolean = false,
        /** "movie" or "series", as Stremio. */
        val type: String,
        val tmdbId: Int,
        val imdbId: String? = null,
        val season: Int? = null,
        val episode: Int? = null,
        val title: String,
        val episodeTitle: String? = null,
        val poster: String? = null,
        val backdrop: String? = null,
        val still: String? = null,
        val stream: SavedStream,
    )

    /** A download that came in from [from], already queued here. */
    class Received(val item: DownloadItem, val from: String)

    private val _others = MutableStateFlow<List<Device>>(emptyList())
    /** The account's other devices that take downloads, newest first (from the last pull). */
    val others: StateFlow<List<Device>> = _others

    /** Set by the platform: downloads that came in from another device (to say so). */
    var onReceived: ((List<Received>) -> Unit)? = null

    private var announceJob: Job? = null

    /** This install's id, made on first use. */
    val id: String
        get() = settings.current.deviceId.ifEmpty {
            val made = UUID.randomUUID().toString()
            settings.update { s -> if (s.deviceId.isEmpty()) s.copy(deviceId = made) else s }
            settings.current.deviceId
        }

    /** The name the other devices show for this one. */
    val name: String get() = settings.current.deviceName.trim().ifEmpty(defaultName)

    /**
     * From a pull, with every library item: refreshes [others], writes this device's card when it
     * changed or is a day old, and queues the downloads sent here.
     */
    suspend fun onLibrary(items: List<JsonObject>) {
        if (settings.current.stremioAuthKey == null) return
        val me = id
        val now = System.currentTimeMillis()
        val writes = mutableListOf<JsonObject>()

        val cards = cards(items)
        _others.value = others(cards, me, now)

        val mine = cards[me]
        if (mine == null || mine.name != name || mine.accepts != settings.current.receiveDownloads || now - mine.seen > CARD_REFRESH_MS) {
            writes += cardItem(now)
        }

        val received = mutableListOf<Received>()
        pending(items, me, now).forEach { (itemId, sent) ->
            val item = sent.toItem()
            if (item != null && settings.current.receiveDownloads) {
                val existing = downloads.get(item.id)
                // Already here with the same source (a pull before the "done" got through): leave it be.
                val same = existing != null && existing.status != DownloadStatus.Failed && sameSource(existing.stream, item.stream)
                if (!same) {
                    downloads.add(item)
                    received += Received(item, sent.from)
                }
            }
            writes += sendItem(itemId, sent.copy(done = true))
        }

        runCatching { account.libraryPut(writes) }
        if (received.isNotEmpty()) onReceived?.invoke(received)
    }

    /** Sends [item]'s video and source to [device], which starts it on its next pull. */
    suspend fun send(device: Device, item: DownloadItem) {
        val sent = Sent(
            from = name,
            at = System.currentTimeMillis(),
            type = item.type.stremio,
            tmdbId = item.tmdbId,
            imdbId = item.imdbId,
            season = item.season,
            episode = item.episode,
            title = item.title,
            episodeTitle = item.episodeTitle,
            poster = item.poster,
            backdrop = item.backdrop,
            still = item.still,
            stream = item.stream,
        )
        account.libraryPut(listOf(sendItem(SEND + device.id + ":" + item.id, sent)))
    }

    /** The name or the "accepts downloads" switch changed: tell the other devices, once typing stops. */
    fun announce() {
        if (settings.current.stremioAuthKey == null) return
        announceJob?.cancel()
        announceJob = scope.launch {
            delay(2_000)
            runCatching { account.libraryPut(listOf(cardItem(System.currentTimeMillis()))) }
        }
    }

    private fun cardItem(now: Long) = hidden(
        DEVICE + id,
        json.encodeToString(Card.serializer(), Card(name = name, platform = platform, seen = now, accepts = settings.current.receiveDownloads)),
        now,
    )

    private fun sendItem(itemId: String, sent: Sent) = hidden(itemId, json.encodeToString(Sent.serializer(), sent), System.currentTimeMillis())

    companion object {
        const val DEVICE = "pierr-device:"
        const val SEND = "pierr-send:"

        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

        /** Devices not seen for this long drop out of "Download on…". */
        private const val SHOWN_MS = 60L * 24 * 3600_000
        private const val CARD_REFRESH_MS = 24L * 3600_000
        /** A send older than this is not started any more. */
        private const val SEND_WINDOW_MS = 7L * 24 * 3600_000

        /** Every device card in the library, by device id. */
        fun cards(items: List<JsonObject>): Map<String, Card> = items.mapNotNull { o ->
            val itemId = o.string("_id")?.takeIf { it.startsWith(DEVICE) } ?: return@mapNotNull null
            val card = o.string("name")?.let { runCatching { json.decodeFromString(Card.serializer(), it) }.getOrNull() } ?: return@mapNotNull null
            itemId.removePrefix(DEVICE) to card
        }.toMap()

        /** The devices other than [me] that take downloads and were seen lately, newest first. */
        fun others(cards: Map<String, Card>, me: String, now: Long): List<Device> = cards.entries
            .filter { (deviceId, card) -> deviceId != me && card.accepts && card.name.isNotBlank() && now - card.seen < SHOWN_MS }
            .sortedByDescending { it.value.seen }
            // A reinstall leaves its old card behind under the same name: the newest one stands.
            .distinctBy { (_, card) -> card.platform + "\u0000" + card.name }
            .map { (deviceId, card) -> Device(deviceId, card.name, card.platform, card.seen) }

        /** The downloads sent to [me] not started yet (not done, under a week old), with their item ids. */
        fun pending(items: List<JsonObject>, me: String, now: Long): List<Pair<String, Sent>> = items.mapNotNull { o ->
            val itemId = o.string("_id")?.takeIf { it.startsWith("$SEND$me:") } ?: return@mapNotNull null
            val sent = o.string("name")?.let { runCatching { json.decodeFromString(Sent.serializer(), it) }.getOrNull() } ?: return@mapNotNull null
            if (sent.done || now - sent.at > SEND_WINDOW_MS) null else itemId to sent
        }

        /** What a send asks for, as a download here; null for something unusable (a series without its episode). */
        fun Sent.toItem(): DownloadItem? {
            val mediaType = MediaType.entries.firstOrNull { it.stremio == type } ?: return null
            if (mediaType == MediaType.Tv && (season == null || episode == null)) return null
            return DownloadItem(
                id = ProgressEntry.key(mediaType, tmdbId, season, episode),
                type = mediaType, tmdbId = tmdbId, imdbId = imdbId, season = season, episode = episode,
                title = title, episodeTitle = episodeTitle, poster = poster, backdrop = backdrop, still = still,
                stream = stream,
            )
        }

        /** The same video from the same place: the torrent and its file, or the link. */
        fun sameSource(a: SavedStream, b: SavedStream): Boolean =
            if (a.infoHash != null || b.infoHash != null) a.infoHash.equals(b.infoHash, ignoreCase = true) && a.fileIdx == b.fileIdx
            else a.url == b.url

        /** A library item Stremio keeps but its clients don't show, holding [name]. */
        private fun hidden(id: String, name: String, now: Long): JsonObject {
            val iso = Instant.ofEpochMilli(now).toString()
            return buildJsonObject {
                put("_id", id)
                put("name", name)
                put("type", "other")
                put("poster", "")
                put("posterShape", "poster")
                put("removed", true)
                put("temp", false)
                put("_ctime", iso)
                put("_mtime", iso)
                putJsonObject("state") {
                    put("lastWatched", iso)
                    put("timeWatched", 0)
                    put("timeOffset", 0)
                    put("overallTimeWatched", 0)
                    put("timesWatched", 0)
                    put("flaggedWatched", 0)
                    put("duration", 0)
                    put("noNotif", true)
                }
            }
        }

        private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
