package com.streamcloud.app.data.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInstallPolicyTest {
    @Test
    fun unknownSavedMethodFallsBackToAndroidManagedInstall() {
        assertEquals(UpdateInstallMethod.SYSTEM, UpdateInstallMethod.fromId("unexpected"))
        assertEquals(UpdateInstallMethod.SYSTEM, UpdateInstallMethod.fromId(null))
        assertEquals(UpdateInstallMethod.SHIZUKU, UpdateInstallMethod.fromId(" SHIZUKU "))
    }

    @Test
    fun privilegedInstallCommandRejectsUnsafePackageNamesAndEmptyFiles() {
        assertEquals(
            "pm install -r -i com.streamcloud.app -S 1234",
            buildPrivilegedInstallCommand("com.streamcloud.app", 1234),
        )
        assertNull(buildPrivilegedInstallCommand("com.streamcloud.app;reboot", 1234))
        assertNull(buildPrivilegedInstallCommand("com.streamcloud.app", 0))
    }

    @Test
    fun noUserActionIsRequestedOnlyWhenAndroidAllowsIt() {
        assertFalse(shouldRequestNoUserAction(30, true, true))
        assertFalse(shouldRequestNoUserAction(31, false, true))
        assertFalse(shouldRequestNoUserAction(31, true, false))
        assertTrue(shouldRequestNoUserAction(31, true, true))
    }

    @Test
    fun apkSignerMustMatchInstalledCertificateOrItsRotationHistory() {
        val installed = listOf(byteArrayOf(1, 2, 3))
        val matchingArchive = listOf(byteArrayOf(1, 2, 3))
        val rotatedArchive = listOf(byteArrayOf(4, 5, 6))

        assertTrue(signerDigestsMatch(installed, matchingArchive, emptyList()))
        assertTrue(signerDigestsMatch(installed, rotatedArchive, installed))
        assertFalse(signerDigestsMatch(installed, rotatedArchive, emptyList()))
        assertFalse(signerDigestsMatch(emptyList(), matchingArchive, emptyList()))
    }

    @Test
    fun signerSelectionFallsBackToLegacySignaturesWhenModernSigningInfoIsEmpty() {
        val modern = listOf(byteArrayOf(1, 2))
        val history = listOf(byteArrayOf(3, 4), byteArrayOf(5, 6))
        val legacy = listOf(byteArrayOf(7, 8))

        assertEquals(modern, chooseSignerBytes(modern, history, legacy))
        assertEquals(listOf(history.last()), chooseSignerBytes(emptyList(), history, legacy))
        assertEquals(legacy, chooseSignerBytes(emptyList(), emptyList(), legacy))
    }

    @Test
    fun releaseDigestMustBeAFullSha256Value() {
        val digest = "a".repeat(64)
        assertEquals(digest, normalizeSha256Digest("sha256:$digest"))
        assertEquals(digest, normalizeSha256Digest(digest.uppercase()))
        assertNull(normalizeSha256Digest("sha256:short"))
    }

    @Test
    fun releaseMarkdownHeadingsAndBulletsBecomeReadableText() {
        assertEquals(
            "Changes since the previous release\n• Fixed downloads\n• Improved playback",
            formatReleaseNotes(
                "## Changes since the previous release\n* Fixed downloads\n- Improved playback",
            ),
        )
    }
}
