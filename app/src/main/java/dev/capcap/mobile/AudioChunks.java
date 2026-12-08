package dev.capcap.mobile;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Cuts the AAC track of a video into short standalone ADTS clips without re-encoding. */
final class AudioChunks {
    private AudioChunks() {}

    static List<GeminiTranscriber.Clip> split(Context context, Uri uri, File dir, long maxChunkMs,
                                              long maxChunkBytes) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        List<GeminiTranscriber.Clip> clips = new ArrayList<>();
        FileOutputStream out = null;
        File current = null;
        boolean success = false;
        try {
            extractor.setDataSource(context, uri, null);
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                if ("audio/mp4a-latm".equals(candidate.getString(MediaFormat.KEY_MIME))) {
                    track = i;
                    format = candidate;
                    break;
                }
            }
            if (track < 0 || format == null) {
                throw new IOException("Video chưa có track AAC hỗ trợ; hãy nhập tệp âm thanh riêng");
            }
            int[] config = readConfig(format);
            int sampleRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : AdtsAac.sampleRate(config[1]);
            long frameUs = sampleRate > 0 ? 1024_000_000L / sampleRate : 23_220L;

            extractor.selectTrack(track);
            ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
            long chunkStartUs = 0;
            long lastUs = 0;
            long bytes = 0;
            while (true) {
                long time = extractor.getSampleTime();
                if (time < 0) break;
                buffer.clear();
                int n = extractor.readSampleData(buffer, 0);
                if (n <= 0) break;
                byte[] payload = new byte[n];
                buffer.position(0);
                buffer.limit(n);
                buffer.get(payload);
                byte[] frame;
                try {
                    frame = AdtsAac.frame(payload, config[0], config[1], config[2]);
                } catch (IllegalArgumentException tooLarge) {
                    throw new IOException("Gói âm thanh AAC quá lớn");
                }
                if (out != null && AdtsAac.startsNewChunk(chunkStartUs, time, bytes, frame.length, maxChunkMs, maxChunkBytes)) {
                    out.close();
                    out = null;
                    clips.add(new GeminiTranscriber.Clip(current, chunkStartUs / 1000,
                            (lastUs - chunkStartUs + frameUs) / 1000));
                }
                if (out == null) {
                    current = File.createTempFile("clip-", ".aac", dir);
                    out = new FileOutputStream(current);
                    chunkStartUs = time;
                    bytes = 0;
                }
                out.write(frame);
                bytes += frame.length;
                lastUs = time;
                extractor.advance();
            }
            if (out != null) {
                out.close();
                out = null;
                clips.add(new GeminiTranscriber.Clip(current, chunkStartUs / 1000,
                        (lastUs - chunkStartUs + frameUs) / 1000));
            }
            if (clips.isEmpty()) throw new IOException("Track âm thanh rỗng");
            success = true;
            return clips;
        } finally {
            try {
                if (out != null) out.close();
            } catch (IOException ignored) {
                // closing a half-written chunk that is about to be deleted
            }
            extractor.release();
            if (!success) {
                for (GeminiTranscriber.Clip clip : clips) {
                    if (!clip.file.delete()) clip.file.deleteOnExit();
                }
                if (current != null && !current.delete()) current.deleteOnExit();
            }
        }
    }

    private static int[] readConfig(MediaFormat format) throws IOException {
        ByteBuffer csd = format.containsKey("csd-0") ? format.getByteBuffer("csd-0") : null;
        if (csd != null) {
            byte[] bytes = new byte[csd.remaining()];
            csd.duplicate().get(bytes);
            return AdtsAac.parseConfig(bytes);
        }
        int frequency = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                ? AdtsAac.frequencyIndex(format.getInteger(MediaFormat.KEY_SAMPLE_RATE)) : -1;
        int channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : -1;
        if (frequency < 0 || channels < 1 || channels > 7) throw new IOException("Thiếu cấu hình AAC của video");
        return new int[] {2, frequency, channels};
    }
}
