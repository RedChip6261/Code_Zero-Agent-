package app.codezero.glideplus;

import static android.Manifest.permission.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.codezero.glideplus.UI.*;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Activity {
  static MainActivity visible;

  static void refreshIfVisible() {
    if (visible != null) visible.refresh();
  }

  private SharedPreferences pref;
  private TextView engine, headline, summary, primary, access, modeHint, localHint, privacy;
  private EditText task;
  private Switch voice, share;
  private Orbit orbit;
  private boolean updating;
  private String queued = "";

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    pref = Vault.prefs(this);
    LinearLayout root = page(this), top = row(this);
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.glide);
    sized(top, logo, 34, 34, 0);
    space(top, 9);
    flex(top, label(this, "Glide", 24, TEXT, true), WRAP_CONTENT);
    TextView settings =
        soft(
            this,
            "Settings",
            () -> {
              if (Session.current != null) {
                toast(this, "Stop Glide before changing settings.");
                return;
              }
              startActivity(new Intent(this, Preferences.class));
            });
    sized(top, settings, 94, 44, 0);
    add(root, top, 0);
    orbit = new Orbit(this);
    sized(
        root,
        orbit,
        MATCH_PARENT,
        getResources().getConfiguration().screenHeightDp < 740 ? 139 : 185,
        8);
    engine = center(tag(this, ""));
    add(root, engine, 0);
    headline = center(label(this, "", 26, TEXT, true));
    add(root, headline, 8);
    summary = center(sub(this, ""));
    add(root, summary, 8);
    primary = button(this, "Start", ACCENT, INK, this::startOrStop);
    primary.setTextSize(18);
    primary.setMinHeight(dp(this, 56));
    add(root, primary, 20);
    LinearLayout tray = panel(this);
    add(root, tray, 14);
    LinearLayout first = row(this);
    modeHint = label(this, "", 15, TEXT, true);
    flex(first, modeHint, WRAP_CONTENT);
    access =
        button(
            this,
            "",
            HI,
            ACCENT,
            () -> {
              if (Pilot.current == null) access(this);
              else toast(this, "Glide controls are connected.");
            });
    access.setTextSize(13);
    sized(first, access, WRAP_CONTENT, 40, 0);
    add(tray, first, 0);
    voice = toggle(this, "Use microphone", pref.getBoolean("mic", true));
    add(tray, voice, 5);
    share = toggle(this, "Share app screen", false);
    add(tray, share, 0);
    voice.setOnCheckedChangeListener(
        (v, on) -> {
          if (!updating) {
            pref.edit().putBoolean("mic", on).apply();
            refresh();
          }
        });
    share.setOnCheckedChangeListener(
        (v, on) -> {
          if (!updating) refresh();
        });
    privacy = sub(this, "");
    privacy.setTextSize(13);
    add(tray, privacy, 3);
    localHint = tag(this, "QUICK COMMAND");
    add(root, localHint, 22);
    LinearLayout entry = row(this);
    task = edit(this, "Open YouTube");
    flex(entry, task, 50);
    space(entry, 8);
    sized(entry, soft(this, "Go", this::submit), 56, 50, 0);
    add(root, entry, 9);
    enter(task, this::submit);
    add(
        root,
        sub(
            this,
            "Try “YouTube ఓపెన్ చేయి” or “Open camera”. Go can launch an app without a session."),
        10);
  }

  @Override
  protected void onResume() {
    super.onResume();
    visible = this;
    refresh();
  }

  @Override
  protected void onPause() {
    if (visible == this) visible = null;
    super.onPause();
  }

  @Override
  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    refresh();
  }

  private boolean cloud() {
    return Vault.has(this) && pref.getBoolean("live", true);
  }

  private boolean onboarding() {
    return Pilot.current == null && !Vault.has(this) && pref.getBoolean("live", true);
  }

  void refresh() {
    updating = true;
    boolean live = cloud(), bound = Pilot.current != null, first = onboarding();
    Session s = Session.current;
    boolean run = s != null && !s.ended;
    orbit.active(run && !s.paused);
    engine.setText(
        run ? s.badge() : first ? "VOICE  +  SCREEN" : (live ? "GEMINI LIVE" : "ON DEVICE"));
    headline.setText(
        run
            ? (s.paused
                ? "Your turn"
                : s.connecting ? "Connecting…" : s.micOn ? "Listening" : "Ready for text")
            : first ? "Meet Glide" : (live ? "Ready when you are" : "Try it locally"));
    summary.setText(
        run
            ? s.status
            : (!Session.last.isEmpty()
                ? Session.last
                : first
                    ? "Connect Gemini for live help in Telugu and English."
                    : live
                        ? "Speak or type in Telugu and English."
                        : "Add your Gemini key in Settings for live help."));
    primary.setText(
        run
            ? "Stop session"
            : first
                ? "Connect Gemini"
                : !bound ? "Set up controls" : live ? "Start session" : "Start local session");
    tint(primary, run ? RED : ACCENT, INK);
    modeHint.setText(pref.getBoolean("guide", false) ? "Guide only" : "Assist mode");
    access.setText(bound ? "Controls on" : "Enable controls");
    tint(access, HI, bound ? MINT : ACCENT);
    share.setVisibility(live ? View.VISIBLE : View.GONE);
    voice.setEnabled(!run);
    share.setEnabled(!run);
    if (run) {
      share.setChecked(s.sharing);
      voice.setChecked(s.micOn);
    } else voice.setChecked(pref.getBoolean("mic", true));
    privacy.setText(
        live
            ? "Google receives requests"
                + (voice.isChecked() ? ", mic audio" : "")
                + (share.isChecked() ? " and app images and labels each second" : "")
                + ". Avoid private content. Stop ends sharing."
            : "Local commands stay on this phone. Voice needs an installed on-device speech"
                + " model.");
    localHint.setText(run ? "SESSION COMMAND" : "QUICK COMMAND");
    updating = false;
  }

  void submit() {
    String q = task.getText().toString().trim();
    if (q.isEmpty()) return;
    hide(task);
    task.setText("");
    if (Session.current != null) {
      Session.current.submit(q);
      return;
    }
    Action a = Action.parse(q);
    if (a != null && a.valid() && (a.op.equals("open") || a.op.equals("search_youtube"))) {
      Session.last = Apps.launch(this, a);
      refresh();
      return;
    }
    if (Pilot.current == null) {
      task.setText(q);
      access(this);
      return;
    }
    queued = q;
    startOrStop();
  }

  private void startOrStop() {
    if (Session.current != null) {
      Session.stopNow("Session ended.");
      return;
    }
    if (onboarding()) {
      startActivity(new Intent(this, Preferences.class));
      return;
    }
    if (Pilot.current == null) {
      access(this);
      return;
    }
    if (voice.isChecked()
        && checkSelfPermission(RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[] {RECORD_AUDIO, POST_NOTIFICATIONS}, 41);
      return;
    }
    if (!pref.getBoolean("askedNotif", false)
        && checkSelfPermission(POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[] {POST_NOTIFICATIONS}, 42);
      return;
    }
    begin();
  }

  @Override
  public void onRequestPermissionsResult(int req, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(req, permissions, results);
    if (req != 41 && req != 42) return;
    pref.edit().putBoolean("askedNotif", true).apply();
    if (req == 41 && checkSelfPermission(RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      voice.setChecked(false);
      toast(this, "Mic unavailable. Starting in typing mode.");
    }
    getWindow().getDecorView().post(this::begin);
  }

  private void begin() {
    if (isFinishing() || Pilot.current == null || Session.current != null) return;
    if (cloud()) {
      String msg =
          "Your requests and preferences"
              + (voice.isChecked() ? ", live microphone audio" : "")
              + (share.isChecked() ? ", active app images and visible controls" : "")
              + " go to Google Gemini. "
              + (share.isChecked()
                  ? "Images can include personal information. "
                  : "Screen sharing is off. ")
              + "Google may use free-tier inputs to improve its products. Your API plan and limits"
              + " apply. Keep private apps closed. Stop or lock your phone to end.";
      new AlertDialog.Builder(this)
          .setTitle(share.isChecked() ? "Share this session?" : "Start Gemini Live?")
          .setMessage(msg)
          .setPositiveButton("Start", (d, i) -> launch())
          .setNegativeButton("Cancel", (d, i) -> queued = "")
          .setOnCancelListener(d -> queued = "")
          .show();
    } else launch();
  }

  void launch() {
    Session.last = "";
    Intent i =
        new Intent(this, Session.class)
            .putExtra("live", cloud())
            .putExtra("mic", voice.isChecked())
            .putExtra("share", cloud() && share.isChecked())
            .putExtra("task", queued);
    queued = "";
    try {
      startForegroundService(i);
    } catch (RuntimeException e) {
      toast(this, "Could not start. Check microphone and background permissions.");
    }
  }

  void minimize() {
    if (!isFinishing() && hasWindowFocus()) moveTaskToBack(true);
  }
}
