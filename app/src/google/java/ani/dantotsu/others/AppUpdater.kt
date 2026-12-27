package ani.dantotsu.others

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.BuildConfig
import ani.dantotsu.Mapper
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.client
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.logError
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

object AppUpdater {

    private val isBetaApp get() = AppUpdatePolicy.isBetaApplication(BuildConfig.APPLICATION_ID)

    private suspend fun fetchDecision(repo: String): AppUpdatePolicy.Decision? {
        return try {
            val releases = client.get("https://api.github.com/repos/$repo/releases")
                .parsed<JsonArray>().map {
                    Mapper.json.decodeFromJsonElement<GithubResponse>(it)
                }.map {
                    AppUpdatePolicy.ReleaseInfo(
                        tag = it.tagName,
                        prerelease = it.prerelease,
                        createdAt = it.createdAt,
                        body = it.body,
                        assetUrls = it.assets?.mapNotNull { a -> a.browserDownloadURL } ?: emptyList()
                    )
                }
            // Channel safety: the beta app updates from prereleases only, stable from stable
            // releases only (never cross-install); see AppUpdatePolicy.decide.
            AppUpdatePolicy.decide(releases, BuildConfig.VERSION_NAME, BuildConfig.APPLICATION_ID)
        } catch (e: Exception) {
            Logger.log("Github fetch failed: ${e.message}")
            null
        }
    }

    private suspend fun fetchApkUrl(repo: String, version: String): String? {
        return try {
            fetchApkUrlFromGithub(repo, version)
        } catch (e: Exception) {
            Logger.log("Github APK fetch failed: ${e.message}")
            null
        }
    }

    private suspend fun fetchApkUrlFromGithub(repo: String, version: String): String? {
        val tag = if (version.startsWith("v")) version else "v$version"
        val urls = client.get("https://api.github.com/repos/$repo/releases/tags/$tag")
            .parsed<GithubResponse>().assets?.mapNotNull {
                it.browserDownloadURL
            } ?: return null
        // Deterministic flavor/ABI selection (never API-list position):
        // Google arm64 on arm64 devices, else Google universal. fdroid
        // assets are never offered to Google-flavor users.
        return AppUpdatePolicy.selectGoogleApkAsset(
            urls,
            android.os.Build.SUPPORTED_ABIS?.toList() ?: emptyList()
        )
    }

    /**
     * Read-only latest-version probe for the settings "outdated" indicator: the newer
     * version of this app's channel, or a newer stable release for the beta app.
     * Quiet null on any failure; never starts a download.
     */
    suspend fun latestVersionIfNewer(activity: FragmentActivity): String? {
        return try {
            when (val d = fetchDecision(activity.getString(R.string.repo))) {
                is AppUpdatePolicy.Decision.Update -> d.version
                is AppUpdatePolicy.Decision.StableNotice -> d.version
                else -> null
            }
        } catch (e: Exception) {
            Logger.log("Outdated check quiet-fail: ${e.message}")
            null
        }
    }

    suspend fun check(activity: FragmentActivity, post: Boolean = false) {
        if (post) snackString(currContext()?.getString(R.string.checking_for_update))
        val repo = activity.getString(R.string.repo)
        tryWithSuspend {
            when (val decision = fetchDecision(repo) ?: return@tryWithSuspend) {
                is AppUpdatePolicy.Decision.Update -> showUpdate(activity, repo, decision)
                is AppUpdatePolicy.Decision.StableNotice -> showStableNotice(activity, repo, decision, post)
                AppUpdatePolicy.Decision.None ->
                    if (post) snackString(currContext()?.getString(R.string.no_update_found))
            }
            Unit
        }
    }

