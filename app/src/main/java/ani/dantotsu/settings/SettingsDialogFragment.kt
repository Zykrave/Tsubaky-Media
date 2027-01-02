package ani.dantotsu.settings

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.SpecialUsers
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.BottomSheetSettingsBinding
import ani.dantotsu.download.anime.OfflineAnimeFragment
import ani.dantotsu.download.manga.OfflineMangaFragment
import ani.dantotsu.home.AnimeFragment
import ani.dantotsu.home.HomeFragment
import ani.dantotsu.home.LoginFragment
import ani.dantotsu.home.MangaFragment
import ani.dantotsu.home.NoInternet
import ani.dantotsu.incognitoNotification
import ani.dantotsu.loadImage
import ani.dantotsu.offline.LocalFragment
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.others.GradientRingDrawable
import ani.dantotsu.others.SpringInterpolator
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import eu.kanade.tachiyomi.util.system.getSerializableCompat

class SettingsDialogFragment : BottomSheetDialogFragment() {
    private var _binding: BottomSheetSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var pageType: PageType
    // what the pages below were built for; they follow when the sheet closes
    private var shownRescue = false
    private var shownOffline = false
    private var leaving = false
    private val tileAnimators = HashMap<View, ValueAnimator>()
    private var avatarRingDrawable: GradientRingDrawable? = null
    private var hasAvatarPhoto = false
    private var currentRescue = false

