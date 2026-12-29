package app.codezero.glideplus;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.util.Base64;
import android.view.accessibility.*;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Page {
  final String pkg;
  final int window;
  final Rect area = new Rect();
  final ArrayList<Entry> nodes = new ArrayList<>();
  boolean blocked;
  private int count;
  int fingerprint;

  static String string(CharSequence s) {
    if (s == null) return "";
    String text = s.toString();
    return text.substring(0, Math.min(200, text.length())).trim();
  }

  static final class Entry {
    final String label;
    final Rect bounds = new Rect();
    final AccessibilityNodeInfo node;

    Entry(AccessibilityNodeInfo n, String label) {
      node = n;
      this.label = label;
      n.getBoundsInScreen(bounds);
    }
  }

  Page(AccessibilityNodeInfo root) {
    pkg = string(root.getPackageName());
    window = root.getWindowId();
    AccessibilityWindowInfo w = root.getWindow();
    if (w != null) w.getBoundsInScreen(area);
    else root.getBoundsInScreen(area);
    blocked =
        Action.blocked(pkg)
            || area.isEmpty()
            || w == null
            || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION;
    if (!blocked) scan(root, 0);
    fingerprint = Objects.hash(pkg, window, area, fingerprint);
  }

  void scan(AccessibilityNodeInfo n, int depth) {
    if (n == null || blocked) return;
    if (n.isPassword() || depth > 40 || ++count > 700) {
      blocked = true;
      return;
    }
    String label = string(n.getText()),
        desc = string(n.getContentDescription()),
        hint = string(n.getHintText());
    if (Action.sensitive(
        label + " " + desc + " " + hint + " " + string(n.getViewIdResourceName()))) {
      blocked = true;
      return;
    }
    if (label.isEmpty()) label = desc.isEmpty() ? hint : desc;
    if (n.isVisibleToUser()) {
      Entry e = new Entry(n, label);
      if (e.bounds.intersect(area)) {
        nodes.add(e);
        if (n.isEditable() || n.isClickable() || !label.isEmpty())
          fingerprint =
              31 * fingerprint + Objects.hash(label, e.bounds, n.isFocused(), n.isEditable());
      }
    }
    for (int i = 0; i < n.getChildCount() && !blocked; i++) scan(n.getChild(i), depth + 1);
  }

  Entry find(String label) {
    Entry found = null;
    String key = Action.norm(label);
    if (key.isEmpty()) return null;
    for (Entry e : nodes)
      if (Action.norm(e.label).equals(key)) {
        if (found != null && !found.bounds.equals(e.bounds)) return null;
        found = e;
      }
    return found;
  }

  Entry editor() {
    for (Entry e : nodes)
      if (e.node.isEditable() && e.node.isFocused() && e.node.isEnabled()) return e;
    return null;
  }

  int x(int value) {
    return Math.max(
        area.left + 1,
        Math.min(area.right - 2, area.left + Math.round(value * area.width() / 1000f)));
  }

  int y(int value) {
    return Math.max(
        area.top + 1,
        Math.min(area.bottom - 2, area.top + Math.round(value * area.height() / 1000f)));
  }

  String labels() {
    StringBuilder b = new StringBuilder();
    for (Entry e : nodes) {
      if (b.length() > 900) break;
      if (!e.node.isEditable()
          && !e.label.isEmpty()
          && e.label.length() < 100) b.append(e.label).append(" | ");
    }
    return b.toString();
  }

  boolean unsafeAt(int x, int y) {
    for (Entry e : nodes) if (e.bounds.contains(x, y) && Action.finalStep(e.label)) return true;
    return false;
  }
}

