package dev.capcap.mobile.feature.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.capcap.mobile.CapcutApp
import dev.capcap.mobile.core.data.AppSettings
import dev.capcap.mobile.engine.OfflineVoices
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class SettingsUi(
    val form: AppSettings? = null,
    val error: String? = null,
    /** Null while the installed voices are being listed. */
    val voices: List<String>? = null
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = (app as CapcutApp).graph.settings
    private val mutable = MutableStateFlow(SettingsUi())
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val state = mutable.asStateFlow()
    val messages = messageChannel.receiveAsFlow()

    init {
        load()
        loadVoices()
    }

    fun load() {
        viewModelScope.launch {
            try {
                mutable.value = mutable.value.copy(form = store.current(), error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(error = "Không đọc được cài đặt: ${e.message}")
            }
        }
    }

    fun loadVoices() {
        viewModelScope.launch {
            mutable.value = mutable.value.copy(voices = null)
            val voices = OfflineVoices.list(getApplication())
            mutable.value = mutable.value.copy(voices = voices)
        }
    }

    fun installUnavailable() {
        messageChannel.trySend("Máy không mở được màn hình cài giọng. Hãy vào cài đặt đọc văn bản của Android.")
    }

    fun change(form: AppSettings) {
        mutable.value = mutable.value.copy(form = form)
    }

    fun save() {
        val form = mutable.value.form ?: return
        val modelName = Regex("[A-Za-z0-9._-]{1,100}")
        viewModelScope.launch {
            if (!modelName.matches(form.openAiModel.trim()) || !modelName.matches(form.geminiModel.trim())) {
                messageChannel.send("Tên model không hợp lệ")
                return@launch
            }
            try {
                store.save(form)
                messageChannel.send("Đã lưu cài đặt")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messageChannel.send("Không lưu được: ${e.message}")
            }
        }
    }
}
