package dev.capcap.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class AiTranslatorTest {
    @Test public void parsesKeysFromLinesAndSeparators() {
        assertEquals(Arrays.asList("key-one", "key-two", "key-three"),
                AiTranslator.parseKeys(" key-one\nkey-two; key-three, key-one "));
    }

    @Test public void emptyKeyInputReturnsEmptyList() {
        assertTrue(AiTranslator.parseKeys("  \n ; , ").isEmpty());
        assertTrue(AiTranslator.parseKeys(null).isEmpty());
    }

    @Test public void partialResultKeepsUntranslatedCuesAndTimestamps() {
        java.util.List<Srt.Cue> source = Srt.parse(
                "1\n00:00:01,000 --> 00:00:02,000\nHello\n\n"
                + "2\n00:00:02,000 --> 00:00:03,000\nGoodbye");
        String partial = AiTranslator.buildPartialSrt(source, Arrays.asList("Xin chào"));
        java.util.List<Srt.Cue> restored = Srt.parse(partial);
        assertEquals(2, restored.size());
        assertEquals("Xin chào", restored.get(0).text);
        assertEquals("Goodbye", restored.get(1).text);
        assertEquals(2000L, restored.get(1).start);
    }

    @Test public void validatesModelNames() {
        assertTrue(AiTranslator.validModelName("gpt-5-mini"));
        assertTrue(AiTranslator.validModelName("gemini-2.5-flash"));
        assertFalse(AiTranslator.validModelName("../model"));
        assertFalse(AiTranslator.validModelName(""));
        assertFalse(AiTranslator.validModelName(null));
    }

    private static JSONObject candidate(String finish, JSONObject... parts) throws Exception {
        JSONArray list = new JSONArray();
        for (JSONObject part : parts) list.put(part);
        JSONObject candidate = new JSONObject().put("content", new JSONObject().put("parts", list));
        if (finish != null) candidate.put("finishReason", finish);
        return new JSONObject().put("candidates", new JSONArray().put(candidate));
    }

    private static JSONObject text(String value) throws Exception {
        return new JSONObject().put("text", value);
    }

    @Test public void geminiTextJoinsPartsAndSkipsThoughtsAndSignatures() throws Exception {
        JSONObject response = candidate("STOP",
                text("thinking").put("thought", true),
                new JSONObject().put("thoughtSignature", "abc"),
                text("{\"translations\":"), text("[\"a\"]}"));
        assertEquals("{\"translations\":[\"a\"]}", AiTranslator.geminiText(response));
    }

    @Test public void geminiPromptBlockIsExplainedAndNotRetried() throws Exception {
        JSONObject response = new JSONObject().put("promptFeedback",
                new JSONObject().put("blockReason", "PROHIBITED_CONTENT"));
        try {
            AiTranslator.geminiText(response);
            fail("expected block");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("PROHIBITED_CONTENT"));
            assertFalse(AiTranslator.isRetryable(e));
        }
    }

    @Test public void geminiSafetyFinishIsExplainedAndNotRetried() throws Exception {
        try {
            AiTranslator.geminiText(candidate("SAFETY"));
            fail("expected safety block");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("SAFETY"));
            assertFalse(AiTranslator.isRetryable(e));
        }
    }

    @Test public void geminiEmptyAnswerIsRetryable() throws Exception {
        try {
            AiTranslator.geminiText(candidate("STOP"));
            fail("expected empty answer");
        } catch (IOException e) {
            assertTrue(AiTranslator.isRetryable(e));
        }
        try {
            AiTranslator.geminiText(new JSONObject());
            fail("expected no candidates");
        } catch (IOException e) {
            assertTrue(AiTranslator.isRetryable(e));
        }
    }

    private static final List<String> TWO = Arrays.asList("Hello", "Bye");

    @Test public void parsesTranslationsObjectBareArrayAndFences() throws Exception {
        List<String> expected = Arrays.asList("Xin chào", "Tạm biệt");
        assertEquals(expected, AiTranslator.parseTranslations(
                "{\"translations\":[\"Xin chào\",\"Tạm biệt\"]}", TWO));
        assertEquals(expected, AiTranslator.parseTranslations("[\"Xin chào\",\" Tạm biệt \"]", TWO));
        assertEquals(expected, AiTranslator.parseTranslations(
                "```json\n{\"translations\":[\"Xin chào\",\"Tạm biệt\"]}\n```", TWO));
    }

    @Test public void parseJoinsLineBreaksIntoOneLine() throws Exception {
        assertEquals(Arrays.asList("một hai", "ba"), AiTranslator.parseTranslations(
                "[\"một\\nhai\",\"ba\"]", TWO));
    }

    @Test public void countMismatchIsRetryableAndReportsCounts() throws Exception {
        try {
            AiTranslator.parseTranslations("{\"translations\":[\"Xin chào\"]}", TWO);
            fail("expected mismatch");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("nhận 1, cần 2"));
            assertTrue(AiTranslator.isRetryable(e));
        }
    }

    @Test public void notJsonIsRetryable() {
        try {
            AiTranslator.parseTranslations("Xin chào, đây là bản dịch", TWO);
            fail("expected invalid json");
        } catch (IOException e) {
            assertTrue(AiTranslator.isRetryable(e));
        }
    }

    @Test public void blankTranslationKeepsTheSourceLine() throws Exception {
        assertEquals(Arrays.asList("Xin chào", "Bye"), AiTranslator.parseTranslations(
                "[\"Xin chào\",\"  \"]", TWO));
    }

    @Test public void geminiBodyAsksForSchemaAndRelaxedSafetyOnlyInStrictMode() throws Exception {
        JSONObject strict = AiTranslator.geminiBody("rules", "{}", true);
        JSONObject config = strict.getJSONObject("generationConfig");
        assertEquals("application/json", config.getString("responseMimeType"));
        assertEquals("OBJECT", config.getJSONObject("responseSchema").getString("type"));
        JSONArray safety = strict.getJSONArray("safetySettings");
        assertEquals(4, safety.length());
        for (int i = 0; i < safety.length(); i++) {
            assertEquals("BLOCK_NONE", safety.getJSONObject(i).getString("threshold"));
        }
        JSONObject lenient = AiTranslator.geminiBody("rules", "{}", false);
        assertFalse(lenient.has("safetySettings"));
        assertFalse(lenient.getJSONObject("generationConfig").has("responseSchema"));
        assertEquals("application/json", lenient.getJSONObject("generationConfig").getString("responseMimeType"));
    }

    @Test public void rateLimitWaitsLongerAndHonoursRetryDelay() {
        assertEquals(5000L, AiTranslator.retryDelayMillis(new IOException("Dịch AI thất bại (HTTP 429): quota"), 0));
        assertEquals(10000L, AiTranslator.retryDelayMillis(new IOException("Dịch AI thất bại (HTTP 429): quota"), 1));
        assertEquals(24000L, AiTranslator.retryDelayMillis(new IOException(
                "Dịch AI thất bại (HTTP 429): {\"retryDelay\": \"23s\"}"), 0));
        assertEquals(60000L, AiTranslator.retryDelayMillis(new IOException(
                "Dịch AI thất bại (HTTP 429): {\"retryDelay\": \"600s\"}"), 0));
        assertEquals(1000L, AiTranslator.retryDelayMillis(new IOException("HTTP 503"), 0));
        assertEquals(2000L, AiTranslator.retryDelayMillis(new IOException("HTTP 503"), 1));
    }

    @Test public void dailyQuotaIsNotRetriedButBurstLimitIs() {
        assertTrue(AiTranslator.isRetryable(new IOException("Dịch AI thất bại (HTTP 429): per minute")));
        assertFalse(AiTranslator.isRetryable(new IOException(
                "Dịch AI thất bại (HTTP 429): GenerateRequestsPerDayPerProjectPerModel-FreeTier")));
        assertFalse(AiTranslator.isRetryable(new IOException("Dịch AI thất bại (HTTP 400): API key not valid")));
    }

    @Test public void statusHintsPointToTheFix() {
        assertTrue(AiTranslator.statusHint(429).contains("hạn mức"));
        assertTrue(AiTranslator.statusHint(404).contains("model"));
        assertTrue(AiTranslator.statusHint(403).contains("key"));
        assertEquals("", AiTranslator.statusHint(500));
    }
}
