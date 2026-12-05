package com.synrg.pierr.player

import androidx.compose.runtime.Immutable
import com.synrg.pierr.core.CoreStrings
import com.synrg.pierr.core.CoreText
import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.ProgressEntry
import com.synrg.pierr.data.SavedStream
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class PlaybackRequest(
    val type: MediaType,
    val tmdbId: Int,
    val imdbId: String?,
    val season: Int? = null,
    val episode: Int? = null,
    val title: String,
    val episodeTitle: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val still: String? = null,
    val stream: SavedStream,
    val startPositionMs: Long = 0,
    /** Nothing plays before this (a download of only the rest of the video): seeks stop here. */
    val minPositionMs: Long = 0,
) {
    val progressKey: String get() = ProgressEntry.key(type, tmdbId, season, episode)
    val stremioType: String get() = type.stremio
    val stremioId: String? get() = imdbId?.let { if (season != null && episode != null) "$it:$season:$episode" else it }
    /** A downloaded file (or one opened from the phone): plays without internet. */
    val isLocal: Boolean get() = stream.url?.let { it.startsWith("file:") || it.startsWith("content:") } == true
    /** A file or torrent opened on its own: no title to keep its place under. */
    val isLoose: Boolean get() = tmdbId == 0 && imdbId == null
    companion object {
        /** Plays [entry] again with the source it was last played with, from where it was left. */
        fun resume(entry: ProgressEntry, stream: SavedStream) = PlaybackRequest(
            type = entry.type,
            tmdbId = entry.tmdbId,
            imdbId = entry.imdbId,
            season = entry.season,
            episode = entry.episode,
            title = entry.title,
            episodeTitle = entry.episodeTitle,
            poster = entry.poster,
            backdrop = entry.backdrop,
            still = entry.still,
            stream = stream,
            startPositionMs = entry.positionMs.takeIf { !entry.finished && it > 30_000 } ?: 0L,
        )
    }

    /** "S1 · E2 — Title" for an episode, null for a movie. */
    val displaySubtitle: String?
        get() = when {
            season == null || episode == null -> null
            episodeTitle != null -> CoreStrings.get(CoreText.PlayerEpisodeLabelTitled, season, episode, episodeTitle)
            else -> CoreStrings.get(CoreText.PlayerEpisodeLabel, season, episode)
        }
}
