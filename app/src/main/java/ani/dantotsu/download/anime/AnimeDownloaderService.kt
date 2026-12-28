package ani.dantotsu.download.anime

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.util.UnstableApi
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.addons.download.DownloadAddonManager
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.defaultHeaders
import ani.dantotsu.download.DownloadProcessorLoop
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.urlHostForReport
import ani.dantotsu.download.SingleProcessor
import ani.dantotsu.download.notifyTimeoutPause
import ani.dantotsu.download.WifiLossMonitor
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadsManager.Companion.getSubDirectory
import ani.dantotsu.download.anime.AnimeDownloaderService.AnimeDownloadTask.Companion.getTaskName
import ani.dantotsu.download.findValidName
import ani.dantotsu.media.Media
import ani.dantotsu.download.PurgeCoordinator
import ani.dantotsu.download.PurgeOutcome
import ani.dantotsu.download.PurgeSnapshot
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.anime.AnimeWatchFragment
import ani.dantotsu.media.anime.getEpisode
import ani.dantotsu.parsers.Video
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import ani.dantotsu.util.SizeFormatter
import com.anggrayudi.storage.file.forceDelete
import com.anggrayudi.storage.file.openOutputStream
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SAnimeImpl
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.SEpisodeImpl
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SChapterImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.net.HttpURLConnection
import java.net.URL
import java.util.Queue
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.milliseconds
import androidx.core.content.edit


class AnimeDownloaderService : Service() {

    private lateinit var notificationManager: NotificationManagerCompat
    private lateinit var builder: NotificationCompat.Builder
    private val downloadsManager: DownloadsManager = Injekt.get<DownloadsManager>()

    private val downloadJobs = mutableMapOf<String, Job>()
    private val mutex = Mutex()
    private val purgeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val purgeCoordinator = PurgeCoordinator()
    @Volatile private var lastStartId = 0
    /** Download jobs and the queue loop; cancelled when the service is destroyed. */
    private val processorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Parallel-download limit of the current loop pass. */
    @Volatile private var semaphore = Semaphore(1)
    private val processorLoop = DownloadProcessorLoop(
        poll = {
            // MAX MERGE M3 HOLD (Blocker 2): never launch fresh work into a
            // live purge barrier; queued work survives and drains after it.
            if (purgeCoordinator.barrierActive) null
            else AnimeServiceDataSingleton.downloadQueue.poll()
        },
        launchTask = { task -> launchTask(task) },
        hasQueued = { AnimeServiceDataSingleton.downloadQueue.isNotEmpty() },
        // MAX MERGE M3 HOLD (correction-2 Blocker 2): a live purge owns the
        // final stop decision (or restarts the loop for fresh work).
        mayStop = { !purgeActive && !purgeCoordinator.barrierActive },
        stopIfIdle = { startId ->
            // Main thread: a task offered before a start command that already
            // ran is visible here; a start not yet delivered vetoes the stop.
            withContext(Dispatchers.Main) {
                AnimeServiceDataSingleton.downloadQueue.isEmpty() && stopSelfResult(startId)
            }
        },
        currentStartId = { lastStartId },
    )
    private val processor = SingleProcessor(processorScope) {
        val maxParallel = PrefManager.getVal<Int>(PrefName.MaxParallelDownloads).coerceIn(0, 10)
        semaphore = Semaphore(if (maxParallel > 0) maxParallel else 1)
        processorLoop.run()
    }
    /**
     * Correction-2 Blocker 2: true from the purge command's synchronous
     * entry until its outcome is published. Every service stop decision
     * defers to it — the purge path owns the final stop.
     */
    @Volatile private var purgeActive = false
    /**
     * Keys requeued by the queue loop after hitting a live purge barrier.
     * Guarded by [mutex]. Drained as old scope at the settle check so a
     * task polled just before the snapshot can neither leak into the
     * purge window nor survive it.
     */
    private val purgeGatedKeys = mutableSetOf<String>()
    private val currentTasks get() = AnimeServiceDataSingleton.currentTasks
    private val ffExtension = Injekt.get<DownloadAddonManager>().extension?.extension

    override fun onBind(intent: Intent?): IBinder? {
        // This is only required for bound services.
        return null
    }

    override fun onCreate() {
        super.onCreate()
        // MAX MERGE M3 HOLD (correction Blocker 3): control-mode init is
        // unconditional. Purge / cancel / cleanup commands must run even
        // when the download add-on is absent (already-downloaded files can
        // outlive the add-on). Only ordinary DOWNLOAD execution requires it.
        notificationManager = NotificationManagerCompat.from(this)
        builder =
            NotificationCompat.Builder(this, Notifications.CHANNEL_DOWNLOADER_PROGRESS).apply {
                setContentTitle("Anime Download Progress")
                setSmallIcon(R.drawable.ic_download_24)
                priority = NotificationCompat.PRIORITY_DEFAULT
                setOnlyAlertOnce(true)
                setProgress(100, 0, false)
            }
        setPauseNotificationAction(null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                builder.build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, builder.build())
        }
        ContextCompat.registerReceiver(
            this,
            cancelReceiver,
            IntentFilter().apply {
                addAction(ACTION_CANCEL_DOWNLOAD)
                addAction(ACTION_PAUSE_DOWNLOAD)
                addAction(ACTION_RESUME_DOWNLOAD)
                addAction(ACTION_RETRY_DOWNLOAD)
                addAction(ACTION_PAUSE_ALL_DOWNLOADS)
            },
            // Only this app may control downloads.
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        AnimeQueueStore.loadIfNeeded()
        ensureWifiMonitor()
    }

    /**
     * MAX MERGE M3 HOLD (Blocker 6): Wi-Fi → cellular mid-transfer guard.
     * Edge-triggered exactly once per loss; pauses active work and preserves
     * partial temp files. Manual resume only — never auto-resume.
     */
    private var wifiLossMonitor: WifiLossMonitor? = null

    private fun ensureWifiMonitor() {
        val monitor = wifiLossMonitor ?: WifiLossMonitor(
            this,
            onBlocked = {
                pauseAllDownloads(wifiLost = true)
                snackString(getString(R.string.download_wifi_only_warning))
            }
        ).also { wifiLossMonitor = it }
        monitor.ensure()
    }

