package ani.dantotsu.profile

import android.view.ViewGroup
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.PopupMenu
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ActivityProfileBinding
import ani.dantotsu.databinding.ItemProfileAppBarBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.media.user.ListActivity
import ani.dantotsu.openImage
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityFragment
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.navBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.statusBarOverArtwork
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ani.dantotsu.others.ExpressiveTabPill
import ani.dantotsu.others.TabScrollable
import kotlin.math.abs

/** The profile response the page was opened with, so a recreated activity does not fetch it again. */
class ProfileLoadModel : androidx.lifecycle.ViewModel() {
    var respond: Query.UserProfileResponse? = null
}

class ProfileActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {
    lateinit var binding: ActivityProfileBinding
    private lateinit var bindingProfileAppBar: ItemProfileAppBarBinding

    /** Set by the profile tab: its content fits under the expanded banner, so nothing should scroll. */
    var profilePageFits = false
        set(value) {
            field = value
            if (value && selectedPage == 0 && this::bindingProfileAppBar.isInitialized) {
                bindingProfileAppBar.profileAppBar.setExpanded(true, true)
            }
        }
    private var selectedPage = 0

    /** How far the banner collapses; the profile tab measures its fit against it. */
    fun bannerScrollRange(): Int =
        if (this::bindingProfileAppBar.isInitialized) bindingProfileAppBar.profileAppBar.totalScrollRange else 0
    private var selected: Int = 0
    lateinit var navBar: ExpressiveTabPill

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        statusBarOverArtwork(true)
        initActivity(this)
        if (savedInstanceState != null) {
            selected = savedInstanceState.getInt("selectedTab", 0)
        }
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val loadModel = viewModels<ProfileLoadModel>().value
        val context = this
        navBar = binding.profileNavBar
        navBar.setTabs(
            listOf(
                ExpressiveTabPill.TabSpec(R.drawable.ic_round_person_24, getString(R.string.profile)),
                ExpressiveTabPill.TabSpec(R.drawable.ic_round_filter_24, getString(R.string.feed)),
                ExpressiveTabPill.TabSpec(R.drawable.ic_stats_24, getString(R.string.stats)),
            ),
            initialIndex = selected,
        )
        navBar.visibility = View.GONE
        binding.profileNavBarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = navBarHeight
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                .takeIf { it > 0 } ?: navBarHeight
            binding.profileNavBarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = bottomInset
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        lifecycleScope.launch(Dispatchers.IO) {
            val userid = intent.getIntExtra("userId", -1)
            val username = intent.getStringExtra("username") ?: ""
            // kept across recreation (theme change, rotation): the profile is not fetched again
            val respond = loadModel.respond
                ?: (if (userid != -1) Anilist.query.getUserProfile(userid) else
                    Anilist.query.getUserProfile(username))
                    .also { loadModel.respond = it }
            val user = respond?.data?.user
            if (user == null) {
                toast(R.string.user_not_found)
                finish()
                return@launch
            }

            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                binding.profileViewPager.adapter =
                    ViewPagerAdapter(supportFragmentManager, lifecycle, user)
                binding.profileViewPager.setOffscreenPageLimit(2)
                binding.profileViewPager.setCurrentItem(selected, false)
                navBar.visibility = View.VISIBLE
                navBar.setSelectedIndex(selected, animate = false)
                // swiping between pages moves the tab bar with it
                binding.profileViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                    override fun onPageSelected(position: Int) {
                        selectedPage = position
                        if (position == 0 && profilePageFits && this@ProfileActivity::bindingProfileAppBar.isInitialized) {
                            bindingProfileAppBar.profileAppBar.setExpanded(true, true)
                        }
                        if (position == selected) return
                        selected = position
                        navBar.setSelectedIndex(position, animate = true)
                    }
                })
                navBar.onTabSelected = { newIndex ->
                    selected = newIndex
                    binding.profileViewPager.setCurrentItem(selected, true)
                    if (this@ProfileActivity::bindingProfileAppBar.isInitialized) {
                        bindingProfileAppBar.profileComposeButton.isVisible =
                            selected == 1 && Anilist.token != null
                    }
                }
                navBar.onTabReselected = { index ->
                    (supportFragmentManager.findFragmentByTag("f$index") as? TabScrollable)?.scrollToTop()
                    if (index == 0 && this@ProfileActivity::bindingProfileAppBar.isInitialized) {
                        bindingProfileAppBar.profileAppBar.setExpanded(true, true)
                    }
                }

                bindingProfileAppBar = ItemProfileAppBarBinding.bind(binding.root).apply {
                    binding.profileProgressBar.visibility = View.GONE
                    val showFollowControls = user.id != Anilist.userid && Anilist.userid != null
                    followButton.isGone = !showFollowControls
                    profileFollowsYouBadge.isVisible = showFollowControls && user.isFollower

                    fun renderFollowButton() {
                        val following = user.isFollowing
                        val requested = !following && user.isFollowRequested == true
                        val tonal = following || requested
                        followButton.text = getString(
                            when {
                                following && user.isFollower -> R.string.mutual
                                following -> R.string.following
                                requested -> R.string.profile_follow_requested
                                user.isFollower -> R.string.profile_follow_back
                                else -> R.string.follow
                            }
                        )
                        followButton.setIconResource(
                            if (tonal) R.drawable.ic_check else R.drawable.ic_add
                        )
                        val bgAttr = if (tonal) {
                            com.google.android.material.R.attr.colorSecondaryContainer
                        } else {
                            androidx.appcompat.R.attr.colorPrimary
                        }
                        val fgAttr = if (tonal) {
                            com.google.android.material.R.attr.colorOnSecondaryContainer
                        } else {
                            com.google.android.material.R.attr.colorOnPrimary
                        }
                        val bgColor = MaterialColors.getColor(followButton, bgAttr)
                        val fgColor = MaterialColors.getColor(followButton, fgAttr)
                        followButton.backgroundTintList = ColorStateList.valueOf(bgColor)
                        followButton.setTextColor(fgColor)
                        followButton.iconTint = ColorStateList.valueOf(fgColor)
                    }

                    if (showFollowControls) {
                        renderFollowButton()
                        followButton.setOnClickListener {
                            followButton.isEnabled = false
                            val cancellingRequest = !user.isFollowing && user.isFollowRequested == true
                            lifecycleScope.launch(Dispatchers.IO) {
                                if (cancellingRequest) {
                                    val ok = Anilist.mutation.cancelFollowRequest(user.id)
                                    withContext(Dispatchers.Main) {
                                        followButton.isEnabled = true
                                        if (ok) {
                                            snackString(R.string.success)
                                            user.isFollowRequested = false
                                            renderFollowButton()
                                        }
                                    }
                                } else {
                                    val res = Anilist.mutation.toggleFollow(user.id)
                                    withContext(Dispatchers.Main) {
                                        followButton.isEnabled = true
                                        if (res?.data?.toggleFollow != null) {
                                            snackString(R.string.success)
                                            user.isFollowing = res.data.toggleFollow.isFollowing
                                            user.isFollowRequested = res.data.toggleFollow.isFollowRequested
                                            renderFollowButton()
                                        }
                                    }
                                }
                            }
                        }
                    }

                    profileAppBar.visibility = View.VISIBLE
                    val writesWallMessage = user.id != Anilist.userid
                    val composeLabel = getString(
                        if (writesWallMessage) R.string.write_a_message else R.string.create_new_activity
                    )
                    profileComposeButton.setIconResource(
                        if (writesWallMessage) R.drawable.ic_round_mail_24 else R.drawable.ic_add
                    )
                    profileComposeButton.contentDescription = composeLabel
                    profileComposeButton.tooltipText = composeLabel
                    profileComposeButton.isVisible = selected == 1 && Anilist.token != null
                    profileComposeButton.setOnClickListener {
                        (supportFragmentManager.findFragmentByTag("f1") as? ActivityFragment)
                            ?.openCreateActivity()
                    }
                    profileMenuButton.setOnClickListener {
                        val popup = PopupMenu(context, profileMenuButton)
                        popup.menuInflater.inflate(R.menu.menu_profile, popup.menu)
                        popup.setOnMenuItemClickListener { item ->
                            when (item.itemId) {
                                R.id.action_view_on_anilist -> {
                                    openLinkInBrowser(getString(R.string.anilist_link, user.name))
                                    true
                                }

                                R.id.action_share_profile -> {
                                    val shareIntent = Intent(Intent.ACTION_SEND)
                                    shareIntent.type = "text/plain"
                                    shareIntent.putExtra(
                                        Intent.EXTRA_TEXT,
                                        getString(R.string.anilist_link, user.name)
                                    )
                                    startActivity(
                                        Intent.createChooser(
                                            shareIntent,
                                            getString(R.string.share_profile)
                                        )
                                    )
                                    true
                                }

                                R.id.action_copy_user_id -> {
                                    copyToClipboard(user.id.toString(), true)
                                    true
                                }

                                R.id.action_block_user -> {
                                    if (user.id == Anilist.userid) {
                                        snackString(R.string.cannot_block_yourself)
                                        return@setOnMenuItemClickListener true
                                    }
                                    customAlertDialog().apply {
                                        setTitle(R.string.warning)
                                        setMessage("Toggle block status for ${user.name}?")
                                        setPosButton(R.string.ok) {
                                            lifecycleScope.launch(Dispatchers.IO) {
                                                val success = Anilist.mutation.toggleBlock(user.id)
                                                withContext(Dispatchers.Main) {
                                                    snackString(
                                                        if (success) "Updated block status"
                                                        else "Failed to update block status"
                                                    )
                                                }
                                            }
                                        }
                                        setNegButton(R.string.cancel)
                                        show()
                                    }
                                    true
                                }

                                else -> false
                            }
                        }
                        popup.show()
                    }

                    profileUserAvatar.loadImage(user.avatar?.medium)
                    profileUserAvatar.openImage(
                        context.getString(R.string.avatar, user.name),
                        user.avatar?.large ?: user.avatar?.medium ?: ""
                    )
                    profileUserName.text = user.name
                    profileUserName.setOnClickListener {
                        copyToClipboard(profileUserName.text.toString(), true)
                    }

                    val animateBanner = PrefManager.getVal<Boolean>(PrefName.BannerAnimations)
                    profileBannerImage.isVisible = animateBanner
                    profileBannerImageNoKen.isVisible = !animateBanner
                    val activeBanner: ImageView =
                        if (animateBanner) profileBannerImage else profileBannerImageNoKen

                    blurImage(
                        activeBanner,
                        user.bannerImage ?: user.avatar?.medium
                    )
                    profileBannerImage.updateLayoutParams { height += statusBarHeight }
                    profileBannerImageNoKen.updateLayoutParams { height += statusBarHeight }
                    profileBannerGradient.updateLayoutParams { height += statusBarHeight }
                    profileTopBar.updatePadding(top = profileTopBar.paddingTop + statusBarHeight)
                    // collapsed, the header keeps a surface strip under the status bar so the
                    // pages' own sticky rows (stats filters) never slide under the clock
                    profileCollapsing.minimumHeight = statusBarHeight

                    activeBanner.openImage(
                        context.getString(R.string.banner, user.name),
                        user.bannerImage ?: user.avatar?.large ?: user.avatar?.medium ?: ""
                    )

                    mMaxScrollSize = profileAppBar.totalScrollRange
                    profileAppBar.addOnOffsetChangedListener(context)
                    // a short profile (no favourites, no bio) has nothing below the banner: the banner
                    // itself must not drag-collapse there either
                    val appBarParams = profileAppBar.layoutParams as androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams
                    appBarParams.behavior = ((appBarParams.behavior as? AppBarLayout.Behavior) ?: AppBarLayout.Behavior()).apply {
                        setDragCallback(object : AppBarLayout.Behavior.DragCallback() {
                            override fun canDrag(appBarLayout: AppBarLayout) = !(selectedPage == 0 && profilePageFits)
                        })
                    }

                    profileFollowerCount.text =
                        ChartBuilder.formatInt(respond.data.followerPage?.pageInfo?.total ?: 0)
                    profileFollowerCountContainer.setOnClickListener {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java)
                                .putExtra("title", getString(R.string.followers))
                                .putExtra("userId", user.id),
                            null
                        )
                    }
                    profileFollowingCount.text =
                        ChartBuilder.formatInt(respond.data.followingPage?.pageInfo?.total ?: 0)
                    profileFollowingCountContainer.setOnClickListener {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java)
                                .putExtra("title", getString(R.string.following))
                                .putExtra("userId", user.id),
                            null
                        )
                    }

                    profileAnimeCount.text = ChartBuilder.formatInt(user.statistics.anime.count)
                    profileAnimeCountContainer.setOnClickListener {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ListActivity::class.java)
                                .putExtra("anime", true)
                                .putExtra("userId", user.id)
                                .putExtra("username", user.name),
                            null
                        )
                    }

                    val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
                    profileMangaCountContainer.isVisible = !mangaDisabled
                    profileMangaCount.isVisible = !mangaDisabled
                    if (!mangaDisabled) {
                        profileMangaCount.text = ChartBuilder.formatInt(user.statistics.manga.count)
                        profileMangaCountContainer.setOnClickListener {
                            ContextCompat.startActivity(
                                context,
                                Intent(context, ListActivity::class.java)
                                    .putExtra("anime", false)
                                    .putExtra("userId", user.id)
                                    .putExtra("username", user.name),
                                null
                            )
                        }
                    }

                    profileCloseButton.setOnClickListener {
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        }
    }

    fun openStatsTab() {
        selected = 2
        binding.profileViewPager.setCurrentItem(2, true)
        if (this::navBar.isInitialized) {
            navBar.selectTabAt(2)
        }
    }

    private var isCollapsed = false
    private val collapseThresholdPercent = 70
    private var mMaxScrollSize = 0

    override fun onOffsetChanged(appBar: AppBarLayout, verticalOffset: Int) {
        mMaxScrollSize = appBar.totalScrollRange
        if (mMaxScrollSize == 0) return
        val percentage = abs(verticalOffset) * 100 / mMaxScrollSize

        with(bindingProfileAppBar) {
            if (percentage >= collapseThresholdPercent && !isCollapsed) {
                isCollapsed = true
                statusBarOverArtwork(false)
                profileBannerImage.pause()
            } else if (percentage < collapseThresholdPercent && isCollapsed) {
                isCollapsed = false
                statusBarOverArtwork(true)
                if (PrefManager.getVal(PrefName.BannerAnimations)) {
                    profileBannerImage.resume()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("selectedTab", selected)
    }

    override fun onResume() {
        if (this::navBar.isInitialized) {
            navBar.selectTabAt(selected)
        }
        super.onResume()
    }

    private class ViewPagerAdapter(
        fragmentManager: FragmentManager,
        lifecycle: Lifecycle,
        private val user: Query.UserProfile
    ) : FragmentStateAdapter(fragmentManager, lifecycle) {

        override fun getItemCount(): Int = 3
        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> ProfileFragment.newInstance(user)
            1 -> ActivityFragment.newInstance(ActivityType.OTHER_USER, user.id, userName = user.name)
            2 -> StatsFragment.newInstance(user)
            else -> ProfileFragment.newInstance(user)
        }
    }
}
