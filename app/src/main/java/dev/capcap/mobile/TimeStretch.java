package dev.capcap.mobile;

/** Shortens mono 16-bit speech to an exact length without raising its pitch (WSOLA). */
final class TimeStretch {
    private static final double FRAME_SECONDS = 0.030;
    private static final double SEARCH_SECONDS = 0.010;

    private TimeStretch() {}

    static short[] compress(short[] input, int targetLength, int rate) {
        if (input == null || targetLength <= 0 || targetLength > input.length || rate <= 0) {
            throw new IllegalArgumentException("Độ dài đích không hợp lệ");
        }
        if (targetLength == input.length) return input.clone();

        int frame = Math.max(64, (int) (rate * FRAME_SECONDS)) & ~1;
        if (input.length < frame * 3) {
            short[] cut = new short[targetLength];
            System.arraycopy(input, 0, cut, 0, targetLength);
            return cut;
        }

        int hop = frame / 2;
        int search = Math.max(8, (int) (rate * SEARCH_SECONDS));
        double analysisHop = hop * (double) input.length / targetLength;
        float[] window = new float[frame];
        for (int i = 0; i < frame; i++) {
            window[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / frame));
        }

        int length = targetLength + frame;
        float[] sum = new float[length];
        float[] weight = new float[length];
        int previous = 0;
        int lastStart = input.length - frame;

        for (int k = 0; (long) k * hop < targetLength; k++) {
            int position;
            if (k == 0) {
                position = 0;
            } else {
                int nominal = (int) Math.min(lastStart, Math.round(k * analysisHop));
                position = nominal;
                int follow = previous + hop;
                if (follow + hop <= input.length) {
                    long best = Long.MIN_VALUE;
                    int from = Math.max(0, nominal - search);
                    int to = Math.min(lastStart, nominal + search);
                    for (int candidate = from; candidate <= to; candidate++) {
                        long score = 0;
                        for (int i = 0; i < hop; i += 2) score += (long) input[follow + i] * input[candidate + i];
                        if (score > best) {
                            best = score;
                            position = candidate;
                        }
                    }
                }
            }
            int out = k * hop;
            for (int i = 0; i < frame && out + i < length; i++) {
                sum[out + i] += input[position + i] * window[i];
                weight[out + i] += window[i];
            }
            previous = position;
        }

        short[] result = new short[targetLength];
        for (int i = 0; i < targetLength; i++) {
            float value = weight[i] > 1e-3f ? sum[i] / weight[i] : 0f;
            result[i] = (short) Math.max(-32768, Math.min(32767, Math.round(value)));
        }
        return result;
    }
}
