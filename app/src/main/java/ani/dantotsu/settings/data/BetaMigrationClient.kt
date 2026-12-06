package ani.dantotsu.settings.data

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import ani.dantotsu.util.Logger

/**
 * Client helper for Editotsu stable (`ani.editotsu`) to detect and import data from a
 * same-signature `ani.editotsu.beta` install via [BetaMigrationProvider].
 */
object BetaMigrationClient {

    /** True when a beta install signed with the same certificate is present and reachable. */
    fun hasMigratableBeta(context: Context): Boolean {
        if (context.packageName == BetaMigrationProvider.BETA_PACKAGE) return false
        val sigOk = runCatching {
            context.packageManager.checkSignatures(
                context.packageName,
                BetaMigrationProvider.BETA_PACKAGE,
            ) == PackageManager.SIGNATURE_MATCH
        }.getOrDefault(false)
        if (!sigOk) return false
        val uri = Uri.parse("content://${BetaMigrationProvider.authorityFor(BetaMigrationProvider.BETA_PACKAGE)}")
        return runCatching {
            context.contentResolver.call(uri, BetaMigrationProvider.METHOD_PING, null, null) != null
        }.getOrDefault(false)
    }

    /** Pulls the signed beta migration envelope and opens the standard restore confirmation flow. */
    fun importFromBeta(activity: Activity): Boolean {
        if (!hasMigratableBeta(activity)) return false
        val uri = Uri.parse("content://${BetaMigrationProvider.authorityFor(BetaMigrationProvider.BETA_PACKAGE)}")
        val bundle = runCatching {
            activity.contentResolver.call(uri, BetaMigrationProvider.METHOD_EXPORT, null, null)
        }.onFailure {
            Logger.log("Beta migration export failed: ${it.message}")
        }.getOrNull() ?: return false
        val payload = bundle.getString(BetaMigrationProvider.EXTRA_PAYLOAD) ?: return false
        BackupRestore.restore(
            activity = activity,
            bytes = payload.toByteArray(Charsets.UTF_8),
            name = "beta_migration.ani",
            confirm = true,
        )
        return true
    }
}