    private class ModeTile(
        val card: MaterialCardView,
        val icon: ImageView,
        val label: TextView,
        var checked: Boolean = false,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageType = arguments?.getSerializableCompat("pageType") as? PageType ?: PageType.HOME
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val isRescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        val isOfflineMode: Boolean = PrefManager.getVal(PrefName.OfflineMode)
        shownRescue = savedInstanceState?.getBoolean(STATE_RESCUE) ?: isRescueMode
        shownOffline = savedInstanceState?.getBoolean(STATE_OFFLINE) ?: isOfflineMode

        listOf(
            binding.settingsActivity,
            binding.settingsExtensionSettings,
            binding.settingsThemes,
            binding.settingsDownloadQueue,
            binding.settingsSettings,
        ).let { rows ->
            rows.forEachIndexed { i, row ->
                SettingsCards.applyToButton(row, i == 0, i == rows.lastIndex, topMarginDp = 12)
            }
        }

        binding.settingsLogout.setOnClickListener {
            val hostActivity = requireActivity()
            val fm = parentFragmentManager
            val inRescue: Boolean = PrefManager.getVal(PrefName.RescueMode)
            ani.dantotsu.others.CustomBottomDialog.newInstance().apply {
                setTitleText(hostActivity.getString(R.string.logout))
                setMessage(hostActivity.getString(R.string.logout_confirm))
                setNegativeButton(hostActivity.getString(R.string.cancel)) { dismiss() }
                setPositiveButton(hostActivity.getString(R.string.logout)) {
                    dismiss()
                    leaving = true
                    if (inRescue) MAL.removeSavedToken() else Anilist.removeSavedToken()
                    startMainActivity(hostActivity)
                }
                show(fm, "logout_confirm")
            }
        }
        binding.settingsLogin.setText(R.string.account_login)
        binding.settingsLogin.setOnClickListener {
            val host = activity ?: return@setOnClickListener
            leaving = true
            dismiss()
            if (PrefManager.getVal(PrefName.RescueMode)) MAL.loginIntent(host)
            else Anilist.loginIntent(host)
        }
        bindService(isRescueMode, isOfflineMode)

        binding.settingsProfileArea.setOnClickListener {
            if (PrefManager.getVal(PrefName.RescueMode)) {
                val malUsername = MAL.username
                if (!malUsername.isNullOrBlank()) {
                    openLinkInCustomTab("https://myanimelist.net/profile/$malUsername")
                } else if (MAL.token == null) {
                    binding.settingsLogin.performClick()
                } else {
                    snackString(getString(R.string.rescue_mode_active))
                }
                return@setOnClickListener
            }
            if (Anilist.token == null) binding.settingsLogin.performClick()
            else open(Intent(requireContext(), ProfileActivity::class.java).putExtra("userId", Anilist.userid))
        }

        val incognitoTile = ModeTile(
            binding.settingsIncognito,
            binding.settingsIncognitoIcon,
            binding.settingsIncognitoLabel,
        )
        val rescueTile = ModeTile(
            binding.settingsRescueMode,
            binding.settingsRescueIcon,
            binding.settingsRescueLabel,
        )
        val offlineTile = ModeTile(
            binding.settingsDownloads,
            binding.settingsOfflineIcon,
            binding.settingsOfflineLabel,
        )

        applyTileState(incognitoTile, PrefManager.getVal(PrefName.Incognito), animate = false)
        applyTileState(rescueTile, isRescueMode, animate = false)
        applyTileState(offlineTile, isOfflineMode, animate = false)

        fun applyModeToggle(toggled: Mode, clickedView: View) {
            clickedView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val prev = ModeState(
                incognito = incognitoTile.checked,
                rescue = rescueTile.checked,
                offline = offlineTile.checked,
            )
            val next = nextModeState(prev, toggled)
            if (next.incognito != prev.incognito) {
                applyTileState(incognitoTile, next.incognito, animate = true)
                PrefManager.setVal(PrefName.Incognito, next.incognito)
                if (isAdded) incognitoNotification(requireContext())
            }
            if (next.rescue != prev.rescue) {
                applyTileState(rescueTile, next.rescue, animate = true)
                PrefManager.setVal(PrefName.RescueMode, next.rescue)
            }
            if (next.offline != prev.offline) {
                applyTileState(offlineTile, next.offline, animate = true)
                PrefManager.setVal(PrefName.OfflineMode, next.offline)
            }
            bindService(next.rescue, next.offline)
            // Switch tabs live in the background behind the open sheet when hosted in MainActivity.
            val main = activity as? MainActivity
            if (main != null && (next.rescue != shownRescue || next.offline != shownOffline)) {
                shownRescue = next.rescue
                shownOffline = next.offline
                main.serviceChanged()
            }
        }

        binding.settingsIncognito.setOnClickListener { v ->
            applyModeToggle(Mode.INCOGNITO, v)
        }

        // Works signed out: browsing uses public MAL data, a MAL account only adds lists and tracking.
        binding.settingsRescueMode.setOnClickListener { v ->
            applyModeToggle(Mode.RESCUE, v)
        }

        binding.settingsDownloads.setOnClickListener { v ->
            applyModeToggle(Mode.OFFLINE, v)
        }

        binding.settingsExtensionSettings.setSafeOnClickListener {
            open(Intent(activity, ExtensionsActivity::class.java))
        }

        binding.settingsThemes.setSafeOnClickListener {
            open(Intent(activity, ani.dantotsu.animethemes.ThemesActivity::class.java))
        }

        binding.settingsDownloadQueue.setSafeOnClickListener {
            open(Intent(activity, DownloadQueueActivity::class.java))
        }

        binding.settingsSettings.setSafeOnClickListener {
            open(Intent(activity, SettingsActivity::class.java))
        }

        binding.settingsActivity.setSafeOnClickListener {
            if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) {
                snackString(getString(R.string.offline_mode))
                return@setSafeOnClickListener
            }
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                snackString(getString(R.string.rescue_mode_active))
                return@setSafeOnClickListener
            }
            open(Intent(activity, FeedActivity::class.java))
        }
    }

    /** The account and the AniList-only entries, for the service in use. Those entries dim, so nothing moves. */
    private fun bindService(rescue: Boolean, offline: Boolean) {
        val onlineAniList = !rescue && !offline
        binding.settingsActivity.alpha = if (onlineAniList) 1f else DISABLED_ALPHA
        val signedIn = if (rescue) MAL.token != null else Anilist.token != null
        binding.settingsUsername.isVisible = signedIn
        binding.settingsProfileArrow.isVisible = signedIn
        binding.settingsLogin.isVisible = !signedIn
        binding.settingsLogout.isVisible = signedIn
        binding.settingsUsername.text = if (rescue) MAL.username ?: "MAL User" else Anilist.username
        val avatar = (if (rescue) MAL.avatar else Anilist.avatar).takeIf { signedIn }
        currentRescue = rescue
        hasAvatarPhoto = !avatar.isNullOrEmpty()
        if (!hasAvatarPhoto) {
            binding.settingsUserAvatar.scaleType = android.widget.ImageView.ScaleType.CENTER
            binding.settingsUserAvatar.setImageResource(R.drawable.ic_round_person_24)
        } else {
            binding.settingsUserAvatar.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            binding.settingsUserAvatar.loadImage(avatar)
        }
        applyAvatarAppearance()
    }

    private fun isDevRingEnabled(): Boolean {
        if (currentRescue) return false
        val userId = Anilist.userid
            ?: PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()
        return SpecialUsers.isDeveloper(userId)
    }

    private fun applyAvatarAppearance() {
        val avatarView = _binding?.settingsUserAvatar ?: return
        if (hasAvatarPhoto && isDevRingEnabled()) {
            val d = resources.displayMetrics.density
            val pad = kotlin.math.ceil(2f * d).toInt()
            avatarView.setPadding(pad, pad, pad, pad)
            avatarView.strokeWidth = 0f
            avatarView.background = null
            val ring = avatarRingDrawable ?: GradientRingDrawable(1.5f * d).also {
                avatarRingDrawable = it
            }
            avatarView.foreground = ring
            updateAvatarRingAnimation()
        } else {
            avatarRingDrawable?.stop()
            avatarView.foreground = null
            avatarView.background = null
            if (avatarView.layerType != View.LAYER_TYPE_NONE) {
                avatarView.setLayerType(View.LAYER_TYPE_NONE, null)
            }
            avatarView.setPadding(0, 0, 0, 0)
            avatarView.strokeWidth = 0f
        }
    }

    private fun updateAvatarRingAnimation() {
        val avatarView = _binding?.settingsUserAvatar ?: return
        val ring = avatarRingDrawable
        val active = ring != null && hasAvatarPhoto && isDevRingEnabled() && isResumed
        if (active) {
            val animate = animatorsEnabled(requireContext())
            val targetLayer = if (animate) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
            if (avatarView.layerType != targetLayer) {
                avatarView.setLayerType(targetLayer, null)
            }
            ring.start(animate = animate)
        } else {
            ring?.stop()
            if (avatarView.layerType != View.LAYER_TYPE_NONE) {
                avatarView.setLayerType(View.LAYER_TYPE_NONE, null)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateAvatarRingAnimation()
    }

    override fun onPause() {
        avatarRingDrawable?.stop()
        super.onPause()
    }

    private fun open(intent: Intent) {
        leaving = true
        startActivity(intent)
        dismiss()
    }

    /** Rescue and offline rebuild the pages below, so they wait until the sheet is closed. */
    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        val host = activity ?: return
        if (host.isChangingConfigurations || host.isFinishing || parentFragmentManager.isStateSaved) return
        val offline: Boolean = PrefManager.getVal(PrefName.OfflineMode)
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode) != shownRescue) {
            if (leaving || offline != shownOffline) MainActivity.accountChanged()
            else (host as? MainActivity)?.serviceChanged() ?: MainActivity.accountChanged()
        }
        // left for another page: the main page follows when it's shown again
        if (offline == shownOffline || leaving) return
        when (pageType) {
            PageType.ANIME -> NoInternet.switchTo(host, OfflineAnimeFragment::class.java)
            PageType.MANGA -> NoInternet.switchTo(host, OfflineMangaFragment::class.java)
            PageType.HOME -> NoInternet.switchTo(host, LocalFragment::class.java)
            PageType.OfflineANIME -> MainActivity.switchTo(host, AnimeFragment::class.java)
            PageType.OfflineMANGA -> MainActivity.switchTo(host, MangaFragment::class.java)
            PageType.OfflineHOME -> MainActivity.switchTo(
                host, if (Anilist.token != null) HomeFragment::class.java else LoginFragment::class.java
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_RESCUE, shownRescue)
        outState.putBoolean(STATE_OFFLINE, shownOffline)
    }

    private fun applyTileState(tile: ModeTile, checked: Boolean, animate: Boolean) {
        tile.checked = checked
        ViewCompat.setAccessibilityDelegate(tile.card, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfoCompat
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = tile.checked
            }
        })

        val d = resources.displayMetrics.density
        val targetRadius = (if (checked) TILE_ON_CORNER_DP else TILE_OFF_CORNER_DP) * d
        val targetBg = MaterialColors.getColor(
            tile.card,
            if (checked) com.google.android.material.R.attr.colorSecondaryContainer
            else com.google.android.material.R.attr.colorSurfaceContainerHighest
        )
        val targetFg = MaterialColors.getColor(
            tile.card,
            if (checked) com.google.android.material.R.attr.colorOnSecondaryContainer
            else com.google.android.material.R.attr.colorOnSurfaceVariant
        )

        tileAnimators.remove(tile.card)?.cancel()
        if (!animate || !tile.card.isLaidOut || !tile.card.isShown) {
            tile.card.radius = targetRadius
            tile.card.setCardBackgroundColor(targetBg)
            tile.icon.imageTintList = ColorStateList.valueOf(targetFg)
            tile.label.setTextColor(targetFg)
            return
        }

        val startRadius = tile.card.radius
        val startBg = tile.card.cardBackgroundColor.defaultColor
        val startFg = tile.label.currentTextColor
        val blend = ArgbEvaluator()
        val spring = SpringInterpolator(damping = 0.6f, stiffness = 800f)
        tileAnimators[tile.card] = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = spring.durationMs
            interpolator = spring
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val cf = f.coerceIn(0f, 1f)
                tile.card.radius = (startRadius + (targetRadius - startRadius) * f).coerceAtLeast(0f)
                tile.card.setCardBackgroundColor(blend.evaluate(cf, startBg, targetBg) as Int)
                val fg = blend.evaluate(cf, startFg, targetFg) as Int
                tile.icon.imageTintList = ColorStateList.valueOf(fg)
                tile.label.setTextColor(fg)
            }
            start()
        }
    }

    override fun onDestroyView() {
        avatarRingDrawable?.stop()
        avatarRingDrawable = null
        tileAnimators.values.forEach { it.cancel() }
        tileAnimators.clear()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TILE_OFF_CORNER_DP = 28f
        private const val TILE_ON_CORNER_DP = 16f
        private const val TILE_ANIM_MS = 240L
        private const val DISABLED_ALPHA = .38f
        private const val STATE_RESCUE = "shownRescue"
        private const val STATE_OFFLINE = "shownOffline"

        enum class Mode { INCOGNITO, RESCUE, OFFLINE }

        data class ModeState(
            val incognito: Boolean,
            val rescue: Boolean,
            val offline: Boolean,
        )

        /**
         * Offline mode is mutually exclusive with Rescue and Incognito (no network or tracking).
         * Rescue and Incognito can coexist (browse MAL without syncing progress).
         */
        internal fun nextModeState(current: ModeState, toggled: Mode): ModeState = when (toggled) {
            Mode.OFFLINE -> if (!current.offline) {
                ModeState(incognito = false, rescue = false, offline = true)
            } else {
                current.copy(offline = false)
            }
            Mode.RESCUE -> if (!current.rescue) {
                current.copy(rescue = true, offline = false)
            } else {
                current.copy(rescue = false)
            }
            Mode.INCOGNITO -> if (!current.incognito) {
                current.copy(incognito = true, offline = false)
            } else {
                current.copy(incognito = false)
            }
        }

        enum class PageType {
            MANGA, ANIME, HOME, OfflineMANGA, OfflineANIME, OfflineHOME
        }

        fun newInstance(pageType: PageType): SettingsDialogFragment {
            val fragment = SettingsDialogFragment()
            val args = Bundle()
            args.putSerializable("pageType", pageType)
            fragment.arguments = args
            return fragment
        }
    }
}
