package com.egymayor.tv;
import android.content.Context;
import android.net.Uri;
import android.view.View;
import java.util.ArrayList;
import org.videolan.libvlc.*;
import org.videolan.libvlc.util.VLCVideoLayout;

class VlcEng implements Eng {
  static final boolean AVAILABLE = true;
  LibVLC lib; MediaPlayer mp; VLCVideoLayout layout;
  long startPos; boolean seeked = false;
  VlcEng(Context c) {
    ArrayList<String> o = new ArrayList<>();
    o.add("--http-reconnect"); o.add("--network-caching=3000"); o.add("--http-user-agent=" + Api.UA);
    lib = new LibVLC(c, o);
    mp = new MediaPlayer(lib);
    layout = new VLCVideoLayout(c);
    mp.attachViews(layout, null, false, false);
  }
  public View view() { return layout; }
  public void play(String url, long start, final CB cb) {
    startPos = start;
    mp.setEventListener(new MediaPlayer.EventListener() {
      public void onEvent(MediaPlayer.Event e) {
        if (e.type == MediaPlayer.Event.EndReached) cb.onEnd();
        else if (e.type == MediaPlayer.Event.EncounteredError) cb.onError("VLC could not play this stream");
        else if (e.type == MediaPlayer.Event.Playing && !seeked) { seeked = true; if (startPos > 0) mp.setTime(startPos); }
      }
    });
    Media m = new Media(lib, Uri.parse(url));
    m.setHWDecoderEnabled(true, false);
    mp.setMedia(m);
    m.release();
    mp.play();
  }
  public long pos() { return Math.max(0, mp.getTime()); }
  public long dur() { return Math.max(0, mp.getLength()); }
  public boolean playing() { return mp.isPlaying(); }
  public void pause() { mp.pause(); }
  public void resume() { mp.play(); }
  public boolean setSpeed(float s) { try { mp.setRate(s); return true; } catch (Throwable t) { return false; } }
  public int[] videoSize() { return new int[]{0, 0}; }
  public String diag() { return "VLC"; }
  public String info() { return ""; }
  public void seek(long ms) { mp.setTime(ms); }
  public void release() {
    try { mp.setEventListener(null); mp.stop(); mp.detachViews(); mp.release(); lib.release(); } catch (Exception e) { }
  }
}
