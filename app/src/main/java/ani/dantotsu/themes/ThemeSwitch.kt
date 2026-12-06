package ani.dantotsu.themes

import android.animation.ValueAnimator
import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.animation.doOnEnd
import androidx.core.graphics.createBitmap
import androidx.core.view.doOnPreDraw
import ani.dantotsu.initActivity
import ani.dantotsu.media.anime.PlayerActivity
import ani.dantotsu.media.manga.mangareader.MangaReaderActivity
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.settings.SettingsActivity
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import java.util.WeakHashMap

/**
 * Applies a change to the look (theme, home sections, blur...) in place. Views read it when they are
 * inflated, so the page has to be made again; it is, under a picture
 * of its old self that fades out. The pages below follow once the fade is over, so going back (and its
 * preview) already shows the new theme.
 */
object ThemeSwitch {
    const val SETTLE_MS = 80L
    /** Wait for a bottom sheet (150ms radio settle + ~230ms slide-out) to clear before capturing. */
    const val SHEET_SETTLE_MS = 350L
    private const val FADE_MS = 220L
    private const val NIGHT_RECREATE_GUARD_MS = 120L
    private const val BACKGROUND_DEBOUNCE_MS = 600L

    private val handler = Handler(Looper.getMainLooper())
    private var theme = 0
    private var createdCount = 0
    private var pending: Runnable? = null
    private var nightRecreateGuard: Runnable? = null
    private var backgroundRecreate: Runnable? = null
    private var activeFade: ValueAnimator? = null
    private val fallback = Runnable { finish() }
    private val madeWith = WeakHashMap<Activity, Int>()

    private var picture: Bitmap? = null
    private var pictured: Class<*>? = null

    /** The control that was tapped finishes its own motion first. */
    fun apply(activity: Activity, settleMs: Long = SETTLE_MS) {
        pending?.let(handler::removeCallbacks)
        backgroundRecreate?.let(handler::removeCallbacks)
        backgroundRecreate = null
        val run = Runnable { if (gone(activity)) left() else capture(activity) }
        pending = run
        handler.postDelayed(run, settleMs)
    }

    /** A change none of the settings pages shows themselves: only the pages below are made again. */
    fun applyBelow(activity: Activity) {
        val before = theme++
        for ((page, made) in madeWith.entries.toList()) {
            val settings = page is SettingsScreenActivity || page is SettingsActivity
            if (settings && made == before || page === activity) madeWith[page] = theme
        }
        pages { it !is SettingsScreenActivity && it !is SettingsActivity }.forEach { it.recreate() }
    }

