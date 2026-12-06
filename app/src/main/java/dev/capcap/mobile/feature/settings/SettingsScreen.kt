package dev.capcap.mobile.feature.settings

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.capcap.mobile.core.ui.EmptyState
import dev.capcap.mobile.core.ui.ErrorState
import dev.capcap.mobile.core.ui.Skeleton
import dev.capcap.mobile.core.ui.StudioColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, model: SettingsViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }
    val installVoices: () -> Unit = {
        runCatching { context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
            .onFailure { model.installUnavailable() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cài đặt") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại") }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        val form = state.form
        val error = state.error
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (error != null) {
                ErrorState(error, model::load)
            } else if (form == null) {
                repeat(4) { Skeleton(56.dp) }
            } else {
                Text("API key", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Key được mã hoá bằng Android Keystore và chỉ gửi tới đúng nhà cung cấp. Dịch vụ có thể tính phí.",
                    color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall
                )
                SecretField("OpenAI (mỗi dòng một key)", form.openAiKeys) { model.change(form.copy(openAiKeys = it)) }
                SecretField("Gemini (mỗi dòng một key)", form.geminiKeys) { model.change(form.copy(geminiKeys = it)) }
                SecretField("FPT.AI giọng đọc (miễn phí 100.000 ký tự/tháng)", form.fptKeys) {
                    model.change(form.copy(fptKeys = it))
                }
                Text(
                    "Cách lấy key: xem docs.fpt.ai (Text to Speech). Lời thoại được gửi tới FPT.AI để tạo giọng; mỗi câu có thể mất vài giây đến 2 phút.",
                    color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    form.openAiModel, { model.change(form.copy(openAiModel = it)) },
                    Modifier.fillMaxWidth(), label = { Text("Model OpenAI") }, singleLine = true
                )
                OutlinedTextField(
                    form.geminiModel, { model.change(form.copy(geminiModel = it)) },
                    Modifier.fillMaxWidth(), label = { Text("Model Gemini") }, singleLine = true
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(form.allowFallback) {
                        model.change(form.copy(allowFallback = it))
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Dịch dự phòng")
                        Text(
                            "Khi nhà cung cấp chính lỗi, phụ đề được gửi tiếp sang nhà cung cấp còn lại.",
                            color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(form.allowFallback, onCheckedChange = null)
                }

                Text("Giọng Android (offline)", style = MaterialTheme.typography.titleMedium)
                val voices = state.voices
                when {
                    voices == null -> repeat(2) { Skeleton(44.dp) }
                    voices.isEmpty() -> EmptyState(
                        "Chưa có giọng Việt offline", "Tải dữ liệu giọng nói rồi bấm Tải lại.",
                        "Cài giọng", installVoices
                    )
                    else -> voices.forEach { voice ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(form.offlineVoice == voice) {
                                model.change(form.copy(offlineVoice = voice))
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(form.offlineVoice == voice, onClick = null)
                            Text(voice, Modifier.padding(start = 10.dp))
                        }
                    }
                }
                TextButton(onClick = model::loadVoices) { Text("Tải lại danh sách giọng") }
                Button(onClick = model::save, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Lưu cài đặt") }
            }
        }
    }
}

@Composable
private fun SecretField(label: String, value: String, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    Column {
        OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(), label = { Text(label) },
            minLines = if (visible) 2 else 1, maxLines = 5,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
        )
        TextButton(onClick = { visible = !visible }) { Text(if (visible) "Ẩn key" else "Hiện key") }
    }
}
