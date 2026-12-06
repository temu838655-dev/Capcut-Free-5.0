package dev.capcap.mobile;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Vietnamese voices (north / central / south) from the FPT.AI text-to-speech v5 API.
 *
 * The service answers with a link to an audio file that may only appear after a few
 * seconds, so each line is requested, then polled until the WAV is ready.
 */
final class FptVoice {
    static final String ENDPOINT = "https://api.fpt.ai/hmi/tts/v5";
    static final int MAX_CHARS = 5000;
    static final int MIN_CHARS = 3;
    static final int POLL_ATTEMPTS = 70;
    static final long POLL_INTERVAL_MS = 2000L;
    static final int REQUEST_ATTEMPTS = 3;
    private static final int MAX_AUDIO_BYTES = 10_000_000;
    private static final int CACHE_SIZE = 4;

    private static final Set<String> FPT_VOICES = new HashSet<>(Arrays.asList(
            "banmai", "thuminh", "leminh", "myan", "giahuy", "lannhi", "linhsan"));
    private static final Set<String> MALE_OPENAI_VOICES = new HashSet<>(Arrays.asList(
            "onyx", "echo", "ash", "ballad", "verse", "fable"));

    /** Network seam so the polling and retry logic can be tested without the service. */
    interface Transport {
        /** Returns the JSON body of a successful synthesis request. */
        String create(String key, String voice, int speed, String text) throws IOException;

        /** Returns the audio bytes, or null while the file does not exist yet. */
        byte[] fetch(String url) throws IOException;
    }

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final String key;
    private final File cacheDir;
    private final Transport transport;
    private final Sleeper sleeper;
    private final Map<String, byte[]> recent = new LinkedHashMap<String, byte[]>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    FptVoice(String key, File cacheDir) {
        this(key, cacheDir, new Http(), Thread::sleep);
    }

    FptVoice(String key, File cacheDir, Transport transport, Sleeper sleeper) {
        this.key = key;
        this.cacheDir = cacheDir;
        this.transport = transport;
        this.sleeper = sleeper;
    }

    /** Mono 16-bit PCM at {@link AiVoice#RATE} for one line of dialogue. */
    byte[] synthesize(String voice, String text, double speed) throws Exception {
        String name = resolveVoice(voice);
        int header = speedHeader(speed);
        String prepared = prepareText(text);
        String cacheKey = name + '|' + header + '|' + prepared;
        byte[] cached = recent.get(cacheKey);
        if (cached != null) return cached;
        String url = parseAsyncUrl(request(name, header, prepared));
        byte[] pcm = toPcm(waitForAudio(url));
        recent.put(cacheKey, pcm);
        return pcm;
    }

    private String request(String voice, int speed, String text) throws Exception {
        for (int attempt = 0; ; attempt++) {
            try {
                return transport.create(key, voice, speed, text);
            } catch (IOException failure) {
                if (attempt + 1 >= REQUEST_ATTEMPTS || !isTransient(failure)) throw failure;
                sleeper.sleep(2000L << attempt);
            }
        }
    }

    private byte[] waitForAudio(String url) throws Exception {
        for (int attempt = 0; attempt < POLL_ATTEMPTS; attempt++) {
            byte[] data = transport.fetch(url);
            if (data != null) return data;
            if (attempt + 1 < POLL_ATTEMPTS) sleeper.sleep(POLL_INTERVAL_MS);
        }
        throw new IOException("FPT.AI chưa tạo xong âm thanh sau " + POLL_ATTEMPTS * POLL_INTERVAL_MS / 1000
                + " giây. Hãy thử lại sau hoặc đổi sang giọng khác.");
    }

    private byte[] toPcm(byte[] audio) throws IOException {
        boolean riff = audio.length >= 12 && audio[0] == 'R' && audio[1] == 'I' && audio[2] == 'F' && audio[3] == 'F';
        if (!riff) {
            throw new IOException("FPT.AI không trả về định dạng WAV (có thể là mp3). Hãy báo lại để mình thêm giải mã mp3.");
        }
        File file = File.createTempFile("fpt-", ".wav", cacheDir);
        try {
            try (OutputStream out = new FileOutputStream(file)) {
                out.write(audio);
            }
            return OfflineVoice.readPcm(file);
        } finally {
            if (!file.delete()) file.deleteOnExit();
        }
    }

