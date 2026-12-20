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
    fun skipsTheFirstAndLast15PercentOfLongGalleries() {
        // 20 pages: 3 skipped at each end, so 3..16 remain.
        assertEquals(listOf(3, 6, 10, 13, 16), WordCount.sampleIndexes(20))
        // 40 pages: 6 skipped at each end, so 6..33 remain.
        assertEquals(listOf(6, 13, 20, 26, 33), WordCount.sampleIndexes(40))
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
