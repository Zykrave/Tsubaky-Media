package data

/**
 * Pure Kotlin mirror of the built-in extension repository metadata from
 * app/src/main/java/ani/dantotsu/settings/BuiltInRepos.kt.
 * No Android classes, APK installers, or SharedPreferences are referenced.
 */
data class DesktopBuiltInRepo(
    val id: String,
    val name: String,
    val category: String, // "Anime", "Manga", or "Novel"
    val url: String,
    val description: String,
)

object BuiltInExtensionRepos {
    val all: List<DesktopBuiltInRepo> = listOf(
        DesktopBuiltInRepo(
            id = "anime_main",
            name = "Yuzono Anime Repo",
            category = "Anime",
            url = "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json",
            description = "Primary built-in Anime extension repository (GitHub raw).",
        ),
        DesktopBuiltInRepo(
            id = "anime_backup",
            name = "Yuzono Anime Repo (CDN Backup)",
            category = "Anime",
            url = "https://cdn.jsdelivr.net/gh/yuzono/anime-repo@repo/index.min.json",
            description = "jsDelivr CDN mirror for the built-in Anime repository.",
        ),
        DesktopBuiltInRepo(
            id = "manga_main",
            name = "Keiyoushi Manga Repo",
            category = "Manga",
            url = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb",
            description = "Primary built-in Manga extension repository (GitHub raw).",
        ),
        DesktopBuiltInRepo(
            id = "manga_backup",
            name = "Keiyoushi Manga Repo (CDN Backup)",
            category = "Manga",
            url = "https://cdn.jsdelivr.net/gh/keiyoushi/extensions@repo/index.pb",
            description = "jsDelivr CDN mirror for the built-in Manga repository.",
        ),
        DesktopBuiltInRepo(
            id = "novel_main",
            name = "LNReader Plugins",
            category = "Novel",
            url = "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json",
            description = "Built-in Novel plugins index (v3.0.0).",
        ),
    )

    fun forCategory(category: String): List<DesktopBuiltInRepo> =
        all.filter { it.category.equals(category, ignoreCase = true) }
}
