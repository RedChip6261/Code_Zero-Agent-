package app.codezero.glideplus;

import android.content.*;
import android.os.Bundle;
import android.speech.*;
import java.util.ArrayList;

final class LocalVoice implements RecognitionListener {
  final Session s;
  SpeechRecognizer recognizer;
  int attempts;

  LocalVoice(Session owner) {
    s = owner;
  }

  void start() {
    if (s.paused || s.ended || !s.micOn || s.bar.editing) return;
    try {
      if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(s)) {
        fail("No local speech service. Use Type or connect Gemini.");
        return;
      }
      if (recognizer == null) {
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(s);
        recognizer.setRecognitionListener(this);
      }
      Intent i =
          new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
              .putExtra(
                  RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
              .putExtra(
                  RecognizerIntent.EXTRA_LANGUAGE,
                  s.pref.getInt("lang", 0) == 1 ? "te-IN" : "en-IN")
              .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
      recognizer.startListening(i);
    } catch (RuntimeException ex) {
      fail("Local recognition unavailable. Use Type.");
    }
  }

  void again(int ms) {
    s.ui.postDelayed(
        () -> {
          if (s.voice == this) start();
        },
        ms);
  }

  void fail(String reason) {
    s.micOn = false;
    close();
    s.show(reason);
  }

  public void onReadyForSpeech(Bundle params) {
    attempts = 0;
  }

  public void onBeginningOfSpeech() {}

  public void onRmsChanged(float rms) {}

  public void onBufferReceived(byte[] b) {}

  public void onEndOfSpeech() {}

  public void onPartialResults(Bundle b) {}

  public void onEvent(int type, Bundle params) {}

  public void onResults(Bundle b) {
    if (s.voice != this || s.ended || !s.micOn) return;
    ArrayList<String> words = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
    if (words != null && !words.isEmpty()) s.submit(words.get(0));
    again(450);
  }

  public void onError(int code) {
    if (s.voice != this || s.ended || !s.micOn) return;
    if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
      again(400);
    else if (++attempts < 3 && code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) again(1100);
    else fail("Local voice unavailable (" + code + "). Check language downloads or use Type.");
  }

  void close() {
    if (s.voice == this) s.voice = null;
    if (recognizer != null) {
      recognizer.cancel();
      recognizer.destroy();
      recognizer = null;
    }
  }
}
