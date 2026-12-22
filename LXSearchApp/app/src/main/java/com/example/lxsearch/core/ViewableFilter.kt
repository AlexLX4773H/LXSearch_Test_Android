package com.example.lxsearch.core

/** Why Search and View hides a result by default. */
enum class HiddenReason(val label: String) {
    EMPTY("Empty"),
    SMB("SMB"),
    MISSING("Not found"),
    TOO_SMALL("Under 10 KB"),
}

/**
 * Decides whether a search hit is worth showing in Search and View.
 *
 * @param kind What the path is on this device ([LocalMedia.classify]).
 * @param hasViewableFiles For folders: whether the live check ([LocalMedia.probeImages]) found images or text.
 * @param fileSizeBytes Size of the file on disk; only used for archives.
 * @return the reason to hide it, or null to show it.
 */
fun hiddenReason(kind: LocalMedia.Kind, hasViewableFiles: Boolean, fileSizeBytes: Long): HiddenReason? = when (kind) {
    LocalMedia.Kind.FOLDER -> if (!hasViewableFiles) HiddenReason.EMPTY else null
    LocalMedia.Kind.ARCHIVE -> if (fileSizeBytes <= MIN_EMPTY_SIZE) HiddenReason.TOO_SMALL else null
    LocalMedia.Kind.IMAGE, LocalMedia.Kind.TEXT, LocalMedia.Kind.OTHER -> null
    LocalMedia.Kind.SMB -> HiddenReason.SMB
    LocalMedia.Kind.MISSING -> HiddenReason.MISSING
}

/** .torrent files are never returned by Search and View. */
fun isTorrent(name: String): Boolean = name.endsWith(".torrent", ignoreCase = true)
