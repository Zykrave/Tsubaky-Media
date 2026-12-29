package ani.dantotsu.connections

import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.emptyMedia
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.findValidName
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Whether progress and list edits made in the app should also be written to MAL. */
fun malUpdatesEnabled(): Boolean = PendingProgressRules.sendsToMal(
    PrefManager.getVal(PrefName.RescueMode),
    PrefManager.getVal(PrefName.MalFollowsAniList),
)

fun updateProgress(media: Media, number: String) {
    // M7A G2: unlinked synthetic entries never sync — first line, before any
    // prefs/network touch, so this holds for every caller even logged in.
    if (media.isUnlinkedPlayback()) return
    val incognito: Boolean = PrefManager.getVal(PrefName.Incognito)
    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)

    val autoDelete = PrefManager.getCustomVal("auto_delete_downloads", false)
    if (autoDelete) {
        val type = if (media.anime != null) MediaType.ANIME else if (media.format == "NOVEL") MediaType.NOVEL else MediaType.MANGA
        val downloadsManager = Injekt.get<DownloadsManager>()
        val downloadedTypes = when (type) {
            MediaType.ANIME -> downloadsManager.animeDownloadedTypes
            MediaType.MANGA -> downloadsManager.mangaDownloadedTypes
            MediaType.NOVEL -> downloadsManager.novelDownloadedTypes
        }
        val targetNum = ani.dantotsu.media.MediaNameAdapter.findChapterNumber(number)
        val downloadedType = downloadedTypes.find {
            it.titleName == media.mainName().findValidName() &&
            (it.chapterName == number.findValidName() ||
             (targetNum != null && ani.dantotsu.media.MediaNameAdapter.findChapterNumber(it.chapterName) == targetNum))
        }
        if (downloadedType != null) {
            if (type == MediaType.MANGA) {
                // Authoritative chapter delete via the service ownership barrier:
                // fire-and-forget removeDownload() would delete outside the barrier
                // and race a live or fresh re-download of the same chapter.
                val command = ani.dantotsu.download.manga.MangaAutoDelete.commandFor(downloadedType)
                currContext()?.let { context ->
                    val intent = android.content.Intent(
                        context,
                        ani.dantotsu.download.manga.MangaDownloaderService::class.java
                    ).apply {
                        action = ani.dantotsu.download.manga.MangaDownloaderService.ACTION_DELETE_CHAPTER
                        putExtra(ani.dantotsu.download.manga.MangaDownloaderService.EXTRA_TITLE, command.title)
                        putExtra(ani.dantotsu.download.manga.MangaDownloaderService.EXTRA_CHAPTER, command.chapter)
                        putExtra(ani.dantotsu.download.manga.MangaDownloaderService.EXTRA_UNIQUE_NUMBER, command.uniqueNumber)
                    }
                    androidx.core.content.ContextCompat.startForegroundService(context, intent)
                }
            } else {
                downloadsManager.removeDownload(downloadedType, toast = false) {}
            }
        }
    }

    val rawProgressInt = ani.dantotsu.media.MediaNameAdapter.findEpisodeNumber(number)?.toInt()
        ?: number.toFloatOrNull()?.toInt()
        ?: return
    val offset = if (media.anime != null) {
        ani.dantotsu.media.MediaNameAdapter.computeEpisodeOffset(
            media.anime?.episodes,
            media.anime?.totalEpisodes
        )
    } else 0
    val adjusted = if (offset > 0 && rawProgressInt > offset) {
        rawProgressInt - offset
    } else {
        rawProgressInt
    }
    val total = media.anime?.totalEpisodes ?: media.manga?.totalChapters
    val progressInt = if (total != null && total > 0) {
        adjusted.coerceIn(0, total)
    } else {
        adjusted.coerceAtLeast(0)
    }

    if (!incognito) {
        if (PendingProgressRules.tracksProgress(rescueMode, MAL.token != null, Anilist.token != null || Anilist.userid != null)) {
            val a = progressInt
            val status = if (media.userStatus == "REPEATING") media.userStatus!! else "CURRENT"
            CoroutineScope(Dispatchers.IO).launch {
                if (PendingProgressRules.shouldSend(a, media.userProgress)) {
                    // Rescue mode does not call AniList; the update is queued for it.
                    val anilistOk = !rescueMode && Anilist.mutation.editList(
                        media.id,
                        a,
                        status = status
                    )
                    val malOk = !malUpdatesEnabled() || MAL.query.editList(
                        media.idMAL,
                        media.anime != null,
                        a, null,
                        status
                    )
                    val decision = PendingProgressRules.decide(
                        PendingProgressUpdate(
                            mediaId = media.id,
                            idMAL = media.idMAL,
                            isAnime = media.anime != null,
                            progress = a,
                            status = status,
                        ),
                        rescueMode = rescueMode,
                        anilistOk = anilistOk,
                        malOk = malOk,
                    )
                    PendingProgressStore.update { list ->
                        val raised = if (decision.advanceLocal) {
                            PendingProgressRules.raiseQueuedProgress(list, media.id, a)
                        } else list
                        decision.queue?.let { PendingProgressRules.enqueue(raised, it) } ?: raised
                    }
                    if (decision.advanceLocal) {
                        // Upstream aa98472a anti-regression: userProgress advances
                        // only after the primary tracker accepted the update.
                        media.userProgress = a
                        val active = currActivity()
                        if (active is ani.dantotsu.media.anime.PlayerActivity) {
                            active.showProgressSavedBadge(a)
                        } else {
                            toast(currContext()?.getString(R.string.setting_progress, a))
                        }
                    } else {
                        toast(currContext()?.getString(R.string.progress_sync_later, a))
                    }
                    if (decision.queue != null && !(rescueMode && malOk)) {
                        PendingProgressRetry.arm()
                    }
                }
                // Upstream 5ffa682b: progress updates must drop stale home/stories
                // caches (editList also invalidates them itself).
                Anilist.query.invalidateHomePageCache()
                Anilist.query.invalidateUserStatusCache()
                Refresh.all()
            }
        } else if (!rescueMode) {
            toast(currContext()?.getString(R.string.login_anilist_account))
        }
    } else {
        toast("Sneaky sneaky :3")
    }
}

