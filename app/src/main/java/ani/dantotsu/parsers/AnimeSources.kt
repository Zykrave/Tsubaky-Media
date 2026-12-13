package ani.dantotsu.parsers

import ani.dantotsu.Lazier
import ani.dantotsu.cloudstream.CloudstreamAnimeParser
import ani.dantotsu.cloudstream.CloudstreamExtensionManager
import ani.dantotsu.currContext
import ani.dantotsu.lazyList
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.lagradost.cloudstream3.MainAPI
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

object AnimeSources : WatchSources() {
    @Volatile
    override var list: List<Lazier<BaseParser>> = emptyList()
    var pinnedAnimeSources: List<String> = emptyList()
    var isInitialized = false

    private var latestExtensions: List<AnimeExtension.Installed> = emptyList()
    private var cloudstreamProviders: List<MainAPI> = emptyList()
    private var cloudstreamJob: Job? = null

    suspend fun init(
        fromExtensions: StateFlow<List<AnimeExtension.Installed>>,
        extensionManager: eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager? = null
    ) {
        pinnedAnimeSources =
            PrefManager.getNullableVal<List<String>>(PrefName.AnimeSourcesOrder, null)
                ?: emptyList()

        // Cloudstream providers are a second, independent source list; their plugins load in the
        // background, so the list follows their flow.
        currContext()?.let { CloudstreamExtensionManager.init(it) }

        // Wait for extension scanning so the saved provider index resolves
        // against the real parser list, not the empty first emission.
        extensionManager?.awaitInitialized()
        latestExtensions = fromExtensions.value
        list = buildParserList(latestExtensions)
        isInitialized = true

        if (cloudstreamJob == null) {
            cloudstreamJob = CoroutineScope(Dispatchers.Main).launch {
                CloudstreamExtensionManager.providers.collect { providers ->
                    cloudstreamProviders = providers
                    list = buildParserList(latestExtensions)
                }
            }
        }

        fromExtensions.collect { extensions ->
            latestExtensions = extensions
            list = buildParserList(extensions)
        }
    }

    private fun buildParserList(
        extensions: List<AnimeExtension.Installed>
    ): List<Lazier<BaseParser>> {
        val cloudstream: List<Lazier<BaseParser>> = cloudstreamProviders.map { api ->
            Lazier<BaseParser>({ CloudstreamAnimeParser(api) }, api.name)
        }
        return sortPinnedAnimeSources(
            createParsersFromExtensions(extensions),
            pinnedAnimeSources
        ) + cloudstream + listOf<Lazier<BaseParser>>(
            Lazier({ LocalAnimeParser() }, "Local"),
            Lazier({ OfflineAnimeParser() }, "Downloaded")
        )
    }

    fun performReorderAnimeSources() {
        list = list.filter { it.name != "Local" && it.name != "Downloaded" }
        list = sortPinnedAnimeSources(list, pinnedAnimeSources) + listOf(
            Lazier({ LocalAnimeParser() }, "Local"),
            Lazier({ OfflineAnimeParser() }, "Downloaded")
        )
    }

    private fun createParsersFromExtensions(extensions: List<AnimeExtension.Installed>): List<Lazier<BaseParser>> {
        return extensions.map { extension ->
            val name = extension.name
            Lazier({ DynamicAnimeParser(extension) }, name)
        }
    }

    private fun sortPinnedAnimeSources(
        sources: List<Lazier<BaseParser>>,
        pinnedAnimeSources: List<String>
    ): List<Lazier<BaseParser>> {
        val pinnedSourcesMap = sources.filter { pinnedAnimeSources.contains(it.name) }
            .associateBy { it.name }
        val orderedPinnedSources = pinnedAnimeSources.mapNotNull { name ->
            pinnedSourcesMap[name]
        }
        val unpinnedSources = sources.filterNot { pinnedAnimeSources.contains(it.name) }
        return orderedPinnedSources + unpinnedSources
    }
}


object HAnimeSources : WatchSources() {
    private val aList: List<Lazier<BaseParser>> = lazyList(
    )

    override val list: List<Lazier<BaseParser>>
        get() = aList + AnimeSources.list
}
