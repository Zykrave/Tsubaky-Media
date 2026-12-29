package ani.dantotsu.media.anime.player

import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.updateProgress
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.widgets.continue_widget.ContinueWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

class PlayerProgressManager(
    private val activity: AppCompatActivity,
    private val model: MediaDetailsViewModel,
    private val getProgress: () -> EpisodePlaybackProgress?
) {

    private val handler = Handler(Looper.getMainLooper())
    private var preloading = false
    private var preloadJob: Job? = null
    private var lastSubscriptionPromptEpisode: String? = null
    private var isTrackingProgress = false
    private var isProgressSavedForCurrentEpisode = false

    private val progressRunnable = object : Runnable {
        override fun run() {
            checkAndPreloadProgress()
            if (isTrackingProgress) {
                handler.postDelayed(this, 2500)
            }
        }
    }

    var episodeLength: Float = 0f
    var currentEpisodeIndex: Int = 0
    var episodeArr: List<String> = emptyList()
    var episodes: MutableMap<String, Episode> = mutableMapOf()
    var episodeTitleArr: ArrayList<String> = arrayListOf()
    var media: Media? = null

    fun startTracking() {
        isTrackingProgress = true
        preloading = false
        isProgressSavedForCurrentEpisode = false
        handler.removeCallbacks(progressRunnable)
        handler.post(progressRunnable)
    }

    fun resetForNewEpisode() {
        stopTracking()
        preloadJob?.cancel()
        preloadJob = null
        episodeLength = 0f
        preloading = false
        isProgressSavedForCurrentEpisode = false
    }

    fun stopTracking() {
        isTrackingProgress = false
        handler.removeCallbacks(progressRunnable)
    }

    fun updateWidgetState(isExiting: Boolean) {
        val m = media ?: return
        // M7A G2: unlinked playback never touches continue-watching.
        if (m.isUnlinkedPlayback()) return
        val currentEpTitle = episodeTitleArr.getOrNull(currentEpisodeIndex)
        ContinueWidget.updatePlaybackState(
            activity,
            m.userPreferredName,
            m.cover,
            currentEpTitle,
            isExiting = isExiting,
            mediaId = m.id
        )
    }

    private fun checkAndPreloadProgress() {
        val progress = getProgress() ?: return
        val m = media ?: return
        if (progress.durationMs <= 0L) return

        val duration = if (episodeLength > 0f) episodeLength else progress.durationMs.toFloat()
        if (duration <= 0f) return

        val watchRatio = progress.positionMs.toFloat() / duration
        val watchPercentage = PrefManager.getVal<Float>(PrefName.WatchPercentage)

        if (watchRatio > watchPercentage) {
            if (!isProgressSavedForCurrentEpisode) {
                isProgressSavedForCurrentEpisode = true
                updateAniProgress()
            }
            if (!preloading) {
                preloading = true
                nextEpisode(false) { i ->
                    val nextKey = episodeArr.getOrNull(currentEpisodeIndex + i) ?: return@nextEpisode
                    val ep = episodes[nextKey] ?: return@nextEpisode
                    val selected = m.selected?.copy() ?: return@nextEpisode
                    preloadJob = activity.lifecycleScope.launch(Dispatchers.IO) {
                        if (selected.server != null) {
                            model.loadEpisodeSingleVideo(ep, selected, false)
                        } else {
                            model.loadEpisodeVideos(ep, selected.sourceIndex, false)
                        }
                    }
                }
            }
        }
    }

    fun updateAniProgress(forceComplete: Boolean = false) {
        val progress = getProgress() ?: return
        val m = media ?: return
        // M7A G2: unlinked synthetic entries never sync, prompt, or
        // subscribe — before any prefs/network touch. The choke-point
        // `updateProgress` guard below is the second lock on the same door.
        if (m.isUnlinkedPlayback()) return
        val incognito = PrefManager.getVal<Boolean>(PrefName.Incognito)
        val episodeEnd = progress.isComplete(PrefManager.getVal(PrefName.WatchPercentage), episodeLength, forceComplete)
        val episode0 = currentEpisodeIndex == 0 && PrefManager.getVal<Boolean>(PrefName.ChapterZeroPlayer)

        if (!incognito && (episodeEnd || episode0) &&
            (Anilist.token != null || Anilist.userid != null || PrefManager.getVal<Boolean>(PrefName.RescueMode))) {
            val saveProgress = if (PrefManager.getVal(PrefName.AskIndividualPlayer)) {
                PrefManager.getCustomVal("${m.id}_save_progress", true)
            } else true
            if (saveProgress &&
                (if (m.isAdult) PrefManager.getVal(PrefName.UpdateForHPlayer) else true)
            ) {
                val epNum = progress.episodeKey
                if (episode0 && !episodeEnd) {
                    updateProgress(m, "0")
                } else {
                    val offset = ani.dantotsu.media.MediaNameAdapter.computeEpisodeOffset(
                        m.anime?.episodes,
                        m.anime?.totalEpisodes
                    )
                    val rawNum = ani.dantotsu.media.MediaNameAdapter.findEpisodeNumber(epNum)?.toInt()
                        ?: epNum.toFloatOrNull()?.toInt()
                    val seasonalNum = if (rawNum != null && offset > 0) {
                        val shifted = (rawNum - offset).coerceAtLeast(1)
                        val total = m.anime?.totalEpisodes
                        if (total != null && total > 0) shifted.coerceAtMost(total) else shifted
                    } else {
                        rawNum
                    }
                    updateProgress(m, seasonalNum?.toString() ?: epNum)
                }
            }
        }
        maybeHandleSubscriptionAfterEpisodeCompletion(episodeEnd, incognito, progress.episodeKey)
    }

    private fun maybeHandleSubscriptionAfterEpisodeCompletion(episodeEnd: Boolean, incognito: Boolean, currentEpisode: String) {
        if (!episodeEnd || incognito) return
        if (activity.isFinishing || activity.isDestroyed ||
            !activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        ) return
        val m = media ?: return
        if (lastSubscriptionPromptEpisode == currentEpisode) return
        lastSubscriptionPromptEpisode = currentEpisode

        val subscriptionsEnabled = PrefManager.getVal<Boolean>(PrefName.SubscriptionPromptAtEnd)
        if (!subscriptionsEnabled) return

        val isCompleted = isAnimeCompleted(m, currentEpisode)
        val alreadySubscribed = SubscriptionHelper.getSubscriptions().containsKey(m.id)
        if (isCompleted) {
            if (alreadySubscribed) {
                SubscriptionHelper.saveSubscription(m, false)
                toast(activity.getString(R.string.unsubscribed_notification))
            }
            return
        }
        if (alreadySubscribed) return
        if (PrefManager.getCustomVal("${m.id}_subscription_declined", false)) return

        val caughtUp = episodeArr.getOrNull(currentEpisodeIndex + 1) == null
        if (!caughtUp) return

        activity.customAlertDialog().apply {
            setTitle(activity.getString(R.string.subscribe_prompt_title))
            setMessage(activity.getString(R.string.subscribe_prompt_anime_message, m.userPreferredName))
            setPosButton(R.string.yes) {
                SubscriptionHelper.saveSubscription(m, true)
                toast(activity.getString(R.string.subscribed_notification, activity.getString(R.string.anime)))
            }
            setNegButton(R.string.no) {
                PrefManager.setCustomVal("${m.id}_subscription_declined", true)
            }
            show()
        }
    }

    private fun isAnimeCompleted(m: Media, episodeKey: String): Boolean {
        if (m.status == "FINISHED") return true
        if (m.userStatus == "COMPLETED") return true
        val totalEpisodes = m.anime?.totalEpisodes ?: return false
        val currentEpisodeNumber = episodeKey.toFloatOrNull() ?: return false
        return currentEpisodeNumber >= totalEpisodes
    }

    fun nextEpisode(
        showToast: Boolean = true,
        runnable: (Int) -> Unit
    ) {
        var isFiller = true
        var i = 1
        while (isFiller) {
            if (episodeArr.size > currentEpisodeIndex + i) {
                isFiller = if (PrefManager.getVal(PrefName.AutoSkipFiller)) {
                    episodes[episodeArr[currentEpisodeIndex + i]]?.filler ?: false
                } else {
                    false
                }
                if (!isFiller) runnable.invoke(i)
                i++
            } else {
                if (showToast) {
                    toast(activity.getString(R.string.no_next_episode))
                }
                isFiller = false
            }
        }
    }
}
