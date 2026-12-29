package ani.dantotsu.connections

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import ani.dantotsu.R
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Prompts the user to pick an installed browser for OAuth login URLs (AniList / MAL)
 * with an optional "Remember my choice" toggle persisted in [PrefName.LoginBrowserPackage].
 */
object LoginBrowserPicker {

    private data class BrowserOption(
        val packageName: String,
        val label: String,
        val icon: Drawable,
    )

    fun openLoginUrl(context: Context, url: String) {
        val uri = url.toUri()
        val pm = context.packageManager
        val browsers = queryInstalledBrowsers(context, pm)

        val savedPackage = PrefManager.getVal<String>(PrefName.LoginBrowserPackage)
        if (savedPackage.isNotBlank()) {
            val stillInstalled = browsers.any { it.packageName == savedPackage }
            if (stillInstalled) {
                launchInBrowser(context, uri, savedPackage)
                return
            }
            // Saved browser was uninstalled; clear and ask again.
            PrefManager.setVal(PrefName.LoginBrowserPackage, "")
        }

        if (browsers.isEmpty()) {
            if (!LoginWebActivity.open(context, url)) {
                openLinkInBrowser(url)
            }
            return
        }

        val activity = findActivity(context)
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            launchInBrowser(context, uri, browsers.first().packageName)
            return
        }

        showPickerDialog(activity, uri, browsers)
    }

    private fun queryInstalledBrowsers(context: Context, pm: PackageManager): List<BrowserOption> {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PackageManager.MATCH_ALL
        } else {
            0
        }
        val resolved: List<ResolveInfo> = pm.queryIntentActivities(probe, flags)
        return resolved
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                BrowserOption(
                    packageName = info.activityInfo.packageName,
                    label = info.loadLabel(pm).toString().ifBlank { info.activityInfo.packageName },
                    icon = info.loadIcon(pm),
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun showPickerDialog(
        activity: Activity,
        uri: Uri,
        browsers: List<BrowserOption>,
    ) {
        val d = activity.resources.displayMetrics.density
        val padH = (20 * d).toInt()
        val padV = (10 * d).toInt()
        val iconSize = (32 * d).toInt()
        val iconGap = (14 * d).toInt()

        val rememberCheck = MaterialCheckBox(activity).apply {
            text = activity.getString(R.string.login_browser_remember)
            isChecked = false
            setPadding((4 * d).toInt(), 0, 0, 0)
        }

        val listView = ListView(activity).apply {
            divider = null
            dividerHeight = 0
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, (8 * d).toInt(), padH, 0)
            addView(
                listView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                ),
            )
            addView(
                rememberCheck,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = (8 * d).toInt() },
            )
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.login_browser_choose)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .create()

        listView.adapter = object : ArrayAdapter<BrowserOption>(activity, 0, browsers) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = (convertView as? LinearLayout) ?: LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((4 * d).toInt(), padV, (4 * d).toInt(), padV)
                    val iv = ImageView(activity).apply {
                        id = android.R.id.icon
                        layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                            marginEnd = iconGap
                        }
                    }
                    val tv = TextView(activity).apply {
                        id = android.R.id.text1
                        textSize = 15f
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f,
                        )
                    }
                    addView(iv)
                    addView(tv)
                }
                val item = getItem(position)!!
                row.findViewById<ImageView>(android.R.id.icon).setImageDrawable(item.icon)
                row.findViewById<TextView>(android.R.id.text1).text = item.label
                return row
            }
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val selected = browsers.getOrNull(position) ?: return@setOnItemClickListener
            if (rememberCheck.isChecked) {
                PrefManager.setVal(PrefName.LoginBrowserPackage, selected.packageName)
            }
            dialog.dismiss()
            launchInBrowser(activity, uri, selected.packageName)
        }

        dialog.show()
    }

    private fun launchInBrowser(context: Context, uri: Uri, packageName: String) {
        try {
            val customTabs = CustomTabsIntent.Builder().build()
            customTabs.intent.setPackage(packageName)
            customTabs.launchUrl(context, uri)
        } catch (_: Throwable) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(packageName)
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Throwable) {
                openLinkInBrowser(uri.toString())
            }
        }
    }

    private fun findActivity(context: Context): Activity? {
        var cur: Context? = context
        while (cur is ContextWrapper) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return null
    }
}
