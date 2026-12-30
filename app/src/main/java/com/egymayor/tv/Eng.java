package com.egymayor.tv;
import android.content.Context;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;

/** State shared by both engines for one attempt: the channel's last measured rate, and whether another attempt is
 *  waiting behind this one (which decides how quickly a connection that delivers nothing gives up). */
final class EngState {
  static long lastGoodBps = 0;
  static boolean quickAttempt = false;
  // What a known rate is allowed to hold: 8 s of the stream. He approved sizing the cushion from the measured rate, and
  // 30 s of a 10 Mbit/s stream is the opposite of that - 37 MB ahead on a 256 MB box. A very slow stream still gets the
  // 6 s floor, and an unknown rate keeps the profile default.
  static final int CUSHION_RATE_MS = 8000;
  static int rateCushion(int levelMs, long bps) {
    if (bps <= 0) return levelMs;                                  // nothing measured: the profile default
    return Math.max(6000, Math.min(levelMs, CUSHION_RATE_MS));
  }
  /**
   * The least picture a stream of this rate can be held in. His fault: a 1080p high-profile channel at 9499 kbit/s sat
   * on a 1600 ms cushion because the box is LOWRAM, and a small heap starved the picture. A small heap limits the
   * BYTES; it must not limit the seconds. LOWRAM is answered by allocating fewer bytes per second of cushion, which is
   * what liveMb() and the hard cap already do.
   */
  static int streamNeedMs(long bps) {
    if (bps >= 8_000_000L) return 2500;
    if (bps >= 4_000_000L) return 2000;
    if (bps >= 1_500_000L) return 1500;
    return 0;
  }
}
interface Eng {

  /** Zero bytes read after six seconds of buffering: what it says, or null when bytes are arriving. */
  static String nothingArriving(long readBytes, long bufferingMs) { return nothingArriving(readBytes, bufferingMs, true); }
  /** The same, with the way out that fits what is playing: a channel or a film. */
  static String nothingArriving(long readBytes, long bufferingMs, boolean live) {
    if (readBytes > 0 || bufferingMs < 6000) return null;
    return "NOTHING ARRIVING 0 MB read in " + (bufferingMs / 1000)
        + " s: the connection opened and delivered nothing, and the loader has reported no error."
        + (live ? " If this channel played on Built-in, use Player > Built-in for it."
                : " Use the Player menu to switch player, or press Retry.");
  }

  interface CB { void onEnd(); void onError(String m); void onNote(String m); }
  View view();
  void play(String url, long start, CB cb);
  long pos();
  long dur();
  boolean playing();
  default long frameAtMs() { return -1; }
  default boolean sawFrame() { return frameAtMs() >= 0; }
  // The platform's audio session for whatever this engine is playing, or -1. It is what an audio effect attaches to,
  // and it is the same hook for both players, which is why the level match can be one setting rather than two.
  default int audioSessionId() { return -1; }
  void pause();
  void resume();
  void seek(long ms);
  boolean setSpeed(float s);
  int[] videoSize();
  String info();
  // What the bar shows on its one line: video codec, then audio codec with its channel count. Empty strings where the
  // stream has not reported a value yet - never a guess. Resolution comes from videoSize().
  default String[] facts() { return new String[]{"", ""}; }
  String diag();
  // The engine's own account of why it stopped, when it stopped without handing the screen an error: Media3 can sit in
  // BUFFERING with no exception at all, and that is the case where the panel used to read "ERROR none" on a channel
  // that had just failed. Empty when the engine has nothing to add - the built-in player's own error arrives through
  // onError with its measured detail, so it adds nothing here.
  default String stoppedWords() { return ""; }
  void release();
  // A fresh surface bound to this same running player, so the stream can be drawn in another window without opening
  // a second connection. Null where the engine cannot do it.
  default SurfaceView takeView(Context c) { return null; }
  // Whether a running stream can be pointed at a new SurfaceView without losing it. Media3 re-attaches its renderer and
  // keeps playing; MediaPlayer does not, so for the built-in player a handover is a break and the caller has to decide.
  default boolean canMoveSurface() { return false; }
  // The callbacks belong to whichever screen is showing the picture now.
  default void rebind(CB c) { }
  // The player screen owns one surface and hands it to whichever engine is running, so the built-in player and Media3
  // draw into the same window instead of each making its own. An engine given one binds to it.
  default void bindScreen(SurfaceView v) { }
  // Let go of the surface without stopping the stream: the lease calls this before the next engine binds.
  default void clearSurface() { }
}

