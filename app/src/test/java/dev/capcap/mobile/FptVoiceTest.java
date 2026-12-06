package dev.capcap.mobile;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FptVoiceTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static byte[] wav(int rate, int samples) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("RIFF".getBytes("US-ASCII"));
        le(out, 36 + samples * 2, 4);
        out.write("WAVEfmt ".getBytes("US-ASCII"));
        le(out, 16, 4);
        le(out, 1, 2);
        le(out, 1, 2);
        le(out, rate, 4);
        le(out, rate * 2, 4);
        le(out, 2, 2);
        le(out, 16, 2);
        out.write("data".getBytes("US-ASCII"));
        le(out, samples * 2, 4);
        for (int i = 0; i < samples; i++) le(out, (i % 100) * 50, 2);
        return out.toByteArray();
    }

    private static void le(ByteArrayOutputStream out, long value, int bytes) {
        for (int i = 0; i < bytes; i++) out.write((int) (value >> (8 * i)) & 255);
    }

    private static final String OK =
            "{\"async\":\"https://example.test/a.wav\",\"error\":0,\"message\":\"ok\",\"request_id\":\"1\"}";

    private static final class Fake implements FptVoice.Transport {
        final List<String> created = new ArrayList<>();
        final List<byte[]> audio = new ArrayList<>();
        int fetches;
        int failures;

        @Override public String create(String key, String voice, int speed, String text) throws IOException {
            created.add(key + "|" + voice + "|" + speed + "|" + text);
            if (failures-- > 0) throw new IOException("FPT.AI lỗi HTTP 503");
            return OK;
        }

        @Override public byte[] fetch(String url) {
            int index = fetches++;
            return index < audio.size() ? audio.get(index) : null;
        }
    }

    private FptVoice voice(Fake fake, int[] sleeps) {
        return new FptVoice("secret", folder.getRoot(), fake, ms -> sleeps[0]++);
    }

    @Test public void speedMapsToTheSupportedRange() {
        assertEquals(0, FptVoice.speedHeader(1.0));
        assertEquals(1, FptVoice.speedHeader(1.2));
        assertEquals(2, FptVoice.speedHeader(1.4));
        assertEquals(3, FptVoice.speedHeader(2.0));
        assertEquals(-1, FptVoice.speedHeader(0.75));
        assertEquals(0, FptVoice.speedHeader(Double.NaN));
    }

    @Test public void fptVoiceNamesAreKept() {
        assertEquals("banmai", FptVoice.resolveVoice("banmai:north"));
        assertEquals("giahuy", FptVoice.resolveVoice("GiaHuy:central"));
        assertEquals("linhsan", FptVoice.resolveVoice("linhsan:south"));
    }

    @Test public void openAiVoicesMapToTheSameRegionAndGender() {
        assertEquals("leminh", FptVoice.resolveVoice("onyx:north"));
        assertEquals("banmai", FptVoice.resolveVoice("nova:north"));
        assertEquals("giahuy", FptVoice.resolveVoice("onyx:central"));
        assertEquals("myan", FptVoice.resolveVoice("nova:central"));
        assertEquals("lannhi", FptVoice.resolveVoice("onyx:south"));
        assertEquals("lannhi", FptVoice.resolveVoice("nova:south"));
        assertEquals("banmai", FptVoice.resolveVoice(null));
        assertEquals("banmai", FptVoice.resolveVoice("mystery:neutral"));
    }

    @Test public void textIsFlattenedPaddedAndLimited() throws Exception {
        assertEquals("Xin chào bạn", FptVoice.prepareText("  Xin chào\nbạn \r\n"));
        assertEquals("Ừ...", FptVoice.prepareText("Ừ"));
        try {
            FptVoice.prepareText("a".repeat(5001));
            fail("expected too long");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("5000"));
        }
        try {
            FptVoice.prepareText("  \n ");
            fail("expected blank");
        } catch (IOException expected) {
            // blank text cannot be spoken
        }
    }

    @Test public void parsesTheAudioLink() throws Exception {
        assertEquals("https://example.test/a.wav", FptVoice.parseAsyncUrl(OK));
    }

    @Test public void reportsServiceErrorsAndUnsafeLinks() {
        String[] bad = {
                "{\"error\":3,\"message\":\"Invalid api key\"}",
                "{\"error\":0}",
                "{\"async\":\"http://example.test/a.wav\",\"error\":0}",
                "not json"
        };
        for (String body : bad) {
            try {
                FptVoice.parseAsyncUrl(body);
                fail("expected failure for " + body);
            } catch (IOException e) {
                assertTrue(e.getMessage(), e.getMessage().length() > 0);
            }
        }
        try {
            FptVoice.parseAsyncUrl(bad[0]);
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Invalid api key"));
        }
    }

    @Test public void waitsUntilTheAudioIsReadyAndReturns24kPcm() throws Exception {
        Fake fake = new Fake();
        fake.audio.add(null);
        fake.audio.add(null);
        fake.audio.add(wav(16000, 1600));
        int[] sleeps = {0};
        byte[] pcm = voice(fake, sleeps).synthesize("onyx:north", "Xin chào", 1.0);
        assertEquals(2, sleeps[0]);
        assertEquals(3, fake.fetches);
        assertEquals(1600 * 24000 / 16000 * 2, pcm.length);
        assertEquals("secret|leminh|0|Xin chào", fake.created.get(0));
    }

    @Test public void givesUpWithAClearMessageWhenAudioNeverArrives() {
        Fake fake = new Fake();
        int[] sleeps = {0};
        try {
            voice(fake, sleeps).synthesize("banmai:north", "Xin chào", 1.0);
            fail("expected timeout");
        } catch (Exception e) {
            assertTrue(e.getMessage(), e.getMessage().contains("FPT.AI"));
            assertEquals(FptVoice.POLL_ATTEMPTS - 1, sleeps[0]);
        }
    }

    @Test public void rejectsAudioThatIsNotWav() {
        Fake fake = new Fake();
        fake.audio.add(new byte[] {'I', 'D', '3', 4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        try {
            voice(fake, new int[1]).synthesize("banmai:north", "Xin chào", 1.0);
            fail("expected format error");
        } catch (Exception e) {
            assertTrue(e.getMessage(), e.getMessage().contains("WAV"));
        }
    }

    @Test public void sameRequestIsServedFromMemory() throws Exception {
        Fake fake = new Fake();
        fake.audio.add(wav(16000, 800));
        fake.audio.add(wav(16000, 800));
        FptVoice voice = voice(fake, new int[1]);
        byte[] first = voice.synthesize("banmai:north", "Xin chào", 1.0);
        byte[] second = voice.synthesize("banmai:north", "Xin chào", 1.05);
        assertArrayEquals(first, second);
        assertEquals(1, fake.created.size());
        voice.synthesize("banmai:north", "Xin chào", 1.4);
        assertEquals(2, fake.created.size());
    }

    @Test public void leavesNoTemporaryFilesBehind() throws Exception {
        Fake fake = new Fake();
        fake.audio.add(wav(16000, 800));
        voice(fake, new int[1]).synthesize("banmai:north", "Xin chào", 1.0);
        File[] left = folder.getRoot().listFiles();
        assertEquals(0, left == null ? 0 : left.length);
    }

    @Test public void retriesTemporaryServiceFailures() throws Exception {
        Fake fake = new Fake();
        fake.failures = 2;
        fake.audio.add(wav(16000, 800));
        int[] sleeps = {0};
        voice(fake, sleeps).synthesize("banmai:north", "Xin chào", 1.0);
        assertEquals(3, fake.created.size());
        assertEquals(2, sleeps[0]);
    }

    @Test public void givesUpAfterThreeFailedRequests() {
        Fake fake = new Fake();
        fake.failures = 10;
        try {
            voice(fake, new int[1]).synthesize("banmai:north", "Xin chào", 1.0);
            fail("expected failure");
        } catch (Exception e) {
            assertTrue(e.getMessage(), e.getMessage().contains("503"));
            assertEquals(3, fake.created.size());
        }
    }

    @Test public void httpStatusesGetActionableMessages() {
        assertTrue(FptVoice.httpMessage(401).contains("key"));
        assertTrue(FptVoice.httpMessage(403).contains("key"));
        assertTrue(FptVoice.httpMessage(429).contains("HTTP 429"));
        assertTrue(FptVoice.httpMessage(429).contains("100.000"));
        assertTrue(FptVoice.httpMessage(500).contains("HTTP 500"));
    }
}
