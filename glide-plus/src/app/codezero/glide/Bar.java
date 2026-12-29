package app.codezero.glideplus;

import static android.view.WindowManager.LayoutParams.*;
import static app.codezero.glideplus.UI.*;

import android.content.*;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

final class Bar {
  final Session s;
  final Pilot c;
  final WindowManager wm;
  final LinearLayout panel, buttons, entry, review, small;
  final TextView caption, mic, type, pause, badge, question, mini;
  final EditText field;
  final WindowManager.LayoutParams params;
  final Mark mark;
  boolean editing, collapsed, closed;
  int width;

  Bar(Session service, Pilot pilot) {
    s = service;
    c = pilot;
    wm = c.getSystemService(WindowManager.class);
    mark = new Mark(c);
    panel = col(c);
    panel.setBackground(shape(c, 0xfa171924, 22, 0xff484766));
    pad(panel, 8, 7);
    params =
        new WindowManager.LayoutParams(
            WRAP_CONTENT,
            WRAP_CONTENT,
            TYPE_ACCESSIBILITY_OVERLAY,
            FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_SECURE | FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT);
    params.gravity = Gravity.TOP | Gravity.LEFT;
    params.y = dp(c, 12);
    params.softInputMode = SOFT_INPUT_ADJUST_PAN;
    params.setTitle("Glide controls");
    small = row(c);
    mini = button(c, "Glide", HI, MINT, () -> compact(false));
    mini.setTextSize(13);
    sized(small, mini, 90, 42, 0);
    space(small, 4);
    sized(small, button(c, "Stop", 0xff46232e, RED, () -> s.end("Session ended.")), 62, 42, 0);
    add(panel, small, 0);
    small.setVisibility(View.GONE);
    LinearLayout header = row(c);
    badge = label(c, "Glide", 12, MINT, true);
    pad(badge, 6, 7);
    badge.setSingleLine();
    badge.setContentDescription("Drag to move, tap to minimize");
    flex(header, badge, 34);
    TextView clear = button(c, "Clear", PANEL, MUTED, this::clear);
    clear.setTextSize(12);
    pad(clear, 3, 0);
    sized(header, clear, 46, 34, 0);
    TextView fold = button(c, "−", HI, TEXT, () -> compact(true));
    fold.setTextSize(18);
    pad(fold, 0, 0);
    fold.setContentDescription("Minimize");
    sized(header, fold, 36, 34, 0);
    add(panel, header, 0);
    caption = label(c, "", 14, TEXT, false);
    pad(caption, 7, 6);
    caption.setMaxLines(5);
    caption.setEllipsize(TextUtils.TruncateAt.END);
    add(panel, caption, 1);
    theme(Vault.prefs(c).getBoolean("light", false) ? "light" : "dark");
    buttons = row(c);
    mic = control("Mic", s::toggleMic);
    type = control("Type", () -> keyboard(!editing));
    pause = control("Pause", s::togglePause);
    tint(control("Stop", () -> s.end("Session ended.")), 0xff46232e, RED);
    add(panel, buttons, 5);
    entry = row(c);
    field = edit(c, "Ask Glide");
    flex(entry, field, 46);
    space(entry, 5);
    sized(entry, button(c, "Go", ACCENT, INK, this::send), 54, 46, 0);
    enter(field, this::send);
    add(panel, entry, 6);
    entry.setVisibility(View.GONE);
    review = col(c);
    question = label(c, "", 14, TEXT, true);
    pad(question, 5, 6);
    ScrollView scroll = new ScrollView(c);
    scroll.addView(question);
    sized(review, scroll, MATCH_PARENT, 75, 0);
    LinearLayout checks = row(c);
    flex(checks, soft(c, "Skip", () -> s.confirm(false)), 46);
    space(checks, 6);
    TextView yes = button(c, "Do once", ACCENT, INK, () -> s.confirm(true));
    yes.setFilterTouchesWhenObscured(true);
    flex(checks, yes, 46);
    add(review, checks, 2);
    add(panel, review, 4);
    review.setVisibility(View.GONE);
    drag(badge);
    drag(mini);
    fit(true);
    wm.addView(panel, params);
  }

  TextView control(String text, Runnable r) {
    if (buttons.getChildCount() > 0) space(buttons, 4);
    TextView v = soft(c, text, r);
    pad(v, 1, 4);
    v.setTextSize(13);
    v.setSingleLine();
    flex(buttons, v, 44);
    return v;
  }

