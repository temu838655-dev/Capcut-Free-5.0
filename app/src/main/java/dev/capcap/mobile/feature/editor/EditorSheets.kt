package dev.capcap.mobile.feature.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.capcap.mobile.core.model.CueRow
import dev.capcap.mobile.core.model.PipelinePlan
import dev.capcap.mobile.core.model.ProjectOptions
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.model.Transcriber
import dev.capcap.mobile.core.model.TranslatorKind
import dev.capcap.mobile.core.model.VoiceMode
import dev.capcap.mobile.core.ui.StudioColors
import kotlin.math.roundToInt

private val AI_VOICES = listOf(
    "onyx:north" to "Bắc • Nam", "nova:north" to "Bắc • Nữ",
    "onyx:central" to "Trung • Nam", "nova:central" to "Trung • Nữ",
    "onyx:south" to "Nam • Nam", "nova:south" to "Nam • Nữ"
)

private val FPT_VOICES = listOf(
    "banmai:north" to "Bắc • Nữ (Ban Mai)", "thuminh:north" to "Bắc • Nữ (Thu Minh)",
    "leminh:north" to "Bắc • Nam (Lê Minh)",
    "myan:central" to "Trung • Nữ (Mỹ An)", "giahuy:central" to "Trung • Nam (Gia Huy)",
    "lannhi:south" to "Nam • Nữ (Lan Nhi)", "linhsan:south" to "Nam • Nữ (Linh San)"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choices(label: String, values: List<Pair<T, String>>, selected: T, enabled: Boolean, onSelect: (T) -> Unit) {
    Column {
        Text(label, color = StudioColors.Muted, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { (value, name) ->
                FilterChip(
                    selected = value == selected, enabled = enabled, onClick = { onSelect(value) },
                    label = { Text(name) }, modifier = Modifier.heightIn(min = 44.dp)
                )
            }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Saves only when the finger lifts, so dragging does not rewrite the project continuously. */
@Composable
private fun Level(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean,
    format: (Float) -> String, onDone: (Float) -> Unit
) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column {
        Text("$label: ${format(draft)}", style = MaterialTheme.typography.labelMedium, color = StudioColors.Muted)
        Slider(
            value = draft, onValueChange = { draft = it }, valueRange = range, enabled = enabled,
            onValueChangeFinished = { onDone(draft) }
        )
    }
}

@Composable
fun StepSheet(
    step: Step,
    options: ProjectOptions,
    narratorVoice: String,
    busy: Boolean,
    hasOutput: Boolean,
    onOptions: (ProjectOptions) -> Unit,
    onNarratorVoice: (String) -> Unit,
    onPickVideo: () -> Unit,
    onSaveVideo: () -> Unit,
    onRun: () -> Unit,
    onDismiss: () -> Unit
) {
    val enabled = !busy
    Sheet(if (step == Step.EXPORT) "Phụ đề và xuất" else step.title, onDismiss) {
        when (step) {
            Step.PREPARE -> {
                Text("Kiểm tra video đọc được và lấy thời lượng.", color = StudioColors.Muted)
                OutlinedButton(onClick = onPickVideo, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Text("Đổi video")
                }
            }
            Step.TRANSCRIBE -> {
                Choices("Nguồn", Transcriber.entries.map { it to it.title }, options.transcriber, enabled) {
                    onOptions(options.copy(transcriber = it))
                }
                if (options.transcriber == Transcriber.OCR) {
                    Choices("Chữ", listOf(0 to "Latin", 1 to "Trung", 2 to "Nhật", 3 to "Hàn"), options.ocrLanguage, enabled) {
                        onOptions(options.copy(ocrLanguage = it))
                    }
                    Choices("Vùng quét", listOf(0 to "Phần dưới", 1 to "Toàn khung", 2 to "Phần trên"), options.ocrRegion, enabled) {
                        onOptions(options.copy(ocrRegion = it))
                    }
                } else {
                    val note = if (options.transcriber == Transcriber.GEMINI) {
                        "Âm thanh được gửi tới Google (Gemini), dùng chung key với bước Dịch. Cần video có tiếng AAC."
                    } else {
                        "Âm thanh được gửi tới OpenAI. Cần video có tiếng AAC."
                    }
                    Text(note, color = StudioColors.Muted)
                }
            }
            Step.TRANSLATE -> {
                Choices("Dịch bằng", TranslatorKind.entries.map { it to it.title }, options.translator, enabled) {
                    onOptions(options.copy(translator = it))
                }
                if (options.translator == TranslatorKind.DEVICE) {
                    Choices("Ngôn ngữ gốc", ProjectOptions.SOURCE_LANGUAGES, options.sourceLanguage, enabled) {
                        onOptions(options.copy(sourceLanguage = it))
                    }
                }
            }
            Step.VOICE -> {
                Choices("Giọng", VoiceMode.entries.map { it to it.title }, options.voice, enabled) {
                    onOptions(options.copy(voice = it))
                }
                if (options.voice == VoiceMode.OPENAI) {
                    Choices("Người dẫn chuyện", AI_VOICES, narratorVoice, enabled, onNarratorVoice)
                }
                if (options.voice == VoiceMode.FPT) {
                    Choices("Người dẫn chuyện", FPT_VOICES, narratorVoice, enabled, onNarratorVoice)
                    Text(
                        "Miễn phí 100.000 ký tự/tháng. Miền Nam hiện chỉ có giọng nữ.",
                        color = StudioColors.Muted
                    )
                }
                if (options.voice == VoiceMode.OFFLINE) {
                    Text("Chọn giọng trong Cài đặt.", color = StudioColors.Muted)
                }
                if (options.voice != VoiceMode.NONE) {
                    Level("Tốc độ", options.voiceSpeed, 0.75f..1.25f, enabled, { "${(it * 100).roundToInt()}%" }) {
                        onOptions(options.copy(voiceSpeed = it))
                    }
                }
            }
            Step.EXPORT -> {
                Toggle("Ghi phụ đề vào video", options.burnSubtitles, enabled) { onOptions(options.copy(burnSubtitles = it)) }
                if (options.burnSubtitles) {
                    Level("Cỡ chữ", options.captionSize.toFloat(), 16f..64f, enabled, { "${it.roundToInt()}" }) {
                        onOptions(options.copy(captionSize = it.roundToInt()))
                    }
                    Choices("Màu chữ", listOf(0 to "Trắng", 1 to "Vàng", 2 to "Xanh"), options.captionColor, enabled) {
                        onOptions(options.copy(captionColor = it))
                    }
                    Choices("Vị trí", listOf(0 to "Dưới", 1 to "Giữa", 2 to "Trên"), options.captionPosition, enabled) {
                        onOptions(options.copy(captionPosition = it))
                    }
                    Toggle("Nền chữ", options.captionBackground, enabled) { onOptions(options.copy(captionBackground = it)) }
                }
                if (options.voice != VoiceMode.NONE) {
                    val percent = { value: Float -> "${value.roundToInt()}%" }
                    Level("Tiếng gốc", options.originalVolume.toFloat(), 0f..100f, enabled, percent) {
                        onOptions(options.copy(originalVolume = it.roundToInt()))
                    }
                    Level("Giọng đọc", options.voiceVolume.toFloat(), 0f..100f, enabled, percent) {
                        onOptions(options.copy(voiceVolume = it.roundToInt()))
                    }
                    Toggle("Chỉ giảm tiếng gốc khi có lời đọc", options.duck, enabled) { onOptions(options.copy(duck = it)) }
                }
                Choices("Độ phân giải", listOf(0 to "Gốc", 720 to "720p", 1080 to "1080p"), options.height, enabled) {
                    onOptions(options.copy(height = it))
                }
                if (hasOutput) {
                    OutlinedButton(onClick = onSaveVideo, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Lưu video về máy")
                    }
                }
            }
        }
        Button(onClick = onRun, enabled = enabled && PipelinePlan.enabled(step, options), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (step == Step.EXPORT) "Xuất video" else "Chạy bước này")
        }
    }
}

/** [row] is null when adding a new cue at [newStartMs]. */
@Composable
fun CueSheet(
    row: CueRow?,
    newStartMs: Long,
    busy: Boolean,
    onSave: (startMs: Long, endMs: Long, source: String?, translated: String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val initialStart = row?.startMs ?: newStartMs
    var start by rememberSaveable { mutableStateOf(SubtitleFormat.time(initialStart)) }
    var end by rememberSaveable { mutableStateOf(SubtitleFormat.time(row?.endMs ?: (newStartMs + 2000))) }
    var source by rememberSaveable { mutableStateOf(row?.source.orEmpty()) }
    var translated by rememberSaveable { mutableStateOf(row?.translated.orEmpty()) }

    val startMs = SubtitleFormat.parseTime(start)
    val endMs = SubtitleFormat.parseTime(end)
    val showSource = row == null || row.source != null
    val showTranslated = row?.translated != null
    val textOk = (!showSource || source.isNotBlank()) && (!showTranslated || translated.isNotBlank())
    val timeOk = startMs != null && endMs != null && endMs > startMs

    Sheet(if (row == null) "Thêm câu" else "Sửa câu #${row.index + 1}", onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(start, { start = it }, Modifier.weight(1f), label = { Text("Bắt đầu") }, isError = !timeOk, singleLine = true)
            OutlinedTextField(end, { end = it }, Modifier.weight(1f), label = { Text("Kết thúc") }, isError = !timeOk, singleLine = true)
        }
        if (showSource) {
            OutlinedTextField(source, { source = it }, Modifier.fillMaxWidth(), label = { Text(if (row == null) "Nội dung" else "Bản gốc") })
        }
        if (showTranslated) {
            OutlinedTextField(translated, { translated = it }, Modifier.fillMaxWidth(), label = { Text("Bản dịch") })
        }
        if (busy) Text("Đang xử lý, chưa sửa được.", color = StudioColors.Subtitle)
        Button(
            enabled = !busy && timeOk && textOk,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            onClick = {
                onSave(startMs!!, endMs!!, source.takeIf { showSource }, translated.takeIf { showTranslated })
                onDismiss()
            }
        ) { Text("Lưu") }
        if (row != null) {
            TextButton(onClick = { onDelete(); onDismiss() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Xoá câu này", color = StudioColors.Danger)
            }
        }
    }
}
