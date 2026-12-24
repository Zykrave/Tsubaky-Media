package ani.dantotsu.settings.screens

import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.SearchSettingsActivity
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast

/** Settings > Search: choose which categories are queried during global search. */
object SearchScreen : SettingsScreen("search", R.string.search, R.drawable.ic_round_search_24, R.string.settings_search_desc) {

    override val activity get() = SearchSettingsActivity::class.java

    val categoryKeys = listOf(
        PrefName.SearchIncludeAnime,
        PrefName.SearchIncludeManga,
        PrefName.SearchIncludeCharacters,
        PrefName.SearchIncludeStaff,
        PrefName.SearchIncludeStudios,
        PrefName.SearchIncludeUsers,
    )

    private fun categoryRow(key: PrefName, @StringRes title: Int) = Row(
        id = key.name,
        title = title,
        keys = listOf(key),
        kind = Kind.Switch(
            get = { PrefManager.getVal(key) },
            set = { host, value ->
                if (!value && categoryKeys.count { it != key && PrefManager.getVal<Boolean>(it) } == 0) {
                    toast(R.string.search_at_least_one_category)
                    host.refresh()
                } else {
                    PrefManager.setVal(key, value)
                }
            },
        ),
    )

    override fun sections() = listOf(
        Section(R.string.settings_search_categories, listOf(
            categoryRow(PrefName.SearchIncludeAnime, R.string.anime),
            categoryRow(PrefName.SearchIncludeManga, R.string.manga),
            categoryRow(PrefName.SearchIncludeCharacters, R.string.characters),
            categoryRow(PrefName.SearchIncludeStaff, R.string.staff),
            categoryRow(PrefName.SearchIncludeStudios, R.string.studios),
            categoryRow(PrefName.SearchIncludeUsers, R.string.users),
        )),
    )
}
