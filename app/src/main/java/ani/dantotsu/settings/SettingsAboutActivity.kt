package ani.dantotsu.settings

import android.content.Intent
import android.graphics.Paint
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.client
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.SpecialUsers
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.copyToClipboard
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.AppUpdater
import ani.dantotsu.others.CustomBottomDialog
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import ani.dantotsu.settings.data.formatStorageSize
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Settings > About ([AboutScreen]). */
class SettingsAboutActivity : SettingsScreenActivity() {
    override val screen get() = AboutScreen
}

object AboutScreen : SettingsScreen("about", R.string.about, R.drawable.ic_round_info_24, R.string.about_desc) {

    override val activity get() = SettingsAboutActivity::class.java

    private val googleOnly = { !BuildConfig.FLAVOR.contains("fdroid") }

    override fun sections() = listOf(
        Section(R.string.info, listOf(
            actionRow("build", R.string.workstream_build, icon = R.drawable.ic_round_info_24,
                visible = { BuildConfig.EDITOTSU_BUILD_ID.isNotBlank() && !BuildConfig.DEBUG },
                current = { BuildConfig.EDITOTSU_BUILD_ID },
                onClick = { _, _ -> }),
            actionRow("faq", R.string.faq, R.string.faq_desc, R.drawable.ic_round_help_24, opensScreen = true,
                onClick = { host, _ -> host.activity.startActivity(Intent(host.activity, FAQActivity::class.java)) }),
            switchRow(PrefName.CheckUpdate, R.string.check_app_updates, R.string.check_app_updates_desc,
                R.drawable.ic_round_new_releases_24, visible = googleOnly),
            actionRow("devs", R.string.devs, R.string.devs_desc, R.drawable.ic_round_accessible_forward_24, opensScreen = true,
                onClick = { host, _ -> DevelopersDialogFragment().show(host.activity.supportFragmentManager, "dialog") }),
            actionRow("forks", R.string.forks, R.string.forks_desc, R.drawable.ic_round_restaurant_24, opensScreen = true,
                onClick = { host, _ -> ForksDialogFragment().show(host.activity.supportFragmentManager, "dialog") }),
        )),
        Section(R.string.settings_section_diagnostics, listOf(
            switchRow(PrefName.SharedUserID, R.string.share_username_in_crash_reports,
                R.string.share_username_in_crash_reports_desc, R.drawable.ic_round_search_24, visible = googleOnly,
                onChange = { _, on -> applyCrashlyticsIdentity(on) }),
            switchRow(PrefName.LogToFile, R.string.log_to_file, R.string.logging_warning,
                R.drawable.ic_round_edit_note_24,
                trailing = { host, box -> shareLogButton(host, box) },
                onChange = { host, _ ->
                    Logger.clearLog()
                    Logger.init(host.activity.applicationContext)
                    host.refresh()
                }),
            actionRow("debug", R.string.debug, R.string.debug_desc, R.drawable.ic_round_info_24,
                visible = { SpecialUsers.isDeveloper(Anilist.userid) },
                onClick = { host, _ -> showDebugDialog(host) }),
        )),
        Section(R.string.settings_section_legal, listOf(
            actionRow("disclaimer", R.string.disclaimer, R.string.disclaimer_desc, R.drawable.ic_round_info_24, opensScreen = true,
                onClick = { host, _ -> showDisclaimer(host) }),
            actionRow("privacy_policy", R.string.privacy_policy, R.string.privacy_policy_desc, R.drawable.ic_incognito_24, opensScreen = true,
                onClick = { host, _ -> showPrivacyPolicy(host) }),
            actionRow("license", R.string.license, R.string.license_desc, R.drawable.ic_round_info_24, opensScreen = true,
                onClick = { host, _ -> showLicense(host) }),
        )),
    )

    /**
     * The crash-report identity switch takes effect in-session (REPO_REVIEW 3.7): opt-out
     * wipes attached keys and stops collection now; opt-in re-attaches only usernames the
     * user has set.
     */
    private fun applyCrashlyticsIdentity(shareUsernames: Boolean) {
        val crashlytics = Injekt.get<CrashlyticsInterface>()
        if (!shareUsernames) {
            crashlytics.clearCustomKeys()
            crashlytics.setCrashlyticsCollectionEnabled(false)
            return
        }
        PrefManager.getVal(PrefName.AnilistUserName, null as String?)?.let { crashlytics.setCustomKey("aUsername", it) }
    }

    private fun shareLogButton(host: SettingsHost, box: android.view.ViewGroup) {
        if (!PrefManager.getVal<Boolean>(PrefName.LogToFile)) {
            box.visibility = android.view.View.GONE
            return
        }
        val context = host.activity
        val size = (48 * context.resources.displayMetrics.density).toInt()
        val label = context.getString(R.string.share_log)
        box.visibility = android.view.View.VISIBLE
        box.addView(
            com.google.android.material.button.MaterialButton(
                context,
                null,
                com.google.android.material.R.attr.materialIconButtonFilledTonalStyle,
            ).apply {
                iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                iconPadding = 0
                setIconResource(R.drawable.ic_round_share_24)
                contentDescription = label
                androidx.appcompat.widget.TooltipCompat.setTooltipText(this, label)
                setOnClickListener { Logger.shareLog(context) }
            },
            android.view.ViewGroup.LayoutParams(size, size),
        )
    }

