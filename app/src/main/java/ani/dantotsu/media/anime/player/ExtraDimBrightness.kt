package ani.dantotsu.media.anime.player

/**
 * Maps a normalized brightness slider value (`0.0f..1.0f`) onto window screenBrightness
 * and an optional pure-black overlay alpha for "Extra Dim".
 */
object ExtraDimBrightness {
    const val SPLIT_POINT = 0.5f
    const val MIN_SCREEN_BRIGHTNESS = 0.01f
    const val MAX_SCREEN_BRIGHTNESS = 1.0f
    const val MAX_DIM_ALPHA = 0.85f

    data class Result(
        val screenBrightness: Float,
        val dimAlpha: Float,
        val dimVisible: Boolean,
    )

    fun compute(level: Float, extraDimEnabled: Boolean): Result {
        val clamped = if (level.isFinite()) level.coerceIn(0f, 1f) else SPLIT_POINT
        if (!extraDimEnabled) {
            val brightness = MIN_SCREEN_BRIGHTNESS +
                clamped * (MAX_SCREEN_BRIGHTNESS - MIN_SCREEN_BRIGHTNESS)
            return Result(
                screenBrightness = brightness.coerceIn(MIN_SCREEN_BRIGHTNESS, MAX_SCREEN_BRIGHTNESS),
                dimAlpha = 0f,
                dimVisible = false,
            )
        }
        return if (clamped >= SPLIT_POINT) {
            val upperFraction = (clamped - SPLIT_POINT) / (1f - SPLIT_POINT)
            val brightness = MIN_SCREEN_BRIGHTNESS +
                upperFraction * (MAX_SCREEN_BRIGHTNESS - MIN_SCREEN_BRIGHTNESS)
            Result(
                screenBrightness = brightness.coerceIn(MIN_SCREEN_BRIGHTNESS, MAX_SCREEN_BRIGHTNESS),
                dimAlpha = 0f,
                dimVisible = false,
            )
        } else {
            val dimFraction = (SPLIT_POINT - clamped) / SPLIT_POINT
            Result(
                screenBrightness = MIN_SCREEN_BRIGHTNESS,
                dimAlpha = (dimFraction * MAX_DIM_ALPHA).coerceIn(0f, MAX_DIM_ALPHA),
                dimVisible = true,
            )
        }
    }

    /**
     * Converts a normalized system/window brightness (`0.0f..1.0f`) into the slider position
     * so the initial slider matches the current screen brightness without jumping into Extra Dim.
     */
    fun sliderLevelFromBrightness(normalizedBrightness: Float, extraDimEnabled: Boolean): Float {
        val b = if (normalizedBrightness.isFinite()) normalizedBrightness.coerceIn(0f, 1f) else 0.5f
        return if (extraDimEnabled) {
            SPLIT_POINT + b * (1f - SPLIT_POINT)
        } else {
            b
        }
    }
}
