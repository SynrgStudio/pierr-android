package com.synrg.pierr.downloads

import androidx.compose.runtime.Immutable
import com.synrg.pierr.core.CoreStrings
import com.synrg.pierr.core.CoreText
import com.synrg.pierr.core.JsonStore
import com.synrg.pierr.core.NetworkMonitor
import com.synrg.pierr.core.await
import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.ProgressEntry
import com.synrg.pierr.data.ProgressRepository
import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.data.SettingsRepository
import com.synrg.pierr.player.Languages
import com.synrg.pierr.player.PlaybackRequest
import com.synrg.pierr.stremio.AddonRepository
import com.synrg.pierr.stremio.StremioSubtitle
import com.synrg.pierr.torrent.TorrentEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@Serializable
enum class DownloadStatus { Queued, Downloading, WaitingWifi, Paused, Done, Failed }

/** A subtitle saved with a download: [url] is the local file, [source] the address it came from. */
@Immutable
@Serializable
data class SavedSubtitle(val url: String, val source: String, val lang: String? = null)

/** One downloaded (or downloading) movie or episode; [id] is its progress key, so one per video. */
@Immutable
@Serializable
data class DownloadItem(
    val id: String,
    val type: MediaType,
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
    val status: DownloadStatus = DownloadStatus.Queued,
    val bytes: Long = 0,
    val total: Long = 0,
    /** Where the finished file is. */
    val file: String? = null,
    val error: String? = null,
    val addedAt: Long = 0,
    val subtitles: List<SavedSubtitle> = emptyList(),
    /**
     * Only the rest of the video: where the saved part starts, as a fraction of the file (0: all of
     * it). The beginning of the file (headers, fonts) is saved too; the part in between is a hole.
     */
    val fromFraction: Float = 0f,
    /** With [fromFraction]: the earliest position safe to play (seeks stop there). */
    val fromMs: Long = 0,
) {
    val partial: Boolean get() = fromFraction > 0f
    val fraction: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
    val active: Boolean get() = status == DownloadStatus.Queued || status == DownloadStatus.Downloading || status == DownloadStatus.WaitingWifi
    val localFile: File? get() = file?.let(::File)?.takeIf { status == DownloadStatus.Done && it.isFile }
    /** What the finished file takes: only the saved part of one with a hole. */
    val savedBytes: Long get() = localFile?.let { if (partial) total else it.length() } ?: 0L

    /** Plays the file, from where the progress says it was left. */
    fun playback(resumeMs: Long = 0) = PlaybackRequest(
        type = type, tmdbId = tmdbId, imdbId = imdbId, season = season, episode = episode,
        title = title, episodeTitle = episodeTitle, poster = poster, backdrop = backdrop, still = still,
        stream = SavedStream(url = "file://" + file, filename = file?.substringAfterLast('/'), addonName = CoreStrings.get(CoreText.DownloadsDownloaded), label = stream.label),
        startPositionMs = resumeMs.coerceAtLeast(fromMs),
        minPositionMs = fromMs,
    )
}

/** Bytes [start, end) of a file. */
data class ByteSpan(val start: Long, val end: Long) {
    val length: Long get() = end - start
}

@Serializable
data class DownloadData(val items: List<DownloadItem> = emptyList())

/** Live numbers for the screen and the notification, not worth saving. */
@Immutable
data class DownloadSpeed(val bps: Long = 0, val peers: Int? = null)

/** What downloads need from the platform. */
interface DownloadHost {
    /** The app's own folder for downloads on the device. */
    val internalDir: File

    /** The app's folder on a removable card, when one is mounted; null without one. */
    fun removableDir(): File?

    /** Makes sure [Downloads.runQueue] is running (on Android, in a foreground service). */
    fun startQueue()
}

/**
 * Saves movies and episodes to watch without internet. Torrents download with librqbit into its
 * cache and, once complete, the file moves to app storage; direct links download with OkHttp,
 * resuming where they stopped. The platform runs [runQueue] ([DownloadHost.startQueue]).
 */
