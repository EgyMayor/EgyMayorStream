package com.egymayor.tv;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;

/**
 * The whole app is full screen, not only the player.
 *
 * Both system bars are hidden on every screen and come back only as a transient reveal when he swipes in from an
 * edge (immersive sticky on Android 10 and older, the transient-bars-by-swipe behaviour on Android 11 and newer).
 * The window is also allowed into the display cutout, so the picture is not letterboxed around a notch.
 *
 * The content is then kept out of everything the screen cannot show: the cutout's safe area and the gesture strip.
 * The bars are hidden, so their insets are zero while they are hidden and the app uses the whole display; what is
 * left is padded, so no control and no line of text ever sits under a notch or under the swipe-up area. The player
 * opts out of that padding for its picture (video should run under the cutout) and pads only its own controls.
 *
 * Bars that come back on their own - after a dialog closes, after the keyboard hides, after a tap near an edge -
 * are hidden again on every window focus and every resume, which is where the platform reports those returns.
 */
final class Edge {
  private Edge() { }

  static void install(Activity a, boolean padContent) {
    if (a == null) return;
    Window w = a.getWindow();
    try {
      if (Build.VERSION.SDK_INT >= 21) {
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
          w.setStatusBarContrastEnforced(false);
          w.setNavigationBarContrastEnforced(false);
        }
      }
      if (Build.VERSION.SDK_INT >= 28) {
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
            ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        w.setAttributes(lp);
      }
    } catch (Throwable ignored) { }
    hide(a);
    if (padContent) padContent(a);
  }

  /** Both bars hidden; a swipe from an edge shows them for a moment and they go again by themselves. */
  static void hide(Activity a) {
    if (a == null) return;
    try {
      if (Build.VERSION.SDK_INT >= 30) {
        a.getWindow().setDecorFitsSystemWindows(false);
        android.view.WindowInsetsController c = a.getWindow().getInsetsController();
        if (c != null) {
          c.hide(WindowInsets.Type.systemBars());
          c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
      } else {
        a.getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
          | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
          | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
          | View.SYSTEM_UI_FLAG_FULLSCREEN
          | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
      }
    } catch (Throwable ignored) { }
  }

  /** Called on resume and on every window focus: the places where a returning bar shows up. */
  static void refresh(Activity a) { hide(a); }

  private static void padContent(final Activity a) {
    if (Build.VERSION.SDK_INT < 20) return;
    final View decor = a.getWindow().getDecorView();
    final View content = a.findViewById(android.R.id.content);
    if (!(content instanceof View)) return;
    decor.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
      @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
        int[] s = safe(in);
        content.setPadding(s[0], s[1], s[2], s[3]);
        return in;
      }
    });
    decor.requestApplyInsets();
  }

  /**
   * Keep the given views clear of the cutout, the system bars while they are shown, and the gesture strip. The
   * view's own padding is kept and the safe area is added to it.
   */
  static void safe(View anchor, final View... targets) {
    if (Build.VERSION.SDK_INT < 20 || anchor == null || targets == null || targets.length == 0) return;
    final int[][] base = new int[targets.length][];
    anchor.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
      @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
        int[] s = safe(in);
        for (int i = 0; i < targets.length; i++) {
          View t = targets[i];
          if (t == null) continue;
          if (base[i] == null) base[i] = new int[] { t.getPaddingLeft(), t.getPaddingTop(), t.getPaddingRight(), t.getPaddingBottom() };
          t.setPadding(base[i][0] + s[0], base[i][1] + s[1], base[i][2] + s[2], base[i][3] + s[3]);
        }
        return in;
      }
    });
    anchor.requestApplyInsets();
  }

  /** left, top, right, bottom of everything the screen cannot show. */
  static int[] safe(WindowInsets in) {
    int l = 0, t = 0, r = 0, b = 0;
    if (in == null) return new int[] { l, t, r, b };
    try {
      if (Build.VERSION.SDK_INT >= 30) {
        android.graphics.Insets i = in.getInsets(
            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
          | WindowInsets.Type.mandatorySystemGestures() | WindowInsets.Type.ime());
        l = i.left; t = i.top; r = i.right; b = i.bottom;
      } else {
        l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop();
        r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom();
        if (Build.VERSION.SDK_INT >= 28) {
          android.view.DisplayCutout c = in.getDisplayCutout();
          if (c != null) {
            l = Math.max(l, c.getSafeInsetLeft()); t = Math.max(t, c.getSafeInsetTop());
            r = Math.max(r, c.getSafeInsetRight()); b = Math.max(b, c.getSafeInsetBottom());
          }
        }
      }
    } catch (Throwable ignored) { }
    return new int[] { l, t, r, b };
  }
}
