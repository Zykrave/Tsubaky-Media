package ani.dantotsu.settings.screens

import android.app.Activity
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemUpscalerModelBinding
import ani.dantotsu.databinding.SheetUpscalerBinding
import ani.dantotsu.media.anime.player.ActiveVideoPipeline
import ani.dantotsu.media.anime.player.UpscalerConfig
import ani.dantotsu.media.anime.player.VulkanLibmpv
import ani.dantotsu.media.anime.player.upscaler.CunnyUpscalerProvider
import ani.dantotsu.media.anime.player.upscaler.GpuInfo
import ani.dantotsu.media.anime.player.upscaler.UpscalerAuto
import ani.dantotsu.media.anime.player.upscaler.UpscalerAutoStatus
import ani.dantotsu.media.anime.player.upscaler.UpscalerGpuTable
import ani.dantotsu.media.anime.player.upscaler.UpscalerMenuModel
import ani.dantotsu.media.anime.player.upscaler.UpscalerMenuModel.Kind
import ani.dantotsu.media.anime.player.upscaler.UpscalerProvider
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors

/**
 * Settings > Player > Upscaler: M3 Expressive sheet with a connected Off | Auto | Manual
 * segment group, a single Sharpen switch (replacing 5 duplicate radio rows), and a grouped
 * SettingsCards list of the 8 CuNNy models.
 */
internal object UpscalerMenu {
    private const val DISABLED_ALPHA = 0.38f

    private fun vulkan(): UpscalerMenuModel.Vulkan = when {
        !BuildConfig.LIBMPV_VULKAN -> UpscalerMenuModel.Vulkan.NOT_IN_BUILD
        !VulkanLibmpv.supported -> UpscalerMenuModel.Vulkan.NOT_ON_DEVICE
        VulkanLibmpv.failed -> UpscalerMenuModel.Vulkan.FAILED
        else -> UpscalerMenuModel.Vulkan.RUNNING
    }

    private fun entries(provider: UpscalerProvider?) =
        UpscalerMenuModel.entries(provider?.isAvailable() == true, vulkan())

    private fun stored() =
        PrefManager.getVal<String>(PrefName.UpscalerProviderId) to PrefManager.getVal<String>(PrefName.UpscalerProfileId)

    /** Model Auto runs now, or would start with on this GPU; null = Off. */
    private fun autoModel(provider: UpscalerProvider?): String? {
        UpscalerAutoStatus.model?.let { return it.takeIf { m -> m != UpscalerAuto.OFF } }
        val gpu = GpuInfo.renderer
        val available = provider?.takeIf { it.isAvailable() }?.profiles()?.map { it.id }.orEmpty()
        return UpscalerAuto.start(
            UpscalerGpuTable.startModel(gpu), vulkan() == UpscalerMenuModel.Vulkan.RUNNING, available,
            UpscalerAuto.decodeCap(PrefManager.getVal(PrefName.UpscalerAutoCap), gpu),
        )
    }

    private fun label(c: Context, e: UpscalerMenuModel.Entry): String = when (e.kind) {
        Kind.OFF -> c.getString(R.string.upscaler_off)
        Kind.AUTO -> c.getString(R.string.upscaler_auto)
        Kind.MODEL -> modelName(c, e.profileId)
        Kind.SHARPEN -> c.getString(R.string.upscaler_sharpen_name, modelName(c, UpscalerMenuModel.modelOf(e.profileId)))
    }

    private fun modelName(c: Context, id: String) = when (id) {
        "fast" -> c.getString(R.string.upscaler_fast)
        "balanced" -> c.getString(R.string.upscaler_balanced)
        "quality" -> c.getString(R.string.upscaler_quality)
        else -> id
    }

    private fun detail(id: String) = when (id) {
        "fast" -> R.string.upscaler_fast_desc
        "balanced" -> R.string.upscaler_balanced_desc
        "quality" -> R.string.upscaler_quality_desc
        "2x12" -> R.string.upscaler_2x12_desc
        "3x12" -> R.string.upscaler_3x12_desc
        "4x12" -> R.string.upscaler_4x12_desc
        "4x16" -> R.string.upscaler_4x16_desc
        "4x24" -> R.string.upscaler_4x24_desc
        else -> null
    }

    /** Row value: "Auto (2x12)", "Balanced", "Off". */
    fun currentLabel(c: Context, provider: UpscalerProvider?): String {
        val list = entries(provider)
        val (providerId, profileId) = stored()
        val e = list[UpscalerMenuModel.selectedIndex(list, providerId, profileId)]
        if (e.kind != Kind.AUTO) return label(c, e)
        val model = autoModel(provider)?.let { modelName(c, it) } ?: c.getString(R.string.upscaler_off)
        return c.getString(R.string.upscaler_auto_value, model)
    }

