package app.codezero.glideqa;

import android.app.Activity;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

public class Fixture extends Activity {
  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(32, 440, 32, 22);
    TextView heading = new TextView(this);
    heading.setText("Orchid • Test note");
    root.addView(heading);
    EditText box = new EditText(this);
    box.setHint("Note here");
    box.setShowSoftInputOnFocus(false);
    root.addView(box);
    Button button = new Button(this);
    button.setText("Search");
    button.setAllCaps(false);
    root.addView(button);
    button.setOnClickListener(
        v -> {
          heading.setText("Search activated");
          box.requestFocus();
        });
    Button send = new Button(this);
    send.setText("Send");
    send.setOnClickListener(v -> heading.setText("Unexpected click"));
    root.addView(send);
    setContentView(root);
  }
}
