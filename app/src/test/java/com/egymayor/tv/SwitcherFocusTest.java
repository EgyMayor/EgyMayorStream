package com.egymayor.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

/**
 * The Switch account dialog's focus path, asserted as a decision rather than as a rendering: which cell the focus is on
 * after each direction. His report was that the down arrow could not be reached from the up arrow, so the row could not
 * be moved downward with the remote.
 *
 * The map is the dialog with three accounts: row 0 "All accounts combined", rows 1-3 the accounts (the first one's up
 * arrow is off at the top of the list), row 4 "+ Add account", row 5 "Import / export".
 */
public class SwitcherFocusTest {
  private static final boolean[][] CELLS = {
      {true},                 // 0  All accounts combined
      {true, false, true},    // 1  account 1: up is off, down is live
      {true, true, true},     // 2  account 2
      {true, true, true},     // 3  account 3
      {true},                 // 4  + Add account
      {true},                 // 5  Import / export / updates
  };

  private static void at(int r, int c, int key, int wantR, int wantC) {
    assertArrayEquals("from (" + r + "," + c + ") on key " + key,
        new int[]{wantR, wantC}, SwitcherFocus.next(CELLS, r, c, key));
  }

  @Test public void downIsAlwaysTheNextRowWhicheverCellHeIsOn() {
    at(2, 0, SwitcherFocus.KEY_DOWN, 3, 0);   // from the row itself
    at(2, 1, SwitcherFocus.KEY_DOWN, 3, 0);   // from its up arrow
    at(2, 2, SwitcherFocus.KEY_DOWN, 3, 0);   // and from its down arrow: never deeper into the arrows
  }

  @Test public void upIsAlwaysThePreviousRow() {
    at(3, 1, SwitcherFocus.KEY_UP, 2, 0);
    at(2, 2, SwitcherFocus.KEY_UP, 1, 0);
  }

  @Test public void theRowColumnWrapsAtBothEnds() {
    assertArrayEquals("down from the last row is the first", new int[]{0, 0},
        SwitcherFocus.next(CELLS, 5, 0, SwitcherFocus.KEY_DOWN));
    assertArrayEquals("and up from the first is the last", new int[]{5, 0},
        SwitcherFocus.next(CELLS, 0, 0, SwitcherFocus.KEY_UP));
    // the arrows are the row's own, so there is nothing to the right of the last one
    assertNull(SwitcherFocus.next(CELLS, 3, 2, SwitcherFocus.KEY_RIGHT));
  }

  @Test public void anArrowThatIsOffIsSkippedNotFocused() {
    // the first account's up arrow is disabled: Right from its card must land on its down arrow
    at(1, 0, SwitcherFocus.KEY_RIGHT, 1, 2);
    // and the card column walks the cards, wrapping at the ends as it always did
    at(0, 0, SwitcherFocus.KEY_DOWN, 1, 0);
    at(0, 0, SwitcherFocus.KEY_UP, 5, 0);
  }

  @Test public void leftAndRightStayInsideTheRow() {
    at(2, 0, SwitcherFocus.KEY_RIGHT, 2, 1);
    at(2, 2, SwitcherFocus.KEY_LEFT, 2, 1);
    // nothing to the left: null, and the caller hands the press back instead of eating it
    assertNull(SwitcherFocus.next(CELLS, 2, 0, SwitcherFocus.KEY_LEFT));
  }

  @Test public void theRowsOtherControlsAreReachableBothWays() {
    at(3, 0, SwitcherFocus.KEY_DOWN, 4, 0);   // from the last account to Add account
    at(4, 0, SwitcherFocus.KEY_DOWN, 5, 0);   // and on to Import / export
    at(5, 0, SwitcherFocus.KEY_UP, 4, 0);
  }
}
