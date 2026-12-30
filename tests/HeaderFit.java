// Measures the single header row against a real font instead of guessing character widths. Units are dp: at density 1
// a dp is a pixel, so 14 dp of text is measured at 14 px, and the padding, margins and inset below are the numbers the
// layout itself uses since 1.1.57 (header text pinned at 14 dp, 8 dp padding, 2 dp margins, 20 dp side inset).
// The font is DejaVu Sans, wider than the Roboto on the box, so every width here is an upper bound.
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.io.File;

public class HeaderFit {
  static final float PAD = 8f;       // headerStyle: 8 dp each side
  static final float MARGIN = 4f;    // U.lp(..., 2): 2 dp each side
  static final float INSET = 40f;    // U.overscan(root, 20, 10): 20 dp each side
  static final float SCREEN = 640f;  // the smallest width a box gives the app: 1920 px at 480 dpi
  static final float HEADER_DP = 14f;
  static int fails = 0;
  static Font base;

  static float text(String s, float size) {
    return (float) base.deriveFont(size).getStringBounds(s, new FontRenderContext(null, true, true)).getWidth();
  }
  static float row(String[] labels, float size) {
    float w = INSET;
    for (String s : labels) w += text(s, size) + 2 * PAD + MARGIN;
    return w;
  }
  static void check(boolean mustFit, String what, float size, String[] labels) {
    float w = row(labels, size);
    boolean fits = w <= SCREEN;
    System.out.printf("%-6s %-52s %4.1f dp text  row %6.1f dp  %s%n",
        fits ? "FITS" : "OVER", what, size, w,
        fits ? "fits, " + String.format("%.1f", SCREEN - w) + " dp to spare" : "OVER by " + String.format("%.1f", w - SCREEN) + " dp");
    if (mustFit && !fits) fails++;
  }
  public static void main(String[] a) throws Exception {
    base = Font.createFont(Font.TRUETYPE_FONT, new File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")).deriveFont(HEADER_DP);
    String[] built = {"Live", "Movies", "Series", "Quran", "Account", "Refresh", "Grid", "L", "Sort", "Settings"};
    String[] withAcct = {"Live", "Movies", "Series", "Quran", "Account", "Refresh", "Grid", "L", "Sort", "Clear", "Settings"};
    String[] withAcct15 = withAcct;
    System.out.println("DejaVu Sans (wider than the Roboto on the box), 640 dp screen, 40 dp of inset, 8 dp padding.");
    System.out.println();
    System.out.println("The row he settled on, header pinned at 14 dp:");
    check(true, "Live Movies Series Quran | Refresh Grid L Sort Clear Settings", HEADER_DP, built);
    System.out.println();
    System.out.println("The same row with the Account button he asked for:");
    check(false, "the same with Clear as well (why Clear moved)", HEADER_DP, withAcct);
    check(false, "the settled row at 13 dp text", 13f, built);
    check(false, "the same plus Account, at 15 dp text", 15f, withAcct15);
    System.out.println();
    System.out.println(fails == 0 ? "ALL PASS" : (fails + " ROWS OVER"));
    if (fails != 0) System.exit(1);
  }
}
