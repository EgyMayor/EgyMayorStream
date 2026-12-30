package com.egymayor.tv;

import android.view.View;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertTrue;

/**
 * Every line the player puts over the picture wraps inside the screen. His AC3 notice ran off both edges as one line,
 * and the instruction is the part that was cut.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NoteWrapTest {
  static final int W = 1280, H = 720;

  @Test public void aLongNoticeWrapsInsideTheScreen() throws Exception {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = "";
    it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    PlayerActivity a = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    a.msg.setText("This audio is AC3 or DTS, which the built-in player cannot decode. Pick Media3 in the Player menu, "
        + "or press here to play this channel on Media3 now.");
    View v = a.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    TextView m = a.msg;
    int[] loc = new int[2]; m.getLocationInWindow(loc);
    android.text.Layout l = m.getLayout();
    System.out.println("NOTE x=" + loc[0] + " w=" + m.getWidth() + " lines=" + (l == null ? -1 : l.getLineCount())
        + " h=" + m.getHeight());
    assertTrue("the note starts inside the screen", loc[0] >= 0);
    assertTrue("and ends inside it", loc[0] + m.getWidth() <= W);
    assertTrue("and it wraps rather than running off", l != null && l.getLineCount() >= 2);
  }
}