    fun show(host: SettingsHost, provider: UpscalerProvider?) {
        val c = host.activity
        if (c.isFinishing || c.isDestroyed) return
        val list = entries(provider)
        val bundleAvailable = list.size > 1
        if (!bundleAvailable) snackString(c.getString(R.string.upscaler_unavailable))

        val models = list.filter { it.kind == Kind.MODEL }
        val sharpenIds = list.filter { it.kind == Kind.SHARPEN && it.enabled }
            .map { UpscalerMenuModel.modelOf(it.profileId) }.toSet()

        val (storedProvider, storedProfile) = stored()
        val currentEntry = list[UpscalerMenuModel.selectedIndex(list, storedProvider, storedProfile)]
        var selectedBaseModel = when (currentEntry.kind) {
            Kind.MODEL -> currentEntry.profileId
            Kind.SHARPEN -> UpscalerMenuModel.modelOf(currentEntry.profileId)
            else -> models.firstOrNull { it.enabled && it.profileId == "balanced" }?.profileId
                ?: models.firstOrNull { it.enabled }?.profileId
                ?: "fast"
        }
        var sharpenOn = currentEntry.kind == Kind.SHARPEN

        val dialog = BottomSheetDialog(c)
        val b = SheetUpscalerBinding.inflate(LayoutInflater.from(c))
        dialog.setContentView(b.root)
        dialog.setTitle(c.getString(R.string.upscaler))

        val baseBottom = b.root.paddingBottom
        b.root.updatePadding(bottom = baseBottom + ani.dantotsu.navBarHeight)
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val sysBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = baseBottom + maxOf(sysBottom, ani.dantotsu.navBarHeight))
            insets
        }

        val autoNow = autoModel(provider)?.let { modelName(c, it) } ?: c.getString(R.string.upscaler_off)
        SettingsCards.apply(b.upscalerAutoCard, first = true, last = true, topMarginDp = 12, onSheet = true)
        SettingsCards.apply(b.upscalerSharpenRow, first = true, last = true, onSheet = true)

        val vkNote = when (vulkan()) {
            UpscalerMenuModel.Vulkan.RUNNING -> null
            UpscalerMenuModel.Vulkan.NOT_IN_BUILD -> c.getString(R.string.upscaler_vulkan_not_in_build)
            UpscalerMenuModel.Vulkan.NOT_ON_DEVICE -> c.getString(R.string.upscaler_vulkan_not_on_device)
            UpscalerMenuModel.Vulkan.FAILED -> c.getString(R.string.upscaler_vulkan_failed_note)
        }.takeIf { bundleAvailable }
        b.upscalerNote.isVisible = !vkNote.isNullOrBlank()
        b.upscalerNoteText.text = vkNote

        val selectedFill = MaterialColors.getColor(
            b.root, com.google.android.material.R.attr.colorSecondaryContainer, 0
        )
        val onSelected = MaterialColors.getColor(
            b.root, com.google.android.material.R.attr.colorOnSecondaryContainer, 0
        )
        val onSurface = MaterialColors.getColor(
            b.root, com.google.android.material.R.attr.colorOnSurface, 0
        )
        val onSurfaceVar = MaterialColors.getColor(
            b.root, com.google.android.material.R.attr.colorOnSurfaceVariant, 0
        )

        fun applyChoice(providerId: String, profileId: String) {
            PrefManager.setVal(PrefName.UpscalerProviderId, providerId)
            PrefManager.setVal(PrefName.UpscalerProfileId, profileId)
            if (profileId == UpscalerAuto.PROFILE_ID) {
                PrefManager.setVal(PrefName.UpscalerAutoCap, "")
            }
            ActiveVideoPipeline.refreshFromPrefs()
            host.refresh()
        }

        fun syncSharpenRow() {
            val canSharpen = selectedBaseModel in sharpenIds
            b.upscalerSharpenRow.isEnabled = canSharpen
            b.upscalerSharpenRow.alpha = if (canSharpen) 1f else DISABLED_ALPHA
            b.upscalerSharpenSwitch.isEnabled = canSharpen
            b.upscalerSharpenSwitch.setOnCheckedChangeListener(null)
            b.upscalerSharpenSwitch.isChecked = canSharpen && sharpenOn
            b.upscalerSharpenSwitch.setOnCheckedChangeListener { switchView, checked ->
                switchView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                sharpenOn = checked
                val effectiveProfile = if (checked && selectedBaseModel in sharpenIds) {
                    "$selectedBaseModel-ds"
                } else {
                    selectedBaseModel
                }
                applyChoice(CunnyUpscalerProvider.ID, effectiveProfile)
            }
        }

        val modelBindings = ArrayList<Pair<UpscalerMenuModel.Entry, ItemUpscalerModelBinding>>()
        fun renderModels() {
            modelBindings.forEachIndexed { idx, (entry, row) ->
                val isSelected = entry.enabled && entry.profileId == selectedBaseModel
                SettingsCards.apply(
                    row.root,
                    first = idx == 0,
                    last = idx == modelBindings.lastIndex,
                    fillColor = if (isSelected && selectedFill != 0) selectedFill else null,
                    onSheet = true,
                )
                row.upscalerModelName.setTextColor(if (isSelected && onSelected != 0) onSelected else onSurface)
                row.upscalerModelDesc.setTextColor(if (isSelected && onSelected != 0) onSelected else onSurfaceVar)
                row.upscalerModelCheck.isVisible = isSelected
                row.root.alpha = if (entry.enabled) 1f else DISABLED_ALPHA
                row.root.isEnabled = entry.enabled
            }
            syncSharpenRow()
        }

        val inflater = LayoutInflater.from(c)
        models.forEach { entry ->
            val row = ItemUpscalerModelBinding.inflate(inflater, b.upscalerModelList, false)
            row.upscalerModelName.text = modelName(c, entry.profileId)
            val desc = detail(entry.profileId)?.let(c::getString)
            row.upscalerModelDesc.isVisible = !desc.isNullOrBlank()
            row.upscalerModelDesc.text = desc
            row.root.setOnClickListener {
                if (!entry.enabled) return@setOnClickListener
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                selectedBaseModel = entry.profileId
                if (selectedBaseModel !in sharpenIds) sharpenOn = false
                val effectiveProfile = if (sharpenOn) "$selectedBaseModel-ds" else selectedBaseModel
                applyChoice(CunnyUpscalerProvider.ID, effectiveProfile)
                renderModels()
            }
            b.upscalerModelList.addView(row.root)
            modelBindings += entry to row
        }

        b.upscalerSharpenRow.setOnClickListener {
            if (b.upscalerSharpenSwitch.isEnabled) b.upscalerSharpenSwitch.toggle()
        }

        b.upscalerModeAuto.isEnabled = bundleAvailable
        b.upscalerModeManual.isEnabled = bundleAvailable

        fun updateModeViews(checkedId: Int) {
            when (checkedId) {
                R.id.upscalerModeOff -> {
                    b.upscalerAutoCard.isVisible = true
                    b.upscalerAutoActive.text = c.getString(R.string.upscaler_off)
                    b.upscalerAutoSummary.text = "Standard playback · lowest battery use"
                    b.upscalerManualScroll.isVisible = false
                }
                R.id.upscalerModeAuto -> {
                    b.upscalerAutoCard.isVisible = true
                    b.upscalerAutoActive.text = "Active: $autoNow"
                    b.upscalerAutoSummary.text = c.getString(R.string.upscaler_auto_desc)
                    b.upscalerManualScroll.isVisible = false
                }
                else -> {
                    b.upscalerAutoCard.isVisible = false
                    b.upscalerManualScroll.isVisible = true
                    renderModels()
                }
            }
        }

        val initialCheckedId = when (currentEntry.kind) {
            Kind.OFF -> R.id.upscalerModeOff
            Kind.AUTO -> R.id.upscalerModeAuto
            Kind.MODEL, Kind.SHARPEN -> R.id.upscalerModeManual
        }
        b.upscalerModeGroup.check(initialCheckedId)
        updateModeViews(initialCheckedId)

        b.upscalerModeGroup.addOnButtonCheckedListener { group, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            group.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            updateModeViews(checkedId)
            when (checkedId) {
                R.id.upscalerModeOff -> applyChoice(UpscalerConfig.OFF_PROVIDER_ID, "")
                R.id.upscalerModeAuto -> applyChoice(CunnyUpscalerProvider.ID, UpscalerAuto.PROFILE_ID)
                R.id.upscalerModeManual -> {
                    val effectiveProfile = if (sharpenOn && selectedBaseModel in sharpenIds) {
                        "$selectedBaseModel-ds"
                    } else {
                        selectedBaseModel
                    }
                    applyChoice(CunnyUpscalerProvider.ID, effectiveProfile)
                }
            }
        }

        val metrics = c.resources.displayMetrics
        dialog.behavior.apply {
            maxHeight = (metrics.heightPixels * 0.85f).toInt()
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
    }
}
