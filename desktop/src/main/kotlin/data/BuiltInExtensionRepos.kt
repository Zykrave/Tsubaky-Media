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
            id = "anime_js_main",
            name = "Mangayomi Anime Extensions (JS)",
            category = "Anime",
            url = "https://raw.githubusercontent.com/Mallyd11/mangayomi-anime-extensions/main/anime_index.json",
            description = "PC-compatible JavaScript Anime extension index (Mangayomi).",
        ),
        DesktopBuiltInRepo(
            id = "manga_js_main",
            name = "Mangayomi Manga Extensions (JS)",
            category = "Manga",
            url = "https://raw.githubusercontent.com/Swakshan/mangayomi-swak-extensions/refs/heads/main/index.json",
            description = "PC-compatible JavaScript Manga extension index (Mangayomi).",
        ),
        DesktopBuiltInRepo(
            id = "novel_main",
            name = "LNReader Plugins (JS)",
            category = "Novel",
            url = "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json",
            description = "Built-in JavaScript Novel plugins index (LNReader v3.0.0).",
        ),
    )

    fun forCategory(category: String): List<DesktopBuiltInRepo> =
        all.filter { it.category.equals(category, ignoreCase = true) }
}
