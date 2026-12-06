package ani.dantotsu.settings.extensionprefs

import androidx.core.os.bundleOf
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.settings.ResolutionPriorityDialog
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.saving.PrefManager
import eu.kanade.tachiyomi.PreferenceScreen
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.source.anime.getPreferenceKey
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class AnimeSourcePreferencesFragment : BaseSourcePreferencesFragment() {

    /** Source name for the per-source download resolution row (MAX MERGE M3, upstream e954d9f1). */
    private var downloadSourceName: String? = null

    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> =
        ExtensionPrefRows(this, preferenceScreen) { _ ->
            val name = downloadSourceName ?: return@ExtensionPrefRows emptyList()
            listOf(
                actionRow(
                    "ext:pref_download_resolution_priority", R.string.custom_extension_resolution_priority,
                    current = { PrefManager.getPreferredDownloadResolutions(name).joinToString(", ") },
                ) { host, _ -> ResolutionPriorityDialog.show(host.activity, name) { host.refresh() } },
            )
        }.adapter(listView)

    override fun populateSourcePreferenceScreen(): PreferenceScreen {
        val sourceId = requireArguments().getLong(SOURCE_ID)
        val source = Injekt.get<AnimeSourceManager>().get(sourceId) as? ConfigurableAnimeSource
            ?: error("Source with id: $sourceId not found!")
        downloadSourceName = source.name
        return buildConfiguredScreen(source.getPreferenceKey()) { source.setupPreferenceScreen(it) }
    }

    fun getInstance(
        sourceId: Long,
        headerTitle: String? = null,
        onCloseAction: (() -> Unit)? = null
    ): AnimeSourcePreferencesFragment {
        val fragment = AnimeSourcePreferencesFragment()
        fragment.arguments = bundleOf(SOURCE_ID to sourceId, SourcePrefsHeader.ARG_TITLE to headerTitle)
        fragment.onCloseAction = onCloseAction
        return fragment
    }

    companion object {
        private const val SOURCE_ID = "source_id"
    }
}
