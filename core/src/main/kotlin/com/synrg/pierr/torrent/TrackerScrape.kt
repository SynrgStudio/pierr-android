package com.synrg.pierr.torrent

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.URI
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** A torrent's swarm as a tracker counts it right now. */
@Immutable
data class Swarm(val seeders: Int, val leechers: Int)

/**
 * Live seed and peer counts from public trackers (UDP "scrape", BEP 15). The count an addon shows
 * is what it saw when it indexed the torrent, which can be months old.
 *
 * One request per tracker covers up to [PER_REQUEST] torrents, so a whole stream list takes a
 * couple of round trips. Trackers are asked at once and the highest count wins: each one only
 * knows the peers that announce to it. Peers found only through the DHT aren't counted anywhere,
 * so a 0 is almost always a dead torrent, but not always.
 */
class TrackerScrape(
    private val trackers: List<String> = SCRAPE_TRACKERS,
    /** How long each step (connect, then scrape) waits for a tracker's answer. */
    private val stepTimeoutMs: Int = 1_500,
) {
    /** Tracker -> (connection id, when it was given). An id is good for a minute (BEP 15). */
    private val connections = ConcurrentHashMap<String, Pair<Long, Long>>()

    /**
     * Counts for [infoHashes] (40 hex characters; others are skipped), keyed by lowercase hash.
     * A torrent no tracker answered for is missing from the result.
     */
    suspend fun scrape(infoHashes: Collection<String>): Map<String, Swarm> {
        val hashes = infoHashes.map { it.lowercase(Locale.ROOT) }.filter { HEX_HASH.matches(it) }.distinct()
        if (hashes.isEmpty()) return emptyMap()
        val answers = coroutineScope {
            trackers.map { tracker ->
                async(Dispatchers.IO) { runCatching { scrapeOne(tracker, hashes) }.getOrDefault(emptyMap()) }
            }.awaitAll()
        }
        val merged = HashMap<String, Swarm>()
        for (answer in answers) {
            for ((hash, swarm) in answer) {
                val known = merged[hash]
                merged[hash] = if (known == null) swarm
                else Swarm(maxOf(known.seeders, swarm.seeders), maxOf(known.leechers, swarm.leechers))
            }
        }
        return merged
    }

    private fun scrapeOne(tracker: String, hashes: List<String>): Map<String, Swarm> {
        val uri = URI(tracker)
        if (uri.scheme != "udp" || uri.host == null || uri.port <= 0) return emptyMap()
        val address = InetSocketAddress(uri.host, uri.port)
        if (address.isUnresolved) return emptyMap()
        val result = HashMap<String, Swarm>()
        DatagramSocket().use { socket ->
            socket.soTimeout = stepTimeoutMs
            for (chunk in hashes.chunked(PER_REQUEST)) {
                val connection = connectionId(socket, address, tracker) ?: return result
                val transaction = Random.nextInt()
                val request = ByteBuffer.allocate(16 + 20 * chunk.size)
                    .putLong(connection).putInt(ACTION_SCRAPE).putInt(transaction)
                chunk.forEach { request.put(hexToBytes(it)) }
                val reply = exchange(socket, address, request.array(), 8 + 12 * chunk.size) ?: return result
                if (reply.getInt() != ACTION_SCRAPE || reply.getInt() != transaction) {
                    // An error (action 3) or a stale connection id: ask for a new one next time.
                    connections.remove(tracker)
                    return result
                }
                for (hash in chunk) {
                    if (reply.remaining() < 12) break
                    val seeders = reply.getInt()
                    reply.getInt() // completed
                    val leechers = reply.getInt()
                    result[hash] = Swarm(seeders.coerceAtLeast(0), leechers.coerceAtLeast(0))
                }
            }
        }
        return result
    }

    private fun connectionId(socket: DatagramSocket, address: InetSocketAddress, tracker: String): Long? {
        connections[tracker]?.let { (id, at) -> if (System.currentTimeMillis() - at < CONNECTION_TTL_MS) return id }
        val transaction = Random.nextInt()
        val request = ByteBuffer.allocate(16).putLong(PROTOCOL_ID).putInt(ACTION_CONNECT).putInt(transaction)
        val reply = exchange(socket, address, request.array(), 16) ?: return null
        if (reply.getInt() != ACTION_CONNECT || reply.getInt() != transaction) return null
        return reply.getLong().also { connections[tracker] = it to System.currentTimeMillis() }
    }

    /** Sends [request] and returns the answer if it has at least [minLength] bytes, or null on a timeout. */
    private fun exchange(socket: DatagramSocket, address: InetSocketAddress, request: ByteArray, minLength: Int): ByteBuffer? {
        socket.send(DatagramPacket(request, request.size, address))
        val buffer = ByteArray(maxOf(minLength, 2048))
        val packet = DatagramPacket(buffer, buffer.size)
        return try {
            socket.receive(packet)
            // An error answer (action 3) is shorter: let the caller read its action.
            if (packet.length < 8) null else ByteBuffer.wrap(buffer, 0, packet.length)
        } catch (_: java.net.SocketTimeoutException) {
            null
        }
    }

    private fun hexToBytes(hex: String) = ByteArray(20) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    companion object {
        /** BEP 15 suggests about 74 torrents per scrape, to stay under a safe packet size. */
        const val PER_REQUEST = 70

        /** Large public trackers that answer scrapes; most torrents from Stremio addons list them. */
        val SCRAPE_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://open.demonii.com:1337/announce",
        )

        private const val PROTOCOL_ID = 0x41727101980L
        private const val ACTION_CONNECT = 0
        private const val ACTION_SCRAPE = 2
        private const val CONNECTION_TTL_MS = 60_000L
        private val HEX_HASH = Regex("[0-9a-f]{40}")
    }
}