    private static boolean isTransient(IOException failure) {
        if (failure instanceof SocketTimeoutException || failure instanceof SocketException
                || failure instanceof EOFException) {
            return true;
        }
        String message = failure.getMessage() == null ? "" : failure.getMessage();
        return message.contains("HTTP 429") || message.contains("HTTP 500") || message.contains("HTTP 502")
                || message.contains("HTTP 503") || message.contains("HTTP 504");
    }

    /** FPT.AI speed header: -3 (slowest) to +3 (fastest), roughly 20% per step. */
    static int speedHeader(double speed) {
        if (Double.isNaN(speed) || Double.isInfinite(speed)) return 0;
        long step = Math.round((speed - 1.0) / 0.2);
        return (int) Math.max(-3, Math.min(3, step));
    }

    /** Keeps FPT voice names and maps OpenAI-style "voice:region" ids to the closest FPT voice. */
    static String resolveVoice(String voice) {
        String[] parts = (voice == null ? "" : voice).split(":", 2);
        String name = parts[0].trim().toLowerCase(Locale.ROOT);
        if (FPT_VOICES.contains(name)) return name;
        String region = parts.length == 2 ? parts[1].trim().toLowerCase(Locale.ROOT) : "";
        boolean male = MALE_OPENAI_VOICES.contains(name);
        switch (region) {
            case "central":
                return male ? "giahuy" : "myan";
            case "south":
                return "lannhi";
            default:
                return male ? "leminh" : "banmai";
        }
    }

    static String prepareText(String text) throws IOException {
        String flat = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (flat.isEmpty()) throw new IOException("Câu thoại trống, không thể tạo giọng");
        if (flat.length() > MAX_CHARS) {
            throw new IOException("Câu thoại dài quá " + MAX_CHARS + " ký tự, FPT.AI không nhận. Hãy tách cue.");
        }
        return flat.length() < MIN_CHARS ? flat + "..." : flat;
    }

    static String parseAsyncUrl(String body) throws IOException {
        JSONObject json;
        try {
            json = new JSONObject(body == null ? "" : body);
        } catch (JSONException invalid) {
            throw new IOException("FPT.AI trả về dữ liệu không hợp lệ");
        }
        int error = json.optInt("error", 0);
        if (error != 0) throw new IOException("FPT.AI báo lỗi " + error + ": " + json.optString("message", ""));
        String url = json.optString("async", "").trim();
        if (!url.startsWith("https://")) throw new IOException("FPT.AI không trả về liên kết âm thanh hợp lệ");
        return url;
    }

    static String httpMessage(int status) {
        switch (status) {
            case 401:
            case 403:
                return "FPT.AI từ chối key (HTTP " + status + "). Hãy kiểm tra lại key trong Cài đặt.";
            case 429:
                return "FPT.AI giới hạn lượt gọi hoặc đã hết 100.000 ký tự miễn phí của tháng (HTTP 429). Hãy thử lại sau.";
            default:
                return "FPT.AI lỗi HTTP " + status;
        }
    }

    private static final class Http implements Transport {
        @Override public String create(String key, String voice, int speed, String text) throws IOException {
            HttpsURLConnection c = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
            try {
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.setInstanceFollowRedirects(false);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("api_key", key);
                c.setRequestProperty("voice", voice);
                c.setRequestProperty("speed", String.valueOf(speed));
                c.setRequestProperty("format", "wav");
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                int status = c.getResponseCode();
                if (status != 200) throw new IOException(httpMessage(status));
                return new String(read(c.getInputStream(), 100_000), StandardCharsets.UTF_8);
            } finally {
                c.disconnect();
            }
        }

        @Override public byte[] fetch(String url) throws IOException {
            HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
            try {
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.setInstanceFollowRedirects(false);
                int status = c.getResponseCode();
                if (status == 403 || status == 404) return null;
                if (status != 200) throw new IOException("Tải âm thanh FPT.AI lỗi HTTP " + status);
                return read(c.getInputStream(), MAX_AUDIO_BYTES);
            } finally {
                c.disconnect();
            }
        }

        private static byte[] read(InputStream in, int limit) throws IOException {
            try (InputStream stream = in) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int n;
                while ((n = stream.read(buffer)) != -1) {
                    if (out.size() + n > limit) throw new IOException("Phản hồi FPT.AI quá lớn");
                    out.write(buffer, 0, n);
                }
                return out.toByteArray();
            }
        }
    }
}
