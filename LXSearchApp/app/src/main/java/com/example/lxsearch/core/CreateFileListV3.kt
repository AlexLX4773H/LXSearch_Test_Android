package com.example.lxsearch.core

import java.io.File
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.zip.ZipFile

/**
 * Create File List V3: keeps filename_list_v3.csv up to date instead of rebuilding it.
 *
 * One row per leaf gallery (a folder with images directly inside, or a .cbz/.zip), with the 25 V2
 * columns plus, from a few sampled pages, an estimate of words per page (OCR) and whether the
 * gallery is in color. Each run only reads galleries that are new or changed, drops galleries that
 * are gone, and analyses pages only for what a gallery is still missing. Writes nothing else
 * (V2's list.txt / count.txt are untouched).
 */
object CreateFileListV3 {

    data class Progress(val message: String, val current: Int = 0)

    data class Result(
        val total: Int,
        val added: Int,
        val updated: Int,
        val removed: Int,
        val unchanged: Int,
        val wordsCounted: Int,
        val wordsPending: Int,
        val colorChecked: Int,
        val colorPending: Int,
    )

    private const val CHECKPOINT_INTERVAL_MS = 60_000L
    private const val TYPE_FOLDER = "Folder"
    private const val TYPE_ARCHIVE = "Archive"

    private val COLUMN = V3_LIST_CSV_HEADERS.withIndex().associate { (index, name) -> name to index }
    private val NAME = COLUMN.getValue("Name")
    private val FOLDER = COLUMN.getValue("Folder")
    private val COUNT_FILES = COLUMN.getValue("Count Files")
    private val AVG_WORDS = COLUMN.getValue("Avg Words Per Page")
    private val EST_WORDS = COLUMN.getValue("Est Total Words")
    private val PAGES_SAMPLED = COLUMN.getValue("Pages Sampled")
    private val RAW_WORDS = COLUMN.getValue("Raw Words Per Page")
    private val IS_COLOR = COLUMN.getValue("Is Color")
    private val TYPE = COLUMN.getValue("Type")
    private val TOTAL_BYTES = COLUMN.getValue("Total Bytes")
    private val MODIFIED = COLUMN.getValue("Modified")

    private val EMPTY_COMIC_INFO = List(ComicInfoParser.ITEM_COUNT) { "" }

    /** The folders V2 scans for folders and for files (SMB is not part of V3). */
    fun defaultRoots(): List<String> = resolveReadDirectories(READ_ROOT_DIR_FOR_FOLDERS) + READ_ROOT_DIR_FOR_FILES

    /**
     * Updates [V3_CSV_FILE_NAME] in [outputDir].
     *
     * Cancelling while scanning writes nothing. Cancelling while reading pages saves the word counts
     * and color checks finished so far; the next run continues with the rest. Either way a
     * [CancellationException] is thrown.
     */
    fun run(
        outputDir: File,
        inputDir: File,
        roots: List<String> = defaultRoots(),
        analyzer: PageAnalyzer,
        workers: Int = 3,
        checkpointEvery: Int = 25,
        isCancelled: () -> Boolean = { false },
        onProgress: (Progress) -> Unit = {},
    ): Result {
        val csvFile = File(outputDir, V3_CSV_FILE_NAME)
        val normalizedRoots = FileListV3Scanner.normalizeRoots(roots)
        val scanner = FileListV3Scanner(readChapterPatterns(inputDir))

        val existing = FileListV3Store.read(csvFile)
        val scan = scanner.scan(normalizedRoots, isCancelled) { message, count -> onProgress(Progress(message, count)) }
        val merge = merge(existing, scan, normalizedRoots, isCancelled, onProgress)

        val save = { FileListV3Store.write(csvFile, sortedRows(merge.rows)) }
        save()
        val analysed = analyseGalleries(merge, analyzer, workers, checkpointEvery, isCancelled, onProgress, save)
        if (analysed.galleries > 0) save()

        return Result(
            total = merge.rows.size,
            added = merge.added,
            updated = merge.updated,
            removed = merge.removed,
            unchanged = merge.unchanged,
            wordsCounted = analysed.wordCounts,
            wordsPending = merge.rows.values.count { isPending(it) },
            colorChecked = analysed.colorChecks,
            colorPending = merge.rows.values.count { it[IS_COLOR].isBlank() },
        )
    }

