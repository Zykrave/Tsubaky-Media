package ani.dantotsu.media.anime.player

object MpvNetworkOptions {

    private const val MB = 1024L * 1024L

    /** Forward cache per buffer size choice (Default, Large, Huge), in MB. */
    val STREAM_BUFFER_MB = listOf(64, 256, 512)
    val TORRENT_BUFFER_MB = listOf(32, 128, 256)

    /**
     * Forward demuxer cache for [level], never more than [ramCapBytes] (a share of the
     * device's RAM) and never below the Default size. Unknown levels fall back to Default.
     */
    fun bufferBytes(level: Int, torrent: Boolean, ramCapBytes: Long = Long.MAX_VALUE): Long {
        val table = if (torrent) TORRENT_BUFFER_MB else STREAM_BUFFER_MB
        val chosen = table.getOrElse(level) { table[0] } * MB
        return chosen.coerceAtMost(ramCapBytes).coerceAtLeast(table[0] * MB)
    }

    private val SENSITIVE_HEADER_KEYS = setOf(
        "authorization",
        "cookie",
        "set-cookie",
        "x-api-key",
        "proxy-authorization",
        "token",
        "x-auth-token"
    )

    fun validateHeaderKey(key: String): String {
        val trimmed = key.trim()
        if (trimmed.contains('\r') || trimmed.contains('\n')) {
            throw IllegalArgumentException("CRLF injection detected in header key: $trimmed")
        }
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Header key cannot be empty")
        }
        return trimmed
    }

    fun validateHeaderValue(value: String): String {
        val trimmed = value.trim()
        if (trimmed.contains('\r') || trimmed.contains('\n')) {
            throw IllegalArgumentException("CRLF injection detected in header value")
        }
        return trimmed
    }

    fun extractUserAgent(headers: Map<String, String>): String? {
        val entry = headers.entries.firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
        return try {
            entry?.value?.let { validateHeaderValue(it) }
        } catch (_: Exception) {
            entry?.value?.replace("\r", "")?.replace("\n", "")?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    fun extractReferrer(headers: Map<String, String>): String? {
        val entry = headers.entries.firstOrNull {
            it.key.equals("referer", ignoreCase = true) || it.key.equals("referrer", ignoreCase = true)
        }
        return try {
            entry?.value?.let { validateHeaderValue(it) }
        } catch (_: Exception) {
            entry?.value?.replace("\r", "")?.replace("\n", "")?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    fun formatHeaderFields(headers: Map<String, String>): String {
        val filtered = headers.entries.filterNot {
            it.key.equals("user-agent", ignoreCase = true) ||
            it.key.equals("referer", ignoreCase = true) ||
            it.key.equals("referrer", ignoreCase = true)
        }
        if (filtered.isEmpty()) return ""

        return filtered.mapNotNull { entry ->
            try {
                val key = validateHeaderKey(entry.key)
                val value = validateHeaderValue(entry.value)
                // Escape backslashes and commas for MPV string list
                val escapedValue = value.replace("\\", "\\\\").replace(",", "\\,")
                "$key: $escapedValue"
            } catch (_: Exception) {
                null
            }
        }.joinToString(",")
    }

    fun buildPerFilePerformanceOptions(
        sourceClass: PlaybackSourceClass = PlaybackSourceClass.LOCAL_FILE,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        bufferLevel: Int = 0,
        ramCapBytes: Long = Long.MAX_VALUE
    ): String {
        val optionsList = mutableListOf<String>()
        val streamBytes = bufferBytes(bufferLevel, torrent = false, ramCapBytes = ramCapBytes)
        val torrentBytes = bufferBytes(bufferLevel, torrent = true, ramCapBytes = ramCapBytes)

        val ua = extractUserAgent(headers)
        if (!ua.isNullOrBlank()) {
            val escapedUa = ua.replace("\\", "\\\\").replace("\"", "\\\"").replace(",", "\\,")
            optionsList.add("user-agent=\"$escapedUa\"")
        }

        val ref = extractReferrer(headers)
        if (!ref.isNullOrBlank()) {
            val escapedRef = ref.replace("\\", "\\\\").replace("\"", "\\\"").replace(",", "\\,")
            optionsList.add("referrer=\"$escapedRef\"")
        }

        val headerFields = formatHeaderFields(headers)
        if (headerFields.isNotBlank()) {
            val escapedFields = headerFields.replace("\"", "\\\"")
            optionsList.add("http-header-fields=\"$escapedFields\"")
        }

        // Torrents too: opening at the position skips the 0:00 frame that a seek after
        // file-loaded showed first, and the relay fetches the head and cues either way.
        if (startPositionMs > 0L) {
            val startSec = TimeConverter.msToSeconds(startPositionMs)
            optionsList.add("start=$startSec")
        }

        when (sourceClass) {
            PlaybackSourceClass.DIRECT_HTTP -> {
                optionsList.add("demuxer-max-bytes=$streamBytes")
                optionsList.add("demuxer-max-back-bytes=${streamBytes / 2}")
                optionsList.add("network-timeout=20")
                optionsList.add("cache-pause-initial=no")
                optionsList.add("cache-pause-wait=1")
            }
            PlaybackSourceClass.HLS -> {
                optionsList.add("demuxer-max-bytes=$streamBytes")
                optionsList.add("network-timeout=20")
                // Beta10 revert of the beta09 experiment (`demuxer-lavf-format
                // =mpegts`): the force applies at EVERY demux_open including
                // the top-level playlist open, so variant playlists stop
                // resolving as HLS (field: working HD-2/Hostone-2 broke
                // with "loading failed"; HD-1 rendered decoder garbage).
                // Desktop mpv confirms a forced format hangs/fails playlist
                // opens that play fine unforced. The PNG-wrapped-TS problem
                // needs segment-level demuxer control, which mpv does not
                // expose via loadfile options — left unsolved rather than
                // regressing working servers. See MpvHlsDemuxerForceTest.
            }
            PlaybackSourceClass.TORRENT_LOCALHOST -> {
                optionsList.add("demuxer-max-bytes=$torrentBytes")
                optionsList.add("demuxer-max-back-bytes=${torrentBytes / 2}")
                optionsList.add("demuxer-readahead-secs=90")
                optionsList.add("demuxer-lavf-probesize=262144")
                optionsList.add("demuxer-lavf-analyzeduration=0.1")
                optionsList.add("demuxer-mkv-probe-video-duration=no")
                optionsList.add("demuxer-mkv-subtitle-preroll=no")
                optionsList.add("demuxer-lavf-buffersize=262144")
                optionsList.add("network-timeout=30")
                optionsList.add("cache=yes")
                optionsList.add("cache-pause-initial=no")
                optionsList.add("cache-pause-wait=0")
            }
            PlaybackSourceClass.LOCAL_FILE,
            PlaybackSourceClass.CONTENT_FD -> {
                // Default local options
            }
        }

        return optionsList.joinToString(",")
    }

    fun buildPerFileOptions(
        headers: Map<String, String>,
        startPositionMs: Long = 0L
    ): String {
        return buildPerFilePerformanceOptions(
            sourceClass = PlaybackSourceClass.LOCAL_FILE,
            headers = headers,
            startPositionMs = startPositionMs
        )
    }

    /**
     * Beta03: redacted one-line diagnostic for an auxiliary track attach.
     * Includes the URL without query/fragment (signed params must not leak),
     * the transport presence (user-agent/referer/extra-field counts) and the
     * header NAMES. Header VALUES are never included.
     */
    fun auxAttachLogLine(kind: String, url: String, headers: Map<String, String>): String {
        val cleanUrl = url.substringBefore('?').substringBefore('#')
        val names = headers.keys.sorted().joinToString(",")
        val hasUa = headers.keys.any { it.equals("user-agent", ignoreCase = true) }
        val hasRef = headers.keys.any { it.equals("referer", ignoreCase = true) || it.equals("referrer", ignoreCase = true) }
        val extraFields = headers.keys.count { k ->
            !k.equals("user-agent", ignoreCase = true) &&
                !k.equals("referer", ignoreCase = true) &&
                !k.equals("referrer", ignoreCase = true)
        }
        return "aux-attach kind=$kind url=$cleanUrl ua=$hasUa referer=$hasRef extraFields=$extraFields headerKeys=[$names]"
    }

    fun redactHeadersForLogging(headers: Map<String, String>): Map<String, String> {
        return headers.mapValues { (key, value) ->
            if (SENSITIVE_HEADER_KEYS.contains(key.lowercase())) {
                "<REDACTED>"
            } else {
                value
            }
        }
    }

    fun getRedactedOptionsDescription(
        headers: Map<String, String>,
        startPositionMs: Long,
        sourceClass: PlaybackSourceClass = PlaybackSourceClass.LOCAL_FILE
    ): String {
        val redactedHeaders = redactHeadersForLogging(headers)
        return "sourceClass=$sourceClass, headers=$redactedHeaders, startMs=$startPositionMs"
    }
}

