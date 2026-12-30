package com.egymayor.tv;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import org.json.JSONObject;

// In-app update: reads version.json from the fixed GitHub Pages address, downloads the APK from the same pinned origin,
// checks SHA-256, package name, signing certificate and versionCode, then hands it to the system installer (user confirms).
final class Updater {
  // Empty string = the whole feature is hidden.
  static final String UPDATE_URL = "https://EgyMayor.github.io/EgyMayorStream/version.json";
  static final long MAX_APK = 20L * 1024 * 1024;
  static boolean enabled() { return UPDATE_URL.length() > 0; }
  static class Info { int code; String name = "", url = "", sha = "", notes = ""; long size; }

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
  static HttpURLConnection open(String start) throws IOException {
    URL u = new URL(start);
    if (!allowedStart(u)) throw new IOException("Update address is not allowed");
    for (int i = 0; i < 6; i++) {
      HttpURLConnection c = (HttpURLConnection) u.openConnection();
      c.setInstanceFollowRedirects(false); c.setConnectTimeout(15000); c.setReadTimeout(30000);
      c.setRequestProperty("User-Agent", "EgyMayorStream-updater");
      // never take a stored copy: not a local cache, and the CDN is told to revalidate, so a version.json or an
      // APK published a minute ago cannot be answered with the previous file
      c.setUseCaches(false);
      c.setRequestProperty("Cache-Control", "no-cache");
      int rc = ReportLog.response("updater", c);
      if (rc >= 300 && rc < 400) {
        String loc = c.getHeaderField("Location"); c.disconnect();
        if (loc == null) throw new IOException("Bad redirect");
        URL n = new URL(u, loc);
        if (!allowedHop(n)) throw new IOException("Redirect to an address that is not allowed");
        u = n; continue;
      }
      if (rc != 200) { c.disconnect(); throw new IOException("Server answered " + rc); }
      return c;
    }
    throw new IOException("Too many redirects");
  }
  static boolean hex64(String s) { if (s == null || s.length() != 64) return false; for (char ch : s.toCharArray()) if (Character.digit(ch, 16) < 0) return false; return true; }
  static Info fetchInfo() throws Exception {
    HttpURLConnection c = open(UPDATE_URL);
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    try {
      InputStream in = c.getInputStream();
      try {
        byte[] b = new byte[2048]; int n;
        while ((n = in.read(b)) > 0) { bo.write(b, 0, n); if (bo.size() > 16384) throw new IOException("Version file too big"); }
      } finally { try { in.close(); } catch (Exception ignored) { } }
    } finally { try { c.disconnect(); } catch (Throwable ignored) { } }
    JSONObject o = new JSONObject(bo.toString("UTF-8"));
    Info i = new Info();
    i.code = o.optInt("versionCode", 0); i.name = o.optString("versionName", ""); i.url = o.optString("apkUrl", "");
    i.sha = o.optString("sha256", "").toLowerCase(Locale.ROOT); i.notes = o.optString("notes", "");
    i.size = o.optLong("size", 0);     // already in the same document: no extra request to show it
    if (i.code <= 0 || i.name.length() == 0 || !hex64(i.sha)) throw new IOException("Version file is not valid");
    if (!allowedStart(new URL(i.url))) throw new IOException("APK address is not allowed");
    return i;
  }
  // ---------------------------------------------------------------- the hard gate
  // His answer on the offline case is still open, so it is one constant: false = a failed check lets the app run
  // (my advice, and what is built), true = a failed check blocks. Flipping it is the only change that branch needs.
  static final boolean BLOCK_WHEN_CHECK_FAILS = false;
  static final String GATE_CODE = "gate_code", GATE_NAME = "gate_name", GATE_AT = "gate_at", GATE_SIZE = "gate_size";
  static Info lastInfo;

  static class Gate { int required; String name = ""; long size; boolean blocked, failed; }

