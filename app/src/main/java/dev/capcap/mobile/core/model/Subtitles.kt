package dev.capcap.mobile.core.model

import java.util.Locale

data class Cue(val startMs: Long, val endMs: Long, val text: String)

data class CueRow(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val source: String?,
    val translated: String?
)

data class Tracks(val source: List<Cue>, val translated: List<Cue>)

object SubtitleFormat {
    private const val MAX_CLOCK_MS = 359_999_999L
    private val timePattern = Regex("(?:(\\d{1,4}):)?([0-5]?\\d):([0-5]\\d)(?:[,.](\\d{1,3}))?")

    fun time(ms: Long): String = String.format(
        Locale.ROOT, "%02d:%02d:%02d,%03d",
        ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000
    )

    /** Short clock for the player: m:ss, or h:mm:ss from one hour; capped at 99:59:59. */
    fun clock(ms: Long): String {
        val seconds = ms.coerceIn(0L, MAX_CLOCK_MS) / 1000
        val hours = seconds / 3600
        val minutes = seconds / 60 % 60
        val rest = seconds % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, rest)
        } else {
            String.format(Locale.ROOT, "%d:%02d", minutes, rest)
        }
    }

    /** "position / total"; the total is unknown (shown as --:--) until the video reports a duration. */
    fun clockPair(positionMs: Long, totalMs: Long): String =
        if (totalMs <= 0) "${clock(positionMs)} / --:--" else "${clock(positionMs.coerceAtMost(totalMs))} / ${clock(totalMs)}"

    fun parseTime(text: String): Long? {
        val match = timePattern.matchEntire(text.trim()) ?: return null
        val (hours, minutes, seconds, fraction) = match.destructured
        val millis = if (fraction.isEmpty()) 0L else fraction.padEnd(3, '0').toLong()
        return ((hours.ifEmpty { "0" }.toLong() * 60 + minutes.toLong()) * 60 + seconds.toLong()) * 1000 + millis
    }

    fun srt(cues: List<Cue>): String = buildString {
        cues.forEachIndexed { index, cue ->
            append(index + 1).append('\n')
            append(time(cue.startMs)).append(" --> ").append(time(cue.endMs)).append('\n')
            append(cue.text).append("\n\n")
        }
    }

    fun vtt(cues: List<Cue>): String = buildString {
        append("WEBVTT\n\n")
        cues.forEach { cue ->
            append(time(cue.startMs).replace(',', '.')).append(" --> ")
            append(time(cue.endMs).replace(',', '.')).append('\n')
            append(cue.text).append("\n\n")
        }
    }
}

object CueTracks {
    fun aligned(source: List<Cue>, translated: List<Cue>): Boolean =
        source.size == translated.size &&
            source.indices.all { source[it].startMs == translated[it].startMs && source[it].endMs == translated[it].endMs }

    fun rows(source: List<Cue>, translated: List<Cue>): List<CueRow> {
        if (translated.isEmpty()) {
            return source.mapIndexed { i, c -> CueRow(i, c.startMs, c.endMs, c.text, null) }
        }
        val paired = aligned(source, translated)
        return translated.mapIndexed { i, c ->
            CueRow(i, c.startMs, c.endMs, if (paired) source[i].text else null, c.text)
        }
    }

    /** [index] refers to the row index returned by [rows]. A null text keeps the current one. */
    fun edit(
        source: List<Cue>,
        translated: List<Cue>,
        index: Int,
        startMs: Long,
        endMs: Long,
        sourceText: String?,
        translatedText: String?
    ): Tracks {
        requireTiming(startMs, endMs)
        val paired = translated.isNotEmpty() && aligned(source, translated)
        fun change(cues: List<Cue>, text: String?): List<Cue> = cues
            .mapIndexed { i, c -> if (i == index) Cue(startMs, endMs, text?.let(::clean) ?: c.text) else c }
            .sortedBy { it.startMs }
        return when {
            translated.isEmpty() -> Tracks(change(source, sourceText), translated)
            paired -> Tracks(change(source, sourceText), change(translated, translatedText))
            else -> Tracks(source, change(translated, translatedText))
        }
    }

    fun delete(source: List<Cue>, translated: List<Cue>, index: Int): Tracks {
        fun drop(cues: List<Cue>) = cues.filterIndexed { i, _ -> i != index }
        return when {
            translated.isEmpty() -> Tracks(drop(source), translated)
            aligned(source, translated) -> Tracks(drop(source), drop(translated))
            else -> Tracks(source, drop(translated))
        }
    }

    fun add(source: List<Cue>, translated: List<Cue>, startMs: Long, endMs: Long, text: String): Tracks {
        requireTiming(startMs, endMs)
        val cue = Cue(startMs, endMs, clean(text))
        fun insert(cues: List<Cue>) = (cues + cue).sortedBy { it.startMs }
        return when {
            translated.isEmpty() -> Tracks(insert(source), translated)
            aligned(source, translated) -> Tracks(insert(source), insert(translated))
            else -> Tracks(source, insert(translated))
        }
    }

    fun textAt(cues: List<Cue>, positionMs: Long): String =
        cues.filter { positionMs >= it.startMs && positionMs < it.endMs }.joinToString("\n") { it.text }

    private fun requireTiming(startMs: Long, endMs: Long) =
        require(startMs >= 0 && endMs > startMs) { "Thời gian kết thúc phải sau thời gian bắt đầu" }

    private fun clean(text: String): String {
        val result = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        require(result.isNotEmpty()) { "Nội dung phụ đề không được để trống" }
        return result
    }
}
