package com.synrg.pierr.downloads

import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.ProgressEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class PartialDownloadTest {
    private val mb = 1024L * 1024

    @Test
    fun savesTheBeginningAndFromTheStartToTheEnd() {
        val size = 4_000 * mb
        val spans = Downloads.partRanges(size, 0.43f)
        val start = (size * 0.43f.toDouble()).toLong()
        // 1% of the file beats the 32 MB minimum here.
        assertEquals(listOf(ByteSpan(0, size / 100), ByteSpan(start, size)), spans)
    }

    @Test
    fun aSmallFileStillGetsTheMinimumBeginning() {
        val spans = Downloads.partRanges(500 * mb, 0.5f)
        assertEquals(ByteSpan(0, 32 * mb), spans.first())
    }

    @Test
    fun theBeginningNeverRunsIntoTheRest() {
        val spans = Downloads.partRanges(100 * mb, 0.2f)
        assertEquals(listOf(ByteSpan(0, 20 * mb), ByteSpan(20 * mb, 100 * mb)), spans)
    }

    @Test
    fun splitCoversEveryByteOnce() {
        val spans = listOf(ByteSpan(0, 40 * mb), ByteSpan(1_000 * mb, 2_000 * mb + 7))
        val parts = Downloads.split(spans, 4)
        assertEquals(spans.sumOf { it.length }, parts.sumOf { it.length })
        parts.zipWithNext().forEach { (a, b) -> assert(a.end <= b.start) }
        assertEquals(spans.last().end, parts.last().end)
    }

    private fun entry(positionMin: Long, durationMin: Long = 120) = ProgressEntry(
        key = "movie:1", type = MediaType.Movie, tmdbId = 1, title = "A movie",
        positionMs = positionMin * 60_000, durationMs = durationMin * 60_000,
    )

    @Test
    fun theRestStartsAMarginBeforeThePosition() {
        val (fraction, fromMs) = AutoDownloads.restFrom(entry(60))
        assertEquals(0.43f, fraction, 0.0001f)
        // Half the margin before the position: 60 min - 3.5% of 120 min.
        assertEquals(60 * 60_000L - 252_000L, fromMs)
    }

    @Test
    fun littleWatchedDownloadsAllOfIt() {
        assertEquals(0f to 0L, AutoDownloads.restFrom(entry(15)))
        assertEquals(0f to 0L, AutoDownloads.restFrom(entry(10, durationMin = 0)))
    }
}
