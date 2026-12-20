package com.example.lxsearch.core

import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter

/**
 * Port of Run_Create_file_list_v2_standalone.py
 * Enhanced version that also reads ComicInfo.xml/json and extracts
 * parodies, groups, characters, genre, writer, penciller, file stats.
 */
object CreateFileListV2 {

    data class Progress(val current: Int, val name: String, val done: Boolean = false)

    /** Checks if directory has any subdirectories. */
    private fun checkDirectoryExists(path: File): Boolean {
        return path.listFiles()?.any { it.isDirectory } ?: false
    }

    /** Gets total size, file count, and average size of valid image files. */
    private fun getFilesSizeAndCountAvg(path: File): Triple<String, Int, String> {
        var totalSize = 0L
        var count = 0

        for (item in path.listFiles() ?: emptyArray()) {
            if (item.isFile && item.extension.lowercase().let { ".$it" in V2_VALID_EXT }) {
                totalSize += item.length()
                count++
            }
        }

        val avg = if (count > 0) totalSize / count else 0L
        return Triple(convertBytesToReadableSize(totalSize), count, convertBytesToReadableSize(avg))
    }

    /**
     * Runs the file list creation process (v2).
     * @param outputDir The directory to write output files to
     * @param inputDir The directory containing exclusion text files
     * @param onProgress Callback for progress updates
     * @return Total count of processed items
     */
    fun run(
        outputDir: File,
        inputDir: File,
        foldersDirs: List<String> = READ_ROOT_DIR_FOR_FOLDERS,
        filesDirs: List<String> = READ_ROOT_DIR_FOR_FILES,
        smbFoldersDirs: List<String> = SMB_READ_ROOT_DIR_FOR_FOLDERS,
        smbSharePath: String = SMB_SHARE_PATH,
        smbUsername: String = SMB_USERNAME,
        smbPassword: String = SMB_PASSWORD,
        isCancelled: () -> Boolean = { false },
        onProgress: (Progress) -> Unit = {}
    ): Int {
        outputDir.mkdirs()

        // Load chapter exclusion patterns
        val excludeChapterRe = mutableListOf<String>()
        val excludeFile = File(inputDir, "exclude_folders_chapter_re.txt")
        if (excludeFile.exists()) {
            excludeFile.readLines(Charsets.UTF_8).forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) excludeChapterRe.add(trimmed)
            }
        }

        var count = 0
        val tempStringBuilder = StringBuilder()
        val finalList = mutableListOf<List<Any>>()
        finalList.add(V2_LIST_CSV_HEADERS.map { it })

        // Scan directories for folders
        val dirsToScan = resolveReadDirectories(foldersDirs)
        for (rootDir in dirsToScan) {
            if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")
            val rootFile = File(rootDir)
            if (!rootFile.exists() || !rootFile.isDirectory) continue

            rootFile.walkTopDown().forEach { file ->
                if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")
                if (file.isDirectory && file != rootFile) {
                    val mystring = file.name.lowercase().trim()
                    val first = mystring.replace(Regex("[^A-Za-z0-9]+"), "")

                    if (checkRe(first, excludeChapterRe) || checkRe(mystring, excludeChapterRe)) return@forEach

                    val second = file.absolutePath
                    tempStringBuilder.append("$first ::: $second\n")
                    count++
                    onProgress(Progress(count, first))

                    val mystring2 = file.name
                    if (mystring2.isBlank()) return@forEach

                    val result = extractBrackets(mystring2)
                    val baseRow = listOf(
                        mystring2, second,
                        result.extractedName,
                        result.circleList.toString(),
                        result.curlyList.toString(),
                        result.equalList.toString(),
                        result.authorList.toString(),
                        result.tagList.toString(),
                        result.mainTitles.toString(),
                        result.mainTitlesPressed.toString(),
                        result.namePressed
                    ) // 11 fields

                    // Get ComicInfo data
                    var xmlItems = List(9) { "" }
                    val xmlFile = ComicInfoParser.findInFolder(file)
                    if (xmlFile != null) {
                        xmlItems = ComicInfoParser.parseFile(xmlFile)
                    }
                    if (xmlItems.size != 9) {
                        xmlItems = (xmlItems + List(9) { "" }).take(9)
                    }

                    // Get file stats
                    val (totalSize, fileCount, avgSize) = getFilesSizeAndCountAvg(file)
                    val listCount = file.listFiles()?.size ?: 0
                    val hasFolders = checkDirectoryExists(file)

                    val fullRow = baseRow + xmlItems + listOf(
                        listCount.toString(),
                        hasFolders.toString(),
                        totalSize,
                        fileCount.toString(),
                        avgSize
                    ) // 25 fields total
                    finalList.add(fullRow)
                }
            }
        }

        // Scan SMB directories for folders and archive files
        if (smbFoldersDirs.isNotEmpty()) {
            val smbFolders = SmbScanner.scanFoldersWithDetails(
                locations = smbFoldersDirs,
                sharePath = smbSharePath,
                username = smbUsername,
                password = smbPassword,
                isCancelled = isCancelled
            )
            for (smbFolder in smbFolders) {
                if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")
                val mystring = smbFolder.name.lowercase().trim()
                val first = mystring.replace(Regex("[^A-Za-z0-9]+"), "")

                if (smbFolder.isDirectory) {
                    if (checkRe(first, excludeChapterRe) || checkRe(mystring, excludeChapterRe)) continue
                } else {
                    val nameNoExt = if (smbFolder.name.contains('.')) smbFolder.name.substringBeforeLast('.').lowercase().trim() else mystring
                    val firstNoExt = nameNoExt.replace(Regex("[^A-Za-z0-9]+"), "")
                    if (checkRe(first, excludeChapterRe) ||
                        checkRe(mystring, excludeChapterRe) ||
                        checkRe(nameNoExt, excludeChapterRe) ||
                        checkRe(firstNoExt, excludeChapterRe)) continue
                }

                val second = smbFolder.uncPath
                tempStringBuilder.append("$first ::: $second\n")
                count++
                onProgress(Progress(count, first))

                val mystring2 = smbFolder.name
                if (mystring2.isBlank()) continue

                val result = extractBrackets(mystring2)
                val baseRow = listOf(
                    mystring2, second,
                    result.extractedName,
                    result.circleList.toString(),
                    result.curlyList.toString(),
                    result.equalList.toString(),
                    result.authorList.toString(),
                    result.tagList.toString(),
                    result.mainTitles.toString(),
                    result.mainTitlesPressed.toString(),
                    result.namePressed
                ) // 11 fields

                if (smbFolder.isDirectory) {
                    val xmlItems = if (smbFolder.xmlContent != null) {
                        ComicInfoParser.parseXml(smbFolder.xmlContent)
                    } else {
                        List(9) { "" }
                    }

                    val totalSizeReadable = convertBytesToReadableSize(smbFolder.totalSizeBytes)
                    val avgSizeReadable = if (smbFolder.imageFilesCount > 0) {
                        convertBytesToReadableSize(smbFolder.totalSizeBytes / smbFolder.imageFilesCount)
                    } else "0 B"

                    val endItems = listOf(
                        smbFolder.itemCount.toString(),
                        smbFolder.hasFolders.toString(),
                        totalSizeReadable,
                        smbFolder.imageFilesCount.toString(),
                        avgSizeReadable
                    )

                    val fullRow = baseRow + xmlItems + endItems
                    finalList.add(fullRow)
                } else {
                    val xmlItems = List(9) { "" }
                    val readableSize = convertBytesToReadableSize(smbFolder.totalSizeBytes)
                    val endItems = listOf(
                        "1",
                        "false",
                        readableSize,
                        "1",
                        readableSize
                    )
                    val fullRow = baseRow + xmlItems + endItems
                    finalList.add(fullRow)
                }
            }
        }

        // Scan directories for files
        val fileDirsToScan = resolveReadDirectories(filesDirs)
        for (rootDir in fileDirsToScan) {
            if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")
            val rootFile = File(rootDir)
            if (!rootFile.exists() || !rootFile.isDirectory) continue

            rootFile.walkTopDown().forEach { file ->
                if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")
                if (file.isFile) {
                    val mystring = file.name.lowercase().trim()
                    val first = mystring.replace(Regex("[^A-Za-z0-9]+"), "")
                    val nameNoExt = file.nameWithoutExtension.lowercase().trim()
                    val firstNoExt = nameNoExt.replace(Regex("[^A-Za-z0-9]+"), "")

                    if (checkRe(first, excludeChapterRe) ||
                        checkRe(mystring, excludeChapterRe) ||
                        checkRe(nameNoExt, excludeChapterRe) ||
                        checkRe(firstNoExt, excludeChapterRe)) return@forEach

                    val second = file.absolutePath
                    tempStringBuilder.append("$first ::: $second\n")
                    count++
                    onProgress(Progress(count, first))

                    val mystring2 = file.name
                    if (mystring2.isBlank()) return@forEach

                    val result = extractBrackets(mystring2)
                    val baseRow = listOf(
                        mystring2, second,
                        result.extractedName,
                        result.circleList.toString(),
                        result.curlyList.toString(),
                        result.equalList.toString(),
                        result.authorList.toString(),
                        result.tagList.toString(),
                        result.mainTitles.toString(),
                        result.mainTitlesPressed.toString(),
                        result.namePressed
                    ) // 11 fields

                    val xmlItems = List(9) { "" }
                    val fileSize = file.length()
                    val readableSize = convertBytesToReadableSize(fileSize)

                    val fullRow = baseRow + xmlItems + listOf(
                        "1",
                        "false",
                        readableSize,
                        "1",
                        readableSize
                    ) // 25 fields total
                    finalList.add(fullRow)
                }
            }
        }

        if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")

        val tempListFile = File(outputDir, "list.txt.tmp")
        val tempCountFile = File(outputDir, "count.txt.tmp")
        val tempCsvFile = File(outputDir, "filename_list_v2.csv.tmp")

        try {
            // Write to temporary files first
            tempListFile.writeText(tempStringBuilder.toString(), Charsets.UTF_8)
            tempCountFile.writeText(count.toString(), Charsets.UTF_8)

            BufferedWriter(FileWriter(tempCsvFile, Charsets.UTF_8)).use { writer ->
                for (row in finalList) {
                    if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")
                    writer.write(row.joinToString(LIST_CSV_DELIMITER.toString()))
                    writer.newLine()
                }
            }

            if (isCancelled()) throw java.util.concurrent.CancellationException("Create File List (V2) aborted by user")

            // Atomically replace target files only when completed
            safeAtomicReplace(tempListFile, File(outputDir, "list.txt"))
            safeAtomicReplace(tempCountFile, File(outputDir, "count.txt"))
            safeAtomicReplace(tempCsvFile, File(outputDir, "filename_list_v2.csv"))
        } catch (t: Throwable) {
            tempListFile.delete()
            tempCountFile.delete()
            tempCsvFile.delete()
            throw t
        }

        onProgress(Progress(count, "Done", done = true))
        return count
    }
}
