package ani.dantotsu.media.novel.novelreader

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.databinding.BottomSheetCurrentNovelReaderSettingsBinding
import ani.dantotsu.settings.CurrentNovelReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.saving.PrefManager
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class NovelReaderSettingsDialogFragment : BottomSheetDialogFragment() {
    private var _binding: BottomSheetCurrentNovelReaderSettingsBinding? = null
    private val binding get() = _binding!!


    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetCurrentNovelReaderSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val activity = requireActivity() as NovelReaderActivity
        val settings = activity.defaultSettings
        binding.closeNovelReaderSheet.setOnClickListener { dismiss() }
        fun makeFilterChip(label: String): Chip = Chip(requireContext()).apply {
            id = View.generateViewId()
            setChipDrawable(
                ChipDrawable.createFromAttributes(
                    requireContext(),
                    null,
                    0,
                    R.style.Widget_Editotsu_Chip_Filter
                )
            )
            text = label
            isCheckable = true
            isClickable = true
            isFocusable = true
        }

        val themeLabels = activity.themes.map { it.name }
        val themeIdToName = mutableMapOf<Int, String>()
        binding.themeChipGroup.removeAllViews()
        var selectedThemeChipId = View.NO_ID
        themeLabels.forEach { name ->
            val chip = makeFilterChip(name)
            themeIdToName[chip.id] = name
            if (name == settings.currentThemeName) selectedThemeChipId = chip.id
            binding.themeChipGroup.addView(chip)
        }
        if (selectedThemeChipId != View.NO_ID) {
            binding.themeChipGroup.check(selectedThemeChipId)
        } else if (themeIdToName.isNotEmpty()) {
            binding.themeChipGroup.check(themeIdToName.keys.first())
        }
        var themeDebounceJob: Job? = null
        binding.themeChipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val newTheme = checkedIds.firstOrNull()?.let(themeIdToName::get) ?: return@setOnCheckedStateChangeListener
            if (newTheme != settings.currentThemeName) {
                settings.currentThemeName = newTheme
                themeDebounceJob?.cancel()
                themeDebounceJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                    delay(150)
                    activity.applySettings()
                }
            }
        }

        val fontLabels = listOf(
            "Default",
            "Sans-Serif",
            "Serif",
            "Monospace",
            "Poppins",
            "OpenDyslexic",
            "Cursive",
            "AccessibleDfA",
            "IA Writer Duospace"
        )
        val currentFont = PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, "Default")
        val fontIdToName = mutableMapOf<Int, String>()
        binding.fontChipGroup.removeAllViews()
        var selectedFontChipId = View.NO_ID
        fontLabels.forEach { name ->
            val chip = makeFilterChip(name)
            fontIdToName[chip.id] = name
            if (name == currentFont) selectedFontChipId = chip.id
            binding.fontChipGroup.addView(chip)
        }
        if (selectedFontChipId != View.NO_ID) {
            binding.fontChipGroup.check(selectedFontChipId)
        } else if (fontIdToName.isNotEmpty()) {
            binding.fontChipGroup.check(fontIdToName.keys.first())
        }
        var fontDebounceJob: Job? = null
        binding.fontChipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val newFont = checkedIds.firstOrNull()?.let(fontIdToName::get) ?: return@setOnCheckedStateChangeListener
            val savedFont = PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, "Default")
            if (newFont != savedFont) {
                PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, newFont)
                fontDebounceJob?.cancel()
                fontDebounceJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                    delay(100)
                    activity.applySettings()
                }
            }
        }

        // Font Size
        val currentFontSize = PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, 100)
        binding.fontSize.setText(currentFontSize.toString())
        binding.fontSize.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = binding.fontSize.text.toString().toIntOrNull() ?: 100
                val clamped = value.coerceIn(50, 300)
                PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, clamped)
                binding.fontSize.setText(clamped.toString())
                activity.applySettings()
            }
        }
        binding.incrementFontSize.setOnClickListener {
            val value = binding.fontSize.text.toString().toIntOrNull() ?: 100
            val newValue = (value + 5).coerceAtMost(300)
            PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, newValue)
            binding.fontSize.setText(newValue.toString())
            activity.applySettings()
        }
        binding.decrementFontSize.setOnClickListener {
            val value = binding.fontSize.text.toString().toIntOrNull() ?: 100
            val newValue = (value - 5).coerceAtLeast(50)
            PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, newValue)
            binding.fontSize.setText(newValue.toString())
            activity.applySettings()
        }

        binding.useOledTheme.isChecked = settings.useOledTheme
        binding.useOledTheme.setOnCheckedChangeListener { _, isChecked ->
            settings.useOledTheme = isChecked
            activity.applySettings()
        }

        val isBoldFont = PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_BOLD_FONT, false)
        binding.boldFont.isChecked = isBoldFont
        binding.boldFont.setOnCheckedChangeListener { _, isChecked ->
            PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_BOLD_FONT, isChecked)
            activity.applySettings()
        }
        val layoutButtonIds = listOf(
            R.id.paged,
            R.id.continuous
        )

        binding.layoutText.text = settings.layout.string
        binding.novelLayoutToggle.check(
            layoutButtonIds.getOrElse(settings.layout.ordinal) { R.id.paged }
        )

        binding.novelLayoutToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val index = layoutButtonIds.indexOf(checkedId)
            if (index < 0) return@addOnButtonCheckedListener
            val newLayout = CurrentNovelReaderSettings.Layouts[index]
                ?: CurrentNovelReaderSettings.Layouts.PAGED
            if (newLayout != settings.layout) {
                settings.layout = newLayout
                binding.layoutText.text = settings.layout.string
                activity.applySettings()
            }
        }

        val dualButtonIds = listOf(
            R.id.dualNo,
            R.id.dualAuto,
            R.id.dualForce
        )

        binding.dualPageText.text = settings.dualPageMode.toString()
        binding.novelDualPageToggle.check(
            dualButtonIds.getOrElse(settings.dualPageMode.ordinal) { R.id.dualAuto }
        )

        binding.novelDualPageToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val index = dualButtonIds.indexOf(checkedId)
            if (index < 0) return@addOnButtonCheckedListener
            val newMode = CurrentReaderSettings.DualPageModes[index]
                ?: CurrentReaderSettings.DualPageModes.Automatic
            if (newMode != settings.dualPageMode) {
                settings.dualPageMode = newMode
                binding.dualPageText.text = settings.dualPageMode.toString()
                activity.applySettings()
            }
        }

        binding.lineHeight.setText(settings.lineHeight.toString())
        binding.lineHeight.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = binding.lineHeight.text.toString().toFloatOrNull() ?: 1.4f
                settings.lineHeight = value
                binding.lineHeight.setText(value.toString())
                activity.applySettings()
            }
        }

        binding.incrementLineHeight.setOnClickListener {
            val value = binding.lineHeight.text.toString().toFloatOrNull() ?: 1.4f
            val newValue = Math.round((value + 0.1f) * 10f) / 10f
            settings.lineHeight = newValue
            binding.lineHeight.setText(settings.lineHeight.toString())
            activity.applySettings()
        }

        binding.decrementLineHeight.setOnClickListener {
            val value = binding.lineHeight.text.toString().toFloatOrNull() ?: 1.4f
            val newValue = (Math.round((value - 0.1f) * 10f) / 10f).coerceAtLeast(0.5f)
            settings.lineHeight = newValue
            binding.lineHeight.setText(settings.lineHeight.toString())
            activity.applySettings()
        }

        binding.margin.setText(settings.margin.toString())
        binding.margin.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = binding.margin.text.toString().toFloatOrNull() ?: 0.06f
                settings.margin = value
                binding.margin.setText(value.toString())
                activity.applySettings()
            }
        }

        binding.incrementMargin.setOnClickListener {
            val value = binding.margin.text.toString().toFloatOrNull() ?: 0.06f
            val step = if (value < 0.4f) 0.01f else 0.1f
            val factor = if (value < 0.4f) 100f else 10f
            val newValue = Math.round((value + step) * factor) / factor
            settings.margin = newValue
            binding.margin.setText(settings.margin.toString())
            activity.applySettings()
        }

        binding.decrementMargin.setOnClickListener {
            val value = binding.margin.text.toString().toFloatOrNull() ?: 0.06f
            val step = if (value <= 0.4f) 0.01f else 0.1f
            val factor = if (value <= 0.4f) 100f else 10f
            val newValue = (Math.round((value - step) * factor) / factor).coerceAtLeast(0.01f)
            settings.margin = newValue
            binding.margin.setText(settings.margin.toString())
            activity.applySettings()
        }

        binding.maxInlineSize.setText(settings.maxInlineSize.toString())
        binding.maxInlineSize.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = binding.maxInlineSize.text.toString().toIntOrNull() ?: 720
                settings.maxInlineSize = value
                binding.maxInlineSize.setText(value.toString())
                activity.applySettings()
            }
        }

        binding.incrementMaxInlineSize.setOnClickListener {
            val value = binding.maxInlineSize.text.toString().toIntOrNull() ?: 720
            settings.maxInlineSize = value + 10
            binding.maxInlineSize.setText(settings.maxInlineSize.toString())
            activity.applySettings()
        }

        binding.decrementMaxInlineSize.setOnClickListener {
            val value = binding.maxInlineSize.text.toString().toIntOrNull() ?: 720
            settings.maxInlineSize = value - 10
            binding.maxInlineSize.setText(settings.maxInlineSize.toString())
            activity.applySettings()
        }

        binding.maxBlockSize.setText(settings.maxBlockSize.toString())
        binding.maxBlockSize.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = binding.maxBlockSize.text.toString().toIntOrNull() ?: 720
                settings.maxBlockSize = value
                binding.maxBlockSize.setText(value.toString())
                activity.applySettings()
            }

        }
        binding.incrementMaxBlockSize.setOnClickListener {
            val value = binding.maxBlockSize.text.toString().toIntOrNull() ?: 720
            settings.maxBlockSize = value + 10
            binding.maxBlockSize.setText(settings.maxBlockSize.toString())
            activity.applySettings()
        }

        binding.decrementMaxBlockSize.setOnClickListener {
            val value = binding.maxBlockSize.text.toString().toIntOrNull() ?: 720
            settings.maxBlockSize = value - 10
            binding.maxBlockSize.setText(settings.maxBlockSize.toString())
            activity.applySettings()
        }

        binding.useDarkTheme.isChecked = settings.useDarkTheme
        binding.useDarkTheme.setOnCheckedChangeListener { _, isChecked ->
            settings.useDarkTheme = isChecked
            activity.applySettings()
        }

        binding.keepScreenOn.isChecked = settings.keepScreenOn
        binding.keepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            settings.keepScreenOn = isChecked
            activity.applySettings()
        }

        binding.volumeButton.isChecked = settings.volumeButtons
        binding.volumeButton.setOnCheckedChangeListener { _, isChecked ->
            settings.volumeButtons = isChecked
            activity.applySettings()
        }

        val autoScrollEnabled = PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL, false)
        binding.autoScrollSwitch.isChecked = autoScrollEnabled
        binding.autoScrollSwitch.setOnCheckedChangeListener { _, isChecked ->
            PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL, isChecked)
            if (isChecked && settings.layout == CurrentNovelReaderSettings.Layouts.PAGED) {
                settings.layout = CurrentNovelReaderSettings.Layouts.SCROLLED
                binding.layoutText.text = settings.layout.string
                binding.novelLayoutToggle.check(R.id.continuous)
            }
            activity.applySettings()
        }

        val autoScrollSpeed = PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL_SPEED, 3f).toFloat()
        binding.autoScrollSpeedSlider.value = autoScrollSpeed.coerceIn(0.5f, 10f)
        binding.autoScrollSpeedText.text = "${autoScrollSpeed}x"
        binding.autoScrollSpeedSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL_SPEED, value)
                binding.autoScrollSpeedText.text = "${value}x"
                activity.autoScroll.speed = value
            }
        }
    }


    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }


    companion object {
        fun newInstance() = NovelReaderSettingsDialogFragment()
        const val TAG = "NovelReaderSettingsDialogFragment"
    }
}
