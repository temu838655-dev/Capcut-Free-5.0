package dev.capcap.mobile.engine

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import dev.capcap.mobile.Engines
import dev.capcap.mobile.HeadlessMix
import dev.capcap.mobile.core.data.ProjectRepository
import dev.capcap.mobile.core.data.SettingsStore
import dev.capcap.mobile.core.model.Cue
import dev.capcap.mobile.core.model.Project
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.model.Transcriber
import dev.capcap.mobile.core.model.TranslatorKind
import dev.capcap.mobile.core.model.VoiceMode
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

val CAPTION_COLORS = listOf(0xFFFFFFFF.toInt(), 0xFFFFFF00.toInt(), 0xFF80FFFF.toInt())

/** Runs one pipeline step and stores its result. */
class StepRunner(
    private val context: Context,
    private val projects: ProjectRepository,
    private val settings: SettingsStore
) {
    suspend fun run(step: Step, projectId: Long, progress: (Int?) -> Unit) {
        val project = projects.get(projectId) ?: throw IOException("Dự án không còn tồn tại")
        when (step) {
            Step.PREPARE -> prepare(project)
            Step.TRANSCRIBE -> transcribe(project, progress)
            Step.TRANSLATE -> translate(project, progress)
            Step.VOICE -> voice(project, progress)
            Step.EXPORT -> export(project, progress)
        }
    }

    private suspend fun prepare(project: Project) {
        val duration = runInterruptible(Dispatchers.IO) {
            val uri = videoUri(project)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val value = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                if (value == null || value <= 0) throw IOException("Không đọc được thời lượng video")
                if (project.options.transcriber != Transcriber.OCR && project.source.isEmpty() && !hasAac(uri)) {
                    throw IOException("Video không có âm thanh AAC. Hãy đổi sang OCR hoặc nhập phụ đề.")
                }
                value
            } catch (e: RuntimeException) {
                throw IOException("Không mở được video. Hãy chọn lại video.", e)
            } finally {
                retriever.release()
            }
        }
        projects.update(project.id) { it.copy(durationMs = duration) }
    }

    private suspend fun transcribe(project: Project, progress: (Int?) -> Unit) {
        val uri = videoUri(project)
        val options = project.options
        val raw = if (options.transcriber == Transcriber.GEMINI) {
            val config = settings.current()
            if (config.geminiKeys.isBlank()) {
                throw IOException("Chưa có API key Gemini. Lấy key miễn phí trong Google AI Studio rồi dán vào Cài đặt, hoặc đổi nguồn chép lời.")
            }
            progress(0)
            runInterruptible(Dispatchers.IO) {
                Engines.transcribeGemini(context, uri, config.geminiKeys, config.geminiModel) { progress(it) }
            }
        } else if (options.transcriber == Transcriber.WHISPER) {
            val key = settings.current().firstOpenAiKey
            if (key.isEmpty()) {
                throw IOException("Chưa có API key OpenAI cho Whisper. Hãy thêm key trong Cài đặt hoặc đổi nguồn chép lời sang OCR.")
            }
            progress(null)
            runInterruptible(Dispatchers.IO) { Engines.transcribeVideo(context, uri, key) }
        } else {
            runInterruptible(Dispatchers.IO) {
                Engines.ocrVideo(context, uri, options.ocrLanguage, options.ocrRegion) { progress(it) }
            }
        }
        val cues = parse(raw)
        if (cues.isEmpty()) throw IOException("Không tìm thấy lời thoại")
        projects.update(project.id) { it.copy(source = cues, translated = emptyList()) }
    }

    private suspend fun translate(project: Project, progress: (Int?) -> Unit) {
        if (project.source.isEmpty()) throw IOException("Chưa có phụ đề gốc để dịch")
        val translated = if (project.options.translator == TranslatorKind.DEVICE) {
            translateOnDevice(project.source, project.options.sourceLanguage, progress)
        } else {
            translateOnline(project, progress)
        }
        projects.update(project.id) { it.copy(translated = translated) }
    }

    private suspend fun translateOnline(project: Project, progress: (Int?) -> Unit): List<Cue> {
        val config = settings.current()
        val gemini = project.options.translator == TranslatorKind.GEMINI
        val keys = if (gemini) config.geminiKeys else config.openAiKeys
        if (keys.isBlank()) {
            val other = if (gemini) config.openAiKeys else config.geminiKeys
            val name = if (gemini) "Gemini" else "OpenAI"
            val alternative = if (gemini) "OpenAI" else "Gemini"
            throw IOException(
                "Chưa có API key $name trong Cài đặt." +
                    if (other.isNotBlank()) " Bạn đang có key $alternative: hãy đổi mục \"Dịch bằng\" sang $alternative." else ""
            )
        }
        val fallbackKeys = if (!config.allowFallback) "" else if (gemini) config.openAiKeys else config.geminiKeys
        progress(null)
        return try {
            val result = runInterruptible(Dispatchers.IO) {
                Engines.translate(
                    keys, SubtitleFormat.srt(project.source), gemini,
                    if (gemini) config.geminiModel else config.openAiModel,
                    fallbackKeys, if (gemini) config.openAiModel else config.geminiModel
                )
            }
            parse(result)
        } catch (e: Engines.PartialTranslation) {
            // Keep what was translated; the step still reports failure so it can be retried.
            val partial = parse(e.partialSrt)
            projects.update(project.id) { it.copy(translated = partial) }
            throw e
        }
    }

    private suspend fun translateOnDevice(cues: List<Cue>, language: String, progress: (Int?) -> Unit): List<Cue> =
        runInterruptible(Dispatchers.IO) {
            val source = TranslateLanguage.fromLanguageTag(language) ?: throw IOException("Ngôn ngữ nguồn không hỗ trợ")
            val client = Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(source)
                    .setTargetLanguage(TranslateLanguage.VIETNAMESE).build()
            )
            try {
                progress(null)
                Tasks.await(client.downloadModelIfNeeded(), 5, TimeUnit.MINUTES)
                cues.mapIndexed { index, cue ->
                    progress(index * 100 / cues.size)
                    val text = Tasks.await(client.translate(cue.text), 60, TimeUnit.SECONDS).trim()
                    cue.copy(text = text.ifEmpty { cue.text })
                }
            } finally {
                client.close()
            }
        }

    private suspend fun voice(project: Project, progress: (Int?) -> Unit) {
        val cues = project.activeCues
        if (cues.isEmpty()) throw IOException("Chưa có phụ đề để lồng tiếng")
        val config = settings.current()
        var key: String? = null
        var fpt: String? = null
        var offline = ""
        if (project.options.voice == VoiceMode.OPENAI) {
            key = config.firstOpenAiKey.ifEmpty {
                throw IOException("Chưa có API key OpenAI cho giọng AI. Hãy thêm key trong Cài đặt hoặc đổi sang \"Giọng Android\" (miễn phí).")
            }
        } else if (project.options.voice == VoiceMode.FPT) {
            fpt = config.firstFptKey.ifEmpty {
                throw IOException("Chưa có API key FPT.AI. Hãy thêm key trong Cài đặt hoặc đổi sang \"Giọng Android\" (miễn phí).")
            }
        } else {
            offline = config.offlineVoice.ifEmpty { OfflineVoices.list(context).firstOrNull().orEmpty() }
            if (offline.isEmpty()) throw IOException("Máy chưa có giọng Việt offline. Hãy tải trong cài đặt đọc văn bản của Android.")
        }
        val target = projects.voiceFile(project.id)
        val temp = File(target.parentFile, "voice.tmp.wav")
        try {
            runInterruptible(Dispatchers.IO) {
                Engines.renderVoice(
                    context, temp, SubtitleFormat.srt(cues), project.voiceProfiles, key, offline, fpt,
                    project.options.voiceSpeed.toDouble(), project.durationMs
                ) { progress(it) }
            }
            if (!temp.renameTo(target)) throw IOException("Không lưu được giọng đọc")
        } finally {
            temp.delete()
        }
    }

    private suspend fun export(project: Project, progress: (Int?) -> Unit) {
        val options = project.options
        val voice = if (options.voice == VoiceMode.NONE) null else projects.voiceFile(project.id)
        if (voice != null && !voice.isFile) throw IOException("Chưa có giọng đọc. Hãy chạy lại bước Lồng tiếng.")
        val cues = project.activeCues
        val srt = SubtitleFormat.srt(cues)
        val target = projects.outputFile(project.id)
        val temp = File(target.parentFile, "output.tmp.mp4")
        temp.delete()
        val request = HeadlessMix.Request().also {
            it.video = videoUri(project)
            it.voice = voice
            it.output = temp
            it.captions = if (options.burnSubtitles && cues.isNotEmpty()) srt else null
            it.duckCues = if (options.duck && voice != null) srt else null
            it.originalGain = if (voice == null) 1f else options.originalVolume / 100f
            it.voiceGain = options.voiceVolume / 100f
            it.height = options.height
            it.captionSize = options.captionSize
            it.captionColor = CAPTION_COLORS[options.captionColor]
            it.captionPosition = options.captionPosition
            it.captionBackground = options.captionBackground
        }
        try {
            mix(request, progress)
            if (!temp.renameTo(target)) throw IOException("Không lưu được video xuất")
        } finally {
            temp.delete()
        }
    }

    private suspend fun mix(request: HeadlessMix.Request, progress: (Int?) -> Unit) = withContext(Dispatchers.Main) {
        val done = CompletableDeferred<Unit>()
        val job = HeadlessMix.start(context, request, object : HeadlessMix.Listener {
            override fun onDone() {
                done.complete(Unit)
            }

            override fun onFailed(message: String) {
                done.completeExceptionally(IOException(message))
            }
        })
        try {
            while (!done.isCompleted) {
                progress(job.progress().takeIf { it >= 0 })
                withTimeoutOrNull(500) { done.join() }
            }
            done.await()
        } finally {
            if (!done.isCompleted) job.cancel()
        }
    }

    private fun videoUri(project: Project): Uri =
        if (project.videoUri.isEmpty()) throw IOException("Dự án chưa có video. Hãy chọn video.")
        else Uri.parse(project.videoUri)

    private fun hasAac(uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).any {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm"
            }
        } finally {
            extractor.release()
        }
    }

    private fun parse(raw: String): List<Cue> = Engines.parse(raw).map { Cue(it.startMs, it.endMs, it.text) }
}
