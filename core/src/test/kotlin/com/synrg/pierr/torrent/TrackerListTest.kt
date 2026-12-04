package com.synrg.pierr.torrent

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class TrackerListTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val builtIn = listOf("udp://built.in:1/announce")
    private val fetched = "udp://a.example:1337/announce\n\nhttp://b.example:80/announce\n"

    @Test
    fun parseKeepsTrackersOnly() {
        val text = """
            # comment
            udp://a.example:1337/announce

            https://c.example/announce
            udp://a.example:1337/announce
            magnet:?xt=urn:btih:abc
            javascript:alert(1)
            udp://:80/announce
            not a url
        """.trimIndent()
        assertEquals(listOf("udp://a.example:1337/announce", "https://c.example/announce"), TrackerList.parse(text))
        assertEquals(TrackerList.MAX, TrackerList.parse((1..50).joinToString("\n") { "udp://t$it.example:1/announce" }).size)
    }

    @Test
    fun builtInUntilFetchedThenTheFetchedOneIsKept() {
        val file = File(tmp.root, "trackers.txt")
        val list = TrackerList(file, builtIn, fetch = { fetched }, sources = listOf("https://x"))
        assertEquals(builtIn, list.current)
        list.refresh()
        val expected = listOf("udp://a.example:1337/announce", "http://b.example:80/announce")
        assertEquals(expected, list.current)
        // A new start reads it from the file, without fetching.
        assertEquals(expected, TrackerList(file, builtIn, fetch = { throw IOException("offline") }).current)
    }

    @Test
    fun aFailedOrEmptyFetchKeepsWhatThereWas() {
        val file = File(tmp.root, "trackers.txt")
        var now = 0L
        TrackerList(file, builtIn, fetch = { fetched }, sources = listOf("https://x"), now = { now }).refresh()
        now = file.lastModified() + 10 * 24 * 3_600_000L
        val asked = mutableListOf<String>()
        val list = TrackerList(file, builtIn, fetch = { url -> asked += url; if (url == "https://down") throw IOException("down") else "<html>oops</html>" },
            sources = listOf("https://down", "https://empty"), now = { now })
        list.refresh()
        assertEquals(listOf("https://down", "https://empty"), asked)
        assertEquals(listOf("udp://a.example:1337/announce", "http://b.example:80/announce"), list.current)
    }

    @Test
    fun aFreshListIsNotFetchedAgain() {
        val file = File(tmp.root, "trackers.txt")
        var fetches = 0
        val list = TrackerList(file, builtIn, fetch = { fetches++; fetched }, sources = listOf("https://x"))
        list.refresh()
        list.refresh()
        assertEquals(1, fetches)
    }
}
