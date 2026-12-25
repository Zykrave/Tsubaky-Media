package ani.dantotsu.media.anime.player

import android.net.Uri
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.connections.subtitles.OpenSubRestItem
import ani.dantotsu.connections.subtitles.OpenSubtitlesRestApi
import ani.dantotsu.connections.subtitles.StremioSub
import ani.dantotsu.connections.subtitles.SubSourceSub
import ani.dantotsu.connections.subtitles.SubSourceSubtitles
import ani.dantotsu.connections.subtitles.WyzieSub
import ani.dantotsu.defaultHeaders
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.EpisodeSubtitleStore
import ani.dantotsu.media.anime.PlayerActivity
import ani.dantotsu.media.anime.legacySubLangKey
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

class PlayerSubtitleManager(
    private val activity: AppCompatActivity,
    private val model: MediaDetailsViewModel,
    private val getEngine: () -> PlaybackEngine?
) {

    init {
        // A new player starts from the global delays (Settings > Player).
        PlayerSyncSession.reset()
    }

    private fun prefSubtitleDelay(): Long = PrefManager.getVal<Int>(PrefName.SubtitleDelayMs).toLong()
    private fun prefAudioDelay(): Long = PrefManager.getVal<Int>(PrefName.AudioDelayMs).toLong()

    /** The subtitle delay mpv has: the global preference unless Sync changed it. 0 when the engine has none. */
    val subtitleDelayMs: Long
        get() = if (getEngine()?.supportsSubtitleDelay == false) 0L
        else PlayerSyncSession.subtitle.effective(prefSubtitleDelay())

    /** The audio delay mpv has: the global preference unless Sync changed it. 0 when the engine has none. */
    val audioDelayMs: Long
        get() = if (getEngine()?.supportsAudioDelay == false) 0L
        else PlayerSyncSession.audio.effective(prefAudioDelay())

    var activeSubtitleDisplayName: String? = null
        private set
    var activeSubtitleId: String? = null
        private set

    private var currentActiveSubFile: File? = null
    private var currentActiveSubRawContent: String? = null
    private var currentActiveSubFormat: String = "SRT"
    private var currentActiveSubLang: String = ""
    private var serverSubJob: Job? = null
    private var onlineSubJob: Job? = null
    // Beta03 CP3 safety: generation-gate for async server-subtitle downloads.
    // A completion applies only while its captured generation is still current;
    // any newer intent (Off / Track / online / local / newer server choice)
    // supersedes it. See ServerSubIntentGate and CP3-B02-1..6.
    private val serverSubIntentGate = ServerSubIntentGate()

    /**
     * Record a newer superseding subtitle intent (explicit Off, embedded
     * track, online/local selection). Cancels any in-flight server or online
     * download and invalidates its completion even if it already finished fetching.
     */
    fun noteSupersedingIntent() {
        serverSubIntentGate.supersede()
        serverSubJob?.cancel()
        onlineSubJob?.cancel()
    }

    @Volatile var pendingSubtitleLabel: String? = null
    @Volatile var pendingTrackId: String? = null
    @Volatile var initialSubtitleLabel: String? = null

    /**
     * Last classified playback origin. The settings-return path re-applies
     * preferences without a fresh request, so it reuses this value.
     */
    @Volatile var lastPlaybackOrigin: PlaybackOrigin = PlaybackOrigin.EXTENSION_STREAM
        private set

    fun notePlaybackOrigin(origin: PlaybackOrigin) {
        lastPlaybackOrigin = origin
    }

    fun applySubtitlePreferences(origin: PlaybackOrigin? = null) {
        val engine = getEngine() ?: return
        val resolvedOrigin = origin ?: lastPlaybackOrigin
        lastPlaybackOrigin = resolvedOrigin
        // Beta07 styling policy: streams default to Editotsu styling,
        // torrents/downloads/local default to source styling. Centralized
        // in SubtitleStylingStore; no source-type conditionals here.
        val useSourceStyling = SubtitleStylingStore.shouldUseSource(resolvedOrigin)

        if (useSourceStyling) {
            engine.applySubtitleStyle(
                SubtitleStyle(
                    mode = SubtitleStyleMode.SOURCE,
                    sourceScale = PrefManager.getVal<Float>(PrefName.SourceSubScale),
                )
            )
        } else {
            val fontSize = PrefManager.getVal<Int>(PrefName.FontSize).toFloat()
            val textColor = PrefManager.getVal<Int>(PrefName.PrimaryColor)
            val borderColor = PrefManager.getVal<Int>(PrefName.SecondaryColor)
            val bgColor = PrefManager.getVal<Int>(PrefName.SubBackground)
            val borderWidth = PrefManager.getVal<Float>(PrefName.SubStroke)
            val bottomMargin = PrefManager.getVal<Float>(PrefName.SubBottomMargin).toInt()
            // Family strings must be exact internal font names: with
            // sub-font-provider=none mpv performs no fuzzy matching and a
            // miss renders blank subtitles (see MpvSubtitleFonts).
            val font = MpvSubtitleFonts.forIndex(PrefManager.getVal<Int>(PrefName.Font))
            val fontFile = File(activity.filesDir, "fonts/${font.fileName}")

            engine.applySubtitleStyle(
                SubtitleStyle(
                    mode = SubtitleStyleMode.CUSTOM,
                    fontFamily = font.family,
                    fontFile = if (fontFile.exists()) fontFile else null,
                    fontSizeSp = fontSize,
                    textColor = textColor,
                    borderColor = borderColor,
                    backgroundColor = bgColor,
                    borderWidth = borderWidth,
                    bottomMarginDp = bottomMargin
                )
            )
        }
    }

    fun setActiveServerSubtitle(sub: Subtitle?, explicitUserAction: Boolean = false) {
        if (sub == null) {
            currentActiveSubFile = null
            currentActiveSubRawContent = null
            activeSubtitleDisplayName = null
            activeSubtitleId = null
            serverSubJob?.cancel()
            return
        }
        val formatStr = when (sub.type) {
            SubtitleType.ASS -> "ASS"
            SubtitleType.VTT -> "VTT"
            SubtitleType.SRT -> "SRT"
            else -> "SRT"
        }
        currentActiveSubFormat = formatStr
        currentActiveSubLang = sub.language
        activeSubtitleDisplayName = "${sub.language} [Server]"
        activeSubtitleId = sub.language

        serverSubJob?.cancel()
        // Beta03: capture intent ownership BEFORE the async fetch. If a newer
        // intent (Off/Track/newer server) is recorded while this downloads,
        // the late completion below is dropped (CP3-B02-1..4).
        val intentGen = serverSubIntentGate.newRequest()
        val rawUrl = sub.file.url
        val resolvedUrl = resolveSubtitleUrl(rawUrl, "", "")
        val hasSupportedScheme = resolvedUrl.startsWith("http://", ignoreCase = true) ||
            resolvedUrl.startsWith("https://", ignoreCase = true)
        if (resolvedUrl.isNotBlank() && hasSupportedScheme) {
            serverSubJob = activity.lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val client = Injekt.get<NetworkHelper>().client
                    val requestBuilder = Request.Builder().url(resolvedUrl)
                    defaultHeaders.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
                    sub.file.headers?.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
                    client.newCall(requestBuilder.build()).execute().use { response ->
                        if (response.isSuccessful) {
                            val bytes = response.body?.bytes()
                            val decoded = if (bytes != null && bytes.isNotEmpty()) {
                                decodeSubtitleBytes(bytes, resolvedUrl)
                            } else {
                                null
                            }
                            val content = decoded?.second
                            if (!content.isNullOrBlank()) {
                                val detected = detectSubtitleFormat(content, decoded.first)
                                val ext = when (detected) {
                                    "ASS" -> "ass"
                                    "VTT" -> "vtt"
                                    "TTML" -> "ttml"
                                    else -> when (formatStr) {
                                        "ASS" -> "ass"
                                        "VTT" -> "vtt"
                                        else -> "srt"
                                    }
                                }
                                val langName = sub.language
                                val file = File(activity.cacheDir, "server_sub_${langName.hashCode()}.$ext")
                                file.writeText(if (ext == "ass") stripAssPositioning(content) else content)
                                currentActiveSubFile = file
                                currentActiveSubRawContent = content
                                // 0.5.0-beta02: mpv's remote `sub-add` fetch often fails on
                                // streaming hosts (referer/cookie-gated), silently leaving
                                // the selected server subtitle undisplayed while the dialog
                                // still shows it checked. Hand the already-downloaded cache
                                // file to the engine like the Online/Local paths do.
                                withContext(Dispatchers.Main) {
                                    // Beta03: stale completions never register as
                                    // the newest intent (CP3-B02-1..4).
                                    if (!serverSubIntentGate.isCurrent(intentGen)) {
                                        Log.e("SubsDebug", "Server sub dropped: stale intentGen=$intentGen current=${serverSubIntentGate.current()}")
                                        return@withContext
                                    }
                                    applyServerSubFallback(file, langName, explicitUserAction)
                                }
                            } else {
                                Log.e("SubsDebug", "Server sub blank body: url=$resolvedUrl")
                                clearPendingSelectionIfMatch(sub.language)
                                showSubErrorToast("Subtitle download returned empty content")
                            }
                        } else {
                            Log.e("SubsDebug", "Server sub HTTP ${response.code}: url=$resolvedUrl")
                            clearPendingSelectionIfMatch(sub.language)
                            showSubErrorToast("Failed to download subtitle: HTTP ${response.code}")
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SubsDebug", "Server sub exception: url=$resolvedUrl err=${e.message}")
                    Logger.log("PlayerSubtitleManager: Server sub cache error: ${e.message}")
                    clearPendingSelectionIfMatch(sub.language)
                    showSubErrorToast("Failed to load server subtitle: ${e.message}")
                }
            }
        } else {
            Log.e("SubsDebug", "Server sub unresolved/blank URL: raw=$rawUrl resolved=$resolvedUrl")
            clearPendingSelectionIfMatch(sub.language)
            showSubErrorToast("Failed to load server subtitle: invalid URL")
        }
    }

    /**
     * 0.5.0-beta02 fallback: attach the downloaded server-subtitle cache file to
     * the engine. Server subtitles are the only path that asks mpv to fetch a
     * remote URL directly (`sub-add` at FILE_LOADED); streaming hosts often deny
     * that fetch, leaving the dialog checked but nothing rendered. The Online and
     * Local tabs never hit this because they download first and `sub-add` a local
     * file. This gives server subtitles the same treatment.
     *
     * CP3-safe by construction: request-carried (non-explicit) attaches go through
     * the standard pending-external handshake and never override an Off; a live
     * user tap behaves like the Online/Local tabs (explicit). When the remote
     * `sub-add` already succeeded (an external subtitle is selected), this is a
     * no-op so no duplicate track is created.
     */
    private fun applyServerSubFallback(file: File, lang: String, explicitUserAction: Boolean) {
        if (!file.exists()) {
            Log.e("SubsDebug", "applyServerSubFallback skipped: file missing ${file.absolutePath}")
            return
        }
        val engine = getEngine() ?: run {
            Log.e("SubsDebug", "applyServerSubFallback skipped: engine null")
            return
        }
        if (!explicitUserAction) {
            val selectedExternalPresent = engine.availableTracks.any {
                it.type == TrackType.SUBTITLE && it.external && it.selected
            }
            if (selectedExternalPresent) {
                Log.e("SubsDebug", "applyServerSubFallback skipped: external track already selected")
                return
            }
            // Also skip when an external track for the same language/URL was already attached by remote sub-add.
            val normLang = lang.trim().lowercase(Locale.ROOT)
            val matchingRemotePresent = engine.availableTracks.any {
                it.type == TrackType.SUBTITLE && it.external && (
                    it.language?.trim()?.lowercase(Locale.ROOT) == normLang ||
                        it.name?.trim()?.lowercase(Locale.ROOT) == normLang
                    )
            }
            if (matchingRemotePresent) {
                Log.e("SubsDebug", "applyServerSubFallback skipped: matching remote track already attached lang=$lang")
                return
            }
        }
        val label = "Server: $lang"
        // Remove any older synthetic server cache track so track-list never accumulates duplicates.
        engine.removeExternalSubtitleTracks {
            it.external && (
                (it.name?.startsWith("Server:") == true || it.externalFilename?.contains("server_sub_") == true) &&
                    it.externalFilename != file.absolutePath
                )
        }
        val serverHead200 = runCatching { file.readText().take(200).replace("\r", "\\r").replace("\n", "\\n") }.getOrDefault("<unreadable>")
        Log.e("SubsDebug", "applyServerSubFallback -> addExternalSubtitle path=${file.absolutePath} bytes=${file.length()} lang=$lang explicit=$explicitUserAction head200=$serverHead200")
        engine.addExternalSubtitle(
            file.absolutePath,
            label,
            lang.ifBlank { "und" },
            select = true,
            explicitUserAction = explicitUserAction
        )
    }

    fun setSubtitleDelay(delayMs: Long): Boolean {
        // HOLD4 B6: when the bound backend cannot apply delays, refuse here
        // so the Sync UI never displays an unapplied value as current.
        // A no-op reset to the already-current value stays allowed.
        if (!resolveDelayApplicable(getEngine()?.supportsSubtitleDelay ?: true, delayMs, subtitleDelayMs)) {
            snackString("Sync delay is not available for DRM playback yet", activity)
            return false
        }
        PlayerSyncSession.subtitle.set(delayMs, prefSubtitleDelay())
        Logger.log("PlayerSubtitleManager: Subtitle delay set to ${delayMs}ms")
        getEngine()?.setSubtitleDelay(delayMs)
        return true
    }

    fun setAudioDelay(delayMs: Long): Boolean {
        if (!resolveDelayApplicable(getEngine()?.supportsAudioDelay ?: true, delayMs, audioDelayMs)) {
            snackString("Sync delay is not available for DRM playback yet", activity)
            return false
        }
        PlayerSyncSession.audio.set(delayMs, prefAudioDelay())
        Logger.log("PlayerSubtitleManager: Audio delay set to ${delayMs}ms")
        getEngine()?.setAudioDelay(delayMs)
        return true
    }

    fun shiftSubtitleTimestamps(content: String, format: String, delayMs: Long): String {
        if (delayMs == 0L) return content

        fun shiftSrtVttTime(timeStr: String): String {
            val isComma = timeStr.contains(",")
            val delimiter = if (isComma) "," else "."
            val cleanStr = timeStr.trim().replace(",", ".")
            val parts = cleanStr.split(":", ".")
            val hours: Long
            val mins: Long
            val secs: Long
            val millis: Long
            if (parts.size == 4) {
                hours = parts[0].toLongOrNull() ?: 0L
                mins = parts[1].toLongOrNull() ?: 0L
                secs = parts[2].toLongOrNull() ?: 0L
                millis = parts[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            } else if (parts.size == 3) {
                hours = 0L
                mins = parts[0].toLongOrNull() ?: 0L
                secs = parts[1].toLongOrNull() ?: 0L
                millis = parts[2].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            } else return timeStr

            val totalMs = (hours * 3600000L) + (mins * 60000L) + (secs * 1000L) + millis
            val newTotalMs = (totalMs + delayMs).coerceAtLeast(0L)

            val newHours = newTotalMs / 3600000L
            val newMins = (newTotalMs % 3600000L) / 60000L
            val newSecs = (newTotalMs % 60000L) / 1000L
            val newMillis = newTotalMs % 1000L

            return "%02d:%02d:%02d%s%03d".format(newHours, newMins, newSecs, delimiter, newMillis)
        }

        fun shiftAssTime(timeStr: String): String {
            val parts = timeStr.trim().split(":", ".")
            if (parts.size != 4) return timeStr
            val hours = parts[0].toLongOrNull() ?: 0L
            val mins = parts[1].toLongOrNull() ?: 0L
            val secs = parts[2].toLongOrNull() ?: 0L
            val centis = parts[3].padEnd(2, '0').take(2).toLongOrNull() ?: 0L

            val totalMs = (hours * 3600000L) + (mins * 60000L) + (secs * 1000L) + (centis * 10L)
            val newTotalMs = (totalMs + delayMs).coerceAtLeast(0L)

            val newHours = newTotalMs / 3600000L
            val newMins = (newTotalMs % 3600000L) / 60000L
            val newSecs = (newTotalMs % 60000L) / 1000L
            val newCentis = (newTotalMs % 1000L) / 10L

            return "%d:%02d:%02d.%02d".format(newHours, newMins, newSecs, newCentis)
        }

        val srtVttRegex = Regex("""^(\d{1,2}:\d{2}:\d{2}[,\.]\d{3}|\d{2}:\d{2}[,\.]\d{3})\s*-->\s*(\d{1,2}:\d{2}:\d{2}[,\.]\d{3}|\d{2}:\d{2}[,\.]\d{3})(.*)$""")
        val assDialogueRegex = Regex("""^(Dialogue:\s*[^,]+,)(\d+:\d{2}:\d{2}\.\d{2}),(\d+:\d{2}:\d{2}\.\d{2})(,.*)$""", RegexOption.IGNORE_CASE)

        return when (format.uppercase(Locale.ROOT)) {
            "ASS", "SSA" -> {
                content.lines().joinToString("\n") { line ->
                    val match = assDialogueRegex.find(line.trim())
                    if (match != null) {
                        val prefix = match.groupValues[1]
                        val start = shiftAssTime(match.groupValues[2])
                        val end = shiftAssTime(match.groupValues[3])
                        val suffix = match.groupValues[4]
                        "$prefix$start,$end$suffix"
                    } else {
                        line
                    }
                }
            }
            else -> {
                content.lines().joinToString("\n") { line ->
                    val trimmed = line.trim()
                    val match = srtVttRegex.find(trimmed)
                    if (match != null) {
                        val start = shiftSrtVttTime(match.groupValues[1])
                        val end = shiftSrtVttTime(match.groupValues[2])
                        val extra = match.groupValues[3]
                        "$start --> $end$extra"
                    } else {
                        line
                    }
                }
            }
        }
    }

    fun clearTransientSubtitleCache(episodeId: String) {
        model.clearFetchedSubtitles(episodeId)
        model.clearLocalSubtitles(episodeId)
        try {
            activity.cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("online_subtitle_") || file.name.startsWith("local_sub_") || file.name.startsWith("shifted_") || file.name.startsWith("server_sub_")) {
                    file.delete()
                }
            }
        } catch (e: Exception) {
            Log.e("PlayerSubtitleManager", "clearTransientSubtitleCache error: ${e.message}")
        }
    }

    /**
     * Shared persistence for completed online fetches (HOLD1 item 2,
     * HOLD3 serialized commit): records the choice under the CAPTURED
     * episode identity with an app-private file copy. The freshness
     * re-check and the commit are one locked unit — a superseding Off or
     * newer selection cannot slip between them. Returns false (nothing
     * written) when stale. Runs on IO; the store owns failure handling.
     */
    private fun persistOnlineRecord(
        mediaId: Int,
        episodeNumber: String,
        id: String,
        displayName: String,
        provider: String,
        lang: String,
        sourceFile: File,
        isCurrent: () -> Boolean,
    ): Boolean {
        return runCatching {
            EpisodeSubtitleStore.saveSubtitleIfCurrent(
                filesDir = activity.filesDir,
                mediaId = mediaId,
                episodeNumber = episodeNumber,
                sub = EpisodeSubtitleStore.SavedEpisodeSubtitle(
                    id = id,
                    displayName = displayName,
                    provider = provider,
                    language = lang
                ),
                sourceFile = sourceFile,
                isCurrent = isCurrent
            )
        }.onFailure { err ->
            Log.e("SubsDebug", "persistOnlineRecord failed: id=$id media=$mediaId ep=$episodeNumber err=${err.message}")
        }.getOrDefault(false)
    }

    @Volatile
    private var activeEpisodeNumber: String? = null

    fun setCurrentEpisodeNumber(episodeNumber: String?) {
        activeEpisodeNumber = episodeNumber?.takeIf { it.isNotBlank() }
    }

    private fun resolveActiveEpisodeNumber(explicitEpisodeNumber: String? = null): String? {
        if (!explicitEpisodeNumber.isNullOrBlank()) return explicitEpisodeNumber
        activeEpisodeNumber?.takeIf { it.isNotBlank() }?.let { return it }
        runCatching { model.getEpisode().value?.number }.getOrNull()
            ?.takeIf { it.isNotBlank() }?.let { return it }
        runCatching { PlayerActivity.media.anime?.selectedEpisode }.getOrNull()
            ?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching { model.getMedia().value?.anime?.selectedEpisode }.getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun markPendingOnlineSelection(id: String, displayName: String, provider: String) {
        activeSubtitleDisplayName = "$displayName ($provider)"
        activeSubtitleId = id
    }

    private fun clearPendingSelectionIfMatch(id: String) {
        if (activeSubtitleId == id) {
            activeSubtitleId = null
            activeSubtitleDisplayName = null
        }
    }

    private fun showSubErrorToast(message: String) {
        activity.runOnUiThread {
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun detectSubtitleFormat(content: String, hintName: String = ""): String {
        val trimmed = content.trimStart()
        val hint = hintName.lowercase(Locale.ROOT)
        return when {
            trimmed.startsWith("WEBVTT") || hint.endsWith(".vtt") -> "VTT"
            content.contains("[Script Info]") || content.contains("[Events]") || hint.endsWith(".ass") || hint.endsWith(".ssa") -> "ASS"
            content.contains("<tt ") || content.contains("<tt>") || hint.endsWith(".ttml") -> "TTML"
            else -> "SRT"
        }
    }

    private fun decodeSubtitleBytes(bytes: ByteArray, hintName: String = ""): Pair<String, String>? {
        if (bytes.isEmpty()) return null
        // ZIP magic bytes: PK\x03\x04
        if (bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
        ) {
            runCatching {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zipIn ->
                    var entry = zipIn.nextEntry
                    while (entry != null) {
                        val lower = entry.name.lowercase(Locale.ROOT)
                        if (!entry.isDirectory && (lower.endsWith(".srt") || lower.endsWith(".ass") || lower.endsWith(".vtt") || lower.endsWith(".ssa") || lower.endsWith(".ttml"))) {
                            return Pair(entry.name, zipIn.readBytes().toString(Charsets.UTF_8))
                        }
                        entry = zipIn.nextEntry
                    }
                }
            }.onFailure { err ->
                Log.e("SubsDebug", "ZIP decode error ($hintName): ${err.message}")
            }
        }
        // GZIP magic bytes: 0x1F 0x8B
        if (bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            val gzText = runCatching {
                GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes().toString(Charsets.UTF_8) }
            }.onFailure { err ->
                Log.e("SubsDebug", "GZIP decode error ($hintName): ${err.message}")
            }.getOrNull()
            if (!gzText.isNullOrBlank()) {
                return Pair(hintName.removeSuffix(".gz"), gzText)
            }
        }
        return Pair(hintName, bytes.toString(Charsets.UTF_8))
    }

    /**
     * Outcome of one restore attempt (HOLD2 blocker 1): callers must never
     * treat a scheduled-or-skipped restore as an attached subtitle.
     */
    enum class RestoreOutcome {
        /** File validated and attached to the ready engine. */
        ATTACHED,
        /** No local file; re-download kicked off through the gated path. */
        SCHEDULED,
        /** No record, unusable record, or no engine — legacy path owns. */
        SKIPPED,
    }

    /**
     * Side-effect-free restore eligibility probe for episode start: returns
     * the validated record when it is worth skipping legacy selection for
     * (usable owned file, or a URL to re-download), else null.
     */
    fun peekSavedOnlineSubtitle(
        mediaId: Int,
        episodeNumber: String,
    ): EpisodeSubtitleStore.SavedEpisodeSubtitle? {
        val saved = EpisodeSubtitleStore.getSavedSubtitle(mediaId, episodeNumber) ?: return null
        val path = saved.filePath
        if (!path.isNullOrBlank()) {
            val ownedDir = File(activity.filesDir, ani.dantotsu.media.anime.SAVED_SUBS_DIR)
            val file = File(path)
            if (ani.dantotsu.media.anime.isOwnedSubtitleFile(ownedDir, path) &&
                file.exists() && file.length() > 0
            ) {
                return saved
            }
        }
        return if (!saved.url.isNullOrBlank()) saved else null
    }

    /**
     * Restores a persisted per-episode online subtitle (HOLD1 item 1,
     * upstream 36d57c56; HOLD2 blocker 1: attach ONLY with a ready engine).
     * Must be invoked after the playback engine exists — file attach with
     * no engine returns SKIPPED instead of a false success. URL fallback
     * re-downloads through the normal generation-gated path (SCHEDULED).
     * Missing/corrupt/foreign files never throw and never attach. Callers
     * gate on explicit Off/embedded/local and newer selections BEFORE
     * invoking.
     */
    fun restoreSavedOnlineSubtitle(mediaId: Int, episodeNumber: String): RestoreOutcome {
        val saved = EpisodeSubtitleStore.getSavedSubtitle(mediaId, episodeNumber)
            ?: return RestoreOutcome.SKIPPED
        val path = saved.filePath
        if (!path.isNullOrBlank()) {
            val ownedDir = File(activity.filesDir, ani.dantotsu.media.anime.SAVED_SUBS_DIR)
            if (ani.dantotsu.media.anime.isOwnedSubtitleFile(ownedDir, path)) {
                val file = File(path)
                if (file.exists() && file.length() > 0) {
                    if (getEngine() == null) return RestoreOutcome.SKIPPED
                    val format = when {
                        file.name.endsWith(".vtt", ignoreCase = true) -> "VTT"
                        file.name.endsWith(".ass", ignoreCase = true) ||
                            file.name.endsWith(".ssa", ignoreCase = true) -> "ASS"
                        file.name.endsWith(".ttml", ignoreCase = true) -> "TTML"
                        else -> "SRT"
                    }
                    applySubtitleFromFile(file, saved.language, format, saved.displayName, saved.id, saved.provider)
                    return RestoreOutcome.ATTACHED
                }
            }
        }
        if (!saved.url.isNullOrBlank()) {
            applyOnlineSubtitleUrl(saved.url, saved.id, saved.language, saved.displayName, saved.provider)
            return RestoreOutcome.SCHEDULED
        }
        return RestoreOutcome.SKIPPED
    }

    /**
     * LANE-B P1 (#72, upstream 36d57c56): clears the live online-subtitle
     * state and, when an explicit disable/switch names an episode, its
     * persisted [EpisodeSubtitleStore] record. Never called on episode
     * change or playback — persistence is per-episode memory.
     */
    fun clearOnlineSubtitle(
        mediaId: Int? = null,
        clearPersistedForEp: String? = null,
        removeAllExternal: Boolean = false,
    ) {
        currentActiveSubFile = null
        currentActiveSubRawContent = null
        activeSubtitleDisplayName = null
        activeSubtitleId = null
        pendingTrackId = null
        pendingSubtitleLabel = null
        serverSubJob?.cancel()
        onlineSubJob?.cancel()
        getEngine()?.removeExternalSubtitleTracks { track ->
            if (removeAllExternal) {
                track.external
            } else {
                track.external && (
                    track.name?.startsWith("Online:") == true ||
                        track.externalFilename?.contains("online_subtitle_") == true
                    )
            }
        }
        if (mediaId != null) {
            val savedLang: String? = PrefManager.getNullableCustomVal(legacySubLangKey(mediaId, clearPersistedForEp), null, String::class.java)
            if (savedLang?.startsWith("Online:") == true) {
                PrefManager.setCustomVal(legacySubLangKey(mediaId, clearPersistedForEp), null)
            }
            if (clearPersistedForEp != null) {
                EpisodeSubtitleStore.clearSavedSubtitle(activity, mediaId, clearPersistedForEp)
            }
        }
        try {
            activity.cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("online_subtitle_") || file.name.startsWith("local_sub_") || file.name.startsWith("shifted_") || file.name.startsWith("server_sub_")) {
                    file.delete()
                }
            }
        } catch (e: Exception) {
            Log.e("PlayerSubtitleManager", "clearOnlineSubtitle error: ${e.message}")
        }
    }

    fun applyOnlineSubtitleUrl(
        url: String,
        id: String,
        lang: String,
        displayName: String = lang,
        provider: String = "Online",
        extraHeaders: Map<String, String> = emptyMap(),
        episodeNumber: String? = null
    ) {
        // Beta03: an online selection is a newer intent; invalidate any
        // in-flight server or online download (CP3-B02).
        noteSupersedingIntent()
        // Immediately turn off any currently active embedded/server subtitle before download starts
        // so two subtitle sources never overlap while fetching.
        getEngine()?.selectSubtitleTrack(null)
        // Persist pending UI selection immediately so reopening SubtitleDialogFragment
        // during download does not revert to Off.
        markPendingOnlineSelection(id, displayName, provider)
        // HOLD1 item 2: capture the intent generation AND the episode
        // identity at request start, on the existing CP3 gate (no parallel
        // counter). A late completion for episode A must never save under
        // episode B or resurrect a superseded choice.
        val reqGen = serverSubIntentGate.newRequest()
        val reqMedia = runCatching { PlayerActivity.media.id }.getOrNull() ?: -1
        val reqEp = resolveActiveEpisodeNumber(episodeNumber)
        onlineSubJob = activity.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val client = Injekt.get<NetworkHelper>().client
                val reqBuilder = Request.Builder().url(url)
                extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
                client.newCall(reqBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.e("SubsDebug", "Online sub HTTP ${response.code}: id=$id url=$url")
                        clearPendingSelectionIfMatch(id)
                        withContext(Dispatchers.Main) {
                            snackString("Failed to download subtitle: HTTP ${response.code}", activity)
                        }
                        return@launch
                    }

                    val rawBytes = response.body?.bytes()
                    val decoded = if (rawBytes != null && rawBytes.isNotEmpty()) {
                        decodeSubtitleBytes(rawBytes, response.header("Content-Disposition") ?: url)
                    } else {
                        null
                    }
                    val subtitleContent = decoded?.second
                    if (subtitleContent.isNullOrEmpty()) {
                        Log.e("SubsDebug", "Online sub empty body: id=$id url=$url")
                        clearPendingSelectionIfMatch(id)
                        withContext(Dispatchers.Main) {
                            snackString("Subtitle file is empty", activity)
                        }
                        return@launch
                    }

                    val detectedFormat = detectSubtitleFormat(subtitleContent, decoded.first)

                    val cleanedContent = if (detectedFormat == "ASS") {
                        stripAssPositioning(subtitleContent)
                    } else {
                        subtitleContent
                    }

                    val extension = when (detectedFormat) {
                        "VTT" -> "vtt"
                        "ASS" -> "ass"
                        "TTML" -> "ttml"
                        else -> "srt"
                    }

                    val subtitleFile = File(activity.cacheDir, "online_subtitle_${id.hashCode()}.$extension")
                    subtitleFile.writeText(cleanedContent)

                    // HOLD1 item 2 + HOLD2 blocker 2: persist only under the
                    // captured identity; re-check the gate immediately
                    // before the commit so an Off landing mid-persist cannot
                    // resurrect a cleared record.
                    val curMedia = runCatching { PlayerActivity.media.id }.getOrNull()
                    val curEp = resolveActiveEpisodeNumber()
                    if (!serverSubIntentGate.isCurrent(reqGen)) {
                        Log.e("SubsDebug", "Online sub dropped pre-persist: id=$id reqGen=$reqGen current=${serverSubIntentGate.current()}")
                        return@launch
                    }
                    when (ani.dantotsu.media.anime.shouldPersistCompletedRequest(
                        reqGen, serverSubIntentGate.current(), reqMedia, reqEp ?: "", curMedia, curEp,
                        isUserInitiated = true
                    )) {
                        ani.dantotsu.media.anime.PersistDecision.DROP -> {
                            Log.e("SubsDebug", "Online sub PersistDecision.DROP: id=$id reqMedia=$reqMedia curMedia=$curMedia reqEp=$reqEp curEp=$curEp")
                            return@launch
                        }
                        ani.dantotsu.media.anime.PersistDecision.PERSIST_ONLY -> {
                            Log.e("SubsDebug", "Online sub PersistDecision.PERSIST_ONLY: id=$id reqEp=$reqEp curEp=$curEp")
                            if (!reqEp.isNullOrBlank()) {
                                persistOnlineRecord(reqMedia, reqEp, id, displayName, provider, lang, subtitleFile) { serverSubIntentGate.isCurrent(reqGen) }
                            }
                            return@launch
                        }
                        ani.dantotsu.media.anime.PersistDecision.PERSIST_AND_ATTACH -> {
                            if (!reqEp.isNullOrBlank()) {
                                val committed = persistOnlineRecord(reqMedia, reqEp, id, displayName, provider, lang, subtitleFile) { serverSubIntentGate.isCurrent(reqGen) }
                                // Superseded between IO decision and commit:
                                // record refused, attach must not proceed.
                                if (!committed) {
                                    Log.e("SubsDebug", "Online sub persistOnlineRecord returned false: id=$id reqEp=$reqEp")
                                    return@launch
                                }
                            }
                        }
                    }

                    withContext(Dispatchers.Main) {
                        // HOLD2 blocker 2: revalidate generation + identity
                        // at the actual attach boundary — a selection made
                        // after the IO decision still wins.
                        val attachMedia = runCatching { PlayerActivity.media.id }.getOrNull()
                        val attachEp = resolveActiveEpisodeNumber()
                        if (!ani.dantotsu.media.anime.shouldAttachCompletedFetch(
                                reqGen, serverSubIntentGate.current(),
                                reqMedia, reqEp ?: "", attachMedia, attachEp,
                                isUserInitiated = true
                            )
                        ) {
                            Log.e("SubsDebug", "Online sub attach gate rejected: id=$id reqGen=$reqGen current=${serverSubIntentGate.current()} reqEp=$reqEp attachEp=$attachEp")
                            return@withContext
                        }
                        applySubtitleFromFile(subtitleFile, lang, detectedFormat, displayName, id, provider, reqEp ?: attachEp)
                    }
                }
            } catch (e: Exception) {
                Log.e("SubsDebug", "Online sub exception: id=$id url=$url err=${e.message}")
                clearPendingSelectionIfMatch(id)
                withContext(Dispatchers.Main) {
                    snackString("Failed to load subtitle: ${e.message}", activity)
                }
            }
        }
    }

    fun applyOnlineSubtitle(
        subtitle: StremioSub,
        displayName: String = subtitle.lang,
        provider: String = "OpenSubtitles",
        episodeNumber: String? = null
    ) {
        applyOnlineSubtitleUrl(
            subtitle.url,
            subtitle.id.ifBlank { subtitle.url },
            subtitle.lang,
            displayName,
            provider,
            episodeNumber = episodeNumber
        )
    }

    fun applyWyzieSubtitle(subtitle: WyzieSub, episodeNumber: String? = null) {
        val display = subtitle.displayLabel.ifBlank { subtitle.language }
        applyOnlineSubtitleUrl(
            subtitle.url,
            subtitle.url,
            subtitle.language,
            display,
            "Wyzie",
            episodeNumber = episodeNumber
        )
    }

    fun applySubSourceSubtitle(sub: SubSourceSub, episodeNumber: String? = null) {
        // Beta03: newer intent (CP3-B02).
        noteSupersedingIntent()
        val display = sub.releaseName.ifBlank { sub.lang }
        markPendingOnlineSelection(sub.id, display, "SubSource")
        // HOLD1 item 2: same capture contract as applyOnlineSubtitleUrl —
        // SubSource downloads outside that funnel.
        val reqGen = serverSubIntentGate.newRequest()
        val reqMedia = runCatching { PlayerActivity.media.id }.getOrNull() ?: -1
        val reqEp = resolveActiveEpisodeNumber(episodeNumber)
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val result = SubSourceSubtitles.downloadSubtitleContent(sub.id)
            if (result != null) {
                val (filename, content) = result
                val detectedFormat = detectSubtitleFormat(content, filename)
                val cleaned = if (detectedFormat == "ASS") stripAssPositioning(content) else content
                val ext = when (detectedFormat) {
                    "VTT" -> "vtt"
                    "ASS" -> "ass"
                    "TTML" -> "ttml"
                    else -> "srt"
                }
                val cacheFile = File(activity.cacheDir, "online_subtitle_${sub.id.hashCode()}.$ext")
                cacheFile.writeText(cleaned)
                val curMedia = runCatching { PlayerActivity.media.id }.getOrNull()
                val curEp = resolveActiveEpisodeNumber()
                if (!serverSubIntentGate.isCurrent(reqGen)) {
                    Log.e("SubsDebug", "SubSource dropped pre-persist: id=${sub.id} reqGen=$reqGen current=${serverSubIntentGate.current()}")
                    return@launch
                }
                when (ani.dantotsu.media.anime.shouldPersistCompletedRequest(
                    reqGen, serverSubIntentGate.current(), reqMedia, reqEp ?: "", curMedia, curEp,
                    isUserInitiated = true
                )) {
                    ani.dantotsu.media.anime.PersistDecision.DROP -> {
                        Log.e("SubsDebug", "SubSource PersistDecision.DROP: id=${sub.id} reqEp=$reqEp curEp=$curEp")
                        return@launch
                    }
                    ani.dantotsu.media.anime.PersistDecision.PERSIST_ONLY -> {
                        Log.e("SubsDebug", "SubSource PersistDecision.PERSIST_ONLY: id=${sub.id} reqEp=$reqEp curEp=$curEp")
                        if (!reqEp.isNullOrBlank()) {
                            persistOnlineRecord(reqMedia, reqEp, sub.id, display, "SubSource", sub.lang, cacheFile) { serverSubIntentGate.isCurrent(reqGen) }
                        }
                        return@launch
                    }
                    ani.dantotsu.media.anime.PersistDecision.PERSIST_AND_ATTACH -> {
                        if (!reqEp.isNullOrBlank()) {
                            val committed = persistOnlineRecord(reqMedia, reqEp, sub.id, display, "SubSource", sub.lang, cacheFile) { serverSubIntentGate.isCurrent(reqGen) }
                            if (!committed) {
                                Log.e("SubsDebug", "SubSource persistOnlineRecord returned false: id=${sub.id} reqEp=$reqEp")
                                return@launch
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    val attachEp = resolveActiveEpisodeNumber()
                    if (!ani.dantotsu.media.anime.shouldAttachCompletedFetch(
                            reqGen, serverSubIntentGate.current(),
                            reqMedia, reqEp ?: "", runCatching { PlayerActivity.media.id }.getOrNull(),
                            attachEp,
                            isUserInitiated = true
                        )
                    ) {
                        Log.e("SubsDebug", "SubSource attach gate rejected: id=${sub.id}")
                        return@withContext
                    }
                    applySubtitleFromFile(cacheFile, sub.lang, detectedFormat, display, sub.id, "SubSource", reqEp ?: attachEp)
                }
            } else {
                Log.e("SubsDebug", "SubSource download returned null: id=${sub.id}")
                clearPendingSelectionIfMatch(sub.id)
                withContext(Dispatchers.Main) {
                    snackString("Failed to download SubSource subtitle", activity)
                }
            }
        }
    }

    fun applyOpenSubRestSubtitle(item: OpenSubRestItem, episodeNumber: String? = null) {
        // Beta03: newer intent (CP3-B02).
        noteSupersedingIntent()
        val display = item.fileName.ifBlank { item.language }
        val itemId = item.fileId.toString()
        val capturedEp = resolveActiveEpisodeNumber(episodeNumber)
        markPendingOnlineSelection(itemId, display, "OpenSubtitles")
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val downloadUrl = OpenSubtitlesRestApi.getDownloadUrl(item.fileId)
            if (downloadUrl != null) {
                applyOnlineSubtitleUrl(
                    downloadUrl,
                    itemId,
                    item.language,
                    display,
                    "OpenSubtitles",
                    extraHeaders = OpenSubtitlesRestApi.downloadHeaders(),
                    episodeNumber = capturedEp
                )
            } else {
                Log.e("SubsDebug", "OpenSubRest getDownloadUrl returned null: fileId=${item.fileId}")
                clearPendingSelectionIfMatch(itemId)
                withContext(Dispatchers.Main) {
                    snackString("Failed to get OpenSubtitles download link", activity)
                }
            }
        }
    }

    private fun applySubtitleFromFile(
        file: File,
        lang: String,
        mimeType: String,
        displayName: String = lang,
        id: String = file.name,
        provider: String = "Online",
        episodeNumber: String? = null
    ) {
        val engine = getEngine() ?: run {
            Log.e("SubsDebug", "applySubtitleFromFile skipped: engine null id=$id")
            return
        }
        currentActiveSubFile = file
        currentActiveSubRawContent = runCatching { file.readText() }.getOrNull()
        currentActiveSubFormat = when {
            file.extension.equals("vtt", ignoreCase = true) -> "VTT"
            file.extension.equals("ass", ignoreCase = true) || file.extension.equals("ssa", ignoreCase = true) -> "ASS"
            file.extension.equals("ttml", ignoreCase = true) -> "TTML"
            else -> "SRT"
        }
        currentActiveSubLang = lang
        activeSubtitleDisplayName = "$displayName ($provider)"
        activeSubtitleId = id

        val label = "Online: $displayName"
        // Remove all previously attached external tracks (online/server/remote) other than this file
        // and clear any active embedded sid so only the new online subtitle is selected.
        engine.removeExternalSubtitleTracks {
            it.external && it.externalFilename != file.absolutePath
        }
        engine.selectSubtitleTrack(null)
        val head200 = (currentActiveSubRawContent ?: "").take(200).replace("\r", "\\r").replace("\n", "\\n")
        Log.e("SubsDebug", "applySubtitleFromFile -> addExternalSubtitle ep=$episodeNumber id=$id provider=$provider path=${file.absolutePath} exists=${file.exists()} bytes=${file.length()} lang=$lang head200=$head200")
        engine.addExternalSubtitle(file.absolutePath, label, lang.ifBlank { "und" }, select = true, explicitUserAction = true)
        snackString("Subtitle loaded: $label", activity)
    }

    fun applyLocalSubtitle(uri: Uri, media: Media?) {
        // Beta03: newer intent (CP3-B02).
        noteSupersedingIntent()
        val engine = getEngine() ?: return
        try {
            val contentResolver = activity.applicationContext.contentResolver
            val rawMime = contentResolver.getType(uri)
            val uriStr = uri.toString().lowercase(Locale.ROOT)
            val ext = when {
                rawMime?.contains("vtt") == true || uriStr.contains(".vtt") -> "vtt"
                rawMime?.contains("ssa") == true || uriStr.contains(".ssa") || uriStr.contains(".ass") -> "ass"
                rawMime?.contains("ttml") == true || uriStr.contains(".ttml") || uriStr.contains(".xml") -> "ttml"
                else -> "srt"
            }

            val subtitleBytes = try {
                if (uri.scheme == "file") {
                    File(uri.path ?: "").readBytes()
                } else {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
            } catch (e: Exception) {
                null
            }

            if (subtitleBytes == null) {
                snackString("Failed to read subtitle file", activity)
                return
            }

            val cacheFile = File(activity.cacheDir, "local_sub_${uri.toString().hashCode()}.$ext")
            if (ext == "ass") {
                cacheFile.writeText(stripAssPositioning(subtitleBytes.toString(Charsets.UTF_8)))
            } else {
                cacheFile.writeBytes(subtitleBytes)
            }

            val fileName = uri.lastPathSegment ?: "Custom"
            val label = "Local: $fileName"

            currentActiveSubFile = cacheFile
            currentActiveSubRawContent = if (ext == "ass") stripAssPositioning(subtitleBytes.toString(Charsets.UTF_8)) else subtitleBytes.toString(Charsets.UTF_8)
            currentActiveSubFormat = ext.uppercase(Locale.ROOT)
            currentActiveSubLang = "und"
            activeSubtitleDisplayName = "[Local] $fileName"
            activeSubtitleId = "local_sub_${uri.toString().hashCode()}"

            if (media != null) {
                val mediaId = media.id
                val episodeId = media.anime?.selectedEpisode ?: "1"
                val newLocalSub = Subtitle(
                    language = "[Local] $fileName",
                    url = uri.toString()
                )
                model.saveLocalSubtitle("$mediaId-$episodeId", newLocalSub)
                PrefManager.setCustomVal(legacySubLangKey(mediaId, episodeId), newLocalSub.language)
            }

            engine.addExternalSubtitle(cacheFile.absolutePath, label, "und", select = true, explicitUserAction = true)
            snackString("Subtitle loaded: $label", activity)
        } catch (e: Exception) {
            snackString("Failed to load subtitle: ${e.message}", activity)
        }
    }

    private fun stripAssPositioning(assContent: String): String {
        val lines = assContent.lines().toMutableList()
        var inEvents = false
        var inStyles = false
        val styleFormatMap = mutableMapOf<String, Int>()

        for (i in lines.indices) {
            val line = lines[i]
            val trimmedLine = line.trim()
            if (trimmedLine.equals("[Events]", ignoreCase = true)) {
                inEvents = true
                inStyles = false
                continue
            } else if (trimmedLine.equals("[V4+ Styles]", ignoreCase = true) ||
                trimmedLine.equals("[V4 Styles]", ignoreCase = true)
            ) {
                inStyles = true
                inEvents = false
                continue
            } else if (trimmedLine.startsWith("[") && trimmedLine.endsWith("]")) {
                inEvents = false
                inStyles = false
                continue
            }

            if (inStyles) {
                if (trimmedLine.startsWith("Format:", ignoreCase = true)) {
                    val parts = trimmedLine.substringAfter(":").split(",")
                    styleFormatMap.clear()
                    parts.forEachIndexed { index, name ->
                        styleFormatMap[name.trim().lowercase(Locale.ROOT)] = index
                    }
                } else if (trimmedLine.startsWith("Style:", ignoreCase = true) && styleFormatMap.isNotEmpty()) {
                    val styleContent = trimmedLine.substringAfter("Style:")
                    val parts = styleContent.split(",").toMutableList()
                    val alignIdx = styleFormatMap["alignment"]
                    if (alignIdx != null && alignIdx < parts.size) {
                        parts[alignIdx] = "2"
                    }
                    val marginVIdx = styleFormatMap["marginv"]
                    if (marginVIdx != null && marginVIdx < parts.size) {
                        parts[marginVIdx] = "0"
                    }
                    lines[i] = "Style: ${parts.joinToString(",")}"
                }
            }

            if (inEvents && (trimmedLine.startsWith("Dialogue:", ignoreCase = true) ||
                        trimmedLine.startsWith("Comment:", ignoreCase = true))
            ) {
                var modifiedLine = line
                modifiedLine = modifiedLine.replace(Regex("\\\\pos\\([^)]*\\)"), "")
                modifiedLine = modifiedLine.replace(Regex("\\\\move\\([^)]*\\)"), "")
                modifiedLine = modifiedLine.replace(Regex("\\\\an[1-9]"), "")
                modifiedLine = modifiedLine.replace(Regex("\\\\a[1-9]+"), "")
                modifiedLine = modifiedLine.replace(Regex("\\\\org\\([^)]*\\)"), "")
                lines[i] = modifiedLine
            }
        }
        return lines.joinToString("\n")
    }

    fun resolveSubtitleUrl(subtitleUrl: String, vararg baseUrls: String): String {
        val subtitleUri = runCatching { URI(subtitleUrl) }.getOrElse {
            Logger.log("Failed to parse subtitle URL '$subtitleUrl': ${it.message}")
            return subtitleUrl
        }
        if (subtitleUri.isAbsolute) return subtitleUri.toString()

        baseUrls.forEach { baseUrl ->
            val resolved = runCatching {
                if (baseUrl.isBlank()) null else URI(baseUrl).resolve(subtitleUri).takeIf { it.isAbsolute }?.toString()
            }.getOrNull()
            if (!resolved.isNullOrBlank()) return resolved
        }
        return subtitleUrl
    }

    fun buildSubtitleId(index: Int, language: String, url: String): String {
        val normalizedLanguage = language.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_")
        val normalizedUrlTail = runCatching { URI(url).path.substringAfterLast('/').ifBlank { "track" } }
            .getOrDefault("track")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
        return "ext_sub_${index}_${normalizedLanguage}_${normalizedUrlTail}"
    }

    fun release() {
        serverSubJob?.cancel()
        serverSubJob = null
    }
}

/**
 * HOLD4 B6 delay capability gate (pure, unit-tested): a delay change is
 * applicable when the bound backend supports it, or when it is a no-op
 * reset to the already-current value. Anything else must be refused before
 * any displayed value mutates, so the UI can never report a no-op as
 * applied (M4_DRM_SYNC_PARITY deferred follow-up).
 */
internal fun resolveDelayApplicable(supported: Boolean, requestedMs: Long, currentMs: Long): Boolean =
    supported || requestedMs == currentMs
