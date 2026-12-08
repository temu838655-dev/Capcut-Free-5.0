package dev.capcap.mobile.core.model

import kotlin.math.max
import kotlin.math.roundToInt

object ThumbnailMath {
    private const val UNKNOWN_DURATION_FRAME_MS = 500L
    private const val LATEST_FRAME_MS = 2_000L

    /** A frame a little way in avoids the black or fading first frame of many videos. */
    fun frameTimeMs(durationMs: Long): Long =
        if (durationMs <= 0) UNKNOWN_DURATION_FRAME_MS else (durationMs / 4).coerceAtMost(LATEST_FRAME_MS)

    /** Size with the same shape as the source, at most [maxWidth] wide; never enlarges. */
    fun fit(width: Int, height: Int, maxWidth: Int): Pair<Int, Int> = when {
        width <= 0 || height <= 0 -> maxWidth to maxWidth
        width <= maxWidth -> width to height
        else -> maxWidth to max(1, (height.toDouble() * maxWidth / width).roundToInt())
    }
}
