package ani.dantotsu.media.anime.player

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.media.AudioManager
import android.media.AudioManager.STREAM_MUSIC
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.TextView
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.math.MathUtils.clamp
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.GesturesListener
import ani.dantotsu.R
import ani.dantotsu.circularReveal
import ani.dantotsu.dp
import ani.dantotsu.getCurrentBrightnessValue
import ani.dantotsu.hideSystemBars
import ani.dantotsu.others.ResettableTimer
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toPx
import com.google.android.material.slider.Slider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PlayerGestureManager(
    private val activity: AppCompatActivity,
    private val playerView: VideoPlayerView,
    private val exoBrightnessCont: View,
    private val exoVolumeCont: View,
    private val exoBrightness: Slider,
    private val exoVolume: Slider,
    private val getEngine: () -> PlaybackEngine?,
    private val isPlayerInitialized: () -> Boolean,
    private val onSeekCommitted: ((Long) -> Unit)? = null
) {

    private val handler = Handler(Looper.getMainLooper())
    var notchHeight = 0
        private set
    var sidePanelOpen: Boolean = false
    var onTapWhileSidePanelOpen: (() -> Unit)? = null
    var isLocked = false
    private var isSeeking = false
    private var isFastForwarding = false
    private var seekTimesF = 0
    private var seekTimesR = 0
    private var pendingSeekTargetMs = -1L
    private val seekTimerF = ResettableTimer()
    private val seekTimerR = ResettableTimer()

    private var fastForwardStartX = 0f
    private var fastForwardInitialSpeed = 1f
    private var lastFastForwardSpeed = 1f

    private val minLongPressSpeed = 0.25f
    private val maxLongPressSpeed = 4f
    private val dragSpeedSensitivity = 4f
    private val minSpeedUpdateDelta = 0.01f
    private val horizontalDeadZoneRatio = 0.03f

    private val temporarySpeed = TemporaryPlaybackSpeed(getEngine) { speed ->
        playerView.findViewById<TextView>(R.id.exo_fast_forward_text).apply {
            text = PlayerDisplayFormat.speed(speed)
            visibility = View.VISIBLE
        }
    }

    fun stopTemporarySpeed() {
        isFastForwarding = false
        temporarySpeed.stop()
        playerView.findViewById<TextView>(R.id.exo_fast_forward_text).visibility = View.GONE
    }

    fun updateNotchHeight(height: Int) {
        this.notchHeight = height
        checkNotch()
    }

    fun checkNotch() {
        if (notchHeight != 0) {
            val orientation = activity.resources.configuration.orientation
            playerView
                .findViewById<View>(R.id.exo_controller_margin)
                ?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                        marginStart = notchHeight
                        marginEnd = if (sidePanelOpen) 0 else notchHeight
                        topMargin = 0
                    } else {
                        topMargin = 0
                        marginStart = 0
                        marginEnd = 0
                    }
                }
            playerView.findViewById<View>(androidx.media3.ui.R.id.exo_buffering)?.translationY = 0f
            val edgeMargin = (10 * activity.resources.displayMetrics.density).toInt()
            exoBrightnessCont.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginEnd = if (orientation == Configuration.ORIENTATION_LANDSCAPE && !sidePanelOpen) {
                    maxOf(edgeMargin, notchHeight)
                } else {
                    edgeMargin
                }
            }
            exoVolumeCont.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    maxOf(edgeMargin, notchHeight)
                } else {
                    edgeMargin
                }
            }
        }
    }

    fun handleController() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode) {
            return
        }
        if (sidePanelOpen) {
            onTapWhileSidePanelOpen?.invoke()
            return
        }
        val overshoot = AnimationUtils.loadInterpolator(activity, R.anim.over_shoot)
        val controllerDuration = (300 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong()

        // A tap during the fade-out brings the controls back instead of fading them out again.
        if (playerView.isControllerFullyVisible && !playerView.isControllerHiding) {
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_controller), "alpha", 1f, 0f)
                .setDuration(controllerDuration).apply { setAutoCancel(true) }.start()
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_bottom_cont), "translationY", 0f, 128f).apply {
                setAutoCancel(true)
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_timeline_cont), "translationY", 0f, 128f).apply {
                setAutoCancel(true)
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_top_cont), "translationY", 0f, -128f).apply {
                setAutoCancel(true)
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            playerView.hideControllerAfter(controllerDuration)
        } else {
            checkNotch()
            playerView.showController()
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_controller), "alpha", 0f, 1f)
                .setDuration(controllerDuration).apply { setAutoCancel(true) }.start()
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_bottom_cont), "translationY", 128f, 0f).apply {
                setAutoCancel(true)
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_timeline_cont), "translationY", 128f, 0f).apply {
                setAutoCancel(true)
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(playerView.findViewById(R.id.exo_top_cont), "translationY", -128f, 0f).apply {
                setAutoCancel(true)
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
        }
    }

    fun seek(forward: Boolean, event: MotionEvent? = null) {
        val engine = getEngine() ?: return
        val seekTime = PrefManager.getVal<Int>(PrefName.SeekTime)
        val forwardText = playerView.findViewById<TextView>(R.id.exo_fast_forward_anim)
        val rewindText = playerView.findViewById<TextView>(R.id.exo_fast_rewind_anim)
        val fastForwardCard = playerView.findViewById<View>(R.id.exo_fast_forward)
        val fastRewindCard = playerView.findViewById<View>(R.id.exo_fast_rewind)

        val deltaMs = if (forward) seekTime * 1000L else -seekTime * 1000L
        val maxDur = engine.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        if (!isSeeking || pendingSeekTargetMs < 0L) {
            pendingSeekTargetMs = engine.positionMs.coerceAtLeast(0L)
        }
        pendingSeekTargetMs = (pendingSeekTargetMs + deltaMs).coerceIn(0L, maxDur)

        val (card, text) = if (forward) {
            val t = "+${seekTime * ++seekTimesF}"
            forwardText.text = t
            handler.post { engine.seekRelative(seekTime * 1000L) }
            fastForwardCard to forwardText
        } else {
            val t = "-${seekTime * ++seekTimesR}"
            rewindText.text = t
            handler.post { engine.seekRelative(-seekTime * 1000L) }
            fastRewindCard to rewindText
        }

        val showCardAnim = ObjectAnimator.ofFloat(card, "alpha", 0f, 1f).setDuration(300)
        val showTextAnim = ObjectAnimator.ofFloat(text, "alpha", 0f, 1f).setDuration(150)

        fun startAnim() {
            showTextAnim.start()
            (text.compoundDrawables[1] as? Animatable)?.apply {
                if (!isRunning) start()
            }
            if (!isSeeking && event != null) {
                playerView.hideController()
                card.circularReveal(event.x.toInt(), event.y.toInt(), !forward, 800)
                showCardAnim.start()
            }
        }

        fun stopAnim() {
            handler.post {
                showCardAnim.cancel()
                showTextAnim.cancel()
                ObjectAnimator.ofFloat(card, "alpha", card.alpha, 0f).setDuration(150).start()
                ObjectAnimator.ofFloat(text, "alpha", 1f, 0f).setDuration(150).start()
            }
        }

        startAnim()
        isSeeking = true

        if (forward) {
            seekTimerR.reset(
                {
                    val committedTarget = pendingSeekTargetMs
                    pendingSeekTargetMs = -1L
                    isSeeking = false
                    stopAnim()
                    seekTimesF = 0
                    if (committedTarget >= 0L) {
                        handler.post { onSeekCommitted?.invoke(committedTarget) }
                    }
                },
                850
            )
        } else {
            seekTimerF.reset(
                {
                    val committedTarget = pendingSeekTargetMs
                    pendingSeekTargetMs = -1L
                    isSeeking = false
                    stopAnim()
                    seekTimesR = 0
                    if (committedTarget >= 0L) {
                        handler.post { onSeekCommitted?.invoke(committedTarget) }
                    }
                },
                850
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun initGestures() {
        val audioManager = activity.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val gestureSpeed = (300 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong()

        val brightnessRunnable = Runnable {
            if (exoBrightnessCont.visibility == View.VISIBLE) {
                val currentAlpha = exoBrightnessCont.alpha
                if (currentAlpha > 0f) {
                    val anim = ObjectAnimator.ofFloat(exoBrightnessCont, "alpha", currentAlpha, 0f)
                    anim.duration = gestureSpeed
                    anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            exoBrightnessCont.visibility = View.GONE
                            exoBrightnessCont.alpha = 1f
                            checkNotch()
                        }
                    })
                    anim.start()
                } else {
                    exoBrightnessCont.visibility = View.GONE
                    exoBrightnessCont.alpha = 1f
                    checkNotch()
                }
            }
        }

        val volumeRunnable = Runnable {
            if (exoVolumeCont.visibility == View.VISIBLE) {
                val currentAlpha = exoVolumeCont.alpha
                if (currentAlpha > 0f) {
                    val anim = ObjectAnimator.ofFloat(exoVolumeCont, "alpha", currentAlpha, 0f)
                    anim.duration = gestureSpeed
                    anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            exoVolumeCont.visibility = View.GONE
                            exoVolumeCont.alpha = 1f
                            checkNotch()
                        }
                    })
                    anim.start()
                } else {
                    exoVolumeCont.visibility = View.GONE
                    exoVolumeCont.alpha = 1f
                    checkNotch()
                }
            }
        }

        fun brightnessHide() {
            handler.removeCallbacks(brightnessRunnable)
            handler.postDelayed(brightnessRunnable, 3000)
        }

        fun volumeHide() {
            handler.removeCallbacks(volumeRunnable)
            handler.postDelayed(volumeRunnable, 3000)
        }

        exoBrightnessCont.visibility = View.GONE
        exoVolumeCont.visibility = View.GONE

        playerView.setControllerVisibilityListener { visibility ->
            if (visibility == View.GONE) {
                activity.hideSystemBars()
                brightnessHide()
                volumeHide()
            }
        }

        playerView.findViewById<View>(R.id.exo_full_area)?.setOnClickListener {
            handleController()
        }

        if (!PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
            playerView.findViewById<View>(R.id.exo_fast_forward_button_cont)?.visibility = View.VISIBLE
            playerView.findViewById<View>(R.id.exo_fast_rewind_button_cont)?.visibility = View.VISIBLE
            playerView.findViewById<View>(R.id.exo_fast_forward_button)?.setOnClickListener {
                if (isPlayerInitialized()) seek(true)
            }
            playerView.findViewById<View>(R.id.exo_fast_rewind_button)?.setOnClickListener {
                if (isPlayerInitialized()) seek(false)
            }
        }

        if (PrefManager.getVal<Boolean>(PrefName.Gestures) || PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
            fun doubleTap(forward: Boolean, event: MotionEvent) {
                if (!isLocked && isPlayerInitialized() && PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
                    seek(forward, event)
                }
            }

            exoBrightness.valueFrom = 0f
            exoBrightness.valueTo = 1f
            val initialExtraDim = PrefManager.getVal<Boolean>(PrefName.ExtraDimEnabled)
            val initialNorm = getCurrentBrightnessValue(activity)
                .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
            exoBrightness.value = ExtraDimBrightness.sliderLevelFromBrightness(initialNorm, initialExtraDim)
            exoBrightness.addOnChangeListener { _, value, _ ->
                applyBrightnessLevel(value)
                brightnessHide()
            }

            val volumeMax = audioManager.getStreamMaxVolume(STREAM_MUSIC)
            fun maxVolumeSliderValue(): Float {
                val boostCap = PrefManager.getVal<Int>(PrefName.VolumeBoostCap).coerceIn(0, 100)
                return 10f + (boostCap / 10f)
            }
            fun syncVolumeSliderBounds(): Float {
                val maxSliderVal = maxVolumeSliderValue()
                if (exoVolume.value > maxSliderVal) {
                    exoVolume.value = maxSliderVal
                    if (maxSliderVal <= 10f) {
                        getEngine()?.setSoftwareVolume(100.0)
                    }
                }
                if (exoVolume.valueTo != maxSliderVal) {
                    exoVolume.valueTo = maxSliderVal
                }
                return maxSliderVal
            }

            syncVolumeSliderBounds()
            exoVolume.value = if (volumeMax > 0) {
                (audioManager.getStreamVolume(STREAM_MUSIC).toFloat() / volumeMax * 10f)
                    .takeIf { it.isFinite() }?.coerceIn(0f, 10f) ?: 0f
            } else {
                0f
            }

            exoVolume.addOnChangeListener { _, value, _ ->
                val boostCap = PrefManager.getVal<Int>(PrefName.VolumeBoostCap).coerceIn(0, 100)
                val safeValue = value.takeIf { !it.isNaN() } ?: 0f
                if (safeValue <= 10f) {
                    val volume = (safeValue / 10f * volumeMax).roundToInt()
                    audioManager.setStreamVolume(STREAM_MUSIC, volume, 0)
                    getEngine()?.setSoftwareVolume(100.0)
                } else {
                    audioManager.setStreamVolume(STREAM_MUSIC, volumeMax, 0)
                    val mpvPercent = (safeValue * 10f).toDouble().coerceAtMost(100.0 + boostCap)
                    getEngine()?.setSoftwareVolume(mpvPercent)
                }
                volumeHide()
            }

            fun fastForward(event: MotionEvent) {
                // The lock blocks changing things in the player, speed included.
                if (isLocked) return
                val engine = getEngine() ?: return
                isFastForwarding = true
                fastForwardStartX = event.rawX
                fastForwardInitialSpeed = clamp(engine.playbackSpeed * 2f, minLongPressSpeed, maxLongPressSpeed)
                temporarySpeed.start(fastForwardInitialSpeed)
                lastFastForwardSpeed = fastForwardInitialSpeed
            }

            fun updateFastForwardSpeed(event: MotionEvent) {
                if (getEngine() == null) return
                if (!isFastForwarding) return
                val width = playerView.width.toFloat().takeIf { it > 0f } ?: return
                val deltaX = event.rawX - fastForwardStartX
                if (abs(deltaX) < width * horizontalDeadZoneRatio) return
                val deltaRatio = deltaX / width
                val targetSpeed = clamp(
                    fastForwardInitialSpeed + (deltaRatio * dragSpeedSensitivity),
                    minLongPressSpeed,
                    maxLongPressSpeed
                )
                if (abs(targetSpeed - lastFastForwardSpeed) < minSpeedUpdateDelta) return
                temporarySpeed.update(targetSpeed)
                lastFastForwardSpeed = targetSpeed
            }

            fun stopFastForward() {
                stopTemporarySpeed()
            }

            fun attachSideGestureArea(
                areaId: Int,
                forward: Boolean,
                slider: com.google.android.material.slider.Slider,
                container: View,
                hideOverlay: () -> Unit,
            ) {
                val detector = GestureDetector(
                    activity,
                    object : GesturesListener() {
                        override fun onLongClick(event: MotionEvent) {
                            if (PrefManager.getVal(PrefName.FastForward)) fastForward(event)
                        }

                        override fun onDoubleClick(event: MotionEvent) {
                            doubleTap(forward, event)
                        }

                        override fun onScrollYClick(y: Float) {
                            if (!isLocked && PrefManager.getVal(PrefName.Gestures)) {
                                val minVal = 0f
                                val maxVal = if (slider === exoVolume) syncVolumeSliderBounds() else 1f
                                val step = if (slider === exoBrightness) y / 1500f else y / 100f
                                val baseValue = if (
                                    slider === exoBrightness &&
                                    activity.window.attributes.screenBrightness < 0f
                                ) {
                                    val extraDimEnabled = PrefManager.getVal<Boolean>(PrefName.ExtraDimEnabled)
                                    val currentNorm = getCurrentBrightnessValue(activity)
                                        .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                                    ExtraDimBrightness.sliderLevelFromBrightness(currentNorm, extraDimEnabled)
                                } else {
                                    slider.value
                                }
                                slider.value = clamp(baseValue + step, minVal, maxVal)
                                container.alpha = 1f
                                if (container.visibility != View.VISIBLE) {
                                    container.visibility = View.VISIBLE
                                }
                                hideOverlay()
                            }
                        }

                        override fun onSingleClick(event: MotionEvent) =
                            if (isSeeking) doubleTap(forward, event) else handleController()
                    }
                )
                val area = playerView.findViewById<View>(areaId)
                area?.isClickable = true
                area?.setOnTouchListener { v, event ->
                    detector.onTouchEvent(event)
                    when (event.action) {
                        MotionEvent.ACTION_MOVE -> updateFastForwardSpeed(event)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            stopFastForward()
                            if (container.visibility == View.VISIBLE) hideOverlay()
                        }
                    }
                    v.performClick()
                    true
                }
            }

            attachSideGestureArea(
                areaId = R.id.exo_rewind_area,
                forward = false,
                slider = exoBrightness,
                container = exoBrightnessCont,
                hideOverlay = ::brightnessHide,
            )
            attachSideGestureArea(
                areaId = R.id.exo_forward_area,
                forward = true,
                slider = exoVolume,
                container = exoVolumeCont,
                hideOverlay = ::volumeHide,
            )
        }
    }

    private val extraDimOverlay: View? by lazy { playerView.findViewById(R.id.extraDimOverlay) }
    private var lastDimAlphaInt: Int = -1

    private fun updateDimOverlay(dimAlpha: Float, dimVisible: Boolean) {
        val overlay = extraDimOverlay ?: return
        val alphaInt = if (dimVisible) (dimAlpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255) else 0
        if (overlay.alpha != 1f) overlay.alpha = 1f
        if (alphaInt != lastDimAlphaInt) {
            lastDimAlphaInt = alphaInt
            overlay.setBackgroundColor(android.graphics.Color.argb(alphaInt, 0, 0, 0))
        }
        val targetVis = if (alphaInt > 0) View.VISIBLE else View.GONE
        if (overlay.visibility != targetVis) overlay.visibility = targetVis
    }

    private fun applyBrightnessLevel(value: Float) {
        val extraDimEnabled = PrefManager.getVal<Boolean>(PrefName.ExtraDimEnabled)
        val result = ExtraDimBrightness.compute(value, extraDimEnabled)
        val lp = activity.window.attributes
        val next = result.screenBrightness
        if (kotlin.math.abs(lp.screenBrightness - next) > 0.002f) {
            lp.screenBrightness = next
            activity.window.attributes = lp
        }
        updateDimOverlay(result.dimAlpha, result.dimVisible)
    }

    fun syncExtraDimPreference() {
        val extraDimEnabled = PrefManager.getVal<Boolean>(PrefName.ExtraDimEnabled)
        if (!extraDimEnabled) {
            updateDimOverlay(0f, false)
        }
        applyBrightnessLevel(exoBrightness.value)
    }

    /** Hides Extra Dim overlay and restores system default window brightness (e.g., PiP / exit). */
    fun clearExtraDim() {
        updateDimOverlay(0f, false)
        val lp = activity.window.attributes
        val defaultBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (lp.screenBrightness != defaultBrightness) {
            lp.screenBrightness = defaultBrightness
            activity.window.attributes = lp
        }
    }

    /** Cancels pending gesture/overlay timers so the handler cannot outlive the activity. */
    fun release() {
        handler.removeCallbacksAndMessages(null)
        seekTimerF.cancel()
        seekTimerR.cancel()
    }
}
