package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CreateFileListV3Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var outputDir: File
    private lateinit var inputDir: File
    private lateinit var lib: File

    private val csv: File get() = File(outputDir, "filename_list_v3.csv")

    @Before
    fun setUp() {
        val base = tempFolder.newFolder("v3")
        outputDir = File(base, "output")
        inputDir = File(base, "input").apply { mkdirs() }
        File(inputDir, "exclude_folders_chapter_re.txt").writeText(
            """
            [\s\d-]*chapter[\s\d]*$
            [\s\d-]*volume[\s\d]*$
            oneshot
            """.trimIndent()
        )
        lib = tempFolder.newFolder("lib")
    }

    /**
     * Stands in for OCR and the color check: records each page it is asked to read (and whether
     * words were wanted) and answers [words] / [color] for it.
     */
    private class FakeAnalyzer(
        private val onPage: (pagesReadSoFar: Int) -> Unit = {},
        private val color: (pageKey: String) -> Boolean = { false },
        private val words: (pageKey: String) -> Int = { 12 },
        private val rawWords: (pageKey: String) -> Int = words,
    ) : PageAnalyzer {
        val pagesRead: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val wordRequests: MutableList<Boolean> = Collections.synchronizedList(mutableListOf())
        override fun analyze(page: LocalMedia.Page, countWords: Boolean): PageAnalysis {
            pagesRead.add(page.key)
            wordRequests.add(countWords)
            onPage(pagesRead.size)
            return PageAnalysis(
                words = if (countWords) words(page.key) else null,
                rawWords = if (countWords) rawWords(page.key) else null,
                isColor = color(page.key),
            )
        }
    }

    /** A folder of .jpg pages, one per size given, named 001.jpg, 002.jpg, ... */
    private fun gallery(parent: File, name: String, vararg pageSizes: Int): File {
        val dir = File(parent, name).apply { mkdirs() }
        pageSizes.forEachIndexed { i, size -> File(dir, "%03d.jpg".format(i + 1)).writeBytes(ByteArray(size)) }
        return dir
    }

    private fun zip(parent: File, name: String, entries: Map<String, Int>): File {
        parent.mkdirs()
        val file = File(parent, name)
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (entry, size) ->
                out.putNextEntry(ZipEntry(entry))
                out.write(ByteArray(size))
                out.closeEntry()
            }
        }
        return file
    }

    private fun runV3(
        roots: List<File>,
        analyzer: PageAnalyzer = FakeAnalyzer(),
        isCancelled: () -> Boolean = { false },
        checkpointEvery: Int = 25,
    ) = CreateFileListV3.run(
        outputDir = outputDir,
        inputDir = inputDir,
        roots = roots.map { it.absolutePath },
        analyzer = analyzer,
        isCancelled = isCancelled,
        workers = 1,
        checkpointEvery = checkpointEvery,
    )

    /** The written CSV's rows keyed by their Folder column, each as header → cell. */
    private fun rows(): Map<String, Map<String, String>> {
        val lines = csv.readLines(Charsets.UTF_8)
        val header = lines.first().split(LIST_CSV_DELIMITER)
        return lines.drop(1).map { line ->
            val cells = line.split(LIST_CSV_DELIMITER)
            assertEquals("cells in: $line", header.size, cells.size)
            header.zip(cells).toMap()
        }.associateBy { it.getValue("Folder") }
    }

    // ---------------------------------------------------------------- what gets indexed

    @Test
    fun indexesImageFoldersAndZipArchivesOnly() {
        val alpha = gallery(lib, "[Circle] Alpha [Author]", 10, 20)
        val inner = gallery(File(lib, "Series Container"), "Inner Gallery", 5)
        val beta = zip(lib, "Beta.cbz", mapOf("001.jpg" to 5, "002.jpg" to 5))
        File(lib, "Gamma.rar").writeBytes(ByteArray(50))
        gallery(lib, ".hidden", 5)
        File(lib, "notes.txt").writeText("x")

        runV3(listOf(lib))

        val rows = rows()
        assertEquals(setOf(alpha.absolutePath, inner.absolutePath, beta.absolutePath), rows.keys)
        assertEquals("Folder", rows.getValue(alpha.absolutePath)["Type"])
        assertEquals("Archive", rows.getValue(beta.absolutePath)["Type"])
    }

    @Test
    fun scansARootNestedInsideAnotherRootOnlyOnce() {
        val files = File(lib, "Files")
        zip(files, "Book.cbz", mapOf("001.jpg" to 5))

        runV3(listOf(lib, files))

        assertEquals(2, csv.readLines(Charsets.UTF_8).size) // header + one row
    }

    // ---------------------------------------------------------------- naming

    @Test
    fun namesADefaultChapterFolderAfterItsParent() {
        val chapter = gallery(File(lib, "[Circle] Real Title"), "Chapter 1", 10)

        runV3(listOf(lib))

        val row = rows().getValue(chapter.absolutePath)
        assertEquals("[Circle] Real Title", row["Name"])
        assertEquals("Real Title", row["Extracted Name"])
        assertEquals("Chapter 1", row["Leaf Name"])
    }

    @Test
    fun walksUpPastSeveralDefaultNames() {
        val chapter = gallery(File(lib, "Real Title/Volume 2"), "Chapter 3", 10)

        runV3(listOf(lib))

        assertEquals("Real Title", rows().getValue(chapter.absolutePath)["Name"])
    }

    @Test
    fun keepsADefaultNameThatSitsDirectlyUnderTheRoot() {
        val chapter = gallery(lib, "Chapter 5", 10)

        runV3(listOf(lib))

        assertEquals("Chapter 5", rows().getValue(chapter.absolutePath)["Name"])
    }

    @Test
    fun namesADefaultChapterArchiveAfterItsFolder() {
        val archive = zip(File(lib, "Real Title"), "Chapter 1.cbz", mapOf("001.jpg" to 5))

        runV3(listOf(lib))

        val row = rows().getValue(archive.absolutePath)
        assertEquals("Real Title", row["Name"])
        assertEquals("Chapter 1.cbz", row["Leaf Name"])
    }

    @Test
    fun namesAnArchiveWithoutItsExtension() {
        val archive = zip(lib, "[Circle] Book.cbz", mapOf("001.jpg" to 5))

        runV3(listOf(lib))

        assertEquals("[Circle] Book", rows().getValue(archive.absolutePath)["Name"])
    }

    // ---------------------------------------------------------------- columns

    @Test
    fun writesTheV2ColumnsFollowedByWordAndDeltaColumns() {
        gallery(lib, "Alpha", 10)

        runV3(listOf(lib))

        val header = csv.readLines(Charsets.UTF_8).first().split(LIST_CSV_DELIMITER)
        val extras = listOf(
            "Avg Words Per Page", "Est Total Words", "Pages Sampled", "Raw Words Per Page", "Is Color",
            "Leaf Name", "Type", "Total Bytes", "Modified",
        )
        assertEquals(V2_LIST_CSV_HEADERS + extras, header)
    }

    @Test
    fun folderRowsCarrySizesPageCountsAndWordStats() {
        val alpha = gallery(lib, "Alpha", 10, 20)
        val counter = FakeAnalyzer(words = { key -> if (key.endsWith("001.jpg")) 7 else 8 })

        runV3(listOf(lib), counter)

        val row = rows().getValue(alpha.absolutePath)
        assertEquals("2", row["Count Items"])
        assertEquals("false", row["Has Folders"])
        assertEquals("30.0 B", row["Total Size"])
        assertEquals("2", row["Count Files"])
        assertEquals("15.0 B", row["Average Size"])
        assertEquals("30", row["Total Bytes"])
        assertEquals("7.5", row["Avg Words Per Page"])
        assertEquals("15", row["Est Total Words"])
        assertEquals("2", row["Pages Sampled"])
        assertTrue(row.getValue("Modified").matches(Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")))
    }

    @Test
    fun archiveRowsDescribeTheZipContents() {
        val archive = zip(
            lib, "Book.cbz",
            linkedMapOf("001.jpg" to 10, "002.png" to 10, "extra/003.jpg" to 10, "ComicInfo.xml" to 3, "readme.txt" to 2),
        )
        val counter = FakeAnalyzer()

        runV3(listOf(lib), counter)

        val row = rows().getValue(archive.absolutePath)
        assertEquals("5", row["Count Items"])
        assertEquals("true", row["Has Folders"])
        assertEquals("3", row["Count Files"])
        assertEquals(archive.length().toString(), row["Total Bytes"])
        // 3 pages: the first and last are skipped, the middle one is read from inside the zip.
        assertEquals(listOf("002.png"), counter.pagesRead)
    }

    @Test
    fun replacesTheCsvDelimiterInsideCells() {
        gallery(lib, "Bad${LIST_CSV_DELIMITER}Name", 10)

        runV3(listOf(lib))

        assertEquals("Bad Name", rows().values.single()["Name"])
    }

    // ---------------------------------------------------------------- color

    @Test
    fun readsThirtyPercentOfALongGallerysPages() {
        val long = gallery(lib, "Long", *IntArray(20) { 10 + it })
        val analyzer = FakeAnalyzer()

        runV3(listOf(lib), analyzer)

        assertEquals(6, analyzer.pagesRead.size)
        assertEquals("6", rows().getValue(long.absolutePath)["Pages Sampled"])
    }

    @Test
    fun keepsTheUnfilteredWordCountNextToTheCountedOne() {
        // OCR found text on every page, but none of it passed the word filter.
        val filtered = gallery(lib, "Filtered", 10, 11, 12, 13, 14, 15, 16)

        runV3(listOf(lib), FakeAnalyzer(words = { 0 }, rawWords = { 7 }))

        val row = rows().getValue(filtered.absolutePath)
        assertEquals("0.0", row["Avg Words Per Page"])
        assertEquals("7.0", row["Raw Words Per Page"])
    }

    @Test
    fun marksAGalleryColorWhenAtLeastHalfItsSampledPagesAre() {
        // 7 pages: pages 2..6 are sampled. 3 of them colored in one gallery, 2 in the other.
        val color = gallery(lib, "Color", 10, 11, 12, 13, 14, 15, 16)
        val mono = gallery(lib, "Mono", 20, 21, 22, 23, 24, 25, 26)
        val colored = setOf(
            File(color, "002.jpg").path, File(color, "003.jpg").path, File(color, "004.jpg").path,
            File(mono, "002.jpg").path, File(mono, "003.jpg").path,
        )

        runV3(listOf(lib), FakeAnalyzer(color = { it in colored }))

        assertEquals("true", rows().getValue(color.absolutePath)["Is Color"])
        assertEquals("false", rows().getValue(mono.absolutePath)["Is Color"])
    }

    @Test
    fun fillsInColorForRowsCountedBeforeTheColumnExistedWithoutRecountingWords() {
        val alpha = gallery(lib, "Alpha", 10, 20)
        runV3(listOf(lib), FakeAnalyzer(words = { 6 }))
        // Rewrite the file the way an earlier V3 wrote it: no "Is Color" column.
        val lines = csv.readLines(Charsets.UTF_8)
        val colorColumn = lines.first().split(LIST_CSV_DELIMITER).indexOf("Is Color")
        csv.writeText(lines.joinToString("\n", postfix = "\n") { line ->
            line.split(LIST_CSV_DELIMITER).filterIndexed { i, _ -> i != colorColumn }.joinToString(LIST_CSV_DELIMITER.toString())
        }, Charsets.UTF_8)
        val analyzer = FakeAnalyzer(color = { true }, words = { 99 })

        val result = runV3(listOf(lib), analyzer)

        val row = rows().getValue(alpha.absolutePath)
        assertEquals("true", row["Is Color"])
        assertEquals("6.0", row["Avg Words Per Page"])
        assertTrue(analyzer.wordRequests.isNotEmpty())
        assertTrue("no OCR for rows that already have words", analyzer.wordRequests.none { it })
        assertEquals(1, result.colorChecked)
        assertEquals(0, result.wordsCounted)
    }

    // ---------------------------------------------------------------- delta

    @Test
    fun aSecondRunWithoutChangesKeepsEveryRowAndReadsNoPages() {
        gallery(lib, "Alpha", 10, 20)
        zip(lib, "Beta.cbz", mapOf("001.jpg" to 5))
        runV3(listOf(lib))
        val firstText = csv.readText(Charsets.UTF_8)
        val counter = FakeAnalyzer()

        val result = runV3(listOf(lib), counter)

        assertEquals(firstText, csv.readText(Charsets.UTF_8))
        assertTrue(counter.pagesRead.isEmpty())
        assertEquals(2, result.unchanged)
        assertEquals(0, result.added + result.updated + result.removed)
    }

    @Test
    fun reportsAddedUpdatedAndRemovedGalleries() {
        val a = gallery(lib, "A", 10)
        val b = gallery(lib, "B", 10)
        val c = gallery(lib, "C", 10)
        runV3(listOf(lib))
        val d = gallery(lib, "D", 15)
        assertTrue(b.deleteRecursively())
        File(c, "002.jpg").writeBytes(ByteArray(10))
        val counter = FakeAnalyzer()

        val result = runV3(listOf(lib), counter)

        assertEquals(1, result.added)
        assertEquals(1, result.updated)
        assertEquals(1, result.removed)
        assertEquals(1, result.unchanged)
        assertEquals(3, result.total)
        assertEquals(setOf(a.absolutePath, c.absolutePath, d.absolutePath), rows().keys)
        assertEquals("2", rows().getValue(c.absolutePath)["Count Files"])
        assertEquals(2, result.wordsCounted)
        assertEquals(0, result.wordsPending)
        assertEquals(2, result.colorChecked)
        assertEquals(0, result.colorPending)
        assertTrue("A is unchanged and must not be read again", counter.pagesRead.none { it.startsWith(a.absolutePath) })
    }

    @Test
    fun refreshesAGalleryWhosePagesChangedButNotTheirCount() {
        val alpha = gallery(lib, "Alpha", 10)
        runV3(listOf(lib))
        File(alpha, "001.jpg").writeBytes(ByteArray(40))
        assertTrue(alpha.setLastModified(alpha.lastModified() + 5_000))

        val result = runV3(listOf(lib))

        assertEquals(1, result.updated)
        assertEquals("40", rows().getValue(alpha.absolutePath)["Total Bytes"])
    }

    @Test
    fun reusesWordCountsWhenAGalleryMovesToAnotherRoot() {
        val rootA = tempFolder.newFolder("rootA")
        val rootB = tempFolder.newFolder("rootB")
        val original = gallery(rootA, "Moved Title", 10, 20, 30)
        runV3(listOf(rootA, rootB), FakeAnalyzer(color = { true }, words = { 9 }, rawWords = { 11 }))
        val moved = File(rootB, "Moved Title")
        assertTrue(original.renameTo(moved))
        val counter = FakeAnalyzer(words = { 1 })

        val result = runV3(listOf(rootA, rootB), counter)

        assertTrue(counter.pagesRead.isEmpty())
        assertEquals("9.0", rows().getValue(moved.absolutePath)["Avg Words Per Page"])
        assertEquals("11.0", rows().getValue(moved.absolutePath)["Raw Words Per Page"])
        assertEquals("true", rows().getValue(moved.absolutePath)["Is Color"])
        assertEquals(1, result.added)
        assertEquals(1, result.removed)
    }

    @Test
    fun keepsTheRowsOfARootThatIsMissing() {
        val rootA = tempFolder.newFolder("rootA")
        val rootB = tempFolder.newFolder("rootB")
        gallery(rootA, "A", 10)
        val b = gallery(rootB, "B", 10)
        runV3(listOf(rootA, rootB))
        assertTrue(rootB.deleteRecursively())

        val result = runV3(listOf(rootA, rootB))

        assertTrue(b.absolutePath in rows().keys)
        assertEquals(0, result.removed)
    }

    @Test
    fun dropsRowsOutsideTheConfiguredRoots() {
        val rootA = tempFolder.newFolder("rootA")
        val rootB = tempFolder.newFolder("rootB")
        gallery(rootA, "A", 10)
        val b = gallery(rootB, "B", 10)
        runV3(listOf(rootA, rootB))

        val result = runV3(listOf(rootA))

        assertFalse(b.absolutePath in rows().keys)
        assertEquals(1, result.removed)
    }

    // ---------------------------------------------------------------- cancel and checkpoints

    @Test
    fun cancellingDuringTheScanWritesNothing() {
        gallery(lib, "A", 10)

        assertThrows(CancellationException::class.java) { runV3(listOf(lib), isCancelled = { true }) }

        assertFalse(csv.exists())
    }

    @Test
    fun savesWordCountsWhileStillCounting() {
        val a = gallery(lib, "A", 10)
        gallery(lib, "B", 11)
        var aWasSavedBeforeB = false
        val counter = PageAnalyzer { page, _ ->
            if (page.key.contains("${File.separator}B${File.separator}")) {
                aWasSavedBeforeB = rows()[a.absolutePath]?.get("Avg Words Per Page") == "5.0"
            }
            PageAnalysis(words = 5, rawWords = 5, isColor = false)
        }

        runV3(listOf(lib), counter, checkpointEvery = 1)

        assertTrue(aWasSavedBeforeB)
    }

    @Test
    fun aCrashWhileCountingStillSavesFinishedCounts() {
        val a = gallery(lib, "A", 10)
        gallery(lib, "B", 11)
        val counter = PageAnalyzer { page, _ ->
            if (page.key.contains("${File.separator}B${File.separator}")) throw OutOfMemoryError("page too big")
            PageAnalysis(words = 4, rawWords = 4, isColor = false)
        }

        assertThrows(Throwable::class.java) { runV3(listOf(lib), counter) }

        assertEquals("4.0", rows().getValue(a.absolutePath)["Avg Words Per Page"])
    }

    @Test
    fun cancellingDuringWordCountingKeepsFinishedCountsForTheNextRun() {
        val a = gallery(lib, "A", 10, 11)
        val b = gallery(lib, "B", 12)
        val c = gallery(lib, "C", 13)
        val cancelled = AtomicBoolean(false)
        // A has 2 pages; cancel as soon as both are read.
        val first = FakeAnalyzer(onPage = { read -> if (read == 2) cancelled.set(true) })

        assertThrows(CancellationException::class.java) {
            runV3(listOf(lib), first, isCancelled = { cancelled.get() })
        }

        assertEquals("12.0", rows().getValue(a.absolutePath)["Avg Words Per Page"])
        assertEquals("", rows().getValue(b.absolutePath)["Avg Words Per Page"])
        val second = FakeAnalyzer()
        runV3(listOf(lib), second)
        assertEquals(listOf(File(b, "001.jpg").path, File(c, "001.jpg").path), second.pagesRead)
    }
}