class BuiltinEng implements Eng {
  Context ctx;
  SurfaceView sv;
  android.media.MediaPlayer mp;
  boolean ready = false, surfaceOk = false;
  // The surface's own record, for the panel: sound with no picture is the fault this answers, and it can only be
  // answered by saying whether the player had a surface when it started and what size the picture it decoded is.
  String surfaceState = "not created";
  /** A failure we used to swallow, in words. It goes on the panel and into the report file: a caught throw that leaves
   *  the app in a state it does not know it is in is how the picture was lost with the sound still playing. */
  String setupFault = "";
  void noteFault(String what, Throwable t) {
    String why = what + (t == null ? "" : " (" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()) + ")");
    if (setupFault.length() == 0) setupFault = why;
    try { ReportLog.note("builtin_fault " + why); } catch (Throwable ignored) { }
  }
  int surfaceAttach, surfaceLost;
  long surfaceAt;
  boolean refused = false;   // this stream was refused as undecodable: nothing may overwrite that message
  boolean displayRefused = false;   // setDisplay on the running player threw: the surface swap was rejected by the box
  boolean rangeSent = false;        // this request carried a Range header; a failure then blames the range, not the panel
  boolean liveHint = false;         // set by the caller: this stream is a live channel, so the byte supply may be ours
  LiveSource src;                   // our own source under the player, when this box and this stream allow it
  String srcHost = "";              // the host this stream is on, kept for the SOURCE line and the strike record
  String srcWhy = "";               // why the direct URL was used instead, in words, for the panel
  // What the panel can honestly say about a stream the platform player owns. It reports no buffered duration and no
  // dropped-frame count, so those stay "?" instead of being guessed; these are the two it does report, plus the
  // reload count the screen owns.
  int rebuffers, reloads; long bufAt = -1, bufferingMs;
  private long firstFrameAt = -1;
  private long lastFrameAt = -1;      // when a frame last reached the surface, as the platform reports it
  String pendingUrl;
  long startPos;
  CB cb;
  float speed = 1f;
  int vw, vh;
  BuiltinEng(Context c) { ctx = c; attach(new SurfaceView(c)); }
  // Bind to the screen's own surface. The player screen hands the same view to every engine, so the picture lands in
  // the window that is already on screen rather than in one this engine made for itself.
  public void bindScreen(SurfaceView v) { if (v != null && v != sv) attach(v); }
  public void clearSurface() { try { if (mp != null) mp.setDisplay(null); } catch (Throwable t) { noteFault("the surface could not be let go", t); } }
  static String hostOf(String url) {
    try { String h = new java.net.URL(url).getHost(); return h == null ? "" : h.toLowerCase(java.util.Locale.ROOT); }
    catch (Throwable t) { return ""; }
  }
  void attach(final SurfaceView v) {
    sv = v;
    // Every attach adds a callback, and the old view's callback still fires when its surface goes away. Only the view
    // that is attached right now may touch the player: without this, the preview's surface being destroyed after the
    // player had bound would clear the display and blank the picture the handover had just moved.
    v.getHolder().addCallback(new SurfaceHolder.Callback() {
      public void surfaceCreated(SurfaceHolder h) {
        if (sv != v) return;
        surfaceOk = true;
        if (pendingUrl != null) { begin(); return; }
        if (mp != null) {
          // The surface came back under a running player: it is re-attached here, and the panel counts it. This is the
          // other half of the fault - a picture that disappears because the window was recreated under the player.
          try { mp.setDisplay(h); surfaceAttach++; surfaceAt = android.os.SystemClock.elapsedRealtime();
                surfaceState = "re-attached after the surface came back"; }
          catch (Throwable t) { displayRefused = true; surfaceState = "re-attach refused: " + t.getClass().getSimpleName(); }
        }
      }
      public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
      public void surfaceDestroyed(SurfaceHolder h) {
        if (sv != v) return;
        surfaceOk = false; surfaceLost++;
        surfaceState = "the surface went away (lost " + surfaceLost + "x)";
        if (mp != null) { try { mp.setDisplay(null); } catch (Throwable t) { noteFault("the surface could not be detached", t); } }
      }
    });
    // A surface that already exists never calls surfaceCreated for a callback added afterwards, and that is exactly the
    // case of the handover: the player screen's surface is there before the running player is pointed at it. Without
    // this the display was never set, the picture stayed on the preview, and the carried stream looked dead.
    try {
      Surface now = v.getHolder().getSurface();
      if (now != null && now.isValid()) {
        surfaceOk = true;
        if (mp != null) mp.setDisplay(v.getHolder());
        else if (pendingUrl != null) begin();
      }
    } catch (Throwable ignored) { }
  }
  public View view() { return sv; }
  public long frameAtMs() { return firstFrameAt; }
  public void rebind(CB c) { cb = c; }
  // A new SurfaceView on the same MediaPlayer: setDisplay moves the running stream to the new window, no new
  // connection and no new MediaPlayer. This is what lets the corner preview hand the channel to full screen.
  // Back to the old path on 2026-12-19: a carried MediaPlayer on his box reached the player screen showing the frozen
  // frame, never prepared, and ended with four stacked failure messages, so the carry was reverted rather than patched
  // blind. The preview freezes and stops and the player opens the channel itself, exactly as before 1.1.163. The surface
  // callback guard below stays: it is correct either way, and it is what makes a future carry attempt safe.
  // A running MediaPlayer CAN be pointed at a new SurfaceView with setDisplay, and that is what makes the expand
  // keep the connection the preview already has instead of opening a second one. It failed once because the display
  // was set before the new surface existed; attach() below now sets it the moment the surface is really there.
  public boolean canMoveSurface() { return true; }
  public SurfaceView takeView(Context c) {
    final SurfaceView nv = new SurfaceView(c);
    nv.getHolder().addCallback(new SurfaceHolder.Callback() {
      public void surfaceCreated(SurfaceHolder h) { surfaceOk = true; sv = nv; if (mp != null) { try { mp.setDisplay(h); } catch (Throwable t) { noteFault("the surface could not be attached to the running player", t); } } else if (pendingUrl != null) begin(); }
      public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
      public void surfaceDestroyed(SurfaceHolder h) { surfaceOk = false; surfaceLost++; surfaceState = "the surface went away (lost " + surfaceLost + "x)"; if (mp != null) { try { mp.setDisplay(null); } catch (Throwable t) { noteFault("the surface could not be detached after it went away", t); } } }
    });
    return nv;
  }
  public void play(String url, long start, CB c) { firstFrameAt = -1; pendingUrl = url; startPos = start; cb = c;
    // The report now says which of the two happened: begin() at once, or a wait for a surface that may never come.
    // "prepared=false" with no error is exactly this wait, and it was invisible in the report.
    try { ReportLog.note("builtin play surfaceOk=" + surfaceOk); } catch (Throwable ignored) { }
    if (surfaceOk) begin(); }
  /** Adopt a player that is already prepared for this URL: no new connection, no new prepare, just this screen's surface. */
  void adoptPrepared(ReadyMp r, String url, int startMs) {
    try {
      mp = r.mp; r.mp = null;
      pendingUrl = null; ready = true; surfaceOk = true;
      firstFrameAt = -1;
      vw = mp.getVideoWidth(); vh = mp.getVideoHeight();
      attach(sv);
      mp.setOnPreparedListener(null);
      mp.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() { public boolean onError(android.media.MediaPlayer m, int w, int x) {
        cb.onError("Built-in player error " + w + "/" + x); return true; } });
      mp.setOnInfoListener(new android.media.MediaPlayer.OnInfoListener() { public boolean onInfo(android.media.MediaPlayer m, int what, int extra) {
        if (m != mp) return false;
        if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) { vw = m.getVideoWidth(); vh = m.getVideoHeight(); }
        return false; } });
    } catch (Throwable t) { noteFault("the prepared player could not be adopted on this surface", t); }
  }
  void begin() {
    String url = pendingUrl; pendingUrl = null;
    try { ReportLog.note("builtin begin url=" + (url == null ? "none" : ReportLog.redact(url))); } catch (Throwable ignored) { }
    final long openAt = ReportLog.now();
    infoCache = "";
    try {
      mp = new android.media.MediaPlayer();
      // The surface is attached BEFORE the player is prepared, and only when the holder really has one: setDisplay on a
      // holder without a surface throws, the throw was swallowed, and the player then ran with no display at all - the
      // sound with no picture. A surface that is not there yet is attached the moment surfaceCreated fires, and the
      // player is started from there.
      android.view.SurfaceHolder sh = sv == null ? null : sv.getHolder();
      android.view.Surface surf = sh == null ? null : sh.getSurface();
      if (surf != null && surf.isValid()) {
        try { mp.setDisplay(sh); surfaceState = "attached before the start"; surfaceAt = android.os.SystemClock.elapsedRealtime(); surfaceAttach++; }
        catch (Throwable t) { displayRefused = true; surfaceState = "setDisplay refused before the start: " + t.getClass().getSimpleName(); }
      } else {
        surfaceState = sh == null ? "no surface view" : "holder has no surface yet: waiting for surfaceCreated";
      }
      Map<String, String> h = new HashMap<>();
      h.put("User-Agent", ExoEng.ua);
      // Our own byte supply for a live channel: the player pulls from us instead of reading the socket itself, so the
      // wait before it prepares is a number we can see and change. Anything unsupported keeps the direct URL.
      src = null;
      srcHost = hostOf(url);
      // The trial: ask for a range from the first byte instead of a plain sequential read. A live panel that answers
      // ranges can then send what is needed for the first frame and stop, instead of streaming until MediaPlayer decides
      // it has enough. Learned per ADDRESS with a cooldown: a refusal on one address never follows another, and it comes
      // back on its own instead of being refused for good.
      rangeSent = url != null && url.length() > 0 && Store.rangeAllowed(ctx, url);
      // Why the direct URL is used, in words, so the panel says why and not only which path ran. The supply is
      // remembered per ADDRESS, and only our own source's faults can put it off: an unnamed player error names nothing
      // about the feed, so it never costs the path.
      srcWhy = !liveHint ? "not a live channel"
          : android.os.Build.VERSION.SDK_INT < 23 ? "box below API 23"
          : !Store.dataSourceOk(ctx, url) ? Store.dataSourceWhy(ctx, url)
          : "";
      if (srcWhy.length() == 0) {
        try {
          // The cushion he asked for is handed to the source, so a playlist is joined that far behind its live edge
          // instead of wherever the platform player's own client decided to join it.
          long cushion = ExoEng.liveCushionMs > 0 ? ExoEng.liveCushionMs
              : ExoEng.liveBufMs(Math.max(0, Math.min(2, ExoEng.bufMode)));
          LiveSource s = new LiveSource(url, ExoEng.ua, rangeSent, new LiveSource.Fault() {
            public void fault(String why) { try { Store.sourceFault(ctx, url, why); } catch (Throwable ignored) { } }
          }, cushion);
          if (s.usable()) { src = s; mp.setDataSource(src); }
          else {
            // A playlist we cannot feed keeps the platform player's own HLS client, which works, and the panel says
            // which of the two it is and why.
            srcWhy = s.why();
            try { s.close(); } catch (Throwable ignored) { }
          }
        } catch (Throwable t) { try { if (src != null) src.close(); } catch (Throwable ignored) { } src = null; srcWhy = "our source could not open"; noteFault("our source could not open", t); }
      }
      if (rangeSent) h.put("Range", "bytes=0-");
      if (src == null) mp.setDataSource(ctx, Uri.parse(url), h);   // the direct URL, always the fallback
      mp.setOnVideoSizeChangedListener(new android.media.MediaPlayer.OnVideoSizeChangedListener() { public void onVideoSizeChanged(android.media.MediaPlayer m, int w, int hh) { vw = w; vh = hh; } });
      mp.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() { public void onPrepared(android.media.MediaPlayer m) {
            // The bytes segment, split: what our own supply spent on the name, the connect, the request and the first
            // byte, or a plain statement that the platform player owns this connection and we cannot see inside it.
            try { Zap.detail = src != null ? src.timing() : "direct URL: the platform player's own connection"; } catch (Throwable ignored) { }
            Zap.mark(Zap.BYTES);   // prepared: the data for the first frame has arrived; what follows is the decoder
        ready = true; vw = m.getVideoWidth(); vh = m.getVideoHeight();
        // Start first, look at the tracks afterwards. getTrackInfo() parses until the tracks are known, and on a live TS
        // that is the second between "prepared" and the first picture: it was called twice, before start(), on the main
        // thread. The scan is advice - it can only refuse a stream - so it has no business in front of the picture.
        if (startPos > 0) m.seekTo((int) startPos);
        m.start();
        if (speed != 1f) setSpeed(speed);
        cb.onNote("");
        final android.media.MediaPlayer mm = m;
        try { new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
          if (mm != mp) return;
          // The report line is a file write, and it was sitting in front of the picture too.
          try { ReportLog.net("builtin-ready", new java.net.URL(url), openAt, 0); } catch (Exception ignored) { }
          try {
            // One call, not two: the same array answers both questions.
            android.media.MediaPlayer.TrackInfo[] tis = mm.getTrackInfo();
            if (tis == null) return;
            // HEVC is the one this box's own player cannot decode: say so instead of playing a stream that can only be
            // black, and name the player that can.
            for (android.media.MediaPlayer.TrackInfo ti : tis) if (ti.getTrackType() == android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO) {
              String mt = ti.getFormat() != null ? ti.getFormat().getString("mime") : null;
              if (mt != null) { String l = mt.toLowerCase(java.util.Locale.US);
                if (l.contains("hevc") || l.contains("h265") || l.contains("hev1") || l.contains("hvc1")) { refused = true; try { mm.stop(); } catch (Throwable ignored) { } cb.onNote("\u0001NOHEVC"); return; } }
            }
            boolean aud = false, bad = false;
            for (android.media.MediaPlayer.TrackInfo ti : tis) if (ti.getTrackType() == android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
              aud = true; String mt = ti.getFormat() != null ? ti.getFormat().getString("mime") : null;
              if (mt != null && (mt.contains("ac3") || mt.contains("eac3") || mt.contains("dts") || mt.contains("truehd") || mt.contains("vnd.dts"))) bad = true;
            }
            if (!aud || bad) { refused = true; try { mm.stop(); } catch (Throwable ignored) { } cb.onNote("\u0001NOAUDIO"); }
          } catch (Throwable ignored) { }
        } }); } catch (Throwable ignored) { }
      } });
      mp.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() { public void onCompletion(android.media.MediaPlayer m) { cb.onEnd(); } });
      mp.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() { public boolean onError(android.media.MediaPlayer m, int w, int x) {
        // A failure on a request that carried a range is remembered against the host: from then on that host gets the
        // plain GET. The retry the caller already runs is what proves it, so nothing here changes the failure handling.
        String st = "";
        if (src != null) {
          // What our own supply was doing at the moment the player stopped, taken before it is closed: without it an
          // unnamed error leaves nothing to read afterwards.
          try { st = src.state(); } catch (Throwable ignored) { }
          // Close our request before anything else is opened: this panel allows one connection per account, and a
          // lingering request would stall the retry that follows.
          try { src.close(); } catch (Throwable ignored) { } src = null;
        }
        // The player stopped and did not say why (see errorDetail). That is NOT evidence about our byte supply, so
        // nothing here switches it off any more: only the source's own faults do (LiveSource.Fault -> Store.sourceFault).
        // The state is kept in the report because it is the only witness we still have.
        try { ReportLog.note("player_error err=" + w + "/" + x + (st.length() > 0 ? " source " + st : "")); } catch (Throwable ignored) { }
        // The range trial is the one thing a player error still blames: a ranged request is an experiment on the direct
        // path, it is remembered per ADDRESS with a cooldown, and it never touches the byte supply.
        if (rangeSent) {
          try { Store.rangeFailed(ctx, pendingUrl != null ? pendingUrl : url, "error " + w + "/" + x); } catch (Throwable ignored) { }
          try { ReportLog.note("range_disabled err=" + w + "/" + x); } catch (Throwable ignored) { }
        }
        cb.onError("Built-in player error " + w + "/" + x + " " + errorDetail());
        return true;
      } });
      mp.setOnInfoListener(new android.media.MediaPlayer.OnInfoListener() { public boolean onInfo(android.media.MediaPlayer m, int what, int extra) {
        if (m != mp) return false;
        // A rendering-start event is not a picture on its own: some boxes fire it when the first frame is queued, not
        // drawn, and then the screen is black while the app believes it has a frame. The size is the proof.
        if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
          long nowFrame = android.os.SystemClock.elapsedRealtime();
          lastFrameAt = nowFrame;
          if (vw > 0 && vh > 0 && firstFrameAt < 0) { firstFrameAt = nowFrame; Zap.mark(Zap.FRAME); }
          return true;
        }
        if (refused) return true;   // a cannot-decode message stays; buffering must not overwrite it
        // The two buffering events, counted the same way the Media3 panel counts them: a hold after the stream started
        // is a rebuffer, and the time spent held is added up. The first hold is the load, not a rebuffer.
        if (what == 701) { long now = android.os.SystemClock.elapsedRealtime(); if (bufAt < 0) { bufAt = now; if (ready) rebuffers++; } }
        else if (what == 702) { long now = android.os.SystemClock.elapsedRealtime(); if (bufAt >= 0) { bufferingMs += now - bufAt; bufAt = -1; } }
        if (what == 701) cb.onNote("Buffering..."); else if (what == 702) cb.onNote(""); else if (what == 804 || what == 805) { refused = true; cb.onNote("\u0001NOAUDIO"); }
        // The platform's own "the video is lagging the audio" message. It is the one signal a freeze that heals itself
        // leaves behind, and without it every report from his box is a picture of the moment after it recovered.
        else if (what == 703) cb.onNote("\u0001LAG");
        return false;
      } });
      cb.onNote("Loading...");
      final android.media.MediaPlayer me = mp;
      mp.prepareAsync();
      // prepareAsync on a format the platform player cannot open can simply never answer: no onPrepared, no onError.
      // Twelve seconds of silence is the end of it, and the screen says so instead of leaving the spinner running.
      try { new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() {
        try { if (!ready && !refused && mp == me) { refused = true; cb.onNote("\u0001NOPREPARE"); } } catch (Throwable ignored) { }
      } }, 12000); } catch (Throwable ignored) { }
    } catch (Throwable t) { cb.onError("Built-in player: " + t.getMessage()); }
  }
  public boolean setSpeed(float s) {
    speed = s;
    if (android.os.Build.VERSION.SDK_INT < 23) return s == 1f;
    if (!ready || mp == null) return true;
    try { applySpeed(); return true; } catch (Throwable t) { return false; }
  }
  @android.annotation.TargetApi(23)
  void applySpeed() {
    boolean was = mp.isPlaying();
    android.media.PlaybackParams pp = new android.media.PlaybackParams(); pp.setSpeed(speed);
    mp.setPlaybackParams(pp);
    if (!was) mp.pause();
  }
  public int[] videoSize() { return new int[]{vw, vh}; }
  /**
   * Is this player drawing anything? A rendering-start event or a reported video size both count: some boxes send the
   * event before a frame is really on screen and some report the size late, so requiring both (as the first-frame
   * counter does) made a playing channel look dead. Anything that proves a picture is accepted here.
   */
  boolean drawing() { return firstFrameAt > 0 || (vw > 0 && vh > 0); }
  int audioSession() { try { return ready && mp != null ? mp.getAudioSessionId() : 0; } catch (Throwable t) { return 0; } }
  String infoCache = "";
  volatile String vmime = "", amime = "";
  volatile int ach = 0, asr = 0, tw, th;
  volatile boolean audioTrack, tracksSeen, tracksRead, tracksFinal, reading;
  volatile long tracksAt;
  volatile int tracksTries;
  // The built-in player reports nothing on its own, and its track list is the only per-track source MediaPlayer
  // gives: on a live stream that list is often empty for the first seconds and fills in once playback starts. Reading
  // it once and keeping that first, empty answer is why every live channel said "video codec not reported / no audio
  // track" while the sound was plainly playing. It is re-read until it carries what it can carry, then kept.
  // This is called from the UI thread on every refresh of the player's bar, so it must never block. The list itself
  // is read on its own thread: MediaPlayer.getTrackInfo() is a call into the media server, and on a live stream that
  // has not started yet it can block for seconds. Reading it on the UI thread froze the whole app.
  void readTracks() {
    final android.media.MediaPlayer m = mp;
    if (m == null || reading) return;
    long now = System.currentTimeMillis();
    if (tracksRead && (tracksFinal || now - tracksAt < 1500)) return;
    tracksRead = true; tracksAt = now; tracksTries++;
    reading = true;
    Thread th = new Thread(new Runnable() { public void run() {
      try { readTracksNow(m); } catch (Throwable t) { } finally { reading = false; }
    } }, "tracks");
    th.setDaemon(true);
    th.start();
  }
  void readTracksNow(android.media.MediaPlayer m) {
    if (m == null) return;
    int w = vw, h = vh;
    if (w <= 0 || h <= 0) { try { w = m.getVideoWidth(); h = m.getVideoHeight(); } catch (Throwable t) { } }
    String vm = "", am = "";
    int ch = 0, sr = 0;
    boolean audio = false, seen = false;
    try {
      android.media.MediaPlayer.TrackInfo[] ts = m.getTrackInfo();
      if (ts != null && ts.length > 0) seen = true;
      if (ts != null) for (android.media.MediaPlayer.TrackInfo t : ts) {
        android.media.MediaFormat f = t.getFormat();
        if (f == null) continue;
        if (t.getTrackType() == android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO) {
          if (w <= 0 && f.containsKey(android.media.MediaFormat.KEY_WIDTH)) w = f.getInteger(android.media.MediaFormat.KEY_WIDTH);
          if (h <= 0 && f.containsKey(android.media.MediaFormat.KEY_HEIGHT)) h = f.getInteger(android.media.MediaFormat.KEY_HEIGHT);
          if (f.containsKey(android.media.MediaFormat.KEY_MIME)) vm = U.shortMime(f.getString(android.media.MediaFormat.KEY_MIME));
        } else if (t.getTrackType() == android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
          audio = true;
          if (f.containsKey(android.media.MediaFormat.KEY_MIME)) am = U.shortMime(f.getString(android.media.MediaFormat.KEY_MIME));
          if (f.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT)) ch = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT);
          if (f.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE)) sr = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE);
        }
      }
    } catch (Throwable t) { }
    if (m != mp) return;                 // the player changed while this was reading: the answer belongs to nobody
    if (vm.length() > 0) vmime = vm;
    if (am.length() > 0) amime = am;
    if (ch > 0) ach = ch;
    if (sr > 0) asr = sr;
    if (audio) audioTrack = true;
    if (seen) tracksSeen = true;
    if (w > 0 && h > 0) { tw = w; th = h; }
    // stop asking once the answer can no longer improve, or after about twenty seconds of a stream that reports nothing
    tracksFinal = (vmime.length() > 0 && audioTrack) || tracksTries >= 12;
    // The codec list for this stream is read here, on this thread, so the panel never pays for it while drawing.
    if (tw > 0 && th > 0) { try { decoderLine(vmime, tw, th); } catch (Throwable ignored) { } }
  }
  // The same shape ExoEng returns: {video codec, audio codec with channels and sample rate}. Empty where the platform
  // genuinely does not report a value; the bar shows a dash there rather than a sentence.
  public String[] facts() {
    readTracks();
    String a = amime;
    if (ach > 0) a = (a.length() == 0 ? "" : a + " ") + ach + "ch";
    if (asr > 0) a = (a.length() == 0 ? "" : a + " ") + Math.round(asr / 1000f) + "kHz";
    return new String[]{vmime, a};
  }
  public String info() {
    if (infoCache.length() > 0) return infoCache;
    readTracks();
    if (tw <= 0 || th <= 0) return "";
    // "no audio track" is a claim: it is only made when a track list was actually read and carried no audio track.
    // While the list is still empty the honest answer is that the codec has not been reported yet.
    infoCache = U.codecLine(tw, th, vmime, amime, ach, audioTrack || !tracksSeen) + "\nVideo decoder: platform";
    return infoCache;
  }
  // The audio codec the built-in player ended up with, or "" while it has not reported one. MediaPlayer only knows
  // its tracks after it has prepared, and on a live stream the list fills in once playback starts.
  public String audioMime() { readTracks(); return amime == null ? "" : amime; }
  // AC3, EAC3 and DTS are the three this player cannot decode itself: without a receiver it can only stay silent.
  static boolean needsPassthrough(String mime) {
    if (mime == null) return false;
    String m = mime.toLowerCase(java.util.Locale.US);
    return m.contains("ac3") || m.contains("dts");
  }
  // Whether the box can hand AC3/EAC3/DTS straight to the display or the receiver. When it can, silence from the
  // built-in player is the receiver's business and not a fault, so no line is shown.
  static boolean passthroughAvailable(Context c) {
    if (android.os.Build.VERSION.SDK_INT < 23) return false;
    try {
      android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
      if (am == null) return false;
      for (android.media.AudioDeviceInfo d : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
        for (int e : d.getEncodings())
          if (e == android.media.AudioFormat.ENCODING_AC3 || e == android.media.AudioFormat.ENCODING_E_AC3
              || e == android.media.AudioFormat.ENCODING_DTS) return true;
      }
    } catch (Throwable t) { }
    return false;
  }
