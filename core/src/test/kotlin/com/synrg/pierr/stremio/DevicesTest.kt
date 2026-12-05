package com.synrg.pierr.stremio

import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.stremio.Devices.Companion.toItem
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicesTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 3600_000L

    private fun item(id: String, name: String) = JsonObject(mapOf("_id" to JsonPrimitive(id), "name" to JsonPrimitive(name), "type" to JsonPrimitive("other")))

    private fun card(id: String, name: String, platform: String, seen: Long, accepts: Boolean = true) =
        item("pierr-device:$id", """{"v":1,"name":"$name","platform":"$platform","seen":$seen,"accepts":$accepts}""")

    @Test
    fun othersAreTheRecentDevicesThatTakeDownloads() {
        val cards = Devices.cards(
            listOf(
                card("me", "Pixel 8", "android", now),
                card("pc", "Living room PC", "windows", now - day),
                card("old-pc", "Living room PC", "windows", now - 10 * day), // a reinstall's leftover
                card("tablet", "Tablet", "android", now - 2 * day, accepts = false),
                card("gone", "Old phone", "android", now - 90 * day),
                item("pierr-device:broken", "not json"),
                item("tt0111161", "The Shawshank Redemption"),
            ),
        )
        val others = Devices.others(cards, "me", now)
        assertEquals(listOf("pc"), others.map { it.id })
        assertTrue(others.single().computer)
    }

    @Test
    fun pendingSendsAreThoseForThisDeviceNotDoneAndRecent() {
        val stream = """{"infoHash":"0123456789abcdef0123456789abcdef01234567","fileIdx":2,"trackers":[],"headers":{}}"""
        // As Pierr for Windows writes it (src/stremio/Devices.cpp).
        val fresh = item(
            "pierr-send:me:tv:1399:1:2",
            """{"v":1,"from":"Living room PC","at":${now - day},"done":false,"type":"series","tmdbId":1399,"imdbId":"tt0944947","season":1,"episode":2,"title":"Game of Thrones","episodeTitle":"The Kingsroad","poster":"/p.jpg","stream":$stream}""",
        )
        val done = item("pierr-send:me:movie:550", """{"v":1,"from":"PC","at":$now,"done":true,"type":"movie","tmdbId":550,"title":"Fight Club","stream":$stream}""")
        val stale = item("pierr-send:me:movie:551", """{"v":1,"from":"PC","at":${now - 8 * day},"done":false,"type":"movie","tmdbId":551,"title":"Old","stream":$stream}""")
        val forAnother = item("pierr-send:pc:movie:552", """{"v":1,"from":"Pixel","at":$now,"done":false,"type":"movie","tmdbId":552,"title":"Other","stream":$stream}""")

        val pending = Devices.pending(listOf(fresh, done, stale, forAnother), "me", now)
        assertEquals(listOf("pierr-send:me:tv:1399:1:2"), pending.map { it.first })
        val download = pending.single().second.toItem()!!
        assertEquals("tv:1399:1:2", download.id)
        assertEquals(MediaType.Tv, download.type)
        assertEquals("The Kingsroad", download.episodeTitle)
        assertEquals(2, download.stream.fileIdx)
        assertEquals("Living room PC", pending.single().second.from)
    }

    @Test
    fun aSeriesWithoutItsEpisodeIsNotDownloaded() {
        val sent = Devices.Sent(type = "series", tmdbId = 1399, title = "Game of Thrones", stream = SavedStream(url = "https://example.com/v.mkv"))
        assertNull(sent.toItem())
    }

    @Test
    fun sameSourceComparesTheTorrentAndFileOrTheLink() {
        val a = SavedStream(infoHash = "ABCDEF", fileIdx = 1)
        assertTrue(Devices.sameSource(a, SavedStream(infoHash = "abcdef", fileIdx = 1, addonName = "Torrentio")))
        assertFalse(Devices.sameSource(a, SavedStream(infoHash = "abcdef", fileIdx = 2)))
        assertTrue(Devices.sameSource(SavedStream(url = "https://x/v.mkv"), SavedStream(url = "https://x/v.mkv")))
        assertFalse(Devices.sameSource(SavedStream(url = "https://x/v.mkv"), a))
    }
}
