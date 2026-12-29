package app.codezero.glideplus;

import java.util.concurrent.*;
import org.json.*;

public class SocketCheck implements Live.Listener {
  volatile Live client;
  CountDownLatch end = new CountDownLatch(1);
  boolean ready, receipt, response, negative;

  public void ready() {
    if (negative) throw new AssertionError("Unexpected setup");
    ready = true;
    client.send(Wire.text("YouTube ఓపెన్ చేయి"));
    client.pcm(new byte[2560], 2560);
    client.send(Wire.media(false, "/9j/2Q=="));
  }

  public void receive(JSONObject o) {
    if (o.has("toolCall")) {
      JSONObject fn = o.optJSONObject("toolCall").optJSONArray("functionCalls").optJSONObject(0);
      Action a = Wire.action(fn);
      if (!"open".equals(a.op) || !"YouTube".equals(a.text)) throw new AssertionError();
      response =
          client.send(Wire.reply(Wire.array(Wire.result(fn.optString("id"), "test receipt"))));
    }
    if (o.has("serverContent")) {
      receipt = o.optJSONObject("serverContent").optBoolean("turnComplete");
      end.countDown();
    }
  }

  public void failed(String error) {
    if (negative && error.toLowerCase().contains("quota")) response = true;
    end.countDown();
  }

  void run(boolean fail) throws Exception {
    negative = fail;
    client = new Live(fail ? "reject" : "test", Wire.setup(Wire.MODEL, "", false, true), this);
    if (!end.await(12, TimeUnit.SECONDS)
        || (!fail && (!ready || !response || !receipt))
        || (fail && (!response || ready))) throw new AssertionError("Protocol check failed");
    client.close();
    if (client.send(Wire.text("must not send"))) throw new AssertionError("Sent after close");
    System.out.println(
        fail
            ? "ok rejected quota and closed"
            : "ok handshake, Telugu, binary server message, PCM and image envelope, tool round"
                  + " trip, closed");
  }

  public static void main(String[] args) {
    try {
      new SocketCheck().run(false);
      new SocketCheck().run(true);
      System.exit(0);
    } catch (Throwable e) {
      e.printStackTrace();
      System.exit(1);
    }
  }
}