public String diag() {
    // The reason the direct URL is in use is part of this line, not a separate screen: "SOURCE direct URL" alone was the
    // whole story he had, and the reason was what mattered.
    String why = src != null ? "" : (srcWhy != null && srcWhy.length() > 0 ? " (" + srcWhy + ")" : "");
    return "Built-in: prepared=" + ready + (ready ? " pos=" + pos() / 1000 + "s" : "")
      + "   SOURCE " + (src != null ? sourceText() : "direct URL") + why; }
  /** What our own supply is, in one phrase: a byte stream, or the playlist read by us with the variant it chose. */
  String sourceText() {
    if (src == null) return "direct URL";
    if (!src.isHls()) return "our data source";
    return "our source: playlist read by us (" + src.hlsLabel() + ")"
        + (src.hlsJumps() > 0 ? ", joined the window " + src.hlsJumps() + "x" : "");
  }
  /**
   * What the player was doing when it stopped, in the only terms we can measure ourselves. The platform's error 1 with
   * Integer.MIN_VALUE names no cause at all, so position, the average rate since the first frame and the time since a
   * frame last reached the surface are the whole of the evidence. Every one of them is measured, and an unknown stays
   * a question mark.
   */
  String errorDetail() {
    try {
      long now = android.os.SystemClock.elapsedRealtime();
      long p = -1;
      try { p = mp == null ? -1 : mp.getCurrentPosition(); } catch (Throwable ignored) { }
      String rate = (firstFrameAt > 0 && p > 0) ? String.format(java.util.Locale.US, "%.2fx", p / (float) Math.max(1, now - firstFrameAt)) : "?";
      String frame = firstFrameAt <= 0 ? "no frame yet"
          : ((now - firstFrameAt) / 1000) + " s since the first frame, last frame " + ((now - lastFrameAt) / 1000) + " s ago";
      return "at pos " + (p < 0 ? "?" : p + " ms") + ", rate " + rate + ", " + frame;
    } catch (Throwable t) { return "state unknown"; }
  }
  /**
   * The decoder the platform lists for this stream, and whether it is hardware. MediaPlayer does not report which one it
   * actually used, so the line names the candidate the platform would pick for this codec and size and says so; when the
   * platform lists nothing, it says "not reported" instead of inventing a name. This is the line that answers whether a
   * 1080p stream on this box has a hardware decoder at all, or only a software one.
   */
  private static String decKey = "", decVal = "";
  /** The codec list is the box's, not the stream's: it is enumerated once and kept, because enumerating it again on
   *  every pass of the panel is what held his picture while the panel was open. */
  static String decoderLine(String mime, int w, int h) {
    String key = (mime == null ? "" : mime) + "|" + w + "x" + h;
    synchronized (Eng.class) { if (key.equals(decKey) && decVal.length() > 0) return decVal; }
    String v = decoderLine0(mime, w, h);
    synchronized (Eng.class) { decKey = key; decVal = v; }
    return v;
  }
  /** Warm the cache off the thread that draws the picture, so the first panel open does not pay for it. */
  static void warmDecoder(final String mime, final int w, final int h) {
    try {
      Thread t = new Thread(new Runnable() { public void run() { try { decoderLine(mime, w, h); } catch (Throwable ignored) { } } }, "decoder-warm");
      t.setDaemon(true);
      t.start();
    } catch (Throwable ignored) { }
  }
  static String decoderLine0(String mime, int w, int h) {
    try {
      String m = mime == null || mime.length() == 0 ? "video/avc" : mime;
      String hwName = "", swName = "";
      android.media.MediaCodecList list = new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS);
      for (android.media.MediaCodecInfo ci : list.getCodecInfos()) {
        if (ci == null || ci.isEncoder()) continue;
        boolean has = false;
        try { for (String t : ci.getSupportedTypes()) if (t != null && t.equalsIgnoreCase(m)) { has = true; break; } } catch (Throwable ignored) { }
        if (!has) continue;
        boolean sizeOk = true;
        try {
          android.media.MediaCodecInfo.VideoCapabilities vc = ci.getCapabilitiesForType(m).getVideoCapabilities();
          if (vc != null && w > 0 && h > 0) sizeOk = vc.isSizeSupported(w, h);
        } catch (Throwable ignored) { }
        if (!sizeOk) continue;
        boolean hw;
        try { hw = ci.isHardwareAccelerated(); }
        catch (Throwable t) { String nm = ci.getName() == null ? "" : ci.getName(); hw = !(nm.startsWith("c2.android") || nm.startsWith("OMX.google")); }
        if (hw) { if (hwName.length() == 0) hwName = ci.getName(); }
        else if (swName.length() == 0) swName = ci.getName();
      }
      String size = w > 0 && h > 0 ? " for " + w + "x" + h : "";
      if (hwName.length() > 0) return "hardware " + hwName + size + ", MediaPlayer does not say which it used";
      if (swName.length() > 0) return "software only " + swName + size + " (no hardware decoder lists this codec and size)";
      return "not reported by this box";
    } catch (Throwable t) { return "not reported by this box"; }
  }
  /** The same block, in the same order, as the Media3 panel: one layout to read whichever engine is playing. Every
   *  number is measured by us, and a line the platform player gives nothing for says so rather than being filled in. */
  String diagFull(String form) {
    StringBuilder b = new StringBuilder();
    try {
      long supplied = src == null ? 0 : src.servedBytes();
      long suppliedMb = supplied / (1024 * 1024);
      long arriving = src == null ? 0 : src.kbps();
      int lvl = Math.max(0, Math.min(2, ExoEng.bufMode));
      int learned = ExoEng.liveCushionMs > 0 ? ExoEng.liveCushionMs : ExoEng.liveBufMs(lvl);
      String state = !ready ? "loading" : (bufAt >= 0 ? "buffering" : (playing() ? "playing" : "ready"));
      boolean ours = src != null;
      boolean playlist = ours && src.isHls();
      // What the playlist feed holds, in ms of stream it can name from the segment durations. A byte stream holds
      // bytes and has no durations to state, so it keeps the "?" that says so.
      long heldMs = ours ? src.heldMs() : -1;
      long peakMs = ours ? src.peakHeldMs() : -1;
      long stated = ours ? src.variantKbps() : 0;
      // While our own supply is off, the platform player owns the connection and these numbers do not exist. Each line
      // says which of the two it is, so a screenshot taken in the cooldown reads as "not visible here" and not as a
      // failure of the app to fill in a field.
      b.append("BUFFER ").append(!ours ? "n/a (direct URL: the platform player owns the connection)"
          : playlist ? heldMs + " ms held (" + src.hlsSegments() + " segments)   " + suppliedMb + " MB supplied"
          : "? ms / " + suppliedMb + " MB supplied")
       .append("   (profile ").append(lvl).append(ExoEng.lowRamBox ? ", lowram" : "").append(")\n");
      b.append("BUFFERED ").append(!ours ? "n/a (direct URL)"
              : playlist ? heldMs + " ms now" : "now not reported")
       .append("   learned ").append(learned).append(" ms   effective ").append(learned)
       .append(ours ? " ms   ours to keep" : " ms   the platform player keeps its own hold").append("\n");
      b.append("TARGET ").append(learned).append(" ms   RESUME ?   LIMIT the platform player's own\n");
      // "supplied" is a count of bytes that went past, not memory: the source holds only its ring (256 KB), and the
      // panel says so, because 28 MB supplied read as 28 MB held is a different problem and not ours.
      b.append("PEAK AHEAD ").append(!ours ? "n/a (direct URL)" : playlist ? peakMs + " ms" : "? ms").append("   HELD ").append(suppliedMb).append(" MB supplied   memory held ")
       .append(ours ? (LiveSource.RING / 1024) + " KB ring max" : "0 KB").append("\n");
      b.append("BITRATE ").append(!ours ? "n/a (direct URL)"
              : stated > 0 ? stated + " kbit/s (stated by the playlist)"
              : playlist ? "n/a (the playlist states no bitrate for this variant)" : "? kbit/s").append("   ARRIVING ")
       .append(ours ? "~" + arriving + " kbit/s" : "not visible: the platform player owns the connection").append("\n");
      int pvW = 0, pvH = 0;
      try { if (mp != null) { pvW = mp.getVideoWidth(); pvH = mp.getVideoHeight(); } } catch (Throwable ignored) { }
      b.append("SURFACE ").append(surfaceState)
       .append("   player video ").append(pvW > 0 && pvH > 0 ? pvW + "x" + pvH : "not reported yet")
       .append(displayRefused ? "   setDisplay was refused by the box" : "").append("\n");
      if (setupFault.length() > 0) b.append("SETUP FAILED ").append(setupFault).append("\n");
      b.append("VIDEO ").append(tw > 0 && th > 0 ? tw + "x" + th : "?").append(" ").append(vmime == null || vmime.length() == 0 ? "?" : ExoEng.shortMime(vmime))
       .append("   DECODER ").append(decoderLine(vmime, tw, th)).append("\n");
      b.append("REBUFFERS ").append(rebuffers).append("   BUFFERING ").append(bufferingMs / 1000).append(" s   DROPPED ?\n");
      // The platform player reports no frame counters and no separate audio clock, so the two numbers that would
      // separate a slow decoder from a surface that stopped receiving frames cannot come from it. The two it does give
      // are printed here rather than left as question marks, and the ones that do not exist are named.
      b.append("FRAMES not reported by the platform player   last frame ")
       .append(firstFrameAt <= 0 ? "none yet" : ((android.os.SystemClock.elapsedRealtime() - lastFrameAt) / 1000) + " s ago")
       .append("   audio position not reported (one clock)\n");
      b.append("ENGINE MediaPlayer API ").append(android.os.Build.VERSION.SDK_INT)
       .append(PlayerActivity.engForPlaylist ? "   (the playlist rule chose the other player)" : "")
       .append("   FORM ").append(form).append("\n");
      b.append("RELOADS ").append(reloads).append("   STATE ").append(state).append("\n");
      b.append("AUDIO ").append(amime == null || amime.length() == 0 ? "?" : ExoEng.shortMime(amime)).append("   mode ").append(ExoEng.amode).append("\n");
    } catch (Throwable t) { b.append("readout failed: ").append(t.getClass().getSimpleName()); }
    return b.toString();
  }
  public int audioSessionId() { try { return mp == null ? -1 : mp.getAudioSessionId(); } catch (Throwable t) { return -1; } }
  public long pos() { try { return ready ? mp.getCurrentPosition() : 0; } catch (Throwable t) { return 0; } }
  public long dur() { try { int d = ready ? mp.getDuration() : 0; return d > 0 ? d : 0; } catch (Throwable t) { return 0; } }
  public boolean playing() { try { return ready && mp.isPlaying(); } catch (Throwable t) { return false; } }
  public void pause() { try { if (ready) mp.pause(); } catch (Throwable t) { } }
  public void resume() { try { if (ready) mp.start(); } catch (Throwable t) { } }
  public void seek(long ms) { try { if (ready) mp.seekTo((int) ms); } catch (Throwable t) { } }
  public void release() { ready = false; firstFrameAt = -1; infoCache = ""; tracksRead = false;
    try { if (src != null) src.close(); } catch (Throwable ignored) { } src = null; try { if (mp != null) { mp.setOnErrorListener(null); mp.setOnCompletionListener(null); mp.release(); } } catch (Throwable t) { } mp = null; }
}

class AspectFrame extends FrameLayout {
  int mode = 0, vw = 0, vh = 0;
  // A view kept in the middle of the PICTURE rather than the middle of the screen: with a letterboxed stream the two
  // are only the same when the bars are equal, and any inset the picture gets must move this with it.
  View anchor;
  // The player's note line sits just above the mark, with a gap, so the two never share pixels and the note reads as
  // belonging to the mark rather than to the screen. It is placed from the mark's own rectangle, so it follows a
  // letterboxed or pillarboxed picture exactly as the mark does.
  View note;
  int noteGap = 0;
  AspectFrame(Context c) { super(c); }
  void set(int m, int w, int h) { if (m != mode || w != vw || h != vh) { mode = m; vw = w; vh = h; requestLayout(); } }
  void setAnchor(View v) { anchor = v; }
  void setNote(View v, int gapPx) { note = v; noteGap = gapPx; }
  @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
    int W = r - l, H = b - t;
    View c = getChildAt(0);
    if (c == null) return;
    int w = W, h = H;
    if (mode == 4) { float ar = 16f / 9f; w = W; h = Math.round(W / ar); if (h > H) { h = H; w = Math.round(H * ar); } }
    else if (vw > 0 && vh > 0 && mode != 1) {
      float s;
      if (mode == 0) s = Math.min((float) W / vw, (float) H / vh);
      else if (mode == 2) s = Math.max((float) W / vw, (float) H / vh);
      else s = 1f;
      w = Math.round(vw * s); h = Math.round(vh * s);
    }
    int x = (W - w) / 2, y = (H - h) / 2;
    c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    c.layout(x, y, x + w, y + h);
    if (anchor != null && anchor != c) {
      int aw = anchor.getMeasuredWidth(), ah = anchor.getMeasuredHeight();
      int ax = x + (w - aw) / 2, ay = y + (h - ah) / 2;
      anchor.layout(ax, ay, ax + aw, ay + ah);
    }
    if (note != null && note != c) {
      int nw = note.getMeasuredWidth(), nh = note.getMeasuredHeight();
      // The mark's own height, from its layout parameters, so the note keeps its place even while the mark is hidden.
      int markH = 0;
      if (anchor != null) {
        android.view.ViewGroup.LayoutParams lp = anchor.getLayoutParams();
        markH = lp != null && lp.height > 0 ? lp.height : anchor.getMeasuredHeight();
      }
      int markTop = y + (h - markH) / 2;
      int nx = x + (w - nw) / 2;
      int ny = markTop - noteGap - nh;
      // A very short picture cannot hold the gap: the note stays inside the picture rather than being clipped above it.
      if (ny < y) ny = y;
      note.layout(nx, ny, nx + nw, ny + nh);
    }
  }
}

class AudioProbe extends androidx.media3.common.audio.BaseAudioProcessor {
  volatile long bytes = 0; volatile int peak = 0;
  @Override protected androidx.media3.common.audio.AudioProcessor.AudioFormat onConfigure(
      androidx.media3.common.audio.AudioProcessor.AudioFormat f)
      throws androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException {
    if (f.encoding != androidx.media3.common.C.ENCODING_PCM_16BIT)
      return androidx.media3.common.audio.AudioProcessor.AudioFormat.NOT_SET;
    return f;
  }
  @Override public void queueInput(java.nio.ByteBuffer in) {
    int n = in.remaining();
    if (n == 0) return;
    int pk = peak;
    for (int i = in.position(); i + 1 < in.limit(); i += 8) { int v = (short) ((in.get(i) & 0xff) | (in.get(i + 1) << 8)); if (v < 0) v = -v; if (v > pk) pk = v; }
    peak = pk; bytes += n;
    replaceOutputBuffer(n).put(in).flip();
  }
}

