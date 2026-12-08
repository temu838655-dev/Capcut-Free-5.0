package dev.capcap.mobile.feature.editor

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.model.ToolStatus
import dev.capcap.mobile.core.ui.Glyph
import dev.capcap.mobile.core.ui.GlyphIcon
import dev.capcap.mobile.core.ui.StudioColors
import dev.capcap.mobile.core.work.RunState

/** One button of the bottom tool bar. [status] draws a small mark; [emphasis] colours it as the main action. */
class ToolItem(
    val title: String,
    val glyph: Glyph,
    val status: ToolStatus = ToolStatus.NONE,
    val emphasis: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

@Composable
fun EditorTopBar(
    title: String,
    exportLabel: String,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onMore: () -> Unit,
    menuContent: @Composable () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(StudioColors.Background)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại") }
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 4.dp),
            color = StudioColors.Muted,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box {
            IconButton(onClick = onMore) { Icon(Icons.Filled.MoreVert, contentDescription = "Thêm") }
            menuContent()
        }
        ExportPill(exportLabel, onExport)
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun ExportPill(label: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(StudioColors.Accent, Color(0xFF8CFAE3))))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlyphIcon(Glyph.EXPORT, StudioColors.Background, size = 16.dp)
            Text(label, color = StudioColors.Background, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Time, play/pause and cue count under the preview. Only this row recomposes as the playhead moves. */
@Composable
fun TransportBar(playback: Playback, cueCount: Int, hasVideo: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            SubtitleFormat.clockPair(playback.position, playback.duration),
            Modifier.weight(1f),
            color = StudioColors.Text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1
        )
        PlayButton(playback.playing, hasVideo, playback::togglePlay)
        Text(
            if (cueCount == 0) "Chưa có câu" else "$cueCount câu",
            Modifier.weight(1f),
            color = StudioColors.Muted,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            maxLines = 1
        )
    }
}

@Composable
private fun PlayButton(playing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(StudioColors.SurfaceHigh)
            .semantics { contentDescription = if (playing) "Đang phát" else "Đã dừng" }
            .clickable(enabled = enabled, onClickLabel = if (playing) "Dừng" else "Phát", role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        GlyphIcon(
            if (playing) Glyph.PAUSE else Glyph.PLAY,
            if (enabled) StudioColors.Text else StudioColors.Muted,
            size = 22.dp
        )
    }
}

/** Progress strip while a run is active, with the tool bar beneath it. */
@Composable
fun EditorBottomBar(run: RunState, tools: List<ToolItem>, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(StudioColors.Surface).navigationBarsPadding()) {
        RunStrip(run, onCancel)
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            tools.forEach { ToolButton(it) }
        }
    }
}

@Composable
private fun RunStrip(run: RunState, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        if (run.active) {
            val percent = run.percent
            val title = if (run.waiting) "Đang chờ tới lượt" else run.step?.title ?: "Đang chuẩn bị"
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title + percent?.let { " • $it%" }.orEmpty(),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 44.dp)) { Text("Huỷ") }
                }
                if (percent == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ToolButton(item: ToolItem) {
    val tint = when {
        !item.enabled || item.status == ToolStatus.OFF -> StudioColors.Muted.copy(alpha = 0.55f)
        item.emphasis -> StudioColors.Accent
        else -> StudioColors.Text
    }
    val mark = when (item.status) {
        ToolStatus.DONE -> "Đã xong"
        ToolStatus.RUNNING -> "Đang chạy"
        ToolStatus.FAILED -> "Lỗi"
        ToolStatus.OFF -> "Bỏ qua"
        ToolStatus.NONE -> null
    }
    Column(
        Modifier
            .width(72.dp)
            .heightIn(min = 64.dp)
            .clip(MaterialTheme.shapes.small)
            .semantics { mark?.let { stateDescription = it } }
            .clickable(enabled = item.enabled, role = Role.Button, onClick = item.onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            GlyphIcon(item.glyph, tint)
            when (item.status) {
                ToolStatus.RUNNING ->
                    CircularProgressIndicator(Modifier.size(28.dp), color = StudioColors.Subtitle, strokeWidth = 2.dp)
                ToolStatus.DONE -> StatusDot(StudioColors.Accent, Modifier.align(Alignment.TopEnd))
                ToolStatus.FAILED -> StatusDot(StudioColors.Danger, Modifier.align(Alignment.TopEnd))
                ToolStatus.NONE, ToolStatus.OFF -> Unit
            }
        }
        Text(
            item.title,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatusDot(color: Color, modifier: Modifier) {
    Box(modifier.size(10.dp).background(StudioColors.Surface, CircleShape).padding(1.5.dp).background(color, CircleShape))
}