  // Called before anything in the app is usable. A successful check is cached, so a later network failure reuses the
  // last required version instead of asking again, and a cached requirement still blocks.
  static Gate gateCheck(Context c) {
    Gate g = new Gate();
    int have = curCode(c);
    try {
      Info i = fetchInfo();
      lastInfo = i;
      g.required = i.code; g.name = i.name == null ? "" : i.name; g.size = i.size;
      g.blocked = i.code > have;
      Store.sp(c).edit().putInt(GATE_CODE, i.code).putString(GATE_NAME, g.name).putLong(GATE_AT, System.currentTimeMillis())
          .putLong(GATE_SIZE, i.size).apply();
      return g;
    } catch (Throwable t) {
      g.failed = true;
      int cached = Store.sp(c).getInt(GATE_CODE, 0);
      String cn = Store.sp(c).getString(GATE_NAME, "");
      // A failed check never blocks on its own: only a cached requirement that came from a real answer can, and only
      // when BLOCK_WHEN_CHECK_FAILS is on. The gate screen is for a version we know exists, never for a guess.
      if (cached > have && BLOCK_WHEN_CHECK_FAILS) {
        g.blocked = true; g.required = cached; g.name = cn == null ? "" : cn;
        g.size = Store.sp(c).getLong(GATE_SIZE, 0);
      }
      return g;
    }
  }
  static int curCode(Context a) { try { return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode; } catch (Throwable t) { return 0; } }
  static String versionLabel(Context a) { return "v" + curName(a); }
  /** The name of a newer version this session already found, or "". The header shows it, so an offer cannot be
   *  missed just because a dialog appeared while he was looking at the picture. */
  static String newerName() { return pending != null && pending.code > 0 ? pending.name : ""; }
  /** Pressing the header: offer the version already found, or ask now if there is none. */
  static void offerNow(Activity a) {
    if (pending != null && pending.code > curCode(a)) offer(a, pending); else check(a, true);
  }
  static String curName(Context a) { try { return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (Throwable t) { return "?"; } }

  // Runs on the first open and on every return from the background. It used to run at most once every 20 hours and
  // stamped the time BEFORE asking, so a failed answer or a version published in between was never announced.
  static final long THROTTLE_MS = 15L * 60 * 1000;   // 15 minutes: one small version.json fetch per quarter hour at most
  static Info pending;                                // a version already found, kept so a resume cannot lose it
  static long pendingShownAt;
  static boolean checking;
  static boolean retried;      // one silent retry per session after a failed check
  static void autoCheck(Activity a) {
    if (!enabled()) return;
    android.content.SharedPreferences sp = Store.sp(a);
    int code = curCode(a);
    // a newly installed version always asks on its first open, whatever time is stored (an update keeps the file)
    if (sp.getInt("upd_code", 0) != code) { sp.edit().putInt("upd_code", code).putLong("upd_last", 0L).apply(); pending = null; }
    long now = System.currentTimeMillis();
    // a version found earlier is never lost by the throttle: it is offered again from memory, no network
    if (pending != null && pending.code > code) {
      if (now - pendingShownAt > THROTTLE_MS) { pendingShownAt = now; if (!a.isFinishing()) offer(a, pending); }
      return;
    }
    if (checking) return;
    if (now - sp.getLong("upd_last", 0) < THROTTLE_MS) return;
    check(a, false);
  }
  static void check(final Activity a, final boolean manual) {
    if (!enabled()) { if (manual) U.toast(a, "Updates are not set up in this build"); return; }
    if (manual) U.toast(a, "Checking for updates...");
    checking = true;
    new Thread(new Runnable() { public void run() {
      try {
        final Info i = fetchInfo();
        final boolean newer = i.code > curCode(a);
        // the stamp is written only when the answer was "nothing new": a failed check is asked again on the next
        // open or resume, and a version he has not installed yet keeps being offered instead of being throttled away
        retried = false;
        if (newer) { pending = i; pendingShownAt = System.currentTimeMillis(); }
        else { pending = null; Store.sp(a).edit().putLong("upd_last", System.currentTimeMillis()).apply(); }
        if (newer) a.runOnUiThread(new Runnable() { public void run() { if (!a.isFinishing()) offer(a, i); } });
        else if (manual) a.runOnUiThread(new Runnable() { public void run() { U.toast(a, "You have the latest version (" + curName(a) + ")"); } });
      } catch (final Throwable t) {
        // A silent failure is why he never saw an offer: the check ran, the fetch threw, and nothing said so. The reason
        // now goes into the report, and a failed check is asked once more five minutes later instead of waiting for the
        // next launch.
        ReportLog.note("update check failed: " + Api.friendly(t));
        if (!retried) {
          retried = true;
          a.runOnUiThread(new Runnable() { public void run() {
            new android.os.Handler(a.getMainLooper()).postDelayed(new Runnable() { public void run() {
              try { if (!a.isFinishing() && !a.isDestroyed()) autoCheck(a); } catch (Throwable ignored) { }
            } }, 5 * 60 * 1000);
          } });
        }
        if (manual) a.runOnUiThread(new Runnable() { public void run() { U.toast(a, "Update check failed: " + Api.friendly(t)); } });
      } finally { checking = false; }
    } }).start();
  }
  /** The download size as a plain number, from the version document the check already fetched. Empty when it is not
   *  there, so an older document shows exactly what it showed before. */
  static String sizeLine(Info i) { return i == null ? "" : sizeText(i.size); }
  /** The size as a plain number, for every screen that names a version: the offer, the gate and the login block. Empty
   *  when the document did not carry it, so an older manifest reads exactly as it always did. */
  static String sizeText(long size) {
    if (size <= 0) return "";
    double mb = size / (1024.0 * 1024.0);
    return " \u00b7 " + String.format(Locale.US, mb >= 10 ? "%.0f MB" : "%.1f MB", mb);
  }
  static void offer(final Activity a, final Info i) {
    String m = "Version " + i.name + sizeLine(i) + " is available (installed: " + curName(a) + ").\n" + (i.notes.length() > 0 ? "\n" + i.notes + "\n" : "") + "\nAndroid will ask you to confirm the install. Your accounts and history stay.";
    U.dlg(new AlertDialog.Builder(a).setTitle("Update available").setMessage(m)
      .setPositiveButton("Update now", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { download(a, i); } })
      .setNegativeButton("Later", null).show());
  }
  static File dir(Context a) {
    File d = Build.VERSION.SDK_INT < 21 ? a.getExternalCacheDir() : a.getCacheDir();   // old installers cannot read the private cache
    if (d == null) d = a.getCacheDir();
    File u = new File(d, "update"); u.mkdirs(); return u;
  }
  static void download(final Activity a, final Info i) {
    final ProgressDialog pd = new ProgressDialog(a);
    pd.setMessage("Downloading " + i.name + "..."); pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL); pd.setMax(100); pd.setCancelable(false); pd.show();
    new Thread(new Runnable() { public void run() {
      File f = new File(dir(a), "EgyMayorStream-update.apk");
      String err = null;
      try {
        f.delete();
        HttpURLConnection c = open(i.url);
        long len = c.getContentLength();
        if (len > MAX_APK) throw new IOException("File is too big");
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        // both streams and the connection are closed on every path: a dropped download used to leave them open,
        // so each retry on a bad line kept another socket and another half written file alive
        InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(f);
        try {
          byte[] b = new byte[16384]; int n; long tot = 0; int last = -1;
          while ((n = in.read(b)) > 0) {
            tot += n; if (tot > MAX_APK) throw new IOException("File is too big");
            os.write(b, 0, n); md.update(b, 0, n);
            if (len > 0) { final int pc = (int) (tot * 100 / len); if (pc != last) { last = pc; a.runOnUiThread(new Runnable() { public void run() { pd.setProgress(pc); } }); } }
          }
        } finally {
          try { os.close(); } catch (Exception ignored) { }
          try { in.close(); } catch (Exception ignored) { }
          try { c.disconnect(); } catch (Throwable ignored) { }
        }
        StringBuilder h = new StringBuilder(); for (byte x : md.digest()) h.append(String.format("%02x", x));
        if (!h.toString().equals(i.sha)) throw new IOException("Checksum does not match, file rejected");
        err = verify(a, f, i);
      } catch (Throwable t) { err = Api.friendly(t); }
      final String e = err;
      a.runOnUiThread(new Runnable() { public void run() {
        try { pd.dismiss(); } catch (Throwable t) { }
        if (e != null) { f.delete(); U.dlg(new AlertDialog.Builder(a).setTitle("Update not installed").setMessage(e).setPositiveButton("Close", null).show()); }
        else install(a, f);
      } });
    } }).start();
  }
  // the package, version and certificate checks live in Sign: pure framework code, so the exact
  // shipped logic can also be exercised by the emulator probe on an API 28 image
  static String verify(Context a, File f, Info i) {
    try { return Sign.check(a, f, i.code); }
    catch (Throwable t) { return "Could not check the downloaded file: " + Api.friendly(t); }
  }
  static void install(final Activity a, final File f) {
    try {
      PackageManager pm = a.getPackageManager();
      if (Build.VERSION.SDK_INT >= 26 && !pm.canRequestPackageInstalls()) {
        U.toast(a, "Allow EgyMayor Stream to install apps in the next screen, press Back, then choose Check for updates again.");
        try { a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); }
        catch (Throwable t) { U.toast(a, "This box has no screen for 'Install unknown apps'. Install the APK by hand instead."); }
        return;
      }
      if (Build.VERSION.SDK_INT < 21) {
        Intent it = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.startActivity(it);
        return;
      }
    } catch (Throwable t) { U.toast(a, "Could not start the install: " + Api.friendly(t)); return; }
    // Copying the APK into the installer session is 2 MB of file work. On his box that was a visible freeze on the
    // UI thread right after the download bar closed, so the copy runs on its own thread and only the two messages
    // come back to the UI.
    new Thread(new Runnable() { public void run() {
      String err = null;
      try {
        PackageManager pm = a.getPackageManager();
        PackageInstaller pi = pm.getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(a.getPackageName());
        int id = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(id);
        OutputStream os = s.openWrite("update", 0, f.length());
        InputStream in = new FileInputStream(f);
        try {
          byte[] b = new byte[16384]; int n;
          while ((n = in.read(b)) > 0) os.write(b, 0, n);
          s.fsync(os);
        } finally {
          try { in.close(); } catch (Exception ignored) { }
          try { os.close(); } catch (Exception ignored) { }
        }
        Intent it = new Intent(a, InstallReceiver.class).setAction("com.egymayor.liteiptv.INSTALL_DONE");
        PendingIntent pend = PendingIntent.getBroadcast(a, id, it, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
        s.commit(pend.getIntentSender()); s.close();
      } catch (Throwable t) { err = Api.friendly(t); }
      final String e = err;
      a.runOnUiThread(new Runnable() { public void run() {
        if (e != null) U.toast(a, "Could not start the install: " + e);
        else U.toast(a, "Confirm the install on the next screen");
      } });
    } }).start();
  }
}
