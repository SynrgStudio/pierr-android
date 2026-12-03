package com.synrg.pierr.player

import com.synrg.pierr.data.SavedStream
import java.net.URLDecoder
import java.security.MessageDigest

/**
 * What the app was asked to open from outside (Android's "Open with" and "Share", the desktop's
 * drag and drop): a magnet link or a .torrent file, made into a torrent stream.
 */
object OpenTarget {
    /**
     * A title for a file with nothing else to go by: "Tears.of.Steel_720p.mov" -> "Tears of Steel 720p".
     * Dots and underscores between words become spaces; the extension goes.
     */
    fun titleOf(fileName: String): String {
        val name = fileName.substringAfterLast('/').let { n ->
            val ext = n.substringAfterLast('.', "")
            if (ext.length in 2..4 && ext.all { it.isLetterOrDigit() } && ext.any { it.isLetter() }) n.substringBeforeLast('.') else n
        }
        return name.replace(Regex("[._]+"), " ").replace(Regex("\\s+"), " ").trim().ifEmpty { fileName }
    }

    /** A magnet link's torrent: hash (hex, lowercase), trackers and name; null without a btih. */
    fun magnet(uri: String): SavedStream? {
        val text = uri.trim()
        if (!text.startsWith("magnet:?", ignoreCase = true)) return null
        var hash: String? = null
        val trackers = mutableListOf<String>()
        var name: String? = null
        for (part in text.substring(8).split('&')) {
            val key = part.substringBefore('=')
            val value = runCatching { URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
            when (key) {
                "xt" -> if (value.startsWith("urn:btih:", ignoreCase = true)) {
                    val h = value.substring(9)
                    hash = when (h.length) {
                        40 -> h.lowercase()
                        32 -> base32ToHex(h)
                        else -> null
                    }
                }
                "tr" -> if (value.isNotEmpty()) trackers += value
                "dn" -> name = value
            }
        }
        return hash?.let { SavedStream(infoHash = it, trackers = trackers, filename = name) }
    }

    /** A .torrent file's info hash (hex), name and trackers; null if it isn't one. */
    data class TorrentFile(val infoHash: String, val name: String?, val trackers: List<String>)

    fun torrentFile(bytes: ByteArray): TorrentFile? {
        val info = lookup(bytes, 0, "info") ?: return null
        val end = skip(bytes, info) ?: return null
        val hash = MessageDigest.getInstance("SHA-1").digest(bytes.copyOfRange(info, end)).joinToString("") { "%02x".format(it) }
        val name = lookup(bytes, info, "name")?.let { string(bytes, it) }
        val trackers = mutableListOf<String>()
        lookup(bytes, 0, "announce")?.let { string(bytes, it) }?.let { trackers += it }
        lookup(bytes, 0, "announce-list")?.takeIf { bytes[it] == 'l'.code.toByte() }?.let { list ->
            var tier = list + 1
            while (tier < bytes.size && bytes[tier] == 'l'.code.toByte()) {
                var t = tier + 1
                while (t < bytes.size && bytes[t] != 'e'.code.toByte()) {
                    string(bytes, t)?.takeIf { it.isNotEmpty() && it !in trackers }?.let { trackers += it }
                    t = skip(bytes, t) ?: return TorrentFile(hash, name, trackers)
                }
                tier = skip(bytes, tier) ?: break
            }
        }
        return TorrentFile(hash, name, trackers)
    }

    /** Where the bencoded value at [pos] ends (one past it), or null if it is broken. */
    private fun skip(b: ByteArray, pos: Int, depth: Int = 0): Int? {
        if (pos >= b.size || depth > 64) return null
        return when (b[pos].toInt().toChar()) {
            'i' -> indexOf(b, 'e', pos)?.plus(1)
            'l', 'd' -> {
                var p = pos + 1
                while (p < b.size && b[p] != 'e'.code.toByte()) p = skip(b, p, depth + 1) ?: return null
                if (p < b.size) p + 1 else null
            }
            in '0'..'9' -> {
                val colon = indexOf(b, ':', pos) ?: return null
                val length = String(b, pos, colon - pos, Charsets.US_ASCII).toIntOrNull() ?: return null
                if (length < 0 || colon + 1 + length > b.size) null else colon + 1 + length
            }
            else -> null
        }
    }

    private fun indexOf(b: ByteArray, ch: Char, from: Int): Int? {
        for (i in from until b.size) if (b[i] == ch.code.toByte()) return i
        return null
    }

    private fun string(b: ByteArray, pos: Int): String? {
        if (pos >= b.size || b[pos].toInt().toChar() !in '0'..'9') return null
        val end = skip(b, pos) ?: return null
        val colon = indexOf(b, ':', pos) ?: return null
        return String(b, colon + 1, end - colon - 1, Charsets.UTF_8)
    }

    /** The value of [key] in the dictionary at [pos]: where it starts, or null. */
    private fun lookup(b: ByteArray, pos: Int, key: String): Int? {
        if (pos >= b.size || b[pos] != 'd'.code.toByte()) return null
        var p = pos + 1
        while (p < b.size && b[p] != 'e'.code.toByte()) {
            val k = string(b, p)
            val value = skip(b, p) ?: return null
            if (k == key) return value
            p = skip(b, value) ?: return null
        }
        return null
    }

    private fun base32ToHex(text: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0L
        var bits = 0
        for (ch in text.uppercase()) {
            val v = alphabet.indexOf(ch)
            if (v < 0) return null
            buffer = (buffer shl 5) or v.toLong()
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write(((buffer shr bits) and 0xFF).toInt())
            }
        }
        val bytes = out.toByteArray()
        return if (bytes.size == 20) bytes.joinToString("") { "%02x".format(it) } else null
    }
}
