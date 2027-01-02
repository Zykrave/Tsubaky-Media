package ani.dantotsu.settings

import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Periodic prompt in Settings announcing the Windows PC release once every [COLD_START_INTERVAL] cold starts. */
object PcVersionPrompt {
    const val COLD_START_INTERVAL = 7
    const val RELEASES_URL = "https://github.com/Zykrave/Tsubaky-Media/releases/latest"

    fun recordColdStart() {
        val current = PrefManager.getVal<Int>(PrefName.AppColdStartCount)
        PrefManager.setVal(PrefName.AppColdStartCount, current + 1)
    }

    fun shouldShow(
        coldStarts: Int,
        lastShownAtColdStart: Int,
        isDeveloper: Boolean,
        recreated: Boolean,
    ): Boolean {
        if (recreated || isDeveloper) return false
        return coldStarts >= COLD_START_INTERVAL &&
            (coldStarts - lastShownAtColdStart) >= COLD_START_INTERVAL
    }

    fun markShown(coldStarts: Int) {
        PrefManager.setVal(PrefName.PcVersionPromptLastColdStart, coldStarts)
    }
}
