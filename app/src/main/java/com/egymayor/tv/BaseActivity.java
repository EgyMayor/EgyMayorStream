package com.egymayor.tv;
import android.app.Activity;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AbsListView;
// One shared input rule for every screen in the app, so any list added later is covered without extra code.
// On a slow box the input queue falls behind the picture: key repeats and wheel events pile up, and when he
// releases and presses the other way the queue still holds the old ones, so the list keeps moving the old way.
// An event that is already this old when it is handled is a leftover, so it is dropped instead of played back.
// A fresh press is a few milliseconds old and is never touched.
public class BaseActivity extends Activity {
  // every screen gets the app's one text scale, derived from the screen width, before it builds anything
  @Override protected void onCreate(android.os.Bundle b) {
    super.onCreate(b);
    CrashReport.screen(crashScreen());
    U.applyTextScale(this);
    // Full screen on every screen of the app, not only in the player: both bars hidden, revealed by a swipe, and
    // the content kept clear of the cutout and the gesture strip. A screen that shows its own picture edge to edge
    // (the player) opts out of the content padding and pads only its controls.
    Edge.install(this, edgePadsContent());
  }
  boolean edgePadsContent() { return true; }
  android.view.View incidentBanner;
  void recoveryBanner(String message) {
    dismissRecovery();
    android.view.View decor = getWindow().getDecorView();
    if (!(decor instanceof android.widget.FrameLayout)) return;
    android.widget.FrameLayout root = (android.widget.FrameLayout)decor;
    android.widget.TextView b = new android.widget.TextView(this);
    b.setText(message); b.setTextColor(U.TXT); b.setTextSize(15);
    // The same rule as the player's own lines: it wraps inside the screen and never draws outside it.
    b.setSingleLine(false);
    b.setMaxWidth(Math.max(U.dp(this, 200), getResources().getDisplayMetrics().widthPixels - U.dp(this, 32)));
    b.setPadding(U.dp(this,16), U.dp(this,8), U.dp(this,16), U.dp(this,8));
    b.setBackgroundDrawable(U.rr(this, U.SURF3));
    android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-2,-2, android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
    // Its own lane, above the transport row: it used to sit at the very bottom, over the Fill, Audio and Subtitles
    // buttons, so a line about a recovery covered the controls he was reaching for. 108 dp clears the row and its scrim.
    lp.bottomMargin = U.dp(this, 108); root.addView(b, lp); incidentBanner = b;
    b.postDelayed(() -> { if (incidentBanner == b) dismissRecovery(); }, 15000);
  }
  boolean dismissRecovery() {
    if (incidentBanner == null) return false;
    if (incidentBanner.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup)incidentBanner.getParent()).removeView(incidentBanner);
    incidentBanner = null; return true;
  }
  Object reportFrameListener;
  @android.annotation.TargetApi(24) void startFrameReport() {
    if (reportFrameListener != null) return;
    android.view.Window.OnFrameMetricsAvailableListener listener = (w, metrics, dropped) -> ReportLog.frame(metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION));
    reportFrameListener = listener; getWindow().addOnFrameMetricsAvailableListener(listener, new android.os.Handler(android.os.Looper.getMainLooper()));
  }
  @Override protected void onResume() {
    super.onResume(); Edge.refresh(this); ReportLog.foreground(this);
    if (android.os.Build.VERSION.SDK_INT >= 24) try { startFrameReport(); } catch (RuntimeException ignored) { }
  }
  @Override protected void onPause() {
    ReportLog.active = false; dismissRecovery();
    if (android.os.Build.VERSION.SDK_INT >= 24 && reportFrameListener != null) {
      getWindow().removeOnFrameMetricsAvailableListener((android.view.Window.OnFrameMetricsAvailableListener)reportFrameListener);
      reportFrameListener = null;
    }
    super.onPause();
  }
  @Override protected void onActivityResult(int request, int result, android.content.Intent data) {
    super.onActivityResult(request, result, data);
    if (request == ReportExport.SAVE_REPORT && result == RESULT_OK && data != null && data.getData() != null)
      ReportExport.saveTo(this, data.getData());
  }
  @Override public void onConfigurationChanged(android.content.res.Configuration cfg) {
    super.onConfigurationChanged(cfg);
    U.applyTextScale(this);
  }
  static final long STALE_MS = 300;
  static boolean directionKey(int k) {
    return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
        || k == KeyEvent.KEYCODE_PAGE_UP || k == KeyEvent.KEYCODE_PAGE_DOWN
        || k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN
        || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS
        || k == KeyEvent.KEYCODE_MOVE_HOME || k == KeyEvent.KEYCODE_MOVE_END;
  }
  protected boolean dropStaleKey(KeyEvent e) {
    return e != null && e.getAction() == KeyEvent.ACTION_DOWN && directionKey(e.getKeyCode())
        && SystemClock.uptimeMillis() - e.getEventTime() > STALE_MS;
  }
  static boolean focusDirectionKey(int code) {
    return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
        || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
        || code == KeyEvent.KEYCODE_TAB;
  }
  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    if (dropStaleKey(e)) return true;
    // Any key press means the remote has control: the guard that keeps a parked pointer from stealing focus
    // lets go at once, and a key is never held back by it.
    if (e != null && e.getAction() == KeyEvent.ACTION_DOWN) releasePointerHold();
    return super.dispatchKeyEvent(e);
  }
  void releasePointerHold() {
    holdUntil = 0;
    pointerX = Float.NaN; pointerY = Float.NaN;
    backPointerX = Float.NaN; backPointerY = Float.NaN;
  }
  // The parked-pointer guard: after Back, a closed pane or a window change, a pointer that has not moved yet
  // must not steal focus from the remote. It is a short pause, never a switch: a timer ends it, and any key,
  // click or pointer move ends it sooner. A guard that waited for a move froze every pointer remote whose
  // hover only reports an enter, and that reads as "the remote reaches no button".
  private static final long HOLD_MS = 1200;
  private static float pointerX = Float.NaN, pointerY = Float.NaN, backPointerX, backPointerY;
  private static long holdUntil;
  void holdPointerFocusUntilMove() {
    holdUntil = SystemClock.uptimeMillis() + HOLD_MS;
    backPointerX = pointerX;
    backPointerY = pointerY;
  }
  void observePointerMotion(MotionEvent e) {
    if (!U.mouseHover(e)) return;
    int action = e.getActionMasked();
    if (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE) {
      pointerX = e.getRawX();
      pointerY = e.getRawY();
      if (holdUntil != 0) {
        if (Float.isNaN(backPointerX)) { backPointerX = pointerX; backPointerY = pointerY; }
        float dx = pointerX - backPointerX, dy = pointerY - backPointerY;
        int slop = U.dp(this, 8);
        if (dx * dx + dy * dy >= slop * slop) holdUntil = 0;
      }
    } else if (action == MotionEvent.ACTION_BUTTON_PRESS) holdUntil = 0;
  }
  boolean blocksHover() { return holdUntil != 0 && SystemClock.uptimeMillis() < holdUntil; }
  String crashScreen() { return getClass().getSimpleName(); }
  @Override public void onWindowFocusChanged(boolean hasFocus) {
    super.onWindowFocusChanged(hasFocus);
    if (!hasFocus && !Float.isNaN(pointerX)) holdPointerFocusUntilMove();
    if (hasFocus) {
      CrashReport.screen(crashScreen());
      // A dialog closing, the keyboard hiding or a tap near an edge can bring the bars back: they go again here.
      Edge.refresh(this);
    }
  }
  @Override public void onBackPressed() {
    if (dismissRecovery()) return;
    holdPointerFocusUntilMove();
    super.onBackPressed();
  }
  // last time a wheel notch or a touch drag arrived, so a list can tell a pointer scroll from a key press
  static long pointerAt;
  static boolean pointerRecent() { return SystemClock.uptimeMillis() - pointerAt < 1500; }
  static int topOfFirst(AbsListView l) { View c = l.getChildAt(0); return c == null ? 0 : c.getTop(); }
  static int rowHeight(AbsListView l) {
    View c = l.getChildAt(0);
    if (c != null && c.getHeight() > 0) return c.getHeight();
    return U.dp(l.getContext(), 64);
  }
  @Override public boolean dispatchTouchEvent(MotionEvent ev) {
    if (ev != null && ev.getActionMasked() == MotionEvent.ACTION_DOWN) holdUntil = 0;
    if (ev != null) { int a = ev.getActionMasked(); if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) pointerAt = SystemClock.uptimeMillis(); }
    return super.dispatchTouchEvent(ev);
  }
  @Override public boolean dispatchGenericMotionEvent(MotionEvent ev) {
    if (ev != null) observePointerMotion(ev);
    if (ev != null && ev.getActionMasked() == MotionEvent.ACTION_SCROLL) {
      pointerAt = SystemClock.uptimeMillis();
      View f = getCurrentFocus();
      if (f instanceof AbsListView) {
        // a notch left over from a backlog is dropped: playing it back would keep the list moving after he stopped
        if (SystemClock.uptimeMillis() - ev.getEventTime() > STALE_MS) return true;
        AbsListView l = (AbsListView) f;
        int row = rowHeight(l), y0 = topOfFirst(l);
        boolean r = super.dispatchGenericMotionEvent(ev);
        // one notch = one row. The platform's own step is smaller than a row here (rows are 64 to 132 dp), so a
        // notch used to look like it did nothing. The direction comes from what the list actually did, so this
        // can never scroll the wrong way.
        int moved = y0 - topOfFirst(l);          // positive: the list moved towards later rows
        try {
          if (moved != 0 && Math.abs(moved) < row) l.scrollListBy(moved > 0 ? row - moved : -(row + moved));
          else if (moved == 0) {
            float v = ev.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (v != 0) l.scrollListBy(v > 0 ? -row : row);
          }
        } catch (Throwable t) { }
        return r;
      }
    }
    return super.dispatchGenericMotionEvent(ev);
  }
}
