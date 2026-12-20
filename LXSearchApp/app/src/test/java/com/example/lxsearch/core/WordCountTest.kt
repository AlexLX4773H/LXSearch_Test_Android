package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordCountTest {

    @Test
    fun samplesNothingWhenThereAreNoPages() {
        assertEquals(emptyList<Int>(), WordCount.sampleIndexes(0))
    }

    @Test
    fun samplesEveryPageOfOneOrTwoPageGalleries() {
        assertEquals(listOf(0), WordCount.sampleIndexes(1))
        assertEquals(listOf(0, 1), WordCount.sampleIndexes(2))
    }

    @Test
    fun skipsTheFirstAndLastPageOfSmallGalleries() {
        assertEquals(listOf(1), WordCount.sampleIndexes(3))
        assertEquals(listOf(1, 2, 3), WordCount.sampleIndexes(5))
        assertEquals(listOf(1, 2, 3, 4, 5), WordCount.sampleIndexes(7))
    }

    @Test
    fun spreadsFiveSamplesEvenlyOverTheMiddlePages() {
        assertEquals(listOf(1, 2, 4, 5, 6), WordCount.sampleIndexes(8))
    }

    @Test
    fun readsThirtyPercentOfLongGalleriesFromTheMiddle() {
        // 20 pages: 3 skipped at each end, so 3..16 remain; 30% of 20 is 6 pages.
        assertEquals(listOf(3, 6, 8, 11, 13, 16), WordCount.sampleIndexes(20))
        // 40 pages: 6 skipped at each end, so 6..33 remain; 30% of 40 is 12 pages.
        assertEquals(listOf(6, 8, 11, 13, 16, 18, 21, 23, 26, 28, 31, 33), WordCount.sampleIndexes(40))
    }

    @Test
    fun roundsThirtyPercentUpAndSpreadsThePagesOverTheMiddle() {
        // 61 pages: 9 skipped at each end (9..51 remain); 30% of 61 is 18.3, so 19 pages.
        val pages = WordCount.sampleIndexes(61)
        assertEquals(19, pages.size)
        assertEquals(9, pages.first())
        assertEquals(51, pages.last())
        assertEquals(pages.sorted().distinct(), pages)
        assertEquals(60, WordCount.sampleIndexes(200).size)
    }

    @Test
    fun neverReadsFewerThanFivePagesWhenThereAreEnough() {
        // 30% of 10 is 3, but at least 5 pages are read: 1..8 remain, 5 spread over them.
        assertEquals(5, WordCount.sampleIndexes(10).size)
    }

    @Test
    fun countsWordsThatContainLetters() {
        assertTrue(WordCount.isCountableWord("Hello", 0.9f))
        assertTrue(WordCount.isCountableWord("don't", 0.9f))
        assertTrue(WordCount.isCountableWord("NO!", 0.9f))
        assertFalse(WordCount.isCountableWord("!!", 0.9f))
        assertFalse(WordCount.isCountableWord("42", 0.9f))
        assertFalse(WordCount.isCountableWord("", 0.9f))
    }

    @Test
    fun rawWordsAreAnyTokenWithALetterWhateverItsLengthOrConfidence() {
        assertTrue(WordCount.isRawWord("x"))
        assertTrue(WordCount.isRawWord("Ahh♡"))
        assertFalse(WordCount.isRawWord("♡♡"))
        assertFalse(WordCount.isRawWord("123"))
    }

    @Test
    fun rejectsSingleLettersExceptAAndI() {
        assertTrue(WordCount.isCountableWord("a", 0.9f))
        assertTrue(WordCount.isCountableWord("A", 0.9f))
        assertTrue(WordCount.isCountableWord("I", 0.9f))
        assertFalse(WordCount.isCountableWord("x", 0.9f))
        assertFalse(WordCount.isCountableWord("l", 0.9f))
    }

    @Test
    fun rejectsLowConfidenceButAcceptsUnknownConfidence() {
        assertFalse(WordCount.isCountableWord("maybe", 0.3f))
        assertTrue(WordCount.isCountableWord("maybe", 0.5f))
        assertTrue(WordCount.isCountableWord("maybe", 0f))
    }

    @Test
    fun averagesOnlyThePagesThatWereRead() {
        val stats = WordCount.average(listOf(10, null, 20))!!
        assertEquals(15.0, stats.avgWordsPerPage, 0.0001)
        assertEquals(2, stats.pagesSampled)
    }

    @Test
    fun averageIsNullWhenNoPageWasRead() {
        assertNull(WordCount.average(listOf(null, null)))
        assertNull(WordCount.average(emptyList()))
    }

    @Test
    fun sampleSizeKeepsTheShortSideAtLeast1080Pixels() {
        assertEquals(1, WordCount.decodeSampleSize(800, 1200))
        assertEquals(1, WordCount.decodeSampleSize(1280, 1800))
        assertEquals(2, WordCount.decodeSampleSize(2500, 3500))
        assertEquals(4, WordCount.decodeSampleSize(7000, 5000))
        assertEquals(1, WordCount.decodeSampleSize(0, 0))
    }
}
