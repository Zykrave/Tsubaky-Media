package ani.dantotsu.media

import android.os.Bundle
import android.text.InputFilter.LengthFilter
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.InputFilterMinMax
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.BottomSheetMediaListSmallBinding
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.getSerialized
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toPx
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable


class MediaListDialogSmallFragment : BottomSheetDialogFragment() {

    private lateinit var media: Media
    private var progressWatcher: TextWatcher? = null

    companion object {
        private const val STATE_STATUS = "list_status"

        fun newInstance(m: Media): MediaListDialogSmallFragment =
            MediaListDialogSmallFragment().apply {
                arguments = Bundle().apply {
                    putSerializable("media", m as Serializable)
                }
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            media = it.getSerialized("media")!!
        }
    }

    private var _binding: BottomSheetMediaListSmallBinding? = null
    private var currentStatus: (() -> Int)? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetMediaListSmallBinding.inflate(inflater, container, false)
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.mediaListContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin += navBarHeight }
        val scope = viewLifecycleOwner.lifecycleScope

        // Header: small cover + media title
        binding.mediaTitle.text = media.userPreferredName.ifBlank {
            getString(R.string.list_editor)
        }
        binding.mediaListCover.loadImage(media.cover)

        // Hide delete when title is not on the user's list
        val onList = isMediaOnUserList(media.userStatus, media.userListId)
        binding.mediaListDelete.isVisible = onList
        binding.mediaListSave.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart = if (onList) 12.toPx else 0
        }

        binding.mediaListDelete.setOnClickListener {
            requireContext().customAlertDialog().apply {
                setTitle(R.string.list_remove_title)
                setMessage(getString(R.string.list_remove_message, media.userPreferredName))
                setPosButton(R.string.remove) {
                    scope.launch {
                        media.deleteFromList(scope, onSuccess = {
                            Refresh.all()
                            snackString(getString(R.string.deleted_from_list))
                            dismissAllowingStateLoss()
                        }, onError = { e ->
                            withContext(Dispatchers.Main) {
                                snackString(
                                    getString(
                                        R.string.delete_fail_reason, e.message
                                    )
                                )
                            }
                        }, onNotFound = {
                            snackString(getString(R.string.no_list_id))
                        })
                    }
                }
                setNegButton(R.string.cancel)
                show()
            }
        }

        binding.mediaListProgressBar.visibility = View.GONE
        binding.mediaListLayout.visibility = View.VISIBLE
        val statuses: Array<String> = resources.getStringArray(R.array.status)
        val statusStrings =
            if (media.manga == null) resources.getStringArray(R.array.status_anime) else resources.getStringArray(
                R.array.status_manga
            )
        var selectedStatusIndex =
            savedInstanceState?.takeIf { it.containsKey(STATE_STATUS) }?.getInt(STATE_STATUS)
                ?: if (media.userStatus != null) statuses.indexOf(media.userStatus).coerceAtLeast(0) else 0
        currentStatus = { selectedStatusIndex }

        var statusChips: List<Chip> = emptyList()
        fun selectStatus(index: Int, smooth: Boolean = true) {
            val clamped = index.coerceIn(0, statusStrings.lastIndex)
            selectedStatusIndex = clamped
            statusChips.forEachIndexed { idx, chip ->
                if (chip.isChecked != (idx == clamped)) {
                    chip.isChecked = idx == clamped
                }
            }
            scrollStatusChipIntoView(binding.mediaListStatusScroll, statusChips, clamped, smooth)
        }

        statusChips = populateStatusChips(
            group = binding.mediaListStatus,
            scroll = binding.mediaListStatusScroll,
            labels = statusStrings,
            selectedIndex = selectedStatusIndex,
        ) { i ->
            if (i == selectedStatusIndex) return@populateStatusChips
            selectedStatusIndex = i
            scrollStatusChipIntoView(binding.mediaListStatusScroll, statusChips, i, smooth = true)
        }

        var total: Int? = null
        binding.mediaListProgress.setText(if (media.userProgress != null) media.userProgress.toString() else "")
        if (media.anime != null) {
            if (media.anime!!.totalEpisodes != null) {
                total = media.anime!!.totalEpisodes!!
                binding.mediaListProgress.filters =
                    arrayOf(
                        InputFilterMinMax(0.0, total.toDouble()),
                        LengthFilter(total.toString().length)
                    )
            }
        } else if (media.manga != null) {
            if (media.manga!!.totalChapters != null) {
                total = media.manga!!.totalChapters!!
                binding.mediaListProgress.filters =
                    arrayOf(
                        InputFilterMinMax(0.0, total.toDouble()),
                        LengthFilter(total.toString().length)
                    )
            }
        }
        binding.mediaListProgressTotal.text = "/ ${total ?: '?'}"
        binding.mediaListProgressCard.setOnClickListener {
            focusEditableField(binding.mediaListProgress)
        }

        fun updateProgressButtons() {
            val cur = binding.mediaListProgress.text.toString().toIntOrNull()
            binding.mediaListDecrement.isEnabled = canDecrementProgress(cur)
            binding.mediaListIncrement.isEnabled = canIncrementProgress(cur, total)
        }

        progressWatcher = binding.mediaListProgress.doAfterTextChanged { editable ->
            updateProgressButtons()
            val entered = editable?.toString()?.toIntOrNull()
            if (total != null && entered == total && selectedStatusIndex != 2) {
                selectStatus(2)
            }
        }
        updateProgressButtons()

        val scoreField = ScoreFieldBinder(
            binding.mediaListScore,
            binding.mediaListScoreLayout,
            media.userScore
        ).also { it.bind() }

        binding.mediaListDecrement.setOnClickListener { v ->
            val cur = binding.mediaListProgress.text.toString().toIntOrNull()
            if (canDecrementProgress(cur)) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                binding.mediaListProgress.setText(stepProgressValue(cur, -1, total).toString())
                ani.dantotsu.others.animateStepperNudge(binding.mediaListProgress, -1)
            }
        }

        binding.mediaListIncrement.setOnClickListener { v ->
            if (selectedStatusIndex == 0) selectStatus(1)
            val init = binding.mediaListProgress.text.toString().toIntOrNull() ?: 0
            if (init < (total ?: DEFAULT_PROGRESS_MAX)) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                val progressText = "${init + 1}"
                binding.mediaListProgress.setText(progressText)
                ani.dantotsu.others.animateStepperNudge(binding.mediaListProgress, 1)
            }
            if (init + 1 == (total ?: DEFAULT_PROGRESS_MAX)) {
                selectStatus(2)
            }
        }

        val isRescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        if (isRescueMode) {
            binding.mediaListPrivate.apply { (parent as? ViewGroup)?.removeView(this) }
        } else {
            binding.mediaListPrivate.visibility = View.VISIBLE
        }
        binding.mediaListPrivate.isChecked = media.isListPrivate
        binding.mediaListPrivate.setOnCheckedChangeListener { _, checked ->
            media.isListPrivate = checked
        }
        val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
        var remove: Boolean? = null
        binding.mediaListShow.isChecked = media.id.toString() in removeList
        binding.mediaListShow.setOnCheckedChangeListener { _, checked ->
            remove = checked
        }
        binding.mediaListSave.setOnClickListener {
            val progress = binding.mediaListProgress.text.toString().toIntOrNull()
            val score = scoreField.rawToSave()
            val malScore = scoreField.rawForMal()
            val status = statuses[selectedStatusIndex.coerceIn(0, statuses.lastIndex)]
            scope.launch {
                var saveSucceeded = true
                withContext(Dispatchers.IO) {
                    val progressVolumes = media.userProgressVolumes
                    val startD = media.userStartedAt
                    val endD = media.userCompletedAt
                    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                    var anilistOk = true
                    var malOk = true
                    var anilistAttempted = false
                    var malAttempted = false
                    if (rescueMode) {
                        val pending = PendingProgressUpdate(
                            mediaId = media.id,
                            idMAL = media.idMAL,
                            isAnime = media.anime != null,
                            progress = progress ?: 0,
                            status = status,
                            score = score,
                            isPrivate = media.isListPrivate,
                        )
                        val existing: List<PendingProgressUpdate> =
                            PrefManager.getVal(PrefName.PendingProgressUpdates, listOf())
                        val updated = existing.filterNot { it.mediaId == media.id } + pending
                        PrefManager.setVal(PrefName.PendingProgressUpdates, updated)
                    } else {
                        anilistAttempted = true
                        anilistOk = Anilist.mutation.editList(
                            mediaID = media.id,
                            progress = progress,
                            progressVolumes = progressVolumes,
                            score = score,
                            status = status,
                            private = media.isListPrivate
                        )
                    }
                    if (ani.dantotsu.connections.malUpdatesEnabled() && MAL.token != null && media.idMAL != null) {
                        malAttempted = true
                        malOk = MAL.query.editList(
                            media.idMAL,
                            media.anime != null,
                            progress,
                            malScore,
                            status,
                            start = startD,
                            end = endD
                        )
                    }
                    saveSucceeded = (!anilistAttempted && !malAttempted) ||
                        (anilistAttempted && anilistOk) ||
                        (malAttempted && malOk)
                }
                if (!saveSucceeded) {
                    snackString(getString(R.string.list_update_failed))
                    return@launch
                }
                if (remove == true) {
                    PrefManager.setCustomVal("removeList", removeList.plus(media.id.toString()))
                } else if (remove == false) {
                    PrefManager.setCustomVal("removeList", removeList.minus(media.id.toString()))
                }
                Refresh.all()
                snackString(getString(R.string.list_updated))
                dismissAllowingStateLoss()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentStatus?.let { outState.putInt(STATE_STATUS, it()) }
    }

    override fun onDestroyView() {
        currentStatus = null
        progressWatcher?.let { _binding?.mediaListProgress?.removeTextChangedListener(it) }
        progressWatcher = null
        super.onDestroyView()
        _binding = null
    }
}
