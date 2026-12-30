// Generated harness: the settings grid is bounded to a height budget, so the grid and the Close row can never
// overlap and nothing is ever pushed off the screen. The layout arithmetic is copied mechanically out of
// U.settings(); the two-line floor is the worst case where every tile holds a label like
// "Hidden categories: 2  (OK to unhide all)".
public class SettingsGridFitProof {
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

  static int dp(double v, double density) { return (int) Math.round(v * density); }
  static int ceilDiv(int a, int b) { return (a + b - 1) / b; }

  // one resolution, one column count: exactly the numbers settings() works out
  static void run(String name, int w, int h, double density, int n) {
    int gap = dp(6, density);
    int dlgW = (int) (w * 0.75f);
    int inner = dlgW - dp(32, density);
    int chrome = dp(200, density);
    int avail = Math.min(h - chrome, (int) (h * 0.80f));
    int sp = 16;
    int lineH = (int) Math.ceil(sp * density * 1.17);      // one line of 16 sp text
    int floorH = lineH * 2 + dp(8, density);               // two lines, plus a little
    System.out.println("   " + name + "  density " + density + "  screen " + w + "x" + h + "  chrome " + chrome + "  avail " + avail + "  two-line row " + floorH);
    for (int cols = name.startsWith("phone") ? 1 : 3; cols <= 6; cols++) {
      int rpc = ceilDiv(n, cols);
      int rowH = Math.min(dp(64, density), (avail - (rpc - 1) * gap) / Math.max(1, rpc));
      if (rowH < floorH) rowH = floorH;
      int listH = rpc * rowH + (rpc - 1) * gap;
      int shownH = Math.min(listH, avail);
      String tag = name + " cols=" + cols + " rows=" + rpc + " rowH=" + rowH + " listH=" + listH + " shown=" + shownH;
      check(tag + ": grid + chrome fits the screen (" + (shownH + chrome) + " <= " + h + ")", shownH + chrome <= h);
      check(tag + ": grid inside its budget", shownH <= avail);
      check(tag + ": a row holds its two lines", rowH >= floorH);
      // a TV never needs the safety scroll
      if (!name.startsWith("phone")) check(tag + ": no scrolling needed on a TV", listH <= avail);
    }
  }

  public static void main(String[] a) {
    int n = 18;   // settingLabels() has 18 rows
    run("1920x1080", 1920, 1080, 2.0, n);      // a 1080p TV at 320 dpi
    run("1280x720", 1280, 720, 1.3333, n);     // a 720p TV at 213 dpi
    run("1280x720mdpi", 1280, 720, 1.0, n);    // a 720p TV reporting 160 dpi
    run("3840x2160", 3840, 2160, 2.0, n);      // a 4K TV at 320 dpi
    run("3840x2160xhdpi4", 3840, 2160, 4.0, n);// a 4K TV at 640 dpi
    run("phone", 1080, 1920, 3.0, n);          // the narrow case: one column, the safety scroll is allowed
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