public final class Pilot extends AccessibilityService {
  static volatile Pilot current;
  final ExecutorService encoder = Executors.newSingleThreadExecutor();

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    current = this;
    MainActivity.refreshIfVisible();
  }

  @Override
  public void onInterrupt() {
    Session.stopNow("Controls interrupted.");
  }

  @Override
  public boolean onUnbind(Intent intent) {
    detach();
    return super.onUnbind(intent);
  }

  @Override
  public void onDestroy() {
    detach();
    encoder.shutdown();
    super.onDestroy();
  }

  void detach() {
    if (current == this) {
      current = null;
      Session.stopNow("Controls disconnected.");
      MainActivity.refreshIfVisible();
    }
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {
    Session s = Session.current;
    if (s == null
        || s.paused
        || s.ended
        || event.getPackageName() == null
        || getPackageName().contentEquals(event.getPackageName())) return;
    int type = event.getEventType();
    if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) s.windowChanged();
    if (type == AccessibilityEvent.TYPE_VIEW_CLICKED
        || type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        || type == AccessibilityEvent.TYPE_VIEW_SCROLLED) s.userActivity();
  }

  boolean unlocked() {
    return getSystemService(PowerManager.class).isInteractive()
        && !getSystemService(KeyguardManager.class).isDeviceLocked();
  }

  Page inspect() {
    try {
      if (!unlocked()
          || current != this
          || Session.current == null
          || Session.current.ended
          || Session.current.paused) return null;
      AccessibilityNodeInfo root = getRootInActiveWindow();
      if (root == null) return null;
      Page p = new Page(root);
      return p.blocked ? null : p;
    } catch (RuntimeException ex) {
      return null;
    }
  }

  void capture(Page page, Consumer<String> done) {
    try {
      takeScreenshotOfWindow(
          page.window,
          getMainExecutor(),
          new TakeScreenshotCallback() {
            public void onSuccess(ScreenshotResult data) {
              HardwareBuffer b = data.getHardwareBuffer();
              try {
                encoder.execute(
                    () -> {
                      String jpg = null;
                      try (HardwareBuffer h = b) {
                        Bitmap image = Bitmap.wrapHardwareBuffer(h, data.getColorSpace());
                        if (image != null) {
                          Bitmap bitmap = image.copy(Bitmap.Config.ARGB_8888, false);
                          image.recycle();
                          if (bitmap != null) {
                            double f =
                                Math.min(
                                    1, 1100.0 / Math.max(bitmap.getWidth(), bitmap.getHeight()));
                            Bitmap small =
                                Bitmap.createScaledBitmap(
                                    bitmap,
                                    Math.max(1, (int) (bitmap.getWidth() * f)),
                                    Math.max(1, (int) (bitmap.getHeight() * f)),
                                    true);
                            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                            if (small.compress(Bitmap.CompressFormat.JPEG, 72, bytes)
                                && bytes.size() < 450000)
                              jpg = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
                            small.recycle();
                            if (small != bitmap) bitmap.recycle();
                          }
                        }
                      } catch (RuntimeException ignored) {
                      }
                      String result = jpg;
                      getMainExecutor().execute(() -> done.accept(result));
                    });
              } catch (RuntimeException e) {
                b.close();
                done.accept(null);
              }
            }

            public void onFailure(int reason) {
              done.accept(null);
            }
          });
    } catch (RuntimeException e) {
      done.accept(null);
    }
  }

  boolean global(String op) {
    return performGlobalAction(
        op.equals("home")
            ? GLOBAL_ACTION_HOME
            : op.equals("back") ? GLOBAL_ACTION_BACK : GLOBAL_ACTION_RECENTS);
  }

  boolean gesture(int x, int y, int x2, int y2, int ms, Consumer<String> done) {
    Path path = new Path();
    path.moveTo(x, y);
    if (x != x2 || y != y2) path.lineTo(x2, y2);
    GestureDescription g =
        new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, ms))
            .build();
    return dispatchGesture(
        g,
        new GestureResultCallback() {
          @Override
          public void onCompleted(GestureDescription g) {
            done.accept("Gesture completed. Check the updated screen.");
          }

          @Override
          public void onCancelled(GestureDescription g) {
            done.accept("Gesture cancelled. Ask the user.");
          }
        },
        null);
  }

  boolean click(Page.Entry e, boolean hold) {
    AccessibilityNodeInfo n = e.node;
    for (int i = 0; i < 5 && n != null; i++, n = n.getParent()) {
      if (!n.isEnabled() || n.isPassword()) return false;
      if (hold ? n.isLongClickable() : n.isClickable())
        return n.performAction(
            hold ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK);
    }
    return false;
  }

  boolean write(Page.Entry e, String text) {
    if (e == null || !e.node.isFocused() || !e.node.isEditable() || e.node.isPassword())
      return false;
    Bundle args = new Bundle();
    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
    return e.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
  }
}
