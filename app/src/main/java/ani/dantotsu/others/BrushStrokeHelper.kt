package ani.dantotsu.others

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.DrawableCompat
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.color.MaterialColors

/**
 * Signature Cream Ink brush-stroke accent helper.
 * Renders and layers the organic hand-painted Indigo brush-stroke underline (#5B3DF5)
 * for active navigation indicators, tabs, chips, and section titles when the Cream Ink
 * theme ("OCEAN") is active.
 */
object BrushStrokeHelper {

    const val INDIGO_ACCENT = 0xFF5B3DF5.toInt()

    /** Returns true when the active app theme is Cream Ink ("OCEAN"). */
    fun isCreamInkTheme(context: Context): Boolean {
        return runCatching {
            PrefManager.getVal<String>(PrefName.Theme) == "OCEAN"
        }.getOrDefault(true)
    }

    /**
     * Resolves the primary accent color for the brush stroke.
     * Uses Indigo #5B3DF5 or the active theme's primary/tertiary attribute color.
     */
    fun getAccentColor(context: Context): Int {
        return MaterialColors.getColor(
            context,
            androidx.appcompat.R.attr.colorPrimary,
            INDIGO_ACCENT
        )
    }

    /**
     * Loads a copy of the signature brush-stroke vector drawable tinted with [tintColor].
     */
    fun getBrushStrokeDrawable(context: Context, tintColor: Int = getAccentColor(context)): Drawable? {
        val raw = AppCompatResources.getDrawable(context, R.drawable.ic_brush_stroke) ?: return null
        val mutated = raw.mutate()
        DrawableCompat.setTintList(mutated, ColorStateList.valueOf(tintColor))
        return mutated
    }

    /**
     * Creates a layered indicator drawable combining the soft pill container (22dp radius)
     * with the hand-painted brush stroke accent pinned to the bottom edge.
     */
    fun createBrushStrokeIndicatorDrawable(
        context: Context,
        containerColor: Int,
        density: Float,
        accentColor: Int = getAccentColor(context)
    ): Drawable {
        val squircle = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * density
            setColor(containerColor)
        }

        if (!isCreamInkTheme(context)) {
            return squircle
        }

        val strokeDrawable = getBrushStrokeDrawable(context, accentColor) ?: return squircle
        val layers = arrayOf(squircle, strokeDrawable)
        return LayerDrawable(layers).apply {
            val strokeHeightPx = (6f * density).toInt().coerceAtLeast(3)
            val strokeMarginHPx = (6f * density).toInt()
            val strokeMarginBPx = (2f * density).toInt()
            setLayerGravity(1, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            setLayerInset(1, strokeMarginHPx, 0, strokeMarginHPx, strokeMarginBPx)
            setLayerHeight(1, strokeHeightPx)
        }
    }
}
