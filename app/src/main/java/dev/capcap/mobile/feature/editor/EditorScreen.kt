package dev.capcap.mobile.feature.editor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.capcap.mobile.MainActivity
import dev.capcap.mobile.core.model.CueRow
import dev.capcap.mobile.core.model.CueTracks
import dev.capcap.mobile.core.model.PipelinePlan
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.StepStatus
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.ui.EmptyState
import dev.capcap.mobile.core.ui.ErrorState
import dev.capcap.mobile.core.ui.Skeleton
import dev.capcap.mobile.core.ui.StudioColors
import dev.capcap.mobile.core.work.RunState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(onBack: () -> Unit, onSettings: () -> Unit, model: EditorViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }

    when (val current = state) {
        is EditorUi.Ready -> Editor(current, model, snackbar, onBack, onSettings)
        else -> Scaffold(
            topBar = { TopAppBar(title = { Text("Dự án") }, navigationIcon = { BackButton(onBack) }) }
        ) { padding ->
            Column(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (current) {
                    is EditorUi.Failed -> ErrorState(current.message, model::reload)
                    EditorUi.Missing -> EmptyState("Không còn dự án", "Dự án này đã bị xoá.", "Quay lại", onBack)
                    else -> {
                        Skeleton(220.dp)
                        Skeleton(52.dp)
                        Skeleton(64.dp)
                        Skeleton(120.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(
    ui: EditorUi.Ready,
    model: EditorViewModel,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSettings: () -> Unit
) {
    val project = ui.project
    val busy = ui.run.active
    val context = LocalContext.current
    val playback = rememberPlayback(project.videoUri)
    val cues = project.activeCues
    val rows = remember(project.source, project.translated) { CueTracks.rows(project.source, project.translated) }
    var openStep by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var addingAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmRerun by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var importAsTranslation by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.replaceVideo(uri)
    }
    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importSubtitle(uri, importAsTranslation)
    }
    val srtSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) { uri ->
        if (uri != null) model.exportSubtitle(uri, vtt = false)
    }
    val vttSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/vtt")) { uri ->
        if (uri != null) model.exportSubtitle(uri, vtt = true)
    }
    val videoSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        if (uri != null) model.saveVideo(uri)
    }
    val advanced = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.returnFromAdvancedTools()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.invoke()
        pending = null
    }
    // Processing continues either way; the permission only controls the progress notification.
    val withNotification: (() -> Unit) -> Unit = { action ->
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pending = action
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }
    val pickVideo = { videoPicker.launch(arrayOf("video/*")) }
    val importSource = {
        importAsTranslation = false
        subtitlePicker.launch(arrayOf("*/*"))
    }
    val fileName = project.name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").ifBlank { "video" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(onClick = {
                        if (ui.hasOutput) videoSaver.launch("$fileName.mp4") else openStep = Step.EXPORT.name
                    }) { Text(if (ui.hasOutput) "Lưu video" else "Xuất") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Thêm") }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            val item: @Composable (String, Boolean, () -> Unit) -> Unit = { label, enabled, action ->
                                DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = { menu = false; action() })
                            }
                            item("Thêm câu", !busy) { addingAt = playback.position }
                            item("Nhập phụ đề gốc", !busy, importSource)
                            item("Nhập bản dịch", !busy) {
                                importAsTranslation = true
                                subtitlePicker.launch(arrayOf("*/*"))
                            }
                            item("Lưu SRT", cues.isNotEmpty()) { srtSaver.launch("$fileName.srt") }
                            item("Lưu VTT", cues.isNotEmpty()) { vttSaver.launch("$fileName.vtt") }
                            item("Xuất lại video", !busy) { openStep = Step.EXPORT.name }
                            item("Công cụ nâng cao", !busy) {
                                playback.player.pause()
                                model.openAdvancedTools { advanced.launch(Intent(context, MainActivity::class.java)) }
                            }
                            item("Cài đặt", true, onSettings)
                        }
                    }
                }
            )
        },
        bottomBar = {
            RunBar(ui.run, onRun = { withNotification(model::runAll) }, onCancel = model::cancel)
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            VideoPreview(
                playback, project.videoUri.isNotEmpty(), cues, project.options, pickVideo,
                Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.32f).dp)
            )
            StepStrip(ui, onSelect = { openStep = it.name })
            if (project.error.isNotEmpty() && !busy) {
                ErrorState(project.error, { withNotification(model::retry) }, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
            Timeline(cues, playback)
            if (rows.isEmpty()) {
                LazyColumn(Modifier.weight(1f)) {
                    item {
                        EmptyState(
                            "Chưa có phụ đề",
                            "Bấm Chạy toàn bộ để tự chép lời, hoặc nhập tệp SRT, VTT, ASS.",
                            "Nhập phụ đề", { if (!busy) importSource() }
                        )
                    }
                }
            } else {
                CueList(rows, playback, Modifier.weight(1f)) { row ->
                    playback.seekTo(row.startMs)
                    editing = row.index
                }
            }
        }
    }

    openStep?.let { name ->
        val step = Step.valueOf(name)
        StepSheet(
            step = step,
            options = project.options,
            narratorVoice = ui.narratorVoice,
            busy = busy,
            hasOutput = ui.hasOutput,
            onOptions = model::setOptions,
            onNarratorVoice = model::setNarratorVoice,
            onPickVideo = { openStep = null; pickVideo() },
            onSaveVideo = { openStep = null; videoSaver.launch("$fileName.mp4") },
            onRun = {
                openStep = null
                val overwrites = (step == Step.TRANSCRIBE && project.source.isNotEmpty()) ||
                    (step == Step.TRANSLATE && project.translated.isNotEmpty())
                if (overwrites) {
                    confirmRerun = step.name
                } else {
                    withNotification { model.runStep(step) }
                }
            },
            onDismiss = { openStep = null }
        )
    }
    confirmRerun?.let { name ->
        val step = Step.valueOf(name)
        AlertDialog(
            onDismissRequest = { confirmRerun = null },
            title = { Text("Chạy lại ${step.title}?") },
            text = { Text("Phụ đề hiện có của bước này sẽ bị thay, kể cả phần bạn đã sửa tay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRerun = null
                    withNotification { model.runStep(step) }
                }) { Text("Chạy lại") }
            },
            dismissButton = { TextButton(onClick = { confirmRerun = null }) { Text("Huỷ") } }
        )
    }
    editing?.let { index ->
        val row = rows.getOrNull(index)
        if (row != null) {
            CueSheet(
                row = row, newStartMs = row.startMs, busy = busy,
                onSave = { start, end, source, translated -> model.editCue(index, start, end, source, translated) },
                onDelete = { model.deleteCue(index) },
                onDismiss = { editing = null }
            )
        }
    }
    addingAt?.let { startMs ->
        CueSheet(
            row = null, newStartMs = startMs, busy = busy,
            onSave = { start, end, text, _ -> model.addCue(start, end, text.orEmpty()) },
            onDelete = {},
            onDismiss = { addingAt = null }
        )
    }
}