    private fun showDisclaimer(host: SettingsHost) = with(host.activity) {
        val text = TextView(this)
        text.setText(R.string.full_disclaimer)
        // Strings come from the activity: inside apply, getString is the dialog fragment's,
        // which has no context until it is shown.
        val title = getString(R.string.disclaimer)
        val close = getString(R.string.close)
        CustomBottomDialog.newInstance().apply {
            setTitleText(title)
            addView(text)
            setNegativeButton(close) { dismiss() }
            show(supportFragmentManager, "dialog")
        }
    }

    private fun showPrivacyPolicy(host: SettingsHost): Unit = with(host.activity) {
        val text = TextView(this)
        // Tsubaky's own policy only: never fall back to another project's text.
        val pPLink = "https://raw.githubusercontent.com/Zykrave/Tsubaky-Media/main/privacy_policy.md"
        text.text = getString(R.string.loading)
        val markWon = try {
            buildMarkwon(this, false)
        } catch (e: IllegalArgumentException) {
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            val res = try {
                val out = client.get(pPLink)
                if (out.code == 200) out.text else getString(R.string.failed_to_load)
            } catch (e: Exception) {
                getString(R.string.failed_to_load)
            }
            runOnUiThread { markWon.setMarkdown(text, res) }
        }
        val title = getString(R.string.privacy_policy)
        val close = getString(R.string.close)
        CustomBottomDialog.newInstance().apply {
            setTitleText(title)
            addView(text)
            setNegativeButton(close) { dismiss() }
            show(supportFragmentManager, "dialog")
        }
    }

    private fun showLicense(host: SettingsHost) = with(host.activity) {
        val licenseUrl = "https://github.com/Zykrave/Tsubaky-Media/blob/main/LICENSE.md"
        val sourceUrl = "https://github.com/Zykrave/Tsubaky-Media"
        val text = TextView(this).apply {
            setText(R.string.license_body)
        }
        val sourceLink = TextView(this).apply {
            setText(R.string.license_view_source)
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary))
            setPadding(0, (12 * resources.displayMetrics.density).toInt(), 0, 0)
            setOnClickListener { openLinkInBrowser(sourceUrl) }
        }
        val title = getString(R.string.license)
        val viewText = getString(R.string.license_view_text)
        val close = getString(R.string.close)
        CustomBottomDialog.newInstance().apply {
            setTitleText(title)
            addView(text)
            addView(sourceLink)
            setPositiveButton(viewText) { openLinkInBrowser(licenseUrl) }
            setNegativeButton(close) { dismiss() }
            show(supportFragmentManager, "dialog")
        }
    }

    private fun showDebugDialog(host: SettingsHost) = with(host.activity) {
        val density = resources.displayMetrics.density
        val pad = (4 * density).toInt()
        var cacheBytesText = getString(R.string.cache_calculating)

        fun buildSummary(): String {
            val cooldownSec = Anilist.rateLimiter.remainingSeconds()
            val cooldownText = if (cooldownSec > 0L) "${cooldownSec}s" else "None"
            return buildString {
                appendLine("App Version: ${BuildConfig.VERSION_NAME}")
                appendLine("AniList User ID: ${Anilist.userid ?: "None"}")
                appendLine("Last HTTP Code: ${Anilist.lastHttpCode ?: "None"}")
                appendLine("Rate-Limit Cooldown: $cooldownText")
                appendLine("Last Error: ${Anilist.lastError ?: "None"}")
                append("Image Cache: $cacheBytesText")
            }
        }

        val summaryView = TextView(this).apply {
            text = buildSummary()
            setPadding(0, 0, 0, (12 * density).toInt())
            setTextIsSelectable(true)
        }

        fun dirSize(dir: java.io.File?): Long {
            if (dir == null || !dir.exists()) return 0L
            if (dir.isFile) return dir.length()
            return dir.listFiles()?.sumOf { dirSize(it) } ?: 0L
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val bytes = dirSize(Glide.getPhotoCacheDir(applicationContext))
            withContext(Dispatchers.Main) {
                if (!isFinishing && !isDestroyed) {
                    cacheBytesText = formatStorageSize(bytes)
                    summaryView.text = buildSummary()
                }
            }
        }

        val clearBtn = MaterialButton(this).apply {
            text = "Clear Image Cache"
            setOnClickListener {
                lifecycleScope.launch(Dispatchers.IO) {
                    Glide.get(applicationContext).clearDiskCache()
                    val bytes = dirSize(Glide.getPhotoCacheDir(applicationContext))
                    withContext(Dispatchers.Main) {
                        Glide.get(applicationContext).clearMemory()
                        cacheBytesText = formatStorageSize(bytes)
                        summaryView.text = buildSummary()
                        toast("Image cache cleared")
                    }
                }
            }
        }

        val updateBtn = MaterialButton(this).apply {
            text = "Force Update Check"
            setOnClickListener {
                lifecycleScope.launch(Dispatchers.IO) {
                    AppUpdater.check(this@with, true)
                }
            }
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(summaryView)
            addView(clearBtn)
            addView(updateBtn)
        }

        val title = getString(R.string.debug)
        val close = getString(R.string.close)
        CustomBottomDialog.newInstance().apply {
            setTitleText(title)
            addView(container)
            setPositiveButton("Copy Summary") {
                copyToClipboard(buildSummary(), true)
            }
            setNegativeButton(close) { dismiss() }
            show(supportFragmentManager, "debug_dialog")
        }
    }
}
