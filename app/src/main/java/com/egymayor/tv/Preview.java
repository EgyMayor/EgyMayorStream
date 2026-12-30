package com.egymayor.tv;
import android.app.Activity;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;

// Small corner preview: one engine, released or handed off when full playback starts.
// External apps cannot render in this view; keep such previews embedded without changing the saved choice.
class Preview {
  Activity act;
  FrameLayout host, box, video;
  Runnable openAction, backAction;   // OK on the box opens full screen, Left/Up gives the list its focus back
  Runnable layoutAction;             // the main screen gives the preview column its 30% or takes it away again
  TextView title, hint;
  ImageView still;                   // the last frame, held on screen while the decoder moves to the player
  Eng eng;
  // The corner preview keeps its own stopped ExoPlayer between channels, the same way the player does: a zap from
  // one channel to the next costs no new player instance, and an error or a buffer-setting change builds a new one.
  static ExoEng parked;
  static String parkedKey = "";
  Item cur;
  long startPos, startedAt;
  String tunedEngine = "";
  Runnable readoutChanged;
  final Runnable frameWatch = new Runnable() { public void run() {
    if (cur == null || eng == null || failed) return;
    if (eng.frameAtMs() >= startedAt) { if (readoutChanged != null) readoutChanged.run(); }
    else if (android.os.SystemClock.elapsedRealtime() - startedAt < 20000) ui.postDelayed(this, 200);
  } };
  String playbackReadout() {
    if (cur == null || !"live".equals(cur.kind) || eng == null || failed || startedAt <= 0 || eng.frameAtMs() < startedAt) return "";
    String decoder = eng instanceof ExoEng ? ((ExoEng)eng).vdec : null;
    return cur.toString() + " \u00B7 " + (decoder == null || decoder.isEmpty() ? tunedEngine : decoder) + " \u00B7 "
      + String.format(java.util.Locale.US, "%.1f s", (eng.frameAtMs() - startedAt) / 1000f);
  }
  boolean failed;
  int tunedCode = -1;   // the engine code this preview actually chose, so its address and its report agree
  // A preview that gave up on the first engine ended the channel's chance of a picture in the corner. One fallback to
  // the other engine is tried before the preview says it failed, and only once.
  boolean triedOther;
  int tries;                                  // automatic retries after a handover: the old connection may still be closing
  static final Handler ui = new Handler(Looper.getMainLooper());

  static Preview make(Activity a, FrameLayout host) {
    Preview p = new Preview();
    p.act = a;
    p.host = host;
    return p;
  }

  boolean enabled() { return Store.sp(act).getBoolean("preview", true); }
  // the box fills its own 30% column: strip width minus the 6 dp gap on its left and the 12 dp right margin,
  // 16:9, and never more than 40% of the screen width
  static int widthPx(Activity a) {
    int px = a.getResources().getDisplayMetrics().widthPixels;
    int pane = px - U.dp(a, 12);
    int strip = pane * 30 / 100;
    return Math.min(strip - U.dp(a, 18), (int) (px * 0.40f));
  }
  static int heightPx(Activity a) { return widthPx(a) * 9 / 16; }
  boolean isShowing() { return cur != null; }
  Item current() { return cur; }
  long pos() {
    long p = startPos;
    try { if (eng != null && eng.pos() > 0) p = eng.pos(); } catch (Throwable t) { }
    return p;
  }

