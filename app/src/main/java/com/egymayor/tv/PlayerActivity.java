package com.egymayor.tv;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class PlayerActivity extends BaseActivity {
  static List<Item> items = new ArrayList<>();
  static int start = 0;
  static long startAt = -1;                 // resume position handed over by the corner preview
  static String searchQuery = "";          // the search that started this playback, if any
  static List<Item> searchResults = null;
  static boolean wantNewSearch = false;     // "New search" was picked in the panel: go back to the search box
  Map<String, Integer> livePos;             // acct|id -> position in items, built once per list, not per keystroke
  List<Item> livePosFor;
  static Item backItem = null;              // a live channel handed back to the list, to keep running in the corner preview
  static Item lastPlayed = null;            // the item that was on screen when he left, so the list can refresh its bar
  // Where this playback came from, so leaving the player puts him back there: the Quran view with the same reciter,
  // recitation and surah, or the catalogue tab he was on. It is written at launch and kept in prefs, because the list
  // screen can be rebuilt while the player is open.
  static String origin = "";
  static void setOrigin(Context c, String o) {
    origin = o == null ? "" : o;
    try { Store.sp(c).edit().putString("playerOrigin", origin).apply(); } catch (Throwable ignored) { }
  }
  static String origin(Context c) {
    if (origin != null && origin.length() > 0) return origin;
    try { origin = Store.sp(c).getString("playerOrigin", ""); } catch (Throwable t) { origin = ""; }
    return origin == null ? "" : origin;
  }
  static void clearOrigin(Context c) {
    origin = "";
    try { Store.sp(c).edit().remove("playerOrigin").apply(); } catch (Throwable ignored) { }
  }
  static Item takeBack() { Item it = backItem; backItem = null; return it; }
  static Item peekBack() { return backItem; }
  static boolean fromPreview = false;       // opened by expanding the corner preview
  static Eng carried = null;                // the preview's running player, handed over so expanding costs no reconnect
  static android.graphics.Bitmap carriedStill = null;   // the preview's last frame, drawn here until our own frame arrives
  static Item carriedItem = null;
  int idx, cand, engIdx;
  // One ExoPlayer instance for the session. A stopped engine is parked here and reused for the next stream instead
  // of a new ExoPlayer, renderers, allocator and load control being built per play. It is rebuilt when the engine
  // choice, the live/file mode, the decoder mode or the buffer setting differs, when it reported an error, or after
  // REUSE_MAX streams, which bounds anything that leaks slowly inside the decoder stack.
  // The prepared player: a second ExoPlayer holding the NEXT channel, already prepared, so a tap only has to attach the
  // surface and let the decoder draw. It exists only on a box that has never lost a channel to one (Store.preparedOk).
  static ExoEng readyExo;
  static String readyKey = "";
  static ReadyMp readyMp;      // the built-in player's prepared next channel (see ReadyMp)
  static ExoEng parkedExo;
  static String parkedKey = "";
  static int reusePlays;
  static final int REUSE_MAX = 24;
  // Adaptive buffer. Under Auto a stream starts on Small and steps up one profile per real stall, never down inside
  // the stream. A stall is buffering that lasts 1.5 s after the picture has played, or a read that timed out and
  // never recovered, and one step-up per 15 s, so a single bad patch is one step, not four.
  static final long STALL_MS = 1500, STALL_GAP_MS = 15000;
  static long bufLastStall;
  boolean readyOnce, steppedThis;
  String acct() { return cur == null || cur.acct == null ? "" : cur.acct; }
  final Runnable stallCheck = new Runnable() { public void run() {
    try {
      if (finished || eng == null || !(eng instanceof ExoEng)) return;
      if (!U.bufAuto(PlayerActivity.this)) return;                 // a manual pick is never overridden
      long now = android.os.SystemClock.elapsedRealtime();
      if (now - bufLastStall < STALL_GAP_MS) return;
      ExoEng ex = (ExoEng) eng;
      if (ex.level() >= ex.startLevel()) return;   // never past the profile this engine started on
      if (!ex.stepUp(ex.level() + 1)) return;
      bufLastStall = now; steppedThis = true;
      U.bufStepUp(PlayerActivity.this, acct(), ex.level());
    } catch (Throwable t) { }
  } };
  void armStall() {
    if (!readyOnce || eng == null || !(eng instanceof ExoEng) || !U.bufAuto(this)) return;
    h.removeCallbacks(stallCheck);
    h.postDelayed(stallCheck, STALL_MS);
  }
  // a read that stopped and never came back, as opposed to a server that answered and refused
  boolean looksStalled(String m) {
    String s = m == null ? "" : m.toLowerCase(java.util.Locale.US);
    return s.contains("timeout") || s.contains("timed out") || s.contains("read timed") || s.contains("connection reset")
        || s.contains("unexpected end") || s.contains("source error") || s.contains("ioexception") || s.contains("eof");
  }
  Item cur;
  String[] urls;
  Eng eng;
  FrameLayout root;
  AspectFrame holder;
  TextView infoTv, info2Tv, clockTv;
  String barLine = "", barLine2 = "";
  Button aspBtn;
  static final int DEFAULT_ASPECT = 1;  // Fill
  int aspect = DEFAULT_ASPECT;
  static final String[] ASP = {"Fit", "Fill", "Zoom", "Original", "16:9"};
  LinearLayout top, bottom;
  TextView title, msg, time;
  Slider bar;
  Button engBtn, bufBtn, formBtn, playBtn, speedBtn, listBtn;
  Button cancelBtn;                 // Cancel for the server check, so a dead server is not a wait with no way out
  volatile boolean preCancel;
  boolean warmDone;                 // the next episode's connection has been warmed for this item
  Item lastItem;
  View chColRef;
  IconV bigPlay, chPrev, chNext;
  LinearLayout brightWrap;
  View bottomScrim, volFade, brightFade;   // fades that replace the solid bars and the label shadows
  Slider brightBar;
  TextView brightTv;
  View dimView;
  // Opaque over the surface from the moment a channel opens until that channel draws its first frame. Without it the
  // surface keeps the last frame of the channel before, so a dead channel looks alive.
  View cover;
  Button back60f, fwd60f;
  boolean triedExo = false, triedBuiltin = false, fpsApplied = false;
  static List<Item> allLive;
  EditText catSearch;
  List<String> fullLabels = new ArrayList<>();
  List<String> fullTags = new ArrayList<>();   // all-accounts view: the account name on the row's second line
  List<Object> fullIds = new ArrayList<>();
  ListView side;
  Rows<String> sideAd;
  StringBuilder numBuf = new StringBuilder();
  LinearLayout row;
  TextView seekTv;
  Button infoBtn;
  Button favBtn;
  long seekAccum = 0;
  boolean seekWarned = false, trkApplied = false;
  LinearLayout volWrap;
  View spkHitRef;
  Slider volBarV;
  TextView volTv;
  View spkV;
  Button skL, skR;
  android.media.AudioManager amgr;
  int boostDb = 0;
  android.media.audiofx.LoudnessEnhancer le;
  int leSession = 0;
  boolean boostWarned = false;
  static List<Cat> liveCats;
  LinearLayout sideBox;
  TextView sideHeader;
  LinearLayout leftColRef, rightColRef;
  List<Item> fillList = new ArrayList<>();
  ListView sideL;
  Rows<String> sideLAd;
  List<String> leftLabels = new ArrayList<>();
  List<String> leftTags = new ArrayList<>();
  List<String> leftNames = new ArrayList<>();   // the visible category names, without the count, for the channel header
  EditText chSearch;                            // the channel box: narrows only the channel column, inside the category
  LinearLayout catBoxRow, chBoxRow;
  List<Object> leftIds = new ArrayList<>();   // String cat id (live) or Integer season (series)
  List<Integer> sideMap = new ArrayList<>();  // right-pane row -> index in items
  int leftKind = 0, leftSel = 0;              // 0 none, 1 categories, 2 seasons
  List<String> fullNames = new ArrayList<>();  // labels without the count, for the category search box
  boolean exoSeekFix = false;
  static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
  static int speedIdx = 2;
  // The speed he last chose is kept after the app closes: opening it again comes back at that speed, not at 1x.
  // It is stored as the index into SPEEDS, so a stored value the array no longer has falls back to normal.
  static final String SP_SPEED = "speed";
  static int savedSpeedIdx(android.content.Context c) {
    int v = Store.sp(c).getInt(SP_SPEED, 2);
    return v >= 0 && v < SPEEDS.length ? v : 2;
  }
  static void rememberSpeed(android.content.Context c, int i) {
    if (i < 0 || i >= SPEEDS.length) return;
    Store.sp(c).edit().putInt(SP_SPEED, i).apply();
  }
  // Speed is offered on movies and episodes, and only on the players this app runs itself. The External player is
  // another app, so a Speed row there would be a control that changes nothing.
  static boolean speedOffered(int engineCode, boolean live, boolean radio) {
    return !live && !radio && engineCode != 3;
  }
  /**
   * The engine a stream should open on, before any retry. What last drew for this channel wins; otherwise the stream's
   * own form decides: a .ts channel is what the built-in player plays best and what he uses for live, and an .m3u8 is
   * HLS, which the built-in player handles badly on TV boxes, so ExoPlayer takes it. A manual pick is never overruled
   * (-1 means "not ours to choose").
   */
  /**
   * The engine a stream opens on. His global pick, then his stamped per-type pick, then the content-type default; the
   * stream's own form (a live .m3u8 is HLS, anything else live is what the built-in player plays best) only applies
   * when neither of his choices decided. Nothing the app recorded about this item, this server or a past playback can
   * enter here: an app-written record read as if it were his pick is what put Series, Movies and Quran on the built-in
   * player while the menu said Auto.
   */
  /**
   * The rate above which a live channel goes to ExoPlayer when he has no stamp of his own: 12 Mbit/s. The reason is the
   * cushion arithmetic: 12 Mbit/s is 1.5 MB a second, so a 3 MB start cushion is two seconds of video, and the built-in
   * player's own buffer is what starves first. Below it, Built-in plays a TS channel best and stays his default.
   */
  static final long HEAVY_LIVE_BPS = 12_000_000L;
  /** Why the rule chose this engine, in the player's own words, for the panel and the start line. */
  static String engineWhy = "";
  static int engineAtOpen(android.content.Context c, Item it, String[] urls, boolean radio) {
    int base = Store.engine(c, it, urls);
    if (radio) return base;                                     // Quran radio is live and stays on the built-in player
    // His newest and most specific choice wins: a player picked by hand for this kind of content beats a player chosen
    // for everything, because the "for everything" value is old and silent and was reverting every pick he made in the
    // Player menu. A pick of his always sticks now.
    // A playlist channel goes to ExoPlayer even when he has chosen the built-in player by hand, and it goes there
    // BEFORE any stamped per-type pick is read. It used to sit below that return, so a stamped pick for live took the
    // channel first and the playlist rule never ran - which is how a channel that plays HLS ended up on the platform
    // player with "SOURCE direct URL - the address is a playlist" in the panel. The platform player owns a playlist's
    // connection and exposes no load control; ExoPlayer's does apply to one.
    String firstUrl = urls != null && urls.length > 0 && urls[0] != null ? urls[0].toLowerCase(java.util.Locale.ROOT) : "";
    if (it != null && "live".equals(it.kind) && Store.supportedEngine(1)) {
      // His decision of 19 Dec, which is the rule: a channel that carries a .ts address stays on the built-in player
      // and opens on that address. The playlist rule is only for a channel with no .ts address to try. Reading "any
      // address is a playlist" put every live channel on ExoPlayer, because Store.urls gives an account's channel both
      // forms - the .ts one and the .m3u8 one - so that test was true for all of them.
      boolean anyTs = false, anyPlaylist = false;
      for (int i = 0; urls != null && i < urls.length; i++) {
        String u = urls[i] == null ? "" : urls[i].toLowerCase(java.util.Locale.ROOT);
        if (u.contains(".ts")) anyTs = true;
        else if (u.contains(".m3u8")) anyPlaylist = true;
      }
      // What this channel actually played on last time outranks the address form: a channel that proved itself on
      // Built-in goes back to Built-in even though its address is a playlist, which is his own finding.
      int worked = Store.engineWorked(c, it);
      if (worked >= 0) return worked;
      if (anyTs) {
        // His stamp is supreme: a player he picked for live, or one he picked for everything, opens the channel.
        int byType = Store.engineType(c, it);
        if (byType >= 0) return byType;
        if (Store.savedEngine(c) >= 0) return base;
        // With no stamp of his, a heavy channel goes to ExoPlayer: at 12 Mbit/s and above the built-in player's cushion
        // is under two seconds of video whatever we do with its byte budget, and that is the picture that freezes while
        // the audio plays on. The rate is the one measured on this channel last time it played, so the choice is made
        // before the stream starts and from evidence, never switched during playback.
        // A recorded failure on Media3 outranks the rate, exactly as it does for a playlist-only channel below: a
        // channel that delivered nothing there went to Media3 on the rate alone, every time, because this branch never
        // asked. The answer is Built-in, chosen before the start from what the channel did, not a switch mid-play.
        if (Store.engineFailed(c, it) == 1 && Store.engineWorked(c, it) != 1) {
          engineWhy = "Built-in: Media3 failed on this channel before";
          return 0;
        }
        if (Store.bitrate(c, it) >= HEAVY_LIVE_BPS) { engForContainer = true; return 1; }
        // Live stays on the built-in player, as he has always wanted it: a .ts channel with no stamp of his opens there.
        return 0;
      }
      if (anyPlaylist) {
        // A channel that has failed on Media3 and never played there goes to Built-in, and the line says why. This is a
        // choice made before the stream starts, from a recorded result: nothing switches while it plays.
        if (Store.engineFailed(c, it) == 1) {
          engineWhy = "Built-in: Media3 failed on this channel before";
          return 0;
        }
        engForContainer = true; playlistFirst = true; return 1;
      }
    }
    if (it != null) { int byType = Store.engineType(c, it); if (byType >= 0) return byType; }
    // A FILM whose container the platform player has no parser for goes to ExoPlayer whatever the dropdown says. TS, MKV,
    // AVI and M2TS are exactly what the built-in player sat on: "Still loading", prepared=false, no error, no retry. It
    // is the same shape as the playlist rule above and is named on the panel the same way.
    if (it != null && U.media3Only(it) && Store.supportedEngine(1)) { engForContainer = true; return 1; }
    if (Store.savedEngine(c) >= 0) return base;
    String first = urls != null && urls.length > 0 ? urls[0] : "";
    int byForm = engineForStream(it != null && "live".equals(it.kind), first, -1, true);
    return byForm >= 0 ? byForm : base;
  }
  /**
   * Which address of a live channel an engine opens. One rule for the corner preview and the full screen, so anything
   * that plays in one plays in the other: the .ts address when the channel has one, otherwise the playlist. The
   * preview used to take urls[0] whatever the engine was, and with a playlist first in the list and the built-in player
   * chosen that is a connection the platform player cannot make - which is the "Preview failed" he sent.
   */
  static int addressFor(int code, String[] urls) {
    int ts = -1, hls = -1;
    for (int i = 0; urls != null && i < urls.length; i++) {
      String u = urls[i] == null ? "" : urls[i].toLowerCase(java.util.Locale.ROOT);
      if (ts < 0 && u.contains(".ts")) ts = i;
      else if (hls < 0 && u.contains(".m3u8")) hls = i;
    }
    if (ts >= 0) return ts;
    if (hls >= 0) return hls;
    return 0;
  }
  static int engineForStream(boolean live, String firstUrl, int remembered, boolean auto) {
    if (remembered == 0 || remembered == 1) return remembered;
    if (!auto) return -1;
    if (live && firstUrl != null && firstUrl.length() > 0) {
      return firstUrl.toLowerCase(java.util.Locale.ROOT).contains(".m3u8") ? 1 : 0;
    }
    return Store.defaultEngine(live);
  }
  // How long a player gets before it is swapped: a live zap should be quick, a film may take its time to open.
  static long startDeadlineMs(boolean live) { return live ? 6000 : 12000; }
  // Where a stream starts. A live channel rejoins at the live edge every time it is opened, whatever the corner
  // preview or the last channel left behind - taking that position is what put the old scene on screen. A film starts
  // where the preview handed over, or where it left off.
  static long startPosFor(boolean live, boolean radio, long saved, long handed) {
    if (live || radio) return 0;
    return handed >= 0 ? handed : Math.max(0, saved);
  }


  // The actions menu, built in one place so the order is testable and a row that does not apply is simply absent.
  static java.util.List<String> playerActions(boolean fav, boolean ep, boolean autoNext, boolean speed) {
    java.util.List<String> al = new java.util.ArrayList<>();
    al.add("Channels / episodes"); al.add("Audio track"); al.add("Subtitles"); al.add("Aspect");
    if (speed) al.add("Speed");
    al.add("Player engine"); al.add("Video decoder (this channel)"); al.add("Stream info");
    al.add(fav ? "Remove from favorites" : "Add to favorites");
    al.add("Stop"); al.add("Mute"); al.add("Brightness"); al.add("Sleep timer");
    al.add("Start time on this box");
    if (ep) al.add(autoNext ? "Auto-play next episode: On" : "Auto-play next episode: Off");
    return al;
  }
  Handler h = new Handler(Looper.getMainLooper());
  boolean live, dragging, finished;
  int tick = 0, retries = 0, reconn = 0, okTicks = 0;
  // How many times this channel has been opened and failed since he opened it. The dead verdict is about the channel,
  // not about one attempt on one address, so it takes three of these AND every address tried.
  int liveOpens = 0;
  // How many times the player name has been rotated on this open. His trace: the server refused VLC twice and opened for
  // the browser agent first time, so the name is rotated before the address form is changed.
  int uaRotations = 0;
  boolean audioHintShown = false;
  long lastLivePos = -1, lastLiveMove;
  boolean liveAdvanced, liveEverPlayed, liveRecoveredOnce, liveRetryPending;
  static final long LIVE_STALL_MS = 35000;
  boolean autoSwitched = false;
  boolean manualEng = false;
  boolean autoMode = false;        // "Auto" in the Player dialog: ExoPlayer first, Built-in only if Exo cannot play it
  boolean engRemembered = false;

  boolean amChecked = false, amOk = false, vOk = false;
  boolean radio(){return cur!=null&&"quranradio".equals(cur.kind);}
  int radioReadyMs=-1;
  TextView radioLabel;
  Button audBtn, subBtn, prev, next;
  void updateRadioLabel(){if(radioLabel!=null){radioLabel.setText(radio()?"Quran radio\n"+U.s(cur.name):"");radioLabel.setVisibility(radio()?View.VISIBLE:View.GONE);}}
  void audioWatch() {
    if (!(eng instanceof ExoEng) || startGen != audioGen) return;
    ExoEng ex = (ExoEng) eng;
    String mime = ex.audioMime();
    if (mime != null && !trkApplied) { trkApplied = true; applyTrackMemory(ex); }
    if (mime != null && !amChecked) {
      amChecked = true;
      int sv = Store.sp(this).getInt("am_" + mime, -1);
      if (sv > 0 && sv != ExoEng.amode && Store.sp(this).getInt("amodepref", 0) == 0) { ExoEng.amode = sv; msg.setText("Using the audio decoder that worked before for this format..."); long p = ex.pos(); startEngine(p); return; }
    }
    int st = ex.audioState();
    // The no-picture line must never outlive the fault it named: the moment a frame is proven, it is taken down.
    if (builtinNoFrameSwitch && eng instanceof BuiltinEng && ((BuiltinEng) eng).drawing()
        && msg.getText().toString().startsWith("The built-in player is not drawing")) {
      builtinNoFrameSwitch = false;
      clearSay(); msg.setText("");
    }
    if (st == 1 && !amOk) { amOk = true; if (ExoEng.amode > 0 && mime != null) Store.sp(this).edit().putInt("am_" + mime, ExoEng.amode).apply(); }
    else if (st == 2 && !amOk && Store.sp(this).getInt("amodepref", 0) != 0) { amOk = true; msg.setText("No sound detected. Decoder mode is fixed in Settings; switch it to Auto or use the Player dropdown."); }
    else if (st == 2 && !amOk) {
      long p = ex.pos();
      if (ExoEng.amode == 0 && ExoEng.ffmpegCan(mime)) { ExoEng.amode = 1; msg.setText("No sound detected" + (diagOn() ? " (" + ex.audioDiag() + ")" : "") + ". Trying the software audio decoder (FFmpeg)..."); startEngine(p); return; }
      else { amOk = true; msg.setText("No sound detected" + (diagOn() ? " (" + ex.audioDiag() + ")" : "") + ". Use the Player menu to switch player."); }
    }
    if(radio())return;
    // The codec advice for what the first bytes said, once the picture is up: it never precedes the picture and never
    // stops the stream.
    // Pre-start only, as he asked: never on the preview handover, so the expand path carries no extra line at all.
    if (!adviceShown && firstFrameMs >= 0) { adviceShown = true; if (!fromPreview) showDecoderAdvice(); }
    int vs = ex.videoState();
    if (vs == 1) vOk = true;
    else if (vs == 2 && !vOk) {
      vOk = true;
      say(SAY_PICTURE, "No picture from this player (no frames rendered). Use the Player menu to switch player.");
    }
  }
  // His rule: the picture keeps playing, and a line under it names the problem and offers one tap to Media3. Nothing
  // switches by itself. The built-in player reports its audio codec only after it has prepared, and on a live stream
  // that list fills in once playback has started, so the line appears a second or two after the picture, never before.
  void builtinAudioHint() {
    if (audioHintShown || finished || !live || !(eng instanceof BuiltinEng) || firstFrameMs < 0) return;
    if (builtinNoFrameSwitch) return;      // the picture question comes first: never two lines at once
    BuiltinEng b = (BuiltinEng) eng;
    String mime = b.audioMime();
    if (mime == null || mime.length() == 0) return;          // not reported yet
    if (!BuiltinEng.needsPassthrough(mime)) return;
    if (BuiltinEng.passthroughAvailable(this)) return;       // the receiver takes it: nothing to warn about
    audioHintShown = true;
    if (!say(SAY_PICTURE, "Picture is fine, no sound: this channel's audio is " + mime.toUpperCase(java.util.Locale.US)
        + ", which the built-in player cannot decode. Tap here to play this channel on Media3.")) return;
    msg.setFocusable(true);
    msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      msg.setOnClickListener(null); msg.setFocusable(false);
      engIdx = U.enginePos(1);
      title.setText(U.s(titleStr()));
      startEngine(0);
      showUi();
    } });
    showUi();
  }

  // True if a restart was started. The ticker must then stop using the old engine for this pass.
  View pendingSurface;
  // One surface for the whole player screen. Every engine draws into this one view, the same way the built-in player
  // always has, and SurfaceLease guarantees the outgoing engine lets go before the incoming one binds.
  SurfaceView screen;
  final SurfaceLease lease = new SurfaceLease();
  final class ScreenOwner implements SurfaceLease.Owner {
    final Eng e; final String name;
    ScreenOwner(Eng e, String name) { this.e = e; this.name = name; }
    public void releaseSurface() { try { if (e != null) e.clearSurface(); } catch (Throwable t) { } }
  }
  // Hand the screen's surface to an engine, releasing whoever held it, and say so in the report.
  void bindScreenTo(Eng e, String name) {
    try {
      lease.bind(name, e == null ? null : new ScreenOwner(e, name));
      if (e != null) e.bindScreen(screen);
      android.view.Surface sv = screen == null ? null : screen.getHolder().getSurface();
      ReportLog.note("surface engine=" + name
          + " id=" + (screen == null ? "none" : Integer.toHexString(System.identityHashCode(screen)))
          + " valid=" + (sv != null && sv.isValid())
          + " size=" + (screen == null ? "0x0" : screen.getWidth() + "x" + screen.getHeight()));
    } catch (Throwable t) { }
  }
  final Runnable showSurface = new Runnable() { public void run() {
    try { ReportLog.note("surface shown by the 3 s fallback"); } catch (Throwable ignored) { }
    try { if (pendingSurface != null) { pendingSurface.setVisibility(View.VISIBLE); pendingSurface = null; } } catch (Throwable t) { }
    clearStill();   // our own picture is up: the preview's frozen frame has done its job
  } };
  // The preview's last frame stays on screen until this screen has a frame of its own. Without it the player window, which
  // is opaque, covers the still that the list screen is holding and the cut shows as a black screen with a play button.
  android.widget.ImageView stillView;
  void showCarriedStill(android.view.ViewGroup root) {
    android.graphics.Bitmap b = carriedStill; carriedStill = null;
    if (b == null || b.isRecycled()) return;
    try {
      stillView = new android.widget.ImageView(this);
      stillView.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
      stillView.setImageBitmap(b);
      root.addView(stillView, new android.widget.FrameLayout.LayoutParams(-1, -1));
      stillView.bringToFront();
    } catch (Throwable t) { try { b.recycle(); } catch (Throwable ignored) { } stillView = null; }
  }
  /**
   * Nothing of the previous channel may sit on screen while a different one opens. The surface is never hidden and keeps
   * its last frame until the new stream paints, so a slow open of channel B shows channel A's picture - and coming back
   * to A after B shows whatever was last drawn. The cover goes up for the length of the open and comes down with the
   * first frame (clearStill, from checkStartFrame). It is only ever used when the player was NOT carried: a carried
   * player is the same channel and its picture is the right one.
   */
  /** Is this item a live channel? The one answer both the preview's engine and the player's engine take the byte-supply
   *  hint from, so a channel opened from the preview cannot disagree with one opened from the list. */
  static boolean liveHintFor(String kind) { return kind != null && kind.equals("live"); }
  void clearStill() {
    android.widget.ImageView v = stillView; stillView = null;
    if (v == null) return;
    try {
      android.graphics.drawable.Drawable d = v.getDrawable();
      v.setVisibility(View.GONE); v.setImageDrawable(null);
      ((android.view.ViewGroup) v.getParent()).removeView(v);
      if (d instanceof android.graphics.drawable.BitmapDrawable) {
        android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
        if (b != null && !b.isRecycled()) b.recycle();
      }
    } catch (Throwable t) { }
  }
  /**
   * When the "not drawing a picture" line may be raised: only for the built-in player, only once per open, only after
   * four seconds, and never when anything proves a picture is being drawn. A line that cries wolf over a playing picture
   * is worse than no line at all, so every clause has to hold.
   */
  static boolean noPicture(boolean builtin, boolean alreadySaid, long elapsedMs, boolean drawing) {
    return builtin && !alreadySaid && elapsedMs > 4000 && !drawing;
  }
  /** Nothing of the previous channel may stay on the surface: black until this channel draws its own frame. */
  void showCover() { try { if (cover != null) cover.setAlpha(1f); } catch (Throwable ignored) { } }
  void clearCover() { try { if (cover != null) cover.setAlpha(0f); } catch (Throwable ignored) { } }
  /**
   * The engine's own account of why it stopped, kept for the panel when it stopped without handing us an error.
   *
   * <p>Media3 can sit in BUFFERING with no exception at all, and MediaPlayer's error names nothing (error 1 with
   * Integer.MIN_VALUE). The panel then read "ERROR none" on a channel that had just failed, which is the same defect as
   * a placeholder: a line that says nothing where the player had something to say. The engine is asked before it is
   * replaced, and only when it has nothing better already recorded.
   */
  void recordStop(String what) {
    try {
      if (eng == null || lastRaw.length() > 0) return;
      String own = eng.stoppedWords();
      if (own == null || own.length() == 0) return;
      String name = eng instanceof ExoEng ? "Media3" : "Built-in player";
      lastRaw = name + " " + what + " without an error of its own: " + own;
      try { ReportLog.note("engine_stopped " + name + " " + what + " " + own); } catch (Throwable ignored) { }
    } catch (Throwable ignored) { }
  }
  /**
   * A frame is on the surface, so any error the panel still holds belongs to an attempt that is over. A stale error line
   * beside a playing picture is what sent him chasing a fault that had already been recovered from; the words are kept
   * in the report file, where they can still be read, and taken off the panel.
   */
  void frameProves() {
    if (lastRaw.length() == 0) return;
    try { ReportLog.note("error_cleared_by_frame was=" + lastRaw); } catch (Throwable ignored) { }
    lastRaw = "";
  }
  /** A frame has been rendered for this channel: the event that makes every "still starting" line untrue. */
  boolean hasFrame() {
    try { return firstFrameMs >= 0 || (eng != null && eng.sawFrame()); } catch (Throwable t) { return firstFrameMs >= 0; }
  }
  /**
   * Every line that says the channel is not playing yet, taken down by the frame that proves otherwise - never by a
   * clock. The same rule as the recovery line and the stale frame: the screen may not say one thing while the picture
   * says another.
   */
  void clearStartLines() {
    if (msg == null) return;
    String t = msg.getText().toString();
    if (t.startsWith("Starting (") || t.startsWith("The stream opened but sent no picture")
        || t.startsWith("No progress.") || t.startsWith("Retrying in compatibility mode")) {
      msg.setText("");
      clearSay();
    }
  }
  boolean checkStartFrame() {
    if (radio() || finished || eng == null || firstFrameMs >= 0 || startedWall <= 0) return false;
    long elapsed = android.os.SystemClock.elapsedRealtime() - startedWall;
    long frameAt = eng.frameAtMs();
    if (frameAt >= startedWall) {
      firstFrameMs = (int) (frameAt - startedWall);
      frameProves();         // an error from an attempt that is over comes off the panel with the picture
      // The verdict is undone by the only proof that counts: a frame on the screen. He was told a channel was dead
      // while it was playing, so the mark goes the moment its picture arrives, not sixteen seconds later.
      try { if (cur != null && "live".equals(cur.kind)) Store.setDead(this, cur, false); } catch (Throwable ignored) { }
      clearCover();          // this channel's own picture is on the surface now
      clearAllStatus();      // and every line we draw over the picture goes with it, unconditionally
      Zap.mark(Zap.FRAME);
      // What this channel actually played on: remembered per channel, and it outranks the address form next time.
      try { if (cur != null) Store.setEngineWorked(this, cur, U.engineCodes()[engIdx]); } catch (Throwable ignored) { }
      // The name that actually produced a picture, written per server from a real success and never from a failure.
      // It is what the next open of any channel on this server tries first.
      try {
        String host = hostOf(urls != null && cand >= 0 && cand < urls.length ? urls[cand] : "");
        if (host.length() > 0) Store.sp(this).edit().putInt("ua_" + host, uaIndex()).apply();
        Trace.add("first frame ua=" + Api.UA_NAMES[uaIndex()]);
      } catch (Throwable ignored) { }
      reconnecting = false;        // the reopen is over: the picture is up, so the watchdog may watch again
      // A picture is proven: the not-drawing warning can never be raised for this channel again, and if it is on screen
      // it comes down now. The same proof as the ZAP mark, so the two can never disagree.
      if (builtinNoFrameSwitch) {
        builtinNoFrameSwitch = false;
        if (msg != null && msg.getText().toString().startsWith("The built-in player is not drawing")) { clearSay(); msg.setText(""); }
      }
      // The level match attaches to the audio session the moment a picture is up: nothing is created before the stream
      // works, and a box that refuses the effect keeps its audio untouched.
      try { norm.attach(this, eng.audioSessionId()); } catch (Throwable ignored) { }
      h.removeCallbacks(showSurface); showSurface.run();
      Store.setFirstFrame(this, cur, U.engineCodes()[engIdx], firstFrameMs);
      readLiveAfterFrame();   // the container read, now that the picture is on screen and it cannot delay it
      if (live && eng instanceof ExoEng && firstFrameMs < chanBufMs)
        saveChanBuf(chanBufMs - 150);
      updateBar();
      return false;
    }
    // No upward learning here any more, and no restart. This branch used to raise the channel's start buffer by 350 ms
    // and restart the engine whenever the first frame was late, which made the next zap wait longer for a bigger buffer,
    // which made the frame later again, up to the cap - a loop that could only ever make a start slower. A late frame is
    // not evidence that the buffer was too small: on a 15 Mbit/s channel 2.5 s of buffer is 4.7 MB, and waiting for that
    // is what the seconds were spent on. The start threshold is now only ever lowered, from what a fast start proves.
    // A picture that is proven to be drawn is never called missing, whatever the first-frame counter believes: some
    // boxes send the rendering-start event before they report a size, so the counter's own proof can stay unset on a
    // channel that is visibly playing.
    if (eng instanceof BuiltinEng && ((BuiltinEng) eng).drawing()) {
      if (firstFrameMs < 0) { firstFrameMs = (int) elapsed; frameProves(); }
      clearStill();
      return false;
    }
    // MediaPlayer does not use ExoPlayer's start threshold. Give it one four-second attempt, even if audio plays - but
    // only when nothing proves a picture, which is the rule noPicture() states and the tests hold it to.
    // The proof is the same one the ZAP picture mark uses, and any one of these is enough: a frame counted here, a
    // frame the engine itself recorded, or the frame mark on the zap. The line used to depend only on the size
    // callback, which some boxes never send - which is how a channel that was visibly playing carried this warning.
    boolean proof = firstFrameMs >= 0 || (eng != null && eng.sawFrame()) || Zap.at[Zap.FRAME] != 0;
    if (!proof && noPicture(true, builtinNoFrameSwitch, elapsed, false)
        && (cur == null || !"quran".equals(cur.kind))) {
      builtinNoFrameSwitch = true;
      nameThePlayer("The built-in player is not drawing a picture for this file.", 1);
      return true;
    }
    return false;
  }
  /**
   * The yellow line. Its view is the full width of the screen so the text stays centred, and while it carries an action
   * (press here to open the Player menu) the whole band used to be the target - so a click on the empty space beside the
   * words opened the menu, which he reported. Only the words are a target now; a click beside them falls through to the
   * screen, which is what shows and hides the controls.
   */
  static final class HintText extends TextView {
    private boolean hasAction;
    HintText(android.content.Context c) { super(c); }
    @Override public void setOnClickListener(android.view.View.OnClickListener l) { hasAction = l != null; super.setOnClickListener(l); }
    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
      // A pointer never activates this line. His rule: a mouse click on the screen shows and hides the controls, and the
      // Player menu opens from the Player button, not from the words. The action stays attached for the remote, where OK
      // on the focused line is what he asked for, and it is reached through performClick - not through this method.
      return false;
    }
    boolean insideText(float x, float y) {
      android.text.Layout l = getLayout();
      if (l == null) return false;
      float widest = 0;
      for (int i = 0; i < l.getLineCount(); i++) widest = Math.max(widest, l.getLineRight(i) - l.getLineLeft(i));
      if (widest <= 0) return false;
      float cx = getWidth() / 2f;
      float left = cx - widest / 2f - getPaddingLeft() / 2f, right = cx + widest / 2f + getPaddingRight() / 2f;
      return x >= left && x <= right && y >= 0 && y <= getHeight();
    }
  }

  int audioGen = -1;
  long cleanSince = 0;   // when this stream last came out of buffering, for the step-down after a clean minute
  int lastRebuffers = 0;
  Runnable ticker = new Runnable() { public void run() {
    try {
      if (eng != null && !finished && eng instanceof ExoEng && eng.playing()) {
        ExoEng x = (ExoEng) eng;
        if (x.rebuffers != lastRebuffers) { lastRebuffers = x.rebuffers; cleanSince = android.os.SystemClock.elapsedRealtime(); }
        else if (cleanSince == 0) cleanSince = android.os.SystemClock.elapsedRealtime();
        else if (ExoEng.shouldStepDown(android.os.SystemClock.elapsedRealtime() - cleanSince, x.level()) && x.stepDown()) {
          cleanSince = android.os.SystemClock.elapsedRealtime();
          try { Trace.add("cushion step down to " + x.level()); } catch (Throwable ignored) { }
        }
        // Sustained clean playback earns one level back, never past the profile this engine started on.
        else if (ExoEng.shouldStepUp(android.os.SystemClock.elapsedRealtime() - cleanSince, x.level(), x.startLevel())
                 && x.stepUp(x.level() + 1)) {
          cleanSince = android.os.SystemClock.elapsedRealtime();
          try { Trace.add("cushion step up to " + x.level()); } catch (Throwable ignored) { }
        }
      }
    } catch (Throwable ignored) { }
    sampleStream();
    if (checkStartFrame()) { h.postDelayed(this, 1000); return; }
    audioWatch();
    builtinAudioHint();
    // A film's reserve is 45 s or the byte budget, whichever binds, and the resume point follows the stream's own
    // rate: worked out once a second from what the buffer actually holds.
    if (eng instanceof ExoEng && !live && !finished) ((ExoEng) eng).retuneResume();
    // A live stream waiting for a cushion its allocator cannot hold: clamp the target to what it does hold, so the
    // channel starts instead of buffering forever. The panel prints both numbers.
    if (eng instanceof ExoEng && live && !finished) ((ExoEng) eng).clampLiveTargetToAllocator();
    // A film the built-in player never prepared: after fifteen seconds that is not "slow", it is a player that cannot
    // open this file. It gets the same retry as a failed prepare instead of a spinner that never ends.
    if (!live && !finished && !containerRetried && eng instanceof BuiltinEng && !((BuiltinEng) eng).ready
        && startedWall > 0 && android.os.SystemClock.elapsedRealtime() - startedWall > 15000) {
      retryAsDetected("not prepared after 15 s");
    }
    if (!fpsApplied && eng instanceof ExoEng && eng.pos() > 0) { float f = ((ExoEng) eng).fps(); if (f > 0) { fpsApplied = true; applyFps(f); } }
    if (eng != null && !finished) {
      // Auto: once a player is really playing, remember it for this item, so the next open goes straight to it
      if (!engRemembered && eng.pos() > 1000) { engRemembered = true; rememberEng(); }
      // A film waits three seconds of playback before warming the next episode. Live warms its next channel as soon as
      // the picture is up, because a channel change can come at any moment and the guard inside warmNext decides whether
      // this host may carry a second connection at all.
      if (!warmDone && ((!live && eng.pos() > 3000) || (live && firstFrameMs > 0))) { warmDone = true; warmNext(); }
      if (live) {
        long now = android.os.SystemClock.elapsedRealtime(), lp = eng.pos();
        boolean ready = eng instanceof ExoEng ? ((ExoEng) eng).isActuallyPlaying() : eng.playing();
        if (ready && lastLivePos >= 0 && lp > lastLivePos) {
          lastLiveMove = now;
          liveAdvanced = true;
          liveEverPlayed = true;   // this channel has played: it keeps its reconnects for as long as it is open
          if (++okTicks == 16) {
            rememberForm(); reconn = 0; liveRecoveredOnce = false;
            Store.setDead(PlayerActivity.this, cur, false);
          }
        } else {
          okTicks = 0;
          if (!liveAdvanced || (eng instanceof ExoEng && !eng.playing())) lastLiveMove = now;
          if (liveAdvanced && now - lastLiveMove >= LIVE_STALL_MS) {
            lastLiveMove = now;
            failed("live stream made no progress for 35 s");
          }
        }
        lastLivePos = lp;
        if (eng == null) { h.postDelayed(this, 1000); return; }
      }
      long d = eng.dur(), p = eng.pos();
      // Near the end of an episode, count down to the next one while this one is still playing, so the changeover
      // lands at the end instead of after it. It never takes the focus: the overlay comes up quietly.
      if (!live && cur != null && cur.kind.equals("ep") && cd == 0 && !cdSkip && d > 0 && p > 0
          && idx + 1 < items.size() && U.autoNext(PlayerActivity.this, acct())) {
        int left = (int) ((d - p) / 1000);
        if (left >= 3 && left <= 15) { cd = Math.max(2, left - 2); h.post(cdRun); showUiQuiet(); }
      }
      if (!live && !dragging) { bar.setMax((int) Math.max(1, d)); bar.setProgress((int) p); }
      updateSize();
      updateClock();
      if (boostDb > 0 || le != null) applyBoost();
      time.setText(live ? "\u25CF LIVE" : fmt(p) + " / " + fmt(d));
      String pb = eng.playing() ? "Pause" : "Play";
      if (!pb.contentEquals(playBtn.getText())) playBtn.setText(pb);
      bigPlay.setKind(eng.playing() ? IconV.PAUSE : IconV.PLAY);
      bigPlay.setContentDescription(eng.playing() ? "Pause" : "Play");
      tick++;
      if (!live && !completedCurrent && tick % 5 == 0 && p > 0) { Store.setPos(PlayerActivity.this, Store.key(cur), p); if (d > 0) Store.setDur(PlayerActivity.this, Store.key(cur), d); }
    }
    h.postDelayed(this, 1000);
  } };
  Runnable hide = new Runnable() { public void run() {
    // A dialog has the window while it is up. The overlay must not disappear behind it and leave a bare picture
    // when the dialog closes, so the timer simply waits and restarts from the close.
    if (!hasWindowFocus() && !isFinishing()) { h.postDelayed(this, 1000); return; }
    uiHiddenAt = android.os.SystemClock.elapsedRealtime();
    top.setVisibility(View.GONE);
    // The bar is a child of `bottom`, not of `row`, so hiding the row left it on screen: a thin line and its dot
    // over the picture with nothing else, forever. It goes with the rest of the controls now.
    bar.setVisibility(View.GONE);
    row.setVisibility(View.GONE); bottomScrim.setVisibility(View.GONE);
    skL.setVisibility(View.GONE); skR.setVisibility(View.GONE);
    volWrap.setVisibility(View.GONE); volFade.setVisibility(View.GONE);
    bigPlay.setVisibility(View.GONE);
    brightWrap.setVisibility(View.GONE); brightFade.setVisibility(View.GONE);
    chColRef.setVisibility(View.GONE);
    // everything that could hold the focus just went GONE, so put it back on the window root: focus is never
    // nowhere, and the D-pad always starts from a real view
    focusSafe();
  } };
  Runnable hideVol = new Runnable() { public void run() { volWrap.setVisibility(View.GONE); } };
  Runnable clearSeek = new Runnable() { public void run() { seekTv.setVisibility(View.GONE); } };

  static String fmt(long ms) {    long s = ms / 1000;
    return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
  }

  // The player shows a picture edge to edge; it pads its own controls (see the Edge.safe call below) instead of
  // letting the base class pad the whole content view, which would letterbox the video around the cutout.
  @Override boolean edgePadsContent() { return false; }

  @Override protected void onCreate(Bundle b) {
    Zap.screen();   // the total starts when the screen is created: that is the wait he feels, not the request alone
    Store.migrateEngineChoices(this);
    super.onCreate(b);
    CrashReport.screen("Player / Opening");
    Store.init(this);
    // Speed always starts at 1.00x and only changes when he presses. Restoring the last speed meant a film opened
    // at 1.5x because of a choice made days ago on another file.
    speedIdx = 2;   // SPEEDS[2] == 1.0f
    autoMode = Store.engineAuto(this);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
    // Fullscreen is the whole display, not the display minus two bars: the player goes immersive, the decor stops
    // fitting the system bars so the surface can span them, and on a phone with a cutout the window is allowed into it.
    // FLAG_FULLSCREEN alone only asks for the status bar; the navigation bar stayed and took a strip with it.
    if (android.os.Build.VERSION.SDK_INT >= 28) {
      try {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);
      } catch (Throwable ignored) { }
    }
    immersive();
    if (items == null || items.isEmpty()) { finish(); return; }
    idx = Math.min(Math.max(0, start), items.size() - 1);
    engIdx = U.enginePos(Store.engine(this, items.get(idx)));
    root = new FrameLayout(this) {
      @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (seekTv == null || seekTv.getVisibility() != View.VISIBLE || top == null || top.getVisibility() != View.VISIBLE) return;
        // Keep the old 58 dp anchor unless the visible header is tall enough to overlap it.
        int y = Math.max(seekTv.getTop(), top.getBottom() + U.dp(PlayerActivity.this, 4));
        seekTv.offsetTopAndBottom(y - seekTv.getTop());
      }
    };
    root.setBackgroundColor(Color.BLACK);
    showCarriedStill(root);   // the preview's last frame, until this screen draws its own
    // The overlay hides itself after 5 s, and every control in it is then GONE. Without a focusable root the
    // window has nowhere to keep focus, so this is the resting place between presses.
    root.setFocusable(true);
    U.noGlow(root);
    aspect = preferredAspect(null);
    holder = new AspectFrame(this);
    root.addView(holder, new FrameLayout.LayoutParams(-1, -1));
    // The one surface every engine draws into. Created here and never removed, so a player switch does not destroy
    // and recreate the window underneath the decoder.
    screen = new SurfaceView(this);
    holder.addView(screen, new FrameLayout.LayoutParams(-1, -1));
    radioLabel=new TextView(this);radioLabel.setTextColor(U.TXT);radioLabel.setTextSize(24);radioLabel.setGravity(Gravity.CENTER);
    radioLabel.setPadding(U.dp(this,24),0,U.dp(this,24),0);radioLabel.setVisibility(View.GONE);
    FrameLayout.LayoutParams rlp=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER);rlp.bottomMargin=U.dp(this,110);
    root.addView(radioLabel,rlp);
    dimView = new View(this); dimView.setBackgroundColor(Color.BLACK); dimView.setAlpha(0f); dimView.setClickable(false); dimView.setFocusable(false);
    root.addView(dimView, new FrameLayout.LayoutParams(-1, -1));
    cover = new View(this);
    cover.setBackgroundColor(Color.BLACK);
    cover.setClickable(false); cover.setFocusable(false);
    cover.setAlpha(0f);
    root.addView(cover, new FrameLayout.LayoutParams(-1, -1));
    msg = new HintText(this); msg.setTextColor(Color.YELLOW); msg.setTextSize(18); msg.setGravity(Gravity.CENTER);
    // It used to be one unbounded line, so a long sentence ran off both edges of the screen. It wraps now, with a
    // margin either side and centred, and the hint sits on its own line.
    msg.setSingleLine(false);
    msg.setMaxLines(6);
    msg.setPadding(U.dp(this, 32), 0, U.dp(this, 32), 0);
    // The line wraps inside the SCREEN, not inside whatever it was added to. A centred view wider than the screen cuts
    // both ends of its text, which is what his AC3 notice did: the instruction is the part he could not read. The
    // maximum width is the screen less the same 32 dp margin the padding uses, so no message can draw outside it.
    msg.setMaxWidth(Math.max(U.dp(this, 240), getResources().getDisplayMetrics().widthPixels - U.dp(this, 64)));
    // The note is laid out by the aspect holder, just above the play mark and centred on the picture with it, so the
    // two are never drawn over each other and a letterboxed or pillarboxed stream carries the note with it.
    holder.addView(msg, new FrameLayout.LayoutParams(-1, -2));
    holder.setNote(msg, U.dp(this, 18));
    // The one status object: bottom of the screen, above the transport row, small, dim, one line. Nothing else draws a
    // line over the player, and the first rendered frame clears it.
    statusLine = new TextView(this);
    statusLine.setTextColor(U.TXT);
    statusLine.setTextSize(12);
    statusLine.setSingleLine(false);
    statusLine.setMaxLines(2);
    statusLine.setGravity(Gravity.CENTER);
    statusLine.setPadding(U.dp(this, 16), U.dp(this, 6), U.dp(this, 16), U.dp(this, 6));
    statusLine.setBackgroundDrawable(U.rr(this, U.SURF3));
    statusLine.setVisibility(View.GONE);
    statusLine.setMaxWidth(Math.max(U.dp(this, 200), getResources().getDisplayMetrics().widthPixels - U.dp(this, 64)));
    FrameLayout.LayoutParams statusLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    statusLp.bottomMargin = U.dp(this, 112);   // above the transport row and its scrim, never across the picture
    root.addView(statusLine, statusLp);
    // Sits under the yellow text while the server check runs and takes the focus, so OK on the remote and a
    // plain click both cancel it. Hidden the rest of the time.
    cancelBtn = thin(U.btn(this, "Cancel"));
    cancelBtn.setVisibility(View.GONE);
    cancelBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cancelCheck(); } });
    FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
    clp.topMargin = U.dp(this, 50);   // just under the two-line bar, not under where the old tall one was
    root.addView(cancelBtn, clp);
    // The bar itself is a half-transparent fill, taken literally: 50 percent black, so the picture shows through it.
    // The gradient scrim that used to sit behind it is gone: stacked under a 50 percent fill it would have made the
    // top edge 82 percent instead of the half he asked for.
    // 70 percent black, not 50: at 50 the detail line cannot reach a readable contrast over a bright frame
    // (white text itself only makes 3.9 to 1 there), which is the "cannot see the info" complaint all over again.
    top = new LinearLayout(this); top.setBackgroundColor(0xB3000000); top.setGravity(Gravity.CENTER_VERTICAL);
    // Two lines, both bigger than the one-line bar this replaces: the title on its own line and the technical line
    // under it with the whole width to itself, so no value has to be shrunk to fit and the values stop crowding.
    // The fill used to carry the full overscan padding top and bottom (27 dp each), which is what put a 30 dp line
    // inside an 80 dp band. It carries 3 dp now: the safe area is kept by the side padding alone.
    LinearLayout barCol = new LinearLayout(this); barCol.setOrientation(LinearLayout.VERTICAL);
    barCol.setGravity(Gravity.CENTER_VERTICAL);
    title = new TextView(this); title.setTextColor(Color.WHITE); title.setTextSize(17);
    title.setIncludeFontPadding(false); title.setPadding(U.dp(this, 12), 0, U.dp(this, 8), U.dp(this, 4));   // 4 dp of air under the title
    title.setHorizontallyScrolling(true); title.setSingleLine(true); title.setMaxLines(1); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    barCol.addView(title, new LinearLayout.LayoutParams(-1, -2));
    infoTv = new TextView(this); infoTv.setTextColor(BAR_INFO); infoTv.setTextSize(14);
    infoTv.setIncludeFontPadding(false); infoTv.setPadding(U.dp(this, 12), 0, U.dp(this, 8), 0);
    infoTv.setSingleLine(true); infoTv.setMaxLines(1); infoTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
    barCol.addView(infoTv, new LinearLayout.LayoutParams(-1, -2));
    // Third line: the decoders. It exists as its own row so the video decoder with its hardware or software tag, the
    // audio codec and the audio decoder each keep their slot instead of being dropped when the line runs out of room.
    info2Tv = new TextView(this); info2Tv.setTextColor(BAR_INFO); info2Tv.setTextSize(14);
    info2Tv.setIncludeFontPadding(false); info2Tv.setPadding(U.dp(this, 12), 0, U.dp(this, 8), 0);
    info2Tv.setSingleLine(true); info2Tv.setMaxLines(1); info2Tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
    barCol.addView(info2Tv, new LinearLayout.LayoutParams(-1, -2));
    top.addView(barCol, new LinearLayout.LayoutParams(0, -2, 1));
    clockTv = new TextView(this); clockTv.setTextColor(Color.WHITE); clockTv.setTextSize(14); clockTv.setSingleLine(true);
    clockTv.setIncludeFontPadding(false); clockTv.setPadding(U.dp(this, 4), 0, U.dp(this, 12), 0);
    top.addView(clockTv, new LinearLayout.LayoutParams(-2, -2));
    engBtn = thin(U.btn(this, "Player \u25BE"));
    engBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickPlayer(); } });
    // The live buffer beside the Player button: the same shape and the same behaviour as that button, with the size he
    // is on written on its face, so it is a control he can see rather than a row inside the Player menu.
    bufBtn = thin(U.btn(this, "Buffer"));
    bufBtn.setContentDescription("Live buffer size");
    bufBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickBuffer(); } });
    listBtn = thin(U.btn(this, ""));
    listBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openSide(); } });
    // The same panel the INFO key opens, as a button, and the only INFO control on screen. It lives here and not in
    // the transport row because that row is a scroller that keeps its position: walking right along it pushed the
    // left end, the label and the button with it, off the edge and left it off. This bar has two other buttons and
    // never scrolls, so the button is in the same place every time the controls are up.
    infoBtn = thin(U.btn(this, "INFO"));
    infoBtn.setContentDescription("Measurement panel");
    infoBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggleDiagPanel(); } });
    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
    ilp.rightMargin = U.dp(this, 4);
    // The star: what is playing, added to or taken out of Favourites. It sits beside INFO in this bar rather than in
    // the transport row, which is a scroller and would carry it off the edge. Filled when the item is already there,
    // hollow when it is not, and it reads that from the same store the Favourites category reads, so the two agree.
    favBtn = thin(U.btn(this, "\u2606"));
    favBtn.setContentDescription("Add to favourites");
    favBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggleFavourite(); } });
    LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-2, -2);
    flp.rightMargin = U.dp(this, 4);
    top.addView(listBtn, new LinearLayout.LayoutParams(-2, -2));
    top.addView(favBtn, flp);
    top.addView(infoBtn, ilp);
    top.addView(engBtn, new LinearLayout.LayoutParams(-2, -2));
    top.addView(bufBtn, new LinearLayout.LayoutParams(-2, -2));
    // The list type, beside the buffer and the same shape as both: which stream form the live list is opened in, TS or
    // M3U, with the one in force on its face. Auto leaves it to what this channel and this host already proved.
    formBtn = thin(U.btn(this, "List: " + U.formCur(this) + " \u25BE"));
    formBtn.setContentDescription("Live list type");
    formBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickForm(); } });
    top.addView(formBtn, new LinearLayout.LayoutParams(-2, -2));
    root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
    buildDiagPanel();
    seekTv = new TextView(this); seekTv.setTextColor(Color.WHITE); seekTv.setTextSize(12);
    seekTv.setBackgroundDrawable(U.rr(this, 0x59000000));
    seekTv.setPadding(U.dp(this, 10), U.dp(this, 2), U.dp(this, 10), U.dp(this, 2));
    FrameLayout.LayoutParams seekLabel = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
    seekLabel.topMargin = U.dp(this, 50);   // just under the two-line bar
    root.addView(seekTv, seekLabel);
    seekTv.setVisibility(View.GONE);
    amgr = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
    // vertical volume slider on the right edge: speaker icon on top, draggable thumb, per the user's reference photo
    volFade = new View(this);
    volFade.setBackgroundDrawable(edgeFade(true));
    root.addView(volFade, new FrameLayout.LayoutParams(U.dp(this, 56), -1, Gravity.RIGHT));
    volWrap = new LinearLayout(this); volWrap.setOrientation(LinearLayout.VERTICAL); volWrap.setGravity(Gravity.CENTER_HORIZONTAL);
    volWrap.setBackgroundDrawable(null);   // no panel: only the slim bar, its icon and the number sit over the video
    volWrap.setPadding(U.dp(this, 5), U.dp(this, 7), U.dp(this, 5), U.dp(this, 7));
    // 20 px icon in a 44 x 44 hit box: this is the mute button, and 22 px was a small target for an air pointer
    spkV = new SpkV(this);
    FrameLayout spkHit = new FrameLayout(this);
    spkHit.setClickable(true);
    spkHitRef = spkHit;   // icon only: the description is what a screen reader has to read
    spkHit.setContentDescription("Mute");
    U.makePointerControl(spkHit);
    spkHit.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { muteToggle(); } });
    spkHit.addView(spkV, new FrameLayout.LayoutParams(U.dp(this, 18), U.dp(this, 18), Gravity.CENTER));
    volWrap.addView(spkHit, new LinearLayout.LayoutParams(U.dp(this, 44), U.dp(this, 44)));
    FrameLayout rot = new FrameLayout(this);
    // a slider drawn by us, not a platform SeekBar: the platform stretches its progress drawable to the whole view
    // height, which is why these kept coming out as thick white slabs whatever the drawable said
    volBarV = new Slider(this, Slider.V);
    // 48 dp wide for the finger; the track is drawn down the middle of the view, so it looks exactly as it did
    FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(U.dp(this, 48), U.dp(this, 180), Gravity.CENTER);
    rot.addView(volBarV, rp);
    volBarV.setContentDescription("Volume");
    volBarV.setListener(new Slider.Listener() {
      public void onProgress(int p, boolean user) { if (user) applyVol(p); }
      public void onStart() { h.removeCallbacks(hideVol); }
      public void onStop() { h.postDelayed(hideVol, 2500); }
    });
    volWrap.addView(rot, new LinearLayout.LayoutParams(U.dp(this, 48), U.dp(this, 190)));
    volTv = new TextView(this); volTv.setTextColor(0xCCFFFFFF); volTv.setTextSize(10); volTv.setGravity(Gravity.CENTER);
    volTv.setShadowLayer(3, 0, 0, Color.BLACK);
    volWrap.addView(volTv, new LinearLayout.LayoutParams(-1, -2));
    // flush against the screen edge, out of the overscan inset, by his request: the bar itself is 48 dp wide for the
    // pointer with the track drawn down its middle, so the track lands about 24 dp from the edge. Everything else in
    // this overlay stays inside the safe area.
    FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL); vlp.rightMargin = 0;
    root.addView(volWrap, vlp);
    volWrap.setVisibility(View.GONE);
    // big on-screen skip buttons, left and right edge, for mouse/touch
    skL = U.btn(this, "-10 s"); pill(skL);
    skL.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { skip(-10000); showUi(); } });
    skL.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { skip(-30000); showUi(); return true; } });
    FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL); slp.leftMargin = U.dp(this, 90);
    root.addView(skL, slp);
    skR = U.btn(this, "+10 s"); pill(skR);
    skR.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { skip(10000); showUi(); } });
    skR.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { skip(30000); showUi(); return true; } });
    FrameLayout.LayoutParams srp = new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL); srp.rightMargin = U.dp(this, 84);
    root.addView(skR, srp);
    // O: big play/pause in the middle of the picture
    bigPlay = new IconV(this, IconV.PAUSE);
    bigPlay.setBackgroundDrawable(null);  // keep pointer and remote focus, without a focus box
    bigPlay.setContentDescription("Pause");
    bigPlay.setScale(0.62f);   // glyph inside the same 84 px target
    bigPlay.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggle(); } });
    // The mark belongs in the middle of the PICTURE, not in the middle of the screen and not lifted to clear the note.
    // It is handed to the aspect holder, which lays the stream out and then puts this in the centre of the rectangle the
    // picture actually occupies, so a letterboxed or pillarboxed stream keeps the mark in the middle of the video. It
    // used to be centred on the screen and pushed up by half the note's line plus a gap, which is why it read high.
    holder.addView(bigPlay, new FrameLayout.LayoutParams(U.dp(this, 84), U.dp(this, 84)));
    holder.setAnchor(bigPlay);
    bigPlay.setVisibility(View.GONE);
    // S: live Prev/Next channel, beside the volume bar
    LinearLayout chCol = new LinearLayout(this); chCol.setOrientation(LinearLayout.VERTICAL);
    chPrev = new IconV(this, IconV.UP); chNext = new IconV(this, IconV.DOWN);
    chPrev.setContentDescription("Previous channel"); chNext.setContentDescription("Next channel");
    chPrev.setScale(0.75f); chNext.setScale(0.75f);   // 24 px arrows inside the same 64 px targets
    chPrev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go(-1); } });
    chNext.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go(1); } });
    LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(U.dp(this, 64), U.dp(this, 64)); cbp.bottomMargin = U.dp(this, 18);
    chCol.addView(chPrev, cbp); chCol.addView(chNext, new LinearLayout.LayoutParams(U.dp(this, 64), U.dp(this, 64)));
    FrameLayout.LayoutParams chp = new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL); chp.rightMargin = U.dp(this, 84);
    root.addView(chCol, chp);
    chCol.setTag("ch"); chColRef = chCol;
    chCol.setVisibility(View.GONE);
    // P: brightness bar on the left edge (dims the picture with an overlay; most TV boxes cannot change the real backlight)
    brightFade = new View(this);
    brightFade.setBackgroundDrawable(edgeFade(false));
    root.addView(brightFade, new FrameLayout.LayoutParams(U.dp(this, 56), -1, Gravity.LEFT));
    brightWrap = new LinearLayout(this); brightWrap.setOrientation(LinearLayout.VERTICAL); brightWrap.setGravity(Gravity.CENTER_HORIZONTAL);
    brightWrap.setBackgroundDrawable(null);   // same as the volume bar: no panel
    brightWrap.setPadding(U.dp(this, 5), U.dp(this, 7), U.dp(this, 5), U.dp(this, 7));
    IconV sun = new IconV(this, IconV.SUN, false);
    sun.setGhost(true);   // dark outline behind the white, so it reads over a bright picture
    brightWrap.addView(sun, new LinearLayout.LayoutParams(U.dp(this, 18), U.dp(this, 18)));
    FrameLayout brot = new FrameLayout(this);
    brightBar = new Slider(this, Slider.V); brightBar.setMax(100);
    brot.addView(brightBar, new FrameLayout.LayoutParams(U.dp(this, 48), U.dp(this, 180), Gravity.CENTER));
    brightBar.setContentDescription("Brightness");
    brightBar.setListener(new Slider.Listener() {
      public void onProgress(int pr, boolean user) { if (user) applyBright(Math.max(5, pr)); }
      public void onStart() { h.removeCallbacks(hide); }
      public void onStop() { h.removeCallbacks(hide); h.postDelayed(hide, 5000); }
    });
    brightWrap.addView(brot, new LinearLayout.LayoutParams(U.dp(this, 48), U.dp(this, 190)));
    brightTv = new TextView(this); brightTv.setTextColor(0xCCFFFFFF); brightTv.setTextSize(10); brightTv.setGravity(Gravity.CENTER);
    brightTv.setShadowLayer(3, 0, 0, Color.BLACK);
    brightWrap.addView(brightTv, new LinearLayout.LayoutParams(-1, -2));
    FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL); blp.leftMargin = 0;
    root.addView(brightWrap, blp);
    brightWrap.setVisibility(View.GONE);
    bottomScrim = new View(this);
    bottomScrim.setBackgroundDrawable(new android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] { 0x00000000, 0x99000000 }));
    root.addView(bottomScrim, new FrameLayout.LayoutParams(-1, U.dp(this, 104), Gravity.BOTTOM));
    bottom = new LinearLayout(this); bottom.setOrientation(LinearLayout.VERTICAL); bottom.setBackgroundColor(Color.TRANSPARENT);
    bar = new Slider(this, Slider.H); bar.axisUpDown = true;   // up and down move the value, left and right walk away
    bar.setContentDescription("Playback position");
    bar.setListener(new Slider.Listener() {
      public void onProgress(int p, boolean user) {
        if (user && eng != null) {
          eng.seek(p);
          seekTv.setText(fmt(p) + " / " + fmt(bar.getMax()));
          seekTv.setVisibility(View.VISIBLE);
          h.removeCallbacks(clearSeek);
        }
      }
      public void onStart() { dragging = true; }
      public void onStop() {
        dragging = false;
        h.postDelayed(clearSeek, 900);
        if (eng != null) seekChecks(eng.pos(), bar.getProgress());
      }
    });
    // The line is drawn exactly where it was, but the view behind it is 48 dp tall so a finger has a real target:
    // the track is drawn in the bottom 20 dp band of the view, and the view grows upward into empty picture, so
    // nothing moves on screen and the transport row keeps its place.
    bar.setBand(U.dp(this, 20));
    bar.setStep(10000);   // one remote press = 10 s, the same as the +10 s buttons
    bottom.addView(bar, new LinearLayout.LayoutParams(-1, U.dp(this, 48)));
    LinearLayout row2 = new LinearLayout(this); row2.setGravity(Gravity.CENTER_VERTICAL); row = row2;
    time = new TextView(this); time.setTextColor(U.DIM); time.setTextSize(11); time.setPadding(U.dp(this, 12), 0, U.dp(this, 14), 0);
    time.setGravity(Gravity.CENTER_VERTICAL);   // a status label, never a button: "LIVE" reads with a dot in front of it
    prev = thin(U.btn(this, "Prev")); Button back60 = thin(U.btn(this, "-60s"));
    playBtn = thin(U.btn(this, "Pause"));
    Button fwd60 = thin(U.btn(this, "+60s")); next = thin(U.btn(this, "Next"));
    back60f = back60; fwd60f = fwd60;
    aspBtn = thin(U.btn(this, ASP[aspect]));
    aspBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      aspect = (aspect + 1) % ASP.length; Store.sp(PlayerActivity.this).edit().putInt("aspect", aspect).apply();
      if (live && cur != null) Store.sp(PlayerActivity.this).edit().putInt("asp_" + Store.key(cur), aspect).apply();
      aspBtn.setText(ASP[aspect]); updateSize(); showUi();
    } });
    speedBtn = thin(U.btn(this, "1x"));
    speedBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickSpeed(); } });
    prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go(-1); } });
    next.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go(1); } });
    back60.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { skip(-60000); } });
    fwd60.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { skip(60000); } });
    back60.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { skip(-300000); showUi(); return true; } });
    fwd60.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { skip(300000); showUi(); return true; } });
    playBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggle(); } });
    audBtn = thin(U.btn(this, "Audio")); subBtn = thin(U.btn(this, "Subtitles"));
    audBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickTrack(androidx.media3.common.C.TRACK_TYPE_AUDIO); } });
    subBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickTrack(androidx.media3.common.C.TRACK_TYPE_TEXT); } });
    row2.addView(time); row2.addView(prev); row2.addView(back60); row2.addView(playBtn); row2.addView(fwd60); row2.addView(next); row2.addView(speedBtn); row2.addView(aspBtn); row2.addView(audBtn); row2.addView(subBtn);
    // 4 px of air between the buttons, so they read as separate controls instead of one wall
    for (int i = 0; i < row2.getChildCount(); i++) {
      View c = row2.getChildAt(i);
      if (c.getLayoutParams() instanceof LinearLayout.LayoutParams) {
        LinearLayout.LayoutParams l2 = (LinearLayout.LayoutParams) c.getLayoutParams();
        l2.rightMargin = U.dp(this, 4);
        c.setLayoutParams(l2);
      }
    }
    groupTransport(row2, 2, 24);
    // A label was being squeezed on his box ("Fill" came out clipped). The row is measured at its natural width
    // inside a horizontal scroller now, so nothing can be compressed: if it ever runs past the screen it scrolls
    // to the focused button instead of shrinking the words.
    for (int i = 0; i < row2.getChildCount(); i++) {
      View c = row2.getChildAt(i);
      if (c instanceof TextView) { ((TextView) c).setSingleLine(true); ((TextView) c).setEllipsize(null); }
    }
    android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
    hs.setHorizontalScrollBarEnabled(false); hs.setFillViewport(false);
    hs.addView(row2, new FrameLayout.LayoutParams(-2, -2));
    bottom.addView(hs, new LinearLayout.LayoutParams(-1, -2));
    root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    side = new ListView(this);
    U.style(this, side);
    sideAd = new Rows<String>(this) {
      @Override public View getView(int p, View cv, ViewGroup par) {
        TextView t = cv instanceof TextView ? (TextView) cv : new U.Marq(PlayerActivity.this);
        U.row(PlayerActivity.this, t);
        t.setText(U.s(getItem(p)));
        // row -1 is the "New search" row, and this map indexes the list the column was filled from, which is
        // not always srcList(): read it through fillList with a bounds check so no row can ever throw here
        boolean c = false;
        if (cur != null && fillList != null && p >= 0 && p < sideMap.size()) {
          int m = sideMap.get(p);
          c = m >= 0 && m < fillList.size() && same(fillList.get(m), cur);
        }
        if (t instanceof U.Marq) ((U.Marq) t).marq(c);
        t.setTextColor(c ? U.accent(PlayerActivity.this) : Color.WHITE);
        t.setBackgroundColor(c ? U.tint(PlayerActivity.this) : Color.TRANSPARENT);
        return t;
      }
    };
    side.setAdapter(sideAd);
    sideL = new ListView(this);
    U.style(this, sideL);
    U.oneAtATime(this, sideL, side);   // the two columns of the side panel: only the one with focus draws a row
    sideLAd = new Rows<String>(this) {
      // one line normally; in the all-accounts view the account name gets a second line, small and grey, because
      // this column is only 192 px wide and cannot hold it beside the category
      @Override public int getViewTypeCount() { return 2; }
      @Override public int getItemViewType(int p) { return p >= 0 && p < leftTags.size() && leftTags.get(p).length() > 0 ? 1 : 0; }
      @Override public View getView(int p, View cv, ViewGroup par) {
        boolean c = p == leftSel;
        int fg = c ? U.accent(PlayerActivity.this) : Color.WHITE;
        int bg = c ? U.tint(PlayerActivity.this) : Color.TRANSPARENT;
        String tag = p >= 0 && p < leftTags.size() ? leftTags.get(p) : "";
        if (tag.length() > 0) {
          LinearLayout box; TextView t, sb;
          if (cv instanceof LinearLayout && "c2".equals(cv.getTag())) { box = (LinearLayout) cv; t = (TextView) box.getChildAt(0); sb = (TextView) box.getChildAt(1); }
          else {
            box = new LinearLayout(PlayerActivity.this); box.setOrientation(LinearLayout.VERTICAL); box.setTag("c2");
            t = new U.Marq(PlayerActivity.this); U.row(PlayerActivity.this, t);
            t.setPadding(U.dp(PlayerActivity.this, 14), U.dp(PlayerActivity.this, 7), U.dp(PlayerActivity.this, 8), 0);
            sb = new TextView(PlayerActivity.this); sb.setTextColor(U.DIM); sb.setTextSize(10); sb.setSingleLine(true);
            sb.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sb.setPadding(U.dp(PlayerActivity.this, 14), 0, U.dp(PlayerActivity.this, 8), U.dp(PlayerActivity.this, 6));
            box.addView(t, new LinearLayout.LayoutParams(-1, -2));
            box.addView(sb, new LinearLayout.LayoutParams(-1, -2));
          }
          t.setTextSize(14); t.setTextColor(fg); t.setText(U.s(getItem(p)));
          if (t instanceof U.Marq) ((U.Marq) t).marq(c);
          // "\u00b7 name": the account name as a caption under the category, so it cannot read as a stray letter
          sb.setText("\u00b7 " + tag);
          box.setBackgroundColor(bg);
          return box;
        }
        TextView t = cv instanceof TextView ? (TextView) cv : new U.Marq(PlayerActivity.this);
        U.row(PlayerActivity.this, t);
        t.setTextSize(14);
        t.setText(U.s(getItem(p)));
        if (t instanceof U.Marq) ((U.Marq) t).marq(c);
        t.setTextColor(fg);
        t.setBackgroundColor(bg);
        return t;
      }
    };
    sideL.setAdapter(sideLAd);
    sideL.setOnItemClickListener(new AdapterView.OnItemClickListener() { public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
      if (pos < 0 || pos >= leftIds.size()) return;
      leftSel = pos; sideLAd.notifyDataSetChanged(); fillRight(); holdPointerFocusUntilMove(); take(side);
    } });
    side.setOnItemClickListener(new AdapterView.OnItemClickListener() { public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
      // A click that no longer matches a row (the column was rebuilt under the pointer while he moved through
      // the channels) used to fall through to the "New search" row and close the player. Only a real press on
      // that row leaves the player now, and only while a search is actually showing.
      if (pos < 0 || pos >= sideMap.size()) return;
      int m = sideMap.get(pos);
      if (m < 0) { if (searching()) newSearch(); return; }
      if (fillList == null || m >= fillList.size() || fillList.get(m) == null) return;
      Item it = fillList.get(m);
      if (it.kind.equals("series")) { openSeries(it); return; }
      playItem(it);   // switch first, then close the panel: a channel that fails leaves him in the player, not on the list
      closeSide();
    } });
    sideBox = new LinearLayout(this);
    sideBox.setBackgroundColor(0xEE101319);
    LinearLayout leftCol = new LinearLayout(this); leftCol.setOrientation(LinearLayout.VERTICAL);
    catSearch = new EditText(this); catSearch.setSingleLine(true); catSearch.setHint("Search categories");
    // quiet: a hairline outline and 12 px text, not the filled block the main screen uses. In a 192 px column a
    // filled box at 14 px read as a button that dominated the pane, and its caret was taller than its own text.
    U.field(this, catSearch);
    catSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    catSearch.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
      public void onTextChanged(CharSequence s, int a, int b2, int c) { }
      public void afterTextChanged(android.text.Editable e) {
        Object keep = leftSel >= 0 && leftSel < leftIds.size() ? leftIds.get(leftSel) : null;
        applyCatFilter(keep); fillRight();
      }
    });
    catSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int a, KeyEvent e) { take(side); return true; } });
    catBoxRow = U.searchRow(this, catSearch, true);
    leftCol.addView(catBoxRow, new LinearLayout.LayoutParams(-1, -2));
    leftCol.addView(paneRows(sideL, "No categories to show"), new LinearLayout.LayoutParams(-1, 0, 1));
    // the category column takes the same share here as on the main screen, from the same constant
    sideBox.addView(leftCol, new LinearLayout.LayoutParams(0, -1, U.catWeight(this)));
    leftColRef = leftCol;
    LinearLayout rightCol = new LinearLayout(this); rightCol.setOrientation(LinearLayout.VERTICAL);
    rightColRef = rightCol;
    // a caption, not a bar: small, grey, no fill behind it, so it cannot read as a second button above the list
    sideHeader = new TextView(this); sideHeader.setTextColor(U.DIM); sideHeader.setTextSize(12);
    sideHeader.setHorizontallyScrolling(false); sideHeader.setMaxLines(1); sideHeader.setEllipsize(android.text.TextUtils.TruncateAt.END);
    sideHeader.setPadding(U.dp(this, 12), U.dp(this, 6), U.dp(this, 10), U.dp(this, 6));
    sideHeader.setBackgroundColor(Color.TRANSPARENT);
    sideHeader.setVisibility(View.GONE);
    // the channel box sits above the channel column and narrows only that column. Both boxes are always there
    // while the pane has a category column, so neither is a hidden feature.
    chSearch = new EditText(this); chSearch.setSingleLine(true); chSearch.setHint("Search channels");
    U.field(this, chSearch);
    chSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    chSearch.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
      public void onTextChanged(CharSequence s, int a, int b2, int c) { }
      public void afterTextChanged(android.text.Editable e) { fillRight(); }
    });
    chSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int a, KeyEvent e) { take(side); return true; } });
    chBoxRow = U.searchRow(this, chSearch, true);
    rightCol.addView(chBoxRow, new LinearLayout.LayoutParams(-1, -2));
    rightCol.addView(sideHeader, new LinearLayout.LayoutParams(-1, -2));
    rightCol.addView(paneRows(side, "No items to show"), new LinearLayout.LayoutParams(-1, 0, 1));
    sideBox.addView(rightCol, new LinearLayout.LayoutParams(0, -1, 100 - U.catWeight(this)));
    root.addView(sideBox, new FrameLayout.LayoutParams(U.dp(this, 640), -1, Gravity.LEFT));
    Edge.safe(root, top, sideBox, bottom);   // the panel is in place now, so it takes the safe area with it
    // TV overscan: the picture stays full bleed, the controls move inside the safe area. The side panel is anchored
    // left, so it only needs the left inset; its right edge is in the middle of the screen.
    U.overscan(top); // 16 dp of extra air on both sides so the name and the buttons do not sit on the corner; vertical stays 2 dp
    top.setPadding(U.ovSide(this) + U.dp(this, 16), U.dp(this, 2), U.ovSide(this) + U.dp(this, 16), U.dp(this, 2));
    U.overscan(bottom);
    sideBox.setPadding(U.ovSide(this), U.ovV(this), 0, U.ovV(this));
    sideBox.setVisibility(View.GONE);
    // The stream is asked for here, as soon as the surface, the message view and the top bar exist, and before the
    // side panel is built: the panel and its two lists are the largest piece of the screen and he only sees them if he
    // presses a button. Everything below this line is built while the stream is already connecting.
    setContentView(root);
    // Full screen: the picture runs under the cutout and the bars, and only the controls are kept in the safe area,
    // on top of the overscan they already carry. Nothing in the player is left under a notch or the gesture strip.
    applyBright(Store.sp(this).getFloat("bright", 100f));
    startItem();
    h.post(ticker);
    showUi();
  }

  String titleOf(Item it) { String g = U.acctTag(this, it); return it.toString() + (g.length() > 0 ? "  \u2022 " + g : ""); }
  static boolean same(Item a, Item b) { return a != null && b != null && a.id.equals(b.id) && a.acct.equals(b.acct) && a.kind.equals(b.kind); }
  static int find(List<Item> l, Item it) { for (int i = 0; i < l.size(); i++) if (same(l.get(i), it)) return i; return -1; }
  static final String SRCH = "\u0001srch";
  boolean searching() { return searchQuery != null && searchQuery.length() > 0 && searchResults != null && !searchResults.isEmpty(); }
  List<Item> srcList() {
    if (searching()) return searchResults;
    return live && allLive != null && !allLive.isEmpty() ? allLive : items;
  }
  String label(Item it, int n) {
    if (it.kind.equals("live")) return (n >= 0 ? (n + 1) + ".  " : "") + it.name;
    return (it.sn > 0 ? "S" + it.sn + " E" + it.en + "   " : "") + it.name;
  }
  String catNameOf(Item it) {
    if (liveCats != null) for (Cat c : liveCats) if (c.id.equals(it.cat)) return c.name;
    return U.plainCat(it.cat);
  }
  // every row in this column carries its count, the way the main screen and the series screen already do; in the
  // all-accounts view the account tag follows the count in grey
  void addLeft(Object id, String name, int n) { addLeft(id, name, n, ""); }
  void addLeft(Object id, String name, int n, String tag) {
    fullIds.add(id); fullNames.add(name); fullLabels.add(n < 0 ? name : name + " (" + n + ")");
    fullTags.add(tag == null ? "" : tag);
  }
  int countCat(String cat, List<Item> src) { int n = 0; for (Item it : src) if (it.cat.equals(cat)) n++; return n; }
  int countSeason(int sn, List<Item> src) { int n = 0; for (Item it : src) if (it.sn == sn) n++; return n; }
  void buildLeft() {
    fullIds.clear(); fullLabels.clear(); fullNames.clear(); fullTags.clear(); leftKind = 0;
    List<Item> src = srcList();
    Object keep = null;
    if (searching() && !cur.kind.equals("ep")) {
      leftKind = 0;   // the panel is just the search results, flat, with "New search" on top
    } else if (searching()) {
      // an episode from a series: keep the episode list and put the search results beside it
      addLeft(SRCH, "Search: " + searchQuery, searchResults.size());
      List<Integer> ss = new ArrayList<>();
      for (Item it : items) if (!ss.contains(it.sn)) ss.add(it.sn);
      for (int sn : ss) addLeft(sn, sn == 0 ? "Specials" : "Season " + sn, countSeason(sn, items));
      leftKind = 2;
      keep = cur.sn;
    } else if (live) {
      // one pass over the channels: count and first item per category, in the order they first appear.
      // This used to be one full scan of every channel for every category (countCat), plus a linear
      // "already added" check per channel. With all accounts on that is tens of millions of string compares
      // on the UI thread before the panel can draw, which is the hang when Channels is pressed.
      Map<String, int[]> cnt = new LinkedHashMap<>();
      Map<String, Item> firstOf = new LinkedHashMap<>();
      for (Item it : src) {
        int[] n = cnt.get(it.cat);
        if (n == null) { cnt.put(it.cat, new int[] { 1 }); firstOf.put(it.cat, it); }
        else n[0]++;
      }
      Set<String> added = new HashSet<>();
      if (liveCats != null) for (Cat c : liveCats) { int[] n = cnt.get(c.id); if (n != null && added.add(c.id)) addLeft(c.id, c.name, n[0], c.tag); }
      for (Map.Entry<String, int[]> e : cnt.entrySet()) if (added.add(e.getKey())) { Item f = firstOf.get(e.getKey()); addLeft(e.getKey(), catNameOf(f), e.getValue()[0], U.acctTag(this, f)); }
      leftKind = 1;
      keep = cur.cat;
    } else if (cur.kind.equals("ep")) {
      List<Integer> ss = new ArrayList<>();
      for (Item it : src) if (!ss.contains(it.sn)) ss.add(it.sn);
      for (int sn : ss) addLeft(sn, sn == 0 ? "Specials" : "Season " + sn, countSeason(sn, src));
      if (ss.size() > 1) leftKind = 2;
      keep = cur.sn;
    }
    catSearch.setVisibility(leftKind == 1 ? View.VISIBLE : View.GONE);
    if (catBoxRow != null) catBoxRow.setVisibility(leftKind == 1 ? View.VISIBLE : View.GONE);
    if (chBoxRow != null) chBoxRow.setVisibility(leftKind == 1 ? View.VISIBLE : View.GONE);
    if (catSearch.getText().length() > 0) catSearch.setText("");
    if (chSearch != null && chSearch.getText().length() > 0) chSearch.setText("");
    applyCatFilter(keep);
    sideL.setVisibility(leftKind != 0 ? View.VISIBLE : View.GONE);
    boolean flat = searching() && !cur.kind.equals("ep");
    if (leftColRef != null && rightColRef != null) {
      leftColRef.setVisibility(leftKind == 0 ? View.GONE : View.VISIBLE);
      LinearLayout.LayoutParams rp = (LinearLayout.LayoutParams) rightColRef.getLayoutParams();
      rp.weight = leftKind == 0 ? 100 : 100 - U.catWeight(this);
      rightColRef.setLayoutParams(rp);
    }
    if (sideHeader != null) {
      sideHeader.setVisibility(flat || leftKind == 1 ? View.VISIBLE : View.GONE);
      if (flat) sideHeader.setText("Search: " + searchQuery + "   (" + searchResults.size() + (searchResults.size() == 1 ? " result)" : " results)"));
    }
  }
  void applyCatFilter(Object keep) {
    String q = leftKind == 1 ? catSearch.getText().toString().trim().toLowerCase() : "";
    leftIds.clear(); leftLabels.clear(); leftTags.clear(); leftNames.clear();
    // the search box matches the name only, never the number in brackets
    for (int i = 0; i < fullIds.size(); i++) if (q.length() == 0 || fullNames.get(i).toLowerCase().contains(q) || fullTags.get(i).toLowerCase().contains(q)) { leftIds.add(fullIds.get(i)); leftLabels.add(fullLabels.get(i)); leftTags.add(fullTags.get(i)); leftNames.add(fullNames.get(i)); }
    leftSel = Math.max(0, keep == null ? 0 : leftIds.indexOf(keep));
    sideLAd.replace(leftLabels);
    if (leftKind != 0 && !leftIds.isEmpty()) sideL.setSelection(leftSel);
  }
  View paneRows(ListView list, String message) {
    FrameLayout frame = new FrameLayout(this);
    frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
    TextView empty = new TextView(this);
    empty.setGravity(Gravity.CENTER);
    empty.setTextColor(U.DIM);
    empty.setTextSize(13);
    empty.setText(U.s(message));
    frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
    list.setEmptyView(empty);
    return frame;
  }
  void fillRight() {
    if (sideAd == null || cur == null) return;
    List<String> labels = new ArrayList<>();
    sideMap.clear();
    boolean epSearchRow = leftKind == 2 && SRCH.equals(Rows.at(leftIds, leftSel));
    if (searching() && (!cur.kind.equals("ep") || epSearchRow)) {
      fillList = new ArrayList<>(searchResults);
      sideMap.add(-1); labels.add("\u21BA  New search");
      for (int i = 0; i < fillList.size(); i++) { sideMap.add(i); labels.add(label(fillList.get(i), i)); }
      sideAd.replace(labels);
      for (int j = 0; j < sideMap.size(); j++) { int m = sideMap.get(j); if (m >= 0 && same(fillList.get(m), cur)) { side.setSelection(j); break; } }
      return;
    }
    List<Item> src = (searching() && cur.kind.equals("ep")) ? items : srcList();
    src = new ArrayList<>(src);
    fillList = src;
    // the channel box narrows only this column, and only inside the highlighted category: it never touches the
    // category list, and the category list never narrows it
    String q = leftKind == 1 && chSearch != null ? chSearch.getText().toString().trim().toLowerCase() : "";
    int total = 0;
    // The index is the same for every keystroke and every category switch while this list is open, so it is
    // built once for the list instead of once per call: with all accounts that was tens of thousands of string
    // concatenations per letter typed in the channel box.
    if (live && (livePos == null || livePosFor != items)) {
      livePos = new HashMap<>();
      for (int i = 0; i < items.size(); i++) livePos.put(items.get(i).acct + "|" + items.get(i).id, i);
      livePosFor = items;
    }
    Map<String, Integer> pos = live ? livePos : null;
    for (int i = 0; i < src.size(); i++) {
      Item it = src.get(i);
      if (leftKind != 0) {
        if (leftIds.isEmpty()) break;
        Object sel = leftSel >= 0 && leftSel < leftIds.size() ? leftIds.get(leftSel) : null;
        if (sel == null) break;
        if (leftKind == 1 && !it.cat.equals(sel)) continue;
        if (leftKind == 2 && it.sn != (Integer) sel) continue;
      }
      if (leftKind == 1) { total++; if (q.length() > 0 && !it.lc().contains(q)) continue; }
      Integer n = live ? pos.get(it.acct + "|" + it.id) : Integer.valueOf(-1);
      sideMap.add(i); labels.add(label(it, n == null ? -1 : n));
    }
    sideAd.replace(labels);
    if (leftKind == 1 && sideHeader != null) {
      String cat = leftSel >= 0 && leftSel < leftNames.size() ? leftNames.get(leftSel) : "";
      sideHeader.setVisibility(View.VISIBLE);
      sideHeader.setText(q.length() == 0 ? cat + "   " + total + (total == 1 ? " channel" : " channels")
                                         : sideMap.size() + " of " + total + " match \u201c" + q + "\u201d");
    }
    int cur2 = -1;
    for (int j = 0; j < sideMap.size(); j++) if (same(src.get(sideMap.get(j)), cur)) { cur2 = j; break; }
    if (cur2 >= 0) side.setSelection(cur2);
  }
  void openSide() {
    if (srcList().size() < 2 && !searching()) { U.toast(this, live ? "Only one channel in this list" : "Only one item in this list"); return; }
    buildLeft();
    fillRight();
    h.removeCallbacks(hide);
    sideBox.setVisibility(View.VISIBLE);
    sideBox.setTranslationX(-U.dp(this, 640));
    sideBox.animate().translationX(0).setDuration(180).start();
    holdPointerFocusUntilMove();
    take(side);
  }
  boolean acceptPointerFocus(View target) {
    if (sideBox == null || sideBox.getVisibility() != View.VISIBLE) return true;
    for (View v = target; v != null; v = v.getParent() instanceof View ? (View)v.getParent() : null)
      if (v == sideBox) return true;
    return false;
  }
  void closeSide() {
    if (sideBox.getVisibility() != View.VISIBLE) return;
    holdPointerFocusUntilMove();
    sideBox.animate().cancel();
    sideBox.setVisibility(View.GONE);
    take(root);
    showUi();
  }
  // the "New search" row: leave the player and put the cursor back in the search box on the list screen
  void newSearch() { wantNewSearch = true; finish(); }
  // a series picked from the search results: close the player and open that series
  void openSeries(Item it) {
    Intent i = new Intent(this, SeriesActivity.class);
    i.putExtra("id", it.id); i.putExtra("name", it.name); i.putExtra("acct", it.acct); i.putExtra("img", it.img);
    startActivity(i);
    finish();
  }
  // Any unexpected failure while starting a stream must never take the player down: show a short
  // message and leave zapping and the channel list working.
  void playFail(String what, Throwable t) {
    reconnecting = false;   // the attempt is over, failed: the watchdog must not stay held off forever
    if (com.egymayor.tv.BuildConfig.DEBUG) android.util.Log.w("EgyMayorPlayer", what + " failed: " + t);
    try { releaseEng(); } catch (Throwable x) { }
    try { msg.setText("Could not start this channel. Press Up or Down to zap to another one."); showUi(); } catch (Throwable x) { }
  }
  void playIndex(int n) {
    if (n < 0 || n >= items.size()) return;
    playItem(items.get(n));
  }
  // play a channel/episode; a live channel outside the current zap list (picked from another category in the panel) makes its category the new zap list
  void playItem(Item it) { try { playItemBody(it); } catch (Throwable t) { playFail("playItem", t); } }
  void playItemBody(Item it) {
    Zap.tap();                 // a pick in the panel is a press: counted from here when nothing is playing yet
    cancelCd(); saveNow();
    int n = find(items, it);
    if (n < 0) {
      List<Item> l = new ArrayList<>();
      for (Item x : srcList()) if (x.cat.equals(it.cat)) l.add(x);
      if (find(l, it) < 0) l.add(it);
      items = l; n = find(items, it);
    }
    if (!same(cur, it)) lastItem = cur;
    idx = n; startItem(); showUi();
  }
  void goLast() {
    if (live && lastItem != null && !same(lastItem, cur)) playItem(lastItem);
    else if (live) U.toast(this, "No previous channel yet");
  }
  Runnable numRun = new Runnable() { public void run() {
    int n = 0; try { n = Integer.parseInt(numBuf.toString()); } catch (Exception e) { }
    numBuf.setLength(0);
    if (n >= 1 && n <= items.size()) playIndex(n - 1);
    else { msg.setText("No channel " + n); h.postDelayed(new Runnable() { public void run() { if (!finished && eng != null && eng.pos() > 0) msg.setText(""); } }, 1500); }
  } };

  int preferredAspect(Item liveChannel) {
    android.content.SharedPreferences prefs = Store.sp(this);
    int global = prefs.getInt("aspect", DEFAULT_ASPECT);
    if (global < 0 || global >= ASP.length) global = DEFAULT_ASPECT;
    if (liveChannel == null) return global;
    int perChannel = prefs.getInt("asp_" + Store.key(liveChannel), global);
    return perChannel >= 0 && perChannel < ASP.length ? perChannel : global;
  }
  void startItem() { try { startItemBody(); } catch (Throwable t) { playFail("startItem", t); } }
  void startItemBody() {
    cancelCd();
    h.removeCallbacks(reconnect); liveRetryPending = false; reconn = 0; liveRecoveredOnce = false; resetLiveProgress();
    closePlaybackInfo();
    if (diagPanelOn) toggleDiagPanel();
    cur = items.get(idx);
    refreshFavStar();   // the star reads the store the Favourites category reads, on every item that opens
    // The boost he set on this channel comes back with it. Nothing else about the open changes: this is the same
    // LoudnessEnhancer call the volume bar already uses, applied once the engine exists (see the ticker).
    boostDb = Store.boostDb(this, cur);
    leAppliedDb = -1;
    triedBases.clear();
    completedCurrent = false;
    builtinNoFrameSwitch = false;
    firstFrameMs = -1; startedWall = 0;
    showCover();          // no frame of the previous channel may be on the surface while this one opens
    clearLane();          // and nothing said about the last channel may stay on this one
    clearAllStatus();
    // A fresh open starts from the evidence it has, not from an old verdict: an engine that failed here last time may
    // be tried again, which is what keeps a channel from losing a path it never really lost.
    try { Store.clearEngineFailed(this, cur); } catch (Throwable ignored) { }
    resetStreamSamples();
    boolean freshStart = fromPreview; fromPreview = false;
    if (carried != null && !(carriedItem != null && same(cur, carriedItem))) { try { carried.release(); } catch (Throwable t) { } carried = null; carriedItem = null; }
    live = cur.kind.equals("live");
    liveEverPlayed = false;   // a different channel: nothing has played yet
    Trace.reset(); Trace.add("open " + (live ? "live" : cur.kind));
    radioReadyMs=-1;updateRadioLabel();
    CrashReport.screen(crashScreen());
    ReportLog.item(cur);
    seekWarned = false; trkApplied = false; seekAccum = 0; exoSeekFix = false; triedExo = false; triedBuiltin = false; fpsApplied = false;
    cdSkip = false;
    final Item forRecord = cur;
    h.post(new Runnable() { public void run() {
      try { Store.rememberTitle(PlayerActivity.this, forRecord); Store.setLastEp(PlayerActivity.this, forRecord); } catch (Throwable ignored) { }
    } });
    h.removeCallbacks(seekRun);
    aspect = preferredAspect(live ? cur : null);
    aspBtn.setText(ASP[aspect]);
    listBtn.setText(live ? "Channels" : "Episodes"); listBtn.setVisibility(srcList().size() > 1 ? View.VISIBLE : View.GONE);
    sideAd.notifyDataSetChanged();
    ExoEng.liveHeight = live ? Math.max(0, cur.h) : 0;   // what the panel says this channel is, before any frame
    Zap.mark(Zap.URL_A);          // the address for this channel is about to be asked for
    urls = Store.urls(this, cur);
    Zap.mark(Zap.URL_B);          // and here it is
    if (live && urls != null && urls.length > 1) {
      // Start with the form this server answered fastest last time, and on a server we have not learned yet, start with
      // the raw TS address rather than the playlist. An Xtream panel serves the same live stream as .ts and as .m3u8;
      // the playlist costs a second request before the bytes, and it also skips our own byte source, which only feeds
      // a byte stream. The playlist stays as the next candidate, so a channel with no TS twin still plays. A form
      // remembered for this exact channel already decided the order, and the host's habit must not overrule it.
      String h = hostOf(urls[0]);
      int pref = h.length() == 0 ? 1 : Store.sp(this).getInt("form_" + h, 1);
      int perChannel = Store.sp(this).getInt("lfmt_" + Store.baseKey(cur), 0);
      if (perChannel == 0 && pref == 1 && urls[1].toLowerCase().endsWith(".ts")) { String t = urls[0]; urls[0] = urls[1]; urls[1] = t; }
      // The list type he picks in the top bar overrides the memory above: TS first or M3U first, and Auto leaves the
      // memory alone. A channel that only exists in one form is untouched, because there is nothing to reorder.
      int lf = Store.listForm(this);
      if (lf >= 0) {
        String want = lf >= 0 && lf < Store.FORMS.length ? Store.FORMS[lf][1] : ".ts";
        for (int i = 1; i < urls.length; i++) {
          if (urls[i].toLowerCase().endsWith(want) && !urls[0].toLowerCase().endsWith(want)) {
            String t = urls[0]; urls[0] = urls[i]; urls[i] = t; break;
          }
        }
      }
    }
    if (urls == null || urls.length == 0 || urls[0] == null || urls[0].trim().length() == 0) {
      releaseEng();
      msg.setText(radio() ? "This station has no usable stream address. Press Back to choose another station."
          : "This channel has no usable stream address. Press Up or Down to zap to another one.");
      showUi();
      return;
    }
    mimeHint = ""; mimeRead = false; sniffCount = 0; sniffed = null; adviceShown = false;
    decodeRefused = false;
    cand = 0; retries = 0; tsFails = 0; amChecked = false; stallReloads = 0; softVideoTried = false;
    liveOpens = 0; uaRotations = 0; failedAddrs.clear();
    // He asked for this channel, so it gets a fresh verdict: a mark from an earlier failure on an address that could
    // not work does not follow it into a new open. This is the only place a dead mark is cleared by playing, and it
    // clears only the channel he opened.
    try { if (cur != null && "live".equals(cur.kind)) Store.setDead(this, cur, false); } catch (Throwable ignored) { }
    // A channel the playlist rule put on ExoPlayer is opened on the address that is the playlist, not on whichever one
    // the channel lists first: that first address is what spent the first attempt and thirty seconds before the picture.
    // Nothing else changes its address order - a channel that is not a playlist keeps the order it carries.
    if (playlistFirst && urls != null && urls.length > 1) {
      for (int i = 0; i < urls.length; i++) {
        String u = urls[i] == null ? "" : urls[i].toLowerCase(java.util.Locale.ROOT);
        if (u.contains(".m3u8")) { cand = i; break; }
      }
    }
    playlistFirst = false;   // one open uses it; the flag is set again by the next engine choice ExoEng.amode = U.amodeCur(this); ExoEng.safeMode = false; autoSwitched = false; probedUrl = ""; uaTry = 0; forceUa = -1; vOk = false; engRemembered = false;
    // Every new item starts with the same policy as a fresh player open.
    autoMode = Store.engineAuto(this);
    // manual choice first, then the player this exact item used, then the player that worked for this server and
    // account, then the default. urls is already known here, so the server key can be worked out.
    // The engine is chosen before the first request from what is already known: his manual choice, then the engine that
    // last worked here, then the container. No connection is opened to decide this - the container check is the same
    // one sniff the pre-check already makes, so a panel still sees one read per channel, not two.
    Zap.markForce(Zap.PICK);   // the address is known: this replaces the press-time stamp, it does not depend on it being 0
    int baseEng = engineAtOpen(this, cur, urls, radio());
    engIdx = U.enginePos(baseEng);
    // A built-in play of a channel that carries a .ts address opens that address, whatever order the channel holds:
    // the platform player has no load control over a playlist, which is the fault the playlist rule exists for.
    if (urls != null && urls.length > 1) cand = addressFor(U.engineCodes()[engIdx], urls);
    // The engine the rule chose, not his hand: the panel says so, and the failure path below knows to fall back.
    engForPlaylist = !radio() && U.engineCodes()[engIdx] == 1 && Store.savedEngine(this) >= 0
        && urls != null && urls.length > 0 && urls[0] != null
        && urls[0].toLowerCase(java.util.Locale.ROOT).contains(".m3u8") && "live".equals(cur.kind);
    playlistFallback = false;
    warmDone = false; preCancel = false; showCancel(false);
    title.setText(U.s(titleStr()));
    // Nothing that writes to disk belongs between his press and the engine starting. The history, the last-episode
    // record and the report line are all bookkeeping, and on a box with a long history they were seconds of it: the
    // "ask to engine" segment of the ZAP line measured exactly that wait. They now run after the engine is asked to
    // start, on the next turn of the main thread, so they can never sit on the press-to-picture path again.
    final Item opened = cur;
    h.post(new Runnable() { public void run() {
      try {
        Store.addHist(PlayerActivity.this, opened);
        if (live) Store.addLiveHist(PlayerActivity.this, opened);   // Live watch history: what he actually started
        ReportLog.note("engine_choice=" + U.engineNames()[engIdx] + " live=" + live
            + " kind=" + (opened == null ? "" : opened.kind) + " last_worked=" + Store.serverEng(PlayerActivity.this, opened, urls)
            + " per_item=" + Store.playEngine(PlayerActivity.this, opened));
      } catch (Throwable ignored) { }
    } });
    boolean handed = startAt >= 0;
    long p = startPosFor(live, radio(), Store.pos(this, Store.key(cur)), startAt);
    startAt = -1;
    // A position handed over from the preview is used as it is; a resume from history backs up three seconds so the
    // first thing he sees is not the frame he stopped on, and anything under ten seconds starts from the beginning.
    if (!handed) { if (p < 10000) p = 0; else p = Math.max(0, p - 3000); }
    // expanding the corner preview carries the running stream straight over: no new connection, no gap
    boolean adopted = false;
    if (carried != null && carriedItem != null && same(cur, carriedItem)) {
      // Whatever engine the corner was using, it is the same stream already running: take it, do not restart it. This is
      // only ever the SAME channel (same(cur, carriedItem) above), which is what makes it free of the old-scene problem:
      // expanding the preview must not cost a reopen, and it did from 1.1.214 until now.
      Eng c = carried; carried = null; carriedItem = null;
      if (!adopt(c)) { try { c.release(); } catch (Throwable ignored) { } } else adopted = true;
    }
    if (freshStart && !adopted) { msg.setText("Connecting: " + titleOf(cur) + "..."); showUi(); }
    // An adopted player IS the start: asking for another one here is what turned a handover into a second connection,
    // and when the handover failed it left a screen that never drew. The fallback armed in adopt() still reopens.
    if (!adopted && (freshStart || !tryReuse(p))) startEngine(p);
  }

  void resetLiveProgress() {
    okTicks = 0; lastLivePos = -1; liveAdvanced = false;
    lastLiveMove = android.os.SystemClock.elapsedRealtime();
  }
  // take over a player that is already running: attach a fresh surface to the same ExoPlayer and keep playing.
  // Anything going wrong falls back to a normal start, so the worst case is the reconnect we had before.
  // Take the running player from the preview instead of starting another one. Same stream, same connection, same
  // position; the only thing that changes is which surface it draws on.
  boolean adopt(Eng c) {
    try {
      releaseEng();
      if (c instanceof ExoEng && !((ExoEng) c).canCarryView()) return false;
      final boolean builtin = c instanceof BuiltinEng;
      eng = c;
      // An engine that came from the corner preview may not know whether this is a live channel, and that hint is what
      // allows our own byte supply at all. The item being opened is the authority, so it is set again here.
      if (c instanceof BuiltinEng) ((BuiltinEng) c).liveHint = live;
      engIdx = c instanceof ExoEng ? U.enginePos(1) : U.enginePos(0);
      c.rebind(makeCb(c));
      // The one surface swap: the player this screen inherited is pointed at this screen's surface. The preview's own
      // surface is going away at the same moment, and its callback may not touch the player (see BuiltinEng.attach).
      bindScreenTo(c, U.engineNames()[engIdx]);
      if (c instanceof ExoEng) {
        ExoEng ex = (ExoEng) c;
        chanBufMs = ex.liveStartMs;
        ex.resetFrame();
        holder.set(aspect, 0, 0);
      }
      startGen++; audioGen = startGen; amOk = false; vOk = false; resetLiveProgress();
      carriedIn = true;
      startedWall = android.os.SystemClock.elapsedRealtime();
      firstFrameMs = builtin && c.frameAtMs() > 0 ? 1 : -1;   // it was already drawing in the preview
      if (builtin) armCarryFallback(c, startGen);
      h.removeCallbacks(watchdog); wd = 0; h.postDelayed(watchdog, 12000);
      title.setText(U.s(titleStr())); clearSay(); msg.setText("");
      ReportLog.note("carried engine=" + U.engineNames()[engIdx] + " into the player screen");
      return true;
    } catch (Throwable t) { eng = null; try { c.release(); } catch (Throwable t2) { } return false; }
  }
  /**
   * A box that refuses the surface swap must land on today's behaviour, not on a dead screen: if the inherited player has
   * not drawn anything a second and a half after the bind, it is released and the channel is opened the old way, with the
   * frozen frame covering the gap. Only ever one connection: the inherited one is released before the new one is asked
   * for.
   */
  /** Did the inherited player fail to take the new surface? Only when it has neither drawn a frame nor advanced. */
  static boolean carryFailed(long frameAtMs, long posMs) { return frameAtMs <= 0 && posMs <= 0; }
  void armCarryFallback(final Eng c, final int gen) {
    h.postDelayed(new Runnable() { public void run() {
      try {
        if (finished || gen != startGen || eng != c) return;
        if (!carryFailed(c.frameAtMs(), c.pos())) return;      // it is drawing or advancing: the swap worked
        String why = (c instanceof BuiltinEng && ((BuiltinEng) c).displayRefused)
            ? "reason=setDisplay refused by the box" : "reason=no frame within 1.5 s of the surface swap";
        ReportLog.note("carry_fallback engine=" + U.engineNames()[engIdx] + " " + why);
        long at = Math.max(0, c.pos());
        eng = null; try { c.release(); } catch (Throwable t) { }
        startEngine(at);
      } catch (Throwable t) { }
    } }, 1500);
  }
  int startGen = 0;
  void startEngine(final long pos) { try { startEngine1(pos); } catch (Throwable t) { playFail("startEngine", t); } }
  void startEngine1(final long pos) {
    lastStartPos = pos; warmOpen = false;
    // A reconnect marks itself in progress: the stall watchdog must not fire on top of one that is already running, or
    // a single dip becomes a loop of reopens that never lets the picture come back.
    reconnecting = true;
    reopenPending = false;   // the reopen is running now, not waiting on the clock
    if (tPick == 0) tPick = System.currentTimeMillis();
    tStart = System.currentTimeMillis(); tFirst = 0;
    Zap.begin();
    resetStreamSamples();
    userPaused = false;
    carriedIn = false;
    try { Trace.add("start " + U.engineNames()[engIdx] + " cand " + cand + (reconnecting ? " (reconnect)" : "")); } catch (Throwable ignored) { }
    clearSay(); msg.setText("");
    msg.setOnClickListener(null); msg.setFocusable(false);
    audioHintShown = false;
    boolean had = eng != null;
    readyOnce = false; steppedThis = false; h.removeCallbacks(stallCheck);
    h.removeCallbacks(reconnect); liveRetryPending = false;
    resetLiveProgress();
    h.removeCallbacks(watchdog); wd = 0;
    // Armed here, before the first await, so a start that never gets past its pre-check still fails visibly instead of
    // leaving the screen at Loading with nothing watching. The later arming points simply restart the count.
    h.postDelayed(watchdog, 12000);
    // Two clocks, not one. A start that has never produced a frame is on the short one: four seconds is enough for a
    // slow connect, and after it the channel's other address form is tried at once instead of waiting for the twelve
    // second tick. Only a channel that has played and then stopped is on the long clock, which is the stall window.
    formRetried = false;
    h.removeCallbacks(formRetry);
    if (live) h.postDelayed(formRetry, 4000);
    // The running ExoPlayer is stopped and parked for the next stream, not thrown away. Every other engine, and any
    // ExoPlayer that reported an error, is released exactly as before.
    if (eng != null) {
      Eng o = eng; eng = null;
      if (o instanceof ExoEng) parkExo((ExoEng) o);
      else { try { o.release(); } catch (Throwable t) { } }
    }
    final int g = ++startGen;
    if (had) { msg.setText("Switching..."); h.postDelayed(new Runnable() { public void run() { if (g == startGen && !finished) startEngine2(pos); } }, 400); }
    else startEngine2(pos);
  }

  String probedUrl = "", probeNote = "";
  // What the panel actually sends for this stream, read from its first bytes; empty means the suffix decides.
  String mimeHint = "";
  ExoEng.Sniff sniffed;          // what the first bytes said about this stream: container and codecs
  boolean adviceShown;
  int sniffCount;            // ranged reads made for this stream: 1 is the normal number, and the panel shows it
  boolean mimeRead;   // the decision above has been made for this stream, so it is never asked twice
  int forceUa = -1, uaTry = 0;
  boolean softVideoTried;   // this file has already been retried on the software video decoder
  void startEngine2(final long pos) { try { startEngine2Body(pos); } catch (Throwable t) { playFail("startEngine2", t); } }
  void startEngine2Body(final long pos) {
    clearSay(); msg.setText("");
    int code = U.engineCodes()[engIdx];
    // A live channel's playlist is read ahead, on its own thread, the moment the start begins: the built-in player has
    // to know what the playlist says before it can be pointed at our source, and that read is the one request that
    // would otherwise sit between his press and the picture.
    try { if (live && code == 0 && urls != null && cand >= 0 && cand < urls.length) HlsFeed.warm(urls[cand], ExoEng.ua); } catch (Throwable ignored) { }
    // The old engine let go a moment ago: the account allows one connection, so the new one waits out the handover
    // instead of asking while the old socket is still closing. Once per start, because the second pass sees a wait of 0.
    long wait = lastReleasedCode >= 0 && U.engineCodes()[engIdx] != lastReleasedCode
        ? handoverWait(lastReleaseAt == 0 ? 0 : android.os.SystemClock.elapsedRealtime() - lastReleaseAt) : 0;
    if (wait > 0) {
      try { Trace.add("handover wait " + wait + " ms"); } catch (Throwable ignored) { }
      h.postDelayed(new Runnable() { public void run() { if (!finished) startEngine(pos); } }, wait);
      return;
    }
    String ex = cur.ext.toLowerCase();
    boolean simple = ex.equals("mp4") || ex.equals("m4v") || ex.equals("3gp");
    if (code == 0 && autoMode && !autoSwitched && !live && !radio() && !simple) { autoSwitched = true; say(SAY_PROGRESS, "Built-in player: this file is not mp4. If it has AC3 or DTS audio the built-in player cannot decode it - Media3 in the Player menu can."); }
    if (code == 3) { external(pos); return; }
    // A live TS address is never gated by the probe. The probe is a film-shaped guess - 2.5 s to connect, 3 s to the
    // first byte - and a live TS stream legitimately sends nothing until it has a keyframe, so a healthy channel was being
    // declared dead and we moved to its playlist, which is the buffering he reported while Muse plays the same channel on
    // its .ts address. The player is the truth here, and the watchdog bounds it.
    // EVERY live channel skips the probe, not only a .ts one. The probe is a film-shaped guess - 2.5 s to connect and
    // 3 s to the first byte - and it sits in front of the player, so a playlist channel on the built-in player paid up
    // to 5.5 s of "Checking server..." before the player was even asked. A live stream, playlist or TS, legitimately
    // sends nothing until it has something to send; the player is the truth here and the watchdog bounds it.
    boolean liveSkipProbe = skipProbe(live, radio());
    if (liveSkipProbe) { try { ReportLog.note("precheck_skipped live " + ReportLog.redact(urls[cand])); } catch (Throwable ignored) { } }
    if (!liveSkipProbe && (code == 0 || code == 1) && !urls[cand].equals(probedUrl) && (forceUa >= 0 || !knownGood(urls[cand]))) {
      final int g = startGen; final String url = urls[cand]; final int fc = forceUa;
      msg.setText("Checking server...");
      preCancel = false; showCancel(true);
      new Thread(new Runnable() { public void run() {
        final String note = precheck(url, fc);
        final String mh = wantMime(url);
        h.post(new Runnable() { public void run() { showCancel(false); if (g == startGen && !finished) { probedUrl = url; probeNote = note; mimeHint = mh; mimeRead = true; forceUa = -1; startEngine3(pos); } } });
      } }).start();
      return;
    }
    // The check was skipped (live, or a server that already answered): read the first bytes anyway, off the main
    // thread, because the suffix is not evidence of what the panel sends.
    // Live starts now. The container read is the one thing in front of the picture that is not the player's own work: it
    // was 3.5 s of his 4.5 s zap, and the server already tells us the form in the URL. The read still happens - after the
    // first frame, as advice - so a channel that needs a different player still says so, it just cannot delay the picture.
    if (code == 1 && !mimeRead && !live) {
      final int g2 = startGen; final String url2 = urls[cand];
      msg.setText("Checking server..."); showCancel(true);
      new Thread(new Runnable() { public void run() {
        final String mh = wantMime(url2);
        h.post(new Runnable() { public void run() { showCancel(false); if (g2 == startGen && !finished) { mimeHint = mh; mimeRead = true; startEngine3(pos); } } });
      } }).start();
      return;
    }
    EngState.quickAttempt = attemptsRemain();
    EngState.lastGoodBps = cur == null ? 0 : Store.bitrate(this, cur);
    startEngine3(pos);
  }

  // What to state on the MediaItem: the bytes for a live channel (always), the suffix for a film that has one, and the
  // bytes for a film that does not.
  /**
   * Is the container read in front of the start? Never for live: the picture starts on what the server already tells us and
   * the read runs after the first frame. For a film it is still in front, but only when the suffix does not already answer.
   */
  static boolean readBeforeStart(boolean live, boolean knownSuffix) { return !live && !knownSuffix; }
  String wantMime(String url) {
    try {
      if (live) return "";   // the picture is not waiting for a read; liveMime is read after the first frame (readLiveAfterFrame)
      if (ExoEng.knownSuffix(url)) { sniffed = null; return ""; }
      Zap.mark(Zap.READ_A); sniffed = ExoEng.sniff(url, false); Zap.mark(Zap.READ_B);
      return sniffed.mime;
    } catch (Throwable t) { sniffed = null; return ""; }
  }
  /**
   * The live read, moved off the start path: run once the picture is up, on a worker, so its answer can only ever be
   * advice. It never touches the playing stream, and it is skipped entirely when this host has not proved it carries a
   * second connection - the same guard the connection warm uses.
   */
  void readLiveAfterFrame() {
    try {
      if (!live || mimeRead || finished || urls == null || cand < 0 || cand >= urls.length) return;
      final String url = urls[cand];
      String wh = "";
      try { wh = new java.net.URL(url).getHost(); } catch (Throwable t) { return; }
      if (!Store.warmAllowed(this, wh)) { ReportLog.note("live_read_skipped host=" + wh); return; }
      mimeRead = true;
      final int g = startGen;
      new Thread(new Runnable() { public void run() {
        final ExoEng.Sniff s2 = ExoEng.sniff(url, true);
        h.post(new Runnable() { public void run() {
          if (finished || g != startGen) return;
          sniffed = s2;
          ReportLog.note("live_read_after_frame mime=" + s2.mime + " video=" + s2.video + " audio=" + s2.audio);
          showDecoderAdvice();
        } });
      } }).start();
    } catch (Throwable ignored) { }
  }
  // The codec advice for what the first bytes said, shown once per open, never blocking and never switching anything.
  void showDecoderAdvice() {
    try {
      String a = ExoEng.decoderAdvice(U.engineCodes()[engIdx], sniffed);
      if (a.length() == 0) return;
      if (!say(SAY_PICTURE, a)) return;
      msg.setFocusable(true);
      msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { msg.setOnClickListener(null); msg.setFocusable(false); pickPlayer(); } });
      showUi();
      ReportLog.note("decoder_advice engine=" + U.engineNames()[engIdx] + " video=" + (sniffed == null ? "" : sniffed.video)
          + " audio=" + (sniffed == null ? "" : sniffed.audio));
    } catch (Throwable t) { }
  }

  boolean diagOn() { return U.diagOn(this); }
  /** The gate's memory test, in one place so it can be checked without a player on screen: a host that answered
      before and whose working player name we kept needs no check, because the check has nothing left to find. */
  static boolean hostRemembered(long answeredAt, boolean playerNameKept) {
    return answeredAt > 0 && playerNameKept;
  }
  // server already passed a check recently (or the user turned the check off / it is live): skip the pre-check
  boolean knownGood(String url) {
    String host = "";
    try { host = new java.net.URL(url).getHost(); } catch (Exception e) { }
    android.content.SharedPreferences sp = Store.sp(this);
    int pc = sp.getInt("precheck", 0);
    if (pc == 1) return false;
    boolean recent = System.currentTimeMillis() - sp.getLong("ok_" + host, 0) < 600000;
    // A host that answered before, with the player name that worked kept per host, needs no check: the check's whole
    // job is to find that name and to prove the host answers, and both are already in hand. Nothing extra connects
    // beside the engine. A host that answers now and refuses later still says so plainly: the player's own error
    // carries the code, stopOnRefusal puts the same words on screen, and his press on that runs the check with the
    // next player name.
    boolean remembered = hostRemembered(sp.getLong("ok_" + host, 0), sp.contains("ua_" + host));
    if (pc == 2 || live || recent || remembered) {
      ExoEng.ua = Api.UAS[sp.getInt("ua_" + host, 0) % Api.UAS.length];
      if (!live && pc != 2) ExoEng.safeMode = !sp.getBoolean("rng_" + host, true);
      probeNote = "Server check skipped";
      try { ReportLog.note("precheck_skipped " + (remembered ? "host remembered" : recent ? "host answered recently" : pc == 2 ? "check off" : "live") + " " + ReportLog.redact(url)); } catch (Throwable ignored) { }
      return true;
    }
    return false;
  }
  // which live stream form (.m3u8 or .ts) this server actually started fastest last time: tried first next time
  static String hostOf(String u) { try { return new java.net.URL(u).getHost(); } catch (Exception e) { return ""; } }
  void rememberForm() {
    try {
      if (!live || urls == null || cand < 0 || cand >= urls.length) return;
      String h = hostOf(urls[cand]); if (h.length() == 0) return;
      Store.sp(this).edit().putInt("form_" + h, urls[cand].toLowerCase().endsWith(".ts") ? 1 : 0).apply();
    } catch (Throwable t) { }
  }
  // A picture that stops while the sound keeps going, recorded at the moment it happens: the count, when, and what our
  // own supply was doing then. It heals itself, so nothing else in the panel would ever show it.
  int freezes; String freezeLine = "";
  void notePictureLag() {
    try {
      freezes++;
      String src = "";
      try { src = (eng instanceof BuiltinEng && ((BuiltinEng) eng).src != null) ? ((BuiltinEng) eng).src.state()
              : (eng == null ? "no engine" : "direct URL (the player's own connection)"); } catch (Throwable ignored) { }
      long since = startedWall > 0 ? android.os.SystemClock.elapsedRealtime() - startedWall : -1;
      freezeLine = "FREEZES " + freezes + "   last " + (since < 0 ? "at start" : (since / 1000) + " s in")
          + "   " + src;
      ReportLog.note("picture_lag n=" + freezes + " " + src);
    } catch (Throwable ignored) { }
  }
  /** Why the address in use is the one in use, in four words: it is what "FORM m3u8" never said. */
  String formWhy() {
    try {
      if (live) {
        if (tsFails > 0) return "TS tried, " + tsFails + " failed";
        int lf = Store.listForm(this);
        if (lf >= 0) return "forced by the list type";
        int perChannel = Store.sp(this).getInt("lfmt_" + Store.baseKey(cur), 0);
        if (perChannel == 1) return "this channel played HLS before";
        if (perChannel == 0 && Store.sp(this).getInt("lfmt_" + Store.baseKey(cur), 2) == 2) return "TS first (default)";
        String h = urls != null && urls.length > 0 ? hostOf(urls[0]) : "";
        if (h.length() > 0 && Store.sp(this).getInt("form_" + h, 1) == 0) return "this server played HLS before";
        return "TS first";
      }
      return "catalogue";
    } catch (Throwable t) { return "unknown"; }
  }
  // Set when the engine was chosen by the playlist rule rather than by his hand: the panel names it, and a failure on
  // ExoPlayer falls back to the built-in player once instead of leaving him with a channel that does not open.
  static boolean engForPlaylist;
  static boolean engForContainer;   // the engine was chosen by the container rule, not by his hand
  static boolean playlistFirst;     // the playlist rule fired: open the playlist address first, not whichever is listed first
  boolean playlistFallback;
  int tsFails;   // how many times the TS form of this channel has failed in this session
  // Which of this channel's addresses have actually failed since it was opened. The dead verdict is taken from this,
  // so an address that was never tried cannot be counted as tried and a channel that plays on its other address is
  // never marked dead.
  final java.util.HashSet<Integer> failedAddrs = new java.util.HashSet<>();
  /** The index of this channel's TS address among its candidates, or -1 when it has none. */
  int tsIndex() {
    if (urls == null) return -1;
    for (int i = 0; i < urls.length; i++)
      if (urls[i] != null && urls[i].toLowerCase(java.util.Locale.ROOT).endsWith(".ts")) return i;
    return -1;
  }
  Eng.CB makeCb(final Eng mine) {
    return new Eng.CB() {
      public void onEnd() { h.post(new Runnable() { public void run() { if (mine == eng) ended(); } }); }
      public void onError(final String m) { h.post(new Runnable() { public void run() {
        // The engine's own words, kept raw: this is the string the panel could never show, and the one that names a
        // failure we do not recognise. Scrubbed of addresses when it is drawn.
        if (mine == eng) { lastRaw = m == null ? "" : m; try { Trace.add("engine error"); } catch (Throwable ignored) { } failed(m); }
      } }); }
      public void onNote(final String m) { h.post(new Runnable() { public void run() { if (mine == eng) {
        // The built-in player cannot decode AC3, EAC3, DTS or TrueHD, and it must not play on with no sound or switch
        // engines behind his back. It says what the audio is and what to do, and stops.
        // A cannot-decode verdict is the answer for this stream: a later buffering or loading note must not replace it.
        if (decodeRefused && (m.length() == 0 || m.equals("Buffering...") || m.equals("Loading..."))) return;
        if (m.equals("\u0001LAG")) { notePictureLag(); return; }
        if (m.equals("\u0001NOHEVC")) {
          decodeRefused = true;
          String alt = U.engineNames()[U.enginePos(1)];
          if (!say(SAY_REFUSAL, "This channel is HEVC video, which the built-in player cannot decode. Press the Player menu and choose " + alt + ".")) return;
          msg.setFocusable(true);
          msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { msg.setOnClickListener(null); msg.setFocusable(false); pickPlayer(); } });
          showUi();
          return;
        }
        if (m.equals("\u0001NOPREPARE")) {
          // A film: retry once with the container read from the bytes before saying anything about the Player menu.
          if (!live && !radio() && !containerRetried) { retryAsDetected("no prepare"); return; }
          decodeRefused = true;
          String alt = U.engineNames()[U.enginePos(1)];
          if (!say(SAY_REFUSAL, "The built-in player could not open this stream. Its format is probably one this TV's own player cannot decode. Press the Player menu and choose " + alt + ".")) return;
          msg.setFocusable(true);
          msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { msg.setOnClickListener(null); msg.setFocusable(false); pickPlayer(); } });
          showUi();
          return;
        }
        if (m.equals("\u0001NOAUDIO")) {
          decodeRefused = true;
          if (!say(SAY_REFUSAL, "This file's audio is AC3 or DTS, which the built-in player cannot decode. Pick Media3 in the Player menu to hear it.")) return;
          msg.setFocusable(true);
          msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { msg.setOnClickListener(null); msg.setFocusable(false); pickPlayer(); } });
          showUi();
          return;
        }
        // Hardware video first, software second, per file: a decoder that cannot take this file is not a reason to
        // drop out of Media3. The fallback is recorded, so his next report says whether the hardware path was the
        // problem rather than leaving us to guess.
        if (m.startsWith("\u0001NOVIDEO ")) {
          String c = U.codecName(m.substring(9));
          if (mine instanceof ExoEng && !softVideoTried && !live) {
            softVideoTried = true;
            ExoEng.videoPref = 2;   // software only, for this file
            ReportLog.note("video_fallback codec=" + c + " from=hardware to=software");
            say(SAY_PROGRESS, "The hardware decoder cannot play " + c + " video. Trying the software decoder...");
            long at = Math.max(0, mine.pos());
            releaseEng(); startEngine(at);
            return;
          }
          nameThePlayer("This TV has no decoder for " + c + " video in Media3, software included.", 0);
          return;
        }
        if (m.startsWith("\u0001NOAUDIOSUP ")) { String c = U.codecName(m.substring(12)); nameThePlayer("No sound: this TV has no Media3 decoder for " + c + " audio.", 0); return; }
        if (m.length() == 0) { if(radio()&&radioReadyMs<0&&startedWall>0)radioReadyMs=(int)Math.max(0,android.os.SystemClock.elapsedRealtime()-startedWall); ReportLog.player(U.engineNames()[engIdx], "ready");
          // Which video decoder actually ran, and whether it was the software fallback: his next report then says
          // whether the hardware path is the problem instead of leaving it to be guessed.
          if (mine instanceof ExoEng) ReportLog.note("playing engine=Media3 video_decoder=" + ReportLog.code(ExoEng.platVideo) + " video_pref=" + ExoEng.videoPref + (softVideoTried ? " fallback=software" : "") + " audio_mode=" + ExoEng.amode);
          readyOnce = true; h.removeCallbacks(stallCheck); rememberEng(); rememberFmt();
          reopenPending = false; stallPending = false; clearStopLine();
          final Item started = cur;
          h.postDelayed(new Runnable() { public void run() {
            // It played for 45 s without a stall and without a reopen: that is a clean start, and a channel marked slow
            // pays one of its two back here.
            if (!finished && !wasStopped && stallTries == 0 && !steppedThis) Store.cleanStart(PlayerActivity.this, started);
          } }, 45000); }
        else if (m.equals("Buffering...")) { ReportLog.player(U.engineNames()[engIdx], "buffering"); armStall(); }
        if (say(SAY_PROGRESS, U.s(m)) && U.s(m).length() > 12) { showUi(); } } } }); }
    };
  }
  // zapping / next episode: keep the same ExoPlayer and just load the new item
  boolean tryReuse(long pos) {
    try {
      if (!(eng instanceof ExoEng) || U.engineCodes()[engIdx] != 1 || finished) return false;
      ExoEng ex = (ExoEng) eng;
      if (!knownGood(urls[0])) return false;
      if (ex.madeLive != live || ex.madeAmode != ExoEng.amode || ex.madeSafe != ExoEng.safeMode || !ex.madeUa.equals(ExoEng.ua) || ex.lastErr.length() > 0) return false;
      if (ex.level() != U.bufStart(this, acct())) return false;   // the cushion he picked must be the one in force
      cand = 0; startGen++; audioGen = startGen; amOk = false; vOk = false;
      readyOnce = false; steppedThis = false; h.removeCallbacks(stallCheck);
      clearSay(); msg.setText("");
      h.removeCallbacks(watchdog); wd = 0; h.postDelayed(watchdog, 12000);
      if (live) { chanBufMs = loadChanBuf(); ex.setLiveStartMs(chanBufMs); }
      startedWall = android.os.SystemClock.elapsedRealtime(); firstFrameMs = -1;radioReadyMs=-1;
      showCover();
      ex.play(urls[0], pos, makeCb(ex));
      applySpeed(false);
      holdLaneForPlayback();
      return true;
    } catch (Throwable t) { return false; }
  }

  // One player name at a time, and every step of it on screen. 1.1.119 made this a single attempt and stopped the
  // player on a refusal, which broke playback on a panel that refuses our default name and accepts another - the
  // case the old silent chain was quietly handling. The chain is back, but it is no longer silent: the message says
  // which name is being tried, and the provider's own answer with its code is what it ends on.
  /** A live stream is never gated by the server probe: the player is the truth and the watchdog bounds the wait. */
  static boolean skipProbe(boolean live, boolean radio) { return live && !radio; }
  String precheck(String url, int force) {
    android.content.SharedPreferences sp = Store.sp(this);
    String host = "";
    try { host = new java.net.URL(url).getHost(); } catch (Exception e) { }
    int saved = sp.contains("ua_" + host) ? sp.getInt("ua_" + host, 0) : 0;
    int first = force >= 0 ? ((force % Api.UAS.length) + Api.UAS.length) % Api.UAS.length : Math.max(0, Math.min(Api.UAS.length - 1, saved));
    StringBuilder all = new StringBuilder();
    int lastCode = 0;
    for (int k = 0; k < Api.UAS.length; k++) {
      if (preCancel) return "";
      final int i = (first + k) % Api.UAS.length;
      if (k > 0) { final String trying = "The provider refused that player name. Trying " + Api.UA_NAMES[i] + " once..."; h.post(() -> { if (!finished) { msg.setText(trying); showUi(); } }); }
      // 2.5 s to connect and 3 s for the first byte: a panel that will answer answers well inside that, and a dead one
      // is declared dead instead of holding the screen. Three names at worst is about 16 s, not 36.
      String[] r = Api.probe(url, Api.UAS[i], 2500, 3000);
      int c = Integer.parseInt(r[0]);
      if (c == 200 || c == 206) {
        ExoEng.ua = Api.UAS[i];
        if (i != saved) sp.edit().putInt("ua_" + host, i).apply();
        boolean rng = c == 206;
        sp.edit().putLong("ok_" + host, System.currentTimeMillis()).putBoolean("rng_" + host, rng).apply();
        if (!live && !rng) ExoEng.safeMode = true;
        return "Server OK: HTTP " + c + (rng ? " (seeking works)" : " (server ignores Range: compat mode)") + ", player name " + Api.UA_NAMES[i];
      }
      lastCode = c;
      all.append(Api.UA_NAMES[i]).append(" -> ").append(c == 0 ? r[1] : "HTTP " + c).append("; ");
      // Nothing answered: that is the line or the address, and a different player name cannot fix it. Stop here rather
      // than spending two more timeouts on a host that is not replying.
      if (c == 0) break;
    }
    if (preCancel) return "";
    ExoEng.ua = Api.UAS[first];
    if (lastCode == 401 || lastCode == 403) { providerRefused = true; return refusedText(lastCode); }
    return "The server answered " + (lastCode == 0 ? "nothing" : "HTTP " + lastCode) + " (" + all.toString().trim() + ").";
  }

  /** The provider's refusal, in his words: what it is, what it is not, and what to do about it. */
  static String refusedText(int code) {
    return "The provider refused the connection (HTTP " + (code > 0 ? code : 401) + "). That is the account's own "
        + "connection limit or a blocked client, not the player. Close other players or devices, then press OK here to try again.";
  }

  // Set when the provider itself refused the connection: one retry is honest, a loop is not.
  volatile boolean providerRefused;

  // The line the next report comes from: the first frame, the engine, the buffer level and how many times it went
  // back to buffering since. Kept up to date so a rebuffer shows the level it happened at.
  // The Info key: everything the header readout cannot hold, from the same fields it uses, so the two never disagree.
  AlertDialog playbackInfo;
  // The menu that is up, whichever of Player, Buffer, List or the action list it is. One at a time: opening the INFO
  // panel closes it, and opening a menu closes the panel, so two windows can never be on the screen together.
  AlertDialog openPicker;
  void closePlaybackInfo() { h.removeCallbacks(infoTick); if (playbackInfo != null) playbackInfo.dismiss(); playbackInfo = null; infoView = null; }
  /**
   * The remote's INFO window used to be a photograph: one StringBuilder, one setMessage, one show(), and nothing that
   * ever re-read it. It is rebuilt from infoText() once a second now, from this tick and not from the playback ticker,
   * so it keeps moving while the channel is stalled, dead or paused. One short pass: a string build and one setText.
   */
  final Runnable infoTick = new Runnable() { public void run() {
    if (playbackInfo == null || !playbackInfo.isShowing() || finished) return;
    try {
      if (android.os.SystemClock.elapsedRealtime() - lastSampleAt >= 900) sampleStream();
      TextView v = infoView;
      if (v == null && playbackInfo != null) { infoView = v = playbackInfo.findViewById(android.R.id.message); }
      if (v != null) { String t = fitInfo(infoText()); if (!t.contentEquals(v.getText())) v.setText(t); }
    } catch (Throwable ignored) { }
    h.postDelayed(this, 1000);
  } };
  void showInfoDialog() {
    if (playbackInfo != null && playbackInfo.isShowing()) { closePlaybackInfo(); return; }
    try {
      AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Playback").setMessage("")
          .setPositiveButton("Close", null).create();
      playbackInfo = dialog;
      dialog.setOnDismissListener(d -> { if (playbackInfo == dialog) { playbackInfo = null; infoView = null; h.removeCallbacks(infoTick); } });
      dialog.setOnKeyListener((d, key, event) -> {
        if (key != KeyEvent.KEYCODE_INFO && key != KeyEvent.KEYCODE_BACK) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) closePlaybackInfo();
        return true;
      });
      dialog.show();
      // The platform's own message view, so the window keeps the look it always had. It is filled from infoText() and
      // rewritten by the tick below, once a second, from its own handler and not from the playback ticker.
      try { infoView = dialog.findViewById(android.R.id.message); } catch (Throwable ignored) { infoView = null; }
      if (infoView != null) infoView.setText(fitInfo(infoText()));
      h.removeCallbacks(infoTick);
      h.postDelayed(infoTick, 250);
    } catch (Throwable t) {
      if (msg != null) msg.setText("The info panel could not be opened.");
    }
  }
  /** Everything the INFO window shows, from the same fields the big panel uses, so the two can never disagree. */
  /**
   * The remote's window gets the same rule as the panel: it fits between the two bars and never scrolls. If the whole
   * text is too tall, whole lines are dropped from the end - the buffer and rebuffer lines go before the channel, the
   * engine and the start time - and the last line says so.
   */
  String fitInfo(String text) {
    try {
      TextView v = infoView;
      if (v == null) return text;
      int w = Math.max(U.dp(this, 240), getResources().getDisplayMetrics().widthPixels - U.dp(this, 64));
      int avail = panelSpace();
      v.setText(text);
      // UNSPECIFIED for the same reason as the panel: AT_MOST caps the answer and nothing ever gets shortened.
      v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.UNSPECIFIED);
      if (v.getMeasuredHeight() <= avail) return text;
      String[] lines = text.split("\n");
      for (int keep = lines.length - 1; keep >= 4; keep--) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < keep; i++) { if (i > 0) b.append("\n"); b.append(lines[i]); }
        b.append("\n(shortened to fit)");
        String t = b.toString();
        v.setText(t);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                  android.view.View.MeasureSpec.UNSPECIFIED);
        if (v.getMeasuredHeight() <= avail) return t;
      }
    } catch (Throwable ignored) { }
    return text;
  }
  String infoText() {
    try {
      StringBuilder b = new StringBuilder();
      if (cur != null) {
        b.append(radio() ? "Station: " : "Channel: ").append(titleOf(cur));
        String srv = "";
        try {
          for (Account a : Store.accounts(this)) if (a.id != null && a.id.equals(cur.acct)) srv = a.name == null ? "" : a.name;
        } catch (Throwable ignored) { }
        if (srv.length() > 0) b.append("\nServer: ").append(srv);
      }
      b.append("\n\nEngine: ").append(U.engineNames()[engIdx]);
      if (firstFrameMs >= 0) b.append(" · started in ").append(String.format(java.util.Locale.US, "%.1f", firstFrameMs / 1000f)).append(" s");
      String codec = "";
      // The decoder that actually ran, labelled from the platform's own choice - not from our preference. This line
      // is the diagnostic now: it says hardware or software for picture and for sound, and names both.
      try {
        if (eng instanceof ExoEng) {
          ExoEng ex = (ExoEng) eng;
          String v = ex.videoDecoderLine(), a = ex.audioDecoderLine();
          if (v.length() > 0) b.append("\nVideo decoder: ").append(v);
          if (a.length() > 0) b.append("\nAudio decoder: ").append(a);
        }
      } catch (Throwable ignored) { }
      try {
        if (eng instanceof ExoEng) {
          ExoEng ex = (ExoEng) eng;
          String mime = ex.videoMime();
          if (mime != null && mime.length() > 0) b.append("\nCodec: ").append(mime);
          float f = ex.fps();
          if (f > 0) b.append("\nFrame rate: ").append(String.format(java.util.Locale.US, "%.2f", f)).append(" fps");
          int h = ex.videoHeight();
          if (h > 0) b.append("\nResolution: ").append(ex.videoWidth()).append("x").append(h);
        }
      } catch (Throwable ignored) { }
      if(radio()){b.append("\nAudio only (no video frame)");if(eng instanceof ExoEng){String a=((ExoEng)eng).audioMime();if(a!=null)b.append("\nAudio codec: ").append(a);}if(radioReadyMs>=0)b.append("\nAudio ready: ").append(radioReadyMs).append(" ms");}
      if (firstFrameMs >= 0) b.append("\nStart: ").append(String.format(java.util.Locale.US, "%.1f s", firstFrameMs / 1000f));
      if (live && eng instanceof ExoEng) b.append("\nStart buffer: ").append(chanBufMs).append(" ms (this channel, learned)");
      else if (live && eng instanceof BuiltinEng) b.append("\nStart buffer: managed by Built-in");
      try {
        if (eng instanceof ExoEng) {
          ExoEng ex = (ExoEng) eng;
          b.append("\nBuffered ahead: ").append(ex.bufferedAheadMs() / 1000).append(" s");
          b.append("\nRebuffers: ").append(ex.rebuffers);
        }
      } catch (Throwable ignored) { }
      return b.toString();
    } catch (Throwable t) { return "The info panel could not be read."; }
  }

  void noteFirstFrame() {
    if (tFirst == 0) tFirst = System.currentTimeMillis();
    // off unless the first-frame readout is explicitly switched on: he is watching television, not a diagnostic
    if (!diagOn() || !Store.sp(PlayerActivity.this).getBoolean("ffdebug", false) || eng == null) return;
    int reb = eng instanceof ExoEng ? ((ExoEng) eng).rebuffers : -1;
    msg.setText("First frame " + String.format(java.util.Locale.US, "%.1f", firstFrameMs / 1000f) + " s \u00B7 " + U.engineNames()[engIdx]
        + " \u00B7 buffer " + Store.sp(PlayerActivity.this).getInt("buf", -1)
        + (reb >= 0 ? " \u00B7 rebuffers " + reb : ""));
  }

  // Time from the engine start to the first frame actually rendered, per engine and per buffer setting. It is what
  // a start-up change has to be judged by, and the only place it can be measured is the box that plays the stream.
  // The adaptive live start buffer, per channel. Start tight, grow in steps when a tune renders nothing, remember what
  // this channel needed, and let it decay again when a channel starts comfortably at a lower value.
  int chanBufMs = ExoEng.LIVE_START_MS;
  String chanBufKey() {
    return chanBufKey(cur);
  }
  static String chanBufKey(Item item) {
    if (item == null) return "";
    String u = item.url == null || item.url.length() == 0 ? item.id : item.url;
    return "bufms_" + Math.abs((item.acct + "|" + u).hashCode());
  }
  int loadChanBuf() { return loadChanBuf(this, cur); }
  static int loadChanBuf(Context context, Item item) {
    try {
      int v = Store.sp(context).getInt(chanBufKey(item), ExoEng.LIVE_START_MS);
      return Math.max(ExoEng.LIVE_START_MIN, Math.min(ExoEng.LIVE_START_MAX, v));
    } catch (Throwable t) { return ExoEng.LIVE_START_MS; }
  }
  void saveChanBuf(int v) {
    try {
      v = Math.max(ExoEng.LIVE_START_MIN, Math.min(ExoEng.LIVE_START_MAX, v));
      Store.sp(this).edit().putInt(chanBufKey(), v).apply();
    } catch (Throwable ignored) { }
  }
  boolean builtinNoFrameSwitch = false;
  boolean decodeRefused = false;   // this stream was refused as undecodable: buffering must not overwrite the message
  final java.util.Set<String> triedBases = new java.util.HashSet<>();   // server addresses already tried for this stream   // the built-in engine rendered nothing and we moved to ExoPlayer once
  long startedWall = 0;
  int firstFrameMs = -1;
  void startEngine3(long pos) {
    startedWall = android.os.SystemClock.elapsedRealtime(); firstFrameMs = -1;radioReadyMs=-1;
    if (live) chanBufMs = loadChanBuf();
    { int c0 = U.engineCodes()[engIdx]; if (c0 == 1) triedExo = true; else if (c0 == 0) triedBuiltin = true; }
    int code = U.engineCodes()[engIdx];
    ReportLog.player(U.engineNames()[engIdx], "opening");
    msg.setText(probeNote.startsWith("Server refused") ? probeNote : "");
    try {
      if (code == 4) { try { eng = new MpvEng(this); } catch (Throwable t) { msg.setText("mpv could not start on this box. Using Media3."); engIdx = U.enginePos(1); code = 1; eng = null; } }
      if (eng != null) { }
      else if (code == 0) {
        // The prepared built-in player for this exact channel: attach the real surface and start, nothing else.
        String u0 = urls != null && cand >= 0 && cand < urls.length ? urls[cand] : null;
        ReadyMp rm = readyMp;
        // A prepared built-in player is never adopted for a live channel: MediaPlayer has no seek to a live edge, so it
        // would play from wherever it was prepared. Films keep the warm open.
        if (rm != null && !live && rm.usable(u0) && rm.adopt(screen)) {
          readyMp = null;
          BuiltinEng be = new BuiltinEng(this);
          be.adoptPrepared(rm, u0, chanBufMs);
          eng = be;
          ReportLog.note("prepared_mp_used url=" + ReportLog.redact(u0));
          warmOpen = true;
          try { Trace.add("adopted prepared built-in player"); } catch (Throwable ignored) { }
          Zap.mark(Zap.BYTES);   // it was already prepared: nothing to wait for
        } else {
          if (rm != null) { try { rm.release(); } catch (Throwable t) { } readyMp = null; }
          eng = new BuiltinEng(this);
          ((BuiltinEng) eng).liveHint = live;
        }
      }
      else if (code == 1) {
        String want = (live ? "L" : "V") + "|" + U.bufStart(this, acct()) + "|" + ExoEng.amode + (ExoEng.safeMode ? "|s" : "") + "|" + ExoEng.ua;
        ExoEng keep = null;
        // The prepared player, when it is this very channel: the read, the container decision and the first setup are
        // already done, so nothing here has to build one.
        ExoEng ready = takeReady(urls != null && cand >= 0 && cand < urls.length ? urls[cand] : null);
        if (ready != null) {
          ready.setLiveStartMs(chanBufMs);
          // A warm open of a LIVE channel must show now, not the scene from when it was parked: the adopted player is
          // paused on its own position, so it is moved to the live edge before it plays.
          if (live) ready.seekToLiveEdge();
          eng = ready;
          ReportLog.note("prepared_used url=" + ReportLog.redact(urls[cand]));
          warmOpen = true;
          try { Trace.add("adopted prepared Media3 player"); } catch (Throwable ignored) { }
          Zap.mark(Zap.ENGINE); Zap.mark(Zap.BYTES);
        }
        if (eng != null) { }
        else if (parkedExo != null) {
          boolean ok = false;
          try { ok = want.equals(parkedKey) && parkedExo.healthy() && reusePlays < REUSE_MAX; } catch (Throwable t) { }
          if (ok) keep = parkedExo;
          else { try { parkedExo.release(); } catch (Throwable t) { } }
          parkedExo = null; parkedKey = "";
        }
        if (keep != null) { if (live) keep.setLiveStartMs(chanBufMs); keep.mimeHint = mimeHint; eng = keep; reusePlays++; }
        else { ExoEng.liveMode = live; ExoEng.liveCushionMs = live ? liveStartCushionMs() : 0; ExoEng.bufMode = U.bufStart(this, acct()); ExoEng.videoPref = Store.vdecFor(this, cur); ExoEng.infiniteBuf = Store.bufInfinite(this) && live;
          // Tunneling stays OFF: it saves a copy per frame, but a tunneled renderer cannot time-stretch, so the only
          // way to change speed on it was to reopen the stream - which is the reconnect he saw when he changed speed.
          // Speed is a parameter on the running player now, so the copy stays.
          ExoEng.tunnelOn = false;
          eng = new ExoEng(this, chanBufMs); ((ExoEng) eng).mimeHint = mimeHint; reusePlays = 1; }
      }
      else eng = new VlcEng(this);
      Zap.mark(Zap.ENGINE);
    } catch (Throwable t) { msg.setText("The player could not start for this stream."); return; }
    holder.set(aspect, 0, 0);
    bindScreenTo(eng, U.engineNames()[engIdx]);
    // The surface is NEVER hidden. A hidden SurfaceView has no surface at all, surfaceDestroyed clears the engine's
    // display, and a player with no display cannot decode a frame or report one - so hiding it to keep an old frame off
    // the screen cost a picture until the fallback timer ran, on a fresh start and on an expand alike. An old frame is
    // covered by the still (showCarriedStill) or simply replaced when the new stream paints; the surface stays.
    h.removeCallbacks(showSurface);
    pendingSurface = null;
    screen.setVisibility(View.VISIBLE);
    h.postDelayed(showSurface, 3000);
    final Eng mine = eng; audioGen = startGen; amOk = false; vOk = false;
    h.removeCallbacks(watchdog);
    wd = 0; h.postDelayed(watchdog, 12000);
    // ExoPlayer gets four seconds to draw a frame. These channels hang on it and play at once on the built-in player,
    // and that failure never produces an error callback, so the decision has to be made on the clock.
    h.removeCallbacks(frameCheck);
    if (!radio() && U.engineCodes()[engIdx] == 1) h.postDelayed(frameCheck, startDeadlineMs(live));
    h.removeCallbacks(stallReloadCheck);
    stallPos = -1; stallSince = 0; stallPending = false;
    h.postDelayed(stallReloadCheck, 3000);
    if (diagPanelOn) tickDiag();
    Zap.mark(Zap.CONNECT);
    try { eng.play(urls[cand], radio()?0:pos, makeCb(mine)); } catch (Throwable t) { msg.setText("The player could not open this stream."); }
    applySpeed(false);
  }

  int wd = 0;
  // The measurement panel: buffer, bitrate, decoder, rebuffer counts, engine and form, reloads. Small, top left, under
  // the bar, never over the middle of the picture. INFO on the remote turns it on and off while a channel plays, and
  // the Diagnostics setting decides whether it starts on.
  // ---- one message slot -----------------------------------------------------------------------------------------
  // Four writers share the one text view: the player's own progress notes, the stall watchdog, the not-drawing line
  // and the refusal. Nothing used to stop a weaker line from landing on top of a stronger one, so a refusal could end
  // up with "Buffering..." written over it and the screen said two things at once. Each line now has a rank. A line may
  // only replace one of the same or a weaker rank, so the strongest standing line stays until it is cleared, and a
  // clear only ever removes a line of its own rank or weaker. Pure decision, so the test and the screen agree.
  // One lane, ranked. Everything the player says goes through say(): a new line replaces the old, and a line the event
  // has made untrue is taken down by that event. The starting line is the lowest thing in the lane, so anything real
  // replaces it; the recovery line sits above the transient ones and below a refusal.
  static final int SAY_STARTING = 0, SAY_PROGRESS = 1, SAY_RECOVERY = 2, SAY_STALL = 2, SAY_PICTURE = 3, SAY_REFUSAL = 4;
  int saidRank;
  static boolean sayWins(int rank, int standing) { return rank >= standing; }
  boolean say(int rank, String text) {
    boolean empty = text == null || text.length() == 0;
    if (!sayWins(rank, saidRank)) return false;
    saidRank = empty ? 0 : rank;
    msg.setText(empty ? "" : U.scrubUrls(text));
    return true;
  }
  void clearSay() { saidRank = 0; }
  /**
   * The stop line is for a channel that is finally dead: nothing retrying, nothing reopening, nothing starting, and no
   * reopen still on the clock. While any of those is in flight the channel may still arrive, so the screen says
   * nothing of the kind - he was seeing the stop sentence on channels that then played. Every place that prints it
   * asks this, rather than each deciding for itself.
   */
  boolean finallyDead() {
    return !finished && !wasStopped && !reconnecting && !reopenPending && !stallPending && eng != null;
  }
  boolean reopenPending;   // a reopen is scheduled and has not started yet
  // The stop line clears itself the moment the picture arrives, so a channel that recovers leaves no trace of it.
  void clearStopLine() {
    if (msg == null) return;
    String t = msg.getText().toString();
    if (t.startsWith("This channel stopped") || t.startsWith("The stream stopped")) { msg.setText(""); clearSay(); }
  }
  final Norm norm = new Norm();
  /**
   * What the box offers and which of those the app is actually in. SCREEN shows the window Android handed us; this line
   * says whether 1280x720 is the box's output mode or only the window, which are two different problems with two
   * different answers. Every offered mode is listed because a box that offers 4K and is set to 720p is a settings
   * question, not an app one.
   */
  /**
   * What the HDMI layer says, asked by reflection because these are not public API. The display layer on his box
   * reports 720p only; the HDMI output menu on the same box lists 4K. If this lists 4K modes, the display layer is
   * hiding them and a mode can be requested; if it lists 720p only too, the box's own HDMI setting is the only route
   * and that is the end of it. Nothing here changes anything: it only asks and prints.
   */
  String hdmiLine() {
    try {
      Object dm = getSystemService(android.content.Context.DISPLAY_SERVICE);
      if (dm == null) return "HDMI not reported by this box\n";
      Object info = dm.getClass().getMethod("getHdmiDisplayInformation").invoke(dm);
      if (info == null) return "HDMI not reported by this box\n";
      StringBuilder b = new StringBuilder();
      Object modes = info.getClass().getMethod("getSupportedDisplayModes").invoke(info);
      if (modes instanceof Iterable) {
        for (Object m : (Iterable<?>) modes) {
          if (b.length() > 0) b.append(", ");
          b.append(hdmiModeText(m));
        }
      }
      Object cur = info.getClass().getMethod("getCurrentDisplayMode").invoke(info);
      return "HDMI " + (cur == null ? "?" : hdmiModeText(cur)) + "   hdmi offers " + (b.length() == 0 ? "nothing" : b) + "\n";
    } catch (Throwable t) { return "HDMI not reported by this box\n"; }
  }
  static String hdmiModeText(Object m) {
    try {
      Object res = m.getClass().getMethod("getResolution").invoke(m);
      Object hz = m.getClass().getMethod("getRefreshRate").invoke(m);
      return String.valueOf(res) + "@" + hz + "Hz";
    } catch (Throwable t) {
      try { return String.valueOf(m.getClass().getMethod("getRefreshRate").invoke(m)) + "Hz"; } catch (Throwable t2) { return "?"; }
    }
  }
  String displayLine(android.util.DisplayMetrics dm) {
    try {
      android.view.Display d = getWindowManager().getDefaultDisplay();
      android.view.Display.Mode cur = d.getMode();
      StringBuilder b = new StringBuilder();
      for (android.view.Display.Mode m : d.getSupportedModes()) {
        if (b.length() > 0) b.append(", ");
        b.append(m.getPhysicalWidth()).append("x").append(m.getPhysicalHeight());
      }
      // The two numbers that settle it: the mode the box is in, and the window Android handed the app. When the mode is
      // 1920x1080 and the window is 1280x720, the box is scaling a smaller UI and no app setting changes that; when the
      // window is 720p and the mode is too, the box's own output is the cause.
      int asked = 0;
      try { asked = getWindow().getAttributes().preferredDisplayModeId; } catch (Throwable ignored) { }
      String mismatch = (dm.widthPixels < cur.getPhysicalWidth())
          ? "   WINDOW BELOW MODE: Android is scaling a " + dm.widthPixels + "x" + dm.heightPixels + " window onto a "
            + cur.getPhysicalWidth() + "x" + cur.getPhysicalHeight() + " mode"
          : "";
      return "DISPLAY mode " + cur.getPhysicalWidth() + "x" + cur.getPhysicalHeight() + " @"
          + String.format(java.util.Locale.US, "%.2f", d.getRefreshRate()) + " Hz"
          + "   window " + dm.widthPixels + "x" + dm.heightPixels
          + "   asked " + (askedMode.length() > 0 ? askedMode : (asked > 0 ? "mode " + asked : "nothing"))
          + mismatch
          + "   box offers " + b
          + "\n" + hdmiLine();
    } catch (Throwable t) { return "DISPLAY ?\n"; }
  }
  LinearLayout diagRows; LinearLayout diagBox; Button diagOk; boolean diagPanelOn; int stallReloads;
  // The panel's own numbers, small, at the bottom of the box: what the panel thinks its rectangle is and what the screen
  // is. A photo then decides a placement question instead of another round of guesses.
  TextView diagGeom;
  // ONE owner for every line drawn over the player: starting, recovering, ready, engine notes, errors. It sits at the
  // bottom in its own small size, never across the middle of the picture, and the first rendered frame clears it
  // unconditionally - whatever wrote the last line and whatever state that writer is in.
  TextView statusLine;
  // The body currently built, so an unchanged tick does not rebuild every row.
  String diagShown = "";
  // The body's text size, in sp: 11 while it fits, smaller when his surface is too short for every field at 11. The
  // ladder is in fitPanel, so a panel that cannot fit at 11 shrinks its type instead of dropping fields.
  int diagBodySp = 9;
  // The failure card: the same sentence the yellow line already carries, with the three ways out as buttons a remote
  // can reach. The yellow line keeps its text and its press-to-retry; nothing that existed is taken away.
  // What the panel now reports beyond the count: the worst rebuffer and when it last happened, the lowest buffer seen
  // and how long it stayed under two seconds, how far behind the live edge it got. All measured here, once a second,
  // from the same numbers the rest of the panel prints - nothing estimated.
  long worstRebufMs, lastRebufAt, rebufStartAt, minAheadMs = -1, under2sMs, behindLiveMaxMs, lastSampleAt;
  // The one health number that exists on both paths: how fast the position moves against the wall clock. On the direct
  // URL it is the only thing left, because the platform player owns the connection and reports no buffer at all.
  long lastRateAt, lastRatePos; float rateX = -1;
  // A pause he made, and a pause the system made. Neither is a stall, and neither may be counted as one.
  boolean userPaused, appPaused;
  // True when this screen inherited a running player instead of asking for a stream: the panel says so, because no start
  // was asked for and "start at live edge" would be a claim about something that never happened.
  boolean carriedIn;
  // The remote's INFO window: its own view, so its own tick can rewrite it while it is open.
  TextView infoView;
  // The four numbers at the top of the information panel, so the panel does not have to be read line by line.
  final TextView[] diagVal = new TextView[4];
  final TextView[] diagNote = new TextView[4];
  void buildDiagPanel() {
    try {
      diagBox = new LinearLayout(this);
      diagBox.setOrientation(LinearLayout.VERTICAL);
      // Opaque, in the app's own background: the lines used to sit on a 60% black wash and were unreadable over a
      // bright picture. Same size, same place, same wrapping, same fields.
      diagBox.setBackgroundColor(U.BG);
      diagBox.setClipChildren(true);
      diagBox.setPadding(U.dp(this, 10), U.dp(this, 8), U.dp(this, 10), U.dp(this, 8));
      diagBox.setVisibility(View.GONE);
      diagRows = new LinearLayout(this);
      diagRows.setOrientation(LinearLayout.VERTICAL);
      diagRows.setFocusable(false); diagRows.setClickable(false);
      // The four numbers the panel exists for, in large type above the detail. The detail below is unchanged and still
      // carries every line it carried before; this only puts what he actually looks for where he can see it.
      LinearLayout tiles = new LinearLayout(this);
      tiles.setOrientation(LinearLayout.HORIZONTAL);
      String[] tileNames = {"Attempt", "Ahead", "Decoder", "Stalls"};
      for (int i = 0; i < tileNames.length; i++) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(U.dp(this, 8), U.dp(this, 6), U.dp(this, 8), U.dp(this, 6));
        TextView n = new TextView(this); n.setText(tileNames[i]); n.setTextColor(U.DIM); n.setTextSize(11);
        // Nothing in the tiles is cut either: a long decoder name wraps inside its own tile instead of ending in an
        // ellipsis, which is what "OMX.allwinner.vi..." was.
        TextView v = new TextView(this); v.setText("?"); v.setTextColor(Color.WHITE); v.setTextSize(17);
        v.setSingleLine(false); v.setEllipsize(null);
        TextView no = new TextView(this); no.setText(""); no.setTextColor(U.DIM); no.setTextSize(10);
        no.setSingleLine(false); no.setEllipsize(null);
        t.addView(n, new LinearLayout.LayoutParams(-1, -2));
        t.addView(v, new LinearLayout.LayoutParams(-1, -2));
        t.addView(no, new LinearLayout.LayoutParams(-1, -2));
        // The decoder is the one tile whose value can be a whole codec name, so it gets two shares of the row.
        tiles.addView(t, new LinearLayout.LayoutParams(0, -2, i == 2 ? 2 : 1));
        diagVal[i] = v; diagNote[i] = no;
      }
      diagBox.addView(tiles, new LinearLayout.LayoutParams(-1, -2));
      // The body takes the height that is left once the tiles and the button have theirs, and it clips: a row that
      // does not fit is never drawn over the button, and the button is never pushed off the screen. The trim below
      // then hides the rows that fell outside and says how many, so nothing is cut mid-word either.
      // The panel closes on a press anywhere on it. The button is a convenience, not the only way out: the box itself
      // is the target, so a click that lands on the panel closes it even if it misses the button.
      diagBox.setClickable(true);
      diagBox.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (diagPanelOn) toggleDiagPanel(); } });
      diagBox.addView(diagRows, new LinearLayout.LayoutParams(-1, 0, 1));
      diagGeom = new TextView(this);
      diagGeom.setTextColor(U.DIM); diagGeom.setTextSize(9);
      diagGeom.setSingleLine(false); diagGeom.setEllipsize(null);
      diagGeom.setPadding(0, U.dp(this, 2), 0, 0);
      diagBox.addView(diagGeom, new LinearLayout.LayoutParams(-1, -2));
      diagRows.setClipChildren(true);
      // OK closes it. The panel opens on a press and closes on a press, and it never takes the focus by itself.
      diagOk = U.btn(this, "OK");
      diagOk.setContentDescription("Close the information panel");
      diagOk.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (diagPanelOn) toggleDiagPanel(); } });
      // OK is a child of the SCREEN, not of the box. Inside the box its place depended on how tall the body came out,
      // and on his screen that put it below the bottom edge - drawn where the box clipped it, so the button he could
      // see was not the button that answered. Its position is computed with the panel's, so it is always on screen.
      diagOk.setVisibility(View.GONE);
      root.addView(diagOk, new FrameLayout.LayoutParams(U.dp(this, 88), U.dp(this, 40), Gravity.TOP | Gravity.LEFT));
      // The panel's width is the screen less a margin on both sides, and never its content's width: at his size that
      // is every pixel between the two margins, which is the room the columns need.
      int screenW = getResources().getDisplayMetrics().widthPixels;
      int w = Math.max(U.dp(this, 320), screenW - U.dp(this, 40));
      FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
      lp.topMargin = U.dp(this, 40);
      root.addView(diagBox, lp);
      diagPanelOn = false;
    } catch (Throwable ignored) { }
  }
  /** The space the panel may use: the picture between the top bar and the bottom bar, at this window size. Nothing of
   *  the panel may sit under either bar, and nothing in it scrolls, so this is the height it is built to. */
  /**
   * THE geometry of the panel, in one place: {left, top, width, height} in screen pixels, computed from the screen and
   * the two bars. Everything else - the box's layout params, the column count, the height the body is trimmed to -
   * reads these four numbers, so a width and a position can never disagree again.
   */
  int[] panelRect() {
    android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
    int screenW = dm.widthPixels, screenH = dm.heightPixels;
    // Full width, his ask taken from the other app: the panel is the width of the picture, edge to edge, with no side
    // margin. The columns get the pixels the margins used to take.
    int margin = 0;
    int barT = topBarDrawnBottom();
    // The panel stops above the transport row when the row is up. While the picture plays the row is hidden, and then
    // the panel takes the room instead of leaving a band of nothing at the bottom of the screen.
    int barB = bottom != null && bottom.getVisibility() == View.VISIBLE
        ? bottomBarDrawnTop(screenH) : screenH - U.dp(this, 8);
    int rootW = root != null && root.getWidth() > 0 ? root.getWidth() : screenW;
    // The surface the panel lives on is the smaller of the window and the screen: a container wider than the picture is
    // what put the panel off-centre on his box, and a panel wider than the screen is what drew its columns off both
    // edges. Neither can happen now, because the width is clamped to the surface and the left margin is computed from it.
    int base = Math.min(rootW, screenW);
    int w = Math.max(U.dp(this, 320), base - 2 * margin);
    w = Math.min(w, screenW - 2 * margin);
    w = Math.max(U.dp(this, 240), w);
    int left = Math.max(margin, (base - w) / 2);
    int gap = U.dp(this, 4);
    // If the bars measure badly the panel must not collapse to its header: the room is at least two thirds of the screen
    // between the two bars, so a wrong bar number costs a few pixels of overlap, never the whole body.
    int room = barB - gap - (barT + gap);
    int panelTop = barT + gap;
    if (room < U.dp(this, 120)) {
      // A bar measurement that leaves no room is a wrong measurement, not a short screen: fall back to the bars'
      // nominal sizes, so the panel is never left as a header with its button stranded. The GEOM line prints both, so
      // his next photo says which of the two happened.
      panelTop = U.dp(this, 56) + gap;
      room = screenH - U.dp(this, 56) - U.dp(this, 72) - 2 * gap;
    }
    int h = Math.max(U.dp(this, 120), room);
    return new int[]{left, panelTop, w, h};
  }
  /**
   * The bottom edge of what the top bar actually DRAWS, not the height it declares. His top line - the channel name,
   * the LIVE mark and the resolution - is drawn by rows inside the bar, and when a row is taller than the bar it draws
   * below it. The panel, laid out from the bar's declared height, then sat over that line and hid it. One function owns
   * this number, so the panel's top edge cannot disagree with the bar again.
   */
  int topBarDrawnBottom() {
    int b = 0;
    if (top != null) {
      // Its laid-out bottom edge first: his top bar carries two lines and grows after the panel's first pass, so the
      // declared or measured height at that moment is the height before the second line existed.
      b = Math.max(top.getMeasuredHeight(), top.getBottom());
      for (int i = 0; i < top.getChildCount(); i++) {
        View c = top.getChildAt(i);
        if (c == null || c.getVisibility() == View.GONE) continue;
        b = Math.max(b, c.getBottom() + top.getPaddingBottom());
      }
    }
    return b > 0 ? b : U.dp(this, 56);
  }
  /** The top edge of what the bottom bar draws - the transport row and its scrim - so the panel stops above it. */
  int bottomBarDrawnTop(int screenH) {
    int hgt = 0;
    if (bottom != null) {
      hgt = bottom.getMeasuredHeight();
      // Its real top edge is the truth: the bar sits at the bottom, so what it occupies is the screen less that edge.
      if (bottom.getTop() > 0) hgt = Math.max(hgt, screenH - bottom.getTop());
      for (int i = 0; i < bottom.getChildCount(); i++) {
        View c = bottom.getChildAt(i);
        if (c == null || c.getVisibility() == View.GONE) continue;
        hgt = Math.max(hgt, c.getBottom() + bottom.getPaddingBottom());
      }
    }
    if (hgt <= 0) hgt = U.dp(this, 72);
    return screenH - hgt;
  }
  int panelSpace() { return panelRect()[3]; }
  int panelWidth() { return panelRect()[2]; }
  /** Put the panel in that space, under the top bar. Called when it opens and on every pass, so a window that changes
   *  size (a mode switch, the bar coming back) cannot leave it under a bar. */
  void layoutPanel() {
    try {
      if (diagBox == null || root == null) return;
      int t = topBarDrawnBottom();
      int space = panelSpace();
      android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) diagBox.getLayoutParams();
      // The box is exactly the space between the bars: the body takes what the tiles and the button leave, and the
      // button therefore can never be pushed off the bottom of the screen.
      // Its place is computed, not left to gravity: his photo had it in the upper right with its right edge on the
      // screen edge and picture showing on the left, which is what a centred child does when the container it is centred
      // in is wider than the picture. The left margin and the width are both set from the root's real width, so the
      // panel is centred on the screen with its 20 dp margins whatever the container, the window or a recovery left
      // behind.
      int[] r = panelRect();
      int left = r[0], w = r[2];
      boolean widthChanged = lp != null && lp.width != w;
      // The button sits inside the panel's bottom right corner, from the same four numbers.
      if (diagOk != null) {
        FrameLayout.LayoutParams okLp = (FrameLayout.LayoutParams) diagOk.getLayoutParams();
        int okLeft = left + w - U.dp(this, 20) - U.dp(this, 88);
        int okTop = r[1] + r[3] - U.dp(this, 20) - U.dp(this, 40);
        if (okLp != null && (okLp.leftMargin != okLeft || okLp.topMargin != okTop)) {
          okLp.leftMargin = Math.max(0, okLeft);
          okLp.topMargin = Math.max(0, okTop);
          diagOk.setLayoutParams(okLp);
        }
        diagOk.setVisibility(diagPanelOn ? View.VISIBLE : View.GONE);
        // On top of everything the player adds after the panel: the transport row, the bottom scrim and the bars are
        // added later, so they sat over the button and took the click. A button he can see must be the button that
        // answers, so the panel and its OK are brought to the front every time the panel is laid out.
        if (diagPanelOn) {
          try { diagBox.bringToFront(); diagOk.bringToFront(); } catch (Throwable ignored) { }
        }
      }
      if (lp != null && (lp.height != space || lp.topMargin != t + U.dp(this, 4) || lp.width != w
          || lp.leftMargin != left || lp.gravity != (Gravity.TOP | Gravity.LEFT))) {
        lp.height = space;
        lp.width = w;
        lp.leftMargin = left;
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.topMargin = t + U.dp(this, 4);
        diagBox.setLayoutParams(lp);
      }
      // Its own numbers, from the same four it is placed with, so a photo of the panel says whether the panel and the
      // screen agree. Density and the container's width are here because a panel placed from the wrong surface is the
      // fault that has survived three fixes.
      if (diagGeom != null) {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        String g = "GEOM left " + left + " right " + (left + w) + " top " + r[1] + " bottom " + (r[1] + r[3])
            + " w " + w + "  screen " + dm.widthPixels + "x" + dm.heightPixels + " @" + dm.density
            + "  bars top " + topBarDrawnBottom() + " bottom " + bottomBarDrawnTop(dm.heightPixels)
            + (root != null && root.getWidth() > 0 && root.getWidth() != dm.widthPixels ? "  root " + root.getWidth() : "");
        if (!g.contentEquals(diagGeom.getText())) diagGeom.setText(g);
      }
      // And once the box has its real height, the body is trimmed against it: the fit before layout can only guess at
      // the room the tiles and the button will leave.
      // A width that changed after the body was built has to rebuild it: the column count comes from the width.
      if (widthChanged) diagShown = "";
      diagBox.post(new Runnable() { public void run() { trimBodyToSpace(); } });
    } catch (Throwable ignored) { }
  }
  /**
   * The body, laid out as fields in columns instead of one long line each: every field is a label with the value that
   * belongs to it, and the value wraps inside its own column rather than being cut. A sentence that needs the whole
   * width - the source line, an engine error, the event list - gets a row to itself. The number of columns comes from
   * the panel's width, so a wider surface gets more of them.
   */
  void setPanelBody(String text) { setPanelBody(text, diagBodySp); }
  void setPanelBody(String text, int sp) {
    if (diagRows == null) return;
    if (text == null) text = "";
    // The width is part of the mark: the columns are laid out for a width, and a panel that ends up narrower than it
    // was when the body was built drew its last column outside its own box on his screen.
    String mark = sp + "|" + panelWidth() + "|" + text;
    if (mark.equals(diagShown)) return;
    diagShown = mark;
    diagBodySp = sp;
    diagRows.removeAllViews();
    int width = panelWidth();   // the box's own width, which is the screen less the margins and is known before layout
    // Three columns, whatever the width: that is the shape he pointed at twice. A fourth column only ever made each
    // one too narrow to read a value in, and a narrow window still gets three rather than a stack of one-word rows.
    int cols = 3;
    LinearLayout row = null;
    int inRow = 0;
    for (String line : text.split("\n", -1)) {
      if (line.trim().length() == 0) {
        row = null; inRow = 0;
        diagRows.addView(new View(this), new LinearLayout.LayoutParams(-1, U.dp(this, 6)));
        continue;
      }
      for (String field : fields(line)) {
        boolean wide = field.length() > 84;
        if (wide) { row = null; inRow = 0; addField(diagRows, field, true); continue; }
        if (row == null || inRow >= cols) {
          row = new LinearLayout(this);
          row.setOrientation(LinearLayout.HORIZONTAL);
          diagRows.addView(row, new LinearLayout.LayoutParams(-1, -2));
          inRow = 0;
        }
        addField(row, field, false);
        inRow++;
      }
    }
    trimBodyToSpace();
  }
  /**
   * The last word on what is shown: after the body is built, it is laid out in the panel's real width and height, and
   * the rows that fall below the OK button are hidden, with one line saying how many. Measured from the layout itself,
   * not from an estimate - the panel never scrolls and the button is never off the screen, and nothing is cut mid-word.
   */
  void trimBodyToSpace() {
    if (diagRows == null || diagBox == null || diagOk == null) return;
    try {
      int w = panelWidth(), space = panelSpace();
      for (int pass = 0; pass < 60; pass++) {
        diagBox.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(space, android.view.View.MeasureSpec.EXACTLY));
        diagBox.layout(0, 0, w, space);
        int room = diagRows.getHeight();
        int cut = -1;
        for (int i = 0; i < diagRows.getChildCount(); i++) {
          View c = diagRows.getChildAt(i);
          if (c.getVisibility() != View.VISIBLE) continue;
          // A row with no height at all is a row the column could not fit: LinearLayout gives the overflow zero height
          // and the row still draws its first letters on his box, which is the stray pair of characters he saw under
          // the body. It counts as not shown, and it is hidden with the rest.
          if (c.getHeight() <= 0 || c.getTop() + c.getHeight() > room) { cut = i; break; }
        }
        if (cut < 0) return;
        // The row at the edge is hidden as well: a row that is half inside the body draws half a line of text, which is
        // the clipped line in the render. Only whole rows are shown.
        for (int i = 0; i < diagRows.getChildCount(); i++) {
          View c = diagRows.getChildAt(i);
          if (c.getVisibility() != View.VISIBLE) continue;
          if (c.getTop() < room && c.getTop() + c.getHeight() > room) { c.setVisibility(View.GONE); }
        }
        // Everything from the first row that fell outside is hidden, and the note replaces it, so the count stays true.
        for (int i = cut; i < diagRows.getChildCount(); i++) {
          View c = diagRows.getChildAt(i);
          if (!(c instanceof TextView && "more".equals(c.getTag()))) c.setVisibility(View.GONE);
        }
        int hidden = 0;
        for (int i = 0; i < diagRows.getChildCount(); i++) if (diagRows.getChildAt(i).getVisibility() == View.GONE) hidden++;
        // One note, not one per pass: each pass measures again, and a note left from the pass before would count as a
        // line of its own and grow the panel's own overflow.
        for (int i = diagRows.getChildCount() - 1; i >= 0; i--) {
          View c = diagRows.getChildAt(i);
          if (c instanceof TextView && "more".equals(c.getTag())) diagRows.removeViewAt(i);
        }
        TextView more = moreRow();
        more.setText(hidden == 1
            ? "\u2026 1 more line not shown: this screen is too short for it"
            : "\u2026 " + hidden + " more lines not shown: this screen is too short for them");
        diagRows.addView(more, 0);
      }
    } catch (Throwable ignored) { }
  }
  TextView moreRow() {
    TextView t = new TextView(this);
    t.setTag("more");
    t.setTextColor(U.DIM); t.setTextSize(Math.max(9, diagBodySp - 1));
    t.setSingleLine(false); t.setEllipsize(null);
    return t;
  }
  /** A line cut into its fields: the engine's own lines separate them with two spaces; a sentence stays whole. */
  static java.util.List<String> fields(String line) {
    java.util.List<String> out = new java.util.ArrayList<>();
    for (String p : line.split(" {2,}")) { String t = p.trim(); if (t.length() > 0) out.add(t); }
    if (out.isEmpty()) out.add(line.trim());
    return out;
  }
  /**
   * One field: its label and its value on the same line, the label dim and the value white, and the value wrapping
   * inside this column when it is longer than the column is wide. On his surface, which is 360 dp tall, a label stacked
   * above every value costs twice the height and is the difference between the panel fitting and the OK button falling
   * off the bottom.
   */
  void addField(LinearLayout parent, String field, boolean wide) {
    LinearLayout cell = new LinearLayout(this);
    cell.setOrientation(LinearLayout.HORIZONTAL);
    cell.setPadding(0, 0, U.dp(this, 10), 0);
    int at = labelEnd(field);
    String label = at > 0 ? field.substring(0, at).trim() : "";
    String value = at > 0 ? field.substring(at).trim() : field.trim();
    if (label.length() > 0) {
      TextView l = new TextView(this);
      l.setText(label); l.setTextColor(U.DIM); l.setTextSize(diagBodySp - 1);
      l.setSingleLine(true); l.setEllipsize(null);
      cell.addView(l, new LinearLayout.LayoutParams(-2, -2));
      TextView sp = new TextView(this);
      sp.setText(" "); sp.setTextSize(diagBodySp - 1);
      cell.addView(sp, new LinearLayout.LayoutParams(-2, -2));
    }
    TextView v = new TextView(this);
    v.setText(value); v.setTextColor(Color.WHITE); v.setTextSize(diagBodySp);
    v.setSingleLine(false); v.setEllipsize(null);
    cell.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
    parent.addView(cell, wide ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -2, 1));
  }
  /**
   * Where a field's label ends: one leading word, or two when both are all capitals and letters ("LEVEL MATCH",
   * "PEAK AHEAD"), so the label carries the panel's names and the value carries the rest. -1 when there is no value.
   */
  static int labelEnd(String s) {
    int n = s.length(), i = 0, words = 0, end = -1;
    while (i < n && words < 2) {
      int j = i; while (j < n && s.charAt(j) != ' ') j++;
      if (j >= n) return -1;
      String w = s.substring(i, j);
      boolean caps = w.length() > 0;
      for (int k = 0; k < w.length(); k++) { char c = w.charAt(k); if (!(c >= 'A' && c <= 'Z')) { caps = false; break; } }
      if (words == 0) { words = 1; end = j; if (!caps) break; }
      else if (caps) { words = 2; end = j; }
      else break;
      i = j; while (i < n && s.charAt(i) == ' ') i++;
      if (i >= n) return -1;
    }
    return end;
  }
  /** Does this text fit the panel's box at that width and height? Measured, not estimated. */
  boolean panelFits(String text, int w, int availPx) { return panelFits(text, w, availPx, diagBodySp); }
  boolean panelFits(String text, int w, int availPx, int sp) {
    try {
      setPanelBody(text, sp);
      // UNSPECIFIED, not AT_MOST: a cap on the measurement makes every measurement fit, which is why the panel was never
      // trimmed on his box and the last lines and the OK button fell off the bottom of the screen.
      diagBox.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                      android.view.View.MeasureSpec.UNSPECIFIED);
      return diagBox.getMeasuredHeight() <= availPx;
    } catch (Throwable t) { return true; }
  }
  /**
   * No scrolling and nothing cut: if the whole panel does not fit the space between the bars, the event list is trimmed
   * first (it is the longest line and the least useful per word) and the count that was dropped is said in its place.
   * Labels are not shortened and the text never goes below 11 sp.
   */
  /**
   * What the panel keeps. Every line has to help name or measure a fault: a setting, an echo or a placeholder goes.
   * Cut on his instruction: level match, volume, speed, mode, worst, under 2s, pick, last seek, the trace watch clock,
   * "asked nothing" and the dp values. Kept and grouped under four headings so he can photograph one area: Player,
   * Buffer, Health, Start.
   */
  static final String[] CUT_PREFIX = {
    // STALLS and RELOADS are the two tiles at the top of the panel: drawing them again in the body is the same counter
    // twice, and his render showed "stalls 1" beside "STALLS 3".
    "LEVEL MATCH", "VOLUME", "SPEED", "MODE", "WORST", "UNDER", "PICK", "MUTE", "ASK", "readout failed",
    "STALLS", "RELOADS"
  };
  static final String[] CUT_ANYWHERE = {"last seek", "TRACE watch", "asked nothing", " not supported"};
  static String curate(String raw) {
    if (raw == null) return "";
    // Four blocks, each heading once, in the order he reads them. A heading repeated between fields is noise, which is
    // what a heading inserted wherever the group changes produces when the fields interleave.
    String[] names = {"PLAYER", "BUFFER", "HEALTH", "START"};
    StringBuilder[] blocks = new StringBuilder[names.length];
    for (int i = 0; i < names.length; i++) blocks[i] = new StringBuilder();
    StringBuilder other = new StringBuilder();
    for (String line : raw.split("\n", -1)) {
      if (line.trim().length() == 0) continue;
      // Field by field, not line by line: the engine hands the panel one line carrying several fields, so a cut that
      // only looked at the start of the line left LEVEL MATCH, SPEED, WORST, UNDER and PICK on the screen - which is
      // exactly what his render showed after the cut list was said to be in.
      for (String field : fields(line)) {
        String t = field.trim();
        if (t.length() == 0) continue;
        boolean cut = false;
        String up = t.toUpperCase(java.util.Locale.ROOT);
        for (String c : CUT_PREFIX) if (up.startsWith(c)) { cut = true; break; }
        if (!cut) for (String c : CUT_ANYWHERE) if (t.contains(c)) { cut = true; break; }
        if (cut) continue;
        String g = panelGroup(t);
        int at = -1;
        for (int i = 0; i < names.length; i++) if (names[i].equals(g)) at = i;
        if (at < 0) other.append(t).append("\n");
        else blocks[at].append(t).append("\n");
      }
    }
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < names.length; i++) {
      if (blocks[i].length() == 0) continue;
      if (b.length() > 0) b.append("\n");
      b.append("\u2014 ").append(names[i]).append(" \u2014\n").append(blocks[i]);
    }
    if (other.length() > 0) { if (b.length() > 0) b.append("\n"); b.append(other); }
    return b.toString();
  }
  /** Which heading a line belongs under; empty for a line that keeps the heading it is already under. */
  static String panelGroup(String t) {
    String u = t.toUpperCase(java.util.Locale.ROOT);
    if (u.startsWith("ATTEMPT") || u.startsWith("ENGINE") || u.startsWith("DECODER") || u.startsWith("SOURCE")
        || u.startsWith("FORMAT") || u.startsWith("VIDEO") || u.startsWith("AUDIO") || u.startsWith("VDEC")
        || u.startsWith("SURFACE") || u.startsWith("TRACKS")) return "PLAYER";
    if (u.startsWith("BUFFER") || u.startsWith("TARGET") || u.startsWith("ALLOCATOR") || u.startsWith("LOADER")
        || u.startsWith("BITRATE") || u.startsWith("AHEAD") || u.startsWith("BEHIND") || u.startsWith("PEAK")
        || u.startsWith("CUSHION") || u.startsWith("RESUME")) return "BUFFER";
    if (u.startsWith("REBUFFERS") || u.startsWith("FRAMES") || u.startsWith("STALLS") || u.startsWith("DROPPED")
        || u.startsWith("FREEZES") || u.startsWith("RELOADS") || u.startsWith("RATE") || u.startsWith("STATE")
        || u.startsWith("HEALTH") || u.startsWith("ERROR")) return "HEALTH";
    if (u.startsWith("ZAP") || u.startsWith("TAP") || u.startsWith("OPEN") || u.startsWith("START")
        || u.startsWith("SCREEN") || u.startsWith("DISPLAY") || u.startsWith("HEAP") || u.startsWith("WINDOW")) return "START";
    return "";
  }
  String fitPanel(String text, int w, int availPx) {
    if (diagRows == null || diagBox == null) return text;
    String t = text;
    // His surface is 360 dp tall at 480 dpi, so a panel carrying every field at 11 sp does not fit it. The type steps
    // down first (11, then 10, then 9) and only then is anything dropped: no field is lost while a smaller size can
    // still hold it, and the OK button stays on screen either way.
    for (int sp = 11; sp >= 9; sp--) {
      String fitted = fitPanelAt(t, w, availPx, sp);
      if (fitted != null) return fitted;
    }
    return fitPanelAt(t, w, availPx, 9) == null ? t : fitPanelAt(t, w, availPx, 9);
  }
  /** One pass of the fit at one type size, or null when even the trimmed panel does not fit there. */
  String fitPanelAt(String t, int w, int availPx, int sp) {
    if (panelFits(t, w, availPx, sp)) return t;
    int at = t.indexOf("\nEVENTS ");
    if (at < 0) return null;
    String head = t.substring(0, at);
    String[] ev = t.substring(at + "\nEVENTS ".length()).split(" \\| ");
    for (int keep : new int[]{8, 5, 3, 2, 1}) {
      if (keep >= ev.length) continue;
      StringBuilder b = new StringBuilder(head).append("\nEVENTS ");
      for (int k = 0; k < keep; k++) { if (k > 0) b.append(" | "); b.append(ev[k]); }
      b.append(" | +").append(ev.length - keep).append(" more, dropped to fit");
      String cand = b.toString();
      if (panelFits(cand, w, availPx, sp)) return cand;
    }
    // Not even one event fits: the whole line goes, and it says so rather than being cut off the bottom of the screen.
    String none = head + "\nEVENTS " + ev.length + " not shown: the panel is too short on this screen";
    if (panelFits(none, w, availPx, sp)) return none;
    return null;
  }
  /**
   * The recovery line is a second thing on the screen, and the panel is one window: while the panel is up it does not
   * draw at all. His photo had "App recovered - 3.3 s - Player/live playback ready" across the bottom of the panel,
   * under a panel he had just opened. The test is the panel being up, not a timer: a recovery that lands while the
   * panel is open is dropped, and one that was already showing is taken down when the panel opens.
   */
  @Override void recoveryBanner(String message) {
    if (diagPanelOn) { try { dismissRecovery(); } catch (Throwable ignored) { } return; }
    // The recovery line is not a second view over the player: it is one more line in the player's own lane, so it can
    // never be drawn beside another line. His photo had it under "Starting (12 s)..." on a playing channel.
    // His words, not ours: "App recovered" reads as the app having broken. It says what he needs - the channel
    // reopened - once, in the status line at the bottom.
    status("The channel reopened");
  }
  /** The lane, emptied: the event that makes every line in it untrue is a channel opening or the panel opening. */
  void clearLane() { try { clearSay(); if (msg != null) msg.setText(""); } catch (Throwable ignored) { } }
  /** The status line: one line, at the bottom, small. A writer sets it; nothing else draws its own overlay view. */
  void status(String text) {
    try {
      if (statusLine == null) return;
      if (text == null || text.length() == 0) { statusLine.setText(""); statusLine.setVisibility(View.GONE); return; }
      statusLine.setText(U.scrubUrls(text));
      statusLine.setVisibility(View.VISIBLE);
      if (diagPanelOn) statusLine.setVisibility(View.GONE);   // the panel is one window
    } catch (Throwable ignored) { }
  }
  /**
   * The first rendered frame clears every line we draw over the picture: the status line and the player's own lane. It
   * is unconditional on purpose - his recovery line sat across the middle of the picture for as long as he watched,
   * because the writer owned the clearing and the writer had stopped.
   */
  void clearAllStatus() {
    try { if (statusLine != null) { statusLine.setText(""); statusLine.setVisibility(View.GONE); } } catch (Throwable ignored) { }
    clearStartLines();
    clearLane();
  }

  void toggleDiagPanel() {
    diagPanelOn = !diagPanelOn;
    if (diagBox != null) diagBox.setVisibility(diagPanelOn ? View.VISIBLE : View.GONE);
    if (diagOk != null) diagOk.setVisibility(diagPanelOn ? View.VISIBLE : View.GONE);
    if (diagPanelOn) {
      // One window, the panel: any menu, the old INFO dialog and the recovery banner are taken down before it comes up,
      // and closing the panel leaves nothing behind. The banner is a second thing on the screen with the panel, which
      // is exactly what he ruled out.
      try { dismissRecovery(); } catch (Throwable ignored) { }
      clearLane();
      try { if (openPicker != null && openPicker.isShowing()) openPicker.dismiss(); } catch (Throwable ignored) { }
      try { if (playbackInfo != null && playbackInfo.isShowing()) closePlaybackInfo(); } catch (Throwable ignored) { }
      // The volume and brightness strips stand in the left and right margins, which the panel does not cover, and their
      // readouts showed either side of it as two stray characters - the pair he saw under the body. They step aside
      // while the panel is open and come back on the next volume or brightness press, which is when they are wanted.
      try {
        if (volWrap != null) volWrap.setVisibility(View.GONE);
        if (volFade != null) volFade.setVisibility(View.GONE);
        if (brightWrap != null) brightWrap.setVisibility(View.GONE);
      } catch (Throwable ignored) { }
      // The screen facts are read here, once, on the thread that owns the window manager: a display query in the
      // sampler would be a binder call every half second for a number that cannot change.
      try {
        android.view.Display disp = getWindowManager() == null ? null : getWindowManager().getDefaultDisplay();
        screenHz = disp == null ? 0f : disp.getRefreshRate();
        screenLine = displayLine(getResources().getDisplayMetrics());
      } catch (Throwable ignored) { }
      diagBodyText = "";
      sampleEngineBlock();     // the first block, so the panel is not empty for a second
      startDiagSampler();
      tickDiag();
    } else {
      stopDiagSampler();
      diagBodyText = "";
    }
  }
  String buildPanelText() {
    try {
      // The panel is the same in movies and episodes, so the form has to be the real one there too: a movie URL is
      // mp4, mkv or m3u8, not ".ts", and calling it .ts would send him looking at the wrong thing.
      String form = "?";
      if (urls != null && cand >= 0 && cand < urls.length) {
        String u = urls[cand].toLowerCase();
        if (u.contains(".m3u8")) form = "m3u8";
        else if (u.contains(".mp4")) form = "mp4";
        else if (u.contains(".mkv")) form = "mkv";
        else if (u.contains(".ts")) form = "ts";
        else if (live) form = "ts";
        else form = "direct";
        // Why this form is the one in use. "FORM m3u8" alone never said whether the server only offers a playlist, the
        // channel was remembered that way, or his list-type setting forced it - and those need different answers.
        form += " (" + formWhy() + ")";
      }
      String text;
      String head = (live ? "LIVE" : "MOVIE/EPISODE") + (U.bufAuto(PlayerActivity.this) ? "  buffer auto" : "  buffer manual") + "\n";
      // The witness we control: whether the player is still reading us while the picture is stopped. MEDIA_INFO_VIDEO_
      // TRACK_LAGGING does not arrive on his box, so the read rate is the line that separates our feed from the decode.
      try {
        if (eng instanceof BuiltinEng && ((BuiltinEng) eng).src != null)
          head += "FEED " + ((BuiltinEng) eng).src.feed() + "   " + freezeLine + "\n";
        else head += freezeLine + "\n";
      } catch (Throwable ignored) { }
      // What the app is actually drawing on: the pixel size the system gave it, the density it reports, and the same
      // size in dp. This is the one measurement that says whether a screen that looks oversized is a layout problem
      // or the box giving the app a smaller surface than the panel it is showing on.
      android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
      // The box, the request and the wire, after the stream's own lines and before the screen: heap and the low-RAM flag
      // the buffer code uses, how many attempts this stream took, the exact agent the server sees, and - the one that
      // settles the last few builds - which path actually served the stream.
      Runtime rt = Runtime.getRuntime();
      String box = "HEAP " + ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)) + " of " + (rt.maxMemory() / (1024 * 1024)) + " MB"
          + (ExoEng.lowRamBox ? "   LOWRAM yes" : "   LOWRAM no")
          + "   ATTEMPTS " + Math.max(1, stallReloads + 1) + "\n";
      // The path indicator he asked for, first on the panel: which of the two addresses actually fed this stream, and
      // the exact name the panel saw. "our data source" is the byte supply we own; "direct URL" is the plain address.
      // When there is no engine to ask, the line used to read "SOURCE ?" and that was the whole story: his long-watch
      // failure took a screenshot to even see that something had died. It now says what the last source was doing and
      // which attempt is running.
      String srcLast = LiveSource.lastReport.length() > 0 ? LiveSource.lastReport : "never opened";
      // The reason is recomputed on every pass, not read from the snapshot the engine took when it started: a cooldown
      // that says "back in 1 min 47 s" has to be seen counting down, or the line reads as stuck.
      String srcWhyNow = "";
      if (eng instanceof BuiltinEng && ((BuiltinEng) eng).src == null) {
        BuiltinEng bi = (BuiltinEng) eng;
        String u = urls != null && cand >= 0 && cand < urls.length ? urls[cand] : "";
        String liveWhy = u.length() > 0 ? Store.dataSourceWhy(PlayerActivity.this, u) : "";
        srcWhyNow = liveWhy.length() > 0 ? liveWhy : (bi.srcWhy == null ? "" : bi.srcWhy);
      }
      String srcLine = "SOURCE " + (eng instanceof BuiltinEng
          ? (((BuiltinEng) eng).src != null ? "our data source"
             : "direct URL" + (srcWhyNow.length() > 0 ? " - " + srcWhyNow : ""))
          : (eng instanceof ExoEng ? "direct URL (the player's own network)"
             : "none right now - last source: " + srcLast))
          + "   ATTEMPT " + Math.max(1, stallReloads + 1) + "   UA " + ExoEng.ua
          + (freezeLine.length() > 0 ? "\n" + freezeLine : "\nFREEZES 0")
          + "\nLEVEL MATCH " + norm.state() + "\n";
      float hz = screenHz;
      String scr = "SCREEN " + dm.widthPixels + "x" + dm.heightPixels + " @" + dm.density + "dpi-scale  " + Math.round(dm.widthPixels / dm.density) + "x" + Math.round(dm.heightPixels / dm.density) + " dp"
          + (hz > 0 ? "   " + String.format(java.util.Locale.US, "%.2f Hz", hz) : "") + "\n"
          + screenLine;
      // Packed, Muse's way: several numbers to a line, so the panel still fits one screen with no scrolling.
      long played = startedWall > 0 ? android.os.SystemClock.elapsedRealtime() - startedWall : 0;
      String play = "PLAY " + clock(played)
          + "   SPEED " + String.format(java.util.Locale.US, "%.2fx", SPEEDS[Math.max(0, Math.min(SPEEDS.length - 1, speedIdx))])
          + "   " + U.formCur(PlayerActivity.this);
      boolean ours = eng instanceof BuiltinEng && ((BuiltinEng) eng).src != null;
      String starved = ours ? ((BuiltinEng) eng).src.starvedText() : "-";
      String timing = "START " + (tStart == 0 ? "-" : (tFirst == 0 ? "not yet" : (tFirst - tStart) + " ms"))
          + "   PICK " + (tPick == 0 || tFirst == 0 ? "-" : (tFirst - tPick) + " ms")
          + "\n" + play + "   STALLS " + stallsSeen
          + "   WORST " + (worstRebufMs <= 0 ? "-" : String.format(java.util.Locale.US, "%.1fs", worstRebufMs / 1000f))
          + (lastRebufAt > 0 && startedWall > 0 ? " @ +" + clock(lastRebufAt - startedWall) : "")
          + "   READS " + sniffCount
          + "   CUSHION " + (live ? (Math.round((ExoEng.liveCushionMs > 0 ? ExoEng.liveCushionMs : ExoEng.liveBufMs(ExoEng.bufMode)) / 1000f)) + "s"
              + (cushionWhy.length() > 0 ? " (" + cushionWhy + ")" : "") : "-")
          + "\nMIN AHEAD " + (minAheadMs < 0 ? (ours ? "?" : "n/a") : String.format(java.util.Locale.US, "%.1fs", minAheadMs / 1000f))
          + "   UNDER 2s " + (ours ? String.format(java.util.Locale.US, "%.1fs", under2sMs / 1000f) : "n/a")
          + "   NET<STREAM " + starved
          + "   BEHIND LIVE " + (behindLiveMaxMs <= 0 ? (ours ? "-" : "n/a") : String.format(java.util.Locale.US, "%.1fs", behindLiveMaxMs / 1000f))
          + "   RATE " + (rateX < 0 ? "?" : String.format(java.util.Locale.US, "%.2fx", rateX))
          // Only the platform player owns a connection it will not report on. On Media3 our own data source counts
          // every byte, so this line was simply wrong there - it appeared under a Media3 readout in his photo.
          + (eng instanceof BuiltinEng && !ours ? "\n      no byte figures on the direct URL: the platform player owns the connection" : "")
          + "\n" + Zap.line() + "\n";
      // Both engines print the same block in the same order, so the panel reads the same whether the picture comes from
      // Media3 or the platform player. RELOADS lives in that block, so it is not repeated here.
      // The engine's own block is not built here: it is sampled on the app's ticker, where the player's own thread
      // rules allow it, and this pass only puts it in its place. That is the whole reason opening the panel is free.
      String block = engineBlock.length() > 0 ? engineBlock
          : "ENGINE " + U.engineNames()[engIdx] + "   FORM " + form + "\n(sampling the player: its own numbers arrive within a second)\n";
      text = srcLine + head + block + timing + box + scr;
      // Every line of the panel is scrubbed once, here, so no reason string, note or source line can carry an address
      // with its credentials into a screenshot.
      return text + traceBlock();
    } catch (Throwable ignored) { }
    return "";
  }
  /**
   * What a single screenshot of the panel now answers: which attempt this is, how many reconnects are left, whether the
   * channel has played since it was opened, the current attempt's own age, the buffer against its target and the
   * distance to the live edge, whether the watchdog is armed and when it last fired, the container as detected, the
   * engine and the host only - then the engine's own error text, raw, and the rolling event list.
   *
   * Every number here is measured or it is "?"; nothing is estimated, and no line ever carries an address with
   * credentials in it (the whole panel is scrubbed before it is drawn, and the host is printed masked anyway).
   */
  /** The four tiles, from the same fields the lines below them print, so the two can never disagree. */
  /** Once a second, whatever screen is open: the four numbers the panel shows that are not a moment's reading. */
  void sampleStream() {
    try {
      // The panel's own numbers ride this ticker: it is the only thread allowed to touch the player, and it runs
      // whether the panel is open or not, so the panel is never the thing that asks.
      if (diagPanelOn) { sampleEngineBlock(); traceSample(); }
      long now = android.os.SystemClock.elapsedRealtime();
      long dt = lastSampleAt == 0 ? 0 : Math.min(5000, now - lastSampleAt);
      lastSampleAt = now;
      if (eng == null) return;
      // Once a second, size the live byte budget from the stream's own rate: the cushion is a time, and the bytes that
      // hold it depend on the bitrate. A 24 Mbit/s channel needs 24 MB for eight seconds, not the 12 MB the fixed table
      // gave it, which is what left it discarding what it read and starving the picture.
      if (eng instanceof ExoEng) {
        try {
          ExoEng ex = (ExoEng) eng;
          ex.retuneLiveBudget();
          // Remember what this channel actually arrived at, so the next open can pick an engine from evidence.
          if (cur != null && ex.knownBitrateBps > 0) Store.setBitrate(this, cur, ex.knownBitrateBps);
        } catch (Throwable ignored) { }
      }
      // Only a picture can stall. Before the first frame the channel is still starting, and the wait for that picture is
      // not a stall: counting it is what printed "WORST 53.2s @ +0:01" on a channel whose picture had just come up.
      boolean pictured = firstFrameMs >= 0;
      boolean playing = eng instanceof ExoEng ? ((ExoEng) eng).isActuallyPlaying() : eng.playing();
      long p = eng.pos();
      if (!pictured) {
        rebufStartAt = 0;                                        // still starting: nothing here is a stall
      } else if (!playing && p >= 0) {
        // A rebuffer that began before this start belongs to an earlier attempt, not to this one.
        if (rebufStartAt == 0 || rebufStartAt < startedWall) rebufStartAt = now;
      } else if (rebufStartAt > 0) {
        if (rebufferCounts(true, rebufStartAt, startedWall)) {
          long d = now - rebufStartAt;
          if (d > worstRebufMs) worstRebufMs = d;
          lastRebufAt = now;
        }
        rebufStartAt = 0;                                        // discarded, never counted, when it predates the start
      }
      // The rate: the position against the wall clock, sampled here so both surfaces print the same number.
      if (p >= 0 && lastRateAt > 0) {
        long dw = now - lastRateAt;
        if (dw >= 500 && dw <= 5000) rateX = (p - lastRatePos) / (float) dw;
      }
      lastRateAt = now; lastRatePos = p;
      long ahead = -1;
      if (eng instanceof ExoEng) { try { ahead = ((ExoEng) eng).aheadMs(); } catch (Throwable ignored) { } }
      if (ahead >= 0) {
        if (minAheadMs < 0 || ahead < minAheadMs) minAheadMs = ahead;
        if (ahead < 2000) under2sMs += dt;
        long target = ExoEng.liveCushionMs > 0 ? ExoEng.liveCushionMs : ExoEng.liveBufMs(Math.max(0, Math.min(2, ExoEng.bufMode)));
        long behind = Math.max(0, target - ahead);
        if (behind > behindLiveMaxMs) behindLiveMaxMs = behind;
      }
    } catch (Throwable ignored) { }
  }

  /** A rebuffer counts only after a picture, and only when it began inside this start: a leftover start from an earlier
   *  attempt is discarded rather than charged to the new one. */
  static boolean rebufferCounts(boolean pictured, long rebufStartAt, long startedWall) {
    return pictured && rebufStartAt > 0 && startedWall > 0 && rebufStartAt >= startedWall;
  }
  /** A stall is a picture that stopped moving while he is watching: never before the first frame, never while he has
   *  paused it, and never on a position that is still moving. */
  static boolean stallCounts(boolean pictured, boolean paused, long pos, long stallPos, long sinceMs) {
    return pictured && !paused && sinceMs >= STALL_RELOAD_MS && pos <= stallPos;
  }
  // The cushion a live channel starts with. His Buffer pick is the number; a channel that has already stalled here
  // starts one step deeper - four seconds more, never past the top live tier - and the mark is forgotten after two
  // clean starts, so a channel that has recovered goes back to the short start. Nothing in the Buffer menu changes.
  int liveStartCushionMs() {
    int base = Store.bufSec(this) * 1000;
    if (cur == null || Store.slowStarts(this, cur) <= 0) { cushionWhy = ""; return base; }
    int deeper = Math.min(ExoEng.liveBufMs(2), ExoEng.liveBufMs(0) + 4000);
    cushionWhy = "slow: stalled here before";
    return Math.max(base, deeper);
  }
  String cushionWhy = "";
  // How long a live picture has to stand still before the channel is torn down and reopened. It was 6 s, which is
  // shorter than the player's own read retries: a channel that hiccuped for eight seconds was reopened - buffer gone,
  // eight-second cushion from empty - and that is what "buffers too much" looks like. Twelve seconds lets the
  // player's own retry recover the same patch and keeps the buffer it already had.
  static final long STALL_RELOAD_MS = 12000;
  /** Every per-stream sample starts again with the stream. Without this, one channel's worst rebuffer is printed on the
   *  next one, and a start that began before this attempt is closed as if it belonged to it. */
  void resetStreamSamples() {
    worstRebufMs = 0; lastRebufAt = 0; rebufStartAt = 0;
    minAheadMs = -1; under2sMs = 0; behindLiveMaxMs = 0; lastSampleAt = 0;
    lastRateAt = 0; lastRatePos = 0; rateX = -1;
  }
  /** The formats this stream is offered in, from the addresses we hold for it: TS, HLS, MP4, MKV. */
  String serverFormats() {
    try {
      java.util.LinkedHashSet<String> f = new java.util.LinkedHashSet<>();
      if (urls != null) for (String u : urls) {
        if (u == null) continue;
        String l = u.toLowerCase(java.util.Locale.ROOT);
        f.add(l.contains(".m3u8") ? "HLS" : l.contains(".mp4") ? "MP4" : l.contains(".mkv") ? "MKV" : "TS");
      }
      if (f.isEmpty()) return "?";
      StringBuilder b = new StringBuilder();
      for (String x : f) { if (b.length() > 0) b.append(","); b.append(x); }
      return b.toString();
    } catch (Throwable t) { return "?"; }
  }

  /** mm:ss for a duration in milliseconds. */
  static String clock(long ms) {
    long s = Math.max(0, ms) / 1000;
    return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
  }

  void updateDiagTiles(long ahead, long target) {
    try {
      if (diagVal[0] == null) return;
      diagVal[0].setText(Math.max(1, stallReloads + 1) + "/3");
      diagNote[0].setText("reconnects " + reconn + " of 3");
      diagVal[1].setText(ahead < 0 ? "?" : String.format(java.util.Locale.US, "%.1f s", ahead / 1000f));
      diagNote[1].setText("target " + (target <= 0 ? "n/a" : String.format(java.util.Locale.US, "%.1f s", target / 1000f)));
      String dec = "";
      if (eng instanceof ExoEng) { try { dec = ((ExoEng) eng).vdec; } catch (Throwable ignored) { } }
      diagVal[2].setText(dec == null || dec.length() == 0 ? "?" : dec);
      diagNote[2].setText(U.engineNames()[engIdx]);
      diagVal[3].setText(String.valueOf(stallsSeen));
      diagNote[3].setText("reloads " + stallReloads);
    } catch (Throwable ignored) { }
  }

  String traceBlock() {
    StringBuilder b = new StringBuilder();
    long now = android.os.SystemClock.elapsedRealtime();
    b.append("TRACE watch ").append(clock(Trace.watchingMs())).append("   TRY ").append(Math.max(1, stallReloads + 1)).append("/3")
     .append("   reconnects ").append(reconn).append(" of 3 used")
     .append("   played ").append(liveEverPlayed ? "yes" : "no")
     .append("   this try ").append(startedWall > 0 ? ((now - startedWall) / 1000) + " s" : "-")
     .append("   start at ").append(carriedIn ? "carried from the preview (no start asked)" : (live ? "live edge" : String.valueOf(lastStartPos)))
     .append("   warm ").append(warmOpen ? "yes" : "no").append("\n");
    long ahead = cachedAheadMs;
    long target = ExoEng.liveCushionMs > 0 ? ExoEng.liveCushionMs : ExoEng.liveBufMs(Math.max(0, Math.min(2, ExoEng.bufMode)));
    diagAheadMs = ahead; diagTargetMs = target;
    // A value that cannot exist says why, in words: the platform player keeps its own hold and reports no buffered
    // duration, so a question mark there told him nothing.
    String aheadTxt = ahead >= 0 ? ahead + " ms"
        : eng instanceof BuiltinEng ? "n/a (the platform player reports no buffered duration)" : "n/a (not measured yet)";
    b.append("HEALTH ahead ").append(aheadTxt).append("   target ").append(live ? target + " ms" : "n/a")
     .append("   watchdog ").append(reconnecting ? "held off" : (live && eng != null ? "armed" : "off"))
     .append("   last fire ").append(lastStallAt == 0 ? "-" : ((now - lastStallAt) / 1000) + " s")
     .append("\n");
    String host = "";
    try { host = urls != null && cand >= 0 && cand < urls.length ? hostOf(urls[cand]) : ""; } catch (Throwable ignored) { }
    // What the engine itself reports about the two tracks: the video codec, and the audio codec with its channels and
    // sample rate. Both engines already answer this; it is the one thing Muse's panel shows that ours did not, and it
    // needs nothing invented - an unknown stays "?".
    try {
      {
        String v = cachedFactV, a = cachedFactA;
        if (v.length() > 0 || a.length() > 0)
          b.append("TRACKS  video ").append(v.length() == 0 ? "?" : v)
           .append("   audio ").append(a.length() == 0 ? "?" : a).append("\n");
      }
    } catch (Throwable ignored) { }
    b.append("STREAM  formats ").append(serverFormats()).append("   container ").append(mimeHint.length() == 0 ? "?" : ExoEng.shortMime(mimeHint))
     .append("   engine ").append(U.engineNames()[engIdx])
     .append("   address ").append(urls == null ? 0 : (cand + 1)).append(" of ").append(urls == null ? 0 : urls.length)
     .append("   host ").append(host.length() == 0 ? "?" : host).append("\n");
    b.append("ERROR ").append(lastRaw.length() == 0 ? "none" : lastRaw).append("\n");
    String ev = Trace.lines();
    b.append(traceText());
    b.append("EVENTS ").append(ev.length() == 0 ? "none yet" : ev).append("\n");
    return b.toString();
  }
  void tickDiag() { h.removeCallbacks(diagTick); h.postDelayed(diagTick, 200); }
  /**
   * The panel's pass: lay it out, put the tiles in place, and draw the text the sampler last produced. Nothing here asks
   * the player anything, and the body is rebuilt only when its text actually changed - which is what makes opening the
   * panel free and every pass while it is open cheap.
   */
  final Runnable diagTick = new Runnable() { public void run() {
    if (!diagPanelOn || diagRows == null || finished) return;
    try {
      layoutPanel();
      updateDiagTiles(diagAheadMs, diagTargetMs);
      String raw = diagRaw;
      if (raw.length() > 0) {
        String shown = fitPanel(U.scrubUrls(curate(raw)), panelWidth(), panelSpace());
        if (!shown.equals(diagBodyText)) { diagBodyText = shown; setPanelBody(shown); }
      }
    } catch (Throwable ignored) { }
    h.postDelayed(diagTick, 500);
  } };
  // Stall watchdog, both engines. Neither engine tells us "this stream has stopped sending": ExoPlayer sits in
  // BUFFERING and MediaPlayer sits on "Buffering..." for as long as the panel leaves it. So the check is positional:
  // while the player claims to be playing, the position must move. Six seconds without movement and the stream is
  // reopened at the same position, with a backoff of 8, 16, 24 s, capped at 30.
  long stallPos = -1, stallSince = 0; int stallTries = 0; boolean stallPending = false;
  // True from the moment a start or a reopen is asked for until a frame is proven or the attempt has failed for good.
  // The watchdog holds off while it is set, so two reopens can never run at once.
  boolean reconnecting;
  // The refusal is the end of it: the message stays, nothing reopens behind it, and a press on it tries once more
  // because that is the one thing that can help - after he has closed the other player or device.
  // One retry after a refusal, and no more: the first reopen is the honest attempt, the second is the loop.
  static boolean stopAfterRefusal(boolean refused, int tries) { return refused && tries > 1; }
  // Whether a live channel that has just failed may reconnect again. "It has played" counts for the whole time the
  // channel is open, not only since the last start: a channel that drops and whose reconnect fails before the picture
  // returns is still a channel that was playing, and it must get its three reconnects instead of one.
  /** The dead verdict: three failed opens, and every address this channel carries tried at least once. */
  /** Is there another attempt behind this one - another player name, or another address - so it may give up early? */
  boolean attemptsRemain() {
    return quickGiveUp(uaRotations, cand, urls == null ? 0 : urls.length, liveAdvanced || liveEverPlayed);
  }
  /**
   * The two-second window belongs to a START, never to a stream that has already played: a channel that was playing and
   * dropped reconnects on a connection that is known to work, and cutting it at two seconds would turn a slow reconnect
   * into a loop of reopens. So it needs another attempt behind it AND nothing played yet on this open.
   */
  static boolean quickGiveUp(int uaRotations, int cand, int urlCount, boolean everPlayed) {
    if (everPlayed) return false;
    return uaRotations < Api.UAS.length - 1 || (urlCount > 0 && cand + 1 < urlCount);
  }
  static boolean mayCallDead(int opens, boolean everyAddressTried) { return opens >= 3 && everyAddressTried; }
  /**
   * The honest verdict, and the one he asked for: a channel is dead only when the channel itself has failed on EVERY
   * address it carries. "We have reached the last address" is not the same thing - the playlist rule opens on the
   * playlist and never tries the .ts one, so the last address being reached proved nothing about the first - and an
   * address check that says an address did not answer is a bad address, not a dead channel.
   */
  static boolean mayCallDead(int opens, int failedAddresses, int addresses) {
    return opens >= 3 && addresses > 0 && failedAddresses >= addresses;
  }
  /** Whether the last address this channel carries has been reached. */
  boolean everyAddressTried() { return urls == null || urls.length == 0 || cand + 1 >= urls.length; }
  /** The index of the player name in use, so it can be rotated and remembered. */
  static int uaIndex() {
    for (int i = 0; i < Api.UAS.length; i++) if (Api.UAS[i].equals(ExoEng.ua)) return i;
    return 0;
  }
  /** The name rotates before the form does, and only while there is another name to try. */
  static boolean shouldRotateUa(boolean live, int rotations, String m) {
    return live && rotations < Api.UAS.length - 1 && looksEmpty(m);
  }
  /** A failure that produced nothing at all: a timeout or a connection that never opened. */
  static boolean looksEmpty(String m) {
    String l = m == null ? "" : m.toLowerCase(java.util.Locale.US);
    return l.contains("timed out") || l.contains("timeout") || l.contains("failed to connect")
        || l.contains("unable to connect") || l.contains("connection reset") || l.contains("eof");
  }
  static boolean liveRetryAllowed(boolean advancedSinceStart, boolean everPlayed, int reconn) {
    return (advancedSinceStart || everPlayed) && reconn < 3;
  }

  void stopOnRefusal() {
    stallPos = -1; stallTries = 0;
    if (!say(SAY_REFUSAL, refusedText(401))) return;
    msg.setFocusable(true);
    msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      providerRefused = false; uaTry = 0; probedUrl = "";
      int cu = 0; for (int i = 0; i < Api.UAS.length; i++) if (Api.UAS[i].equals(ExoEng.ua)) cu = i;
      forceUa = (cu + 1) % Api.UAS.length;   // his press is the one retry, with the next player name, in the open
      msg.setOnClickListener(null); msg.setFocusable(false);
      startEngine(live ? 0 : Math.max(0, eng != null ? eng.pos() : 0));
      showUi();
    } });
    showUi();
  }
  // The numbers he asked for, measured where they happen: when the channel was picked, when the engine was started,
  // when the first frame arrived, and how many stalls this screen has had. Shown in the panel and kept for the report.
  long tPick = 0, tStart = 0, tFirst = 0;
  String lastRaw = "";   // the engine's own error text, unedited except for addresses when drawn
  long lastStartPos = -1; // the position this attempt asked the engine to start at
  boolean warmOpen;       // this open adopted a prepared or parked player instead of starting cold
  long lastStallAt = 0;  // when the watchdog last fired
  int stallsSeen = 0;

  // ---------------------------------------------------------------- the panel's own sampler
  // The panel draws only what the app already holds. Nothing on its path asks the player anything, touches the network or
  // takes a lock: a MediaPlayer or Media3 query made while the panel is being drawn is what held his picture, and
  // enumerating the box's codecs there - which the DECODER line did on every pass - is what made it worse. His words:
  // the other app's info window "opens and closes with no hang". So the body is composed on its own thread from cached
  // values, and the screen only ever draws the last text it was handed.
  volatile String diagRaw = "";
  volatile boolean diagSampling;
  String diagBodyText = "";
  /** The engine's own block, sampled on the app's one-second ticker, which is the only thread allowed to touch the
   *  player (Media3 requires its own application thread). The panel never calls into an engine to get it. */
  volatile String engineBlock = "";
  /** The engine's numbers the panel's text needs, sampled by the same ticker. */
  volatile long cachedAheadMs = -1, diagAheadMs = -1, diagTargetMs = -1;
  volatile String cachedFactV = "", cachedFactA = "";
  /** The screen facts, read once when the panel opens: a display query is a binder call and has no business in a pass. */
  volatile float screenHz;
  volatile String screenLine = "";

  void startDiagSampler() {
    if (diagSampling) return;
    diagSampling = true;
    Thread t = new Thread(new Runnable() { public void run() {
      while (diagSampling) {
        try { String x = buildPanelText(); if (x != null && x.length() > 0) diagRaw = x; } catch (Throwable ignored) { }
        try { Thread.sleep(500); } catch (InterruptedException e) { return; }
      }
    } }, "panel-sampler");
    t.setDaemon(true);
    t.start();
  }
  void stopDiagSampler() { diagSampling = false; }

  /** The engine's own block and the two numbers the tiles show, taken where the player's thread rules allow it. */
  void sampleEngineBlock() {
    try {
      String form = formText();
      if (eng instanceof ExoEng) { ExoEng ex = (ExoEng) eng; ex.reloads = stallReloads; engineBlock = ex.diagFull(form);
        try { cachedAheadMs = ex.aheadMs(); } catch (Throwable ignored) { } }
      else if (eng instanceof BuiltinEng) { BuiltinEng bi = (BuiltinEng) eng; bi.reloads = stallReloads; engineBlock = bi.diagFull(form); cachedAheadMs = -1; }
      else { engineBlock = eng == null ? "no engine\n" : "Built-in player\n" + eng.diag() + "\nFORM " + form + "\n"; cachedAheadMs = -1; }
      String[] f = eng == null ? null : eng.facts();
      if (f != null && f.length >= 2) { cachedFactV = f[0] == null ? "" : f[0]; cachedFactA = f[1] == null ? "" : f[1]; }
    } catch (Throwable ignored) { }
  }

  /** The address form in use and why, as the panel prints it. */
  String formText() {
    String form = "?";
    try {
      if (urls != null && cand >= 0 && cand < urls.length) {
        String u = urls[cand].toLowerCase();
        if (u.contains(".m3u8")) form = "m3u8";
        else if (u.contains(".mp4")) form = "mp4";
        else if (u.contains(".mkv")) form = "mkv";
        else if (u.contains(".ts")) form = "ts";
        else if (live) form = "ts";
        else form = "direct";
        form += " (" + formWhy() + ")";
      }
    } catch (Throwable ignored) { }
    return form;
  }

  // ---- the trace: the rate arriving and the cushion held at each step, so a slow start shows where it slowed ----
  static final int TR_N = 40;
  final long[] trAt = new long[TR_N], trKbps = new long[TR_N], trHeld = new long[TR_N];
  int trCount, trNext;

  void traceSample() {
    try {
      long base = Zap.tapAt > 0 ? Zap.tapAt : startedWall;
      if (base <= 0) return;
      long t = android.os.SystemClock.elapsedRealtime() - base;
      if (t < 0 || t > 120000) return;                       // the trace is the start, not the whole session
      long kb = -1, held = -1;
      if (eng instanceof BuiltinEng && ((BuiltinEng) eng).src != null) {
        LiveSource ls = ((BuiltinEng) eng).src;
        kb = ls.kbps(); held = ls.heldMs();
      } else if (eng instanceof ExoEng) {
        ExoEng ex = (ExoEng) eng;
        try { kb = ex.knownBitrateBps / 1000; } catch (Throwable ignored) { }
        held = cachedAheadMs;
      }
      int i = trNext % TR_N;
      trAt[i] = t; trKbps[i] = kb; trHeld[i] = held;
      trNext++; if (trCount < TR_N) trCount++;
    } catch (Throwable ignored) { }
  }

  /** The sample nearest a moment, or null. {kbit/s, ms held}, either of which may be -1 for unknown. */
  long[] nearestSample(long msFromTap) {
    long[] best = null; long bestD = Long.MAX_VALUE;
    for (int k = 0; k < trCount; k++) {
      int i = (trNext - 1 - k + TR_N * 2) % TR_N;
      long d = Math.abs(trAt[i] - msFromTap);
      if (d < bestD) { bestD = d; best = new long[]{trKbps[i], trHeld[i]}; }
    }
    return bestD <= 2500 ? best : null;
  }

  static String kbpsText(long kbps) {
    if (kbps <= 0) return "-";
    if (kbps >= 1000) return String.format(java.util.Locale.US, "%.1f Mbit/s", kbps / 1000f);
    return kbps + " kbit/s";
  }

  /** The trace, in his words from the other app: what was arriving and what was held at each step of the start. */
  String traceText() {
    long tap = Zap.tapAt;
    if (tap <= 0) return "";
    StringBuilder b = new StringBuilder();
    b.append("TRACE from the tap: rate arriving and cushion held at each step\n");
    int[] idx = {Zap.PICK, Zap.URL_A, Zap.URL_B, Zap.READ_A, Zap.ENGINE, Zap.CONNECT, Zap.BYTES, Zap.FRAME};
    String[] nm = {"press", "address asked", "address back", "read", "engine", "connect", "bytes", "picture"};
    for (int k = 0; k < idx.length; k++) {
      long at = Zap.at[idx[k]];
      if (at <= 0 || at < tap) continue;
      long t = at - tap;
      long[] sm = nearestSample(t);
      // One field per step, with single spaces: the panel packs fields into columns on runs of two spaces, and a step
      // split into four fields would be scattered across the row instead of reading as one line of the trace.
      b.append("+").append(String.format(java.util.Locale.US, "%.1f", t / 1000f)).append(" s \u00b7 ").append(nm[k])
       .append(" \u00b7 rate ").append(sm == null ? "-" : kbpsText(sm[0]))
       .append(" \u00b7 cushion ").append(sm == null || sm[1] < 0 ? "-" : String.format(java.util.Locale.US, "%.1f s", sm[1] / 1000f))
       .append("\n");
    }
    // One line of the per-second samples, so a start that slowed between two steps still shows where.
    StringBuilder series = new StringBuilder();
    for (int k = 0; k < trCount; k++) {
      int i = (trNext - trCount + k + TR_N * 2) % TR_N;
      if (trAt[i] <= 0) continue;
      if (series.length() > 0) series.append(" | ");
      series.append("+").append(String.format(java.util.Locale.US, "%.1f", trAt[i] / 1000f)).append(" s ")
            .append(kbpsText(trKbps[i])).append(" ")
            .append(trHeld[i] < 0 ? "-" : String.format(java.util.Locale.US, "%.1f s held", trHeld[i] / 1000f));
    }
    if (series.length() > 0) b.append("SAMPLES 1 s apart  ").append(series).append("\n");
    return b.toString();
  }
  final Runnable stallReloadCheck = new Runnable() { public void run() {
    try {
      if (finished || wasStopped || isFinishing()) return;
      if (eng == null) { stallPos = -1; stallSince = 0; return; }   // nothing running: not a stall, and not a reason to stop watching
      // A film is never torn down on a slow read. Media3's own load handling retries the read with a growing backoff
      // and keeps the player, the decoder, the surface and the position, so the connection is not rebuilt and the
      // panel is not asked for a new one - that rebuild, six seconds in, is what turned a slow patch into his loop of
      // "Reopening at the same position". A film that is really dead ends in the player's own error, which the screen
      // already says in one plain sentence with a Retry. A live channel still gets one reconnect, below.
      if (!live) { stallPos = -1; stallSince = 0; return; }
      long now = System.currentTimeMillis();
      long pos = eng.pos();
      // No picture yet, a pause he made, or a pause the system made: none of those is a stall. The old test was on
      // eng.playing(), and MediaPlayer reports that false while it buffers - so a buffer underrun on the built-in
      // player could never be seen here, which is why STALLS stayed 0 through a 51 s freeze.
      if (firstFrameMs < 0 || userPaused || appPaused) { stallPos = pos; stallSince = now; return; }
      if (pos > stallPos || stallSince == 0) { stallPos = pos; stallSince = now; stallTries = 0; }
      if (reconnecting) { stallPos = pos; stallSince = now; return; }   // one reopen at a time, never two
      if (!stallPending && stallCounts(true, false, pos, stallPos, now - stallSince)) {
        stallPending = true;
        stallsSeen++; lastStallAt = android.os.SystemClock.elapsedRealtime();
        // One reopen, then stop. A stream that stops sending twice in a row is not going to be fixed by reopening it
        // a third time, and the loop he photographed is exactly that: the same sentence, forever, behind a bar that
        // never moves. After the first reopen the screen says what happened and offers the two things that can help.
        if (stallTries >= 1) {
          stallPending = false;
          if (finallyDead() && say(SAY_STALL, "The stream stopped sending after it started. Press OK to try again, or Next for the next channel.")) {
            msg.setFocusable(true);
            msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
              stallTries = 0; stallSince = 0; stallPos = -1;
              msg.setOnClickListener(null); msg.setFocusable(false);
              startEngine(live ? 0 : Math.max(0, eng != null ? eng.pos() : 0));
              showUi();
            } });
            showUi();
          }
          return;
        }
        final long at = Math.max(0, pos);
        final long stalledAt = pos;
        long backoff = Math.min((stallTries + 1) * 8000L, 30000L);
        stallTries++;
        stallSince = now;
        h.postDelayed(new Runnable() { public void run() {
          stallPending = false;
          if (finished || wasStopped) return;
          // It came back while we were waiting: the position moved, so there is nothing to reopen and nothing to say.
          // The old code reopened regardless, which threw away a buffer that had already refilled itself.
          if (eng != null && eng.pos() > stalledAt) { stallPos = -1; stallTries = 0; stallSince = System.currentTimeMillis(); reopenPending = false; return; }
          // A reopen is in flight: the ordinary opening line, never the stop sentence.
          reopenPending = true;
          if (say(SAY_PROGRESS, live ? "Going back to the live edge..." : "Reopening at the same position...")) showUi();
          // One retry after the provider refused the connection, and then stop: reopening at the same position
          // forever is a loop that only delays the truth, and the truth is the provider's own answer.
          if (stopAfterRefusal(providerRefused, stallTries)) { stopOnRefusal(); return; }
          stallPos = -1;
          stallReloads++;
          recordStop("stalled");   // what the engine itself was doing when the picture stopped moving
          Store.markSlow(PlayerActivity.this, cur);
          try { Trace.add("stall reload " + stallReloads); } catch (Throwable ignored) { }
          // A live stream has no position to go back to: the offset it was on is gone from the panel, which is what
          // left the screen at Loading. Live reopens at the live edge; only a film resumes where it was.
          startEngine(live ? 0 : at);
        } }, backoff);
      }
    } catch (Throwable ignored) {
    } finally {
      // Always re-arm: this used to stop for good after the first reopen, so nothing was watching the channel that
      // came after it. That is why his third and fourth zaps sat at Loading with nothing running.
      try { h.removeCallbacks(stallReloadCheck); h.postDelayed(stallReloadCheck, 2000); } catch (Throwable ignored) { }
    }
  } };
  final Runnable frameCheck = new Runnable() { public void run() {
    try {
      if (radio() || finished || eng == null || cur == null || builtinNoFrameSwitch) return;
      if (U.engineCodes()[engIdx] != 1) return;                       // already on the built-in player
      if (!(eng instanceof ExoEng)) return;
      ExoEng ex = (ExoEng) eng;
      if (ex.sawFrame()) return;      // it drew: not this case
      if (ex.ready()) return;         // it is ready and playing: slow to draw is not the same as dead
      // A live channel gets 6 s and a film 12 s, and only when the player has not even reached READY: four seconds
      // fired on channels that were merely slow to start, and ten was a long wait on every zap.
      // Remembered for this channel before the switch, so the next open goes straight to the player that works.
      // No engine change while something is playing: this only says what is happening, the retries own the failure.
      if (say(SAY_PICTURE, "No picture yet after " + (startDeadlineMs(live) / 1000) + " s. Still trying; use the Player menu to switch player.")) showUi();
    } catch (Throwable ignored) { }
  } };
  boolean formRetried;   // the other address form has been tried once for this start
  final Runnable formRetry = new Runnable() { public void run() {
    try {
      if (finished || wasStopped || !live || formRetried) return;
      if (readyOnce || liveAdvanced || firstFrameMs >= 0) return;   // it started: the other form is not needed
      if (urls == null || urls.length < 2) return;
      int other = otherForm(urls, cand);
      if (other < 0) return;
      formRetried = true;
      rememberFailedForm();
      cand = other; retries = 0; wd = 0;
      msg.setText("Trying this channel's other address..."); showUi();
      startEngine(0);
    } catch (Throwable t) { }
  } };
  Runnable watchdog = new Runnable() { public void run() {
    try { watchdogBody(); } catch (Throwable t) { playFail("watchdog", t); }
  } };
  void watchdogBody() {
    if(radio()){
      // A radio station has no video frame to wait for. Silence, not a still picture, is the failure: the engine is
      // given its own evidence, the position actually moving, before the other player is tried.
      if(eng!=null&&!finished&&radioReadyMs<0&&!(eng.playing()&&eng.pos()>0)){
        {msg.setText("Radio audio could not start. Use the Player menu to switch player, or press Back.");showUi();}
      }return;
    }
    // A start that never produced an engine at all (the pre-check, the URL form, the surface) is the case that used
    // to wait forever with nothing watching. It fails visibly on the same clock as the rest.
    if (eng == null && !finished) {
      wd++;
      if (wd >= 4) { failed("the channel did not start"); return; }
      h.postDelayed(watchdog, 12000);
      return;
    }
    // A frame on the screen ends the start, whatever the clocks say: once one has been rendered, nothing may print
    // "Starting" over a playing picture. His photo had the line up over the picture because the guard here was
    // liveAdvanced, not the frame itself.
    if (eng != null && !finished && !hasFrame() && (live ? !liveAdvanced : eng.pos() == 0)) {
      int code = U.engineCodes()[engIdx];
      wd++;
      // silent hang: the server accepted the connection but never sent a decodable frame. Try the other
      // URL form once, then stop waiting and say so instead of sitting on "Still loading" forever.
      if (live && wd >= 4) {
        failed("live stream did not start after 45 s");
        return;
      }
      // The platform player has no other address form to fall back on, and this is where it used to stop with advice to
      // switch player. The channel's other form is one it can play, so it is tried once, and the form that failed is
      // written down so the next open starts on the other one. That is what Media3 was doing for him by hand: it
      // succeeded, it wrote the working form, and the built-in attempt after it started on the right address. The
      // engine never changes here - only the address.
      if (wd >= 2 && code == 1 && !ExoEng.safeMode && !live) { ExoEng.safeMode = true; msg.setText("No progress. Retrying in compatibility mode (seeking limited)..."); startEngine(0); showUi(); return; }
      // The deadline for a stream that never reached READY at all - the case that used to sit as a black box with a
      // stale line, and the one that must not look like the codec case: no tracks ever arrived, so this is the source.
      if (wd >= 3) {
        final int secs = 12 + (wd - 1) * 13;
        msg.setText("The stream opened but sent no picture in " + secs + " s.\nIt may be dead at the provider. Press Retry, Next for the next channel, or Back.");
        msg.setFocusable(true);
        msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
          msg.setOnClickListener(null); msg.setFocusable(false); wd = 0;
          startEngine(live ? 0 : Math.max(0, eng != null ? eng.pos() : 0));
          showUi();
        } });
        showUi();
        h.postDelayed(watchdog, 10000);
        return;
      }
      // A channel that is still opening is not an error: the line says what is happening and nothing about failing.
      // The switch-player advice is in the dead branch above, where it belongs.
      // One line, always. The diagnostic detail used to be appended to this same view as two more lines and drew over
      // the line above it on his box; the same lines are in the INFO panel, which is where they are read.
      msg.setMaxLines(2);
      say(SAY_STARTING, "Starting (" + (wd == 1 ? 12 : 12 + (wd - 1) * 13) + " s)..."
          + (diagOn() && probeNote.length() > 0 ? "  \u00b7 " + probeNote : ""));
      showUi();
      h.postDelayed(watchdog, wd == 1 ? 13000 : 10000);
    }
  }
  // No engine switch without his press, ever. This names the player that can play the file and stops where it is:
  // the Player menu is one press away from the message, so the choice stays his.
  void nameThePlayer(String why, int code) {
    final String target = U.engineNames()[U.enginePos(code)];
    if (!say(SAY_REFUSAL, why + " Press the Player menu and choose " + target + ".")) return;
    msg.setFocusable(true);
    msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      msg.setOnClickListener(null); msg.setFocusable(false); pickPlayer();
    } });
    showUi();
  }

  void startExoFallback(long pos) {
    engIdx = U.enginePos(1);
    title.setText(U.s(titleStr()));
    startEngine(pos);
  }

  void external(long pos) {
    try {
      Intent i = new Intent(Intent.ACTION_VIEW);
      i.setDataAndType(android.net.Uri.parse(urls[0]), "video/*");
      i.putExtra("title", cur.toString());
      if (pos > 0) i.putExtra("position", (int) pos);
      startActivity(i);
      msg.setText("Opened in your external player. Press Back there to return. Resume position is not tracked for external playback.");
    } catch (Throwable t) {
      nameThePlayer("No external player is installed. Install VLC or MX Player, or pick another player.", 1);
    }
  }

  void failed(String m) { try { failedBody(m); } catch (Throwable t) { playFail("failed", t); } }
  void failedBody(String m) {
    try { Trace.add("failed " + plain(m)); } catch (Throwable ignored) { }
    recordStop("stopped");
    // The engine that failed here is written down, because nothing ever wrote it before: the rule that sends a channel
    // back to the engine that worked, and away from the one that did not, had no memory to read. It is a note for the
    // NEXT open of this channel, never a switch while it plays.
    try {
      if (cur != null && eng != null) {
        int used = eng instanceof ExoEng ? 1 : 0;
        Store.setEngineFailed(this, cur, used);
        try { Trace.add("engine " + (used == 1 ? "Media3" : "Built-in") + " marked failed on this channel"); } catch (Throwable ignored) { }
      }
    } catch (Throwable ignored) { }
    // A live channel that dies while a prepared player exists is the evidence that this box cannot carry two decoders.
    // That turns prepared players off for this box for good; the channel itself is handled exactly as it was before.
    if (live && (readyExo != null || readyMp != null)) preparedKilled(this, "live channel failed while a prepared player existed");
    if (!live && eng instanceof ExoEng && m.contains("416")) {
      if (!ExoEng.safeMode) {
        ExoEng.safeMode = true; exoSeekFix = true;
        msg.setText("The file's seek index is broken on the server. Reopening with an index scan (seeking works, a bit slower)...");
        showUi();
        startEngine(eng.pos());
        return;
      }
      if (!autoSwitched) {
        autoSwitched = true;
        nameThePlayer("This file's seek index is broken on the server.", 0);
        return;
      }
    }
    // A read that stalled and never recovered counts the same as a rebuffer: this account needs a bigger cushion.
    if (readyOnce && U.bufAuto(this) && looksStalled(m)
        && android.os.SystemClock.elapsedRealtime() - bufLastStall >= STALL_GAP_MS) {
      bufLastStall = android.os.SystemClock.elapsedRealtime(); steppedThis = true;
      U.bufStepUp(this, acct(), Math.min(2, U.bufStart(this, acct()) + 1));
      Store.markSlow(this, cur);
    }
    // The same stream on another address of the same server, before anything else is reported: one server can answer
    // on a dozen addresses and one of them going quiet is not a reason to drop him out of playback.
    try {
      Account acct = cur == null ? null : Store.byId(this, cur.acct);
      String url = urls != null && cand >= 0 && cand < urls.length ? urls[cand] : "";
      if (acct != null && !"m3u".equals(acct.mode) && url.length() > 0) {
        String base = Store.base(acct);
        if (url.startsWith(base)) {
          triedBases.add(Servers.clean(base));
          String alt = Servers.failover(acct.server, triedBases);
          if (alt != null) {
            triedBases.add(alt);
            urls = new String[]{alt + url.substring(base.length())};
            cand = 0; probedUrl = ""; retries = 0; reconn = 0; autoSwitched = false;
            msg.setText("Trying another address for this server...");
            showUi();
            startEngine(live ? 0 : (eng != null ? Math.max(0, eng.pos()) : 0));
            return;
          }
        }
      }
    } catch (Throwable ignored) { }
    // A refusal is not retried behind his back any more: the provider's answer goes on screen with its code, the
    // player stops, and a press on that message is the one retry there is - his choice, made visibly.
    if (m.contains("HTTP 401") || m.contains("HTTP 403")) {
      providerRefused = true;
      stopOnRefusal();
      return;
    }
    // Repeated failure with the player this server remembered: forget it, so the next play checks the server
    // again and learns a new one instead of walking into the same wall
    if ((retries >= 2 || reconn >= 2) && cur != null && urls != null && Store.serverEng(this, cur, urls) == U.engineCodes()[engIdx]) Store.forgetServerEng(this, cur, urls);
    // If a working stream stalls, retry its existing URL once before changing format.
    if (live && liveAdvanced && !liveRecoveredOnce) {
      liveRecoveredOnce = true;
      queueLiveReconnect(2000, "Connection lost. Reopening the same stream...");
      return;
    }
    // The playlist rule put this channel on ExoPlayer over his manual choice, and ExoPlayer did not open it: give it back
    // to the built-in player once, say so, and record it. A channel that does not open is worse than one that buffers.
    if (engForPlaylist && !playlistFallback && U.engineCodes()[engIdx] == 1) {
      playlistFallback = true;
      engForPlaylist = false;
      engIdx = U.enginePos(0);
      try { ReportLog.note("playlist_engine_fallback m=" + plain(m)); } catch (Throwable ignored) { }
      msg.setText("This playlist channel did not open on ExoPlayer. Falling back to the built-in player...");
      showUi();
      startEngine(0);
      return;
    }
    // A connection that produced NOTHING is the server refusing the player name, not the container. His own trace: two
    // attempts as VLC timed out, the browser agent opened the same HLS stream on the first try, and the app burned ten
    // seconds and a pointless TS attempt before reaching it. So the name rotates first, on the same address and the
    // same form; the form only changes once every name has been tried.
    if (shouldRotateUa(live, uaRotations, m)) {
      int cur = uaIndex();
      int next = (cur + 1) % Api.UAS.length;
      uaRotations++;
      ExoEng.ua = Api.UAS[next];
      try { ReportLog.note("ua_rotate from=" + Api.UA_NAMES[cur] + " to=" + Api.UA_NAMES[next]); } catch (Throwable ignored) { }
      msg.setText("The server did not answer as " + Api.UA_NAMES[cur] + ". Trying " + Api.UA_NAMES[next] + "...");
      showUi();
      startEngine(0);
      return;
    }
    // A live playlist is the one form we have no lever on: the platform player owns that connection and exposes no
    // load control, so a stall there cannot be tuned, only escaped. The TS twin of the same channel is the way out and
    // it stays once it plays; the playlist is kept only when there is no TS twin or TS has failed twice.
    if (live && urls != null && cand >= 0 && cand < urls.length
        && urls[cand].toLowerCase(java.util.Locale.ROOT).endsWith(".m3u8")) {
      int ts = tsIndex();
      // Only a playlist that was PLAYING and then stalled escapes to its TS twin: that is the case this was written
      // for, where the platform player owns a connection we cannot tune. A playlist that never opened is not that -
      // the form follows the stream, so an HLS channel stays HLS and the name rotation above is what gets it open.
      if (ts >= 0 && tsFails < 2 && (liveAdvanced || liveEverPlayed)) {
        tsFails++;
        cand = ts;
        try { ReportLog.note("playlist_stall_to_ts n=" + tsFails + " url=" + ReportLog.redact(urls[ts])); } catch (Throwable ignored) { }
        msg.setText("This channel is a playlist and it keeps stalling. Trying its TS address (" + tsFails + "/2)...");
        showUi();
        final int g = startGen;
        h.postDelayed(new Runnable() { public void run() { if (g == startGen && !finished && !wasStopped) startEngine(0); } }, 800);
        return;
      }
    }
    // Another form of the same stream, after a growing gap. A panel often needs a moment before it will serve the
    // second form, and firing it the instant the first one fails is what made the fallback look like it never worked.
    // For a file it only helps when the server answered and refused this container: a dead host or a timeout is not
    // fixed by another extension, and three six-second prechecks in a row is a long wait for nothing.
    boolean answered = m.contains("HTTP ") || m.contains("InvalidResponseCode") || m.contains("404") || m.contains("403") || m.contains("415");
    if (cand + 1 < urls.length && (live || answered)) {
      cand++;
      final int g = startGen;
      try { ReportLog.note("cand_next from=" + ReportLog.redact(urls[cand]) + " to=" + ReportLog.redact(urls[cand + 1]) + " why=" + plain(m)); } catch (Throwable ignored) { }
      msg.setText("Trying another format (" + (cand + 1) + " of " + urls.length + ")...");
      showUi();
      h.postDelayed(new Runnable() { public void run() { if (g == startGen && !finished && !wasStopped) startEngine(0); } }, cand == 1 ? 700 : 1500);
      return;
    }
    if (live) {
      // A stream that was playing and then dropped gets its reconnects, three at most.
      if (liveRetryAllowed(liveAdvanced, liveEverPlayed, reconn)) {
        reconn++;
        queueLiveReconnect(reconn == 1 ? 2000 : reconn == 2 ? 4000 : 8000, "Connection lost. Reconnecting (" + reconn + "/4)...");
        return;
      }
      // A channel that never started is NOT dead on its first failed open. He set the bar: three tries before the
      // verdict, and the verdict is about the channel, not about one attempt on one address - so every address it
      // carries is tried at least once as well. Calling a channel dead after one try on one address is our fault,
      // and it was: this branch marked it dead and skipped it from then on.
      liveOpens++;
      failedAddrs.add(cand);
      boolean everyAddressTried = everyAddressTried();
      int addrCount = urls == null || urls.length == 0 ? 1 : urls.length;
      if (!mayCallDead(liveOpens, failedAddrs.size(), addrCount)) {
        int delay = liveOpens == 1 ? 1500 : 3000;
        queueLiveReconnect(delay, "This channel did not open (" + liveOpens + "/3). Trying again" + (everyAddressTried ? "" : " on its other address") + "...");
        return;
      }
      releaseEng();
      Store.setDead(this, cur, true);
      forgetEng();
      // Given up on, said plainly and with the way out on screen: the failure in words, and the Next button named
      // (and focused) so one press moves him on instead of leaving him reading a counter.
      final String why = plain(m);
      reopenPending = false;
      if (finallyDead()) msg.setText("This channel stopped: " + why + ".\nPress Retry, Next for the next channel, or Back.");
      msg.setFocusable(true);
      msg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        msg.setOnClickListener(null); msg.setFocusable(false);
        startEngine(live ? 0 : Math.max(0, eng != null ? eng.pos() : 0));
        showUi();
      } });
      showUi();
      if (next != null && !next.isInTouchMode()) next.requestFocus();
      return;
    }
    if (retries < 3 && !live) {
      retries++;
      if (retries >= 2) ExoEng.safeMode = true;
      msg.setText(plain(m) + ".\nRetrying (" + retries + "/3)... (if the account allows one connection, a previous stream may still be closing)");
      showUi();
      startEngine(eng != null ? Math.max(0, eng.pos()) : 0);
      return;
    }
    msg.setText(plain(m) + "." + engineAdvice() + "\nUse the Player menu (or MENU) to switch player.");
    showUi();
  }

  // What a failure means, in words, instead of the raw exception. A decoder the box does not have is the common one on
  // a TV: it is not the stream dying and it is not the network, and saying so is the difference between "try again"
  // and "this channel cannot play here". Anything unrecognised keeps the exception's own words rather than inventing
  // a cause.
  // Whatever the player hands over, this is what a person reads. No ERROR_CODE_*, no exception class, no "v:",
  // no stack fragment: a sentence about what happened, chosen from the code and the cause.
  static String plain(String m) {
    String s = m == null ? "" : m;
    String l = s.toLowerCase(java.util.Locale.US);
    int code = 0;
    java.util.regex.Matcher mm = java.util.regex.Pattern.compile("(?:HTTP|response code:?|status:?)\\s*(\\d{3})").matcher(l);
    if (mm.find()) { try { code = Integer.parseInt(mm.group(1)); } catch (Throwable ignored) { } }
    if (l.contains("401") || l.contains("403")) return "the provider refused the connection (HTTP " + (code == 0 ? (l.contains("401") ? 401 : 403) : code) + "), usually the account's connection limit or a blocked client";
    if (l.contains("404")) return "the provider does not have this stream any more (HTTP 404)";
    if (code >= 500) return "the provider's server failed (HTTP " + code + ")";
    if (l.contains("decoder") || l.contains("decoding") || l.contains("codec") || l.contains("mediacodec")
        || l.contains("unsupported") || l.contains("init failed") || l.contains("initialization"))
      return "this stream needs a decoder the box does not have";
    if (l.contains("timeout") || l.contains("timed out") || l.contains("unable to connect") || l.contains("connect") || l.contains("io_bad_http") || l.contains("source error"))
      return "the address did not answer";
    if (code > 0) return "the provider answered HTTP " + code + " instead of the stream";
    return "the stream could not be opened";
  }

  void queueLiveReconnect(int delay, String note) {
    try { Trace.add("reconnect " + reconn + "/3 in " + delay + " ms"); } catch (Throwable ignored) { }
    h.removeCallbacks(reconnect);
    msg.setText(U.s(note)); showUi();
    liveRetryPending = true;
    h.postDelayed(reconnect, delay);
  }
  Runnable reconnect = new Runnable() { public void run() { liveRetryPending = false; if (!finished && live && !isFinishing()) startEngine(0); } };
  int cd = 0;
  Runnable cdRun = new Runnable() { public void run() {
    if (cd <= 0 || finished) return;
    cd--;
    if (cd == 0) { startAt = 0; idx++; startItem(); return; }   // the next episode starts from the beginning
    if (idx + 1 >= items.size()) { cd = 0; return; }   // the list changed under the countdown: never throw here
    msg.setText("Next: " + items.get(idx + 1).toString() + " in " + cd + " s.  Press Back to stop.");
    showUiQuiet();   // keep the overlay (and this line) up for the whole countdown, without moving the focus
    h.postDelayed(this, 1000);
  } };
  void cancelCd() { if (cd > 0) { cd = 0; h.removeCallbacks(cdRun); } }
  // Back during the countdown stops it for this episode only: the next one does not re-arm it, and the switch in
  // the player's actions menu is what turns it off for good for this account.
  boolean cdSkip = false;
  boolean keepFocus = false;   // a showUi() that must not move the focus off whatever control he is on
  void showUiQuiet() { boolean k = keepFocus; keepFocus = true; try { showUi(); } finally { keepFocus = k; } }
  @Override String crashScreen() { return cur == null ? "Player / Opening" : "Player / " + cur.kind; }
  @Override public void onBackPressed() {
    if (dismissRecovery()) return;
    holdPointerFocusUntilMove();
    if (playbackInfo != null && playbackInfo.isShowing()) { closePlaybackInfo(); return; }
    if (diagPanelOn) { toggleDiagPanel(); return; }
    if (sideBox != null && sideBox.getVisibility() == View.VISIBLE) { closeSide(); return; }
    // One press leaves, whatever is on screen. Hiding the controls first made back look dead on a phone: the overlay
    // was up, so the first press changed something he could not see and the player stayed. A dialog or the side panel
    // still closes first, because those are modal, but the picture and its controls never hold the key.
    if (cd > 0) { cancelCd(); cdSkip = true; }
    // Back from a working live channel goes back to the list with the channel still running in the corner
    // preview, so switching channels stays fast. A dead, stalled or failed channel hands nothing over.
    // A mark no longer stands between a playing channel and the preview: by the new verdict a channel is only marked
    // dead when every address failed, and the first frame clears the mark anyway, so a channel with a picture is not
    // dead and is carried. What decides here is whether it is playing, nothing else.
    boolean onAir = eng != null && !finished && (eng.pos() > 0 || okTicks > 0);
    if (live && cur != null && cur.kind.equals("live") && onAir && Store.sp(this).getBoolean("preview", true)) {
      saveNow();
      backItem = cur;
      releaseEngAndParked();  // stop this decoder before the list starts its own: never two at once
      finish();
      return;
    }
    super.onBackPressed();
  }
  void ended() { try { endedBody(); } catch (Throwable t) { playFail("ended", t); } }
  boolean completedCurrent;
  void endedBody() {
    if(radio()){msg.setText("Radio stream ended. Press Back to choose a station.");showUi();return;}
    if (!live) {
      completedCurrent = true;
      Store.setPos(this, Store.key(cur), 0); Store.setWatched(this, Store.key(cur));
      if ("ep".equals(cur.kind)) Store.saveNextEp(this, cur, idx + 1 < items.size() ? items.get(idx + 1) : null);
    }
    if (!live && idx + 1 < items.size() && (U.autoNext(this, acct()) || !cur.kind.equals("ep"))) {
      if (cd == 0) { cd = 6; h.post(cdRun); }
      showUiQuiet();
    }
    // a surah at the end of a recitation wraps to the first surah that recitation actually has, which is the first
    // item of the list it was played from, not blindly to surah 1
    else if (!live && cur != null && cur.kind.equals("quran") && items.size() > 0) { playIndex(0); }
    else if (!live) finish();
    else failed("stream ended");
  }

  void go(int d) { try { goBody(d); } catch (Throwable t) { if (com.egymayor.tv.BuildConfig.DEBUG) android.util.Log.w("EgyMayorPlayer", "zap failed: " + t); } }
  void goBody(int d) {
    Zap.tapNew();              // Next/Previous is a fresh press: the picture figure starts again here
    cancelCd();
    int n = idx + d;
    if (n < 0 || n >= items.size()) return;
    // No skipping over a channel because of a mark: he pressed Next for the next channel, and a mark is information
    // about a channel, not a reason to take it out of his list. A channel he lands on is opened and reports what each
    // of its addresses answers.
    saveNow();
    lastItem = cur;
    idx = n; startItem(); showUi();
  }
  Runnable seekRun = new Runnable() { public void run() {
    long a = seekAccum; seekAccum = 0;
    if (a != 0 && !live && eng != null && !finished) userSeek(clampPos(eng.pos() + a));
    h.postDelayed(clearSeek, 800);
  } };
  long clampPos(long t) { long d = eng == null ? 0 : eng.dur(); if (d > 0 && t > d - 1000) t = d - 1000; return Math.max(0, t); }
  // every seek press adds to one running total; a single seek happens 0.7 s after the last press
  void skip(long ms) {
    if (eng == null || live) return;
    seekAccum += ms; showSeek(); showUi();
    h.removeCallbacks(seekRun); h.postDelayed(seekRun, 700);
  }
  void userSeek(long ms) {
    if (eng == null || live) return;
    long before = eng.pos();
    eng.seek(ms);
    seekChecks(before, ms);
  }
  void seekChecks(long before, long target) {
    if (eng instanceof BuiltinEng) builtinCheck(before, target);
    else if (eng instanceof ExoEng) exoSeekCheck(before, target);
  }
  // MediaPlayer can silently ignore seeks on files with a broken index: say so once instead of looking frozen
  void builtinCheck(final long before, final long target) {
    h.postDelayed(new Runnable() { public void run() {
      if (finished || !(eng instanceof BuiltinEng) || seekWarned) return;
      if (Math.abs(eng.pos() - before) < 1500 && Math.abs(target - before) > 4000) { seekWarned = true; U.toast(PlayerActivity.this, "Seeking not available for this file"); }
    } }, 1600);
  }
  // Exo ignores a seek it cannot resolve (broken cue index, e.g. Matroska served as .mp4): retry with an index scan, then Built-in
  void exoSeekCheck(final long before, final long target) {
    if (Math.abs(target - before) < 5000) return;
    h.postDelayed(new Runnable() { public void run() {
      if (finished || !(eng instanceof ExoEng) || exoSeekFix) return;
      long p = eng.pos();
      if (Math.abs(p - target) > 4000 && Math.abs(p - before) < 2000 && eng.playing()) {
        exoSeekFix = true;
        if (!ExoEng.safeMode) {
          ExoEng.safeMode = true;
          msg.setText("The file's seek index is broken. Reopening with an index scan (seeking works, a bit slower)...");
          showUi();
          startEngine(target);
        } else {
          autoSwitched = true;
          nameThePlayer("Media3 cannot seek this file.", 0);
        }
      }
    } }, 2500);
  }
  void showSeek() {
    if (eng == null) return;
    long target = clampPos(eng.pos() + seekAccum);
    seekTv.setText((seekAccum > 0 ? "\u25B6\u25B6 +" : "\u25C0\u25C0 -") + (Math.abs(seekAccum) / 1000) + "s   " + fmt(target));
    seekTv.setVisibility(View.VISIBLE);
    h.removeCallbacks(clearSeek);
  }
  // fill the volume bar from the system level: no visibility change, so the caller decides when it shows
  void volFill() {
    if (amgr == null) return;
    int max = amgr.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
    int cv = amgr.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
    volBarV.setMax(max + 10);
    volBarV.setProgress(cv + boostDb);
    volTv.setText(cv == 0 && boostDb == 0 ? "Mute" : (boostDb > 0 ? "+" + boostDb + "dB" : Math.round(cv * 100f / max) + "%"));
    if (spkHitRef != null) spkHitRef.setContentDescription(cv == 0 && boostDb == 0 ? "Unmute" : "Mute");
  }
  // a volume key on its own: the bar appears by itself and fades after 3 s
  void showVol() {
    if (amgr == null) return;
    volFill();
    volWrap.setVisibility(View.VISIBLE);
    h.removeCallbacks(hideVol); h.postDelayed(hideVol, 3000);
  }
  void applyVol(int p) {
    int max = amgr.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
    int sys = Math.min(p, max);
    boostDb = Math.max(0, p - max);
    amgr.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, sys, 0);
    Store.setBoostDb(this, cur, boostDb);      // remembered for this channel, and only for it
    applyBoost();
    volTv.setText(sys == 0 && boostDb == 0 ? "Mute" : (boostDb > 0 ? "+" + boostDb + "dB" : Math.round(sys * 100f / max) + "%"));
  }
  void muteToggle() {
    if (android.os.Build.VERSION.SDK_INT >= 23) amgr.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_TOGGLE_MUTE, 0);
    else amgr.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0);
    showVol();
  }
  int leAppliedDb = -1;
  void applyBoost() {
    if (boostDb == leAppliedDb && le != null) return;   // nothing changed since the last tick
    int sess = eng instanceof ExoEng ? ((ExoEng) eng).audioSession() : eng instanceof BuiltinEng ? ((BuiltinEng) eng).audioSession() : 0;
    try {
      if (boostDb <= 0 || sess == 0) { leAppliedDb = boostDb; if (le != null) { try { le.release(); } catch (Throwable t) { } le = null; leSession = 0; } }
      if (boostDb > 0 && sess != 0) {
        if (le == null || leSession != sess) { if (le != null) try { le.release(); } catch (Throwable t) { } le = new android.media.audiofx.LoudnessEnhancer(sess); leSession = sess; }
        le.setTargetGain(boostDb * 100); le.setEnabled(true); leAppliedDb = boostDb;
      }
    } catch (Throwable t) { if (!boostWarned) { boostWarned = true; U.toast(this, "Volume boost is not supported on this TV"); } boostDb = 0; }
  }
  void applyTrackMemory(ExoEng ex) {
    String sk = trackKey();
    if (sk == null) return;
    android.content.SharedPreferences sp = Store.sp(this);
    String a = sp.getString("atrk_" + sk, null), s = sp.getString("strk_" + sk, null);
    if (a == null && s == null) return;
    ex.prefLangs(a, s);
  }
  // Measure compact player buttons around their label rather than forcing a fixed height.
  // 9 dp a side, not 12: at his 640 dp surface the bar's six controls plus the clock were wider than the screen and
  // the last one, "List: Auto", ran off the right edge - which the render of the panel showed cut. The title column
  // beside them has the weight, so the room these give back goes to the title and the row fits exactly.
  // The transport row says which buttons belong to the picture and which belong to the settings. Prev, -60s, Play,
  // +60s and Next keep a tight gap inside the group; the speed, aspect, audio and subtitles buttons sit after a wider
  // one. Nothing moves between groups and nothing changes order - only the air between them does.
  void groupTransport(LinearLayout row2, int inDp, int betweenDp) {
    if (row2 == null) return;
    for (int i = 0; i < row2.getChildCount(); i++) {
      View c = row2.getChildAt(i);
      if (!(c.getLayoutParams() instanceof LinearLayout.LayoutParams)) continue;
      LinearLayout.LayoutParams l2 = (LinearLayout.LayoutParams) c.getLayoutParams();
      // 0 is the LIVE label, 1..5 are Prev, -60s, Play, +60s and Next, 6 onwards are the settings
      l2.rightMargin = U.dp(this, i >= 1 && i <= 5 ? inDp : (i == 6 ? betweenDp : 4));
      c.setLayoutParams(l2);
    }
  }
  Button thin(Button b) { b.setTextSize(13); b.setGravity(Gravity.CENTER); b.setPadding(U.dp(this, 9), U.dp(this, 4), U.dp(this, 9), U.dp(this, 4)); return b; }
  // Wrap the scaled text, keeping at least the original 88 x 48 dp hit area and 28 dp tall pill.
  void pill(Button b) {
    b.setTextSize(14);
    b.setTextColor(Color.WHITE);
    b.setGravity(Gravity.CENTER);
    b.setSingleLine(true);
    b.setEllipsize(null);
    b.setBackgroundDrawable(pillSurface(0x66000000));  // same fill with or without focus
    // Give the label room within the face; the drawing inset itself must not supply padding.
    b.setPadding(U.dp(this, 14), U.dp(this, 14), U.dp(this, 14), U.dp(this, 14));
    b.setMinimumWidth(U.dp(this, 88));
    b.setMinimumHeight(U.dp(this, 48));
    U.noGlow(b);
  }
  android.graphics.drawable.Drawable pillSurface(int fill) {
    // Same pill, plus a blue edge while it holds focus: the remote needs to see where it is, and a stroke drawn
    // inside the existing face changes no size and moves nothing.
    android.graphics.drawable.StateListDrawable st = new android.graphics.drawable.StateListDrawable();
    st.addState(new int[]{android.R.attr.state_focused}, pillFace(fill, true));
    st.addState(new int[]{}, pillFace(fill, false));
    return st;
  }
  android.graphics.drawable.Drawable pillFace(int fill, boolean focused) {
    android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable();
    if (focused) face.setStroke(U.dp(this, 2), U.accent(this));
    face.setColor(fill);
    face.setCornerRadius(U.dp(this, 14));
    // Inset only the pixels, without adding any text padding.
    int inset = U.dp(this, 10);
    return new android.graphics.drawable.InsetDrawable(face, 0, inset, 0, inset) {
      @Override public boolean getPadding(android.graphics.Rect out) {
        out.setEmpty();
        return false;
      }
    };
  }
  android.graphics.drawable.Drawable edgeFade(boolean atRight) {
    return new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
        atRight ? new int[] { 0x00000000, 0x59000000 } : new int[] { 0x59000000, 0x00000000 });
  }
  float bright = 100;
  void applyBright(float pct) {
    bright = pct;
    dimView.setAlpha((100f - pct) / 100f * 0.85f);
    try { WindowManager.LayoutParams lp = getWindow().getAttributes(); lp.screenBrightness = Math.max(0.05f, pct / 100f); getWindow().setAttributes(lp); } catch (Throwable t) { }
    Store.sp(this).edit().putFloat("bright", pct).apply();
    if (brightTv != null) brightTv.setText(Math.round(pct) + "%");
  }
  String trackKey() {
    if (cur == null) return null;
    if (cur.kind.equals("ep") && cur.sid.length() > 0) return cur.acct + "_" + cur.sid;
    return "k_" + Store.baseKey(cur);   // movies and live channels: remembered per title/channel
  }
  // switching always says why
  // One automatic move per open, in either direction, whatever engine he is on (remembered, Auto or pinned): if
  // that one fails, the other one is tried once. After that the player stops trying and says why, so a single
  // open can never go round twice. A slow start is not a failure: every caller only runs after its timeout.
  // Nothing changes player on its own any more: a switch buffers, restarts the stream and opens a second connection.
  // A failure says so and he picks the player himself from the Player menu.
  boolean autoSwitchTo(int code) { return false; }
  // the player that actually drew is the one remembered for this channel, whatever mode it was opened in, so a
  // later Auto open starts where it really worked. Auto is the only mode that reads the note back.
  void rememberEng() {
    if (cur == null) return;
    int code = U.engineCodes()[engIdx];
    if (code != 0 && code != 1) return;
    // What worked is remembered as the last-worked engine for this server, never as a per-type choice: a per-type value
    // has to mean he picked it, or an old automatic write outranks the content-type default for ever.
    Store.rememberServerEng(this, cur, urls, code);
  }
  void forgetEng() {
    if (cur == null) return;
    Store.forgetPlayEngine(this, cur);
  }
  void switchEngine(int code, String why) {
    // Kept as the one place a switch used to happen, now the place that refuses it: no engine change while a stream
    // is playing. He switches himself from the Player menu.
    autoSwitched = true;
    msg.setText(why + "\nUse the Player menu to switch player.");
    showUi();
  }
  // a slim bar that stays readable over any picture: white track with a thin dark outline, a white thumb with
  // the same outline, no panel behind it
  // What the app asked the box for, in words, so the panel can show it against the mode the box was in.
  String askedMode = "";
  /**
   * Take the mode decision away from AUTO: ask for the highest resolution the box offers, then, within that resolution,
   * the mode nearest the stream's own rate (an exact multiple of it first, as before). Never a mode below the one the
   * box is already in, and nothing at all when the box offers nothing above it - in that case the guard leaves the
   * display exactly as it is. Behind the same switch as the refresh match, so one tap returns the old behaviour, and
   * restoreDisplayMode() puts the box back on AUTO when the player closes.
   */
  void applyFps(float fps) {
    if (android.os.Build.VERSION.SDK_INT < 23 || fps < 20f || !U.fpsMatch(this)) return;
    try {
      Display d = getWindowManager().getDefaultDisplay();
      Display.Mode cm = d.getMode();
      int bestW = 0, bestH = 0;
      for (Display.Mode m : d.getSupportedModes()) {
        if (m.getPhysicalWidth() < cm.getPhysicalWidth() || m.getPhysicalHeight() < cm.getPhysicalHeight()) continue;
        if ((long) m.getPhysicalWidth() * m.getPhysicalHeight() > (long) bestW * bestH) { bestW = m.getPhysicalWidth(); bestH = m.getPhysicalHeight(); }
      }
      if (bestW == 0) return;                       // nothing at or above the current mode: leave the box alone
      Display.Mode pick = null;
      for (Display.Mode m : d.getSupportedModes()) {
        if (m.getPhysicalWidth() != bestW || m.getPhysicalHeight() != bestH) continue;
        if (pick == null || betterRate(m.getRefreshRate(), pick.getRefreshRate(), fps)) pick = m;
      }
      if (pick == null) return;
      askedMode = bestW + "x" + bestH + " @" + Math.round(pick.getRefreshRate()) + " Hz";
      if (pick.getModeId() != cm.getModeId()) {
        WindowManager.LayoutParams lp = getWindow().getAttributes(); lp.preferredDisplayModeId = pick.getModeId(); getWindow().setAttributes(lp);
      }
    } catch (Throwable t) { }
  }
  /** Which of two rates serves this stream better: an exact multiple of its rate first, then the closest, and among
   *  equal multiples the lower one, so 24 fps takes 24 Hz rather than 48. Pure, so the test and the screen agree. */
  static boolean betterRate(float r, float bestR, float fps) {
    boolean m = isMultiple(r, fps), bm = isMultiple(bestR, fps);
    if (m != bm) return m;
    if (m) return r < bestR;
    return Math.abs(r - fps) < Math.abs(bestR - fps);
  }
  static boolean isMultiple(float r, float fps) {
    if (fps <= 0) return false;
    float q = r / fps;
    return Math.round(q) >= 1 && Math.abs(q - Math.round(q)) < 0.02f;
  }
  // Put the screen back the way it was: a mode picked to match 24 fps must not stay on after the player closes,
  // or the whole system UI runs at 24 Hz.
  void restoreDisplayMode() {
    if (android.os.Build.VERSION.SDK_INT < 23) return;
    try {
      WindowManager.LayoutParams lp = getWindow().getAttributes();
      if (lp.preferredDisplayModeId != 0) { lp.preferredDisplayModeId = 0; getWindow().setAttributes(lp); }
    } catch (Throwable t) { }
  }
  void toggle() { if (eng == null) return; if (eng.playing()) { userPaused = true; eng.pause(); } else { userPaused = false; eng.resume(); } showUi(); }
  void saveNow() {
    if (cur != null) lastPlayed = cur;
    if (eng != null && cur != null && !live && !radio() && !completedCurrent && eng.pos() > 0) Store.setPos(this, Store.key(cur), eng.pos());
    // Auto: leaving before a full second has played must not lose what we just learned, so the next open of this
    // channel starts on the player that was actually drawing the picture. A frame on screen is the proof.
    if (eng != null && cur != null && (vOk || okTicks > 0 || eng.pos() > 1000)) { engRemembered = true; rememberEng(); }
  }

  String titleStr() {
    StringBuilder b = new StringBuilder((live ? (idx + 1) + ". " : "") + titleOf(cur));
    if (live) b.append("  \u25CF LIVE");
    // how long the stream took to answer and start: the same number the old bar carried at the end of its line
    if (firstFrameMs >= 0) b.append("  ").append(String.format(java.util.Locale.US, "%.1f s", firstFrameMs / 1000f));
    return b.toString();
  }
  // MENU in the player: one place for everything that used to be reachable only with the coloured keys
  // What he asked to see: how long this channel actually takes to start on each player, measured on his own box,
  // from the first frame each engine drew. The numbers are the ones the app already logs, kept per channel and engine.
  void showTiming() {
    StringBuilder b = new StringBuilder();
    if (cur == null) b.append("Nothing is open.");
    else {
      b.append(titleOf(cur)).append("\n");
      for (int code : new int[]{0, 1}) b.append(Store.timingLine(this, cur, code, U.engineNames()[U.enginePos(code)])).append("\n");
      b.append("\nThe player it opens on is the one that last worked here; otherwise a .ts channel opens on the built-in player and an .m3u8 on Media3.");
    }
    picker(new AlertDialog.Builder(this).setTitle("Start time on this box").setMessage(b.toString())
        .setPositiveButton("Close", null));
  }

  void actionMenu() {
    boolean fav = cur != null && Store.isFav(this, cur);
    final boolean ep = cur != null && cur.kind.equals("ep");
    final boolean speed = speedOffered(U.engineCodes()[engIdx], live, radio());
    final String[] acts = playerActions(fav, ep, U.autoNext(this, acct()), speed).toArray(new String[0]);
    picker(new AlertDialog.Builder(this).setTitle("Player actions").setItems(acts, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String act = w >= 0 && w < acts.length ? acts[w] : "";
        if (act.equals("Channels / episodes")) { if (srcList().size() > 1 || searching()) openSide(); else U.toast(PlayerActivity.this, "Only one item in this list"); }
        else if (act.equals("Audio track")) pickTrack(androidx.media3.common.C.TRACK_TYPE_AUDIO);
        else if (act.equals("Subtitles")) pickTrack(androidx.media3.common.C.TRACK_TYPE_TEXT);
        else if (act.equals("Aspect")) aspBtn.performClick();
        else if (act.equals("Speed")) pickSpeed();
        else if (act.equals("Player engine")) pickPlayer();
        else if (act.equals("Video decoder (this channel)")) pickChannelDecoder();
        else if (act.equals("Stream info")) streamInfo();
        else if (act.startsWith("Add to favorites") || act.startsWith("Remove from favorites")) { if (cur != null) { boolean on = Store.toggleFav(PlayerActivity.this, cur); U.toast(PlayerActivity.this, (on ? "Added to favorites: " : "Removed from favorites: ") + titleOf(cur)); } }
        else if (act.equals("Stop")) stopPlay();
        else if (act.equals("Mute")) muteToggle();
        else if (act.equals("Brightness")) { brightWrap.setVisibility(View.VISIBLE); brightFade.setVisibility(View.VISIBLE); take(brightBar); showUi(); }
        else if (act.equals("Start time on this box")) showTiming();
        else if (act.startsWith("Auto-play next episode")) { boolean on = !U.autoNext(PlayerActivity.this, acct()); U.setAutoNext(PlayerActivity.this, acct(), on); U.toast(PlayerActivity.this, on ? "The next episode will start on its own" : "The next episode waits for you"); }
      }
    }).setNegativeButton("Close", null));
  }
  // Stop: playback ends where it is, the position is kept, and Next or the list starts something else
  // His accounts are one-connection accounts: while a stream is running the app must not probe, and it must never
  // probe the server the stream is coming from. The lane is held with a reason, and the server is named.
  void holdLaneForPlayback() {
    String id = acct();
    Account a = id == null ? null : Store.byId(this, id);
    Servers.playingServer = a == null ? "" : U.s(a.name);
    // The host actually serving the picture, so the lane is blocked by address too and not only by group name: two
    // groups can share a host, and the stream must not compete for that panel's connections.
    String host = "";
    try { host = new java.net.URL(urls[cand].startsWith("http") ? urls[cand] : "http://" + urls[cand]).getHost(); } catch (Throwable ignored) { }
    Servers.playingHost = host == null ? "" : host;
    Servers.hold("playing");
  }

  void releaseLaneForPlayback() {
    Servers.release("playing");
    Servers.playingServer = "";
    Servers.playingHost = "";
  }

  void stopPlay() {
    if (cur == null) return;
    saveNow();
    h.removeCallbacks(reconnect); liveRetryPending = false; startGen++;
    releaseEng();
    releaseLaneForPlayback();
    msg.setText("Stopped. Press Next for the next one, or Back to leave.");
    showUi();
  }
  void streamInfo() {
    StringBuilder b = new StringBuilder();
    if (cur != null) b.append(live ? "Live" : cur.kind.equals("ep") ? "Episode" : "Movie").append(cur.ext.length() > 0 ? "  " + cur.ext.toUpperCase() : "");
    if (eng != null) {
      b.append("\n").append(eng.info());
      String d = eng.diag();
      if (d != null && d.length() > 0) b.append("\n").append(d);
    }
    if (probeNote != null && probeNote.length() > 0) b.append("\n").append(probeNote);
    if (engineWhy != null && engineWhy.length() > 0) b.append("\n").append(engineWhy);
    picker(new AlertDialog.Builder(this).setTitle(titleStr()).setMessage(b.toString()).setNegativeButton("Close", null));
  }
  void pickTrack(final int type) {
    if (!(eng instanceof ExoEng)) { U.toast(this, "Audio and subtitle choice works with Media3. Pick Media3 in the Player dropdown."); return; }
    final ExoEng ex = (ExoEng) eng;
    final boolean text = type == androidx.media3.common.C.TRACK_TYPE_TEXT;
    final java.util.List<ExoEng.Opt> l = ex.tracks(type);
    if (l.isEmpty()) { U.toast(this, text ? "No subtitles in this file" : "No audio tracks found yet"); return; }
    java.util.List<String> names = new java.util.ArrayList<>();
    if (text) names.add("Off");
    int sel = text ? 0 : -1;
    for (int i = 0; i < l.size(); i++) { names.add(l.get(i).label); if (l.get(i).sel && !(text && ex.textOff())) sel = i + (text ? 1 : 0); }
    h.removeCallbacks(hide);
    picker(new AlertDialog.Builder(this).setTitle(text ? "Subtitles" : "Audio")
      .setSingleChoiceItems(names.toArray(new String[0]), sel, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          d.dismiss();
          if (text && w == 0) ex.choose(type, null); else ex.choose(type, l.get(w - (text ? 1 : 0)));
          if (trackKey() != null) {
            String sk = trackKey();
            Store.sp(PlayerActivity.this).edit().putString((text ? "strk_" : "atrk_") + sk, (text && w == 0) ? "off" : l.get(w - (text ? 1 : 0)).lang).apply();
          }
          showUi();
        }
      }).setNegativeButton("Close", null));
  }

  // The decoder override for this one channel, one level below the Player menu: the rescue lever for a box whose
  // hardware decoder refuses a stream. Automatic is the default, Hardware only and Software only are the two answers
  // that get a channel playing when Automatic picks wrong.
  void pickChannelDecoder() {
    final String[] VD = {"Automatic", "Hardware only", "Software only"};
    final int curp = Store.vdecFor(this, cur);
    picker(new AlertDialog.Builder(this).setTitle("Video decoder (this channel)")
      .setSingleChoiceItems(VD, curp, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          d.dismiss();
          Store.setVdecFor(PlayerActivity.this, cur, w);
          U.toast(PlayerActivity.this, "Video decoder for this channel: " + VD[w]);
          if (eng instanceof ExoEng) { ExoEng.videoPref = w; long at = eng.pos(); releaseEng(); startEngine(at); }
          showUi();
        }
      }).setNegativeButton("Close", null));
  }

  // The list type: which stream form the live list opens in. Auto is the memory the app already keeps (what this
  // channel proved, then what this host proved); TS and M3U pin it for every channel.
  void pickForm() {
    h.removeCallbacks(hide);
    // Auto first, then every container we can name, so a panel that serves a form the two old rows did not cover is one
    // press away instead of being unreachable. A channel that only exists in one form is untouched by any of these.
    final String[] opts = new String[Store.FORMS.length + 1];
    opts[0] = "Auto (this channel, then this server)";
    for (int i = 0; i < Store.FORMS.length; i++) opts[i + 1] = Store.FORMS[i][0];
    int curp = Store.listForm(this) + 1;
    picker(new AlertDialog.Builder(this).setTitle("Live list type")
      .setSingleChoiceItems(opts, curp, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          d.dismiss();
          Store.setListForm(PlayerActivity.this, w - 1);
          if (formBtn != null) formBtn.setText("List: " + U.formCur(PlayerActivity.this) + " \u25BE");
          U.toast(PlayerActivity.this, "List type: " + opts[w] + ". Reopening the channel.");
          long at = eng != null && !live ? eng.pos() : 0;
          releaseEng(); startEngine(at); showUi();
        }
      }).setNegativeButton("Close", null));
  }

  // The buffer size as a list of its own: the four choices the settings row carries, the one in force marked, and the
  // same store key the settings row writes, so the two can never disagree. A change reopens the channel the way the old
  // menu row did, because the buffer is set when the engine is built.
  void pickBuffer() {
    h.removeCallbacks(hide);
    // One number per row, in seconds, Automatic first, and no scrolling: eleven rows at a fixed compact height fit one
    // screen even at 720p with overscan, which a stock list dialog does not promise. The memory cap stays in force: at
    // this stream's own rate the byte budget can only hold so many seconds, and a row that asks for more says what it
    // will really get rather than promising memory the box does not have.
    long rate = 0; int budget = 0;
    try { if (eng instanceof ExoEng) { ExoEng ex = (ExoEng) eng; rate = ex.rateBps(); budget = ex.lcMb; } } catch (Throwable ignored) { }
    final int[] SECS = {10, 20, 30, 40, 50, 60, 70, 80, 90, 100};
    long afford = (rate > 0 && budget > 0) ? budget * 1024L * 1024L * 8L * 1000L / rate : 0;
    int cur = Store.bufSec(this);
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    int padH = U.dp(this, 18);
    for (int i = -1; i < SECS.length; i++) {
      final int sec = i < 0 ? 0 : SECS[i];
      boolean on = sec == cur;
      String label = sec == 0 ? "Automatic" : sec + " s";
      if (sec > 0 && afford > 0 && afford / 1000 < sec) label += "  \u2014 holds " + (afford / 1000) + " s here";
      TextView row = new TextView(this);
      row.setText(on ? "\u2713  " + label : "     " + label);
      row.setTextSize(15);
      row.setTextColor(on ? Color.WHITE : 0xFFDDDDDD);
      row.setBackgroundColor(on ? 0x33FFFFFF : 0x00000000);
      row.setPadding(padH, 0, padH, 0);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setSingleLine(true);
      row.setLayoutParams(new LinearLayout.LayoutParams(-1, U.dp(this, 32)));
      row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        Store.setBufSec(PlayerActivity.this, sec);
        if (bufBtn != null) bufBtn.setText("Buffer");
        U.toast(PlayerActivity.this, (sec == 0 ? "Automatic buffer" : sec + " s buffer") + ". Reopening the channel.");
        long at = eng != null && !live ? eng.pos() : 0;
        releaseEng(); startEngine(at); showUi();
      } });
      col.addView(row);
    }
    picker(new AlertDialog.Builder(this).setTitle("Live buffer").setView(col).setNegativeButton("Close", null));
  }

  // What this list is called, for the sentences that say what a choice applies to.
  String sectionName() {
    if (live) return "Live";
    if (cur == null) return "this list";
    if ("quran".equals(cur.kind)) return "Quran";
    if ("ep".equals(cur.kind) || "series".equals(cur.kind)) return "Series";
    return "Movies";
  }

  void pickPlayer() {
    // A switch while a stream runs does the work itself: stop, swap the engine, carry on from the same position. It
    // used to refuse and tell him to stop first, which is a dead end when the thing he wants to test is another
    // engine on the file that is already playing.
    h.removeCallbacks(hide);
    final String[] names = U.engineNames();
    final int base = names.length + 1;
    final int extra = 2;      // four engines, then the two apply rows he asked for
    final String[] opts = new String[base + extra];
    // The list says what will actually run for what is playing, and why, instead of offering the engines as if
    // they all applied here: the auto row names the section and the engine that section starts on, and the built-in
    // row says what it costs on a film, which is the honest reason a film is not on it by default.
    opts[0] = "Auto \u2014 running " + U.engineNames()[engIdx];   // the running engine is named, so the tick and the info line agree
    for (int i = 0; i < names.length; i++) {
      int code = U.engineCodes()[i];
      opts[i + 1] = code == 0 && !live ? names[i] + " \u2014 no AC3/DTS audio in MKV" : names[i];
    }
    // The row he corrected: it applies to the SECTION he is in, not to everything. Inside Live it sets the player for
    // every live channel on every server and every account and leaves Films, Series and Quran exactly as they are; inside
    // Films it does the same for films only. It writes the section's own stamp and clears only that stamp, so no other
    // section, no per-server player and no measured rate is touched.
    final String kind = cur == null ? "live" : cur.kind;
    final String plural = live ? "live channels" : "quran".equals(kind) ? "Quran channels"
        : ("ep".equals(kind) || "series".equals(kind)) ? "series" : "films";
    final String singular = live ? "live channel" : "quran".equals(kind) ? "Quran channel"
        : ("ep".equals(kind) || "series".equals(kind)) ? "series" : "film";
    Item kindProbe = new Item(); kindProbe.kind = kind;   // the stamp is per kind, and the kind is known even with no item
    int sectionPick = Store.engineType(this, kindProbe);
    // One apply row, for the section he is in, worded with that section's own noun and the player it applies: "Apply
    // Media3 to all live channels", and inside Films "Apply Media3 to all films". There is no row that reaches across
    // sections - that would contradict the per-section choice he just made.
    // Both apply rows stay, worded as he photographed them, with the engine name following the current pick.
    String applying = names[Math.max(0, Math.min(names.length - 1, U.enginePos(U.engineCodes()[engIdx])))];
    opts[base] = "Apply " + applying + " to Live only";
    opts[base + 1] = "Apply " + applying + " to Live, Movies, Series";
    final String[] VD = {"Automatic", "Hardware only", "Software only"};
    int vd = Store.vdecFor(this, cur);
    // This menu is the four engines and nothing else. The live buffer is its own drop list in the top bar, the video
    // decoder is in the player's actions menu ("Video decoder (this channel)") and the all-channels default is in
    // Settings, so nothing is lost by keeping this list short.
    picker(new AlertDialog.Builder(this).setTitle("Player \u00B7 " + sectionName())
      // The tick says what is running now, never what was stored: Auto stays selected while Auto is the setting, and a
      // manual choice ticks only when that engine is the one actually playing.
      .setSingleChoiceItems(opts, autoMode ? 0 : U.enginePos(engIdx), new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          d.dismiss();
          if (w == base + 1) {
            // The second apply row, across the three sections. A second press takes it back, so the row undoes itself.
            String[] kinds = {"live", "movie", "series"};
            int code = U.engineCodes()[engIdx];
            boolean any = false;
            for (String k : kinds) { Item pr = new Item(); pr.kind = k; if (Store.engineType(PlayerActivity.this, pr) >= 0) any = true; }
            for (String k : kinds) {
              if (any) Store.clearEngineType(PlayerActivity.this, k);
              else Store.setEngineType(PlayerActivity.this, k, code);
            }
            U.toast(PlayerActivity.this, any
                ? "Live channels, films and series are back on Auto."
                : "Every live channel, film and series now starts on " + U.engineNames()[engIdx] + ". Press the same row to undo.");
            title.setText(U.s(titleStr()));
            showUi();
            return;
          }
          if (w == base) {
            // This section only, or the undo of it. It writes and clears the section's own stamp, so the other
            // sections' choices stay exactly as he left them. The rule that picks an engine is untouched: a
            // playlist-only channel still goes to ExoPlayer by that rule.
            Item probe = new Item(); probe.kind = kind;
            int now = Store.engineType(PlayerActivity.this, probe);
            if (now >= 0) {
              Store.clearEngineType(PlayerActivity.this, kind);
              U.toast(PlayerActivity.this, "All " + plural + " are back on Auto.");
            } else {
              Store.setEngineType(PlayerActivity.this, kind, U.engineCodes()[engIdx]);
              U.toast(PlayerActivity.this, "Every " + singular + " now starts on " + U.engineNames()[engIdx] + ". Press the same row to undo.");
            }
            title.setText(U.s(titleStr()));
            showUi();
            return;
          }
          if (w >= base) {
            int k = w - base;
            if (k == 0) {
              int nv = (Store.vdecFor(PlayerActivity.this, cur) + 1) % 3;
              Store.setVdecFor(PlayerActivity.this, cur, nv);
              U.toast(PlayerActivity.this, "Video decoder for this channel: " + VD[nv]);
              if (eng instanceof ExoEng) { ExoEng.videoPref = nv; long at = eng.pos(); releaseEng(); startEngine(at); }
              showUi();
              return;
            }
            // The last row of the group is "use this player for all". The handoff row ("Open in another player...")
            // is gone from this menu at his request, twice over: VLC and MX are reached through the External player
            // engine above, which is the option he actually uses.
            {
              int code = U.engineCodes()[engIdx];
              Store.setEngineType(PlayerActivity.this, cur == null ? "live" : cur.kind, code);
              U.toast(PlayerActivity.this, "Every " + (live ? "Live channel" : "movie and series") + " will start on " + U.engineNames()[engIdx]);
              showUi();
              return;
            }
          }
          if (w == 0) {
            autoMode = true; manualEng = false;
            Store.clearEngineType(PlayerActivity.this, cur == null ? "live" : cur.kind);
            title.setText(U.s(titleStr()));
            U.toast(PlayerActivity.this, "Auto for " + sectionName() + ": Media3. The built-in player is in the Player menu.");
            long at = eng != null && !live ? Math.max(0, eng.pos()) : 0;
            releaseEng(); cand = 0; probedUrl = ""; uaTry = 0;
            startEngine(at); showUi();
            return;
          }
          manualEng = true; autoMode = false;
          engIdx = w - 1;
          // The choice is remembered for this kind of content, and only for it. Nothing is playing here (the menu
          // refuses while a picture is up), so this stream starts on the player he just picked.
          Store.setEngineType(PlayerActivity.this, cur == null ? "live" : cur.kind, U.engineCodes()[engIdx]);
          title.setText(U.s(titleStr()));
          cand = 0; probedUrl = ""; uaTry = 0;
          startEngine(eng != null && !live ? eng.pos() : 0);
          showUi();
        }
      }).setNeutralButton(Store.serverEng(this, cur, urls) >= 0 ? "Forget this server's player" : "Close", new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          if (Store.serverEng(PlayerActivity.this, cur, urls) < 0) { d.dismiss(); return; }
          Store.forgetServerEng(PlayerActivity.this, cur, urls);
          U.toast(PlayerActivity.this, "Forgotten. The next play checks the server again and learns a new one.");
          showUi();
        }
      }).setNegativeButton("Close", null));
  }

  // The next episode's connection is warmed while this one plays: DNS, the TLS handshake and the server's own
  // auth are then already done when it starts. It does not open a second decoder, because two decoders on a
  // 32-bit box is the out-of-memory risk; this is where most of the gap on these boxes actually is.
  /**
   * Should this zap warm the next item? Only when the host has already carried two connections, only for the same host,
   * and never while the channel in front of it is still filling. Pure, so the rule and the test cannot drift.
   */
  static boolean prewarmAllowed(boolean hostProven, String host, String nextHost, boolean currentBuffering) {
    if (!hostProven) return false;
    if (host == null || host.length() == 0) return false;
    if (nextHost == null || !nextHost.equalsIgnoreCase(host)) return false;
    return !currentBuffering;
  }
  void warmNext() {
    if (finished) return;
    final int g = startGen;
    Item nx = null;
    try { if (idx + 1 < items.size()) nx = items.get(idx + 1); } catch (Throwable t) { return; }
    if (nx == null) return;
    // Live now warms too: the next channel in the list, on the same host, under the same guard. A film still warms the
    // next episode exactly as it did.
    final String[] u = Store.urls(this, nx);
    if (u == null || u.length == 0 || u[0] == null || u[0].trim().length() == 0) return;
    String wh = "";
    try { wh = new java.net.URL(u[0]).getHost(); } catch (Throwable t) { }
    // A preload is a second connection to the same host. On a panel that counts connections that can cost the stream in
    // front of it, so it only runs where this host has already proved it can serve two at once.
    String nextHost = wh;
    try { nextHost = new java.net.URL(u[0]).getHost(); } catch (Throwable t) { }
    boolean buffering = false;
    try { buffering = eng instanceof ExoEng && ((ExoEng) eng).bufferedNowMs() < 1500; } catch (Throwable ignored) { }
    if (!prewarmAllowed(Store.warmAllowed(this, wh), wh, nextHost, buffering)) {
      ReportLog.note("warm_skipped host=" + wh + " proven=" + Store.warmAllowed(this, wh) + " buffering=" + buffering);
      return;
    }
    final String hostKey = wh;
    final int rebufBefore = (eng instanceof ExoEng) ? ((ExoEng) eng).rebuffers : 0;
    final Item nextItem = nx;   // captured once, because the thread below cannot close over a reassigned local
    new Thread(new Runnable() { public void run() {
      if (g != startGen) return;
      java.net.HttpURLConnection c = null;
      try {
        c = (java.net.HttpURLConnection) new java.net.URL(u[0]).openConnection();
        c.setConnectTimeout(6000); c.setReadTimeout(6000);
        c.setRequestProperty("User-Agent", Api.UA);
        c.setRequestProperty("Range", "bytes=0-32767");
        ReportLog.response("warm-next", c);
        java.io.InputStream in = c.getInputStream();
        try { byte[] b = new byte[4096]; in.read(b); } catch (Exception ignored) { }
        finally { try { in.close(); } catch (Exception ignored) { } }
        // The prepared player: with the connection already proven for this host, the next channel is opened on a second
        // ExoPlayer and left prepared, so the tap finds a player that has already done the read, the container decision
        // and the decoder's first setup. Guarded by the box flag; a channel lost to it turns the feature off for good.
        if (live && Store.preparedOk(PlayerActivity.this) && !ExoEng.lowRamBox) prepareNext(nextItem);
        // The built-in player's prepared channel: the same idea, on the engine that actually runs live here. Only when the
        // box has room for a second decoder and the box flag still allows it.
        if (live && Store.preparedOk(PlayerActivity.this) && !ExoEng.lowRamBox
            && U.engineCodes()[Math.max(0, Math.min(U.engineCodes().length - 1, Store.engine(PlayerActivity.this, cur)))] == 0) {
          if (readyMp != null) { try { readyMp.release(); } catch (Throwable t) { } readyMp = null; }
          final String[] nu = Store.urls(PlayerActivity.this, nextItem);
          if (nu != null && nu.length > 0 && nu[0] != null) readyMp = ReadyMp.prepare(PlayerActivity.this, nu[0], hostKey);
        }
        // Proof, not assumption: if the stream in front of it is still playing without a rebuffer a few seconds later,
        // this host can carry two connections and the next preload is allowed. If it stalled, it is blocked again.
        h.postDelayed(new Runnable() { public void run() {
          try {
            if (finished || g != startGen) return;
            int now = (eng instanceof ExoEng) ? ((ExoEng) eng).rebuffers : 0;
            Store.setWarmAllowed(PlayerActivity.this, hostKey, now <= rebufBefore);
          } catch (Throwable ignored) { }
        } }, 8000);
      } catch (Throwable ignored) { }
      finally { if (c != null) try { c.disconnect(); } catch (Throwable ignored) { } }
    } }).start();
  }

  /**
   * Build the next channel on a second player and leave it prepared with no surface: nothing is drawn and nothing is
   * heard until the tap attaches the surface. Only one prepared player exists at a time, and it is dropped the moment it
   * is adopted or the box is marked unable.
   */
  void prepareNext(Item nx) {
    try {
      if (readyExo != null) dropReady();
      final String[] u = Store.urls(this, nx);
      if (u == null || u.length == 0 || u[0] == null || u[0].trim().length() == 0) return;
      String want = "L|" + U.bufStart(this, acct()) + "|" + ExoEng.amode + (ExoEng.safeMode ? "|s" : "") + "|" + ExoEng.ua + "|" + u[0];
      ExoEng.liveMode = true; ExoEng.liveCushionMs = Store.bufSec(this) * 1000; ExoEng.bufMode = U.bufStart(this, acct());
      ExoEng.videoPref = Store.vdecFor(this, cur); ExoEng.infiniteBuf = Store.bufInfinite(this); ExoEng.tunnelOn = false;
      final ExoEng ex = new ExoEng(this, loadChanBuf());
      ex.mimeHint = ExoEng.sniffMime(u[0], true);
      ex.play(u[0], 0, makeCb(ex));
      ex.pause();                       // prepared and buffering, not playing: no sound, no surface, no picture
      readyExo = ex; readyKey = want;
      ReportLog.note("prepared_next url=" + ReportLog.redact(u[0]));
    } catch (Throwable t) { dropReady(); }
  }
  /** The prepared player, if it is the channel he just pressed. Anything else is dropped and the zap is cold. */
  ExoEng takeReady(String url) {
    try {
      if (readyExo == null || url == null) return null;
      if (!readyKey.endsWith("|" + url)) { dropReady(); return null; }
      ExoEng ex = readyExo; readyExo = null; readyKey = "";
      return ex.healthy() ? ex : null;
    } catch (Throwable t) { dropReady(); return null; }
  }
  void updateSize() {
    if (eng != null) {
      int[] s = eng.videoSize();
      holder.set(aspect, s[0], s[1]);
    }
    updateBar();
  }
  static final String SEP = "   \u00B7   ";          // wide enough to read at 14 sp, dimmed by updateBar
  static final int SEP_COLOR = 0x66FFFFFF;   // the dot sits a step under the values it separates
  static final int BAR_INFO = 0xFFC8CCD4;    // the detail line: a step under white, well above the old dim grey
  static final String DASH = "\u2014";
  // The bar's parts, in order of value: resolution, video codec, audio codec with channels and rate, then the
  // category and the engine when there is room. A value the stream has not reported is a dash, never prose: the words
  // "not reported" belong to the diagnostics screen, not to the channel line.
  static String[] barParts(int vw, int vh, String[] facts, String cat, String engine) { return barParts(vw, vh, facts, cat, engine, ""); }
  // The decoder line is offered last, so it drops before anything the bar already had: a long codec name never pushes
  // the resolution or the engine off the end.
  static String[] barParts(int vw, int vh, String[] facts, String cat, String engine, String decoders) {
    String res = vw > 0 && vh > 0 ? vw + "x" + vh : DASH;
    String vc = facts != null && facts.length > 0 && facts[0] != null && facts[0].length() > 0 ? facts[0] : DASH;
    String ac = facts != null && facts.length > 1 && facts[1] != null && facts[1].length() > 0 ? facts[1] : DASH;
    // "mp4a-latm 2ch 48kHz" splits into the codec and its detail, so the detail is what drops, not the codec name
    String ad = "";
    int sp = ac.indexOf(' ');
    if (sp > 0) { ad = ac.substring(sp + 1); ac = ac.substring(0, sp); }
    // order of value, and the line drops from the end: engine name, then category, then the audio detail
    return new String[]{res, vc, ac, ad, cat == null ? "" : cat, engine == null ? "" : engine, decoders == null ? "" : decoders};
  }
  // The bar's one line, built to fit. Parts are offered in order of value - resolution, video codec, audio codec,
  // category - and the first one that does not fit stops the line there, so the category is what goes first and the
  // line never wraps or gets cut mid-value. A value the stream has not reported is a dash: nothing is guessed.
  void updateBar() {
    if (infoTv == null || top == null) return;
    // The LIVE badge and the response time live on the title line, and the response time only exists once a frame has
    // arrived, so the title is refreshed here rather than only when the stream is opened.
    if (title != null) { String t = U.s(titleStr()); if (!t.contentEquals(title.getText())) title.setText(t); }
    String[] f = eng == null ? null : eng.facts();
    int[] s = eng == null ? null : eng.videoSize();
    String vcodec = f == null || f.length < 1 ? "" : f[0];
    String acodec = f == null || f.length < 2 ? "" : f[1];
    String vdec = "", adec = "";
    try { if (eng instanceof ExoEng) { ExoEng ex = (ExoEng) eng; vdec = ex.videoDecoderLine(); adec = ex.audioDecoderLine(); } } catch (Throwable ignored) { }
    String res = s == null || s[0] <= 0 ? "" : s[0] + "x" + s[1];
    // Line 2 is the stream: resolution, engine, content type. Line 3 is the decoders: the video decoder with its
    // hardware or software tag, then the audio codec and its decoder. A fact the player has not reported is a dash, so
    // a slot is never silently missing.
    String[] p2 = {res, eng == null ? "" : U.engineNames()[engIdx], cur == null ? "" : catNameOf(cur)};
    String[] p3 = {vdec, acodec, adec};
    int w = top.getWidth();
    if (w <= 0) w = getResources().getDisplayMetrics().widthPixels - 2 * (U.ovSide(this) + U.dp(this, 16));
    int room = w - top.getPaddingLeft() - top.getPaddingRight();
    room -= clockTv == null ? 0 : Math.max(U.dp(this, 52), clockTv.getMeasuredWidth());
    drawLine(infoTv, p2, room, 1);
    drawLine(info2Tv, p3, room, 2);
  }
  void drawLine(TextView v, String[] parts, int room, int which) {
    if (v == null) return;
    android.graphics.Paint p = v.getPaint();
    int[] widths = new int[parts.length];
    for (int i = 0; i < parts.length; i++) widths[i] = parts[i] == null ? 0 : Math.round(p.measureText(parts[i]));
    if (room < widths[0]) room = widths[0];
    String line = fitParts(parts, widths, room, Math.round(p.measureText(SEP)), SEP);
    if (v.getMaxWidth() != room) v.setMaxWidth(room);
    String old = which == 1 ? barLine : barLine2;
    if (line.equals(old)) return;
    if (which == 1) barLine = line; else barLine2 = line;
    android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(line);
    int at = line.indexOf(SEP);
    while (at >= 0) {
      sb.setSpan(new android.text.style.ForegroundColorSpan(SEP_COLOR), at, at + SEP.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      at = line.indexOf(SEP, at + SEP.length());
    }
    v.setText(sb);
  }
  // One line that fits: the parts are offered in order of value and the first that does not fit stops the line.
  static String fitParts(String[] parts, int[] widths, int room, int sepW, String sep) {
    StringBuilder b = new StringBuilder();
    int used = 0;
    for (int i = 0; i < parts.length; i++) {
      String s = parts[i];
      if (s == null || s.length() == 0) continue;
      int add = widths[i] + (b.length() > 0 ? sepW : 0);
      if (used + add > room) break;
      if (b.length() > 0) b.append(sep);
      b.append(s);
      used += add;
    }
    return b.toString();
  }
  void updateClock() {
    if (clockTv == null) return;
    java.util.Calendar c = java.util.Calendar.getInstance();
    String hm = String.format("%02d:%02d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE));
    if (!hm.contentEquals(clockTv.getText())) clockTv.setText(hm);
  }

  // Speed is a picker like Player, Audio and Subtitles, not a cycle: six speeds and one press to land on the one
  // he wants, with the current one already marked, instead of counting clicks to get past 1x.
  // It is the platform list again. 1.1.154 turned it into a chip row anchored to the BOTTOM of the screen, which put
  // its row of speeds on top of the transport row - Live, Prev, Pause, Next, Fill, Audio, Subtitles - and neither
  // could be read. A dialog that draws its own row down there cannot share the strip with the transport row, so the
  // compact form is gone and this is the list it was before, like every other picker on this screen.
  // ONE ROW IN THE BOTTOM STRIP. Every picker on this screen is a dialog, and the strip at the bottom carries exactly
  // one row: the transport row. A dialog that anchors itself to the bottom draws a second row into the same strip -
  // that is what the speed chips did from 1.1.154 - and the two are unreadable on top of each other. So a picker takes
  // the strip off the screen while it is up and brings it back when it closes, in one place, for every dialog here.
  int pickersUp = 0;
  AlertDialog picker(AlertDialog.Builder b) {
    h.removeCallbacks(hide);                       // the overlay must not fade away under the dialog
    // One window: the panel steps aside for a menu, and a menu that is already up steps aside for this one.
    if (diagPanelOn) toggleDiagPanel();
    if (openPicker != null && openPicker.isShowing()) { try { openPicker.dismiss(); } catch (Throwable ignored) { } }
    pickersUp++;
    if (bottom != null) bottom.setVisibility(View.GONE);
    if (bottomScrim != null) bottomScrim.setVisibility(View.GONE);
    AlertDialog d = b.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) {
      if (pickersUp > 0) pickersUp--;
      if (pickersUp == 0) openPicker = null;       // nothing of ours is up any more
      if (pickersUp > 0) return;
      // The strip comes back only if the overlay itself was still up: if it had already faded, it stays faded.
      if (bottom != null && row != null && row.getVisibility() == View.VISIBLE) {
        bottom.setVisibility(View.VISIBLE);
        if (bottomScrim != null) bottomScrim.setVisibility(View.VISIBLE);
      }
      h.removeCallbacks(hide);
      h.postDelayed(hide, 5000);                   // the overlay fades on its usual timer instead of staying up for good
    } }).show();
    openPicker = d;
    return U.dlg(d);
  }
  void pickSpeed() {
    if (live) { U.toast(this, "Speed control is for movies and episodes"); return; }
    final String[] names = new String[SPEEDS.length];
    for (int i = 0; i < SPEEDS.length; i++) names[i] = SPEEDS[i] == 1f ? "Normal (1x)" : fmtSpeed(SPEEDS[i]);
    picker(new AlertDialog.Builder(this).setTitle("Speed")
      .setSingleChoiceItems(names, speedIdx, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          d.dismiss();
          if (w < 0 || w >= SPEEDS.length) return;
          speedIdx = w;
          rememberSpeed(PlayerActivity.this, w);
          applySpeed(true);
          showUi();
        }
      }).setNegativeButton("Close", null));
  }
  /**
   * What the star adds or removes: the channel, the film, or - for an episode - the SERIES it belongs to. An episode
   * is not something he browses to and it is not what Favourites should carry: the series is the thing he would want
   * back, and one starred episode would otherwise sit in Favourites in place of the series. An episode with no series
   * id has nothing above it, so it stands for itself.
   */
  static Item favTarget(Item it) {
    if (it == null) return null;
    if ("ep".equals(it.kind) && it.sid != null && it.sid.length() > 0) {
      Item s = new Item(); s.acct = it.acct; s.kind = "series"; s.id = it.sid; s.name = it.sname; s.img = it.img; return s;
    }
    return it;
  }
  /** The star as it is now: filled when the target is in Favourites, hollow when it is not. */
  void refreshFavStar() {
    if (favBtn == null) return;
    Item it = favTarget(cur);
    if (it == null) { favBtn.setVisibility(View.GONE); return; }
    boolean on = Store.isFav(this, it);
    favBtn.setText(on ? "\u2605" : "\u2606");
    favBtn.setContentDescription(on ? "In favourites. Press to remove" : "Add to favourites");
    favBtn.setVisibility(View.VISIBLE);
  }
  /** One press: add or remove, then the star says what happened at once. The store is the one the Favourites
   *  category reads, so nothing has to be pushed anywhere for the two to agree. */
  // The container retry, once per film. A film that will not prepare is retried on the other player with the type read
  // from its own bytes; if that fails too, one clear line says so instead of a spinner.
  boolean containerRetried;
  void retryAsDetected(final String why) {
    if (containerRetried || live || radio() || cur == null) return;
    if (!(eng instanceof BuiltinEng)) return;
    containerRetried = true;
    final String u = urls != null && cand >= 0 && cand < urls.length ? urls[cand] : (urls != null && urls.length > 0 ? urls[0] : "");
    if (u.length() == 0) return;
    say(SAY_REFUSAL, "The built-in player could not open this film (" + why + "). Trying Media3 with the type read from the file...");
    showUi();
    final long at = Math.max(0L, eng.pos());
    new Thread(new Runnable() { public void run() {
      final String mime = ExoEng.sniffMime(u, false);
      h.post(new Runnable() { public void run() {
        if (finished) return;
        mimeHint = mime == null ? "" : mime;
        engIdx = 1;                       // the player that can actually parse the bytes
        releaseEng();
        startEngine(at);
      } });
    } }, "container-retry").start();
  }
  void toggleFavourite() {
    Item it = favTarget(cur);
    if (it == null) return;
    boolean on = Store.toggleFav(this, it);
    U.toast(this, (on ? "Added to favourites: " : "Removed from favourites: ") + it.toString());
    refreshFavStar();
  }
  void applySpeed(boolean warn) {
    float s = live ? 1f : SPEEDS[speedIdx];
    // Speed is applied to the player that is already playing: no release, no reopen, no loss of position. The only
    // reason this ever reopened was tunneling, and tunneling is off now. If an engine ever cannot change speed, it
    // says so plainly below instead of restarting quietly.
    boolean ok = eng == null || eng.setSpeed(s);
    if (!ok) {
      speedIdx = 2;
      if (eng != null) eng.setSpeed(1f);
      if (warn) U.toast(this, android.os.Build.VERSION.SDK_INT < 23 && U.engineCodes()[engIdx] == 0
          ? "Speed needs Android 6+ on the Built-in player. Switch to Media3 in Settings."
          : "This player cannot change speed. Try Media3.");
    }
    speedBtn.setText(fmtSpeed(SPEEDS[speedIdx]));
  }
  static String fmtSpeed(float s) { return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "x"; }

  // one press shows everything (seek bar, bottom row, top bar, edge buttons, volume); the next press hides everything
  static final long GUARD_MS = 500;
  /** A press inside the guard window after the overlay hid is a press meant for the controls, not a zap. */
  static boolean inGuard(long hiddenAt, long now) { return hiddenAt > 0 && now - hiddenAt < GUARD_MS; }
  long uiHiddenAt = 0;
  // The overlay goes away and the moment is stamped: a stray up or down in the next half second is a press meant
  // for the controls that vanished, not a request to change channel.
  void hideOverlay() {
    h.removeCallbacks(hide); h.removeCallbacks(hideVol);
    hide.run(); bar.setVisibility(View.GONE); seekTv.setVisibility(View.GONE);
    uiHiddenAt = android.os.SystemClock.elapsedRealtime();
  }
  void toggleUi() {
    if (row.getVisibility() == View.VISIBLE) hideOverlay();
    else showUi();
  }
  // The player opens with the remote on the transport row, never on the header: the Episodes toggle is the first
  // focusable view on this screen, and a focused toggle read as a chosen one. Nothing above the picture may look
  // chosen just because the remote landed there.
  // A plain requestFocus fails while the window is in touch mode, which is where a mouse or an air pointer
  // leaves it. The remote then had nothing to move to and every key looked dead. requestFocusFromTouch takes
  // focus in either mode, so the player always has a control under the remote.
  // the Cancel under the server check: shown with it, focused so OK on the remote presses it, a plain click too
  void showCancel(boolean on) {
    try {
      if (cancelBtn == null) return;
      cancelBtn.setVisibility(on ? View.VISIBLE : View.GONE);
      if (on) take(cancelBtn);
    } catch (Throwable t) { }
  }
  void cancelCheck() {
    preCancel = true;
    Api.abortInFlight();        // close the request that is on the wire now, not after its timeout
    startGen++;                 // whatever the check thread reports is now stale and is dropped
    showCancel(false);
    try { finish(); } catch (Throwable t) { }
  }
  boolean take(View v) {
    if (v == null || !v.isShown()) return false;
    try { if (v.requestFocus()) return true; } catch (Throwable t) { }
    try { return v.requestFocusFromTouch(); } catch (Throwable t) { return false; }
  }
  // Focus must never be nowhere: if whatever had it is gone or hidden, land on the root, which is focusable.
  void focusSafe() {
    try {
      View f = getCurrentFocus();
      if (f != null && f != root && f.isShown() && f.getVisibility() == View.VISIBLE) return;
      if (root != null) root.requestFocusFromTouch();
    } catch (Throwable t) { }
  }
  void focusDefault() {
    try {
      View f = getCurrentFocus();
      if (f != null && f != root && f.isShown() && f.getVisibility() == View.VISIBLE) return;   // leave his place alone
      if (take(playBtn)) return;
      if (row != null && row.getVisibility() == View.VISIBLE && take(row)) return;
      if (root != null) root.requestFocusFromTouch();   // overlay hidden: a real resting place, never nowhere
    } catch (Throwable t) { }
  }
  void showUi() {
    top.setVisibility(View.VISIBLE);
    row.setVisibility(View.VISIBLE);
    bottom.setVisibility(View.VISIBLE);
    bottomScrim.setVisibility(View.VISIBLE);
    volFade.setVisibility(View.VISIBLE);
    brightFade.setVisibility(View.VISIBLE);
    bar.setVisibility(live || radio() ? View.GONE : View.VISIBLE);
    speedBtn.setVisibility(speedOffered(U.engineCodes()[engIdx], live, radio()) ? View.VISIBLE : View.GONE);
    skL.setVisibility(live || radio() ? View.GONE : View.VISIBLE);
    skR.setVisibility(live || radio() ? View.GONE : View.VISIBLE);
    bigPlay.setVisibility(View.VISIBLE);
    chColRef.setVisibility(live ? View.VISIBLE : View.GONE);
    back60f.setVisibility(live || radio() ? View.GONE : View.VISIBLE); fwd60f.setVisibility(live || radio() ? View.GONE : View.VISIBLE);
    // A station plays on its own: there is no next station in the list it was opened from and no track to choose,
    // so those three would be buttons that do nothing.
    if (prev != null) prev.setVisibility(radio() ? View.GONE : View.VISIBLE);
    if (next != null) next.setVisibility(radio() ? View.GONE : View.VISIBLE);
    if (audBtn != null) audBtn.setVisibility(radio() ? View.GONE : View.VISIBLE);
    if (subBtn != null) subBtn.setVisibility(radio() ? View.GONE : View.VISIBLE);
    brightWrap.setVisibility(View.VISIBLE);
    brightBar.setProgress(Math.round(bright));
    brightTv.setText(Math.round(bright) + "%");
    // the volume bar is part of the overlay: it comes up with it, filled from the system level, and goes with it
    // on the same 5 s timer. Before this it only appeared on a volume key, so a channel could start with no
    // volume reading anywhere on screen.
    h.removeCallbacks(hideVol);
    volFill();
    volWrap.setVisibility(amgr == null ? View.GONE : View.VISIBLE);
    // Focus last: a control inside a view that is still GONE cannot take it, which is how the remote ended up
    // with nothing to move to and no button to press.
    if (!keepFocus) focusDefault();
    h.removeCallbacks(hide);
    h.postDelayed(hide, 5000);
  }

  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    // INFO turns the measurement panel on and off while a channel plays, without leaving the picture
    // One INFO, one window: the key opens the same panel the on-screen button does. It used to open a second window,
    // a "Playback" dialog, so the panel and a dialog could both be up and closing one left the other behind.
    if (e.getKeyCode() == KeyEvent.KEYCODE_INFO) { if (e.getAction() == KeyEvent.ACTION_UP) toggleDiagPanel(); return true; }
    // Whatever goes wrong in a key handler, the press is swallowed and the player stays up: a key can never
    // close the player or leave it on a failed start.
    try { return dispatchKeyBody(e); } catch (Throwable t) {
      if (com.egymayor.tv.BuildConfig.DEBUG) android.util.Log.w("EgyMayorPlayer", "key failed: " + t);
      // A swallowed key looks exactly like a dead remote, so the failure says so on screen instead of hiding.
      try { if (msg != null) msg.setText("Key " + (e == null ? "?" : String.valueOf(e.getKeyCode())) + " failed: " + t); } catch (Throwable ignored) { }
      return true;
    }
  }
  /**
   * Any press that lands on the panel closes it. The panel and its OK are one window, and the way out cannot depend on
   * the order the window happens to draw things in: this runs before the window dispatches the touch, so a scrim, the
   * transport row, the player surface or a line left over from a recovery cannot swallow the press that closes it.
   */
  @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
    try {
      if (diagPanelOn && e != null && e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
        int[] r = panelRect();
        float x = e.getX(), y = e.getY();
        if (x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) { toggleDiagPanel(); return true; }
      }
    } catch (Throwable ignored) { }
    return super.dispatchTouchEvent(e);
  }

  boolean dispatchKeyBody(KeyEvent e) {
    // The phone's back key leaves the player, whatever else is on screen. Handled here as well as in onBackPressed,
    // because a key can be taken by the focused child or by the gesture path before it ever reaches that method, and
    // a press that does nothing is worse than one that leaves.
    if (e != null && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
      // A panel he cannot close takes the screen, so BACK closes it first and only leaves the player when nothing of
      // ours is up. This is the way out even if the OK button is ever unreachable again.
      if (e.getAction() == KeyEvent.ACTION_UP) {
        if (diagPanelOn) { toggleDiagPanel(); return true; }
        onBackPressed(); return true;
      }
      if (e.getAction() == KeyEvent.ACTION_DOWN) return true;
    }
    // While the panel is up, the remote's OK closes it wherever the focus happens to be: the panel never takes the
    // focus, so a press on OK was going to the player instead of to the button he could see.
    if (diagPanelOn && e != null && e.getAction() == KeyEvent.ACTION_UP
        && (e.getKeyCode() == KeyEvent.KEYCODE_ENTER || e.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER
            || e.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
      toggleDiagPanel(); return true;
    }
    if (dropStaleKey(e)) return true;   // the shared stale-input rule, applied before anything else here
    if (e.getAction() == KeyEvent.ACTION_UP) {
      int k = e.getKeyCode();
      if ((k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) && seekAccum != 0 && sideBox.getVisibility() != View.VISIBLE) {
        h.removeCallbacks(seekRun); h.postDelayed(seekRun, 700);
        return true;
      }
      return super.dispatchKeyEvent(e);
    }
    if (e.getAction() == KeyEvent.ACTION_DOWN) {
      int k = e.getKeyCode();
      if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) {
        if (fromPointer(e)) return super.dispatchKeyEvent(e);   // the mouse wheel, not a volume key
        int max = amgr.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
        int cv = amgr.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
        if (k == KeyEvent.KEYCODE_VOLUME_UP) {
          if (cv < max) amgr.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, 0);
          else if (boostDb < 10) { boostDb++; applyBoost(); }
        } else {
          if (boostDb > 0) { boostDb--; applyBoost(); }
          else amgr.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_LOWER, 0);
        }
        showVol(); return true;
      }
      if (k == KeyEvent.KEYCODE_MUTE) {
        if (fromPointer(e)) return super.dispatchKeyEvent(e);
        if (android.os.Build.VERSION.SDK_INT >= 23) amgr.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_TOGGLE_MUTE, 0);
        else amgr.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0);
        showVol(); return true;
      }
      if (k == KeyEvent.KEYCODE_LAST_CHANNEL) { goLast(); return true; }
      if (sideBox.getVisibility() != View.VISIBLE) {
        if (k == KeyEvent.KEYCODE_PROG_RED) { pickTrack(androidx.media3.common.C.TRACK_TYPE_AUDIO); return true; }
        if (k == KeyEvent.KEYCODE_PROG_GREEN) { pickTrack(androidx.media3.common.C.TRACK_TYPE_TEXT); return true; }
        if (k == KeyEvent.KEYCODE_PROG_YELLOW) { aspBtn.performClick(); return true; }
        if (k == KeyEvent.KEYCODE_PROG_BLUE) { openSide(); return true; }
      }
      if (sideBox != null && sideBox.getVisibility() == View.VISIBLE) return super.dispatchKeyEvent(e);
      if (volBarV.hasFocus()) {
        if (k == KeyEvent.KEYCODE_DPAD_UP) { volBarV.setProgress(volBarV.getProgress() + 1); applyVol(volBarV.getProgress()); h.removeCallbacks(hideVol); return true; }
        if (k == KeyEvent.KEYCODE_DPAD_DOWN) { volBarV.setProgress(volBarV.getProgress() - 1); applyVol(volBarV.getProgress()); h.removeCallbacks(hideVol); return true; }
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) return super.dispatchKeyEvent(e);
      }
      if (live && k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) {
        if (k == KeyEvent.KEYCODE_0 && numBuf.length() == 0) { goLast(); return true; }
        numBuf.append(k - KeyEvent.KEYCODE_0); if (numBuf.length() > 4) numBuf.setLength(0);
        msg.setText("Channel " + numBuf); h.removeCallbacks(numRun); h.postDelayed(numRun, 1500); return true;
      }
      boolean uiShown = bottom.getVisibility() == View.VISIBLE;
      if (k == KeyEvent.KEYCODE_MENU) { actionMenu(); return true; }
      if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE || k == KeyEvent.KEYCODE_SPACE) { toggle(); return true; }
      if (k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_CHANNEL_UP) { go(1); return true; }
      if (k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == KeyEvent.KEYCODE_CHANNEL_DOWN) { go(-1); return true; }
      if (k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) { skip(30000); showUi(); return true; }
      if (k == KeyEvent.KEYCODE_MEDIA_REWIND) { skip(-30000); showUi(); return true; }
      if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
        // Left and right walk the controls on every screen and never zap or seek. With the overlay hidden there is
        // nothing to walk, so the first press brings it up and the walk starts from there. A slider never keeps them:
        // the seek bar takes up and down, the volume and brightness bars already do.
        if (bottom.getVisibility() != View.VISIBLE) showUi();
        return super.dispatchKeyEvent(e);
      }
      if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
        if (e.getRepeatCount() == 0) {
          // OK on a real control presses it. Only an empty screen or a slider falls back to showing/hiding the
          // overlay, so the remote can reach every button again.
          View f = getCurrentFocus();
          if (f != null && f != root && f.isShown()) {
            if (f instanceof Slider) return true;
            if (f.isClickable() && f.performClick()) return true;
          }
          toggleUi();
        }
        return true;
      }
      if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
        // Live keeps its old function, as he asked: up and down zap, whether the overlay is up or hidden. The one
        // exception is a focused slider, the brightness bar, which is the only control here that up and down
        // belong to once it has the focus.
        if (live) {
          if (getCurrentFocus() instanceof Slider) return super.dispatchKeyEvent(e);
          // The overlay hides on its own while he may still be walking controls: a press that lands in the half
          // second after that is swallowed instead of changing channel under him.
          if (inGuard(uiHiddenAt, android.os.SystemClock.elapsedRealtime())) { showUi(); return true; }
          if (e.getRepeatCount() == 0) go(k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
          showUi(); return true;
        }
        // Movies, series and Quran: up and down seek. A short press is 10 s, then 30 and 60 as the press repeats,
        // the same escalation the left and right seek used to have, and the seek bar shows while it happens. A
        // focused slider keeps its own axis.
        if (getCurrentFocus() instanceof Slider) return super.dispatchKeyEvent(e);
        int rc = e.getRepeatCount();
        long step = rc < 3 ? 10000 : rc < 7 ? 30000 : 60000;
        int d = k == KeyEvent.KEYCODE_DPAD_UP ? 1 : -1;   // up is forward, down is back
        seekAccum += d * step;
        showSeek(); showUi(); h.removeCallbacks(seekRun); h.postDelayed(seekRun, 700); return true;
      }
    }
    return super.dispatchKeyEvent(e);
  }

  /**
   * Immersive sticky: both bars hidden, and they stay hidden through a swipe from the edge. Called on create, on every
   * window focus (a dialog closing, a return from the background, the bars coming back on their own) and on resume.
   */
  void immersive() {
    try {
      if (android.os.Build.VERSION.SDK_INT >= 30) {
        getWindow().setDecorFitsSystemWindows(false);
        android.view.WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
          c.hide(android.view.WindowInsets.Type.systemBars());
          c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
      } else {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
          | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
          | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
          | View.SYSTEM_UI_FLAG_FULLSCREEN
          | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
      }
    } catch (Throwable ignored) { }
  }

  @Override public void onWindowFocusChanged(boolean has) {
    super.onWindowFocusChanged(has);
    if (has) { immersive(); try { focusDefault(); } catch (Throwable t) { } }   // a dialog closed, the list came back: focus returns
  }

  @Override public boolean onTouchEvent(MotionEvent e) { if (e.getAction() == MotionEvent.ACTION_UP) { if (sideBox != null && sideBox.getVisibility() == View.VISIBLE) closeSide(); else toggleUi(); } return true; }

  // The wheel does nothing in the player for now. It is consumed here rather than left to the platform, so no
  // notch on this screen can reach a level or a setting by any route. A list on this screen (the side panel) still
  // scrolls one row per notch, because that goes through the shared rule in BaseActivity.
  // Seeking from the wheel is one line here when he decides he wants it: read ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
  // and call the same seek the arrow keys use, instead of returning true.
  @Override public boolean dispatchGenericMotionEvent(MotionEvent ev) {
    if (ev != null && ev.getActionMasked() == MotionEvent.ACTION_SCROLL) {
      View f = getCurrentFocus();
      if (f instanceof AbsListView) return super.dispatchGenericMotionEvent(ev);
      return true;
    }
    return super.dispatchGenericMotionEvent(ev);
  }

  // A wheel notch that his box reports as volume up/down comes from the mouse, not from the remote: only the
  // remote's own volume keys may change the level.
  static boolean fromPointer(KeyEvent e) {
    try { return e != null && (e.getSource() & android.view.InputDevice.SOURCE_MOUSE) != 0; } catch (Throwable t) { return false; }
  }

  /**
   * Let go of the engine this screen is playing. ONLY that engine: the player prepared for the NEXT channel belongs to
   * the channel he is going to, not to the one he is leaving, and this panel gives one connection per account - dropping
   * it here could take the incoming stream's connection with it. Leaving the screen is a different teardown and uses
   * releaseEngAndParked below.
   */
  void releaseEng() {
    h.removeCallbacks(watchdog);
    if (eng != null) { Eng o = eng; String n = U.engineNames()[engIdx]; int oc = U.engineCodes()[engIdx]; eng = null; o.release(); lease.released(n);
      lastReleaseAt = android.os.SystemClock.elapsedRealtime(); lastReleasedCode = oc; }
  }
  /** When the previous engine was released. A panel that allows one connection per account needs a moment between the
   *  old engine letting go and the new one asking, or the new one is refused with the account's own limit. */
  long lastReleaseAt;
  int lastReleasedCode = -1;
  // The gap is only owed when the PLAYER changes: a zap that keeps the same engine already waits its 400 ms and pays
  // nothing more, because one player's socket was closed by the same player that opens the next one.
  static final long HANDOVER_MS = 900;
  /** The wait a handover needs, in ms, when the previous engine let go a moment ago. Zero when nothing was open. */
  static long handoverWait(long sinceReleaseMs) {
    return sinceReleaseMs <= 0 || sinceReleaseMs >= HANDOVER_MS ? 0 : HANDOVER_MS - sinceReleaseMs;
  }
  /** Which engine this channel is known to play on, when the one that just failed is not it. */
  String engineAdvice() {
    try {
      if (cur == null || engIdx > 1) return "";
      int other = 1 - engIdx;
      int code = U.engineCodes()[other];
      boolean known = Store.firstFrame(this, cur, code) >= 0 || Store.playEngine(this, cur) == code;
      return known ? " This channel is known to play on " + U.engineNames()[other] + "." : "";
    } catch (Throwable t) { return ""; }
  }
  /** The teardown that also lets go of the player prepared for the next channel: only when he is leaving this screen. */
  void releaseEngAndParked() { releaseEng(); dropParked(); }
  /** Does this teardown drop the player prepared for the next channel? Only when the screen is being left. */
  static boolean teardownDropsParked(boolean leavingScreen) { return leavingScreen; }
  // Park a stopped engine for the next stream, or release it when it is not fit to be reused.
  static void parkExo(ExoEng e) {
    if (e == null) return;
    try { e.stop(); } catch (Throwable t) { }
    boolean ok = false;
    try { ok = e.healthy(); } catch (Throwable t) { }
    if (!ok || reusePlays >= REUSE_MAX) { try { e.release(); } catch (Throwable t) { } parkedExo = null; parkedKey = ""; reusePlays = 0; return; }
    if (parkedExo != null && parkedExo != e) { try { parkedExo.release(); } catch (Throwable t) { } }
    parkedExo = e; parkedKey = e.builtKey;
  }
  static void dropParked() {
    parkedDrops++;
    if (parkedExo != null) { try { parkedExo.release(); } catch (Throwable t) { } }
    parkedExo = null; parkedKey = ""; reusePlays = 0;
    dropReady();
  }
  /** How many times a teardown actually let go of the prepared player: the switch teardown must never raise this. */
  static int parkedDrops;
  static void dropReady() {
    if (readyExo != null) { try { readyExo.release(); } catch (Throwable t) { } }
    readyExo = null; readyKey = "";
    if (readyMp != null) { try { readyMp.release(); } catch (Throwable t) { } }
    readyMp = null;
  }
  /**
   * The kill switch: a live channel that dies or errors while a prepared player exists means this box cannot carry two
   * decoders. Prepared players are then off for this box for good - there is no path that turns them back on.
   */
  static void preparedKilled(android.content.Context c, String why) {
    if (!Store.preparedOk(c)) return;
    Store.setPreparedOk(c, false);
    dropReady();
    try { ReportLog.note("prepared_disabled box=this reason=" + why); } catch (Throwable ignored) { }
  }
  // Which form actually played, remembered per channel and per item, so the next open starts on it.
  // The form of an address: 1 HLS, 2 TS, 3 MP4, 4 MKV, 0 unknown.
  static int formOf(String u) {
    if (u == null) return 0;
    String s = u.toLowerCase(java.util.Locale.US);
    return s.contains(".m3u8") ? 1 : s.endsWith(".ts") ? 2 : s.endsWith(".mp4") ? 3 : s.endsWith(".mkv") ? 4 : 0;
  }
  // The first address carrying a different, known form from the one at `from`, or -1.
  static int otherForm(String[] us, int from) {
    if (us == null || from < 0 || from >= us.length) return -1;
    int f = formOf(us[from]);
    for (int i = 0; i < us.length; i++) if (i != from) { int g = formOf(us[i]); if (g != 0 && g != f) return i; }
    return -1;
  }
  // The form that just failed is remembered as the other one, so the next open starts where this attempt ended up. It is
  // the same memory a successful start writes, filled from the other side, so a channel that only plays one form is
  // right from the first attempt instead of after a switch to another player.
  void rememberFailedForm() {
    try {
      if (cur == null || urls == null || cand < 0 || cand >= urls.length) return;
      int f = formOf(urls[cand]);
      if (f == 0) return;
      int other = f == 1 ? 2 : 1;
      Store.sp(this).edit().putInt((live ? "lfmt_" : "vfmt_") + Store.baseKey(cur), other).apply();
    } catch (Throwable t) { }
  }
  void rememberFmt() {
    try {
      if (cur == null || urls == null || cand < 0 || cand >= urls.length) return;
      String u = urls[cand].toLowerCase(java.util.Locale.US);
      int f = u.contains(".m3u8") ? 1 : u.endsWith(".ts") ? 2 : u.endsWith(".mp4") ? 3 : u.endsWith(".mkv") ? 4 : 0;
      if (f == 0) return;
      String k = (live ? "lfmt_" : "vfmt_") + Store.baseKey(cur);
      if (Store.sp(this).getInt(k, 0) != f) Store.sp(this).edit().putInt(k, f).apply();
    } catch (Throwable t) { }
  }
  boolean wasStopped = false; long stopPos = 0;
  @Override protected void onStop() {
    super.onStop();
    boolean waiting = liveRetryPending;
    h.removeCallbacks(reconnect); liveRetryPending = false;
    if (waiting && !finished) { stopPos = 0; wasStopped = true; }
    if (eng != null && !finished) { stopPos = live ? 0 : eng.pos(); saveNow(); releaseEngAndParked(); wasStopped = true; }
  }
  @Override protected void onRestart() { super.onRestart(); if (wasStopped && !finished) { wasStopped = false; startEngine(stopPos); } }
  @Override protected void onPause() { super.onPause(); appPaused = true; saveNow(); if (eng != null) eng.pause(); h.removeCallbacks(ticker); }
  @Override protected void onResume() { super.onResume(); appPaused = false; immersive(); h.removeCallbacks(ticker); if (!finished) h.post(ticker); }
  /** The screen underneath gets its bars back: the player is the only screen that hides them. */
  void restoreSystemBars() {
    try {
      if (android.os.Build.VERSION.SDK_INT >= 30) {
        getWindow().setDecorFitsSystemWindows(true);
        android.view.WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) c.show(android.view.WindowInsets.Type.systemBars());
      } else {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
      }
    } catch (Throwable ignored) { }
  }

  @Override protected void onDestroy() { norm.release(); restoreSystemBars(); releaseLaneForPlayback(); closePlaybackInfo(); finished = true; restoreDisplayMode(); if (readyOnce && !steppedThis) U.bufClean(this, acct()); h.removeCallbacksAndMessages(null); saveNow(); releaseEngAndParked(); super.onDestroy(); }
}
// small white speaker icon drawn in code (no font/emoji dependency on old TV boxes)
class SpkV extends View {
  android.graphics.Paint p;
  SpkV(Context c) { super(c); p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); p.setColor(Color.WHITE); }
  // draws the same shape in dark with a wider stroke first, so the white icon has an outline over a bright picture
  void halo(android.graphics.Canvas cv, float s) {
    int save = p.getColor();
    p.setColor(0xCC000000);
    p.setStyle(android.graphics.Paint.Style.STROKE);
    p.setStrokeWidth(s * 0.16f);
    android.graphics.Path b = new android.graphics.Path();
    b.moveTo(0.06f * s, 0.38f * s); b.lineTo(0.30f * s, 0.38f * s); b.lineTo(0.58f * s, 0.12f * s);
    b.lineTo(0.58f * s, 0.88f * s); b.lineTo(0.30f * s, 0.62f * s); b.lineTo(0.06f * s, 0.62f * s); b.close();
    cv.drawPath(b, p);
    p.setColor(save);
    p.setStyle(android.graphics.Paint.Style.FILL);
  }
  @Override protected void onDraw(android.graphics.Canvas cv) {
    float s = Math.min(getWidth(), getHeight());
    halo(cv, s);
    android.graphics.Path b = new android.graphics.Path();
    b.moveTo(0.06f * s, 0.38f * s); b.lineTo(0.30f * s, 0.38f * s); b.lineTo(0.58f * s, 0.12f * s);
    b.lineTo(0.58f * s, 0.88f * s); b.lineTo(0.30f * s, 0.62f * s); b.lineTo(0.06f * s, 0.62f * s); b.close();
    cv.drawPath(b, p);
    p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(s * 0.07f);
    cv.drawArc(new android.graphics.RectF(0.50f * s, 0.28f * s, 0.95f * s, 0.72f * s), -55, 110, false, p);
    cv.drawArc(new android.graphics.RectF(0.62f * s, 0.14f * s, 1.18f * s, 0.86f * s), -55, 110, false, p);
    p.setStyle(android.graphics.Paint.Style.FILL);
  }
}

// A slider drawn from our own shapes: 2 px track, 7 px thumb, translucent. It exists because a platform SeekBar
// stretches its progress drawable to the full height of the view whatever the drawable's own size says, which on his
// box turned the seek line and both edge sliders into thick solid bars. The view keeps the size the SeekBar had, so
// every drag strip and click target is unchanged. Touch, mouse and the remote all move it.
class Slider extends View {
  static final int H = 0, V = 1;
  interface Listener { void onProgress(int p, boolean user); void onStart(); void onStop(); }
  int orient; int max = 100, prog = 0;
  // The seek bar is drawn horizontally but its value belongs to up and down, because left and right walk the
  // controls everywhere. A vertical slider (volume, brightness) already works that way.
  boolean axisUpDown = false;
  int band;   // when set, a horizontal slider draws its track in the bottom band of the view instead of its middle
  boolean drag; Listener l;
  android.graphics.Paint base, fill, knob, ring, focusP, focusDark;
  int tk, th, ringW;
  Slider(Context c, int o) {
    super(c);
    orient = o;
    setFocusable(true);
    U.pointerFocus(this);
    // clamped, so a high-density box cannot inflate the line the way the platform drawable did: the track stays
    // between 2 and 3 real pixels and the thumb between 7 and 10, whatever the screen density says
    tk = Math.min(3, Math.max(2, U.dp(c, 2)));
    th = Math.min(10, Math.max(7, U.dp(c, 7)));
    ringW = Math.max(1, U.dp(c, 1));
    base = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); base.setColor(0x38FFFFFF);
    fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); fill.setColor(0xB3FFFFFF);
    knob = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); knob.setColor(0xE6FFFFFF);
    ring = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    ring.setStyle(android.graphics.Paint.Style.STROKE); ring.setStrokeWidth(ringW); ring.setColor(0x66000000);
    focusP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    focusP.setColor(U.accent(c));
    focusDark = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    focusDark.setColor(0xCC000000);
  }
  void setListener(Listener x) { l = x; }
  void setBand(int px) { band = px; invalidate(); }
  int getMax() { return max; }
  void setMax(int m) { max = Math.max(1, m); if (prog > max) prog = max; invalidate(); }
  int getProgress() { return prog; }
  void setProgress(int p) { int q = Math.max(0, Math.min(max, p)); if (q != prog) { prog = q; invalidate(); } }
  @Override protected void onDraw(android.graphics.Canvas c) {
    // Focus belongs to the visible track and thumb, never the full-size touch target.
    float r = th / 2f, t = hasFocus() ? Math.max(tk + 1, U.dp(getContext(), 4)) : tk;
    if (orient == H) {
      float y = band > 0 ? getHeight() - band / 2f : getHeight() / 2f, x0 = r, x1 = getWidth() - r;
      if (x1 <= x0) return;
      c.drawRoundRect(x0, y - t / 2, x1, y + t / 2, t / 2, t / 2, base);
      float xp = x0 + (x1 - x0) * prog / (float) max;
      if (xp > x0 + 0.5f) c.drawRoundRect(x0, y - t / 2, xp, y + t / 2, t / 2, t / 2, fill);
      drawThumb(c, xp, y, r);
    } else {
      float x = getWidth() / 2f, y1 = getHeight() - r, y0 = r;
      if (y1 <= y0) return;
      c.drawRoundRect(x - t / 2, y0, x + t / 2, y1, t / 2, t / 2, base);
      float yp = y1 - (y1 - y0) * prog / (float) max;
      if (yp < y1 - 0.5f) c.drawRoundRect(x - t / 2, yp, x + t / 2, y1, t / 2, t / 2, fill);
      drawThumb(c, x, yp, r);
    }
  }
  void drawThumb(android.graphics.Canvas c, float x, float y, float r) {
    if (hasFocus()) {
      c.drawCircle(x, y, r, focusDark);
      c.drawCircle(x, y, r - Math.max(1, U.dp(getContext(), 1)), focusP);
    } else {
      c.drawCircle(x, y, r, knob);
      c.drawCircle(x, y, r - ringW / 2f, ring);
    }
  }
  @Override protected void onFocusChanged(boolean focused, int direction, android.graphics.Rect oldRect) {
    super.onFocusChanged(focused, direction, oldRect);
    invalidate();
  }
  void fromPos(float x, float y) {
    float r = th / 2f;
    int p;
    if (orient == H) { float x0 = r, x1 = getWidth() - r; p = x1 > x0 ? Math.round((x - x0) / (x1 - x0) * max) : 0; }
    else { float y1 = getHeight() - r, y0 = r; p = y1 > y0 ? Math.round((y1 - y) / (y1 - y0) * max) : 0; }
    setProgress(p);
    if (l != null) l.onProgress(prog, true);
  }
  @Override public boolean onTouchEvent(android.view.MotionEvent e) {
    int a = e.getActionMasked();
    if (a == android.view.MotionEvent.ACTION_DOWN) { drag = true; if (l != null) l.onStart(); fromPos(e.getX(), e.getY()); return true; }
    if (a == android.view.MotionEvent.ACTION_MOVE) { if (drag) fromPos(e.getX(), e.getY()); return true; }
    if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
      if (drag) { drag = false; if (l != null) l.onStop(); }
      return true;
    }
    return super.onTouchEvent(e);
  }
  // One key press moves the slider by its own step: 1 for the volume and brightness bars (out of 100), and 10 s
  // for the seek bar, whose range is the whole film in milliseconds. That range is why a step of 1 did nothing on
  // the seek bar and the remote could not scrub it at all.
  int step = 1;
  void setStep(int v) { step = Math.max(1, v); }
  boolean stopPosted;
  Runnable stopRun = new Runnable() { public void run() { stopPosted = false; if (l != null) l.onStop(); } };
  @Override public boolean onKeyDown(int k, android.view.KeyEvent e) {
    int d = 0;
    boolean upDown = orient == V || axisUpDown;
    if (!upDown) { if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT) d = -1; else if (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) d = 1; }
    else { if (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN) d = -1; else if (k == android.view.KeyEvent.KEYCODE_DPAD_UP) d = 1; }
    if (d != 0) {
      int np = Math.max(0, Math.min(max, prog + d * step));
      if (np != prog) {
        if (!stopPosted) { stopPosted = true; if (l != null) l.onStart(); }
        setProgress(np);
        if (l != null) l.onProgress(np, true);
        removeCallbacks(stopRun); postDelayed(stopRun, 800);
      }
      return true;
    }
    return super.onKeyDown(k, e);
  }
}

// code-drawn icon (no font/emoji dependency on old TV boxes). Clickable icons are see-through: no disc, half-transparent white with a thin dark outline.
class IconV extends View {
  static final int PLAY = 0, PAUSE = 1, UP = 2, DOWN = 3, SUN = 4;
  int kind; boolean ghost;
  android.graphics.Paint pt;
  IconV(Context c, int k) { this(c, k, true); }
  IconV(Context c, int k, boolean clickable) { super(c); kind = k; ghost = clickable; pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); setClickable(clickable); if (clickable) { setFocusable(true); setBackgroundDrawable(null); U.pointerFocus(this); } }   // no focus box: the glyph itself shows focus
  void setKind(int k) { if (k != kind) { kind = k; invalidate(); } }
  void setGhost(boolean g) { if (ghost != g) { ghost = g; invalidate(); } }
  float scale = 1f;
  void setScale(float s) { scale = s; invalidate(); }   // glyph smaller, click target unchanged
  void shape(android.graphics.Canvas cv, int color, float grow) {
    float w = getWidth(), h = getHeight(), s = Math.min(w, h), cx = w / 2, cy = h / 2;
    pt.setColor(color); pt.setStrokeCap(android.graphics.Paint.Cap.ROUND); pt.setStrokeJoin(android.graphics.Paint.Join.ROUND);
    android.graphics.Path p = new android.graphics.Path();
    if (kind == PLAY || kind == PAUSE) {
      pt.setStyle(android.graphics.Paint.Style.FILL_AND_STROKE); pt.setStrokeWidth(grow);
      if (kind == PLAY) { p.moveTo(cx - s * 0.18f, cy - s * 0.30f); p.lineTo(cx + s * 0.32f, cy); p.lineTo(cx - s * 0.18f, cy + s * 0.30f); p.close(); cv.drawPath(p, pt); }
      else { cv.drawRect(cx - s * 0.24f, cy - s * 0.28f, cx - s * 0.07f, cy + s * 0.28f, pt); cv.drawRect(cx + s * 0.07f, cy - s * 0.28f, cx + s * 0.24f, cy + s * 0.28f, pt); }
    } else if (kind == UP || kind == DOWN) {
      pt.setStyle(android.graphics.Paint.Style.STROKE); pt.setStrokeWidth(s * 0.10f + grow);
      float d = kind == UP ? 1 : -1;
      p.moveTo(cx - s * 0.26f, cy + d * s * 0.12f); p.lineTo(cx, cy - d * s * 0.14f); p.lineTo(cx + s * 0.26f, cy + d * s * 0.12f); cv.drawPath(p, pt);
    } else {
      pt.setStyle(android.graphics.Paint.Style.FILL); cv.drawCircle(cx, cy, s * 0.17f, pt);
      pt.setStyle(android.graphics.Paint.Style.STROKE); pt.setStrokeWidth(s * 0.07f);
      for (int i = 0; i < 8; i++) { double a = i * Math.PI / 4; cv.drawLine(cx + (float) Math.cos(a) * s * 0.28f, cy + (float) Math.sin(a) * s * 0.28f, cx + (float) Math.cos(a) * s * 0.42f, cy + (float) Math.sin(a) * s * 0.42f, pt); }
    }
  }
  @Override protected void onDraw(android.graphics.Canvas cv) {
    float sc = scale;
    if (sc != 1f) { cv.save(); cv.translate(getWidth() * (1 - sc) / 2f, getHeight() * (1 - sc) / 2f); cv.scale(sc, sc); }
    // Focus is brightness and nothing else: no circle and no box are drawn around the glyph. The focused control is
    // full white, the others sit at 55 percent, and the dark outline behind the white is unchanged, so the glyph
    // still reads over a bright picture.
    boolean f = isFocused();
    if (ghost) { shape(cv, 0x99000000, Math.min(getWidth(), getHeight()) * 0.07f); shape(cv, f ? 0xFFFFFFFF : 0x8CFFFFFF, 0); }
    else shape(cv, Color.WHITE, 0);
    if (sc != 1f) cv.restore();
  }
}
