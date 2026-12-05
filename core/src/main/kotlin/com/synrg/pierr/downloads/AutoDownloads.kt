package com.synrg.pierr.downloads

import com.synrg.pierr.data.Details
import com.synrg.pierr.data.Episode
import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.ProgressEntry
import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.data.SettingsRepository
import com.synrg.pierr.player.PlaybackRequest
import com.synrg.pierr.stremio.AddonRepository
import com.synrg.pierr.stremio.AddonStreams
import com.synrg.pierr.stremio.SharedStream
import com.synrg.pierr.stremio.StreamOption
import com.synrg.pierr.stremio.StreamRules
import com.synrg.pierr.tmdb.Metadata
import com.synrg.pierr.torrent.TorrentEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Downloads chosen by the app rather than by tapping ⬇ on a stream: a whole season, and smart
 * downloads (an episode watched from a download is deleted and the next one downloads). Streams
 * are picked with [StreamRules], keeping the release of the episode before when it can.
 */
class AutoDownloads(
    private val downloads: Downloads,
    private val addons: AddonRepository,
    private val meta: Metadata,
    private val settings: SettingsRepository,
    private val torrents: TorrentEngine,
    private val scope: CoroutineScope,
) {
    /** What every enabled addon answers for one video, then the rules' pick. */
    suspend fun bestStream(type: MediaType, stremioId: String, previous: SavedStream?): SavedStream? {
        val found = ArrayList<StreamOption>()
        withTimeoutOrNull(25_000) {
            addons.streams(type.stremio, stremioId).collect { if (it is AddonStreams.Loaded) found += it.streams }
        }
        return StreamRules.pick(found, settings.current, torrents.available, previous)?.saved
    }

    /**
     * "Download the rest": [entry] from a little before where it was left to the end (all of it when
     * little was watched), with the source it was played with, or the rules' pick. False when there
     * is no source. A download of it already there or under way stays as it is.
     */
    suspend fun downloadRest(entry: ProgressEntry): Boolean {
        downloads.get(entry.key)?.let { if (it.status != DownloadStatus.Failed) return true }
        val stremioId = entry.imdbId?.let { if (entry.season != null && entry.episode != null) "$it:${entry.season}:${entry.episode}" else it }
        val stream = entry.lastStream?.takeIf { SharedStream.shareable(it) && it.playable(torrents.available) }
            ?: stremioId?.let { bestStream(entry.type, it, null) }
            ?: return false
        val (fromFraction, fromMs) = restFrom(entry)
        downloads.add(
            DownloadItem(
                id = entry.key, type = entry.type, tmdbId = entry.tmdbId, imdbId = entry.imdbId, season = entry.season, episode = entry.episode,
                title = entry.title, episodeTitle = entry.episodeTitle, poster = entry.poster, backdrop = entry.backdrop, still = entry.still,
                stream = stream, fromFraction = fromFraction, fromMs = fromMs,
            ),
        )
        return true
    }

    data class SeasonResult(val queued: Int, val missing: Int)

    /** Queues the released episodes of a season that aren't downloaded yet, in order. */
    suspend fun downloadSeason(details: Details, episodes: List<Episode>, previous: SavedStream?): SeasonResult {
        val imdb = details.imdbId ?: return SeasonResult(0, episodes.size)
        var last = previous
        var queued = 0
        var missing = 0
        for (ep in episodes.filter { it.released }.sortedBy { it.number }) {
            val key = ProgressEntry.key(MediaType.Tv, details.item.id, ep.season, ep.number)
            if (downloads.get(key)?.let { it.status != DownloadStatus.Failed } == true) continue
            val stream = bestStream(MediaType.Tv, "$imdb:${ep.season}:${ep.number}", last)
            if (stream == null) {
                missing++
                continue
            }
            last = stream
            downloads.add(
                DownloadItem(
                    id = key, type = MediaType.Tv, tmdbId = details.item.id, imdbId = imdb, season = ep.season, episode = ep.number,
                    title = details.item.title, episodeTitle = ep.name, poster = details.item.posterPath,
                    backdrop = details.item.backdropPath, still = ep.stillPath, stream = stream,
                ),
            )
            queued++
        }
        return SeasonResult(queued, missing)
    }

    /**
     * Smart downloads: [request] (an episode played from a download) was watched to the end.
     * The next episode downloads with the same release when it can, and this one is deleted.
     */
    fun episodeFinished(request: PlaybackRequest) {
        if (!settings.current.smartDownloads || !request.isLocal || request.type != MediaType.Tv) return
        val season = request.season ?: return
        val episode = request.episode ?: return
        val watched = downloads.get(request.progressKey) ?: return
        scope.launch {
            val imdb = request.imdbId
            val next = runCatching { nextEpisode(request.tmdbId, season, episode) }.getOrNull()
            if (imdb != null && next != null && next.released) {
                val key = ProgressEntry.key(MediaType.Tv, request.tmdbId, next.season, next.number)
                if (downloads.get(key) == null) {
                    bestStream(MediaType.Tv, "$imdb:${next.season}:${next.number}", watched.stream)?.let { stream ->
                        downloads.add(
                            watched.copy(
                                id = key, season = next.season, episode = next.number, episodeTitle = next.name, still = next.stillPath,
                                stream = stream, status = DownloadStatus.Queued, bytes = 0, total = 0, file = null, error = null,
                                subtitles = emptyList(), fromFraction = 0f, fromMs = 0,
                            ),
                        )
                    }
                }
            }
            // An open file can be deleted on Android: the player keeps reading it until it closes.
            downloads.remove(watched.id)
        }
    }

    companion object {
        /**
         * How far before the position the saved part starts, as a fraction of the file: the
         * position's place in the file is a guess (the bitrate varies), so it is generous.
         */
        private const val REST_MARGIN = 0.07f

        /** Below this, the whole video downloads: the part left out would be small. */
        private const val REST_MIN = 0.1f

        /**
         * Where "download the rest" of [entry] starts in the file (0: the whole of it), and the
         * earliest position that is safe to play then (half the margin before where it was left).
         */
        fun restFrom(entry: ProgressEntry): Pair<Float, Long> {
            if (entry.durationMs <= 0 || entry.finished) return 0f to 0L
            val from = entry.fraction - REST_MARGIN
            if (from < REST_MIN) return 0f to 0L
            return from to (entry.positionMs - (entry.durationMs * REST_MARGIN / 2).toLong()).coerceAtLeast(0)
        }
    }

    private suspend fun nextEpisode(tmdbId: Int, season: Int, episode: Int): Episode? {
        meta.season(tmdbId, season).firstOrNull { it.number == episode + 1 }?.let { return it }
        val nextSeason = meta.details(MediaType.Tv, tmdbId).seasons.firstOrNull { it.number > season } ?: return null
        return meta.season(tmdbId, nextSeason.number).firstOrNull()
    }
}
