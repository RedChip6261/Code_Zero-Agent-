package app.codezero.glideplus;

import static android.Manifest.permission.RECORD_AUDIO;

import android.app.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.WindowManager;

/** Visible permission flow for a session originally started with keyboard input. */
public final class Microphone extends Activity {
  private Session owner;

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    owner = Session.current;
    if (owner == null || owner.paused || owner.ended) {
      finish();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("Turn on the microphone?")
        .setMessage(
            owner.cloud
                ? "Glide will send live microphone audio to Google Gemini for this session. Tap"
                      + " Mute to stop listening."
                : "On-device speech recognition will listen for commands. Tap Mute to stop"
                      + " listening.")
        .setPositiveButton(
            "Turn on",
            (d, i) -> {
              if (checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) enable();
              else requestPermissions(new String[] {RECORD_AUDIO}, 79);
            })
        .setOnCancelListener(d -> finish())
        .setNegativeButton("Keep typing", (d, i) -> finish())
        .show();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
    super.onRequestPermissionsResult(code, names, grants);
    if (code == 79 && checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
      getWindow().getDecorView().post(this::enable);
    else finish();
  }

  private void enable() {
    if (owner == Session.current
        && owner != null
        && !owner.paused
        && !owner.ended
        && !owner.micOn) {
      try {
        owner.allowMic = true;
        owner.notifyRunning();
        owner.toggleMic();
      } catch (RuntimeException e) {
        owner.allowMic = false;
        owner.micOn = false;
        owner.show("Microphone unavailable. Type or restart Glide with mic enabled.");
      }
    }
    finish();
  }
}
