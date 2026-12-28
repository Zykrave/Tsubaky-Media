package ani.dantotsu.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.SpecialUsers
import ani.dantotsu.copyToClipboard
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog

object FeedbackHelper {
    const val FEEDBACK_URL = "https://forms.gle/Cb4SpjUZ7oD1K1Xg7"
    const val COLD_START_TRIGGER = 3

    @Volatile
    private var startupCheckDoneThisProcess = false

    fun shouldShowStartupPrompt(coldStarts: Int, handled: Boolean): Boolean =
        !handled && coldStarts >= COLD_START_TRIGGER

    /** Call once per cold process start (from `App.onCreate`, outside crash process). */
    fun recordColdStart() {
        val handled = PrefManager.getVal<Boolean>(PrefName.FeedbackPromptHandled)
        if (handled) return
        val current = PrefManager.getVal<Int>(PrefName.FeedbackColdStartCount)
        if (current < COLD_START_TRIGGER) {
            PrefManager.setVal(PrefName.FeedbackColdStartCount, current + 1)
        }
    }

    fun markHandled() {
        PrefManager.setVal(PrefName.FeedbackPromptHandled, true)
    }

    fun openFeedback(context: Context) {
        try {
            val emptyBrowserIntent = Intent(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                data = Uri.fromParts("http", "", null)
            }
            val browserIntent = Intent(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                data = FEEDBACK_URL.toUri()
                selector = emptyBrowserIntent
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
        } catch (_: ActivityNotFoundException) {
            handleNoBrowser(context)
        } catch (e: Exception) {
            Logger.log(e)
            handleNoBrowser(context)
        }
    }

    private fun handleNoBrowser(context: Context) {
        if (context is Activity && !context.isFinishing && !context.isDestroyed) {
            context.customAlertDialog().apply {
                setTitle(context.getString(R.string.feedback_no_browser_title))
                setMessage(context.getString(R.string.feedback_no_browser_message))
                setPosButton(context.getString(R.string.feedback_copy_link)) {
                    copyToClipboard(FEEDBACK_URL, false)
                    toast(context.getString(R.string.feedback_link_copied))
                }
                setNegButton(context.getString(R.string.close))
                show()
            }
        } else {
            copyToClipboard(FEEDBACK_URL, false)
            snackString(context.getString(R.string.feedback_no_browser_copied))
        }
    }

    private fun currentUserId(): Int? =
        Anilist.userid ?: PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()

    /**
     * Shows the one-time feedback popup on the third cold start if no other dialog is active.
     * If a developer account is signed in, skips display without marking handled so non-developer
     * sessions are unaffected. If another dialog is showing, defers to the next cold start.
     */
    fun maybeShowStartupPrompt(activity: FragmentActivity, otherStartupDialogShowing: Boolean) {
        if (SpecialUsers.isDeveloper(currentUserId())) return
        if (startupCheckDoneThisProcess) return
        startupCheckDoneThisProcess = true

        val handled = PrefManager.getVal<Boolean>(PrefName.FeedbackPromptHandled)
        val coldStarts = PrefManager.getVal<Int>(PrefName.FeedbackColdStartCount)
        if (!shouldShowStartupPrompt(coldStarts, handled)) return

        if (otherStartupDialogShowing ||
            activity.isFinishing ||
            activity.isDestroyed ||
            hasShowingDialog(activity)
        ) {
            return
        }

        activity.customAlertDialog().apply {
            setTitle(activity.getString(R.string.feedback_popup_title))
            setMessage(activity.getString(R.string.feedback_popup_message))
            setCancelable(true)
            setPosButton(activity.getString(R.string.feedback_popup_give)) {
                markHandled()
                openFeedback(activity)
            }
            setNegButton(activity.getString(R.string.feedback_popup_not_now)) {
                markHandled()
            }
            setOnCancelListener {
                markHandled()
            }
            show()
        }
    }

    private fun hasShowingDialog(activity: FragmentActivity): Boolean =
        activity.supportFragmentManager.fragments.any { frag ->
            frag is DialogFragment && frag.dialog?.isShowing == true
        }
}
