package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewableFilterTest {

    @Test
    fun folderWithImagesIsShown() {
        assertNull(hiddenReason(LocalMedia.Kind.FOLDER, hasViewableFiles = true, fileSizeBytes = 0))
    }

    @Test
    fun folderWithoutViewableFilesIsHiddenAsEmpty() {
        assertEquals(HiddenReason.EMPTY, hiddenReason(LocalMedia.Kind.FOLDER, hasViewableFiles = false, fileSizeBytes = 0))
    }

    @Test
    fun archiveAtOrUnderTenKbIsHidden() {
        assertEquals(HiddenReason.TOO_SMALL, hiddenReason(LocalMedia.Kind.ARCHIVE, false, MIN_EMPTY_SIZE))
        assertEquals(HiddenReason.TOO_SMALL, hiddenReason(LocalMedia.Kind.ARCHIVE, false, 0))
    }

    @Test
    fun archiveOverTenKbIsShown() {
        assertNull(hiddenReason(LocalMedia.Kind.ARCHIVE, false, MIN_EMPTY_SIZE + 1))
    }

    @Test
    fun imagesAndOtherFilesAreShown() {
        assertNull(hiddenReason(LocalMedia.Kind.TEXT, false, 0))
        assertNull(hiddenReason(LocalMedia.Kind.IMAGE, false, 100))
        assertNull(hiddenReason(LocalMedia.Kind.OTHER, false, 100))
    }

    @Test
    fun smbAndMissingAreHidden() {
        assertEquals(HiddenReason.SMB, hiddenReason(LocalMedia.Kind.SMB, true, 0))
        assertEquals(HiddenReason.MISSING, hiddenReason(LocalMedia.Kind.MISSING, true, 0))
    }

    @Test
    fun torrentDetectionIsCaseInsensitiveAndExact() {
        assertTrue(isTorrent("[Circle] Book.torrent"))
        assertTrue(isTorrent("Book.TORRENT"))
        assertFalse(isTorrent("Book.torrent.cbz"))
        assertFalse(isTorrent("torrent book"))
    }
}
