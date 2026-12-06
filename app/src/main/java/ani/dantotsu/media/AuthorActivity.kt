package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils.clamp
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.databinding.ActivityCharacterBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.getSerialized
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.statusBarOverArtwork
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class AuthorActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {
    private lateinit var binding: ActivityCharacterBinding
    private lateinit var worksController: WorksSectionController
    private val scope = lifecycleScope
    private val model: OtherDetailsViewModel by viewModels()
    private lateinit var author: Author
    private var loaded = false

    private var screenWidth: Float = 0f
    private val percent = 30
    private var mMaxScrollSize = 0
    private var isCollapsed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        statusBarOverArtwork(true)
        binding = ActivityCharacterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initActivity(this)
        screenWidth = resources.displayMetrics.run { widthPixels / density }
        if (PrefManager.getVal(PrefName.ImmersiveMode)) this.window.statusBarColor =
            ContextCompat.getColor(this, R.color.transparent)

        val banner =
            if (PrefManager.getVal(PrefName.BannerAnimations)) binding.characterBanner else binding.characterBannerNoKen

        banner.updateLayoutParams { height += statusBarHeight }
        binding.characterClose.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.characterCollapsing.minimumHeight = statusBarHeight
        binding.characterCover.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.characterScrollContent.updatePadding(bottom = 64f.px + navBarHeight)
        binding.characterTitle.isSelected = true
        binding.characterAppBar.addOnOffsetChangedListener(this)

        binding.characterClose.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        author = intent.getSerialized("author") ?: return
        binding.characterTitle.text = author.name
        banner.loadImage(author.image)
        binding.characterCoverImage.loadImage(author.image)
        showFav(author.isFav)
        binding.characterCoverImage.setOnLongClickListener {
            ImageViewDialog.newInstance(
                this,
                author.name,
                author.image
            )
        }
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        val link = if (rescueMode) {
            "https://myanimelist.net/people/${author.id}"
        } else {
            "https://anilist.co/staff/${author.id}"
        }
        binding.characterShare.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, link)
            startActivity(Intent.createChooser(i, author.name))
        }
        binding.characterShare.setOnLongClickListener {
            openLinkInBrowser(link)
            true
        }
        if (!rescueMode) {
            lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    author.isFav =
                        Anilist.query.isUserFav(AnilistMutations.FavType.STAFF, author.id)
                }
                withContext(Dispatchers.Main) {
                    showFav(author.isFav)
                }
            }
            binding.characterFav.setOnClickListener {
                lifecycleScope.launch {
                    if (Anilist.mutation.toggleFav(AnilistMutations.FavType.STAFF, author.id)) {
                        author.isFav = !author.isFav
                        showFav(author.isFav, animate = true)
                    } else {
                        snackString("Failed to toggle favorite")
                    }
                }
            }
        } else {
            binding.characterFav.visibility = View.GONE
        }
        val initialSort = savedInstanceState?.getString(STATE_SORT)
            ?.let { name -> WorksSort.entries.firstOrNull { it.name == name } }
            ?: WorksSort.POPULAR
        worksController = WorksSectionController(
            activity = this,
            headerView = binding.worksHeader,
            sortChip = binding.worksSortChip,
            recyclerView = binding.characterRecyclerView,
            showAllButton = binding.worksShowAll,
            initialSort = initialSort,
        )

        model.getAuthor().observe(this) {
            if (it != null) {
                val preservedFavState = author.isFav
                val oldImage = author.image
                author = it
                author.isFav = preservedFavState
                loaded = true
                binding.characterProgress.visibility = View.GONE

                if (!author.name.isNullOrBlank()) {
                    binding.characterTitle.text = author.name
                }
                if (!author.image.isNullOrBlank() && author.image != oldImage) {
                    binding.characterCoverImage.loadImage(author.image)
                }
                val workBanner = author.yearMedia?.let { mediaByYear ->
                    WorksOrganizer.pickPopularBanner(
                        yearMedia = mediaByYear,
                        rescueMode = rescueMode,
                        fallbackToCover = author.image.isNullOrBlank(),
                    )
                }
                if (workBanner != null) {
                    banner.loadImage(workBanner)
                } else if (!author.image.isNullOrBlank() && author.image != oldImage) {
                    banner.loadImage(author.image)
                }

                val parsedBio = AnilistBioParser.parse(buildAuthorFacts(author), author.about)
                val hasBio = parsedBio.facts.isNotEmpty() || parsedBio.body.isNotBlank()
                binding.authorBioContainer.isVisible = hasBio
                if (hasBio) {
                    AnilistBioBinder.bind(
                        activity = this,
                        factsContainer = binding.authorFactsContainer,
                        descHeading = binding.authorDescTitle,
                        descView = binding.authorCharacterDesc,
                        toggleView = binding.authorCharacterDescToggle,
                        bio = parsedBio,
                    )
                }

                val voicedCharacters = author.character ?: arrayListOf()
                binding.authorCharactersRecycler.isVisible = voicedCharacters.isNotEmpty()
                binding.AuthorCharactersText.isVisible = voicedCharacters.isNotEmpty()
                if (voicedCharacters.isNotEmpty()) {
                    binding.authorCharactersRecycler.adapter = CharacterAdapter(voicedCharacters)
                    binding.authorCharactersRecycler.layoutManager =
                        LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
                }

                worksController.submit(author.yearMedia)
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) { model.loadAuthor(author) }
                    live.postValue(false)
                }
            }
        }
    }

    private fun buildAuthorFacts(author: Author): List<BioFact> = buildList {
        author.age?.let { add(BioFact(getString(R.string.age), it.toString())) }
        AnilistBioParser.formatYearsActive(author.yearsActive) { start ->
            getString(R.string.years_active_present, start)
        }?.let { add(BioFact(getString(R.string.years_active), it)) }
        author.dateOfBirth?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.birthday), it))
        }
        author.dateOfDeath?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.date_of_death), it))
        }
        author.gender?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.gender), it))
        }
        author.bloodType?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.blood_type), it))
        }
        author.height?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.height), it))
        }
        author.homeTown?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.hometown), it))
        }
        author.primaryOccupations?.takeIf { it.isNotEmpty() }?.let {
            add(BioFact(getString(R.string.occupations), it.joinToString(", ")))
        }
    }

    private fun showFav(fav: Boolean, animate: Boolean = false) {
        ani.dantotsu.others.applyFavouriteHeart(binding.characterFav, fav, animate)
        binding.characterFav.contentDescription =
            getString(if (fav) R.string.theme_favourite_remove else R.string.add_fav)
    }


    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::worksController.isInitialized) {
            outState.putString(STATE_SORT, worksController.currentSort.name)
        }
    }

    override fun onDestroy() {
        if (Refresh.activity.containsKey(this.hashCode())) {
            Refresh.activity.remove(this.hashCode())
        }
        super.onDestroy()
    }

    override fun onResume() {
        if (::binding.isInitialized) {
            binding.characterProgress.visibility = if (!loaded) View.VISIBLE else View.GONE
        }
        super.onResume()
    }

    override fun onOffsetChanged(appBar: AppBarLayout, i: Int) {
        mMaxScrollSize = appBar.totalScrollRange
        if (mMaxScrollSize == 0) return
        val percentage = abs(i) * 100 / mMaxScrollSize
        val cap = clamp((percent - percentage) / percent.toFloat(), 0f, 1f)

        binding.characterCover.scaleX = 1f * cap
        binding.characterCover.scaleY = 1f * cap
        binding.characterCover.cardElevation = 32f * cap

        binding.characterCover.visibility =
            if (binding.characterCover.scaleX == 0f) View.GONE else View.VISIBLE
        val immersiveMode: Boolean = PrefManager.getVal(PrefName.ImmersiveMode)
        if (percentage >= ICONS_AT && !isCollapsed) {
            isCollapsed = true
            statusBarOverArtwork(false)
            if (immersiveMode) this.window.statusBarColor =
                ContextCompat.getColor(this, R.color.nav_bg)
        }
        if (percentage < ICONS_AT && isCollapsed) {
            isCollapsed = false
            statusBarOverArtwork(true)
            if (immersiveMode) this.window.statusBarColor =
                ContextCompat.getColor(this, R.color.transparent)
        }
    }

    companion object {
        private const val STATE_SORT = "author_works_sort"
    }
}

/** Scroll percentage at which the banner has left the status bar. */
private const val ICONS_AT = 90
