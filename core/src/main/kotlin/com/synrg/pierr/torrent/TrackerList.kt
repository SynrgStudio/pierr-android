package com.synrg.pierr.torrent

import java.io.File
import java.net.URI
import java.util.Locale

/**
 * The public trackers added to every torrent. Trackers die, and a list built into the app can only
 * change with a release, so this one comes from ngosang/trackerslist ("best": the ones that
 * answered in its daily check), kept in [cacheFile] and asked again every [maxAgeMs]. Until the
 * first answer, and whenever it can't be read, the list built into the app ([builtIn]) is used.
 *
 * A tracker only puts peers of a torrent in touch: it never sees the data. What one can see is the
 * IP address and which torrent: the same as the built-in list. Each line is checked (udp, http or
 * https with a host) and at most [MAX] are kept, so a broken or altered list can't do more.
 */
class TrackerList(
    private val cacheFile: File,
    private val builtIn: List<String>,
    /** Downloads a URL's text, or throws. */
    private val fetch: (String) -> String,
    private val sources: List<String> = SOURCES,
    private val maxAgeMs: Long = 3 * 24 * 3_600_000L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    private var cached: List<String>? = null

    /** The trackers to add right now: the last list fetched, or the built-in one. */
    val current: List<String>
        get() = cached ?: read().also { cached = it } ?: builtIn

    /** Fetches the list again if the saved one is older than [maxAgeMs] (or missing). Blocking. */
    fun refresh() {
        if (cacheFile.isFile && now() - cacheFile.lastModified() < maxAgeMs && read() != null) return
        for (source in sources) {
            val list = runCatching { parse(fetch(source)) }.getOrNull() ?: continue
            if (list.isEmpty()) continue
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val tmp = File(cacheFile.path + ".tmp")
                tmp.writeText(list.joinToString("\n"))
                if (!tmp.renameTo(cacheFile)) {
                    cacheFile.delete()
                    tmp.renameTo(cacheFile)
                }
            }
            cached = list
            return
        }
    }

    private fun read(): List<String>? =
        runCatching { parse(cacheFile.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }

    companion object {
        /** The same list from GitHub and two mirrors, tried in this order. */
        val SOURCES = listOf(
            "https://raw.githubusercontent.com/ngosang/trackerslist/master/trackers_best.txt",
            "https://cdn.jsdelivr.net/gh/ngosang/trackerslist@master/trackers_best.txt",
            "https://ngosang.github.io/trackerslist/trackers_best.txt",
        )

        /** More trackers than this adds little: the DHT finds peers too. */
        const val MAX = 30

        /** The announce URLs in [text] (one per line, blank lines and # comments skipped). */
        fun parse(text: String): List<String> = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.length <= 200 }
            .filter { line ->
                val uri = runCatching { URI(line) }.getOrNull() ?: return@filter false
                uri.scheme?.lowercase(Locale.ROOT) in setOf("udp", "http", "https") && !uri.host.isNullOrBlank()
            }
            .distinct()
            .take(MAX)
            .toList()
    }
}