    private fun releaseWifiMonitor() {
        wifiLossMonitor?.release()
        wifiLossMonitor = null
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseWifiMonitor()
        purgeScope.cancel()
        purgeCoordinator.shutdown()
        processorScope.cancel()
        // The queue is not cleared: every path that stops on purpose empties
        // it first, and a task queued after an idle stop belongs to the next
        // service instance its start command creates.
        downloadJobs.clear()
        AnimeServiceDataSingleton.isServiceRunning = false
        unregisterReceiver(cancelReceiver)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        ensureWifiMonitor()
        if (intent?.action == ACTION_CANCEL_ALL_DOWNLOADS) {
            // MAX MERGE M3 (Blocker 5): cancel-all through the safe
            // full-scope path (queue + current + semaphore waiters).
            cancelAllDownloads()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_PAUSE_ALL_DOWNLOADS) {
            pauseAllDownloads(wifiLost = intent.getBooleanExtra(EXTRA_WIFI_LOST, false))
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_PAUSE_DOWNLOAD) {
            intent.getStringExtra(EXTRA_TASK_NAME)?.let { pauseDownload(it) }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RESUME_DOWNLOAD) {
            intent.getStringExtra(EXTRA_TASK_NAME)?.let { resumeDownload(it) }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RETRY_DOWNLOAD) {
            intent.getStringExtra(EXTRA_TASK_NAME)?.let { retryDownload(it) }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_PURGE_ALL_ANIME) {
            // MAX MERGE M3 HOLD (Blocker 2): ownership-safe purge
            // transaction — snapshot real jobs, cancel, JOIN, settle,
            // then purge, then report. Stops the service when settled.
            runPurgeAllAnimeCommand()
            return START_NOT_STICKY
        }
        if (ffExtension == null) {
            // Control mode without the add-on: ordinary downloads cannot
            // run. Fail the queued work visibly instead of crashing, then
            // settle. Purge/cancel commands above are unaffected.
            toast(getString(R.string.download_addon_not_found))
            failQueueNoAddon()
            return START_NOT_STICKY
        }
        AnimeServiceDataSingleton.downloadQueue.forEach { queuedTask ->
            AnimeQueueStore.upsert(queuedTask, AnimeTaskStatus.QUEUED)
        }
        snackString("Download started")
        ensureProcessor()
        return START_NOT_STICKY
    }

    /** Start the queue loop unless it is running; a running loop picks up new work. */
    private fun ensureProcessor() {
        processor.ensure()
    }

    /**
     * Fail-closed drain when the download add-on is unavailable: every
     * queued task gets a failure broadcast (user-visible retry), no job
     * is ever launched, then the service settles.
     */
    private fun failQueueNoAddon() {
        purgeScope.launch {
            mutex.withLock {
                val stale = AnimeServiceDataSingleton.downloadQueue.toList()
                AnimeServiceDataSingleton.downloadQueue.clear()
                stale.forEach { task ->
                    task.cancelled = true
                    broadcastDownloadFailed(task.episode, task.sourceMedia?.id)
                }
            }
            updateNotification()
            // Correction-2 Blocker 2: defer to a live purge transaction.
            if (!purgeActive) {
                withContext(Dispatchers.Main) { stopSelfResult(lastStartId) }
            }
        }
    }

