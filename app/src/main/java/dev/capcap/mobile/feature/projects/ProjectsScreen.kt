package dev.capcap.mobile.feature.projects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.capcap.mobile.core.model.PipelinePlan
import dev.capcap.mobile.core.model.ProjectSummary
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.StepStatus
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.ui.EmptyState
import dev.capcap.mobile.core.ui.ErrorState
import dev.capcap.mobile.core.ui.Skeleton
import dev.capcap.mobile.core.ui.StudioColors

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
        floatingActionButton = {
            val ready = state as? ProjectsUi.Ready
            if (ready != null && ready.projects.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = pickVideo,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Dự án mới") }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Crossfade(state, Modifier.fillMaxSize().padding(padding), label = "projects") { current ->
            when (current) {
                ProjectsUi.Loading -> Column(
                    Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
                ) { repeat(3) { Skeleton(120.dp) } }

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
                        columns = GridCells.Adaptive(164.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(current.projects, key = { it.id }) { project ->
                            ProjectCard(project, { onOpen(project.id) }, { renaming = project }, { deleting = project })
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
private fun ProjectCard(project: ProjectSummary, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Box(
            Modifier.fillMaxWidth().height(84.dp)
                .background(Brush.linearGradient(listOf(StudioColors.SurfaceHigh, StudioColors.Violet.copy(alpha = 0.45f))))
        ) {
            Text(
                if (project.durationMs > 0) SubtitleFormat.time(project.durationMs).substringBefore(',') else "Chưa xử lý",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
            )
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Tuỳ chọn") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Đổi tên") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Xoá") }, onClick = { menu = false; onDelete() })
                }
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text("${project.cueCount} câu phụ đề", color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Step.entries.filter { PipelinePlan.enabled(it, project.options) }.forEach { step ->
                    val color = when (project.states.of(step)) {
                        StepStatus.DONE -> StudioColors.Accent
                        StepStatus.RUNNING -> StudioColors.Subtitle
                        StepStatus.FAILED -> StudioColors.Danger
                        StepStatus.PENDING -> MaterialTheme.colorScheme.outline
                    }
                    Box(Modifier.size(9.dp).clip(CircleShape).background(color))
                }
            }
        }
    }
}
