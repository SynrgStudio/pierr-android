package com.synrg.pierr.stremio

import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.torrent.Swarm

/**
 * Live seed counts on the stream list, and the stream to try when the one playing finds nobody
 * sharing it ("Try another stream" in the player).
 */
object StreamFallback {
    /** A torrent with at least this many seeds right now counts as healthy. */
    private const val HEALTHY_SEEDS = 5

    /** The same torrent is the same swarm, whatever file of it plays. */
    fun identity(stream: SavedStream): String? = stream.infoHash ?: stream.url

    /** The addons' seed counts replaced by the trackers' live ones, where a tracker answered. */
    fun withLiveSeeds(options: List<StreamOption>, swarms: Map<String, Swarm>): List<StreamOption> =
        if (swarms.isEmpty()) options
        else options.map { option ->
            val live = option.saved.infoHash?.let { swarms[it] } ?: return@map option
            option.copy(seeders = live.seeders)
        }

    /**
     * The stream to try instead of [current]: never one already [tried] (by [identity]) or a CAM,
     * nor a torrent known to have no seeds. Healthy ones first (a link, or a torrent with a few
     * seeds), then the quality that was playing, then higher quality and more seeds. Ties keep
     * the addons' order. [options] should carry live seeds ([withLiveSeeds]).
     */
    fun next(options: List<StreamOption>, current: SavedStream, tried: Set<String>, torrents: Boolean): StreamOption? {
        val quality = options.firstOrNull { identity(it.saved) == identity(current) }?.quality
        return options
            .filter { option ->
                val id = identity(option.saved)
                id != null && id !in tried && id != identity(current) && "CAM" !in option.tags &&
                    when (option.kind) {
                        StreamKind.Direct -> true
                        StreamKind.Torrent -> torrents && option.seeders != 0
                        StreamKind.External -> false
                    }
            }
            .sortedWith(
                compareByDescending<StreamOption> { it.kind == StreamKind.Direct || (it.seeders ?: 0) >= HEALTHY_SEEDS }
                    .thenByDescending { quality != null && it.quality == quality }
                    .thenByDescending { it.quality.rank }
                    .thenByDescending { if (it.kind == StreamKind.Direct) Int.MAX_VALUE else it.seeders ?: 0 },
            )
            .firstOrNull()
    }
}
