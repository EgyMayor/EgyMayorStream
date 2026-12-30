package com.egymayor.tv;
import android.content.Context;
import android.view.View;
class MpvEng implements Eng {
  static final boolean AVAILABLE = false;
  MpvEng(Context c) { throw new UnsupportedOperationException(); }
  public View view() { return null; }
  public void play(String url, long start, CB cb) { }
  public long pos() { return 0; }
  public long dur() { return 0; }
  public boolean playing() { return false; }
  public void pause() { }
  public void resume() { }
  public void seek(long ms) { }
  public boolean setSpeed(float s) { return false; }
  public int[] videoSize() { return new int[]{0, 0}; }
  public String info() { return ""; }
  public String diag() { return ""; }
  public void release() { }
}
