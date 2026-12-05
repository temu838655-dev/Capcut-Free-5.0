package dev.capcap.mobile.core.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Skeleton(height: Dp, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "pulse"
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = pulse }
            .clip(MaterialTheme.shapes.medium)
            .background(StudioColors.SurfaceHigh)
    )
}

@Composable
private fun FilmIllustration() {
    Canvas(Modifier.size(width = 132.dp, height = 96.dp)) {
        val corner = CornerRadius(14.dp.toPx())
        drawRoundRect(StudioColors.SurfaceHigh, cornerRadius = corner)
        val hole = size.width / 13
        repeat(6) {
            val x = hole + it * hole * 2
            drawRect(StudioColors.Background, Offset(x, hole * 0.6f), Size(hole, hole * 0.7f))
        }
        drawCircle(StudioColors.Violet, radius = size.height * 0.16f, center = Offset(size.width / 2, size.height * 0.45f))
        drawRoundRect(
            StudioColors.Subtitle, Offset(size.width * 0.18f, size.height * 0.70f),
            Size(size.width * 0.64f, size.height * 0.08f), corner
        )
        drawRoundRect(
            StudioColors.Accent, Offset(size.width * 0.30f, size.height * 0.84f),
            Size(size.width * 0.40f, size.height * 0.07f), corner
        )
    }
}

@Composable
fun EmptyState(title: String, body: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FilmIllustration()
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, color = StudioColors.Muted, textAlign = TextAlign.Center)
        Button(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(action) }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier, retryLabel: String = "Thử lại") {
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(StudioColors.Danger.copy(alpha = 0.14f))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(message, color = StudioColors.Text, maxLines = 6)
        Button(onClick = onRetry, modifier = Modifier.heightIn(min = 44.dp)) { Text(retryLabel) }
    }
}