  void build() {
    if (box != null) return;
    box = new FrameLayout(act);
    box.setBackgroundColor(0xFF000000);
    video = new FrameLayout(act);
    box.addView(video, new FrameLayout.LayoutParams(-1, -1));
    title = new TextView(act); title.setTextColor(Color.WHITE); title.setTextSize(12);
    title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    title.setBackgroundColor(0xAA000000);
    title.setPadding(U.dp(act, 8), U.dp(act, 3), U.dp(act, 8), U.dp(act, 3));
    box.addView(title, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
    hint = new TextView(act); hint.setTextColor(Color.WHITE); hint.setTextSize(11); hint.setGravity(Gravity.CENTER);
    hint.setBackgroundColor(0x99000000);
    hint.setPadding(U.dp(act, 4), U.dp(act, 2), U.dp(act, 4), U.dp(act, 2));
    box.addView(hint, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    // the box takes focus so OK and Play reach it: on a TV remote a non-focusable overlay swallows nothing and
    // OK goes to the list instead, which is why pressing the preview did nothing for him
    box.setFocusable(true); box.setClickable(true);
    box.setContentDescription("Preview: open the channel");   // the box is the only thing to read on the whole pane
    box.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (openAction != null) openAction.run(); } });
    box.setOnKeyListener(new View.OnKeyListener() { public boolean onKey(View v, int k, KeyEvent e) {
      if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
      if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
          || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_BUTTON_A) {
        if (openAction != null) openAction.run();
        return true;
      }
      if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_UP) { if (backAction != null) backAction.run(); return true; }
      return false;
    } });
    box.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean has) {
      // focus is the app's outline, not a fill: the box stays black and gains a 2 dp blue edge while the remote is on it
      if (box != null) box.setBackgroundDrawable(has ? U.over(U.outline(act), new android.graphics.drawable.ColorDrawable(0xFF000000))
                                                     : new android.graphics.drawable.ColorDrawable(0xFF000000));
    } });
    U.pointerFocus(box);
    int w = widthPx(act), hh = w * 9 / 16;
    // top right of whatever host it was given. The main screen hands it the list band, which already starts below
    // the header, so the 8dp here is only a gap from the top of that band, never a way to reach the header.
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, hh, Gravity.TOP | Gravity.RIGHT);
    lp.rightMargin = U.dp(act, 12);
    lp.topMargin = U.dp(act, 8);
    host.addView(box, lp);
    box.setVisibility(View.GONE);
  }

  // rotation: the box is a share of the screen width, so it is measured again
  void resize() {
    if (box == null) return;
    ViewGroup.LayoutParams lp = box.getLayoutParams();
    if (lp instanceof FrameLayout.LayoutParams) {
      int w = widthPx(act);
      lp.width = w; lp.height = w * 9 / 16;
      box.setLayoutParams(lp);
    }
  }
  void layout() { if (layoutAction != null) layoutAction.run(); }
  void play(Item it) {
    if (it == null || !enabled()) return;
    build();
    clearStill();
    if (cur != null && same(cur, it)) { box.setVisibility(View.VISIBLE); layout(); return; }
    stop();
    cur = it;
    failed = false;
    tries = 0;
    triedOther = false;      // a new channel gets its own fallback
    startPos = it.kind.equals("live") ? 0 : Store.pos(act, Store.key(it));
    if (startPos < 10000) startPos = 0; else startPos = Math.max(0, startPos - 3000);
    title.setText(U.s((it.kind.equals("live") ? "Live: " : "") + it.toString()));
    hint.setText("OK again = full screen    Back = close");
    box.setVisibility(View.VISIBLE);
    layout();
    start();
  }

  /**
   * The engine the corner preview will use, and which of the channel's addresses it will open. One question, answered
   * the way the full screen answers it, so a test can check the pair without a player on screen: {engine code, address
   * index}. The preview used to answer both differently, which is how a channel that plays in full screen failed here.
   */
  static int[] engineAndAddress(android.content.Context act, Item it) {
    String[] urls = Store.urls(act, it);
    int code = PlayerActivity.engineAtOpen(act, it, urls, it != null && "quranradio".equals(it.kind));
    if (code == 3) code = Store.defaultEngine(true);
    return new int[]{code, PlayerActivity.addressFor(code, urls)};
  }
  void start() {
    release();
    if (cur == null) return;
    try {
      // The same question the full screen asks, from the same rule: his stamp, then the playlist-only rule, then the
      // remembered measured rate, then the content default. The preview used to read Store.engine alone, so it skipped
      // every rule the player screen applies - a playlist-only channel went to the built-in player here and to
      // ExoPlayer there, which is exactly a preview that fails on a channel that plays in full screen.
      int code = triedOther ? otherEngine(engineAndAddress(act, cur)[0]) : engineAndAddress(act, cur)[0];
      tunedCode = code;
      tunedEngine = U.engineNames()[U.enginePos(code)];
      if (code == 0) {
        // The hint decides whether our own byte supply may be used at all, and this engine is handed to the player screen
        // when the preview is expanded. It was never set here, so a channel opened from the preview said "not a live
        // channel", ran on the platform player's own connection, and measured nothing.
        BuiltinEng be = new BuiltinEng(act);
        be.liveHint = PlayerActivity.liveHintFor(cur.kind);
        eng = be;
      }
      else if (code == 2) eng = new VlcEng(act);
      else if (code == 4) eng = new MpvEng(act);
      else {
        String want = "L|" + U.bufStart(act, cur.acct) + "|" + ExoEng.amode + (ExoEng.safeMode ? "|s" : "") + "|" + ExoEng.ua;
        ExoEng keep = null;
        if (parked != null) {
          boolean ok = false;
          try { ok = want.equals(parkedKey) && parked.healthy(); } catch (Throwable t) { }
          if (ok) keep = parked;
          else { try { parked.release(); } catch (Throwable t) { } }
          parked = null; parkedKey = "";
        }
        int startMs = PlayerActivity.loadChanBuf(act, cur);
        if (keep != null) { keep.setLiveStartMs(startMs); eng = keep; parkedKey = want; }   // a reused player keeps its key, so the next release can park it again
        else { ExoEng.liveMode = true; ExoEng.bufMode = U.bufStart(act, cur.acct); eng = new ExoEng(act, startMs); parkedKey = want; }
      }
    } catch (Throwable t) {
      fail("preview could not start");
      return;
    }
    video.removeAllViews();
    video.addView(eng.view(), new FrameLayout.LayoutParams(-1, -1));
    final Eng mine = eng;
    String[] urls = Store.urls(act, cur);
    if (urls == null || urls.length == 0 || urls[0] == null || urls[0].trim().isEmpty()) {
      release(); fail("No usable stream address"); return;
    }
    // The address that engine opens, chosen by the same rule the full screen uses - not simply the first one.
    int at = engineAndAddress(act, cur)[1];
    if (at < 0 || at >= urls.length) at = 0;
    String url = urls[at];
    startedAt = android.os.SystemClock.elapsedRealtime();
    ui.postDelayed(frameWatch, 200);
    // The built-in player is started only once its surface exists. Preparing before the surface is there is exactly
    // "Built-in player error 1/-2147483648 at pos 0 ms, no frame yet" on an engine that plays the same stream full
    // screen, where the surface is always up before the player is made.
    if (mine instanceof BuiltinEng) {
      final Eng m = mine;
      final String u = url;
      final long pos = startPos;
      ui.post(new Runnable() { int waited;
        public void run() {
          if (eng != m) return;
          boolean ok = false;
          try { android.view.SurfaceHolder h = ((android.view.SurfaceView) m.view()).getHolder();
                ok = h.getSurface() != null && h.getSurface().isValid(); } catch (Throwable ignored) { }
          if (!ok && waited < 3000) { waited += 50; ui.postDelayed(this, 50); return; }
          previewWhy = ok ? "built-in started on its surface" : "built-in had no surface after 3 s";
          if (hint != null && !ok) hint.setText("Preview: " + previewWhy + ".  OK to open full screen");
          m.play(u, pos, cbFor(m));
        } });
      return;
    }
    mine.play(url, startPos, new Eng.CB() {
      public void onEnd() { }
      public void onError(String m) {
        if (mine != eng) return;
        // A live channel handed back from the full player often fails the first time because the account's one
        // connection is still closing on the server. Two short retries cost nothing and save the channel.
        if (tries < 2) {
          tries++;
          release();
          if (hint != null) hint.setText("Reconnecting the corner preview...");
          final int wait = tries == 1 ? 2500 : 5000;
          final Item want = cur;      // only restart if he is still on this channel: never two connections at once
          ui.postDelayed(new Runnable() { public void run() { if (cur == want) start(); } }, wait);
          return;
        }
        // One fallback before the preview gives up: the other engine gets the channel, which is what the full screen
        // would do rather than leave the corner empty.
        if (!triedOther) {
          triedOther = true;
          int from = tunedCode;
          release();
          if (hint != null) hint.setText("Preview: " + U.engineNames()[U.enginePos(from)] + " could not play it, trying "
              + U.engineNames()[U.enginePos(otherEngine(from))] + "...");
          start();
          return;
        }
        fail(m);
      }
      public void onNote(String m) { }
    });
  }

  // hand the running player to the full-screen player instead of stopping it: same stream, same position,
  // no new connection. Used when he presses OK on the preview.
  // Any engine that can put its running picture on a new surface carries over - the built-in player included, which
  // is what Live runs in the corner. The old rule also demanded that the section's saved engine be Media3, so every
  // Live expansion threw the preview away and opened a second connection: that is the second request he saw.
  // A predicate must not move the picture. This used to call eng.takeView() to test whether a handover was possible,
  // and takeView() builds a new SurfaceView and points the running decoder at it, so merely asking the question took the
  // stream off the preview's surface. Now it asks the engine whether it can survive a new surface without touching it.
  boolean canCarry(Item it) { return eng != null && cur != null && same(cur, it) && eng.canMoveSurface(); }
  void carryToPlayer() {
    if (eng == null || cur == null) { stop(); return; }
    // hold the last frame first: the box and its column stay exactly where they are, showing a still, while the
    // player window comes up and takes the decoder. Without this the panel goes black for the handover.
    freezeFrame();
    PlayerActivity.carried = eng;
    PlayerActivity.carriedItem = cur;
    ui.removeCallbacks(frameWatch); startedAt = 0;
    eng = null; cur = null;
    if (readoutChanged != null) readoutChanged.run();
    if (video != null) video.removeAllViews();
    if (box != null) box.setVisibility(View.VISIBLE);
    layout();
  }
  void clearStill() {
    if (still == null) return;
    android.graphics.drawable.Drawable d = still.getDrawable();
    still.setVisibility(View.GONE);
    still.setImageDrawable(null);
    // the still is a full-size bitmap per handover: free it instead of leaving it to the collector
    if (d instanceof android.graphics.drawable.BitmapDrawable) {
      android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
      if (b != null && !b.isRecycled()) b.recycle();
    }
  }
  /**
   * Copy the preview's surface and WAIT for the bitmap, bounded. PixelCopy answers on the looper it was given, so it is
   * given a background one and this waits on a latch: the main thread stalls for at most maxMs, which is a fraction of
   * the time the black gap was costing, and the frame is in hand before anything is released.
   */
  boolean freezeFrameBlocking(long maxMs) {
    if (android.os.Build.VERSION.SDK_INT < 24 || video == null || video.getChildCount() == 0) return false;
    View v = video.getChildAt(0);
    if (!(v instanceof SurfaceView) || v.getWidth() <= 0 || v.getHeight() <= 0) return false;
    final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
    android.os.HandlerThread ht = new android.os.HandlerThread("pixcopy");
    ht.start();
    final android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(v.getWidth(), v.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
    try {
      android.view.PixelCopy.request((SurfaceView) v, bmp, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
        public void onPixelCopyFinished(int result) {
          if (result == android.view.PixelCopy.SUCCESS) PlayerActivity.carriedStill = bmp;
          else if (!bmp.isRecycled()) bmp.recycle();
          latch.countDown();
        }
      }, new android.os.Handler(ht.getLooper()));
      latch.await(maxMs, java.util.concurrent.TimeUnit.MILLISECONDS);
    } catch (Throwable t) {
      if (!bmp.isRecycled()) bmp.recycle();
    } finally { try { ht.quitSafely(); } catch (Throwable ignored) { } }
    return PlayerActivity.carriedStill != null;
  }

  // a still of what the preview was showing, so no frame between the two windows is left without a picture
  void freezeFrame() {
    try {
      // The still is drawn in this screen's preview box, and the player is a separate window with an opaque background,
      // so the box's still is covered the moment the player comes up. The bitmap is handed to the player as well, to be
      // drawn there until the player's own first frame arrives - that is what keeps a picture on screen through the cut.
      if (still != null) { android.graphics.drawable.Drawable d0 = still.getDrawable();
        if (d0 instanceof android.graphics.drawable.BitmapDrawable) PlayerActivity.carriedStill = ((android.graphics.drawable.BitmapDrawable) d0).getBitmap(); }
      if (box == null) return;
      if (still == null) {
        still = new ImageView(act);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        still.setVisibility(View.GONE);
        box.addView(still, box.indexOfChild(video) + 1, new FrameLayout.LayoutParams(-1, -1));
      }
      if (video == null || video.getChildCount() == 0 || android.os.Build.VERSION.SDK_INT < 24) return;
      View sv = video.getChildAt(0);
      if (!(sv instanceof SurfaceView) || sv.getWidth() <= 0 || sv.getHeight() <= 0) return;
      final android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(sv.getWidth(), sv.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
      android.view.PixelCopy.request((SurfaceView) sv, bmp, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
        public void onPixelCopyFinished(int result) {
          if (result == android.view.PixelCopy.SUCCESS && still != null) {
            // The player window is opaque and covers this box the moment it opens, so the frame that is on screen right
            // now is handed over as well: the player draws it full size until its own first frame, and recycles it then.
            // A copy, not this bitmap, because the still here keeps its own and each side frees what it owns.
            try { PlayerActivity.carriedStill = bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, false); }
            catch (Throwable t) { PlayerActivity.carriedStill = bmp; still.setImageDrawable(null); }
            // the still being replaced is a full screen bitmap of its own: free it before taking the new one
            android.graphics.drawable.Drawable old = still.getDrawable();
            still.setImageBitmap(bmp);
            still.setVisibility(View.VISIBLE);
            if (old instanceof android.graphics.drawable.BitmapDrawable) {
              android.graphics.Bitmap ob = ((android.graphics.drawable.BitmapDrawable) old).getBitmap();
              if (ob != null && ob != bmp && !ob.isRecycled()) ob.recycle();
            }
          } else if (!bmp.isRecycled()) bmp.recycle();   // a failed copy used to leak a full screen bitmap per handover
        }
      }, new android.os.Handler(android.os.Looper.getMainLooper()));
    } catch (Throwable t) { }
  }

  /** The other player for a channel: Media3 when the built-in player failed, the built-in player when Media3 did. */
  static int otherEngine(int code) { return code == 0 ? 1 : 0; }

  /** The preview's own callbacks, one set per attempt: the engine that reports must still be the one on screen. */
  Eng.CB cbFor(final Eng mine) {
    return new Eng.CB() {
      public void onEnd() { }
      public void onError(String m) {
        if (mine != eng) return;
        if (tries < 2) {
          tries++;
          release();
          if (hint != null) hint.setText("Reconnecting the corner preview...");
          final int wait = tries == 1 ? 2500 : 5000;
          final Item want = cur;
          ui.postDelayed(new Runnable() { public void run() { if (cur == want) start(); } }, wait);
          return;
        }
        if (!triedOther) {
          triedOther = true;
          int from = tunedCode;
          release();
          if (hint != null) hint.setText("Preview: " + U.engineNames()[U.enginePos(from)] + " could not play it, trying "
              + U.engineNames()[U.enginePos(otherEngine(from))] + "...");
          start();
          return;
        }
        fail(m);
      }
      public void onNote(String m) { }
    };
  }
  String previewWhy = "";

  void fail(String m) {
    failed = true;
    if (readoutChanged != null) readoutChanged.run();
    // The reason it actually has, in the line itself: the engine it tried and the engine's own words, short. A preview
    // that gave up sooner than the full screen used to say the same thing as one that was refused.
    String why = m == null ? "" : m.trim();
    if (why.length() > 70) why = why.substring(0, 70) + "\u2026";
    if (hint != null) hint.setText("Preview failed on " + (tunedEngine == null ? "the player" : tunedEngine)
        + (why.length() == 0 ? "" : ": " + why)
        + (previewWhy.length() == 0 ? "" : "  [" + previewWhy + "]") + ".  OK to open full screen");
  }

  void release() {
    ui.removeCallbacks(frameWatch);
    startedAt = 0;
    if (readoutChanged != null) readoutChanged.run();
    if (eng != null) {
      Eng o = eng; eng = null;
      if (o instanceof ExoEng) {
        ExoEng e = (ExoEng) o;
        try { e.stop(); } catch (Throwable t) { }
        boolean ok = false;
        try { ok = e.healthy(); } catch (Throwable t) { }
        if (ok && parked == null) parked = e;
        else { try { e.release(); } catch (Throwable t) { } }
      } else { try { o.release(); } catch (Throwable t) { } }
    }
    if (video != null) video.removeAllViews();
  }

  // The parked preview player is only worth keeping while the list is on screen: a backgrounded app holds no decoder.
  static void dropParked() {
    if (parked != null) { try { parked.release(); } catch (Throwable t) { } }
    parked = null; parkedKey = "";
  }
  void stop() {
    release();
    cur = null;
    clearStill();
    if (box != null) box.setVisibility(View.GONE);
    layout();
  }

  /** The live handover, without a surface swap: freeze the picture where it is, let go of the stream, and leave the still
   *  in place while the player window opens on the same address at the live edge. One connection at a time, no second
   *  surface, and the change is covered by the frame that was already on screen. */
  void freezeAndStop() {
    // The copy is waited for before the surface is let go: the frame must exist on screen before the preview stops, or
    // the two frames between the release and the player's own first frame have nothing to show and the cut is black.
    try { if (!freezeFrameBlocking(250)) freezeFrame(); } catch (Throwable ignored) { }
    release();
    cur = null;
    // the still stays: stop() would clear it and show the empty box through the transition
    if (box != null) box.setVisibility(View.VISIBLE);
    layout();
  }

  static boolean same(Item a, Item b) { return a != null && b != null && a.id.equals(b.id) && a.acct.equals(b.acct) && a.kind.equals(b.kind); }
}
