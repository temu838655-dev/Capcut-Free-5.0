package dev.capcap.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class GeminiTranscriberTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static String segments(String... items) {
        return "{\"segments\":[" + String.join(",", items) + "]}";
    }

    private static String seg(String start, String end, String text) {
        return "{\"start\":\"" + start + "\",\"end\":\"" + end + "\",\"text\":\"" + text + "\"}";
    }

    @Test public void parsesCommonTimeFormats() {
        assertEquals(65500, GeminiTranscriber.parseTime("01:05.500"));
        assertEquals(65000, GeminiTranscriber.parseTime("1:05"));
        assertEquals(3665500, GeminiTranscriber.parseTime("01:01:05.5"));
        assertEquals(12500, GeminiTranscriber.parseTime("12.5"));
        assertEquals(12500, GeminiTranscriber.parseTime("12.5s"));
        assertEquals(12500, GeminiTranscriber.parseTime("00:12,500"));
        assertEquals(7000, GeminiTranscriber.parseTime(7));
        assertEquals(1500, GeminiTranscriber.parseTime(1.5));
        assertEquals(-1, GeminiTranscriber.parseTime("abc"));
        assertEquals(-1, GeminiTranscriber.parseTime(null));
        assertEquals(-1, GeminiTranscriber.parseTime("-3"));
    }

    @Test public void parsesObjectBareArrayAndFences() throws Exception {
        String one = seg("00:01.000", "00:03.000", "Xin chào");
        assertEquals(1, GeminiTranscriber.parseSegments(segments(one), 60000).size());
        assertEquals(1, GeminiTranscriber.parseSegments("[" + one + "]", 60000).size());
        assertEquals(1, GeminiTranscriber.parseSegments("```json\n" + segments(one) + "\n```", 60000).size());
        Srt.Cue cue = GeminiTranscriber.parseSegments(segments(one), 60000).get(0);
        assertEquals(1000, cue.start);
        assertEquals(3000, cue.end);
        assertEquals("Xin chào", cue.text);
    }

    @Test public void clampsToTheClipAndSortsByStart() throws Exception {
        List<Srt.Cue> cues = GeminiTranscriber.parseSegments(segments(
                seg("00:50.000", "01:30.000", "cuối"),
                seg("00:01.000", "00:02.000", "đầu"),
                seg("01:10.000", "01:12.000", "ngoài clip")), 60000);
        assertEquals(2, cues.size());
        assertEquals("đầu", cues.get(0).text);
        assertEquals(60000, cues.get(1).end);
    }

    @Test public void estimatesAMissingOrBrokenEnd() throws Exception {
        List<Srt.Cue> cues = GeminiTranscriber.parseSegments(segments(
                "{\"start\":\"00:02.000\",\"text\":\"Câu không có mốc kết thúc\"}",
                seg("00:20.000", "00:19.000", "Kết thúc trước bắt đầu")), 60000);
        assertEquals(2, cues.size());
        for (Srt.Cue cue : cues) {
            assertTrue(cue.end - cue.start >= 1000);
            assertTrue(cue.end - cue.start <= 7000);
        }
    }

    @Test public void skipsBlankTextAndBadStarts() throws Exception {
        List<Srt.Cue> cues = GeminiTranscriber.parseSegments(segments(
                seg("00:01.000", "00:02.000", "  "),
                seg("??", "00:04.000", "không có mốc"),
                seg("00:05.000", "00:06.000", "Hai\\nDòng")), 60000);
        assertEquals(1, cues.size());
        assertEquals("Hai Dòng", cues.get(0).text);
    }

    @Test public void emptySegmentListIsFineButGarbageIsRetryable() throws Exception {
        assertTrue(GeminiTranscriber.parseSegments("{\"segments\":[]}", 60000).isEmpty());
        try {
            GeminiTranscriber.parseSegments("Xin chào các bạn", 60000);
            fail("expected invalid json");
        } catch (IOException e) {
            assertTrue(AiTranslator.isRetryable(e));
        }
    }

    @Test public void overlapsAreTrimmedAndTinyGapsPushed() {
        List<Srt.Cue> cues = new ArrayList<>(Arrays.asList(
                new Srt.Cue(0, 5000, "a"), new Srt.Cue(3000, 6000, "b"), new Srt.Cue(3100, 8000, "c")));
        List<Srt.Cue> result = GeminiTranscriber.normalize(cues);
        assertEquals(3, result.size());
        assertEquals(3000, result.get(0).end);
        for (int i = 1; i < result.size(); i++) {
            assertTrue(result.get(i).start >= result.get(i - 1).end);
            assertTrue(result.get(i).end > result.get(i).start);
        }
    }

    @Test public void srtOutputCanBeParsedBack() {
        String srt = GeminiTranscriber.toSrt(Arrays.asList(
                new Srt.Cue(1000, 2500, "Xin chào"), new Srt.Cue(3_600_000, 3_601_000, "Một giờ")));
        List<Srt.Cue> back = Srt.parse(srt);
        assertEquals(2, back.size());
        assertEquals(1000, back.get(0).start);
        assertEquals(3_600_000, back.get(1).start);
        assertEquals("Một giờ", back.get(1).text);
    }

    @Test public void base64MatchesTheStandardEncoder() {
        for (int length = 0; length < 40; length++) {
            byte[] data = new byte[length];
            for (int i = 0; i < length; i++) data[i] = (byte) (i * 37 + 11);
            assertEquals(java.util.Base64.getEncoder().encodeToString(data), GeminiTranscriber.base64(data));
        }
    }

    @Test public void bodyCarriesAudioAndOnlyAsksForSchemaInStrictMode() throws Exception {
        JSONObject strict = new JSONObject(GeminiTranscriber.audioBody("hãy chép lời", new byte[] {1, 2, 3}, true));
        JSONArray parts = strict.getJSONArray("contents").getJSONObject(0).getJSONArray("parts");
        assertEquals("hãy chép lời", parts.getJSONObject(0).getString("text"));
        JSONObject inline = parts.getJSONObject(1).getJSONObject("inlineData");
        assertEquals("audio/aac", inline.getString("mimeType"));
        assertEquals("AQID", inline.getString("data"));
        JSONObject config = strict.getJSONObject("generationConfig");
        assertEquals("application/json", config.getString("responseMimeType"));
        assertEquals("OBJECT", config.getJSONObject("responseSchema").getString("type"));
        assertEquals(4, strict.getJSONArray("safetySettings").length());
        JSONObject lenient = new JSONObject(GeminiTranscriber.audioBody("x", new byte[] {1}, false));
        assertFalse(lenient.has("safetySettings"));
        assertFalse(lenient.getJSONObject("generationConfig").has("responseSchema"));
    }

    // ---- full flow with a fake service ----

    private static final class Fake implements GeminiTranscriber.Transport {
        final List<String> calls = new ArrayList<>();
        final List<Object> replies = new ArrayList<>();

        @Override public String generate(String key, String model, String body) throws IOException {
            calls.add(key + "|" + model);
            Object reply = replies.isEmpty() ? null : replies.remove(0);
            if (reply instanceof IOException) throw (IOException) reply;
            return (String) reply;
        }
    }

    private static String envelope(String text) throws Exception {
        return new JSONObject().put("candidates", new JSONArray().put(new JSONObject()
                .put("finishReason", "STOP")
                .put("content", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", text))))))
                .toString();
    }

    private List<GeminiTranscriber.Clip> clips() throws Exception {
        List<GeminiTranscriber.Clip> clips = new ArrayList<>();
        long[][] spans = {{0, 300000}, {300000, 60000}};
        for (long[] span : spans) {
            File file = folder.newFile();
            Files.write(file.toPath(), new byte[] {1, 2, 3});
            clips.add(new GeminiTranscriber.Clip(file, span[0], span[1]));
        }
        return clips;
    }

    @Test public void shiftsEachClipByItsStartAndReportsProgress() throws Exception {
        Fake fake = new Fake();
        fake.replies.add(envelope(segments(seg("00:10.000", "00:12.000", "Câu một"))));
        fake.replies.add(envelope(segments(seg("00:05.000", "00:07.000", "Câu hai"))));
        List<Integer> progress = new ArrayList<>();
        String srt = GeminiTranscriber.transcribe(clips(), "key1", "gemini-test", fake, ms -> { }, progress::add);
        List<Srt.Cue> cues = Srt.parse(srt);
        assertEquals(2, cues.size());
        assertEquals(10000, cues.get(0).start);
        assertEquals(305000, cues.get(1).start);
        assertEquals("gemini-test", fake.calls.get(0).split("\\|")[1]);
        assertEquals(Arrays.asList(0, 50, 100), progress);
    }

    @Test public void silentClipsGiveAnEmptyResult() throws Exception {
        Fake fake = new Fake();
        fake.replies.add(envelope("{\"segments\":[]}"));
        fake.replies.add(envelope("{\"segments\":[]}"));
        assertEquals("", GeminiTranscriber.transcribe(clips(), "k", "m", fake, ms -> { }, p -> { }));
    }

    @Test public void retriesGarbageAnswersAfterWaiting() throws Exception {
        Fake fake = new Fake();
        fake.replies.add(envelope("không phải json"));
        fake.replies.add(envelope(segments(seg("00:01.000", "00:02.000", "Ổn rồi"))));
        fake.replies.add(envelope("{\"segments\":[]}"));
        int[] sleeps = {0};
        String srt = GeminiTranscriber.transcribe(clips(), "k", "m", fake, ms -> sleeps[0]++, p -> { });
        assertEquals(1, Srt.parse(srt).size());
        assertEquals(1, sleeps[0]);
    }

    @Test public void fallsBackToPlainModeOnHttp400ThenToTheNextKey() throws Exception {
        Fake fake = new Fake();
        fake.replies.add(new IOException("Chép lời Gemini thất bại (HTTP 400): schema not supported"));
        fake.replies.add(new IOException("Chép lời Gemini thất bại (HTTP 400): API key not valid"));
        fake.replies.add(envelope(segments(seg("00:01.000", "00:02.000", "Từ key hai"))));
        fake.replies.add(envelope("{\"segments\":[]}"));
        String srt = GeminiTranscriber.transcribe(clips(), "key1\nkey2", "m", fake, ms -> { }, p -> { });
        assertEquals(1, Srt.parse(srt).size());
        assertEquals("key1|m", fake.calls.get(0));
        assertEquals("key1|m", fake.calls.get(1));
        assertEquals("key2|m", fake.calls.get(2));
    }

    @Test public void reportsTheLastFailureWhenEveryKeyFails() throws Exception {
        Fake fake = new Fake();
        for (int i = 0; i < 10; i++) fake.replies.add(new IOException("Chép lời Gemini thất bại (HTTP 403): denied"));
        try {
            GeminiTranscriber.transcribe(clips(), "k1,k2", "m", fake, ms -> { }, p -> { });
            fail("expected failure");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("403"));
        }
    }

    @Test public void needsAtLeastOneKeyAndOneClip() throws Exception {
        try {
            GeminiTranscriber.transcribe(clips(), "  ", "m", new Fake(), ms -> { }, p -> { });
            fail("expected missing key");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("key"));
        }
        try {
            GeminiTranscriber.transcribe(new ArrayList<>(), "k", "m", new Fake(), ms -> { }, p -> { });
            fail("expected no audio");
        } catch (IOException e) {
            assertTrue(e.getMessage().length() > 0);
        }
    }
}
