package ani.dantotsu.media

import com.google.android.material.color.MaterialColors
import androidx.core.graphics.ColorUtils
import android.text.style.ForegroundColorSpan
import android.text.Spanned
import android.text.SpannableString
import android.content.res.ColorStateList
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.databinding.ItemMediaCompactBinding
import ani.dantotsu.databinding.ItemMediaLargeBinding
import ani.dantotsu.databinding.ItemMediaPageBinding
import ani.dantotsu.databinding.ItemMediaPageSmallBinding
import ani.dantotsu.loadImage
import ani.dantotsu.setAnimation
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.flaviofaria.kenburnsview.RandomTransitionGenerator
import java.io.Serializable


class MediaAdaptor(
    var type: Int,
    val mediaList: MutableList<Media>?,
    private val activity: FragmentActivity,
    private val matchParent: Boolean = false,
    private val viewPager: ViewPager2? = null,
    private val fav: Boolean = false,
    private val isOtherUser: Boolean = false,
    private val onPlayClick: ((Media) -> Unit)? = null,
    showPlayButton: Boolean = onPlayClick != null,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var showPlayButton: Boolean = showPlayButton && onPlayClick != null

    private fun loadCompactCover(imageView: ImageView, url: String?, sizePx: Int) {
        if (url.isNullOrEmpty()) {
            Glide.with(imageView).clear(imageView)
            imageView.setImageResource(R.drawable.skeleton_cover_placeholder)
            return
        }
        Glide.with(imageView)
            .load(url)
            .override(sizePx)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_RGB_565)
            .placeholder(R.drawable.skeleton_cover_placeholder)
            .dontAnimate()
            .into(imageView)
    }
    private var loadingPlayMediaId: Int? = null

    // enter animation plays once per item; notifyDataSetChanged / rebinds must not replay it
    private val animatedKeys = HashSet<Int>()

    private val preloadedCoverUrls = HashSet<String>()

    /** Async Glide lookahead preload for upcoming compact covers matching type 0 cache keys exactly. */
    fun preloadAhead(lastVisiblePosition: Int, count: Int = 10) {
        if (type != 0 || activity.isFinishing || activity.isDestroyed) return
        val list = mediaList ?: return
        if (list.isEmpty()) return
        val start = (lastVisiblePosition + 1).coerceAtLeast(0)
        val end = minOf(lastVisiblePosition + count, list.lastIndex)
        if (start > end) return
        val manager = Glide.with(activity)
        for (i in start..end) {
            val url = list[i].cover?.takeIf { it.isNotBlank() } ?: continue
            if (!preloadedCoverUrls.add(url)) continue
            manager.load(url)
                .override(compactCoverPx)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .format(DecodeFormat.PREFER_RGB_565)
                .preload()
        }
    }

    private val density by lazy { activity.resources.displayMetrics.density }
    private val compactCoverPx by lazy { (120 * density).toInt() }
    private val skeletonTextDrawable by lazy {
        ContextCompat.getDrawable(activity, R.drawable.skeleton_text_placeholder)
    }
    private val skeletonStatsDrawable by lazy {
        ContextCompat.getDrawable(activity, R.drawable.skeleton_stats_placeholder)
    }
    private val animeTypeDrawable by lazy {
        AppCompatResources.getDrawable(activity, R.drawable.ic_round_movie_filter_24)
    }
    private val mangaTypeDrawable by lazy {
        AppCompatResources.getDrawable(activity, R.drawable.ic_round_import_contacts_24)
    }

    private data class ItemSnapshot(
        val id: Int,
        val userProgress: Int?,
        val userScore: Int,
        val meanScore: Int?,
        val userStatus: String?,
        val total: Int?,
    )

    private var lastSnapshot: List<ItemSnapshot> = snapshotCurrentList()

    private fun snapshotCurrentList(): List<ItemSnapshot> =
        mediaList?.map { m ->
            ItemSnapshot(
                id = m.id,
                userProgress = m.userProgress,
                userScore = m.userScore,
                meanScore = m.meanScore,
                userStatus = m.userStatus,
                total = m.anime?.totalEpisodes ?: m.manga?.totalChapters,
            )
        }.orEmpty()

    /** Diffs the current [mediaList] against the last dispatched snapshot to avoid full redraws. */
    fun dispatchDiffUpdates() {
        val old = lastSnapshot
        val new = snapshotCurrentList()
        if (old == new) return
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = old.size
            override fun getNewListSize(): Int = new.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                old[oldItemPosition].id == new[newItemPosition].id
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                old[oldItemPosition] == new[newItemPosition]
        })
        lastSnapshot = new
        diff.dispatchUpdatesTo(this)
    }

    private fun ensureMarginLayoutParams(
        view: View,
        targetWidth: Int,
        targetHeight: Int,
        targetTopMargin: Int = 0,
        targetBottomMargin: Int = 0,
    ) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.width != targetWidth || lp.height != targetHeight ||
            lp.topMargin != targetTopMargin || lp.bottomMargin != targetBottomMargin
        ) {
            lp.width = targetWidth
            lp.height = targetHeight
            lp.topMargin = targetTopMargin
            lp.bottomMargin = targetBottomMargin
            view.layoutParams = lp
        }
    }

    private fun animateOnce(view: View, position: Int, media: Media?) {
        val key = if (media != null && media.id >= 0) media.id else -(position + 2)
        if (animatedKeys.add(key)) setAnimation(activity, view)
    }

    fun setShowPlayButton(enabled: Boolean) {
        val next = enabled && onPlayClick != null
        if (showPlayButton == next) return
        showPlayButton = next
        val count = mediaList?.size ?: 0
        if (count > 0) notifyItemRangeChanged(0, count, PAYLOAD_PLAY_STATE)
    }

    fun setLoadingPlayMediaId(mediaId: Int?) {
        val prev = loadingPlayMediaId
        if (prev == mediaId) return
        loadingPlayMediaId = mediaId
        val list = mediaList ?: return
        if (prev != null) {
            list.forEachIndexed { idx, item ->
                if (item.id == prev) notifyItemChanged(idx, PAYLOAD_PLAY_STATE)
            }
        }
        if (mediaId != null) {
            list.forEachIndexed { idx, item ->
                if (item.id == mediaId) notifyItemChanged(idx, PAYLOAD_PLAY_STATE)
            }
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (type == 0 && payloads.contains(PAYLOAD_PLAY_STATE)) {
            val media = mediaList?.getOrNull(position)
            if (media != null && holder is MediaViewHolder) {
                bindPlayButton(holder.binding, media)
                return
            }
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (type) {
            0 -> MediaViewHolder(
                ItemMediaCompactBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            1 -> MediaLargeViewHolder(
                ItemMediaLargeBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            2 -> MediaPageViewHolder(
                ItemMediaPageBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            3 -> MediaPageSmallViewHolder(
                ItemMediaPageSmallBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            else -> throw IllegalArgumentException()
        }

    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (type) {
            0 -> {
                val b = (holder as MediaViewHolder).binding
                val media = mediaList?.getOrNull(position)
                animateOnce(b.root, position, media)
                if (media != null) {
                    val titleWidthPx = (102 * density).toInt()
                    if (media.id < 0) {
                        ensureMarginLayoutParams(
                            b.itemCompactTitle,
                            targetWidth = titleWidthPx,
                            targetHeight = (12 * density).toInt(),
                            targetTopMargin = (4 * density).toInt(),
                            targetBottomMargin = (4 * density).toInt(),
                        )
                        b.itemCompactTitle.background = skeletonTextDrawable
                        b.itemCompactTitle.text = ""

                        ensureMarginLayoutParams(
                            b.itemCompactProgressContainer,
                            targetWidth = (54 * density).toInt(),
                            targetHeight = (8 * density).toInt(),
                            targetTopMargin = (2 * density).toInt(),
                        )
                        b.itemCompactProgressContainer.background = skeletonStatsDrawable
                        b.itemCompactUserProgress.text = ""
                        b.itemCompactTotal.text = ""
                        b.itemCompactScoreBG.isVisible = false
                        b.itemCompactOngoing.isVisible = false
                        b.itemCompactPlayContainer.isVisible = false
                        b.itemCompactPlayProgress.isVisible = false
                        b.itemCompactType.isVisible = false
                        b.itemCompactReason.isVisible = false
                        b.itemSubDubBadges.subDubBadgesRoot.isVisible = false
                        b.itemCompactImage.setImageResource(R.drawable.skeleton_cover_placeholder)
                    } else {
                        ensureMarginLayoutParams(
                            b.itemCompactTitle,
                            targetWidth = titleWidthPx,
                            targetHeight = ViewGroup.LayoutParams.WRAP_CONTENT,
                        )
                        b.itemCompactTitle.background = null

                        ensureMarginLayoutParams(
                            b.itemCompactProgressContainer,
                            targetWidth = ViewGroup.LayoutParams.MATCH_PARENT,
                            targetHeight = ViewGroup.LayoutParams.WRAP_CONTENT,
                        )
                        b.itemCompactProgressContainer.background = null
                        // nothing to show for an unscored title (unaired, too new): no "0.0" badge
                        b.itemCompactScoreBG.isVisible = media.userScore != 0 || (media.meanScore ?: 0) > 0
                        loadCompactCover(b.itemCompactImage, media.cover, compactCoverPx)
                        bindPlayButton(b, media)
                        b.itemCompactTitle.text = media.userPreferredName
                        val watchNextReason = media.watchNextReason?.takeIf { it.isNotBlank() }
                        b.itemCompactReason.isVisible = watchNextReason != null
                        if (watchNextReason != null) {
                            b.itemCompactReason.text = watchNextReason
                        }
                        ani.dantotsu.connections.anilist.bindScoreBadge(
                            b.itemCompactScoreBG,
                            b.itemCompactScore,
                            b.imageView2,
                            media.userScore,
                            media.meanScore,
                            startCorner = true,
                        )
                        b.itemCompactUserProgress.text = (media.userProgress ?: "~").toString()
                        if (media.relation != null) {
                            b.itemCompactRelation.text = relationLabel(media.relation!!)
                            b.itemCompactType.visibility = View.VISIBLE

                            // staff roles ("Painting Assistance (ep 3)") need two lines to be readable
                            b.itemCompactRelation.apply {
                                isSingleLine = false
                                maxLines = 2
                                ellipsize = TextUtils.TruncateAt.END
                                includeFontPadding = false
                                setLineSpacing(0f, 0.9f)
                            }
                        } else {
                            b.itemCompactType.visibility = View.GONE
                        }
                        
                        if (media.anime != null) {
                            if (media.relation != null) b.itemCompactTypeImage.setImageDrawable(animeTypeDrawable)
                        } else if (media.manga != null) {
                            if (media.relation != null) b.itemCompactTypeImage.setImageDrawable(mangaTypeDrawable)
                        }
                    }
                    bindCoverCount(b, media, fav)
                    ani.dantotsu.media.anime.SubDubAvailability.bind(b.itemSubDubBadges, media)
                }
            }

            1 -> {
                val b = (holder as MediaLargeViewHolder).binding
                val media = mediaList?.get(position)
                animateOnce(b.root, position, media)
                if (media != null) {
                    b.itemCompactImage.loadImage(media.cover, compactCoverPx, crossFade = false)
                    blurImage(b.itemCompactBanner, media.banner ?: media.cover)
                    b.itemCompactOngoing.isVisible =
                        media.status == b.root.context.getString(R.string.status_releasing)
                    b.itemCompactTitle.text = media.userPreferredName
                    b.itemCompactScoreBG.isVisible = media.userScore != 0 || (media.meanScore ?: 0) > 0
                    ani.dantotsu.connections.anilist.bindScoreBadge(
                        b.itemCompactScoreBG,
                        b.itemCompactScore,
                        b.imageView2,
                        media.userScore,
                        media.meanScore,
                    )
                    bindMediaCount(b.itemCompactTotal, b.itemTotal, media, compact = false)
                    ani.dantotsu.media.anime.SubDubAvailability.bind(b.itemSubDubBadges, media)
                    if (position == mediaList.size - 2 && viewPager != null) viewPager.post {
                        val start = mediaList.size
                        mediaList.addAll(mediaList)
                        val end = mediaList.size - start
                        notifyItemRangeInserted(start, end)
                    }
                }
            }

            2 -> {
                val b = (holder as MediaPageViewHolder).binding
                val media = mediaList?.get(position)
                if (media != null) {

                    val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
                    b.itemCompactImage.loadImage(media.cover, compactCoverPx, crossFade = false)
                    if (bannerAnimations)
                        b.itemCompactBanner.setTransitionGenerator(
                            RandomTransitionGenerator(
                                (10000 + 15000 * ((PrefManager.getVal(PrefName.AnimationSpeed)) as Float)).toLong(),
                                AccelerateDecelerateInterpolator()
                            )
                        )
                    blurImage(
                        if (bannerAnimations) b.itemCompactBanner else b.itemCompactBannerNoKen,
                        media.banner ?: media.cover
                    )
                    b.itemCompactOngoing.isVisible =
                        media.status == b.root.context.getString(R.string.status_releasing)
                    b.itemCompactTitle.text = media.userPreferredName
                    bindCarouselLogo(media, b.itemCompactTitle, b.itemCompactLogo)
                    b.itemCompactScoreBG.isVisible = media.userScore != 0 || (media.meanScore ?: 0) > 0
                    ani.dantotsu.connections.anilist.bindScoreBadge(
                        b.itemCompactScoreBG,
                        b.itemCompactScore,
                        b.imageView2,
                        media.userScore,
                        media.meanScore,
                    )
                    bindMediaCount(b.itemCompactTotal, b.itemTotal, media, compact = false)
                    ani.dantotsu.media.anime.SubDubAvailability.bind(b.itemSubDubBadges, media)
                    @SuppressLint("NotifyDataSetChanged")
                    if (position == mediaList.size - 2 && viewPager != null) viewPager.post {
                        val size = mediaList.size
                        mediaList.addAll(mediaList)
                        notifyItemRangeInserted(size, size)
                    }
                }
            }

            3 -> {
                val b = (holder as MediaPageSmallViewHolder).binding
                val media = mediaList?.get(position)
                if (media != null) {
                    val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
                    b.itemCompactImage.loadImage(media.cover, compactCoverPx, crossFade = false)
                    if (bannerAnimations)
                        b.itemCompactBanner.setTransitionGenerator(
                            RandomTransitionGenerator(
                                (10000 + 15000 * ((PrefManager.getVal(PrefName.AnimationSpeed) as Float))).toLong(),
                                AccelerateDecelerateInterpolator()
                            )
                        )
                    blurImage(
                        if (bannerAnimations) b.itemCompactBanner else b.itemCompactBannerNoKen,
                        media.banner ?: media.cover
                    )
                    b.itemCompactOngoing.isVisible =
                        media.status == b.root.context.getString(R.string.status_releasing)
                    b.itemCompactTitle.text = media.userPreferredName
                    bindCarouselLogo(
                        media,
                        b.itemCompactTitle,
                        b.itemCompactLogo,
                        b.itemCompactSynopsis,
                        b.itemCompactLogoContainer
                    )
                    b.itemCompactScoreBG.isVisible = media.userScore != 0 || (media.meanScore ?: 0) > 0
                    ani.dantotsu.connections.anilist.bindScoreBadge(
                        b.itemCompactScoreBG,
                        b.itemCompactScore,
                        b.imageView2,
                        media.userScore,
                        media.meanScore,
                    )
                    // Spoiler-safe: genres win; tag fallback excludes
                    // AniList media-spoiler tags (M1 HOLD Blocker 1).
                    b.itemCompactGenres.text = compactCardGenreLine(
                        media.genres,
                        media.tags,
                        media.tagsIsSpoiler
                    )
                    b.itemCompactStatus.text = media.status ?: ""
                    bindMediaCount(b.itemCompactTotal, b.itemTotal, media, compact = true)
                    ani.dantotsu.media.anime.SubDubAvailability.bind(b.itemSubDubBadges, media)
                    @SuppressLint("NotifyDataSetChanged")
                    if (position == mediaList.size - 2 && viewPager != null) viewPager.post {
                        val size = mediaList.size
                        mediaList.addAll(mediaList)
                        notifyItemRangeInserted(size, size)
                    }
                }
            }
        }
    }

    private fun bindCarouselLogo(
        media: Media,
        titleView: android.widget.TextView,
        logoView: ImageView,
        synopsisView: android.widget.TextView? = null,
        logoContainer: View? = null
    ) {
        fun bindSynopsis() {
            if (synopsisView == null) return
            val oldListener = synopsisView.getTag(R.id.itemCompactSynopsis) as? View.OnLayoutChangeListener
            if (oldListener != null) {
                synopsisView.removeOnLayoutChangeListener(oldListener)
                synopsisView.setTag(R.id.itemCompactSynopsis, null)
            }
            val cleanDesc = media.description?.let { sanitizeDescription(it) }
            if (cleanDesc.isNullOrBlank()) {
                synopsisView.visibility = View.GONE
                return
            }
            synopsisView.text = cleanDesc
            synopsisView.visibility = View.VISIBLE
            val newListener = View.OnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
                val availableHeight = (bottom - top) - v.paddingTop - v.paddingBottom
                val lh = synopsisView.lineHeight
                if (lh > 0) {
                    val maxL = (availableHeight / lh).coerceIn(1, 3)
                    if (synopsisView.maxLines != maxL) {
                        synopsisView.maxLines = maxL
                    }
                    synopsisView.alpha = 0.72f
                } else {
                    synopsisView.alpha = 0f
                }
                v.post {
                    if (!synopsisView.text.endsWith("...")) {
                        val layout = synopsisView.layout ?: return@post
                        val lineCount = layout.lineCount
                        if (lineCount > 0) {
                            val lastLine = (lineCount - 1).coerceAtMost(synopsisView.maxLines - 1)
                            val lineEnd = layout.getLineEnd(lastLine)
                            if (lineEnd in 1 until cleanDesc.length) {
                                val ellipsisCount = layout.getEllipsisCount(lastLine)
                                if (ellipsisCount == 0) {
                                    val currentText = synopsisView.text.toString()
                                    val visible = if (lineEnd <= currentText.length) currentText.substring(0, lineEnd).trimEnd() else currentText.trimEnd()
                                    val lastSpace = visible.lastIndexOf(' ')
                                    val truncated = if (lastSpace > visible.length - 12 && lastSpace > 0) {
                                        visible.substring(0, lastSpace).trimEnd() + "..."
                                    } else if (visible.length > 3) {
                                        visible.dropLast(3).trimEnd() + "..."
                                    } else {
                                        visible + "..."
                                    }
                                    synopsisView.text = truncated
                                }
                            }
                        }
                    }
                }
            }
            synopsisView.setTag(R.id.itemCompactSynopsis, newListener)
            synopsisView.addOnLayoutChangeListener(newListener)
        }

        val clearLogoEnabled: Boolean = PrefManager.getVal(PrefName.CarouselClearLogo)
        if (!clearLogoEnabled) {
            logoContainer?.visibility = View.VISIBLE
            titleView.visibility = View.VISIBLE
            logoView.visibility = View.GONE
            bindSynopsis()
            return
        }

        val currentId = media.id
        logoView.tag = currentId

        fun showLogoNow(url: String) {
            logoView.loadImage(
                ani.dantotsu.FileUrl(url),
                width = (320 * density).toInt(),
                height = (105 * density).toInt(),
            )
            logoView.visibility = View.VISIBLE
            logoContainer?.visibility = View.VISIBLE
            titleView.visibility = View.GONE
            bindSynopsis()
        }

        fun showTitle() {
            logoContainer?.visibility = View.VISIBLE
            titleView.visibility = View.VISIBLE
            logoView.visibility = View.GONE
            bindSynopsis()
        }

        // Logo sites sometimes return artwork that is not a title logo (a full scene image,
        // opaque and square). Check the image before using it; the text title stays otherwise.
        fun showLogo(url: String) {
            when (CarouselLogoResolver.checked(url)) {
                true -> { showLogoNow(url); return }
                false -> { showTitle(); return }
                null -> showTitle()
            }
            com.bumptech.glide.Glide.with(logoView.context).asBitmap()
                .load(com.bumptech.glide.load.model.GlideUrl(url))
                .into(object : com.bumptech.glide.request.target.CustomTarget<Bitmap>(LogoShape.CHECK_PX, LogoShape.CHECK_PX) {
                    override fun onResourceReady(
                        resource: Bitmap,
                        transition: com.bumptech.glide.request.transition.Transition<in Bitmap>?
                    ) {
                        val ok = LogoShape.looksLikeLogo(resource.width, resource.height, resource.hasAlpha()) { x, y ->
                            android.graphics.Color.alpha(resource.getPixel(x, y))
                        }
                        CarouselLogoResolver.markChecked(url, ok)
                        if (!ok && media.clearLogo == url) media.clearLogo = null
                        if (ok && logoView.tag == currentId) showLogoNow(url)
                    }

                    override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {}
                })
        }

        if (!media.clearLogo.isNullOrBlank()) {
            showLogo(media.clearLogo!!)
        } else {
            showTitle()
            activity.lifecycleScope.launch(Dispatchers.Main) {
                val logo = CarouselLogoResolver.resolve(media)
                if (logoView.tag == currentId) {
                    if (!logo.isNullOrBlank()) {
                        media.clearLogo = logo
                        showLogo(logo)
                    } else {
                        showTitle()
                    }
                }
            }
        }
    }

    private fun sanitizeDescription(desc: String): String {
        return desc
            .replace(Regex("<[^>]*>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    /**
     * Episode count (appearance): "2 | 9 | 11" in a pill on the cover, the same in the line
     * under the title, or only the new count on the cover. One place at a time.
     */
    private fun bindCoverCount(b: ItemMediaCompactBinding, media: Media, fav: Boolean) {
        if (media.id < 0) { // skeleton placeholder: keep its grey bar, no pill
            b.itemCompactCoverCount.isVisible = false
            b.itemCompactProgressContainer.visibility = View.VISIBLE
            return
        }
        val (_, rest) = coverProgressParts(
            media.userProgress,
            media.anime?.nextAiringEpisode,
            media.anime?.totalEpisodes ?: media.manga?.totalChapters,
        )
        b.itemCompactTotal.text = rest
        val mode = CoverCountMode.of(PrefManager.getVal(PrefName.CoverEpisodeCount))
        val pill = b.itemCompactCoverCount
        val color = { attr: Int -> MaterialColors.getColor(pill, attr) }
        // corner tab for the long count, a floating rounded square for the unseen number
        val floating = mode == CoverCountMode.NEW
        val dp = pill.resources.displayMetrics.density
        pill.setBackgroundResource(if (floating) R.drawable.cover_new_bg else R.drawable.cover_count_bg)
        pill.setPaddingRelative(((if (floating) 6 else 8) * dp).toInt(), 0, ((if (floating) 6 else 12) * dp).toInt(), 0)
        // the new count is a square for one digit and grows wider for more
        pill.minWidth = ((if (floating) 22 else 28) * dp).toInt()
        pill.minimumWidth = pill.minWidth
        (pill.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            val m = ((if (floating) 6 else 0) * dp).toInt()
            if (lp.marginStart != m || lp.topMargin != m) {
                lp.marginStart = m; lp.topMargin = m
                pill.layoutParams = lp
            }
        }
        when (mode) {
            CoverCountMode.COVER -> {
                val shown = if (fav) null else coverPill(
                    media.userProgress, media.userStatus, media.anime?.nextAiringEpisode,
                    media.anime?.totalEpisodes ?: media.manga?.totalChapters, media.anime != null,
                )
                pill.isVisible = shown != null
                // solid like the score badge in the opposite corner: visible on white covers too
                val on = color(com.google.android.material.R.attr.colorOnPrimary)
                pill.backgroundTintList = ColorStateList.valueOf(color(androidx.appcompat.R.attr.colorPrimary))
                pill.setTextColor(on)
                when (shown) {
                    is CoverPill.Progress -> {
                        val nextText = shown.watched + shown.rest
                        if (pill.text?.toString() != nextText) {
                            pill.text = SpannableString(nextText).apply {
                                setSpan(ForegroundColorSpan(ColorUtils.setAlphaComponent(on, 0xD9)), shown.watched.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                        }
                        pill.contentDescription = null // reads as the text: "2 / 9 / 11"
                    }
                    is CoverPill.Out -> {
                        pill.text = activity.getString(
                            if (media.anime != null) R.string.cover_out_episodes else R.string.cover_out_chapters, shown.count,
                        )
                        pill.contentDescription = activity.resources.getQuantityString(
                            if (media.anime != null) R.plurals.cover_out_episodes_long else R.plurals.cover_out_chapters_long,
                            shown.count, shown.count,
                        )
                    }
                    null -> Unit
                }
            }
            CoverCountMode.NEW -> {
                val unseen = coverUnseenCount(media.userProgress, media.userStatus, media.releasedCount())
                pill.isVisible = unseen != null
                if (unseen != null) {
                    pill.backgroundTintList = ColorStateList.valueOf(color(androidx.appcompat.R.attr.colorPrimary))
                    pill.setTextColor(color(com.google.android.material.R.attr.colorOnPrimary))
                    pill.text = coverCountLabel(unseen)
                    pill.contentDescription = activity.resources.getQuantityString(
                        if (media.anime != null) R.plurals.cover_unseen_episodes else R.plurals.cover_unseen_chapters,
                        unseen, unseen,
                    )
                }
            }
            CoverCountMode.BELOW -> pill.isVisible = false
        }
        // with the count on the cover the line under the title says when the next episode airs;
        // finished shows leave it out. Watch next cards carry their own one-line reason instead.
        val hasReason = !media.watchNextReason.isNullOrBlank()
        val next = if (fav || hasReason || mode != CoverCountMode.COVER) null
            else nextEpisode(media.anime?.nextAiringEpisode, media.timeUntilAiring)
        if (next != null) {
            val ctx = b.root.context
            val inText = ctx.getString(
                when (next.unit) {
                    AiringUnit.MINUTES -> R.string.airing_in_minutes
                    AiringUnit.HOURS -> R.string.airing_in_hours
                    AiringUnit.DAYS -> R.string.airing_in_days
                },
                next.amount,
            )
            b.itemCompactUserProgress.text = ctx.getString(R.string.cover_next_episode, next.episode, inText)
            b.itemCompactTotal.text = ""
        }
        b.itemCompactProgressContainer.visibility = when {
            fav -> View.GONE
            // "New only" keeps the full count under the title too; the badge only adds what's unseen
            mode == CoverCountMode.BELOW || mode == CoverCountMode.NEW || next != null -> View.VISIBLE
            else -> View.GONE
        }
    }

    override fun getItemCount() = mediaList!!.size

    override fun getItemViewType(position: Int): Int {
        return type
    }

    fun randomOptionClick() {
        val media = if (!mediaList.isNullOrEmpty()) {
            mediaList.random()
        } else {
            null
        }
        media?.let {
            val index = mediaList?.indexOf(it) ?: -1
            clicked(index, null)
        }
    }

    private fun bindPlayButton(b: ItemMediaCompactBinding, media: Media) {
        val canShow = showPlayButton && onPlayClick != null && media.id >= 0 && media.anime != null
        b.itemCompactPlayContainer.isVisible = canShow
        // Hide the bottom-right releasing dot when the play button occupies that corner.
        b.itemCompactOngoing.isVisible = !canShow && media.id >= 0 &&
            media.status == b.root.context.getString(R.string.status_releasing)
        if (!canShow) {
            b.itemCompactPlayProgress.isVisible = false
            return
        }
        val loading = loadingPlayMediaId == media.id
        b.itemCompactPlayProgress.isVisible = loading
        if (loading) {
            b.itemCompactPlayButton.icon = null
        } else {
            b.itemCompactPlayButton.setIconResource(R.drawable.ic_round_play_arrow_24)
        }
        val desc = b.root.context.getString(
            if (loading) R.string.one_tap_play_loading else R.string.one_tap_play_title,
            media.userPreferredName,
        )
        b.itemCompactPlayButton.contentDescription = desc
        androidx.appcompat.widget.TooltipCompat.setTooltipText(b.itemCompactPlayButton, desc)
    }

    private fun bindMediaCount(
        totalView: android.widget.TextView,
        unitView: android.widget.TextView,
        media: Media,
        compact: Boolean,
    ) {
        val ctx = totalView.context
        if (media.anime != null) {
            val next = media.anime.nextAiringEpisode
            val total = media.anime.totalEpisodes
            when {
                next != null -> {
                    totalView.isVisible = true
                    unitView.isVisible = true
                    totalView.text = "$next / ${total ?: "?"}"
                    unitView.text = " ${ctx.getString(R.string.ep_short)}"
                }
                total != null && total > 0 -> {
                    totalView.isVisible = true
                    unitView.isVisible = true
                    totalView.text = total.toString()
                    unitView.text = " " + when {
                        compact -> ctx.getString(R.string.ep_short)
                        total != 1 -> ctx.getString(R.string.episode_plural)
                        else -> ctx.getString(R.string.episode_singular)
                    }
                }
                else -> {
                    totalView.isVisible = false
                    unitView.isVisible = false
                }
            }
        } else if (media.manga != null) {
            val total = media.manga.totalChapters
            if (total != null && total > 0) {
                totalView.isVisible = true
                unitView.isVisible = true
                totalView.text = total.toString()
                unitView.text = " " + when {
                    compact -> ctx.getString(R.string.ch_short)
                    total != 1 -> ctx.getString(R.string.chapter_plural)
                    else -> ctx.getString(R.string.chapter_singular)
                }
            } else {
                totalView.isVisible = false
                unitView.isVisible = false
            }
        }
    }

    inner class MediaViewHolder(val binding: ItemMediaCompactBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            if (matchParent) itemView.updateLayoutParams { width = -1 }
            binding.itemCompactPlayButton.setSafeOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setSafeOnClickListener
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                val media = currentAdapter.mediaList?.getOrNull(pos)
                if (media == null || media.id < 0 || media.anime == null) return@setSafeOnClickListener
                if (!currentAdapter.showPlayButton) return@setSafeOnClickListener
                currentAdapter.onPlayClick?.invoke(media)
            }
            itemView.setSafeOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setSafeOnClickListener
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                val media = currentAdapter.mediaList?.getOrNull(pos)
                if (media == null || media.id < 0) return@setSafeOnClickListener
                currentAdapter.clicked(
                    pos,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnLongClickListener {
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                currentAdapter.longClicked(bindingAdapterPosition)
            }
        }
    }

    inner class MediaLargeViewHolder(val binding: ItemMediaLargeBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setSafeOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setSafeOnClickListener
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                val media = currentAdapter.mediaList?.getOrNull(pos)
                if (media == null || media.id < 0) return@setSafeOnClickListener
                currentAdapter.clicked(
                    pos,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnLongClickListener {
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                currentAdapter.longClicked(bindingAdapterPosition)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    inner class MediaPageViewHolder(val binding: ItemMediaPageBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            binding.itemCompactImage.setSafeOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setSafeOnClickListener
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                val media = currentAdapter.mediaList?.getOrNull(pos)
                if (media == null || media.id < 0) return@setSafeOnClickListener
                currentAdapter.clicked(
                    pos,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnTouchListener { _, _ -> true }
            binding.itemCompactImage.setOnLongClickListener {
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                currentAdapter.longClicked(bindingAdapterPosition)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    inner class MediaPageSmallViewHolder(val binding: ItemMediaPageSmallBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            binding.itemCompactImage.setSafeOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setSafeOnClickListener
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                val media = currentAdapter.mediaList?.getOrNull(pos)
                if (media == null || media.id < 0) return@setSafeOnClickListener
                currentAdapter.clicked(
                    pos,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            binding.itemCompactTitleContainer.setSafeOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setSafeOnClickListener
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                val media = currentAdapter.mediaList?.getOrNull(pos)
                if (media == null || media.id < 0) return@setSafeOnClickListener
                currentAdapter.clicked(
                    pos,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnTouchListener { _, _ -> true }
            binding.itemCompactImage.setOnLongClickListener {
                val currentAdapter = bindingAdapter as? MediaAdaptor ?: this@MediaAdaptor
                currentAdapter.longClicked(bindingAdapterPosition)
            }
        }
    }

    fun clicked(position: Int, itemCompactImage: ImageView?, bitmap: Bitmap? = null) {
        if ((mediaList?.size ?: 0) > position && position != -1) {
            val media = mediaList?.get(position) ?: return
            if (media.id < 0) return
            if (bitmap != null) MediaSingleton.bitmap = bitmap
            val launchMedia = if (media.anime != null && media.cameFromContinue) {
                media.copy(cameFromContinue = false)
            } else {
                media
            }
            ContextCompat.startActivity(
                activity,
                Intent(activity, MediaDetailsActivity::class.java)
                    .putExtra("media", launchMedia as Serializable)
                    .putExtra(MediaDetailsActivity.EXTRA_INITIAL_TAB, MediaTabs.MAIN),
                if (itemCompactImage != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(
                        activity,
                        itemCompactImage,
                        ViewCompat.getTransitionName(itemCompactImage)!!
                    ).toBundle()
                } else {
                    null
                }
            )
        }
    }


    fun longClicked(position: Int): Boolean {
        if (isOtherUser) return false
        if ((mediaList?.size ?: 0) > position && position != -1) {
            val media = mediaList?.get(position) ?: return false
            if (media.id < 0) return false
            if (activity.supportFragmentManager.findFragmentByTag("list") == null) {
                MediaListDialogSmallFragment.newInstance(media)
                    .show(activity.supportFragmentManager, "list")
                return true
            }
        }
        return false
    }

    fun getBitmapFromImageView(imageView: ImageView): Bitmap? {
        val drawable = imageView.drawable ?: return null

        // If the drawable is a BitmapDrawable, then just get the bitmap
        if (drawable is BitmapDrawable) {
            return drawable.bitmap
        }

        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else imageView.width
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else imageView.height
        if (width <= 0 || height <= 0) return null

        val bitmap = try {
            Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
            )
        } catch (_: Exception) {
            return null
        }

        // Draw the drawable onto the bitmap
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)

        return bitmap
    }

    fun resizeBitmap(source: Bitmap?, maxDimension: Int): Bitmap? {
        if (source == null) return null
        val width = source.width
        val height = source.height
        val newWidth: Int
        val newHeight: Int

        if (width > height) {
            newWidth = maxDimension
            newHeight = (height * (maxDimension.toFloat() / width)).toInt()
        } else {
            newHeight = maxDimension
            newWidth = (width * (maxDimension.toFloat() / height)).toInt()
        }

        return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
    }

    companion object {
        private const val PAYLOAD_PLAY_STATE = "play_state"
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}

/** AniList relation enums ("SIDE_STORY") read as "Side story"; staff roles are already text. */
internal fun relationLabel(relation: String): String =
    if (relation.matches(Regex("[A-Z_]+"))) {
        relation.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    } else {
        relation
    }
