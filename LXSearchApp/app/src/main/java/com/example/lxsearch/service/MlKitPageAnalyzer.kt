package com.example.lxsearch.service

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.lxsearch.core.ColorCheck
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.PageAnalysis
import com.example.lxsearch.core.PageAnalyzer
import com.example.lxsearch.core.WordCount
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable
import kotlin.math.roundToInt

/**
 * Analyses a page from one decode: whether it is in color (from a small thumbnail) and, when
 * asked, how many words it has (ML Kit's on-device Latin text recognizer). For words the page is
 * decoded with its short side at [WordCount.MIN_SHORT_SIDE_PX] or more to keep OCR fast; for
 * color alone it is decoded at about [ColorCheck.THUMBNAIL_SHORT_SIDE_PX] and OCR is skipped.
 * Safe to call from several worker threads; must not be called on the main thread.
 */
class MlKitPageAnalyzer : PageAnalyzer, Closeable {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override fun analyze(page: LocalMedia.Page, countWords: Boolean): PageAnalysis? {
        val minShortSide = if (countWords) WordCount.MIN_SHORT_SIDE_PX else ColorCheck.THUMBNAIL_SHORT_SIDE_PX
        val bitmap = decode(page, minShortSide) ?: return null
        return try {
            val words = if (countWords) countWordsOn(bitmap) else null
            PageAnalysis(
                words = words?.counted,
                rawWords = words?.raw,
                isColor = isColor(bitmap),
            )
        } finally {
            bitmap.recycle()
        }
    }

    /** Words that pass [WordCount.isCountableWord], and every token with a letter before that filter. */
    private class PageWords(val counted: Int, val raw: Int)

    private fun countWordsOn(bitmap: Bitmap): PageWords? = try {
        val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        val elements = text.textBlocks.flatMap { block -> block.lines.flatMap { it.elements } }
        PageWords(
            counted = elements.count { WordCount.isCountableWord(it.text, it.confidence) },
            raw = elements.count { WordCount.isRawWord(it.text) },
        )
    } catch (_: Exception) {
        null
    }

    private fun isColor(bitmap: Bitmap): Boolean? = try {
        val thumbnail = thumbnail(bitmap)
        try {
            val pixels = IntArray(thumbnail.width * thumbnail.height)
            thumbnail.getPixels(pixels, 0, thumbnail.width, 0, 0, thumbnail.width, thumbnail.height)
            ColorCheck.isColorPage(pixels)
        } finally {
            if (thumbnail !== bitmap) thumbnail.recycle()
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** [bitmap] scaled down to a short side of [ColorCheck.THUMBNAIL_SHORT_SIDE_PX], or itself if smaller. */
    private fun thumbnail(bitmap: Bitmap): Bitmap {
        val shortSide = minOf(bitmap.width, bitmap.height)
        if (shortSide <= ColorCheck.THUMBNAIL_SHORT_SIDE_PX) return bitmap
        val scale = ColorCheck.THUMBNAIL_SHORT_SIDE_PX.toDouble() / shortSide
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun decode(page: LocalMedia.Page, minShortSide: Int): Bitmap? = try {
        when (page) {
            is LocalMedia.Page.FilePage -> {
                val path = page.file.path
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                BitmapFactory.decodeFile(path, scaledOptions(bounds, minShortSide))
            }
            is LocalMedia.Page.ZipPage -> {
                val bytes = LocalMedia.readZipEntry(page.zipPath, page.entryName)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, scaledOptions(bounds, minShortSide))
            }
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun scaledOptions(bounds: BitmapFactory.Options, minShortSide: Int) = BitmapFactory.Options().apply {
        inSampleSize = WordCount.decodeSampleSize(bounds.outWidth, bounds.outHeight, minShortSide)
    }

    override fun close() = recognizer.close()
}
