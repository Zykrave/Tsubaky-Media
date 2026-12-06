package ani.dantotsu.notifications

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.work.ListenableWorker
import ani.dantotsu.util.Logger
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared helpers for periodic notification workers and tasks to avoid duplicating throttle/retry
 * and remote bitmap decoding boilerplate.
 */
internal object NotificationWorkerHelper {
    private val lastChecks = ConcurrentHashMap<String, Long>()

    suspend fun runThrottled(
        tag: String,
        minIntervalMs: Long = 60_000L,
        execute: suspend () -> Boolean,
    ): ListenableWorker.Result {
        val now = System.currentTimeMillis()
        val prev = lastChecks[tag] ?: 0L
        if (now - prev < minIntervalMs) {
            Logger.log("$tag: doWork skipped")
            return ListenableWorker.Result.success()
        }
        lastChecks[tag] = now
        return if (execute()) {
            ListenableWorker.Result.success()
        } else {
            Logger.log("$tag: doWork failed")
            ListenableWorker.Result.retry()
        }
    }

    fun fetchBitmapFromUrl(url: String): Bitmap? = try {
        java.net.URL(url).openStream().use { BitmapFactory.decodeStream(it) }
    } catch (_: Exception) {
        null
    }
}