class Downloads(
    private val host: DownloadHost,
    private val store: JsonStore<DownloadData>,
    private val torrents: TorrentEngine,
    private val http: OkHttpClient,
    private val network: NetworkMonitor,
    private val settings: SettingsRepository,
    private val progress: ProgressRepository,
    private val addons: AddonRepository,
) {
    val items: StateFlow<DownloadData> = store.state
    val list get() = store.value.items

    private val _speed = MutableStateFlow<Map<String, DownloadSpeed>>(emptyMap())
    val speed: StateFlow<Map<String, DownloadSpeed>> = _speed

    /** Where new downloads go: the SD card when chosen (and still there), else the phone. */
    val dir: File
        get() = (if (settings.current.downloadStorage == "sd") sdDir() else null)
            ?: host.internalDir.apply { mkdirs() }

    /**
     * The app's own folder on a removable card, when one is mounted. Torrents finish in the
     * engine's cache and are copied there (a rename only works within one storage).
     */
    fun sdDir(): File? = host.removableDir()

    /** Finished since the service last asked (for its "ready to watch" notification). */
    private val finished = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun takeFinished(): List<DownloadItem> {
        val ids = finished.toSet()
        finished.removeAll(ids)
        return store.value.items.filter { it.id in ids && it.status == DownloadStatus.Done }
    }

    fun get(id: String): DownloadItem? = store.value.items.firstOrNull { it.id == id }

    /** The finished download of a video, if its file is still there. */
    fun local(key: String): DownloadItem? = get(key)?.takeIf { it.localFile != null }

    fun add(item: DownloadItem) {
        val previous = get(item.id)
        if (previous != null) deleteFiles(previous)
        store.update { d -> d.copy(items = d.items.filterNot { it.id == item.id } + item.copy(status = DownloadStatus.Queued, addedAt = System.currentTimeMillis())) }
        store.flushNow()
        startService()
    }

    fun pause(id: String) = setStatus(id, DownloadStatus.Paused)

    fun resume(id: String) {
        setStatus(id, DownloadStatus.Queued)
        startService()
    }

    fun remove(id: String) {
        val item = get(id) ?: return
        store.update { d -> d.copy(items = d.items.filterNot { it.id == id }) }
        store.flushNow()
        deleteFiles(item)
    }

    /** After a reboot or an update: carry on with what was left halfway. */
    fun resumePending() {
        if (store.value.items.any { it.active }) startService()
    }

    private fun startService() = host.startQueue()

    private fun setStatus(id: String, status: DownloadStatus, error: String? = null) =
        store.update { d -> d.copy(items = d.items.map { if (it.id == id) it.copy(status = status, error = error) else it }) }

    private fun updateItem(id: String, transform: (DownloadItem) -> DownloadItem) =
        store.update { d -> d.copy(items = d.items.map { if (it.id == id) transform(it) else it }) }

    private fun deleteFiles(item: DownloadItem) {
        item.file?.let { File(it).delete() }
        partFile(item).delete()
        item.subtitles.forEach { File(it.url.removePrefix("file://")).delete() }
    }

    /** The original address of a subtitle saved with a download (or [url] itself). */
    fun subtitleSource(url: String): String =
        if (!url.startsWith("file://")) url
        else store.value.items.firstNotNullOfOrNull { d -> d.subtitles.firstOrNull { it.url == url }?.source } ?: url

    /**
     * Keeps subtitles for watching offline: the internet one picked for this video, and the best
     * few in the title's subtitle language. Done while there is internet, before the video itself.
     */
    private suspend fun saveSubtitles(item: DownloadItem) {
        if (item.subtitles.isNotEmpty()) return
        val imdb = item.imdbId ?: return
        val stremioId = if (item.season != null && item.episode != null) "$imdb:${item.season}:${item.episode}" else imdb
        val pref = progress.trackPref(item.type, item.tmdbId)
        val lang = pref?.subtitle ?: settings.current.subtitleLanguage
        val chosen = pref?.subtitleChoice?.takeIf { it.video == item.id && it.externalUrl != null }
        val all = runCatching { addons.subtitles(item.type.stremio, stremioId) }.getOrDefault(emptyList())
        val picks = buildList {
            chosen?.let { c -> add(all.firstOrNull { it.url == c.externalUrl } ?: StremioSubtitle(c.externalId, c.externalUrl!!, c.language)) }
            if (lang.isNotEmpty()) addAll(all.filter { Languages.matches(it.lang, lang) }.take(3))
        }.distinctBy { it.url }.take(4)
        val saved = picks.mapIndexedNotNull { i, sub ->
            runCatching {
                val ext = sub.url.substringBefore('?').substringAfterLast('.', "").lowercase().takeIf { it in setOf("srt", "vtt", "ass", "ssa") } ?: "srt"
                val file = File(dir, "${safeName(item)}.sub$i.$ext")
                val response = http.newCall(Request.Builder().url(sub.url).build()).await()
                response.use { res ->
                    if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                    withContext(Dispatchers.IO) { file.outputStream().use { res.body.byteStream().copyTo(it) } }
                }
                SavedSubtitle("file://" + file.absolutePath, sub.url, sub.lang)
            }.getOrNull()
        }
        if (saved.isNotEmpty()) updateItem(item.id) { it.copy(subtitles = saved) }
    }

    private fun partFile(item: DownloadItem) = File(dir, safeName(item) + ".part")

    private fun safeName(item: DownloadItem) = item.id.replace(':', '_')

    // --- The queue (the platform runs it: DownloadService on Android) --------------------------

    /** Downloads one item at a time until nothing is left to do. */
    suspend fun runQueue(onUpdate: () -> Unit) {
        while (currentCoroutineContext().isActive) {
            val next = store.value.items.firstOrNull { it.status == DownloadStatus.Downloading || it.status == DownloadStatus.WaitingWifi }
                ?: store.value.items.firstOrNull { it.status == DownloadStatus.Queued }
                ?: break
            if (settings.current.downloadWifiOnly && network.current.metered) {
                store.value.items.filter { it.active }.forEach { setStatus(it.id, DownloadStatus.WaitingWifi) }
                onUpdate()
                // Re-checked every half minute too: the setting may be switched off meanwhile.
                withTimeoutOrNull(30_000) { network.state.first { !it.metered } }
                continue
            }
            setStatus(next.id, DownloadStatus.Downloading)
            onUpdate()
            runCatching { saveSubtitles(next) }
            try {
                val torrent = next.stream.url == null && next.stream.infoHash != null
                when {
                    torrent && next.partial -> downloadTorrentPart(next, onUpdate)
                    torrent -> downloadTorrent(next, onUpdate)
                    next.partial -> downloadHttpPart(next, onUpdate)
                    else -> downloadHttp(next, onUpdate)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (get(next.id)?.status == DownloadStatus.Downloading) {
                    setStatus(next.id, DownloadStatus.Failed, e.message ?: CoreStrings.get(CoreText.DownloadsFailed))
                }
            }
            _speed.value = _speed.value - next.id
            store.flushNow()
            onUpdate()
        }
    }

    /** True while this item should keep going (not paused, removed or waiting for Wi-Fi). */
    private fun stillWanted(id: String): Boolean {
        val item = get(id) ?: return false
        if (item.status != DownloadStatus.Downloading) return false
        if (settings.current.downloadWifiOnly && network.current.metered) {
            setStatus(id, DownloadStatus.WaitingWifi)
            return false
        }
        return true
    }

    private suspend fun downloadTorrent(item: DownloadItem, onUpdate: () -> Unit) {
        val torrent = torrents.openForDownload(item.stream)
        var lastUpdate = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!stillWanted(item.id)) {
                torrents.pause(torrent.torrentId)
                return
            }
            val p = runCatching { torrents.fileProgress(torrent.torrentId, torrent.fileIdx) }.getOrNull()
            if (p != null) {
                updateItem(item.id) { it.copy(bytes = p.done, total = p.total) }
                _speed.value = _speed.value + (item.id to DownloadSpeed(p.downloadBps, p.peers))
                if (System.currentTimeMillis() - lastUpdate > 1_500) {
                    lastUpdate = System.currentTimeMillis()
                    onUpdate()
                }
                val source = p.file
                if (p.complete && source != null && source.isFile) {
                    // Being watched right now (same source): moving the file would cut the stream.
                    while (torrents.isStreaming(torrent.torrentId)) delay(2_000)
                    torrents.forget(torrent.torrentId)
                    val target = File(dir, safeName(item) + "." + source.extension.ifEmpty { "mkv" })
                    withContext(Dispatchers.IO) {
                        target.delete()
                        // Same filesystem as the cache: a rename, not a copy.
                        if (!source.renameTo(target)) {
                            source.copyTo(target, overwrite = true)
                            source.delete()
                        }
                    }
                    updateItem(item.id) { it.copy(status = DownloadStatus.Done, file = target.absolutePath, bytes = p.total, total = p.total, error = null) }
                    finished += item.id
                    return
                }
            }
            delay(1_000)
        }
    }

    private suspend fun downloadHttp(item: DownloadItem, onUpdate: () -> Unit) {
        val url = item.stream.url ?: throw IOException(CoreStrings.get(CoreText.DownloadsNoLink))
        val part = partFile(item)
        val ext = (item.stream.filename ?: url.substringBefore('?')).substringAfterLast('.', "").takeIf { it.length in 2..4 } ?: "mkv"
        val target = File(dir, safeName(item) + "." + ext)
        val already = if (part.exists()) part.length() else 0L
        val request = Request.Builder().url(url).apply {
            item.stream.headers.forEach { (k, v) -> header(k, v) }
            if (already > 0) header("Range", "bytes=$already-")
        }.build()
        val response = http.newCall(request).await()
        response.use { res ->
            if (!res.isSuccessful) throw IOException(CoreStrings.get(CoreText.DownloadsStreamResponded, res.code))
            val resumed = res.code == 206
            val start = if (resumed) already else 0L
            val total = start + (res.body.contentLength().takeIf { it > 0 } ?: 0L)
            withContext(Dispatchers.IO) {
                RandomAccessFile(part, "rw").use { out ->
                    out.setLength(start)
                    out.seek(start)
                    val input = res.body.byteStream()
                    val buffer = ByteArray(256 * 1024)
                    var written = start
                    var windowStart = System.currentTimeMillis()
                    var windowBytes = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        windowBytes += n
                        val now = System.currentTimeMillis()
                        if (now - windowStart >= 1_000) {
                            if (!stillWanted(item.id)) return@withContext
                            _speed.value = _speed.value + (item.id to DownloadSpeed(windowBytes * 1000 / (now - windowStart)))
                            updateItem(item.id) { it.copy(bytes = written, total = total) }
                            onUpdate()
                            windowStart = now
                            windowBytes = 0
                        }
                    }
                }
            }
            if (get(item.id)?.status != DownloadStatus.Downloading) return
            target.delete()
            part.renameTo(target)
            updateItem(item.id) { it.copy(status = DownloadStatus.Done, file = target.absolutePath, bytes = target.length(), total = target.length(), error = null) }
            finished += item.id
        }
    }

    /**
     * Only the rest of a torrent's file: the readers below pull its beginning and everything from
     * [DownloadItem.fromFraction] on through librqbit's stream (several at once, so more pieces
     * are asked for in parallel); nothing else of the file downloads. Then the file (with a hole
     * in the middle) moves to app storage like a whole one.
     */
    private suspend fun downloadTorrentPart(item: DownloadItem, onUpdate: () -> Unit) {
        val torrent = torrents.openForPartialDownload(item.stream)
        val size = torrent.length.takeIf { it > 0 } ?: throw IOException(CoreStrings.get(CoreText.DownloadsFailed))
        val parts = partRanges(size, item.fromFraction)
        val total = parts.sumOf { it.length }
        val read = AtomicLong()
        val calls = CopyOnWriteArrayList<okhttp3.Call>()
        val stopped = AtomicBoolean()
        val errors = coroutineScope {
            val watcher = launch {
                var lastUpdate = 0L
                while (true) {
                    if (!stillWanted(item.id)) {
                        stopped.set(true)
                        calls.forEach { it.cancel() }
                        return@launch
                    }
                    val p = runCatching { torrents.fileProgress(torrent.torrentId, torrent.fileIdx) }.getOrNull()
                    if (p != null) _speed.value = _speed.value + (item.id to DownloadSpeed(p.downloadBps, p.peers))
                    updateItem(item.id) { it.copy(bytes = read.get().coerceAtMost(total), total = total) }
                    if (System.currentTimeMillis() - lastUpdate > 1_500) {
                        lastUpdate = System.currentTimeMillis()
                        onUpdate()
                    }
                    delay(1_000)
                }
            }
            val results = split(parts, PART_READERS).map { range ->
                async(Dispatchers.IO) {
                    runCatching { readThrough(torrent.url, range, read, calls) }.exceptionOrNull()?.also {
                        // One reader failing stops the others: the download fails (and can be retried).
                        if (!stopped.get()) calls.forEach { c -> c.cancel() }
                    }
                }
            }.awaitAll()
            watcher.cancel()
            results.filterNotNull()
        }
        if (stopped.get()) {
            torrents.pause(torrent.torrentId)
            return
        }
        errors.firstOrNull()?.let { throw it }
        val source = torrents.fileProgress(torrent.torrentId, torrent.fileIdx).file?.takeIf { it.isFile }
            ?: throw IOException(CoreStrings.get(CoreText.DownloadsFailed))
        while (torrents.isStreaming(torrent.torrentId)) delay(2_000)
        torrents.forget(torrent.torrentId)
        val target = File(dir, safeName(item) + "." + source.extension.ifEmpty { "mkv" })
        withContext(Dispatchers.IO) {
            target.delete()
            if (!source.renameTo(target)) {
                copyRanges(source, target, size, parts)
                source.delete()
            }
        }
        updateItem(item.id) { it.copy(status = DownloadStatus.Done, file = target.absolutePath, bytes = total, total = total, error = null) }
        finished += item.id
    }

    /** Reads [range] of [url] (librqbit's stream of a file) to the end and drops it: reading is what downloads it. */
    private suspend fun readThrough(url: String, range: ByteSpan, read: AtomicLong, calls: MutableList<okhttp3.Call>) {
        val call = http.newCall(Request.Builder().url(url).header("Range", "bytes=${range.start}-${range.end - 1}").build())
        calls += call
        try {
            call.await().use { res ->
                if (res.code != 206) throw IOException(CoreStrings.get(CoreText.DownloadsStreamResponded, res.code))
                val input = res.body.byteStream()
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    read.addAndGet(n.toLong())
                }
            }
        } finally {
            calls -= call
        }
    }

    /**
     * Only the rest of a direct link's file: its beginning, then from [DownloadItem.fromFraction]
     * to the end, into a file of the full size (the part in between stays a hole). Resumes the
     * second part where it stopped. A server that ignores Range gets the whole file instead.
     */
    private suspend fun downloadHttpPart(item: DownloadItem, onUpdate: () -> Unit) {
        val url = item.stream.url ?: throw IOException(CoreStrings.get(CoreText.DownloadsNoLink))
        val part = partFile(item)
        val ext = (item.stream.filename ?: url.substringBefore('?')).substringAfterLast('.', "").takeIf { it.length in 2..4 } ?: "mkv"
        val target = File(dir, safeName(item) + "." + ext)
        fun request(from: Long) = Request.Builder().url(url).apply {
            item.stream.headers.forEach { (k, v) -> header(k, v) }
            header("Range", "bytes=$from-")
        }.build()
        val first = http.newCall(request(0)).await()
        val size = first.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
        if (!first.isSuccessful || first.code != 206 || size == null) {
            first.close()
            if (first.isSuccessful) {
                // No ranges: the whole file, the usual way.
                updateItem(item.id) { it.copy(fromFraction = 0f, fromMs = 0, bytes = 0, total = 0) }
                part.delete()
                return downloadHttp(get(item.id) ?: return, onUpdate)
            }
            throw IOException(CoreStrings.get(CoreText.DownloadsStreamResponded, first.code))
        }
        val spans = partRanges(size, item.fromFraction)
        val head = spans.takeIf { it.size > 1 }?.first() ?: ByteSpan(0, 0)
        val body = spans.last()
        val total = (head.length) + (body.length)
        // Where the last run got to: the beginning first, then the rest (only while the file is still there).
        val saved = if (part.exists()) get(item.id)?.bytes ?: 0L else 0L
        val headDone = saved >= head.end
        val bodyFrom = body.start + if (headDone) (saved - head.end).coerceIn(0, body.length) else 0L
        var written = if (headDone) saved.coerceAtMost(total) else 0L
        var windowStart = System.currentTimeMillis()
        var windowBytes = 0L
        /** Copies [response] into [out] from [offset] until [end]; false when the download was stopped. */
        suspend fun copy(response: okhttp3.Response, out: RandomAccessFile, offset: Long, end: Long): Boolean = withContext(Dispatchers.IO) {
            out.seek(offset)
            var at = offset
            val input = response.body.byteStream()
            val buffer = ByteArray(256 * 1024)
            while (at < end) {
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), end - at).toInt())
                if (n < 0) break
                out.write(buffer, 0, n)
                at += n
                written += n
                windowBytes += n
                val now = System.currentTimeMillis()
                if (now - windowStart >= 1_000) {
                    if (!stillWanted(item.id)) return@withContext false
                    _speed.value = _speed.value + (item.id to DownloadSpeed(windowBytes * 1000 / (now - windowStart)))
                    updateItem(item.id) { it.copy(bytes = written, total = total) }
                    onUpdate()
                    windowStart = now
                    windowBytes = 0
                }
            }
            if (at < end) throw IOException(CoreStrings.get(CoreText.DownloadsFailed))
            true
        }
        val done = withContext(Dispatchers.IO) { RandomAccessFile(part, "rw") }.use { out ->
            withContext(Dispatchers.IO) { out.setLength(size) }
            val headOk = first.use { if (headDone) true else copy(it, out, head.start, head.end) }
            if (!headOk) return@use false
            updateItem(item.id) { it.copy(bytes = written, total = total) }
            val rest = http.newCall(request(bodyFrom)).await()
            rest.use { res ->
                if (res.code != 206) throw IOException(CoreStrings.get(CoreText.DownloadsStreamResponded, res.code))
                copy(res, out, bodyFrom, body.end)
            }
        }
        if (!done || get(item.id)?.status != DownloadStatus.Downloading) return
        target.delete()
        part.renameTo(target)
        updateItem(item.id) { it.copy(status = DownloadStatus.Done, file = target.absolutePath, bytes = total, total = total, error = null) }
        finished += item.id
    }

    /** Copies only [ranges] of [source] into [target] ([size] bytes; the rest stays a hole). */
    private fun copyRanges(source: File, target: File, size: Long, ranges: List<ByteSpan>) {
        RandomAccessFile(source, "r").use { input ->
            RandomAccessFile(target, "rw").use { out ->
                out.setLength(size)
                val buffer = ByteArray(1024 * 1024)
                for (r in ranges) {
                    input.seek(r.start)
                    out.seek(r.start)
                    var left = r.length
                    while (left > 0) {
                        val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        left -= n
                    }
                }
            }
        }
    }

    /** Bytes the finished downloads take (only the saved part of one with a hole). */
    val usedBytes get() = store.value.items.sumOf { it.savedBytes }

    companion object {
        fun key(type: MediaType, tmdbId: Int, season: Int?, episode: Int?) = ProgressEntry.key(type, tmdbId, season, episode)

        /** At least this much of the file's beginning is saved with only the rest of a video (headers, fonts). */
        private const val PART_HEAD = 32L * 1024 * 1024

        /** Readers pulling a torrent's part at once. */
        private const val PART_READERS = 4

        /**
         * What a download of only the rest of a [size]-byte file saves: the beginning, and from
         * [fromFraction] to the end.
         */
        fun partRanges(size: Long, fromFraction: Float): List<ByteSpan> {
            val start = (size * fromFraction.toDouble()).toLong().coerceIn(0, size)
            val head = minOf(start, maxOf(PART_HEAD, size / 100))
            return listOf(ByteSpan(0, head), ByteSpan(start, size)).filter { it.length > 0 }
        }

        /** [ranges] cut into about [count] pieces of similar size, for readers working at once. */
        fun split(ranges: List<ByteSpan>, count: Int): List<ByteSpan> {
            val step = (ranges.sumOf { it.length } / count).coerceAtLeast(1)
            return ranges.flatMap { r ->
                generateSequence(r.start) { it + step }.takeWhile { it < r.end }.map { ByteSpan(it, minOf(it + step, r.end)) }.toList()
            }
        }
    }
}

/** For the UI: the items, newest first. */
fun Downloads.sorted() = items.map { d -> d.items.sortedByDescending { it.addedAt } }
