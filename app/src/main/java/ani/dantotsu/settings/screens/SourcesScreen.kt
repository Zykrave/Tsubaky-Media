package ani.dantotsu.settings.screens

import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.ChoiceOption
import android.content.Intent
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.DialogUserAgentBinding
import ani.dantotsu.databinding.ItemRepositoryBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.ParserTestActivity
import ani.dantotsu.settings.AddRepositoryBottomSheet
import ani.dantotsu.settings.ProxyDialogFragment
import ani.dantotsu.settings.SettingsGroupActivity
import ani.dantotsu.settings.data.ProcessRestart
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.RowView
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import eu.kanade.domain.base.BasePreferences
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Settings > Sources: extensions and repositories, torrents, network. */
object SourcesScreen : SettingsScreen("sources", R.string.settings_sources, R.drawable.ic_extension, R.string.settings_sources_desc) {

    override val activity get() = SettingsGroupActivity::class.java

    private val DNS_PROVIDERS = listOf(
        "None", "Cloudflare", "Google", "AdGuard", "Quad9", "AliDNS", "DNSPod", "360",
        "Quad101", "Mullvad", "Controld", "Njalla", "Shecan", "Libre",
    )

    override fun sections() = listOf(
        Section(R.string.settings_section_extensions, listOf(
            repoRow(MediaType.ANIME, R.string.anime_add_repository, R.string.anime_add_repository_desc),
            repoRow(MediaType.MANGA, R.string.manga_add_repository, R.string.manga_add_repository_desc),
            repoRow(MediaType.NOVEL, R.string.novel_add_repository, R.string.novel_add_repository_desc),
            switchRow(PrefName.SkipExtensionIcons, R.string.skip_loading_extension_icons,
                R.string.skip_loading_extension_icons_desc, R.drawable.ic_round_no_icon_24),
            switchRow(PrefName.SearchSources, R.string.search_source_list, R.string.search_source_list_desc,
                R.drawable.ic_round_search_sources_24),
            actionRow("extension_installer", R.string.extension_installer, icon = R.drawable.ic_round_new_releases_24,
                advanced = true,
                current = { Injekt.get<BasePreferences>().extensionInstaller().get().titleResId },
                onClick = { host, _ -> pickInstaller(host) }),
            actionRow("extension_test", R.string.extension_test, R.string.extension_test_desc,
                R.drawable.ic_round_search_sources_24, opensScreen = true, advanced = true,
                onClick = { host, _ ->
                    host.activity.startActivity(Intent(host.activity, ParserTestActivity::class.java))
                }),
        )),
        Section(R.string.settings_section_network, listOf(
            choiceRow(PrefName.DohProvider, R.string.selected_dns, R.drawable.lan_24,
                labels = { DNS_PROVIDERS }, advanced = true,
                onChange = { host, _ -> restartProcess(host) }),
            actionRow("DefaultUserAgent", R.string.user_agent, R.string.user_agent_desc,
                R.drawable.ic_round_video_settings_24, advanced = true, keys = listOf(PrefName.DefaultUserAgent),
                onClick = { host, _ -> editUserAgent(host) }),
            switchRow(PrefName.EnableSocks5Proxy, R.string.proxy, R.string.proxy_desc,
                R.drawable.swap_horizontal_circle_24, advanced = true,
                onChange = { host, _ -> restartProcess(host) }),
            actionRow("proxy_setup", R.string.proxy_setup, R.string.proxy_setup_desc, R.drawable.lan_24,
                advanced = true,
                onClick = { host, _ -> ProxyDialogFragment().show(host.activity.supportFragmentManager, "dialog") }),
        )),
    )

    /** DNS and proxy are read once when the HTTP client is built, so the process restarts. */
    private fun restartProcess(host: SettingsHost) =
        ProcessRestart.restart(host.activity, (host.activity as? SettingsScreenActivity)?.reopenIntent())

    private val PORT_RANGE = 0..65535

    /** The typed number when it is in [range]; null for anything else, which is not saved. */
    internal fun parseNumber(text: String, range: IntRange): Int? =
        text.trim().toIntOrNull()?.takeIf { it in range }

    private fun repoPref(type: MediaType) = when (type) {
        MediaType.ANIME -> PrefName.AnimeExtensionRepos
        MediaType.MANGA -> PrefName.MangaExtensionRepos
        MediaType.NOVEL -> PrefName.NovelExtensionRepos
    }

    private fun showRepos(list: ViewGroup, type: MediaType) {
        list.removeAllViews()
        PrefManager.getVal<Set<String>>(repoPref(type)).forEach { item ->
            val view = ItemRepositoryBinding.inflate(LayoutInflater.from(list.context), list, true)
            view.repositoryItem.text = item.removePrefix("https://raw.githubusercontent.com/")
            view.repositoryItem.setOnLongClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                copyToClipboard(item, true)
                true
            }
        }
        list.visibility = if (list.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun repoRow(type: MediaType, title: Int, summary: Int): Row = actionRow(
        id = repoPref(type).name, title = title, summary = summary, icon = R.drawable.ic_github,
        keys = listOf(repoPref(type)),
        extra = { _, list -> showRepos(list, type) },
        onClick = { host, row ->
            AddRepositoryBottomSheet.newInstance(
                type,
                PrefManager.getVal<Set<String>>(repoPref(type)).toList(),
                onRepositoryAdded = { input, mediaType ->
                    AddRepositoryBottomSheet.addRepo(input, mediaType)
                    showRepos(row.extra, mediaType)
                },
                onRepositoryRemoved = { item, mediaType ->
                    AddRepositoryBottomSheet.removeRepo(item, mediaType)
                    showRepos(row.extra, mediaType)
                }
            ).show(host.activity.supportFragmentManager, "add_repo")
        },
    )

    private fun pickInstaller(host: SettingsHost) = with(host.activity) {
        val installer = Injekt.get<BasePreferences>().extensionInstaller()
        val entries = installer.entries
        ChoiceSheet.single(
            this, getString(R.string.extension_installer),
            entries.map { ChoiceOption(it.titleResId, getString(installerDetail(it))) },
            entries.indexOf(installer.get()),
        ) { which ->
            installer.set(entries[which])
            host.refresh()
        }
    }

    private fun installerDetail(installer: BasePreferences.ExtensionInstaller) = when (installer) {
        BasePreferences.ExtensionInstaller.LEGACY -> R.string.installer_legacy_desc
        BasePreferences.ExtensionInstaller.PACKAGEINSTALLER -> R.string.installer_package_desc
        BasePreferences.ExtensionInstaller.SHIZUKU -> R.string.installer_shizuku_desc
        BasePreferences.ExtensionInstaller.PRIVATE -> R.string.installer_private_desc
    }

    private fun editUserAgent(host: SettingsHost) = with(host.activity) {
        val dialogView = DialogUserAgentBinding.inflate(layoutInflater)
        dialogView.userAgentInputLayout.isHintEnabled = false
        val editText = dialogView.userAgentTextBox
        editText.setText(PrefManager.getVal<String>(PrefName.DefaultUserAgent))
        customAlertDialog().apply {
            setTitle(R.string.user_agent)
            setCustomView(dialogView.root)
            setPosButton(R.string.ok) {
                PrefManager.setVal(PrefName.DefaultUserAgent, editText.text.toString())
            }
            setNeutralButton(R.string.reset) {
                PrefManager.removeVal(PrefName.DefaultUserAgent)
                editText.setText("")
            }
            setNegButton(R.string.cancel)
        }.show()
    }
}
