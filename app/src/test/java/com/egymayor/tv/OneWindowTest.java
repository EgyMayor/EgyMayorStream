package com.egymayor.tv;

import android.app.AlertDialog;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * One window at a time. The INFO panel and the Player, Buffer and List menus are all windows over the picture, and he
 * asked for exactly one of them on the screen: opening the panel closes a menu, opening a menu closes the panel, and
 * closing the panel leaves nothing behind.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
public class OneWindowTest {
  private PlayerActivity player() {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = "";
    it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    PlayerActivity a = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    a.buildDiagPanel();
    return a;
  }

  @Test public void thePanelAndAMenuAreNeverBothUp() {
    PlayerActivity a = player();
    a.toggleDiagPanel();
    assertTrue("the panel is up", a.diagPanelOn);

    AlertDialog menu = a.picker(new AlertDialog.Builder(a).setTitle("Buffer").setMessage("x"));
    assertFalse("opening a menu closes the panel", a.diagPanelOn);
    assertFalse("and the panel is not on the screen", a.diagBox.getVisibility() == View.VISIBLE);

    a.toggleDiagPanel();
    assertTrue("the panel comes back", a.diagPanelOn);
    assertTrue("and the menu is gone with it", menu == null || !menu.isShowing());
  }

  @Test public void closingThePanelLeavesNothingBehind() {
    PlayerActivity a = player();
    a.toggleDiagPanel();
    assertTrue(a.diagPanelOn);
    a.toggleDiagPanel();
    assertFalse("closed", a.diagPanelOn);
    assertFalse("the panel view is gone", a.diagBox.getVisibility() == View.VISIBLE);
    assertTrue("no menu was left up", a.openPicker == null || !a.openPicker.isShowing());
  }
}
