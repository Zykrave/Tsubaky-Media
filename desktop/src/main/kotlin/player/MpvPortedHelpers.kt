package player

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin ports of `:app`'s mpv networking, subtitle styling, extension arg
 * validation, subtitle policy, and autoplay helpers (zero `android.*` imports).
 */
enum class PlaybackSourceClass {
    LOCAL_FILE,
    DIRECT_HTTP,
    HLS,
}

fun classifySourceUrl(rawUrl: String): PlaybackSourceClass {
    val lower = rawUrl.trim().lowercase()
    return when {
        !lower.startsWith("http://") && !lower.startsWith("https://") -> PlaybackSourceClass.LOCAL_FILE
        lower.contains(".m3u8") -> PlaybackSourceClass.HLS
        else -> PlaybackSourceClass.DIRECT_HTTP
    }
}

object MpvNetworkOptions {

    private const val MB = 1024L * 1024L

    /** Forward cache per buffer size choice (Default, Large, Huge), in MB. */
    val STREAM_BUFFER_MB = listOf(64, 256, 512)

    fun bufferBytes(level: Int, ramCapBytes: Long = Long.MAX_VALUE): Long {
        val chosen = STREAM_BUFFER_MB.getOrElse(level) { STREAM_BUFFER_MB[0] } * MB
        return chosen.coerceAtMost(ramCapBytes).coerceAtLeast(STREAM_BUFFER_MB[0] * MB)
    }

    private val SENSITIVE_HEADER_KEYS = setOf(
        "authorization",
        "cookie",
        "set-cookie",
        "x-api-key",
        "proxy-authorization",
        "token",
        "x-auth-token",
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
        ramCapBytes: Long = Long.MAX_VALUE,
    ): String {
        val optionsList = mutableListOf<String>()
        val streamBytes = bufferBytes(bufferLevel, ramCapBytes = ramCapBytes)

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

        if (startPositionMs > 0L) {
            val startSec = startPositionMs / 1000.0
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
                // Intentionally do NOT force demuxer-lavf-format=mpegts so HLS variant playlists resolve properly
                optionsList.add("demuxer-max-bytes=$streamBytes")
                optionsList.add("network-timeout=20")
            }
            PlaybackSourceClass.LOCAL_FILE -> Unit
        }

        return optionsList.joinToString(",")
    }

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

    fun redactHeadersForLogging(headers: Map<String, String>): Map<String, String> =
        headers.mapValues { (key, value) ->
            if (SENSITIVE_HEADER_KEYS.contains(key.lowercase())) "<REDACTED>" else value
        }

    fun getRedactedOptionsDescription(
        headers: Map<String, String>,
        startPositionMs: Long,
        sourceClass: PlaybackSourceClass = PlaybackSourceClass.LOCAL_FILE,
    ): String {
        val redactedHeaders = redactHeadersForLogging(headers)
        return "sourceClass=$sourceClass, headers=$redactedHeaders, startMs=$startPositionMs"
    }
}

object MpvSubtitleStyleMapper {

    fun colorToMpvHex(colorInt: Int): String {
        val alpha = (colorInt ushr 24) and 0xFF
        val red = (colorInt ushr 16) and 0xFF
        val green = (colorInt ushr 8) and 0xFF
        val blue = colorInt and 0xFF
        return if (alpha < 255) {
            String.format("#%02X%02X%02X%02X", alpha, red, green, blue)
        } else {
            String.format("#%02X%02X%02X", red, green, blue)
        }
    }

    fun spToMpvScaledSize(fontSizeSp: Float): Int =
        (fontSizeSp * 2.75f).roundToInt().coerceIn(12, 160)

    fun strokeToMpvBorder(stroke: Float): Double =
        (stroke * 3.0 / 8.0).coerceIn(0.0, 12.0)

    fun sourceScaling(scale: Float): Pair<String, Double> {
        val s = scale.toDouble().coerceIn(0.5, 2.0)
        return if (abs(s - 1.0) < 0.001) "no" to 1.0 else "scale" to s
    }

