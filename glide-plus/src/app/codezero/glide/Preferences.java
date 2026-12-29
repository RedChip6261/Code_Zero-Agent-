package app.codezero.glideplus;

import static android.view.ViewGroup.LayoutParams.*;
import static app.codezero.glideplus.UI.*;

import android.app.*;
import android.content.*;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;

public final class Preferences extends Activity {
  private SharedPreferences pref;
  private EditText key, custom, model;
  private Switch live, speak, guide, auto, light;
  private TextView status, controls;
  private int speed, lang;
  private Live probe;

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    pref = Vault.prefs(this);
    LinearLayout root = page(this), top = row(this);
    flex(top, label(this, "Settings", 25, TEXT, true), WRAP_CONTENT);
    sized(top, button(this, "Save", ACCENT, INK, this::save), 82, 44, 0);
    add(root, top, 0);
    group(root, "GEMINI LIVE");
    LinearLayout p = panel(this);
    add(root, p, 10);
    live = toggle(this, "Use Gemini", pref.getBoolean("live", true));
    add(p, live, 0);
    add(
        p,
        sub(
            this,
            "Use a personal Google AI Studio key. It is encrypted on this phone. Keep your key"
                + " private."),
        2);
    key = edit(this, Vault.has(this) ? "Key saved • replace here" : "Paste your API key");
    key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    key.setImeOptions(
        android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    add(p, key, 14);
    model = edit(this, "Live model ID");
    model.setText(pref.getString("model", Wire.MODEL));
    model.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    add(p, model, 9);
    LinearLayout buttons = row(this);
    flex(
        buttons,
        soft(
            this,
            "Get key",
            () -> {
              try {
                startActivity(
                    new Intent(
                        Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")));
              } catch (Exception e) {
                toast(this, "Open aistudio.google.com/apikey in a browser.");
              }
            }),
        46);
    space(buttons, 8);
    flex(buttons, button(this, "Test key", HI, ACCENT, this::test), 46);
    add(p, buttons, 11);
    status = sub(this, "Test checks the Live connection without sharing your screen or audio.");
    add(p, status, 9);
    if (Vault.has(this))
      add(
          p,
          button(
              this,
              "Forget saved key",
              PANEL,
              RED,
              () -> {
                new AlertDialog.Builder(this)
                    .setMessage("Remove the Gemini key from this device?")
                    .setPositiveButton(
                        "Remove",
                        (d, i) -> {
                          Vault.remove(this);
                          live.setChecked(false);
                          key.setText("");
                          status.setText("Key removed.");
                        })
                    .setNegativeButton("Cancel", null)
                    .show();
              }),
          5);
    group(root, "PHONE CONTROLS");
    controls = soft(this, "Glide controls", () -> access(this));
    add(root, controls, 10);
    add(root, soft(this, "Enable optional contact lookup", () -> requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS}, 22)), 6);
    add(
        root,
        sub(
            this,
            "Under Accessibility, choose Glide controls. The floating bar lets you type, speak,"
                + " pause or stop over other apps."),
        9);
    guide = toggle(this, "Guide only", pref.getBoolean("guide", false));
    add(root, guide, 10);
    add(
        root,
        sub(this, "Show pointers and explain steps. Block assistant taps, typing and navigation."),
        0);
    auto = toggle(this, "Hands-free navigation", pref.getBoolean("auto", true));
    add(root, auto, 6);
    add(
        root,
        sub(
            this,
            "Let Glide tap uniquely identified ordinary labels and edit focused text directly. Unknown"
                + " coordinates and consequential final steps still require review."),
        0);
    group(root, "ACTION SPEED");
    speed = pref.getInt("speed", 2);
    add(root, options(new String[] {"Slow", "Balanced", "Fast"}, speed, i -> speed = i), 9);
    group(root, "VOICE & CAPTIONS");
    speak = toggle(this, "Play Gemini’s voice", pref.getBoolean("speak", true));
    add(root, speak, 8);
    light = toggle(this, "Light captions", pref.getBoolean("light", false));
    add(root, light, 4);
    add(
        root,
        sub(
            this,
            "Speak English, Telugu or both with Gemini. For local voice, select a downloaded speech"
                + " language."),
        8);
    lang = pref.getInt("lang", 0);
    add(root, options(new String[] {"English (IN)", "తెలుగు"}, lang, i -> lang = i), 12);
    group(root, "CUSTOM INSTRUCTIONS");
    custom = edit(this, "e.g. Reply in Telugu");
    custom.setSingleLine(false);
    custom.setMinLines(2);
    custom.setMaxLines(5);
    custom.setFilters(new InputFilter[] {new InputFilter.LengthFilter(800)});
    custom.setText(pref.getString("custom", ""));
    add(root, custom, 10);
    add(root, button(this, "Save settings", ACCENT, INK, this::save), 18);
    add(
        root,
        soft(
            this,
            "Add Quick Settings tile",
            () -> {
              try {
                getSystemService(StatusBarManager.class)
                    .requestAddTileService(
                        new ComponentName(this, GlideTile.class),
                        "Glide",
                        Icon.createWithResource(this, R.drawable.mark),
                        getMainExecutor(),
                        r -> {});
              } catch (Exception e) {
                toast(this, "Add Glide from the Quick Settings edit menu.");
              }
            }),
        12);
    add(
        root,
        sub(
            this,
            "Glide 1.0   •   CodeZero\n"
                + "Live requests use your Google API quota. Use an unbilled project for free-tier"
                + " limits. Glide does not save chats."),
        18);
  }

