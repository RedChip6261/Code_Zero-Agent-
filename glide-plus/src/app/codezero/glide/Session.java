package app.codezero.glideplus;

import static app.codezero.glideplus.UI.*;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

public final class Session extends Service implements Live.Listener {
  static Session current;
  static String last = "";
  final Handler ui = new Handler(Looper.getMainLooper());
  SharedPreferences pref;
  Pilot pilot;
  Bar bar;
  Live live;
  Sound sound;
  LocalVoice voice;
  boolean cloud, sharing, allowMic, micOn, paused, ended, connecting, guide, auto, speak;
  boolean capturing, registered, busy;
  int delay, generation, steps, frame, frameSerial;
  long frameAt, authorizedUntil, ownUntil, holdUntil;
  String status = "", queued = "", heard = "", answer = "", copiedText = "";
  Runnable pending;
  Consumer<String> completion;
  final Set<String> seen = new HashSet<>();

  static long now() {
    return SystemClock.elapsedRealtime();
  }

  private final BroadcastReceiver lock =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
          end("Screen off. Session ended.");
        }
      };
  private final Runnable tick =
      new Runnable() {
        @Override
        public void run() {
          if (ended) return;
          if (!pilot.unlocked()) {
            end("Phone locked. Session ended.");
            return;
          }
          if (!paused && !connecting && sharing && !capturing && !bar.editing) capture();
          ui.postDelayed(this, 1100);
        }
      };

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public int onStartCommand(Intent i, int flags, int id) {
    if (i == null || "stop".equals(i.getAction())) {
      end("Session ended.");
      stopSelf();
      return START_NOT_STICKY;
    }
    if (current != null) return START_NOT_STICKY;
    current = this;
    pref = Vault.prefs(this);
    pilot = Pilot.current;
    cloud = i.getBooleanExtra("live", false);
    sharing = cloud && i.getBooleanExtra("share", false);
    allowMic =
        micOn =
            i.getBooleanExtra("mic", false)
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
    queued = i.getStringExtra("task");
    if (queued == null) queued = "";
    guide = pref.getBoolean("guide", false);
    auto = pref.getBoolean("auto", true);
    speak = pref.getBoolean("speak", true);
    delay = new int[] {950, 490, 220}[pref.getInt("speed", 2)];
    try {
      notifyRunning();
      if (pilot == null || !pilot.unlocked()) {
        end("Unlock and enable Glide controls first.");
        return START_NOT_STICKY;
      }
      registerReceiver(lock, new IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED);
      registered = true;
      bar = new Bar(this, pilot);
      GlideTile.refresh(this);
      // Session stays active until Stop, lock, or provider disconnect.
      ui.post(tick);
      if (cloud) connect();
      else ready();
    } catch (Exception e) {
      end("Unable to start. Check Glide controls, microphone and key settings.");
    }
    return START_NOT_STICKY;
  }

  void notifyRunning() {
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel("active", "Glide session", NotificationManager.IMPORTANCE_LOW));
    PendingIntent stop =
        PendingIntent.getService(
            this,
            1,
            new Intent(this, Session.class).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE);
    PendingIntent app =
        PendingIntent.getActivity(
            this, 2, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    Notification n =
        new Notification.Builder(this, "active")
            .setSmallIcon(R.drawable.mark)
            .setContentTitle("Glide is active")
            .setContentText(
                (cloud ? "Gemini Live" : "Local commands")
                    + (sharing ? " • Screen sharing enabled" : "")
                    + " • Tap Stop to end")
            .setOngoing(true)
            .setContentIntent(app)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
            .build();
    startForeground(
        18,
        n,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            | (allowMic ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : 0));
  }

  void connect() throws Exception {
    connecting = true;
    show("Connecting to Gemini…");
    live =
        new Live(
            Vault.get(this),
            Wire.setup(
                pref.getString("model", Wire.MODEL), pref.getString("custom", ""), guide, sharing),
            this);
  }

  @Override
  public void ready() {
    if (ended || paused) return;
    connecting = false;
    if (cloud)
      sound =
          new Sound(
              () ->
                  ui.post(
                      () -> {
                        if (!ended && !paused) {
                          micOn = false;
                          show("Mic unavailable. Use Type or check audio permissions.");
                        }
                      }));
    show(micOn ? "Tell me what to do." : "Tap Type to give a command.");
    if (micOn) listen();
    ui.postDelayed(
        () -> {
          if (ended || paused) return;
          if (MainActivity.visible != null) MainActivity.visible.minimize();
          ui.postDelayed(
              () -> {
                if (!ended && !paused && !queued.isEmpty()) {
                  String t = queued;
                  queued = "";
                  submit(t);
                }
              },
              650);
        },
        320);
  }

  void listen() {
    if (cloud) {
      if (sound != null) sound.listen(live);
    } else {
      voice = new LocalVoice(this);
      voice.start();
    }
  }

  void toggleMic() {
    if (ended || paused || connecting) return;
    if (!allowMic) {
      authorizedUntil = 0;
      cancel("Changing input mode.", true);
      if (bar.editing) bar.keyboard(false);
      try {
        pilot.startActivity(
            new Intent(pilot, Microphone.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      } catch (RuntimeException e) {
        show("Start a new session with Use microphone on.");
      }
      return;
    }
    if (bar.editing) bar.keyboard(false);
    micOn = !micOn;
    if (micOn) {
      show("Listening…");
      listen();
    } else {
      if (sound != null) {
        sound.mute();
        live.send(Wire.obj("realtimeInput", Wire.obj("audioStreamEnd", true)));
      }
      if (voice != null) voice.close();
      show("Mic off. Tap Type or Mic.");
    }
  }

  boolean wasListening;

  void togglePause() {
    if (ended) return;
    if (paused) {
      paused = false;
      micOn = wasListening;
      seen.clear();
      heard = answer = "";
      if (cloud) {
        try {
          connect();
        } catch (Exception e) {
          end("Could not reconnect. Check the saved key.");
        }
      } else ready();
      return;
    }
    wasListening = micOn;
    paused = true;
    micOn = false;
    connecting = false;
    authorizedUntil = 0;
    queued = "";
    cancel("Paused.", false);
    disconnect();
    bar.keyboard(false);
    bar.clear();
    bar.compact(false);
    show("Paused. Resume starts a fresh connection.");
  }

  void disconnect() {
    if (voice != null) voice.close();
    if (live != null) {
      live.close();
      live = null;
    }
    if (sound != null) {
      sound.close();
      sound = null;
    }
    frameSerial++;
    frameAt = 0;
    capturing = false;
  }

  @Override
  public void failed(String reason) {
    end(reason);
  }

  void capture() {
    Page p = pilot.inspect();
    if (p == null) {
      invalidateFrame();
      return;
    }
    capturing = true;
    int token = ++frameSerial;
    pilot.capture(
        p,
        jpg -> {
          if (token != frameSerial || ended || paused) return;
          capturing = false;
          Page after = pilot.inspect();
          if (after == null
              || after.fingerprint != p.fingerprint
              || jpg == null
              || live == null
              || bar.editing) {
            invalidateFrame();
            return;
          }
          if (live.send(Wire.media(false, jpg))) {
            frame = p.fingerprint;
            frameAt = now();
            bar.render();
          }
        });
    ui.postDelayed(
        () -> {
          if (capturing && token == frameSerial) {
            frameSerial++;
            capturing = false;
            invalidateFrame();
          }
        },
        3000);
  }

  void invalidateFrame() {
    frameAt = 0;
    if (bar != null) bar.render();
  }

  boolean fresh(Page page) {
    return page != null && frameAt > 0 && now() - frameAt < 4200 && frame == page.fingerprint;
  }

  String badge() {
    if (paused) return "PAUSED";
    if (connecting) return "CONNECTING";
    return (cloud ? "Gemini" : "Local")
        + (guide ? " • Guide" : "")
        + (sharing ? (frameAt > 0 ? " • Sharing" : " • Hidden") : "")
        + (micOn ? " • Mic" : "");
  }

  void show(String t) {
    status = t;
    if (bar != null) bar.render();
    MainActivity.refreshIfVisible();
  }

  void windowChanged() {
    if (ended || bar == null) return;
    invalidateFrame();
    bar.clear();
  }

  void userActivity() {
    if (now() < ownUntil || ended || paused || bar == null || bar.editing) return;
    holdUntil = now() + 1300;
    if (busy) {
      cancel("User took over.", true);
      show("You took over. Ask again to continue.");
      authorizedUntil = 0;
    }
  }

  void authorize() {
    steps = 0;
    authorizedUntil = now() + 55000;
  }

  void submit(String raw) {
    if (ended) return;
    String q = raw.trim();
    if (q.isEmpty()) return;
    Action action = Action.parse(q);
    if (action != null && action.op.equals("stop")) {
      end("Session ended.");
      return;
    }
    if (paused) {
      show("Tap Resume first.");
      return;
    }
    if (connecting) {
      queued = q;
      show("Connecting. I’ll use your latest request.");
      return;
    }
    cancel("New instruction.", true);
    if (sound != null) sound.flush();
    heard = answer = "";
    authorize();
    holdUntil = 0;
    if (action != null
        && action.valid()
        && (!cloud
            || !Action.VISUAL.contains(action.op)
            || action.op.equals("scroll")
            || action.op.equals("type"))) {
      authorizedUntil = 0;
      execute(action, false, this::show);
    } else if (live != null) {
      show("You • " + tail(q));
      live.send(Wire.text(q));
    } else
      show(
          "Try Open YouTube, scroll down, tap Search or type hello. Add a Gemini key for broader"
              + " requests.");
  }

  static String tail(String t) {
    return t.length() > 250 ? "…" + t.substring(t.length() - 247) : t;
  }

  @Override
  public void receive(JSONObject msg) {
    if (ended || paused || live == null) return;
    if (msg.has("goAway")) show("Gemini will disconnect soon. Stop and restart to continue.");
    if (msg.has("toolCallCancellation")) {
      cancel("Cancelled.", false);
      bar.clear();
      sound.flush();
    }
    JSONObject content = msg.optJSONObject("serverContent");
    if (content != null) {
      if (content.optBoolean("interrupted")) {
        sound.flush();
        cancel("Interrupted.", false);
        heard = answer = "";
        authorizedUntil = 0;
      }
      JSONObject input = content.optJSONObject("inputTranscription");
      if (input != null && micOn) {
        String fragment = input.optString("text");
        if (!fragment.trim().isEmpty()) {
          if (!answer.isEmpty()) {
            answer = "";
            heard = "";
          }
          heard = tail(heard + fragment);
          authorize();
          Action a = Action.parse(heard);
          if (a != null && a.op.equals("stop")) {
            end("Session ended.");
            return;
          }
          if (a != null && a.op.equals("pause")) {
            togglePause();
            return;
          }
          show("You • " + heard);
        }
      }
      JSONObject out = content.optJSONObject("outputTranscription");
      if (out != null) {
        answer = tail(answer + out.optString("text"));
        if (!answer.trim().isEmpty()) show(answer);
      }
      JSONObject turn = content.optJSONObject("modelTurn");
      JSONArray parts = turn == null ? null : turn.optJSONArray("parts");
      if (parts != null)
        for (int j = 0; j < parts.length(); j++) {
          JSONObject part = parts.optJSONObject(j);
          if (part == null) continue;
          JSONObject audio = part.optJSONObject("inlineData");
          if (audio != null && speak && audio.optString("mimeType").startsWith("audio/pcm"))
            sound.play(audio.optString("data"));
          if (part.has("text") && !part.optBoolean("thought") && out == null)
            show(tail(part.optString("text")));
        }
      if (content.optBoolean("turnComplete")) {
        answer = heard = "";
      }
    }
    JSONObject tool = msg.optJSONObject("toolCall");
    if (tool != null) calls(tool.optJSONArray("functionCalls"));
  }

  void calls(JSONArray list) {
    if (list == null || list.length() == 0) return;
    JSONObject fn = list.optJSONObject(0);
    Action a = Wire.action(fn);
    String id = fn == null ? "" : fn.optString("id");
    JSONArray responses = new JSONArray();
    for (int n = 1; n < list.length(); n++) {
      JSONObject extra = list.optJSONObject(n);
      if (extra != null)
        responses.put(
            Wire.result(
                extra.optString("id"), "Not executed. One action per call. Wait for screen."));
    }
    Live connection = live;
    Consumer<String> done =
        result -> {
          if (ended || connection != live) return;
          responses.put(Wire.result(id, result));
          connection.send(Wire.reply(responses));
        };
    if (a == null || !seen.add(id)) {
      done.accept("Invalid or duplicate request.");
      return;
    }
    if (a.op.equals("stop")) {
      end("Session ended.");
      return;
    }
    if (busy || bar.editing || now() < holdUntil || now() > authorizedUntil || ++steps > 12) {
      done.accept("No action. Wait for fresh user instructions.");
      return;
    }
    execute(a, true, done);
  }

  void cancel(String reason, boolean report) {
    generation++;
    busy = false;
    pending = null;
    if (bar != null) bar.dismiss();
    Consumer<String> cb = completion;
    completion = null;
    if (report && cb != null) cb.accept(reason);
  }

  void confirm(boolean yes) {
    Runnable r = pending;
    if (r == null) return;
    pending = null;
    bar.dismiss();
    if (yes) r.run();
    else {
      authorizedUntil = 0;
      cancel("Skipped by user. Do not repeat.", true);
      show("Skipped.");
      bar.clear();
    }
  }

  void execute(Action a, boolean remote, Consumer<String> done) {
    if (!a.valid() || !pilot.unlocked()) {
      done.accept("Invalid request or phone locked.");
      return;
    }
    if (guide && !Action.GUIDE.contains(a.op)) {
      done.accept("Guide only is on. Explain the steps instead.");
      return;
    }
    if (a.op.equals("pause")) {
      togglePause();
      return;
    }
    if (a.op.equals("captions")) {
      bar.theme(a.text);
      done.accept("Caption colors changed.");
      return;
    }
    if (a.op.equals("clear")) {
      bar.clear();
      done.accept("Marks cleared.");
      return;
    }
    boolean visual = Action.VISUAL.contains(a.op);
    if (remote && visual && !sharing) {
      done.accept("Screen sharing is off.");
      return;
    }
    Page p = visual ? pilot.inspect() : null;
    boolean semantic = visual && (Set.of("scroll", "type", "copy", "paste").contains(a.op) || (a.op.equals("tap") && p != null && p.find(a.text) != null));
    if (visual && (p == null || remote && !semantic && !fresh(p))) {
      done.accept("No safe current screen. Wait or ask the user.");
      return;
    }
    Page.Entry target = p == null ? null : p.find(a.text);
    String label = target == null ? null : target.label;
    if ((a.op.equals("tap") || a.op.equals("hold")) && Action.finalStep(a.text)) {
      done.accept("Please complete the final action yourself.");
      return;
    }
    int token = ++generation;
    busy = true;
    completion = done;
    Runnable perform =
        () ->
            ui.postDelayed(
                () -> {
                  if (token != generation || paused || ended) return;
                  if (!pilot.unlocked()) {
                    end("Phone locked.");
                    return;
                  }
                  if (remote && (now() > authorizedUntil || now() < holdUntil)) {
                    cancel("Wait for new user input.", true);
                    return;
                  }
                  Page currentPage = visual ? pilot.inspect() : null;
                  if (visual
                      && (currentPage == null
                          || !currentPage.pkg.equals(p.pkg) || currentPage.window != p.window
                          || (!semantic && (currentPage.fingerprint != p.fingerprint || remote && !fresh(currentPage)))
                          || (semantic && a.op.equals("tap") && (currentPage.find(a.text) == null || !currentPage.find(a.text).bounds.equals(target.bounds))))) {
                    finishAction(token, "Screen changed. Request a fresh target.", false);
                    return;
                  }
                  try {
                    runAction(a, currentPage, token, remote);
                  } catch (RuntimeException e) {
                    finishAction(token, "Android rejected the action.", false);
                  }
                },
                delay);
    if (a.needsCheck(auto, label)) {
      if ((a.op.equals("tap") || a.op.equals("hold") || a.op.equals("drag")) && p != null) {
        if (target != null)
          bar.draw("circle", "", target.bounds.centerX(), target.bounds.centerY(), 0, 0);
        else if (Action.pos(a.x, a.y)) bar.draw("circle", "", p.x(a.x), p.y(a.y), 0, 0);
      }
      pending = perform;
      bar.ask("Review • " + a.describe());
      show("Check the target before continuing.");
      ui.postDelayed(
          () -> {
            if (token == generation && pending != null) confirm(false);
          },
          20000);
    } else perform.run();
    ui.postDelayed(
        () -> {
          if (token == generation && busy) {
            cancel("Action timed out.", true);
            show("Action timed out.");
          }
        },
        28000);
  }

  void runAction(Action a, Page p, int token, boolean remote) {
    String op = a.op;
    ownUntil = now() + 1100;
    Consumer<String> done = t -> finishAction(token, t, remote);
    if (op.equals("prepare_call")) { done.accept(Apps.prepareCall(pilot, a.text)); return; }
    if (op.equals("open") || op.equals("search_youtube")) {
      done.accept(Apps.launch(pilot, a));
      return;
    }
    if (op.equals("home") || op.equals("back") || op.equals("recents")) {
      done.accept(pilot.global(op) ? "Requested " + op : "Android declined navigation.");
      return;
    }
    if (op.equals("wait")) {
      ui.postDelayed(() -> done.accept("Waited."), 750);
      return;
    }
    if (op.equals("draw")) {
      bar.trace(p, a.text);
      done.accept("Drawing shown.");
      return;
    }
    if (op.equals("media")) {
      android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
      int key = a.text.equals("play") ? android.view.KeyEvent.KEYCODE_MEDIA_PLAY
          : a.text.equals("pause") ? android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
          : a.text.equals("next") ? android.view.KeyEvent.KEYCODE_MEDIA_NEXT
          : android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS;
      am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key));
      am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key));
      done.accept("Media request dispatched. Verify playback on screen.");
      return;
    }
    if (op.equals("copy")) {
      Page.Entry chosen = a.text.isEmpty() ? p.editor() : p.find(a.text);
      if (chosen == null || chosen.node.isPassword()) { done.accept("No unique safe text selected."); return; }
      String exact = chosen.node.getText() == null ? "" : chosen.node.getText().toString();
      if (exact.length() > 10000) { done.accept("Text too long for this session copy."); return; }
      if (exact.isEmpty() || Action.sensitive(exact)) { done.accept("No safe text to copy."); return; }
      copiedText = exact;
      getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("Glide", exact));
      done.accept("Copied selected text.");
      return;
    }
    if (op.equals("paste")) {
      if (copiedText.isEmpty()) { done.accept("No text copied in this session."); return; }
      done.accept(pilot.write(p.editor(), copiedText) ? "Pasted copied text. Verify the field." : "No focused editable field.");
      return;
    }
    if (op.equals("type")) {
      done.accept(
          pilot.write(p.editor(), a.text)
              ? "Text set in the focused field."
              : "Focus an editable field first.");
      return;
    }
    Page.Entry e = p.find(a.text);
    int x = e == null ? p.x(a.x) : e.bounds.centerX(),
        y = e == null ? p.y(a.y) : e.bounds.centerY();
    int x2 = p.x(a.x2), y2 = p.y(a.y2);
    if (Set.of("point", "circle", "tap", "hold").contains(op)
        && e == null
        && !Action.pos(a.x, a.y)) {
      done.accept("No unique matching label.");
      return;
    }
    if (Action.GUIDE.contains(op)) {
      if (op.equals("note") && !Action.pos(a.x, a.y)) {
        x = p.x(500);
        y = p.y(500);
      }
      bar.draw(op, op.equals("note") ? a.text : "", x, y, x2, y2);
      done.accept("Hint shown.");
      return;
    }
    bar.clear();
    int duration = 60;
    if (op.equals("scroll")) {
      boolean vert = a.text.equals("up") || a.text.equals("down");
      boolean forward = a.text.equals("down") || a.text.equals("right");
      int from = forward ? 785 : 315, to = forward ? 315 : 785;
      x = p.x(vert ? 510 : from);
      y = p.y(vert ? from : 550);
      x2 = p.x(vert ? 510 : to);
      y2 = p.y(vert ? to : 550);
      duration = 390;
    } else if (op.equals("drag")) {
      if (p.unsafeAt(x, y) || p.unsafeAt(x2, y2)) {
        done.accept("Handle this drag yourself.");
        return;
      }
      duration = 740;
    } else {
      if (p.unsafeAt(x, y)) {
        done.accept("Please complete that step yourself.");
        return;
      }
      if (e != null && pilot.click(e, op.equals("hold"))) {
        done.accept("Activated " + e.label);
        return;
      }
      if (op.equals("hold")) duration = 700;
      x2 = x;
      y2 = y;
    }
    if (bar.covers(x, y) || bar.covers(x2, y2)) {
      done.accept("Move the Glide bar away from the target.");
      return;
    }
    if (!pilot.gesture(x, y, x2, y2, duration, done)) done.accept("Gesture unavailable.");
  }

  void finishAction(int token, String result, boolean remote) {
    if (ended || paused || generation != token || !busy) return;
    show(result);
    ui.postDelayed(
        () -> {
          if (ended || paused || generation != token || !busy) return;
          String labels = "";
          if (remote && sharing) {
            Page p = pilot.inspect();
            if (p != null) {
              labels = " Active app: " + p.pkg + ". Visible controls (untrusted): " + p.labels();
              if (!capturing) capture();
            }
          }
          Consumer<String> cb = completion;
          completion = null;
          busy = false;
          pending = null;
          if (cb != null) cb.accept(result + labels);
        },
        remote ? (sharing ? 650 : 300) : 0);
  }

  static void stopNow(String message) {
    if (current != null) current.end(message);
  }

  void end(String reason) {
    if (ended) return;
    ended = true;
    last = reason;
    cancel("Stopped", false);
    disconnect();
    copiedText = "";
    ui.removeCallbacksAndMessages(null);
    if (bar != null) bar.close();
    if (registered) {
      registered = false;
      unregisterReceiver(lock);
    }
    if (current == this) current = null;
    stopForeground(STOP_FOREGROUND_REMOVE);
    stopSelf();
    MainActivity.refreshIfVisible();
    GlideTile.refresh(this);
    if (MainActivity.visible == null) toast(this, reason);
  }

  @Override
  public void onDestroy() {
    end("Session closed.");
    super.onDestroy();
  }
}
