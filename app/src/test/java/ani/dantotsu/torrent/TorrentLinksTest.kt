package ani.dantotsu.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentLinksTest {
    @Test
    fun readsTheIndexAndStopsAtTheNextParameter() {
        assertEquals(3, TorrentLinks.fileIndex("magnet:?xt=urn:btih:abc&index=3&tr=udp://t"))
        assertEquals(7, TorrentLinks.fileIndex("http://127.0.0.1:8090/stream?hash=ab&index=7"))
    }

    @Test
    fun noIndexIsFileZero() {
        assertEquals(0, TorrentLinks.fileIndex("magnet:?xt=urn:btih:abc&tr=udp://t"))
        assertEquals(0, TorrentLinks.fileIndex("https://x/file.torrent"))
    }

    @Test
    fun ignoresIndexInsideAnotherParameterName() {
        assertEquals(0, TorrentLinks.fileIndex("magnet:?xt=urn:btih:abc&reindex=4"))
    }

    @Test
    fun detectsMagnetAndHttpTorrentSourcesIncludingQueries() {
        assertTrue(TorrentLinks.isTorrentSource("magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"))
        assertTrue(TorrentLinks.isTorrentSource("MAGNET:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"))
        assertTrue(TorrentLinks.isTorrentSource("https://example.org/download/show.torrent"))
        assertTrue(TorrentLinks.isTorrentSource("https://example.org/download/show.TORRENT?passkey=abc&index=2"))
        assertFalse(TorrentLinks.isTorrentSource("https://example.org/stream/video.mkv"))
        assertFalse(TorrentLinks.isTorrentSource("https://example.org/watch?ref=file.torrent"))
        assertFalse(TorrentLinks.isTorrentSource(null))
        assertFalse(TorrentLinks.isTorrentSource("   "))
    }

    @Test
    fun extractsUppercaseHashFromRelayAndMagnetLinks() {
        val hash = "0123456789abcdef0123456789abcdef01234567"
        assertEquals(
            hash.uppercase(),
            TorrentLinks.extractHash("http://127.0.0.1:8090/stream?hash=$hash&index=2")
        )
        assertEquals(
            hash.uppercase(),
            TorrentLinks.extractHash("magnet:?xt=urn:btih:$hash&dn=Example")
        )
        assertNull(TorrentLinks.extractHash("https://example.org/video.mp4"))
    }
}
