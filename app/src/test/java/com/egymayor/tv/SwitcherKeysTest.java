package com.egymayor.tv;

import android.app.AlertDialog;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowAlertDialog;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The Switch account dialog driven the way a remote drives it: real KeyEvents dispatched through the real dialog, then
 * the question "which view holds the focus now". The earlier tests could not catch his report because neither of them
 * sent a key: one clicked the arrows, the other fed the boolean array straight into the decision. This one presses
 * Down on the screen he presses it on.
 */
@RunWith(RobolectricTestRunner.class)
public class SwitcherKeysTest {
  static void lay(View v) {
    v.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, 1280, 720);
  }
  /** The dialog's column: the group with the most children. */
  static ViewGroup col(View v) {
    ViewGroup best = null;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      if (g.getChildCount() >= 5) best = g;
      for (int i = 0; i < g.getChildCount(); i++) {
        ViewGroup c = col(g.getChildAt(i));
        if (c != null && (best == null || c.getChildCount() > best.getChildCount())) best = c;
      }
    }
    return best;
  }
  static View card(View row) { return ((ViewGroup) row).getChildAt(0); }
  static View up(View row) { return ((ViewGroup) ((ViewGroup) row).getChildAt(1)).getChildAt(0); }
  static View down(View row) { return ((ViewGroup) ((ViewGroup) row).getChildAt(1)).getChildAt(1); }

  static KeyEvent key(int code) { return new KeyEvent(KeyEvent.ACTION_DOWN, code); }

  @Test public void keysMoveTheFocusBetweenRowsAndIntoTheArrows() {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.autoRefresh = false;
    Servers.list.clear(); Servers.results.clear();
    for (int i = 1; i <= 3; i++) {
      Account a = new Account();
      a.id = "k" + i; a.name = "A" + i; a.mode = "xtream";
      a.server = "http://a" + i + ".st:80"; a.user = "u"; a.pass = "p";
      Store.addAccount(RuntimeEnvironment.getApplication(), a);
    }
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    lay(m.getWindow().getDecorView());
    m.accountMenu();
    AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    assertNotNull("the switch account dialog opens", d);
    View decor = d.getWindow().getDecorView();
    lay(decor);
    ViewGroup col = col(decor);
    assertNotNull("the dialog has its column of rows", col);
    // row 0 is All accounts, rows 1..3 the accounts, then Add account and Import / export
    View first = card(col.getChildAt(1)), second = card(col.getChildAt(2)), third = card(col.getChildAt(3));

    first.requestFocus();
    assertSame("the first account's row holds the focus", first, decor.findFocus());
    assertTrue("Down is consumed because the focus moved", d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_DOWN)));
    assertSame("Down from a row lands on the next row, not on an arrow", second, decor.findFocus());
    d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_DOWN));
    assertSame("and again", third, decor.findFocus());
    assertTrue("Up is consumed because the focus moved", d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_UP)));
    assertSame("Up lands on the row above", second, decor.findFocus());

    assertTrue("Right is consumed because the focus moved", d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_RIGHT)));
    assertSame("Right steps out to this row's up arrow", up(col.getChildAt(2)), decor.findFocus());
    d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_RIGHT));
    assertSame("and on to its down arrow", down(col.getChildAt(2)), decor.findFocus());
    assertTrue("Left is consumed because the focus moved", d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_LEFT)));
    assertSame("Left comes back into the row", up(col.getChildAt(2)), decor.findFocus());

    // From an arrow, Down is still the next row: the arrows never own the vertical direction.
    d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_RIGHT));
    assertSame(down(col.getChildAt(2)), decor.findFocus());
    assertTrue("Down from an arrow is consumed because the focus moved", d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_DOWN)));
    assertSame("and it lands on the next row", third, decor.findFocus());

    // A press that cannot move the focus is not eaten: from a row there is nothing to the left, so the event goes back
    // to the platform's own search instead of dying here.
    second.requestFocus();
    assertFalse("Left from a row is not consumed", d.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_LEFT)));
    assertSame("and the focus did not move", second, decor.findFocus());

    // The ends wrap; that is asserted as a decision in SwitcherFocusTest.theRowColumnWrapsAtBothEnds, where the
    // column is the pure array and nothing on screen can move under the assertion.
  }
}
