package com.example.lxsearch.core

import java.io.File
import java.io.IOException
import kotlin.random.Random

/**
 * A restorable trash folder.
 *
 * Every trashed item lives in its own slot `trashRoot/<id>/<original name>` next to a sidecar file
 * `trashRoot/<id>/.lxtrash` holding the original path and metadata. With one sidecar per item there
 * is no shared index that can get out of sync or corrupted.
 */
class TrashManager(private val trashRoot: File) {

    data class TrashItem(
        val id: String,
        val name: String,
        val originalPath: String,
        val deletedAt: Long,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val storedFile: File,
    )

    /** Result of a restore: where the item ended up and whether that differs from its original path. */
    data class RestoreResult(val restoredTo: File, val renamed: Boolean)

    /** Moves [file] into the trash and returns its entry. Throws [IOException] if it cannot be moved. */
    fun moveToTrash(file: File, now: Long = System.currentTimeMillis()): TrashItem {
        if (!file.exists()) throw IOException("Not found: ${file.absolutePath}")
        val original = file.absoluteFile
        val isDirectory = original.isDirectory
        val size = sizeOf(original)

        val slot = newSlot(now)
        val stored = File(slot, original.name)
        if (!original.renameTo(stored)) {
            // Different volume (e.g. SD card): copy, then delete the source.
            val copied = runCatching { original.copyRecursively(stored, overwrite = false) }.getOrDefault(false)
            if (!copied || !original.deleteRecursively()) {
                stored.deleteRecursively()
                slot.deleteRecursively()
                throw IOException("Could not move to trash: ${original.absolutePath}")
            }
        }
        File(slot, SIDECAR).writeText(
            buildString {
                appendLine("originalPath=${original.absolutePath}")
                appendLine("deletedAt=$now")
                appendLine("isDirectory=$isDirectory")
                appendLine("sizeBytes=$size")
            },
            Charsets.UTF_8,
        )
        return TrashItem(slot.name, original.name, original.absolutePath, now, isDirectory, size, stored)
    }

    /** All items currently in the trash, newest first. Slots without a readable sidecar are skipped. */
    fun list(): List<TrashItem> {
        val slots = trashRoot.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return slots.mapNotNull { readSlot(it) }.sortedByDescending { it.deletedAt }
    }

    fun totalSize(): Long = list().sumOf { it.sizeBytes }

    /**
     * Moves the item back to its original path, creating parent folders as needed. If that path is
     * taken, restores next to it as "name (restored)", "name (restored 2)" and so on.
     */
    fun restore(id: String): RestoreResult {
        val item = readSlot(File(trashRoot, id)) ?: throw IOException("Trash item not found: $id")
        val originalTarget = File(item.originalPath)
        val target = freeTarget(originalTarget)
        target.parentFile?.mkdirs()
        if (!item.storedFile.renameTo(target)) {
            val copied = runCatching { item.storedFile.copyRecursively(target, overwrite = false) }.getOrDefault(false)
            if (!copied) throw IOException("Could not restore to ${target.absolutePath}")
        }
        File(trashRoot, id).deleteRecursively()
        return RestoreResult(target, renamed = target != originalTarget)
    }

    fun deletePermanently(id: String): Boolean {
        val slot = File(trashRoot, id)
        // Guard against ids like "../x" escaping the trash folder.
        if (slot.parentFile?.canonicalFile != trashRoot.canonicalFile) return false
        return slot.deleteRecursively()
    }

    /** Deletes everything in the trash. Returns the number of items removed. */
    fun emptyTrash(): Int {
        val slots = trashRoot.listFiles()?.filter { it.isDirectory } ?: return 0
        return slots.count { it.deleteRecursively() }
    }

    private fun newSlot(now: Long): File {
        trashRoot.mkdirs()
        while (true) {
            val slot = File(trashRoot, "$now-${Random.nextInt(0x10000, 0xFFFFF).toString(16)}")
            if (slot.mkdir()) return slot
        }
    }

    private fun readSlot(slot: File): TrashItem? {
        val sidecar = File(slot, SIDECAR)
        if (!sidecar.isFile) return null
        val values = sidecar.readLines(Charsets.UTF_8)
            .mapNotNull { line -> line.indexOf('=').takeIf { it > 0 }?.let { line.substring(0, it) to line.substring(it + 1) } }
            .toMap()
        val originalPath = values["originalPath"] ?: return null
        val stored = slot.listFiles()?.firstOrNull { it.name != SIDECAR } ?: return null
        return TrashItem(
            id = slot.name,
            name = stored.name,
            originalPath = originalPath,
            deletedAt = values["deletedAt"]?.toLongOrNull() ?: slot.lastModified(),
            isDirectory = values["isDirectory"]?.toBooleanStrictOrNull() ?: stored.isDirectory,
            sizeBytes = values["sizeBytes"]?.toLongOrNull() ?: sizeOf(stored),
            storedFile = stored,
        )
    }

    private fun freeTarget(original: File): File {
        if (!original.exists()) return original
        val parent = original.parentFile
        val base = if (original.isDirectory) original.name else original.nameWithoutExtension
        val ext = if (original.isDirectory || original.extension.isEmpty()) "" else ".${original.extension}"
        var n = 1
        while (true) {
            val suffix = if (n == 1) " (restored)" else " (restored $n)"
            val candidate = File(parent, "$base$suffix$ext")
            if (!candidate.exists()) return candidate
            n++
        }
    }

    companion object {
        const val SIDECAR = ".lxtrash"

        fun sizeOf(file: File): Long =
            if (file.isFile) file.length() else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
