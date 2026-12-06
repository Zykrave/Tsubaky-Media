package ani.dantotsu.settings.extensionprefs

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.preference.DialogPreference
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.forEach
import androidx.preference.getOnBindEditTextListener
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import eu.kanade.tachiyomi.PreferenceScreen
import eu.kanade.tachiyomi.data.preference.SharedPreferencesDataStore
import eu.kanade.tachiyomi.widget.TachiyomiTextInputEditText.Companion.setIncognito

/**
 * Shared base for Anime, Manga, and Novel extension preference fragments so theme application,
 * M3 header wrapping, `ExtensionPrefRows` adapter creation, incognito IME setup, and close
 * callbacks live in one place.
 */
abstract class BaseSourcePreferencesFragment : PreferenceFragmentCompat() {

    protected var onCloseAction: (() -> Unit)? = null

    protected open val applyThemeOnCreate: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (applyThemeOnCreate) {
            ThemeManager(requireActivity()).applyTheme()
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = try {
            populateSourcePreferenceScreen()
        } catch (e: Exception) {
            snackString(e.message ?: "Unknown error")
            preferenceManager.createPreferenceScreen(requireContext())
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = SourcePrefsHeader.wrap(
        this,
        inflater,
        container,
        super.onCreateView(inflater, container, savedInstanceState),
    )

    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> =
        ExtensionPrefRows(this, preferenceScreen).adapter(listView)

    override fun onDestroyView() {
        super.onDestroyView()
        try {
            onCloseAction?.invoke()
        } catch (_: Exception) {
            // Ignore if parent detached during destroy
        }
    }

    protected abstract fun populateSourcePreferenceScreen(): PreferenceScreen

    /**
     * Binds [prefKey]'s `SharedPreferencesDataStore`, builds a `PreferenceScreen`, runs [setup],
     * and applies uniform icon-space, dialog-title, and incognito-IME configuration.
     */
    protected fun buildConfiguredScreen(
        prefKey: String,
        setup: (PreferenceScreen) -> Unit,
    ): PreferenceScreen {
        val sharedPreferences =
            requireContext().getSharedPreferences(prefKey, Context.MODE_PRIVATE)
        preferenceManager.preferenceDataStore = SharedPreferencesDataStore(sharedPreferences)
        val sourceScreen = preferenceManager.createPreferenceScreen(requireContext())
        setup(sourceScreen)
        sourceScreen.forEach { pref ->
            pref.isIconSpaceReserved = false
            if (pref is DialogPreference) {
                pref.dialogTitle = pref.title
            }
            if (pref is EditTextPreference) {
                val setListener = pref.getOnBindEditTextListener()
                pref.setOnBindEditTextListener {
                    setListener?.onBindEditText(it)
                    it.setIncognito(lifecycleScope)
                }
            }
        }
        return sourceScreen
    }
}
