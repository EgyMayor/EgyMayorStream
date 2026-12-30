// Generated harness: the Settings panel now takes the main screen's background colour. This proves three things
// without a device: the panel and the main screen cannot drift (one constant, one helper), every text tone still
// reads on that colour at TV distance, and the player was left exactly as it was.
import java.io.*;
import java.nio.file.*;

public class SettingsBgProof {
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

  // ---- copied mechanically out of U.java ----
  static final int ERR = rgb(255, 191, 94);
  static final int BLUE = rgb(33, 150, 243);
  static final int BG = rgb(15, 17, 21), SURF = rgb(27, 31, 39), SURF2 = rgb(40, 45, 56), SURF3 = rgb(60, 67, 82), TXT = rgb(236, 238, 242), DIM = rgb(150, 156, 168);
  static int bg(int alpha) { return (BG & 0x00FFFFFF) | ((alpha & 0xFF) << 24); }
  static int rgb(int r, int g, int b) { return 0xFF000000 | (r << 16) | (g << 8) | b; }

  static double lum(int c) {
    double[] v = { ((c >> 16) & 255) / 255.0, ((c >> 8) & 255) / 255.0, (c & 255) / 255.0 };
    double[] l = new double[3];
    for (int i = 0; i < 3; i++) l[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
    return 0.2126 * l[0] + 0.7152 * l[1] + 0.0722 * l[2];
  }
  static double cr(int a, int b) {
    double la = lum(a), lb = lum(b), hi = Math.max(la, lb), lo = Math.min(la, lb);
    return (hi + 0.05) / (lo + 0.05);
  }
  static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }

  public static void main(String[] a) throws Exception {
    check("bg(0xEE) keeps the main screen's RGB " + hex(bg(0xEE)) + " (alpha " + ((bg(0xEE) >>> 24)) + ")",
        (bg(0xEE) & 0xFFFFFF) == (BG & 0xFFFFFF) && (bg(0xEE) >>> 24) == 0xEE);
    check("bg(0xFF) is the main screen colour exactly", bg(0xFF) == BG);
    check("bg(0x80) keeps RGB and takes alpha 0x80", (bg(0x80) & 0xFFFFFF) == (BG & 0xFFFFFF) && (bg(0x80) >>> 24) == 0x80);

    System.out.println("   panel " + hex(BG) + "  row " + hex(SURF2) + "  txt " + hex(TXT) + "  dim " + hex(DIM) + "  blue " + hex(BLUE));
    check("row text TXT on BG " + fmt(cr(TXT, BG)) + " (>= 7)", cr(TXT, BG) >= 7.0);
    check("row text TXT on a SURF2 row " + fmt(cr(TXT, SURF2)) + " (>= 7)", cr(TXT, SURF2) >= 7.0);
    check("dim/hint text DIM on BG " + fmt(cr(DIM, BG)) + " (>= 4.5)", cr(DIM, BG) >= 4.5);
    check("dim/hint text DIM on a SURF2 row " + fmt(cr(DIM, SURF2)) + " (>= 4.5)", cr(DIM, SURF2) >= 4.5);
    check("amber ERR on BG " + fmt(cr(ERR, BG)) + " (>= 4.5)", cr(ERR, BG) >= 4.5);
    check("selected-row ring BLUE on BG " + fmt(cr(BLUE, BG)) + " (>= 3)", cr(BLUE, BG) >= 3.0);
    check("selected-row ring BLUE on a SURF2 row " + fmt(cr(BLUE, SURF2)) + " (>= 3)", cr(BLUE, SURF2) >= 3.0);
    check("a SURF2 row still separates from the panel " + fmt(cr(SURF2, BG)) + " (>= 1.2)", cr(SURF2, BG) >= 1.2);

    String u = read("app/src/main/java/com/egymayor/tv/U.java");
    String pl = read("app/src/main/java/com/egymayor/tv/PlayerActivity.java");
    String pv = read("app/src/main/java/com/egymayor/tv/Preview.java");
    check("U.dlg gives the dialog window the app background", u.contains("d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(g,"));
    check("U.java declares the one helper", u.contains("static int bg(int alpha) { return (BG & 0x00FFFFFF)"));
    check("settings() paints no background of its own", !between(u, "static void settings(final Activity a)", "static Button settingRow").contains("setBackgroundColor"));
    check("player root is still plain black", pl.contains("root.setBackgroundColor(Color.BLACK);"));
    check("player bar fill unchanged", pl.contains("top.setBackgroundColor(0x80000000);"));
    check("player side panel unchanged", pl.contains("sideBox.setBackgroundColor(0xEE101319);"));
    check("player has no U.bg() call", !pl.contains("U.bg("));
    check("preview panel unchanged", pv.contains("box.setBackgroundColor(0xFF000000);") && !pv.contains("U.bg("));

    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
  static String fmt(double d) { return String.format("%.2f:1", d); }
  static String read(String p) throws IOException { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }
  static String between(String s, String from, String to) {
    int i = s.indexOf(from), j = s.indexOf(to);
    return i < 0 || j < 0 ? "" : s.substring(i, j);
  }
}
