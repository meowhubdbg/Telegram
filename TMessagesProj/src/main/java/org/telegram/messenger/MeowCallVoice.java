package org.telegram.messenger;

import org.webrtc.audio.MeowAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * MeowGram call voice changer: real-time pitch shift / robot effect on the
 * outgoing microphone PCM16 samples, before WebRTC sends them.
 * Same granular overlap-add algorithm as the voice-message effect.
 */
public class MeowCallVoice implements MeowAudioProcessor {

    public static final MeowCallVoice INSTANCE = new MeowCallVoice();
    private static volatile int effect = -1; // -1 = not loaded yet

    private final short[][] ring = new short[2][8192];
    private final long[] inPos = new long[2];
    private final long[] outPos = new long[2];
    private double phase;

    private MeowCallVoice() {
    }

    public static void setEffect(int v) {
        effect = v < 0 || v > 3 ? 0 : v;
    }

    @Override
    public void process(ByteBuffer buffer, int bytes, int sampleRate, int channels) {
        int e = effect;
        if (e < 0) {
            e = MeowSettings.callVoiceEffect();
            effect = e;
        }
        if (e == 0 || bytes < 2 || channels < 1) {
            return;
        }
        if (channels > 2) {
            channels = 2;
        }
        buffer.order(ByteOrder.nativeOrder());
        int frames = bytes / (2 * channels);
        if (e == 3) {
            double step = 2.0 * Math.PI * 45.0 / Math.max(8000, sampleRate);
            for (int i = 0; i < frames; i++) {
                double ringMod = Math.sin(phase);
                phase += step;
                for (int ch = 0; ch < channels; ch++) {
                    int idx = (i * channels + ch) * 2;
                    int sample = buffer.getShort(idx);
                    int out = (int) (sample * (0.35 + 0.65 * ringMod));
                    buffer.putShort(idx, (short) Math.max(-32768, Math.min(32767, out)));
                }
            }
            return;
        }
        double ratio = e == 1 ? 1.5 : 0.66;
        final int grain = 1024;
        final int lag = 2048;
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
                    long grainStart = (pos / (grain / 2) - g) * (grain / 2);
                    long grainPos = pos - grainStart;
                    if (grainPos < 0 || grainPos >= grain) {
                        continue;
                    }
                    double window = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * grainPos / grain);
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
    }

    private double sampleAt(int ch, long index) {
        if (index < 0 || index >= inPos[ch] || inPos[ch] - index > ring[ch].length) {
            return 0;
        }
        return ring[ch][(int) (index & (ring[ch].length - 1))];
    }
}
