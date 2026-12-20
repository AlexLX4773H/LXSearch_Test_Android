package com.example.lxsearch

import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderNavigationTest {

    @Test
    fun pushesTheFolderWhenTheScreenBelowIsSomethingElse() {
        val stack = mutableListOf<NavKey>(Main, ReportsRoute, FolderBrowserRoute("/a/b"))
        stack.goToFolder("/a")
        assertEquals(listOf(Main, ReportsRoute, FolderBrowserRoute("/a/b"), FolderBrowserRoute("/a")), stack)
    }

    @Test
    fun pushesWhenTheFolderBelowIsADifferentFolder() {
        val stack = mutableListOf<NavKey>(Main, FolderBrowserRoute("/c"), ReaderRoute("/a/g.zip"))
        stack.goToFolder("/a")
        assertEquals(listOf(Main, FolderBrowserRoute("/c"), ReaderRoute("/a/g.zip"), FolderBrowserRoute("/a")), stack)
    }

    @Test
    fun goesBackWhenTheScreenBelowIsThatFolder() {
        val stack = mutableListOf<NavKey>(Main, FolderBrowserRoute("/a/gallery"), ReaderRoute("/a/gallery", "001.jpg"))
        stack.goToFolder("/a/gallery")
        assertEquals(listOf(Main, FolderBrowserRoute("/a/gallery")), stack)
    }

    @Test
    fun aTrailingSlashStillCountsAsTheSameFolder() {
        val stack = mutableListOf<NavKey>(Main, FolderBrowserRoute("/a/gallery/"), ReaderRoute("/a/gallery"))
        stack.goToFolder("/a/gallery")
        assertEquals(listOf(Main, FolderBrowserRoute("/a/gallery/")), stack)
    }

    @Test
    fun pushesOnAOneEntryStack() {
        val stack = mutableListOf<NavKey>(FolderBrowserRoute("/a/b"))
        stack.goToFolder("/a")
        assertEquals(listOf(FolderBrowserRoute("/a/b"), FolderBrowserRoute("/a")), stack)
    }

    @Test
    fun jumpsSeveralLevelsBackToAMatchingFolderScreen() {
        val stack = mutableListOf<NavKey>(
            Main, ReportsRoute, FolderBrowserRoute("/0"), FolderBrowserRoute("/0/a"), FolderBrowserRoute("/0/a/b"),
        )
        stack.goToFolder("/0")
        assertEquals(listOf(Main, ReportsRoute, FolderBrowserRoute("/0")), stack)
    }

    @Test
    fun doesNotLookPastAScreenThatIsNotAFolderList() {
        val stack = mutableListOf<NavKey>(Main, FolderBrowserRoute("/0"), ReportsRoute, FolderBrowserRoute("/0/a"))
        stack.goToFolder("/0")
        assertEquals(
            listOf(Main, FolderBrowserRoute("/0"), ReportsRoute, FolderBrowserRoute("/0/a"), FolderBrowserRoute("/0")),
            stack,
        )
    }
}
