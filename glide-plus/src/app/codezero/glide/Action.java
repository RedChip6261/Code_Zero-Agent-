package app.codezero.glideplus;

import java.util.*;
import java.util.regex.*;

final class Action {
  static final String[] OPS = {
    "open",
    "search_youtube",
    "home",
    "back",
    "recents",
    "scroll",
    "tap",
    "hold",
    "type",
    "copy",
    "paste",
    "media",
    "prepare_call",
    "drag",
    "point",
    "circle",
    "arrow",
    "note",
    "draw",
    "captions",
    "clear",
    "wait",
    "pause",
    "stop"
  };
  static final Set<String> VISUAL =
      Set.of("tap", "hold", "type", "copy", "paste", "drag", "scroll", "point", "circle", "arrow", "note", "draw");
  static final Set<String> GUIDE =
      Set.of(
          "point", "circle", "arrow", "note", "draw", "captions", "clear", "pause", "stop", "wait");
  final String op, text;
  final int x, y, x2, y2;

  Action(String op, String text) {
    this(op, text, -1, -1, -1, -1);
  }

  Action(String op, String text, int x, int y, int x2, int y2) {
    this.op = op;
    this.text = text.trim();
    this.x = x;
    this.y = y;
    this.x2 = x2;
    this.y2 = y2;
  }

  static boolean pos(int x, int y) {
    return x >= 0 && x <= 1000 && y >= 0 && y <= 1000;
  }

  boolean valid() {
    if (!Arrays.asList(OPS).contains(op) || text.length() > 2000) return false;
    switch (op) {
      case "open":
        return !text.isEmpty() && text.length() <= 80 && !text.matches(".*[:/\\\\].*");
      case "prepare_call":
      case "search_youtube":
      case "type":
        return !text.isEmpty();
      case "media":
        return Set.of("play", "pause", "next", "previous").contains(text);
      case "scroll":
        return Set.of("up", "down", "left", "right").contains(text);
      case "drag":
      case "arrow":
        return pos(x, y) && pos(x2, y2);
      case "tap":
      case "hold":
      case "point":
      case "circle":
        return pos(x, y) || !text.isEmpty();
      case "draw":
        return drawing(text) != null;
      case "captions":
        return Set.of("dark", "light", "mint", "lavender").contains(text);
      case "note":
        return !text.isEmpty() && text.length() <= 180;
      default:
        return true;
    }
  }

  static int[] drawing(String text) {
    String[] pts = text.trim().split(" +");
    if (pts.length < 2 || pts.length > 32) return null;
    int[] xy = new int[pts.length * 2];
    int i = 0;
    for (String pair : pts) {
      if (!pair.matches("[0-9]{1,4},[0-9]{1,4}")) return null;
      String[] parts = pair.split(",");
      int x = Integer.parseInt(parts[0]), y = Integer.parseInt(parts[1]);
      if (!pos(x, y)) return null;
      xy[i++] = x;
      xy[i++] = y;
    }
    return xy;
  }

  String describe() {
    return op.replace('_', ' ')
        + " "
        + (text.isEmpty() ? (x < 0 ? "" : "(" + x + ", " + y + ")") : text);
  }

  static String norm(String s) {
    return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
  }

  static String alias(String s) {
    return norm(s)
        .replace("యూట్యూబ్", "youtube")
        .replace("యూట్యూబు", "youtube")
        .replace("యూ ట్యూబ్", "youtube")
        .replace("you tube", "youtube")
        .replace("వాట్సాప్", "whatsapp")
        .replace("కెమెరా", "camera")
        .replace("గూగుల్", "google")
        .replace("క్రోమ్", "chrome")
        .replace("ఇన్స్టాగ్రామ్", "instagram")
        .replace("ఓపెన్", "open")
        .replace("తెరవండి", "open")
        .replace("తెరువు", "open")
        .replace("స్క్రోల్", "scroll")
        .replace("కిందకి", "down")
        .replace("పైకి", "up")
        .replace("చెయ్యి", "chey")
        .replace("చెయ్", "chey")
        .replace("చేయి", "chey")
        .replace("చేయండి", "chey")
        .replace("సెర్చ్", "search")
        .replace("లో ", " lo ")
        .replaceAll(" +", " ")
        .trim();
  }

