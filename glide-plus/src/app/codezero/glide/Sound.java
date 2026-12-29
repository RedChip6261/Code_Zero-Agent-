package app.codezero.glideplus;

import android.media.*;
import android.media.audiofx.*;
import android.util.Base64;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

final class Sound {
  private volatile boolean closed, record;
  private volatile AudioRecord mic;
  private volatile AudioTrack speaker;
  private final AtomicInteger epoch = new AtomicInteger();
  private final ArrayBlockingQueue<byte[]> out = new ArrayBlockingQueue<>(150);
  private Thread writer;
  private final Runnable error;

  Sound(Runnable error) {
    this.error = error;
  }

  void listen(Live live) {
    if (record || closed) return;
    record = true;
    int token = epoch.incrementAndGet();
    new Thread(
            () -> {
              AudioRecord r = null;
              AcousticEchoCanceler aec = null;
              NoiseSuppressor ns = null;
              try {
                int min =
                    AudioRecord.getMinBufferSize(
                        16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                r =
                    new AudioRecord(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        16000,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(min * 2, 12800));
                if (r.getState() != AudioRecord.STATE_INITIALIZED)
                  throw new IllegalStateException();
                if (closed || token != epoch.get()) return;
                mic = r;
                try {
                  aec = AcousticEchoCanceler.create(r.getAudioSessionId());
                  if (aec != null) aec.setEnabled(true);
                  ns = NoiseSuppressor.create(r.getAudioSessionId());
                  if (ns != null) ns.setEnabled(true);
                } catch (RuntimeException ignored) {
                }
                r.startRecording();
                if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                  throw new IllegalStateException();
                byte[] chunk = new byte[2560];
                while (record && !closed && token == epoch.get()) {
                  int n = r.read(chunk, 0, chunk.length);
                  if (n <= 0) throw new IllegalStateException();
                  if (record && !closed && token == epoch.get()) live.pcm(chunk, n);
                }
              } catch (RuntimeException e) {
                if (!closed && token == epoch.get()) {
                  record = false;
                  error.run();
                }
              } finally {
                if (aec != null) aec.release();
                if (ns != null) ns.release();
                if (r != null) r.release();
                if (mic == r) mic = null;
              }
            },
            "glide-in")
        .start();
  }

  void mute() {
    record = false;
    epoch.incrementAndGet();
    AudioRecord r = mic;
    if (r != null)
      try {
        r.stop();
      } catch (RuntimeException ignored) {
      }
  }

  void play(String data) {
    if (closed) return;
    try {
      if (!out.offer(Base64.decode(data, Base64.DEFAULT))) {
        flush();
        return;
      }
    } catch (IllegalArgumentException e) {
      return;
    }
    if (writer != null) return;
    writer =
        new Thread(
            () -> {
              AudioTrack s = null;
              try {
                int n =
                    AudioTrack.getMinBufferSize(
                        24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                s =
                    new AudioTrack.Builder()
                        .setAudioAttributes(
                            new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .setAudioFormat(
                            new AudioFormat.Builder()
                                .setSampleRate(24000)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(Math.max(n * 2, 14400))
                        .build();
                speaker = s;
                s.play();
                while (!closed) {
                  byte[] b = out.take();
                  if (!closed) s.write(b, 0, b.length);
                }
              } catch (InterruptedException | RuntimeException ignored) {
              } finally {
                speaker = null;
                if (s != null) s.release();
              }
            },
            "glide-out");
    writer.start();
  }

  void flush() {
    out.clear();
    AudioTrack s = speaker;
    if (s != null)
      try {
        s.pause();
        s.flush();
        if (!closed) s.play();
      } catch (RuntimeException ignored) {
      }
  }

  void close() {
    closed = true;
    mute();
    flush();
    if (writer != null) writer.interrupt();
  }
}
