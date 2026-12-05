package dev.capcap.mobile.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import dev.capcap.mobile.core.model.Cue
import dev.capcap.mobile.core.ui.StudioColors

private const val WINDOW_MS = 12_000f

/** Fixed centre playhead; drag to scrub, tap to jump. */
@Composable
fun Timeline(cues: List<Cue>, playback: Playback, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = StudioColors.Background)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(StudioColors.Surface)
            .semantics { contentDescription = "Dòng thời gian phụ đề" }
            .pointerInput(playback) {
                detectTapGestures { tap ->
                    val offsetMs = (tap.x - size.width / 2f) / size.width * WINDOW_MS
                    playback.seekTo(playback.position + offsetMs.toLong())
                }
            }
            .pointerInput(playback) {
                detectHorizontalDragGestures { change, amount ->
                    change.consume()
                    playback.seekTo(playback.position - (amount / size.width * WINDOW_MS).toLong())
                }
            }
    ) {
        val position = playback.position
        val perMs = size.width / WINDOW_MS
        fun x(ms: Long) = size.width / 2f + (ms - position) * perMs
        val first = ((position - WINDOW_MS.toLong() / 2) / 1000).coerceAtLeast(0)
        for (second in first..first + (WINDOW_MS / 1000).toLong() + 1) {
            val tall = if (second % 5 == 0L) 12.dp.toPx() else 6.dp.toPx()
            drawLine(StudioColors.Muted, Offset(x(second * 1000), 0f), Offset(x(second * 1000), tall), 1.dp.toPx())
        }
        clipRect {
            for (cue in cues) {
                val left = x(cue.startMs)
                val right = x(cue.endMs)
                if (right < 0 || left > size.width) continue
                val width = (right - left - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())
                val top = 20.dp.toPx()
                val height = 34.dp.toPx()
                drawRoundRect(StudioColors.Subtitle, Offset(left, top), Size(width, height), CornerRadius(7.dp.toPx()))
                val inner = width - 12.dp.toPx()
                if (inner > 24.dp.toPx()) {
                    val layout = measurer.measure(
                        cue.text.replace('\n', ' '), label, overflow = TextOverflow.Ellipsis,
                        maxLines = 1, constraints = Constraints(maxWidth = inner.toInt())
                    )
                    drawText(layout, topLeft = Offset(left + 6.dp.toPx(), top + (height - layout.size.height) / 2))
                }
            }
        }
        drawLine(StudioColors.Accent, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx())
    }
}
