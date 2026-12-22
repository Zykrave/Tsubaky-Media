package ani.dantotsu.settings

import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

data class BuiltInRepo(
    val id: String,
    val mediaType: MediaType,
    val url: String
)

object BuiltInRepos {
    val all: List<BuiltInRepo> = listOf(
        BuiltInRepo(
            id = "anime_main",
            mediaType = MediaType.ANIME,
            url = "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json"
        ),
        BuiltInRepo(
            id = "anime_backup",
            mediaType = MediaType.ANIME,
            url = "https://cdn.jsdelivr.net/gh/yuzono/anime-repo@repo/index.min.json"
        ),
        BuiltInRepo(
            id = "manga_main",
            mediaType = MediaType.MANGA,
            url = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
        ),
        BuiltInRepo(
            id = "manga_backup",
            mediaType = MediaType.MANGA,
            url = "https://cdn.jsdelivr.net/gh/keiyoushi/extensions@repo/index.pb"
        ),
        BuiltInRepo(
            id = "novel_main",
            mediaType = MediaType.NOVEL,
            url = "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"
        )
    )

    fun forType(type: MediaType): List<BuiltInRepo> =
        all.filter { it.mediaType == type }

    fun isEnabled(id: String): Boolean =
        PrefManager.getVal<Set<String>>(PrefName.EnabledBuiltInRepos).contains(id)

    fun setEnabled(id: String, enabled: Boolean) {
        val current = PrefManager.getVal<Set<String>>(PrefName.EnabledBuiltInRepos)
        val updated = if (enabled) current.plus(id) else current.minus(id)
        PrefManager.setVal(PrefName.EnabledBuiltInRepos, updated)
    }

    fun enabledUrls(type: MediaType): List<String> {
        val enabledIds = PrefManager.getVal<Set<String>>(PrefName.EnabledBuiltInRepos)
        return all.filter { it.mediaType == type && it.id in enabledIds }.map { it.url }
    }

    fun effectiveRepos(type: MediaType): Set<String> {
        val pref = when (type) {
            MediaType.ANIME -> PrefName.AnimeExtensionRepos
            MediaType.MANGA -> PrefName.MangaExtensionRepos
            MediaType.NOVEL -> PrefName.NovelExtensionRepos
        }
        val userRepos = PrefManager.getVal<Set<String>>(pref)
        return (enabledUrls(type) + userRepos).toSet()
    }
}
