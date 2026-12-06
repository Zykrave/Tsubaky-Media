package ani.dantotsu.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.themes.ThemeManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import eltos.simpledialogfragment.SimpleDialog
import eltos.simpledialogfragment.color.SimpleColorDialog

/**
 * Shared base activity for AppWidget color-configuration screens ([ProfileStatsConfigure],
 * [UpcomingWidgetConfigure]). Owns color picker dialogs, Use-App-Theme switch, and widget confirmation.
 */
abstract class WidgetColorConfigureActivity : AppCompatActivity(), SimpleDialog.OnDialogResultListener {

    protected data class ColorSlot(
        val prefKey: String,
        val defaultColor: Int,
        val button: MaterialButton,
        val allowAlpha: Boolean,
        val themeAttr: ThemeRole,
    )

    protected enum class ThemeRole { SURFACE, PRIMARY, OUTLINE }

    protected var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        private set
    private var isMonetEnabled = false
    private lateinit var slots: List<ColorSlot>

    protected abstract fun inflateContentView(): View
    protected abstract fun prefsName(widgetId: Int): String
    protected abstract fun colorSlots(): List<ColorSlot>
    protected abstract fun useAppThemeSwitch(): MaterialSwitch
    protected abstract fun addButton(): View
    protected abstract fun updateWidget(appWidgetManager: AppWidgetManager, widgetId: Int)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager(this).applyTheme()
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        setContentView(inflateContentView())

        appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val prefs = getSharedPreferences(prefsName(appWidgetId), Context.MODE_PRIVATE)
        slots = colorSlots()
        slots.forEach { slot ->
            val current = prefs.getInt(slot.prefKey, slot.defaultColor)
            slot.button.iconTint = ColorStateList.valueOf(current)
            slot.button.setOnClickListener {
                val latest = prefs.getInt(slot.prefKey, slot.defaultColor)
                SimpleColorDialog().title(R.string.custom_theme)
                    .colorPreset(latest)
                    .colors(this, SimpleColorDialog.MATERIAL_COLOR_PALLET)
                    .setupColorWheelAlpha(slot.allowAlpha)
                    .allowCustom(true)
                    .showOutline(0x46000000)
                    .gridNumColumn(5)
                    .choiceMode(SimpleColorDialog.SINGLE_CHOICE)
                    .neg()
                    .show(this, slot.prefKey)
            }
        }

        useAppThemeSwitch().setOnCheckedChangeListener { _, isChecked ->
            isMonetEnabled = isChecked
            slots.forEach { it.button.isVisible = !isChecked }
            if (isChecked) applyThemeColors()
        }

        addButton().setOnClickListener {
            updateWidget(AppWidgetManager.getInstance(this), appWidgetId)
            val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            setResult(RESULT_OK, resultValue)
            finish()
        }
    }

    private fun applyThemeColors() {
        val surface = getThemeColor(com.google.android.material.R.attr.colorSurface)
        val primary = getThemeColor(androidx.appcompat.R.attr.colorPrimary)
        val outline = getThemeColor(com.google.android.material.R.attr.colorOutline)
        getSharedPreferences(prefsName(appWidgetId), Context.MODE_PRIVATE).edit().apply {
            slots.forEach { slot ->
                val color = when (slot.themeAttr) {
                    ThemeRole.SURFACE -> surface
                    ThemeRole.PRIMARY -> primary
                    ThemeRole.OUTLINE -> outline
                }
                putInt(slot.prefKey, color)
            }
            apply()
        }
    }

    override fun onResult(dialogTag: String, which: Int, extras: Bundle): Boolean {
        if (which == SimpleDialog.OnDialogResultListener.BUTTON_POSITIVE && !isMonetEnabled) {
            val slot = slots.firstOrNull { it.prefKey == dialogTag } ?: return true
            val color = extras.getInt(SimpleColorDialog.COLOR)
            getSharedPreferences(prefsName(appWidgetId), Context.MODE_PRIVATE)
                .edit()
                .putInt(slot.prefKey, color)
                .apply()
            slot.button.iconTint = ColorStateList.valueOf(color)
        }
        return true
    }
}
