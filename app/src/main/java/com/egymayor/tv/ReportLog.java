package com.egymayor.tv;

import android.app.Application;
import android.os.*;
import java.io.*;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.*;

/** Local breadcrumbs. There is no generic message input: only bounded fields from trusted code. */
final class ReportLog {
  static final String NAME = "EgyMayorStream-report.txt";
  static final int FILE_LIMIT = 512 * 1024;
  static final Object LOCK = new Object();
  static volatile File dir;
  static volatile boolean active, startupPending;
  static volatile java.lang.ref.WeakReference<android.app.Activity> front = new java.lang.ref.WeakReference<>(null);
  static volatile String action = "idle";
  static final String salt = java.util.UUID.randomUUID().toString();
  static File marker() { return new File(dir, "pending-incident"); }
  static void foreground(android.app.Activity a) {
    front = new java.lang.ref.WeakReference<>(a); active = true;
    if (startupPending && !(a instanceof LoginActivity) && !(a instanceof GateActivity)) {
      startupPending = false;
      // The report is recorded silently and never opens by itself. It used to offer itself on the first screen after a
      // startup incident, which is how it appeared over his picture when it caught a hang: the record is what matters,
      // and the report is one press away in Settings (Send report). Nothing auto-opens on him.
      a.getWindow().getDecorView().post(() -> {
        if (a.isFinishing() || a.isDestroyed() || front.get() != a) { startupPending = true; return; }
        WorkPools.post(io,"ReportLog.foreground",() -> { synchronized (LOCK) { try { if (marker().exists()) marker().delete(); } catch (Throwable ignored) { } } });
      });
    }
  }
  static void pending() {
    if (dir == null) return;
    synchronized (LOCK) { try { dir.mkdirs(); try (FileOutputStream out = new FileOutputStream(marker())) { out.write(1); out.getFD().sync(); } } catch (IOException ignored) { } }
  }
  static void recovery(android.app.Activity a, long delay, String screen, String work) {
    if (!(a instanceof BaseActivity) || a.isFinishing() || a.isDestroyed()) return;
    ((BaseActivity)a).recoveryBanner(String.format(Locale.US, "App recovered • %.1f s • %s\n%s", delay / 1000f, screen, work));
  }
  static volatile String current = "Startup";
  static volatile String playback = "none";
  static final ThreadPoolExecutor io = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS,
      new ArrayBlockingQueue<Runnable>(512), r -> { Thread t = new Thread(r, "report-writer"); t.setDaemon(true); return t; },
      new ThreadPoolExecutor.DiscardOldestPolicy());
  static { io.allowCoreThreadTimeOut(true); }
  static volatile long ackTime;
  static volatile long lastSlowFrame;
  static void frame(long ns) {
    long time = now();
    if (ns >= 100_000_000L && time - lastSlowFrame >= 5000) { lastSlowFrame = time; event("slow_frame duration_ms=" + ns / 1_000_000); }
  }
  private static final java.util.concurrent.atomic.AtomicLong peakHeap=new java.util.concurrent.atomic.AtomicLong();
  static void sampleHeap(){Runtime r=Runtime.getRuntime();long bytes=r.totalMemory()-r.freeMemory();long old;do{old=peakHeap.get();if(bytes<=old)return;}while(!peakHeap.compareAndSet(old,bytes));}
  static String budgetLine(){sampleHeap();android.util.LruCache<String,android.graphics.Bitmap> c=Img.mem;
    return "budget heap_peak_kib="+(peakHeap.get()/1024)+" poster_bytes="+(c==null?0:c.size())+" poster_entries="+(c==null?0:c.snapshot().size());}
  static void catalogueTiming(CatalogueTiming t){sampleHeap();event(t.line());}
  static long now() { return SystemClock.uptimeMillis(); }
  static void init(Application app) {
    if (dir != null) return;
    dir = new File(app.getFilesDir(), "reports");sampleHeap();
    startupPending = marker().isFile();
    event("session version=" + code(Updater.curName(app)) + " sdk=" + Build.VERSION.SDK_INT);
    Handler h = new Handler(Looper.getMainLooper());
    Thread main = Looper.getMainLooper().getThread();
    new Thread(() -> {
      java.util.concurrent.atomic.AtomicLong ack = new java.util.concurrent.atomic.AtomicLong();
      while (true) {
        try { Thread.sleep(500); } catch (InterruptedException e) { return; }
        if (!active) continue;
        sampleHeap();
        long start = now();
        h.post(() -> { ackTime = now(); ack.set(start); });
        boolean captured = false;
        String stallScreen = current, stallWork = action;
        while (active && ack.get() != start) {
          try { Thread.sleep(100); } catch (InterruptedException e) { return; }
          long elapsed = now() - start;
          if (!captured && elapsed >= 2000 && ack.get() != start && active) {
            captured = true; stallScreen = current; stallWork = action;
            try { write(System.currentTimeMillis(), "MAIN_STALL duration_ms=" + elapsed + " screen=" + current
                + " work=" + stallWork + " player=" + playback + "\n" + frames(main.getStackTrace()), true); pending(); } catch (Throwable ignored) { }
          }
        }
        if (captured && ack.get() == start) {
          final long delay = Math.max(0, ackTime - start);
          final String screen = stallScreen, work = stallWork;
          event("main_recovered delay_ms=" + delay + " tab=" + screen + " work=" + work);
          synchronized (LOCK) { if (!startupPending && marker().exists()) marker().delete(); }
          if (delay > 3000) h.post(() -> recovery(front.get(), delay, screen, work));
        }
        else if (active && now() - start >= 350) event("slow_main_response delay_ms=" + (now() - start));
      }
    }, "report-watchdog") {{ setDaemon(true); }}.start();
  }
  static String kind(String k) {
    return "live".equals(k) || "movie".equals(k) || "series".equals(k) || "ep".equals(k) || "quran".equals(k) || "quranradio".equals(k) ? k : "other";
  }
  static void screen(String s) {
    String old = current;
    if (s != null && s.startsWith("Catalogue / ")) s = s.substring(12);
    current = s != null && s.startsWith("Player / ") ? "Player/" + kind(s.substring(9))
        : "Live".equals(s) || "Movies".equals(s) || "Series".equals(s) || "Quran".equals(s) || "Settings".equals(s) ? s
        : s != null && s.matches("[A-Za-z]{1,28}Activity") ? s : "Other";
    if (!old.equals(current)) { action = "idle"; if (!current.startsWith("Player/")) playback = "none"; event("screen=" + current); }
  }
  static void item(Item it) {
    if (it != null) { action = "opening " + kind(it.kind) + " item " + fingerprint(it.acct + "|" + it.id); event("item kind=" + kind(it.kind) + " ref=" + fingerprint(it.acct + "|" + it.id)); }
  }
  static String fingerprint(String text) {
    try {
      byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest((salt + "|" + text).getBytes("UTF-8"));
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < 4; i++) { int x = h[i] & 255; if (x < 16) b.append('0'); b.append(Integer.toHexString(x)); }
      return b.toString();
    } catch (Exception e) { return "unknown"; }
  }
  static void player(String engine, String state) {
    playback = code(engine) + "/" + code(state);
    if ("ready".equals(state)) action = "playback ready";
    event("player=" + playback);
  }
  static void mem(int level) {
    sampleHeap(); Runtime r = Runtime.getRuntime();
    event("memory trim=" + level + " heap_used_kib=" + (r.totalMemory()-r.freeMemory())/1024 + " heap_limit_kib=" + r.maxMemory()/1024);
  }
  static String host(URL url) {
    String h = url == null ? "" : url.getHost();
    if (url != null && url.getUserInfo() != null) return "redacted-host";
    if (h.isEmpty() || h.length() > 253 || !h.matches("[A-Za-z0-9.:-]+|\\[[0-9A-Fa-f:]+\\]")) return "unknown";
    // Never write unusually long opaque subdomains; this can be a signed or account-scoped hostname.
    for (String part : h.split("\\.")) if (part.length() > 32) return "redacted-host";
    // Do not log account-scoped subdomains. Preserve only the public host suffix or an IP-family label.
    if (h.matches("[0-9.]+") || h.contains(":")) return "ip-host";
    String[] labels = h.split("\\.");
    if (labels.length < 2) return "local-host";
    h = labels[labels.length-2] + "." + labels[labels.length-1];
    return h.toLowerCase(Locale.US);
  }
  static int response(String type, java.net.HttpURLConnection c) throws IOException {
    long at = now(); int status = 0;
    try { status = c.getResponseCode(); return status; }
    finally { net(type, c.getURL(), at, status); }
  }
  static void net(String type, URL url, long start, int status) {
    if (dir != null) event("network type=" + code(type) + " host=" + host(url) + " duration_ms=" + Math.max(0, now() - start) + " status=" + status);
  }
  static void exo(String type, android.net.Uri uri, long elapsed) {
    if (dir == null || uri == null || uri.getHost() == null) return;
    try { event("network type=" + code(type) + " host=" + host(new URL("https", uri.getHost(), "/")) + " duration_ms=" + Math.max(0, elapsed)); }
    catch (Exception ignored) { }
  }
  /** A URL as it may appear in the report: scheme, redacted host and port, and nothing else. The path of an Xtream
   *  stream carries the account's username and password (/live/user/pass/id.ts), so no note may print a URL whole.
   *  Every note that wants to name an address uses this; a sixth one cannot be added without going through it. */
  static String redact(String raw) {
    if (raw == null) return "";
    String t = raw.trim();
    if (t.length() == 0) return "";
    try {
      URL u = new URL(t);
      int p = u.getPort();
      String scheme = u.getProtocol() == null ? "" : u.getProtocol() + "://";
      return scheme + host(u) + (p > 0 ? ":" + p : "");
    } catch (Throwable bad) {
      // A scheme the platform's URL will not parse - rtsp, rtmp, anything an engine names - still has to come out as the
      // host only, so it is cut by hand: scheme, then everything up to the first '/', '?' or '#' is the authority, and
      // any userinfo before an '@' is dropped with it.
      int i = t.indexOf("://");
      if (i <= 0) return "url";
      String scheme = t.substring(0, i + 3);
      String rest = t.substring(i + 3);
      int cut = rest.length();
      for (int k = 0; k < rest.length(); k++) {
        char c = rest.charAt(k);
        if (c == '/' || c == '?' || c == '#' || c == '@') { cut = k; break; }
      }
      return scheme + rest.substring(0, cut);
    }
  }
  static String code(String s) { return s == null ? "unknown" : s.replaceAll("[^A-Za-z0-9._$<>-]", "_").substring(0, Math.min(160, s.length())); }
  static String frames(StackTraceElement[] stack) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < stack.length && i < 48; i++) {
      StackTraceElement e = stack[i];
      b.append("  at ").append(code(e.getClassName())).append('.').append(code(e.getMethodName())).append(':').append(e.getLineNumber()).append('\n');
    }
    return b.toString();
  }
  static void crash(Throwable error) {
    StringBuilder b = new StringBuilder("UNCAUGHT screen=").append(current).append(" player=").append(playback);
    for (int i = 0; error != null && i < 4; i++, error = error.getCause()) b.append('\n').append(code(error.getClass().getName())).append('\n').append(frames(error.getStackTrace()));
    write(System.currentTimeMillis(), b.toString(), true);
    pending();
  }
  static void serversDropped(String name, int count, String why) {
    event("servers_dropped server=" + fingerprint(name) + " count=" + count + " reason=" + code(why));
  }
  static void quranRadio(String id, String how, boolean ok) {
    event("quran_radio_resolved how=" + code(how) + " ok=" + ok + " station=" + fingerprint(id));
  }
  static void workDropped(String site,String why){event("work_dropped site="+code(site)+" reason="+code(why));}
  /** For a screen that has something worth recording in the report: a duration, a count, a named block. */
  static void note(String line) { event(line); }
  private static void event(String line) {
    if (dir == null) return;
    long wall = System.currentTimeMillis();
    // Every line that reaches the log, and so the exported report, is scrubbed here: a caller can pass the engine's own
    // error text, which routinely embeds the address it failed on, and an address carries the username and password.
    // One function for every path - panel, toast, on-screen line and export.
    String snapshot = "screen=" + current + " " + U.scrubUrls(line);
    try { io.execute(() -> write(wall, snapshot, false)); } catch (RuntimeException ignored) { }
  }
  private static void write(long wall, String line, boolean sync) {
    if (dir == null) return;
    synchronized (LOCK) {
      try {
        dir.mkdirs();
        File file = new File(dir, "current.log"), old = new File(dir, "previous.log");
        String ts = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US) {{ setTimeZone(java.util.TimeZone.getTimeZone("UTC")); }}.format(new java.util.Date(wall));
        byte[] b = (ts + " " + line + "\n").getBytes("UTF-8");
        if (file.length() + b.length > FILE_LIMIT) { old.delete(); if (!file.renameTo(old)) return; }
        try (FileOutputStream out = new FileOutputStream(file, true)) { out.write(b); if (sync) out.getFD().sync(); }
      } catch (Throwable ignored) { }
    }
  }
  static void snapshot(OutputStream out) throws IOException {
    synchronized (LOCK) {
      out.write(("EgyMayor Stream " + BuildConfig.VERSION_NAME + " diagnostic report\nTimestamps: UTC. Report created locally. No stream URLs or exception messages.\n\n").getBytes("UTF-8"));
      out.write(("Snapshot " + budgetLine() + "\n").getBytes("UTF-8"));
      if (dir == null) return;
      // Scrubbed on READ as well as on write. A line written by a build from before the fix is already on the box, and
      // the export is a copy of these files: cleaning only on write would leave every older line dirty for anyone who
      // upgraded instead of installing fresh. His stored logs are read, never deleted.
      for (String name : new String[]{"previous.log", "current.log"}) {
        File f = new File(dir, name); if (!f.isFile()) continue;
        String text;
        try {
          long len = f.length();
          if (len <= 0 || len > 4L * FILE_LIMIT) continue;   // nothing to copy, or not a log this app wrote
          byte[] all = new byte[(int) len];
          try (InputStream in = new FileInputStream(f)) {
            int off = 0;
            for (int n; off < all.length && (n = in.read(all, off, all.length - off)) >= 0;) off += n;
          }
          text = new String(all, "UTF-8");
        } catch (Throwable bad) { continue; }
        out.write(U.scrubUrls(text).getBytes("UTF-8"));
      }
    }
  }
}
