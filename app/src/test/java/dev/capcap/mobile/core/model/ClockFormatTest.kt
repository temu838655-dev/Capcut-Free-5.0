package dev.capcap.mobile.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ClockFormatTest {
    @Test fun underAnHourShowsMinutesAndSeconds() {
        assertEquals("0:00", SubtitleFormat.clock(0))
        assertEquals("0:03", SubtitleFormat.clock(3_999))
        assertEquals("12:05", SubtitleFormat.clock(12 * 60_000L + 5_000L))
    }

    @Test fun anHourOrMoreAddsTheHour() {
        assertEquals("1:00:00", SubtitleFormat.clock(3_600_000))
        assertEquals("2:03:09", SubtitleFormat.clock(2 * 3_600_000L + 3 * 60_000L + 9_000L))
    }

    @Test fun negativeAndHugeValuesStayReadable() {
        assertEquals("0:00", SubtitleFormat.clock(-500))
        assertEquals("99:59:59", SubtitleFormat.clock(Long.MAX_VALUE))
    }

    @Test fun pairShowsPositionOverTotalAndNeverPassesTheEnd() {
        assertEquals("0:05 / 1:20", SubtitleFormat.clockPair(5_000, 80_000))
        assertEquals("0:05 / --:--", SubtitleFormat.clockPair(5_000, 0))
        assertEquals("0:05 / 0:05", SubtitleFormat.clockPair(9_000, 5_000))
    }
}
