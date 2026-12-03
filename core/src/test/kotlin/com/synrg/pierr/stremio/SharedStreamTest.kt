package com.synrg.pierr.stremio

import com.synrg.pierr.data.SavedStream
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedStreamTest {
    private val torrent = SavedStream(infoHash = "0123456789abcdef0123456789abcdef01234567", fileIdx = 3, filename = "Movie.2019.2160p.mkv", addonName = "Torrentio")

    @Test
    fun roundTrip() {
        val item = SharedStream.item("tt4154796", "tt4154796", torrent, "2026-12-03T10:00:00.000Z")
        assertEquals("pierr-stream:tt4154796", (item["_id"] as JsonPrimitive).content)
        assertEquals(true, (item["removed"] as JsonPrimitive).content.toBoolean())
        val read = SharedStream.read(listOf(item))
        assertEquals("tt4154796" to torrent, read["tt4154796"])
    }

    @Test
    fun otherItemsAndBrokenNamesAreSkipped() {
        val movie = JsonObject(mapOf("_id" to JsonPrimitive("tt0111161"), "name" to JsonPrimitive("The Shawshank Redemption")))
        val broken = JsonObject(mapOf("_id" to JsonPrimitive("pierr-stream:tt1"), "name" to JsonPrimitive("not json")))
        assertTrue(SharedStream.read(listOf(movie, broken)).isEmpty())
    }

    @Test
    fun onlyLinksAndTorrentsAreShared() {
        assertTrue(SharedStream.shareable(torrent))
        assertTrue(SharedStream.shareable(SavedStream(url = "https://example.com/v.mkv")))
        assertFalse(SharedStream.shareable(SavedStream(url = "file:///storage/emulated/0/Movies/v.mkv")))
        assertFalse(SharedStream.shareable(SavedStream(url = "content://media/external/video/1")))
        assertFalse(SharedStream.shareable(null))
    }
}
