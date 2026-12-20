package com.example.lxsearch.core

/** Counts the words on one page of a gallery (OCR on Android; a fake in tests). */
fun interface PageWordCounter {
    /** Words found on [page], or null if the page couldn't be read. */
    fun countWords(page: LocalMedia.Page): Int?
}

/**
 * The pure parts of the words-per-page estimate: which pages to read, which OCR tokens count as
 * words, and how page counts become an average. Kept free of Android so it runs in unit tests.
 */
object WordCount {

    /** Pages read per gallery; enough to rank galleries by how much text they have. */
    const val MAX_SAMPLE_PAGES = 5

    /** OCR tokens below this confidence are treated as artwork noise. 0 means "unknown" and is kept. */
    const val MIN_CONFIDENCE = 0.5f

    /** Galleries this long or longer also skip their last page (usually credits or ads). */
    private const val SKIP_LAST_FROM_PAGES = 6

    /** Single-letter words that are real English words. */
    private val SINGLE_LETTER_WORDS = setOf("a", "A", "I")

    /** Pages shrink until their short side would drop below this; text stays readable for OCR. */
    const val MIN_SHORT_SIDE_PX = 1080

    data class Stats(val avgWordsPerPage: Double, val pagesSampled: Int)

    /**
     * Indexes (into the natural-ordered page list) of the pages to read. Skips the cover when there
     * are more than 2 pages and the last page from [SKIP_LAST_FROM_PAGES] pages, then picks up to
     * [maxSamples] evenly spaced pages from what is left.
     */
    fun sampleIndexes(pageCount: Int, maxSamples: Int = MAX_SAMPLE_PAGES): List<Int> {
        if (pageCount <= 0) return emptyList()
        if (pageCount <= 2) return (0 until pageCount).toList()
        val first = 1
        val last = if (pageCount >= SKIP_LAST_FROM_PAGES) pageCount - 2 else pageCount - 1
        val span = last - first + 1
        if (span <= maxSamples) return (first..last).toList()
        val gaps = maxSamples - 1
        // Rounded integer spacing, so the first and last candidates are always included.
        return (0 until maxSamples).map { i -> first + (i * (span - 1) + gaps / 2) / gaps }
    }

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
