package app.codezero.glideplus;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w412dp-h900dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UiTest {
  View with(View v, String s) {
    if (v instanceof TextView && s.contentEquals(((TextView) v).getText())) return v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        View x = with(g.getChildAt(i), s);
        if (x != null) return x;
      }
    }
    return null;
  }

  void frame(Activity a, String name) throws Exception {
    View v = a.getWindow().getDecorView();
    int w = 1236, h = 2700;
    v.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, w, h);
    Bitmap bit = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(bit));
    Bitmap scaled = Bitmap.createScaledBitmap(bit, 494, 1080, true);
    try (FileOutputStream o = new FileOutputStream(name + ".png")) {
      scaled.compress(Bitmap.CompressFormat.PNG, 100, o);
    }
  }

  @Test
  public void firstLaunch() throws Exception {
    try (ActivityController<MainActivity> act =
        Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity a = act.get();
      View root = a.getWindow().getDecorView();
      assertNotNull(with(root, "Settings"));
      assertNotNull(with(root, "Go"));
      assertNotNull(with(root, "Connect Gemini"));
      with(root, "Connect Gemini").performClick();
      assertTrue(
          Shadows.shadowOf(a)
              .getNextStartedActivity()
              .getComponent()
              .getClassName()
              .endsWith(".Preferences"));
      frame(a, "home");
      EditText input = (EditText) with(root, "");
      input.setText("YouTube ఓపెన్ చేయి");
      with(root, "Go").performClick();
      Intent i = Shadows.shadowOf(a).getNextStartedActivity();
      assertTrue(i != null && "www.youtube.com".equals(i.getData().getHost()));
      with(root, "Settings").performClick();
      assertTrue(
          Shadows.shadowOf(a)
              .getNextStartedActivity()
              .getComponent()
              .getClassName()
              .endsWith(".Preferences"));
    }
  }

  @Test
  public void options() throws Exception {
    try (ActivityController<Preferences> act =
        Robolectric.buildActivity(Preferences.class).setup()) {
      Preferences a = act.get();
      View root = a.getWindow().getDecorView();
      assertTrue(
          (a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
      assertNotNull(with(root, "Test key"));
      frame(a, "settings");
      with(root, "Test key").performClick();
      assertNotNull(with(root, "Enter your Google API key and Live model ID."));
      with(root, "Guide only").performClick();
      with(root, "Save").performClick();
      assertTrue(Vault.prefs(a).getBoolean("guide", false));
    }
  }

  @Test
  public void installedYoutubeIntent() throws Exception {
    try (ActivityController<MainActivity> act =
        Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity a = act.get();
      String pkg = "com.google.android.youtube";
      android.content.pm.PackageInfo info = new android.content.pm.PackageInfo();
      info.packageName = pkg;
      info.applicationInfo = new android.content.pm.ApplicationInfo();
      info.applicationInfo.packageName = pkg;
      info.applicationInfo.enabled = true;
      android.content.pm.ActivityInfo activity = new android.content.pm.ActivityInfo();
      activity.applicationInfo = info.applicationInfo;
      activity.packageName = pkg;
      activity.name = pkg + ".LauncherFixture";
      activity.exported = true;
      activity.enabled = true;
      info.activities = new android.content.pm.ActivityInfo[] {activity};
      org.robolectric.shadows.ShadowPackageManager pm = Shadows.shadowOf(a.getPackageManager());
      pm.installPackage(info);
      android.content.pm.ResolveInfo ri = new android.content.pm.ResolveInfo();
      ri.activityInfo = activity;
      ri.isDefault = true;
      pm.addResolveInfoForIntent(
          new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg), ri);
      Intent result = Apps.resolve(a, new Action("open", "youtube"));
      assertNotNull(result);
      assertNotNull("App should take precedence over browser", result.getComponent());
      assertEquals(pkg, result.getComponent().getPackageName());
    }
  }

  @Test
  public void keyboardWithoutControls() {
    try (ActivityController<MainActivity> act =
        Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity a = act.get();
      View root = a.getWindow().getDecorView();
      ((EditText) with(root, "")).setText("type Good day");
      with(root, "Go").performClick();
      assertNull(Session.current);
      assertNotNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
    }
  }

  @Test
  public void localSessionBar() {
    ServiceController<Pilot> pc = Robolectric.buildService(Pilot.class).create();
    Pilot pilot = pc.get();
    Pilot.current = pilot;
    ServiceController<Session> sc = Robolectric.buildService(Session.class).create();
    Session s = sc.get();
    try {
      s.onStartCommand(
          new Intent().putExtra("mic", false).putExtra("live", false).putExtra("share", false),
          0,
          1);
      assertTrue("Session " + Session.last, Session.current == s);
      assertNotNull(s.bar);
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100));
      assertTrue(s.bar.panel.isAttachedToWindow());
      s.bar.compact(true);
      assertTrue(s.bar.collapsed);
      s.bar.compact(false);
      s.bar.type.performClick();
      assertTrue(s.bar.editing);
      s.bar.type.performClick();
      assertFalse(s.bar.editing);
      s.bar.pause.performClick();
      assertTrue(s.paused);
      assertNull(pilot.inspect());
      assertFalse(s.micOn);
      s.bar.pause.performClick();
      assertFalse(s.paused);
      s.submit("ఆపు");
      assertNull(Session.current);
      assertFalse(s.bar.panel.isAttachedToWindow());
    } finally {
      sc.destroy();
      pc.destroy();
      Pilot.current = null;
      Session.last = "";
    }
  }

  AccessibilityNodeInfo sample(String label, int top) {
    AccessibilityWindowInfo window = AccessibilityWindowInfo.obtain();
    Shadows.shadowOf(window).setBoundsInScreen(new Rect(0, 60, 1080, 2220));
    Shadows.shadowOf(window).setType(AccessibilityWindowInfo.TYPE_APPLICATION);
    Shadows.shadowOf(window).setId(12);
    AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
    n.setPackageName("org.example.notes");
    n.setEnabled(true);
    n.setVisibleToUser(true);
    n.setClickable(true);
    n.setBoundsInScreen(new Rect(140, top, 480, top + 100));
    n.setText(label);
    Shadows.shadowOf(n).setAccessibilityWindowInfo(window);
    return n;
  }

  @Test
  public void screenAndTarget() {
    AccessibilityNodeInfo n = sample("Search", 300);
    Page p = new Page(n);
    assertFalse(p.blocked);
    assertEquals(540, p.x(500));
    assertEquals(1140, p.y(500));
    assertEquals(310, p.find("Search").bounds.centerX());
    assertNotEquals(p.fingerprint, new Page(sample("Search", 340)).fingerprint);
    assertNotEquals(p.fingerprint, new Page(sample("Play", 300)).fingerprint);
    n.setPassword(true);
    assertTrue(new Page(n).blocked);
    assertTrue(new Page(sample("Enter verification code", 300)).blocked);
    assertTrue(new Page(sample("Send", 380)).unsafeAt(180, 420));
    n = sample("Search", 300);
    Shadows.shadowOf(n).addChild(sample("Search", 540));
    assertNull(new Page(n).find("Search"));
  }

  @Test
  public void clickAndType() {
    ServiceController<Pilot> pc = Robolectric.buildService(Pilot.class).create();
    try {
      Pilot pilot = pc.get();
      AccessibilityNodeInfo n = sample("Search", 300);
      Page p = new Page(n);
      pilot.click(p.find("Search"), false);
      assertTrue(
          Shadows.shadowOf(n).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_CLICK));
      AccessibilityNodeInfo field = sample("Note here", 680);
      field.setEditable(true);
      field.setFocused(true);
      Page q = new Page(field);
      assertNotNull(q.editor());
      pilot.write(q.editor(), "తెలుగు");
      assertTrue(
          Shadows.shadowOf(field)
              .getPerformedActions()
              .contains(AccessibilityNodeInfo.ACTION_SET_TEXT));
      field.setPassword(true);
      assertFalse(pilot.write(q.editor(), "test"));
    } finally {
      pc.destroy();
    }
  }

  @Implements(android.accessibilityservice.AccessibilityService.class)
  public static class TestService extends org.robolectric.shadows.ShadowAccessibilityService {
    static AccessibilityNodeInfo root;

    @Implementation
    protected AccessibilityNodeInfo getRootInActiveWindow() {
      return root;
    }
  }

  void advance(int ms) {
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
  }

  @Test
  @Config(shadows = {TestService.class})
  public void fullLocalActionSequence() {
    ServiceController<Pilot> pc = Robolectric.buildService(Pilot.class).create();
    Pilot pilot = pc.get();
    Pilot.current = pilot;
    ServiceController<Session> sc = Robolectric.buildService(Session.class).create();
    Session s = sc.get();
    try {
      s.onStartCommand(
          new Intent().putExtra("mic", false).putExtra("live", false).putExtra("share", false),
          0,
          1);
      advance(150);
      assertTrue(Session.current == s);
      AccessibilityNodeInfo search = sample("Search", 820);
      TestService.root = search;
      assertNotNull("active app", pilot.inspect());
      s.bar.type.performClick();
      s.bar.field.setText("tap Search");
      s.bar.send();
      advance(400);
      assertNotNull("manual review", s.pending);
      assertTrue(Shadows.shadowOf(search).getPerformedActions().isEmpty());
      s.confirm(true);
      advance(650);
      assertTrue(
          "reviewed click",
          Shadows.shadowOf(search)
              .getPerformedActions()
              .contains(AccessibilityNodeInfo.ACTION_CLICK));
      AccessibilityNodeInfo field = sample("Note", 815);
      field.setEditable(true);
      field.setFocused(true);
      TestService.root = field;
      s.submit("type Orchid text");
      assertNotNull(s.pending);
      s.confirm(true);
      advance(650);
      assertTrue(
          "reviewed set text",
          Shadows.shadowOf(field)
              .getPerformedActions()
              .contains(AccessibilityNodeInfo.ACTION_SET_TEXT));
      AccessibilityNodeInfo send = sample("Send", 825);
      TestService.root = send;
      s.submit("tap Send");
      advance(600);
      assertNull(s.pending);
      assertTrue("explicit Send blocked", Shadows.shadowOf(send).getPerformedActions().isEmpty());
      AccessibilityNodeInfo other = sample("Next", 815);
      TestService.root = other;
      s.submit("tap Next");
      assertNotNull(s.pending);
      s.confirm(true);
      TestService.root = send;
      advance(650);
      assertTrue(
          "stale target",
          Shadows.shadowOf(other).getPerformedActions().isEmpty()
              && Shadows.shadowOf(send).getPerformedActions().isEmpty());
      TestService.root = other;
      s.submit("tap Next");
      s.confirm(true);
      s.togglePause();
      advance(700);
      assertTrue("pause cancels pending", Shadows.shadowOf(other).getPerformedActions().isEmpty());
      s.end("end");
      assertNull(Session.current);
    } finally {
      sc.destroy();
      pc.destroy();
      TestService.root = null;
      Pilot.current = null;
      Session.last = "";
    }
  }
}
