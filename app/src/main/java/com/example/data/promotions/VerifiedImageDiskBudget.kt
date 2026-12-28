package com.example.data.promotions

import java.io.File

/** Only downloaded, replaceable Cosmos raster files are eligible. No user records or manually saved photos. */
internal object VerifiedImageDiskBudget {
    const val MAX_BYTES = 32L * 1024 * 1024
    private val imageName = Regex("[0-9]{8,14}\\.(png|jpg|gif|webp)")
    private val tempName = Regex("ean-[0-9]{8,14}-.*\\.tmp")
    private val lock = Any()

    fun isManagedName(name: String): Boolean = imageName.matches(name)
    /** Move the existing replaceable cache out of persistent user files. Keep only recent images. */
    fun migrateLegacy(legacy: File, destination: File) = synchronized(lock) {
        if (!legacy.isDirectory) return@synchronized
        destination.mkdirs()
        val root = runCatching { legacy.canonicalFile }.getOrNull() ?: return@synchronized
        trim(legacy)
        legacy.listFiles().orEmpty().filter { file ->
            file.isFile && imageName.matches(file.name) &&
                runCatching { file.canonicalFile == File(root, file.name) }.getOrDefault(false)
        }.forEach { old ->
            val target = File(destination, old.name)
            if (target.isFile) old.delete()
            else old.renameTo(target)
            // A failed move leaves only the bounded legacy cache for another startup.
        }
        trim(destination)
    }

    fun touch(file: File, now: Long = System.currentTimeMillis()) {
        if (imageName.matches(file.name) && file.isFile) file.setLastModified(now)
    }

    fun trim(directory: File, keep: File? = null, maxBytes: Long = MAX_BYTES, now: Long = System.currentTimeMillis()): Long = synchronized(lock) {
        val root = runCatching { directory.canonicalFile }.getOrNull() ?: return@synchronized 0L
        val items = directory.listFiles().orEmpty().filter { file ->
            file.isFile && runCatching { file.canonicalFile == File(root, file.name) }.getOrDefault(false)
        }
        items.filter { tempName.matches(it.name) && now - it.lastModified() > 24 * 60 * 60 * 1000L }
            .forEach { it.delete() }
        val images = items.filter { imageName.matches(it.name) }.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
        var bytes = images.sumOf { it.length() }
        var freed = 0L
        for (file in images) {
            if (bytes <= maxBytes) break
            if (file == keep) continue
            val size = file.length()
            if (file.delete()) { bytes -= size; freed += size }
        }
        freed
    }
}
