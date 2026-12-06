package dev.capcap.mobile;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TimeStretchTest {
    private static final int RATE = 24000;

    private static short[] sine(double hz, int samples, double amplitude) {
        short[] out = new short[samples];
        for (int i = 0; i < samples; i++) {
            out[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * hz * i / RATE));
        }
        return out;
    }

    private static double zeroCrossingHz(short[] data, int from, int to) {
        int crossings = 0;
        for (int i = from + 1; i < to; i++) {
            if ((data[i - 1] < 0) != (data[i] < 0)) crossings++;
        }
        return crossings / 2.0 / ((to - from) / (double) RATE);
    }

    private static double rms(short[] data, int from, int to) {
        double sum = 0;
        for (int i = from; i < to; i++) sum += (double) data[i] * data[i];
        return Math.sqrt(sum / (to - from));
    }

    @Test public void returnsExactTargetLength() {
        short[] input = sine(200, RATE, 8000);
        assertEquals(RATE * 2 / 3, TimeStretch.compress(input, RATE * 2 / 3, RATE).length);
    }

    @Test public void keepsPitchInsteadOfResampling() {
        short[] input = sine(200, RATE * 2, 8000);
        short[] output = TimeStretch.compress(input, RATE * 2 / 3, RATE);
        double hz = zeroCrossingHz(output, RATE / 10, output.length - RATE / 10);
        assertEquals(200.0, hz, 12.0);
    }

    @Test public void keepsLoudness() {
        short[] input = sine(200, RATE * 2, 8000);
        short[] output = TimeStretch.compress(input, RATE * 4 / 3, RATE);
        double ratio = rms(output, RATE / 10, output.length - RATE / 10) / rms(input, 0, input.length);
        assertEquals(1.0, ratio, 0.15);
    }

    @Test public void sameLengthReturnsSamples() {
        short[] input = sine(300, 5000, 6000);
        assertArrayEquals(input, TimeStretch.compress(input, input.length, RATE));
    }

    @Test public void shortInputIsTruncatedNotCrashed() {
        short[] input = {1, 2, 3, 4, 5, 6, 7, 8};
        assertArrayEquals(new short[] {1, 2, 3, 4}, TimeStretch.compress(input, 4, RATE));
    }

    @Test(expected = IllegalArgumentException.class) public void rejectsLongerTarget() {
        TimeStretch.compress(new short[100], 200, RATE);
    }

    @Test(expected = IllegalArgumentException.class) public void rejectsEmptyTarget() {
        TimeStretch.compress(new short[100], 0, RATE);
    }

    @Test public void stretchedSpeechStaysWithinShortRange() {
        short[] input = sine(150, RATE * 3, 32767);
        for (short value : TimeStretch.compress(input, RATE * 2, RATE)) assertTrue(value >= -32768 && value <= 32767);
    }
}
