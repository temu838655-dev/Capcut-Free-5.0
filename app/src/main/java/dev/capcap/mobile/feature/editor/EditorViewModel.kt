package dev.capcap.mobile.feature.editor

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.capcap.mobile.CapcutApp
import dev.capcap.mobile.Engines
import dev.capcap.mobile.core.data.VideoFiles
import dev.capcap.mobile.core.model.Cue
import dev.capcap.mobile.core.model.CueTracks
import dev.capcap.mobile.core.model.PipelinePlan
import dev.capcap.mobile.core.model.Project
import dev.capcap.mobile.core.model.ProjectOptions
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.StepStates
import dev.capcap.mobile.core.model.StepStatus
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.model.Tracks
import dev.capcap.mobile.core.work.RunState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_SUBTITLE_BYTES = 1_500_000
private const val MAX_CUES = 3000

sealed interface EditorUi {
    data object Loading : EditorUi
    data object Missing : EditorUi
    data class Failed(val message: String) : EditorUi
    data class Ready(
        val project: Project,
        val run: RunState,
        val narratorVoice: String,
        val hasOutput: Boolean
    ) : EditorUi
}

class EditorViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val graph = (app as CapcutApp).graph
    private val projectId: Long = checkNotNull(handle.get<Long>("id"))
    private val attempt = MutableStateFlow(0)
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<EditorUi> = attempt.flatMapLatest {
        combine(graph.projects.observe(projectId), graph.pipeline.observe(projectId)) { project, run ->
            if (project == null) {
                EditorUi.Missing
            } else {
                // A step left RUNNING with no live work was interrupted.
                val shown = if (run.active) project else project.copy(states = project.states.settleInterrupted())
                EditorUi.Ready(
                    shown, run,
                    runCatching { Engines.narratorVoice(project.voiceProfiles) }.getOrDefault("onyx:north"),
                    shown.states.of(Step.EXPORT) == StepStatus.DONE && graph.projects.outputFile(projectId).isFile
                )
            }
        }.flowOn(Dispatchers.IO).catch { emit(EditorUi.Failed(it.message ?: "Không mở được dự án")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EditorUi.Loading)

    fun reload() {
        attempt.value++
    }

    fun runAll() = reporting {
        val project = current()
        val pending = PipelinePlan.stepsToRun(project.states.settleInterrupted(), project.options, Step.EXPORT)
        graph.projects.update(projectId) {
            it.copy(states = if (pending.isEmpty()) it.states.invalidateFrom(Step.EXPORT) else it.states, error = "")
        }
        graph.pipeline.start(projectId, Step.EXPORT)
    }

    fun runStep(step: Step) = reporting {
        graph.projects.update(projectId) {
            val states = if (step == Step.PREPARE) it.states.with(step, StepStatus.PENDING) else it.states.invalidateFrom(step)
            it.copy(states = states, error = "")
        }
        graph.pipeline.start(projectId, step)
    }

    fun retry() = reporting {
        val failed = Step.entries.firstOrNull { current().states.of(it) == StepStatus.FAILED } ?: Step.EXPORT
        graph.projects.update(projectId) { it.copy(error = "") }
        graph.pipeline.start(projectId, failed)
    }

    fun cancel() {
        graph.pipeline.cancel(projectId)
    }

    fun setOptions(options: ProjectOptions) = reporting {
        graph.projects.update(projectId) {
            val affected = it.options.firstAffectedStep(options)
            it.copy(
                options = options,
                states = if (affected == null) it.states else it.states.invalidateFrom(affected),
                error = ""
            )
        }
    }

    fun setNarratorVoice(voice: String) = reporting {
        graph.projects.update(projectId) {
            it.copy(
                voiceProfiles = Engines.withNarratorVoice(it.voiceProfiles, voice),
                states = it.states.invalidateFrom(Step.VOICE), error = ""
            )
        }
    }

    fun editCue(index: Int, startMs: Long, endMs: Long, source: String?, translated: String?) = changeTracks {
        CueTracks.edit(it.source, it.translated, index, startMs, endMs, source, translated)
    }

    fun deleteCue(index: Int) = changeTracks { CueTracks.delete(it.source, it.translated, index) }

    fun addCue(startMs: Long, endMs: Long, text: String) = changeTracks {
        CueTracks.add(it.source, it.translated, startMs, endMs, text)
    }

    fun importSubtitle(uri: Uri, asTranslation: Boolean) = reporting {
        val cues = readCues(uri)
        graph.projects.update(projectId) {
            if (asTranslation) {
                it.copy(
                    translated = cues, error = "",
                    states = it.states.invalidateFrom(Step.TRANSLATE)
                        .with(Step.TRANSCRIBE, StepStatus.DONE).with(Step.TRANSLATE, StepStatus.DONE)
                )
            } else {
                it.copy(
                    source = cues, translated = emptyList(), error = "",
                    states = it.states.invalidateFrom(Step.TRANSCRIBE).with(Step.TRANSCRIBE, StepStatus.DONE)
                )
            }
        }
        messageChannel.send("Đã nhập ${cues.size} câu")
    }

    fun exportSubtitle(uri: Uri, vtt: Boolean) = reporting {
        val cues = current().activeCues
        val text = if (vtt) SubtitleFormat.vtt(cues) else SubtitleFormat.srt(cues)
        write(uri) { it.write(text.toByteArray()) }
        messageChannel.send("Đã lưu phụ đề")
    }

    fun saveVideo(uri: Uri) = reporting {
        val output: File = graph.projects.outputFile(projectId)
        if (!output.isFile) throw IOException("Chưa có video đã xuất")
        write(uri) { target -> output.inputStream().use { it.copyTo(target) } }
        messageChannel.send("Đã lưu video")
    }

    fun replaceVideo(uri: Uri) = reporting {
        VideoFiles.keep(getApplication(), uri)
        graph.projects.update(projectId) {
            var states = StepStates()
            if (it.source.isNotEmpty() || it.translated.isNotEmpty()) states = states.with(Step.TRANSCRIBE, StepStatus.DONE)
            if (it.translated.isNotEmpty()) states = states.with(Step.TRANSLATE, StepStatus.DONE)
            it.copy(videoUri = uri.toString(), durationMs = 0, states = states, error = "")
        }
    }

    /** Hands the project to the previous screen, which keeps the tools not yet rebuilt. */
    fun openAdvancedTools(launch: () -> Unit) = reporting {
        val project = current()
        val draft = SubtitleFormat.srt(project.activeCues)
        preferences("MainActivity").edit()
            .putString("draft", draft).putString("video", project.videoUri)
            .putString("voiceProfiles", project.voiceProfiles)
            .putFloat("voiceSpeed", project.options.voiceSpeed).apply()
        preferences("studio").edit()
            .putLong("handoffProject", projectId).putString("handoffDraft", draft)
            .putString("handoffProfiles", project.voiceProfiles).apply()
        launch()
    }

    fun returnFromAdvancedTools() = reporting {
        val handoff = preferences("studio")
        if (handoff.getLong("handoffProject", 0) != projectId) return@reporting
        val legacy = preferences("MainActivity")
        val draft = legacy.getString("draft", "").orEmpty()
        val profiles = legacy.getString("voiceProfiles", "").orEmpty()
        val draftChanged = draft != handoff.getString("handoffDraft", "")
        val profilesChanged = profiles != handoff.getString("handoffProfiles", "")
        handoff.edit().remove("handoffProject").remove("handoffDraft").remove("handoffProfiles").apply()
        if (!draftChanged && !profilesChanged) return@reporting
        val cues = if (draftChanged) parse(draft) else null
        graph.projects.update(projectId) {
            var result = it.copy(states = it.states.invalidateFrom(Step.VOICE), error = "")
            if (cues != null) {
                result = if (it.translated.isNotEmpty()) result.copy(translated = cues) else result.copy(source = cues)
                if (cues.isNotEmpty()) result = result.copy(states = result.states.with(Step.TRANSCRIBE, StepStatus.DONE))
            }
            if (profilesChanged) result = result.copy(voiceProfiles = profiles)
            result
        }
    }

    private fun changeTracks(change: (Project) -> Tracks) = reporting {
        graph.projects.update(projectId) {
            val tracks = change(it)
            var states = it.states.invalidateFrom(Step.VOICE)
            states = if (tracks.source.isEmpty() && tracks.translated.isEmpty()) {
                states.invalidateFrom(Step.TRANSCRIBE)
            } else {
                states.with(Step.TRANSCRIBE, StepStatus.DONE)
            }
            it.copy(source = tracks.source, translated = tracks.translated, states = states, error = "")
        }
    }

    private suspend fun readCues(uri: Uri): List<Cue> = withContext(Dispatchers.IO) {
        val bytes = ByteArrayOutputStream()
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw IOException("Không mở được tệp")
        input.use {
            val buffer = ByteArray(8192)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                if (bytes.size() + count > MAX_SUBTITLE_BYTES) throw IOException("Tệp phụ đề quá lớn")
                bytes.write(buffer, 0, count)
            }
        }
        val cues = parse(String(bytes.toByteArray(), Charsets.UTF_8))
        if (cues.isEmpty()) throw IOException("Tệp không có câu phụ đề nào")
        if (cues.size > MAX_CUES) throw IOException("Tối đa $MAX_CUES câu")
        cues
    }

    private suspend fun write(uri: Uri, block: (java.io.OutputStream) -> Unit) = withContext(Dispatchers.IO) {
        val output = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Không mở được tệp đích")
        output.use(block)
    }

    private fun parse(raw: String) = Engines.parse(raw).map { Cue(it.startMs, it.endMs, it.text) }

    private suspend fun current(): Project =
        graph.projects.get(projectId) ?: throw IOException("Dự án không còn tồn tại")

    private fun preferences(name: String) =
        getApplication<Application>().getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun reporting(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messageChannel.send(e.message ?: e.javaClass.simpleName)
            }
        }
    }
}
