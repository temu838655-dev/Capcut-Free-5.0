package dev.capcap.mobile;

import java.io.IOException;

/** Wraps raw AAC-LC access units in ADTS headers so they form a standalone .aac stream. */
final class AdtsAac {
    private static final int[] RATES = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
    private static final int HEADER_BYTES = 7;
    private static final int MAX_FRAME_BYTES = 8191;

    private AdtsAac() {}

    static int frequencyIndex(int sampleRate) {
        for (int i = 0; i < RATES.length; i++) if (RATES[i] == sampleRate) return i;
        return -1;
    }

    static int sampleRate(int frequencyIndex) {
        return frequencyIndex >= 0 && frequencyIndex < RATES.length ? RATES[frequencyIndex] : -1;
    }

    /** Reads {objectType, frequencyIndex, channels} from the AudioSpecificConfig (csd-0). */
    static int[] parseConfig(byte[] config) throws IOException {
        if (config == null || config.length < 2) throw new IOException("Thiếu cấu hình AAC của video");
        int bits = ((config[0] & 255) << 8) | (config[1] & 255);
        int type = bits >> 11;
        int frequency = (bits >> 7) & 15;
        int channels = (bits >> 3) & 15;
        if (type == 5 || type == 29) throw new IOException("Âm thanh HE-AAC chưa được hỗ trợ cho chép lời Gemini");
        if (type < 1 || type > 4) throw new IOException("Kiểu AAC không được hỗ trợ: " + type);
        if (frequency >= RATES.length) throw new IOException("Tần số lấy mẫu AAC không được hỗ trợ");
        if (channels < 1 || channels > 7) throw new IOException("Số kênh AAC không được hỗ trợ");
        return new int[] {type, frequency, channels};
    }

    static byte[] frame(byte[] payload, int objectType, int frequencyIndex, int channels) {
        int length = payload.length + HEADER_BYTES;
        if (length > MAX_FRAME_BYTES) throw new IllegalArgumentException("Gói AAC quá lớn");
        byte[] out = new byte[length];
        out[0] = (byte) 0xFF;
        out[1] = (byte) 0xF1;
        out[2] = (byte) (((objectType - 1) << 6) | (frequencyIndex << 2) | (channels >> 2));
        out[3] = (byte) (((channels & 3) << 6) | (length >> 11));
        out[4] = (byte) (length >> 3);
        out[5] = (byte) (((length & 7) << 5) | 0x1F);
        out[6] = (byte) 0xFC;
        System.arraycopy(payload, 0, out, HEADER_BYTES, payload.length);
        return out;
    }

    /** True when the next frame should open a new chunk (never cuts an empty chunk). */
    static boolean startsNewChunk(long chunkStartUs, long sampleUs, long chunkBytes, int frameBytes,
                                  long maxChunkMs, long maxChunkBytes) {
        if (chunkBytes == 0) return false;
        return sampleUs - chunkStartUs >= maxChunkMs * 1000L || chunkBytes + frameBytes > maxChunkBytes;
    }
}
