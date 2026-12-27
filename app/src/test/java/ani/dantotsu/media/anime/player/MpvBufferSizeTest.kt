package ani.dantotsu.media.anime.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvBufferSizeTest {

    private val mb = 1024L * 1024L

    @Test
    fun defaultKeepsTheOldSizes() {
        val http = MpvNetworkOptions.buildPerFilePerformanceOptions(PlaybackSourceClass.DIRECT_HTTP)
        assertTrue(http.contains("demuxer-max-bytes=67108864"))
        assertTrue(http.contains("demuxer-max-back-bytes=33554432"))
    }

    @Test
    fun largerChoicesGrowEachSource() {
        assertEquals(512 * mb, MpvNetworkOptions.bufferBytes(2))
        val hls = MpvNetworkOptions.buildPerFilePerformanceOptions(PlaybackSourceClass.HLS, bufferLevel = 1)
        assertTrue(hls.contains("demuxer-max-bytes=${256 * mb}"))
    }

    @Test
    fun ramCapLimitsButNeverGoesBelowDefault() {
        assertEquals(384 * mb, MpvNetworkOptions.bufferBytes(2, ramCapBytes = 384 * mb))
        assertEquals(64 * mb, MpvNetworkOptions.bufferBytes(2, ramCapBytes = 16 * mb))
        assertEquals(64 * mb, MpvNetworkOptions.bufferBytes(7))
    }
}
