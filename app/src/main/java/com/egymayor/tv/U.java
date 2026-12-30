package com.egymayor.tv;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.File;

class U {
  /**
   * Select a row without moving the list when it is already on screen. ListView.setSelection means "scroll so this row
   * is the first one on screen", so using it to keep a highlight in step pulled the highlighted row to the top on every
   * return from the player, every favourite toggle, every season change and every Back into the category column.
   * setSelectionFromTop with the row's own offset moves the selection and leaves the window exactly where it is.
   */
  static void keepSelected(android.widget.AbsListView l, int pos) {
    if (l == null || pos < 0 || pos >= l.getCount()) return;
    int first = l.getFirstVisiblePosition(), last = l.getLastVisiblePosition();
    if (l instanceof android.widget.ListView) {
      android.widget.ListView lv = (android.widget.ListView) l;
      if (pos >= first && pos <= last) {
        android.view.View v = l.getChildAt(pos - first);
        lv.setSelectionFromTop(pos, v != null ? v.getTop() : 0);   // same row, same offset: nothing scrolls
        return;
      }
      int rh = dp(l.getContext(), 48);
      android.view.View v0 = l.getChildAt(0);
      if (v0 != null && v0.getHeight() > 0) rh = v0.getHeight();
      // above the window it becomes the first row; below it it lands with two rows of context under it, not jammed
      // against the top edge
      lv.setSelectionFromTop(pos, pos < first ? 0 : Math.max(0, l.getHeight() - rh * 2));
    } else if (pos < first || pos > last) {
      l.smoothScrollToPosition(pos);                              // a grid has no row offset to keep
    }
  }
  static int dp(Context c, int v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }
  static final int ERR = Color.rgb(255, 191, 94);   // amber for failed refreshes
  static final int BLUE = Color.rgb(33, 150, 243);
  // The accent is the one colour he can change. BLUE is still the first entry and the default, so a box that never
  // opens the row draws exactly what it drew before: same value, same call sites, same outline, same tab text.
  // Every entry is chosen to sit on BG (15,17,21) as a 2 dp outline and to stay readable as text on SURF (27,31,39)
  // and SURF2 (40,45,56); none is darker than about 40 percent luminance, which is what keeps the outline visible
  // against a dark poster and the selected tab legible.
  static final int[] ACCENTS = {
    BLUE,                        // Blue, unchanged
    Color.rgb(102, 187, 106),    // Green
    Color.rgb(171, 121, 235),    // Purple
    Color.rgb(245, 133, 52),     // Orange
    Color.rgb(239, 108, 104),    // Red
    Color.rgb(38, 189, 200)};    // Teal
  static final String[] ACCENT_NAMES = {"Blue", "Green", "Purple", "Orange", "Red", "Teal"};
  static int accentPos(Context c) {
    int v = Store.sp(c).getInt("accent", 0);
    return v < 0 || v >= ACCENTS.length ? 0 : v;
  }
  static int accent(Context c) { return ACCENTS[accentPos(c)]; }
  static final int BG = Color.rgb(15, 17, 21), SURF = Color.rgb(27, 31, 39), SURF2 = Color.rgb(40, 45, 56), SURF3 = Color.rgb(60, 67, 82), TXT = Color.rgb(236, 238, 242), DIM = Color.rgb(150, 156, 168);
  // The one background colour in the app. Every screen, panel, dialog and overlay takes its fill from BG, at the
  // alpha that surface needs, so the main screen, the player and the settings panel cannot drift apart again.
  static int bg(int alpha) { return (BG & 0x00FFFFFF) | ((alpha & 0xFF) << 24); }
  // The one rule for a loading state anywhere in the app: it may appear only when the screen has nothing to draw.
  // If the store has rows for it - even stale ones - those rows are drawn and any refresh runs underneath them.
  // haveRows: rows this screen can draw right now. fetching: a fetch for this screen is still running.
  // Every screen that shows a spinner or a "Loading..." line asks this, so the rule cannot drift screen by screen.
  static boolean showLoading(boolean haveRows, boolean fetching) { return !haveRows && fetching; }
  // single-line row whose text always scrolls (marquee), so long names are never cut off
  static class Marq extends TextView {
    private boolean marq = true;
    Marq(Context c) { super(c); setSingleLine(true); marq(true); }
    // The framework starts a marquee for a focused or a selected view. Only the row being read animates now: ten
    // rows running a marquee at once kept the list busy on a slow box and was a large part of the stutter while
    // scrolling. Every other row ends in "..." instead.
    void marq(boolean on) {
      // A rebind of the same row used to rewrite the ellipsize and the horizontal-scrolling flag every time, and each
      // of those asks the framework to lay the text out again. Only a real change does that now.
      if (marq == on && isSelected() == on) return;
      marq = on;
      setSelected(on);
      setHorizontallyScrolling(on);
      setEllipsize(on ? android.text.TextUtils.TruncateAt.MARQUEE : android.text.TextUtils.TruncateAt.END);
      if (on) setMarqueeRepeatLimit(-1);
    }
    @Override public boolean isFocused() { return marq || super.isFocused(); }
  }
  /** A bar down the left edge of a row: the selected category's mark. Full height, a few dp wide, no corners. */
  static Drawable strip(Context c, int color, int wDp) {
    final int w = dp(c, Math.max(1, wDp));
    final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    p.setColor(color);
    return new Drawable() {
      public void draw(android.graphics.Canvas cv) {
        android.graphics.Rect b = getBounds();
        cv.drawRect(b.left, b.top, b.left + w, b.bottom, p);
      }
      public void setAlpha(int a) { p.setAlpha(a); }
      public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
      public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    };
  }
  /** The selected category's row: the tint it already had, and a 3 dp accent bar down its left edge. */
  static Drawable selectedCategory(Context c) {
    return over(new android.graphics.drawable.ColorDrawable(tint(c)), strip(c, accent(c), 3));
  }
  static GradientDrawable rr(Context c, int color) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(c, 10)); return g; }
  static GradientDrawable rr(Context c, int fill, int stroke, int w) {
    GradientDrawable g = rr(c, fill);
    if (w > 0) g.setStroke(w, stroke);
    return g;
  }
  // a thin line along the bottom edge: the quiet way to say "this is the one you are on"
  static class Line extends Drawable {
    final android.graphics.Paint p = new android.graphics.Paint();
    int h;
    Line(int color, int h) { p.setColor(color); this.h = h; p.setAntiAlias(true); }
    public void draw(android.graphics.Canvas c) { android.graphics.Rect b = getBounds(); c.drawRect(b.left, b.bottom - h, b.right, b.bottom, p); }
    public void setAlpha(int a) { }
    public void setColorFilter(android.graphics.ColorFilter f) { }
    public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
  }
  static Drawable line(Context c, int color, int h) { return new Line(color, dp(c, h)); }
  // The one focus look in the app, on every control: a thin 2 dp blue outline, no fill, no glow, no shadow, no
  // underline. Focus means only "the remote is here", so nothing can look chosen just because the cursor landed
  // on it. The corner radius follows the shape of the thing it surrounds; everything else is identical.
  static Drawable outline(Context c) { return outline(c, 10); }
  static Drawable outline(Context c, int radiusDp) {
    // 2 dp of full-strength blue with a 1 dp dark edge just inside it, drawn as a 3 dp dark ring under a 2 dp blue
    // ring. The blue alone disappears against a white poster or a bright thumbnail; the dark edge is what keeps the
    // frame readable on any content, and it never reads as a fill because nothing is filled.
    GradientDrawable dark = new GradientDrawable();
    dark.setColor(0x00000000);
    dark.setStroke(dp(c, 5), 0xCC000000);
    dark.setCornerRadius(dp(c, radiusDp));
    GradientDrawable blue = new GradientDrawable();
    blue.setColor(0x00000000);
    blue.setStroke(dp(c, 4), accent(c));
    blue.setCornerRadius(dp(c, radiusDp));
    return new LayerDrawable(new Drawable[]{dark, blue});
  }
  // Hover transfers Android focus; it never paints a second highlight or clicks anything.
  static boolean mouseHover(MotionEvent e) {
    return e.isFromSource(android.view.InputDevice.SOURCE_MOUSE);
  }
  static BaseActivity pointerActivity(Context c) {
    while (c instanceof ContextWrapper) {
      if (c instanceof BaseActivity) return (BaseActivity)c;
      Context parent = ((ContextWrapper)c).getBaseContext();
      if (parent == c) break;
      c = parent;
    }
    return null;
  }
  static void observeHover(View v, MotionEvent e) {
    BaseActivity a = pointerActivity(v.getContext());
    if (a != null) a.observePointerMotion(e);
  }
  static boolean canHoverFocus(View v) {
    if (!v.isShown() || !v.isEnabled() || !v.hasWindowFocus()) return false;
    View focused = v.getRootView().findFocus();
    if (focused instanceof EditText && focused != v) return false;
    Context c = v.getContext();
    BaseActivity a = pointerActivity(c);
    if (a != null && a.blocksHover()) return false;
    if (c instanceof PlayerActivity && !((PlayerActivity)c).acceptPointerFocus(v)) return false;
    return true;
  }
  static void pointerFocus(View v) {
    noGlow(v);
    v.setOnHoverListener((target, e) -> {
      if (!mouseHover(e)) return false;
      observeHover(target, e);
      int action = e.getActionMasked();
      if ((action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE)
          && !target.isFocused() && canHoverFocus(target)) target.requestFocusFromTouch();
      return false;
    });
  }
  static void pointerRows(AbsListView list) {
    noGlow(list);
    list.setOnHoverListener((v, e) -> {
      if (!mouseHover(e)) return false;  // leave stylus and accessibility hover to Android
      observeHover(v, e);
      int action = e.getActionMasked();
      // Hover must not select. It used to walk the list to the row under the pointer (setSelectionFromTop), which made
      // a mouse passing over a list change what was selected, and with it what the screen was about. A pointer now
      // only keeps the list focused where it is; the row under it gets its highlight from the row view's own hover
      // handler, and a click is what selects. Nothing is written to the selection from here.
      return true;  // do not let platform hover-exit clear the focused row
    });
  }
  static void makePointerControl(View v) {
    v.setFocusable(true);
    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused}, outline(v.getContext()));
    s.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
    v.setBackgroundDrawable(s);
    pointerFocus(v);
  }
  // Content text size, from his own setting. It used to be derived from the screen width and shrank to 85% on a box
  // that reports 640 dp, which is why the whole app read small on a large panel: the app was sizing for a small
  // screen, not for the wall it is on. Normal is 1.0, which is already 18% bigger than the old 640 dp figure, and
  // the header is pinned in dp so it is untouched by all three.
  static final float[] TXTS = {1.0f, 1.15f, 1.32f};
  static final String[] TXT_NAMES = {"Normal", "Large", "Larger"};
  static int textSizePos(Context c) {
    int v = Store.sp(c).getInt("txtsize", 0);
    return v < 0 || v > 2 ? 0 : v;
  }
  static float textScale(Context c) { return TXTS[textSizePos(c)]; }
  // the system font scale is remembered once, so a scale we apply never eats his own accessibility setting
  static float sysFont(Context c) {
    android.content.SharedPreferences sp = Store.sp(c);
    if (!sp.contains("sysfont")) sp.edit().putFloat("sysfont", c.getResources().getConfiguration().fontScale).apply();
    return sp.getFloat("sysfont", 1f);
  }
  static void applyTextScale(Context c) {
    try {
      android.content.res.Resources r = c.getResources();
      android.content.res.Configuration cfg = new android.content.res.Configuration(r.getConfiguration());
      float want = sysFont(c) * textScale(c);
      if (Math.abs(cfg.fontScale - want) < 0.01f) return;
      cfg.fontScale = want;
      r.updateConfiguration(cfg, r.getDisplayMetrics());
    } catch (Throwable t) { }
  }
  // a touch target is never smaller than this, whatever the percentages work out to
  static int touchPx(Context c) { return dp(c, 48); }
  static int widthDp(Context c) { return (int) (c.getResources().getDisplayMetrics().widthPixels / c.getResources().getDisplayMetrics().density); }
  // A control may be drawn small and still be easy to hit: this grows only the touch area, in the parent's
  // coordinates, and never changes anything that is drawn or where it sits.
  static void touchPad(final View parent, final View child, final int upDp, final int downDp, final int sideDp) {
    if (parent == null || child == null) return;
    parent.post(new Runnable() { public void run() {
      try {
        int side = dp(parent.getContext(), sideDp), up = dp(parent.getContext(), upDp), down = dp(parent.getContext(), downDp);
        android.graphics.Rect r = new android.graphics.Rect(
          Math.max(0, child.getLeft() - side), Math.max(0, child.getTop() - up),
          Math.min(parent.getWidth(), child.getRight() + side), Math.min(parent.getHeight(), child.getBottom() + down));
        if (r.width() > 0 && r.height() > 0) parent.setTouchDelegate(new android.view.TouchDelegate(r, child));
      } catch (Throwable t) { }
    } });
  }
  // The one "this is the selected or current thing" look: a filled blue block, and only that. The current tab,
  // the chosen season, the episode he is on and the active row use it; focus never does.
  // The fill behind a selected tab or the selected row of a side panel: the accent at 60 of 255 alpha. It follows
  // the accent for the same reason the text does, or a green theme would sit on a blue tint.
  static int tint(Context c) { return Color.argb(60, Color.red(accent(c)), Color.green(accent(c)), Color.blue(accent(c))); }
  // Android 8 and later paint their own focus highlight, a bright cyan rounded ring, over any view that does not
  // handle focus itself. Every control here handles focus, so the platform ring is switched off on each of them.
  static void noGlow(View v) { if (v != null && android.os.Build.VERSION.SDK_INT >= 26) v.setDefaultFocusHighlightEnabled(false); }
  // TV overscan: a set that overscans eats about 5 percent of each edge, which is 48 dp at the sides and 27 dp top
  // and bottom on a 1920 wide screen. Every screen insets its content by this at the root, so no control or label
  // sits under the edge of the picture tube. A view's background still covers the whole view, so the screen's
  // colour reaches the edge while its content stays inside. In the player the picture stays full bleed and only
  // the controls move in.
  static int ovSide(Context c) { return dp(c, 48); }
  static int ovV(Context c) { return dp(c, 27); }
  static void overscan(View v) {
    if (v == null) return;
    systemInsets(v);
  }
  // The screen fills the display. Padding comes from the window's own insets - the status and navigation bars, a
  // cutout - and is zero when the system reports none. It used to be a fixed 20/10 or 48/27 dp "TV safe area", which
  // on a display that reports no insets drew a black frame around the whole app: that is what he saw.
  static void systemInsets(final View v) {
    v.setPadding(0, 0, 0, 0);
    v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
      public android.view.WindowInsets onApplyWindowInsets(View view, android.view.WindowInsets insets) {
        int l = 0, t = 0, r = 0, b = 0;
        try {
          if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets i = insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
            l = i.left; t = i.top; r = i.right; b = i.bottom;
          } else {
            l = insets.getSystemWindowInsetLeft(); t = insets.getSystemWindowInsetTop();
            r = insets.getSystemWindowInsetRight(); b = insets.getSystemWindowInsetBottom();
          }
        } catch (Throwable ignored) { }
        view.setPadding(l, t, r, b);
        return insets;
      }
    });
    v.requestApplyInsets();
  }
  // The same safe area for a screen that has few dp to spare. 48 and 27 dp are 5 percent of a 1920 wide screen, but
  // they are 15 percent of a 640 dp one, which is what a 1080p box reporting 480 dpi gives the app: on that screen
  // the fixed inset alone ate a sixth of the width and the header row no longer fitted.
  static void overscan(View v, int sideDp, int vDp) {
    if (v == null) return;
    systemInsets(v);
  }
  // the selector every list in the app uses: focus is the outline, never a filled row
  static Drawable rowFocus(Context c) {
    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused}, outline(c, 6));
    s.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
    return s;
  }
  // a text field's box: the fill it always had, plus the same focus outline as every other control, so the remote
  // landing in a box is visible without the box looking chosen
  static Drawable hair(Context c) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(0x00000000); g.setStroke(1, SURF3); g.setCornerRadius(dp(c, 6));
    return g;
  }
  static Drawable box(Context c, int fill) {
    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused}, over(rr(c, fill), outline(c, 6)));
    s.addState(new int[]{}, rr(c, fill));
    return s;
  }
  static Drawable fieldBox(Context c) {
    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused}, over(outline(c, 6), hair(c)));
    s.addState(new int[]{}, hair(c));
    return s;
  }
  // Two lists side by side must never both paint a row. The selector is drawn on the list's own drawable state, so
  // only the list that holds focus can draw the outline; the other one is handed a transparent selector and has its
  // choices cleared the moment focus leaves it, so nothing lingers on the row he left. A row is never marked
  // activated or checked: a settings row is not a choice that stays chosen.
  static void oneAtATime(final Context c, final ListView a, final ListView b) {
    java.util.List<ListView> l = new java.util.ArrayList<ListView>();
    l.add(a); if (b != null) l.add(b);
    oneAtATime(c, l);
  }
  static void oneAtATime(final Context c, final java.util.List<ListView> lists) {
    for (ListView x : lists) {
      x.setSelector(rowFocus(c));
      pointerRows(x); // focus-only selectors cannot paint in both lists
    }
  }
  // Dialogs are built by the platform, and a platform button on a TV brings the platform focus ring with it. This
  // puts the app's own outline on every dialog button and on the dialog's own list, so a dialog matches the app.
  static AlertDialog dlg(AlertDialog d) {
    if (d == null) return d;
    int[] ids = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL};
    for (int id : ids) {
      Button b = d.getButton(id);
      if (b == null) continue;
      Context c = b.getContext();
      b.setAllCaps(false); b.setTextColor(TXT); b.setTextSize(14);
      StateListDrawable s = new StateListDrawable();
      s.addState(new int[]{android.R.attr.state_focused}, outline(c));
      s.addState(new int[]{}, rr(c, SURF2));
      b.setBackgroundDrawable(s);
      b.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
      b.setMinHeight(0); b.setMinimumHeight(0);
      pointerFocus(b);
    }
    // The message is scrubbed here, on the way to the screen, because a dialog is the one surface a caller can put an
    // engine or network message into: an IOException from an address carries the path, and an Xtream path carries the
    // account's username and password. Toasts, the log and the info panel already go through the same scrub; this is
    // the last one that did not.
    View mview = d.findViewById(android.R.id.message);
    if (mview instanceof TextView) {
      TextView mt = (TextView) mview;
      CharSequence raw = mt.getText();
      if (raw != null && raw.length() > 0) {
        String clean = scrubUrls(raw.toString());
        if (!clean.contentEquals(raw)) mt.setText(clean);
      }
    }
    // a dialog label is never cut: the title wraps to as many lines as it needs, the message keeps wrapping too
    View tv = d.findViewById(android.R.id.title);
    if (tv instanceof TextView) { TextView x = (TextView) tv; x.setSingleLine(false); x.setMaxLines(4); x.setEllipsize(null); }
    View mv = d.findViewById(android.R.id.message);
    if (mv instanceof TextView) { TextView x = (TextView) mv; x.setSingleLine(false); x.setMaxLines(Integer.MAX_VALUE); x.setEllipsize(null); }
    ListView lv = d.getListView();
    if (lv != null) {
      lv.setSelector(rowFocus(lv.getContext())); pointerRows(lv); lv.setCacheColorHint(Color.TRANSPARENT);
      // The app is English, so a list reads left to right even when a value in it is Arabic: without this an Arabic
      // riwayah name sat at the far right edge of the dialog, on its own, next to an English "All" at the left.
      lv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
      try { d.getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR); } catch (Throwable t) { }
    }
    // The panel itself is the app's background, not the platform's own shade, so Settings and every other dialog
    // open on the same colour as the screen behind them. The 16 dp inset is the frame the platform's own background
    // used to supply, and it is the same 16 dp a side that settings() already takes off its width.
    try {
      Context c = d.getContext();
      GradientDrawable g = rr(c, BG);
      d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(g, dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16)));
    } catch (Throwable t) { }
    return d;
  }
  // Every control in the header row gets the same text size and the same fixed height, so nothing sits lower than
  // its neighbour and the underline lands on one line under every tab.
  static void header(Button b) {
    headerStyle(b, false, false);
    // Pinned in dp, not in sp: the header is navigation chrome, so it does not follow the system font scale. Content
    // still does, cards and titles and lists all grow with his setting. The reason is measured: at 640 dp wide, which
    // is what a 1080p box at 480 dpi gives the app, the six action buttons measure 559 dp at 15 dp of text and 671 dp
    // at the 19.5 dp a 1.3 font scale would produce, and the second number does not fit the screen.
    b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(b.getContext(), 14));
    b.setGravity(Gravity.CENTER);
    b.setSingleLine(true);
    // A MINIMUM height, never a fixed one. This is the fault he photographed: a Button whose height is pinned draws its
    // label in a box smaller than the line it lays out, and the letters run past the bottom edge. With a minimum the
    // button grows to the line it draws, so no font on any box can be drawn outside its own button.
    // Font padding is left on, which is the platform's own line box, and the height is taken from the Layout that is
    // actually drawn rather than from the paint: the two cannot disagree about how tall the letters are.
    b.setIncludeFontPadding(true);
    android.text.TextPaint tp = b.getPaint();
    int textPx = Math.round(tp.descent() - tp.ascent());
    int labelPx = textPx + b.getPaddingTop() + b.getPaddingBottom() + dp(b.getContext(), 2);
    int h = Math.max(dp(b.getContext(), 30), labelPx);
    b.setMinHeight(h); b.setMinimumHeight(h);
    // And once more from the real laid-out text, on the main thread after the first pass: whatever font the box
    // carries, the button ends up at least as tall as the line it draws (MainActivity.fitHeaderHeight does the same
    // for the whole row, so every button in it keeps the same height). It only ever raises the minimum.
    b.post(new Runnable() { public void run() {
      android.text.Layout l = b.getLayout();
      if (l == null) return;
      int need = l.getHeight() + b.getPaddingTop() + b.getPaddingBottom() + dp(b.getContext(), 2);
      if (b.getMinimumHeight() < need) { b.setMinHeight(need); b.setMinimumHeight(need); b.requestLayout(); }
    } });
  }
  static Drawable over(Drawable... ds) { return new LayerDrawable(ds); }
  // No widget ever receives null text. TextView accepts null and turns it into "", but a view measured off-screen
  // has no LayoutParams, and the relayout check it runs on the next setText reads them. Empty string, always.
  // Two titles are the same title when only the writing differs: separators (spaces, dots, dashes, underscores),
  // case, and zero padding ("S1E8" is "S01E08"). Used to drop a raw file name that repeats a clean title.
  static String squash(String x) {
    if (x == null) return "";
    StringBuilder b = new StringBuilder(x.length());
    int i = 0;
    while (i < x.length()) {
      char c = x.charAt(i);
      if (Character.isDigit(c)) {
        int j = i;
        while (j < x.length() && Character.isDigit(x.charAt(j))) j++;
        String run = x.substring(i, j);
        int k = 0;
        while (k < run.length() - 1 && run.charAt(k) == '0') k++;
        b.append(run.substring(k));
        i = j;
        continue;
      }
      if (Character.isLetter(c)) b.append(Character.toLowerCase(c));
      i++;
    }
    return b.toString();
  }
  static boolean sameTitle(String a, String b) {
    String x = squash(a), y = squash(b);
    return x.length() > 0 && x.equals(y);
  }
  // Shorten a string to a pixel width with a real ellipsis, measured with the paint that will draw it. The view is
  // never left to cut it: a card can then never show a clipped word, whatever width it ends up being measured at.
  static String fit(android.text.TextPaint p, String s, int width) {
    if (s == null || s.length() == 0) return "";
    if (width <= 0) return "\u2026";
    if (p.measureText(s) <= width) return s;
    String e = "\u2026";
    int lo = 0, hi = s.length();
    while (lo < hi) {
      int mid = (lo + hi + 1) / 2;
      if (p.measureText(s.substring(0, mid) + e) <= width) lo = mid; else hi = mid - 1;
    }
    return lo <= 0 ? e : s.substring(0, lo).trim() + e;
  }
  static String s(CharSequence x) { return x == null ? "" : x.toString(); }
  static String s(String x) { return x == null ? "" : x; }
  static void clearButtonTheme(Button b) {
    // Strip themed effects from these stock Buttons. Only the app's drawable defines the ring and fill.
    if (android.os.Build.VERSION.SDK_INT >= 21) {
      b.setBackgroundTintList(null);
      b.setStateListAnimator(null);
      b.setElevation(0);
    }
    if (android.os.Build.VERSION.SDK_INT >= 23) b.setForeground(null);
  }
  /** True where a finger is the input and there is no remote to fall back on: a touchscreen and no leanback. */
  static boolean touchPrimary(Context c) {
    try {
      android.content.pm.PackageManager pm = c.getPackageManager();
      return pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
          && !pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK);
    } catch (Throwable t) { return false; }
  }
  /** The floor a button's height gets: 44 dp where a finger is the input, 30 dp where the remote is. */
  static int buttonFloorDp(Context c) { return touchPrimary(c) ? 44 : 30; }
  /** The floor a list row gets, and the ceiling that stops a big TV spending its height on rows. */
  static int rowFloorDp(Context c) { return touchPrimary(c) ? 48 : 31; }
  static int rowHeightDp(boolean touch, int screenHeightDp) {
    int h = Math.round(screenHeightDp * 0.086f);
    return Math.max(touch ? 48 : 31, Math.min(56, h));
  }

  // The row's glyph beside the word, from the one vector source in IconGlyph: a 14 dp box, the same stroke weight in
  // every glyph, and 6 dp of air to the label. A compound drawable rides with the text, so the button's padding, its
  // focus ring and its ripple are untouched, and the label keeps its own cap height and its own centring.
  static void icon(TextView b, int kind) {
    IconGlyph g = new IconGlyph(kind, b.getCurrentTextColor());
    // 14 dp of box and 3 dp of air to the word. It was 10 dp, which read small on his box; the row was re-measured
    // with 14 dp before this was written, and the fit is checked by HeaderFitTest at 640 dp with every label whole.
    int box = dp(b.getContext(), 14);
    g.setBounds(0, 0, box, box);
    b.setCompoundDrawablesRelative(g, null, null, null);
    // No air between the glyph and the word: it is the second of the four places the row takes room from, and at the
    // 12 dp box the drawing already carries its own 8% of margin inside the box, so the word still stands off the
    // ink. Without this the all-accounts row was 8 dp wider than a 640 dp screen.
    // 3 dp of air between the glyph and the word: at 0 the glyph read as part of the first letter ("=List").
    b.setCompoundDrawablePadding(dp(b.getContext(), 3));
  }

  static Button btn(Context c, String t) {
    Button b = new Button(c);
    b.setText(s(t));
    b.setAllCaps(false);
    b.setTextColor(Color.WHITE);
    b.setTextSize(14);
    b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
    b.setMinimumHeight(dp(c, buttonFloorDp(c)));   // a finger needs 44 dp; a remote does not
    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused}, over(rr(c, SURF2), outline(c)));
    s.addState(new int[]{}, rr(c, SURF2));
    clearButtonTheme(b);
    b.setBackgroundDrawable(s);
    pointerFocus(b);
    b.setFocusable(true);
    // 5 dp, not 8: eleven buttons in one row at 640 dp measure 628.0 dp with this padding, 12.0 dp to spare. At 8 dp
    // they were 694.0 dp, 54 dp over, and the row he wants keeps every button.
    // 2 dp a side, not 5: with the glyphs on, the row must fit a 640 dp box whole and every label whole, and the
    // labels' own padding is the third of the four places the room is taken from. 2 dp still keeps a label off its
    // own edge; the fill is the shape that separates one button from the next.
    b.setPadding(dp(c, 3), dp(c, 6), dp(c, 3), dp(c, 6));
    return b;
  }
  // a quiet button: no fill at all, so it reads as a small glyph rather than a block beside the field
  static Button quietBtn(Context c, String t) {
    Button b = new Button(c);
    b.setText(s(t)); b.setAllCaps(false); b.setTextColor(DIM); b.setTextSize(11);
    b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused}, outline(c, 6));
    s.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
    b.setBackgroundDrawable(s);
    pointerFocus(b);
    b.setPadding(dp(c, 8), 0, dp(c, 8), 0);
    b.setFocusable(true);
    return b;
  }
  // A quiet field: a hairline outline instead of a filled block, and text small enough that the caret is a caret
  // and not a bar across the box. The player's two search boxes use this; the main screen keeps the filled box.
  static void field(Context c, EditText et) {
    et.setBackgroundDrawable(fieldBox(c));
    et.setTextSize(12);
    et.setTextColor(TXT);
    et.setHintTextColor(DIM);
    et.setIncludeFontPadding(false);
    et.setPadding(dp(c, 10), dp(c, 5), dp(c, 8), dp(c, 5));
    et.setMinHeight(0); et.setMinimumHeight(0);
  }
  // One shape for the player header's codec line, used by both engines, so live, movies and series show the same
  // fields and a field an engine cannot report says so instead of disappearing.
  static String shortMime(String m) {
    if (m == null) return "";
    String s = m;
    int i = s.indexOf('/'); if (i >= 0) s = s.substring(i + 1);
    return s;
  }
  static String codecLine(int w, int h, String vmime, String amime, int ch, boolean audioTrack) {
    StringBuilder sb = new StringBuilder(w > 0 && h > 0 ? w + "x" + h : "resolution not reported");
    sb.append("  ").append(vmime.length() == 0 ? "video codec not reported" : vmime);
    if (!audioTrack) sb.append("  no audio track");
    else {
      sb.append("  ").append(amime.length() == 0 ? "audio codec not reported" : amime);
      if (ch > 0) sb.append(" ").append(ch).append("ch");
    }
    return sb.toString();
  }
  static void row(Context c, TextView t) {
    t.setTextSize(16); t.setTextColor(TXT);
    // A row whose name is not Latin used to lay itself out right to left and draw at a different visual size from
    // the rows around it, which reads as "the first row is bigger" on his TV. Every row now starts at the same edge
    // and reads in the same direction, whatever script the name is in; the glyphs themselves still come from the
    // system font, which is the only font the app ships now.
    t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
    t.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
    t.setPadding(dp(c, 14), dp(c, 11), dp(c, 10), dp(c, 11));
    t.setMinHeight(0); t.setMinimumHeight(0);
  }
  // Header buttons share a shape and keep their fill when the remote lands on them.
  static void mark(Button b, boolean current) { headerStyle(b, current, true); }
  static void headerStyle(Button b, boolean current, boolean tab) {
    Context c = b.getContext();
    // The header is filled with the accent, and the code now says so. It used to say SURF2, the dark slate, while his
    // box drew blue: the platform theme (Theme.DeviceDefault.NoActionBar, AndroidManifest:25) supplies the button's
    // look on a TV that skins DeviceDefault, so the colour on screen and the colour in the tree disagreed. The tint list
    // is already cleared in clearButtonTheme, so nothing re-tints this drawable: the fill is explicit now.
    int fill = accent(c);
    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused}, over(rr(c, fill), outline(c)));
    s.addState(new int[]{}, rr(c, fill));
    clearButtonTheme(b);
    b.setBackgroundDrawable(s);
    // White on the accent, and the tab he is on is the bold one: blue on blue would be invisible, and the label has to
    // carry the selection now that the fill is the same accent on every button.
    b.setTextColor(Color.WHITE);
    b.setTypeface(android.graphics.Typeface.DEFAULT, current ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    // 4 dp a side: with the four glyphs on, the row has to fit a 640 dp box whole with every label whole, and this is
    // the third of the four places the room is taken from. 5 dp left the row 6 dp too wide in the all-accounts scope.
    // 2 dp a side, not 5: with the glyphs on, the row must fit a 640 dp box whole and every label whole, and the
    // labels' own padding is the third of the four places the room is taken from. 2 dp still keeps a label off its
    // own edge; the fill is the shape that separates one button from the next.
    b.setPadding(dp(c, 3), dp(c, 6), dp(c, 3), dp(c, 6));
    noGlow(b);
  }
  // A text field with a small button beside it (search clear, password show/hide). An EditText eats
  // the left and right keys for the cursor, so on a remote the button is only reachable when the
  // cursor happens to sit at the end of the text. This hands focus over at the edge and back.
  // extra, when given, gets the key events first (the search boxes use it to ask for the keyboard).
  static void sideField(final EditText et, final Button b, final View.OnKeyListener extra) {
    et.setOnKeyListener(new View.OnKeyListener() { public boolean onKey(View v, int k, android.view.KeyEvent e) {
      if (extra != null && extra.onKey(v, k, e)) return true;
      if (e.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
      if (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && et.getSelectionEnd() >= et.getText().length()) { b.requestFocus(); return true; }
      return false;
    } });
    b.setOnKeyListener(new View.OnKeyListener() { public boolean onKey(View v, int k, android.view.KeyEvent e) {
      if (e.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
      if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT) { et.requestFocus(); et.setSelection(et.getText().length()); return true; }
      return false;
    } });
  }
  static void style(Context c, ListView l) {
    l.setSelector(rowFocus(c));
    pointerRows(l);
    l.setDivider(new ColorDrawable(Color.rgb(34, 38, 47))); l.setDividerHeight(1);
    l.setFastScrollEnabled(true);
    l.setScrollingCacheEnabled(false);
    l.setCacheColorHint(Color.TRANSPARENT);
  }
  static LinearLayout.LayoutParams lp(Context c, int w, int h, float wt, int margin) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, wt);
    int m = dp(c, margin); p.setMargins(m, m, m, m);
    return p;
  }
  // search box with an X (clear) button on the right, visible only while there is text; X is DPAD/mouse/touch reachable
  static LinearLayout searchRow(final Context c, final EditText et) { return searchRow(c, et, false); }
  // quiet: the same row with a bare glyph for the clear button, for a field that is only a hairline outline
  static LinearLayout searchRow(final Context c, final EditText et, boolean quiet) {
    LinearLayout r = new LinearLayout(c); r.setGravity(Gravity.CENTER_VERTICAL);
    r.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
    final Button x = quiet ? quietBtn(c, "\u2715") : btn(c, "\u2715");
    if (quiet) { x.setMinimumWidth(dp(c, 32)); x.setMinimumHeight(dp(c, 28)); }
    else { x.setMinimumWidth(dp(c, 44)); x.setMinimumHeight(dp(c, 40)); }
    x.setVisibility(et.getText().length() > 0 ? View.VISIBLE : View.GONE);
    x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { et.setText(""); showIme(et); } });
    // a box that already has focus does not always open the keyboard, so OK and Enter ask for it explicitly
    et.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showIme(et); } });
    sideField(et, x, new View.OnKeyListener() { public boolean onKey(View v, int k, android.view.KeyEvent e) {
      if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && (k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) showIme(et);
      return false;
    } });
    et.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
      public void onTextChanged(CharSequence s, int a, int b, int d) { }
      public void afterTextChanged(android.text.Editable e) { x.setVisibility(e.length() > 0 ? View.VISIBLE : View.GONE); }
    });
    r.addView(x, new LinearLayout.LayoutParams(-2, -2));
    // drawn at its own size, but a finger gets 48 dp to hit it
    touchPad(r, x, 10, 10, 8);
    return r;
  }
  // ask for the on-screen keyboard explicitly. The first request can be lost while the window is still settling,
  // so it is repeated twice. Never fires just because DPAD focus landed on the box (that would pop up while scrolling).
  static void showIme(final EditText et) {
    if (et == null) return;
    et.requestFocus();
    final android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) et.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    if (im == null) { toast(et.getContext(), "No keyboard service on this device"); return; }
    boolean none = false;
    try { java.util.List<android.view.inputmethod.InputMethodInfo> l = im.getInputMethodList(); none = (l == null || l.isEmpty()); } catch (Throwable t) { }
    if (none) { toast(et.getContext(), "No keyboard app is installed on this device"); return; }
    im.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    Runnable again = new Runnable() { public void run() { if (et.hasFocus()) im.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT); } };
    h.postDelayed(again, 150);
    h.postDelayed(again, 500);
  }
  // "today 21:40", "yesterday 09:05", or "3 Dec 21:40"
  // Date labels are built once per timestamp. The list asks for the same ones on every bind and every republish, and
  // each label used to build two Calendars and a String.format. The cache is dropped when the day changes, because
  // "today" and "yesterday" only mean what they mean for one day.
  private static final java.util.HashMap<Long, String> whenCache = new java.util.HashMap<>();
  private static int whenDay = Integer.MIN_VALUE;
  static String whenLabel(long t) {
    if (t <= 0) return "";
    java.util.Calendar n = java.util.Calendar.getInstance();
    int day = n.get(java.util.Calendar.YEAR) * 1000 + n.get(java.util.Calendar.DAY_OF_YEAR);
    synchronized (whenCache) {
      if (day != whenDay) { whenCache.clear(); whenDay = day; }
      String hit = whenCache.get(t);
      if (hit != null) return hit;
    }
    java.util.Calendar c = java.util.Calendar.getInstance();
    c.setTimeInMillis(t);
    String hm = String.format("%02d:%02d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE));
    String s;
    if (c.get(java.util.Calendar.YEAR) == n.get(java.util.Calendar.YEAR) && c.get(java.util.Calendar.DAY_OF_YEAR) == n.get(java.util.Calendar.DAY_OF_YEAR)) s = "today " + hm;
    else {
      n.add(java.util.Calendar.DAY_OF_YEAR, -1);
      if (c.get(java.util.Calendar.YEAR) == n.get(java.util.Calendar.YEAR) && c.get(java.util.Calendar.DAY_OF_YEAR) == n.get(java.util.Calendar.DAY_OF_YEAR)) s = "yesterday " + hm;
      else s = new java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(c.getTime()) + " " + hm;
    }
    synchronized (whenCache) { if (whenCache.size() > 512) whenCache.clear(); whenCache.put(t, s); }
    return s;
  }
  // Anything a person can read on this screen goes through here first. A panel line, a note or a toast that carried an
  // address carried his username and password with it, because our addresses have both in the path. Every "http..."
  // in a string becomes scheme://host:port, the same shape ReportLog.redact gives the report, so the two can never
  // disagree about what is safe to show.
  static String scrubUrls(String s) {
    if (s == null || s.length() == 0) return s;
    String t = s;
    int guard = 0;
    int at = schemeStart(t, 0);
    while (at >= 0 && guard++ < 40) {
      int end = at;
      while (end < t.length() && !Character.isWhitespace(t.charAt(end)) && t.charAt(end) != '"' && t.charAt(end) != '\'') end++;
      String raw = t.substring(at, end);
      String clean;
      try { clean = com.egymayor.tv.ReportLog.redact(raw); } catch (Throwable th) { clean = ""; }
      if (clean.length() == 0) clean = "(address)";
      t = t.substring(0, at) + clean + t.substring(end);
      at = schemeStart(t, at + clean.length());
    }
    return t;
  }

  /** The start of the next "scheme://" token at or after {@code from}, whatever the scheme is: an error string can carry
   *  rtsp, rtmp or anything else, and every one of them can hold a username and password after the host. */
  private static int schemeStart(String t, int from) {
    int i = t.indexOf("://", Math.max(0, from));
    if (i <= 0) return -1;
    int b = i;
    while (b > 0 && (Character.isLetterOrDigit(t.charAt(b - 1)) || t.charAt(b - 1) == '+' || t.charAt(b - 1) == '-' || t.charAt(b - 1) == '.')) b--;
    // a scheme is letters first; anything else before the "://" is not one, so leave the text alone
    if (b >= i || !Character.isLetter(t.charAt(b))) return schemeStart(t, i + 3);
    return b;
  }
  static void toast(Context c, String s) { Toast.makeText(c, scrubUrls(s), Toast.LENGTH_LONG).show(); }

  static int[] engineCodes() {
    java.util.ArrayList<Integer> l = new java.util.ArrayList<>();
    if (MpvEng.AVAILABLE) l.add(4);
    l.add(1);
    if (VlcEng.AVAILABLE) l.add(2);
    l.add(0); l.add(3);
    int[] r = new int[l.size()]; for (int k = 0; k < r.length; k++) r[k] = l.get(k); return r;
  }
  static String[] engineNames() {
    int[] c = engineCodes(); String[] r = new String[c.length];
    for (int k = 0; k < c.length; k++) r[k] = c[k] == 4 ? "mpv" : c[k] == 0 ? "Built-in (basic)" : c[k] == 1 ? "Media3" : c[k] == 2 ? "VLC" : "External player (VLC / MX Player app)";
    return r;
  }
  static int enginePos(int code) { int[] c = engineCodes(); for (int i = 0; i < c.length; i++) if (c[i] == code) return i; return 0; }
  static String codecName(String mime) {
    if (mime == null) return "unknown";
    String m = mime.toLowerCase();
    if (m.contains("dvhe") || m.contains("dvh1")) return "Dolby Vision / HEVC";
    if (m.contains("hev1") || m.contains("hvc1") || m.contains("hevc")) return "HEVC (H.265)";
    if (m.contains("avc")) return "H.264";
    if (m.contains("vp09") || m.contains("vp9")) return "VP9";
    if (m.contains("av01")) return "AV1";
    if (m.contains("mp4a")) return "AAC";
    if (m.contains("mp4v")) return "MPEG-4";
    if (m.contains("h263") || m.contains("s263")) return "H.263";
    if (m.contains("mp2v") || m.contains("mpeg2")) return "MPEG-2";
    if (m.contains("ec-3") || m.contains("eac3")) return "E-AC3";
    if (m.contains("ac-3") || m.contains("ac3")) return "AC3";
    if (m.contains("dts")) return "DTS";
    if (m.contains("true-hd") || m.contains("truehd") || m.contains("mlp")) return "TrueHD";
    if (m.contains("opus")) return "Opus";
    if (m.contains("vorbis")) return "Vorbis";
    if (m.contains("flac")) return "FLAC";
    if (m.contains("alac")) return "ALAC";
    if (m.contains("g711")) return "G.711";
    if (m.contains("mpeg")) return "MP3";
    return mime.replace("video/", "").replace("audio/", "");
  }
  static boolean lowRam(Context c) {
    try { ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE); return am.isLowRamDevice() || am.getMemoryClass() <= 96; } catch (Throwable t) { return false; }
  }
  // The size he picks is the size that is used. A low-memory box used to be forced to Small in here while the
  // settings screen still showed his own choice, so the screen said one thing and the player did another.
  static int bufMode(Context c) { int b = Store.sp(c).getInt("buf", -1); return b < 0 || b > 2 ? 1 : b; }
  static boolean bufAuto(Context c) { int b = Store.sp(c).getInt("buf", -1); return b < 0 || b > 2; }
  // The profile a stream starts on. Auto starts Small, unless this account has had to step up twice, in which case
  // it starts where it last settled: one bad night does not pin a good line to a big buffer. A manual pick wins.
  static int bufStart(Context c, String acct) {
    int b = Store.sp(c).getInt("buf", -1);
    if (b >= 0 && b <= 2) return b;
    String k = "bufauto_" + (acct == null ? "" : acct);
    int lvl = Store.sp(c).getInt(k, 0), n = Store.sp(c).getInt(k + "_n", 0);
    return n >= 2 && lvl >= 0 && lvl <= 2 ? lvl : 0;
  }
  static void bufStepUp(Context c, String acct, int lvl) {
    if (!bufAuto(c)) return;
    String k = "bufauto_" + (acct == null ? "" : acct);
    int n = Math.min(99, Store.sp(c).getInt(k + "_n", 0) + 1);
    Store.sp(c).edit().putInt(k, Math.max(0, Math.min(2, lvl))).putInt(k + "_n", n).apply();
  }
  // A stream that never stalled lets the account forget its bad nights, so the memory decays instead of pinning.
  // Auto-play of the next episode, per account. On unless he turned it off from the player's actions menu.
  // Match the screen's refresh rate to the content (24/25/50/60), where the box offers such a mode.
  static boolean fpsMatch(Context c) { return Store.sp(c).getBoolean("fpsmatch", true); }
  static boolean autoNext(Context c, String acct) { return Store.sp(c).getBoolean("autonext_" + (acct == null ? "" : acct), true); }
  static void setAutoNext(Context c, String acct, boolean on) { Store.sp(c).edit().putBoolean("autonext_" + (acct == null ? "" : acct), on).apply(); }
  static void bufClean(Context c, String acct) {
    if (!bufAuto(c)) return;
    String k = "bufauto_" + (acct == null ? "" : acct);
    if (Store.sp(c).getInt(k + "_n", 0) != 0) Store.sp(c).edit().remove(k).putInt(k + "_n", 0).apply();
  }
  static boolean diagOn(Context c) {
    android.content.SharedPreferences sp = Store.sp(c);
    if (!sp.contains("diagv") && sp.contains("diag")) sp.edit().putInt("diagv", sp.getBoolean("diag", true) ? 1 : 0).apply();
    return sp.getInt("diagv", -1) != 0;
  }
  // account name tag, only in the all-accounts view with more than one account
  static String acctTag(Context c, Item it) {
    if (it.acct == null || it.acct.length() == 0) return "";
    if (!Store.activeId(c).equals(Store.ALL) || Store.accounts(c).size() < 2) return "";
    Account a = Store.byId(c, it.acct);
    return a == null || a.name == null ? "" : a.name;
  }
  // all-accounts view: a category id carries its account in front of it, so two servers' "Sport" stay two rows
  // with their own counts instead of collapsing into one row that belongs to neither
  static final char QSEP = '\u0001';
  static String qcat(String acct, String cat) { return acct + QSEP + cat; }
  // history and favourites keep the plain category name: an entry written while all accounts were showing still
  // reads correctly when one account is selected later
  static String plainCat(String cat) {
    if (cat == null) return "";
    int i = cat.lastIndexOf(QSEP);
    return i < 0 ? cat : cat.substring(i + 1);
  }
  static boolean wideList(Context c) { return Store.sp(c).getInt("widelist", -1) == 1; }
  // One place for how much of its container a category column takes, so every screen with one matches and a screen
  // added later cannot drift. 35, as a plain percentage of the width: his words were "Make it percentages", so there is
  // no measurement of the longest name, no ceiling and no floor beyond the percentage itself. 30 cut "(3)", "1080I" and
  // the Arabic names on his box. The wide-list mode keeps its own share, because that is a mode he chose, not this rule.
  static final int CAT_NORMAL = 35, CAT_WIDE = 18;
  static int catWeight(Context c) { return wideList(c) ? CAT_WIDE : CAT_NORMAL; }
  // what each size settles at: the picture starts on the same threshold for all three (Eng.java, startMs),
  // these are the cushions the loader fills to in the background afterwards, the same number for live and files
  static final String[] VDEC = {"Automatic", "Hardware only", "Software only"};
  static Runnable sectionClearRun;   // what Settings' clear row runs: the section he is on, set by MainActivity
  static final String[] BUF = {"Small (15 s)", "Normal (25 s)", "Large (40 s)"}, AUD = {"Auto (recommended)", "Software where available", "Hardware preferred"}, PRE = {"Auto", "Always", "Off"}, POST = {"Off", "Only when idle", "Always"}, ONOFF = {"Off", "On"};
  // A stored choice is read back as an index into AUD/PRE, so it is clamped here once: a preferences file that
  // came back from a backup or an older build with 5 in it used to crash Settings on open with an index error.
  static int amodeCur(Context c) { int m = Store.sp(c).getInt("amodepref", 0); return m < 0 || m > 2 ? 0 : m; }
  static int preCur(Context c) { int p = Store.sp(c).getInt("precheck", 0); return p < 0 || p > 2 ? 0 : p; }
  static String formCur(Context c) {
    int v = Store.listForm(c);
    return v < 0 || v >= Store.FORMS.length ? "Auto" : Store.FORMS[v][0];
  }
  /** True for a film or episode whose container the built-in player cannot be trusted with (MKV, AVI, TS, M2TS carry
   *  AC3, DTS or HEVC, none of which that player decodes). The catalogue says so on the row, so the player it will open
   *  on is never a surprise. */
  static boolean media3Only(Item it) {
    if (it == null || "live".equals(it.kind)) return false;
    String e = it.ext == null ? "" : it.ext.toLowerCase(java.util.Locale.US);
    return e.equals("mkv") || e.equals("avi") || e.equals("ts") || e.equals("m2ts");
  }

  static String bufCur(Context c) { int b = Store.sp(c).getInt("buf", -1); return b < 0 || b > 2 ? "Auto (adaptive)" : BUF[b]; }
  static String postCur(Context c) { int m = Store.sp(c).getInt("pmode", -1); return m < 0 ? "Auto (only when idle)" : POST[Math.min(2, m)]; }
  static String diagCur(Context c) { diagOn(c); int d = Store.sp(c).getInt("diagv", -1); return d < 0 ? "Auto (on)" : d == 1 ? "On" : "Off"; }
  static String wideCur(Context c) { int w = Store.sp(c).getInt("widelist", -1); return w < 0 ? "Auto (normal)" : w == 1 ? "Wide" : "Normal"; }
  static String playerCur(Context c) {
    int e = Store.savedEngine(c);
    return e < 0 ? "Auto (Media3, Built-in where it is needed)" : engineNames()[enginePos(e)];
  }
  static void confirm(Activity a, String msg, final Runnable yes) { confirm(a, msg, "Yes, clear", yes); }
  static void confirm(Activity a, String msg, String yesLabel, final Runnable yes) {
    AlertDialog d = U.dlg(new AlertDialog.Builder(a).setMessage(msg)
      .setPositiveButton(yesLabel, new DialogInterface.OnClickListener() { public void onClick(DialogInterface dd, int w) { yes.run(); } })
      .setNegativeButton("Cancel", null).show());
    d.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();   // focus on Cancel (safe default on a TV remote)
  }
  // Clear watch history: each section opens a tick list of its own entries, all ticked, so clearing everything
  // is just leaving every tick on. Everything (all three sections at once) keeps its yes/no confirm.
  static void clearHistoryDialog(final Activity a, final ArrayAdapter<String> ad) {
    final List<Item> hist = Store.histAll(a), live = Store.liveHist(a);
    int nm = 0, ns = 0;
    for (Item it : hist) { if (it.kind.equals("movie")) nm++; else if (it.kind.equals("ep")) ns++; }
    final String[] names = {"Live (" + live.size() + ")", "Movies (" + nm + ")", "Series (" + ns + ")", "Everything"}, kinds = {"live", "movie", "ep", "all"};
    U.dlg(new AlertDialog.Builder(a).setTitle("Clear watch history").setItems(names, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, final int w) {
      if (w < 3) { pickHistory(a, ad, kinds[w]); return; }
      confirm(a, "Clear all watch history?\nEvery resume position and watched mark is removed, for all three sections. Favorites, accounts and settings stay.", "Clear", new Runnable() { public void run() {
        int n = Store.clearHistory(a, "all"); toast(a, "Cleared all history (" + n + " entries)"); refresh(a, ad);
        if (a instanceof MainActivity) ((MainActivity) a).applyFilter();
      } });
    } }).setNegativeButton("Close", null).show());
  }
  // the tick list for one section: what he actually watched there, every row ticked, so OK toggles one entry
  static void pickHistory(final Activity a, final ArrayAdapter<String> ad, final String kind) {
    final List<Item> all = new ArrayList<>();
    if (kind.equals("live")) all.addAll(Store.liveHist(a));
    else for (Item it : Store.histAll(a)) if (it.kind.equals(kind)) all.add(it);
    String sec = kind.equals("live") ? "Live" : kind.equals("movie") ? "Movies" : "Series";
    if (all.isEmpty()) { toast(a, "No " + sec + " watch history to clear"); return; }
    final String[] labels = new String[all.size()];
    for (int i = 0; i < labels.length; i++) {
      Item it = all.get(i);
      labels[i] = it.kind.equals("live") ? it.name + "   " + whenLabel(it.when)
               : it.kind.equals("ep") ? (it.sname.length() > 0 ? it.sname : it.name) + "  (series)" : it.name;
    }
    boolean[] on = new boolean[labels.length];
    for (int i = 0; i < on.length; i++) on[i] = true;   // everything ticked: clearing all is leaving them all on
    final AlertDialog d = U.dlg(new AlertDialog.Builder(a)
      .setTitle("Clear watch history for " + sec)
      .setMessage("OK ticks or unticks a line.")
      .setMultiChoiceItems(labels, on, null)
      .setPositiveButton("Clear selected", null).setNeutralButton("Untick all", null).setNegativeButton("Cancel", null).show());
    final ListView lv = d.getListView();
    d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      boolean allOn = lv.getCheckedItemCount() == labels.length;
      for (int i = 0; i < labels.length; i++) lv.setItemChecked(i, !allOn);
      ((Button) v).setText(allOn ? "Tick all" : "Untick all");
    } });
    d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      final List<Item> pick = new ArrayList<>();
      for (int i = 0; i < labels.length; i++) if (lv.isItemChecked(i)) pick.add(all.get(i));
      if (pick.isEmpty()) { toast(a, "Nothing selected, every line is unticked"); return; }
      d.dismiss();
      final boolean everything = pick.size() == all.size();
      String msg = everything
        ? "Clear all " + sec + " watch history?\nResume positions and watched marks are removed" + (kind.equals("live") ? ", and the dead channel marks are reset too" : "") + ". Favorites, accounts and settings stay."
        : "Remove " + pick.size() + (pick.size() == 1 ? " entry" : " entries") + " from " + sec + " history?\nTheir resume positions and watched marks are removed. A series takes all its episodes with it. Favorites, accounts and settings stay.";
      confirm(a, msg, "Clear", new Runnable() { public void run() {
        int n = everything ? Store.clearHistory(a, kind) : Store.removeHistory(a, pick);
        toast(a, "Cleared " + n + (n == 1 ? " entry" : " entries") + " from " + sec + " history");
        refresh(a, ad);
        if (a instanceof MainActivity) ((MainActivity) a).applyFilter();
      } });
    } });
  }
  static String[] settingLabels(Context a) {
    android.content.SharedPreferences sp = Store.sp(a);
    return new String[]{
      "Default player: " + playerCur(a),
      "Buffer size (not Live): " + bufCur(a),
      "Decoder mode (not Live): " + AUD[amodeCur(a)],
      "Server pre-check: " + PRE[preCur(a)],
      "Posters: " + postCur(a),
      "Diagnostics text while loading: " + diagCur(a),
      "List width: " + wideCur(a),
      "Theme colors: " + ACCENT_NAMES[accentPos(a)],
      "Manage accounts...",
      "Hidden categories: " + Store.hiddenCount(a) + (Store.hiddenCount(a) > 0 ? "  (OK to unhide all)" : ""),
      "Dead channel marks: " + Store.deadCount(a) + (Store.deadCount(a) > 0 ? "  (OK to reset)" : ""),
      "Clear watch history...",
      Updater.enabled() ? "Check for updates (installed " + Updater.curName(a) + ")" : "Updates: not set up",
      "Clear cache...",
      "Remote keys...",
      "Corner preview (live channels): " + (Store.sp(a).getBoolean("preview", true) ? "On" : "Off"),
      "History and favourites: export / import...",
      "Match screen refresh rate: " + (fpsMatch(a) ? "On" : "Off"),
      "Reset all settings...", "Send report", "Reload server list...",
      "Video decoder (not Live): " + VDEC[Store.vdecDefault(a)],
      "Clear this section's history and favourites...",
      "Level match across channels: " + (Store.normOn(a) ? "On" : "Off")};
  }
  // the remote keys are not written anywhere on screen, so list them here
  // Settings > Clear cache...: wipes the poster cache and the cached channel lists, then says how much it freed.
  // It sits between the update check and the remote keys list, away from Clear watch history.
  static void clearCacheDialog(final Activity a, final ArrayAdapter<String> ad) {
    File cd = a.getCacheDir();
    long before = 0;
    File pdir = new File(cd, "p");
    File[] pf = pdir.listFiles(); if (pf != null) for (File f : pf) before += f.length();
    final java.util.List<File> lists = new java.util.ArrayList<File>();
    File[] cf = cd.listFiles();
    if (cf != null) for (File f : cf) if (Api.catalogueFile(f)) { lists.add(f); before += f.length(); }
    final long dbBefore = CatDb.bytes(a);
    before += dbBefore;
    final long was = before;
    confirm(a, "Clear the cached posters and channel lists?\nAccounts, favorites and watch history are kept. The lists are downloaded again when needed.", "Clear cache", new Runnable() { public void run() {
      Img.clearCache(a);
      for (File f : lists) f.delete();
      CatDb.clearAll(a);
      long after = Img.cacheBytes(a) + CatDb.bytes(a);
      for (File f : lists) if (f.exists()) after += f.length();
      long freed = Math.max(0, was - after);
      String how = freed >= 1048576 ? String.format(java.util.Locale.US, "%.1f MB", freed / 1048576f) : (freed / 1024) + " KB";
      U.dlg(new AlertDialog.Builder(a).setTitle("Cache cleared").setMessage(freed <= 0 ? "There was nothing to clear." : "Freed " + how + ".\nChannel lists will be downloaded again the next time they are needed.").setPositiveButton("Close", null).show());
      refresh(a, ad);
    } });
  }
  static void keysDialog(Activity a) {
    String t = "OK: open or play (a second OK on the playing item opens it full screen)\n"
      + "Long-press OK: add or remove a favorite\n"
      + "MENU: favorites in the lists, the action menu in the player\n"
      + "BLUE: channel or episode list   RED: audio   GREEN: subtitles   YELLOW: aspect\n"
      + "Numbers: jump to that channel number\n"
      + "LAST CHANNEL: previous channel\n"
      + "Live: Up/Down change channel. Left/Right change channel too, until the overlay is up, then they move between the buttons\n"
      + "Movies and episodes: Left/Right seek while the overlay is hidden, and move between the buttons once it is up\n"
      + "OK presses the control in focus. CH+ / CH- and the numbers change channel too\n"
      + "Back: one level up, closes the corner preview, leaves the player";
    U.dlg(new AlertDialog.Builder(a).setTitle("Remote keys").setMessage(t).setNegativeButton("Close", null).show());
  }
  static void refresh(final Activity a, final ArrayAdapter<String> ad) {
    if (a instanceof BaseActivity) ((BaseActivity)a).holdPointerFocusUntilMove();
    String[] all = settingLabels(a);
    // the rows are already on screen: only their text changes, so nothing is rebuilt and nothing jumps
    for (int i = 0; i < settingRows.size() && i < all.length; i++) {
      Button b = settingRows.get(i);
      if (b != null) b.setText(s(all[i]));
    }
    // the screen behind the dialog follows every change at once, including after a reset: the list, the grid and
    // the poster size, the column widths, and whether the corner preview column is in use
    if (a instanceof MainActivity) {
      MainActivity m = (MainActivity) a;
      m.postersOn = Img.enabled(a);
      m.applyWidths(); m.applyView(); m.applyPreviewPad();
    }
  }
  // Every choice that lives in Settings, plus what the player remembers per channel. Deliberately NOT here:
  // accounts and logins (accts, active), favourites (favs), watch history (hist, lhist), resume positions and
  // durations (pos_, dur_, wat_, last_), hidden categories (hidcats), dead channel marks (dead_), titles (tit_),
  // the cached lists, the navigation position and the update check state. A reset must never delete his data.
  static final String[] SETTING_KEYS = {
    "engine", "buf", "amodepref", "precheck", "pmode", "posters", "diagv", "diag", "widelist",
    "aspect", "bright", "preview", "grid", "psize", "fpsmatch"
  };
  static void resetSettings(Context c) {
    android.content.SharedPreferences sp = Store.sp(c);
    android.content.SharedPreferences.Editor e = sp.edit();
    for (String k : SETTING_KEYS) e.remove(k);
    for (String k : MainActivity.VIEW_KEYS) e.remove(k);
    // per-channel and per-format memories: which player played a channel, the audio decoder per format, the
    // picture aspect per channel. These are settings the player chose, not his history.
    for (String k : new java.util.ArrayList<String>(sp.getAll().keySet()))
      if (k.startsWith("eng_") || k.startsWith("engsrv_") || k.startsWith("am_") || k.startsWith("asp_") || k.startsWith("autonext_")) e.remove(k);
    e.apply();
  }
  // The settings dialog: two columns of rows instead of one long one. The rows are the same platform rows the
  // single column used, so the height and the text size do not change; the dialog is simply wider and shorter.
  // Left column takes the first half of the list, right column the rest, so the order is unchanged down each side.
  static final List<Button> settingRows = new ArrayList<>();
  // the open settings dialog and the shape it was built in: rotation re-applies its width, or rebuilds it when the
  // one column / two column decision changes
  static AlertDialog settingsDlg;
  // One row per setting, the label and its value in one sentence, wrapped to as many lines as it needs and never
  // cut. Three columns when each can hold the longest label on one line, two when only two can, one otherwise.
  // The rows are split 6 / 5 / 5 at three columns and read down each column in the same order as before.
  // The whole settings grid on one screen, never in a scroller. Columns and text size are chosen together so that
  // the tallest column always fits the height: on a TV never fewer than three columns, more of them when the rows
  // would otherwise be shorter than two lines, and a smaller text size when a label would need a third line.
  // Every row is the shared button shape, focusable and clickable, so the remote, a mouse and touch all work.
  static void settings(final Activity a) {
    final String[] all = settingLabels(a);
    android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
    final int n = all.length;
    int gap = dp(a, 6);
    int dlgW = (int) (dm.widthPixels * 0.75f);        // the dialog is 75% of the screen on every screen
    int inner = dlgW - dp(a, 32);                     // what is left for the columns inside the dialog
    // The chrome around the grid is reserved by name and taken off the screen height first: the 16 dp window inset
    // top and bottom, the title on up to two lines, the Close row with its margins, and the panel's own padding.
    // 200 dp covers all of it with room to spare, so the grid and the footer can never overlap or be clipped, and
    // the grid itself never takes more than 80 percent of the screen either.
    final int chrome = dp(a, 200);
    int avail = Math.min(dm.heightPixels - chrome, (int) (dm.heightPixels * 0.80f));
    boolean wide = widthDp(a) >= 640;                 // a TV or a tablet; a phone drops to fewer columns
    int cols = wide ? 3 : 1, sp = 16, rowH = dp(a, 48);
    android.graphics.Paint pm = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    for (int guard = 0; guard < 60; guard++) {
      pm.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, dm));
      int longest = 0;
      for (String s : all) longest = Math.max(longest, (int) Math.ceil(pm.measureText(s)));
      int colW = (inner - gap * (cols - 1)) / cols;
      int rpc = (n + cols - 1) / cols;
      // the share of the height this many rows gets, but never taller than a comfortable row: a short grid is
      // fine, a clipped one is not
      rowH = Math.min(dp(a, 64), (avail - (rpc - 1) * gap) / Math.max(1, rpc));
      int line = pm.getFontMetricsInt().bottom - pm.getFontMetricsInt().top;
      int twoLines = line * 2 + dp(a, 8);
      // two lines are enough for every label (with a little room for word breaks), and the row can hold them
      boolean labelOk = longest <= colW * 2 - dp(a, 16);
      boolean rowOk = rowH >= twoLines;
      if (labelOk && rowOk) break;
      if (!labelOk && sp > 11) { sp--; continue; }
      if (!rowOk) {
        // a shorter row means fewer rows per column, which means one more column, if the width carries it
        if (cols < 6 && (inner - gap * cols) / (cols + 1) >= dp(a, 170)) { cols++; continue; }
        if (sp > 11) { sp--; continue; }
      }
      break;
    }
    final int rpc = (n + cols - 1) / cols;
    // Two lines are the floor for a row: below that the label is clipped rather than wrapped. The loop above has
    // already widened the grid to six columns by the time that could happen, so the extra height still fits.
    pm.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, dm));
    int lineH = pm.getFontMetricsInt().bottom - pm.getFontMetricsInt().top;
    int floorH = lineH * 2 + dp(a, 8);
    if (rowH < floorH) rowH = floorH;
    int listH = rpc * rowH + (rpc - 1) * gap;
    int[] take = new int[cols];
    for (int i = 0; i < n; i++) take[i % cols]++;
    LinearLayout colsL = new LinearLayout(a);
    colsL.setOrientation(LinearLayout.HORIZONTAL);
    settingRows.clear();
    int at = 0;
    for (int c = 0; c < cols; c++) {
      LinearLayout col = new LinearLayout(a);
      col.setOrientation(LinearLayout.VERTICAL);
      int count = Math.min(take[c], n - at);
      for (int j = 0; j < count; j++) {
        final int idx = at + j;
        Button row = settingRow(a, all[idx], sp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, rowH);
        if (j < count - 1) lp.bottomMargin = gap;
        col.addView(row, lp);
        row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pick(a, null, idx); } });
        settingRows.add(row);
      }
      at += count;
      LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -1, 1);
      if (c < cols - 1) clp.rightMargin = gap;
      colsL.addView(col, clp);
    }
    colsL.setLayoutParams(new ViewGroup.LayoutParams(-1, listH));
    // The grid is bounded to the height it was budgeted, so it can never push the Close row off the screen or run
    // into it: on a TV the grid always fits inside that bound and nothing scrolls, and on a small screen where it
    // genuinely cannot fit the grid scrolls instead of being clipped.
    android.widget.ScrollView sc = new android.widget.ScrollView(a);
    sc.setVerticalScrollBarEnabled(false);
    sc.setFillViewport(false);
    sc.addView(colsL);
    sc.setLayoutParams(new ViewGroup.LayoutParams(-1, Math.min(listH, avail)));
    final AlertDialog d = new AlertDialog.Builder(a).setTitle("Settings \u00b7 " + Updater.versionLabel(a) + " (press OK on a line to change it)")
      .setView(sc).setNegativeButton("Close", null).create();
    settingsDlg = d;
    d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) {
      if (a instanceof BaseActivity) ((BaseActivity)a).holdPointerFocusUntilMove();
      settingRows.clear(); settingsDlg = null;
    } });
    d.show();
    dlg(d);
    try { d.getWindow().setLayout(dlgW, android.view.WindowManager.LayoutParams.WRAP_CONTENT); } catch (Throwable t) { }
    if (!settingRows.isEmpty()) settingRows.get(0).requestFocus();
  }
  // One settings row: the shared button shape, focus ring and all, sized to the grid instead of to its own text.
  // Two lines are allowed and nothing is ever truncated, so a long label wraps rather than losing words.
  static Button settingRow(Context c, String label, int sp) {
    Button b = btn(c, label);
    // The settings tiles are one step lighter than the header buttons (U.SURF3, not U.SURF2), so on the panel they
    // read as separate cards rather than as one dark field. The focus ring is the same one every control uses.
    StateListDrawable tile = new StateListDrawable();
    tile.addState(new int[]{android.R.attr.state_focused}, over(rr(c, SURF3), outline(c)));
    tile.addState(new int[]{}, rr(c, SURF3));
    b.setBackgroundDrawable(tile);
    b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
    b.setSingleLine(false);
    b.setMaxLines(2);
    b.setEllipsize(null);
    b.setHorizontallyScrolling(false);
    b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
    b.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4));
    return b;
  }
  // A rotation must not leave the settings dialog at the old orientation's width: it is 75% of the screen, so the
  // width is simply applied again.
  static void relayoutDialogs(Activity a) {
    AlertDialog d = settingsDlg;
    if (d == null || !d.isShowing()) return;
    // the grid's column count and row height are worked out for the screen it was opened on, so a rotation
    // rebuilds it instead of stretching the old numbers onto a different screen
    try { d.dismiss(); } catch (Throwable t) { }
    try { settings(a); } catch (Throwable t) { }
  }
  // opens the drop-down list of values for one setting
  static void pick(final Activity a, final ArrayAdapter<String> ad, final int pos) {
    final android.content.SharedPreferences sp = Store.sp(a);
    String title; final String[] opts; int cur;
    // An explanation that is worth keeping goes in the message, which wraps to as many lines as it needs and is never
    // cut. A title that carries one gets clipped at the dialog edge, which is how "… T" ended up on screen.
    String note = null;
    if (pos == 19) { ReportExport.offer(a); return; }
    if (pos == 23) {
      boolean on = !Store.normOn(a);
      Store.setNormOn(a, on);
      refresh(a, ad);
      toast(a, on ? "Level match on: the next channel starts at the same level" : "Level match off: every channel plays as it comes");
      return;
    }
    if (pos == 20) {
      // His row for the case the version rule deliberately ignores: take whatever the file says right now, even at
      // the same version or an older one.
      toast(a, "Checking the server file...");
      Servers.forceReload(a, new Runnable() { public void run() {
        int n = 0;
        synchronized (Servers.list) { for (Servers.Server s : Servers.list) n += s.addrs.size(); }
        toast(a, n == 0 ? "No list could be loaded. The one you have is untouched." : "Server list reloaded: " + n + " addresses.");
        refresh(a, ad);
      } });
      return;
    }
    if (pos == 8) { a.startActivity(new android.content.Intent(a, AccountsActivity.class)); return; }
    if (pos == 17) { sp.edit().putBoolean("fpsmatch", !fpsMatch(a)).apply(); refresh(a, ad); return; }
    if (pos == 16) { a.startActivity(new android.content.Intent(a, BackupActivity.class)); return; }
    if (pos == 7) {
      // The accent only: the selected tab, the focus outline, the channel playing in the corner, the dialog highlight
      // and the seek bar. The background and the text colours never move, so nothing can become unreadable.
      final int curA = accentPos(a);
      String[] labels = new String[ACCENT_NAMES.length];
      for (int i = 0; i < labels.length; i++) labels[i] = (i == curA ? "\u25CF " : "") + ACCENT_NAMES[i];
      U.dlg(new AlertDialog.Builder(a)
        .setTitle("Theme colors")
        .setItems(labels, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
          sp.edit().putInt("accent", w).apply();
          // every view reads the accent when it is built, so the screen is rebuilt: no view is left holding the old
          // colour. Same path text size takes.
          if (a instanceof android.app.Activity) ((android.app.Activity) a).recreate();
        } }).show());
      return;
    }
    if (pos == 9) { if (Store.hiddenCount(a) > 0) confirm(a, "Show all hidden categories again?\nNothing else changes.", "Unhide all", new Runnable() { public void run() { Store.clearHidden(a); toast(a, "All categories are visible again"); refresh(a, ad); } }); else refresh(a, ad); return; }
    if (pos == 10) { if (Store.deadCount(a) > 0) confirm(a, "Reset all dead channel marks?\nThey will be tried again.", "Reset", new Runnable() { public void run() { int n = Store.clearDead(a); toast(a, "Reset " + n + " dead channel marks"); refresh(a, ad); } }); else refresh(a, ad); return; }
    if (pos == 11) { clearHistoryDialog(a, ad); return; }
    if (pos == 12) { Updater.check(a, true); return; }
    if (pos == 22) {
      // Clear belongs to the section he is on, and it lives here now instead of one press from Settings in the header.
      // The main screen sets the action; from any other screen the plain history dialog is what it means.
      AlertDialog sd = settingsDlg;
      if (sd != null) { try { sd.dismiss(); } catch (Throwable ignored) { } }
      if (sectionClearRun != null) { Runnable r = sectionClearRun; sectionClearRun = null; r.run(); }
      else clearHistoryDialog(a, ad);
      return;
    }
    if (pos == 21) {
      // The all-channels video decoder: the default every channel starts on. A channel fixed by hand keeps its own
      // choice, which is why both exist.
      U.dlg(new AlertDialog.Builder(a).setTitle("Video decoder (not Live)")
        .setMessage("Live channels play on the built-in player, so this applies to Movies, Series and Quran.")
        .setSingleChoiceItems(VDEC, Store.vdecDefault(a), new DialogInterface.OnClickListener() {
          public void onClick(DialogInterface d, int w) {
            d.dismiss(); Store.setVdecDefault(a, w); toast(a, "Video decoder: " + VDEC[w]); refresh(a, ad);
          } }).setNegativeButton("Close", null).show());
      return;
    }
    if (pos == 13) { clearCacheDialog(a, ad); return; }
    if (pos == 14) { keysDialog(a); return; }
    if (pos == 15) { sp.edit().putBoolean("preview", !sp.getBoolean("preview", true)).apply(); refresh(a, ad); return; }
    if (pos == 18) {
      confirm(a, "Reset every setting to its default?\n\n"
          + "Resets: the player (back to Auto), buffer, decoder mode, server pre-check, posters, diagnostics, list width, "
          + "corner preview, grid, poster size, picture aspect, brightness, and what the player had "
          + "worked out per channel (which engine, which audio decoder, which picture shape).\n\n"
          + "Keeps: your accounts and logins, favourites, watch history, resume positions, hidden categories, dead channel "
          + "marks and the cached lists. Nothing on your server is touched.\n\n"
          + "This cannot be undone.", "Reset settings", new Runnable() { public void run() {
        resetSettings(a);
        toast(a, "All settings are back to their defaults");
        refresh(a, ad);
      } });
      return;
    }
    if (pos == 0) {
      title = "Default player";
      String[] en = engineNames();
      opts = new String[en.length + 1];
      opts[0] = "Auto (Media3, Built-in where it is needed)";
      for (int i = 0; i < en.length; i++) opts[i + 1] = en[i];
      int e = Store.savedEngine(a);
      cur = e < 0 ? 0 : enginePos(e) + 1;
    } else if (pos == 1) {
      title = "Buffer size (not Live)";
      note = "Live channels play on the built-in player, so this applies to Movies, Series and Quran.";
      note = "Auto starts every stream on Small for the fastest start, steps up one size if the stream stalls, and never steps back down inside that stream. It remembers what this account needed and starts there next time after two stalls."
          + (lowRam(a) ? "\nThis TV has little memory, so Small is the safest size to settle at." : "")
          + "\nPick a size to pin it: a manual choice is never changed automatically.";
      opts = new String[]{"Auto (adaptive)", BUF[0], BUF[1], BUF[2]};
      int b = sp.getInt("buf", -1); cur = b < 0 || b > 2 ? 0 : b + 1;
    } else if (pos == 2) { title = "Decoder mode (not Live)"; note = "Live channels play on the built-in player, so this applies to Movies, Series and Quran."; opts = AUD; cur = amodeCur(a); }
    else if (pos == 3) { title = "Server pre-check"; opts = PRE; cur = preCur(a); }
    else if (pos == 4) {
      title = "Posters"; opts = new String[]{"Auto (only when idle)", "Off", "Only when idle", "Always"};
      int m = sp.getInt("pmode", -1); cur = m < 0 ? 0 : Math.min(2, m) + 1;
    } else if (pos == 5) {
      title = "Diagnostics text while loading"; diagOn(a); opts = new String[]{"Auto (on)", "On", "Off"};
      int dv = sp.getInt("diagv", -1); cur = dv < 0 ? 0 : dv == 1 ? 1 : 2;
    } else {
      title = "List width"; opts = new String[]{"Auto (normal)", "Normal", "Wide"};
      int w = sp.getInt("widelist", -1); cur = w < 0 ? 0 : w == 0 ? 1 : 2;
    }
    AlertDialog.Builder bld = new AlertDialog.Builder(a).setTitle(title);
    if (note != null) bld.setMessage(note);
    U.dlg(bld
      .setSingleChoiceItems(opts, cur, new DialogInterface.OnClickListener() { public void onClick(DialogInterface dd, int w) {
        dd.dismiss();
        if (pos == 0) { if (w == 0) sp.edit().putInt("engine", -1).apply(); else Store.setEngine(a, engineCodes()[w - 1]); }
        else if (pos == 1) sp.edit().putInt("buf", w - 1).apply();
        else if (pos == 2) sp.edit().putInt("amodepref", w).apply();
        else if (pos == 3) sp.edit().putInt("precheck", w).apply();
        else if (pos == 4) sp.edit().putInt("pmode", w - 1).apply();
        else if (pos == 5) sp.edit().putInt("diagv", w - 1).apply();
        else sp.edit().putInt("widelist", w - 1).apply();
        refresh(a, ad);
      } }).setNegativeButton("Cancel", null).show());
  }
}
