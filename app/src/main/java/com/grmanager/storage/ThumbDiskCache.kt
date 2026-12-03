package com.grmanager.storage

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Simple 64 MiB disk LRU cache for camera thumbnails under cacheDir/thumbs.
 */
class ThumbDiskCache(context: Context) {
    private val dir = File(context.cacheDir, "thumbs").apply { mkdirs() }
    private val maxBytes = 64L * 1024L * 1024L
    private val lock = Any()

    fun get(key: String): ByteArray? = synchronized(lock) {
        val file = fileFor(key)
        if (!file.exists()) return null
        file.setLastModified(System.currentTimeMillis())
        return runCatching { file.readBytes() }.getOrNull()
    }

    fun put(key: String, bytes: ByteArray) = synchronized(lock) {
        val file = fileFor(key)
        runCatching {
            file.writeBytes(bytes)
            trimIfNeeded()
        }
    }

    fun clear() = synchronized(lock) {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun trimIfNeeded() {
        val files = dir.listFiles()?.toMutableList() ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        files.sortBy { it.lastModified() }
        for (f in files) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.jpg")
    }
}
