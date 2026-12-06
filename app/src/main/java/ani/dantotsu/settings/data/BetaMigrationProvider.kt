package ani.dantotsu.settings.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import ani.dantotsu.BuildConfig
import ani.dantotsu.settings.saving.internal.PreferencePackager
import ani.dantotsu.settings.saving.internal.wrapBackupEnvelope
import java.io.FileNotFoundException
import java.util.concurrent.Executors

/**
 * Signature-checked handoff provider for migrating settings, extensions, watch history,
 * logins, and DownloadsKeys from Editotsu beta (`ani.editotsu.beta`) to stable (`ani.editotsu`).
 *
 * Rejects every caller that is not an allowed Editotsu package signed with the exact same
 * certificate as this install.
 */
class BetaMigrationProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        verifyCaller()
        val ctx = context ?: return null
        return when (method) {
            METHOD_PING -> Bundle().apply {
                putString(EXTRA_VERSION, BuildConfig.VERSION_NAME)
                putString(EXTRA_PACKAGE, ctx.packageName)
            }
            else -> null
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        verifyCaller()
        if (mode != "r") throw SecurityException("Read-only provider")
        val envelopeBytes = wrapBackupEnvelope(
            PreferencePackager.packForMigration(),
            BuildConfig.VERSION_NAME,
            System.currentTimeMillis(),
        ).toByteArray(Charsets.UTF_8)
        val pipe = ParcelFileDescriptor.createPipe()
        pipeExecutor.execute {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
                    out.write(envelopeBytes)
                    out.flush()
                }
            }
        }
        return pipe[0]
    }

    private fun verifyCaller() {
        val ctx = context ?: throw FileNotFoundException("Provider context unavailable")
        val caller = callingPackage
        val sigMatch = caller != null &&
            ctx.packageManager.checkSignatures(ctx.packageName, caller) == PackageManager.SIGNATURE_MATCH
        if (!isAuthorizedCaller(caller, sigMatch)) {
            throw SecurityException("Unauthorized migration caller: $caller")
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private val pipeExecutor = Executors.newSingleThreadExecutor()

        const val METHOD_PING = "editotsu.migration.ping"
        const val METHOD_EXPORT = "editotsu.migration.export"
        const val EXTRA_PAYLOAD = "payload"
        const val EXTRA_VERSION = "version"
        const val EXTRA_PACKAGE = "package"

        const val BETA_PACKAGE = "ani.editotsu.beta"
        const val STABLE_PACKAGE = "ani.editotsu"

        private val ALLOWED_CALLERS = setOf(
            STABLE_PACKAGE,
            "ani.editotsu.alpha",
            BETA_PACKAGE,
        )

        fun authorityFor(packageName: String): String = "$packageName.beta_migration"

        internal fun isAuthorizedCaller(callerPackage: String?, signatureMatches: Boolean): Boolean =
            signatureMatches && callerPackage != null && callerPackage in ALLOWED_CALLERS
    }
}
