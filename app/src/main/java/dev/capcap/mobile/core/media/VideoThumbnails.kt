package dev.capcap.mobile.core.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.util.LruCache
import dev.capcap.mobile.core.model.ThumbnailMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Frames for project tiles. Decoding is limited to two at a time so a long list does not exhaust codecs. */
object VideoThumbnails {
    private const val TAG = "VideoThumbnails"
    private const val CACHE_BYTES = 24 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val gate = Semaphore(2)

    /** Returns null when the video is gone, unreadable or has no decodable frame. */
    suspend fun load(context: Context, uri: String, durationMs: Long, maxWidth: Int): Bitmap? {
        if (uri.isEmpty()) return null
        val atMs = ThumbnailMath.frameTimeMs(durationMs)
        val key = "$uri@$atMs@$maxWidth"
        cache.get(key)?.let { return it }
        val appContext = context.applicationContext
        return gate.withPermit {
            cache.get(key) ?: withContext(Dispatchers.IO) { decode(appContext, uri, atMs, maxWidth) }
                ?.also { cache.put(key, it) }
        }
    }

    private fun decode(context: Context, uri: String, atMs: Long, maxWidth: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uri))
            val frame = retriever.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            frame?.let { shrink(it, maxWidth) }
        } catch (e: RuntimeException) {
            // Missing file, revoked permission or a container the platform cannot read.
            Log.w(TAG, "No thumbnail for $uri", e)
            null
        } finally {
            retriever.release()
        }
    }

    private fun shrink(frame: Bitmap, maxWidth: Int): Bitmap {
        val (width, height) = ThumbnailMath.fit(frame.width, frame.height, maxWidth)
        if (width == frame.width && height == frame.height) return frame
        val scaled = Bitmap.createScaledBitmap(frame, width, height, true)
        if (scaled !== frame) frame.recycle()
        return scaled
    }
}
