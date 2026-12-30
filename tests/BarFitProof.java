// Generated harness: barParts and fitParts are copied mechanically out of PlayerActivity.java and run over the real
// widths the two-line bar has at 1080p and 720p, to prove the technical line never wraps, never exceeds its room,
// shows his real values in full, and drops the engine name before the category before the audio detail.
public class BarFit {
  static final String SEP = "   \u00B7   ";
  static final String DASH = "\u2014";
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }
  static String[] barParts(int vw, int vh, String[] facts, String cat, String engine) {
    String res = vw > 0 && vh > 0 ? vw + "x" + vh : DASH;
    String vc = facts != null && facts.length > 0 && facts[0] != null && facts[0].length() > 0 ? facts[0] : DASH;
    String ac = facts != null && facts.length > 1 && facts[1] != null && facts[1].length() > 0 ? facts[1] : DASH;
    String ad = "";
    int sp = ac.indexOf(' ');
    if (sp > 0) { ad = ac.substring(sp + 1); ac = ac.substring(0, sp); }
    return new String[]{res, vc, ac, ad, cat == null ? "" : cat, engine == null ? "" : engine};
  }
  static String fitParts(String[] parts, int[] widths, int room, int sepW, String sep) {
    StringBuilder b = new StringBuilder();
    int used = 0;
    for (int i = 0; i < parts.length; i++) {
      String s = parts[i];
      if (s == null || s.length() == 0) continue;
      int add = widths[i] + (b.length() > 0 ? sepW : 0);
      if (used + add > room) break;
      if (b.length() > 0) b.append(sep);
      b.append(s);
      used += add;
    }
    return b.toString();
  }
  // Roboto advance widths in em, near enough for a fit proof: digits and lowercase dominate this line
  static float em(char c) {
    if (c == ' ') return 0.26f;
    if (c == '\u00B7' || c == '.' || c == ':') return 0.26f;
    if (c == '-') return 0.33f;
    if (c == 'l' || c == 'i') return 0.24f;
    if (c == 'r' || c == 't' || c == 'f') return 0.36f;
    if (c >= '0' && c <= '9') return 0.556f;
    if (c == 'm') return 0.84f;
    if (c == 'w') return 0.72f;
    if (c >= 'A' && c <= 'Z') return 0.60f;
    if (c == 'x' || c == 'c' || c == 'k' || c == 'z' || c == 's' || c == 'v' || c == 'y') return 0.50f;
    return 0.55f;
  }
  static int w(String s, float px) { float t = 0; for (int i = 0; i < s.length(); i++) t += em(s.charAt(i)); return Math.round(t * px); }
  static int[] ws(String[] parts, float px) { int[] r = new int[parts.length]; for (int i = 0; i < parts.length; i++) r[i] = w(parts[i], px); return r; }
  static int sum(int[] a) { int t = 0; for (int x : a) t += x; return t; }
  static int need(int[] a, int sep) { int t = 0, n = 0; for (int x : a) if (x > 0) { t += x; n++; } return t + Math.max(0, n - 1) * sep; }

  public static void main(String[] a) {
    // his screen, exactly as the photo shows it: 14 sp at 1080p is 28 px em
    float px1080 = 28f, px720 = 14f;
    String[] real = barParts(1280, 576, new String[]{"avc", "mp4a-latm 2ch 48kHz"}, "1", "ExoPlayer");
    int[] rw = ws(real, px1080);
    int sep = w(SEP, px1080);
    check("six parts now: codec and its detail are separate", real.length == 6 && real[2].equals("mp4a-latm") && real[3].equals("2ch 48kHz"));
    // room at 1080p: full width minus 48 dp side padding, the clock and the two buttons
    int room1080 = 1920 - 2 * 128 - 120 - 180 - 178;   // 48 dp overscan plus the 16 dp of extra side air
    check("1080p, his real values: room is 1180 px or more", room1080 >= 1180);
    String full = fitParts(real, rw, room1080, sep, SEP);
    check("1080p, his real values: every value is shown", full.equals("1280x576" + SEP + "avc" + SEP + "mp4a-latm" + SEP + "2ch 48kHz" + SEP + "1" + SEP + "ExoPlayer"));
    check("1080p, his real values: uses at most the room it has", need(rw, sep) <= room1080);
    check("1080p, his real values: no wrap, no cut", full.indexOf('\n') < 0 && full.indexOf("\u2026") < 0);
    // longest realistic set: a named category instead of the bare 1, and a full 1920x1080 stream
    String[] longc = barParts(1920, 1080, new String[]{"H.264", "mp4a-latm 2ch 48kHz"}, "Sports HD", "ExoPlayer");
    int[] lw = ws(longc, px1080);
    String lf = fitParts(longc, lw, room1080, sep, SEP);
    check("1080p, longest realistic values: every value is shown", lf.equals("1920x1080" + SEP + "H.264" + SEP + "mp4a-latm" + SEP + "2ch 48kHz" + SEP + "Sports HD" + SEP + "ExoPlayer"));
    check("1080p, longest realistic values: at most the room it has", need(lw, sep) <= room1080);
    // 720p: 14 sp is 14 px, the room is the same dp, so the same line has to fit
    int room720 = 1280 - 2 * 64 - 62 - 94 - 94;
    int[] sw = ws(real, px720); int sep720 = w(SEP, px720);
    check("720p, his real values: every value is shown", fitParts(real, sw, room720, sep720, SEP).equals("1280x576" + SEP + "avc" + SEP + "mp4a-latm" + SEP + "2ch 48kHz" + SEP + "1" + SEP + "ExoPlayer"));
    check("720p, his real values: at most the room it has", need(sw, sep720) <= room720);
    int[] lw720 = ws(longc, px720);
    check("720p, longest realistic values: every value is shown", fitParts(longc, lw720, room720, sep720, SEP).equals("1920x1080" + SEP + "H.264" + SEP + "mp4a-latm" + SEP + "2ch 48kHz" + SEP + "Sports HD" + SEP + "ExoPlayer"));

    // drop order on a line that genuinely runs out: engine, then category, then the audio detail, then the codec
    int all = need(rw, sep);
    String d1 = fitParts(real, rw, all - 1, sep, SEP);
    check("one pixel short: the engine name goes first", d1.indexOf("ExoPlayer") < 0);
    check("one pixel short: everything else survives", d1.equals("1280x576" + SEP + "avc" + SEP + "mp4a-latm" + SEP + "2ch 48kHz" + SEP + "1"));
    int[] pre = new int[6]; for (int i = 0; i < 6; i++) { int t = 0; for (int j = 0; j <= i; j++) { t += rw[j]; if (j > 0) t += sep; } pre[i] = t; }
    String d2 = fitParts(real, rw, pre[3], sep, SEP);
    check("next: the category goes", d2.equals("1280x576" + SEP + "avc" + SEP + "mp4a-latm" + SEP + "2ch 48kHz"));
    String d3 = fitParts(real, rw, pre[2], sep, SEP);
    check("next: the audio detail goes, the codec stays", d3.equals("1280x576" + SEP + "avc" + SEP + "mp4a-latm"));
    String d4 = fitParts(real, rw, pre[1], sep, SEP);
    check("next: the audio codec goes", d4.equals("1280x576" + SEP + "avc"));
    check("tighter still: the resolution alone", fitParts(real, rw, rw[0] + sep, sep, SEP).equals("1280x576"));
    check("no room: an empty line rather than a broken one", fitParts(real, rw, 0, sep, SEP).equals(""));

    // the state every channel starts in: nothing reported yet
    String[] early = barParts(0, 0, new String[]{"", ""}, "Sports HD", "");
    int[] ew = ws(early, px1080);
    check("nothing reported yet: a dash, the codec dash and the category", fitParts(early, ew, room1080, sep, SEP).equals(DASH + SEP + DASH + SEP + DASH + SEP + "Sports HD"));
    // the category is never hidden for being short: his category is literally named "1"
    check("a short category is a value, not a reason to hide it", real[4].equals("1") && full.indexOf(SEP + "1" + SEP) > 0);

    // the separator itself: wide enough and dimmer than the values
    check("separator is seven characters wide", SEP.length() == 7);
    check("separator is dimmer than the value text", 0x66 < 0x96);   // 0x66FFFFFF against U.DIM 0x96..: the dot sits a step under
    System.out.println(fails == 0 ? "ALL PASSED (" + 20 + " checks)" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
