package ani.dantotsu.widgets.statistics

import android.appwidget.AppWidgetManager
import android.graphics.Color
import android.view.View
import ani.dantotsu.databinding.StatisticsWidgetConfigureBinding
import ani.dantotsu.widgets.WidgetColorConfigureActivity
import com.google.android.material.materialswitch.MaterialSwitch

/** Configuration screen for the [ProfileStatsWidget] AppWidget. */
class ProfileStatsConfigure : WidgetColorConfigureActivity() {
    private lateinit var binding: StatisticsWidgetConfigureBinding

    override fun inflateContentView(): View {
        binding = StatisticsWidgetConfigureBinding.inflate(layoutInflater)
        return binding.root
    }

    override fun prefsName(widgetId: Int): String = ProfileStatsWidget.getPrefsName(widgetId)

    override fun colorSlots(): List<ColorSlot> = listOf(
        ColorSlot(ProfileStatsWidget.PREF_BACKGROUND_COLOR, Color.parseColor("#80000000"), binding.topBackgroundButton, allowAlpha = true, ThemeRole.SURFACE),
        ColorSlot(ProfileStatsWidget.PREF_BACKGROUND_FADE, Color.parseColor("#00000000"), binding.bottomBackgroundButton, allowAlpha = true, ThemeRole.SURFACE),
        ColorSlot(ProfileStatsWidget.PREF_TITLE_TEXT_COLOR, Color.WHITE, binding.titleColorButton, allowAlpha = false, ThemeRole.PRIMARY),
        ColorSlot(ProfileStatsWidget.PREF_STATS_TEXT_COLOR, Color.WHITE, binding.statsColorButton, allowAlpha = false, ThemeRole.OUTLINE),
    )

    override fun useAppThemeSwitch(): MaterialSwitch = binding.useAppTheme
    override fun addButton(): View = binding.addButton

    override fun updateWidget(appWidgetManager: AppWidgetManager, widgetId: Int) {
        ProfileStatsWidget.updateAppWidget(this, appWidgetManager, widgetId)
    }
}