    private fun showUpdate(activity: FragmentActivity, repo: String, decision: AppUpdatePolicy.Decision.Update) {
        val version = decision.version
        val md = decision.release.body ?: ""
        Logger.log("Git Version : $version")
        val dontShow = PrefManager.getCustomVal("dont_ask_for_update_$version", false)
        if (dontShow || activity.isDestroyed) return
        activity.runOnUiThread {
            CustomBottomDialog.newInstance().apply {
                setTitleText(
                    "${if (isBetaApp) "Beta " else ""}Update " + activity.getString(R.string.available)
                )
                addView(
                    TextView(activity).apply {
                        val markWon = try {
                            buildMarkwon(activity, false)
                        } catch (e: IllegalArgumentException) {
                            return@runOnUiThread
                        }
                        markWon.setMarkdown(this, md)
                    }
                )

                setCheck(activity.getString(R.string.dont_show_again, version), false) { isChecked ->
                    if (isChecked) {
                        PrefManager.setCustomVal("dont_ask_for_update_$version", true)
                    }
                }
                setPositiveButton(activity.getString(R.string.lets_go)) {
                    val sheet = this
                    val app = activity.applicationContext as Application
                    val activityRef = WeakReference(activity)
                    MainScope().launch(Dispatchers.IO) {
                        try {
                            val apkUrl = fetchApkUrl(repo, version)
                            withContext(Dispatchers.Main) {
                                sheet.dismiss()
                                if (apkUrl != null) {
                                    val live = (currActivity() ?: activityRef.get())
                                        ?.takeIf { !it.isFinishing && !it.isDestroyed }
                                    downloadUpdate(app, live, version, apkUrl)
                                } else {
                                    openLinkInBrowser(releasePage(repo, decision.release))
                                }
                            }
                        } catch (e: Exception) {
                            logError(e)
                            withContext(Dispatchers.Main) {
                                sheet.dismiss()
                                toast("Update failed: ${e.message ?: "Unknown error"}")
                            }
                        }
                    }
                }
                setNegativeButton(activity.getString(R.string.cope)) {
                    dismiss()
                }
                show(activity.supportFragmentManager, "dialog")
            }
        }
    }

    /**
     * The beta app (`ani.editotsu.beta`) cannot install a stable release (`ani.editotsu`) over
     * itself; it only points to the release page.
     */
    private fun showStableNotice(
        activity: FragmentActivity,
        repo: String,
        decision: AppUpdatePolicy.Decision.StableNotice,
        post: Boolean
    ) {
        val version = decision.version
        val key = "dont_show_stable_notice_$version"
        if ((PrefManager.getCustomVal(key, false) && !post) || activity.isDestroyed) return
        activity.runOnUiThread {
            CustomBottomDialog.newInstance().apply {
                setTitleText(activity.getString(R.string.stable_release_title, version))
                addView(TextView(activity).apply {
                    text = activity.getString(R.string.stable_release_info, version)
                })
                setCheck(activity.getString(R.string.dont_show_again, version), false) { isChecked ->
                    if (isChecked) PrefManager.setCustomVal(key, true)
                }
                setPositiveButton(activity.getString(R.string.open_release_page)) {
                    openLinkInBrowser(releasePage(repo, decision.release))
                    dismiss()
                }
                setNegativeButton(activity.getString(R.string.close)) {
                    dismiss()
                }
                show(activity.supportFragmentManager, "dialog")
            }
        }
    }

    private fun releasePage(repo: String, release: AppUpdatePolicy.ReleaseInfo) =
        "https://github.com/$repo/releases/tag/${release.tag}"

    private var permissionCallback: Application.ActivityLifecycleCallbacks? = null

    private fun unregisterPermissionCallback(app: Application) {
        permissionCallback?.let {
            app.unregisterActivityLifecycleCallbacks(it)
            permissionCallback = null
        }
    }

    private class UpdateProgressUi(
        val dialog: () -> AlertDialog?,
        val progressBar: LinearProgressIndicator,
        val percentText: TextView,
        val sizeText: TextView,
    ) {
        fun update(downloaded: Long, total: Long) {
            if (total > 0L) {
                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                if (progressBar.isIndeterminate) progressBar.isIndeterminate = false
                progressBar.setProgressCompat(pct, true)
                percentText.text = "$pct%"
                sizeText.text = String.format(
                    Locale.US,
                    "%.1f / %.1f MB",
                    downloaded / (1024f * 1024f),
                    total / (1024f * 1024f),
                )
            } else {
                progressBar.isIndeterminate = true
                percentText.text = ""
                sizeText.text = if (downloaded > 0L) {
                    String.format(Locale.US, "%.1f MB", downloaded / (1024f * 1024f))
                } else {
                    "Preparing download…"
                }
            }
        }

        fun dismiss() {
            runCatching { dialog()?.takeIf { it.isShowing }?.dismiss() }
        }
    }

