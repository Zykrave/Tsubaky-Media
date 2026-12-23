package ani.dantotsu.media.anime

import android.content.Context
import ani.dantotsu.media.isUnlinkedId
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * LANE-B P1 (#72 EpisodeSubtitleStore, upstream 36d57c56): per-episode
 * persistence for explicitly chosen online subtitles. The record (and an
 * app-private copy of the subtitle file, when the source is available)
 * survives sessions; selection UI prefers the live active subtitle, then
 * this record, then legacy `subLang_` state. Clearing happens only on
 * explicit subtitle disable/switch — never on episode change or playback.
 */
object EpisodeSubtitleStore {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class SavedEpisodeSubtitle(
        val id: String,
        val displayName: String,
        val provider: String,
        val language: String,
        val filePath: String? = null,
        val url: String? = null
    )

    private fun getPrefKey(mediaId: Int, episodeNumber: String): String =
        subtitlePrefKey(mediaId, episodeNumber)

    fun saveSubtitle(
        context: Context,
        mediaId: Int,
        episodeNumber: String,
        sub: SavedEpisodeSubtitle,
        sourceFile: File? = null
    ) {
        withSubtitleStoreCommit {
            saveLocked(context.filesDir, mediaId, episodeNumber, sub, sourceFile)
        }
    }

    /**
     * Guarded commit (HOLD3): the freshness [isCurrent] re-check runs
     * INSIDE the commit lock, immediately before any filesystem or
     * preference write — so a superseding Off/newer selection cannot slip
     * between check and commit. Returns false (nothing written) when stale.
     * HOLD4: success is genuine — staging or preference failure returns
     * false instead of reporting success on a swallowed exception.
     * Safe replacement + owned-file cleanup rules from [saveSubtitle] apply.
     */
    fun saveSubtitleIfCurrent(
        filesDir: File,
        mediaId: Int,
        episodeNumber: String,
        sub: SavedEpisodeSubtitle,
        sourceFile: File? = null,
        isCurrent: () -> Boolean,
    ): Boolean {
        return withSubtitleStoreCommit {
            if (!isCurrent()) {
                false
            } else {
                saveLocked(filesDir, mediaId, episodeNumber, sub, sourceFile)
            }
        }
    }

    /**
     * Test seam (HOLD4): the same serialized commit as [saveSubtitleIfCurrent]
     * with injectable prefs. Production wires the real [PrefManager]; JVM
     * tests wire a fake map so staging, record commit, preservation and
     * cleanup run for real without Android.
     */
    internal fun saveSubtitleIfCurrentWithPrefs(
        filesDir: File,
        mediaId: Int,
        episodeNumber: String,
        sub: SavedEpisodeSubtitle,
        sourceFile: File? = null,
        isCurrent: () -> Boolean,
        readPrevious: () -> SavedEpisodeSubtitle?,
        writeJson: (String) -> Unit,
    ): Boolean {
        return withSubtitleStoreCommit {
            if (!isCurrent()) {
                false
            } else {
                commitSubtitleRecord(
                    filesDir, mediaId, episodeNumber, sub, sourceFile,
                    readPrevious, writeJson
                )
            }
        }
    }

    private fun saveLocked(
        filesDir: File,
        mediaId: Int,
        episodeNumber: String,
        sub: SavedEpisodeSubtitle,
        sourceFile: File?,
    ): Boolean {
        val key = getPrefKey(mediaId, episodeNumber)
        return commitSubtitleRecord(
            filesDir, mediaId, episodeNumber, sub, sourceFile,
            readPrevious = { runCatching { getSavedSubtitle(mediaId, episodeNumber) }.getOrNull() },
            writeJson = { jsonStr -> PrefManager.setCustomVal(key, jsonStr) }
        )
    }

    /**
     * Atomic commit core (HOLD4): replacement bytes are staged to a `.tmp`
     * file and moved into place only after a complete copy — the live file
     * is never overwritten mid-write. The previous record/file survives any
     * staging or preference failure; partials and orphans are removed;
     * same-path rewrites hold a `.bak` until the preference lands.
     * Returns true only when file staging AND the preference write both
     * succeed.
     */
    internal fun commitSubtitleRecord(
        filesDir: File,
        mediaId: Int,
        episodeNumber: String,
        sub: SavedEpisodeSubtitle,
        sourceFile: File?,
        readPrevious: () -> SavedEpisodeSubtitle?,
        writeJson: (String) -> Unit,
    ): Boolean {
        var previousPath: String? = null
        var stagedDest: File? = null
        var destFile: File? = null
        var backupFile: File? = null
        try {
            previousPath = try {
                readPrevious()?.filePath
            } catch (_: Exception) {
                return false
            }
            var persistentPath = sub.filePath
            if (sourceFile != null) {
                // Missing source (evicted cache, directory, ...) fails
                // before touching disk or prefs — previous preserved.
                if (!sourceFile.isFile) return false
                val savedSubsDir = File(filesDir, SAVED_SUBS_DIR)
                // mkdirs is best-effort; isDirectory is the verdict (covers
                // filesDir-is-a-file and unwritable destinations).
                runCatching { savedSubsDir.mkdirs() }
                if (!savedSubsDir.isDirectory) return false
                val ext = sourceFile.extension.ifBlank { "srt" }
                destFile =
                    File(savedSubsDir, stagedSubtitleFileName(mediaId, episodeNumber, sub.id, ext))
                val tmpFile = File(savedSubsDir, destFile.name + ".tmp")
                try {
                    // Same-path rewrite: back up live bytes before the move
                    // so a later preference failure can restore them.
                    if (destFile.isFile && destFile.absolutePath == previousPath) {
                        val bak = File(savedSubsDir, destFile.name + ".bak")
                        destFile.copyTo(bak, overwrite = true)
                        backupFile = bak
                    }
                    sourceFile.copyTo(tmpFile, overwrite = true)
                    try {
                        java.nio.file.Files.move(
                            tmpFile.toPath(),
                            destFile.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE
                        )
                    } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                        java.nio.file.Files.move(
                            tmpFile.toPath(),
                            destFile.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING
                        )
                    }
                    runCatching { if (tmpFile.exists()) tmpFile.delete() }
                } catch (_: Exception) {
                    runCatching { tmpFile.delete() }
                    // Staging failed: the live file is untouched — drop any
                    // backup copy and keep the previous record.
                    runCatching { backupFile?.takeIf { it.exists() }?.delete() }
                    backupFile = null
                    return false
                }
                stagedDest = destFile
                persistentPath = destFile.absolutePath
            }
            // HOLD1 item 3: replacement cleanup — retire whatever this save
            // supersedes, but only canonical owned files (validated below).
            val superseded = staleOwnedFile(previousPath, persistentPath)
            val record = sub.copy(filePath = persistentPath)
            val jsonStr = try {
                json.encodeToString(record)
            } catch (_: Exception) {
                if (stagedDest != null && stagedDest.absolutePath != previousPath) {
                    runCatching { stagedDest.delete() }
                }
                restoreStagedBackup(destFile, backupFile)
                return false
            }
            try {
                writeJson(jsonStr)
            } catch (_: Exception) {
                // Preference failed: drop the staged orphan (different path)
                // or restore the backup (same path). Previous wins.
                if (stagedDest != null && stagedDest.absolutePath != previousPath) {
                    runCatching { stagedDest.delete() }
                }
                restoreStagedBackup(destFile, backupFile)
                return false
            }
            if (superseded != null) {
                val ownedDir = File(filesDir, SAVED_SUBS_DIR)
                if (isOwnedSubtitleFile(ownedDir, superseded)) {
                    runCatching { File(superseded).delete() }
                }
            }
            runCatching { backupFile?.takeIf { it.exists() }?.delete() }
            return true
        } catch (_: Exception) {
            // Defensive: never delete a file that could be the live previous.
            if (stagedDest != null && stagedDest.absolutePath != previousPath) {
                runCatching { stagedDest.delete() }
            }
            restoreStagedBackup(destFile, backupFile)
            return false
        }
    }

    private fun restoreStagedBackup(destFile: File?, backupFile: File?) {
        if (destFile == null || backupFile == null) return
        try {
            if (!backupFile.isFile) return
            java.nio.file.Files.move(
                backupFile.toPath(),
                destFile.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: Exception) {
            runCatching {
                backupFile.copyTo(destFile, overwrite = true)
                backupFile.delete()
            }
        }
    }

    fun getSavedSubtitle(mediaId: Int, episodeNumber: String): SavedEpisodeSubtitle? {
        val jsonStr: String = PrefManager.getNullableCustomVal(getPrefKey(mediaId, episodeNumber), null, String::class.java)
            ?: return null
        return decodeSavedSubtitle(jsonStr)
    }

    fun clearSavedSubtitle(context: Context, mediaId: Int, episodeNumber: String) {
        withSubtitleStoreCommit {
            val saved = getSavedSubtitle(mediaId, episodeNumber)
            // HOLD1 item 3: delete only canonical owned files; a tampered or
            // foreign path drops its record without touching the filesystem.
            val ownedDir = File(context.filesDir, SAVED_SUBS_DIR)
            saved?.filePath?.let { path ->
                if (isOwnedSubtitleFile(ownedDir, path)) {
                    runCatching { File(path).delete() }
                }
            }
            PrefManager.setCustomVal(getPrefKey(mediaId, episodeNumber), null)
        }
    }
}

/**
 * LANE-B pure seams (JVM-tested): key/filename shaping and tolerant
 * decode for the per-episode subtitle store. Android-coupled persistence
 * (prefs/filesDir) stays in [EpisodeSubtitleStore] and is covered by
 * compile + device validation instead.
 */
internal fun subtitlePrefKey(mediaId: Int, episodeNumber: String): String =
    "saved_ep_online_sub_${mediaId}_$episodeNumber"

/**
 * Legacy subtitle-language prefs key (M7A G2 HOLD2): per-media for real
 * entries (byte-identical keys — normal behavior untouched), per
 * (media, episode) for unlinked synthetic entries so Off/selection in one
 * torrent file can never carry into a sibling file. Pure, JVM-tested.
 */
internal fun legacySubLangKey(mediaId: Int, episodeNumber: String?): String =
    if (isUnlinkedId(mediaId) && !episodeNumber.isNullOrBlank()) "subLang_${mediaId}_${episodeNumber}"
    else "subLang_$mediaId"

internal fun stagedSubtitleFileName(
    mediaId: Int,
    episodeNumber: String,
    subId: String,
    ext: String,
): String = "sub_${mediaId}_${episodeNumber}_${subId.hashCode()}.$ext"

private val subtitleStoreJson = Json { ignoreUnknownKeys = true }

internal fun decodeSavedSubtitle(
    jsonStr: String,
): EpisodeSubtitleStore.SavedEpisodeSubtitle? = try {
    subtitleStoreJson.decodeFromString<EpisodeSubtitleStore.SavedEpisodeSubtitle>(jsonStr)
} catch (_: Exception) {
    null
}

/** Winner of per-episode subtitle-source precedence (HOLD1 item 4/5). */
enum class SubtitleSourceWin {
    /** A live newer choice is attached — it always wins. */
    ACTIVE_ONLINE,
    /** A persisted record exists and nothing newer overrides it. */
    SAVED_RECORD,
    /** Legacy `subLang_` / server state decides (unchanged paths). */
    LEGACY,
    /** Explicit Off: null/None language with no selection. */
    OFF,
}

/**
 * Single precedence rule shared by badge, list, highlight and restore
 * (HOLD1 items 1+4): live active beats saved record beats legacy state,
 * and Off requires both no-online and no-legacy selection. Pure, tested.
 */
fun resolveSubtitleSource(
    activeId: String?,
    savedPresent: Boolean,
    savedLang: String?,
    selectedSubtitle: Int?,
): SubtitleSourceWin = when {
    activeId != null -> SubtitleSourceWin.ACTIVE_ONLINE
    savedPresent -> SubtitleSourceWin.SAVED_RECORD
    savedLang == "None" || (savedLang == null && selectedSubtitle == null) ->
        SubtitleSourceWin.OFF
    else -> SubtitleSourceWin.LEGACY
}

/** Canonical app-owned subtitle staging directory name. */
const val SAVED_SUBS_DIR = "saved_online_subs"

/**
 * Commit lock serializing persistence commits against explicit clears
 * (HOLD3): the freshness re-check AND the file-copy + preference write in
 * [EpisodeSubtitleStore.saveSubtitleIfCurrent], and the read + delete +
 * preference clear in [EpisodeSubtitleStore.clearSavedSubtitle], all run
 * inside [withSubtitleStoreCommit]. An Off/newer selection landing
 * mid-copy therefore cannot interleave between check and commit — either
 * its clear runs first (commit re-check refuses) or the commit wins and
 * the clear removes it after. No resurrection either way.
 */
internal val subtitleStoreCommitLock = Any()

internal inline fun <T> withSubtitleStoreCommit(block: () -> T): T =
    synchronized(subtitleStoreCommitLock) { block() }

/** Allowed subtitle file extensions for staged copies. */
private val STAGED_SUB_EXTS = setOf("srt", "vtt", "ass", "ssa", "ttml")

/**
 * Ownership gate for destructive file operations (HOLD1 item 3): a stored
 * path may be deleted only when it canonicalizes inside [baseDir] AND its
 * filename matches the staged shape `sub_<media>_<ep>_<hash>.<ext>`.
 * Tampered, absolute-escape (`..`), or foreign files are never touched.
 */
fun isOwnedSubtitleFile(baseDir: java.io.File, path: String?): Boolean {
    if (path.isNullOrBlank()) return false
    return try {
        val base = baseDir.canonicalFile
        val file = java.io.File(path).canonicalFile
        // Canonical prefix blocks `..` escapes, symlinks out, and any
        // foreign absolute path in one comparison.
        if (!file.path.startsWith(base.path + java.io.File.separator)) return false
        val name = file.name
        val dot = name.lastIndexOf('.')
        if (dot <= 0) return false
        if (name.substring(dot + 1).lowercase() !in STAGED_SUB_EXTS) return false
        name.substring(0, dot).startsWith("sub_")
    } catch (_: Exception) {
        false
    }
}

/**
 * Replacement cleanup (HOLD1 item 3): returns the previously stored file
 * for deletion when a successful save supersedes it, else null. Caller
 * deletes only via [isOwnedSubtitleFile].
 */
fun staleOwnedFile(
    previousPath: String?,
    replacementPath: String?,
): String? {
    if (previousPath.isNullOrBlank()) return null
    if (previousPath == replacementPath) return null
    return previousPath
}

/** Outcome for one completed async subtitle fetch (HOLD1 item 2). */
enum class PersistDecision {
    /** Current episode, current generation: persist record and attach. */
    PERSIST_AND_ATTACH,
    /** Moved on: persist under the captured episode, do not attach. */
    PERSIST_ONLY,
    /** Superseded choice or dead player: drop entirely. */
    DROP,
}

/**
 * Async persistence ownership (HOLD1 item 2): a completion carries the
 * (generation, media, episode) captured at request start. A newer request
 * (generation mismatch) drops it — a superseded choice never resurrects.
 * An episode move persists under the correct (captured) identity without
 * attaching a stale file to the new player.
 */
fun shouldPersistCompletedRequest(
    requestedGeneration: Long,
    currentGeneration: Long,
    requestedMediaId: Int,
    requestedEpisode: String,
    currentMediaId: Int?,
    currentEpisode: String?,
    isUserInitiated: Boolean = false,
): PersistDecision {
    if (requestedGeneration != currentGeneration) {
        logSubsGate("PersistDecision.DROP: gen mismatch req=$requestedGeneration cur=$currentGeneration media=$requestedMediaId ep=$requestedEpisode")
        return PersistDecision.DROP
    }
    if (currentMediaId == null) {
        logSubsGate("PersistDecision.PERSIST_ONLY: null current media curEp=$currentEpisode reqMedia=$requestedMediaId reqEp=$requestedEpisode")
        return PersistDecision.PERSIST_ONLY
    }
    if (currentMediaId != requestedMediaId) {
        logSubsGate("PersistDecision.PERSIST_ONLY: media mismatch req=($requestedMediaId,$requestedEpisode) cur=($currentMediaId,$currentEpisode)")
        return PersistDecision.PERSIST_ONLY
    }
    val reqBlank = requestedEpisode.isBlank()
    val curBlank = currentEpisode.isNullOrBlank()
    if (reqBlank || curBlank) {
        if (isUserInitiated) {
            logSubsGate("PersistDecision.PERSIST_AND_ATTACH: user-initiated same-media fallback reqEp='$requestedEpisode' curEp=$currentEpisode media=$requestedMediaId")
            return PersistDecision.PERSIST_AND_ATTACH
        }
        logSubsGate("PersistDecision.PERSIST_ONLY: blank/null episode identity curMedia=$currentMediaId curEp=$currentEpisode reqMedia=$requestedMediaId reqEp='$requestedEpisode'")
        return PersistDecision.PERSIST_ONLY
    }
    return if (currentEpisode == requestedEpisode) {
        PersistDecision.PERSIST_AND_ATTACH
    } else {
        logSubsGate("PersistDecision.PERSIST_ONLY: identity moved req=($requestedMediaId,$requestedEpisode) cur=($currentMediaId,$currentEpisode)")
        PersistDecision.PERSIST_ONLY
    }
}

/**
 * Main-thread attach gate (HOLD2 blocker 2): revalidates generation AND
 * episode identity at the actual attach boundary, after the IO decision.
 * A selection that landed between fetch completion and Main dispatch
 * (Off, embedded, newer online) drops the stale attach; an episode move
 * drops it too (its record was already persisted under the right key).
 */
fun shouldAttachCompletedFetch(
    requestedGeneration: Long,
    gateCurrent: Long,
    requestedMediaId: Int,
    requestedEpisode: String,
    currentMediaId: Int?,
    currentEpisode: String?,
    isUserInitiated: Boolean = false,
): Boolean {
    if (requestedGeneration != gateCurrent) {
        logSubsGate("shouldAttachCompletedFetch=false: gen mismatch req=$requestedGeneration cur=$gateCurrent media=$requestedMediaId ep=$requestedEpisode")
        return false
    }
    if (currentMediaId == null || currentMediaId != requestedMediaId) {
        logSubsGate("shouldAttachCompletedFetch=false: media mismatch req=$requestedMediaId cur=$currentMediaId")
        return false
    }
    if (requestedEpisode.isBlank() || currentEpisode.isNullOrBlank()) {
        if (isUserInitiated) {
            logSubsGate("shouldAttachCompletedFetch=true: user-initiated same-media fallback reqEp='$requestedEpisode' curEp=$currentEpisode media=$requestedMediaId")
            return true
        }
        logSubsGate("shouldAttachCompletedFetch=false: blank/null episode identity reqEp='$requestedEpisode' curEp=$currentEpisode")
        return false
    }
    val matches = currentEpisode == requestedEpisode
    if (!matches) {
        logSubsGate("shouldAttachCompletedFetch=false: identity mismatch req=($requestedMediaId,$requestedEpisode) cur=($currentMediaId,$currentEpisode)")
    }
    return matches
}

private fun logSubsGate(message: String) {
    runCatching { android.util.Log.e("SubsDebug", message) }
}
