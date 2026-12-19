package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReportParserTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun appCsvUsesCustomDelimiterAndPrettifiesListCells() {
        val d = LIST_CSV_DELIMITER
        val csv = "Name${d}Folder${d}Circle List${d}Tag List\n" +
            "My Book, Vol 1${d}/a/b${d}['Circle A', 'Circle B']${d}[]\n"

        val table = ReportParser.parseCsv(csv)

        assertEquals(listOf("Name", "Folder", "Circle List", "Tag List"), table.columns)
        assertEquals(listOf("My Book, Vol 1", "/a/b", "Circle A, Circle B", ""), table.rows.single())
    }

    @Test
    fun kotlinStyleListCellsInListColumnsAreUnwrapped() {
        // CreateFileListV1 writes lists with List.toString(): "[a, b]" without quotes.
        val d = LIST_CSV_DELIMITER
        val csv = "Name${d}Curly List${d}Tag List\n[5 a.m.]${d}[doujins.com]${d}[tag one, tag two]\n"

        val table = ReportParser.parseCsv(csv)

        // "Name" is not a list column, so its bracketed text is kept as-is.
        assertEquals(listOf("[5 a.m.]", "doujins.com", "tag one, tag two"), table.rows.single())
    }

    @Test
    fun shortRowsArePaddedAndExtraCellsGetColumnNames() {
        val d = LIST_CSV_DELIMITER
        val table = ReportParser.parseCsv("A${d}B\n1\n1${d}2${d}3\n")

        assertEquals(listOf("A", "B", "Column 3"), table.columns)
        assertEquals(listOf(listOf("1", "", ""), listOf("1", "2", "3")), table.rows)
    }

    @Test
    fun commaCsvHonoursQuotes() {
        val csv = "name,notes\r\n\"Smith, J\",\"said \"\"hi\"\"\nthen left\"\r\nplain,x\r\n"

        val table = ReportParser.parseCsv(csv)

        assertEquals(listOf("name", "notes"), table.columns)
        assertEquals(listOf("Smith, J", "said \"hi\"\nthen left"), table.rows[0])
        assertEquals(listOf("plain", "x"), table.rows[1])
    }

    @Test
    fun bracketTextThatIsNotAListIsLeftAlone() {
        assertEquals("[Circle] Title", ReportParser.prettifyCell("[Circle] Title"))
        assertEquals("[x]", ReportParser.prettifyCell("[x]"))
    }

    @Test
    fun jsonArrayOfObjectsLikeNameCircleOutput() {
        val json = """
            [
              {"Name": "Series A", "List": ["circle a", "artist a"]},
              {"Name": "Series B", "List": [], "Extra": 3}
            ]
        """.trimIndent()

        val table = ReportParser.parseJson(json)

        assertEquals(listOf("Name", "List", "Extra"), table.columns)
        assertEquals(listOf("Series A", "circle a, artist a", ""), table.rows[0])
        assertEquals(listOf("Series B", "", "3"), table.rows[1])
    }

    @Test
    fun jsonObjectOfObjectsBecomesKeyColumnPlusFields() {
        val json = """{"book1": {"series": "S", "token": "t"}, "book2": {"series": "Q", "nested": {"a": 1}}}"""

        val table = ReportParser.parseJson(json)

        assertEquals(listOf("Key", "series", "token", "nested"), table.columns)
        assertEquals(listOf("book1", "S", "t", ""), table.rows[0])
        assertEquals(listOf("book2", "Q", "", """{"a":1}"""), table.rows[1])
    }

    @Test
    fun jsonFlatObjectBecomesKeyValue() {
        val table = ReportParser.parseJson("""{"count": 5, "name": null}""")

        assertEquals(listOf("Key", "Value"), table.columns)
        assertEquals(listOf(listOf("count", "5"), listOf("name", "")), table.rows)
    }

    @Test
    fun listTxtSplitsIntoTwoColumns() {
        val table = ReportParser.parseTxt("mybook ::: /storage/a/My Book\n\nother ::: /b\n", "list.txt")

        assertEquals(listOf("Name Pressed", "Path"), table.columns)
        assertEquals(listOf(listOf("mybook", "/storage/a/My Book"), listOf("other", "/b")), table.rows)
    }

    @Test
    fun otherTxtIsOneColumn() {
        val table = ReportParser.parseTxt("dup1\ndup2\n", "output_duplicate.txt")

        assertEquals(listOf("Line"), table.columns)
        assertEquals(2, table.rows.size)
    }

    @Test
    fun parseDispatchesOnExtensionAndStripsBom() {
        val file = File(temp.root, "data.csv").apply { writeText("\uFEFFa,b\n1,2\n", Charsets.UTF_8) }

        val table = ReportParser.parse(file)

        assertEquals(listOf("a", "b"), table.columns)
    }
}
