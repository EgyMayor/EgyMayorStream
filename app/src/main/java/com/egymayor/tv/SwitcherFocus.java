package com.egymayor.tv;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a direction key takes the focus in the Switch account dialog. Pure decision, so a test and the screen agree.
 *
 * The dialog is a column of rows, and every row is one or more cells: a card row is one cell (the account itself, the
 * "All accounts combined" row, "+ Add account", "Import / export"), an account row is three - the card and its two
 * arrows.
 *
 * Up and Down are the rows: whichever cell is focused, the press lands on the next row's card, and the ends wrap. That
 * is what a remote expects - he moves between accounts with Up and Down and should never have to land on an arrow
 * first. Left and Right are the row he is on: Right steps out to that row's arrows, Left steps back to the card.
 */
final class SwitcherFocus {
  static final int KEY_DOWN = 20, KEY_UP = 19, KEY_LEFT = 21, KEY_RIGHT = 22;

  private SwitcherFocus() { }

  /**
   * cells[r][c] is true when that cell can take focus right now - an arrow at the end of the list is disabled and is
   * not a cell at all. Returns {row, column}, or null when there is nothing that way.
   */
  static int[] next(boolean[][] cells, int row, int column, int key) {
    if (cells == null || cells.length == 0) return null;
    int rows = cells.length;
    if (row < 0 || row >= rows || column < 0 || column >= cells[row].length) return null;
    // Left and right stay inside the row: out to that row's arrows, and back to the row itself.
    if (key == KEY_LEFT) {
      for (int c = column - 1; c >= 0; c--) if (cells[row][c]) return new int[]{row, c};
      return null;
    }
    if (key == KEY_RIGHT) {
      for (int c = column + 1; c < cells[row].length; c++) if (cells[row][c]) return new int[]{row, c};
      return null;
    }
    if (key != KEY_DOWN && key != KEY_UP) return null;
    // Up and down are the rows, whichever cell he is on: from a row's card, from its up arrow or from its down arrow,
    // the press lands on the next row's card. He presses Up and Down to move between accounts, not to walk a column of
    // arrows, and the arrows are reached with Right where they are. The ends wrap, as the card column always did, so
    // nothing in the list is out of reach from the remote.
    boolean down = key == KEY_DOWN;
    for (int k = 1; k <= rows; k++) {
      int r = ((row + (down ? k : -k)) % rows + rows) % rows;
      if (r == row) break;
      if (cells[r].length > 0 && cells[r][0]) return new int[]{r, 0};
    }
    return null;
  }
}
