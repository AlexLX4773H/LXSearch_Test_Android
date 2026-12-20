package com.example.lxsearch.service

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.PageWordCounter
import com.example.lxsearch.core.WordCount
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable

/**
 * Counts words on a page with ML Kit's on-device Latin text recognizer. Pages are decoded
 * downscaled (short side kept at [WordCount.MIN_SHORT_SIDE_PX] or more) to keep OCR fast.
 * Safe to call from several worker threads; must not be called on the main thread.
 */
class MlKitWordCounter : PageWordCounter, Closeable {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override fun countWords(page: LocalMedia.Page): Int? {
        val bitmap = decode(page) ?: return null
        return try {
            val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
            text.textBlocks.sumOf { block ->
                block.lines.sumOf { line ->
                    line.elements.count { WordCount.isCountableWord(it.text, it.confidence) }
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun decode(page: LocalMedia.Page): Bitmap? = try {
        when (page) {
            is LocalMedia.Page.FilePage -> {
                val path = page.file.path
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                BitmapFactory.decodeFile(path, scaledOptions(bounds))
            }
            is LocalMedia.Page.ZipPage -> {
                val bytes = LocalMedia.readZipEntry(page.zipPath, page.entryName)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, scaledOptions(bounds))
            }
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun scaledOptions(bounds: BitmapFactory.Options) = BitmapFactory.Options().apply {
        inSampleSize = WordCount.decodeSampleSize(bounds.outWidth, bounds.outHeight)
    }

    override fun close() = recognizer.close()
}
