package app.codezero.glideplus;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.util.*;

final class Apps {
  static final Map<String, String> KNOWN =
      Map.ofEntries(
          Map.entry("youtube", "com.google.android.youtube"),
          Map.entry("youtube music", "com.google.android.apps.youtube.music"),
          Map.entry("whatsapp", "com.whatsapp"),
          Map.entry("instagram", "com.instagram.android"),
          Map.entry("chrome", "com.android.chrome"),
          Map.entry("google maps", "com.google.android.apps.maps"),
          Map.entry("maps", "com.google.android.apps.maps"),
          Map.entry("gmail", "com.google.android.gm"),
          Map.entry("photos", "com.google.android.apps.photos"),
          Map.entry("telegram", "org.telegram.messenger"),
          Map.entry("spotify", "com.spotify.music"),
          Map.entry("play store", "com.android.vending"),
          Map.entry("messages", "com.google.android.apps.messaging"),
          Map.entry("calculator", "com.android.calculator2"),
          Map.entry("google", "com.google.android.googlequicksearchbox"),
          Map.entry("google drive", "com.google.android.apps.docs"),
          Map.entry("notes", "com.oneplus.note"),
          Map.entry("clock", "com.google.android.deskclock"));

  static Intent resolve(Context c, Action a) {
    PackageManager pm = c.getPackageManager();
    if (a.op.equals("search_youtube")) {
      Uri url =
          Uri.parse("https://www.youtube.com/results")
              .buildUpon()
              .appendQueryParameter("search_query", a.text)
              .build();
      Intent video = new Intent(Intent.ACTION_VIEW, url).setPackage(KNOWN.get("youtube"));
      if (video.resolveActivity(pm) == null) video.setPackage(null);
      return video;
    }
    String label = Action.alias(a.text);
    if (label.equals("camera")) return new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
    if (label.equals("settings")) return new Intent(android.provider.Settings.ACTION_SETTINGS);
    if (label.equals("phone") || label.equals("dialer")) return new Intent(Intent.ACTION_DIAL);
    if (label.equals("browser"))
      return Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER);
    if (label.equals("contacts"))
      return Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS);
    String pkg = KNOWN.get(label);
    if (pkg != null) {
      Intent found = pm.getLaunchIntentForPackage(pkg);
      if (found != null) return found;
    }
    Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    Intent match = null;
    for (ResolveInfo r : pm.queryIntentActivities(query, 0)) {
      if (!Action.alias(r.loadLabel(pm).toString()).equals(label)) continue;
      if (match != null
          && !r.activityInfo.packageName.equals(match.getComponent().getPackageName())) return null;
      match =
          Intent.makeMainActivity(
              new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
    }
    if (match == null && label.equals("youtube"))
      return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/"));
    return match;
  }

  static String prepareCall(Context c, String target) {
    String number = target.trim();
    if (!number.matches("[+]?[0-9][0-9 ()-]{5,20}")) {
      if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
        return "Contact access is off; enable optional contacts access in Glide Plus settings or provide the number.";
      java.util.Set<String> numbers = new java.util.LinkedHashSet<>();
      android.net.Uri uri = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
      String nameColumn = android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME;
      String numberColumn = android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER;
      try (android.database.Cursor cursor = c.getContentResolver().query(uri, new String[]{nameColumn, numberColumn},
          nameColumn + " = ? COLLATE NOCASE", new String[]{target}, null)) {
        if (cursor != null) while (cursor.moveToNext()) {
          String n = cursor.getString(1);
          if (n != null && n.matches("[+]?[0-9][0-9 ()-]{5,20}")) numbers.add(n.replaceAll("[ ()-]", ""));
        }
      } catch (RuntimeException e) { return "Contacts unavailable."; }
      if (numbers.size() != 1) return numbers.isEmpty() ? "No exact contact found. Give the full name or number." : "More than one number matches. Ask for the exact number.";
      number = numbers.iterator().next();
    }
    number = number.replaceAll("[ ()-]", "");
    try {
      c.startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      return "Dialer requested for the exact number. User must place the call.";
    } catch (RuntimeException e) { return "Dialer unavailable."; }
  }

  static String launch(Context c, Action a) {
    try {
      Intent i = resolve(c, a);
      if (i == null) return "No unique app named " + a.text + ". Try its launcher name.";
      c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      return "Requested "
          + (a.op.equals("search_youtube") ? "YouTube search" : a.text)
          + (i.getData() != null && i.getPackage() == null ? " via link" : "");
    } catch (RuntimeException e) {
      return "Android could not open that app or link.";
    }
  }
}