@Composable
private fun StepStrip(ui: EditorUi.Ready, onSelect: (Step) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Step.entries.forEach { step ->
            val enabled = PipelinePlan.enabled(step, ui.project.options)
            val status = ui.project.states.of(step)
            val color = when {
                !enabled -> StudioColors.Muted
                status == StepStatus.DONE -> StudioColors.Accent
                status == StepStatus.RUNNING -> StudioColors.Subtitle
                status == StepStatus.FAILED -> StudioColors.Danger
                else -> StudioColors.Text
            }
            Row(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(StudioColors.SurfaceHigh)
                    .clickable { onSelect(step) }
                    .heightIn(min = 48.dp)
                    .animateContentSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    enabled && status == StepStatus.RUNNING ->
                        CircularProgressIndicator(Modifier.size(14.dp), color = color, strokeWidth = 2.dp)
                    enabled && status == StepStatus.DONE -> Icon(Icons.Filled.Check, "Đã xong", Modifier.size(16.dp), color)
                    enabled && status == StepStatus.FAILED -> Icon(Icons.Filled.Warning, "Lỗi", Modifier.size(16.dp), color)
                    else -> Text("${step.ordinal + 1}", color = color, style = MaterialTheme.typography.labelMedium)
                }
                Text(if (enabled) step.title else "${step.title} (bỏ qua)", color = color, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Filled.Edit, contentDescription = null, Modifier.size(12.dp), StudioColors.Muted)
            }
        }
    }
}

@Composable
private fun RunBar(run: RunState, onRun: () -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(StudioColors.Surface).navigationBarsPadding()
            .animateContentSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (run.active) {
            val title = if (run.waiting) "Đang chờ tới lượt" else run.step?.title ?: "Đang chuẩn bị"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title + run.percent?.let { " • $it%" }.orEmpty(), Modifier.weight(1f))
                OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 44.dp)) { Text("Huỷ") }
            }
            val percent = run.percent
            if (percent == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
            }
        } else {
            Button(onClick = onRun, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Chạy toàn bộ")
            }
        }
    }
}

@Composable
private fun CueList(rows: List<CueRow>, playback: Playback, modifier: Modifier, onSelect: (CueRow) -> Unit) {
    val active by remember(rows, playback) {
        derivedStateOf { rows.indexOfFirst { playback.position >= it.startMs && playback.position < it.endMs } }
    }
    LazyColumn(modifier.fillMaxWidth()) {
        itemsIndexed(rows) { index, row ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(if (index == active) MaterialTheme.colorScheme.primaryContainer else StudioColors.Surface)
                    .clickable { onSelect(row) }
                    .heightIn(min = 56.dp)
                    .padding(12.dp)
            ) {
                Text(
                    "#${index + 1}  ${SubtitleFormat.time(row.startMs)} → ${SubtitleFormat.time(row.endMs)}",
                    color = StudioColors.Muted, style = MaterialTheme.typography.labelSmall
                )
                row.source?.let {
                    Text(it, color = if (row.translated == null) StudioColors.Text else StudioColors.Muted)
                }
                row.translated?.let { Text(it) }
            }
        }
    }
}
