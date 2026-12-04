package com.synrg.pierr.torrent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.Locale

class TrackerScrapeTest {
    /** A UDP tracker on loopback that answers connect and scrape requests with fixed counts. */
    private class FakeTracker(
        private val counts: Map<String, Swarm>,
        private val answers: Boolean = true,
        private val error: Boolean = false,
    ) : AutoCloseable {
        private val socket = DatagramSocket(InetSocketAddress(InetAddress.getLoopbackAddress(), 0))
        val url = "udp://127.0.0.1:${socket.localPort}/announce"
        val scrapeSizes = mutableListOf<Int>()

        private val thread = Thread {
            val buffer = ByteArray(4096)
            while (!socket.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: Exception) {
                    break
                }
                if (!answers) continue
                val request = ByteBuffer.wrap(buffer, 0, packet.length)
                val connection = request.getLong()
                val action = request.getInt()
                val transaction = request.getInt()
                val reply = when {
                    action == 0 && connection == 0x41727101980L ->
                        ByteBuffer.allocate(16).putInt(0).putInt(transaction).putLong(CONNECTION).array()
                    action == 2 && connection == CONNECTION && error ->
                        ByteBuffer.allocate(8 + 5).putInt(3).putInt(transaction).put("nope!".toByteArray()).array()
                    action == 2 && connection == CONNECTION -> {
                        val hashes = (0 until request.remaining() / 20).map {
                            val bytes = ByteArray(20).also { b -> request.get(b) }
                            bytes.joinToString("") { b -> String.format(Locale.ROOT, "%02x", b) }
                        }
                        synchronized(scrapeSizes) { scrapeSizes += hashes.size }
                        val out = ByteBuffer.allocate(8 + 12 * hashes.size).putInt(2).putInt(transaction)
                        hashes.forEach { h ->
                            val swarm = counts[h] ?: Swarm(0, 0)
                            out.putInt(swarm.seeders).putInt(0).putInt(swarm.leechers)
                        }
                        out.array()
                    }
                    else -> continue
                }
                socket.send(DatagramPacket(reply, reply.size, packet.socketAddress))
            }
        }.apply { isDaemon = true; start() }

        override fun close() {
            socket.close()
            thread.join(1_000)
        }

        companion object {
            const val CONNECTION = 0x1234_5678_9abcL
        }
    }

    private fun hash(n: Int) = String.format(Locale.ROOT, "%040x", n)

    @Test
    fun countsComeBackPerTorrent() = runBlocking {
        FakeTracker(mapOf(hash(1) to Swarm(20, 3), hash(2) to Swarm(0, 0))).use { tracker ->
            val result = TrackerScrape(listOf(tracker.url)).scrape(listOf(hash(1).uppercase(Locale.ROOT), hash(2), "not a hash"))
            assertEquals(mapOf(hash(1) to Swarm(20, 3), hash(2) to Swarm(0, 0)), result)
        }
    }

    @Test
    fun theHighestCountAcrossTrackersWins() = runBlocking {
        FakeTracker(mapOf(hash(1) to Swarm(4, 9))).use { a ->
            FakeTracker(mapOf(hash(1) to Swarm(12, 1))).use { b ->
                val result = TrackerScrape(listOf(a.url, b.url)).scrape(listOf(hash(1)))
                assertEquals(Swarm(12, 9), result[hash(1)])
            }
        }
    }

    @Test
    fun aTrackerThatDoesNotAnswerOrRefusesIsLeftOut() = runBlocking {
        FakeTracker(emptyMap(), answers = false).use { silent ->
            FakeTracker(emptyMap(), error = true).use { refusing ->
                FakeTracker(mapOf(hash(1) to Swarm(7, 2))).use { good ->
                    val started = System.nanoTime()
                    val scrape = TrackerScrape(listOf(silent.url, refusing.url, good.url), stepTimeoutMs = 300)
                    assertEquals(mapOf(hash(1) to Swarm(7, 2)), scrape.scrape(listOf(hash(1))))
                    assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
                    // Nobody answered for it at all: missing, not 0.
                    assertTrue(TrackerScrape(listOf(silent.url), stepTimeoutMs = 300).scrape(listOf(hash(1))).isEmpty())
                }
            }
        }
    }

    @Test
    fun aLongListGoesInSeveralRequests() = runBlocking {
        val hashes = (1..150).map(::hash)
        FakeTracker(hashes.associateWith { Swarm(1, 1) }).use { tracker ->
            val result = TrackerScrape(listOf(tracker.url)).scrape(hashes)
            assertEquals(150, result.size)
            assertEquals(listOf(70, 70, 10), tracker.scrapeSizes)
        }
    }
}
