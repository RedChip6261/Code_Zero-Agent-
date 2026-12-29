package app.codezero.glideplus;

import android.app.*;
import android.content.*;
import android.service.quicksettings.*;

public final class GlideTile extends TileService {
  static void refresh(Context c) {
    requestListeningState(c, new ComponentName(c, GlideTile.class));
  }

  @Override
  public void onStartListening() {
    super.onStartListening();
    update();
  }

  void update() {
    Tile t = getQsTile();
    if (t == null) return;
    boolean on = Session.current != null;
    t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
    t.setLabel(on ? "Stop Glide" : "Glide");
    t.updateTile();
  }

  @Override
  public void onClick() {
    if (Session.current != null) {
      Session.stopNow("Stopped from Quick Settings.");
      update();
    } else
      startActivityAndCollapse(
          PendingIntent.getActivity(
              this,
              0,
              new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
              PendingIntent.FLAG_IMMUTABLE));
  }
}
