package app.codezero.glideplus;

import java.util.*;
import org.json.*;

public class Test {
  static int n = 0;

  static void check(boolean good, String label) {
    if (!good) throw new AssertionError(label);
    n++;
    System.out.println("ok " + n + " " + label);
  }

  static void parse(String raw, String op, String target) {
    Action a = Action.parse(raw);
    check(
        a != null && a.valid() && op.equals(a.op) && target.equals(a.text),
        raw + " -> " + op + " " + target);
  }

  public static void main(String[] argv) throws Exception {
    parse("Open YouTube", "open", "youtube");
    parse("YouTube ఓపెన్ చేయి", "open", "youtube");
    parse("యూట్యూబ్ ఓపెన్ చేయి", "open", "youtube");
    parse("యూట్యూబ్ తెరువు", "open", "youtube");
    parse("youtube open cheyyi", "open", "youtube");
    parse("open you tube please", "open", "youtube");
    parse("YouTube lo Telugu news search chey", "search_youtube", "telugu news");
    parse("యూట్యూబ్ లో తెలుగు పాటలు సెర్చ్ చేయి", "search_youtube", "తెలుగు పాటలు");
    parse("Search YouTube for wildlife", "search_youtube", "wildlife");
    parse("open camera", "open", "camera");
    parse("గూగుల్ ఓపెన్ చెయ్", "open", "google");
    parse("type Good Morning!", "type", "Good Morning!");
    parse("tap Search", "tap", "Search");
    parse("click Home", "tap", "Home");
    parse("long press Message", "hold", "Message");
    parse("point to Sort", "point", "Sort");
    parse("scroll down", "scroll", "down");
    parse("పైకి స్క్రోల్ చేయి", "scroll", "up");
    parse("pause", "pause", "");
    parse("ఆపు", "stop", "");
    parse("stop session", "stop", "");
    parse("mint captions", "captions", "mint");
    check(new Action("draw", "0,0 210,450 400,400").valid(), "valid freehand hint");
    check(!new Action("draw", "0,0 2000,100").valid(), "reject out-of-range drawing");
    check(!new Action("draw", "123,234").valid(), "reject incomplete drawing");
    parse("go home", "home", "");
    parse("back", "back", "");
    parse("show recents", "recents", "");
    check(Action.parse("Open YouTube and find a song") == null, "multi-step request goes to model");
    check(!new Action("open", "https://invalid").valid(), "arbitrary open URL rejected");
    check(!new Action("shell", "foo").valid(), "unknown action rejected");
    check(
        Action.blocked("com.android.settings")
            && Action.blocked("com.android.permissioncontroller")
            && Action.blocked("com.example.bank"),
        "sensitive app paths blocked");
    check(
        Action.sensitive("Type your verification code") && Action.sensitive("secret_password"),
        "sensitive labels");
    check(
        Action.finalStep("Send message") && Action.finalStep("Pay now") && Action.finalStep("పంపు"),
        "direct final steps");
    check(new Action("tap", "Search").needsCheck(false, "Search"), "default manual review");
    check(!new Action("tap", "Search").needsCheck(true, "Search"), "opt-in search");
    check(new Action("tap", "Search").needsCheck(true, null), "coordinates require review");
    check(!new Action("type", "hello").needsCheck(true, null), "focused text edit directly");
    check(!new Action("tap", "Orchid chat").needsCheck(true, "Orchid chat"), "unique chat directly");
    check(new Action("tap", "Send").needsCheck(true, "Send"), "final send review");
    check(new Action("tap", "Unknown").needsCheck(true, null), "unknown remains review");
    parse("scroll", "scroll", "down");
    parse("copy text", "copy", "");
    parse("paste", "paste", "");
    parse("play", "media", "play");
    parse("call Naveen", "prepare_call", "Naveen");

    check(new Action("drag", "", 1, 2, 3, 1001).valid() == false, "bounds");
    for (boolean guide : new boolean[] {true, false})
      for (boolean share : new boolean[] {true, false}) {
        JSONObject setup =
            new JSONObject(Wire.setup(Wire.MODEL, "", guide, share).toString())
                .getJSONObject("setup");
        JSONArray ops =
            setup
                .getJSONArray("tools")
                .getJSONObject(0)
                .getJSONArray("functionDeclarations")
                .getJSONObject(0)
                .getJSONObject("parameters")
                .getJSONObject("properties")
                .getJSONObject("op")
                .getJSONArray("enum");
        check(
            ops.toString().contains("\"tap\"") == (!guide && share),
            "tap schema guide=" + guide + " share=" + share);
        check(
            ops.toString().contains("\"point\"") == share,
            "pointer schema guide=" + guide + " share=" + share);
        check(
            setup.getString("model").equals("models/gemini-live-1")
                && setup.has("outputAudioTranscription")
                && setup.has("inputAudioTranscription"),
            "Live setup");
      }
    JSONObject a =
        Wire.obj("name", "phone", "id", "T1", "args", Wire.obj("op", "tap", "x", 333, "y", 501));
    check(Wire.action(new JSONObject(a.toString())).y == 501, "valid tool call");
    a.getJSONObject("args").put("x", -40);
    check(Wire.action(a) == null, "reject bad x");
    a.getJSONObject("args").put("x", 1001);
    check(Wire.action(a) == null, "reject oversized x");
    a.getJSONObject("args").put("x", "1");
    check(Wire.action(a) == null, "reject string coordinate");
    a.put("name", "unknown");
    check(Wire.action(a) == null, "reject wrong function");
    JSONObject reply = Wire.reply(Wire.array(Wire.result("T1", "ok")));
    check(
        reply
            .getJSONObject("toolResponse")
            .getJSONArray("functionResponses")
            .getJSONObject(0)
            .getString("id")
            .equals("T1"),
        "function response ID");
    check(
        Wire.media(false, "data")
            .getJSONObject("realtimeInput")
            .getJSONObject("video")
            .getString("mimeType")
            .equals("image/jpeg"),
        "image format");
    check(
        Wire.media(true, "data")
            .getJSONObject("realtimeInput")
            .getJSONObject("audio")
            .getString("mimeType")
            .equals("audio/pcm;rate=16000"),
        "mic format");
    check(
        Wire.text("తెలుగు").getJSONObject("realtimeInput").getString("text").equals("తెలుగు"),
        "Telugu text transport");
    System.out.println(n + " checks passed");
  }
}
