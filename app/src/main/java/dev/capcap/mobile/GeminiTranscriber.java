package dev.capcap.mobile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Speech to subtitles with a Gemini model (free tier), one short audio clip per request. */
final class GeminiTranscriber {
    static final long CHUNK_MS = 300_000L;
    static final long MAX_CHUNK_BYTES = 12_000_000L;
    static final String MIME = "audio/aac";
    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_RESPONSE_BYTES = 2_000_000;
    private static final long MIN_CUE_MS = 300L;
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final String BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    static final String PROMPT = "Transcribe the speech in this audio exactly as spoken, in its original language. "
            + "Do not translate, summarize or invent words. Skip music, noise and silence. "
            + "Return JSON: {\"segments\":[{\"start\":\"MM:SS.mmm\",\"end\":\"MM:SS.mmm\",\"text\":\"...\"}]}. "
            + "Timestamps are relative to the start of this clip. Each segment is one sentence or phrase, "
            + "at most 7 seconds long, in order, without overlap.";

    /** One audio clip and where it starts in the video. */
    static final class Clip {
        final File file;
        final long startMs;
        final long durationMs;

        Clip(File file, long startMs, long durationMs) {
            this.file = file;
            this.startMs = startMs;
            this.durationMs = durationMs;
        }
    }

    interface Transport {
        String generate(String key, String model, String body) throws IOException;
    }

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private GeminiTranscriber() {}

    static String transcribe(List<Clip> clips, String keys, String model, Transport transport,
                             Sleeper sleeper, Engines.Progress progress) throws Exception {
        List<String> keyList = AiTranslator.parseKeys(keys);
        if (keyList.isEmpty()) {
            throw new IOException("Chưa có API key Gemini. Hãy thêm key (lấy miễn phí ở Google AI Studio) trong Cài đặt.");
        }
        if (clips == null || clips.isEmpty()) throw new IOException("Không có âm thanh để chép lời");
        boolean[] strict = {true};
        int[] cursor = {0};
        List<Srt.Cue> all = new ArrayList<>();
        for (int i = 0; i < clips.size(); i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            progress.update(i * 100 / clips.size());
            Clip clip = clips.get(i);
            byte[] audio = readAll(clip.file);
            for (Srt.Cue cue : transcribeClip(audio, clip.durationMs, keyList, model, transport, sleeper, strict, cursor)) {
                all.add(new Srt.Cue(cue.start + clip.startMs, cue.end + clip.startMs, cue.text));
            }
        }
        progress.update(100);
        return toSrt(normalize(all));
    }

