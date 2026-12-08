package dev.capcap.mobile;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import org.junit.Test;

public class AdtsAacTest {
    @Test public void headerMatchesTheKnownLcStereo44kPattern() {
        byte[] payload = new byte[100];
        byte[] frame = AdtsAac.frame(payload, 2, 4, 2);
        assertEquals(107, frame.length);
        assertArrayEquals(new byte[] {(byte) 0xFF, (byte) 0xF1, 0x50, (byte) 0x80, 0x0D, 0x7F, (byte) 0xFC},
                java.util.Arrays.copyOf(frame, 7));
    }

    @Test public void payloadIsCopiedAfterTheHeader() {
        byte[] frame = AdtsAac.frame(new byte[] {1, 2, 3}, 2, 3, 1);
        assertEquals(10, frame.length);
        assertEquals(1, frame[7]);
        assertEquals(3, frame[9]);
    }

    @Test public void readsTheAudioSpecificConfig() throws Exception {
        assertArrayEquals(new int[] {2, 4, 2}, AdtsAac.parseConfig(new byte[] {0x12, 0x10}));
        assertArrayEquals(new int[] {2, 3, 1}, AdtsAac.parseConfig(new byte[] {0x11, (byte) 0x88}));
    }

    @Test public void rejectsConfigsItCannotWrapSafely() {
        byte[][] bad = {
                null,
                new byte[] {0x12},
                new byte[] {0x2B, (byte) 0x92, 0x08, 0x00},
                new byte[] {(byte) 0xF8, 0x10}
        };
        for (byte[] config : bad) {
            try {
                AdtsAac.parseConfig(config);
                fail("expected rejection");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().length() > 0);
            }
        }
    }

    @Test public void mapsSampleRatesToIndexes() {
        assertEquals(4, AdtsAac.frequencyIndex(44100));
        assertEquals(3, AdtsAac.frequencyIndex(48000));
        assertEquals(8, AdtsAac.frequencyIndex(16000));
        assertEquals(-1, AdtsAac.frequencyIndex(12345));
    }

    @Test public void startsANewChunkByDurationOrSize() {
        long max = 300_000;
        assertFalse(AdtsAac.startsNewChunk(0, 299_000L, 1000, 400, max, 10_000));
        assertTrue(AdtsAac.startsNewChunk(0, 300_000_000L, 1000, 400, max, 10_000));
        assertTrue(AdtsAac.startsNewChunk(0, 1_000_000L, 9_800, 400, max, 10_000));
        assertFalse(AdtsAac.startsNewChunk(0, 1_000_000L, 0, 400, max, 10_000));
    }
}
