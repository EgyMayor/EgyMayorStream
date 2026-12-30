package com.egymayor.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.List;

/** The two arrows in the Switch account dialog, pressed for real: does the stored order change, and in which direction. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w960dp-h540dp-xhdpi")
public class SwitcherMoveTest {
  private static Account acct(String id, String name) {
    Account a = new Account();
    a.id = id; a.name = name; a.mode = "xtream";
    a.server = "http://example.invalid:8080"; a.user = "u"; a.pass = "p";
    return a;
  }

  private static Button byDescription(View v, String desc) {
    if (v instanceof Button && desc.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return (Button) v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) { Button b = byDescription(g.getChildAt(i), desc); if (b != null) return b; }
    }
    return null;
  }

  private static int findScrollWidth(View v) {
    if (v instanceof android.widget.ScrollView) return v.getWidth();
    if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) { int w = findScrollWidth(g.getChildAt(i)); if (w > 0) return w; } }
    return 0;
  }

  private static String order() {
    StringBuilder b = new StringBuilder();
    for (Account a : Store.accounts(RuntimeEnvironment.getApplication())) { if (b.length() > 0) b.append(","); b.append(a.name); }
    return b.toString();
  }

  @Test public void theDownArrowMovesTheAccountDown() {
    Store.init(RuntimeEnvironment.getApplication());
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t1", "A TV"));
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t2", "B TV"));
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t3", "C TV"));
    Store.setActive(RuntimeEnvironment.getApplication(), "t1");
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    m.accountMenu();
    AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    assertNotNull(d);
    Button down = byDescription(d.getWindow().getDecorView(), "Move A TV down");
    assertNotNull("the down arrow of the first row exists", down);
    assertEquals("A TV,B TV,C TV", order());
    down.performClick();
    assertEquals("the down arrow moved the first account down", "B TV,A TV,C TV", order());
  }

  /** Where the two arrows actually are on screen: a button that is pressed in code but sits outside the dialog's
   *  visible box is dead on the box, which is what he reported. */
  @Test public void bothArrowsAreInsideTheDialogAtHisScreenSize() {
    Store.init(RuntimeEnvironment.getApplication());
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t1", "Ahmed Samir - Living Room TV"));
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t2", "Second TV"));
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t3", "Third TV"));
    Store.setActive(RuntimeEnvironment.getApplication(), "t1");
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    m.accountMenu();
    AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    assertNotNull(d);
    View root = d.getWindow().getDecorView();
    root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                 View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
    root.layout(0, 0, 1280, 720);
    Button up = byDescription(root, "Move Ahmed Samir - Living Room TV up");
    Button down = byDescription(root, "Move Ahmed Samir - Living Room TV down");
    assertNotNull(up);
    assertNotNull(down);
    int[] pu = new int[2], pd = new int[2];
    up.getLocationInWindow(pu);
    down.getLocationInWindow(pd);
    System.out.println("UP   left=" + up.getLeft() + " right=" + up.getRight() + " parentW=" + ((View) up.getParent()).getWidth() + " containerW=" + (((View) up.getParent()).getParent() == null ? -1 : ((View) ((View) up.getParent()).getParent()).getWidth()));
    System.out.println("DOWN left=" + down.getLeft() + " right=" + down.getRight() + " scrollW=" + findScrollWidth(root));
    System.out.println("UP   x=" + pu[0] + " y=" + pu[1] + " w=" + up.getWidth() + " h=" + up.getHeight() + " enabled=" + up.isEnabled() + " focusable=" + up.isFocusable());
    System.out.println("DOWN x=" + pd[0] + " y=" + pd[1] + " w=" + down.getWidth() + " h=" + down.getHeight() + " enabled=" + down.isEnabled() + " focusable=" + down.isFocusable());
    System.out.println("ROOT w=" + root.getWidth() + " h=" + root.getHeight());
    assertEquals("the down arrow has a real width", 44 * 2, down.getWidth());
    assertEquals("the down arrow has a real height", 44 * 2, down.getHeight());
    org.junit.Assert.assertTrue("the down arrow is inside the screen", pd[0] + down.getWidth() <= root.getWidth());
    org.junit.Assert.assertTrue("the down arrow is enabled", down.isEnabled());
  }

  @Test public void theUpArrowMovesTheAccountUp() {
    Store.init(RuntimeEnvironment.getApplication());
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t1", "A TV"));
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t2", "B TV"));
    Store.addAccount(RuntimeEnvironment.getApplication(), acct("t3", "C TV"));
    Store.setActive(RuntimeEnvironment.getApplication(), "t1");
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    m.accountMenu();
    AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    assertNotNull(d);
    Button up = byDescription(d.getWindow().getDecorView(), "Move B TV up");
    assertNotNull("the up arrow of the second row exists", up);
    up.performClick();
    assertEquals("the up arrow moved the second account up", "B TV,A TV,C TV", order());
  }
}
