package ani.dantotsu.home.status

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.databinding.FragmentStatusBinding
import ani.dantotsu.home.status.listener.StoriesCallback
import ani.dantotsu.loadImage
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UsersDialogFragment
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.profile.activity.RepliesBottomDialog
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.AniMarkdown
import ani.dantotsu.util.AnilistLinkParser
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class Stories @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : ConstraintLayout(context, attrs, defStyleAttr), View.OnTouchListener {
    private lateinit var binding: FragmentStatusBinding
    private lateinit var activityList: List<Activity>
    private lateinit var storiesListener: StoriesCallback
    private var userClicked: Boolean = false
    private var storyIndex: Int = 1
    private var storyDuration: Int = 6
    private val timer: StoryTimer = StoryTimer(secondsToMillis(storyDuration))

    /** 1-based story on screen and the time left of it, to restore after a recreate. */
    val currentIndex: Int get() = storyIndex
    val timeLeft: Long get() = timer.timeLeft

    var onCloseRequested: (() -> Unit)? = null

    init {
        initLayout()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun initLayout() {
        val inflater: LayoutInflater = LayoutInflater.from(context)
        binding = FragmentStatusBinding.inflate(inflater, this, false)
        addView(binding.root)

        if (context is StoriesCallback) storiesListener = context as StoriesCallback

        binding.touchPanel.setOnTouchListener(this)
        binding.storyCloseButton.setOnClickListener {
            onCloseRequested?.invoke() ?: (context as? android.app.Activity)?.finish()
        }
    }

    fun applySystemInsets(topInset: Int, bottomInset: Int) {
        val density = resources.displayMetrics.density
        binding.storyTopContainer.updatePadding(top = topInset + (8 * density).roundToInt())
        binding.linearLayout.updatePadding(bottom = bottomInset + (12 * density).roundToInt())
        binding.textActivityContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = topInset + (88 * density).roundToInt()
            bottomMargin = bottomInset + (96 * density).roundToInt()
        }
    }

    fun setStoriesList(
        activityList: List<Activity>, startIndex: Int = 1, timeLeft: Long = 0
    ) {
        this.activityList = activityList
        this.storyIndex = startIndex
        addLoadingViews(activityList)
        if (timeLeft > 0) {
            // restored: wait for the host to resume it
            timer.start(timeLeft)
            timer.pause()
        }
    }

    private fun addLoadingViews(storiesList: List<Activity>) {
        binding.progressBarContainer.removeAllViews()
        val density = resources.displayMetrics.density
        val barHeight = (3 * density).roundToInt().coerceAtLeast(3)
        val gap = (3 * density).roundToInt()
        var idCounter = 1
        storiesList.forEach { _ ->
            val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
            progressBar.visibility = VISIBLE
            progressBar.id = idCounter
            progressBar.tag = "story${idCounter++}"
            progressBar.progressBackgroundTintList = ColorStateList.valueOf(0x59FFFFFF)
            progressBar.progressTintList = ColorStateList.valueOf(Color.WHITE)
            val params = LayoutParams(0, barHeight)
            params.marginEnd = gap
            params.marginStart = gap
            binding.progressBarContainer.addView(progressBar, params)
        }

        val constraintSet = ConstraintSet()
        constraintSet.clone(binding.progressBarContainer)

        var counter = storiesList.size
        storiesList.forEach { _ ->
            val progressBar = findViewWithTag<ProgressBar>("story${counter}")
            if (progressBar != null) {
                if (storiesList.size > 1) {
                    when (counter) {
                        storiesList.size -> {
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.END,
                                LayoutParams.PARENT_ID,
                                ConstraintSet.END
                            )
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.TOP,
                                LayoutParams.PARENT_ID,
                                ConstraintSet.TOP
                            )
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.START,
                                getId("story${counter - 1}"),
                                ConstraintSet.END
                            )
                        }

                        1 -> {
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.TOP,
                                LayoutParams.PARENT_ID,
                                ConstraintSet.TOP
                            )
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.START,
                                LayoutParams.PARENT_ID,
                                ConstraintSet.START
                            )
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.END,
                                getId("story${counter + 1}"),
                                ConstraintSet.START
                            )
                        }

                        else -> {
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.TOP,
                                LayoutParams.PARENT_ID,
                                ConstraintSet.TOP
                            )
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.START,
                                getId("story${counter - 1}"),
                                ConstraintSet.END
                            )
                            constraintSet.connect(
                                getId("story${counter}"),
                                ConstraintSet.END,
                                getId("story${counter + 1}"),
                                ConstraintSet.START
                            )
                        }
                    }
                } else {
                    constraintSet.connect(
                        getId("story${counter}"),
                        ConstraintSet.END,
                        LayoutParams.PARENT_ID,
                        ConstraintSet.END
                    )
                    constraintSet.connect(
                        getId("story${counter}"),
                        ConstraintSet.TOP,
                        LayoutParams.PARENT_ID,
                        ConstraintSet.TOP
                    )
                    constraintSet.connect(
                        getId("story${counter}"),
                        ConstraintSet.START,
                        LayoutParams.PARENT_ID,
                        ConstraintSet.START
                    )
                }
            }
            counter--
        }
        constraintSet.applyTo(binding.progressBarContainer)
        startShowContent()
    }

    private fun startShowContent() {
        showStory()
    }

    private fun showStory() {
        if (storyIndex > 1) {
            completeProgressBar(storyIndex - 1)
        }
        val progressBar = findViewWithTag<ProgressBar>("story${storyIndex}")
        binding.androidStoriesLoadingView.visibility = VISIBLE
        timer.setOnTimerCompletedListener {
            Logger.log("onAnimationEnd: $storyIndex")
            if (storyIndex - 1 <= activityList.size) {
                Logger.log("userNotClicked: $storyIndex")
                if (storyIndex < activityList.size) {
                    storyIndex += 1
                    showStory()
                } else {
                    binding.androidStoriesLoadingView.visibility = GONE
                    onStoriesCompleted()
                }
            } else {
                binding.androidStoriesLoadingView.visibility = GONE
                onStoriesCompleted()
            }
        }
        timer.setOnPercentTickListener {
            progressBar?.progress = it
        }
        loadStory(activityList[storyIndex - 1])
    }

    private fun getId(tag: String): Int {
        return findViewWithTag<ProgressBar>(tag).id
    }

    private fun secondsToMillis(seconds: Int): Long {
        return seconds.toLong() * 1000L
    }

    private fun resetProgressBar(storyIndex: Int) {
        for (i in storyIndex until activityList.size + 1) {
            findViewWithTag<ProgressBar>("story${i}")?.progress = 0
        }
    }

    private fun completeProgressBar(storyIndex: Int) {
        for (i in 1 until storyIndex + 1) {
            findViewWithTag<ProgressBar>("story${i}")?.progress = 100
        }
    }

    private fun rightPanelTouch() {
        Logger.log("rightPanelTouch: $storyIndex")
        if (storyIndex == activityList.size) {
            completeProgressBar(storyIndex)
            onStoriesCompleted()
            return
        }
        userClicked = true
        timer.cancel()
        if (storyIndex <= activityList.size) storyIndex += 1
        showStory()
    }

    private fun leftPanelTouch() {
        Logger.log("leftPanelTouch: $storyIndex")
        if (storyIndex == 1) {
            onStoriesPrevious()
            return
        }
        userClicked = true
        timer.cancel()
        resetProgressBar(storyIndex)
        if (storyIndex > 1) storyIndex -= 1
        showStory()
    }

    private fun onStoriesCompleted() {
        Logger.log("onStoriesCompleted")
        if (::storiesListener.isInitialized) {
            storyIndex = 1
            storiesListener.onStoriesEnd()
            resetProgressBar(storyIndex)
        }
    }

    private fun onStoriesPrevious() {
        if (::storiesListener.isInitialized) {
            storyIndex = 1
            storiesListener.onStoriesStart()
            resetProgressBar(storyIndex)
        }
    }

    fun pause() {
        timer.pause()
    }

    fun resume() {
        timer.resume()
    }

    private fun resumeIfFocused(hostActivity: FragmentActivity) {
        hostActivity.window?.decorView?.post {
            if (!hostActivity.isFinishing && !hostActivity.isDestroyed && hostActivity.hasWindowFocus()) {
                resume()
            }
        }
    }

    private fun renderLikeState(story: Activity) {
        val liked = story.isLiked == true
        binding.activityLike.setImageResource(
            if (liked) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_border_24
        )
        binding.activityLike.setColorFilter(
            if (liked) ContextCompat.getColor(context, R.color.yt_red) else Color.WHITE
        )
        binding.activityLikeCount.text = (story.likeCount ?: 0).toString()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun loadStory(story: Activity) {
        binding.linkPreviewContainer.removeAllViews()
        binding.linkPreviewContainer.visibility = GONE

        val key = "activities"
        // Upstream 5ffa682b: harmonized string set (see PrefManager sanitize).
        val set = PrefManager.getCustomVal<Set<String>>(key, emptySet())
            .mapNotNull { it.toIntOrNull() }.toSet().plus(story.id)
        val newList = set.sorted().takeLast(200).map { it.toString() }.toSet()
        PrefManager.setCustomVal(key, newList)

        val avatarUrl = story.user?.avatar?.large ?: story.user?.avatar?.medium
        if (avatarUrl != null) {
            binding.statusUserAvatar.loadImage(avatarUrl)
        } else {
            binding.statusUserAvatar.setImageResource(R.drawable.ic_round_person_24)
        }
        binding.statusUserName.text = story.user?.name
        binding.statusUserTime.text = ActivityItemBuilder.getDateTime(story.createdAt)
        binding.statusUserTapArea.setOnClickListener {
            context.startActivity(
                Intent(context, ProfileActivity::class.java).apply {
                    putExtra("userId", story.userId)
                }
            )
        }

        binding.textActivity.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_UP && !isLongPress && hasClickableSpanAt(v, event)) {
                v.onTouchEvent(event)
                resume()
                true
            } else {
                onTouchView(v, event, true)
                v.onTouchEvent(event)
            }
        }
        binding.textActivityContainer.setOnTouchListener { v, event ->
            onTouchView(v, event, true)
            v.onTouchEvent(event)
        }

        val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
        fun visible(isList: Boolean) {
            binding.textActivityContainer.isVisible = !isList
            binding.itemCompactCard.isVisible = isList
            binding.coverImage.isVisible = isList
            binding.storyScrim.isVisible = isList
            binding.infoText.visibility = if (isList) VISIBLE else INVISIBLE
            binding.infoText.text = ""
            binding.contentImageViewKen.isVisible = isList && bannerAnimations
            binding.contentImageView.isVisible = isList && !bannerAnimations
        }

        when (story.typename) {
            "ListActivity" -> {
                visible(true)
                val isPlanning = story.status?.contains("plans", ignoreCase = true) == true
                val effectiveProgress = story.progress?.trim()?.takeUnless {
                    it.isEmpty() || (isPlanning && it == "0")
                }
                val text = "${
                    story.status?.replaceFirstChar {
                        if (it.isLowerCase()) {
                            it.titlecase(Locale.ROOT)
                        } else {
                            it.toString()
                        }
                    }
                } ${effectiveProgress ?: story.media?.title?.userPreferred} " +
                    if (
                        story.status?.contains("completed") == false &&
                        !story.status.contains("plans") &&
                        !story.status.contains("repeating") &&
                        !story.status.contains("paused") &&
                        !story.status.contains("dropped")
                    ) {
                        "of ${story.media?.title?.userPreferred}"
                    } else {
                        ""
                    }
                binding.infoText.text = text.trim()
                blurImage(
                    if (bannerAnimations) binding.contentImageViewKen else binding.contentImageView,
                    story.media?.bannerImage ?: story.media?.coverImage?.extraLarge
                )
                binding.coverImage.loadImage(story.media?.coverImage?.extraLarge)
                binding.coverImage.setOnClickListener {
                    val intent = Intent(context, MediaDetailsActivity::class.java).putExtra(
                        "mediaId",
                        story.media?.id
                    )
                    val host = it.context as? FragmentActivity
                    val transitionName = ViewCompat.getTransitionName(binding.coverImage)
                    val options = if (host != null && transitionName != null) {
                        ActivityOptionsCompat.makeSceneTransitionAnimation(host, binding.coverImage, transitionName).toBundle()
                    } else null
                    context.startActivity(intent, options)
                }
            }

            "TextActivity" -> {
                visible(false)
                if (!(context as android.app.Activity).isDestroyed) {
                    val originalText = story.text ?: ""
                    val anilistLinks = AnilistLinkParser.extractAnilistLinks(originalText)
                    val htmlText = AniMarkdown.getBasicAniHTML(originalText)
                    val cleanedHtml = AnilistLinkParser.removeAnilistUrlsFromHtml(htmlText)
                    val markwon = buildMarkwon(context, false, anilist = true)
                    binding.textActivity.movementMethod = android.text.method.LinkMovementMethod.getInstance()
                    markwon.setMarkdown(binding.textActivity, cleanedHtml)
                    addLinkPreviews(anilistLinks, originalText)
                }
            }

            "MessageActivity" -> {
                visible(false)
                if (!(context as android.app.Activity).isDestroyed) {
                    val originalMessage = story.message ?: ""
                    val anilistLinks = AnilistLinkParser.extractAnilistLinks(originalMessage)
                    val htmlMessage = AniMarkdown.getBasicAniHTML(originalMessage)
                    val cleanedHtml = AnilistLinkParser.removeAnilistUrlsFromHtml(htmlMessage)
                    val markwon = buildMarkwon(context, false, anilist = true)
                    binding.textActivity.movementMethod = android.text.method.LinkMovementMethod.getInstance()
                    markwon.setMarkdown(binding.textActivity, cleanedHtml)
                    addLinkPreviews(anilistLinks, originalMessage)
                }
            }
        }

        val userList = arrayListOf<User>()
        story.likes?.forEach { i ->
            userList.add(
                User(
                    i.id,
                    i.name.toString(),
                    i.avatar?.medium,
                    i.bannerImage,
                    isFollowing = i.isFollowing,
                    isFollower = i.isFollower
                )
            )
        }
        binding.replyCount.text = story.replyCount.toString()
        binding.activityReplies.setColorFilter(Color.WHITE)
        binding.activityRepliesContainer.setOnClickListener {
            val hostActivity = it.context as? FragmentActivity ?: return@setOnClickListener
            pause()
            RepliesBottomDialog.newInstance(story.id).apply {
                onDialogClosed = { resumeIfFocused(hostActivity) }
            }.show(hostActivity.supportFragmentManager, "replies")
        }

        renderLikeState(story)
        binding.activityLikeContainer.setOnClickListener { like() }
        binding.activityLikeContainer.setOnLongClickListener {
            val hostActivity = it.context as? FragmentActivity ?: return@setOnLongClickListener true
            pause()
            fun openLikesSheet(list: ArrayList<User>) {
                UsersDialogFragment().apply {
                    userList(list)
                    onDialogClosed = { resumeIfFocused(hostActivity) }
                    show(hostActivity.supportFragmentManager, "dialog")
                }
            }
            if (userList.isNotEmpty()) {
                openLikesSheet(userList)
            } else if ((story.likeCount ?: 0) > 0) {
                val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
                scope.launch {
                    val feed = Anilist.query.getFeed(userId = null, page = 1, activityId = story.id)
                    val fetchedStory = feed?.data?.page?.activities?.firstOrNull()
                    val fetchedLikes = fetchedStory?.likes
                    withContext(Dispatchers.Main) {
                        if (!hostActivity.isFinishing && !hostActivity.isDestroyed) {
                            val fetchedUserList = arrayListOf<User>()
                            fetchedLikes?.forEach { i ->
                                fetchedUserList.add(
                                    User(
                                        i.id,
                                        i.name.toString(),
                                        i.avatar?.medium,
                                        i.bannerImage,
                                        isFollowing = i.isFollowing,
                                        isFollower = i.isFollower
                                    )
                                )
                            }
                            if (fetchedUserList.isNotEmpty()) {
                                story.likes = fetchedLikes
                                userList.clear()
                                userList.addAll(fetchedUserList)
                            }
                            openLikesSheet(if (fetchedUserList.isNotEmpty()) fetchedUserList else userList)
                        }
                    }
                }
            } else {
                openLikesSheet(userList)
            }
            true
        }
        binding.androidStoriesLoadingView.visibility = GONE
        timer.start()
    }

    fun like() {
        val story = activityList[storyIndex - 1]
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scope.launch {
            val res = Anilist.mutation.toggleLike(story.id, "ACTIVITY")
            withContext(Dispatchers.Main) {
                if (res != null) {
                    if (story.isLiked == true) {
                        story.likeCount = story.likeCount?.minus(1)
                    } else {
                        story.likeCount = story.likeCount?.plus(1)
                    }
                    story.isLiked = !(story.isLiked ?: false)
                    renderLikeState(story)
                } else {
                    snackString(R.string.activity_like_failed)
                }
            }
        }
    }

    private fun addLinkPreviews(links: List<AnilistLinkParser.AnilistLink>, originalText: String) {
        binding.linkPreviewContainer.removeAllViews()
        if (links.isEmpty()) {
            binding.linkPreviewContainer.visibility = GONE
            return
        }
        binding.linkPreviewContainer.visibility = VISIBLE
        val mediaIds = links.map { it.id }.distinct()
        val fragmentActivity = context as? FragmentActivity
        if (fragmentActivity != null && mediaIds.isNotEmpty()) {
            fragmentActivity.lifecycleScope.launch {
                val mediaList = withContext(Dispatchers.IO) {
                    Anilist.query.getMediaList(mediaIds)
                }
                val mediaMap = mediaList?.associateBy { it.id } ?: emptyMap()
                withContext(Dispatchers.Main) {
                    if (mediaMap.isNotEmpty() && !(context as android.app.Activity).isDestroyed) {
                        val titleMap = mediaMap.mapValues { (_, media) -> media.userPreferredName }
                        val htmlWithTitles = AnilistLinkParser.replaceAnilistUrlsInHtml(
                            AniMarkdown.getBasicAniHTML(originalText), titleMap
                        )
                        val markwon = buildMarkwon(context, false, anilist = true)
                        binding.textActivity.movementMethod = android.text.method.LinkMovementMethod.getInstance()
                        markwon.setMarkdown(binding.textActivity, htmlWithTitles)
                    }
                    links.forEach { link ->
                        val previewView = AnilistLinkPreviewView(context)
                        val media = mediaMap[link.id]
                        if (media != null) {
                            previewView.setMediaData(media)
                        } else {
                            previewView.visibility = GONE
                        }
                        binding.linkPreviewContainer.addView(previewView)
                    }
                }
            }
        }
    }

    private var startClickTime = 0L
    private var startX = 0f
    private var startY = 0f
    private var isLongPress = false
    private val swipeThreshold = 100

    private fun hasClickableSpanAt(view: View, event: MotionEvent): Boolean {
        val tv = view as? android.widget.TextView ?: return false
        val spanned = tv.text as? android.text.Spanned ?: return false
        val layout = tv.layout ?: return false
        val x = (event.x - tv.totalPaddingLeft + tv.scrollX).toInt()
        val y = (event.y - tv.totalPaddingTop + tv.scrollY).toInt()
        if (y < 0 || y > layout.height) return false
        val line = layout.getLineForVertical(y)
        if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return false
        val offset = layout.getOffsetForHorizontal(line, x.toFloat())
        return spanned.getSpans(offset, offset, android.text.style.ClickableSpan::class.java).isNotEmpty()
    }

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        onTouchView(view, event)
        return true
    }

    private fun onTouchView(view: View, event: MotionEvent, isText: Boolean = false) {
        val maxClickDuration = 200
        val screenWidth = view.width
        val leftHalf = screenWidth / 2
        val leftQuarter = screenWidth * 0.15
        val rightQuarter = screenWidth * 0.85
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                startClickTime = Calendar.getInstance().timeInMillis
                pause()
                isLongPress = false
            }

            MotionEvent.ACTION_MOVE -> {
                val deltaX = event.x - startX
                val deltaY = event.y - startY
                if (!isLongPress && (abs(deltaX) > swipeThreshold || abs(deltaY) > swipeThreshold)) {
                    isLongPress = true
                }
            }

            MotionEvent.ACTION_UP -> {
                val clickDuration = Calendar.getInstance().timeInMillis - startClickTime
                if (isText) {
                    if (clickDuration < maxClickDuration && !isLongPress) {
                        if (event.x < leftQuarter) {
                            leftPanelTouch()
                        } else if (event.x > rightQuarter) {
                            rightPanelTouch()
                        } else {
                            resume()
                        }
                    } else {
                        resume()
                    }
                } else {
                    if (clickDuration < maxClickDuration && !isLongPress) {
                        if (event.x < leftHalf) {
                            leftPanelTouch()
                        } else {
                            rightPanelTouch()
                        }
                    } else {
                        resume()
                    }
                }
                val deltaX = event.x - startX
                val deltaY = event.y - startY
                if (abs(deltaX) > swipeThreshold && !(abs(deltaY) > 10)) {
                    if (deltaX > 0) onStoriesPrevious()
                    else onStoriesCompleted()
                }
            }
        }
    }
}
