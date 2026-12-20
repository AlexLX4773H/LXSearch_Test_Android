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

    /** Stands in for OCR: records each page it is asked to read and answers [words] for it. */
    private class FakeCounter(
        private val onPage: (pagesReadSoFar: Int) -> Unit = {},
        private val words: (pageKey: String) -> Int = { 12 },
    ) : PageWordCounter {
        val pagesRead: MutableList<String> = Collections.synchronizedList(mutableListOf())
        override fun countWords(page: LocalMedia.Page): Int {
            pagesRead.add(page.key)
            onPage(pagesRead.size)
            return words(page.key)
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
        counter: PageWordCounter = FakeCounter(),
        isCancelled: () -> Boolean = { false },
        checkpointEvery: Int = 25,
    ) = CreateFileListV3.run(
        outputDir = outputDir,
        inputDir = inputDir,
        roots = roots.map { it.absolutePath },
        wordCounter = counter,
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
        val extras = listOf("Avg Words Per Page", "Est Total Words", "Pages Sampled", "Leaf Name", "Type", "Total Bytes", "Modified")
        assertEquals(V2_LIST_CSV_HEADERS + extras, header)
    }

    @Test
    fun folderRowsCarrySizesPageCountsAndWordStats() {
        val alpha = gallery(lib, "Alpha", 10, 20)
        val counter = FakeCounter(words = { key -> if (key.endsWith("001.jpg")) 7 else 8 })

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
        val counter = FakeCounter()

        runV3(listOf(lib), counter)

        val row = rows().getValue(archive.absolutePath)
        assertEquals("5", row["Count Items"])
        assertEquals("true", row["Has Folders"])
        assertEquals("3", row["Count Files"])
        assertEquals(archive.length().toString(), row["Total Bytes"])
        // 3 pages: the cover is skipped, the other two are read from inside the zip.
        assertEquals(listOf("002.png", "extra/003.jpg"), counter.pagesRead)
    }

    @Test
    fun replacesTheCsvDelimiterInsideCells() {
        gallery(lib, "Bad${LIST_CSV_DELIMITER}Name", 10)

        runV3(listOf(lib))

        assertEquals("Bad Name", rows().values.single()["Name"])
    }

    // ---------------------------------------------------------------- delta

    @Test
    fun aSecondRunWithoutChangesKeepsEveryRowAndReadsNoPages() {
        gallery(lib, "Alpha", 10, 20)
        zip(lib, "Beta.cbz", mapOf("001.jpg" to 5))
        runV3(listOf(lib))
        val firstText = csv.readText(Charsets.UTF_8)
        val counter = FakeCounter()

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
        val counter = FakeCounter()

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
        runV3(listOf(rootA, rootB), FakeCounter(words = { 9 }))
        val moved = File(rootB, "Moved Title")
        assertTrue(original.renameTo(moved))
        val counter = FakeCounter(words = { 1 })

        val result = runV3(listOf(rootA, rootB), counter)

        assertTrue(counter.pagesRead.isEmpty())
        assertEquals("9.0", rows().getValue(moved.absolutePath)["Avg Words Per Page"])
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
        val counter = PageWordCounter { page ->
            if (page.key.contains("${File.separator}B${File.separator}")) {
                aWasSavedBeforeB = rows()[a.absolutePath]?.get("Avg Words Per Page") == "5.0"
            }
            5
        }

        runV3(listOf(lib), counter, checkpointEvery = 1)

        assertTrue(aWasSavedBeforeB)
    }

    @Test
    fun aCrashWhileCountingStillSavesFinishedCounts() {
        val a = gallery(lib, "A", 10)
        gallery(lib, "B", 11)
        val counter = PageWordCounter { page ->
            if (page.key.contains("${File.separator}B${File.separator}")) throw OutOfMemoryError("page too big")
            4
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
        val first = FakeCounter(onPage = { read -> if (read == 2) cancelled.set(true) })

        assertThrows(CancellationException::class.java) {
            runV3(listOf(lib), first, isCancelled = { cancelled.get() })
        }

        assertEquals("12.0", rows().getValue(a.absolutePath)["Avg Words Per Page"])
        assertEquals("", rows().getValue(b.absolutePath)["Avg Words Per Page"])
        val second = FakeCounter()
        runV3(listOf(lib), second)
        assertEquals(listOf(File(b, "001.jpg").path, File(c, "001.jpg").path), second.pagesRead)
    }
}
