package dev.capcap.mobile.core.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import dev.capcap.mobile.Engines
import dev.capcap.mobile.core.model.Cue
import dev.capcap.mobile.core.model.Project
import dev.capcap.mobile.core.model.ProjectOptions
import dev.capcap.mobile.core.model.ProjectSummary
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.StepStates
import dev.capcap.mobile.core.model.StepStatus
import dev.capcap.mobile.core.model.SubtitleFormat
import dev.capcap.mobile.core.model.TranslatorKind
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Single write path for projects: metadata in Room, subtitle tracks in per-project files. */
class ProjectRepository(private val context: Context, private val dao: ProjectDao) {
    private val mutex = Mutex()

    fun observeSummaries(): Flow<List<ProjectSummary>> = dao.observeAll().map { rows ->
        rows.map {
            ProjectSummary(
                it.id, it.name, it.videoUri, it.durationMs, it.cueCount,
                ProjectOptions.decode(it.options), StepStates.decode(it.steps), it.updatedAt
            )
        }
    }.flowOn(Dispatchers.IO)

    fun observe(id: Long): Flow<Project?> = dao.observe(id).map { it?.let(::load) }.flowOn(Dispatchers.IO)

    suspend fun get(id: Long): Project? = withContext(Dispatchers.IO) { dao.get(id)?.let(::load) }

    fun directory(id: Long): File = File(context.filesDir, "projects/$id").apply { mkdirs() }

    fun voiceFile(id: Long): File = File(directory(id), "voice.wav")

    fun outputFile(id: Long): File = File(directory(id), "output.mp4")

    suspend fun create(
        name: String,
        videoUri: String,
        options: ProjectOptions = ProjectOptions(),
        source: List<Cue> = emptyList(),
        voiceProfiles: String = ""
    ): Long = withContext(Dispatchers.IO) {
        mutex.withLock {
            val states = if (source.isEmpty()) StepStates() else StepStates().with(Step.TRANSCRIBE, StepStatus.DONE)
            val id = dao.insert(
                ProjectEntity(
                    name = cleanName(name), videoUri = videoUri, durationMs = 0, options = options.encode(),
                    steps = states.encode(), error = "", voiceProfiles = voiceProfiles,
                    cueCount = source.size, updatedAt = System.currentTimeMillis()
                )
            )
            writeTrack(id, SOURCE, source)
            id
        }
    }

    suspend fun update(id: Long, transform: (Project) -> Project) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val row = dao.get(id) ?: return@withLock
            val before = load(row)
            val after = transform(before)
            if (after == before) return@withLock
            if (after.source != before.source) writeTrack(id, SOURCE, after.source)
            if (after.translated != before.translated) writeTrack(id, TRANSLATED, after.translated)
            dao.update(
                row.copy(
                    name = cleanName(after.name), videoUri = after.videoUri, durationMs = after.durationMs,
                    options = after.options.encode(), steps = after.states.encode(), error = after.error,
                    voiceProfiles = after.voiceProfiles, cueCount = after.activeCues.size,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val row = dao.get(id) ?: return@withLock
            dao.delete(id)
            directory(id).deleteRecursively()
            if (row.videoUri.startsWith("content:") && dao.countByVideo(row.videoUri) == 0) {
                try {
                    context.contentResolver.releasePersistableUriPermission(
                        Uri.parse(row.videoUri), Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: SecurityException) {
                    Log.i(TAG, "No persisted permission to release", e)
                }
            }
        }
    }

    /** Copies projects saved by the previous screen into the new library. Old data is left untouched. */
    suspend fun importLegacy() = withContext(Dispatchers.IO) {
        val state = context.getSharedPreferences("studio", Context.MODE_PRIVATE)
        val imported = state.getStringSet("imported", emptySet()).orEmpty().toMutableSet()
        val named = context.getSharedPreferences("projects", Context.MODE_PRIVATE).all
        for ((name, value) in named) {
            try {
                val json = JSONObject(value as String)
                val key = "$name|${json.optLong("updatedAt", 0)}"
                if (key in imported) continue
                importOne(name, json.optString("srt"), json.optString("video"), json.optString("voiceProfiles"))
                imported += key
            } catch (e: Exception) {
                Log.w(TAG, "Could not import a saved project", e)
            }
        }
        if (!state.getBoolean("draftImported", false)) {
            val legacy = context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
            val draft = legacy.getString("draft", "").orEmpty()
            val alreadySaved = named.values.any { runCatching { JSONObject(it as String).optString("srt") }.getOrNull() == draft }
            if (draft.isNotBlank() && !alreadySaved) {
                try {
                    importOne(
                        "Bản nháp cũ", draft, legacy.getString("video", "").orEmpty(),
                        legacy.getString("voiceProfiles", "").orEmpty()
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Could not import the old draft", e)
                }
            }
        }
        state.edit().putStringSet("imported", imported).putBoolean("draftImported", true).apply()
    }

    private suspend fun importOne(name: String, srt: String, video: String, profiles: String) {
        val cues = Engines.parse(srt).map { Cue(it.startMs, it.endMs, it.text) }
        // Unknown whether old subtitles are already translated, so never spend API credit on a guess.
        create(name, video, ProjectOptions(translator = TranslatorKind.NONE), cues, profiles)
    }

    private fun load(row: ProjectEntity) = Project(
        row.id, row.name, row.videoUri, row.durationMs, ProjectOptions.decode(row.options),
        StepStates.decode(row.steps), row.error, row.voiceProfiles,
        readTrack(row.id, SOURCE), readTrack(row.id, TRANSLATED), row.updatedAt
    )

    private fun readTrack(id: Long, name: String): List<Cue> {
        val file = File(directory(id), name)
        if (!file.isFile) return emptyList()
        return try {
            Engines.parse(file.readText()).map { Cue(it.startMs, it.endMs, it.text) }
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Damaged subtitle file $name", e)
            emptyList()
        } catch (e: IOException) {
            Log.w(TAG, "Unreadable subtitle file $name", e)
            emptyList()
        }
    }

    private fun writeTrack(id: Long, name: String, cues: List<Cue>) {
        val target = File(directory(id), name)
        if (cues.isEmpty()) {
            target.delete()
            return
        }
        val temp = File(directory(id), "$name.tmp")
        temp.writeText(SubtitleFormat.srt(cues))
        if (!temp.renameTo(target)) throw IOException("Không lưu được phụ đề")
    }

    private fun cleanName(name: String) = name.trim().take(100).ifEmpty { "Dự án mới" }

    private companion object {
        const val TAG = "ProjectRepository"
        const val SOURCE = "source.srt"
        const val TRANSLATED = "translated.srt"
    }
}
