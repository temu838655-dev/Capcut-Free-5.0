package dev.capcap.mobile.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Original line icons drawn on a 24x24 grid, so the tool bar does not need the large icon library. */
enum class Glyph { RUN, VIDEO, WAVE, TRANSLATE, MIC, CAPTION, ADD, IMPORT, EXPORT, PLAY, PAUSE }

@Composable
fun GlyphIcon(glyph: Glyph, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        drawGlyph(glyph, tint, unit)
    }
}

private fun DrawScope.drawGlyph(glyph: Glyph, tint: Color, unit: Float) {
    val line = Stroke(width = 2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
    fun stroke(path: Path) = drawPath(path, tint, style = line)
    fun solid(path: Path) {
        drawPath(path, tint, style = Fill)
        drawPath(path, tint, style = Stroke(width = 1.6f * unit, join = StrokeJoin.Round))
    }
    fun segment(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(tint, at(x1, y1), at(x2, y2), line.width, StrokeCap.Round)
    fun polyline(vararg points: Pair<Float, Float>): Path = Path().apply {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * unit, y * unit) else lineTo(x * unit, y * unit) }
    }
    fun tray() = stroke(polyline(5f to 15f, 5f to 20f, 19f to 20f, 19f to 15f))

    when (glyph) {
        Glyph.RUN, Glyph.PLAY -> solid(polyline(8f to 5f, 8f to 19f, 19f to 12f).apply { close() })
        Glyph.PAUSE -> {
            val corner = CornerRadius(1.5f * unit)
            drawRoundRect(tint, at(6f, 5f), Size(4f * unit, 14f * unit), corner)
            drawRoundRect(tint, at(14f, 5f), Size(4f * unit, 14f * unit), corner)
        }
        Glyph.VIDEO -> {
            drawRoundRect(
                tint, at(3f, 6f), Size(13f * unit, 12f * unit), CornerRadius(3f * unit), style = line
            )
            stroke(polyline(16f to 10.5f, 21f to 7.5f, 21f to 16.5f, 16f to 13.5f).apply { close() })
        }
        Glyph.WAVE -> listOf(4f to 3f, 8f to 7f, 12f to 10f, 16f to 6f, 20f to 3f).forEach { (x, half) ->
            segment(x, 12f - half, x, 12f + half)
        }
        Glyph.TRANSLATE -> {
            segment(4f, 8f, 20f, 8f)
            stroke(polyline(16f to 4f, 20f to 8f, 16f to 12f))
            segment(20f, 16f, 4f, 16f)
            stroke(polyline(8f to 12f, 4f to 16f, 8f to 20f))
        }
        Glyph.MIC -> {
            drawRoundRect(
                tint, at(9f, 3f), Size(6f * unit, 11f * unit), CornerRadius(3f * unit), style = line
            )
            drawArc(
                tint, startAngle = 0f, sweepAngle = 180f, useCenter = false,
                topLeft = at(5f, 5f), size = Size(14f * unit, 14f * unit), style = line
            )
            segment(12f, 19f, 12f, 22f)
            segment(8.5f, 22f, 15.5f, 22f)
        }
        Glyph.CAPTION -> {
            drawRoundRect(
                tint, at(3f, 5f), Size(18f * unit, 14f * unit), CornerRadius(3f * unit), style = line
            )
            segment(7f, 10f, 11f, 10f)
            segment(13f, 10f, 17f, 10f)
            segment(7f, 14f, 14f, 14f)
        }
        Glyph.ADD -> {
            drawRoundRect(
                tint, at(4f, 4f), Size(16f * unit, 16f * unit), CornerRadius(4f * unit), style = line
            )
            segment(12f, 8f, 12f, 16f)
            segment(8f, 12f, 16f, 12f)
        }
        Glyph.IMPORT -> {
            segment(12f, 4f, 12f, 14f)
            stroke(polyline(8f to 10f, 12f to 14f, 16f to 10f))
            tray()
        }
        Glyph.EXPORT -> {
            segment(12f, 15f, 12f, 4f)
            stroke(polyline(8f to 8f, 12f to 4f, 16f to 8f))
            tray()
        }
    }
}
