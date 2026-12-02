package com.blindnavai.app.utilities

import android.content.Context
import java.io.File

/**
 * Ensures camera frames and temporary OCR image caches are not permanently retained.
 */
object TempStorageCleaner {

    private const val CAPTURE_CACHE_DIR = "temp_captures"

    fun getTempCaptureDir(context: Context): File {
        val dir = File(context.cacheDir, CAPTURE_CACHE_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getTemporaryCacheBytes(context: Context): Long {
        val tempDir = File(context.cacheDir, CAPTURE_CACHE_DIR)
        return directorySizeBytes(tempDir)
    }

    fun clearTemporaryCaches(context: Context): Int {
        var deletedCount = 0
        val tempDir = File(context.cacheDir, CAPTURE_CACHE_DIR)
        if (tempDir.exists()) {
            deletedCount += deleteChildrenRecursively(tempDir)
        }
        // Clean any transient camera/picker temp images placed directly in cacheDir
        context.cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".jpg", ignoreCase = true) ||
                    file.name.endsWith(".jpeg", ignoreCase = true) ||
                    file.name.endsWith(".png", ignoreCase = true))
            ) {
                if (file.delete()) deletedCount += 1
            }
        }
        return deletedCount
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) directorySizeBytes(child) else child.length()
        }
        return total
    }

    private fun deleteChildrenRecursively(dir: File): Int {
        var count = 0
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                count += deleteChildrenRecursively(child)
            }
            if (child.delete()) {
                count += 1
            }
        }
        return count
    }
}
