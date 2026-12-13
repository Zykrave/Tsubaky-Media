package ani.dantotsu.media

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import android.content.res.ColorStateList
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.GenresViewModel
import ani.dantotsu.copyToClipboard
import ani.dantotsu.currActivity
import ani.dantotsu.databinding.FragmentMediaInfoBinding
import ani.dantotsu.databinding.ItemChipBinding
import ani.dantotsu.databinding.ItemQuelsBinding
import ani.dantotsu.databinding.ItemTitleChipgroupBinding
import ani.dantotsu.databinding.ItemTitleGridBinding
import ani.dantotsu.databinding.ItemTitleRecyclerBinding
import ani.dantotsu.databinding.ItemTitleTextBinding
import ani.dantotsu.databinding.ItemTitleTrailerBinding
import com.google.android.material.color.MaterialColors
import ani.dantotsu.displayTimer
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.setBaseline
import ani.dantotsu.profile.User
import ani.dantotsu.px
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.media.mangaupdates.MangaAnimeUtil
import ani.dantotsu.util.Logger
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable


class MediaInfoFragment : Fragment(), ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        _binding?.mediaInfoScroll?.let { if (it.scrollY > 0) it.smoothScrollTo(0, 0) }
    }
    private var _binding: FragmentMediaInfoBinding? = null
    private val binding get() = _binding!!
    private var timer: CountDownTimer? = null
    private var loaded = false
    private var type = "ANIME"
    private val genreModel: GenresViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMediaInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        timer?.cancel()
        timer = null
        super.onDestroyView()
        _binding = null
    }

    /** One label/value line in a section, styled like the info card at the top of the page. */
    private fun addInfoRow(
        parent: android.widget.LinearLayout,
        label: String,
        value: String,
        accent: Boolean = false,
        onClick: (() -> Unit)? = null,
    ) {
        val row = ani.dantotsu.databinding.ItemMediaInfoRowBinding.inflate(layoutInflater, parent, false)
        val vertPad = 2f.px
        row.root.setPadding(0, vertPad, 0, vertPad)
        row.infoRowLabel.text = label
        row.infoRowValue.text = value
        if (accent || onClick != null) row.infoRowValue.setTextColor(
            MaterialColors.getColor(row.root, androidx.appcompat.R.attr.colorPrimary)
        )
        if (onClick != null) {
            // colour alone vanishes in the monochrome theme; the underline still says "link"
            row.infoRowValue.paintFlags = row.infoRowValue.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            val ripple = android.util.TypedValue()
            row.root.context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            row.root.setBackgroundResource(ripple.resourceId)
            row.root.setSafeOnClickListener { onClick() }
        }
        row.root.setOnLongClickListener { copyToClipboard(value); true }
        parent.addView(row.root)
    }

    private fun bindSubDubFactsRow(parent: android.widget.LinearLayout, counts: Pair<Int, Int>?) {
        val tag = "sub_dub_fact_row"
        parent.findViewWithTag<View>(tag)?.let { parent.removeView(it) }
        val (subCount, dubCount) = counts ?: return
        if (subCount <= 0 && dubCount <= 0) return

        val ctx = context ?: return
        val tint = MaterialColors.getColor(parent, com.google.android.material.R.attr.colorOnSurface)
        val iconSize = 16f.px
        val sb = android.text.SpannableStringBuilder()
        fun appendIcon(resId: Int) {
            val d = ContextCompat.getDrawable(ctx, resId)?.mutate() ?: return
            d.setBounds(0, 0, iconSize, iconSize)
            d.setTint(tint)
            val start = sb.length
            sb.append(" ")
            sb.setSpan(
                android.text.style.ImageSpan(d, android.text.style.ImageSpan.ALIGN_CENTER),
                start,
                sb.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (subCount > 0) {
            appendIcon(R.drawable.ic_sub_cc_outline_24)
            sb.append(" $subCount")
        }
        if (subCount > 0 && dubCount > 0) {
            sb.append("  |  ")
        }
        if (dubCount > 0) {
            appendIcon(R.drawable.ic_dub_mic_outline_24)
            sb.append(" $dubCount")
        }
        val plain = buildString {
            if (subCount > 0) append("Sub $subCount")
            if (subCount > 0 && dubCount > 0) append(" | ")
            if (dubCount > 0) append("Dub $dubCount")
        }
        addInfoRow(parent, getString(R.string.sub_dub_label), plain)
        val added = parent.getChildAt(parent.childCount - 1)
        added.tag = tag
        added.findViewById<TextView>(R.id.infoRowValue).text = sb
    }

    /**
     * Every name the show goes by except the one the page title already shows: the other main
     * title first in bold, then the synonyms. Plain text, not chips: tapping a title copies it.
     * Long lists collapse after three, with the same toggle as the synopsis.
     */
    private fun bindOtherTitles(media: Media) {
        val shown = media.userPreferredName
        val titles = (listOf(media.name, media.nameRomaji) + media.synonyms)
            .mapNotNull { it?.trim()?.takeIf { t -> t.isNotEmpty() && t != "null" } }
            .distinctBy { it.lowercase() }
            .filterNot { it.equals(shown, ignoreCase = true) }
        val list = binding.mediaInfoOtherTitles
        list.removeAllViews()
        binding.mediaInfoOtherTitlesTitle.isVisible = titles.isNotEmpty()
        list.isVisible = titles.isNotEmpty()
        val ripple = android.util.TypedValue().also {
            requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        }.resourceId
        val english = media.name?.trim()
        val romaji = media.nameRomaji.trim()
        titles.forEachIndexed { i, title ->
            val kind = when {
                title == english && english != romaji -> R.string.title_kind_english
                title == romaji -> R.string.title_kind_romaji
                title.any { java.lang.Character.UnicodeScript.of(it.code) in NATIVE_SCRIPTS } -> R.string.title_kind_native
                else -> R.string.title_kind_alternative
            }
            list.addView(LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                minimumHeight = 48f.px
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(12f.px, 8f.px, 12f.px, 8f.px)
                setBackgroundResource(ripple)
                addView(TextView(context).apply {
                    text = title
                    textSize = 14f
                    typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
                    setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
                })
                addView(TextView(context).apply {
                    setText(kind)
                    textSize = 11f
                    setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
                })
                contentDescription = "$title, ${getString(kind)}"
                setOnClickListener { copyToClipboard(title) }
                setOnLongClickListener { copyToClipboard(title); true }
                isVisible = i < OTHER_TITLES_SHOWN
            })
        }
        val toggle = binding.mediaInfoOtherTitlesToggle
        toggle.isVisible = titles.size > OTHER_TITLES_SHOWN
        var expanded = false
        fun update() {
            for (i in OTHER_TITLES_SHOWN until list.childCount) list.getChildAt(i).isVisible = expanded
            toggle.text = getString(if (expanded) R.string.theme_show_less else R.string.show_more)
            toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0, 0,
                if (expanded) R.drawable.ic_round_arrow_drop_up_24 else R.drawable.ic_round_arrow_drop_down_24,
                0,
            )
        }
        update()
        toggle.setOnClickListener { expanded = !expanded; update() }
    }

    /** "Vol 1–7 · Ch 1–58", "Ch 126 onward", or whatever part of that is known. */
    private fun adaptationSpan(season: ani.dantotsu.media.mangaupdates.AdaptationSeasons.Season): String {
        fun range(from: String?, to: String?): String? = when {
            from != null && to != null && from != to -> "$from–$to"
            else -> from ?: to
        }
        val vol = range(season.start?.volume, season.end?.volume)?.let { getString(R.string.adaptation_volume, it) }
        val ch = range(season.start?.chapter, season.end?.chapter)?.let { getString(R.string.adaptation_chapter, it) }
        val span = listOfNotNull(vol, ch).joinToString(" · ")
        // a season without an end yet: "Vol 14 · Ch 126 onward"
        return if (season.ongoing && span.isNotEmpty()) getString(R.string.adaptation_onward, span) else span
    }

    // Which chapters each anime season covers, and where to pick up the manga after the anime
    private fun displayAnimeAdaptation(adaptation: MangaAnimeUtil.AnimeAdaptation) {
        val box = binding.mediaAnimeAdaptation
        val card = binding.mediaAnimeAdaptationCard
        if (!adaptation.hasAdaptation) {
            binding.mediaAnimeAdaptationText.fadeOut()
            card.fadeOut()
            return
        }
        box.removeAllViews()
        val seasons = ani.dantotsu.media.mangaupdates.AdaptationSeasons.parse(adaptation.animeStart, adaptation.animeEnd)
        if (ani.dantotsu.media.mangaupdates.AdaptationSeasons.unreadable(seasons)) {
            adaptation.animeStart?.let { addInfoRow(box, getString(R.string.adaptation_start), it) }
            adaptation.animeEnd?.let { addInfoRow(box, getString(R.string.adaptation_end), it) }
        } else {
            seasons.forEach { season ->
                val label = when {
                    season.label == null -> getString(R.string.adaptation_anime)
                    season.label.all(Char::isDigit) -> getString(R.string.adaptation_season, season.label)
                    else -> season.label
                }
                addInfoRow(box, label, adaptationSpan(season))
            }
            ani.dantotsu.media.mangaupdates.AdaptationSeasons.readFrom(seasons)?.let {
                addInfoRow(box, getString(R.string.adaptation_read_from), getString(R.string.adaptation_chapter, it), accent = true)
            }
        }
        binding.mediaAnimeAdaptationText.fadeIn()
        card.fadeIn()
    }

    private fun displayNextChapterPrediction(prediction: MangaAnimeUtil.NextRelease) {
        val box = binding.mediaNextChapterPrediction
        val card = binding.mediaNextChapterPredictionCard
        if (prediction.error == null && prediction.nextReleaseDate != null) {
            box.removeAllViews()
            fun chapter(raw: String?) = raw?.let { Regex("""[\d.]+""").find(it)?.value }
                ?.let { getString(R.string.adaptation_chapter, it) } ?: raw
            val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(prediction.nextReleaseDate)
            chapter(prediction.latestChapter)?.let { addInfoRow(box, getString(R.string.prediction_latest), it) }
            addInfoRow(
                box, getString(R.string.prediction_next),
                listOfNotNull(chapter(prediction.nextChapter), date).joinToString(" · "), accent = true,
            )
            binding.mediaNextChapterPredictionText.fadeIn()
            card.fadeIn()
        } else {
            binding.mediaNextChapterPredictionText.fadeOut()
            card.fadeOut()
            if (prediction.error != null) {
                Logger.log("Next chapter prediction error: ${prediction.error}")
            }
        }
    }
    fun View.fadeIn(duration: Long = 250) {
        if (isVisible) return
        alpha = 0f
        translationY = 20f
        visibility = View.VISIBLE
        animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(duration)
            .start()
    }

    fun View.fadeOut(duration: Long = 200) {
        if (visibility != View.VISIBLE) return
        animate()
            .alpha(0f)
            .translationY(20f)
            .setDuration(duration)
            .withEndAction {
                visibility = View.GONE
                alpha = 1f
                translationY = 0f
            }
            .start()
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // Restored with an activity that could not reload its media and is finishing.
        if ((requireActivity() as? MediaDetailsActivity)?.bindingReady == false) return
        val model: MediaDetailsViewModel by activityViewModels()
        val offline: Boolean =
            PrefManager.getVal(PrefName.OfflineMode) || !isOnline(requireContext())
        // media already in the view model (activity recreated, page rebuilt): no skeleton frame
        val hasMedia = loaded || model.getMedia().value != null
        binding.mediaInfoProgressBar.isGone = hasMedia
        binding.mediaInfoContainer.isVisible = hasMedia
        // observers for the manga extras are added once per view, not on every media emission
        var extrasObserved = false
        val activity = requireActivity() as MediaDetailsActivity
        val baselineAnchor = activity.binding.mediaBottomBarContainer ?: activity.binding.commentMessageContainer
        baselineAnchor.let {
            // If it's the unified container, it already has navBarHeight padding, so don't include it again.
            val includeSystemPaddings = it != activity.binding.mediaBottomBarContainer
            binding.mediaInfoScroll.setBaseline(it, includeSystemNavBar = includeSystemPaddings)
            binding.mediaInfoScroll.clipToPadding = false
        }

        model.scrolledToTop.observe(viewLifecycleOwner) {
            if (it) binding.mediaInfoScroll.scrollTo(0, 0)
        }

        model.getSubDubCounts().observe(viewLifecycleOwner) { counts ->
            val b = _binding ?: return@observe
            bindSubDubFactsRow(b.mediaInfoFactsList, counts)
            b.mediaInfoFactsCard.isVisible = b.mediaInfoFactsList.childCount > 0
        }

        model.getMedia().observe(viewLifecycleOwner) { media ->
            if (media != null) {
                loaded = true

                binding.mediaInfoProgressBar.visibility = View.GONE
                binding.mediaInfoContainer.visibility = View.VISIBLE

                val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                val stats = binding.mediaInfoStatStrip

                val scoreText = MediaInfoFormatter.formatScore(media.meanScore)
                stats.mediaStatScoreCell.isVisible = scoreText != null
                if (scoreText != null) {
                    stats.mediaStatScoreValue.text = scoreText
                    stats.mediaStatScoreCell.contentDescription =
                        "${getString(R.string.mean_score)}: $scoreText${getString(R.string.score_suffix)}"
                }

                val countText = when {
                    media.anime != null -> {
                        // the header above every tab already counts the episodes
                        stats.mediaStatCountIcon.setImageResource(R.drawable.ic_round_timer_24)
                        stats.mediaStatCountLabel.setText(
                            if (media.anime.totalEpisodes == 1) R.string.info_stat_runtime
                            else R.string.info_stat_per_episode
                        )
                        MediaInfoFormatter.formatCompactDuration(media.anime.episodeDuration)
                    }
                    media.manga != null -> {
                        type = "MANGA"
                        // same here for chapters: show the volumes, which the header has no room for
                        stats.mediaStatCountIcon.setImageResource(R.drawable.ic_round_library_books_24)
                        stats.mediaStatCountLabel.setText(R.string.info_stat_volumes)
                        media.manga.totalVolumes?.takeIf { it > 0 }?.toString()
                    }
                    else -> null
                }
                stats.mediaStatCountCell.isVisible = countText != null
                if (countText != null) {
                    stats.mediaStatCountValue.text = countText
                    stats.mediaStatCountCell.contentDescription =
                        "${stats.mediaStatCountLabel.text}: $countText"
                }

                val popText = MediaInfoFormatter.formatPopularity(media.popularity, isMalRank = media.popularityIsRank)
                stats.mediaStatPopCell.isVisible = popText != null
                if (popText != null) {
                    stats.mediaStatPopLabel.setText(if (media.popularityIsRank) R.string.rank else R.string.popularity)
                    stats.mediaStatPopValue.text = popText
                    stats.mediaStatPopCell.contentDescription = "${stats.mediaStatPopLabel.text}: $popText"
                }

                val favText = MediaInfoFormatter.formatFavourites(media.favourites)
                stats.mediaStatFavCell.isVisible = favText != null
                if (favText != null) {
                    stats.mediaStatFavValue.text = favText
                    stats.mediaStatFavCell.contentDescription = "${getString(R.string.favourites)}: $favText"
                }

                stats.root.isVisible = stats.mediaStatScoreCell.isVisible ||
                    stats.mediaStatCountCell.isVisible ||
                    stats.mediaStatPopCell.isVisible ||
                    stats.mediaStatFavCell.isVisible

                val factsBox = binding.mediaInfoFactsList
                factsBox.removeAllViews()
                // one fact per row, label left and value right, like Dantotsu's info card
                fun fact(label: Int, value: String?, onClick: (() -> Unit)? = null) {
                    if (!value.isNullOrBlank()) addInfoRow(factsBox, getString(label), value.trim(), onClick = onClick)
                }
                fun openStudio(studio: Studio) = ContextCompat.startActivity(
                    requireActivity(),
                    Intent(requireContext(), StudioActivity::class.java).putExtra("studio", studio as Serializable),
                    null,
                )
                fun openAuthor(author: Author) = ContextCompat.startActivity(
                    requireActivity(),
                    Intent(requireContext(), AuthorActivity::class.java).putExtra("author", author as Serializable),
                    null,
                )
                fact(R.string.format, MediaInfoFormatter.formatMediaLabel(media.format))
                fact(R.string.source, MediaInfoFormatter.formatMediaLabel(media.source))
                media.anime?.mainStudio?.let { studio -> fact(R.string.studio, studio.name) { openStudio(studio) } }
                // other companies: one row, each name its own link
                val mainStudioId = media.anime?.mainStudio?.id
                val producers = media.anime?.producers
                    ?.filter { it.id != "null" && it.id != mainStudioId && it.name.isNotBlank() }
                    .orEmpty()
                if (producers.isNotEmpty()) {
                    val accent = MaterialColors.getColor(factsBox, androidx.appcompat.R.attr.colorPrimary)
                    val names = android.text.SpannableStringBuilder()
                    producers.forEachIndexed { i, producer ->
                        if (i > 0) names.append(", ")
                        val from = names.length
                        names.append(producer.name.trim())
                        names.setSpan(object : android.text.style.ClickableSpan() {
                            override fun onClick(widget: View) { openStudio(producer) }
                            override fun updateDrawState(ds: android.text.TextPaint) { ds.color = accent; ds.isUnderlineText = true }
                        }, from, names.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    addInfoRow(factsBox, getString(R.string.producers), names.toString())
                    (factsBox.getChildAt(factsBox.childCount - 1)
                        .findViewById<TextView>(R.id.infoRowValue)).apply {
                        text = names
                        movementMethod = android.text.method.LinkMovementMethod.getInstance()
                    }
                }
                (media.anime?.author ?: media.manga?.author)?.let { author ->
                    fact(R.string.author, author.name, if (offline) null else ({ openAuthor(author) }))
                }
                fact(
                    R.string.info_total_runtime,
                    MediaInfoFormatter.formatTotalRuntime(
                        media.anime?.episodeDuration, media.anime?.totalEpisodes, finished = media.status == getString(R.string.status_finished),
                    ),
                )
                fact(R.string.season, MediaInfoFormatter.formatSeason(media.anime?.season, media.anime?.seasonYear))
                fact(R.string.start_date, MediaInfoFormatter.formatFuzzyDate(media.startDate))
                fact(R.string.end_date, MediaInfoFormatter.formatFuzzyDate(media.endDate))
                bindSubDubFactsRow(factsBox, model.getSubDubCounts().value)
                binding.mediaInfoFactsCard.isVisible = factsBox.childCount > 0


                val rawDesc = media.description?.takeIf { it.isNotBlank() && it != "null" }
                val desc = rawDesc?.let {
                    HtmlCompat.fromHtml(
                        it.replace("\\n", "<br>").replace("\\\"", "\""),
                        HtmlCompat.FROM_HTML_MODE_LEGACY,
                    ).trim()
                }
                binding.mediaInfoDescription.text =
                    desc?.takeIf { it.isNotEmpty() } ?: getString(R.string.no_description_available)
                CollapsibleTextBinder.bind(
                    textView = binding.mediaInfoDescription,
                    toggleView = binding.mediaInfoDescriptionToggle,
                )

                displayTimer(media, binding.mediaInfoContainer)
                val parent = _binding?.mediaInfoContainer!!
                for (i in parent.childCount - 1 downTo 0) {
                    val child = parent.getChildAt(i)
                    if (child.tag == "dynamic_view") {
                        parent.removeViewAt(i)
                    }
                }

                val screenWidth = resources.displayMetrics.run { widthPixels / density }

                if (media.manga != null && !offline) {
                    model.loadMangaExtras(media)

                    if (!extrasObserved) {
                        extrasObserved = true
                        model.adaptation.observe(viewLifecycleOwner) {
                            it?.let { displayAnimeAdaptation(it) }
                        }

                        model.nextRelease.observe(viewLifecycleOwner) {
                            it?.let { displayNextChapterPrediction(it) }
                        }
                    }
                }
                bindOtherTitles(media)
                if (!media.users.isNullOrEmpty() && !offline) {
                    // a copy: adding "you" to the media's own list stacked one more row per emission
                    val users: ArrayList<User> = ArrayList(media.users ?: arrayListOf())
                    val currentUserId = Anilist.userid
                    if (Anilist.token != null && currentUserId != null && media.userStatus != null) {
                        users.add(
                            0,
                            User(
                                id = currentUserId,
                                name = getString(R.string.you),
                                pfp = Anilist.avatar,
                                banner = "",
                                status = media.userStatus,
                                score = media.userScore.toFloat(),
                                progress = media.userProgress,
                                totalEpisodes = media.anime?.totalEpisodes
                                    ?: media.manga?.totalChapters,
                                nextAiringEpisode = media.anime?.nextAiringEpisode
                            )
                        )
                    }
                    ItemTitleRecyclerBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false
                    ).apply {
                        itemTitle.visibility = View.GONE
                        (itemTitle.parent as? View)?.visibility = View.GONE
                        itemRecycler.updatePadding(top = 12f.px)
                        itemRecycler.adapter =
                            MediaSocialAdapter(users, type, requireActivity())
                        itemRecycler.layoutManager = LinearLayoutManager(
                            requireContext(),
                            LinearLayoutManager.HORIZONTAL,
                            false
                        )
                        root.tag = "dynamic_view"
                        parent.addView(root)
                    }
                }
                if (media.trailer != null && !offline) {
                    @Suppress("DEPRECATION")
                    class MyChrome : WebChromeClient() {
                        private var mCustomView: View? = null
                        private var mCustomViewCallback: CustomViewCallback? = null
                        private var mOriginalSystemUiVisibility = 0

                        override fun onHideCustomView() {
                            (requireActivity().window.decorView as FrameLayout).removeView(
                                mCustomView
                            )
                            mCustomView = null
                            requireActivity().window.decorView.systemUiVisibility =
                                mOriginalSystemUiVisibility
                            mCustomViewCallback!!.onCustomViewHidden()
                            mCustomViewCallback = null
                        }

                        override fun onShowCustomView(
                            paramView: View,
                            paramCustomViewCallback: CustomViewCallback
                        ) {
                            if (mCustomView != null) {
                                onHideCustomView()
                                return
                            }
                            mCustomView = paramView
                            mOriginalSystemUiVisibility =
                                requireActivity().window.decorView.systemUiVisibility
                            mCustomViewCallback = paramCustomViewCallback
                            (requireActivity().window.decorView as FrameLayout).addView(
                                mCustomView,
                                FrameLayout.LayoutParams(-1, -1)
                            )
                            requireActivity().window.decorView.systemUiVisibility =
                                3846 or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        }
                    }

                    val bind = ItemTitleTrailerBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false
                    )
                    bind.mediaInfoTrailer.apply {
                        visibility = View.VISIBLE
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        }
                        settings.userAgentString = null
                        isSoundEffectsEnabled = true
                        webChromeClient = MyChrome()

                        val trailerId = media.trailer!!

                        addJavascriptInterface(object {
                            @android.webkit.JavascriptInterface
                            fun loadVideo() {
                                val trailerHtml = """
                                    <!DOCTYPE html>
                                    <html>
                                    <head>
                                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                                        <style>
                                            * {
                                                margin: 0;
                                                padding: 0;
                                                box-sizing: border-box;
                                                -webkit-tap-highlight-color: transparent;
                                            }
                                            html, body {
                                                width: 100%;
                                                height: 100%;
                                                background: #000;
                                                overflow: hidden;
                                            }
                                            iframe {
                                                width: 100%;
                                                height: 100%;
                                                border: none;
                                                display: block;
                                            }
                                        </style>
                                    </head>
                                    <body>
                                        <iframe
                                            src="https://www.youtube-nocookie.com/embed/$trailerId?autoplay=1&rel=0&modestbranding=1&controls=1&fs=0"
                                            allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
                                            frameborder="0">
                                        </iframe>
                                    </body>
                                    </html>
                                """.trimIndent()
                                context.let {
                                     (it as? android.app.Activity)?.runOnUiThread {
                                         loadDataWithBaseURL("https://www.youtube-nocookie.com", trailerHtml, "text/html", "utf-8", null)
                                     }
                                }
                            }
                        }, "Android")

                        val placeholderHtml = """
                            <!DOCTYPE html>
                            <html>
                            <head>
                                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                                <style>
                                    * {
                                        margin: 0;
                                        padding: 0;
                                        box-sizing: border-box;
                                        -webkit-tap-highlight-color: transparent;
                                        -webkit-touch-callout: none;
                                        -webkit-user-select: none;
                                        user-select: none;
                                    }
                                    body, html {
                                        width: 100%;
                                        height: 100%;
                                        background: #000;
                                        overflow: hidden;
                                    }
                                    .thumbnail-container {
                                        position: relative;
                                        width: 100%;
                                        height: 100%;
                                        display: flex;
                                        align-items: center;
                                        justify-content: center;
                                        background: #000;
                                    }
                                    .thumbnail {
                                        width: 100%;
                                        height: 100%;
                                        object-fit: cover;
                                    }
                                    .play-button {
                                        position: absolute;
                                        width: 68px;
                                        height: 48px;
                                        background: rgba(255, 0, 0, 0.8);
                                        border-radius: 12px;
                                        display: flex;
                                        align-items: center;
                                        justify-content: center;
                                        transition: transform 0.2s;
                                    }
                                    .thumbnail-container:active .play-button {
                                        transform: scale(0.95);
                                    }
                                    .play-icon {
                                        width: 0;
                                        height: 0;
                                        border-left: 20px solid white;
                                        border-top: 12px solid transparent;
                                        border-bottom: 12px solid transparent;
                                        margin-left: 4px;
                                    }
                                </style>
                            </head>
                            <body>
                                <div class="thumbnail-container" onclick="Android.loadVideo()">
                                    <img class="thumbnail" src="https://img.youtube.com/vi/$trailerId/maxresdefault.jpg"
                                         onerror="this.src='https://img.youtube.com/vi/$trailerId/hqdefault.jpg'" alt="Trailer">
                                    <div class="play-button">
                                        <div class="play-icon"></div>
                                    </div>
                                </div>
                            </body>
                            </html>
                        """.trimIndent()
                        loadDataWithBaseURL("https://www.youtube-nocookie.com", placeholderHtml, "text/html", "utf-8", null)
                    }
                    bind.root.tag = "dynamic_view"
                    parent.addView(bind.root)
                }

                // Openings & endings are on the Themes tab (MediaThemesFragment).

                if (media.genres.isNotEmpty()) {
                    val bind = ItemTitleGridBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false
                    )
                    bind.root.tag = "dynamic_view"
                    bind.itemTitle.setText(R.string.genres)
                    val adapter = GenreAdapter(type)

                    bind.itemGridRecycler.adapter = adapter
                    bind.itemGridRecycler.layoutManager =
                        GridLayoutManager(requireActivity(), (screenWidth / 156f).toInt().coerceAtLeast(2))

                    if (!offline) {
                        genreModel.doneListener = {
                            MainScope().launch {
                                bind.itemGridProgress.visibility = View.GONE
                            }
                        }
                        if (genreModel.genres != null) {
                            adapter.genres = genreModel.genres!!
                            adapter.pos = ArrayList(genreModel.genres!!.keys)
                            if (genreModel.done) genreModel.doneListener?.invoke()
                        }
                        lifecycleScope.launch(Dispatchers.IO) {
                            genreModel.loadGenres(media.genres) {
                                MainScope().launch {
                                    adapter.addGenre(it)
                                }
                            }
                        }
                    } else {
                        bind.itemGridProgress.visibility = View.GONE
                        media.genres.forEach { genre ->
                            adapter.addGenre(Pair(genre, ""))
                        }
                    }
                    parent.addView(bind.root)
                }

                if (media.tags.isNotEmpty() && !offline) {
                    val bind = ItemTitleChipgroupBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false
                    )
                    bind.root.tag = "dynamic_view"
                    bind.itemTitle.setText(R.string.tags)
                    // MAX MERGE M3 (upstream e954d9f1): mask-until-tapped.
                    // Index-parallel with media.tags via tagsIsSpoiler.
                    val hideSpoilerTags = PrefManager.getVal<Boolean>(PrefName.HideSpoilerTags)
                    val hasSpoilers = media.tagsIsSpoiler.any { it }
                    val spoilerChipUpdaters = mutableListOf<(Boolean) -> Unit>()
                    // Spoiler chips currently masked. The button names its action; the icon matches it.
                    val hiddenSpoilers = mutableSetOf<Int>()
                    val spoilerAction = bind.itemTitleAction
                    fun updateSpoilerAction() {
                        if (hiddenSpoilers.isEmpty()) {
                            spoilerAction.setText(R.string.tags_hide_spoilers)
                            spoilerAction.setIconResource(R.drawable.format_spoiler_24)
                        } else {
                            spoilerAction.text = spoilerAction.resources.getQuantityString(
                                R.plurals.tags_show_spoilers, hiddenSpoilers.size, hiddenSpoilers.size
                            )
                            spoilerAction.setIconResource(R.drawable.ic_round_remove_red_eye_24)
                        }
                    }

                    if (hasSpoilers && hideSpoilerTags) {
                        spoilerAction.visibility = View.VISIBLE
                        spoilerAction.setSafeOnClickListener {
                            val reveal = hiddenSpoilers.isNotEmpty()
                            spoilerChipUpdaters.forEach { it(reveal) }
                        }
                    }

                    for (position in media.tags.indices) {
                        val chip = ItemChipBinding.inflate(
                            LayoutInflater.from(context),
                            bind.itemChipGroup,
                            false
                        ).root
                        val isSpoiler = media.tagsIsSpoiler.getOrNull(position) == true
                        var isRevealed = spoilerChipRevealed(hideSpoilerTags, isSpoiler)

                        fun updateChipAppearance() {
                            if (isSpoiler && hideSpoilerTags) {
                                if (isRevealed) hiddenSpoilers.remove(position) else hiddenSpoilers.add(position)
                                updateSpoilerAction()
                            }
                            if (isSpoiler && !isRevealed) {
                                chip.text = chip.context.getString(R.string.spoiler_tag_placeholder)
                                chip.setChipIconResource(R.drawable.format_spoiler_24)
                                chip.isChipIconVisible = true
                                chip.alpha = 0.75f
                            } else {
                                // the name reads first; the relevance % is quieter
                                val tag = media.tags[position]
                                val cut = tag.lastIndexOf(' ')
                                chip.text = if (cut > 0 && tag.endsWith("%")) android.text.SpannableString(tag).apply {
                                    setSpan(
                                        android.text.style.ForegroundColorSpan(
                                            com.google.android.material.color.MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSurfaceVariant),
                                        ),
                                        cut + 1, tag.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                                    )
                                } else tag
                                chip.isChipIconVisible = false
                                chip.alpha = 1.0f
                            }
                        }

                        updateChipAppearance()

                        if (isSpoiler && hideSpoilerTags) {
                            spoilerChipUpdaters.add { reveal ->
                                isRevealed = reveal
                                updateChipAppearance()
                            }
                        }

                        chip.setSafeOnClickListener {
                            if (isSpoiler && !isRevealed) {
                                isRevealed = true
                                updateChipAppearance()
                            } else {
                                ContextCompat.startActivity(
                                    chip.context,
                                    Intent(chip.context, SearchActivity::class.java)
                                        .putExtra("type", type)
                                        .putExtra("sortBy", Anilist.sortBy[2])
                                        .putExtra("tag", media.tags[position].substringBeforeLast(" "))
                                        .putExtra("search", true)
                                        .also {
                                            if (media.isAdult) {
                                                if (!Anilist.adult) Toast.makeText(
                                                    chip.context,
                                                    currActivity()?.getString(R.string.content_18),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                it.putExtra("hentai", true)
                                            }
                                        },
                                    null
                                )
                            }
                        }
                        chip.setOnLongClickListener {
                            if (isSpoiler && isRevealed && hideSpoilerTags) {
                                isRevealed = false
                                updateChipAppearance()
                                true
                            } else {
                                copyToClipboard(media.tags[position]);true
                            }
                        }
                        bind.itemChipGroup.addView(chip)
                    }
                    parent.addView(bind.root)
                }

                if (!media.rankings.isNullOrEmpty() && !offline) {
                    val bind = ItemTitleChipgroupBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false
                    )
                    bind.root.tag = "dynamic_view"
                    bind.itemTitle.setText(R.string.rankings)
                    media.rankings?.forEach { rank ->
                        val chip = ItemChipBinding.inflate(
                            LayoutInflater.from(context),
                            bind.itemChipGroup,
                            false
                        ).root
                        val rawContext = rank.context?.takeIf { it.isNotBlank() }
                            ?: when (rank.type) {
                                "POPULAR" -> "most popular"
                                "RATED" -> "highest rated"
                                else -> ""
                            }
                        val formattedContext = rawContext.split(" ")
                            .filter { it.isNotBlank() }
                            .joinToString(" ") { it.lowercase() }
                            .replaceFirstChar(Char::titlecase)

                        val isAllTime = rank.allTime == true || formattedContext.contains("All Time", ignoreCase = true)
                        val seasonName = rank.season?.name?.lowercase()?.replaceFirstChar(Char::titlecase)

                        val timePeriod = when {
                            isAllTime -> if (formattedContext.contains("All Time", ignoreCase = true)) "" else "all time"
                            seasonName != null && rank.year != null -> "$seasonName ${rank.year}"
                            rank.year != null -> "${rank.year}"
                            seasonName != null -> seasonName
                            else -> ""
                        }

                        val rankingText = if (timePeriod.isNotEmpty()) {
                            "$formattedContext $timePeriod"
                        } else {
                            formattedContext
                        }

                        chip.text = "#${rank.rank} $rankingText"
                        chip.isClickable = false
                        chip.isFocusable = false
                        chip.chipStrokeWidth = 0f
                        chip.chipBackgroundColor = android.content.res.ColorStateList.valueOf(
                            MaterialColors.getColor(chip, com.google.android.material.R.attr.colorSecondaryContainer)
                        )
                        val onTonal = MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSecondaryContainer)
                        chip.setTextColor(onTonal)
                        chip.setChipIconResource(
                            if (rank.type == "POPULAR") R.drawable.ic_round_favorite_24 else R.drawable.ic_round_star_24
                        )
                        chip.chipIconSize = 16f.px.toFloat()
                        chip.chipIconTint = android.content.res.ColorStateList.valueOf(onTonal)
                        chip.isChipIconVisible = true
                        bind.itemChipGroup.addView(chip)
                    }
                    parent.addView(bind.root)
                }

                if (media.externalLinks?.any { it.url != null } == true && !offline) {
                    val bind = ItemTitleChipgroupBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false
                    )
                    bind.itemTitle.setText(R.string.external_links)
                    for (link in media.externalLinks!!) {
                        val url = link.url ?: continue
                        val chip = ItemChipBinding.inflate(
                            LayoutInflater.from(context),
                            bind.itemChipGroup,
                            false
                        ).root
                        chip.text = link.site
                        chip.setSafeOnClickListener {
                            ani.dantotsu.tryWith(true) { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                        chip.setOnLongClickListener { copyToClipboard(url); true }
                        bind.itemChipGroup.addView(chip)
                    }
                    bind.root.tag = "dynamic_view"
                    parent.addView(bind.root)
                }

                if ((!media.relations.isNullOrEmpty() || media.sequel != null || media.prequel != null) && !offline) {
                    if (media.sequel != null || media.prequel != null) {
                        ItemQuelsBinding.inflate(
                            LayoutInflater.from(context),
                            parent,
                            false
                        ).apply {

                            if (media.sequel != null) {
                                mediaInfoSequel.visibility = View.VISIBLE
                                mediaInfoSequelImage.loadImage(
                                    media.sequel!!.banner ?: media.sequel!!.cover
                                )
                                mediaInfoSequel.setSafeOnClickListener {
                                    ContextCompat.startActivity(
                                        requireContext(),
                                        Intent(
                                            requireContext(),
                                            MediaDetailsActivity::class.java
                                        ).putExtra(
                                            "media",
                                            media.sequel as Serializable
                                        ), null
                                    )
                                }
                            }
                            if (media.prequel != null) {
                                mediaInfoPrequel.visibility = View.VISIBLE
                                mediaInfoPrequelImage.loadImage(
                                    media.prequel!!.banner ?: media.prequel!!.cover
                                )
                                mediaInfoPrequel.setSafeOnClickListener {
                                    ContextCompat.startActivity(
                                        requireContext(),
                                        Intent(
                                            requireContext(),
                                            MediaDetailsActivity::class.java
                                        ).putExtra(
                                            "media",
                                            media.prequel as Serializable
                                        ), null
                                    )
                                }
                            }
                            root.tag = "dynamic_view"
                            parent.addView(root)
                        }
                    }
                }

                if (!offline) {
                    val isAnimeMedia = media.anime != null
                    ItemQuelsBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false
                    ).apply {
                        if (isAnimeMedia) {
                            val watchOrderImage = media.banner ?: media.cover
                            val newsImage = media.relations?.firstOrNull { it.cover != null && it.cover != media.cover }?.cover
                                ?: media.characters?.firstOrNull()?.image
                                ?: media.relations?.firstOrNull { it.banner != null && it.banner != media.banner }?.banner
                                ?: media.cover?.takeIf { it != watchOrderImage }
                                ?: media.banner
                                ?: media.cover

                            mediaInfoPrequel.visibility = View.VISIBLE
                            mediaInfoPrequelTitle.text = getString(R.string.watch_order)
                            mediaInfoPrequelImage.loadImage(watchOrderImage)
                            mediaInfoPrequel.setSafeOnClickListener {
                                if (!isAdded || context == null) return@setSafeOnClickListener
                                if (childFragmentManager.findFragmentByTag("watch_order") == null) {
                                    MediaContentBottomSheet.newWatchOrderInstance(media)
                                        .show(childFragmentManager, "watch_order")
                                }
                            }

                            mediaInfoSequel.visibility = View.VISIBLE
                            mediaInfoSequelTitle.text = getString(R.string.news)
                            mediaInfoSequelImage.loadImage(newsImage)
                            mediaInfoSequel.setSafeOnClickListener {
                                if (!isAdded || context == null) return@setSafeOnClickListener
                                if (childFragmentManager.findFragmentByTag("news") == null) {
                                    MediaContentBottomSheet.newNewsInstance(media)
                                        .show(childFragmentManager, "news")
                                }
                            }
                        } else {
                            val newsImage = media.banner ?: media.cover
                            mediaInfoPrequel.visibility = View.VISIBLE
                            mediaInfoPrequelTitle.text = getString(R.string.news)
                            mediaInfoPrequelImage.loadImage(newsImage)
                            mediaInfoPrequel.setSafeOnClickListener {
                                if (!isAdded || context == null) return@setSafeOnClickListener
                                if (childFragmentManager.findFragmentByTag("news") == null) {
                                    MediaContentBottomSheet.newNewsInstance(media)
                                        .show(childFragmentManager, "news")
                                }
                            }
                        }

                        root.tag = "dynamic_view"
                        parent.addView(root)
                    }
                }

                if (!media.review.isNullOrEmpty()) {
                        ItemTitleRecyclerBinding.inflate(
                            LayoutInflater.from(context),
                            parent,
                            false
                        ).apply {
                            val adapter = GroupieAdapter()
                            media.review!!.forEach { adapter.add(ReviewAdapter(it)) }
                            itemTitle.setText(R.string.reviews)
                            itemRecycler.updatePadding(left = 8f.px, right = 8f.px)
                            itemRecycler.adapter = adapter
                            itemRecycler.layoutManager = LinearLayoutManager(requireContext())
                            itemMore.visibility = View.VISIBLE
                            itemMore.contentDescription = getString(R.string.reviews)
                            itemMore.setSafeOnClickListener {
                                startActivity(
                                    Intent(requireContext(), ReviewActivity::class.java)
                                        .putExtra("mediaId", media.id)
                                )
                            }
                            root.tag = "dynamic_view"
                            parent.addView(root)
                        }
                    }

                fun addHorizontalSection(
                    @androidx.annotation.StringRes titleRes: Int?,
                    adapter: androidx.recyclerview.widget.RecyclerView.Adapter<*>,
                ) {
                    ItemTitleRecyclerBinding.inflate(
                        LayoutInflater.from(context),
                        parent,
                        false,
                    ).apply {
                        if (titleRes != null) itemTitle.setText(titleRes)
                        itemRecycler.adapter = adapter
                        itemRecycler.layoutManager = LinearLayoutManager(
                            requireContext(),
                            LinearLayoutManager.HORIZONTAL,
                            false,
                        )
                        root.tag = "dynamic_view"
                        parent.addView(root)
                    }
                }

                if (!media.relations.isNullOrEmpty() && !offline) {
                    addHorizontalSection(null, MediaAdaptor(0, media.relations!!, requireActivity()))
                }
                if (!media.characters.isNullOrEmpty() && !offline) {
                    addHorizontalSection(R.string.characters, CharacterAdapter(media.characters!!))
                }
                if (!media.staff.isNullOrEmpty() && !offline) {
                    addHorizontalSection(R.string.staff, AuthorAdapter(media.staff!!))
                }
                if (!media.recommendations.isNullOrEmpty() && !offline) {
                    addHorizontalSection(R.string.recommended, MediaAdaptor(0, media.recommendations!!, requireActivity()))
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val cornerTop = ObjectAnimator.ofFloat(binding.root, "radius", 0f, 32f).setDuration(200)
            val cornerNotTop =
                ObjectAnimator.ofFloat(binding.root, "radius", 32f, 0f).setDuration(200)
            var cornered = true
            cornerTop.start()
            binding.mediaInfoScroll.setOnScrollChangeListener { v, _, _, _, _ ->
                if (!v.canScrollVertically(-1)) {
                    if (!cornered) {
                        cornered = true
                        cornerTop.start()
                    }
                } else {
                    if (cornered) {
                        cornered = false
                        cornerNotTop.start()
                    }
                }
            }
        }

        super.onViewCreated(view, null)
    }

    override fun onResume() {
        binding.mediaInfoProgressBar.isGone = loaded
        super.onResume()
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }
}

private const val OTHER_TITLES_SHOWN = 3
private val NATIVE_SCRIPTS: Set<java.lang.Character.UnicodeScript> = setOf(
    java.lang.Character.UnicodeScript.HAN, java.lang.Character.UnicodeScript.HIRAGANA, java.lang.Character.UnicodeScript.KATAKANA,
    java.lang.Character.UnicodeScript.HANGUL,
)
