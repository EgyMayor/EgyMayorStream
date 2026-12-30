package com.egymayor.tv;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.SurfaceView;

import java.util.HashMap;
import java.util.Map;

/**
 * A built-in player holding the next live channel, prepared on a 1x1 off-screen surface so it has already opened the
 * connection, read the header and prepared - and shows and sounds nothing until it is adopted. On the tap the real
 * surface is attached and it starts, so the picture does not wait for the panel again.
 *
 * <p>It only exists where a connection warm has already proved the server carries two connections, and only while the box
 * flag allows it. If a live channel is ever lost while one of these exists, the flag goes off for that box for good.
 */
final class ReadyMp {
  MediaPlayer mp;
  String url = "", host = "";
  boolean prepared, failed;
  private SurfaceTexture dummy;
  private Surface dummySurface;

  static ReadyMp prepare(Context c, String url, String host) {
    ReadyMp r = new ReadyMp();
    r.url = url; r.host = host;
    try {
      r.dummy = new SurfaceTexture(1);          // 1x1: enough for the player to prepare video, nothing is shown
      r.dummySurface = new Surface(r.dummy);
      r.mp = new MediaPlayer();
      Map<String, String> h = new HashMap<>();
      h.put("User-Agent", ExoEng.ua);
      if (Store.rangeAllowed(c, url)) h.put("Range", "bytes=0-");
      r.mp.setSurface(r.dummySurface);
      r.mp.setDataSource(c, android.net.Uri.parse(url), h);
      r.mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer m) { r.prepared = true; } });
      r.mp.setOnErrorListener(new MediaPlayer.OnErrorListener() { public boolean onError(MediaPlayer m, int w, int x) { r.failed = true; return true; } });
      r.mp.prepareAsync();
      return r;
    } catch (Throwable t) {
      r.release();
      return null;
    }
  }

  boolean usable(String u) { return mp != null && prepared && !failed && u != null && u.equals(url); }

  /** Hand this player to the screen: the real surface replaces the off-screen one and it starts playing. */
  boolean adopt(SurfaceView sv) {
    try {
      if (mp == null || sv == null) return false;
      mp.setSurface(sv.getHolder().getSurface());
      mp.start();
      return true;
    } catch (Throwable t) { return false; }
  }

  void release() {
    try { if (mp != null) { mp.setOnPreparedListener(null); mp.setOnErrorListener(null); mp.reset(); mp.release(); } } catch (Throwable ignored) { }
    mp = null;
    try { if (dummySurface != null) dummySurface.release(); } catch (Throwable ignored) { }
    try { if (dummy != null) dummy.release(); } catch (Throwable ignored) { }
    dummySurface = null; dummy = null;
  }
}