  static Action parse(String raw) {
    String q =
        alias(raw)
            .replaceFirst("^(?:please |glide |hey glide )+", "")
            .replaceFirst(
                " (?:please|chey|chei|cheyyi|cheyyandi|cheyi|cheyandi|cheyy|చేయు|cheyu)$", "")
            .trim();
    if (q.matches("stop|stop session|end session|stop glide|ఆపు|ఆపండి|aapu"))
      return new Action("stop", "");
    if (q.startsWith("call ") && raw.trim().length() > 5 && !q.contains(" and ")) return new Action("prepare_call", raw.trim().substring(5).trim());
    if (q.matches("play|play video|play music")) return new Action("media", "play");
    if (q.matches("pause video|pause music")) return new Action("media", "pause");
    if (q.matches("copy|copy text")) return new Action("copy", "");
    if (q.matches("paste|paste text|పేస్ట్|పేస్ట్ chey")) return new Action("paste", "");
    if (q.matches("scroll|swipe")) return new Action("scroll", "down");
    if (q.matches("minimize|minimize app|close app|మినిమైజ్")) return new Action("home", "");
    if (q.matches("pause|pause glide|pause session")) return new Action("pause", "");
    if (q.matches("(dark|light|mint|lavender) captions"))
      return new Action("captions", q.split(" ")[0]);
    if (q.matches("clear marks|clear drawings|clear annotations")) return new Action("clear", "");
    if (q.matches("home|go home|home screen|హోమ్|go to home")) return new Action("home", "");
    if (q.matches("back|go back|వెనక్కి|venakki")) return new Action("back", "");
    if (q.matches("recent apps|recents|show recents")) return new Action("recents", "");
    Matcher m =
        Pattern.compile("(?:scroll|swipe) (up|down|left|right)|(up|down|left|right) scroll")
            .matcher(q);
    if (m.matches()) return new Action("scroll", m.group(1) != null ? m.group(1) : m.group(2));
    m =
        Pattern.compile(
                "(?:search (?:on )?youtube (?:for )?|youtube (?:lo )?search (?:for )?)(.+)|youtube"
                    + " lo (.+) search")
            .matcher(q);
    if (m.matches())
      return new Action("search_youtube", m.group(1) != null ? m.group(1) : m.group(2));
    m =
        Pattern.compile(
                "(?i)^\\s*(copy|type|tap|click|point to|show me|long press|circle|note)\\s+(.+)\\s*$",
                Pattern.DOTALL)
            .matcher(raw);
    if (m.matches()) {
      String v = m.group(1).toLowerCase(Locale.ROOT);
      if (v.equals("click")) v = "tap";
      if (v.equals("show me") || v.equals("point to")) v = "point";
      if (v.equals("long press")) v = "hold";
      return new Action(v, m.group(2));
    }
    m = Pattern.compile("(?:(?:open|launch|start) (.+)|(.+?) (?:open|teruvu|theruvu))").matcher(q);
    if (m.matches()) {
      String name =
          (m.group(1) != null ? m.group(1) : m.group(2)).replaceFirst(" (?:app|ni|nu)$", "");
      if (!name.matches(".*\\b(?:and|then|next|tarvata|తర్వాత)\\b.*"))
        return new Action("open", name);
    }
    return null;
  }

  static boolean blocked(String pkg) {
    String p = pkg.toLowerCase(Locale.ROOT);
    return p.isEmpty()
        || p.equals("app.codezero.glideplus") || p.equals("app.codezero.glide")
        || p.startsWith("com.android.systemui")
        || p.matches(
            ".*(permissioncontroller|packageinstaller|password|authenticator|bank|wallet|paytm|phonepe|gpay|apps.nbu.paisa|paypal|bitwarden|onepass|keepass|keychain|lastpass|android.settings|settings.intelligence|incognito|credential|keyguard|aegis|passmanager|securefolder).*");
  }

  static boolean sensitive(String s) {
    String t = " " + norm(s) + " ";
    for (String v :
        new String[] {
          "password",
          "passcode",
          "verification code",
          "security code",
          "one time password",
          "otp",
          "pin code",
          "enter pin",
          "upi pin",
          "card number",
          "cvv",
          "passkey",
          "recovery phrase",
          "private key",
          "api key",
          "పాస్ వర్డ్",
          "ఓటీపీ"
        }) if (t.contains(" " + v + " ")) return true;
    return false;
  }

  static boolean finalStep(String s) {
    return Pattern.compile(
            "(^|\\s)(send|submit|buy|purchase|pay|transfer|order|checkout|post|publish|share|delete|erase|uninstall|remove|confirm|accept|allow|grant|install|authorize|join|subscribe|call|dial|book|agree|sign"
                + " in|log in|save"
                + " changes|reset|block|report|పంపు|పంపండి|చెల్లించు|తొలగించు|అనుమతించు|కొను)(\\s|$)")
        .matcher(norm(s))
        .find();
  }

  boolean needsCheck(boolean auto, String exactLabel) {
    if (GUIDE.contains(op)
        || Set.of("open", "back", "home", "recents", "scroll", "search_youtube", "prepare_call").contains(op))
      return false;
    if (!auto) return true;
    if (Set.of("type", "copy", "paste", "media").contains(op)) return false;
    // A fresh unique named target is eligible; blind coordinates and drags still require review.
    if (op.equals("tap") && exactLabel != null && !finalStep(exactLabel)) return false;
    return true;
  }
}
