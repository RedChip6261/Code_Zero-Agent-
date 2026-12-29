package app.codezero.glideplus;

import android.os.*;
import android.util.Base64;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import okio.ByteString;
import org.json.*;

final class Live extends WebSocketListener {
  interface Listener {
    void ready();

    void receive(JSONObject message);

    void failed(String reason);
  }

  private static final OkHttpClient CLIENT =
      new OkHttpClient.Builder()
          .followRedirects(false)
          .followSslRedirects(false)
          .retryOnConnectionFailure(false)
          .connectTimeout(12, TimeUnit.SECONDS)
          .pingInterval(14, TimeUnit.SECONDS)
          .build();
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final Listener listener;
  private final String config;
  private volatile WebSocket socket;
  private volatile boolean closed, connected;

  Live(String key, JSONObject setup, Listener listener) {
    this.listener = listener;
    config = setup.toString();
    HttpUrl url =
        HttpUrl.get(
                "https://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
            .newBuilder()
            .addQueryParameter("key", key)
            .build();
    socket = CLIENT.newWebSocket(new Request.Builder().url(url).build(), this);
    ui.postDelayed(
        () -> {
          if (!connected) end("Gemini did not confirm the connection in 20 seconds.");
        },
        20000);
  }

  @Override
  public void onOpen(WebSocket ws, Response response) {
    if (!closed) ws.send(config);
    else ws.cancel();
  }

  @Override
  public void onMessage(WebSocket ws, ByteString data) {
    onMessage(ws, data.utf8());
  }

  @Override
  public void onMessage(WebSocket ws, String data) {
    if (closed) return;
    try {
      JSONObject o = new JSONObject(data);
      ui.post(
          () -> {
            if (closed) return;
            if (o.has("setupComplete")) {
              connected = true;
              listener.ready();
            } else if (o.has("error")) {
              JSONObject e = o.optJSONObject("error");
              end(Wire.error(e == null ? 0 : e.optInt("code")));
            } else if (connected) listener.receive(o);
          });
    } catch (JSONException e) {
      end("Invalid Gemini response. Reconnect to continue.");
    }
  }

  boolean send(JSONObject payload) {
    WebSocket ws = socket;
    if (closed || !connected || ws == null) return false;
    if (ws.queueSize() > 1500000L || !ws.send(payload.toString())) {
      end("Network too slow for Live. Session stopped.");
      return false;
    }
    return true;
  }

  void pcm(byte[] data, int n) {
    if (!closed && connected)
      send(Wire.media(true, Base64.encodeToString(data, 0, n, Base64.NO_WRAP)));
  }

  @Override
  public void onFailure(WebSocket ws, Throwable e, Response r) {
    end(Wire.error(r == null ? 0 : r.code()));
  }

  @Override
  public void onClosing(WebSocket ws, int code, String reason) {
    end(Wire.error(code));
  }

  @Override
  public void onClosed(WebSocket ws, int code, String reason) {
    end(Wire.error(code));
  }

  private void end(String msg) {
    ui.post(
        () -> {
          if (!closed) {
            close();
            listener.failed(msg);
          }
        });
  }

  void close() {
    closed = true;
    connected = false;
    ui.removeCallbacksAndMessages(null);
    if (socket != null) socket.cancel();
  }
}
