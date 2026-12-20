package com.example.lxsearch.core

/**
 * What one page showed: its word count and the unfiltered count of OCR tokens with a letter
 * (both only when asked for), and whether it is in color.
 */
data class PageAnalysis(val words: Int?, val rawWords: Int?, val isColor: Boolean?)

/** Reads one page of a gallery (OCR and color check on Android; a fake in tests). */
fun interface PageAnalyzer {
    /** [page]'s analysis, with OCR only when [countWords]; null if the page couldn't be read. */
    fun analyze(page: LocalMedia.Page, countWords: Boolean): PageAnalysis?
}

/**
 * The pure parts of the words-per-page estimate: which pages to read, which OCR tokens count as
 * words, and how page counts become an average. Kept free of Android so it runs in unit tests.
 */
object WordCount {

    /** Share of a gallery's pages read (rounded up), from the middle; color uses the same pages. */
    private const val SAMPLE_PERCENT = 30

    /** At least this many pages are read when the gallery has them. */
    const val MIN_SAMPLE_PAGES = 5

    /** OCR tokens below this confidence are treated as artwork noise. 0 means "unknown" and is kept. */
    const val MIN_CONFIDENCE = 0.5f

    /** Percent of pages skipped at each end (covers, credits, ads); at least one page per end. */
    private const val SKIP_END_PERCENT = 15

    /** Single-letter words that are real English words. */
    private val SINGLE_LETTER_WORDS = setOf("a", "A", "I")

    /** Pages shrink until their short side would drop below this; text stays readable for OCR. */
    const val MIN_SHORT_SIDE_PX = 1080

    data class Stats(val avgWordsPerPage: Double, val pagesSampled: Int)

    /**
     * Indexes (into the natural-ordered page list) of the pages to read. Skips the first and last
     * [SKIP_END_PERCENT]% of the pages (rounded down, but always at least the first and last page),
     * then picks [SAMPLE_PERCENT]% of all pages (rounded up, at least [MIN_SAMPLE_PAGES]) evenly
     * spaced over what is left, or all of it if that is fewer. Galleries of 1 or 2 pages are read
     * whole, since skipping both ends would leave nothing.
     */
    fun sampleIndexes(pageCount: Int): List<Int> {
        if (pageCount <= 0) return emptyList()
        if (pageCount <= 2) return (0 until pageCount).toList()
        val skip = maxOf(1, pageCount * SKIP_END_PERCENT / 100)
        val first = skip
        val last = pageCount - 1 - skip
        val span = last - first + 1
        val samples = maxOf(MIN_SAMPLE_PAGES, (pageCount * SAMPLE_PERCENT + 99) / 100)
        if (span <= samples) return (first..last).toList()
        val gaps = samples - 1
        // Rounded integer spacing, so the first and last candidates are always included.
        return (0 until samples).map { i -> first + (i * (span - 1) + gaps / 2) / gaps }
    }

    /** Any OCR token with a letter, before the length and confidence filters (for diagnosing 0 counts). */
    fun isRawWord(text: String): Boolean = text.any { it.isLetter() }

    /** Whether an OCR token counts as a word: has a letter, isn't a stray letter, isn't low confidence. */
    fun isCountableWord(text: String, confidence: Float): Boolean {
        if (text.none { it.isLetter() }) return false
        if (text.length < 2 && text !in SINGLE_LETTER_WORDS) return false
        return confidence <= 0f || confidence >= MIN_CONFIDENCE
    }

    /** Average words over the pages that could be read (null counts are skipped); null if none could. */
    fun average(counts: List<Int?>): Stats? {
        val read = counts.filterNotNull()
        if (read.isEmpty()) return null
        return Stats(read.sum().toDouble() / read.size, read.size)
    }

    /** Largest power-of-two `inSampleSize` that keeps the short side at [minShortSide] px or more. */
    fun decodeSampleSize(width: Int, height: Int, minShortSide: Int = MIN_SHORT_SIDE_PX): Int {
        val shortSide = minOf(width, height)
        var sampleSize = 1
        while (shortSide / (sampleSize * 2) >= minShortSide) sampleSize *= 2
        return sampleSize
    }
}
