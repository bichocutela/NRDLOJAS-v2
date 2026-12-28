package com.example.data.promotions

import com.example.util.UpdateChecker
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VerifiedImageDiskBudgetTest {
    @get:Rule val folder = TemporaryFolder()
    @Test fun retainsNewestPhotoAndPrunesOnlyDerivedImages() {
        val root = folder.newFolder("verified_cosmos_images")
        fun file(name: String, value: Long) = File(root, name).apply { writeBytes(ByteArray(10)); setLastModified(value) }
        val old = file("7891132165674.png", 1000)
        val recent = file("7891132165407.png", 2000)
        val active = file("7891132165421.png", 3000)
        val unrelated = file("report.pdf", 500)
        assertEquals(10L, VerifiedImageDiskBudget.trim(root, keep = active, maxBytes = 20, now = 4000))
        assertFalse(old.exists()); assertTrue(recent.exists()); assertTrue(active.exists()); assertTrue(unrelated.exists())
    }
    @Test fun relocationMovesOnlyDerivedImagesOutOfPersistentFiles() {
        val source = folder.newFolder("old")
        val target = folder.newFolder("cache")
        val photo = File(source, "7891132165674.png").apply { writeBytes(ByteArray(10)) }
        val personal = File(source, "manual-photo.png").apply { writeBytes(ByteArray(10)) }
        VerifiedImageDiskBudget.migrateLegacy(source, target)
        assertFalse(photo.exists())
        assertTrue(File(target, photo.name).exists())
        assertTrue(personal.exists())
    }
    @Test fun installedApksOnlyAreEligibleForCleanup() {
        assertTrue(UpdateChecker.expiredUpdateApk("nrd", 1038, "nrd", 1038))
        assertTrue(UpdateChecker.expiredUpdateApk("nrd", 1038, "nrd", 1037))
        assertFalse(UpdateChecker.expiredUpdateApk("nrd", 1038, "nrd", 1039))
        assertFalse(UpdateChecker.expiredUpdateApk("nrd", 1038, "other", 1037))
        assertFalse(UpdateChecker.expiredUpdateApk("nrd", 1038, null, 0))
    }
}
