package com.example.lxsearch.ui.image

import android.content.Context
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.Options
import com.example.lxsearch.core.LocalMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer

/** Lets Coil load an image entry straight out of a local .cbz/.zip. */
class ZipEntryFetcher(
    private val page: LocalMedia.Page.ZipPage,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val bytes = withContext(Dispatchers.IO) { LocalMedia.readZipEntry(page.zipPath, page.entryName) }
        return SourceResult(
            source = ImageSource(Buffer().write(bytes), options.context),
            mimeType = null,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<LocalMedia.Page.ZipPage> {
        override fun create(data: LocalMedia.Page.ZipPage, options: Options, imageLoader: ImageLoader): Fetcher =
            ZipEntryFetcher(data, options)
    }

    /** Memory-cache key, so pages already decoded are not re-read from the archive. */
    class ZipPageKeyer : Keyer<LocalMedia.Page.ZipPage> {
        override fun key(data: LocalMedia.Page.ZipPage, options: Options): String = "${data.zipPath}!${data.entryName}"
    }
}

/** One shared image loader for the viewer screens, with zip support. */
object AppImageLoader {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader =
        instance ?: synchronized(this) {
            instance ?: ImageLoader.Builder(context.applicationContext)
                .components {
                    add(ZipEntryFetcher.Factory())
                    add(ZipEntryFetcher.ZipPageKeyer())
                }
                .crossfade(true)
                .build()
                .also { instance = it }
        }
}

/** The Coil model for a reader page: the file itself, or the zip entry. */
fun LocalMedia.Page.imageModel(): Any = when (this) {
    is LocalMedia.Page.FilePage -> file
    is LocalMedia.Page.ZipPage -> this
}
