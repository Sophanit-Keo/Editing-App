package io.github.sophanitkeo.editingapp.media

import android.content.Context
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import io.github.sophanitkeo.editingapp.core.gif.GifFile
import io.github.sophanitkeo.editingapp.core.gif.GifFormatException
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Where layers' animated GIFs come from. */
fun interface GifSource {
    /** The GIF at [uri], or null if it can't be played. May read the file: not for the main thread. */
    fun gif(uri: String): GifFile?
}

/**
 * Animated GIFs for layers, read from their files once and kept while there's room: every frame, every new player
 * and every new composition shares one read. Thread-safe.
 */
@OptIn(UnstableApi::class)
class GifFiles(context: Context, maxBytes: Int = DEFAULT_MAX_BYTES) : GifSource {
    private val dataSources = DefaultDataSource.Factory(context.applicationContext)
    private val cache = object : LruCache<String, GifFile>(maxBytes) {
        override fun sizeOf(key: String, value: GifFile): Int = value.sizeBytes
    }

    override fun gif(uri: String): GifFile? {
        cache.get(uri)?.let { return it }
        // Two threads may read the same file at once: the second read is wasted, not wrong.
        return read(dataSources, uri.toUri())?.also { cache.put(uri, it) }
    }

    /** Lets go of the GIFs kept, for when the memory is needed more. */
    fun clear() = cache.evictAll()

    companion object {
        private const val TAG = "GifFiles"

        /** GIF files larger than this, 32 MB, aren't played: they stay stills. */
        const val MAX_FILE_BYTES: Int = 32 * 1024 * 1024

        /** How much the GIFs kept may take: 48 MB, room for one of the largest and some more. */
        const val DEFAULT_MAX_BYTES: Int = 48 * 1024 * 1024

        private const val HEADER_BYTES = 6
        private const val CHUNK_BYTES = 64 * 1024

        /** The GIF at [uri], read with [context]'s access to files; null as for [GifSource.gif]. */
        fun read(context: Context, uri: Uri): GifFile? = read(DefaultDataSource.Factory(context.applicationContext), uri)

        /**
         * The GIF at [uri], read with [dataSources]; null if it can't be read, isn't a GIF, is larger than [maxBytes]
         * or [GifFile.MAX_PIXELS], or has no pictures. A file that isn't a GIF is left after its first bytes.
         */
        @VisibleForTesting
        internal fun read(dataSources: DataSource.Factory, uri: Uri, maxBytes: Int = MAX_FILE_BYTES): GifFile? {
            val bytes = try {
                readGifBytes(dataSources, uri, maxBytes)
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't read $uri", e)
                null
            } catch (e: SecurityException) {
                Log.w(TAG, "No access to $uri", e)
                null
            } ?: return null
            return try {
                GifFile.read(bytes)
            } catch (e: GifFormatException) {
                Log.w(TAG, "Can't play $uri: ${e.message}")
                null
            }
        }

        /** The file's bytes if it starts like a GIF and isn't larger than [maxBytes]; null otherwise. */
        private fun readGifBytes(dataSources: DataSource.Factory, uri: Uri, maxBytes: Int): ByteArray? {
            val source = dataSources.createDataSource()
            try {
                val length = source.open(DataSpec(uri))
                if (length != C.LENGTH_UNSET.toLong() && length > maxBytes) return null
                val out = ByteArrayOutputStream(if (length in HEADER_BYTES..maxBytes) length.toInt() else CHUNK_BYTES)
                val buffer = ByteArray(CHUNK_BYTES)
                var checked = false
                while (true) {
                    // The header first, so other pictures aren't read through.
                    val wanted = if (out.size() < HEADER_BYTES) HEADER_BYTES - out.size() else CHUNK_BYTES
                    val read = source.read(buffer, 0, wanted)
                    if (read == C.RESULT_END_OF_INPUT) break
                    if (out.size() + read > maxBytes) return null
                    out.write(buffer, 0, read)
                    if (!checked && out.size() >= HEADER_BYTES) {
                        if (!GifFile.isGif(out.toByteArray())) return null
                        checked = true
                    }
                }
                return out.toByteArray().takeIf(GifFile::isGif)
            } finally {
                DataSourceUtil.closeQuietly(source)
            }
        }
    }
}
