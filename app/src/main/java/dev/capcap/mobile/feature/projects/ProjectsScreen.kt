package dev.capcap.mobile.feature.projects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.capcap.mobile.core.model.ProjectBadge
import dev.capcap.mobile.core.model.ProjectSummary
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.ui.EmptyState
import dev.capcap.mobile.core.ui.ErrorState
import dev.capcap.mobile.core.ui.Skeleton
import dev.capcap.mobile.core.ui.StudioColors
import dev.capcap.mobile.core.ui.VideoThumb
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Scrim = Color(0xB3000000)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(onOpen: (Long) -> Unit, onSettings: () -> Unit, model: ProjectsViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.create(uri)
    }
    val pickVideo = { picker.launch(arrayOf("video/*")) }
    var renaming by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleting by remember { mutableStateOf<ProjectSummary?>(null) }

    LaunchedEffect(model) { model.openProject.collect { onOpen(it) } }
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Capcut Free", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Cài đặt") }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Crossfade(state, Modifier.fillMaxSize().padding(padding), label = "projects") { current ->
            when (current) {
                ProjectsUi.Loading -> Column(
                    Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Skeleton(88.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(2) { Skeleton(150.dp, Modifier.weight(1f)) }
                    }
                }

                is ProjectsUi.Failed -> ErrorState(current.message, model::retry, Modifier.padding(16.dp))

                is ProjectsUi.Ready -> if (current.projects.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            "Chưa có dự án nào",
                            "Chọn một video để chép lời, dịch và lồng tiếng.",
                            "Dự án mới", pickVideo
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "new", span = { GridItemSpan(maxLineSpan) }) { NewProjectCard(pickVideo) }
                        item(key = "recent", span = { GridItemSpan(maxLineSpan) }) {
                            SectionLabel("Dự án gần đây", current.projects.size)
                        }
                        items(current.projects, key = { it.id }) { project ->
                            ProjectTile(project, { onOpen(project.id) }, { renaming = project }, { deleting = project })
                        }
                    }
                }
            }
        }
    }

    renaming?.let { project ->
        var name by rememberSaveable(project.id) { mutableStateOf(project.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Đổi tên dự án") },
            text = { OutlinedTextField(name, { name = it.take(100) }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    model.rename(project.id, name)
                    renaming = null
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Huỷ") } }
        )
    }
    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Xoá dự án?") },
            text = { Text("Phụ đề, giọng đọc và video đã xuất của “${project.name}” sẽ bị xoá. Video gốc được giữ lại.") },
            confirmButton = {
                TextButton(onClick = {
                    model.delete(project.id)
                    deleting = null
                }) { Text("Xoá", color = StudioColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Huỷ") } }
        )
    }
}

@Composable
private fun NewProjectCard(onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(StudioColors.Accent.copy(alpha = 0.22f), StudioColors.Violet.copy(alpha = 0.28f))
                )
            )
            .border(1.dp, StudioColors.Accent.copy(alpha = 0.45f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(48.dp).background(StudioColors.Accent, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = StudioColors.Background)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Dự án mới", style = MaterialTheme.typography.titleMedium)
            Text(
                "Chọn video để chép lời, dịch và lồng tiếng",
                color = StudioColors.Muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun SectionLabel(title: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text("$count", color = StudioColors.Muted, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ProjectTile(project: ProjectSummary, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val badge = remember(project.states, project.options) { ProjectBadge.of(project.states, project.options) }
    val date = remember(project.updatedAt) {
        SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(project.updatedAt))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = "Mở dự án", role = Role.Button, onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.1f).clip(MaterialTheme.shapes.medium)) {
            VideoThumb(project.videoUri, project.durationMs, Modifier.fillMaxSize())
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Scrim)))
            )
            BadgeChip(badge, Modifier.align(Alignment.TopStart).padding(8.dp))
            Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                IconButton(
                    onClick = { menu = true },
                    modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color(0x55000000), contentColor = StudioColors.Text
                    )
                ) { Icon(Icons.Filled.MoreVert, contentDescription = "Tuỳ chọn") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Đổi tên") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Xoá") }, onClick = { menu = false; onDelete() })
                }
            }
            if (project.durationMs > 0) {
                Text(
                    SubtitleFormat.clock(project.durationMs),
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .background(Scrim, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(
                "${project.cueCount} câu • $date",
                color = StudioColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun BadgeChip(badge: ProjectBadge, modifier: Modifier) {
    val color = when (badge) {
        ProjectBadge.NEW -> StudioColors.Text
        ProjectBadge.PROGRESS -> StudioColors.Violet
        ProjectBadge.RUNNING -> StudioColors.Subtitle
        ProjectBadge.FAILED -> StudioColors.Danger
        ProjectBadge.EXPORTED -> StudioColors.Accent
    }
    Text(
        badge.label,
        modifier.background(Scrim, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp),
        color = color,
        maxLines = 1,
        style = MaterialTheme.typography.labelMedium
    )
}
