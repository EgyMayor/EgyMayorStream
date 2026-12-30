import java.net.*; import java.util.*;
public class UT {
  static boolean httpsOk(URL u) { return u.getProtocol().equals("https") && (u.getPort() == -1 || u.getPort() == 443) && u.getUserInfo() == null; }
  // addresses the app may START from (version.json and the APK link inside it)
  static boolean allowedStart(URL u) {
    if (!httpsOk(u)) return false;
    String h = u.getHost().toLowerCase(Locale.ROOT), p = u.getPath().toLowerCase(Locale.ROOT);
    if (h.equals("egymayor.github.io")) return p.startsWith("/egymayorstream/");
    if (h.equals("github.com")) return p.startsWith("/egymayor/egymayorstream/");
    return false;
  }
  // addresses a redirect may land on (GitHub serves release files from these hosts)
  static boolean allowedHop(URL u) {
    if (allowedStart(u)) return true;
    if (!httpsOk(u)) return false;
    String h = u.getHost().toLowerCase(Locale.ROOT);
    return h.equals("objects.githubusercontent.com") || h.equals("release-assets.githubusercontent.com");
  }
  static boolean hex64(String s) { if (s == null || s.length() != 64) return false; for (char ch : s.toCharArray()) if (Character.digit(ch, 16) < 0) return false; return true; }

  static int fails=0;
  static void chk(String n, boolean got, boolean want){ if(got!=want){fails++; System.out.println("FAIL "+n);} else System.out.println("ok   "+n); }
  public static void main(String[] a) throws Exception {
    chk("pages version.json", allowedStart(new URL("https://EgyMayor.github.io/EgyMayorStream/version.json")), true);
    chk("pages apk", allowedStart(new URL("https://egymayor.github.io/EgyMayorStream/EgyMayorStream-v1.1.3.apk")), true);
    chk("github releases", allowedStart(new URL("https://github.com/EgyMayor/EgyMayorStream/releases/download/v1/x.apk")), true);
    chk("http refused", allowedStart(new URL("http://egymayor.github.io/EgyMayorStream/version.json")), false);
    chk("other user pages", allowedStart(new URL("https://evil.github.io/EgyMayorStream/version.json")), false);
    chk("other repo", allowedStart(new URL("https://egymayor.github.io/Other/version.json")), false);
    chk("lookalike host", allowedStart(new URL("https://egymayor.github.io.evil.com/EgyMayorStream/x")), false);
    chk("userinfo trick", allowedStart(new URL("https://egymayor.github.io@evil.com/EgyMayorStream/x")), false);
    chk("odd port", allowedStart(new URL("https://egymayor.github.io:8443/EgyMayorStream/x")), false);
    chk("hop githubusercontent", allowedHop(new URL("https://objects.githubusercontent.com/abc")), true);
    chk("hop http", allowedHop(new URL("http://objects.githubusercontent.com/abc")), false);
    chk("hop evil", allowedHop(new URL("https://evil.com/abc")), false);
    chk("start not githubusercontent", allowedStart(new URL("https://objects.githubusercontent.com/abc")), false);
    chk("sha ok", hex64("a".repeat(64)), true);
    chk("sha short", hex64("abc"), false);
    chk("sha nonhex", hex64("z".repeat(64)), false);
    System.out.println(fails==0?"ALL PASSED":"FAILURES "+fails);
  }
}
