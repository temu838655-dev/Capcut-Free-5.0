package dev.capcap.mobile;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Public, UI-free entry points into the package-private engines. All calls block. */
public final class Engines {
    private Engines() {}

    public interface Progress {
        void update(int percent);
    }

    public static final class Line {
        public final long startMs;
        public final long endMs;
        public final String text;

        Line(long startMs, long endMs, String text) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.text = text;
        }
    }

    public static final class PartialTranslation extends IOException {
        public final String partialSrt;

        PartialTranslation(String message, String partialSrt, Throwable cause) {
            super(message, cause);
            this.partialSrt = partialSrt;
        }
    }

    public static List<Line> parse(String raw) {
        List<Line> lines = new ArrayList<>();
        for (Srt.Cue cue : Srt.parse(raw)) lines.add(new Line(cue.start, cue.end, cue.text));
        return lines;
    }

    /** Speech to SRT with a Gemini model: the audio is cut into short AAC clips, one request each. */
    public static String transcribeGemini(Context context, Uri video, String keys, String model,
                                          Progress progress) throws Exception {
        File dir = new File(context.getCacheDir(), "gemini-audio-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("Không tạo được thư mục tạm");
        try {
            List<GeminiTranscriber.Clip> clips = AudioChunks.split(context, video, dir,
                    GeminiTranscriber.CHUNK_MS, GeminiTranscriber.MAX_CHUNK_BYTES);
            return GeminiTranscriber.transcribe(clips, keys, model, new GeminiTranscriber.Http(),
                    Thread::sleep, progress);
        } finally {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (!file.delete()) file.deleteOnExit();
                }
            }
            if (!dir.delete()) dir.deleteOnExit();
        }
    }

    public static String transcribeVideo(Context context, Uri video, String key) throws Exception {
        File audio = AudioExtract.extract(context, video);
        try {
            return Whisper.transcribe(context, Uri.fromFile(audio), key, "audio/mp4");
        } finally {
            if (!audio.delete()) audio.deleteOnExit();
        }
    }

    public static String ocrVideo(Context context, Uri video, int language, int region, Progress progress)
            throws Exception {
        AtomicBoolean cancel = new AtomicBoolean();
        String result = VideoOcr.scan(context, video, language, region, cancel, percent -> {
            if (Thread.currentThread().isInterrupted()) cancel.set(true);
            progress.update(percent);
        });
        if (cancel.get()) throw new InterruptedException();
        return result;
    }

    public static String translate(String keys, String srt, boolean gemini, String model,
                                   String fallbackKeys, String fallbackModel) throws Exception {
        try {
            return AiTranslator.translate(keys, Srt.parse(srt), gemini, model, fallbackKeys, fallbackModel);
        } catch (AiTranslator.PartialTranslationException e) {
            Throwable cause = e.getCause();
            String detail = cause == null || cause.getMessage() == null ? "" : " " + cause.getMessage();
            throw new PartialTranslation(e.getMessage() + detail, e.partialSrt, cause);
        }
    }

    /** Uses the OpenAI key, else the FPT.AI key, else the Android offline voice. */
    public static void renderVoice(Context context, File target, String srt, String profiles,
                                   String openAiKey, String offlineVoice, String fptKey, double speed,
                                   long videoLimitMs, Progress progress) throws Exception {
        List<Srt.Cue> cues = AiVoice.clampToVideo(Srt.parse(srt), videoLimitMs);
        if (cues.isEmpty()) throw new IOException("Không còn phụ đề nằm trong thời lượng video");
        VoiceProfiles snapshot = VoiceProfiles.deserialize(profiles);
        Srt.Cue[] current = {null};
        int[] started = {0};
        FptVoice fpt = openAiKey == null && fptKey != null ? new FptVoice(fptKey, context.getCacheDir()) : null;
        OfflineVoice offline = openAiKey == null && fpt == null ? new OfflineVoice(context, offlineVoice) : null;
        try {
            AiVoice.renderInternal(context, Uri.fromFile(target), cues, (cue, rate) -> {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                if (current[0] != cue) {
                    current[0] = cue;
                    progress.update(started[0]++ * 100 / cues.size());
                }
                if (fpt != null) {
                    return fpt.synthesize(snapshot.voiceFor(cue), cue.text, rate);
                }
                if (offline == null) {
                    return AiVoice.speech(openAiKey, snapshot.voiceFor(cue), cue.text, rate);
                }
                String chosen = snapshot.offlineVoiceFor(cue);
                offline.setVoice(chosen.isEmpty() ? offlineVoice : chosen);
                return offline.synthesize(cue.text, rate);
            }, speed, videoLimitMs);
        } catch (InterruptedException | InterruptedIOException e) {
            throw e;
        } catch (Exception e) {
            if (current[0] == null) throw e;
            throw new IOException("Câu lúc " + Srt.format(current[0].start) + ": " + e.getMessage(), e);
        } finally {
            if (offline != null) offline.close();
        }
    }

    public static String narratorVoice(String profiles) throws IOException {
        for (VoiceProfiles.Profile profile : VoiceProfiles.deserialize(profiles).all()) {
            if (VoiceProfiles.DEFAULT_ID.equals(profile.id)) return profile.voice;
        }
        return "onyx:north";
    }

    public static String withNarratorVoice(String profiles, String voice) throws IOException {
        VoiceProfiles result = VoiceProfiles.deserialize(profiles);
        for (VoiceProfiles.Profile profile : result.all()) {
            if (VoiceProfiles.DEFAULT_ID.equals(profile.id)) {
                result.addOrUpdate(profile.id, profile.name, voice);
                break;
            }
        }
        return result.serialize();
    }
}
