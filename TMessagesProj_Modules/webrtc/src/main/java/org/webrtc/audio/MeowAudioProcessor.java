package org.webrtc.audio;

import java.nio.ByteBuffer;

/** MeowGram hook: in-place processing of recorded PCM16 samples before they are sent. */
public interface MeowAudioProcessor {
  void process(ByteBuffer buffer, int bytes, int sampleRate, int channels);

  /**
   * A fresh processor with its own state for one recording session, so two
   * simultaneous recordings never share buffers (audit V5). The installed
   * instance acts as a factory; sessions share only global settings.
   */
  default MeowAudioProcessor newSession() {
    return this;
  }

  /** Recording started: drop any state from a previous call (audit V1). */
  default void onStart() {}

  /** Recording stopped: drop state so nothing leaks into the next call. */
  default void onStop() {}

  /** Mute toggled off / effect or format changed: forget buffered audio. */
  default void reset() {}
}
