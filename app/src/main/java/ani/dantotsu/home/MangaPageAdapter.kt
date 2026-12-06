package ani.dantotsu.home

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LayoutAnimationController
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.MediaPageTransformer
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.ItemMangaPageBinding
import ani.dantotsu.databinding.LayoutTrendingBinding
import ani.dantotsu.getAppString
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.media.GenreActivity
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

class MangaPageAdapter : RecyclerView.Adapter<MangaPageAdapter.MangaPageViewHolder>() {
    val ready = MutableLiveData(false)
    lateinit var binding: ItemMangaPageBinding
    private lateinit var trendingBinding: LayoutTrendingBinding
    private var trendHandler: Handler? = null
    private lateinit var trendRun: Runnable
    private var trendCallback: ViewPager2.OnPageChangeCallback? = null
    var trendingViewPager: ViewPager2? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MangaPageViewHolder {
        val binding =
            ItemMangaPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MangaPageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MangaPageViewHolder, position: Int) {
        binding = holder.binding
        trendingBinding = LayoutTrendingBinding.bind(binding.root)
        trendingViewPager = trendingBinding.trendingViewPager

        val surfaceHigh = binding.root.context.getThemeColor(MaterialR.attr.colorSurfaceContainerHigh)
        val pillBg = (surfaceHigh and 0x00FFFFFF) or 0xE0000000.toInt()
        trendingBinding.searchBar.setCardBackgroundColor(pillBg)
        trendingBinding.userAvatarContainer.setCardBackgroundColor(pillBg)

        trendingBinding.titleContainer.updatePadding(top = statusBarHeight)

        val smallView: Boolean = PrefManager.getVal(PrefName.SmallView)
        if (smallView) trendingBinding.trendingContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = (-108f).px
        }
        trendingBinding.trendingProgressBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = statusBarHeight / 2
            bottomMargin = if (smallView) (108f).px / 2 else 0
        }

        updateAvatar()
        val isRescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        trendingBinding.notificationCount.isVisible = !isRescueMode && Anilist.unreadNotificationCount > 0
                && PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
        trendingBinding.notificationCount.text = Anilist.unreadNotificationCount.toString()
        trendingBinding.searchBarText.text = binding.root.context.getString(R.string.search)
        trendingBinding.searchBar.setOnClickListener {
            val context = binding.root.context
            // search opens straight away; its chips switch to manga, characters, staff, studios or users
            ContextCompat.startActivity(
                context,
                Intent(context, SearchActivity::class.java).putExtra("type", "MANGA"),
                null
            )
        }

        trendingBinding.userAvatar.setSafeOnClickListener {
            val dialogFragment =
                SettingsDialogFragment.newInstance(SettingsDialogFragment.Companion.PageType.MANGA)
            dialogFragment.show((it.context as AppCompatActivity).supportFragmentManager, "dialog")
        }
        trendingBinding.userAvatar.setOnLongClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
            if (!rescueMode) {
                ContextCompat.startActivity(
                    view.context,
                    Intent(view.context, ProfileActivity::class.java)
                        .putExtra("userId", Anilist.userid), null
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

        binding.mangaGenreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/manga/banner/105778-wk5qQ7zAaTGl.jpg")
        binding.mangaTopScoreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/manga/banner/30002-3TuoSMl20fUX.jpg")

        binding.mangaGenre.setOnClickListener {
            ContextCompat.startActivity(
                it.context,
                Intent(it.context, GenreActivity::class.java).putExtra("type", "MANGA"),
                null
            )
        }
        binding.mangaTopScore.setOnClickListener {
            ContextCompat.startActivity(
                it.context,
                Intent(it.context, SearchActivity::class.java)
                    .putExtra("type", "MANGA")
                    .putExtra("sortBy", Anilist.sortBy[0])
                    .putExtra("search", true),
                null
            )
        }

        val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        binding.mangaIncludeList.isVisible = if (rescueMode) MAL.token != null else Anilist.token != null

        binding.mangaIncludeList.isChecked = PrefManager.getVal(PrefName.PopularMangaList)

        binding.mangaIncludeList.setOnCheckedChangeListener { _, isChecked ->
            onIncludeListClick.invoke(isChecked)

            PrefManager.setVal(PrefName.PopularMangaList, isChecked)
        }
        if (ready.value == false)
            ready.postValue(true)
    }

    lateinit var onIncludeListClick: ((Boolean) -> Unit)

    override fun getItemCount(): Int = 1

    fun updateHeight() {
        trendingViewPager!!.updateLayoutParams { height += statusBarHeight }
    }

    fun showSkeletons() {
        if (!this::binding.isInitialized) return
        binding.apply {
            listOf(
                mangaTrendingMangaRecyclerView to mangaTrendingMangaProgressBar,
                mangaTrendingManhwaRecyclerView to mangaTrendingManhwaProgressBar,
                mangaNovelRecyclerView to mangaNovelProgressBar,
                mangaTopRatedRecyclerView to mangaTopRatedProgressBar,
                mangaMostFavRecyclerView to mangaMostFavProgressBar,
            ).forEach { (rv, progress) ->
                rv.visibility = View.GONE
                progress.visibility = View.VISIBLE
            }
        }
    }

    fun restoreLoadedSkeletons() {
        if (!this::binding.isInitialized) return
        binding.apply {
            listOf(
                mangaTrendingMangaRecyclerView to mangaTrendingMangaProgressBar,
                mangaTrendingManhwaRecyclerView to mangaTrendingManhwaProgressBar,
                mangaNovelRecyclerView to mangaNovelProgressBar,
                mangaTopRatedRecyclerView to mangaTopRatedProgressBar,
                mangaMostFavRecyclerView to mangaMostFavProgressBar,
            ).forEach { (rv, progress) ->
                if (progress.visibility == View.VISIBLE && rv.adapter != null) {
                    progress.visibility = View.GONE
                    rv.visibility = View.VISIBLE
                }
            }
        }
    }

    fun updateTrending(adaptor: MediaAdaptor) {
        trendingBinding.trendingProgressBar.visibility = View.GONE
        val shown = trendingBinding.trendingViewPager.adapter as? MediaAdaptor
        if (shown != null && shown.mediaList === adaptor.mediaList) return
        trendHandler?.removeCallbacks(trendRun)
        trendingBinding.trendingViewPager.adapter = adaptor
        trendingBinding.trendingViewPager.offscreenPageLimit = 3
        trendingBinding.trendingViewPager.getChildAt(0).overScrollMode =
            RecyclerView.OVER_SCROLL_NEVER
        trendingBinding.trendingViewPager.setPageTransformer(MediaPageTransformer())
        trendHandler = Handler(Looper.getMainLooper())
        trendRun = Runnable {
            trendingBinding.trendingViewPager.currentItem += 1
        }
        trendCallback?.let { trendingBinding.trendingViewPager.unregisterOnPageChangeCallback(it) }
        trendCallback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                trendHandler?.removeCallbacks(trendRun)
                if (PrefManager.getVal(PrefName.TrendingScroller))
                    trendHandler!!.postDelayed(trendRun, 4000)
            }
        }.also { trendingBinding.trendingViewPager.registerOnPageChangeCallback(it) }

        trendingBinding.trendingViewPager.layoutAnimation =
            LayoutAnimationController(setSlideIn(), 0.25f)
        binding.mangaListContainer.layoutAnimation =
            LayoutAnimationController(setSlideIn(), 0.25f)

    }

    fun updateTrendingManga(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaTrendingMangaRecyclerView,
                mangaTrendingMangaProgressBar,
                mangaTrendingManga,
                mangaTrendingMangaMore,
                getAppString(R.string.trending_manga),
                media
            )
        }
    }

    fun updateTrendingManhwa(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaTrendingManhwaRecyclerView,
                mangaTrendingManhwaProgressBar,
                mangaTrendingManhwa,
                mangaTrendingManhwaMore,
                getAppString(R.string.trending_manhwa),
                media
            )
        }
    }

    fun updateNovel(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaNovelRecyclerView,
                mangaNovelProgressBar,
                mangaNovel,
                mangaNovelMore,
                getAppString(R.string.trending_novel),
                media
            )
        }
    }

    fun updateTopRated(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaTopRatedRecyclerView,
                mangaTopRatedProgressBar,
                mangaTopRated,
                mangaTopRatedMore,
                getAppString(R.string.top_rated),
                media
            )
        }
    }

    fun updateMostFav(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaMostFavRecyclerView,
                mangaMostFavProgressBar,
                mangaMostFav,
                mangaMostFavMore,
                getAppString(R.string.most_favourite),
                media
            )
            mangaPopular.visibility = View.VISIBLE
            mangaPopular.startAnimation(setSlideUp())
        }
    }

    fun init(
        adaptor: MediaAdaptor,
        recyclerView: RecyclerView,
        progress: View,
        title: View,
        more: View,
        string: String,
        media: MutableList<Media>
    ) {
        progress.visibility = View.GONE
        // same list already shown: keep the adapter instead of replaying the animations
        val shown = recyclerView.adapter as? MediaAdaptor
        if (shown != null && shown.mediaList === adaptor.mediaList) {
            shown.notifyDataSetChanged()
            recyclerView.visibility = View.VISIBLE
            title.visibility = View.VISIBLE
            more.visibility = View.VISIBLE
            return
        }
        recyclerView.adapter = adaptor
        recyclerView.layoutManager =
            LinearLayoutManager(
                recyclerView.context,
                LinearLayoutManager.HORIZONTAL,
                false
            )
        more.setOnClickListener {
            MediaListViewActivity.passedMedia = media.toCollection(ArrayList())
            ContextCompat.startActivity(
                it.context, Intent(it.context, MediaListViewActivity::class.java)
                    .putExtra("title", string),
                null
            )
        }
        recyclerView.visibility = View.VISIBLE
        title.visibility = View.VISIBLE
        more.visibility = View.VISIBLE
        title.startAnimation(setSlideUp())
        more.startAnimation(setSlideUp())
        recyclerView.layoutAnimation =
            LayoutAnimationController(setSlideIn(), 0.25f)
    }

    fun updateAvatar() {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        val avatarUrl = if (rescueMode) MAL.avatar else Anilist.avatar
        if (avatarUrl != null && ready.value == true) {
            trendingBinding.userAvatar.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            trendingBinding.userAvatar.loadImage(avatarUrl)
            trendingBinding.userAvatar.imageTintList = null
            ani.dantotsu.bottomBarOrNull?.refreshAccount()
        }
    }

    fun updateNotificationCount() {
        if (this::binding.isInitialized) {
            val isRescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
            trendingBinding.notificationCount.isVisible = !isRescueMode && Anilist.unreadNotificationCount > 0
                    && PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
            trendingBinding.notificationCount.text = Anilist.unreadNotificationCount.toString()
        }
    }

    inner class MangaPageViewHolder(val binding: ItemMangaPageBinding) :
        RecyclerView.ViewHolder(binding.root)
}