  void fit(boolean center) {
    Rect b = wm.getCurrentWindowMetrics().getBounds();
    width = Math.min(b.width() - dp(c, 14), dp(c, collapsed ? 174 : 348));
    params.width = width;
    params.x =
        center
            ? (b.width() - width) / 2
            : Math.min(Math.max(params.x, 0), Math.max(0, b.width() - width));
    params.y =
        Math.max(
            0,
            Math.min(params.y, b.height() - Math.max(dp(c, 150), panel.getHeight() + dp(c, 80))));
  }

  void update() {
    if (!closed && panel.isAttachedToWindow()) {
      fit(false);
      try {
        wm.updateViewLayout(panel, params);
      } catch (RuntimeException ignored) {
      }
    }
  }

  void drag(TextView handle) {
    handle.setOnClickListener(v -> compact(!collapsed));
    handle.setOnTouchListener(
        new View.OnTouchListener() {
          float startX, startY;
          int ox, oy;
          boolean moved;

          public boolean onTouch(View v, MotionEvent e) {
            float x = e.getRawX(), y = e.getRawY();
            switch (e.getActionMasked()) {
              case MotionEvent.ACTION_DOWN:
                startX = x;
                startY = y;
                ox = params.x;
                oy = params.y;
                moved = false;
                break;
              case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - startX, y - startY) > dp(c, 6)) moved = true;
                if (moved) {
                  params.x = ox + (int) (x - startX);
                  params.y = oy + (int) (y - startY);
                  update();
                }
                break;
              case MotionEvent.ACTION_UP:
                if (!moved) v.performClick();
                break;
            }
            return true;
          }
        });
  }

  void compact(boolean fold) {
    if (fold && s.pending != null) return;
    if (editing) keyboard(false);
    collapsed = fold;
    small.setVisibility(fold ? View.VISIBLE : View.GONE);
    for (int i = 1; i <= 3; i++) panel.getChildAt(i).setVisibility(fold ? View.GONE : View.VISIBLE);
    fit(true);
    update();
  }

  void theme(String name) {
    boolean dark = name.equals("dark");
    caption.setTextColor(dark ? TEXT : INK);
    int bg =
        dark ? PANEL : name.equals("mint") ? MINT : name.equals("lavender") ? ACCENT : 0xfff4eeff;
    caption.setBackground(shape(c, bg, 10, 0));
  }

  void render() {
    if (closed) return;
    badge.setText("⠿  " + s.badge());
    mini.setText(s.paused ? "Paused" : s.micOn ? "Mic on" : "Glide");
    caption.setText(s.status);
    mic.setText(s.micOn ? "Mute" : "Mic");
    tint(mic, s.micOn ? MINT : HI, s.micOn ? INK : TEXT);
    mic.setEnabled(!s.paused && !s.connecting);
    type.setText(editing ? "Close" : "Type");
    type.setEnabled(!s.paused);
    pause.setText(s.paused ? "Resume" : "Pause");
  }

  void keyboard(boolean on) {
    if (closed || editing == on) return;
    if (on) {
      s.authorizedUntil = 0;
      s.cancel("Typing took over.", true);
      if (s.micOn) s.toggleMic();
      params.y = dp(c, 10);
    }
    editing = on;
    if (on) {
      params.flags &= ~FLAG_NOT_FOCUSABLE;
      entry.setVisibility(View.VISIBLE);
      update();
      field.requestFocus();
      field.postDelayed(
          () -> {
            if (editing && !closed)
              c.getSystemService(InputMethodManager.class)
                  .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
          },
          120);
    } else {
      hide(field);
      entry.setVisibility(View.GONE);
      params.flags |= FLAG_NOT_FOCUSABLE;
      update();
    }
    render();
  }

  void send() {
    String text = field.getText().toString().trim();
    if (text.isEmpty()) return;
    field.setText("");
    keyboard(false);
    s.ui.postDelayed(
        () -> {
          if (!closed && !s.paused) s.submit(text);
        },
        350);
  }

  void ask(String prompt) {
    compact(false);
    question.setText(prompt);
    ((ScrollView) question.getParent()).scrollTo(0, 0);
    review.setVisibility(View.VISIBLE);
    panel.post(this::update);
  }

  void dismiss() {
    review.setVisibility(View.GONE);
  }

  boolean covers(int x, int y) {
    int[] pos = new int[2];
    panel.getLocationOnScreen(pos);
    return x >= pos[0]
        && y >= pos[1]
        && x < pos[0] + panel.getWidth()
        && y < pos[1] + panel.getHeight();
  }

  void clear() {
    if (mark.getParent() != null)
      try {
        wm.removeViewImmediate(mark);
      } catch (RuntimeException ignored) {
      }
  }

  void trace(Page page, String points) {
    int[] xy = Action.drawing(points);
    if (xy == null) return;
    for (int i = 0; i < xy.length; i += 2) {
      xy[i] = page.x(xy[i]);
      xy[i + 1] = page.y(xy[i + 1]);
    }
    mark.coords = xy;
    draw("draw", "", 0, 0, 0, 0);
  }

  void draw(String op, String text, int x, int y, int x2, int y2) {
    clear();
    mark.op = op;
    mark.text = text;
    mark.x = x;
    mark.y = y;
    mark.x2 = x2;
    mark.y2 = y2;
    WindowManager.LayoutParams lp =
        new WindowManager.LayoutParams(
            MATCH_PARENT,
            MATCH_PARENT,
            TYPE_ACCESSIBILITY_OVERLAY,
            FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_SECURE,
            PixelFormat.TRANSLUCENT);
    lp.setTitle("Glide hint");
    lp.setFitInsetsTypes(0);
    wm.addView(mark, lp);
  }

  void close() {
    if (closed) return;
    closed = true;
    clear();
    if (editing) hide(field);
    try {
      wm.removeViewImmediate(panel);
    } catch (RuntimeException ignored) {
    }
  }

  static final class Mark extends View {
    String op, text;
    int x, y, x2, y2;
    int[] coords;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Mark(Context c) {
      super(c);
      setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    protected void onDraw(Canvas canvas) {
      int[] at = new int[2];
      getLocationOnScreen(at);
      float a = x - at[0],
          b = y - at[1],
          u = x2 - at[0],
          v = y2 - at[1],
          d = getResources().getDisplayMetrics().density;
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeWidth(3 * d);
      p.setColor(MINT);
      p.setStyle(Paint.Style.STROKE);
      p.setShadowLayer(4 * d, 0, 1 * d, 0xff101022);
      if (op.equals("draw") && coords != null) {
        Path line = new Path();
        line.moveTo(coords[0] - at[0], coords[1] - at[1]);
        for (int i = 2; i < coords.length; i += 2)
          line.lineTo(coords[i] - at[0], coords[i + 1] - at[1]);
        p.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(line, p);
      } else if (op.equals("arrow")) {
        canvas.drawLine(a, b, u, v, p);
        double theta = Math.atan2(v - b, u - a);
        for (double angle : new double[] {theta - .55, theta + .55})
          canvas.drawLine(
              u, v, u - (float) Math.cos(angle) * 18 * d, v - (float) Math.sin(angle) * 18 * d, p);
      } else if (!op.equals("note")) {
        canvas.drawCircle(a, b, op.equals("circle") ? 32 * d : 19 * d, p);
        if (op.equals("point")) {
          p.setStyle(Paint.Style.FILL);
          canvas.drawCircle(a, b, 4 * d, p);
        }
      }
      if (!text.isEmpty()) {
        int max = (int) Math.min(getWidth() - 28 * d, 310 * d);
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(INK);
        tp.setTextSize(15 * d);
        android.text.StaticLayout lines =
            android.text.StaticLayout.Builder.obtain(
                    text, 0, text.length(), tp, max - (int) (22 * d))
                .setMaxLines(6)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build();
        float left = Math.max(10 * d, Math.min(a - max / 2f, getWidth() - max - 10 * d));
        float top =
            Math.max(38 * d, Math.min(b + 37 * d, getHeight() - lines.getHeight() - 55 * d));
        p.setStyle(Paint.Style.FILL);
        p.setColor(MINT);
        canvas.drawRoundRect(
            left, top, left + max, top + lines.getHeight() + 18 * d, 12 * d, 12 * d, p);
        canvas.save();
        canvas.translate(left + 11 * d, top + 9 * d);
        lines.draw(canvas);
        canvas.restore();
      }
    }
  }
}