    fun dpToMpvScaledMargin(marginDp: Int): Int =
        (marginDp * 1.5f).roundToInt().coerceIn(0, 300)
}

object ExtensionMpvArgs {

    private val ALLOWED_KEYS = setOf("demuxer-lavf-o")
    private val VALUE_RE = Regex("^[A-Za-z0-9_+=.,:;@/%-]{1,128}$")

    fun sanitize(args: List<Pair<String, String>>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((rawKey, rawValue) in args) {
            val key = rawKey.trim()
            if (key.isEmpty() || key !in ALLOWED_KEYS || out.containsKey(key)) continue
            val value = rawValue.trim()
            if (!VALUE_RE.matches(value)) continue
            out[key] = value
        }
        return out
    }

    fun toFileOptions(sanitized: Map<String, String>): String =
        sanitized.entries.joinToString(",") { (key, value) ->
            val escaped = value.replace("\"", "\\\"")
            "$key=\"$escaped\""
        }
}

enum class SubtitleStylingMode {
    AUTO_BY_SOURCE,
    EDITOTSU_ALWAYS,
    SOURCE_ALWAYS,
    CUSTOM;

    companion object {
        fun fromId(id: String?): SubtitleStylingMode =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: AUTO_BY_SOURCE
    }
}

enum class PlaybackOrigin {
    EXTENSION_STREAM,
    TORRENT,
    DOWNLOAD,
    LOCAL,
}

data class CustomStylingPrefs(
    val streamingUseSource: Boolean = false,
    val localUseSource: Boolean = true,
)

fun originFromSourceClass(
    sourceClass: PlaybackSourceClass,
    isDownload: Boolean = false,
): PlaybackOrigin = when {
    isDownload -> PlaybackOrigin.DOWNLOAD
    sourceClass == PlaybackSourceClass.HLS || sourceClass == PlaybackSourceClass.DIRECT_HTTP ->
        PlaybackOrigin.EXTENSION_STREAM
    else -> PlaybackOrigin.LOCAL
}

fun shouldUseSourceSubtitleStyling(
    mode: SubtitleStylingMode,
    origin: PlaybackOrigin,
    custom: CustomStylingPrefs = CustomStylingPrefs(),
): Boolean = when (mode) {
    SubtitleStylingMode.EDITOTSU_ALWAYS -> false
    SubtitleStylingMode.SOURCE_ALWAYS -> true
    SubtitleStylingMode.CUSTOM -> when (origin) {
        PlaybackOrigin.EXTENSION_STREAM -> custom.streamingUseSource
        PlaybackOrigin.TORRENT,
        PlaybackOrigin.DOWNLOAD,
        PlaybackOrigin.LOCAL,
        -> custom.localUseSource
    }
    SubtitleStylingMode.AUTO_BY_SOURCE -> when (origin) {
        PlaybackOrigin.EXTENSION_STREAM -> false
        PlaybackOrigin.TORRENT,
        PlaybackOrigin.DOWNLOAD,
        PlaybackOrigin.LOCAL,
        -> true
    }
}

object AutoplayPolicy {

    const val IDLE_TIMEOUT_MS: Long = 60L * 60L * 1000L

    enum class Decision { ADVANCE, CANCELLED, NONE }

    fun decide(
        autoPlayOn: Boolean,
        nearPhysicalEnd: Boolean,
        interactedRecently: Boolean,
    ): Decision = when {
        !autoPlayOn || !nearPhysicalEnd -> Decision.NONE
        interactedRecently -> Decision.ADVANCE
        else -> Decision.CANCELLED
    }

    fun shouldAdvance(
        autoPlayOn: Boolean,
        nearPhysicalEnd: Boolean,
        interactedRecently: Boolean,
    ): Boolean = decide(autoPlayOn, nearPhysicalEnd, interactedRecently) == Decision.ADVANCE
}

class AutoplayEndGate {
    private var handled = false

    fun tryConsume(): Boolean {
        if (handled) return false
        handled = true
        return true
    }

    fun rearm() {
        handled = false
    }
}