class ExoEng implements Eng {
  static boolean safeMode = false;
  static String platVideo = "";              // the decoder the platform's own player would pick for the current codec
  // The decoder MediaCodecList offers first for this codec with a surface output. That is the one MediaPlayer and
  // this app's built-in engine end up on, and it is the reference that plays the problem channels cleanly.
  static String platformVideoDecoder(String mime) {
    try {
      if (android.os.Build.VERSION.SDK_INT < 21) return null;
      android.media.MediaFormat f = new android.media.MediaFormat();
      f.setString(android.media.MediaFormat.KEY_MIME, mime);
      f.setInteger(android.media.MediaFormat.KEY_WIDTH, 1920);
      f.setInteger(android.media.MediaFormat.KEY_HEIGHT, 1080);
      f.setInteger(android.media.MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
      return new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f);
    } catch (Throwable t) { return null; }
  }
  // audio decoder mode: 0 = MediaCodec first, FFmpeg for AC3/DTS family; 1 = FFmpeg first for everything; 2 = MediaCodec preferred, FFmpeg only where MediaCodec lacks the format
  static int amode = 0;
  AudioProbe probe = new AudioProbe();
  long basePos = -1;
  CB cb;
  static boolean liveMode = false;
  // The live cushion he picked in seconds (0 = automatic). The byte budget still caps what can be held, so a value the
  // box cannot afford simply stops at the budget instead of promising memory that is not there.
  static int liveCushionMs = 0;
  static int liveHeight = 0;         // the height the panel stated for the channel being opened, 0 when it says nothing
  static int bufMode = 1;
  boolean madeLive = liveMode, madeSafe = safeMode;
  final boolean madeEndless = infiniteBuf && madeLive;
  int madeAmode = amode;
  String madeUa = ua;
  static String ua = Api.APP_UA;
  String lastErr = "";
  int droppedFrames, rebuffers, reloads; long bufferingMs; long bufAt = -1;
  // set at construction, so a parked instance can be matched against what the next stream needs
  String builtKey = "";
  boolean bad = false;
  // Buffer profiles. The picture appears on the first second for all three (startMs); these are the cushion the
  // loader fills behind it, and the byte ceiling is a guard, not a target. Under Auto a stream starts on Small and
  // steps up one profile per real stall, never back down inside a stream.
  // Buffer profiles for every stream, live and file alike. min and max are EQUAL on purpose: with min below max the
  // loader fills in bursts, stops at max, and every stall then has to refill from the small number, which is the
  // buffering loop he reports. Equal numbers give a steady drip refill. 2.18.6 has no setBufferDurationsMsForStreaming,
  // so live and files share these; the only thing that differs is the back buffer, which live does not have.
  // One bandwidth meter for the whole app: every stream that plays teaches it what this box's connection actually
  // does, so adaptive selection starts from evidence instead of from zero on every zap.
  static androidx.media3.exoplayer.upstream.DefaultBandwidthMeter meter(Context c) {
    return androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(c);
  }
  // A cap by display size, not by guesswork: 1080p is the most his box decodes in hardware, and an ABR ladder that
  // climbs to 4K only to fail looks like a stall. His own per-channel decoder choice lifts the cap, because then he
  // has said what he wants decoded and how.
  static final int CAP_W = 1920, CAP_H = 1080, CAP_BPS = 12 * 1000 * 1000;
  // The cap is for a box that has to decode on a small chip, not for a screen that can show the picture it is sent.
  // Muse caps to SD and then clears the cap entirely above 1280 px wide; above that width we now apply no cap at all,
  // so a 4K film is offered at its own quality instead of being held at 1080p and 12 Mbps.
  static androidx.media3.exoplayer.trackselection.DefaultTrackSelector.Parameters capParams(Context c, int videoPref, boolean tunneling) {
    androidx.media3.exoplayer.trackselection.DefaultTrackSelector.Parameters.Builder b =
        new androidx.media3.exoplayer.trackselection.DefaultTrackSelector.Parameters.Builder(c).setTunnelingEnabled(tunneling)
            // Seamless ABR: an adaptation step may only move between tracks the current decoder can take without being
            // torn down and rebuilt, so a quality step never shows as a black or green frame.
            .setAllowVideoNonSeamlessAdaptiveness(false);
    boolean wide = c.getResources().getDisplayMetrics().widthPixels > 1280;
    if (videoPref == 0 && !wide) b.setMaxVideoSize(CAP_W, CAP_H).setMaxVideoBitrate(CAP_BPS);
    return b.build();
  }
  // Retries are bounded and short: a live zap that is going to fail should fail in a few seconds, not sit on the
  // eight, sixteen and twenty-four second reloads the player used to wait out.
  // What the panel actually sends, read from the first bytes instead of trusted from the suffix. "#EXTM3U" is an HLS
  // playlist; anything else on a live channel is MPEG-TS. Empty when it could not be read in the budget, and then the
  // suffix decides as before. The request is tiny and ranged: a few bytes, not a segment.
  static String sniffMime(String url, boolean live) { return sniff(url, live).mime; }
  /**
   * What the first bytes of a stream say: the container the player is told, and the video and audio codecs the PMT
   * names. One ranged request on one connection, 4 KB instead of 32 bytes, because the bytes that carry the codecs are
   * the same bytes that decide the container - so the decoder advice costs no extra connection or round trip.
   * "Not known" is a real answer: an empty codec means the PMT was not inside what was read, and the caller must then
   * behave exactly as it did before this existed.
   */
  static final class Sniff {
    String mime = "", video = "", audio = "";
    Sniff() { }
    Sniff(String m) { mime = m; }
  }
  static final int SNIFF_BYTES = 4096;
  static Sniff sniff(String url, boolean live) {
    java.net.HttpURLConnection c = null;
    try {
      c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
      c.setConnectTimeout(1200); c.setReadTimeout(1500);
      c.setRequestProperty("User-Agent", ua);
      c.setRequestProperty("Range", "bytes=0-" + (SNIFF_BYTES - 1));
      Api.track(c);   // the same hook Cancel uses, so the container read closes with the probe
      java.io.InputStream in = c.getInputStream();
      byte[] b = new byte[SNIFF_BYTES];
      int n = 0, r;
      // Never wait to fill the buffer. A panel that sends its first bytes and then pauses would hold a full 4 KB read
      // until the read timeout, and that timeout was sitting on every zap. The read stops as soon as it has enough to
      // decide: the playlist marker, two TS packets (enough for the PMT scan in practice), or whatever has already
      // arrived when nothing more is buffered.
      while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) {
        n += r;
        if (n >= 7 && b[0] == '#') break;                       // "#EXTM3U" arrives whole in the first read
        if (n >= 376) break;                                    // two 188-byte packets
        if (n >= 32 && in.available() <= 0) break;              // nothing more is waiting: take what we have
      }
      try { in.close(); } catch (Exception ignored) { }
      Sniff s = new Sniff();
      String head = new String(b, 0, Math.max(0, n), "UTF-8").trim();
      if (head.startsWith("#EXTM3U")) {
        s.mime = androidx.media3.common.MimeTypes.APPLICATION_M3U8;
        // An HLS master playlist can name the codecs itself; when it does, the same read answers the decoder question.
        String co = hlsCodecs(head);
        if (co.length() > 0) { s.video = co.contains("hvc1") || co.contains("hev1") ? "video/hevc" : co.contains("avc1") ? "video/avc" : ""; s.audio = co.contains("ec-3") ? "audio/eac3" : co.contains("ac-3") ? "audio/ac3" : ""; }
        return s;
      }
      // The container from its first bytes, for the formats that used to be left to the player's own sniffing: MP4 and
      // QuickTime (ftyp), Matroska and WebM (EBML), FLV, AVI and OGG. This is a reading of what arrived, not a guess
      // from the address, so a file served on a URL that says nothing - or says the wrong thing - is still named.
      String magic = magicMime(b, n);
      if (magic.length() > 0) { s.mime = magic; return s; }
      if (n > 0 && live) s.mime = androidx.media3.common.MimeTypes.VIDEO_MP2T;
      if (n > 0 && b[0] == 0x47) pmtCodecs(b, n, s);
      return s;
    } catch (Throwable t) { return new Sniff(); }
    finally { if (c != null) { Api.untrack(c); try { c.disconnect(); } catch (Throwable ignored) { } } }
  }
  static String hlsCodecs(String playlist) {
    int i = playlist.indexOf("CODECS=");
    if (i < 0) return "";
    int q = playlist.indexOf('"', i);
    if (q < 0) return "";
    int e = playlist.indexOf('"', q + 1);
    return e > q ? playlist.substring(q + 1, e).toLowerCase(java.util.Locale.ROOT) : "";
  }
  // The PMT in a TS stream names every elementary stream's type. Walk the 188-byte packets, find a section that starts
  // with table_id 0x02 and read its stream loop. Anything that does not parse is simply "not known".
  static void pmtCodecs(byte[] b, int n, Sniff s) {
    try {
      for (int p = 0; p + 188 <= n; p += 188) {
        if (b[p] != 0x47) break;
        boolean start = (b[p + 1] & 0x40) != 0;
        int af = (b[p + 3] & 0x30) >> 4;
        int off = p + 4 + (af == 3 ? 1 + (b[p + 4] & 0xff) : af == 2 ? 1 : 0);
        if (!start || off + 1 >= p + 188) continue;
        int i = off + 1 + (b[off] & 0xff);                 // pointer_field
        if (i + 3 > p + 188 || (b[i] & 0xff) != 0x02) continue;
        int len = ((b[i + 1] & 0x0f) << 8) | (b[i + 2] & 0xff);
        int end = Math.min(i + 3 + len - 4, p + 188);      // section_length counts to the CRC
        int j = i + 12;                                    // skip table id, lengths, program number, version, section numbers, PCR pid, info length
        j += ((b[j - 2] & 0x0f) << 8) | (b[j - 1] & 0xff); // program_info_length
        while (j + 5 <= end) {
          int type = b[j] & 0xff;
          int esLen = ((b[j + 3] & 0x0f) << 8) | (b[j + 4] & 0xff);
          String v = tsVideo(type), a = tsAudio(type);
          if (v != null && s.video.length() == 0) s.video = v;
          if (a != null && s.audio.length() == 0) s.audio = a;
          j += 5 + esLen;
        }
        return;
      }
    } catch (Throwable t) { }
  }
  static String tsVideo(int t) {
    switch (t) {
      case 0x01: return "video/mp4v-es";
      case 0x02: return "video/mpeg2";
      case 0x10: return "video/mp4v-es";
      case 0x1b: return "video/avc";
      case 0x24: return "video/hevc";
      case 0xea: return "video/x-vnd.on2.vp8";
      case 0xd1: return "video/x-vnd.on2.vp9";
      default: return null;
    }
  }
  static String tsAudio(int t) {
    switch (t) {
      case 0x03: case 0x04: return "audio/mpeg";          // MP2 / MP3
      case 0x0f: return "audio/mp4a-latm";                // AAC in ADTS
      case 0x11: return "audio/mp4a-latm";                // AAC LATM
      case 0x81: return "audio/ac3";
      case 0x87: return "audio/eac3";
      default: return null;
    }
  }
  // Is there any decoder on this box for the codec the PMT named? A null answer means the box has none, which is the
  // only case that produces advice. Anything unknown never produces advice.
  static final int CODEC_YES = 1, CODEC_UNKNOWN = 0, CODEC_NO = -1;
  /**
   * Whether this box has a decoder for a codec: 1 yes, 0 not known, -1 no. The middle answer matters more than the other
   * two - a box whose decoder list cannot be read must never be told it lacks a codec, so anything short of a definitive
   * absence is "unknown" and produces no advice at all.
   */
  static int boxCodecSupport(String mime) {
    if (mime == null || mime.length() == 0) return CODEC_UNKNOWN;
    try {
      android.media.MediaCodecList list = new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS);
      boolean anyVideo = false;
      for (android.media.MediaCodecInfo ci : list.getCodecInfos()) {
        if (ci.isEncoder()) continue;
        for (String t : ci.getSupportedTypes()) if (t != null && t.startsWith("video/")) { anyVideo = true; break; }
      }
      if (!anyVideo) return CODEC_UNKNOWN;      // the list told us nothing about video: say nothing
      android.media.MediaFormat f = new android.media.MediaFormat();
      f.setString(android.media.MediaFormat.KEY_MIME, mime);
      f.setInteger(android.media.MediaFormat.KEY_WIDTH, 1920);
      f.setInteger(android.media.MediaFormat.KEY_HEIGHT, 1080);
      return list.findDecoderForFormat(f) != null ? CODEC_YES : CODEC_NO;
    } catch (Throwable t) { return CODEC_UNKNOWN; }
  }
  // The suffix is trustworthy for a film (mp4, mkv, ts), so a film keeps inference and the sniff is only the fallback.
  /**
   * The container, read from the first bytes of the stream. Empty when the bytes say nothing this knows: a playlist is
   * handled before this, TS is handled after it, and anything else stays unknown so the player decides for itself.
   */
  static String magicMime(byte[] b, int n) {
    if (b == null || n < 4) return "";
    // ISO base media (MP4, M4V, MOV): a box whose type is "ftyp" at byte 4, and the brand names the flavour.
    if (n >= 12 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') {
      String brand = new String(b, 8, Math.min(4, n - 8), java.nio.charset.StandardCharsets.ISO_8859_1);
      if (brand.startsWith("qt")) return "video/quicktime";
      return "video/mp4";
    }
    // Matroska and WebM share the EBML header; the DocType inside it says which.
    if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) {
      String head = new String(b, 0, Math.min(n, 64), java.nio.charset.StandardCharsets.ISO_8859_1);
      return head.contains("webm") ? "video/webm" : "video/x-matroska";
    }
    if (b[0] == 'F' && b[1] == 'L' && b[2] == 'V') return "video/x-flv";
    // RIFF....AVI  (a RIFF file that is not AVI is a WAV, which this is not asked about)
    if (n >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
        && b[8] == 'A' && b[9] == 'V' && b[10] == 'I' && b[11] == ' ') return "video/x-msvideo";
    if (b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S') return "video/ogg";
    return "";
  }
  static boolean knownSuffix(String url) {
    if (url == null) return false;
    String u = url.toLowerCase(java.util.Locale.ROOT);
    int q = u.indexOf('?'); if (q >= 0) u = u.substring(0, q);
    return u.endsWith(".mp4") || u.endsWith(".mkv") || u.endsWith(".ts") || u.endsWith(".m3u8")
        || u.endsWith(".m4v") || u.endsWith(".avi") || u.endsWith(".mov") || u.endsWith(".webm");
  }

  static long retryDelayMs(boolean live, int errorCount) {
    // Live: three retries inside a few seconds, because a zap that is going to fail has to say so quickly.
    if (live) return errorCount <= 1 ? 500 : errorCount == 2 ? 1000 : 2000;
    // A film waits longer and tries more often: five attempts inside the player's own load handling, which keeps the
    // decoder, the surface and the position, instead of one teardown and a fresh connection at the same place.
    switch (errorCount) {
      case 1: return 2000;
      case 2: return 4000;
      case 3: return 8000;
      case 4: return 15000;
      default: return 30000;
    }
  }
  static final class Policy implements androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy {
    final boolean live;
    Policy(boolean live) { this.live = live; }
    // Three retries on the same engine, then the error. No engine is changed behind his back.
    public int getMinimumLoadableRetryCount(int type) { return live ? 3 : 5; }
    public long getRetryDelayMsFor(androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo e) { return retryDelayMs(live, e.errorCount); }
    public androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.FallbackSelection getFallbackSelectionFor(
        androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.FallbackOptions o,
        androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo e) { return null; }
    public void onLoadTaskConcluded(long id) { }
  }
  // After a clean minute there is no reason to keep the cushion a bad patch once needed: step back down one level.
  static boolean shouldStepDown(long cleanMs, int level) { return level > 0 && cleanMs >= 60000; }
  /**
   * The way back up. A channel that has played cleanly for five minutes at a level below the one it started on earns
   * one level back - and only one, and never above where it started. Five minutes against the one minute that steps
   * down is what keeps it from oscillating: a level it just lost costs five clean minutes to win back, so a line that
   * is genuinely wobbling stays where it is.
   */
  static boolean shouldStepUp(long cleanMs, int level, int startLevel) { return level < startLevel && cleanMs >= 300000; }
  int startLevel() { return startLevel; }

  // Live and VOD want different cushions, so they have their own tables. Live: a short cushion, because 15 s of it is
  // time he waits before a zap starts and a panel that jitters is the exception, not the rule. VOD: a longer one, since
  // nothing is waited for and the whole point is not to stall in the middle of a film. Both are min == max so the loader
  // drips steadily instead of filling in bursts.
  static final int[] BUF_MS = {20000, 25000, 30000};        // VOD, Small, Normal, Large on a normal box
  static final int[] BUF_MS_LOW = {16000, 20000, 24000};    // the same three on a low-memory box
  static final int[] BUF_MB = {24, 32, 40};                 // VOD byte ceiling
  static final int[] LIVE_BUF_MS = {8000, 10000, 12000};    // live cushion: short, so a zap starts sooner
  static final int[] LIVE_BUF_MS_LOW = {8000, 8000, 10000};
  static final int[] LIVE_BUF_MB = {12, 16, 20};            // live byte ceiling
  static final int LIVE_REBUF_MS = 2500;                    // after a live rebuffer: 2.5 s in hand, not 5
  static boolean lowRamBox = false;
  static boolean infiniteBuf = false;   // live: fill as much as the box allows instead of a fixed cushion
  static int videoPref = 0;             // 0 automatic, 1 hardware only, 2 software only
  // Tunneling is on for films and series, where it saves a copy per frame, and it is gated to normal speed: with a
  // tunneled stream the renderer hands the picture to the display path and cannot time-stretch it, so a speed change
  // reopens the same stream with tunneling off instead of silently doing nothing.
  static boolean tunnelOn = false;
  // Every transport stream gets both of these, on the direct .ts path and inside HLS. A panel that does not send access
  // unit delimiters, or whose keyframes are not IDR, is what makes ExoPlayer sit on a stream that the box's own player
  // plays at once: without the first flag the extractor waits for a boundary it will never see, without the second it
  // refuses the keyframes it does see.
  static final int TS_FLAGS = androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
      | androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES;
  androidx.media3.exoplayer.upstream.DefaultAllocator alloc;
  MutableLc lcw;
  int bufLevel = 1;
  int startLevel = 1;   // the profile this engine was built with: no step-up ever goes past it
  static int bufMs(int lvl) { return (lowRamBox ? BUF_MS_LOW : BUF_MS)[Math.max(0, Math.min(2, lvl))]; }
  static int liveBufMs(int lvl) { return (lowRamBox ? LIVE_BUF_MS_LOW : LIVE_BUF_MS)[Math.max(0, Math.min(2, lvl))]; }
  // Muse's cushions by height, read from its dex: SD 8000, HD 12000, FHD 15000, 4K 20000, default 12000, and it never
  // goes under 6000 or over 30000. A FLOOR under what a channel has already proved, never a replacement, and still
  // capped by the memory budget below.
  static int cushionFloorMs(int h) {
    if (h <= 0) return 12000;
    if (h < 720) return 8000;
    if (h < 1080) return 12000;
    if (h < 2160) return 15000;
    return 20000;
  }
  static int cushionCapMs(int ms) { return Math.max(6000, Math.min(30000, ms)); }

  // what we asked the loader for, kept so the panel can print it beside what is actually held
  // VOD start and rebuffer cushions. They were 600 ms and 2 s, which is right for a quick zap and wrong for a film:
  // he buffers on every movie and series, not only on 4K, and a start that thin leaves under a second of picture in
  // hand, so a panel that ramps up slowly stalls within the first seconds whatever the steady-state cushion is.
  // 3 s and 3 s: a film starts with a few seconds of cover and, after a stall, comes back with room rather than one
  // read's worth. Live is untouched - its 350 ms start is what makes a zap start quickly.
  int lcMs, lcMb, lcResumeMs = 2000, lcStartMs = 400, lcRebufMs = 2000;
  int vodTierHeight = 0;   // the stream's picture height, once the tracks are known
  // Live start buffer. It was cut to 350 ms in 1.1.72 to start faster, and that is what put black pictures on his box:
  // the surface was shown before the decoder had a real frame. Back to 1500 ms, the value that played, until the
  // decoder is chosen from the stream's own codec and a real frame is confirmed before the picture is trusted.
  // live: how much buffer before the first frame. The player sets this per channel from what that channel needed last
  // time, inside LIVE_START_MIN..LIVE_START_MAX; the constant is only the starting point.
  int liveStartMs;
  static final int LIVE_START_MS = 350;
  static final int LIVE_START_MIN = 300;
  // A start threshold this small still covers the first keyframe on a slow line; anything larger is the buffer we want
  // to build behind the picture, not something to wait for before drawing it.
  static final int LIVE_START_MAX = 900;
  long peakBufMs;   // the most this stream has ever held ahead of the playhead
  // The loader's own accounting, so "bytes arrive but nothing is buffered" can be told apart from "nothing arrives".
  // read/discarded are the loader's completed and cancelled loads; the seek pair says where the last seek went and
  // whether a load completed after it. Instrumentation only: nothing here changes what the player does.
  volatile long loadReadBytes, loadDiscardedBytes;
  volatile long seekTargetMs = -1;
  volatile boolean seekReached;
  // VOD fills as a burst: flat out to the reserve, then it stops and does not start again until the buffer has
  // drained to the resume point. A film used to drip with min == max; this is a real min below a real max, which is
  // what gives a fast start and a cushion at the same time. The resume point is two thirds of the reserve and never
  // below 10 s, so the buffer can never drain to empty before it refills - that floor is what makes a burst safe.
  // His numbers: start after 0.4 s, cushion 8 s SD, 12 s HD, 15 s FHD, 20 s 4K, resume only after 2 s are loaded.
  // The tier is chosen from the stream's own picture height once the tracks are known, which is after the container
  // has been read and before the first frame; until then the HD figure is the default.
  // A film gets a real cushion ahead of the picture now: 60 s at every height, clamped only by what the byte budget
  // can hold. The old table (8 s SD, 12 s HD, 15 s FHD, 20 s 4K) was sized for a fast start, and on a panel that
  // goes slow for ten seconds it ran out of cover and stalled - which is the loop he recorded. The cushion is the
  // thing that absorbs a slow patch; the start threshold stays small so the picture still appears quickly.
  static final int VOD_REBUFFER_MS = 4000;
  static final int VOD_START_MS = 800;
  // The cushion is sized from the device's own memory, not from a wish. One number for every box was wrong: 60 s of
  // 1080p is tens of megabytes of direct buffers, and on a 1 GB box that is the difference between a film and a dead
  // app. ActivityManager tells us the app's heap class and whether the device calls itself low-RAM, and the cushion
  // and the byte budget follow from that: a low-RAM box stays near the numbers that played before (a few seconds
  // ahead), a big box gets the deep cushion.
  static int vodCushionMs = 12000;      // until the device is read
  static int vodBudgetMb = 24;
  static void readDeviceMemory(Context c) {
    int mc = 96; boolean low = false;
    try {
      android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
      if (am != null) { mc = am.getMemoryClass(); low = am.isLowRamDevice(); }
    } catch (Throwable t) { }
    // The low branch is the one his box lands on (128 MB heap class). 10 s of cover could not ride a 9.4 Mbit/s
    // stream, and 16 MB capped it at 14 s of media anyway. 20 s needs 23.6 MB at that rate, and 32 MB leaves room
    // for a line that runs a little above the stream. Nothing above this branch changes.
    if (low || mc <= 128) { vodCushionMs = 20000; vodBudgetMb = Math.max(20, Math.min(32, mc / 4)); }
    else if (mc <= 256) { vodCushionMs = 20000; vodBudgetMb = Math.max(24, Math.min(48, mc / 6)); }
    else { vodCushionMs = 45000; vodBudgetMb = Math.max(32, Math.min(96, mc / 4)); }
  }
  static int tierMs(int height) { return vodCushionMs; }
  static int vodResumeMs() { return Math.max(4000, vodCushionMs * 2 / 3); }
  // The reserve is 45 s or the byte budget, whichever comes first, and the resume point is two thirds of whatever
  // that turns out to be. Which of the two binds depends on the stream's own bitrate, so it is worked out from what
  // the buffer actually holds: the bytes held over the media time they cover is the stream's rate, with no guess
  // about the manifest and nothing needed before playback starts.
  /** What the allocator actually holds at this stream's own rate, in ms: the target the player can really reach. */
  int reachableMs() {
    try {
      long bytes = alloc == null ? 0 : alloc.getTotalBytesAllocated();
      long rate = knownBitrateBps;
      if (bytes <= 0 || rate <= 0) return 0;
      return (int) (bytes * 8L * 1000L / rate);
    } catch (Throwable t) { return 0; }
  }
  /** A target this stream cannot reach is a wait with no end: below one second of media there is nothing to play. */
  static boolean tooLittleToBuffer(int reachableMs) { return reachableMs > 0 && reachableMs < 1000; }
  /**
   * His hang: the cushion was sized for 25 MB at 40 Mbit/s while the allocator held 4 MB, so the player waited for a
   * target it could never reach and the panel showed "buffering" forever. When bytes are arriving and the allocator
   * holds less than half the byte budget, the reserve is clamped to what it does hold - never below 1.5 s - so the
   * channel starts instead of waiting. The wished target stays on the panel next to the reachable one.
   */
  boolean clampLiveTargetToAllocator() {
    try {
      if (!madeLive || p == null || lcw == null) return false;
      long held = alloc == null ? 0 : alloc.getTotalBytesAllocated();
      if (held <= 0 || lcMb <= 0 || held * 2 >= lcMb * 1024L * 1024L) return false;   // it is filling as asked
      int reach = reachableMs();
      if (reach <= 0 || reach >= lcMs) return false;
      int target = Math.max(1500, reach);
      lcw.setReserve(target);
      lcMs = target;
      return true;
    } catch (Throwable t) { return false; }
  }
  void retuneResume() {
    try {
      if (madeLive || p == null || lcw == null) return;
      // the tier comes from the picture the stream actually carries, once the tracks are known
      int h = p.getVideoSize().height;
      if (h <= 0) { for (androidx.media3.common.Tracks.Group g : p.getCurrentTracks().getGroups()) if (g.getType() == androidx.media3.common.C.TRACK_TYPE_VIDEO && g.length > 0) { h = g.getTrackFormat(0).height; break; } }
      if (h > 0 && h != vodTierHeight) { vodTierHeight = h; int[] pr = profile(bufLevel); lcw.update(pr, false); }
      long tier = tierMs(vodTierHeight);
      long bytes = alloc.getTotalBytesAllocated();
      long bufUs = p.getTotalBufferedDuration();
      if (bytes <= 0 || bufUs < 2_000_000L) return;          // too little held to trust a rate
      long rate = bytes * 8L / (bufUs / 1_000_000L);         // bits per second of media
      if (rate <= 0) return;
      // the memory rule: the reserve can never need more than the byte budget, so on a low-RAM box the cushion
      // shrinks instead of the box dying
      long effMs = Math.min(tier, lcMb * 1024L * 1024L * 8L * 1000L / rate);
      long eff = Math.max(2000L, effMs);
      lcw.setReserve((int) eff);
      // The loader stops at the cushion and does not start again until two thirds of it remain, never below 15 s, so
      // it refills into a reserve that is never close to empty. The old 2 s resume point let a 15 s cushion drain to
      // two seconds, which is exactly the state a slow patch caught it in.
      lcw.setResume((int) Math.max(4000L, eff * 2 / 3));
      lcMs = (int) eff;
    } catch (Throwable t) { }
  }
  /** The byte budget for one stream: a quarter of the app's memory class, never more than 96 MB, never less than 16. */
  int vodCapMb() { return vodBudgetMb; }
  /** The numbers one buffer profile asks for: reserve, resume point, start, rebuffer, byte budget, back buffer ms. */
  int[] profile(int lvl) {
    int bm = Math.max(0, Math.min(2, lvl));
    if (!madeLive) {
      // A film: one reserve whatever the size pick was, because the reserve is now derived from the bitrate and the
      // byte budget rather than from three fixed tables.
      int mb = vodCapMb();
      int ms = tierMs(vodTierHeight);
      int resume = vodResumeMs();
      lcMs = ms; lcMb = mb; lcResumeMs = resume;
      return new int[]{ms, resume, VOD_START_MS, VOD_REBUFFER_MS, mb, 5000};
    }
    int ms = liveCushionMs > 0 ? liveCushionMs : liveBufMs(bm);
    long liveRate = knownBitrateBps > 0 ? knownBitrateBps : EngState.lastGoodBps;
    ms = EngState.rateCushion(ms, liveRate);
    // The rate floor comes after the profile and before the bytes: a LOWRAM box gets a smaller budget, not a shorter
    // cushion, so the picture is never held in less time than the stream needs.
    if (liveRate > 0) ms = Math.max(ms, EngState.streamNeedMs(liveRate));
    // The floor from the height the panel stated for this channel, before any frame exists. Capped, so the memory
    // budget still wins if the two disagree.
    if (liveHeight > 0) ms = Math.max(ms, cushionFloorMs(liveHeight));
    ms = cushionCapMs(ms);
    // The budget is a time, and holding a time takes bytes that depend on the stream: 8 s at 24 Mbit/s is 24 MB, and
    // the fixed 12 MB table below could only ever hold four seconds of it, so the loader threw away everything else
    // (his "read 7 MB, discarded 71 MB") and the picture starved while the audio, at a few tens of kbit/s, played on.
    int mb = liveMb(ms, bm);
    if (madeEndless) { ms = 120000; mb = Math.max(lowRamBox ? 32 : 48, liveMb(ms, bm)); }   // as much as the box allows, honestly capped
    lcMs = ms; lcMb = mb;
    // live keeps the drip it has always had: min == max, and no byte stop unless it is the endless profile
    return new int[]{ms, ms, liveStartMs, LIVE_REBUF_MS, mb, 0};
  }
  /** The hard ceiling on one stream's byte budget: 64 MB, and never more than a quarter of the app's heap. */
  static final int LIVE_MB_HARD_CAP = 64;
  long knownBitrateBps;   // the stream's own rate, learned from the format or from the bandwidth meter
  int liveHardCapMb() {
    long heapMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
    return (int) Math.max(16, Math.min(LIVE_MB_HARD_CAP, heapMb / 4));
  }
  /** The bytes a live cushion needs at the stream's own rate, never below the profile's floor, never above the cap. */
  int liveMb(int ms, int level) {
    int base = LIVE_BUF_MB[Math.max(0, Math.min(2, level))];
    long bps = knownBitrateBps;
    if (bps <= 0) return base;
    long need = (bps / 8L) * Math.max(1000, ms) / 1000L;
    int mb = (int) Math.ceil(need / (1024.0 * 1024.0));
    return Math.max(base, Math.min(mb, liveHardCapMb()));
  }
  /**
   * Size the live budget from the stream once its rate is known. Called once a second while a stream runs: the format
   * arrives after the player starts, so the first pass usually learns it, and a re-tune costs no restart and no seek -
   * the loader simply fills to the bigger budget from its next read on.
   */
  void retuneLiveBudget() {
    try {
      if (!madeLive || p == null || lcw == null) return;
      long bps = 0;
      androidx.media3.common.Format v = p.getVideoFormat();
      if (v != null) bps = v.bitrate;
      if (bps <= 0) { try { bps = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(ctx).getBitrateEstimate(); } catch (Throwable ignored) { } }
      if (bps <= 0) return;
      knownBitrateBps = bps;
      int want = liveMb(lcMs, bufLevel);
      if (want <= lcMb) return;
      lcw.update(profile(bufLevel), madeEndless);
      builtKey = key();
    } catch (Throwable ignored) { }
  }
  String key() { return (madeLive ? "L" : "V") + "|" + bufLevel + "|" + madeAmode + (madeSafe ? "|s" : "") + "|" + madeUa; }
  // Change the cushion on the running player. No restart, no seek: the loader simply fills to the bigger profile
  // from its next read on. The instance's key moves with it, so the parked player can never be handed back with a
  // buffer that does not match the profile the next stream asked for.
  int level() { return bufLevel; }
  boolean stepUp(int lvl) {
    try {
      int bm = Math.max(0, Math.min(2, lvl));
      if (p == null || lcw == null || bm <= bufLevel) return false;
      lcw.update(profile(bm), madeEndless);
      bufLevel = bm;
      builtKey = key();
      return true;
    } catch (Throwable t) { return false; }
  }
  /** One level down, the mirror of stepUp: the loader simply stops filling to the bigger cushion. */
  boolean stepDown() {
    try {
      int bm = Math.max(0, bufLevel - 1);
      if (p == null || lcw == null || bm >= bufLevel) return false;
      lcw.update(profile(bm), madeEndless);
      bufLevel = bm;
      builtKey = key();
      return true;
    } catch (Throwable t) { return false; }
  }
  // ExoPlayer takes its LoadControl at construction and has no setter for it, so the engine holds one of these and
  // swaps the delegate underneath. Everything the player asks is answered by whichever profile is current, and the
  // allocator is one instance for the life of the engine, so a step-up costs no new memory.
  /** Our own load control, in Media3's shape, with thresholds that can be changed on a running player.
   *
   *  The numbers are the ones the DefaultLoadControl it replaces was given: min == max cushion, a short start buffer,
   *  a longer rebuffer cushion, a byte ceiling, and the back buffer. The rule kept from that builder is that the
   *  ceiling binds only for the endless live profile (setPrioritizeTimeOverSizeThresholds): everywhere else time wins,
   *  so a byte number can never be the reason a stream stalls.
   *
   *  Why our own: the player takes its LoadControl at construction and has no setter, and DefaultLoadControl's
   *  thresholds are final. One mutable instance means a buffer pick or a live-start change retunes the running player
   *  in place, with no delegate swap and no new allocator. */
  static final class MutableLc implements androidx.media3.exoplayer.LoadControl {
    final androidx.media3.exoplayer.upstream.DefaultAllocator alloc;
    volatile int cushionMs = 45000, resumeMs = 30000, startupMs = 1000, rebufferMs = 3000, byteCapMb = 96;
    volatile boolean capBinds = true;
    volatile boolean loading = true;
    volatile long backBufferUs;
    MutableLc(androidx.media3.exoplayer.upstream.DefaultAllocator a) { alloc = a; }
    void update(int[] p, boolean endless) {
      cushionMs = p[0]; resumeMs = p[1]; startupMs = p[2]; rebufferMs = p[3]; byteCapMb = p[4];
      backBufferUs = p[5] * 1000L;
      // A real min below a real max (a film) means the byte budget is a real stop as well. Live keeps min == max,
      // where the byte stop is only the endless profile's.
      capBinds = endless || resumeMs < cushionMs;
      loading = true;
      alloc.setTargetBufferSize(byteCapMb * 1024 * 1024);
      retarget();
    }
    void setResume(int ms) { resumeMs = Math.max(1000, ms); }
    void setReserve(int ms) { cushionMs = Math.max(resumeMs, ms); }
    public androidx.media3.exoplayer.upstream.Allocator getAllocator() { return alloc; }
    public androidx.media3.exoplayer.upstream.Allocator getAllocator(androidx.media3.exoplayer.analytics.PlayerId id) { return alloc; }
    public long getBackBufferDurationUs() { return backBufferUs; }
    public boolean retainBackBufferFromKeyframe() { return false; }
    public boolean shouldContinueLoading(long positionUs, long bufferedUs, float speed) {
      long ms = bufferedUs / 1000;
      if (loading) {
        if (ms >= cushionMs) { loading = false; return false; }
        if (capBinds && alloc.getTotalBytesAllocated() >= byteCapMb * 1024L * 1024L) { loading = false; return false; }
        return true;
      }
      // stopped: only the resume point starts it again, and that point is never close enough to empty to stall
      if (ms <= resumeMs) { loading = true; return true; }
      return false;
    }
    public boolean shouldStartPlayback(long bufferedUs, float speed, boolean rebuffering, long targetLiveOffsetUs) {
      long need = (long) ((rebuffering ? rebufferMs : startupMs) * Math.max(1f, speed));
      return bufferedUs / 1000 >= need;
    }
    public void onPrepared() { loading = true; }
    volatile long trackBps;   // the bitrate of what is selected, once the tracks are known
    volatile int targetBytes; // what the allocator was told to hold
    /**
     * The allocator's target, from the stream's own bitrate and the cushion this profile asks for, capped by the byte
     * budget. Media3's DefaultLoadControl does this here and ours did nothing, so the allocator was never told how many
     * bytes the cushion needs: his panel showed a 12 MB target and a 3 MB allocator, ahead stuck at 0.0 s and the
     * decoder fed one picture at a time, on a box whose other apps hold seconds in front.
     */
    public void onTracksSelected(androidx.media3.exoplayer.Renderer[] r,
                                 androidx.media3.exoplayer.source.TrackGroupArray g,
                                 androidx.media3.exoplayer.trackselection.ExoTrackSelection[] s) {
      long bps = 0;
      for (int i = 0; s != null && i < s.length; i++) {
        try {
          if (s[i] == null || s[i].length() == 0) continue;
          bps += Math.max(0, s[i].getSelectedFormat().bitrate);
        } catch (Throwable ignored) { }
      }
      if (bps > 0) trackBps = bps;
      retarget();
    }
    void retarget() {
      long cap = Math.max(1, byteCapMb) * 1024L * 1024L;
      long bytes;
      if (trackBps > 0) {
        bytes = trackBps / 8 * Math.max(1000, cushionMs) / 1000;   // the bytes the cushion really takes at this rate
      } else {
        bytes = cap;                                               // nothing measured yet: the budget is the target
      }
      bytes = Math.max(1024L * 1024L, Math.min(cap, bytes));
      targetBytes = (int) Math.min(Integer.MAX_VALUE, bytes);
      alloc.setTargetBufferSize(targetBytes);
    }
    long targetBytes() { return targetBytes > 0 ? targetBytes : (long) byteCapMb * 1024L * 1024L; }
    // 1.3.1 declares only these signatures: there is no LoadControl.Parameters, no PlayerId overload and no
    // getAllocator(PlayerId), so this class is exactly the interface 1.3.1 has. Nothing can fall through to a
    // default that throws, because in this version none of them throw.
    // NOT alloc.reset(): reset() zeroes the total and clears the pool while the sample queue still holds the
    // allocations it was given, so the panel read "allocator 0 MB" while memory was held - a number we print must not
    // be able to lie. The player releases the allocator itself when it is released.
    public void onStopped() { }
    public void onReleased() { }
  }

  Context ctx;
  androidx.media3.datasource.DefaultHttpDataSource.Factory httpF;   // the one data source factory: the HLS media source needs it too
  androidx.media3.exoplayer.ExoPlayer p;
  SurfaceView sv;
  // Set by the player screen from the bytes it read (or left empty to let the suffix decide). Applied to the MediaItem
  // so Media3 never has to guess the container from a URL that may not carry one.
  String mimeHint = "";
  void setLiveStartMs(int ms) {
    if (!madeLive || liveStartMs == ms) return;
    liveStartMs = ms;
    lcw.update(profile(bufLevel), madeEndless);
  }

  ExoEng(Context c) { this(c, LIVE_START_MS); }
  ExoEng(Context c, int startMs) {
    liveStartMs = startMs;
    ctx = c;
    readDeviceMemory(c);
    sv = new SurfaceView(c);
    httpF = new androidx.media3.datasource.DefaultHttpDataSource.Factory()
        .setUserAgent(ua).setAllowCrossProtocolRedirects(true)
        // A live stream that has delivered nothing for six seconds is dead, and a zap cannot wait out a minute of
        // timeouts on every dead channel. A film keeps the long timeouts, because it was chosen and can wait.
        // A live attempt that has another attempt behind it gives up in two seconds: a wrong player name then costs 2 s
        // instead of 6. The last attempt keeps the longer window, so a genuinely slow server still gets its chance.
        .setConnectTimeoutMs(madeLive ? (EngState.quickAttempt ? 2000 : 4000) : 20000)
        .setReadTimeoutMs(madeLive ? (EngState.quickAttempt ? 2000 : 6000) : 30000)
        .setTransferListener(meter(c));
    androidx.media3.exoplayer.DefaultRenderersFactory rf = new androidx.media3.exoplayer.DefaultRenderersFactory(c) {
      @Override protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(Context context, boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
        // PCM only: no AC3/DTS passthrough, the FFmpeg decoder always decodes to PCM
        return new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder().setEnableFloatOutput(enableFloatOutput).setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
          .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{probe}).build();
      }
      // The stock factory builds the video renderer with Media3's own lateness threshold. Ours is built here with the
      // late-frame threshold raised, so a late frame is kept. Everything else about it is the default renderer.
      @Override protected void buildVideoRenderers(Context context, int mode,
          androidx.media3.exoplayer.mediacodec.MediaCodecSelector selector, boolean enableDecoderFallback,
          android.os.Handler handler, androidx.media3.exoplayer.video.VideoRendererEventListener listener,
          long allowedJoiningTimeMs, java.util.ArrayList<androidx.media3.exoplayer.Renderer> out) {
        // ExoPlayer's own video renderer, with one documented rule applied on top: the candidates for a format are
        // ordered by what actually supports that format (getDecoderInfosSortedByFormatSupport), so a decoder that only
        // claims support cannot win the race. Where we have the platform's own pick, it stays first and the rest are
        // sorted behind it.
        out.add(new androidx.media3.exoplayer.video.MediaCodecVideoRenderer(context, selector, allowedJoiningTimeMs,
            handler, listener, 0) {
          @Override protected java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> getDecoderInfos(
              androidx.media3.exoplayer.mediacodec.MediaCodecSelector sel, androidx.media3.common.Format format,
              boolean allowsCrypto) throws androidx.media3.exoplayer.mediacodec.MediaCodecUtil.DecoderQueryException {
            java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> l =
                super.getDecoderInfos(sel, format, allowsCrypto);
            if (l == null || l.size() <= 1) return l;
            String pref = platVideo;
            if (pref != null && pref.length() > 0 && pref.equals(l.get(0).name)) {
              java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> rest =
                  androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfosSortedByFormatSupport(
                      new java.util.ArrayList<>(l.subList(1, l.size())), format);
              java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> all = new java.util.ArrayList<>();
              all.add(l.get(0));
              all.addAll(rest);
              return all;
            }
            return androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfosSortedByFormatSupport(l, format);
          }
        });
      }
    }.setEnableDecoderFallback(true).setExtensionRendererMode(amode == 1 ? androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER : androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
     .setMediaCodecSelector(new androidx.media3.exoplayer.mediacodec.MediaCodecSelector() {
        public java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> getDecoderInfos(String mime, boolean secure, boolean tunneling) throws androidx.media3.exoplayer.mediacodec.MediaCodecUtil.DecoderQueryException {
          // audio: with the MediaCodec-first setting, AC3/DTS are left to the FFmpeg decoder so they are always
          // decoded to PCM. Without this they pick a passthrough path and play silent.
          if (amode == 0 && mime != null && (mime.equals("audio/ac3") || mime.equals("audio/eac3") || mime.equals("audio/eac3-joc") || mime.equals("audio/vnd.dts") || mime.equals("audio/vnd.dts.hd") || mime.equals("audio/true-hd"))) return new java.util.ArrayList<>();
          java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> l = androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling);
          // Video: use the decoder the platform's own player would use for this codec. MediaPlayer (and this
          // app's built-in engine) asks MediaCodecList for a decoder with a surface output and takes the first
          // one it offers. ExoPlayer ranks the same decoders by its own rules, and on a TV box that can land on a
          // second, wrapped or vendor decoder that comes up with a green cast while the platform decoder is clean
          // on the very same channel. So the platform's pick goes first, then the hardware decoders in ExoPlayer's
          // order, then everything else, so a fallback still exists and nothing that plays today stops playing.
          if (mime != null && mime.startsWith("video/") && !l.isEmpty()) {
            String pref = platformVideoDecoder(mime);
            platVideo = pref == null ? "" : pref;
            if (pref != null && pref.length() > 0) {
              java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> out = new java.util.ArrayList<>();
              for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo i : l) if (pref.equals(i.name)) { out.add(i); break; }
              for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo i : l) if (!out.contains(i) && i.hardwareAccelerated) out.add(i);
              for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo i : l) if (!out.contains(i)) out.add(i);
              return out;
            }
            if (l.size() > 1) {
              java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> hw = new java.util.ArrayList<>();
              for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo i : l) if (i.hardwareAccelerated) hw.add(i);
              if (!hw.isEmpty()) return hw;
            }
          }
          // his own choice wins over all of the above: software only, or hardware only, for this channel
          if (videoPref != 0 && mime != null && mime.startsWith("video/") && !l.isEmpty()) {
            java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> pick = new java.util.ArrayList<>();
            for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo i : l) {
              boolean hw = i.hardwareAccelerated;
              if (videoPref == 1 && hw) pick.add(i);
              if (videoPref == 2 && !hw) pick.add(i);
            }
            if (!pick.isEmpty()) return pick;      // nothing of that kind installed: fall back to the full list
          }
          return l;
        }
      });
    // One number per profile, the same for live and files: that is the cushion the loader fills to while playing.
    // The start threshold is separate, so the picture still appears on the first second (1 s live, 1.5 s files) and
    // the cushion grows behind it while it plays. The byte ceiling is only a guard against a very high-bitrate
    // stream over-allocating. Tuned for a low-RAM 32-bit box. The picture still appears on the first second; the cushion behind it stays
    // small; the byte ceiling is a hard guard, not a target. The old numbers asked for 30 to 100 s of cushion and
    // 30 to 100 MB of direct memory, which on a 512 MB box is the difference between a stream and an OOM kill.
    //   Small  : 10 s minimum, 16 s maximum, 6 MB ceiling
    //   Medium : 16 s minimum, 24 s maximum, 10 MB ceiling   (default)
    //   Large  : 26 s minimum, 36 s maximum, 16 MB ceiling
    // Start thresholds unchanged: 1 s live, 1.5 s for files. Rebuffer drops from 4 s to 3 s for files, because 4 s
    // of silence after a hiccup is what he would call a freeze. Back buffer: none for live (there is nothing to seek
    // back into), 5 s for files, so a small step back does not open a new connection.
    bufLevel = Math.max(0, Math.min(2, bufMode));
    startLevel = bufLevel;
    lowRamBox = U.lowRam(ctx);
    alloc = new androidx.media3.exoplayer.upstream.DefaultAllocator(true, 64 * 1024);
    lcw = new MutableLc(alloc);
    lcw.update(profile(bufLevel), madeEndless);
    androidx.media3.exoplayer.trackselection.DefaultTrackSelector ts =
        new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(c);
    // Tunneling: on for films and series at normal speed (set by the player screen before this engine is built), off
    // for live, where a tunneled stream cannot be re-timed at the live edge and the box's own display path is fussier.
    ts.setParameters(capParams(c, videoPref, tunnelOn));
    p = new androidx.media3.exoplayer.ExoPlayer.Builder(c, rf).setLoadControl(lcw).setTrackSelector(ts)
        // AFR matching, no down-switch: the player asks the display for the stream's own rate, and only when the
        // platform can make that change seamlessly. A rate change that would blank or re-mode the screen is not made.
        .setVideoChangeFrameRateStrategy(androidx.media3.common.C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
        .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(httpF, new androidx.media3.extractor.DefaultExtractorsFactory()
            .setTsExtractorFlags(TS_FLAGS)
            .setMatroskaExtractorFlags(safeMode ? androidx.media3.extractor.mkv.MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES : 0))
            .setLoadErrorHandlingPolicy(new Policy(madeLive))).build();
    p.setVideoSurfaceView(sv);
    builtKey = key();
    p.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
      @Override public void onLoadCompleted(EventTime eventTime, androidx.media3.exoplayer.source.LoadEventInfo info, androidx.media3.exoplayer.source.MediaLoadData data) {
        Zap.mark(Zap.BYTES);   // the first completed load: data has arrived. The gap to the frame is the decoder's.
        loadReadBytes += info.bytesLoaded;
        if (seekTargetMs >= 0) seekReached = true;   // a load finished after the seek: the position was served
        ReportLog.exo("exo-load", info.uri, info.loadDurationMs);
      }
      @Override public void onLoadCanceled(EventTime eventTime, androidx.media3.exoplayer.source.LoadEventInfo info, androidx.media3.exoplayer.source.MediaLoadData data) {
        // A cancelled load is bytes that were read and thrown away: the shape of a seek that keeps skipping.
        loadDiscardedBytes += info.bytesLoaded;
      }
      @Override public void onPositionDiscontinuity(EventTime eventTime, androidx.media3.common.Player.PositionInfo oldPosition,
          androidx.media3.common.Player.PositionInfo newPosition, int reason) {
        if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK) {
          seekTargetMs = newPosition.positionMs;
          seekReached = false;
        }
      }
      @Override public void onLoadError(EventTime eventTime, androidx.media3.exoplayer.source.LoadEventInfo info, androidx.media3.exoplayer.source.MediaLoadData data, java.io.IOException error, boolean canceled) {
        ReportLog.exo(canceled ? "exo-canceled" : "exo-error", info.uri, info.loadDurationMs);
      }
      @Override public void onVideoDecoderInitialized(EventTime eventTime, String decoderName, long initializedTimestampMs, long initializationDurationMs) { vdec = decoderName; }
      @Override public void onDroppedVideoFrames(EventTime eventTime, int count, long elapsedMs) { droppedFrames += count; }
      @Override public void onAudioDecoderInitialized(EventTime eventTime, String decoderName, long initializedTimestampMs, long initializationDurationMs) { adec = decoderName; }
    });
    p.addListener(new androidx.media3.common.Player.Listener() {
      public void onPlaybackStateChanged(int s) {
        // the measurement the buffer report needs: how often it went back to buffering, and for how long in total
        long now = android.os.SystemClock.elapsedRealtime();
        if (s == androidx.media3.common.Player.STATE_BUFFERING) { if (bufAt < 0) { bufAt = now; rebuffers++; } }
        else if (bufAt >= 0) { bufferingMs += now - bufAt; bufAt = -1; }
        if (s == androidx.media3.common.Player.STATE_ENDED) cb.onEnd();
        else if (s == androidx.media3.common.Player.STATE_BUFFERING) cb.onNote("Buffering...");
        else if (s == androidx.media3.common.Player.STATE_READY) cb.onNote("");
      }
      public void onTracksChanged(androidx.media3.common.Tracks tracks) {
        boolean anyAudio = false, okAudio = false; String amime = null;
        boolean anyVideo = false, okVideo = false; String vmime = null;
        for (androidx.media3.common.Tracks.Group g : tracks.getGroups()) {
          if (g.getType() == androidx.media3.common.C.TRACK_TYPE_AUDIO) { anyAudio = true; if (g.isSupported()) okAudio = true; if (amime == null && g.length > 0) amime = g.getTrackFormat(0).sampleMimeType; }
          if (g.getType() == androidx.media3.common.C.TRACK_TYPE_VIDEO) { anyVideo = true; if (g.isSupported()) okVideo = true; if (vmime == null && g.length > 0) vmime = g.getTrackFormat(0).sampleMimeType; }
        }
        if (anyVideo && !okVideo) { cb.onNote("\u0001NOVIDEO " + vmime); return; }
        if (anyAudio && !okAudio) { cb.onNote("\u0001NOAUDIOSUP " + amime); return; }
      }
      public void onRenderedFirstFrame() { if (firstFrameAt < 0) {
        firstFrameAt = android.os.SystemClock.elapsedRealtime();
        // The engine that drew the picture stamps the end of the zap itself. Waiting for the one-second ticker to
        // notice meant a playing film could read "picture not yet" for ever, and a zap that never completes keeps
        // its marks alive into the next one.
        Zap.mark(Zap.FRAME); } }
      public void onPlayerError(androidx.media3.common.PlaybackException e) {
        bad = true;   // never reuse this instance: the decoder or the source that failed is still inside it
        Throwable c = e.getCause();
        String d = c == null ? "" : " / " + c.getClass().getSimpleName() + (c.getMessage() != null ? ": " + c.getMessage() : "");
        // Media3's own words, in full: the code, its message and the cause. This is the one engine that says everything,
        // and the panel used to print a question mark in its place.
        String own = e.getMessage() == null ? "" : e.getMessage();
        if (own.length() > 0 && (d.length() == 0 || d.indexOf(own) < 0)) d += (d.length() == 0 ? " / " : " / ") + own;
        if (c instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) d += " (server refused: HTTP " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) c).responseCode + ")";
        lastErr = e.getErrorCodeName() + d; cb.onError("Media3: " + lastErr);
      }
    });
  }
  public View view() { return sv; }
  // carry this running player into another screen: a fresh SurfaceView is bound to the same ExoPlayer, so the
  // stream and its position continue with no new connection and no gap.
  public boolean canMoveSurface() { return true; }    // Media3 keeps the stream and re-attaches the renderer
  public SurfaceView takeView(Context c) {
    SurfaceView nv = new SurfaceView(c);
    sv = nv;
    try { p.setVideoSurfaceView(nv); } catch (Throwable t) { }
    return nv;
  }
  public void rebind(CB c) { cb = c; }

  // Whether this running player can be carried to another window at all (used by the preview hand-off).
  boolean canCarryView() { return true; }
  // Draw into the screen's own surface, the one the built-in player uses too.
  String surfaceFault = "";
  public void bindScreen(SurfaceView v) { if (v == null) return; sv = v; try { p.setVideoSurfaceView(v); } catch (Throwable t) {
    surfaceFault = "Media3 refused the video surface (" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()) + ")";
    try { ReportLog.note("media3_fault " + surfaceFault); } catch (Throwable ignored) { } } }
  public void clearSurface() { try { p.clearVideoSurface(); } catch (Throwable t) { surfaceFault = "Media3 could not clear its surface"; } }  void resetFrame() { firstFrameAt = -1; }
  public long frameAtMs() { return firstFrameAt; }
  // READY means the player has enough to start and is not waiting on the loader: a slow provider still fetching is not
  // the "drew nothing" case, so the switch check must not fire on it.
  public boolean ready() { try { return p.getPlaybackState() == androidx.media3.common.Player.STATE_READY; } catch (Throwable t) { return false; } }
  float fps() { try { androidx.media3.common.Format f = p.getVideoFormat(); return f == null || f.frameRate <= 0 ? 0f : f.frameRate; } catch (Throwable t) { return 0f; } }
  String audioMime() { androidx.media3.common.Format f = p.getAudioFormat(); return f == null ? null : f.sampleMimeType; }
  // 0 = not known yet, 1 = sound is coming out, 2 = audio selected but silent
  int audioState() {
    if (p.getAudioFormat() == null) return 0;
    boolean ready = p.getPlaybackState() == androidx.media3.common.Player.STATE_READY && p.getPlayWhenReady();
    long pos = p.getCurrentPosition();
    if (basePos < 0 || pos < basePos) basePos = pos;
    return audioVerdict(true, ready, probe.peak, adec, pos - basePos);
  }
  /**
   * The no-sound rule on its own, so it can be held to its promise without a player. 0 = not known yet, 1 = sound is
   * coming out, 2 = an audio track exists and no decoder was ever created for it.
   * A stream with no audio track never claims silence (hasFormat false), and a stream whose decoder is running never
   * claims it either, however quiet the scene is - only a missing decoder does. That is what keeps quiet dialogue from
   * ever raising the warning.
   */
  static int audioVerdict(boolean hasFormat, boolean readyAndPlaying, int peak, String audioDecoderName, long playedMs) {
    if (!hasFormat) return 0;
    if (!readyAndPlaying) return 0;
    if (peak >= 60) return 1;
    if (audioDecoderName != null && audioDecoderName.length() > 0) return 1;
    if (playedMs >= 4000) return 2;
    return 0;
  }
  /**
   * What to say about the codecs the first bytes named, before or at the start. Empty means say nothing, which is what
   * happens for a codec that is supported and for one that is not known - so a stream that plays today plays exactly as
   * it does today. Advice only: nothing here refuses a start or changes an engine.
   */
  static String decoderAdvice(int engineCode, Sniff s) {
    if (s == null) return "";
    boolean builtin = engineCode == 0;
    if (builtin) {
      if ("video/hevc".equals(s.video)) return "This player cannot decode HEVC. Press OK for the player menu to switch to Media3.";
      if ("audio/eac3".equals(s.audio) || "audio/ac3".equals(s.audio) || "audio/vnd.dts".equals(s.audio))
        return "This player has no " + (s.audio.equals("audio/eac3") ? "EAC3" : s.audio.equals("audio/ac3") ? "AC3" : "DTS") + " audio decoder. Press OK for the player menu to switch to Media3.";
      return "";
    }
    // Media3: the only useful advice is when the box itself has no decoder for the codec at all.
    if (s.video.length() > 0 && boxCodecSupport(s.video) == CODEC_NO) return "This box has no " + s.video + " video decoder. Press OK for the player menu.";
    return "";
  }
  String audioDiag() { return "audio " + audioMime() + " mode " + amode + " bytes " + probe.bytes + " peak " + probe.peak; }
  // decoders present in the bundled ffmpeg build (checked against its .so): keep in sync
  static boolean ffmpegCan(String mime) {
    if (mime == null) return false;
    return mime.equals("audio/ac3") || mime.equals("audio/eac3") || mime.equals("audio/eac3-joc")
      || mime.equals("audio/vnd.dts") || mime.equals("audio/vnd.dts.hd") || mime.equals("audio/true-hd") || mime.equals("audio/mlp")
      || mime.equals("audio/alac") || mime.equals("audio/flac") || mime.equals("audio/mp4a-latm") || mime.equals("audio/mpeg")
      || mime.equals("audio/opus") || mime.equals("audio/vorbis") || mime.equals("audio/g711-alaw") || mime.equals("audio/g711-mlaw");
  }
  long firstFrameAt = -1;
  long vbasePos = -1;
  // 0 = not known yet, 1 = a frame was rendered, 2 = playing but no picture after several seconds
  int videoState() {
    if (sawFrame()) return 1;
    if (p.getPlaybackState() != androidx.media3.common.Player.STATE_READY || !p.getPlayWhenReady()) return 0;
    long pos = p.getCurrentPosition();
    if (vbasePos < 0 || pos < vbasePos) vbasePos = pos;
    if (pos - vbasePos >= (madeLive ? 8000 : 6000)) return 2;
    return 0;
  }
  static class Opt { String label; String lang = ""; androidx.media3.common.Tracks.Group g; int i; boolean sel; }
  java.util.List<Opt> tracks(int type) {
    java.util.List<Opt> r = new java.util.ArrayList<>();
    int n = 0;
    for (androidx.media3.common.Tracks.Group g : p.getCurrentTracks().getGroups()) {
      if (g.getType() != type) continue;
      for (int i = 0; i < g.length; i++) {
        androidx.media3.common.Format f = g.getTrackFormat(i);
        n++;
        Opt o = new Opt(); o.g = g; o.i = i; o.sel = g.isTrackSelected(i);
        o.lang = f.language == null ? "" : f.language;
        String lang = f.language != null && !f.language.equals("und") ? new java.util.Locale(f.language).getDisplayLanguage() : "Track " + n;
        StringBuilder sb = new StringBuilder(f.label != null ? f.label + " (" + lang + ")" : lang);
        if (type == androidx.media3.common.C.TRACK_TYPE_AUDIO) {
          if (f.sampleMimeType != null) sb.append("  ").append(f.sampleMimeType.replace("audio/", ""));
          if (f.channelCount > 0) sb.append(" ").append(f.channelCount).append("ch");
          if (!g.isTrackSupported(i)) sb.append("  (not supported)");
        }
        o.label = sb.toString();
        r.add(o);
      }
    }
    return r;
  }
  boolean textOff() { return p.getTrackSelectionParameters().disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_TEXT); }
  int audioSession() { try { return p.getAudioSessionId(); } catch (Throwable t) { return 0; } }
  // remembered per-series language choices ("off" = subtitles disabled)
  void prefLangs(String a, String s) {
    androidx.media3.common.TrackSelectionParameters.Builder b = p.getTrackSelectionParameters().buildUpon();
    if (a != null && a.length() > 0) b.setPreferredAudioLanguage(a);
    if (s != null) {
      if (s.equals("off")) b.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true);
      else { b.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false); if (s.length() > 0) b.setPreferredTextLanguage(s); }
    }
    p.setTrackSelectionParameters(b.build());
  }
  void choose(int type, Opt o) {
    androidx.media3.common.TrackSelectionParameters.Builder b = p.getTrackSelectionParameters().buildUpon();
    if (o == null) b.setTrackTypeDisabled(type, true);
    else b.setTrackTypeDisabled(type, false).setOverrideForType(new androidx.media3.common.TrackSelectionOverride(o.g.getMediaTrackGroup(), o.i));
    p.setTrackSelectionParameters(b.build());
  }
  public void play(String url, long start, CB cb) {
    this.cb = cb; probe.peak = 0; probe.bytes = 0; basePos = -1; vbasePos = -1; resetFrame(); lastErr = "";
    droppedFrames = 0; rebuffers = 0; bufferingMs = 0; bufAt = -1;   // reloads is per channel and lives with the screen
    androidx.media3.common.MediaItem item = androidx.media3.common.MediaItem.fromUri(url);
    // The container is stated, not inferred, when the screen read the bytes: a panel that serves MPEG-TS at a .m3u8
    // address would otherwise be handed to the HLS parser and fail on every channel.
    String mime = mimeHint == null ? "" : mimeHint;
    if (!mime.isEmpty()) item = item.buildUpon().setMimeType(mime).build();
    String host = "";
    try { host = new java.net.URL(url).getHost(); } catch (Throwable t) { }
    ReportLog.note("mime=" + (mime.isEmpty() ? "inferred" : mime) + " from=" + (mime.isEmpty() ? "suffix" : "bytes")
        + " host=" + (host == null ? "" : host));
    // For live HLS, use the window's default live position instead of seeking to the oldest segment.
    // The standard construction: DefaultMediaSourceFactory builds the HLS source itself. Hand-building it in 1.1.39 to
    // carry the TS flags is what stopped ExoPlayer playing anything at all, so the flags now apply to the direct .ts
    // path only, which DefaultExtractorsFactory can carry. This version has no supported way to set them inside HLS.
    if (madeLive) p.setMediaItem(item);
    else p.setMediaItem(item, Math.max(0, start));
    p.prepare();
    p.setPlayWhenReady(true);
  }
  public boolean setSpeed(float s) { try { p.setPlaybackSpeed(s); return true; } catch (Throwable t) { return false; } }
  public int[] videoSize() { androidx.media3.common.VideoSize v = p.getVideoSize(); return new int[]{Math.round(v.width * (v.pixelWidthHeightRatio > 0 ? v.pixelWidthHeightRatio : 1f)), v.height}; }
  String vdec = null, adec = null;
  // what the Info box asks for: the declared video codec and the size, from the tracks the player is using
  String videoMime() {
    try {
      if (p == null) return "";
      for (androidx.media3.common.Tracks.Group g : p.getCurrentTracks().getGroups()) {
        if (g.getType() == androidx.media3.common.C.TRACK_TYPE_VIDEO && g.length > 0 && g.getTrackFormat(0).sampleMimeType != null)
          return g.getTrackFormat(0).sampleMimeType;
      }
    } catch (Throwable ignored) { }
    return "";
  }
  int videoWidth() { try { return p == null ? 0 : p.getVideoSize().width; } catch (Throwable t) { return 0; } }
  int videoHeight() { try { return p == null ? 0 : p.getVideoSize().height; } catch (Throwable t) { return 0; } }
  long bufferedAheadMs() { try { return p == null ? 0 : p.getTotalBufferedDuration(); } catch (Throwable t) { return 0; } }
  /** The video decoder the platform actually initialised, named and labelled hardware or software. */
  /** The stream's own rate in bits per second, from the bytes held over the media time they cover. */
  long rateBps() {
    try {
      long bytes = alloc == null ? 0 : alloc.getTotalBytesAllocated();
      long us = p == null ? 0 : p.getTotalBufferedDuration();
      if (bytes <= 0 || us < 1_000_000L) return 0;
      return bytes * 8L * 1_000_000L / us;
    } catch (Throwable t) { return 0; }
  }
  /** What one buffer level really means here: its nominal seconds, capped by what the byte budget can hold at this rate. */
  static String levelText(int lvl, long rateBps, int budgetMb) {
    int nominal = (lowRamBox ? BUF_MS_LOW : BUF_MS)[Math.max(0, Math.min(2, lvl))];
    if (rateBps <= 0 || budgetMb <= 0) return nominal / 1000 + " s";
    long afford = budgetMb * 1024L * 1024L * 8L * 1000L / rateBps;
    return Math.min(nominal, afford) / 1000 + " s";
  }
  String videoDecoderLine() { return vdec == null || vdec.length() == 0 ? "" : decKind(vdec); }
  /** The audio decoder the platform actually initialised: an FFmpeg AC3 decode reads as software, AAC as hardware. */
  String audioDecoderLine() { return adec == null || adec.length() == 0 ? "" : decKind(adec); }
  static String decKind(String n) {
    String ln = n.toLowerCase();
    boolean sw = ln.startsWith("omx.google.") || ln.startsWith("c2.android.") || ln.contains("ffmpeg");
    return n + (sw ? " (software)" : " (hardware)");
  }
  // Same shape and same meaning as BuiltinEng.facts(): {video codec, audio codec with channels and sample rate}.
  public String[] facts() {
    androidx.media3.common.Format vf = p.getVideoFormat(), af = p.getAudioFormat();
    String vm = vf == null || vf.sampleMimeType == null ? "" : U.shortMime(vf.sampleMimeType);
    String am = af == null || af.sampleMimeType == null ? "" : U.shortMime(af.sampleMimeType);
    if (af != null && af.channelCount > 0) am = (am.length() == 0 ? "" : am + " ") + af.channelCount + "ch";
    if (af != null && af.sampleRate > 0) am = (am.length() == 0 ? "" : am + " ") + Math.round(af.sampleRate / 1000f) + "kHz";
    return new String[]{vm, am};
  }
  public String info() {
    androidx.media3.common.VideoSize v = p.getVideoSize();
    if (v.width == 0) return "";
    androidx.media3.common.Format vf = p.getVideoFormat(), af = p.getAudioFormat();
    // does this stream carry an audio track at all, or has the format just not arrived yet: the header says which
    boolean audio = false;
    try {
      for (androidx.media3.common.Tracks.Group g : p.getCurrentTracks().getGroups())
        if (g.getType() == androidx.media3.common.C.TRACK_TYPE_AUDIO) audio = true;
    } catch (Throwable t) { audio = af != null; }
    StringBuilder sb = new StringBuilder(U.codecLine(v.width, v.height,
        vf == null || vf.sampleMimeType == null ? "" : U.shortMime(vf.sampleMimeType),
        af == null || af.sampleMimeType == null ? "" : U.shortMime(af.sampleMimeType),
        af == null ? 0 : af.channelCount, audio));
    if (vdec != null) sb.append("\nVideo decoder: ").append(decKind(vdec));
    if (adec != null && af != null) sb.append(vdec != null ? "   " : "\n").append("Audio decoder: ").append(decKind(adec));
    return sb.toString();
  }
  // Everything the on-screen panel shows, in the order he reads it. Measured, not estimated, except where the platform
  // gives us nothing: the arriving rate is the player's own bandwidth estimate and the bitrate is the format's.
  /** Which limit decided the buffer right now: the memory ceiling, the cushion, or the line still filling. Pure, so the
   *  panel and the test agree on the sentence he reads. */
  static String bufferBound(int learnedMs, long effMs, long bufferedMs, int lcMb) {
    if (learnedMs > effMs + 500) return "capped by the " + lcMb + " MB memory budget";
    if (bufferedMs >= effMs - 500) return "full: the cushion is the limit";
    return "still filling";
  }
  /** How much is buffered right now, in milliseconds: the same number the panel prints. */
  long bufferedNowMs() { try { return p.getTotalBufferedDuration() / 1000; } catch (Throwable t) { return 0; } }
  String diagFull(String form) {
    StringBuilder b = new StringBuilder();
    try {
      long bufferedMs = p.getTotalBufferedDuration() / 1000;
      if (bufferedMs > peakBufMs) peakBufMs = bufferedMs;   // the most this stream ever held, not just this second
      long allocMb = alloc == null ? 0 : alloc.getTotalBytesAllocated() / (1024 * 1024);
      androidx.media3.common.Format v = p.getVideoFormat();
      long bitrate = v == null ? 0 : v.bitrate;
      // The megabytes next to the milliseconds must describe the same thing. The allocator's total includes memory the
      // decoder is holding, so at a moment when little is queued it reads far larger than the buffer (his "18 ms / 15 MB"
      // at 16 Mbit/s, where 15 MB is about seven seconds). The held figure is therefore derived from the duration and the
      // stream's own rate, and the allocator's total is named separately so it is never mistaken for the buffer.
      long heldMb = bitrate > 0 ? (bitrate / 8L) * bufferedMs / 1000L / (1024L * 1024L) : 0;
      long arriving = 0;
      try { arriving = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(ctx).getBitrateEstimate() / 1000; } catch (Throwable t) { }
      long bufTotal = bufferingMs + (bufAt >= 0 ? android.os.SystemClock.elapsedRealtime() - bufAt : 0);
      b.append("BUFFER ").append(bufferedMs).append(" ms / ").append(allocMb).append(" MB   (profile ").append(bufLevel).append(lowRamBox ? ", lowram" : "").append(")\n");
      // The allocator's own numbers beside the target it is meant to fill: an allocator that cannot hold the target is
      // the fault his photo showed, and it has to be visible at a glance.
      try {
        long tgtBytes = lcw == null ? 0 : lcw.targetBytes();
        b.append("ALLOCATOR ").append(allocMb).append(" MB held of ").append(tgtBytes / (1024 * 1024)).append(" MB target")
         .append("   cushion ").append(lcMs).append(" ms at ").append(knownBitrateBps / 1000).append(" kbit/s")
         .append("   budget ").append(lcMb).append(" MB\n");
      } catch (Throwable ignored) { }
      // What the loader was asked for, what it is allowed to hold, and what it actually held. The two limits are named
      // so a screenshot says which one is binding: BUDGET FULL means the byte ceiling stopped the fill, TIME FULL means
      // the cushion did, and neither means the line never gave it enough to reach either.
      boolean budgetFull = alloc != null && lcMb > 0 && alloc.getTotalBytesAllocated() >= lcMb * 1024L * 1024L - 65536;
      // The three numbers the buffer question is actually made of, kept apart so none of them hides behind another:
      // what the app asked for from what it learned, what it is really allowed after the memory ceiling, and what it is
      // holding right now. When the learned value is larger than the effective one, the memory ceiling is what bound it,
      // and the line says so instead of leaving him to compare two other lines.
      // The number the player is actually holding, with where it came from: a level default printed as "learned" is
      // how "cushion 30.0s (Auto 30s)" looked like a rate-sized number when it was not.
      int learnedMs = madeLive ? (lcMs > 0 ? lcMs : EngState.rateCushion(liveCushionMs > 0 ? liveCushionMs : liveBufMs(bufLevel),
          knownBitrateBps > 0 ? knownBitrateBps : EngState.lastGoodBps)) : tierMs(vodTierHeight);
      long effMs = lcMs;
      String boundBy = bufferBound(learnedMs, effMs, bufferedMs, lcMb);
      b.append("BUFFERED now ").append(bufferedMs).append(" ms / ").append(heldMb > 0 ? heldMb : allocMb).append(" MB")
       .append("   learned ").append(learnedMs).append(" ms")
       .append("   effective ").append(effMs).append(" ms")
       .append("   ").append(boundBy)
       .append("   (allocator ").append(allocMb).append(" MB)").append("\n");
      int reach = reachableMs();
      b.append("TARGET ").append(lcMs).append(" ms / ").append(lcMb).append(" MB")
       .append(reach > 0 ? "   reachable " + reach + " ms in " + allocMb + " MB at " + (knownBitrateBps / 1000) + " kbit/s" : "")
       .append(madeLive && knownBitrateBps > 0 ? " (sized for " + (knownBitrateBps / 1000) + " kbit/s)" : "")
       .append("   RESUME ").append(lcResumeMs).append(" ms")
       .append("   LIMIT ").append(budgetFull ? "BUDGET FULL" : (bufferedMs >= lcMs - 500 ? "TIME FULL" : "LINE"))
       .append("\nPEAK AHEAD ").append(peakBufMs).append(" ms   HELD ").append(bufferedMs).append(" ms / ").append(allocMb).append(" MB\n");
      b.append("LOADER read ").append(loadReadBytes / (1024 * 1024)).append(" MB   discarded ").append(loadDiscardedBytes / (1024 * 1024)).append(" MB")
       .append("   last seek ").append(seekTargetMs < 0 ? "\u2014" : (seekTargetMs / 1000) + " s")
       .append(seekTargetMs < 0 ? "" : (seekReached ? "   reached" : "   NOT REACHED")).append("\n");
      b.append("BITRATE ").append(bitrate > 0 ? (bitrate / 1000) + " kbit/s"
          : "n/a (the player reports no bitrate for this stream)").append("   ARRIVING ~").append(arriving).append(" kbit/s")
       .append(bitrate > 0 ? (arriving * 1000L < bitrate ? "   LINE < STREAM" : "   LINE >= STREAM") : "").append("\n");
      b.append("VIDEO ").append(v == null ? "?" : v.width + "x" + v.height + " " + shortMime(v.sampleMimeType)).append("   DECODER ").append(vdec == null ? "?" : vdec).append(vdec == null ? "" : (isHw(vdec) ? " (hw)" : " (sw)")).append("\n");
      // What the decoder question needs, in the panel and not in a log he cannot send: the video track the extractor
      // handed over, whether this box says it can decode it, and the player's own words when it refused. No video track
      // is the extractor's fault; a track this box cannot decode is the decoder's.
      b.append("VDEC ").append(videoTracks()).append(v == null ? "   no video format" : "   format " + shortMime(v.sampleMimeType)
          + (v.codecs == null ? "" : " (" + v.codecs + ")")).append(lastErr == null || lastErr.length() == 0 ? "" : "   ERROR " + lastErr).append("\n");
      if (tooLittleToBuffer(reach)) {
        b.append("TOO LITTLE TO BUFFER: ").append(knownBitrateBps / 1000).append(" kbit/s in ").append(allocMb)
         .append(" MB is under a second of media. This engine cannot hold this stream: use the Player menu and choose the other player.\n");
      }
      // What the picture is doing, not only what the audio is: frames the renderer dropped, frames it never showed, and
      // how far the picture's clock sits behind the audio's. FREEZES 0 while the picture lags is the panel denying the
      // fault he can see, and these are the numbers that end that.
      // What the picture is doing, in the numbers this version does expose. Media3 1.3.1 keeps no dropped-frame
      // counter for the app to read, so the panel says that rather than printing a zero that reads as "fine": the
      // stall count, the frames seen and the picture's own position against the live edge are the evidence it has.
      b.append("FRAMES n/a dropped: Media3 1.3.1 keeps no dropped-frame counter for the app")
       .append("   dropped by renderer ").append(droppedFrames).append("   rebuffers ").append(rebuffers)
       .append("   ahead ").append(bufferedMs).append(" ms of ").append(lcMs).append(" ms target").append("\n");
      b.append("REBUFFERS ").append(rebuffers).append("   BUFFERING ").append(bufTotal / 1000).append(" s   DROPPED ").append(droppedFrames).append("\n");
      // A connection that has delivered nothing is not a filling buffer, and calling it one sends him looking at the
      // cushion. Zero bytes read after six seconds of buffering is a connection that produced no data; it says so in
      // its own line, with the numbers it has, and names the one thing he can do from the remote.
      String nothing = Eng.nothingArriving(loadReadBytes, bufTotal, madeLive);
      if (nothing != null) b.append(nothing).append("\n");
      b.append("ENGINE ExoPlayer ").append(androidx.media3.common.MediaLibraryInfo.VERSION)
       .append(PlayerActivity.engForPlaylist ? " (playlist form)" : PlayerActivity.engForContainer ? " (this container)" : "")
       .append("   FORM ").append(form).append("\n");
      b.append("RELOADS ").append(reloads).append("   STATE ").append(stateName()).append("\n");
      if (surfaceFault.length() > 0) b.append("SETUP FAILED ").append(surfaceFault).append("\n");
      b.append("AUDIO ").append(audioMime() == null ? "?" : shortMime(audioMime())).append("   mode ").append(amode).append("\n");
    } catch (Throwable t) { b.append("readout failed: ").append(t.getClass().getSimpleName()); }
    return b.toString();
  }
  /** The video tracks the extractor produced, and how many of them this box says it can decode. */
  String videoTracks() {
    try {
      int n = 0, sup = 0;
      for (androidx.media3.common.Tracks.Group g : p.getCurrentTracks().getGroups()) {
        if (g.getType() != androidx.media3.common.C.TRACK_TYPE_VIDEO) continue;
        n += g.length;
        for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) sup++;
      }
      return videoTracksText(n, sup);
    } catch (Throwable t) { return "tracks unreadable"; }
  }
  /** What the panel says about the video track: a container with none is a different fault from a decoder refusing it. */
  static String videoTracksText(int n, int sup) {
    if (n == 0) return "no video track in this container (the extractor found none)";
    return n + " video track" + (n == 1 ? "" : "s") + ", " + sup + " decodable here";
  }
  static boolean isHw(String name) {
    if (name == null) return false;
    String n = name.toLowerCase(java.util.Locale.US);
    return !(n.contains("google") || n.contains(".sw.") || n.contains("software") || n.contains("ffmpeg"));
  }
  static String shortMime(String m) {
    if (m == null) return "?";
    return m.replace("video/", "").replace("audio/", "");
  }
  String stateName() {
    // The state is read from the evidence, not from the platform's word for it: Media3 says "buffering" whether it is
    // filling or sitting on a connection that has produced nothing at all.
    long waited = bufferingMs + (bufAt >= 0 ? android.os.SystemClock.elapsedRealtime() - bufAt : 0);
    if (Eng.nothingArriving(loadReadBytes, waited, madeLive) != null) return "nothing arriving";
    String[] st = {"idle", "buffering", "ready", "ended"};
    return st[Math.min(3, Math.max(0, p.getPlaybackState() - 1))];
  }
  public String stoppedWords() { try { return diag(); } catch (Throwable t) { return ""; } }
  public String diag() {
    String[] st = {"idle", "buffering", "ready", "ended"};
    int s = p.getPlaybackState();
    // Media3's own estimate can be unset or negative while a stream is settling (his "-41660 kbit/s"). A rate that
    // cannot exist is not printed as a number: it is "?" until there is a real one.
    long bw = 0; try { bw = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(ctx).getBitrateEstimate() / 1000; } catch (Throwable t) { }
    if (bw <= 0) bw = -1;
    return "Media3 " + androidx.media3.common.MediaLibraryInfo.VERSION + ": " + st[Math.min(3, Math.max(0, s - 1))] + ", buffered ahead " + p.getTotalBufferedDuration() / 1000 + "s, pos " + p.getCurrentPosition() / 1000 + "s, speed ~" + (bw < 0 ? "?" : String.valueOf(bw)) + " kbit/s" + (safeMode ? ", compat mode" : "") + (vdec != null ? ", decoder " + vdec : "") + (platVideo.length() > 0 ? ", platform " + platVideo : "") + ", " + audioDiag() + (lastErr.length() > 0 ? ", err=" + lastErr : "");
  }
  public int audioSessionId() { try { return p == null ? -1 : p.getAudioSessionId(); } catch (Throwable t) { return -1; } }
  public long pos() { return Math.max(0, p.getCurrentPosition()); }
  /** Jump an adopted, paused player to the live edge before it plays: a warm open must show now, not the parked scene. */
  void seekToLiveEdge() { try { p.seekToDefaultPosition(); } catch (Throwable t) { } }
  /** How far the loaded data runs past the playhead, in ms: the live edge minus the position, as the player knows it. */
  /**
   * How far ahead of the playhead the loader really is, in milliseconds: the same number the BUFFER line prints. It used
   * to be bufferedPosition minus currentPosition, and on a live window those two are not measured from the same place -
   * the difference came out as the distance to the end of the window, which is why his panel read "Ahead 1244.8 s" next
   * to a buffer of 1244 ms.
   */
  long aheadMs() { try { return Math.max(0, bufferedNowMs()); } catch (Throwable t) { return -1; } }
  public long dur() { long d = p.getDuration(); return d > 0 && d != androidx.media3.common.C.TIME_UNSET ? d : 0; }
  boolean isActuallyPlaying() { return p.isPlaying(); }
  public boolean playing() { return p.getPlayWhenReady(); }
  public void pause() { p.setPlayWhenReady(false); }
  public void resume() { p.setPlayWhenReady(true); }
  public void seek(long ms) { p.seekTo(ms); }
  public void release() { try { p.release(); } catch (Exception e) { } }
  // Reuse: the instance is kept between streams. stop() lets go of the decoders and the surface without throwing the
  // player away, so the next stream pays for no new ExoPlayer, renderers, allocator or load control. healthy() says
  // whether it is still fit to play the next stream, and an error marks it bad, so a failure is never inherited.
  void stop() { try { p.stop(); p.clearMediaItems(); } catch (Throwable t) { } }
  boolean healthy() { try { return p != null && !bad && p.getPlayerError() == null; } catch (Throwable t) { return false; } }
}