/**
 * Pure progress-sync decision (M7A G2): mirrors the exact gate in
 * `PlayerProgressManager.updateAniProgress` so the matrix can simulate a
 * logged-in user on plain JVM. Unlinked synthetic entries never sync —
 * checked first, independent of login/completion state.
 */
fun shouldSyncProgress(
    media: Media,
    incognito: Boolean,
    loggedIn: Boolean,
    episodeEnd: Boolean,
    episode0: Boolean,
    saveProgress: Boolean,
    updateForH: Boolean,
): Boolean {
    if (media.isUnlinkedPlayback()) return false
    if (incognito) return false
    if (!episodeEnd && !episode0) return false
    if (!loggedIn) return false
    if (!saveProgress) return false
    if (media.isAdult && !updateForH) return false
    return true
}

/** Reads and writes the pending progress queue; all changes go through [update]. */
object PendingProgressStore {
    private val lock = Any()

    fun read(): List<PendingProgressUpdate> = synchronized(lock) {
        try {
            PrefManager.getVal(PrefName.PendingProgressUpdates, listOf())
        } catch (e: Exception) {
            PrefManager.setVal(PrefName.PendingProgressUpdates, listOf<PendingProgressUpdate>())
            listOf()
        }
    }

    fun update(change: (List<PendingProgressUpdate>) -> List<PendingProgressUpdate>) {
        synchronized(lock) {
            PrefManager.setVal(PrefName.PendingProgressUpdates, change(read()))
        }
    }
}

/**
 * Retries the pending queue when a network becomes available. Armed once per
 * process, the first time an update is queued; app start syncs on its own.
 */
object PendingProgressRetry {
    private const val RETRY_DELAY_MS = 5_000L
    private val armed = java.util.concurrent.atomic.AtomicBoolean(false)
    private var job: kotlinx.coroutines.Job? = null

    fun arm() {
        if (!armed.compareAndSet(false, true)) return
        val context = currContext()?.applicationContext
        val cm = context?.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm == null) {
            armed.set(false)
            return
        }
        try {
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    schedule()
                }
            })
        } catch (e: RuntimeException) {
            armed.set(false)
        }
    }

    @Synchronized
    private fun schedule() {
        job?.cancel()
        job = CoroutineScope(Dispatchers.IO).launch {
            kotlinx.coroutines.delay(RETRY_DELAY_MS)
            syncPendingProgressUpdates()
        }
    }
}

private val pendingSyncRunning = java.util.concurrent.atomic.AtomicBoolean(false)

/**
 * Send queued list edits: the AniList part (not in rescue mode) and the MAL
 * part. Entries queued while a run is going are kept for the next run.
 */
