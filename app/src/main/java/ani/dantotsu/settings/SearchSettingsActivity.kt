package ani.dantotsu.settings

import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.screens.SearchScreen

/** Settings > Search ([SearchScreen]). */
class SearchSettingsActivity : SettingsScreenActivity() {
    override val screen get() = SearchScreen
}
