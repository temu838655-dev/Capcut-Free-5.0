package dev.capcap.mobile.feature.projects

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.capcap.mobile.CapcutApp
import dev.capcap.mobile.core.data.VideoFiles
import dev.capcap.mobile.core.model.ProjectOptions
import dev.capcap.mobile.core.model.ProjectSummary
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProjectsUi {
    data object Loading : ProjectsUi
    data class Ready(val projects: List<ProjectSummary>) : ProjectsUi
    data class Failed(val message: String) : ProjectsUi
}

class ProjectsViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as CapcutApp).graph
    private val attempt = MutableStateFlow(0)
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    private val openChannel = Channel<Long>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()
    val openProject = openChannel.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ProjectsUi> = attempt.flatMapLatest {
        flow<ProjectsUi> {
            graph.projects.importLegacy()
            emitAll(graph.projects.observeSummaries().map { ProjectsUi.Ready(it) })
        }.catch { emit(ProjectsUi.Failed(it.message ?: "Không đọc được danh sách dự án")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProjectsUi.Loading)

    fun retry() {
        attempt.value++
    }

    fun create(uri: Uri) = reporting("Không tạo được dự án") {
        val name = VideoFiles.keep(getApplication(), uri)
        val config = graph.settings.current()
        val options = ProjectOptions.forKeys(
            config.openAiKeys.isNotBlank(), config.geminiKeys.isNotBlank(), config.fptKeys.isNotBlank()
        )
        openChannel.send(graph.projects.create(name, uri.toString(), options))
    }

    fun rename(id: Long, name: String) = reporting("Không đổi được tên") {
        graph.projects.update(id) { it.copy(name = name) }
    }

    fun delete(id: Long) = reporting("Không xoá được dự án") {
        graph.pipeline.cancel(id)
        graph.projects.delete(id)
    }

    private fun reporting(failure: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messageChannel.send("$failure: ${e.message}")
            }
        }
    }
}