fun syncPendingProgressUpdates() {
    val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
    val canAnilist = !rescueMode && Anilist.userid != null
    val canMal = MAL.token != null && malUpdatesEnabled()
    if (!canAnilist && !canMal) return
    val work = PendingProgressStore.read().filter {
        (canAnilist && !it.anilistDone) || (canMal && it.malPending)
    }
    if (work.isEmpty()) return
    if (!pendingSyncRunning.compareAndSet(false, true)) return
    toast(currContext()?.getString(R.string.syncing_progress, work.size))
    CoroutineScope(Dispatchers.IO).launch {
        val results = mutableMapOf<PendingProgressUpdate, PendingProgressUpdate?>()
        try {
            for (update in work) {
                var anilistOk: Boolean? = null
                var malOk: Boolean? = null
                if (canAnilist && !update.anilistDone && !Anilist.anilistDisabledSignal) {
                    anilistOk = try {
                        val lookup = if (update.idMAL != null && update.mediaId == update.idMAL) {
                            val type = if (update.isAnime) "ANIME" else "MANGA"
                            Anilist.query.lookupMediaIdByMal(update.idMAL, type)
                        } else {
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.Found(update.mediaId)
                        }
                        when (lookup) {
                            is ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.Found ->
                                Anilist.mutation.editList(
                                    mediaID = lookup.anilistId,
                                    progress = update.progress,
                                    score = update.score,
                                    repeat = update.rewatch,
                                    notes = update.notes,
                                    status = update.status,
                                    // false is also the field's default for queued player/reader progress,
                                    // which knows nothing about privacy: only ever send "make private".
                                    private = update.isPrivate.takeIf { it },
                                    startedAt = update.startDate,
                                    completedAt = update.endDate,
                                    customList = update.customLists,
                                )
                            // HTTP 429 / network error: keep queued for retry instead of dropping.
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.TransientError -> false
                            // Confirmed HTTP 200 with Media == null: genuinely not on AniList.
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.NotFound ->
                                !Anilist.anilistDisabledSignal
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
                if (canMal && update.malPending) {
                    malOk = try {
                        MAL.query.editList(
                            update.idMAL,
                            update.isAnime,
                            update.progress,
                            update.score,
                            update.status,
                            update.rewatch,
                            update.startDate,
                            update.endDate,
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
                results[update] = PendingProgressRules.afterSyncRun(update, anilistOk, malOk)
            }
        } finally {
            PendingProgressStore.update { PendingProgressRules.applySyncResults(it, results) }
            pendingSyncRunning.set(false)
        }
        val left = results.values.count { it != null }
        if (left == 0) {
            toast(currContext()?.getString(R.string.sync_complete))
        } else {
            toast(currContext()?.getString(R.string.sync_partial, left))
        }
        Refresh.all()
    }
}

private val pendingDeletionsRunning = java.util.concurrent.atomic.AtomicBoolean(false)

// sync changes to anilist in background
fun syncPendingDeletions() {
    if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) return
    if (Anilist.userid == null) return
    val pending: List<PendingDeletion> = try {
        PrefManager.getVal(PrefName.PendingDeletions, listOf())
    } catch (e: Exception) {
        PrefManager.setVal(PrefName.PendingDeletions, listOf<PendingDeletion>())
        return
    }
    if (pending.isEmpty()) return
    if (!pendingDeletionsRunning.compareAndSet(false, true)) return
    toast(currContext()?.getString(R.string.syncing_deletions, pending.size))
    CoroutineScope(Dispatchers.IO).launch {
        try {
            val completed = mutableSetOf<PendingDeletion>()
            for (deletion in pending) {
                if (Anilist.anilistDisabledSignal) break
                try {
                    val anilistId: Int = if (deletion.idMAL != null && deletion.mediaId == deletion.idMAL) {
                        val type = if (deletion.isAnime) "ANIME" else "MANGA"
                        when (val lookup = Anilist.query.lookupMediaIdByMal(deletion.idMAL, type)) {
                            is ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.Found -> lookup.anilistId
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.NotFound -> {
                                completed.add(deletion)
                                continue
                            }
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.TransientError -> continue
                        }
                    } else {
                        deletion.mediaId
                    }
                    val fakeMedia = emptyMedia().copy(id = anilistId, idMAL = deletion.idMAL)
                    val listId = Anilist.query.userMediaDetails(fakeMedia).userListId
                    if (listId != null) {
                        val deleted = Anilist.mutation.deleteList(listId)
                        if (!deleted) continue
                    }
                    val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
                    PrefManager.setCustomVal("removeList", removeList.minus(anilistId.toString()))
                    PendingProgressStore.update { current ->
                        current.filterNot { update ->
                            update.mediaId == deletion.mediaId ||
                                (deletion.idMAL != null && update.idMAL == deletion.idMAL && update.mediaId == update.idMAL)
                        }
                    }
                    if (!Anilist.anilistDisabledSignal) {
                        completed.add(deletion)
                    }
                } catch (_: Exception) {
                }
            }
            val latestPending: List<PendingDeletion> = try {
                PrefManager.getVal(PrefName.PendingDeletions, listOf())
            } catch (_: Exception) {
                pending
            }
            val remaining = latestPending.filterNot { it in completed }
            PrefManager.setVal(PrefName.PendingDeletions, remaining)
            if (remaining.isEmpty()) {
                toast(currContext()?.getString(R.string.sync_complete))
            } else {
                toast(currContext()?.getString(R.string.sync_partial, remaining.size))
            }

            Refresh.all()
        } finally {
            pendingDeletionsRunning.set(false)
        }
    }
}