    private fun capture(activity: Activity) {
        val decor = activity.window.decorView
        if (!animatorsEnabled(activity) || decor.width == 0 || decor.height == 0) return switch(activity)
        val bitmap = createBitmap(decor.width, decor.height)
        try {
            PixelCopy.request(activity.window, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) {
                    picture = bitmap
                    pictured = activity.javaClass
                } else {
                    bitmap.recycle()
                }
                if (gone(activity)) left() else switch(activity)
            }, handler)
        } catch (_: Exception) { // the window has no surface or surface was torn down
            bitmap.recycle()
            switch(activity)
        }
    }

    private fun gone(activity: Activity) = activity.isFinishing || activity.isDestroyed

    /** The page was closed before the switch: the ones below still need the new look. */
    private fun left() {
        theme++
        finish()
    }

    internal fun nightModeForPref(darkMode: Int): Int = when (darkMode) {
        2 -> AppCompatDelegate.MODE_NIGHT_YES
        1 -> AppCompatDelegate.MODE_NIGHT_NO
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    /**
     * True when [AppCompatDelegate.setDefaultNightMode] will itself call [Activity.recreate] on
     * this activity, so calling `activity.recreate()` again would queue a second relaunch and
     * destroy the crossfade cover before it draws.
     */
    internal fun appCompatWillRecreate(
        isAppCompat: Boolean,
        oldDefaultNightMode: Int,
        newDefaultNightMode: Int,
        currentIsNight: Boolean,
        systemIsNight: Boolean,
    ): Boolean {
        if (!isAppCompat || oldDefaultNightMode == newDefaultNightMode) return false
        val targetIsNight = when (newDefaultNightMode) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> systemIsNight
        }
        return targetIsNight != currentIsNight
    }

    private fun isNight(config: Configuration): Boolean =
        (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun switch(activity: Activity) {
        pending = null
        nightRecreateGuard?.let(handler::removeCallbacks)
        nightRecreateGuard = null
        activeFade?.cancel()
        activeFade = null
        theme++
        val oldDefault = AppCompatDelegate.getDefaultNightMode()
        val newDefault = nightModeForPref(PrefManager.getVal(PrefName.DarkMode))
        val willAppCompatRecreate = appCompatWillRecreate(
            isAppCompat = activity is AppCompatActivity,
            oldDefaultNightMode = oldDefault,
            newDefaultNightMode = newDefault,
            currentIsNight = isNight(activity.resources.configuration),
            systemIsNight = isNight(activity.applicationContext.resources.configuration),
        )
        val genBefore = createdCount
        initActivity(activity) // applies night mode (and recreates when uiMode flips)
        if (willAppCompatRecreate) {
            // AppCompat already queued recreate(); keep a short guard in case a ROM skipped it.
            val guard = Runnable {
                nightRecreateGuard = null
                if (createdCount == genBefore && !gone(activity)) {
                    activity.recreate()
                    suppressTransition(activity)
                }
            }
            nightRecreateGuard = guard
            handler.postDelayed(guard, NIGHT_RECREATE_GUARD_MS)
        } else {
            activity.recreate()
            suppressTransition(activity)
        }
        // no picture to fade, or a page that didn't come back
        handler.removeCallbacks(fallback)
        handler.postDelayed(fallback, 2000L)
    }

    @Suppress("DEPRECATION")
    private fun suppressTransition(activity: Activity) {
        activity.overridePendingTransition(0, 0)
    }

    private fun scheduleBackgroundFinish() {
        backgroundRecreate?.let(handler::removeCallbacks)
        val run = Runnable {
            backgroundRecreate = null
            if (pending == null && picture == null) finish()
        }
        backgroundRecreate = run
        handler.postDelayed(run, BACKGROUND_DEBOUNCE_MS)
    }

    private fun finish() {
        handler.removeCallbacks(fallback)
        nightRecreateGuard?.let(handler::removeCallbacks)
        nightRecreateGuard = null
        backgroundRecreate?.let(handler::removeCallbacks)
        backgroundRecreate = null
        pending = null
        picture = null
        pages { true }.forEach { it.recreate() }
    }

    private fun pages(which: (Activity) -> Boolean) = madeWith.entries
        .filter { (page, made) -> made != theme && !page.isFinishing && !page.isDestroyed && which(page) &&
                // playing (picture-in-picture) or being read: those keep their look until they are opened anew
                page !is PlayerActivity && page !is MangaReaderActivity
        }
        .map { it.key }

    fun created(activity: Activity) {
        createdCount++
        madeWith[activity] = theme
    }

    fun started(activity: Activity) {
        val old = picture
        if (old == null || activity.javaClass != pictured) {
            val made = madeWith[activity]
            if (made != null && made != theme &&
                activity !is PlayerActivity && activity !is MangaReaderActivity
            ) {
                finish()
            }
            return
        }
        picture = null
        nightRecreateGuard?.let(handler::removeCallbacks)
        nightRecreateGuard = null
        val decor = activity.window.decorView as ViewGroup
        val cover = BitmapDrawable(activity.resources, old)
        cover.setBounds(0, 0, old.width, old.height)
        decor.overlay.add(cover)
        decor.doOnPreDraw {
            it.post {
                activeFade?.cancel()
                var cancelled = false
                val fade = ValueAnimator.ofInt(255, 0).apply {
                    duration = FADE_MS
                    interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
                    addUpdateListener { a -> cover.alpha = a.animatedValue as Int }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationCancel(animation: android.animation.Animator) {
                            cancelled = true
                        }
                    })
                    doOnEnd {
                        decor.overlay.remove(cover)
                        if (activeFade === this) activeFade = null
                        // a second switch that started meanwhile finishes by itself; debounce background
                        // recreates so rapid swatch browsing doesn't stall the UI recreating MainActivity
                        if (!cancelled && pending == null && picture == null) scheduleBackgroundFinish()
                    }
                    start()
                }
                activeFade = fade
            }
        }
    }
}