    private fun readChapterPatterns(inputDir: File): List<String> {
        val file = File(inputDir, "exclude_folders_chapter_re.txt")
        if (!file.exists()) return emptyList()
        return file.readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotEmpty() }
    }

    // ---------------------------------------------------------------- delta merge

    /** The rows after the merge (keyed by their Folder cell) and the galleries still missing words or color. */
    private class Merge(
        val rows: MutableMap<String, MutableList<String>>,
        val needAnalysis: List<GalleryCandidate>,
        val added: Int,
        val updated: Int,
        val removed: Int,
        val unchanged: Int,
    )

    private fun merge(
        existing: List<List<String>>,
        scan: FileListV3Scanner.Scan,
        roots: List<String>,
        isCancelled: () -> Boolean,
        onProgress: (Progress) -> Unit,
    ): Merge {
        val existingByKey = existing.associateBy { it[FOLDER] }
        val seenKeys = scan.galleries.mapTo(HashSet()) { rowKey(it) }
        val unseen = existing.filter { it[FOLDER] !in seenKeys }
        val (kept, removed) = unseen.partition { isUnderMissingRoot(it[FOLDER], roots, scan.scannedRoots) }
        // Results of galleries that disappeared, so a moved or renamed gallery can keep them.
        val donors = removed.filter { hasAnyResult(it) }
            .groupByTo(HashMap(), { contentSignature(it) }, { it })
            .mapValues { ArrayDeque(it.value) }

        val rows = LinkedHashMap<String, MutableList<String>>()
        kept.forEach { rows[it[FOLDER]] = it.toMutableList() }
        val needAnalysis = mutableListOf<GalleryCandidate>()
        var added = 0
        var updated = 0
        var unchanged = 0

        for (gallery in scan.galleries) {
            FileListV3Scanner.throwIfCancelled(isCancelled)
            val key = rowKey(gallery)
            val old = existingByKey[key]
            if (old != null && isUnchanged(old, gallery)) {
                rows[key] = old.toMutableList()
                unchanged++
                if (needsAnalysis(old)) needAnalysis += gallery
                continue
            }
            if (old == null) added++ else updated++
            onProgress(Progress("Reading ${added + updated}: ${gallery.displayName}", added + updated))
            val row = buildRow(gallery)
            val source = old?.takeIf { hasAnyResult(it) && contentSignature(it) == contentSignature(row) }
                ?: donors[contentSignature(row)]?.pollFirst()
            if (source != null) copyResults(source, row)
            if (needsAnalysis(row)) needAnalysis += gallery
            rows[key] = row
        }
        return Merge(rows, needAnalysis, added, updated, removed.size, unchanged)
    }

    /** Rows are keyed by their Folder cell, which is the gallery path as written to the CSV. */
    private fun rowKey(gallery: GalleryCandidate): String = FileListV3Store.sanitize(gallery.path)

    /** A row whose path is inside a configured root that is missing right now (e.g. an unmounted card). */
    private fun isUnderMissingRoot(path: String, roots: List<String>, scannedRoots: List<String>): Boolean {
        val root = roots.firstOrNull { path == it || FileListV3Scanner.isInside(path, it) } ?: return false
        return root !in scannedRoots
    }

    /** Same facts as last time, so the old row is still right and nothing needs to be read. */
    private fun isUnchanged(old: List<String>, gallery: GalleryCandidate): Boolean {
        val size = if (gallery.isArchive) old[TOTAL_BYTES] == gallery.archiveBytes.toString()
        else old[COUNT_FILES] == gallery.imageNames.size.toString()
        return size &&
            old[TYPE] == typeOf(gallery) &&
            old[MODIFIED] == gallery.modified &&
            old[NAME] == FileListV3Store.sanitize(gallery.displayName)
    }

    /** Page count and exact bytes: identifies a gallery's content across moves and renames. */
    private fun contentSignature(row: List<String>): String = row[COUNT_FILES] + "|" + row[TOTAL_BYTES]

    /** No word count yet: never attempted (a count that found no readable page has Pages Sampled = 0). */
    private fun isPending(row: List<String>): Boolean = row[AVG_WORDS].isBlank() && row[PAGES_SAMPLED].isBlank()

    /** Has a word count or a color check that a row with the same content could reuse. */
    private fun hasAnyResult(row: List<String>): Boolean = !isPending(row) || row[IS_COLOR].isNotBlank()

    /** Still missing a word count or a color check. */
    private fun needsAnalysis(row: List<String>): Boolean = isPending(row) || row[IS_COLOR].isBlank()

    /** Copies the word count and color check [source] already has into [row] (same content, other row). */
    private fun copyResults(source: List<String>, row: MutableList<String>) {
        if (!isPending(source)) {
            for (column in listOf(AVG_WORDS, EST_WORDS, PAGES_SAMPLED, RAW_WORDS)) row[column] = source[column]
        }
        if (source[IS_COLOR].isNotBlank()) row[IS_COLOR] = source[IS_COLOR]
    }

    private fun typeOf(gallery: GalleryCandidate): String = if (gallery.isArchive) TYPE_ARCHIVE else TYPE_FOLDER

    private fun sortedRows(rows: Map<String, List<String>>): List<List<String>> =
        rows.entries.sortedWith(compareBy(NaturalOrderComparator) { it.key }).map { it.value }

    // ---------------------------------------------------------------- building a row

    private class GalleryStats(
        val entryCount: Int,
        val hasFolders: Boolean,
        val imageCount: Int,
        val totalBytes: Long,
        val comicInfo: List<String>,
    )

    /** A full row (V2 columns plus V3 facts) with blank word and color columns. */
    private fun buildRow(gallery: GalleryCandidate): MutableList<String> {
        val stats = if (gallery.isArchive) archiveStats(File(gallery.path)) else folderStats(gallery)
        val names = extractBrackets(gallery.displayName)
        val average = if (stats.imageCount > 0) stats.totalBytes / stats.imageCount else 0L
        val cells = listOf(
            gallery.displayName, gallery.path,
            names.extractedName,
            names.circleList.toString(),
            names.curlyList.toString(),
            names.equalList.toString(),
            names.authorList.toString(),
            names.tagList.toString(),
            names.mainTitles.toString(),
            names.mainTitlesPressed.toString(),
            names.namePressed,
        ) + stats.comicInfo + listOf(
            stats.entryCount.toString(),
            stats.hasFolders.toString(),
            convertBytesToReadableSize(stats.totalBytes),
            stats.imageCount.toString(),
            convertBytesToReadableSize(average),
        ) + listOf(
            "", "", "", "", // word columns, filled from a previous count or by OCR
            "", // color, filled from a previous check or from the sampled pages
            gallery.leafName,
            typeOf(gallery),
            stats.totalBytes.toString(),
            gallery.modified,
        )
        return cells.mapTo(ArrayList(cells.size)) { FileListV3Store.sanitize(it) }
    }

    private fun folderStats(gallery: GalleryCandidate): GalleryStats {
        val dir = File(gallery.path)
        return GalleryStats(
            entryCount = gallery.entryCount,
            hasFolders = gallery.hasSubfolders,
            imageCount = gallery.imageNames.size,
            totalBytes = gallery.imageNames.sumOf { File(dir, it).length() },
            comicInfo = folderComicInfo(dir, gallery),
        )
    }

    /** ComicInfo in the gallery folder, else in the folder its name came from. */
    private fun folderComicInfo(dir: File, gallery: GalleryCandidate): List<String> {
        gallery.comicInfoName?.let { return ComicInfoParser.parseFile(File(dir, it)) }
        val namedAfter = gallery.namedAfter ?: return EMPTY_COMIC_INFO
        val name = namedAfter.list()?.firstOrNull { ComicInfoParser.isComicInfoName(it) } ?: return EMPTY_COMIC_INFO
        return ComicInfoParser.parseFile(File(namedAfter, name))
    }

    /** Counts from the zip's central directory (nothing is decompressed except ComicInfo). */
    private fun archiveStats(file: File): GalleryStats {
        val size = file.length()
        return try {
            ZipFile(file).use { zip ->
                var entries = 0
                var hasFolders = false
                var images = 0
                var comicInfo: List<String>? = null
                for (entry in zip.entries()) {
                    if ('/' in entry.name) hasFolders = true
                    if (entry.isDirectory) continue
                    entries++
                    val baseName = entry.name.substringAfterLast('/')
                    if (LocalMedia.isImage(baseName) && !baseName.startsWith(".")) {
                        images++
                    } else if (comicInfo == null && ComicInfoParser.isComicInfoName(baseName)) {
                        val text = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                        comicInfo = ComicInfoParser.parseContent(baseName, text)
                    }
                }
                GalleryStats(entries, hasFolders, images, size, comicInfo ?: EMPTY_COMIC_INFO)
            }
        } catch (_: Exception) {
            // Damaged archive: list it with its size so it can still be found.
            GalleryStats(0, false, 0, size, EMPTY_COMIC_INFO)
        }
    }

    // ---------------------------------------------------------------- page analysis (words, color)

    /**
     * What one gallery's sampled pages gave: [words] and [rawWords] (before the word filter) only if
     * [countedWords], [isColor] only if asked.
     */
    private class GalleryResult(
        val gallery: GalleryCandidate,
        val countedWords: Boolean,
        val words: WordCount.Stats?,
        val rawWords: WordCount.Stats?,
        val isColor: Boolean?,
    )

    /** How many galleries were read, and how many word counts and color checks that filled in. */
    private class Analysed(val galleries: Int, val wordCounts: Int, val colorChecks: Int)

    /**
     * Reads the sampled pages of [Merge.needAnalysis] on [workers] threads, filling in only what each
     * gallery is missing, and saves with [save] every [checkpointEvery] galleries or
     * [CHECKPOINT_INTERVAL_MS].
     */
    private fun analyseGalleries(
        merge: Merge,
        analyzer: PageAnalyzer,
        workers: Int,
        checkpointEvery: Int,
        isCancelled: () -> Boolean,
        onProgress: (Progress) -> Unit,
        save: () -> Unit,
    ): Analysed {
        val queue = merge.needAnalysis.sortedWith(compareBy(NaturalOrderComparator) { it.path })
        if (queue.isEmpty()) return Analysed(0, 0, 0)
        val threads = workers.coerceAtLeast(1)
        val executor = Executors.newFixedThreadPool(threads)
        val completion = ExecutorCompletionService<GalleryResult?>(executor)
        var next = 0
        var inFlight = 0
        var done = 0
        var wordCounts = 0
        var colorChecks = 0
        var sinceSave = 0
        var lastSave = System.currentTimeMillis()

        fun submitNext() {
            val gallery = queue[next++]
            // Rows are only written on this thread, so reading what is missing here is safe.
            val row = merge.rows.getValue(rowKey(gallery))
            val needsWords = isPending(row)
            val needsColor = row[IS_COLOR].isBlank()
            completion.submit { readGallery(gallery, needsWords, needsColor, analyzer, isCancelled) }
            inFlight++
        }

        try {
            while (inFlight < threads && next < queue.size) submitNext()
            while (inFlight > 0) {
                val finished = try {
                    completion.take().get()
                } catch (e: ExecutionException) {
                    // A gallery crashed (e.g. out of memory): keep what is done, report the real error.
                    save()
                    throw e.cause ?: e
                }
                inFlight--
                if (finished != null) {
                    merge.rows[rowKey(finished.gallery)]?.let { row ->
                        if (finished.countedWords) {
                            applyWords(row, finished.words, finished.rawWords)
                            wordCounts++
                        }
                        finished.isColor?.let {
                            row[IS_COLOR] = it.toString()
                            colorChecks++
                        }
                    }
                    done++
                    sinceSave++
                    onProgress(Progress("Pages $done/${queue.size}: ${finished.gallery.displayName}", done))
                }
                if (isCancelled()) {
                    save()
                    onProgress(Progress("Saved $done of ${queue.size} galleries. Run V3 again to continue.", done))
                    throw CancellationException("Create File List (V3) aborted by user")
                }
                if (sinceSave >= checkpointEvery || System.currentTimeMillis() - lastSave >= CHECKPOINT_INTERVAL_MS) {
                    save()
                    sinceSave = 0
                    lastSave = System.currentTimeMillis()
                }
                if (next < queue.size) submitNext()
            }
        } finally {
            executor.shutdownNow()
            // Do not close the analyzer or hand off to the next job while a page is still in use.
            executor.awaitTermination(Long.MAX_VALUE, java.util.concurrent.TimeUnit.NANOSECONDS)
        }
        return Analysed(done, wordCounts, colorChecks)
    }

    /**
     * Reads the sampled pages of one gallery once, with OCR only if [needsWords]; null if cancelled
     * before all its pages were read. A gallery with no readable page is not in color.
     */
    private fun readGallery(
        gallery: GalleryCandidate,
        needsWords: Boolean,
        needsColor: Boolean,
        analyzer: PageAnalyzer,
        isCancelled: () -> Boolean,
    ): GalleryResult? {
        val pages = try {
            LocalMedia.pages(File(gallery.path))
        } catch (_: Exception) {
            emptyList()
        }
        val counts = ArrayList<Int?>()
        val rawCounts = ArrayList<Int?>()
        var colorPages = 0
        var checkedPages = 0
        for (index in WordCount.sampleIndexes(pages.size)) {
            if (isCancelled()) return null
            val analysis = try {
                analyzer.analyze(pages[index], countWords = needsWords)
            } catch (_: Exception) {
                null
            }
            if (needsWords) {
                counts += analysis?.words
                rawCounts += analysis?.rawWords
            }
            analysis?.isColor?.let { color ->
                checkedPages++
                if (color) colorPages++
            }
        }
        return GalleryResult(
            gallery = gallery,
            countedWords = needsWords,
            words = if (needsWords) WordCount.average(counts) else null,
            rawWords = if (needsWords) WordCount.average(rawCounts) else null,
            isColor = if (needsColor) ColorCheck.isColorGallery(colorPages, checkedPages) else null,
        )
    }

    private fun applyWords(row: MutableList<String>, stats: WordCount.Stats?, rawStats: WordCount.Stats?) {
        row[RAW_WORDS] = rawStats?.let { String.format(Locale.US, "%.1f", it.avgWordsPerPage) } ?: ""
        if (stats == null) {
            row[AVG_WORDS] = ""
            row[EST_WORDS] = ""
            row[PAGES_SAMPLED] = "0"
            return
        }
        val pages = row[COUNT_FILES].toIntOrNull() ?: 0
        row[AVG_WORDS] = String.format(Locale.US, "%.1f", stats.avgWordsPerPage)
        row[EST_WORDS] = Math.round(stats.avgWordsPerPage * pages).toString()
        row[PAGES_SAMPLED] = stats.pagesSampled.toString()
    }
}
