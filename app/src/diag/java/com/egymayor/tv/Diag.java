package com.egymayor.tv;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

// Timing readout for the list and poster work. Compiled out unless the build is made with -Pdiag=1, so a release
// APK carries none of it: Diag.ON is a build constant and every call is a no-op in a normal build.
// Everything lands in one text file he can send back - the box's Download folder, falling back to the app's own
// external folder - and in logcat under one tag, so it can be read either way.
final class Diag {
  static final boolean ON = BuildConfig.DIAG;
  static final String TAG = "EgyPerf";
  static final long T0 = System.currentTimeMillis();
  private static final StringBuilder BUF = new StringBuilder(4096);
  private static final java.util.HashMap<String, Long> OPEN = new java.util.HashMap<>();
  private static android.net.Uri out;

  static void begin(String k) { if (!ON) return; synchronized (OPEN) { OPEN.put(k, System.nanoTime()); } }

  static long end(String k, String extra) {
    if (!ON) return 0;
    Long s;
    synchronized (OPEN) { s = OPEN.remove(k); }
    if (s == null) return 0;
    long ms = (System.nanoTime() - s) / 1000000L;
    note(k, ms + "ms" + (extra == null || extra.length() == 0 ? "" : " " + extra));
    return ms;
  }

  static void note(String k, String v) {
    if (!ON) return;
    synchronized (BUF) { BUF.append(k).append('=').append(v).append('\n'); }
    android.util.Log.i(TAG, k + "=" + v);
  }

  // milliseconds since the process started: what "how long did the app take" actually means
  static void since(String k, String extra) {
    if (!ON) return;
    note(k, (System.currentTimeMillis() - T0) + "ms after process start" + (extra == null ? "" : " " + extra));
  }

  static void session(Context c) {
    if (!ON) return;
    try {
      android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
      note("session", "v" + Updater.curName(c) + " code=" + Updater.curCode(c)
          + " sdk=" + Build.VERSION.SDK_INT
          + " lowRam=" + (am != null && am.isLowRamDevice())
          + " heap=" + (am == null ? -1 : am.getMemoryClass()) + "MB"
          + " file=" + file(c).getAbsolutePath());
    } catch (Throwable t) { }
  }

  static java.io.File file(Context c) {
    java.io.File d = null;
    try { d = c.getExternalFilesDir(null); } catch (Throwable t) { }
    if (d == null) d = c.getFilesDir();
    return new java.io.File(d, "egyperf.txt");
  }

  // rewrite the whole file each time: it stays one small file, and the newest run is always the whole story
  static void flush(final Context c) {
    if (!ON) return;
    final String text;
    synchronized (BUF) { text = BUF.toString(); }
    new Thread(new Runnable() { public void run() {
      try {
        java.io.File f = file(c);
        java.io.FileOutputStream o = new java.io.FileOutputStream(f, false);
        o.write(text.getBytes("UTF-8")); o.close();
      } catch (Throwable t) { }
      try {
        if (Build.VERSION.SDK_INT >= 29) {
          if (out == null) {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, "egyperf.txt");
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            out = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
          }
          if (out != null) {
            java.io.OutputStream w = c.getContentResolver().openOutputStream(out, "wt");
            if (w != null) { w.write(text.getBytes("UTF-8")); w.close(); }
          }
        }
      } catch (Throwable t) { }
    } }, "diag-flush").start();
  }
}