  LinearLayout options(String[] names, int selected, java.util.function.IntConsumer choose) {
    LinearLayout r = row(this);
    TextView[] views = new TextView[names.length];
    for (int i = 0; i < names.length; i++) {
      final int n = i;
      TextView b =
          soft(
              this,
              names[i],
              () -> {
                choose.accept(n);
                for (int j = 0; j < views.length; j++)
                  tint(views[j], n == j ? ACCENT : HI, n == j ? INK : TEXT);
              });
      b.setTextSize(14);
      pad(b, 2, 7);
      views[i] = b;
      if (i != 0) space(r, 6);
      flex(r, b, 46);
      if (selected == i) tint(b, ACCENT, INK);
    }
    return r;
  }

  String modelId() {
    String s = model.getText().toString().trim().replaceFirst("^models/", "");
    return s.matches("gemini-[a-z0-9.-]*live[a-z0-9.-]*") ? s : "";
  }

  void test() {
    hide(key);
    try {
      String k = key.getText().toString().trim();
      if (k.isEmpty() && Vault.has(this)) k = Vault.get(this);
      if (k.isEmpty() || modelId().isEmpty()) {
        status.setText("Enter your Google API key and Live model ID.");
        return;
      }
      if (probe != null) probe.close();
      status.setText("Waiting for Gemini’s setup response…");
      probe =
          new Live(
              k,
              Wire.setup(modelId(), "", guide.isChecked(), false),
              new Live.Listener() {
                public void ready() {
                  status.setText("Connected. Tap Save to use these settings.");
                  probe.close();
                }

                public void receive(org.json.JSONObject o) {}

                public void failed(String error) {
                  status.setText(error);
                }
              });
    } catch (Exception e) {
      status.setText("Could not test. Re-enter your key.");
    }
  }

  void save() {
    try {
      String k = key.getText().toString().trim();
      if (modelId().isEmpty()) {
        toast(this, "Enter a valid Gemini Live model ID.");
        return;
      }
      if (!k.isEmpty()) {
        if (k.length() < 16 || k.matches(".*\\s+.*")) {
          toast(this, "Check your API key.");
          return;
        }
        Vault.save(this, k);
      }
      pref.edit()
          .putBoolean("live", live.isChecked())
          .putString("model", modelId())
          .putBoolean("speak", speak.isChecked())
          .putBoolean("guide", guide.isChecked())
          .putBoolean("auto", auto.isChecked())
          .putBoolean("light", light.isChecked())
          .putInt("speed", speed)
          .putInt("lang", lang)
          .putString("custom", custom.getText().toString().trim())
          .apply();
      Session.last = "";
      finish();
    } catch (Exception e) {
      toast(this, "Android could not save the key. Try unlocking the phone first.");
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    controls.setText(Pilot.current == null ? "Enable Glide controls" : "Glide controls enabled");
  }

  @Override
  protected void onDestroy() {
    if (probe != null) probe.close();
    super.onDestroy();
  }
}
