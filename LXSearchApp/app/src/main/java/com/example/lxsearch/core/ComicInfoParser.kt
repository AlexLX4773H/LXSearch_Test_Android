package com.example.lxsearch.core

import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader

/**
 * Reads ComicInfo.xml / comicinfo.json into the 9 V2 metadata cells:
 * the 6 [V2_LIST_SUMMARY] items (from the summary text or direct tags) then Genre, Writer, Penciller.
 * Shared by Create File List V2 and V3. Moved out of CreateFileListV2 unchanged.
 */
object ComicInfoParser {

    /** Number of metadata cells every parse returns. */
    const val ITEM_COUNT = 9

    private val EMPTY_ITEMS = List(ITEM_COUNT) { "" }

    fun isComicInfoName(name: String): Boolean = name.lowercase() in VALID_XML_NAMES

    private fun cleanXmlTag(tag: String): String {
        return if ('}' in tag) tag.substringAfter('}') else tag
    }

    /** Gets text content of a tag from XML string. */
    private fun getTagTextXml(tagNames: List<String>, xmlContent: String): String {
        try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xmlContent))
            val lowerNames = tagNames.map { it.lowercase() }

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    val tagName = cleanXmlTag(parser.name).lowercase()
                    if (tagName in lowerNames) {
                        val text = parser.nextText()?.trim() ?: ""
                        if (text.isNotEmpty()) return text
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {}
        return ""
    }

    /** Extracts summary items (Parodies, Groups, etc.) from summary text. */
    private fun getSummaryItems(summaryText: String, xmlContent: String? = null): List<String> {
        val patterns = mapOf(
            "Parodies" to Regex("""^\s*(?:\*\*)?\s*parod(?:ies|y)\s*(?:\*\*)?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE),
            "Groups" to Regex("""^\s*(?:\*\*)?\s*(?:groups?|circles?)\s*(?:\*\*)?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE),
            "Characters" to Regex("""^\s*(?:\*\*)?\s*characters?\s*(?:\*\*)?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE),
            "Pages" to Regex("""^\s*(?:\*\*)?\s*pages?\s*(?:\*\*)?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE),
            "Language" to Regex("""^\s*(?:\*\*)?\s*languages?\s*(?:\*\*)?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE),
            "Categories" to Regex("""^\s*(?:\*\*)?\s*categor(?:ies|y)\s*(?:\*\*)?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
        )
        val seriesPat = Regex("""^\s*(?:\*\*)?\s*series\s*(?:\*\*)?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)

        val result = mutableMapOf<String, String>()
        V2_LIST_SUMMARY.forEach { result[it] = "" }
        var seriesVal = ""

        if (summaryText.isNotEmpty()) {
            for (line in summaryText.lines()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                var matched = false
                for ((k, pat) in patterns) {
                    if (result[k].isNullOrEmpty()) {
                        val m = pat.find(trimmed)
                        if (m != null) {
                            result[k] = m.groupValues[1].trim()
                            matched = true
                            break
                        }
                    }
                }
                if (!matched && seriesVal.isEmpty()) {
                    val mSer = seriesPat.find(trimmed)
                    if (mSer != null) {
                        seriesVal = mSer.groupValues[1].trim()
                    }
                }
            }
        }

        // Fallback for Parodies from Series
        if (result["Parodies"].isNullOrEmpty() && seriesVal.isNotEmpty()) {
            result["Parodies"] = seriesVal
        }

        // Fallback to direct XML tags
        if (xmlContent != null) {
            val tagFallbacks = listOf(
                "Parodies" to listOf("Parodies", "Parody"),
                "Groups" to listOf("Groups", "Group", "Teams", "Team", "Circle", "Circles"),
                "Characters" to listOf("Characters", "Character"),
                "Pages" to listOf("Pages", "Page", "PageCount"),
                "Language" to listOf("Language", "Languages", "LanguageISO"),
                "Categories" to listOf("Categories", "Category", "Format")
            )
            for ((key, tags) in tagFallbacks) {
                if (result[key].isNullOrEmpty()) {
                    val value = getTagTextXml(tags, xmlContent)
                    if (value.isNotEmpty()) result[key] = value
                }
            }
        }

        return V2_LIST_SUMMARY.map { result[it] ?: "" }
    }

    /** Gets all V2 items from XML content (6 summary + 3 list = 9 items). */
    fun parseXml(xmlContent: String): List<String> {
        val summaryText = getTagTextXml(listOf("Summary", "Description", "Notes"), xmlContent)
        val itemList = getSummaryItems(summaryText, xmlContent).toMutableList()

        val genre = getTagTextXml(listOf("Genre", "Genres", "Tags"), xmlContent)
        val writer = getTagTextXml(listOf("Writer", "Writers", "Author", "Authors"), xmlContent)
        val penciller = getTagTextXml(listOf("Penciller", "Pencillers", "Artist", "Artists", "Illustrator"), xmlContent)

        itemList.addAll(listOf(genre, writer, penciller))
        return itemList
    }

    /** Gets all V2 items from JSON content. */
    private fun getItemsJson(json: JSONObject): List<String> {
        fun getStr(vararg keys: String): String {
            for (k in keys) {
                val v = json.optString(k, "")
                if (v.isNotEmpty()) return v
            }
            return ""
        }
        return listOf(
            getStr("parodies", "parody"),
            getStr("groups", "group", "circle"),
            getStr("characters", "character"),
            getStr("pages", "page_count", "pageCount"),
            getStr("language", "languages"),
            getStr("categories", "category"),
            getStr("genre", "tags"),
            getStr("writer", "author"),
            getStr("penciller", "artist")
        )
    }

    /** Parses ComicInfo text (XML or JSON, decided by [fileName]); 9 blanks if it can't be read. */
    fun parseContent(fileName: String, content: String): List<String> {
        try {
            val items = if (fileName.lowercase().endsWith(".json")) getItemsJson(JSONObject(content)) else parseXml(content)
            return (items + EMPTY_ITEMS).take(ITEM_COUNT)
        } catch (_: Exception) {}
        return EMPTY_ITEMS
    }

    /** Parses ComicInfo from a file (XML or JSON). */
    fun parseFile(file: File): List<String> {
        if (!file.exists()) return EMPTY_ITEMS
        return try {
            parseContent(file.name, file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            EMPTY_ITEMS
        }
    }

    /** Finds ComicInfo.xml/json in folder or immediate subdirectories. */
    fun findInFolder(folderPath: File): File? {
        try {
            if (!folderPath.exists() || !folderPath.isDirectory) return null

            // Check direct folder
            for (file in folderPath.listFiles() ?: emptyArray()) {
                if (isComicInfoName(file.name)) return file
            }

            // Check immediate subdirectories
            for (item in folderPath.listFiles() ?: emptyArray()) {
                if (item.isDirectory) {
                    for (subFile in item.listFiles() ?: emptyArray()) {
                        if (isComicInfoName(subFile.name)) return subFile
                    }
                }
            }
        } catch (_: Exception) {}
        return null
    }
}
