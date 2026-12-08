package dev.capcap.mobile.feature.editor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.capcap.mobile.MainActivity
import dev.capcap.mobile.core.model.CueRow
import dev.capcap.mobile.core.model.CueTracks
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.model.ToolStatus
import dev.capcap.mobile.core.ui.EmptyState
import dev.capcap.mobile.core.ui.ErrorState
import dev.capcap.mobile.core.ui.Glyph
import dev.capcap.mobile.core.ui.Skeleton
import dev.capcap.mobile.core.ui.StudioColors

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

    val toolStatus = { step: Step -> ToolStatus.of(step, project.states, project.options) }
    val tools = listOf(
        ToolItem("Chạy tất cả", Glyph.RUN, emphasis = true, enabled = !busy) { withNotification(model::runAll) },
        ToolItem("Video", Glyph.VIDEO, toolStatus(Step.PREPARE)) { openStep = Step.PREPARE.name },
        ToolItem("Chép lời", Glyph.WAVE, toolStatus(Step.TRANSCRIBE)) { openStep = Step.TRANSCRIBE.name },
        ToolItem("Dịch", Glyph.TRANSLATE, toolStatus(Step.TRANSLATE)) { openStep = Step.TRANSLATE.name },
        ToolItem("Lồng tiếng", Glyph.MIC, toolStatus(Step.VOICE)) { openStep = Step.VOICE.name },
        ToolItem("Phụ đề", Glyph.CAPTION) { openStep = Step.EXPORT.name },
        ToolItem("Thêm câu", Glyph.ADD, enabled = !busy) { addingAt = playback.position },
        ToolItem("Nhập", Glyph.IMPORT, enabled = !busy, onClick = importSource)
    )

    Scaffold(
        topBar = {
            EditorTopBar(
                title = project.name,
                exportLabel = if (ui.hasOutput) "Lưu video" else "Xuất",
                onBack = onBack,
                onExport = { if (ui.hasOutput) videoSaver.launch("$fileName.mp4") else openStep = Step.EXPORT.name },
                onMore = { menu = true },
                menuContent = {
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        val item: @Composable (String, Boolean, () -> Unit) -> Unit = { label, enabled, action ->
                            DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = { menu = false; action() })
                        }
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
            )
        },
        bottomBar = { EditorBottomBar(ui.run, tools, model::cancel) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            VideoPreview(
                playback, project.videoUri.isNotEmpty(), cues, project.options, pickVideo,
                Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.32f).dp)
            )
            TransportBar(playback, cues.size, project.videoUri.isNotEmpty())
            if (project.error.isNotEmpty() && !busy) {
                ErrorState(project.error, { withNotification(model::retry) }, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
            Timeline(cues, playback)
            if (rows.isEmpty()) {
                LazyColumn(Modifier.weight(1f)) {
                    item {
                        EmptyState(
                            "Chưa có phụ đề",
                            "Bấm Chạy tất cả để tự chép lời, hoặc nhập tệp SRT, VTT, ASS.",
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