    /** Start one polled task under the current parallel limit; null when not started. */
    private suspend fun launchTask(task: AnimeDownloadTask): Job? {
        // MAX MERGE M3 (upstream 3dbce385): fail-closed Wi-Fi gate.
        // Dropped task is failure-broadcast (user-visible retry),
        // never silently kept; ownership untouched (no job launched).
        if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(this@AnimeDownloaderService)) {
            AnimeQueueStore.upsert(task, AnimeTaskStatus.PAUSED, AnimeServiceDataSingleton.progress[task.getTaskName()] ?: 0)
            broadcastDownloadFailed(task.episode, task.sourceMedia?.id)
            withContext(Dispatchers.Main) {
                snackString(getString(R.string.download_wifi_only_warning))
            }
            return null
        }
        AnimeQueueStore.upsert(task, AnimeTaskStatus.ACTIVE, AnimeServiceDataSingleton.progress[task.getTaskName()] ?: 0)
        val permits = semaphore
        // The record holder breaks the LAZY self-reference: the
        // outer finally must retire by Job identity (see below).
        var jobRef: Job? = null
        val job = processorScope.launch(start = CoroutineStart.LAZY) {
            val self = jobRef
            try {
                permits.withPermit {
                    currentTasks.add(task)
                    try {
                        download(task)
                    } finally {
                        currentTasks.remove(task)
                    }
                }
            } finally {
                // MAX MERGE M3 HOLD (correction-2 Blocker 1): retire
                // the record even when cancellation lands BEFORE
                // permit entry (a waiter never runs the inner
                // finally). Identity-safe: never removes a fresher
                // replacement recorded under the same key.
                // The purge cancels this job while holding the mutex; a
                // cancellable lock here would throw at once and skip the
                // retirement, so the purge would wait for it and time out.
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (self != null && downloadJobs[task.getTaskName()] === self) {
                            downloadJobs.remove(task.getTaskName())
                        }
                    }
                }
                updateNotification()
            }
        }
        jobRef = job
        // MAX MERGE M3 HOLD (correction Blocker 1): close the
        // poll→record gap. The job record is published under the
        // same mutex the purge snapshot uses; a task that loses
        // the race to a live barrier is requeued (tagged as old
        // scope) instead of launching into the purge window. The
        // LAZY job never executes unless admitted here.
        var admitted = false
        mutex.withLock {
            if (!purgeCoordinator.barrierActive) {
                downloadJobs[task.getTaskName()] = job
                admitted = true
            } else {
                purgeGatedKeys.add(task.getTaskName())
                AnimeServiceDataSingleton.downloadQueue.offer(task)
            }
        }
        if (!admitted) {
            // Correction-4 Blocker 2: the never-admitted LAZY job
            // must be explicitly terminated. Cancelling before start
            // never executes the body.
            job.cancel()
            return null
        }
        job.start()
        return job
    }

    /**
     * MAX MERGE M3 HOLD (correction Blocker 2): ownership-safe purge
     * transaction. The snapshot cancels every REAL live job (queued,
     * current AND semaphore waiters only present in [downloadJobs]); the
     * coordinator joins those actual jobs outside the lock, settles old
     * scope, and only then purges. Completion (or timeout) is broadcast;
     * the UI must never purge directly. A settled service stops itself so
     * no purge-started foreground service lingers.
     */
    private fun runPurgeAllAnimeCommand() {
        // MAX MERGE M3 HOLD (correction-2 Blocker 2): synchronous ownership
        // claim on the command thread — the legacy processor and every
        // other stop path must defer while the transaction is unfinished.
        purgeActive = true
        purgeScope.launch {
            try {
                val outcome = purgeCoordinator.runPurge(
                    snapshotAndCancel = { snapshotPurgeScope() },
                    settle = { snapshot -> settlePurgeScope(snapshot) },
                    purge = { downloadsManager.purgeDownloads(MediaType.ANIME) }
                )
                val done = outcome == PurgeOutcome.DONE
                Logger.log("Anime purge ${if (done) "DONE" else "TIMEOUT"}")
                sendBroadcast(Intent(ACTION_PURGE_ALL_ANIME_DONE).apply {
                    putExtra(EXTRA_PURGE_SUCCESS, done)
                })
            } finally {
                purgeActive = false
            }
            if (isPurgeSettled()) {
                withContext(Dispatchers.Main) { stopSelfResult(lastStartId) }
            } else {
                // Fresh post-purge work survived the cutoff: keep draining.
                ensureProcessor()
            }
        }
    }

    /**
     * Correction Blocker 1: snapshot the ENTIRE live writer set under
     * [mutex] — queue keys, current keys, and every [downloadJobs] entry
     * (waiters included) — mark engine/task state through the existing
     * safe path, cancel every job, prune old scope from the queue.
     * Returns the actual jobs for the join barrier. Records are left for
     * each job's own finally to retire; removal is never the proof.
     */
    private suspend fun snapshotPurgeScope(): PurgeSnapshot {
        return mutex.withLock {
            val queueTasks = AnimeServiceDataSingleton.downloadQueue.toList()
            val liveTasks = currentTasks.toList()
            val scopeKeys = (queueTasks.map { it.getTaskName() } +
                liveTasks.map { it.getTaskName() }).toSet()
            (queueTasks + liveTasks).forEach { markTaskCancelled(it) }
            AnimeServiceDataSingleton.downloadQueue.removeAll { it.getTaskName() in scopeKeys }
            val jobs = downloadJobs.values.toList()
            jobs.forEach { it.cancel() }
            PurgeSnapshot(jobs, scopeKeys)
        }
    }

    /**
     * Settle check under [mutex]: drop old-scope leftovers (snapshot keys
     * plus barrier-gated requeues) and report whether no writer remains.
     * Fresh keys enqueued after the snapshot survive by construction.
     */
    private suspend fun settlePurgeScope(snapshot: PurgeSnapshot): Boolean {
        return mutex.withLock {
            AnimeServiceDataSingleton.downloadQueue.removeAll {
                it.getTaskName() in snapshot.scopeKeys || it.getTaskName() in purgeGatedKeys
            }
            purgeGatedKeys.clear()
            AnimeServiceDataSingleton.downloadQueue.isEmpty() &&
                currentTasks.isEmpty() && downloadJobs.isEmpty()
        }
    }

    /** Truthful settled state for the post-purge stop decision. */
    private suspend fun isPurgeSettled(): Boolean {
        return mutex.withLock {
            AnimeServiceDataSingleton.downloadQueue.isEmpty() &&
                currentTasks.isEmpty() && downloadJobs.isEmpty()
        }
    }

    /**
     * Shared marking path (call under [mutex]): engine stop + failure
     * broadcast + cancelled flag. Record/queue pruning is per-caller.
     */
    private fun markTaskCancelled(task: AnimeDownloadTask) {
        task.cancelled = true
        task.sourceMedia?.id?.let { mediaId ->
            AnimeDownloader.stopDownload(mediaId, task.episode)
            broadcastDownloadFailed(task.episode, mediaId)
        }
        if (task.sessionId != -1L) {
            runCatching { ffExtension?.cancelDownload(task.sessionId) }
        }
    }

    /**
     * MAX MERGE M3 (Blockers 5+6): cancel every known anime task through
     * the existing safe path (failure broadcast, engine cancel, record
     * cleanup). Scope covers queue + current + live jobs (semaphore
     * waiters included). Used by delete-all purge and the Wi-Fi-loss
     * transition. No new lifecycle invented.
     */
    /** Cancel every queued and running task (the cancel-all body). */
    private suspend fun cancelAllUnderLock() {
        mutex.withLock {
            val queued = AnimeServiceDataSingleton.downloadQueue.toList()
            val live = currentTasks.toList()
            (queued + live).forEach { markTaskCancelled(it) }
            val scopeKeys = (queued.map { it.getTaskName() } +
                live.map { it.getTaskName() }).toSet()
            AnimeServiceDataSingleton.downloadQueue.removeAll { it.getTaskName() in scopeKeys }
            currentTasks.removeAll { it.getTaskName() in scopeKeys }
            AnimeServiceDataSingleton.progress.keys.removeAll(scopeKeys)
            // Cancel EVERY live job, including waiters absent from
            // queue/current. Records retire in each job's finally.
            downloadJobs.values.forEach { it.cancel() }
        }
    }

    /**
     * Android 15+: a dataSync foreground service gets 6 hours per 24 hours.
     * When that runs out the service must stop within seconds or the app
     * crashes, so cancel everything through the cancel-all path and stop.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Logger.log("Anime download service timed out (fgs type $fgsType)")
        // Short bounded wait on the main thread: the job records are guarded
        // by the mutex, and the service is destroyed right after this.
        kotlinx.coroutines.runBlocking {
            withTimeoutOrNull(2_000) { cancelAllUnderLock() }
        }
        // Nothing resumes on its own after the limit.
        AnimeServiceDataSingleton.downloadQueue.clear()
        notifyTimeoutPause(this)
        stopSelf()
    }

    @UnstableApi
    fun cancelAllDownloads() {
        purgeScope.launch {
            cancelAllUnderLock()
            updateNotification()
            // Correction-2 Blocker 2: never steal the stop from a live
            // purge transaction (it owns the final stop decision).
            if (isPurgeSettled() && !purgeActive) {
                withContext(Dispatchers.Main) { stopSelfResult(lastStartId) }
            }
        }
    }

    @UnstableApi
    fun pauseDownload(taskName: String) {
        val queued = AnimeServiceDataSingleton.downloadQueue.filter { it.getTaskName() == taskName }
        queued.forEach { task ->
            task.paused = true
            task.cancelled = true
            AnimeQueueStore.upsert(task, AnimeTaskStatus.PAUSED, AnimeServiceDataSingleton.progress[taskName] ?: 0)
        }
        AnimeServiceDataSingleton.downloadQueue.removeAll { it.getTaskName() == taskName }

        val live = currentTasks.filter { it.getTaskName() == taskName }
        live.forEach { task ->
            task.paused = true
            task.cancelled = true
            val dl = if (task.sessionId != -1L) ffExtension?.getDownloadedBytes(task.sessionId)?.takeIf { it >= 0L } else null
            val tot = if (task.sessionId != -1L) ffExtension?.getEstimatedTotalBytes(task.sessionId)?.takeIf { it > 0L } else null
            val pct = AnimeServiceDataSingleton.progress[taskName]
            AnimeQueueStore.upsert(task, AnimeTaskStatus.PAUSED, pct ?: 0)
            AnimeQueueStore.updateStatus(taskName, AnimeTaskStatus.PAUSED, dl, tot, pct)
            if (task.sessionId != -1L) {
                runCatching { ffExtension?.pauseDownload(task.sessionId) }
            }
            task.sourceMedia?.id?.let { mediaId ->
                AnimeDownloader.stopDownload(mediaId, task.episode)
            }
            broadcastDownloadFailed(task.episode, task.sourceMedia?.id)
        }
        AnimeServiceDataSingleton.progress.remove(taskName)

        CoroutineScope(Dispatchers.Default).launch {
            val victim = mutex.withLock {
                downloadJobs[taskName]?.also { it.cancel() }
            }
            withTimeoutOrNull(30_000) { victim?.join() }
            val stillBusy = currentTasks.isNotEmpty() ||
                AnimeServiceDataSingleton.downloadQueue.isNotEmpty() ||
                downloadJobs.isNotEmpty()
            if (!stillBusy && !purgeActive) {
                postPausedNotification(wifiLost = false)
                withContext(Dispatchers.Main) {
                    if (AnimeServiceDataSingleton.downloadQueue.isEmpty()) stopSelfResult(lastStartId)
                }
            } else {
                updateNotification()
            }
        }
    }

    @UnstableApi
    fun pauseAllDownloads(wifiLost: Boolean = false) {
        val queued = AnimeServiceDataSingleton.downloadQueue.toList()
        AnimeServiceDataSingleton.downloadQueue.clear()
        queued.forEach { task ->
            task.paused = true
            task.cancelled = true
            AnimeQueueStore.upsert(task, AnimeTaskStatus.PAUSED, AnimeServiceDataSingleton.progress[task.getTaskName()] ?: 0)
        }
        val live = currentTasks.toList()
        live.forEach { task ->
            val key = task.getTaskName()
            task.paused = true
            task.cancelled = true
            val dl = if (task.sessionId != -1L) ffExtension?.getDownloadedBytes(task.sessionId)?.takeIf { it >= 0L } else null
            val tot = if (task.sessionId != -1L) ffExtension?.getEstimatedTotalBytes(task.sessionId)?.takeIf { it > 0L } else null
            val pct = AnimeServiceDataSingleton.progress[key]
            AnimeQueueStore.upsert(task, AnimeTaskStatus.PAUSED, pct ?: 0)
            AnimeQueueStore.updateStatus(key, AnimeTaskStatus.PAUSED, dl, tot, pct)
            if (task.sessionId != -1L) {
                runCatching { ffExtension?.pauseDownload(task.sessionId) }
            }
            task.sourceMedia?.id?.let { mediaId ->
                AnimeDownloader.stopDownload(mediaId, task.episode)
            }
            broadcastDownloadFailed(task.episode, task.sourceMedia?.id)
        }
        AnimeServiceDataSingleton.progress.clear()
        purgeScope.launch {
            mutex.withLock {
                downloadJobs.values.forEach { it.cancel() }
            }
            postPausedNotification(wifiLost)
            if (isPurgeSettled() && !purgeActive) {
                withContext(Dispatchers.Main) { stopSelfResult(lastStartId) }
            }
        }
    }

    private fun buildServicePendingIntent(action: String, taskName: String?, requestCode: Int): android.app.PendingIntent {
        val intent = Intent(this, AnimeDownloaderService::class.java).apply {
            this.action = action
            if (taskName != null) putExtra(EXTRA_TASK_NAME, taskName)
        }
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        return android.app.PendingIntent.getForegroundService(this, requestCode, intent, flags)
    }

    private fun setPauseNotificationAction(taskName: String?) {
        val action = if (taskName != null) ACTION_PAUSE_DOWNLOAD else ACTION_PAUSE_ALL_DOWNLOADS
        builder.clearActions()
        builder.addAction(
            R.drawable.ic_round_pause_24,
            getString(R.string.downloads_pause),
            buildServicePendingIntent(action, taskName, REQUEST_CODE_PAUSE),
        )
    }

    private fun setResumeNotificationAction(taskName: String?) {
        builder.clearActions()
        if (taskName != null) {
            builder.addAction(
                R.drawable.ic_round_play_arrow_24,
                getString(R.string.downloads_resume),
                buildServicePendingIntent(ACTION_RESUME_DOWNLOAD, taskName, REQUEST_CODE_RESUME),
            )
        }
    }

    private fun postPausedNotification(wifiLost: Boolean) {
        val text = getString(
            if (wifiLost) R.string.downloads_paused_wifi_notification
            else R.string.downloads_paused_notification
        )
        val resumeTaskName = AnimeQueueStore.pausedAndFailed().firstOrNull()?.taskName
        setResumeNotificationAction(resumeTaskName)
        builder.setContentText(text).setProgress(0, 0, false).setOngoing(false)
        try {
            notificationManager.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    @UnstableApi
    fun resumeDownload(taskName: String) {
        val persisted = AnimeQueueStore.get(taskName) ?: return
        if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(this)) {
            AnimeQueueStore.updateStatus(taskName, AnimeTaskStatus.PAUSED)
            snackString(getString(R.string.download_wifi_only_warning))
            return
        }
        if (AnimeServiceDataSingleton.downloadQueue.any { it.getTaskName() == taskName } ||
            currentTasks.any { it.getTaskName() == taskName }) {
            return
        }
        AnimeQueueStore.updateStatus(taskName, AnimeTaskStatus.QUEUED)
        AnimeServiceDataSingleton.downloadQueue.offer(persisted.toAnimeDownloadTask())
        ensureProcessor()
    }

    @UnstableApi
    fun retryDownload(taskName: String) = resumeDownload(taskName)

    @UnstableApi
    fun cancelDownload(taskName: String) {
        AnimeQueueStore.remove(taskName)
        // Queued tasks never launched: drop directly through the safe path.
        val queued =
            AnimeServiceDataSingleton.downloadQueue.filter { it.getTaskName() == taskName }
        queued.forEach { markTaskCancelled(it) }
        AnimeServiceDataSingleton.downloadQueue.removeAll { it.getTaskName() == taskName }
        AnimeServiceDataSingleton.progress.remove(taskName)
        // Live tasks: mark (engine stop + failure broadcast + cancelled
        // flag) and cancel the exact victim — but NEVER erase the live
        // currentTasks entry or the downloadJobs record here. Those retire
        // in the task's own completion finally, so a later purge snapshot
        // can still discover and join the unwinding writer. (Correction-4
        // Blocker 1: removal is never proof of termination.)
        val live = currentTasks.filter { it.getTaskName() == taskName }
        live.forEach { markTaskCancelled(it) }

        CoroutineScope(Dispatchers.Default).launch {
            val victim = mutex.withLock {
                downloadJobs[taskName]?.also { it.cancel() }
            }
            // Await actual termination (bounded: a stuck engine must not
            // leak this coroutine; the record stays discoverable either
            // way until the job's own finally retires it).
            withTimeoutOrNull(30_000) { victim?.join() }
            // A cancelled episode that had started leaves a partial folder
            // (video part, media.json, images); remove it once the writer ended.
            live.forEach { task ->
                downloadsManager.removeDownload(
                    DownloadedType(task.title, task.episode, MediaType.ANIME),
                    toast = false
                ) {}
            }
            // Dismiss notification when nothing is left
            val stillBusy = currentTasks.isNotEmpty() ||
                AnimeServiceDataSingleton.downloadQueue.isNotEmpty() ||
                downloadJobs.isNotEmpty()
            // Correction-2 Blocker 2: a live purge owns the stop decision.
            if (!stillBusy && !purgeActive) {
                notificationManager.cancel(NOTIFICATION_ID)
                withContext(Dispatchers.Main) {
                    // Veto-safe: a task queued meanwhile keeps the service.
                    if (AnimeServiceDataSingleton.downloadQueue.isEmpty()) stopSelfResult(lastStartId)
                }
            } else {
                updateNotification()
            }
        }
    }

    private fun updateNotification() {
        val pendingDownloads = AnimeServiceDataSingleton.downloadQueue.size + currentTasks.size
        if (pendingDownloads <= 0 && downloadJobs.isEmpty()) {
            notificationManager.cancel(NOTIFICATION_ID)
            return
        }
        val text = if (pendingDownloads > 0) {
            "Pending downloads: $pendingDownloads"
        } else {
            "All downloads completed"
        }
        val activeTaskName = if (pendingDownloads == 1) {
            currentTasks.firstOrNull()?.getTaskName()
                ?: AnimeServiceDataSingleton.downloadQueue.peek()?.getTaskName()
        } else {
            null
        }
        setPauseNotificationAction(activeTaskName)
        builder.setContentText(text)
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notificationManager.notify(NOTIFICATION_ID, builder.build())
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun download(task: AnimeDownloadTask) {
        // MAX MERGE M3 HOLD (correction Blocker 3): without the add-on no
        // engine session can exist. Fail visibly instead of crashing.
        if (ffExtension == null) {
            task.cancelled = true
            task.sourceMedia?.id?.let { mediaId ->
                broadcastDownloadFailed(task.episode, mediaId)
            }
            return
        }
        withContext(Dispatchers.IO) {
            // MAX MERGE M3: Wi-Fi gate at task start (covers direct calls
            // and in-flight network transitions).
            if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(this@AnimeDownloaderService)) {
                task.sourceMedia?.id?.let { mediaId ->
                    broadcastDownloadFailed(task.episode, mediaId)
                }
                withContext(Dispatchers.Main) {
                    snackString(getString(R.string.download_wifi_only_warning))
                }
                return@withContext
            }
            try {
                val notifi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(
                        this@AnimeDownloaderService,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }

                builder.setContentText("Downloading ${getTaskName(task.title, task.episode)}")
                if (notifi) {
                    withContext(Dispatchers.Main) {
                        notificationManager.notify(NOTIFICATION_ID, builder.build())
                    }
                }

                val baseOutputDir = getSubDirectory(
                    this@AnimeDownloaderService,
                    MediaType.ANIME,
                    false,
                    task.title
                ) ?: throw Exception("Failed to create output directory")
                val outputDir = getSubDirectory(
                    this@AnimeDownloaderService,
                    MediaType.ANIME,
                    false,
                    task.title,
                    task.episode
                ) ?: throw Exception("Failed to create output directory")

                val extension = ffExtension.getFileExtension()
                val safeOutputName = "${task.getTaskName().findValidName()}.${extension.first}"
                outputDir.findFile(safeOutputName)?.delete()

                val outputFile =
                    outputDir.createFile(
                        extension.second,
                        safeOutputName
                    )
                        ?: throw Exception("Failed to create output file: $safeOutputName")

                val percent = java.util.concurrent.atomic.AtomicInteger(0)
                val lastPublishedPercent = java.util.concurrent.atomic.AtomicInteger(-1)
                val lastUiMs = java.util.concurrent.atomic.AtomicLong(0L)
                var ffTask = -1L
                val path = ffExtension.setDownloadPath(
                    this@AnimeDownloaderService,
                    outputFile.uri
                )
                if (!task.video.file.headers.containsKey("User-Agent")
                    && !task.video.file.headers.containsKey("user-agent")
                ) {
                    val newHeaders = task.video.file.headers.toMutableMap()
                    newHeaders["User-Agent"] = defaultHeaders["User-Agent"]!!
                    task.video.file.headers = newHeaders
                }

                fun publishProgress(force: Boolean = false) {
                    // Drop all UI/notification updates after user cancel
                    if (task.cancelled) return
                    val p = percent.get().coerceIn(0, 99)
                    // Broadcast to UI only when percent changes (or forced on complete)
                    if (!force && p == lastPublishedPercent.get()) return
                    lastPublishedPercent.set(p)
                    lastUiMs.set(SystemClock.elapsedRealtime())
                    AnimeServiceDataSingleton.progress[task.getTaskName()] = p
                    builder.setProgress(100, p, false)
                    builder.setContentText(
                        "${getTaskName(task.title, task.episode)} ($p%)"
                    )
                    val sessionId = ffTask
                    val addonDownloaded =
                        if (sessionId != -1L) ffExtension.getDownloadedBytes(sessionId) else -1L
                    val addonEstimated =
                        if (sessionId != -1L) ffExtension.getEstimatedTotalBytes(sessionId) else -1L
                    val downloadedBytes =
                        if (addonDownloaded > 0L) addonDownloaded else outputFile.length()
                    val estimatedTotalBytes =
                        if (addonEstimated > 0L) addonEstimated
                        else SizeFormatter.estimateTotalBytesByPercent(downloadedBytes, p)
                    broadcastDownloadProgress(
                        task.episode,
                        p,
                        task.sourceMedia?.id,
                        downloadedBytes,
                        estimatedTotalBytes
                    )
                    if (notifi) {
                        try {
                            notificationManager.notify(NOTIFICATION_ID, builder.build())
                        } catch (_: SecurityException) {
                            // POST_NOTIFICATIONS may be missing on some devices mid-download
                        }
                    }
                }

                if (task.cancelled) return@withContext

                // Downloader sends percent * 1000 via statCallback
                ffTask = ffExtension.executeFFMpeg(
                    task.video.file.url,
                    path,
                    task.video.file.headers,
                    task.subtitle,
                    task.audio,
                ) {
                    if (task.cancelled) return@executeFFMpeg
                    if (it > 0) {
                        percent.set((it / 1000.0).toInt().coerceIn(0, 99))
                        publishProgress(force = false)
                    }
                }
                task.sessionId = ffTask
                // If canceled while executeFFMpeg was starting, stop engine immediately
                if (task.cancelled) {
                    ffExtension.cancelDownload(ffTask)
                    return@withContext
                }
                currentTasks.find { it.getTaskName() == task.getTaskName() }?.sessionId =
                    ffTask

                saveMediaInfo(task, baseOutputDir)

                // Wait for completion; UI progress only on percent change via statCallback
                while (!task.cancelled && ffExtension.getState(ffTask) != "COMPLETED") {
                    if (ffExtension.getState(ffTask) == "FAILED") {
                        val rawReason = ffExtension.getStackTrace(ffTask)?.trim().orEmpty()
                        val shortReason = rawReason.take(180)
                        val failureLabel = if (shortReason.isNotBlank()) {
                            "${getTaskName(task.title, task.episode)} Download failed: $shortReason"
                        } else {
                            "${getTaskName(task.title, task.episode)} Download failed"
                        }
                        Logger.log("Download failed (${getTaskName(task.title, task.episode)}): ${rawReason.ifBlank { "no stack trace" }}")
                        builder.setContentText(failureLabel)
                        if (notifi) {
                            withContext(Dispatchers.Main) {
                                notificationManager.notify(NOTIFICATION_ID, builder.build())
                            }
                        }
                        toast(failureLabel)
                        val dl = ffExtension.getDownloadedBytes(ffTask).takeIf { it >= 0L }
                        val tot = ffExtension.getEstimatedTotalBytes(ffTask).takeIf { it > 0L }
                        AnimeQueueStore.updateStatus(
                            task.getTaskName(),
                            if (task.paused) AnimeTaskStatus.PAUSED else AnimeTaskStatus.FAILED,
                            dl,
                            tot,
                            percent.get(),
                        )
                        Injekt.get<CrashlyticsInterface>().logException(
                            Exception(
                                "Anime Download failed:" +
                                        " ${getTaskName(task.title, task.episode)}" +
                                        " host: ${urlHostForReport(task.video.file.url)}" +
                                        " title: ${task.title}" +
                                        " episode: ${task.episode}" +
                                        " reason: ${rawReason.take(500)}"
                            )
                        )
                        currentTasks.removeAll { it.getTaskName() == task.getTaskName() }
                        broadcastDownloadFailed(task.episode, task.sourceMedia?.id)
                        return@withContext
                    }
                    kotlinx.coroutines.delay(300.milliseconds)
                }
                if (task.cancelled) {
                    if (task.paused) ffExtension.pauseDownload(ffTask)
                    else ffExtension.cancelDownload(ffTask)
                    return@withContext
                }
                publishProgress(force = true)
                if (ffExtension.getState(ffTask) == "COMPLETED") {
                    if (task.cancelled) return@withContext
                    if (ffExtension.hadError(ffTask)) {
                        val rawReason = ffExtension.getStackTrace(ffTask)?.trim().orEmpty()
                        val shortReason = rawReason.take(180)
                        val failureLabel = if (shortReason.isNotBlank()) {
                            "${getTaskName(task.title, task.episode)} Download failed: $shortReason"
                        } else {
                            "${getTaskName(task.title, task.episode)} Download failed"
                        }
                        Logger.log("Download completed with error (${getTaskName(task.title, task.episode)}): ${rawReason.ifBlank { "no stack trace" }}")
                        builder.setContentText(failureLabel)
                        if (notifi) {
                            withContext(Dispatchers.Main) {
                                notificationManager.notify(NOTIFICATION_ID, builder.build())
                            }
                        }
                        snackString(failureLabel)
                        downloadsManager.removeDownload(
                            DownloadedType(
                                task.title,
                                task.episode,
                                MediaType.ANIME
                            ),
                            false
                        ) {}
                        Injekt.get<CrashlyticsInterface>().logException(
                            Exception(
                                "Anime Download failed:" +
                                        " ${getTaskName(task.title, task.episode)}" +
                                        " host: ${urlHostForReport(task.video.file.url)}" +
                                        " title: ${task.title}" +
                                        " episode: ${task.episode}" +
                                        " reason: ${rawReason.take(500)}"
                            )
                        )
                        currentTasks.removeAll { it.getTaskName() == task.getTaskName() }
                        broadcastDownloadFailed(task.episode, task.sourceMedia?.id)
                        return@withContext
                    }
                    Logger.log("Download completed")
                    builder.setContentText(
                        "${
                            getTaskName(
                                task.title,
                                task.episode
                            )
                        } Download completed"
                    )
                    if (notifi) {
                        withContext(Dispatchers.Main) {
                            notificationManager.notify(NOTIFICATION_ID, builder.build())
                        }
                    }
                    snackString("${getTaskName(task.title, task.episode)} Download completed")
                    PrefManager.getAnimeDownloadPreferences().edit {
                        putString(
                            task.getTaskName(),
                            task.video.file.url
                        )
                    }
                    val downloadType = DownloadedType(
                        task.title,
                        task.episode,
                        MediaType.ANIME,
                    )
                    if (task.cancelled) return@withContext
                    AnimeQueueStore.remove(task.getTaskName())
                    downloadsManager.addDownload(downloadType)
                    val size = downloadsManager.getSize(downloadType)
                    currentTasks.removeAll { it.getTaskName() == task.getTaskName() }
                    broadcastDownloadFinished(task.episode, task.sourceMedia?.id, size)
                } else throw Exception("Download failed")

            } catch (e: kotlinx.coroutines.CancellationException) {
                task.cancelled = true
                Logger.log("Download cancelled: ${task.getTaskName()}")
                throw e
            } catch (e: Exception) {
                if (task.cancelled || e.message?.contains("Coroutine was cancelled") == true) {
                    task.cancelled = true
                    Logger.log("Download cancelled: ${task.getTaskName()}")
                } else {
                    Logger.log("Exception while downloading file: ${e.message}")
                    snackString("Exception while downloading file: ${e.message}")
                    e.printStackTrace()
                    Injekt.get<CrashlyticsInterface>().logException(e)
                    AnimeQueueStore.updateStatus(
                        task.getTaskName(),
                        if (task.paused) AnimeTaskStatus.PAUSED else AnimeTaskStatus.FAILED,
                    )
                    if (!task.cancelled) {
                        broadcastDownloadFailed(task.episode, task.sourceMedia?.id)
                    }
                }
            } finally {
                // Stop orphan engine work after user cancel or pause
                if (task.cancelled && task.sessionId != -1L) {
                    runCatching {
                        if (task.paused) ffExtension.pauseDownload(task.sessionId)
                        else ffExtension.cancelDownload(task.sessionId)
                    }
                }
                task.sourceMedia?.id?.let { mediaId ->
                    AnimeDownloader.stopDownload(mediaId, task.episode)
                }
                currentTasks.removeAll { it.getTaskName() == task.getTaskName() }
                AnimeServiceDataSingleton.progress.remove(task.getTaskName())
            }
        }
    }

    private fun CoroutineScope.saveMediaInfo(task: AnimeDownloadTask, directory: DocumentFile) {
        launch(Dispatchers.IO) {
            try {
                directory.findFile("media.json")?.forceDelete(this@AnimeDownloaderService)
                val file = directory.createFile("application/json", "media.json")
                    ?: return@launch
                val episodeDirectory =
                    getSubDirectory(
                        this@AnimeDownloaderService,
                        MediaType.ANIME,
                        false,
                        task.title,
                        task.episode
                    )
                        ?: return@launch

                val gson = GsonBuilder()
                    .registerTypeAdapter(SChapter::class.java, InstanceCreator<SChapter> {
                        SChapterImpl() // Provide an instance of SChapterImpl
                    })
                    .registerTypeAdapter(SAnime::class.java, InstanceCreator<SAnime> {
                        SAnimeImpl() // Provide an instance of SAnimeImpl
                    })
                    .registerTypeAdapter(SEpisode::class.java, InstanceCreator<SEpisode> {
                        SEpisodeImpl() // Provide an instance of SEpisodeImpl
                    })
                    .create()
                val mediaJson = gson.toJson(task.sourceMedia)
                val media = gson.fromJson(mediaJson, Media::class.java)
                if (media != null) {
                    media.cover = media.cover?.let {
                        ensureImage(it, directory, "cover.jpg")
                    }
                    media.banner = media.banner?.let {
                        ensureImage(it, directory, "banner.jpg")
                    }
                    if (task.episodeImage != null) {
                        media.anime?.episodes?.getEpisode(task.episode)?.let { episode ->
                            episode.thumb = ensureImage(
                                task.episodeImage,
                                episodeDirectory,
                                "episodeImage.jpg"
                            )?.let { FileUrl(it) }
                        }
                    }

                    val jsonString = gson.toJson(media)
                    try {
                        file.openOutputStream(this@AnimeDownloaderService, false).use { output ->
                            if (output == null) throw Exception("Output stream is null")
                            output.write(jsonString.toByteArray())
                        }
                    } catch (e: android.system.ErrnoException) {
                        e.printStackTrace()
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                this@AnimeDownloaderService,
                                "Error while saving: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            } catch (e: Exception) {
                Logger.log("Failed to save media info: ${e.message}")
                e.printStackTrace()
            }
        }
    }

    /**
     * Reuse an existing image on disk when present; only hit the network if missing.
     * Avoids re-downloading cover/banner for every episode of the same title.
     */
    private suspend fun ensureImage(
        url: String,
        directory: DocumentFile,
        name: String
    ): String? = withContext(Dispatchers.IO) {
        val existing = directory.findFile(name)
        if (existing != null && existing.isFile && existing.length() > 0L) {
            return@withContext existing.uri.toString()
        }
        downloadImage(url, directory, name)
    }

    private suspend fun downloadImage(url: String, directory: DocumentFile, name: String): String? =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.connect()
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw Exception("Server returned HTTP ${connection.responseCode} ${connection.responseMessage}")
                }

                directory.findFile(name)?.forceDelete(this@AnimeDownloaderService)
                val file =
                    directory.createFile("image/jpeg", name) ?: throw Exception("File not created")
                file.openOutputStream(this@AnimeDownloaderService, false).use { output ->
                    if (output == null) throw Exception("Output stream is null")
                    connection.inputStream.use { input ->
                        input.copyTo(output)
                    }
                }
                return@withContext file.uri.toString()
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@AnimeDownloaderService,
                        "Exception while saving ${name}: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
                null
            } finally {
                connection?.disconnect()
            }
        }

    private fun broadcastDownloadFinished(episodeNumber: String, mediaId: Int?, size: Double?) {
        val intent = Intent(AnimeWatchFragment.ACTION_DOWNLOAD_FINISHED).apply {
            putExtra(AnimeWatchFragment.EXTRA_EPISODE_NUMBER, episodeNumber)
            putExtra("mediaId", mediaId)
            putExtra("size", size)
        }
        sendBroadcast(intent)
    }

    private fun broadcastDownloadFailed(episodeNumber: String, mediaId: Int?) {
        val intent = Intent(AnimeWatchFragment.ACTION_DOWNLOAD_FAILED).apply {
            putExtra(AnimeWatchFragment.EXTRA_EPISODE_NUMBER, episodeNumber)
            putExtra("mediaId", mediaId)
        }
        sendBroadcast(intent)
    }

    private fun broadcastDownloadProgress(
        episodeNumber: String,
        progress: Int,
        mediaId: Int?,
        downloadedBytes: Long,
        estimatedTotalBytes: Long
    ) {
        val intent = Intent(AnimeWatchFragment.ACTION_DOWNLOAD_PROGRESS).apply {
            putExtra(AnimeWatchFragment.EXTRA_EPISODE_NUMBER, episodeNumber)
            putExtra("progress", progress)
            putExtra("mediaId", mediaId)
            putExtra(AnimeWatchFragment.EXTRA_DOWNLOADED_BYTES, downloadedBytes)
            putExtra(AnimeWatchFragment.EXTRA_ESTIMATED_TOTAL_BYTES, estimatedTotalBytes)
        }
        sendBroadcast(intent)
    }

    private val cancelReceiver = object : BroadcastReceiver() {
        @androidx.annotation.OptIn(UnstableApi::class)
        override fun onReceive(context: Context, intent: Intent) {
            val taskName = intent.getStringExtra(EXTRA_TASK_NAME)
            when (intent.action) {
                ACTION_CANCEL_DOWNLOAD -> taskName?.let { cancelDownload(it) }
                ACTION_PAUSE_DOWNLOAD -> taskName?.let { pauseDownload(it) }
                ACTION_RESUME_DOWNLOAD -> taskName?.let { resumeDownload(it) }
                ACTION_RETRY_DOWNLOAD -> taskName?.let { retryDownload(it) }
                ACTION_PAUSE_ALL_DOWNLOADS -> pauseAllDownloads(
                    wifiLost = intent.getBooleanExtra(EXTRA_WIFI_LOST, false),
                )
            }
        }
    }


    data class AnimeDownloadTask(
        val title: String,
        val episode: String,
        val video: Video,
        val subtitle: List<Pair<String, String>> = emptyList(),
        val audio: List<Pair<String, String>> = emptyList(),
        val sourceMedia: Media? = null,
        val episodeImage: String? = null,
        val retries: Int = 2,
        val simultaneousDownloads: Int = 2,
        var sessionId: Long = -1,
        @Volatile var cancelled: Boolean = false,
        @Volatile var paused: Boolean = false,
    ) {
        fun getTaskName(): String {
            return "${title.replace("/", "")}/${episode.replace("/", "")}"
        }

        companion object {
            fun getTaskName(title: String, episode: String): String {
                return "${title.replace("/", "")}/${episode.replace("/", "")}"
            }
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 1103
        private const val REQUEST_CODE_PAUSE = 1104
        private const val REQUEST_CODE_RESUME = 1105
        const val ACTION_CANCEL_DOWNLOAD = "action_cancel_download"
        const val ACTION_PAUSE_DOWNLOAD = "action_pause_download"
        const val ACTION_RESUME_DOWNLOAD = "action_resume_download"
        const val ACTION_RETRY_DOWNLOAD = "action_retry_download"
        const val ACTION_PAUSE_ALL_DOWNLOADS = "action_pause_all_downloads"
        const val EXTRA_WIFI_LOST = "extra_wifi_lost"
        const val EXTRA_TASK_NAME = "extra_task_name"
        /** MAX MERGE M3 (Blocker 5): delete-all / Wi-Fi-loss entry point. */
        const val ACTION_CANCEL_ALL_DOWNLOADS = "action_cancel_all_downloads"
        /**
         * MAX MERGE M3 HOLD (Blocker 2): ownership-safe purge entry +
         * completion. Extra [EXTRA_PURGE_SUCCESS] reports DONE vs timeout.
         */
        const val ACTION_PURGE_ALL_ANIME = "action_purge_all_anime"
        const val ACTION_PURGE_ALL_ANIME_DONE = "action_purge_all_anime_done"
        const val EXTRA_PURGE_SUCCESS = "extra_purge_success"
    }
}

object AnimeServiceDataSingleton {
    var video: Video? = null
    var downloadQueue: Queue<AnimeDownloaderService.AnimeDownloadTask> = ConcurrentLinkedQueue()
    val currentTasks = java.util.concurrent.CopyOnWriteArrayList<AnimeDownloaderService.AnimeDownloadTask>()
    val progress = java.util.concurrent.ConcurrentHashMap<String, Int>()

    @Volatile
    var isServiceRunning: Boolean = false
}

object AnimeDownloader {
    private val activeDownloads = java.util.concurrent.ConcurrentHashMap<Int, MutableSet<String>>()

    fun startDownload(mediaId: Int, episodeNumber: String) {
        activeDownloads.computeIfAbsent(mediaId) { java.util.concurrent.ConcurrentHashMap.newKeySet() }
            .add(episodeNumber)
    }

    fun stopDownload(mediaId: Int, episodeNumber: String) {
        activeDownloads[mediaId]?.let { set ->
            set.remove(episodeNumber)
            if (set.isEmpty()) activeDownloads.remove(mediaId, set)
        }
    }

    fun isDownloading(mediaId: Int, episodeNumber: String): Boolean {
        return activeDownloads[mediaId]?.contains(episodeNumber) == true
    }
}