    private fun showProgressDialog(
        activity: Activity,
        version: String,
        onCancel: () -> Unit,
    ): UpdateProgressUi {
        val density = activity.resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (12 * density).toInt()

        val progressBar = LinearProgressIndicator(activity).apply {
            isIndeterminate = true
            max = 100
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val sizeText = TextView(activity).apply {
            text = "Preparing download…"
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val percentText = TextView(activity).apply {
            text = ""
            textSize = 13f
        }
        val labelRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = (8 * density).toInt() }
            addView(sizeText)
            addView(percentText)
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
            addView(progressBar)
            addView(labelRow)
        }

        var alertDialog: AlertDialog? = null
        activity.customAlertDialog().apply {
            setTitle("Downloading Tsubaky $version")
            setCustomView(container)
            setCancelable(false)
            setNegButton(activity.getString(R.string.cancel)) {
                onCancel()
            }
            attach { alertDialog = it }
            show()
        }
        return UpdateProgressUi({ alertDialog }, progressBar, percentText, sizeText)
    }

    private fun downloadFailureReason(reason: Int): String = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage space."
        DownloadManager.ERROR_CANNOT_RESUME -> "Download cannot be resumed."
        DownloadManager.ERROR_FILE_ERROR -> "Storage file error."
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage device not found."
        DownloadManager.ERROR_HTTP_DATA_ERROR,
        DownloadManager.ERROR_TOO_MANY_REDIRECTS,
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Network or server error (code $reason)."
        else -> "Download failed (code $reason)."
    }

    private class ActiveDownload(
        val id: Long,
        val version: String,
        val app: Application,
        val downloadManager: DownloadManager,
    ) {
        val finished = AtomicBoolean(false)
        val terminalDelivered = AtomicBoolean(false)
        @Volatile var downloaded: Long = 0L
        @Volatile var total: Long = -1L
        @Volatile var pendingTerminal: Pair<Int, Int>? = null
        var receiver: BroadcastReceiver? = null
        var pollJob: Job? = null
        var lifecycleCallback: Application.ActivityLifecycleCallbacks? = null
        var resumedActivity: WeakReference<Activity>? = null
        var dialogActivity: WeakReference<Activity>? = null
        var progressUi: UpdateProgressUi? = null

        fun dismissDialog() {
            progressUi?.dismiss()
            progressUi = null
            dialogActivity = null
        }

        fun cleanupDownload() {
            pollJob?.cancel()
            pollJob = null
            receiver?.let { r ->
                try {
                    app.unregisterReceiver(r)
                } catch (_: IllegalArgumentException) {
                    Logger.log("Update receiver already unregistered")
                }
                receiver = null
            }
        }

        fun unregisterLifecycle() {
            lifecycleCallback?.let { cb ->
                runCatching { app.unregisterActivityLifecycleCallbacks(cb) }
                lifecycleCallback = null
            }
        }

        fun cleanupAll() {
            cleanupDownload()
            unregisterLifecycle()
            dismissDialog()
            pendingTerminal = null
            resumedActivity = null
            if (activeDownload === this) {
                activeDownload = null
            }
        }
    }

    private var activeDownload: ActiveDownload? = null

    private fun showUpdateError(activity: Activity, message: String) {
        if (!activity.isFinishing && !activity.isDestroyed) {
            activity.customAlertDialog().apply {
                setTitle("Update failed")
                setMessage(message)
                setPosButton(activity.getString(R.string.ok))
                show()
            }
        } else {
            toast(message)
        }
    }

    private fun cancelActiveDownload(state: ActiveDownload) {
        if (!state.finished.compareAndSet(false, true)) return
        state.terminalDelivered.set(true)
        state.cleanupAll()
        try {
            state.downloadManager.remove(state.id)
        } catch (e: Exception) {
            logError(e)
        }
        toast("Update download cancelled.")
    }

    private fun attachProgressDialog(state: ActiveDownload, activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (state.dialogActivity?.get() === activity && state.progressUi != null) {
            state.progressUi?.update(state.downloaded, state.total)
            return
        }
        state.dismissDialog()
        val ui = showProgressDialog(activity, state.version) {
            cancelActiveDownload(state)
        }
        state.dialogActivity = WeakReference(activity)
        state.progressUi = ui
        ui.update(state.downloaded, state.total)
    }

    private fun deliverTerminalStatus(
        state: ActiveDownload,
        activity: Activity,
        status: Int,
        reason: Int,
    ) {
        if (!state.terminalDelivered.compareAndSet(false, true)) return
        state.cleanupAll()
        if (status == DownloadManager.STATUS_SUCCESSFUL) {
            val uri = try {
                state.downloadManager.getUriForDownloadedFile(state.id)
            } catch (e: Exception) {
                logError(e)
                null
            }
            if (uri != null) {
                installWithPermissionCheck(WeakReference(activity), state.app, uri)
            } else {
                showUpdateError(activity, "Downloaded APK could not be accessed.")
            }
        } else {
            showUpdateError(activity, downloadFailureReason(reason))
        }
    }

    private fun handleTerminalStatus(state: ActiveDownload, status: Int, reason: Int) {
        if (!state.finished.compareAndSet(false, true)) return
        state.cleanupDownload()
        MainScope().launch(Dispatchers.Main) {
            if (state.terminalDelivered.get()) return@launch
            state.dismissDialog()
            val live = state.resumedActivity?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
            if (live != null) {
                deliverTerminalStatus(state, live, status, reason)
            } else {
                state.pendingTerminal = status to reason
            }
        }
    }

    // Download flow based on CloudStream's in-app updater (InAppUpdater.kt).
    private fun downloadUpdate(
        app: Application,
        initialActivity: Activity?,
        version: String,
        url: String,
    ) {
        activeDownload?.let { existing ->
            val target = initialActivity?.takeIf { !it.isFinishing && !it.isDestroyed }
                ?: existing.resumedActivity?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
            val pending = existing.pendingTerminal
            if (target != null && pending != null) {
                deliverTerminalStatus(existing, target, pending.first, pending.second)
            } else if (target != null && !existing.finished.get()) {
                existing.resumedActivity = WeakReference(target)
                attachProgressDialog(existing, target)
            }
            return
        }

        val downloadManager = app.getSystemService<DownloadManager>()
        if (downloadManager == null) {
            toast("Download service unavailable.")
            return
        }

        val request = DownloadManager.Request(Uri.parse(url))
            .setMimeType("application/vnd.android.package-archive")
            .setTitle("Downloading Tsubaky $version")
            .setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                "Tsubaky $version.apk"
            )
            .setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE)
            .setAllowedOverRoaming(true)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)

        val id = try {
            downloadManager.enqueue(request)
        } catch (e: Exception) {
            logError(e)
            toast("Failed to start update download: ${e.message ?: "Unknown error"}")
            -1L
        }
        if (id == -1L) return

        val state = ActiveDownload(
            id = id,
            version = version,
            app = app,
            downloadManager = downloadManager,
        )
        activeDownload = state

        val lifecycleCallback = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {
                if (activeDownload !== state) return
                state.resumedActivity = WeakReference(activity)
                if (activity.isFinishing || activity.isDestroyed) return
                val pending = state.pendingTerminal
                if (pending != null) {
                    deliverTerminalStatus(state, activity, pending.first, pending.second)
                } else if (!state.finished.get()) {
                    attachProgressDialog(state, activity)
                }
            }
            override fun onActivityPaused(activity: Activity) {
                if (state.dialogActivity?.get() === activity) {
                    state.dismissDialog()
                }
                if (state.resumedActivity?.get() === activity) {
                    state.resumedActivity = null
                }
            }
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                if (state.dialogActivity?.get() === activity) {
                    state.dismissDialog()
                }
                if (state.resumedActivity?.get() === activity) {
                    state.resumedActivity = null
                }
            }
        }
        state.lifecycleCallback = lifecycleCallback
        app.registerActivityLifecycleCallbacks(lifecycleCallback)

        initialActivity?.takeIf { !it.isFinishing && !it.isDestroyed }?.let { activity ->
            state.resumedActivity = WeakReference(activity)
            attachProgressDialog(state, activity)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                // Other DownloadManager downloads finish through the same broadcast; only this
                // update's id should proceed to the installer.
                val downloadId = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (!AppUpdatePolicy.isOwnDownload(state.id, downloadId)) return
                val (status, reason) = queryDownloadStatus(downloadManager, state.id)
                handleTerminalStatus(state, status, reason)
            }
        }
        state.receiver = receiver
        ContextCompat.registerReceiver(
            app,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED,
        )

        state.pollJob = MainScope().launch(Dispatchers.IO) {
            while (isActive && !state.finished.get()) {
                val query = DownloadManager.Query().setFilterById(state.id)
                var status = -1
                var reason = 0
                var downloaded = 0L
                var total = -1L
                try {
                    downloadManager.query(query)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                            val dlIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            if (statusIdx >= 0) status = cursor.getInt(statusIdx)
                            if (reasonIdx >= 0) reason = cursor.getInt(reasonIdx)
                            if (dlIdx >= 0) downloaded = cursor.getLong(dlIdx)
                            if (totalIdx >= 0) total = cursor.getLong(totalIdx)
                        }
                    }
                } catch (e: Exception) {
                    logError(e)
                }

                state.downloaded = downloaded
                state.total = total

                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL,
                    DownloadManager.STATUS_FAILED -> {
                        handleTerminalStatus(state, status, reason)
                        return@launch
                    }
                    else -> {
                        withContext(Dispatchers.Main) {
                            if (!state.finished.get() && activeDownload === state) {
                                state.progressUi?.update(downloaded, total)
                            }
                        }
                    }
                }
                delay(400L)
            }
        }
    }

    private fun queryDownloadStatus(downloadManager: DownloadManager, id: Long): Pair<Int, Int> {
        return try {
            downloadManager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                    val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_FAILED
                    val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
                    status to reason
                } else {
                    DownloadManager.STATUS_FAILED to 0
                }
            } ?: (DownloadManager.STATUS_FAILED to 0)
        } catch (e: Exception) {
            logError(e)
            DownloadManager.STATUS_FAILED to 0
        }
    }

    private fun installWithPermissionCheck(
        activityRef: WeakReference<Activity>,
        app: Application,
        uri: Uri,
    ) {
        val live = activityRef.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !(live?.packageManager ?: app.packageManager).canRequestPackageInstalls()

        if (!needsPermission) {
            openApk(live, app, uri)
            return
        }

        if (live == null) {
            toast("Allow \"Install unknown apps\" permission in Settings to install the update.")
            return
        }

        live.customAlertDialog().apply {
            setTitle("Permission required")
            setMessage("Allow \"Install unknown apps\" permission so Tsubaky can install this update.")
            setPosButton("Allow") {
                unregisterPermissionCallback(app)
                var leftForSettings = false
                val callback = object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
                    override fun onActivityStarted(activity: Activity) {}
                    override fun onActivityPaused(activity: Activity) {
                        if (activity === live) leftForSettings = true
                    }
                    override fun onActivityResumed(activity: Activity) {
                        if (!leftForSettings || activity.packageName != app.packageName) return
                        unregisterPermissionCallback(app)
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                            activity.packageManager.canRequestPackageInstalls()
                        ) {
                            openApk(activity, app, uri)
                        } else {
                            toast("Install permission was not granted.")
                        }
                    }
                    override fun onActivityStopped(activity: Activity) {}
                    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
                    override fun onActivityDestroyed(activity: Activity) {
                        if (activity === live && !leftForSettings) {
                            unregisterPermissionCallback(app)
                        }
                    }
                }
                permissionCallback = callback
                app.registerActivityLifecycleCallbacks(callback)

                try {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${live.packageName}"),
                    )
                    live.startActivity(settingsIntent)
                } catch (e: Exception) {
                    unregisterPermissionCallback(app)
                    logError(e)
                    toast("Could not open install permission settings: ${e.message ?: "Unknown error"}")
                }
            }
            setNegButton(live.getString(R.string.cancel))
            show()
        }
    }

    private fun openApk(activity: Activity?, app: Context, uri: Uri) {
        val launchContext = activity?.takeIf { !it.isFinishing && !it.isDestroyed } ?: app
        try {
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            launchContext.startActivity(installIntent)
        } catch (e: Exception) {
            logError(e)
            toast("Failed to open APK installer: ${e.message ?: "Unknown error"}")
        }
    }

    val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)

    @Serializable
    data class GithubResponse(
        @SerialName("html_url")
        val htmlUrl: String,
        @SerialName("tag_name")
        val tagName: String,
        val prerelease: Boolean,
        @SerialName("created_at")
        val createdAt: String,
        val body: String? = null,
        val assets: List<Asset>? = null
    ) {
        @Serializable
        data class Asset(
            @SerialName("browser_download_url")
            val browserDownloadURL: String
        )

        fun timeStamp(): Long {
            return dateFormat.parse(createdAt)!!.time
        }
    }
}