    private static List<Srt.Cue> transcribeClip(byte[] audio, long clipMs, List<String> keys, String model,
                                                Transport transport, Sleeper sleeper, boolean[] strict,
                                                int[] cursor) throws Exception {
        Exception last = null;
        for (int k = 0; k < keys.size(); k++) {
            int index = (cursor[0] + k) % keys.size();
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                try {
                    String raw = transport.generate(keys.get(index), model, audioBody(PROMPT, audio, strict[0]));
                    String text;
                    try {
                        text = AiTranslator.geminiText(new JSONObject(raw));
                    } catch (JSONException invalid) {
                        throw new AiTranslator.RetryableException("Phản hồi của Gemini không đúng định dạng");
                    }
                    List<Srt.Cue> cues = parseSegments(text, clipMs);
                    cursor[0] = index;
                    return cues;
                } catch (InterruptedException interrupted) {
                    throw interrupted;
                } catch (Exception failure) {
                    last = failure;
                    if (strict[0] && AiTranslator.safeMessage(failure).contains("HTTP 400")) {
                        // The model may reject the schema/safety options: retry once in plain mode.
                        strict[0] = false;
                        attempt--;
                        continue;
                    }
                    if (!AiTranslator.isRetryable(failure) || attempt + 1 >= MAX_ATTEMPTS) break;
                    sleeper.sleep(AiTranslator.retryDelayMillis(failure, attempt));
                }
            }
        }
        if (last instanceof IOException) throw last;
        throw new IOException(AiTranslator.safeMessage(last), last);
    }

    static String audioBody(String prompt, byte[] audio, boolean strict) throws Exception {
        JSONObject config = new JSONObject().put("responseMimeType", "application/json");
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray()
                        .put(new JSONObject().put("text", prompt))
                        .put(new JSONObject().put("inlineData",
                                new JSONObject().put("mimeType", MIME).put("data", base64(audio)))))))
                .put("generationConfig", config);
        if (strict) {
            JSONObject item = new JSONObject().put("type", "OBJECT")
                    .put("properties", new JSONObject()
                            .put("start", new JSONObject().put("type", "STRING"))
                            .put("end", new JSONObject().put("type", "STRING"))
                            .put("text", new JSONObject().put("type", "STRING")))
                    .put("required", new JSONArray().put("start").put("end").put("text"));
            config.put("responseSchema", new JSONObject().put("type", "OBJECT")
                    .put("properties", new JSONObject().put("segments",
                            new JSONObject().put("type", "ARRAY").put("items", item)))
                    .put("required", new JSONArray().put("segments")));
            JSONArray safety = new JSONArray();
            for (String category : AiTranslator.SAFETY_CATEGORIES) {
                safety.put(new JSONObject().put("category", category).put("threshold", "BLOCK_NONE"));
            }
            body.put("safetySettings", safety);
        }
        return body.toString();
    }

    /** Segments of one clip, clamped to the clip and sorted; an empty list means no speech. */
    static List<Srt.Cue> parseSegments(String content, long clipMs) throws IOException {
        String text = AiTranslator.stripFence(content);
        JSONArray array = null;
        try {
            if (text.startsWith("[")) {
                array = new JSONArray(text);
            } else {
                JSONObject object = new JSONObject(text);
                array = object.optJSONArray("segments");
                for (Iterator<String> keys = object.keys(); array == null && keys.hasNext(); ) {
                    array = object.optJSONArray(keys.next());
                }
            }
        } catch (JSONException invalid) {
            throw new AiTranslator.RetryableException("Phản hồi chép lời không phải JSON hợp lệ");
        }
        if (array == null) throw new AiTranslator.RetryableException("Phản hồi chép lời không có danh sách câu");
        List<Srt.Cue> cues = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String line = AiTranslator.oneLine(item.optString("text", ""));
            long start = parseTime(item.opt("start"));
            if (line.isEmpty() || start < 0 || start >= clipMs) continue;
            long end = parseTime(item.opt("end"));
            if (end <= start) end = start + Math.max(1000L, Math.min(7000L, line.length() * 70L));
            end = Math.min(end, clipMs);
            if (end <= start) continue;
            cues.add(new Srt.Cue(start, end, line));
        }
        Collections.sort(cues, new Comparator<Srt.Cue>() {
            @Override public int compare(Srt.Cue a, Srt.Cue b) {
                return Long.compare(a.start, b.start);
            }
        });
        return cues;
    }

    /** Accepts "MM:SS.mmm", "HH:MM:SS", plain seconds ("12.5", "12.5s") or a JSON number. -1 if invalid. */
    static long parseTime(Object value) {
        if (value instanceof Number) {
            double seconds = ((Number) value).doubleValue();
            return Double.isNaN(seconds) || Double.isInfinite(seconds) || seconds < 0 ? -1 : Math.round(seconds * 1000);
        }
        if (!(value instanceof String)) return -1;
        String text = ((String) value).trim().toLowerCase(Locale.ROOT).replace(',', '.');
        if (text.endsWith("s")) text = text.substring(0, text.length() - 1).trim();
        if (text.isEmpty()) return -1;
        String[] parts = text.split(":", -1);
        if (parts.length > 3) return -1;
        double total = 0;
        for (String part : parts) {
            if (!NUMBER.matcher(part).matches()) return -1;
            total = total * 60 + Double.parseDouble(part);
        }
        return Math.round(total * 1000);
    }

    /** Trims overlaps so every cue starts after the previous one ends. */
    static List<Srt.Cue> normalize(List<Srt.Cue> cues) {
        List<Srt.Cue> sorted = new ArrayList<>(cues);
        Collections.sort(sorted, new Comparator<Srt.Cue>() {
            @Override public int compare(Srt.Cue a, Srt.Cue b) {
                return Long.compare(a.start, b.start);
            }
        });
        List<Srt.Cue> result = new ArrayList<>(sorted.size());
        for (Srt.Cue cue : sorted) {
            Srt.Cue current = cue;
            if (!result.isEmpty()) {
                Srt.Cue previous = result.get(result.size() - 1);
                if (current.start < previous.end) {
                    if (current.start - previous.start >= MIN_CUE_MS) {
                        result.set(result.size() - 1, new Srt.Cue(previous.start, current.start, previous.text));
                    } else {
                        current = new Srt.Cue(previous.end, Math.max(current.end, previous.end + MIN_CUE_MS), current.text);
                    }
                }
            }
            result.add(current);
        }
        return result;
    }

    static String toSrt(List<Srt.Cue> cues) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < cues.size(); i++) {
            Srt.Cue cue = cues.get(i);
            out.append(i + 1).append('\n')
                    .append(Srt.format(cue.start)).append(" --> ").append(Srt.format(cue.end)).append('\n')
                    .append(cue.text).append("\n\n");
        }
        return out.toString();
    }

    /** Standard base64 with padding (java.util.Base64 needs API 26, the app supports 24). */
    static String base64(byte[] data) {
        StringBuilder out = new StringBuilder((data.length + 2) / 3 * 4);
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 255;
            int b1 = i + 1 < data.length ? data[i + 1] & 255 : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 255 : 0;
            out.append(BASE64.charAt(b0 >> 2));
            out.append(BASE64.charAt(((b0 & 3) << 4) | (b1 >> 4)));
            out.append(i + 1 < data.length ? BASE64.charAt(((b1 & 15) << 2) | (b2 >> 6)) : '=');
            out.append(i + 2 < data.length ? BASE64.charAt(b2 & 63) : '=');
        }
        return out.toString();
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(file.length(), MAX_CHUNK_BYTES));
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            if (out.size() == 0) throw new IOException("Đoạn âm thanh rỗng");
            return out.toByteArray();
        }
    }

    /** Calls the public Gemini API; the key travels in a header, never in the URL. */
    static final class Http implements Transport {
        @Override public String generate(String key, String model, String body) throws IOException {
            if (!model.matches("[A-Za-z0-9._-]{1,80}")) throw new IOException("Tên model Gemini không hợp lệ");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            HttpsURLConnection c = (HttpsURLConnection) new URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent").openConnection();
            try {
                c.setConnectTimeout(20000);
                c.setReadTimeout(180000);
                c.setInstanceFollowRedirects(false);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(bytes.length);
                c.setRequestProperty("x-goog-api-key", key);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(bytes);
                }
                int status = c.getResponseCode();
                if (status != 200) {
                    String detail = "";
                    try (InputStream err = c.getErrorStream()) {
                        if (err != null) detail = read(err, 4000).replaceAll("[\\r\\n]+", " ");
                    } catch (IOException ignored) {
                        // the status code alone is still useful
                    }
                    String message = "Chép lời Gemini thất bại (HTTP " + status + ")";
                    if (!detail.isEmpty()) message += ": " + detail;
                    String hint = AiTranslator.statusHint(status);
                    if (!hint.isEmpty()) message += " — " + hint;
                    throw new IOException(message);
                }
                try (InputStream in = c.getInputStream()) {
                    return read(in, MAX_RESPONSE_BYTES);
                }
            } finally {
                c.disconnect();
            }
        }

        private static String read(InputStream in, int limit) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > limit) {
                    if (limit <= 4000) break;
                    throw new IOException("Phản hồi Gemini quá lớn");
                }
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
