package ani.dantotsu.home.status

import android.os.Bundle
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.databinding.ActivityStatusBinding
import ani.dantotsu.home.status.listener.StoriesCallback
import ani.dantotsu.initActivity
import ani.dantotsu.profile.User
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.statusBarOverArtwork
import ani.dantotsu.util.Logger

class StatusActivity : AppCompatActivity(), StoriesCallback {
    private lateinit var activity: ArrayList<User>
    private lateinit var binding: ActivityStatusBinding
    private var position: Int = -1
    private lateinit var slideInLeft: Animation
    private lateinit var slideOutRight: Animation
    private lateinit var slideOutLeft: Animation
    private lateinit var slideInRight: Animation

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        statusBarOverArtwork(true, scrim = false)
        initActivity(this)
        binding = ActivityStatusBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            binding.stories.applySystemInsets(topInset, bottomInset)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.stories.onCloseRequested = { finish() }

        activity = user
        position = savedInstanceState?.getInt(STATE_POSITION) ?: intent.getIntExtra("position", -1)
        slideInLeft = AnimationUtils.loadAnimation(this, R.anim.slide_in_left)
        slideOutRight = AnimationUtils.loadAnimation(this, R.anim.slide_out_right)
        slideOutLeft = AnimationUtils.loadAnimation(this, R.anim.slide_out_left)
        slideInRight = AnimationUtils.loadAnimation(this, R.anim.slide_in_right)

        val key = "activities"
        // Upstream 5ffa682b: harmonized string set (see PrefManager sanitize).
        val watchedActivity = PrefManager.getCustomVal<Set<String>>(key, emptySet())
            .mapNotNull { it.toIntOrNull() }.toSet()
        val restored = activity.getOrNull(position)?.activity?.takeIf { it.isNotEmpty() }
        if (savedInstanceState != null && restored != null) {
            binding.stories.setStoriesList(
                activityList = restored,
                startIndex = savedInstanceState.getInt(STATE_STORY, 1).coerceIn(1, restored.size),
                timeLeft = savedInstanceState.getLong(STATE_TIME_LEFT).coerceAtLeast(1)
            )
        } else if (restored != null) {
            val startFrom = findFirstNonMatch(watchedActivity, restored)
            val startIndex = if (startFrom > 0) startFrom else 0
            binding.stories.setStoriesList(
                activityList = restored,
                startIndex = startIndex + 1
            )
        } else {
            Logger.log("index out of bounds for position $position of size ${activity.size}")
            finish()
        }
    }

    private fun findFirstNonMatch(watchedActivity: Set<Int>, activity: List<Activity>): Int {
        for (activityItem in activity) {
            if (activityItem.id !in watchedActivity) {
                return activity.indexOf(activityItem)
            }
        }
        return -1
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_POSITION, position)
        outState.putInt(STATE_STORY, binding.stories.currentIndex)
        outState.putLong(STATE_TIME_LEFT, binding.stories.timeLeft)
    }

    override fun onPause() {
        super.onPause()
        binding.stories.pause()
    }

    override fun onResume() {
        super.onResume()
        if (hasWindowFocus()) {
            binding.stories.resume()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            binding.stories.resume()
        } else {
            binding.stories.pause()
        }
    }

    override fun onStoriesEnd() {
        do {
            position += 1
        } while (position < activity.size && activity[position].activity.isEmpty())
        if (position < activity.size) {
            val nextStories = activity[position].activity
            val key = "activities"
            val watchedActivity = PrefManager.getCustomVal<Set<String>>(key, emptySet())
                .mapNotNull { it.toIntOrNull() }.toSet()
            val startFrom = findFirstNonMatch(watchedActivity, nextStories)
            val startIndex = if (startFrom > 0) startFrom else 0
            binding.stories.startAnimation(slideOutLeft)
            binding.stories.setStoriesList(nextStories, startIndex + 1)
            binding.stories.startAnimation(slideInRight)
        } else {
            finish()
        }
    }

    override fun onStoriesStart() {
        position -= 1
        if (position >= 0 && activity[position].activity.isNotEmpty()) {
            val key = "activities"
            val watchedActivity = PrefManager.getCustomVal<Set<String>>(key, emptySet())
                .mapNotNull { it.toIntOrNull() }.toSet()
            val startFrom = findFirstNonMatch(watchedActivity, activity[position].activity)
            val startIndex = if (startFrom > 0) startFrom else 0
            binding.stories.startAnimation(slideOutRight)
            binding.stories.setStoriesList(activity[position].activity, startIndex + 1)
            binding.stories.startAnimation(slideInLeft)
        } else {
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.stories.pause()
        val current = PrefManager.getVal<Boolean>(PrefName.RefreshStatus)
        PrefManager.setVal(PrefName.RefreshStatus, !current)
    }

    companion object {
        private const val STATE_POSITION = "storyPosition"
        private const val STATE_STORY = "storyIndex"
        private const val STATE_TIME_LEFT = "storyTimeLeft"
        var user: ArrayList<User> = arrayListOf()
    }
}
