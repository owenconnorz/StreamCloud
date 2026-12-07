package com.streamcloud.app.data.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class UpdateApkCleanupTest {
    @Test
    fun onlyUpdaterApkNamesCanBeResolved() {
        val cache = Files.createTempDirectory("update-cache").toFile()
        try {
            assertNotNull(UpdateApkCleanup.resolveManagedApk(cache, "update-V123.apk"))
            assertNull(UpdateApkCleanup.resolveManagedApk(cache, "movie.apk"))
            assertNull(UpdateApkCleanup.resolveManagedApk(cache, "../update-V123.apk"))
            assertNull(UpdateApkCleanup.resolveManagedApk(cache, "update-V123.apk/../../movie.apk"))
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun cleanupRemovesOnlyManagedApksAndCanPreservePendingInstall() {
        val cache = Files.createTempDirectory("update-cache").toFile()
        try {
            val first = File(cache, "update-V123.apk").apply { writeText("apk") }
            val pending = File(cache, "update-V124.apk").apply { writeText("apk") }
            val userFile = File(cache, "movie.apk").apply { writeText("keep") }
            val otherCache = File(cache, "images").apply { mkdirs() }

            assertEquals(1, UpdateApkCleanup.deleteManagedApks(cache, keepName = pending.name))
            assertFalse(first.exists())
            assertTrue(pending.exists())
            assertTrue(userFile.exists())
            assertTrue(otherCache.exists())

            assertEquals(1, UpdateApkCleanup.deleteManagedApks(cache))
            assertFalse(pending.exists())
            assertTrue(userFile.exists())
        } finally {
            cache.deleteRecursively()
        }
    }
}
