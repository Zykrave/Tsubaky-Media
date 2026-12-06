package ani.dantotsu.settings.extensionprefs

import androidx.core.os.bundleOf
import eu.kanade.tachiyomi.PreferenceScreen
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.manga.getPreferenceKey
import tachiyomi.domain.source.manga.service.MangaSourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaSourcePreferencesFragment : BaseSourcePreferencesFragment() {

    override val applyThemeOnCreate: Boolean = false

    override fun populateSourcePreferenceScreen(): PreferenceScreen = populateMangaPreferenceScreen()

    fun populateMangaPreferenceScreen(): PreferenceScreen {
        val sourceId = requireArguments().getLong(SOURCE_ID)
        val source = Injekt.get<MangaSourceManager>().get(sourceId)!!
        check(source is ConfigurableSource)
        return buildConfiguredScreen(source.getPreferenceKey()) { source.setupPreferenceScreen(it) }
    }

    fun getInstance(
        sourceId: Long,
        headerTitle: String? = null,
        onCloseAction: (() -> Unit)? = null
    ): MangaSourcePreferencesFragment {
        val fragment = MangaSourcePreferencesFragment()
        fragment.arguments = bundleOf(SOURCE_ID to sourceId, SourcePrefsHeader.ARG_TITLE to headerTitle)
        fragment.onCloseAction = onCloseAction
        return fragment
    }

    companion object {
        private const val SOURCE_ID = "source_id"
    }
}
