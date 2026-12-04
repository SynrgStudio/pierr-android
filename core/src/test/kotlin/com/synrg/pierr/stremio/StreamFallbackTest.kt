package com.synrg.pierr.stremio

import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.torrent.Swarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamFallbackTest {
    private fun torrent(hash: String, quality: Quality, seeders: Int?, tags: List<String> = emptyList()) = StreamOption(
        key = hash, addonName = "Addon", title = hash, quality = quality, tags = tags, sizeLabel = null, sizeBytes = null,
        seeders = seeders, source = null, languages = emptyList(), cached = false, kind = StreamKind.Torrent,
        saved = SavedStream(infoHash = hash, fileIdx = 0, addonName = "Addon"), externalUrl = null,
    )

    private fun link(url: String, quality: Quality) = StreamOption(
        key = url, addonName = "Addon", title = url, quality = quality, tags = emptyList(), sizeLabel = null, sizeBytes = null,
        seeders = null, source = null, languages = emptyList(), cached = true, kind = StreamKind.Direct,
        saved = SavedStream(url = url, addonName = "Addon"), externalUrl = null,
    )

    @Test
    fun liveSeedsReplaceTheAddonsWhereATrackerAnswered() {
        val options = listOf(torrent("a", Quality.FHD, 20), torrent("b", Quality.FHD, 5), link("http://x", Quality.FHD))
        val live = StreamFallback.withLiveSeeds(options, mapOf("a" to Swarm(0, 0)))
        assertEquals(listOf(0, 5, null), live.map { it.seeders })
    }

    @Test
    fun skipsWhatWasTriedDeadTorrentsAndCams() {
        val current = torrent("a", Quality.FHD, 0)
        val options = listOf(
            current,
            torrent("b", Quality.FHD, 0),
            torrent("c", Quality.FHD, 80, tags = listOf("CAM")),
            torrent("d", Quality.FHD, 40),
            torrent("e", Quality.FHD, 60),
        )
        assertEquals("e", StreamFallback.next(options, current.saved, emptySet(), torrents = true)?.key)
        assertEquals("d", StreamFallback.next(options, current.saved, setOf("e"), torrents = true)?.key)
        assertNull(StreamFallback.next(options, current.saved, setOf("d", "e"), torrents = true))
    }

    @Test
    fun healthyFirstThenTheSameQuality() {
        val current = torrent("a", Quality.FHD, 0)
        val options = listOf(
            current,
            torrent("uhd-few", Quality.UHD, 2),
            torrent("hd", Quality.HD, 300),
            torrent("fhd", Quality.FHD, 9),
            torrent("uhd", Quality.UHD, 50),
        )
        assertEquals("fhd", StreamFallback.next(options, current.saved, emptySet(), torrents = true)?.key)
        assertEquals("uhd", StreamFallback.next(options, current.saved, setOf("fhd"), torrents = true)?.key)
    }

    @Test
    fun withoutTheEngineOnlyLinks() {
        val current = torrent("a", Quality.FHD, 0)
        val options = listOf(current, torrent("b", Quality.FHD, 50), link("http://x", Quality.HD))
        assertEquals("http://x", StreamFallback.next(options, current.saved, emptySet(), torrents = false)?.key)
    }
}
