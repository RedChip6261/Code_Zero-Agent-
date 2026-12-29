package app.codezero.glideplus;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

final class UI {
  static final int BG = 0xff0b0c14,
      PANEL = 0xff171924,
      HI = 0xff242634,
      LINE = 0xff323447,
      TEXT = 0xfff5f4ff,
      MUTED = 0xffb3b5c8,
      ACCENT = 0xffc2b6ff,
      MINT = 0xff73e6ce,
      RED = 0xffff9d9d,
      INK = 0xff18152b;

  static int dp(Context c, int n) {
    return Math.round(c.getResources().getDisplayMetrics().density * n);
  }

  static void pad(View v, int x, int y) {
    int a = dp(v.getContext(), x), b = dp(v.getContext(), y);
    v.setPadding(a, b, a, b);
  }

  static GradientDrawable shape(Context c, int color, int rad, int line) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(c, rad));
    if (line != 0) g.setStroke(dp(c, 1), line);
    return g;
  }

  static LinearLayout col(Context c) {
    LinearLayout v = new LinearLayout(c);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  static LinearLayout row(Context c) {
    LinearLayout v = new LinearLayout(c);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  static LinearLayout panel(Context c) {
    LinearLayout v = col(c);
    v.setBackground(shape(c, PANEL, 23, LINE));
    pad(v, 16, 16);
    return v;
  }

  static LinearLayout page(Activity a) {
    ScrollView scroll = new ScrollView(a);
    scroll.setFillViewport(true);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setBackgroundColor(BG);
    scroll.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          Insets i =
              insets.getInsets(
                  WindowInsets.Type.systemBars()
                      | WindowInsets.Type.ime()
                      | WindowInsets.Type.displayCutout());
          v.setPadding(i.left, i.top, i.right, i.bottom);
          return insets;
        });
    LinearLayout outer = col(a);
    outer.setGravity(Gravity.CENTER_HORIZONTAL);
    scroll.addView(outer, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
    LinearLayout v = col(a);
    int width = Math.min(dp(a, 540), a.getResources().getDisplayMetrics().widthPixels);
    outer.addView(v, new LinearLayout.LayoutParams(width, WRAP_CONTENT));
    pad(v, 20, 18);
    v.setFocusableInTouchMode(true);
    v.requestFocus();
    a.setContentView(scroll);
    return v;
  }

  static void add(LinearLayout p, View child, int top) {
    sized(p, child, MATCH_PARENT, WRAP_CONTENT, top);
  }

  static void sized(LinearLayout p, View child, int w, int h, int top) {
    Context c = p.getContext();
    LinearLayout.LayoutParams l =
        new LinearLayout.LayoutParams(w > 0 ? dp(c, w) : w, h > 0 ? dp(c, h) : h);
    l.topMargin = dp(c, top);
    p.addView(child, l);
  }

  static void flex(LinearLayout p, View child, int h) {
    p.addView(child, new LinearLayout.LayoutParams(0, h > 0 ? dp(p.getContext(), h) : h, 1));
  }

  static void space(LinearLayout p, int x) {
    sized(p, new Space(p.getContext()), x, 1, 0);
  }

  static TextView label(Context c, String text, int sz, int color, boolean bold) {
    TextView v = new TextView(c);
    v.setText(text);
    v.setTextSize(sz);
    v.setTextColor(color);
    v.setIncludeFontPadding(false);
    v.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", 0));
    v.setLineSpacing(0, 1.09f);
    return v;
  }

  static TextView sub(Context c, String s) {
    return label(c, s, 14, MUTED, false);
  }

  static TextView tag(Context c, String s) {
    TextView t = label(c, s, 12, ACCENT, true);
    t.setLetterSpacing(.08f);
    return t;
  }

  static TextView center(TextView v) {
    v.setGravity(Gravity.CENTER);
    return v;
  }

  static void tint(TextView t, int bg, int ink) {
    t.setTextColor(ink);
    t.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(0x38ffffff), shape(t.getContext(), bg, 18, 0), null));
  }

  static TextView button(Context c, String s, int bg, int color, Runnable action) {
    TextView b = center(label(c, s, 15, color, true));
    tint(b, bg, color);
    b.setMinHeight(dp(c, 44));
    pad(b, 10, 8);
    b.setFocusable(true);
    b.setOnClickListener(v -> action.run());
    b.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          public void onInitializeAccessibilityNodeInfo(
              View v, android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(v, info);
            info.setClassName("android.widget.Button");
          }
        });
    return b;
  }

  static TextView soft(Context c, String s, Runnable action) {
    return button(c, s, HI, TEXT, action);
  }

  static EditText edit(Context c, String hint) {
    EditText e = new EditText(c);
    e.setSingleLine();
    e.setHint(hint);
    e.setHintTextColor(0xff999db7);
    e.setTextColor(TEXT);
    e.setTextSize(16);
    e.setBackground(shape(c, 0xff10111b, 15, LINE));
    pad(e, 14, 12);
    e.setMinHeight(dp(c, 48));
    e.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    e.setSaveEnabled(false);
    return e;
  }

  static void enter(EditText e, Runnable action) {
    e.setOnEditorActionListener(
        (v, id, k) -> {
          if (id == EditorInfo.IME_ACTION_SEND
              || k != null
                  && k.getKeyCode() == KeyEvent.KEYCODE_ENTER
                  && k.getAction() == KeyEvent.ACTION_UP) {
            action.run();
            return true;
          }
          return false;
        });
  }

  static void hide(View e) {
    e.getContext()
        .getSystemService(InputMethodManager.class)
        .hideSoftInputFromWindow(e.getWindowToken(), 0);
    e.clearFocus();
  }

  static void toast(Context c, String s) {
    Toast.makeText(c, s, Toast.LENGTH_LONG).show();
  }

  static Switch toggle(Context c, String text, boolean on) {
    Switch sw = new Switch(c);
    sw.setText(text);
    sw.setTextSize(15);
    sw.setTextColor(TEXT);
    sw.setMinHeight(dp(c, 46));
    sw.setSwitchPadding(dp(c, 10));
    sw.setChecked(on);
    return sw;
  }

  static void group(LinearLayout p, String title) {
    add(p, tag(p.getContext(), title), 24);
  }

  static void access(Activity a) {
    new AlertDialog.Builder(a)
        .setTitle("Enable Glide controls?")
        .setMessage(
            "Glide uses Android Accessibility for the floating bar, reading app labels, tapping,"
                + " scrolling and typing during sessions. Screen sharing can send images and labels"
                + " to Google. Private information may be visible.\n\n"
                + "In Accessibility, find Glide controls under installed or downloaded apps. You"
                + " can turn it off there anytime.")
        .setPositiveButton(
            "Open Accessibility",
            (d, i) -> {
              try {
                a.startActivity(
                    new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
              } catch (Exception e) {
                toast(a, "Open Accessibility in Android Settings.");
              }
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  static final class Orbit extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    boolean running;

    Orbit(Context c) {
      super(c);
      setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void active(boolean a) {
      running = a;
      invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
      float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) * .80f;
      if (r < 1) return;
      double phase = running ? SystemClock.uptimeMillis() / 680.0 : .65;
      p.setShader(
          new RadialGradient(
              x,
              y,
              r * 1.25f,
              new int[] {0xff2b255c, 0x9a2e245b, 0x00101735},
              new float[] {0, .55f, 1},
              Shader.TileMode.CLAMP));
      p.setStyle(Paint.Style.FILL);
      c.drawCircle(x, y, r * 1.25f, p);
      p.setStyle(Paint.Style.STROKE);
      p.setShader(
          new LinearGradient(
              x - r,
              y - r,
              x + r,
              y + r,
              new int[] {0xff8bfbe1, 0xff83bcff, 0xffc4a3fc, 0xffff9ed3},
              null,
              Shader.TileMode.CLAMP));
      for (int i = 0; i < 20; i++) {
        path.reset();
        float u = i / 19f;
        for (int j = 0; j <= 146; j++) {
          double a = 2 * Math.PI * j / 146;
          double len =
              r
                  * (.70
                      + .15 * u
                      + .111 * Math.sin(3 * a + phase + u * 3)
                      + .067 * Math.cos(2 * a - phase + u * 5)
                      + .036 * Math.cos(5 * a + u));
          float px = x + (float) (Math.cos(a) * len), py = y + (float) (Math.sin(a) * len);
          if (j == 0) path.moveTo(px, py);
          else path.lineTo(px, py);
        }
        path.close();
        p.setAlpha(65 + Math.abs(i - 10) * 14);
        p.setStrokeWidth(Math.max(1, r * .008f));
        c.drawPath(path, p);
      }
      p.setShader(null);
      p.setColor(TEXT);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeWidth(r * .065f);
      for (int i = -2; i <= 2; i++) {
        float len =
            r
                * (float)
                    ((.23 - .069 * Math.abs(i))
                        * (running ? .82 + .45 * Math.sin(i + phase * 5) : 1));
        c.drawLine(x + i * .115f * r, y - len, x + i * .115f * r, y + len, p);
      }
      if (running && isShown()) postInvalidateDelayed(60);
    }
  }
}
