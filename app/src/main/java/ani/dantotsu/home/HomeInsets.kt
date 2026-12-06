package ani.dantotsu.home

import android.app.Activity
import android.os.Build
import ani.dantotsu.statusBarHeight
import kotlin.math.max
import kotlin.math.min

/**
 * Computes the top inset in pixels for pull-to-refresh headers, accounting for display cutouts
 * on Android P+ so Home, Anime, and Manga tabs share identical inset handling.
 */
internal fun Activity?.refreshTopInsetPx(): Int {
    var height = statusBarHeight
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val displayCutout = this?.window?.decorView?.rootWindowInsets?.displayCutout
        if (displayCutout != null && displayCutout.boundingRects.isNotEmpty()) {
            val rect = displayCutout.boundingRects[0]
            height = max(statusBarHeight, min(rect.width(), rect.height()))
        }
    }
    return height
}
