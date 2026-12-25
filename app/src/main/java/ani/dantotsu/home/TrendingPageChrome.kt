package ani.dantotsu.home

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.LayoutAnimationController
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.MediaPageTransformer
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.LayoutTrendingBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.MediaListViewActivity
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.px
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.setSlideIn
import ani.dantotsu.setSlideUp
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import com.google.android.material.R as MaterialR

/**
 * Shared header, trending ViewPager2 auto-scroller, avatar/notification badge, and horizontal rail
 * helpers used by both [AnimePageAdapter] and [MangaPageAdapter].
 */
internal class TrendingPageChrome {

    private var trendingBinding: LayoutTrendingBinding? = null
    private var trendHandler: Handler? = null
    private var trendRun: Runnable? = null
    private var trendCallback: ViewPager2.OnPageChangeCallback? = null
    private var entranceAnimated = false

    fun bindHeader(
        root: View,
        searchType: String,
        pageType: SettingsDialogFragment.Companion.PageType,
        ready: Boolean,
    ): ViewPager2 {
        val tb = LayoutTrendingBinding.bind(root)
        trendingBinding = tb

        val surfaceHigh = root.context.getThemeColor(MaterialR.attr.colorSurfaceContainerHigh)
        val pillBg = (surfaceHigh and 0x00FFFFFF) or 0xE0000000.toInt()
        tb.searchBar.setCardBackgroundColor(pillBg)
        tb.userAvatarContainer.setCardBackgroundColor(pillBg)
        tb.titleContainer.updatePadding(top = statusBarHeight)

        val smallView: Boolean = PrefManager.getVal(PrefName.SmallView)
        if (smallView) {
            tb.trendingContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = (-108f).px
            }
        }
        tb.trendingProgressBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = statusBarHeight / 2
            bottomMargin = if (smallView) (108f).px / 2 else 0
        }

        updateAvatar(ready)
        updateNotificationCount()

        tb.searchBarText.text = root.context.getString(R.string.search)
        tb.searchBar.setOnClickListener {
            val context = root.context
            ContextCompat.startActivity(
                context,
                Intent(context, SearchActivity::class.java).putExtra("type", searchType),
                null,
            )
        }

        tb.userAvatar.setSafeOnClickListener {
            SettingsDialogFragment.newInstance(pageType)
                .show((it.context as AppCompatActivity).supportFragmentManager, "dialog")
        }
        tb.userAvatar.setOnLongClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
            if (!rescueMode) {
                ContextCompat.startActivity(
                    view.context,
                    Intent(view.context, ProfileActivity::class.java).putExtra("userId", Anilist.userid),
                    null,
                )
            } else {
                val malUsername = MAL.username
                if (!malUsername.isNullOrBlank()) {
                    openLinkInCustomTab("https://myanimelist.net/profile/$malUsername")
                } else {
                    ani.dantotsu.toast(view.context.getString(R.string.rescue_mode_active))
                }
            }
            false
        }

        return tb.trendingViewPager
    }

    fun updateTrending(adaptor: MediaAdaptor, vararg animatedContainers: ViewGroup) {
        val tb = trendingBinding ?: return
        tb.trendingProgressBar.visibility = View.GONE
        val shown = tb.trendingViewPager.adapter as? MediaAdaptor
        if (shown != null && shown.mediaList === adaptor.mediaList) return

        trendRun?.let { trendHandler?.removeCallbacks(it) }
        tb.trendingViewPager.adapter = adaptor
        tb.trendingViewPager.offscreenPageLimit = 3
        tb.trendingViewPager.getChildAt(0).overScrollMode = RecyclerView.OVER_SCROLL_NEVER
        tb.trendingViewPager.setPageTransformer(MediaPageTransformer())

        val handler = Handler(Looper.getMainLooper())
        val runnable = Runnable { tb.trendingViewPager.currentItem += 1 }
        trendHandler = handler
        trendRun = runnable

        trendCallback?.let { tb.trendingViewPager.unregisterOnPageChangeCallback(it) }
        trendCallback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                handler.removeCallbacks(runnable)
                if (PrefManager.getVal(PrefName.TrendingScroller)) {
                    handler.postDelayed(runnable, 4000)
                }
            }
        }.also { tb.trendingViewPager.registerOnPageChangeCallback(it) }
        tb.trendingViewPager.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                handler.removeCallbacks(runnable)
            }
        })

        tb.trendingViewPager.layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
        if (!entranceAnimated) {
            entranceAnimated = true
            animatedContainers.forEach { container ->
                container.layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
            }
        }
    }

    fun updateAvatar(ready: Boolean) {
        val tb = trendingBinding ?: return
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        val avatarUrl = if (rescueMode) MAL.avatar else Anilist.avatar
        if (avatarUrl != null && ready) {
            tb.userAvatar.scaleType = ImageView.ScaleType.FIT_CENTER
            tb.userAvatar.loadImage(avatarUrl)
            tb.userAvatar.imageTintList = null
            ani.dantotsu.bottomBarOrNull?.refreshAccount()
        }
    }

    fun updateNotificationCount() {
        val tb = trendingBinding ?: return
        val isRescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        tb.notificationCount.isVisible = !isRescueMode && Anilist.unreadNotificationCount > 0 &&
            PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
        tb.notificationCount.text = Anilist.unreadNotificationCount.toString()
    }

    companion object {
        fun showRailSkeletons(rails: List<Pair<RecyclerView, View>>) {
            rails.forEach { (rv, progress) ->
                rv.visibility = View.GONE
                progress.visibility = View.VISIBLE
            }
        }

        fun restoreLoadedRailSkeletons(rails: List<Pair<RecyclerView, View>>) {
            rails.forEach { (rv, progress) ->
                if (progress.visibility == View.VISIBLE && rv.adapter != null) {
                    progress.visibility = View.GONE
                    rv.visibility = View.VISIBLE
                }
            }
        }

        fun bindHorizontalRail(
            adaptor: MediaAdaptor,
            recyclerView: RecyclerView,
            progress: View,
            title: View,
            more: View,
            titleText: String,
            media: MutableList<Media>,
        ) {
            progress.visibility = View.GONE
            if (media.isEmpty()) {
                recyclerView.visibility = View.GONE
                title.visibility = View.GONE
                more.visibility = View.GONE
                return
            }
            // same list already shown: keep the adapter instead of replaying the animations
            val shown = recyclerView.adapter as? MediaAdaptor
            if (shown != null && shown.mediaList === adaptor.mediaList) {
                shown.dispatchDiffUpdates()
                recyclerView.visibility = View.VISIBLE
                title.visibility = View.VISIBLE
                more.visibility = View.VISIBLE
                return
            }
            recyclerView.adapter = adaptor
            recyclerView.layoutManager = LinearLayoutManager(
                recyclerView.context,
                LinearLayoutManager.HORIZONTAL,
                false,
            )
            more.setOnClickListener {
                MediaListViewActivity.passedMedia = media.toCollection(ArrayList())
                ContextCompat.startActivity(
                    it.context,
                    Intent(it.context, MediaListViewActivity::class.java).putExtra("title", titleText),
                    null,
                )
            }
            recyclerView.visibility = View.VISIBLE
            title.visibility = View.VISIBLE
            more.visibility = View.VISIBLE
            title.startAnimation(setSlideUp())
            more.startAnimation(setSlideUp())
            recyclerView.layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
        }
    }
}
