package ani.dantotsu.download.anime

import ani.dantotsu.media.Media
import ani.dantotsu.parsers.Video
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import com.google.gson.reflect.TypeToken
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SAnimeImpl
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.SEpisodeImpl
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SChapterImpl

enum class AnimeTaskStatus {
    ACTIVE,
    QUEUED,
    PAUSED,
    FAILED,
}

data class PersistedAnimeTask(
    val taskName: String,
    val title: String,
    val episode: String,
    val status: AnimeTaskStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val progress: Int = 0,
    val tempKey: String = "",
    val video: Video,
    val subtitle: List<Pair<String, String>> = emptyList(),
    val audio: List<Pair<String, String>> = emptyList(),
    val sourceMedia: Media? = null,
    val episodeImage: String? = null,
) {
    fun toAnimeDownloadTask(): AnimeDownloaderService.AnimeDownloadTask =
        AnimeDownloaderService.AnimeDownloadTask(
            title = title,
            episode = episode,
            video = video,
            subtitle = subtitle,
            audio = audio,
            sourceMedia = sourceMedia,
            episodeImage = episodeImage,
        )
}

/**
 * Atomic SharedPreferences JSON store for queued, active, paused, and failed anime downloads
 * (matching the `DownloadsKeys` single-lock transact pattern).
 * On process restart, previously ACTIVE or QUEUED entries are restored as PAUSED so downloads
 * never auto-resume without user intent.
 */
object AnimeQueueStore {
    private val lock = Any()
    private val gson = GsonBuilder()
        .registerTypeAdapter(SChapter::class.java, InstanceCreator<SChapter> { SChapterImpl() })
        .registerTypeAdapter(SAnime::class.java, InstanceCreator<SAnime> { SAnimeImpl() })
        .registerTypeAdapter(SEpisode::class.java, InstanceCreator<SEpisode> { SEpisodeImpl() })
        .create()

    private val entries = mutableListOf<PersistedAnimeTask>()
    private var loaded = false

    fun loadIfNeeded() {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val raw = PrefManager.getVal(PrefName.AnimeDownloadQueueState, "")
            if (raw.isBlank()) return
            try {
                val type = object : TypeToken<List<PersistedAnimeTask>>() {}.type
                val parsed = gson.fromJson<List<PersistedAnimeTask>?>(raw, type).orEmpty()
                val restored = parsed.map { item ->
                    if (item.status == AnimeTaskStatus.ACTIVE || item.status == AnimeTaskStatus.QUEUED) {
                        item.copy(status = AnimeTaskStatus.PAUSED)
                    } else {
                        item
                    }
                }
                entries.clear()
                entries.addAll(restored)
                if (restored != parsed) persistLocked()
            } catch (e: Exception) {
                Logger.log("AnimeQueueStore: failed to parse queue state: ${e.message}")
            }
        }
    }

    fun upsert(task: AnimeDownloaderService.AnimeDownloadTask, status: AnimeTaskStatus, progress: Int = 0) {
        synchronized(lock) {
            loadIfNeeded()
            val key = task.getTaskName()
            val existingIdx = entries.indexOfFirst { it.taskName == key }
            val existing = if (existingIdx != -1) entries[existingIdx] else null
            val updated = PersistedAnimeTask(
                taskName = key,
                title = task.title,
                episode = task.episode,
                status = status,
                downloadedBytes = existing?.downloadedBytes ?: 0L,
                totalBytes = existing?.totalBytes ?: -1L,
                progress = if (progress > 0) progress else existing?.progress ?: 0,
                tempKey = existing?.tempKey ?: "",
                video = task.video,
                subtitle = task.subtitle,
                audio = task.audio,
                sourceMedia = task.sourceMedia,
                episodeImage = task.episodeImage,
            )
            if (existingIdx != -1) entries[existingIdx] = updated else entries.add(updated)
            persistLocked()
        }
    }

    fun updateStatus(
        taskName: String,
        status: AnimeTaskStatus,
        downloadedBytes: Long? = null,
        totalBytes: Long? = null,
        progress: Int? = null,
    ) {
        synchronized(lock) {
            loadIfNeeded()
            val idx = entries.indexOfFirst { it.taskName == taskName }
            if (idx == -1) return
            val cur = entries[idx]
            entries[idx] = cur.copy(
                status = status,
                downloadedBytes = downloadedBytes ?: cur.downloadedBytes,
                totalBytes = totalBytes ?: cur.totalBytes,
                progress = progress ?: cur.progress,
            )
            persistLocked()
        }
    }

    fun remove(taskName: String) {
        synchronized(lock) {
            loadIfNeeded()
            if (entries.removeAll { it.taskName == taskName }) {
                persistLocked()
            }
        }
    }

    fun get(taskName: String): PersistedAnimeTask? = synchronized(lock) {
        loadIfNeeded()
        entries.firstOrNull { it.taskName == taskName }
    }

    fun pausedAndFailed(): List<PersistedAnimeTask> = synchronized(lock) {
        loadIfNeeded()
        entries.filter { it.status == AnimeTaskStatus.PAUSED || it.status == AnimeTaskStatus.FAILED }
    }

    private fun persistLocked() {
        try {
            PrefManager.setVal(PrefName.AnimeDownloadQueueState, gson.toJson(entries))
        } catch (e: Exception) {
            Logger.log("AnimeQueueStore: failed to persist queue state: ${e.message}")
        }
    }
}
