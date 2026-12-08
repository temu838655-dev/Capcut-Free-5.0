package dev.capcap.mobile.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailMathTest {
    @Test fun frameIsTakenAQuarterIntoTheVideoButNeverLaterThanTwoSeconds() {
        assertEquals(2_000L, ThumbnailMath.frameTimeMs(60_000))
        assertEquals(2_000L, ThumbnailMath.frameTimeMs(8_000))
        assertEquals(1_250L, ThumbnailMath.frameTimeMs(5_000))
        assertEquals(250L, ThumbnailMath.frameTimeMs(1_000))
    }

    @Test fun unknownDurationUsesAShortFixedOffset() {
        assertEquals(500L, ThumbnailMath.frameTimeMs(0))
        assertEquals(500L, ThumbnailMath.frameTimeMs(-1))
    }

    @Test fun wideFramesShrinkKeepingTheirShape() {
        assertEquals(360 to 203, ThumbnailMath.fit(1920, 1080, 360))
        assertEquals(360 to 640, ThumbnailMath.fit(1080, 1920, 360))
    }

    @Test fun smallFramesAreNotEnlarged() {
        assertEquals(320 to 180, ThumbnailMath.fit(320, 180, 360))
    }

    @Test fun degenerateSizesStayPositive() {
        assertEquals(360 to 1, ThumbnailMath.fit(100_000, 1, 360))
        assertEquals(360 to 360, ThumbnailMath.fit(0, 0, 360))
    }
}
