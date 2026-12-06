package ani.dantotsu.settings.extensionprefs

import androidx.core.os.bundleOf
import ani.dantotsu.parsers.novel.ConfigurableNovelSource
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.parsers.novel.isSameNovelExtension
import ani.dantotsu.parsers.novel.preferenceKey
import eu.kanade.tachiyomi.PreferenceScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class NovelSourcePreferencesFragment : BaseSourcePreferencesFragment() {

    override fun populateSourcePreferenceScreen(): PreferenceScreen {
        val pkgName = requireArguments().getString(PKG_NAME) ?: error("Package name not found!")
        val novelExtensionManager = Injekt.get<NovelExtensionManager>()
        val installed = novelExtensionManager.installedExtensionsFlow.value
        val extension = installed.find { isSameNovelExtension(it.pkgName, it.name, pkgName, "") }
            ?: error("Extension $pkgName not found!")

        val source = extension.sources.filterIsInstance<ConfigurableNovelSource>().firstOrNull()
            ?: extension.sources.firstOrNull { src ->
                src.javaClass.methods.any { it.name == "setupPreferenceScreen" }
            }
            ?: error("Source is not configurable!")

        val prefKey = if (source is ConfigurableNovelSource) {
            source.preferenceKey()
        } else {
            "novel_source_${source.javaClass.simpleName}"
        }

        return buildConfiguredScreen(prefKey) { sourceScreen ->
            if (source is ConfigurableNovelSource) {
                source.setupPreferenceScreen(sourceScreen)
            } else {
                // Reflection fallback if loaded from separate classloader
                val setupMethod = source.javaClass.methods.firstOrNull { it.name == "setupPreferenceScreen" }
                setupMethod?.invoke(source, sourceScreen)
            }
        }
    }

    fun getInstance(
        pkgName: String,
        headerTitle: String? = null,
        onCloseAction: (() -> Unit)? = null
    ): NovelSourcePreferencesFragment {
        val fragment = NovelSourcePreferencesFragment()
        fragment.arguments = bundleOf(PKG_NAME to pkgName, SourcePrefsHeader.ARG_TITLE to headerTitle)
        fragment.onCloseAction = onCloseAction
        return fragment
    }

    companion object {
        private const val PKG_NAME = "pkg_name"
    }
}
