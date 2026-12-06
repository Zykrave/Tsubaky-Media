package ani.dantotsu.settings.data

import ani.dantotsu.settings.saving.internal.BackupSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BetaMigrationTest {

    @Test
    fun authorizedCallerRequiresBothAllowlistedPackageAndMatchingSignature() {
        assertTrue(BetaMigrationProvider.isAuthorizedCaller("ani.editotsu", signatureMatches = true))
        assertTrue(BetaMigrationProvider.isAuthorizedCaller("ani.editotsu.beta", signatureMatches = true))
        assertFalse(BetaMigrationProvider.isAuthorizedCaller("ani.editotsu", signatureMatches = false))
        assertFalse(BetaMigrationProvider.isAuthorizedCaller("com.evil.app", signatureMatches = true))
        assertFalse(BetaMigrationProvider.isAuthorizedCaller(null, signatureMatches = true))
    }

    @Test
    fun authorityMatchesPackageName() {
        assertEquals(
            "ani.editotsu.beta.beta_migration",
            BetaMigrationProvider.authorityFor(BetaMigrationProvider.BETA_PACKAGE),
        )
    }

    @Test
    fun migrationKeepsDownloadKeysWhileRegularBackupSkipsThem() {
        assertFalse(BackupSections.keepHistoryKey("DownloadsKeys"))
        assertTrue(BackupSections.keepHistoryKey("DownloadsKeys", includeDownloadKeys = true))
        // Caches remain excluded even during migration
        assertFalse(BackupSections.keepHistoryKey("home_page_cache", includeDownloadKeys = true))
        assertFalse(BackupSections.keepHistoryKey("banner_123", includeDownloadKeys = true))
    }
}
