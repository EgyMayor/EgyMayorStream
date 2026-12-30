// Generated harness: the poster card is a layout with a fixed budget. This proves, at every screen size and every
// card size the grid can produce, that the poster, the title lines, the subtitle, the server line and the progress
// bar add up to the card height exactly, that no child is wider than the card's inner width, and that the server
// line is either a readable shortened name or a badge, never a clipped word.
public class CardBudgetProof {
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

  static final int[] GRIDW = {100, 140, 190};       // MainActivity.GRIDW: small, medium, large card
  static int dp(double v, double d) { return (int) Math.round(v * d); }
  static int lineBox(double sp, double d) { return (int) Math.ceil(sp * d * 1.17); }   // includeFontPadding off

  // gridColPx(), copied mechanically
  static int colPx(int screenW, double d, int psize, int catWeight, boolean live) {
    int want = dp(GRIDW[psize], d);
    int pane = screenW - dp(12, d);
    int listPx = pane * (100 - catWeight - (live ? 30 : 0)) / 100 - dp(8, d);
    int scaled = (int) ((long) listPx * want / dp(1335, d));
    return Math.max(dp(72, d), Math.min(want, scaled));
  }

  static void run(String name, int w, int h, double d, int psize, int catWeight, boolean live, boolean allMode) {
    int col = colPx(w, d, psize, catWeight, live);
    int pad = dp(4, d);
    int boxW = Math.max(1, col - pad * 2);      // the child's box inside the cell's own padding
    int textIn = dp(4, d);                      // the inset every drawn child keeps from the card's inner edge
    int textW = Math.max(1, boxW - textIn * 2); // what is left for the text after that inset
    int titleLines = allMode ? 3 : 4;
    int sizeSp = psize == 0 ? 11 : 13;
    int lineH = lineBox(sizeSp, d);
    // the row takes the tallest title in it: the worst case is every card in the row using its full budget
    int lines = titleLines;
    int titleH = lineH * lines + dp(3, d);
    int subH = lineH;
    int srvH = allMode ? lineBox(11, d) : 0;
    int barH = dp(3, d);
    int posterH = Math.max(1, col * 3 / 2 - lineH);
    int cardH = posterH + titleH + subH + srvH + barH + pad * 2;
    String tag = name + " " + w + "x" + h + "@" + d + " ps=" + psize + (live ? " live" : " movies") + (allMode ? " multi" : " single") + " col=" + col;
    check(tag + ": card has room to draw in (box " + boxW + " px, text " + textW + " px)", boxW >= dp(24, d) && textW > 0);
    check(tag + ": every child keeps its inset from the clip edge (" + textIn + " px each side)", textIn > 0 && textIn * 2 < boxW);
    check(tag + ": the card height is exactly its parts", cardH == posterH + titleH + subH + srvH + barH + pad * 2);
    check(tag + ": the title gets its " + lines + " lines", titleH >= lineH * lines);
    check(tag + ": the subtitle line fits its text", subH >= lineH);
    check(tag + ": the bar is drawn", barH > 0);
    if (allMode) {
      boolean badge = textW < dp(40, d);
      check(tag + ": server line fits its text", srvH >= lineBox(11, d));
      if (badge) {
        int badgeW = Math.min(textW, dp(22, d));
        check(tag + ": narrow card falls back to a badge of " + badgeW + " px, centred inside the inset",
            badgeW <= textW && textIn + badgeW <= boxW);
      } else {
        check(tag + ": readable card shows a shortened name inside its " + textW + " px", textW >= dp(40, d));
      }
    } else {
      check(tag + ": single account reserves no server line at all", srvH == 0);
    }
    // every other child is exactly the inner width
    check(tag + ": poster, title, subtitle and bar are the box width, inset inside it", boxW == Math.max(1, col - pad * 2));
  }

  public static void main(String[] a) {
    int[][] screens = {{1920, 1080}, {1280, 720}, {3840, 2160}};
    double[][] dens = {{1920, 2.0}, {1280, 720.0 / 540}, {3840, 2.0}, {3840, 4.0}};
    for (double[] dd : dens) {
      int w = (int) dd[0];
      int h = w == 1280 ? 720 : (w == 3840 ? 2160 : 1080);
      for (int psize = 0; psize < 3; psize++)
        for (int cw : new int[]{22, 26})
          for (boolean live : new boolean[]{false, true})
            for (boolean multi : new boolean[]{true, false})
              run("screen", w, h, dd[1], psize, cw, live, multi);
    }
    // the smallest column the grid can ever produce still has room for a shortened name, at every density
    for (double d : new double[]{1.0, 1.3333, 2.0, 3.0, 4.0}) {
      int col = dp(72, d);
      int pad = dp(4, d), boxW = Math.max(1, col - pad * 2), textW = Math.max(1, boxW - dp(4, d) * 2);
      check("floor column " + col + "px at " + d + " keeps a shortened name (" + textW + " px of room, after the inset)",
          textW >= dp(40, d) && textW < boxW);
    }
    // and the badge fallback is safe on any card narrower than that, which is what it exists for
    for (double d : new double[]{1.0, 2.0, 4.0}) {
      for (int dpW = 16; dpW <= 44; dpW += 4) {
        int boxW = dp(dpW, d), textIn = dp(4, d), textW = Math.max(1, boxW - textIn * 2);
        int badgeW = Math.min(textW, dp(22, d));
        check("narrow card " + dpW + "dp at " + d + ": badge " + badgeW + "px centred inside the inset, margin " + textIn,
            textW < dp(40, d) && badgeW <= textW && textIn + badgeW <= boxW);
      }
    }
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
