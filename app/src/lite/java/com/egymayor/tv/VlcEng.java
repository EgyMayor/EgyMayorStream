package com.egymayor.tv;
import android.content.Context;
import android.view.View;
class VlcEng implements Eng {
  static final boolean AVAILABLE = false;
  VlcEng(Context c) { }
  public View view() { return null; }
  public void play(String url, long start, CB cb) { cb.onError("VLC not included in this build"); }
  public long pos() { return 0; }
  public long dur() { return 0; }
  public boolean playing() { return false; }
  public void pause() { }
  public void resume() { }
  public boolean setSpeed(float s) { return false; }
  public int[] videoSize() { return new int[]{0, 0}; }
  public String diag() { return "VLC"; }
  public String info() { return ""; }
  public void seek(long ms) { }
  public void release() { }
}
