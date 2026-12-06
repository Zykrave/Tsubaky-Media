package ani.dantotsu.widgets.upcoming

import android.appwidget.AppWidgetManager
import android.graphics.Color
import android.view.View
import ani.dantotsu.databinding.UpcomingWidgetConfigureBinding
import ani.dantotsu.widgets.WidgetColorConfigureActivity
import com.google.android.material.materialswitch.MaterialSwitch

/** Configuration screen for the [UpcomingWidget] AppWidget. */
class UpcomingWidgetConfigure : WidgetColorConfigureActivity() {
    private lateinit var binding: UpcomingWidgetConfigureBinding

    override fun inflateContentView(): View {
        binding = UpcomingWidgetConfigureBinding.inflate(layoutInflater)
        return binding.root
    }

    override fun prefsName(widgetId: Int): String = UpcomingWidget.PREFS_NAME

    override fun colorSlots(): List<ColorSlot> = listOf(
        ColorSlot(UpcomingWidget.PREF_BACKGROUND_COLOR, Color.parseColor("#80000000"), binding.topBackgroundButton, allowAlpha = true, ThemeRole.SURFACE),
        ColorSlot(UpcomingWidget.PREF_BACKGROUND_FADE, Color.parseColor("#00000000"), binding.bottomBackgroundButton, allowAlpha = true, ThemeRole.SURFACE),
        ColorSlot(UpcomingWidget.PREF_TITLE_TEXT_COLOR, Color.WHITE, binding.titleColorButton, allowAlpha = false, ThemeRole.PRIMARY),
        ColorSlot(UpcomingWidget.PREF_COUNTDOWN_TEXT_COLOR, Color.WHITE, binding.countdownColorButton, allowAlpha = false, ThemeRole.OUTLINE),
    )

    override fun useAppThemeSwitch(): MaterialSwitch = binding.useAppTheme
    override fun addButton(): View = binding.addButton

    override fun updateWidget(appWidgetManager: AppWidgetManager, widgetId: Int) {
        updateAppWidget(this, appWidgetManager, widgetId)
    }
}
