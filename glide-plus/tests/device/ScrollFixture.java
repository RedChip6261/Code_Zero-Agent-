package app.codezero.glideqa;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
public final class ScrollFixture extends Activity {
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    TextView label = new TextView(this);
    label.setText("Scroll position 0");
    root.addView(label);
    ScrollView scroll = new ScrollView(this);
    LinearLayout list = new LinearLayout(this);
    list.setOrientation(LinearLayout.VERTICAL);
    for (int i=1;i<=45;i++) {
      TextView row = new TextView(this);
      row.setText("Row " + i);
      row.setMinHeight(160);
      list.addView(row);
    }
    scroll.addView(list);
    root.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));
    scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)-> label.setText("Scroll position " + y));
    setContentView(root);
  }
}
