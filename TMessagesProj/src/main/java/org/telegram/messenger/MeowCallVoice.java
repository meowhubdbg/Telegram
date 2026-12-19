package org.telegram.messenger;

import org.webrtc.audio.MeowAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * MeowGram call voice changer: real-time pitch shift / robot effect on the
 * outgoing microphone PCM16 samples, before WebRTC sends them.
 *
 * Fixes (audit 2026-12-19, V1/V4/V5/V6): state is per recording session
 * (INSTANCE is only a factory), reset on start/stop/unmute/effect or format
 * change so no audio from a previous call or from before a mute is ever
 * replayed, grain/lag scale with the sample rate (~21ms/~42ms at any rate
 * instead of a fixed sample count), the Hann window is a precomputed table
 * (no Math.cos per sample on the audio thread), and out-of-range buffers
 * are left untouched instead of being half-processed.
 */
public class MeowCallVoice implements MeowAudioProcessor {

    public static final MeowCallVoice INSTANCE = new MeowCallVoice();
    private static volatile int effect = -1; // -1 = not loaded yet

    // Precomputed Hann window, indexed by grain position scaled to 0..1024.
    private static final int HANN_SIZE = 1024;
    private static final float[] HANN = new float[HANN_SIZE + 1];

    static {
        for (int i = 0; i <= HANN_SIZE; i++) {
            HANN[i] = (float) (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / HANN_SIZE));
        }
    }

    private final short[][] ring = new short[2][8192];
    private final long[] inPos = new long[2];
    private final long[] outPos = new long[2];
    private double phase;
    private int lastEffect;
    private int lastSampleRate;
    private int lastChannels;
    private boolean failed;

    private MeowCallVoice() {
    }

    public static void setEffect(int v) {
        effect = v < 0 || v > 3 ? 0 : v;
    }

    public static int getEffect() {
        int e = effect;
        if (e < 0) {
            e = MeowSettings.callVoiceEffect();
            effect = e;
        }
        return e;
    }

    @Override
    public MeowAudioProcessor newSession() {
        return new MeowCallVoice();
    }

    @Override
    public synchronized void onStart() {
        resetLocked();
        failed = false;
    }

    @Override
    public synchronized void onStop() {
        resetLocked();
    }

    @Override
    public synchronized void reset() {
        resetLocked();
    }

    private void resetLocked() {
        Arrays.fill(ring[0], (short) 0);
        Arrays.fill(ring[1], (short) 0);
        inPos[0] = inPos[1] = 0;
        outPos[0] = outPos[1] = 0;
        phase = 0;
    }

    @Override
    public synchronized void process(ByteBuffer buffer, int bytes, int sampleRate, int channels) {
        int e = getEffect();
        // V6: reject anything we cannot process exactly; never half-process.
        if (failed || buffer == null || bytes < 2 || bytes > buffer.capacity()
                || channels < 1 || channels > 2
                || sampleRate < 4000 || sampleRate > 192000) {
            return;
        }
        if (e != lastEffect || sampleRate != lastSampleRate || channels != lastChannels) {
            // V1: effect / Bluetooth sample-rate / channel switch mid-call
            // must not read samples buffered under the old settings.
            resetLocked();
            lastEffect = e;
            lastSampleRate = sampleRate;
            lastChannels = channels;
        }
        if (e == 0) {
            return;
        }
        ByteOrder oldOrder = buffer.order();
        buffer.order(ByteOrder.nativeOrder());
        try {
            int frames = bytes / (2 * channels);
            if (e == 3) {
                double step = 2.0 * Math.PI * 45.0 / sampleRate;
                for (int i = 0; i < frames; i++) {
                    double mod = 0.25 + 0.75 * Math.sin(phase);
                    phase += step;
                    if (phase > 2.0 * Math.PI) {
                        phase -= 2.0 * Math.PI;
                    }
                    for (int ch = 0; ch < channels; ch++) {
                        int idx = (i * channels + ch) * 2;
                        int sample = buffer.getShort(idx);
                        int out = (int) (sample * mod);
                        buffer.putShort(idx, (short) Math.max(-32768, Math.min(32767, out)));
                    }
                }
                return;
            }
            double ratio = e == 1 ? 1.45 : 0.70;
            // V4: ~21ms grain, ~42ms lag at ANY sample rate (was a fixed
            // 1024/2048 samples: 42ms at 48kHz but 256ms at 8kHz).
            final int grain = Math.max(64, Math.min(2048, sampleRate * 21 / 1000));
            final int lag = grain * 2;
            final int half = grain / 2;
            for (int ch = 0; ch < channels; ch++) {
                for (int i = 0; i < frames; i++) {
                    ring[ch][(int) (inPos[ch] & (ring[ch].length - 1))] =
                            buffer.getShort((i * channels + ch) * 2);
                    inPos[ch]++;
                }
                for (int i = 0; i < frames; i++) {
                    long pos = outPos[ch]++;
                    double value = 0;
                    for (int g = 0; g < 2; g++) {
                        long grainStart = (pos / half - g) * half;
                        long grainPos = pos - grainStart;
                        if (grainPos < 0 || grainPos >= grain) {
                            continue;
                        }
                        double window = HANN[(int) (grainPos * HANN_SIZE / grain)];
                        double srcPos = (grainStart - lag) + grainPos * ratio;
                        long srcIndex = (long) Math.floor(srcPos);
                        double frac = srcPos - srcIndex;
                        double a = sampleAt(ch, srcIndex);
                        double b = sampleAt(ch, srcIndex + 1);
                        value += window * (a + (b - a) * frac);
                    }
                    buffer.putShort((i * channels + ch) * 2,
                            (short) Math.max(-32768, Math.min(32767, (int) Math.round(value))));
                }
            }
        } catch (Throwable t) {
            // Never send a half-processed buffer (V5): silence this buffer
            // and disable the effect for the rest of this recording.
            failed = true;
            try {
                for (int i = 0; i + 1 < bytes; i += 2) {
                    buffer.putShort(i, (short) 0);
                }
            } catch (Throwable ignored) {
            }
        } finally {
            buffer.order(oldOrder);
        }
    }

    private double sampleAt(int ch, long index) {
        if (index < 0 || index >= inPos[ch] || inPos[ch] - index > ring[ch].length) {
            return 0;
        }
        return ring[ch][(int) (index & (ring[ch].length - 1))];
    }
}
