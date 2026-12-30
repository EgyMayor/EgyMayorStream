package com.egymayor.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.AtomicFile;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.ScrollView;
import androidx.multidex.MultiDexApplication;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CrashReport extends MultiDexApplication {
  @Override public void onTrimMemory(int level) { super.onTrimMemory(level); ReportLog.mem(level); }
  private static final Charset UTF8 = Charset.forName("UTF-8");
  private static final AtomicBoolean writing = new AtomicBoolean();
  private static volatile String screen = "Startup";
  private static boolean showing;
  private static AtomicFile report(Context c) { return new AtomicFile(new File(c.getFilesDir(), "last-crash.txt")); }
  static void screen(String name) { screen = name; ReportLog.screen(name); }

  @Override public void onCreate() {
    super.onCreate();
    Diag.session(this);
    ReportLog.init(this);
    // A database left behind by 1.1.26 goes away when the store is off. It is a file delete, so it happens on a
    // thread of its own instead of holding up the first frame of the app.
    try { new Thread(new Runnable() { public void run() { try { CatDb.dropIfUnused(CrashReport.this); } catch (Throwable t) { } } }, "db-clean").start(); } catch (Throwable t) { }
    final String version = Updater.curName(this) + " (" + Updater.curCode(this) + ")";
    final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
    Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
      try {
        if (writing.compareAndSet(false, true)) {
          try { ReportLog.crash(error); } catch (Throwable ignored) { }
          AtomicFile file = report(this);
          FileOutputStream stream = null;
          try {
            stream = file.startWrite();
            stream.write(describe(version, error).getBytes(UTF8));
            file.finishWrite(stream);
          } catch (Throwable writeError) { if (stream != null) file.failWrite(stream); }
        }
      } catch (Throwable ignored) { }
      finally {
        // Never try to continue an app whose thread crashed. Keep Android's normal crash behavior.
        if (previous != null) previous.uncaughtException(thread, error);
        else { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10); }
      }
    });
  }

  private static String describe(String version, Throwable error) {
    StringBuilder out = new StringBuilder("EgyMayor Stream ").append(version)
        .append("\nLast screen: ").append(screen).append("\nAndroid SDK: ")
        .append(android.os.Build.VERSION.SDK_INT).append('\n');
    Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
    // Exception messages can contain server URLs or login details. Keep types and frames, not messages.
    Throwable current = error;
    for (int count = 0; current != null && count < 8 && seen.add(current); count++, current = current.getCause()) {
      if (count > 0) out.append("Caused by: ");
      out.append(current.getClass().getName()).append('\n');
      StackTraceElement[] frames = current.getStackTrace();
      for (int j = 0; j < Math.min(80, frames.length); j++) out.append("  at ").append(frames[j]).append('\n');
      if (frames.length > 80) out.append("  [more frames omitted]\n");
    }
    return out.toString();
  }

  static void showIfPending(Activity a) {
    if (showing || a.isFinishing() || a.isDestroyed() || !a.hasWindowFocus()) return;
    if (!new File(a.getFilesDir(), "last-crash.txt").exists()) return;   // the usual case: no file, nothing to read
    final AtomicFile file = report(a);
    final String text;
    try { text = new String(file.readFully(), UTF8); } catch (java.io.IOException notPresent) { return; }
    if (text.isEmpty()) { file.delete(); return; }
    ScrollView scroll = new ScrollView(a);
    TextView body = new TextView(a);
    body.setText(U.s(text));
    body.setGravity(Gravity.START);
    body.setTextSize(13);
    body.setTypeface(android.graphics.Typeface.MONOSPACE);
    int padding = U.dp(a, 14);
    body.setPadding(padding, padding, padding, padding);
    scroll.addView(body);
    scroll.setFocusable(true);
    scroll.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1,
        Math.min(U.dp(a, 360), a.getResources().getDisplayMetrics().heightPixels / 2)));
    AlertDialog dialog = new AlertDialog.Builder(a).setTitle("The app closed unexpectedly")
        .setView(scroll).setPositiveButton("Copy report", (d, w) -> {
          ClipboardManager clip = (ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);
          if (clip != null) { clip.setPrimaryClip(ClipData.newPlainText("EgyMayor crash report", text)); U.toast(a, "Crash report copied"); }
        }).setNegativeButton("Dismiss", null).create();
    dialog.setOnDismissListener(d -> { showing = false; file.delete(); });
    showing = true;
    try { dialog.show(); U.dlg(dialog); } catch (Throwable t) { showing = false; }
  }
}
