package com.egymayor.tv;
import android.content.Context;
import android.view.*;
import dev.jdtech.mpv.MPVLib;

class MpvEng implements Eng, MPVLib.EventObserver {
  static final boolean AVAILABLE = true;
  Context ctx;
  SurfaceView sv;
  MPVLib m;
  boolean surfaceOk = false, started = false, released = false;
  String pendingUrl;
  long startPos;
  CB cb;
  float speed = 1f;
  volatile double tpos = 0, tdur = 0;
  volatile boolean paused = false, cache = false, loaded = false;
  volatile int dw = 0, dh = 0;
  volatile String vfmt = "", afmt = "", err = "";
  volatile int ach = 0;

  MpvEng(Context c) {
    ctx = c;
    m = MPVLib.create(c.getApplicationContext());   // loads the native libraries; throws if they cannot load
    sv = new SurfaceView(c);
    sv.getHolder().addCallback(new SurfaceHolder.Callback() {
      public void surfaceCreated(SurfaceHolder h) { surfaceOk = true; if (pendingUrl != null) begin(); else if (started) { try { m.attachSurface(h.getSurface()); m.setPropertyString("vo", "gpu"); } catch (Throwable t) { } } }
      public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
      public void surfaceDestroyed(SurfaceHolder h) { surfaceOk = false; if (started && !released) { try { m.setPropertyString("vo", "null"); m.detachSurface(); } catch (Throwable t) { } } }
    });
  }
  public View view() { return sv; }
  public void play(String url, long start, CB c) { pendingUrl = url; startPos = start; cb = c; if (surfaceOk) begin(); else cb.onNote("Loading..."); }

  void opt(String k, String v) { try { m.setOptionString(k, v); } catch (Throwable t) { } }
  void begin() {
    final String url = pendingUrl; pendingUrl = null;
    try {
      opt("vo", "gpu"); opt("gpu-context", "android"); opt("opengl-es", "yes");
      opt("hwdec", "mediacodec-copy");
      opt("ao", "audiotrack,opensles");
      opt("audio-channels", "stereo");          // downmix 5.1 AC3/DTS so every TV box gets sound
      opt("keepaspect", "no");                  // the app lays out the video (Fit/Fill/Zoom/Original)
      opt("user-agent", Api.UA);
      opt("network-timeout", "25");
      opt("cache", "yes"); opt("demuxer-max-bytes", "40MiB"); opt("demuxer-max-back-bytes", "8MiB");
      opt("cache-secs", "30");
      opt("sub-auto", "no"); opt("sid", "no");
      opt("vd-lavc-threads", "2");
      opt("terminal", "no"); opt("osc", "no"); opt("input-default-bindings", "no");
      opt("idle", "yes"); opt("force-window", "no");
      if (startPos > 0) opt("start", String.valueOf(startPos / 1000.0));
      m.init();
      m.addObserver(this);
      m.observeProperty("time-pos", 5); m.observeProperty("duration", 5);
      m.observeProperty("pause", 3); m.observeProperty("paused-for-cache", 3);
      m.observeProperty("dwidth", 4); m.observeProperty("dheight", 4);
      m.observeProperty("video-format", 1); m.observeProperty("audio-codec-name", 1); m.observeProperty("audio-params/channel-count", 4);
      m.attachSurface(sv.getHolder().getSurface());
      started = true;
      cb.onNote("Loading...");
      m.command(new String[]{"loadfile", url});
    } catch (Throwable t) { cb.onError("mpv init: " + t.getClass().getSimpleName() + " " + t.getMessage()); }
  }

  // MPVLib.EventObserver (called from mpv's thread)
  public void eventProperty(String p) { }
  public void eventProperty(String p, long v) {
    if (p.equals("dwidth")) dw = (int) v; else if (p.equals("dheight")) dh = (int) v; else if (p.equals("audio-params/channel-count")) ach = (int) v;
  }
  public void eventProperty(String p, double v) { if (p.equals("time-pos")) tpos = v; else if (p.equals("duration")) tdur = v; }
  public void eventProperty(String p, boolean v) {
    if (p.equals("pause")) paused = v;
    else if (p.equals("paused-for-cache")) { cache = v; if (cb != null) cb.onNote(v ? "Buffering..." : ""); }
  }
  public void eventProperty(String p, String v) {
    if (p.equals("video-format")) vfmt = v == null ? "" : v; else if (p.equals("audio-codec-name")) afmt = v == null ? "" : v;
  }
  public void event(int id) {
    if (id == 8) { loaded = true; cb.onNote(""); }            // FILE_LOADED
    else if (id == 21) cb.onNote("");                         // PLAYBACK_RESTART
  }
  public void eventEndFile(int reason, int error) {
    if (reason == 0) cb.onEnd();                              // EOF
    else if (reason == 4) { err = "end-file error " + error; cb.onError("mpv: could not play this stream (error " + error + ")"); }
  }

  public boolean setSpeed(float s) { speed = s; try { if (started) m.setPropertyDouble("speed", s); return true; } catch (Throwable t) { return false; } }
  public int[] videoSize() { return new int[]{dw, dh}; }
  public String info() {
    if (dw <= 0) return "";
    StringBuilder sb = new StringBuilder(dw + "x" + dh);
    if (vfmt.length() > 0) sb.append("  ").append(vfmt);
    if (afmt.length() > 0) { sb.append("  ").append(afmt); if (ach > 0) sb.append(" ").append(ach).append("ch"); } else sb.append("  no audio playing");
    return sb.toString() + "  [mpv]";
  }
  public String diag() { return "mpv: loaded=" + loaded + " pos=" + (int) tpos + "s buffering=" + cache + (err.length() > 0 ? " " + err : "") + " audio=" + afmt; }
  public long pos() { return (long) (tpos * 1000); }
  public long dur() { return (long) (tdur * 1000); }
  public boolean playing() { return loaded && !paused; }
  public void pause() { try { m.setPropertyBoolean("pause", true); } catch (Throwable t) { } }
  public void resume() { try { m.setPropertyBoolean("pause", false); } catch (Throwable t) { } }
  public void seek(long ms) { try { m.command(new String[]{"seek", String.valueOf(ms / 1000.0), "absolute"}); } catch (Throwable t) { } }
  public void release() {
    released = true; cb = new CB() { public void onEnd() { } public void onError(String s) { } public void onNote(String s) { } };
    final MPVLib l = m;
    if (started) {
      try { l.removeObserver(this); l.setPropertyString("vo", "null"); l.detachSurface(); } catch (Throwable t) { }
      new Thread(new Runnable() { public void run() { try { l.destroy(); } catch (Throwable t) { } } }).start();
    }
  }
}
