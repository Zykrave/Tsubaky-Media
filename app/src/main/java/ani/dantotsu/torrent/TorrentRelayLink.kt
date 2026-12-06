package ani.dantotsu.torrent

/** A link to the local torrent relay (TorrentServerManager.getLink), parsed back. */
data class TorrentRelayLink(val hash: String, val index: Int) {
    companion object {
        private val PATTERN =
            Regex("""^http://127\.0\.0\.1:\d+/stream\?hash=([0-9A-Fa-f]{40})&index=(\d+)$""")

        fun parse(url: String): TorrentRelayLink? {
            val m = PATTERN.matchEntire(url.trim()) ?: return null
            val index = m.groupValues[2].toIntOrNull() ?: return null
            return TorrentRelayLink(m.groupValues[1].uppercase(), index)
        }
    }
}

/** Shared parsing for torrent links handed around the player, downloader, and picker. */
object TorrentLinks {
    private val INDEX = Regex("""[?&]index=(\d+)""")
    private val BTIH_HEX = Regex("""urn:btih:([0-9A-Fa-f]{40})(?:[&#]|$)""", RegexOption.IGNORE_CASE)

    /**
     * The file index in a magnet/relay link (`index=N`), 0 when absent. Stops at the next
     * parameter: the old copies read "3&tr=..." as not-a-number and fell back to file 0.
     */
    fun fileIndex(url: String): Int =
        INDEX.find(url)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /**
     * True for magnet URIs and `.torrent` URLs/paths (including http(s) URLs with query
     * parameters or uppercase extensions, e.g. `https://host/file.torrent?passkey=123`).
     */
    fun isTorrentSource(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("magnet:", ignoreCase = true)) return true
        val pathOnly = trimmed.substringBefore('#').substringBefore('?')
        return pathOnly.endsWith(".torrent", ignoreCase = true)
    }

    /**
     * Extracts an uppercase 40-hex info-hash from either a local relay link or a hex magnet URI.
     * Used by idle-torrent cleanup so queued downloads keep their torrent alive.
     */
    fun extractHash(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        TorrentRelayLink.parse(trimmed)?.let { return it.hash }
        return BTIH_HEX.find(trimmed)?.groupValues?.get(1)?.uppercase()
    }
}
