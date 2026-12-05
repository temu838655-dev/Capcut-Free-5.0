package dev.capcap.mobile.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CueTracksTest {
    private val source = listOf(Cue(0, 1000, "hello"), Cue(2000, 3000, "bye"))
    private val translated = listOf(Cue(0, 1000, "chào"), Cue(2000, 3000, "tạm biệt"))

    @Test fun formatsAndParsesTimestamps() {
        assertEquals("01:02:03,004", SubtitleFormat.time(3_723_004))
        assertEquals(3_723_004L, SubtitleFormat.parseTime("01:02:03,004"))
        assertEquals(63_500L, SubtitleFormat.parseTime("01:03.5"))
        assertNull(SubtitleFormat.parseTime("00:99:00,000"))
        assertNull(SubtitleFormat.parseTime("abc"))
    }

    @Test fun writesSrtAndVtt() {
        val cues = listOf(Cue(0, 1500, "a"))
        assertEquals("1\n00:00:00,000 --> 00:00:01,500\na\n\n", SubtitleFormat.srt(cues))
        assertEquals("WEBVTT\n\n00:00:00.000 --> 00:00:01.500\na\n\n", SubtitleFormat.vtt(cues))
        assertEquals("", SubtitleFormat.srt(emptyList()))
    }

    @Test fun pairsAlignedTracks() {
        val rows = CueTracks.rows(source, translated)
        assertEquals(2, rows.size)
        assertEquals("hello", rows[0].source)
        assertEquals("chào", rows[0].translated)
    }

    @Test fun showsOnlyTranslationWhenTimingsDiffer() {
        val rows = CueTracks.rows(source, listOf(Cue(5, 900, "khác")))
        assertEquals(1, rows.size)
        assertNull(rows[0].source)
        assertEquals("khác", rows[0].translated)
    }

    @Test fun editMovesBothTracksAndKeepsOrder() {
        val result = CueTracks.edit(source, translated, 0, 4000, 5000, "hi", "xin chào")
        assertEquals(listOf("bye", "hi"), result.source.map { it.text })
        assertEquals(listOf("tạm biệt", "xin chào"), result.translated.map { it.text })
        assertEquals(4000, result.translated[1].startMs)
    }

    @Test fun editRejectsBadTimingAndBlankText() {
        assertThrows(IllegalArgumentException::class.java) { CueTracks.edit(source, translated, 0, 10, 10, "a", "b") }
        assertThrows(IllegalArgumentException::class.java) { CueTracks.edit(source, translated, 0, 0, 10, "a", "  ") }
    }

    @Test fun editRemovesBlankLinesThatWouldSplitSrtBlocks() {
        val result = CueTracks.edit(source, emptyList(), 0, 0, 1000, "a\n\n \nb", null)
        assertEquals("a\nb", result.source[0].text)
        assertEquals(emptyList<Cue>(), result.translated)
    }

    @Test fun deleteRemovesAlignedPair() {
        val result = CueTracks.delete(source, translated, 1)
        assertEquals(listOf("hello"), result.source.map { it.text })
        assertEquals(listOf("chào"), result.translated.map { it.text })
    }

    @Test fun deleteOnUnalignedTracksOnlyTouchesTranslation() {
        val other = listOf(Cue(5, 900, "x"), Cue(1000, 1100, "y"), Cue(1200, 1300, "z"))
        val result = CueTracks.delete(source, other, 0)
        assertEquals(source, result.source)
        assertEquals(listOf("y", "z"), result.translated.map { it.text })
    }

    @Test fun addInsertsIntoEveryExistingTrackInOrder() {
        val result = CueTracks.add(source, translated, 1200, 1800, "mới")
        assertEquals(listOf("hello", "mới", "bye"), result.source.map { it.text })
        assertEquals(listOf("chào", "mới", "tạm biệt"), result.translated.map { it.text })
    }

    @Test fun joinsOverlappingCuesAtAPosition() {
        val cues = listOf(Cue(0, 2000, "a"), Cue(1000, 3000, "b"))
        assertEquals("a\nb", CueTracks.textAt(cues, 1500))
        assertEquals("b", CueTracks.textAt(cues, 2000))
        assertEquals("", CueTracks.textAt(cues, 3000))
    }
}
