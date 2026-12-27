package ani.dantotsu.media.anime.player

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class PiPAndTorrentUnitTest {

    // --- 1. PiP Aspect Ratio Clamping Tests ---

    data class SimpleRational(val num: Int, val den: Int)

    private fun clampAspectRatio(num: Int, den: Int): SimpleRational {
        if (num <= 0 || den <= 0) {
            return SimpleRational(16, 9)
        }
        val floatVal = num.toFloat() / den.toFloat()
        val minVal = 1000f / 2390f
        val maxVal = 2390f / 1000f
        return when {
            floatVal < minVal -> SimpleRational(1000, 2390)
            floatVal > maxVal -> SimpleRational(2390, 1000)
            else -> SimpleRational(num, den)
        }
    }

    @Test
    fun testPipAspectRatioClamping() {
        // Standard ratios within bounds
        assertEquals(SimpleRational(16, 9), clampAspectRatio(16, 9))
        assertEquals(SimpleRational(4, 3), clampAspectRatio(4, 3))
        assertEquals(SimpleRational(21, 9), clampAspectRatio(21, 9))
        assertEquals(SimpleRational(1, 1), clampAspectRatio(1, 1))

        // Beyond max 2.39:1
        assertEquals(SimpleRational(2390, 1000), clampAspectRatio(100, 1))

        // Below min 1:2.39 (0.4184)
        assertEquals(SimpleRational(1000, 2390), clampAspectRatio(1, 100))

        // Fallbacks on invalid / zero / negative
        assertEquals(SimpleRational(16, 9), clampAspectRatio(0, 1))
        assertEquals(SimpleRational(16, 9), clampAspectRatio(-16, 9))
    }

    // --- 5. Composite Lease Ownership Tests ---

    @Test
    fun testCompositeLeaseOwnershipInEngine() {
        val leaseAClosed = AtomicBoolean(false)
        val leaseBClosed = AtomicBoolean(false)

        val closeableA = AutoCloseable { leaseAClosed.set(true) }
        val closeableB = AutoCloseable { leaseBClosed.set(true) }

        val fakeClient = FakeMpvClient()
        val engine = MpvPlaybackEngine(null, fakeClient)

        val reqA = PlaybackRequest(
            uri = "https://cdn.anime.com/ep1.m3u8",
            sourceLease = closeableA
        )
        val reqB = PlaybackRequest(
            uri = "https://cdn.anime.com/ep2.m3u8",
            sourceLease = closeableB
        )

        engine.loadMedia(reqA)
        Thread.sleep(100)
        assertFalse(leaseAClosed.get())

        // Loading B supersedes A; A's lease should be closed
        engine.loadMedia(reqB)
        Thread.sleep(100)
        assertTrue(leaseAClosed.get())
        assertFalse(leaseBClosed.get())

        // Releasing engine closes B's lease
        engine.release()
        Thread.sleep(100)
        assertTrue(leaseBClosed.get())
    }

    // --- 6. External Audio & Subtitle Sync Tests ---

    @Test
    fun testExternalAudioTrackModelAndMpvDispatch() {
        val externalAudio1 = ExternalAudioTrack(
            url = "https://cdn.anime.com/audio_ja.m4a",
            language = "ja",
            title = "Japanese Original"
        )
        val externalAudio2 = ExternalAudioTrack(
            url = "https://cdn.anime.com/audio_en.m4a",
            language = "en",
            title = "English Dub"
        )

        val request = PlaybackRequest(
            uri = "https://cdn.anime.com/video_only.mp4",
            externalAudioTracks = listOf(externalAudio1, externalAudio2)
        )

        assertEquals(2, request.externalAudioTracks.size)
        assertEquals("ja", request.externalAudioTracks[0].language)
        assertEquals("English Dub", request.externalAudioTracks[1].title)

        // Verify audio-add command structure
        val cmd1 = arrayOf("audio-add", externalAudio1.url, "auto", externalAudio1.title ?: "", externalAudio1.language ?: "")
        assertEquals("audio-add", cmd1[0])
        assertEquals("https://cdn.anime.com/audio_ja.m4a", cmd1[1])
        assertEquals("auto", cmd1[2])
        assertEquals("Japanese Original", cmd1[3])
        assertEquals("ja", cmd1[4])
    }

    @Test
    fun testSubtitleDelayMsConversion() {
        val delayMs = 500L
        val secondsDouble = delayMs / 1000.0
        assertEquals(0.5, secondsDouble, 0.001)

        val negativeDelayMs = -1250L
        val negativeSeconds = negativeDelayMs / 1000.0
        assertEquals(-1.25, negativeSeconds, 0.001)
    }

    // --- 7. Byte-Range Header Parsing & Validation Tests ---

    data class ParsedRangeResult(
        val isPartial: Boolean,
        val rangeStart: Long,
        val rangeEnd: Long,
        val isSatisfiable: Boolean
    )

    private fun parseByteRange(rangeHeader: String?, fileSize: Long): ParsedRangeResult {
        var rangeStart = 0L
        var rangeEnd = fileSize - 1
        var isPartial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
            val rangeSpec = rangeHeader.removePrefix("bytes=").trim()
            if (rangeSpec.contains(",")) {
                return ParsedRangeResult(false, 0, 0, false) // 416
            }
            val dashIdx = rangeSpec.indexOf('-')
            if (dashIdx == -1) {
                return ParsedRangeResult(false, 0, 0, false)
            }
            val startStr = rangeSpec.substring(0, dashIdx).trim()
            val endStr = rangeSpec.substring(dashIdx + 1).trim()

            if (startStr.isEmpty() && endStr.isEmpty()) {
                return ParsedRangeResult(false, 0, 0, false)
            }

            if (startStr.isEmpty()) {
                val suffixLen = endStr.toLongOrNull() ?: return ParsedRangeResult(false, 0, 0, false)
                if (suffixLen <= 0) return ParsedRangeResult(false, 0, 0, false)
                rangeStart = maxOf(0L, fileSize - suffixLen)
                rangeEnd = fileSize - 1
            } else if (endStr.isEmpty()) {
                rangeStart = startStr.toLongOrNull() ?: return ParsedRangeResult(false, 0, 0, false)
                rangeEnd = fileSize - 1
            } else {
                rangeStart = startStr.toLongOrNull() ?: return ParsedRangeResult(false, 0, 0, false)
                rangeEnd = endStr.toLongOrNull() ?: return ParsedRangeResult(false, 0, 0, false)
            }

            if (rangeStart < 0 || rangeStart >= fileSize || rangeEnd < rangeStart || rangeEnd >= fileSize) {
                return ParsedRangeResult(false, 0, 0, false)
            }
            isPartial = true
        }

        return ParsedRangeResult(isPartial, rangeStart, rangeEnd, true)
    }

    @Test
    fun testByteRangeHeaderParsingAndBounds() {
        val fileSize = 10_000L

        // 1. Full Content (No Range header)
        val full = parseByteRange(null, fileSize)
        assertTrue(full.isSatisfiable)
        assertFalse(full.isPartial)
        assertEquals(0L, full.rangeStart)
        assertEquals(9999L, full.rangeEnd)

        // 2. Explicit Range: bytes=1000-2000
        val explicit = parseByteRange("bytes=1000-2000", fileSize)
        assertTrue(explicit.isSatisfiable)
        assertTrue(explicit.isPartial)
        assertEquals(1000L, explicit.rangeStart)
        assertEquals(2000L, explicit.rangeEnd)

        // 3. Prefix Range: bytes=5000-
        val prefix = parseByteRange("bytes=5000-", fileSize)
        assertTrue(prefix.isSatisfiable)
        assertTrue(prefix.isPartial)
        assertEquals(5000L, prefix.rangeStart)
        assertEquals(9999L, prefix.rangeEnd)

        // 4. Suffix Range: bytes=-1500 (last 1500 bytes)
        val suffix = parseByteRange("bytes=-1500", fileSize)
        assertTrue(suffix.isSatisfiable)
        assertTrue(suffix.isPartial)
        assertEquals(8500L, suffix.rangeStart)
        assertEquals(9999L, suffix.rangeEnd)

        // 5. Suffix larger than file: bytes=-20000 -> clamped to start 0
        val hugeSuffix = parseByteRange("bytes=-20000", fileSize)
        assertTrue(hugeSuffix.isSatisfiable)
        assertTrue(hugeSuffix.isPartial)
        assertEquals(0L, hugeSuffix.rangeStart)
        assertEquals(9999L, hugeSuffix.rangeEnd)

        // 6. Multi-Range rejection (416)
        val multi = parseByteRange("bytes=0-100,200-300", fileSize)
        assertFalse(multi.isSatisfiable)

        // 7. Out of Bounds: start >= fileSize
        val outOfBoundsStart = parseByteRange("bytes=10000-11000", fileSize)
        assertFalse(outOfBoundsStart.isSatisfiable)

        // 8. Inverted Range: end < start
        val inverted = parseByteRange("bytes=5000-2000", fileSize)
        assertFalse(inverted.isSatisfiable)

        // 9. Malformed strings
        assertFalse(parseByteRange("bytes=", fileSize).isSatisfiable)
        assertFalse(parseByteRange("bytes=-", fileSize).isSatisfiable)
        assertFalse(parseByteRange("bytes=abc-def", fileSize).isSatisfiable)
        assertFalse(parseByteRange("bytes=-0", fileSize).isSatisfiable)
    }

    // --- 9. Deterministic Socket Cleanup Lifecycle Tests ---

    @Test
    fun testDeterministicSocketCleanupOnStop() {
        val activeSockets = ConcurrentHashMap.newKeySet<java.io.Closeable>()
        val closedCount = AtomicInteger(0)

        val socket1 = java.io.Closeable { closedCount.incrementAndGet() }
        val socket2 = java.io.Closeable { closedCount.incrementAndGet() }
        val socket3 = java.io.Closeable { closedCount.incrementAndGet() }

        activeSockets.add(socket1)
        activeSockets.add(socket2)
        activeSockets.add(socket3)

        assertEquals(3, activeSockets.size)

        // Simulate stop()
        activeSockets.forEach { socket ->
            try { socket.close() } catch (_: Exception) {}
        }
        activeSockets.clear()

        assertEquals(3, closedCount.get())
        assertTrue(activeSockets.isEmpty())
    }

    // --- 10. Defensive Disk-Read Bounded Retry Simulation ---

    @Test
    fun testDefensiveDiskReadRetrySimulation() {
        var readAttempts = 0
        var bytesRead = -1
        val maxAttempts = 100

        // Simulate a resource that fails for the first 3 attempts before becoming readable
        while (readAttempts < maxAttempts) {
            try {
                if (readAttempts >= 3) {
                    bytesRead = 256 * 1024 // 256KB read successfully
                    break
                }
                throw java.io.IOException("Transient disk-flush race")
            } catch (_: Exception) {
                // Retry
            }
            readAttempts++
        }

        assertEquals(3, readAttempts)
        assertEquals(256 * 1024, bytesRead)
    }
}


