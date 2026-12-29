package app.codezero.glideplus;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;

public final class Probe extends Instrumentation {
  final StringBuilder results = new StringBuilder();

  void check(boolean ok, String s) {
    results.append(ok ? "PASS " : "FAIL ").append(s).append("\n");
    Bundle r = new Bundle();
    r.putString("stream", "\n" + (ok ? "PASS " : "FAIL ") + s + "\n");
    sendStatus(0, r);
    if (!ok) throw new AssertionError(s);
  }

  boolean waitFor(BooleanSupplier ready, int sec) {
    long deadline = SystemClock.elapsedRealtime() + sec * 1000L;
    do {
      AtomicBoolean yes = new AtomicBoolean();
      runOnMainSync(() -> yes.set(ready.getAsBoolean()));
      if (yes.get()) return true;
      SystemClock.sleep(700);
    } while (SystemClock.elapsedRealtime() < deadline);
    return false;
  }

  static View with(View root, String text) {
    if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return root;
    if (root instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
        View v = with(((ViewGroup) root).getChildAt(i), text);
        if (v != null) return v;
      }
    return null;
  }

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    start();
  }

  @Override
  public void onStart() {
    Bundle b = new Bundle();
    try {
      Context c = getTargetContext();
      if (Vault.has(c)) throw new AssertionError("Use an empty emulator only");
      MainActivity a =
          (MainActivity)
              startActivitySync(
                  new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      check(a != null && waitFor(() -> MainActivity.visible != null, 35), "MainActivity resumed");
      View root = a.getWindow().getDecorView();
      check(
          waitFor(() -> with(root, "Settings") != null && with(root, "Go") != null, 10),
          "Home controls rendered");
      String test = UUID.randomUUID().toString();
      Vault.save(c, test);
      boolean secure =
          test.equals(Vault.get(c)) && !Vault.prefs(c).getString("key", "").equals(test);
      Vault.remove(c);
      check(secure && !Vault.has(c), "Android Keystore round trip and removal");
      check(
          Apps.resolve(c, new Action("open", "YouTube")) != null,
          "YouTube launch request resolves to an intent");
      check(waitFor(() -> Pilot.current != null, 90), "Accessibility connected");
      Vault.prefs(c)
          .edit()
          .putBoolean("mic", false)
          .putBoolean("askedNotif", true)
          .putBoolean("auto", false)
          .putBoolean("guide", false)
          .commit();
      runOnMainSync(
          () -> {
            a.refresh();
            View v = with(root, "Start local session");
            if (v != null) v.performClick();
          });
      check(
          waitFor(
              () ->
                  Session.current != null
                      && Session.current.bar != null
                      && Session.current.bar.panel.isAttachedToWindow(),
              45),
          "Foreground service and overlay attached");
      Session s = Session.current;
      runOnMainSync(
          () -> {
            s.bar.compact(true);
            s.bar.compact(false);
            s.bar.keyboard(true);
            s.bar.field.setText("Open Orchid Fixture");
            s.bar.send();
          });
      check(
          waitFor(
              () -> {
                Page p = Pilot.current.inspect();
                return p != null
                    && p.pkg.equals("app.codezero.glideqa")
                    && p.find("Search") != null;
              },
              70),
          "Floating command opened fixture and found Search");
      CountDownLatch shot = new CountDownLatch(1);
      AtomicBoolean image = new AtomicBoolean();
      runOnMainSync(
          () -> {
            Page p = Pilot.current.inspect();
            if (p != null)
              Pilot.current.capture(
                  p,
                  jpg -> {
                    image.set(jpg != null && jpg.startsWith("/9j/"));
                    shot.countDown();
                  });
          });
      check(shot.await(50, TimeUnit.SECONDS) && image.get(), "Window captured and JPEG encoded");
      runOnMainSync(() -> s.submit("circle Search"));
      check(waitFor(() -> s.bar.mark.isAttachedToWindow(), 22), "Circle overlay attached");
      runOnMainSync(() -> s.submit("tap Send"));
      check(
          waitFor(() -> s.status.contains("yourself") && s.pending == null, 10),
          "Manual handoff on Send");
      runOnMainSync(() -> s.submit("tap Search"));
      check(waitFor(() -> s.pending != null, 10), "Review required");
      runOnMainSync(() -> s.confirm(true));
      check(
          waitFor(
              () -> {
                Page p = Pilot.current.inspect();
                return p != null && p.find("Search activated") != null;
              },
              40),
          "Confirmed accessibility click reached the target");
      runOnMainSync(() -> s.submit("type Orchid text"));
      check(waitFor(() -> s.pending != null, 10), "Text review required");
      runOnMainSync(() -> s.confirm(true));
      check(
          waitFor(
              () -> {
                Page p = Pilot.current.inspect();
                return p != null && p.find("Orchid text") != null;
              },
              35),
          "Text replacement verified");
      runOnMainSync(() -> { s.auto = true; s.submit("tap Search"); });
      check(waitFor(() -> !s.busy && s.pending == null && s.status.contains("Activated"), 15), "Hands-free semantic click without confirmation");
      runOnMainSync(() -> s.submit("type Copper note"));
      check(waitFor(() -> !s.busy && s.pending == null && Pilot.current.inspect() != null && Pilot.current.inspect().find("Copper note") != null, 20), "Hands-free text edit verified");
      runOnMainSync(() -> s.submit("copy text"));
      check(waitFor(() -> !s.busy && s.copiedText.equals("Copper note"), 15), "Exact text copied");
      runOnMainSync(() -> s.submit("type Another note"));
      check(waitFor(() -> !s.busy && Pilot.current.inspect() != null && Pilot.current.inspect().find("Another note") != null, 20), "Destination changed");
      runOnMainSync(() -> s.submit("paste"));
      check(waitFor(() -> !s.busy && s.pending == null && Pilot.current.inspect() != null && Pilot.current.inspect().find("Copper note") != null, 20), "Hands-free paste exact original text");
      runOnMainSync(() -> s.submit("tap Send"));
      check(waitFor(() -> s.status.contains("yourself") && s.pending == null, 10), "Hands-free still blocks final Send");
      runOnMainSync(() -> s.submit("Open Orchid Scroll Fixture"));
      check(waitFor(() -> Pilot.current.inspect() != null && Pilot.current.inspect().find("Scroll position 0") != null, 30), "Opened independent scroll fixture");
      runOnMainSync(() -> s.bar.compact(true));
      runOnMainSync(() -> s.submit("scroll down"));
      check(waitFor(() -> {
        Page p = Pilot.current.inspect();
        return !s.busy && p != null && p.nodes.stream().anyMatch(e -> e.label.matches("Scroll position [1-9][0-9]*"));
      }, 25), "Actual positive native scroll offset");
      runOnMainSync(() -> s.bar.compact(false));
      runOnMainSync(() -> s.bar.pause.performClick());
      check(
          waitFor(() -> s.paused && Pilot.current.inspect() == null && !s.micOn, 10),
          "Pause blocks inspection");
      runOnMainSync(() -> s.bar.pause.performClick());
      check(waitFor(() -> !s.paused, 10), "Resume");
      runOnMainSync(() -> s.submit("Stop"));
      check(
          waitFor(() -> Session.current == null && !s.bar.panel.isAttachedToWindow(), 15),
          "Stop detached overlay");
      b.putString("stream", "\nDevice checks passed.\n");
      finish(Activity.RESULT_OK, b);
    } catch (Throwable e) {
      b.putString("stream", "\n" + android.util.Log.getStackTraceString(e));
      finish(Activity.RESULT_CANCELED, b);
    }
  }
}
