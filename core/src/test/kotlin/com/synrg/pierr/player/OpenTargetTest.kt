package com.synrg.pierr.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.MessageDigest

class OpenTargetTest {
    private val hash = "08ada5a7a6183aae1e09d831df6748d566095a10"

    @Test
    fun magnetWithHexHash() {
        val s = OpenTarget.magnet("magnet:?xt=urn:btih:08ADA5A7A6183AAE1E09D831DF6748D566095A10&dn=Sintel&tr=udp%3A%2F%2Ftracker.example%3A80")!!
        assertEquals(hash, s.infoHash)
        assertEquals("Sintel", s.filename)
        assertEquals(listOf("udp://tracker.example:80"), s.trackers)
    }

    @Test
    fun magnetWithBase32Hash() {
        assertEquals(hash, OpenTarget.magnet("magnet:?xt=urn:btih:BCW2LJ5GDA5K4HQJ3AY56Z2I2VTASWQQ")!!.infoHash)
    }

    @Test
    fun notAMagnet() = assertNull(OpenTarget.magnet("https://example.com"))

    @Test
    fun torrentFileHashIsTheInfoDictionary() {
        val info = "d6:lengthi1024e4:name9:movie.mkv12:piece lengthi16384e6:pieces20:aaaaaaaaaaaaaaaaaaaae"
        val bytes = ("d8:announce18:udp://a.example:8013:announce-listll18:udp://a.example:80el17:udp://b.example:1ee4:info" + info + "e").toByteArray()
        val t = OpenTarget.torrentFile(bytes)!!
        val expected = MessageDigest.getInstance("SHA-1").digest(info.toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals(expected, t.infoHash)
        assertEquals("movie.mkv", t.name)
        assertEquals(listOf("udp://a.example:80", "udp://b.example:1"), t.trackers)
    }

    @Test
    fun brokenTorrent() = assertNull(OpenTarget.torrentFile("d4:infod4:name".toByteArray()))

    @Test
    fun titleOfFileNames() {
        assertEquals("tears of steel 720p", OpenTarget.titleOf("tears_of_steel_720p.mov"))
        assertEquals("Sintel 2010 1080p", OpenTarget.titleOf("Sintel.2010.1080p.mkv"))
        assertEquals("My Movie", OpenTarget.titleOf("My Movie"))
        assertEquals("Show S01E02", OpenTarget.titleOf("folder/Show.S01E02.mp4"))
    }
}
