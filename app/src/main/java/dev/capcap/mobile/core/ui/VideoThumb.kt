package dev.capcap.mobile.core.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import dev.capcap.mobile.core.media.VideoThumbnails

/** A frame of the video, with a soft gradient shown until it is decoded or when it cannot be. */
@Composable
fun VideoThumb(uri: String, durationMs: Long, modifier: Modifier = Modifier, maxWidth: Int = 360) {
    val context = LocalContext.current
    var frame by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, durationMs) {
        frame = VideoThumbnails.load(context, uri, durationMs, maxWidth)
    }
    Box(
        modifier.background(Brush.linearGradient(listOf(StudioColors.SurfaceHigh, StudioColors.Violet.copy(alpha = 0.35f))))
    ) {
        Crossfade(frame, label = "thumb") { bitmap ->
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
