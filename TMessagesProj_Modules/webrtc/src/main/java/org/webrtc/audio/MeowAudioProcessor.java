package org.webrtc.audio;

import java.nio.ByteBuffer;

/** MeowGram hook: in-place processing of recorded PCM16 samples before they are sent. */
public interface MeowAudioProcessor {
  void process(ByteBuffer buffer, int bytes, int sampleRate, int channels);
}
