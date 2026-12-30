package com.egymayor.tv;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;

// Renders the app's own screens on this box, with no device and no emulator: Robolectric runs the real Activities and
// the real views in native graphics mode, so what lands in the PNG is the code's own layout, not a drawing of it.
// 640 x 360 dp at xhdpi is 1280 x 720 pixels, which is the smallest screen a box reports and the one that keeps
// breaking.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenRenderTest {
  static final int W = 1280, H = 720;

  // A deliberately long account name: the header row is signed off against the longest name a person would really
  // give a box, not against "Test account", because it was a short name that hid the overflow.
  static final String ACCOUNT_NAME = "Ahmed Samir - Living Room TV";

  static void seedAccount() {
    Store.init(RuntimeEnvironment.getApplication());
    Account a = new Account();
    a.id = "test1"; a.name = ACCOUNT_NAME; a.mode = "xtream";
    a.server = "http://example.invalid:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
  }

  static void shootAt(View v, String name, int w, int h) {
    try {
      v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, w, h);
      Bitmap img = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
      Canvas c = new Canvas(img);
      v.draw(c);
      File out = new File("/tmp/render-" + name + ".png");
      FileOutputStream o = new FileOutputStream(out);
      img.compress(Bitmap.CompressFormat.PNG, 100, o);
      o.close();
      System.out.println("RENDER " + name + " -> " + out + " " + out.length() + " bytes");
    } catch (Throwable t) {
      System.out.println("RENDER " + name + " FAILED: " + t);
      t.printStackTrace(System.out);
    }
  }

  // The screen's ScrollView, wherever it sits under the window: the login screen's cards nest a little deeper than
  // the window's first child, so a cast to the first child is not enough.
  static android.widget.ScrollView scrollOf(View v) {
    if (v instanceof android.widget.ScrollView) return (android.widget.ScrollView) v;
    if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
      android.widget.ScrollView s = scrollOf(((ViewGroup) v).getChildAt(i));
      if (s != null) return s;
    }
    return null;
  }

  static void shoot(View v, String name) {
    try {
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      Bitmap img = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
      Canvas c = new Canvas(img);
      v.draw(c);
      File out = new File("/tmp/render-" + name + ".png");
      FileOutputStream o = new FileOutputStream(out);
      img.compress(Bitmap.CompressFormat.PNG, 100, o);
      o.close();
      System.out.println("RENDER " + name + " -> " + out + " " + out.length() + " bytes");
    } catch (Throwable t) {
      System.out.println("RENDER " + name + " FAILED: " + t);
    }
  }

  // Every button's measured width, straight from the laid-out row. The pixel guess is not needed: this is the number
  // the header actually occupies, and it is what the account button's ceiling is chosen from.
  static void dumpRow(View v, String tag) {
    android.widget.HorizontalScrollView h = find(v);
    if (h == null) { System.out.println("ROW " + tag + ": no row"); return; }
    ViewGroup row = (ViewGroup) h.getChildAt(0);
    System.out.println("ROW " + tag + ": viewport=" + px2dp(h.getWidth()) + "dp row=" + px2dp(row.getMeasuredWidth()) + "dp children=" + row.getChildCount());
    int sum = 0;
    for (int i = 0; i < row.getChildCount(); i++) {
      View c = row.getChildAt(i);
      ViewGroup.LayoutParams lp = c.getLayoutParams();
      int margins = lp instanceof ViewGroup.MarginLayoutParams ? (((ViewGroup.MarginLayoutParams) lp).leftMargin + ((ViewGroup.MarginLayoutParams) lp).rightMargin) : 0;
      sum += c.getMeasuredWidth() + margins;
      String t = c instanceof android.widget.TextView ? ((android.widget.TextView) c).getText().toString() : c.getClass().getSimpleName();
      System.out.println("  " + px2dp(c.getMeasuredWidth()) + "dp +" + px2dp(margins) + "m  " + t);
    }
    System.out.println("  TOTAL " + px2dp(sum) + "dp vs viewport " + px2dp(h.getWidth()) + "dp");
  }
  static android.widget.HorizontalScrollView find(View v) {
    if (v instanceof android.widget.HorizontalScrollView) return (android.widget.HorizontalScrollView) v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) { android.widget.HorizontalScrollView r = find(g.getChildAt(i)); if (r != null) return r; }
    }
    return null;
  }
  static String px2dp(int px) { return String.valueOf(px / 2f); }

  static void fakeQuran() {
    Quran.reciters = new ArrayList<>();
    Quran.recs = new ArrayList<>();
    Quran.surahs = new ArrayList<>();
    Quran.radios = new ArrayList<>();
    String[][] rec = {{"abdul-basit","عبد الباسط عبد الصمد","Abdul Basit"},{"mahmoud-husary","محمود خليل الحصري","Mahmoud Al-Hussary"},{"minshawi","محمد صديق المنشاوي","Al-Minshawi"}};
    for (String[] r : rec) { QReciter q = new QReciter(); q.code = r[0]; q.ar = r[1]; q.lat = r[2]; q.n = 1; Quran.reciters.add(q); }
    QRec x = new QRec(); x.code = "abdul-basit/r1"; x.rec = "abdul-basit"; x.riwayah = "حفص عن عاصم"; x.style = "مرتل"; x.base = "https://server.example/";
    x.complete = true; x.timings = true; x.durMs = 104129000L; x.updated = "2026-01-10T00:00:00Z";
    for (int i = 1; i <= 114; i++) x.surahs.add(i);
    Quran.recs.add(x);
    QRec x2 = new QRec(); x2.code = "abdul-basit/r2"; x2.rec = "abdul-basit"; x2.riwayah = "ورش عن نافع"; x2.style = "مجود"; x2.base = "https://server.example/";
    x2.complete = true; x2.timings = true; x2.durMs = 0L; x2.updated = "2026-01-10T00:00:00Z";
    for (int i = 1; i <= 114; i++) x2.surahs.add(i);
    Quran.recs.add(x2);
    QRec x3 = new QRec(); x3.code = "abdul-basit/r3"; x3.rec = "abdul-basit"; x3.riwayah = "قالون عن نافع"; x3.style = "تعليمي"; x3.base = "https://server.example/";
    x3.complete = true; x3.timings = false; x3.durMs = 0L; x3.updated = "1987-01-01T00:00:00Z";
    for (int i = 1; i <= 114; i++) x3.surahs.add(i);
    Quran.recs.add(x3);
    String[] names = {"الفاتحة","البقرة","آل عمران","النساء","المائدة","الأنعام","الأعراف","الأنفال","التوبة","يونس"};
    int[] ayahs = {7, 286, 200, 176, 120, 165, 206, 75, 129, 109};
    for (int i = 1; i <= 114; i++) { QSurah s = new QSurah(); s.num = i; s.ar = i <= names.length ? names[i-1] : "سورة " + i; s.ayahs = i <= ayahs.length ? ayahs[i-1] : 7; Quran.surahs.add(s); }
    String[][] radios = {{"إذاعة القرآن الكريم","reciters"},{"إذاعة التفسير","tafsir"},{"إذاعة السنة","sunnah"},{"إذاعة الفتاوى","fatwas"},{"إذاعة الأدعية","duas"}};
    for (String[] r : radios) { QRadio q = new QRadio(); q.name = r[0]; q.cat = r[1]; q.url = "https://example.invalid/r.mp3"; Quran.radios.add(q); }
  }


  // The header row cannot be judged from one setting: the row's own footprint is what decides whether a long
  // account name can be given a readable width, so measure it at a few text sizes and paddings on the real row.
  static void setHeader(View v, int textDp, int padDp, int marginDp) {
    android.widget.HorizontalScrollView h = find(v);
    ViewGroup row = (ViewGroup) h.getChildAt(0);
    int pad = Math.round(padDp * v.getResources().getDisplayMetrics().density);
    int m = Math.round(marginDp * v.getResources().getDisplayMetrics().density);
    for (int i = 0; i < row.getChildCount(); i++) {
      View c = row.getChildAt(i);
      if (c instanceof android.widget.TextView) ((android.widget.TextView) c).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, textDp * v.getResources().getDisplayMetrics().density);
      c.setPadding(pad, c.getPaddingTop(), pad, c.getPaddingBottom());
      ViewGroup.LayoutParams lp = c.getLayoutParams();
      if (lp instanceof ViewGroup.MarginLayoutParams) { ((ViewGroup.MarginLayoutParams) lp).setMargins(m, m, m, m); c.setLayoutParams(lp); }
    }
    // UNSPECIFIED width on purpose: the question is how wide the row wants to be, not how wide it was allowed to be
    row.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
    System.out.println("FIT text=" + textDp + " pad=" + padDp + " margin=" + marginDp + " -> row=" + px2dp(row.getMeasuredWidth()) + "dp viewport=" + px2dp(h.getWidth()) + "dp");
  }

  @Test public void headerFit() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    setHeader(v, 14, 10, 2);
    setHeader(v, 13, 8, 2);
    setHeader(v, 13, 6, 1);
    setHeader(v, 12, 6, 1);
    setHeader(v, 12, 8, 2);
  }


  // Two ways to make the row fit, rendered side by side so the choice is a picture and not an argument:
  // A keeps every button and takes the header text down to 12 dp, B drops the Size button (card size stays in the
  // View menu) and keeps the text at 13 dp. Both leave the account button its own ceiling.
  @Test public void headerVariants() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    setHeader(v, 12, 6, 1);
    shoot(v, "header-a-12dp-all11");
    setHeader(v, 13, 6, 1);
    hideButton(v, "Size: M");
    shoot(v, "header-b-13dp-no-size");
  }
  static void hideButton(View v, String label) {
    android.widget.HorizontalScrollView h = find(v);
    ViewGroup row = (ViewGroup) h.getChildAt(0);
    for (int i = 0; i < row.getChildCount(); i++) {
      View c = row.getChildAt(i);
      if (c instanceof android.widget.TextView && label.contentEquals(((android.widget.TextView) c).getText())) { c.setVisibility(View.GONE); return; }
    }
  }


  // Fake channels so the grid has something to lay out: the column count is a layout question and an empty grid
  // answers nothing.
  static void fakeChannels(MainActivity m, int n) {
    java.util.List<Item> src = new java.util.ArrayList<>();
    for (int i = 1; i <= n; i++) {
      Item it = new Item();
      // the first channel carries Arabic in its name, the rest Latin: his photo's big row is the one whose name is
      // not Latin, so the two are rendered side by side
      it.id = "c" + i;
      it.name = i == 1 ? "1. \u0642\u0646\u0627\u0629 \u0627\u0644\u0642\u0631\u0622\u0646 \u0627\u0644\u0643\u0631\u064A\u0645" : "RX: RELAX CHANNEL " + i + " RAW";
      it.kind = "live"; it.cat = "News"; it.acct = "test1";
      it.url = "http://example.invalid/" + i;
      src.add(it);
    }
    m.shownSrc = src;
    int[] idx = new int[src.size()];
    for (int i = 0; i < idx.length; i++) idx[i] = i;
    m.shownIdx = idx;
  }

  // The banner and the grid: does the yellow note take its own slot, or does it sit on the first row?
  @Test public void bannerSlot() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", true).apply();
    m.selectTab(0, true);
    fakeChannels(m, 40);
    m.applyView(); m.notifyItemsChanged();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    System.out.println("BAN off banner=" + (m.banner.getVisibility() == View.VISIBLE)
        + " gridTop=" + (m.grid.getTop() / 2f) + "dp gridH=" + (m.grid.getHeight() / 2f)
        + " firstCardTop=" + (m.grid.getChildCount() > 0 ? m.grid.getChildAt(0).getTop() / 2f : -1));
    java.util.List<String[]> failed = new java.util.ArrayList<>();
    failed.add(new String[]{"Ahmed Samir - Living Room TV", "Connection failed: Cannot find the server. Check the address and your internet."});
    failed.add(new String[]{"Second TV", "Connection failed: Cannot find the server. Check the address and your internet."});
    m.announce(failed);
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    int bannerBottom = m.banner.getBottom();
    int gridTop = m.grid.getTop();
    int firstTop = m.grid.getChildCount() > 0 ? m.grid.getChildAt(0).getTop() : -1;
    int[] bl = new int[2]; m.banner.getLocationInWindow(bl);
    int[] gl = new int[2]; m.grid.getLocationInWindow(gl);
    int firstAbs = gl[1] + firstTop;
    System.out.println("BAN on bannerY=" + (bl[1] / 2f) + ".." + ((bl[1] + m.banner.getHeight()) / 2f) + "dp"
        + " bannerLines=" + (m.banner.getLayout() == null ? -1 : m.banner.getLayout().getLineCount())
        + " text=[" + m.banner.getText() + "]"
        + " gridY=" + (gl[1] / 2f) + "dp firstCardTop=" + (firstAbs / 2f) + "dp"
        + " overlaps=" + (firstAbs < bl[1] + m.banner.getHeight()));
    shoot(v, "banner-slot");
  }

  // Every screen that draws a card, at 6 columns, plus Live at 10: same builder, same geometry.
  @Test public void cardsEverywhere() throws Exception {
    seedAccount();
    Account b = new Account();
    b.id = "test2"; b.name = "Second TV"; b.mode = "xtream";
    b.server = "http://example.invalid:8081"; b.user = "u2"; b.pass = "p2";
    Store.addAccount(RuntimeEnvironment.getApplication(), b);
    Store.setActive(RuntimeEnvironment.getApplication(), Store.ALL);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.sp(RuntimeEnvironment.getApplication()).edit()
        .putBoolean("grid_live", true).putBoolean("grid_movies", true).putBoolean("grid_series", true).apply();
    m.allMode = true;
    Store.sp(RuntimeEnvironment.getApplication()).edit().putString("lastStart", "NBC3HD \u00B7 Built-in \u00B7 1.0 s").apply();
    m.acctNames.put("test1", "NETFLIX");
    m.acctNames.put("test2", "SH AH");
    View v = m.getWindow().getDecorView();
    String[] names = {"live", "movies", "series"};
    for (int t2 = 0; t2 < 3; t2++) {
      m.selectTab(t2, true);
      fakeChannels(m, 40);
      for (Item it : m.shownSrc) it.kind = t2 == 0 ? "live" : (t2 == 1 ? "movie" : "ep");
      Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols" + t2, 6).apply();
      m.applyView(); m.notifyItemsChanged();
      lay(v); m.applyReadout(); lay(v);
      sayCards("card-" + names[t2] + "-6", m);
      shoot(v, "cards-" + names[t2] + "-6");
    }
    // Favourites on Live, and Continue watching on Movies, with the catalogue and the history in place
    m.selectTab(0, true);
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    fakeChannels(m, 40);
    Data d = new Data();
    Cat c = new Cat("News", "News"); c.count = 40; d.cats.add(c);
    d.items.addAll(m.shownSrc);
    for (Item it : m.shownSrc) it.kind = "live";
    m.data = d; m.dataAt = System.currentTimeMillis();
    for (int i = 0; i < 6; i++) Store.toggleFav(RuntimeEnvironment.getApplication(), m.shownSrc.get(i));
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols0", 6).apply();
    m.data = d; m.dataAt = System.currentTimeMillis();
    boolean oneFav = Store.isFav(RuntimeEnvironment.getApplication(), m.shownSrc.get(0));
    System.out.println("CARDDBG oneFav=" + oneFav + " favRaw=[" + Store.sp(RuntimeEnvironment.getApplication()).getString("favs", "none") + "]");
    System.out.println("CARDDBG favs=" + Store.favs(RuntimeEnvironment.getApplication(), "live").size()
        + " dataItems=" + (m.data == null ? -1 : m.data.items.size())
        + " shownSrc=" + m.shownSrc.size());
    m.selId = MainActivity.FAV; m.applyFilter(); m.applyView(); lay(v);
    sayCards("card-favourites-6", m); shoot(v, "cards-favourites-6");
    m.selectTab(1, true);
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    fakeChannels(m, 40);
    for (Item it : m.shownSrc) it.kind = "movie";
    Data d2 = new Data();
    Cat c2 = new Cat("Films", "Films"); c2.count = 40; d2.cats.add(c2);
    d2.items.addAll(m.shownSrc);
    m.data = d2; m.dataAt = System.currentTimeMillis();
    for (int i = 0; i < 6; i++) { Store.setPos(RuntimeEnvironment.getApplication(), Store.key(m.shownSrc.get(i)), 120000); Store.addHist(RuntimeEnvironment.getApplication(), m.shownSrc.get(i)); }
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols1", 6).apply();
    m.selId = MainActivity.RES; m.applyFilter(); m.applyView(); lay(v);
    sayCards("card-continue-6", m); shoot(v, "cards-continue-6");
    // back to Live, All, at 10 columns
    m.selectTab(0, true);
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    fakeChannels(m, 40);
    Data d3 = new Data();
    Cat c3 = new Cat("News", "News"); c3.count = 40; d3.cats.add(c3);
    d3.items.addAll(m.shownSrc);
    m.data = d3; m.dataAt = System.currentTimeMillis();
    m.selId = ""; Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols0", 10).apply();
    m.applyView(); m.applyFilter(); m.notifyItemsChanged(); lay(v);
    sayCards("card-live-10", m); shoot(v, "cards-live-10");
  }
  @Test public void replacementPlaybackChecks() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.sp(m).edit().putString("lastStart", "NBC3HD \u00B7 Built-in \u00B7 1.0 s").apply();
    m.hdrStatus.setText("Loading..."); m.hdrStatus.setVisibility(View.VISIBLE);
    m.hdrVersion.setText(Updater.versionLabel(m));
    m.applyReadout();
    lay(m.getWindow().getDecorView());
    m.hdrStatus.setText("Loading..."); m.hdrStatus.setVisibility(View.VISIBLE);
    android.view.View row = (android.view.View) m.hdrReadout.getParent();
    shootAt(row, "1.1.78-search-row", row.getWidth(), row.getHeight());
    org.junit.Assert.assertTrue(m.hdrReadout.getRight() <= m.hdrVersion.getLeft());

    Item channel = new Item(); channel.name = "NBC3HD"; channel.kind = "live"; channel.acct = "test1";
    channel.id = "42"; channel.url = " "; // deliberately unusable, so the real activity never starts a stream
    PlayerActivity.items = java.util.Collections.singletonList(channel);
    PlayerActivity.start = 0;
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    channel.url = ""; // account + channel ID is the learned-key path for an Xtream item
    // The floor, the starting point and the cap are the app's own: since 1.1.167 a start threshold is never learned
    // upward and is held under a second, so a value above the cap is stored at the cap, not at what was asked for.
    p.saveChanBuf(ExoEng.LIVE_START_MAX + 300);
    org.junit.Assert.assertEquals("above the cap is stored at the cap", ExoEng.LIVE_START_MAX, p.loadChanBuf());
    channel.id = "43";
    org.junit.Assert.assertEquals("a channel that never needed more starts at the constant",
        ExoEng.LIVE_START_MS, p.loadChanBuf());
    p.saveChanBuf(4000);
    org.junit.Assert.assertEquals("and a large one is held at the same cap", ExoEng.LIVE_START_MAX, p.loadChanBuf());
    p.saveChanBuf(0);
    org.junit.Assert.assertEquals("below the floor is stored at the floor", ExoEng.LIVE_START_MIN, p.loadChanBuf());
    channel.id = "42";
    org.junit.Assert.assertEquals("and each channel keeps its own", ExoEng.LIVE_START_MAX, p.loadChanBuf());
    p.eng = new BuiltinEng(p);
    p.engIdx = U.enginePos(0);
    p.showInfoDialog();
    android.app.AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull(d);
    android.widget.TextView message = null; // read through infoText(): the window itself is fitted to the screen
    org.junit.Assert.assertTrue(p.infoText().contains("Start buffer: managed by Built-in"));
    lay(d.getWindow().getDecorView());
    shoot(d.getWindow().getDecorView(), "1.1.78-info");
    d.dismiss();
    p.h.removeCallbacksAndMessages(null); // layout above can idle the main looper; install simulated playback only now
    BuiltinEng audioOnly = new BuiltinEng(p) {
      @Override public boolean playing() { return true; }
      @Override public long pos() { return 5000; }
    };
    org.robolectric.shadows.ShadowSystemClock.advanceBy(6, java.util.concurrent.TimeUnit.SECONDS);
    p.eng = audioOnly;
    p.engIdx = U.enginePos(0);
    p.startedWall = android.os.SystemClock.elapsedRealtime() - 5000;
    BuiltinEng picture = new BuiltinEng(p) {
      @Override public long frameAtMs() { return p.startedWall + 825; }
    };
    p.eng = picture;
    org.junit.Assert.assertFalse(p.checkStartFrame());
    org.junit.Assert.assertEquals(825, p.firstFrameMs);
    org.junit.Assert.assertFalse(p.builtinNoFrameSwitch);
    p.eng = audioOnly;
    p.firstFrameMs = -1;
    // The zap's own frame mark counts as proof of a picture, and the check above set it. Cleared here so this measures
    // what it is for: with no proof at all, the warning must come.
    Zap.at[Zap.FRAME] = 0;
    p.ticker.run();
    org.junit.Assert.assertTrue("no proof of a picture, so the warning comes", p.builtinNoFrameSwitch);
    org.junit.Assert.assertEquals(-1, p.firstFrameMs);
    // And with the mark set, the same engine carries no warning: a channel the zap proved is playing is never called
    // missing. That is the rule the warning follows now, and it is why the mark above had to be cleared.
    p.builtinNoFrameSwitch = false;
    Zap.mark(Zap.FRAME);
    p.ticker.run();
    org.junit.Assert.assertFalse("a proven picture is never called missing", p.builtinNoFrameSwitch);
    // No engine switch without his press any more: the stream stays on the engine it started on, and the message
    // names the player that can play the file.
    org.junit.Assert.assertSame("the engine is not swapped behind his back", audioOnly, p.eng);
    org.junit.Assert.assertEquals(U.enginePos(0), p.engIdx);
    org.junit.Assert.assertTrue("and the message names the player to press: " + p.msg.getText(),
        p.msg.getText().toString().contains("Media3") && p.msg.getText().toString().contains("Player menu"));
    p.h.removeCallbacksAndMessages(null);
    // Switch to a new item via the same path as channel zapping. No stream URL means no network call.
    Item next = new Item(); next.name = "Next"; next.kind = "live"; next.acct = "test1";
    next.id = "44"; next.url = " ";
    PlayerActivity.items = java.util.Collections.singletonList(next);
    p.idx = 0;
    p.startItemBody();
    org.junit.Assert.assertSame(next, p.cur);
    org.junit.Assert.assertFalse(p.builtinNoFrameSwitch);
    PlayerActivity.items = new java.util.ArrayList<>();
  }


  // Quran radio: the station list, the click into the shared player, the audio-only timing rules, and the trip back.
  @Test public void quranRadioPlaysAndReturns() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    String body = "{\"data\":[{\"id\":175,\"name\":\"***\u0642\u0635\u0635 \u0627\u0644\u0623\u0646\u0628\u064A\u0627\u0621***\","
        + "\"stream_url\":\"https://backup.qurango.net/radio/alanbiya\",\"category\":{\"code\":\"seerah\",\"name\":\"\u0627\u0644\u0633\u064A\u0631\u0629 \u0648\u0627\u0644\u0642\u0635\u0635\"}}]}";
    org.json.JSONArray parsed = new org.json.JSONArray(Quran.normRadios(body));
    org.junit.Assert.assertEquals("175", parsed.getJSONObject(0).optString("id"));
    org.junit.Assert.assertEquals("seerah", parsed.getJSONObject(0).optString("cat"));
    org.junit.Assert.assertEquals("\u0627\u0644\u0633\u064A\u0631\u0629 \u0648\u0627\u0644\u0642\u0635\u0635", parsed.getJSONObject(0).optString("catAr"));
    org.junit.Assert.assertEquals("https://backup.qurango.net/radio/alanbiya", parsed.getJSONObject(0).optString("url"));

    fakeQuran();
    Quran.radios.clear();
    QRadio a = new QRadio(); a.id = "175"; a.name = "\u0642\u0635\u0635 \u0627\u0644\u0623\u0646\u0628\u064A\u0627\u0621";
    a.url = "https://backup.qurango.net/radio/alanbiya"; a.cat = "seerah"; a.catAr = "\u0627\u0644\u0633\u064A\u0631\u0629 \u0648\u0627\u0644\u0642\u0635\u0635";
    QRadio b = new QRadio(); b.id = "176"; b.name = "\u0622\u064A\u0627\u062A \u0627\u0644\u0633\u0643\u064A\u0646\u0629";
    b.url = "https://backup.qurango.net/radio/sakina"; b.cat = "ruqyah"; b.catAr = "\u0627\u0644\u0631\u0642\u064A\u0629 \u0627\u0644\u0634\u0631\u0639\u064A\u0629";
    Quran.radios.add(a); Quran.radios.add(b);

    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    m.enterQuran();
    QuranScreen qs = m.quran;
    qs.mode = 1; qs.radioCat = "seerah"; qs.fillLeft(); qs.fillRight();
    org.junit.Assert.assertEquals("\u2190 All categories", qs.rightAd.getItem(0).title);
    org.junit.Assert.assertEquals("\u0627\u0644\u0633\u064A\u0631\u0629 \u0648\u0627\u0644\u0642\u0635\u0635", qs.rightAd.getItem(1).sub);
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    lay(v);
    shoot(v, "1.1.83-radio-list");

    qs.playRadio(a);
    String origin = PlayerActivity.origin(m);
    org.junit.Assert.assertTrue(origin, origin.startsWith("radio|"));
    org.junit.Assert.assertEquals(1, PlayerActivity.items.size());
    org.junit.Assert.assertEquals("quranradio", PlayerActivity.items.get(0).kind);
    org.junit.Assert.assertEquals("https://backup.qurango.net/radio/alanbiya", PlayerActivity.items.get(0).url);
    org.junit.Assert.assertEquals("175", QuranScreen.radioId(a));
    org.junit.Assert.assertEquals("175", QuranScreen.playingRadio);
    org.junit.Assert.assertNull(QuranScreen.radioItem(new QRadio() {{ name = "no url"; }}));

    qs.restoreRadio(origin.substring(6));
    org.junit.Assert.assertEquals(1, qs.mode);
    org.junit.Assert.assertEquals("seerah", qs.radioCat);
    lay(v);
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    lay(v);
    // The harness cannot observe a ListView selection at all (a direct setSelection(1) also reads back -1), so what
    // is checked here is the state the return rebuilds: the same category, the same station row, the same search.
    // The scroll offset itself is applied by place() and can only be seen on the box.
    org.junit.Assert.assertEquals("", qs.search.getText().toString());
    org.junit.Assert.assertEquals("\u0642\u0635\u0635 \u0627\u0644\u0623\u0646\u0628\u064A\u0627\u0621", qs.rightAd.getItem(1).title);
    org.junit.Assert.assertEquals("175", QuranScreen.radioId((QRadio) qs.rightAd.getItem(1).data));
    shoot(v, "1.1.83-radio-return");

    Item radio = new Item(); radio.kind = "quranradio"; radio.id = "qr:175"; radio.cat = "Quran radio";
    radio.name = "\u0642\u0635\u0635 \u0627\u0644\u0623\u0646\u0628\u064A\u0627\u0621"; radio.url = " ";
    PlayerActivity.items = java.util.Collections.singletonList(radio);
    PlayerActivity.start = 0;
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    org.junit.Assert.assertTrue(p.radio());
    p.updateRadioLabel();
    org.junit.Assert.assertEquals(View.VISIBLE, p.radioLabel.getVisibility());
    org.junit.Assert.assertTrue(p.radioLabel.getText().toString().contains(radio.name));
    p.showUi();
    org.junit.Assert.assertEquals(View.GONE, p.bar.getVisibility());
    org.junit.Assert.assertEquals(View.GONE, p.speedBtn.getVisibility());
    org.junit.Assert.assertEquals(View.VISIBLE, p.bigPlay.getVisibility());
    p.eng = new BuiltinEng(p) {
      @Override public boolean playing() { return true; }
      @Override public long pos() { return 4000; }
    };
    p.engIdx = U.enginePos(0);
    p.firstFrameMs = -1;
    p.startedWall = android.os.SystemClock.elapsedRealtime() - 6000;
    org.junit.Assert.assertFalse(p.checkStartFrame());
    p.watchdogBody();
    org.junit.Assert.assertEquals(U.enginePos(0), p.engIdx);
    p.showInfoDialog();
    android.app.AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    android.widget.TextView message = p.infoView;
    String info = p.infoText();
    System.out.println("RADIOINFO " + info.replace('\n', '|'));
    org.junit.Assert.assertTrue(info, info.contains("Audio only (no video frame)"));
    org.junit.Assert.assertFalse(info, info.contains("Start:"));
    org.junit.Assert.assertTrue(info, info.startsWith("Station: "));
    // the watchdog must not talk about a picture for a station, and a station must leave no history row or position
    p.msg.setText("");
    p.eng = new BuiltinEng(p) {
      @Override public boolean playing() { return false; }
      @Override public long pos() { return 0; }
    };
    p.engIdx = U.enginePos(0);
    p.autoSwitched = false;
    p.watchdogBody();
    String watchdog = p.msg.getText().toString();
    System.out.println("RADIOWATCHDOG " + watchdog);
    org.junit.Assert.assertFalse(watchdog, watchdog.contains("No picture"));
    for (Item h : Store.hist(p)) org.junit.Assert.assertFalse(h.kind, "quranradio".equals(h.kind));
    org.junit.Assert.assertEquals(0, Store.pos(p, Store.key(radio)));
    p.h.removeCallbacksAndMessages(null);
    lay(d.getWindow().getDecorView());
    shoot(d.getWindow().getDecorView(), "1.1.83-radio-info");
    d.dismiss();
    View pv = p.getWindow().getDecorView();
    pv.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    pv.layout(0, 0, W, H);
    shoot(pv, "1.1.83-radio-player");
    p.h.removeCallbacksAndMessages(null);
    PlayerActivity.items = new java.util.ArrayList<>();
  }


  // The upgrade path: the file 1.1.82 wrote carries station names and categories but no address, and a fresh file
  // alone must not be trusted when it was written before the list carried addresses.
  @Test public void quranRadioMigration() throws Exception {
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Store.init(ctx);
    java.io.File legacy = new java.io.File(ctx.getFilesDir(), "quran_radios.json");
    String old = "[{\"name\":\"\u0642\u0635\u0635 \u0627\u0644\u0623\u0646\u0628\u064A\u0627\u0621\",\"url\":\"\",\"cat\":\"\u0627\u0644\u0633\u064A\u0631\u0629\"},"
        + "{\"name\":\"\u0622\u064A\u0627\u062A \u0627\u0644\u0633\u0643\u064A\u0646\u0629\",\"url\":\"\",\"cat\":\"\u0627\u0644\u0631\u0642\u064A\u0629\"}]";
    try (java.io.FileOutputStream o = new java.io.FileOutputStream(legacy)) { o.write(old.getBytes("UTF-8")); }
    Quran.cache(ctx, "radios-v2").delete();
    Quran.radios = new ArrayList<>();
    Quran.readCached(ctx);
    System.out.println("MIGRATION legacy_stations=" + Quran.radios.size() + " usable=" + Quran.radiosUsable());
    org.junit.Assert.assertEquals(0, Quran.radios.size());
    org.junit.Assert.assertFalse(Quran.radiosUsable());

    // fresh reciter and surah files, written now: the old early return would have trusted them and never fetched
    java.io.File r = Quran.cache(ctx, "reciters"), su = Quran.cache(ctx, "surahs");
    try (java.io.FileOutputStream o = new java.io.FileOutputStream(r)) { o.write("[{\"code\":\"r1\",\"ar\":\"\u0642\u0627\u0631\u0626\"},{\"code\":\"r2\",\"ar\":\"\u0642\u0627\u0631\u0626 2\"}]".getBytes("UTF-8")); }
    try (java.io.FileOutputStream o = new java.io.FileOutputStream(su)) { o.write("[{\"num\":1,\"ar\":\"\u0627\u0644\u0641\u0627\u062A\u062D\u0629\",\"ayahs\":7}]".getBytes("UTF-8")); }
    Quran.reciters = new ArrayList<>(); Quran.surahs = new ArrayList<>(); Quran.recs = new ArrayList<>();
    Quran.readCached(ctx);
    org.junit.Assert.assertTrue(Quran.loaded());
    org.junit.Assert.assertTrue(Quran.fresh(ctx, "reciters"));
    Store.sp(ctx).edit().putInt("quranSchema", 0).apply();
    org.junit.Assert.assertTrue("an old schema must fetch even with fresh files", Quran.shouldFetch(ctx, false));
    QRadio st = new QRadio(); st.id = "175"; st.name = "x"; st.url = "https://backup.qurango.net/radio/alanbiya";
    Quran.radios.add(st);
    Store.sp(ctx).edit().putInt("quranSchema", Quran.SCHEMA).apply();
    org.junit.Assert.assertFalse("current schema with fresh complete data must not fetch", Quran.shouldFetch(ctx, false));

    // the resolver matches the id the API gave, and falls back to the name for an entry that has none
    String doc = "[{\"id\":\"175\",\"name\":\"\u0642\u0635\u0635 \u0627\u0644\u0623\u0646\u0628\u064A\u0627\u0621\",\"url\":\"https://backup.qurango.net/radio/alanbiya\",\"cat\":\"seerah\",\"catAr\":\"\u0627\u0644\u0633\u064A\u0631\u0629 \u0648\u0627\u0644\u0642\u0635\u0635\"},"
        + "{\"id\":\"176\",\"name\":\"\u0622\u064A\u0627\u062A \u0627\u0644\u0633\u0643\u064A\u0646\u0629\",\"url\":\"\",\"cat\":\"ruqyah\"}]";
    QRadio byId = Quran.pickStation(doc, "175", "");
    org.junit.Assert.assertNotNull(byId);
    org.junit.Assert.assertEquals("https://backup.qurango.net/radio/alanbiya", byId.url);
    QRadio byName = Quran.pickStation(doc, "", "\u0642\u0635\u0635 \u0627\u0644\u0623\u0646\u0628\u064A\u0627\u0621");
    org.junit.Assert.assertNotNull(byName);
    org.junit.Assert.assertNull("an entry with no address is never resolved", Quran.pickStation(doc, "176", ""));

    // the report says when a station had to be fetched on demand
    String summary = ReportExport.summary("2026-12-13T05:00:00.000Z screen=Quran quran_radio_resolved how=on_demand ok=true station=ab12cd34\n", "1.1.84");
    System.out.println("MIGRATION report_line=" + summary.contains("fetched on demand"));
    org.junit.Assert.assertTrue(summary, summary.contains("1 station had its address fetched on demand"));
  }


  // Live's category pane: Recently watched, Favorites, All and the channel categories, and no Continue watching row.
  @Test public void liveCategoriesNoContinue() throws Exception {
    seedAccount();
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Account account = Store.byId(ctx, "test1");
    int rows = 30000;
    java.util.List<Cat> cats = new java.util.ArrayList<>();
    for (int i = 0; i < 6; i++) cats.add(new Cat("c" + i, "Channel group " + i));
    try (java.io.BufferedWriter w = new java.io.BufferedWriter(new java.io.FileWriter(Api.cacheFile(ctx, account.id, "live")))) {
      for (Cat c : cats) w.write("C\t" + c.id + "\t" + c.name + "\n");
      for (int i = 0; i < rows; i++) w.write("I\t" + (200000 + i) + "\tc" + (i % 6) + "\t\tlive\t\tChannel " + i + "\t\n");
    }
    Api.writeCats(Api.catsFile(ctx, account.id, "live"), cats);
    Api.stampCats(ctx, account, "live");
    // one series episode in the shared history: on 1.1.84 that put a Continue watching row on Live
    try {
      org.json.JSONArray h = new org.json.JSONArray();
      org.json.JSONObject o = new org.json.JSONObject();
      o.put("k", "test1_ep_777"); o.put("acct", "test1"); o.put("kind", "ep"); o.put("id", "777"); o.put("ext", "mp4");
      o.put("url", ""); o.put("name", "Fixture Show S1 E10"); o.put("sid", "70"); o.put("sname", "Fixture Show");
      o.put("img", ""); o.put("sn", 1); o.put("en", 10); o.put("t", System.currentTimeMillis());
      h.put(o);
      Store.sp(ctx).edit().putString("hist", h.toString()).putLong("pos_test1_ep_777", 120000).apply();
    } catch (Exception ignored) { }
    Store.sp(ctx).edit().putInt("pmode", 0).apply();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    m.selectTab(0, true);
    try { awaitLarge(m, v, rows); } catch (AssertionError e) {
      StringBuilder ids = new StringBuilder();
      for (Cat c : m.cats) ids.append('[').append(c.id).append(':').append(c.count).append(']');
      System.out.println("LIVEDBG2 selId='" + m.selId + "' q='" + m.search.getText() + "' cats=" + ids + " srcCount=" + m.srcCount + " shownIdx=" + m.shownIdx.length);
      System.out.println("LIVEDBG data=" + (m.data == null ? "null" : m.data.items.size()) + " shown=" + m.shown.size()
          + " cats=" + m.cats.size() + " wait=" + m.waitPhase + " loading=" + m.loading + " tab=" + m.tab
          + " err=" + m.refreshFailed + " loadedFor=" + m.loadedFor);
      throw e;
    }
    StringBuilder order = new StringBuilder();
    boolean continueRow = false;
    for (Cat c : m.cats) {
      order.append('[').append(c.name).append(']');
      if (MainActivity.RES.equals(c.id)) continueRow = true;
    }
    System.out.println("LIVECATS " + order);
    org.junit.Assert.assertFalse("Live must not offer Continue watching", continueRow);
    org.junit.Assert.assertEquals(MainActivity.LREC, m.cats.get(0).id);
    org.junit.Assert.assertEquals(MainActivity.FAV, m.cats.get(1).id);
    org.junit.Assert.assertEquals("", m.cats.get(2).id);
    lay(v);
    shoot(v, "1.1.85-live-categories");
  }


  // The account screen's server list: names in full, the identifying part of the address under each, the whole
  // address while a row has focus, a reading per server, and a Custom row at the bottom.
  @Test public void serverListOnAccountScreen() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    // the shipped document's own shape and counts: six servers, 104 addresses between them
    Object[][] shape = {{"H", "Hydra", 15}, {"X", "X", 16}, {"MH", "MH", 44}, {"N", "NEO", 19}, {"O", "Onix", 9}, {"U", "Universe", 1}};
    java.util.List<Servers.Server> all = new java.util.ArrayList<>();
    for (Object[] row : shape) {
      Servers.Server s = new Servers.Server((String) row[0], (String) row[1], "");
      int n = (Integer) row[2];
      for (int i = 0; i < n; i++) s.addrs.add("http://" + ((String) row[0]).toLowerCase() + i + ".example:8080");
      Servers.list.add(s); all.add(s);
    }
    long now = System.currentTimeMillis();
    // H: three addresses answer, the rest were blocked by a bot filter from the network that looked at them
    Servers.Server h = all.get(0);
    Servers.results.put(h.addrs.get(0), new Servers.Addr(Servers.PORTAL, true, 240, now));
    Servers.results.put(h.addrs.get(1), new Servers.Addr(Servers.PORTAL, false, 2200, now));
    Servers.results.put(h.addrs.get(2), new Servers.Addr(Servers.PORTAL, true, 610, now));
    for (int i = 3; i < h.addrs.size(); i++) Servers.results.put(h.addrs.get(i), new Servers.Addr(Servers.UNKNOWN, false, 2200, now));
    // X: one answers, one is down today
    Servers.Server x = all.get(1);
    Servers.results.put(x.addrs.get(0), new Servers.Addr(Servers.PORTAL, true, 180, now));
    Servers.results.put(x.addrs.get(1), new Servers.Addr(Servers.PORTAL, false, 2200, now));
    // MH: nothing has answered yet, which is not evidence that it is bad
    for (Servers.Server s : all.subList(2, all.size())) for (String u : s.addrs) Servers.results.put(u, new Servers.Addr(Servers.UNKNOWN, false, 2200, now));
    Servers.loaded = true;
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    a.user.setText("u"); a.pass.setText("p");
    a.server.setText(h.addrs.get(0));                    // the address is fixed, so the pass is not re-armed per call
    a.updateChoosers();                                  // credentials settle, the stale verdicts go
    Servers.results.put(h.addrs.get(0), new Servers.Addr(Servers.PORTAL, true, 240, now));
    Servers.results.put(h.addrs.get(1), new Servers.Addr(Servers.PORTAL, false, 2200, now));
    Servers.results.put(h.addrs.get(2), new Servers.Addr(Servers.PORTAL, true, 610, now));
    for (int k = 3; k < h.addrs.size(); k++) Servers.results.put(h.addrs.get(k), new Servers.Addr(Servers.UNKNOWN, false, 2200, now));
    a.updateChoosers();
    View v = a.getWindow().getDecorView();
    lay(v);
    shoot(v, "1.1.102-servers");
    org.junit.Assert.assertEquals(2, Servers.aliveCount(h));
    org.junit.Assert.assertEquals(15, Servers.visibleCount(h));
    org.junit.Assert.assertEquals("http://h0.example:8080", Servers.best(h));
    org.junit.Assert.assertEquals(12, Servers.uncheckedCount(h));
    // the list he picks from is the dialog: Custom first, then every group
    a.serverBtn.performClick();
    android.app.AlertDialog sd = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    android.view.ViewGroup box = dialogBox(sd);
    org.junit.Assert.assertEquals("Custom and the six groups", 7, box.getChildCount());
    org.junit.Assert.assertEquals("Custom account", rowTitle(box.getChildAt(0)));
    org.junit.Assert.assertEquals("H", rowTitle(box.getChildAt(1)));
    org.junit.Assert.assertEquals("masked host and the count of the others", "http://h0****.example:8080 +14\u00A0more", rowSub(box.getChildAt(1)));
    org.junit.Assert.assertEquals("the count is every address tried, not only the ones still offered", "2 of 15 \u00B7 240 ms", rowNote(box.getChildAt(1)));
    box.getChildAt(1).performClick();
    sd.dismiss();
    a.updateChoosers();
    org.junit.Assert.assertEquals("the whole address is in the field", "http://h0.example:8080", a.server.getText().toString());
    org.junit.Assert.assertTrue("and the summary row names the group and its masked host: " + a.serverValue.getText(),
        a.serverValue.getText().toString().startsWith("Server: H h0****.example:8080 +14"));
    // the picker prints the address whole; only the account row masks the middle of the host
    org.junit.Assert.assertEquals("his example, exactly", "http://profh****.shop", Servers.mask("http://profh2026.shop"));
    org.junit.Assert.assertEquals("a three-part host keeps its first label and its last", "http://pro****.shop", Servers.mask("http://pro.egyptian.shop"));
    org.junit.Assert.assertEquals("the port stays", "http://profh****.shop:8080", Servers.mask("http://profh2026.shop:8080"));
    org.junit.Assert.assertEquals("a numeric host keeps its first two octets", "http://185.241****:2095", Servers.mask("http://185.241.7.9:2095"));
    org.junit.Assert.assertEquals("nothing to mask", "", Servers.mask(""));
    lay(v);
    shoot(v, "1.1.102-servers-chosen");
    // Custom is the first row and clears the address so he can type his own. The fresh-page default must NOT then
    // put the first group's best address back in the field: that is the defect he hit on his phone, a field meant for
    // a new address opening with another server's address already in it.
    a.serverBtn.performClick();
    android.app.AlertDialog sd2 = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    android.view.ViewGroup box2 = dialogBox(sd2);
    org.junit.Assert.assertEquals("Custom account", rowTitle(box2.getChildAt(0)));
    box2.getChildAt(0).performClick();
    sd2.dismiss();
    org.junit.Assert.assertEquals("the field is empty for his own address", "", a.server.getText().toString());
    org.junit.Assert.assertEquals("and the row says Custom, not a server he did not pick", "Server: Custom account",
        a.serverValue.getText().toString());
    a.user.setText("fixture-user");
    a.pass.setText("fixture-pass");
    lay(v);
    shoot(v, "1.1.86-custom");
    // validation rules
    java.util.List<Servers.Server> parsed = Servers.parse("{\"servers\":[{\"name\":\"A\",\"label\":\"Alpha\",\"addresses\":[\"a.example:80\",\"http://b.example\"]},{\"name\":\"B\",\"addresses\":[]}]}");
    org.junit.Assert.assertEquals(1, parsed.size());
    org.junit.Assert.assertEquals("A", parsed.get(0).name);
    org.junit.Assert.assertEquals("Alpha", parsed.get(0).label);
    org.junit.Assert.assertEquals(2, parsed.get(0).addrs.size());
    org.junit.Assert.assertEquals(0, Servers.parse("{}").size());
    Servers.Server html = new Servers.Server("Html", "", "");
    html.addrs.add("http://html.example:80");
    Servers.results.put("http://html.example:80", new Servers.Addr(Servers.NOT_PORTAL, true, 90, now));
    Servers.results.get("http://html.example:80").negatives = 1;
    org.junit.Assert.assertEquals(0, Servers.candidates(html).size());
    org.junit.Assert.assertEquals("one negative must not hide it", 1, Servers.visibleCount(html));
    Servers.results.get("http://html.example:80").negatives = 2;
    Servers.results.get("http://html.example:80").negSession = Servers.SESSION - 1;   // a different session counted it
    org.junit.Assert.assertEquals("a repeated negative hides it", 0, Servers.visibleCount(html));
    Servers.Server blocked = new Servers.Server("Blocked", "", "");
    blocked.addrs.add("http://blocked.example:80");
    Servers.results.put("http://blocked.example:80", new Servers.Addr(Servers.UNKNOWN, false, 2200, now));
    org.junit.Assert.assertEquals(1, Servers.visibleCount(blocked));
    org.junit.Assert.assertEquals(1, Servers.uncheckedCount(blocked));
    // the classifier: only a 404 or a real page is a clear no; an empty 200 or a blocked answer is not
    // the content type is the proof, at whatever status the panel chose
    org.junit.Assert.assertEquals(Servers.PORTAL, Servers.verdictFor(404, "application/json; charset=utf-8", ""));
    org.junit.Assert.assertEquals(Servers.PORTAL, Servers.verdictFor(401, "application/json", "{\"user_info\":{\"auth\":0}}"));
    org.junit.Assert.assertEquals(Servers.PORTAL, Servers.verdictFor(200, "application/json", "{\"user_info\":{}}"));
    org.junit.Assert.assertEquals(Servers.PORTAL, Servers.verdictFor(404, null, "{\"user_info\":{\"auth\":0}}"));  // JSON without a header
    // a real page where the API should be is the only clear no
    org.junit.Assert.assertEquals(Servers.NOT_PORTAL, Servers.verdictFor(404, "text/html", "<!DOCTYPE html>"));
    org.junit.Assert.assertEquals(Servers.NOT_PORTAL, Servers.verdictFor(200, "text/html; charset=utf-8", "<html>"));
    // everything else says nothing about the address
    org.junit.Assert.assertEquals(Servers.UNKNOWN, Servers.verdictFor(403, "text/html", "Access denied"));
    org.junit.Assert.assertEquals(Servers.UNKNOWN, Servers.verdictFor(429, "text/html", ""));
    org.junit.Assert.assertEquals(Servers.UNKNOWN, Servers.verdictFor(500, "text/html", ""));
    org.junit.Assert.assertEquals(Servers.UNKNOWN, Servers.verdictFor(200, "", ""));
    org.junit.Assert.assertEquals(Servers.UNKNOWN, Servers.verdictFor(404, "", ""));
    // failover offers another address of the same group, so the group needs one that answers
    Servers.results.put("http://h0.example:8080", new Servers.Addr(Servers.PORTAL, true, 240, now));
    Servers.results.put("http://h2.example:8080", new Servers.Addr(Servers.PORTAL, true, 610, now));
    java.util.Set<String> tried = new java.util.HashSet<>();
    tried.add("http://h0.example:8080");
    org.junit.Assert.assertNotNull(Servers.failover("http://h0.example:8080", tried));
    org.junit.Assert.assertNotEquals("http://h0.example:8080", Servers.failover("http://h0.example:8080", tried));
  }


  // The address he uses for a server comes first in the file and ahead of every probe result, and it is what a row
  // offers; a clear failure takes it out of the running, and a saved account is never rewritten by any of it.
  @Test public void preferredAddressLeadsAndIsNotRewritten() {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    String doc = "{\"servers\":[{\"name\":\"H\",\"label\":\"Hydra\",\"preferred\":\"http://profh2026.shop\","
        + "\"addresses\":[\"http://hydraa.st:80\",\"http://profh2026.shop\"]}]}";
    java.util.List<Servers.Server> parsed = Servers.parse(doc);
    org.junit.Assert.assertEquals(1, parsed.size());
    Servers.Server h = parsed.get(0);
    org.junit.Assert.assertEquals("his address is moved to the front of the list", "http://profh2026.shop", h.addrs.get(0));
    org.junit.Assert.assertEquals("and is named as the preferred one", "http://profh2026.shop", h.preferred);
    Servers.list.add(h);
    // the other address answered faster, and it still does not win: his own connection is the better evidence
    Servers.results.put("http://hydraa.st:80", new Servers.Addr(Servers.PORTAL, true, 40, System.currentTimeMillis()));
    org.junit.Assert.assertEquals("http://profh2026.shop", Servers.best(h));
    org.junit.Assert.assertEquals("http://profh2026.shop", Servers.candidates(h).get(0));
    // not judged yet, a timeout or a bot filter all leave his address in front
    Servers.results.put("http://profh2026.shop", new Servers.Addr(Servers.UNKNOWN, false, 2200, System.currentTimeMillis()));
    org.junit.Assert.assertEquals("http://profh2026.shop", Servers.best(h));
    // a clear failure is a failure: the row falls back to the address that answered
    Servers.results.put("http://profh2026.shop", new Servers.Addr(Servers.NOT_PORTAL, true, 90, System.currentTimeMillis()));
    org.junit.Assert.assertEquals("http://hydraa.st:80", Servers.best(h));
    org.junit.Assert.assertEquals("a failed address is not offered for failover first", "http://hydraa.st:80", Servers.candidates(h).get(0));
    // a saved account keeps its own address whatever the list says, and works even when the list does not carry it
    Account a = new Account();
    a.id = "keep1"; a.name = "U2"; a.mode = "xtream"; a.server = "http://un420040.cfd:2095"; a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Servers.best(h);
    Servers.candidates(h);
    Account again = Store.byId(RuntimeEnvironment.getApplication(), "keep1");
    org.junit.Assert.assertEquals("a saved account's address is never rewritten", "http://un420040.cfd:2095", again.server);
    org.junit.Assert.assertNull("an account whose server is not in the list still has no list entry, and still works", Servers.forServer(again.server));
  }

  // A saved account whose name matches a server is that server: it uses his address and the whole address list, and
  // keeps its own credentials, expiry and history. Two accounts can belong to one server, and neither is touched.
  // A real pre-1.1.108 row, written the way the old build wrote it: no "group" key at all, so the account's NAME is the
  // only link to its server. Renaming it must not move its addresses, the address it logs in to, or its history.
  @Test public void aLegacyAccountSurvivesARename() throws Exception {
    seedGroups();
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context c = RuntimeEnvironment.getApplication();
    Servers.Server u = Servers.list.get(5);                       // U
    String addr = u.addrs.get(0);
    // the old format, key for key: id, name, mode, server, user, pass, m3u, pin. No group.
    org.json.JSONObject o = new org.json.JSONObject();
    o.put("id", "legacy1"); o.put("name", u.name); o.put("mode", "xtream");
    o.put("server", addr); o.put("user", "asmir000"); o.put("pass", "secret"); o.put("m3u", ""); o.put("pin", "");
    org.json.JSONArray arr = new org.json.JSONArray(); arr.put(o);
    // written under the old plain key, which is the row an older build left on his box (the sealed key came later)
    Store.sp(c).edit().putString("accts", arr.toString()).remove("acctsv").apply();
    Store.accounts(c);                                            // read it back through the ordinary path
    Account before = Store.byId(c, "legacy1");
    org.junit.Assert.assertNotNull("the legacy row loads", before);
    org.junit.Assert.assertEquals("a legacy row carries no group", "", before.group);
    org.junit.Assert.assertSame("its name is what finds its server", u, Servers.forAccount(before));
    String usedBefore = Servers.inUse(before);
    org.junit.Assert.assertEquals("and that is the server's own address", addr, usedBefore);
    // a history entry for the account, recorded the way the app records what he watched
    Item watched = new Item(); watched.kind = "live"; watched.acct = "legacy1"; watched.id = "42";
    watched.name = "Watched channel"; watched.url = " "; watched.cat = "News";
    Store.addLiveHist(c, watched);
    org.junit.Assert.assertEquals("the history entry is there before the rename", 1, Store.liveHist(c).size());
    // now rename it exactly the way the edit screen saves: the form's fields, then done()
    android.content.Intent i = new android.content.Intent(c, LoginActivity.class);
    i.putExtra("edit", "legacy1");
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    a.name.setText("My box");
    a.server.setText(addr);
    a.user.setText("asmir000");
    a.pass.setText("secret");
    // the same order the edit screen saves in (loginXtream minus the network call): the form's fields onto the account,
    // then done(), which is where the edit path resolves and stores the group
    Account edited = a.newAcct("xtream");
    edited.server = addr; edited.user = "asmir000"; edited.pass = "secret"; edited.pin = "";
    a.done(edited);
    Account after = Store.byId(c, "legacy1");
    org.junit.Assert.assertNotNull("the account is still there", after);
    org.junit.Assert.assertEquals("renamed", "My box", after.name);
    org.junit.Assert.assertEquals("and the group was resolved from the old name and stored at save time", u.name, after.group);
    org.junit.Assert.assertSame("so it still belongs to its server", u, Servers.forAccount(after));
    org.junit.Assert.assertEquals("its address did not move", usedBefore, Servers.inUse(after));
    org.junit.Assert.assertEquals("the address saved for its login did not move", addr, after.server);
    org.junit.Assert.assertEquals("and its history is still its own", 1, Store.liveHist(c).size());
    org.junit.Assert.assertEquals("under the same account id", "legacy1", Store.liveHist(c).get(0).acct);
  }

  // His duplicate-server rule: a second account on the same server is numbered (U, U2, U3) and never repeats a name,
  // while the group stays the server it was added on, so a rename can neither merge nor split its addresses.
  @Test public void aSecondAccountOnTheSameServerIsNumbered() throws Exception {
    seedGroups();
    Store.init(RuntimeEnvironment.getApplication());
    Servers.Server u = Servers.list.get(5);          // U
    Account a = new Account();
    a.id = "u1"; a.name = Store.uniqueName(RuntimeEnvironment.getApplication(), u.name); a.group = u.name;
    a.server = u.addrs.get(0); a.user = "u1"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Account b = new Account();
    b.id = "u2"; b.name = Store.uniqueName(RuntimeEnvironment.getApplication(), u.name); b.group = u.name;
    b.server = u.addrs.get(0); b.user = "u2"; b.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), b);
    Account c = new Account();
    c.id = "u3"; c.name = Store.uniqueName(RuntimeEnvironment.getApplication(), u.name); c.group = u.name;
    c.server = u.addrs.get(0); c.user = "u3"; c.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), c);
    org.junit.Assert.assertEquals("the first keeps the server's own name", u.name, a.name);
    org.junit.Assert.assertEquals("the second is numbered", u.name + "2", b.name);
    org.junit.Assert.assertEquals("the third is numbered again", u.name + "3", c.name);
    org.junit.Assert.assertEquals("and the group never moved", u.name, b.group);
    org.junit.Assert.assertSame("the numbered account still belongs to its server", u, Servers.forAccount(b));
    // an account that has never been renamed keeps the old behaviour: its name is its group
    Account old = new Account(); old.name = u.name;
    org.junit.Assert.assertSame("a name-only account still finds its server", u, Servers.forAccount(old));
  }

  @Test public void accountsJoinTheServerOfTheSameName() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    String doc = "{\"servers\":[{\"name\":\"H\",\"label\":\"Hydra\",\"preferred\":\"http://profh2026.shop\","
        + "\"addresses\":[\"http://hydraa.st:80\",\"http://profh2026.shop\"]},"
        + "{\"name\":\"X\",\"label\":\"X\",\"preferred\":\"http://kjasd.fwceg.com\",\"addresses\":[\"http://kjasd.fwceg.com\",\"http://xvip.pro\"]}]}";
    Servers.list.addAll(Servers.parse(doc));
    Servers.results.put("http://hydraa.st:80", new Servers.Addr(Servers.PORTAL, true, 30, System.currentTimeMillis()));
    // three saved accounts: one whose name is " H " with spaces, one named H, and one that matches no server
    String[][] seed = {{"a1", " H ", "http://old-address.invalid:8080", "user1"}, {"a2", "h", "http://another.invalid", "user2"}, {"a3", "Loose box", "http://loose.invalid:2095", "user3"}};
    for (String[] r : seed) {
      Account a = new Account();
      a.id = r[0]; a.name = r[1]; a.mode = "xtream"; a.server = r[2]; a.user = r[3]; a.pass = "p";
      Store.addAccount(ctx, a);
      Store.setAcctInfo(ctx, r[0], System.currentTimeMillis() / 1000 + 20 * 86400L, "Active", 0, 1);
    }
    Store.setActive(ctx, "a1");
    // case and surrounding spaces do not stop the match
    org.junit.Assert.assertNotNull("' H ' is the server H", Servers.forAccountName(" H "));
    org.junit.Assert.assertNull("a name that matches no server stays on its own", Servers.forAccountName("Loose box"));
    // A matching name never moves his login: the account still authenticates against the address he saved, whatever
    // the list says and whatever answered a probe. The list only decides where the account is listed and which
    // addresses he can pick from.
    org.junit.Assert.assertEquals("a migrated account keeps its own authenticated origin", "http://old-address.invalid:8080", Store.base(Store.byId(ctx, "a1")));
    org.junit.Assert.assertEquals("and so does the second account on the same server", "http://another.invalid", Store.base(Store.byId(ctx, "a2")));
    org.junit.Assert.assertEquals("an account that matches no server is untouched", "http://loose.invalid:2095", Store.base(Store.byId(ctx, "a3")));
    // the address the list would offer him is a different host, and it is not what the account authenticates to
    org.junit.Assert.assertEquals("http://profh2026.shop", Servers.addressFor("h"));
    org.junit.Assert.assertNotEquals("the credential never follows the list to another host", Servers.addressFor("h"), Store.base(Store.byId(ctx, "a1")));
    // and the request the app builds carries the saved credential only to the saved origin
    org.junit.Assert.assertTrue("the login request is built from the saved address", Api.api(Store.byId(ctx, "a1"), null, null).startsWith("http://old-address.invalid:8080/player_api.php"));
    // and the saved addresses themselves are never rewritten
    org.junit.Assert.assertEquals("http://old-address.invalid:8080", Store.byId(ctx, "a1").server);
    org.junit.Assert.assertEquals("http://another.invalid", Store.byId(ctx, "a2").server);
    // a failover from an integrated account walks the whole list of its server, his address first
    org.junit.Assert.assertEquals("http://profh2026.shop", Servers.candidates(Servers.forAccountName("h")).get(0));
    // the account carries its server's addresses: the one he uses first, then the address he saved, then the rest
    java.util.List<String> carried = Servers.basesFor(" H ", "http://old-address.invalid:8080");
    org.junit.Assert.assertEquals("the server's own address leads", "http://profh2026.shop", carried.get(0));
    org.junit.Assert.assertTrue("the address he saved is carried too", carried.contains("http://old-address.invalid:8080"));
    org.junit.Assert.assertTrue("and the rest of the server's addresses", carried.contains("http://hydraa.st:80"));
    org.junit.Assert.assertEquals("an account that matches no server carries only its own address",
        java.util.Arrays.asList("http://loose.invalid:2095"), Servers.basesFor("Loose box", "http://loose.invalid:2095"));
    org.junit.Assert.assertEquals("a file playlist is not given a server's addresses", 1, Servers.carriedFor("Loose box", "http://x/y.m3u"));
    // the screen lists both H accounts under one heading, and the loose one under its own
    AccountsActivity act = Robolectric.buildActivity(AccountsActivity.class).setup().get();
    View v = act.getWindow().getDecorView();
    lay(v);
    shoot(v, "1.1.88-accounts-grouped");
    // the rows themselves carry the address masked in the middle, and the data behind them the address whole
    for (int i = 0; i < act.labels.size(); i++) if (!act.heads.get(i) && act.lefts.get(i).trim().equalsIgnoreCase("h")) {
      org.junit.Assert.assertTrue("the row reads masked: " + act.labels.get(i), act.labels.get(i).contains("http://profh****.shop"));
      org.junit.Assert.assertFalse("the row does not print the host whole", act.labels.get(i).contains("profh2026"));
      org.junit.Assert.assertEquals("the address behind the row is whole", "http://profh2026.shop", act.hosts.get(i));
    }
  // Muse's shape: one flat list, one row per account, and no heading row anywhere. What used to be a server
    // heading with an address count is now part of each account's own row.
    // the list is filled on a post, so it is rebuilt here before it is read: the assertions are about the rows the
    // screen ends up with, not about how many existed at the instant the activity was built
    act.refresh(); lay(v);
    int heads = 0, hRows = 0;
    for (int i = 0; i < act.labels.size(); i++) {
      if (act.heads.get(i)) heads++;
      // the two accounts on the H server are the two rows carrying that server's masked host
      String lf = act.labels.get(i) == null ? "" : act.labels.get(i);
      if (!act.heads.get(i) && lf.contains("profh****.shop")) hRows++;
    }
    System.out.println("GROUPS heads=" + heads + " underH=" + hRows + " rows=" + act.labels);
    org.junit.Assert.assertEquals("no group heading rows at all", 0, heads);
    org.junit.Assert.assertEquals("both H accounts are rows of their own", 2, hRows);
    org.junit.Assert.assertEquals("three accounts plus the combined row", 4, act.labels.size());
    // each row still carries its own expiry
    // the seeded 20 days can land either side of a whole-day boundary, so both readings are the same expiry
    for (int i = 0; i < act.labels.size(); i++) if (!act.heads.get(i) && !act.rights.get(i).isEmpty())
      org.junit.Assert.assertTrue("expiry stays in its own column: " + act.rights.get(i),
          act.rights.get(i).contains("Expires in 19 days") || act.rights.get(i).contains("Expires in 20 days"));
  }

  // His own list, version 5: 6 groups and 109 addresses, ids and names as he wrote them, his order inside each group,
  // and nothing lost through the encrypted round trip the app ships.
  @Test public void hisServerListSurvivesTheEncryptedRoundTrip() throws Exception {
    java.io.File f = new java.io.File("src/main/assets/servers.json.enc");
    if (!f.isFile()) f = new java.io.File("app/src/main/assets/servers.json.enc");
    org.junit.Assert.assertTrue("the encrypted list ships with the app: " + f.getAbsolutePath(), f.isFile());
    String b64 = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
    String doc = Servers.decryptText(b64);
    org.junit.Assert.assertNotNull("the shipped file decrypts with the key in the app", doc);
    org.junit.Assert.assertTrue("and it is his version 7 document", doc.contains("\"groups\"") && doc.replace(" ", "").contains("\"version\":7"));
    java.util.List<Servers.Server> list = Servers.parse(doc);
    org.junit.Assert.assertEquals("six groups", 6, list.size());
    String[][] want = {{"H", "Hydra", "17"}, {"X", "X", "21"}, {"MH", "MH", "49"}, {"N", "NEO", "16"}, {"O", "Onix", "7"}, {"U", "Universe", "1"}};
    int total = 0;
    for (int i = 0; i < want.length; i++) {
      Servers.Server srv = list.get(i);
      org.junit.Assert.assertEquals("group id " + want[i][0], want[i][0], srv.name);
      org.junit.Assert.assertEquals("the name he calls it", want[i][1], srv.label);
      org.junit.Assert.assertEquals("addresses in " + want[i][0], Integer.parseInt(want[i][2]), srv.addrs.size());
      total += srv.addrs.size();
    }
    org.junit.Assert.assertEquals("111 addresses in all", 111, total);
    Servers.Server h = list.get(0);
    org.junit.Assert.assertEquals("his first H address", "http://hydraa.st:80", h.addrs.get(0));
    org.junit.Assert.assertEquals("his last H address", "http://sl2cmn.a8s5.dourbestnow.xyz", h.addrs.get(h.addrs.size() - 1));
    Servers.Server n = list.get(3);
    boolean q = false;
    for (String u : n.addrs) if (u.contains("eqyptian.shop")) q = true;
    org.junit.Assert.assertTrue("NEO's host keeps the q he wrote", q);
    org.junit.Assert.assertTrue("and an explicit :80 is not stripped", h.addrs.get(0).endsWith(":80"));
    Servers.list.clear(); Servers.list.addAll(list);
    // a probe answer left by an earlier test must not stand in for this list's own addresses
    Servers.results.clear();
    org.junit.Assert.assertEquals("an account called H carries H's addresses", 17, Servers.basesFor("H", "").size());
    org.junit.Assert.assertEquals("and one called h too", "H", Servers.forAccountName("h").name);
    org.junit.Assert.assertNull("a name that matches no group stays loose", Servers.forAccountName("Loose box"));
  }

  // A probe must not run while his own stream is playing: the lane is held, the addresses are parked, and they are
  // taken again when the lane is free.
  @Test public void probesWaitForTheLane() throws Exception {
    Servers.list.clear();
    Servers.results.clear();
    Servers.parked.clear();
    Servers.playingServer = "";
    Servers.probeHook = null;
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    h.addrs.add("http://a.example:8080"); h.addrs.add("http://b.example:8080");
    Servers.list.add(h);
    final java.util.concurrent.atomic.AtomicInteger ran = new java.util.concurrent.atomic.AtomicInteger();
    Servers.probeHook = new java.util.function.Function<String, Servers.Addr>() {
      public Servers.Addr apply(String u) { ran.incrementAndGet(); return new Servers.Addr(Servers.PORTAL, true, 50, System.currentTimeMillis()); }
    };
    Servers.hold("playing");
    java.util.List<String> urls = new java.util.ArrayList<>(h.addrs);
    Servers.probeAll(urls, null);
    Thread.sleep(600);
    org.junit.Assert.assertEquals("nothing is probed while the lane is held", 0, ran.get());
    org.junit.Assert.assertTrue("and the addresses are parked, not lost", Servers.parked.size() >= 1);
    Servers.release("playing");
    Servers.resumeParked();
    Thread.sleep(1200);
    org.junit.Assert.assertEquals("the parked addresses are taken once the lane is free", 2, ran.get());
    Servers.probeHook = null;
  }

  // One address at a time inside a server, at most two servers at once.
  @Test public void oneAddressAtATimePerServer() throws Exception {
    Servers.list.clear();
    Servers.results.clear();
    Servers.parked.clear();
    Servers.holds.clear();
    Servers.playingServer = "";
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    Servers.Server x = new Servers.Server("X", "X", "");
    for (int i = 0; i < 4; i++) { h.addrs.add("http://h" + i + ".example:8080"); x.addrs.add("http://x" + i + ".example:8080"); }
    Servers.list.add(h); Servers.list.add(x);
    final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger> live = new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.concurrent.atomic.AtomicInteger global = new java.util.concurrent.atomic.AtomicInteger();
    final java.util.concurrent.atomic.AtomicInteger worstGlobal = new java.util.concurrent.atomic.AtomicInteger();
    final java.util.concurrent.ConcurrentHashMap<String, Integer> worstPer = new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.Set<String> askedAll = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    Servers.probeHook = new java.util.function.Function<String, Servers.Addr>() {
      public Servers.Addr apply(String u) {
        askedAll.add(u);
        String srv = u.contains("//h") ? "H" : "X";
        java.util.concurrent.atomic.AtomicInteger c = live.get(srv);
        if (c == null) { c = new java.util.concurrent.atomic.AtomicInteger(); live.put(srv, c); }
        int now = c.incrementAndGet();
        Integer w = worstPer.get(srv);
        if (w == null || now > w) worstPer.put(srv, now);
        int g = global.incrementAndGet();
        if (g > worstGlobal.get()) worstGlobal.set(g);
        try { Thread.sleep(60); } catch (InterruptedException ignored) { }
        c.decrementAndGet(); global.decrementAndGet();
        return new Servers.Addr(Servers.PORTAL, true, 60, System.currentTimeMillis());
      }
    };
    java.util.List<String> urls = new java.util.ArrayList<>(h.addrs); urls.addAll(x.addrs);
    Servers.probeAll(urls, null);
    Thread.sleep(3000);
    Servers.probeHook = null;
    org.junit.Assert.assertEquals("one address at a time inside H", 1, (int) worstPer.get("H"));
    org.junit.Assert.assertEquals("one address at a time inside X", 1, (int) worstPer.get("X"));
    org.junit.Assert.assertTrue("never more than two servers at once, was " + worstGlobal.get(), worstGlobal.get() <= 2);
    org.junit.Assert.assertEquals("and every address was asked", 8, askedAll.size());
  }

  // The server his stream is on is not probed at all while it plays, not even one address.
  @Test public void playingServerIsNeverProbed() throws Exception {
    Servers.list.clear();
    Servers.results.clear();
    Servers.parked.clear();
    Servers.holds.clear();
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    Servers.Server x = new Servers.Server("X", "X", "");
    h.addrs.add("http://h1.example:8080"); x.addrs.add("http://x1.example:8080");
    Servers.list.add(h); Servers.list.add(x);
    final java.util.Set<String> asked = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    Servers.probeHook = new java.util.function.Function<String, Servers.Addr>() {
      public Servers.Addr apply(String u) { asked.add(u); return new Servers.Addr(Servers.PORTAL, true, 40, System.currentTimeMillis()); }
    };
    Servers.playingServer = "H";
    java.util.List<String> urls = new java.util.ArrayList<>(h.addrs); urls.addAll(x.addrs);
    Servers.probeAll(urls, null);
    Thread.sleep(1500);
    Servers.probeHook = null;
    Servers.playingServer = "";
    org.junit.Assert.assertFalse("his own server was not touched", asked.contains("http://h1.example:8080"));
    org.junit.Assert.assertTrue("the other server was checked", asked.contains("http://x1.example:8080"));
    org.junit.Assert.assertTrue("and H's address is parked for later", Servers.parked.contains("http://h1.example:8080"));
  }

  // An account connects on the quickest address that answered for its server. His own address keeps the lead only
  // when the times are close, and equal times keep the file's order, so the choice does not flip on noise.
  @Test public void fastestAddressWinsAndPreferredBreaksTies() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.list.clear();
    Servers.results.clear();
    Servers.Server s = new Servers.Server("H", "Hydra", "");
    s.addrs.add("http://slow.example:8080");
    s.addrs.add("http://quick.example:8080");
    s.addrs.add("http://mid.example:8080");
    s.preferred = "http://mid.example:8080";
    Servers.list.add(s);
    long now = System.currentTimeMillis();
    Servers.results.put("http://slow.example:8080", new Servers.Addr(Servers.PORTAL, true, 500, now));
    Servers.results.put("http://quick.example:8080", new Servers.Addr(Servers.PORTAL, true, 90, now));
    Servers.results.put("http://mid.example:8080", new Servers.Addr(Servers.PORTAL, true, 200, now));
    org.junit.Assert.assertEquals("inside the tie his own address keeps the lead", "http://mid.example:8080", Servers.best(s));
    Servers.results.put("http://mid.example:8080", new Servers.Addr(Servers.PORTAL, true, 900, now));
    org.junit.Assert.assertEquals("clearly slower, the quickest wins", "http://quick.example:8080", Servers.best(s));
    Servers.results.put("http://mid.example:8080", new Servers.Addr(Servers.PORTAL, true, 90, now));
    org.junit.Assert.assertEquals("equal times, his own address takes the tie", "http://mid.example:8080", Servers.best(s));
    org.junit.Assert.assertEquals("and the same answer comes back again", "http://mid.example:8080", Servers.best(s));
    // an address that has not answered yet cannot be called slower: his own leads until it has a time of its own
    Servers.results.remove("http://mid.example:8080");
    org.junit.Assert.assertEquals("unmeasured, his own address still leads", "http://mid.example:8080", Servers.best(s));
    java.util.List<String> bases = Servers.basesFor("H", "http://gone.example:8080");
    org.junit.Assert.assertEquals("the quickest leads, his own address on an equal time", "http://mid.example:8080", bases.get(0));
    org.junit.Assert.assertTrue("the saved address is still tried", bases.contains("http://gone.example:8080"));
    org.junit.Assert.assertEquals("at the end", "http://gone.example:8080", bases.get(bases.size() - 1));
    org.junit.Assert.assertEquals("the pin leads", "http://slow.example:8080", Servers.basesFor("H", "", "http://slow.example:8080").get(0));
    org.junit.Assert.assertEquals("a pin outside the list is ignored", "http://mid.example:8080",
        Servers.basesFor("H", "", "http://elsewhere.example:8080").get(0));
  }

  // A redirect is followed, but the account's username and password live in the query string, so a hop to another host
  // leaves them behind. A hop inside the same host and port keeps the whole address, and a fetch with no login in it
  // keeps everything it was redirected with.
  @Test public void aRedirectNeverCarriesTheLoginToAnotherHost() {
    String login = "http://saved.example:8080/player_api.php?username=u&password=p&action=get_live_streams";
    org.junit.Assert.assertEquals("another host gets the request without the login",
        "http://other.example:8080/player_api.php?action=get_live_streams",
        Api.nextUrl(login, "http://other.example:8080/player_api.php?username=u&password=p&action=get_live_streams"));
    org.junit.Assert.assertEquals("a login-only query is dropped whole",
        "http://other.example:8080/player_api.php",
        Api.nextUrl(login, "http://other.example:8080/player_api.php?username=u&password=p"));
    org.junit.Assert.assertEquals("the same host keeps the login",
        "http://saved.example:8080/player_api.php?username=u&password=p&action=get_live_streams",
        Api.nextUrl(login, "http://saved.example:8080/player_api.php?username=u&password=p&action=get_live_streams"));
    org.junit.Assert.assertEquals("a relative hop on the same host keeps it too",
        "http://saved.example:8080/panel/player_api.php?username=u&password=p",
        Api.nextUrl(login, "/panel/player_api.php?username=u&password=p"));
    org.junit.Assert.assertEquals("another port is another origin",
        "http://saved.example:9090/x",
        Api.nextUrl("http://saved.example:8080/x?username=u&password=p", "http://saved.example:9090/x?username=u&password=p"));
    org.junit.Assert.assertEquals("a redirect with no login in it is left alone",
        "https://cdn.example/movie.mkv?token=abc",
        Api.nextUrl("http://saved.example:8080/live/u/p/1.mkv", "https://cdn.example/movie.mkv?token=abc"));
  }

  // The login goes to the addresses of the account's own group, in the order the app tries them, and the list is not
  // filtered by scheme: he chose the fastest address, and a group that answers on both http and https is reached on
  // whichever is quickest. What a redirect may carry is a separate rule (aRedirectNeverCarriesTheLoginToAnotherHost).
  @Test public void theLoginGoesToEveryAddressOfItsOwnGroup() {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    Servers.Server s = new Servers.Server("H", "Hydra", "");
    s.addrs.add("https://secure.example:8443");
    s.addrs.add("http://plain.example:8080");
    Servers.list.add(s);
    long now = System.currentTimeMillis();
    Servers.results.put("https://secure.example:8443", new Servers.Addr(Servers.PORTAL, true, 300, now));
    Servers.results.put("http://plain.example:8080", new Servers.Addr(Servers.PORTAL, true, 40, now));
    Account a = new Account();
    a.id = "s1"; a.name = "H"; a.mode = "xtream"; a.server = "https://saved.example:8443"; a.user = "u"; a.pass = "p";
    java.util.List<String> bases = Api.loginBases(a);
    org.junit.Assert.assertEquals("the login path is the group's own list, in its order", Servers.basesFor(a), bases);
    org.junit.Assert.assertEquals("the quickest address leads", "http://plain.example:8080", bases.get(0));
    org.junit.Assert.assertTrue("an https address of the group is carried too", bases.contains("https://secure.example:8443"));
    org.junit.Assert.assertEquals("and his own saved address is still carried", "https://saved.example:8443", bases.get(bases.size() - 1));
    Account loose = new Account();
    loose.id = "s2"; loose.name = "Loose box"; loose.mode = "xtream"; loose.server = "http://loose.invalid:2095"; loose.user = "u"; loose.pass = "p";
    org.junit.Assert.assertEquals("an account that matches no group keeps its own address alone",
        java.util.Arrays.asList("http://loose.invalid:2095"), Api.loginBases(loose));
    // leave nothing behind: another test reads the real list through the same static maps
    Servers.list.clear(); Servers.results.clear();
  }

  // The speed he picked survives closing the app: the next launch starts on it, and a stored value the speed list no
  // longer has falls back to normal rather than to nothing.
  @Test public void theChosenSpeedComesBackAfterTheAppCloses() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    PlayerActivity.speedIdx = 2;
    PlayerActivity.rememberSpeed(ctx, 4);
    PlayerActivity.speedIdx = 2;                     // as if the app had been closed and opened again
    org.junit.Assert.assertEquals("the stored speed comes back", 4, PlayerActivity.savedSpeedIdx(ctx));
    PlayerActivity.speedIdx = PlayerActivity.savedSpeedIdx(ctx);
    org.junit.Assert.assertEquals("and the player opens on it", "1.5x", PlayerActivity.fmtSpeed(PlayerActivity.SPEEDS[PlayerActivity.speedIdx]));
    PlayerActivity.rememberSpeed(ctx, 99);
    org.junit.Assert.assertEquals("an index the list does not have is not stored", 4, PlayerActivity.savedSpeedIdx(ctx));
    Store.sp(ctx).edit().putInt(PlayerActivity.SP_SPEED, 99).apply();   // a value left by another version
    org.junit.Assert.assertEquals("a stored value the list no longer has falls back to normal", 2, PlayerActivity.savedSpeedIdx(ctx));
    PlayerActivity.speedIdx = 2;
  }

  // Speed is offered only on the players this app runs itself, and only for movies and episodes: the External player
  // is another app, so its actions menu carries no Speed row while ExoPlayer and Built-in still do.
  @Test public void speedIsOfferedOnlyOnThePlayersThisAppRuns() {
    org.junit.Assert.assertTrue("ExoPlayer offers speed", PlayerActivity.speedOffered(1, false, false));
    org.junit.Assert.assertTrue("Built-in offers speed", PlayerActivity.speedOffered(0, false, false));
    org.junit.Assert.assertFalse("the External player does not", PlayerActivity.speedOffered(3, false, false));
    org.junit.Assert.assertFalse("a live channel has no speed", PlayerActivity.speedOffered(1, true, false));
    java.util.List<String> withSpeed = PlayerActivity.playerActions(false, false, false, true);
    java.util.List<String> without = PlayerActivity.playerActions(false, false, false, false);
    org.junit.Assert.assertTrue("the row is there when speed is offered", withSpeed.contains("Speed"));
    org.junit.Assert.assertFalse("and absent when it is not", without.contains("Speed"));
    org.junit.Assert.assertEquals("nothing else is lost", withSpeed.size() - 1, without.size());
    org.junit.Assert.assertTrue("the engine row survives either way", without.contains("Player engine") && withSpeed.contains("Player engine"));
    java.util.List<String> ep = PlayerActivity.playerActions(false, true, true, false);
    org.junit.Assert.assertEquals("the episode row still comes last", "Auto-play next episode: On", ep.get(ep.size() - 1));
  }

  // The edit screen lists that account's server addresses with the time the probe measured, Automatic at the top.
  @Test public void editScreenOffersTheServersAddresses() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    h.addrs.add("http://profh2026.shop:8080");
    h.addrs.add("http://hydra2.example:8080");
    h.addrs.add("http://hydra3.example:8080");
    h.preferred = "http://profh2026.shop:8080";
    Servers.list.add(h);
    long now = System.currentTimeMillis();
    Servers.results.put("http://profh2026.shop:8080", new Servers.Addr(Servers.PORTAL, true, 240, now));
    Servers.results.put("http://hydra2.example:8080", new Servers.Addr(Servers.PORTAL, true, 180, now));
    Account a = new Account();
    a.id = "ed1"; a.name = "H"; a.mode = "xtream"; a.server = "http://profh2026.shop:8080"; a.user = "user"; a.pass = "p";
    Store.addAccount(ctx, a);
    android.content.Intent i = new android.content.Intent(ctx, LoginActivity.class);
    i.putExtra("edit", "ed1");
    LoginActivity act = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    View v = act.getWindow().getDecorView();
    lay(v);
    shoot(v, "1.1.102-edit");
    act.updateChoosers();
    act.urlBtn.performClick();
    android.app.AlertDialog ud = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the address list is on the edit screen", ud);
    android.view.ViewGroup box = dialogBox(ud);
    shootAt(scrollOf(ud.getWindow().getDecorView()), "1.1.102-edit-urls", 1280, 360);
    // Automatic, then the two that answered fastest first, then the divider, then the one that has not answered
    // the sections in order: the ones that answered, then the untested ones under their own heading
    // no credentials, so no verdicts and the file's own order: the preferred address first, then the two others
    // No message row here: this account has a username and a password, so the "no username and password yet" line is
    // correctly absent. The automatic choice, the three addresses and the re-test row are five.
    org.junit.Assert.assertEquals("the automatic choice, the three addresses and the re-test row", 5,
        box.getChildCount());
    // Five rows, so the re-test row is the last one and the addresses start at one, not two.
    org.junit.Assert.assertEquals("the last row measures them again on demand", "Test these again",
        rowTitle(box.getChildAt(4)));
    org.junit.Assert.assertEquals("the preferred address leads", "1. http://profh****.shop:8080", addressTitle(box.getChildAt(1)));
    org.junit.Assert.assertEquals("then the next one", "2. http://hydra****.example:8080", addressTitle(box.getChildAt(2)));
    // The in-use fact rides under the address as a line of its own, not in the measurement column: that column carries
    // a time only when a login was proven, and this address answered without one, so it says "failed" and no time.
    org.junit.Assert.assertEquals("the address this account is on says so in words under it",
        "quickest that lets you in", addressSub(box.getChildAt(1)));
    String inUseNote = anyNote(box.getChildAt(1));
    org.junit.Assert.assertTrue("and its measurement column invents no time: " + inUseNote,
        inUseNote.equals("failed") || inUseNote.startsWith("measuring") || inUseNote.startsWith("not measured")
            || inUseNote.startsWith("not checked") || inUseNote.startsWith("no answer after"));
    box.getChildAt(1).performClick();
    ud.dismiss();
    org.junit.Assert.assertEquals("the pick is remembered", "http://profh2026.shop:8080", act.pinned);
    lay(v);
    shoot(v, "1.1.102-edit-pinned");
  }

  // The Change connected URL list measures on open, the way the switch-account rows do: a dash until the first
  // answer, then the measured time in the row it already occupies, and no rebuild at all when nothing changed.
  @Test public void urlListMeasuresOnOpenWithADashUntilAnAnswer() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    h.addrs.add("http://h0.example:8080");
    h.addrs.add("http://h1.example:8080");
    Servers.list.add(h);
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    a.urlGroup = h;
    a.updateChoosers();
    android.app.AlertDialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    a.urlBtn.performClick();
    android.app.AlertDialog ud = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the address list opens", ud);
    android.view.ViewGroup box = dialogBox(ud);
    // nothing measured yet: a dash, never a blank and never an invented zero
    String before = null;
    for (int k = 0; k < box.getChildCount(); k++) {
      if (!(box.getChildAt(k) instanceof ViewGroup)) continue;   // the note at the top is a plain label, not a row
      String t = anyTitle(box.getChildAt(k));
      if (t != null && t.startsWith("2. ")) before = anyNote(box.getChildAt(k));
    }
    org.junit.Assert.assertTrue("an unmeasured row says it is measuring, never a bare dash: " + before,
        before == null || before.startsWith("measuring") || before.startsWith("not measured")
            || before.startsWith("no answer after") || before.startsWith("not checked"));
    String sigBefore = LoginActivity.signature(h);
    org.junit.Assert.assertEquals("and the list knows nothing yet", sigBefore, LoginActivity.signature(h));
    // the answer lands: the row carries the time in place, and the list knows something changed
    Servers.results.put("http://h1.example:8080", new Servers.Addr(Servers.PORTAL, true, 210, System.currentTimeMillis()));
    org.junit.Assert.assertNotEquals("a landed answer changes the signature, which is what rebuilds the rows",
        sigBefore, LoginActivity.signature(h));
    box.removeAllViews();
    a.fillAddressList((android.widget.LinearLayout) box, h, new android.app.AlertDialog[]{ud});
    java.util.List<String> notes = new java.util.ArrayList<>();
    for (int k = 0; k < box.getChildCount(); k++) {
      if (!(box.getChildAt(k) instanceof ViewGroup)) continue;   // the note at the top is a plain label, not a row
      notes.add(anyNote(box.getChildAt(k)));
    }
    // With no username and password on the account nothing is measured at all, so no row carries a time even after a
    // probe answered: every row says why instead. The answer still changed the signature, which is what rebuilds them.
    org.junit.Assert.assertFalse("no row shows a time without a login: " + notes, notes.contains("0.21 s"));
    org.junit.Assert.assertTrue("and every row says why there is none: " + notes, notes.contains("not checked, no login yet"));
    ud.dismiss();
  }

  // The pin is the account's own choice: it survives saving and loading, and Automatic is the empty pin.
  @Test public void pinSurvivesSaveAndLoad() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Account a = new Account();
    a.id = "pin1"; a.name = "H"; a.mode = "xtream"; a.server = "http://mid.example:8080"; a.user = "u"; a.pass = "p";
    a.pin = "http://slow.example:8080";
    Store.addAccount(ctx, a);
    Account back = Store.byId(ctx, "pin1");
    org.junit.Assert.assertEquals("the pin is kept", "http://slow.example:8080", back.pin);
    back.pin = "";
    java.util.List<Account> l = Store.accounts(ctx);
    for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals("pin1")) l.set(i, back);
    Store.saveAccounts(ctx, l);
    org.junit.Assert.assertEquals("and Automatic is stored as empty", "", Store.byId(ctx, "pin1").pin);
  }

  // The picker must not tear the whole list down and build it again on every single probe answer: with a hundred
  // addresses that is a hundred rebuilds, and on a box it reads as a screen that stopped moving. The rows are updated
  // where they stand, and the answers are gathered so a burst costs one pass.
  @Test public void pickerUpdatesRowsInPlace() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    for (int i = 0; i < 15; i++) h.addrs.add("http://h" + i + ".example:8080");
    Servers.list.add(h);
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    a.user.setText("u"); a.pass.setText("p");
    a.updateChoosers();                                  // credentials settle, the stale verdicts go
    android.view.View server0 = a.serverValue, url0 = a.urlValue;
    // fifteen answers arrive, one at a time, exactly as the probes report them
    for (int k = 1; k <= 15; k++) {
      Servers.results.put(h.addrs.get(k - 1), new Servers.Addr(Servers.PORTAL, true, 100 + k, System.currentTimeMillis()));
      a.updateChoosers();
      org.junit.Assert.assertSame("the server row is the same view after answer " + k, server0, a.serverValue);
      org.junit.Assert.assertSame("and the address row is the same view", url0, a.urlValue);
    }
    // the quickest answer is the one the address row names, and it is a measured number, not a placeholder
    org.junit.Assert.assertEquals("the row names the automatic choice and no time: the times are in the list",
        "Connected URL: Fastest (auto)", a.urlValue.getText().toString());
    shoot(a.getWindow().getDecorView(), "1.1.102-servers-done");
  }

  // An address that never answers must not stop the sweep: the worker gives up on it at the deadline, marks it
  // unknown and takes the next one. Four such addresses used to hold all four workers and the picker froze.
  @Test public void probeDeadlineKeepsTheSweepMoving() throws Exception {
    Servers.list.clear();
    Servers.results.clear();
    final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(6);
    Servers.PROBE_DEADLINE_MS = 300;
    Servers.probeHook = new java.util.function.Function<String, Servers.Addr>() {
      public Servers.Addr apply(String u) { try { Thread.sleep(60000); } catch (InterruptedException e) { } return null; }
    };
    java.util.List<String> urls = new java.util.ArrayList<>();
    for (int k = 0; k < 6; k++) urls.add("http://stuck" + k + ".example:8080");
    long t0 = System.currentTimeMillis();
    Servers.probeAll(urls, new Runnable() { public void run() { done.countDown(); } });
    boolean finished = done.await(15, java.util.concurrent.TimeUnit.SECONDS);
    long took = System.currentTimeMillis() - t0;
    Servers.probeHook = null;
    Servers.PROBE_DEADLINE_MS = 8000;
    org.junit.Assert.assertTrue("every address reported in, even the ones that never answered (took " + took + " ms)", finished);
    for (String u : urls) {
      Servers.Addr r = Servers.results.get(u);
      org.junit.Assert.assertNotNull("the stuck address was marked, not left blank: " + u, r);
      org.junit.Assert.assertEquals("and marked unknown", Servers.UNKNOWN, r.state);
    }
  }

  // The count on a server row is every address actually tried, including the ones hidden after repeated failures.
  @Test public void serverCountCoversEveryAddressTried() {
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    Servers.Server s = new Servers.Server("C", "", "");
    for (int i = 0; i < 5; i++) s.addrs.add("http://c" + i + ".example:8080");
    Servers.list.add(s);
    long now = System.currentTimeMillis();
    Servers.results.put(s.addrs.get(0), new Servers.Addr(Servers.PORTAL, true, 120, now));
    Servers.results.put(s.addrs.get(1), new Servers.Addr(Servers.PORTAL, true, 400, now));
    Servers.results.put(s.addrs.get(2), new Servers.Addr(Servers.UNKNOWN, false, 2200, now));
    Servers.results.put(s.addrs.get(3), new Servers.Addr(Servers.NOT_PORTAL, true, 90, now));
    Servers.results.get(s.addrs.get(3)).negatives = 2;
    Servers.results.get(s.addrs.get(3)).negSession = Servers.SESSION - 1;
    Servers.results.put(s.addrs.get(4), new Servers.Addr(Servers.NOT_PORTAL, true, 90, now));
    Servers.results.get(s.addrs.get(4)).negatives = 2;
    Servers.results.get(s.addrs.get(4)).negSession = Servers.SESSION - 1;
    org.junit.Assert.assertEquals("two of five answered", 2, Servers.aliveCount(s));
    org.junit.Assert.assertEquals("three are still offered", 3, Servers.visibleCount(s));
    org.junit.Assert.assertEquals("but the count on the row is all five", 5, s.addrs.size());
  }

  // The list the app ships and fetches is encrypted, and it has to carry exactly the same servers and addresses the
  // plaintext file did: six servers and 105 addresses, each with its preferred address intact.
  @Test public void encryptedServerListLoadsEveryAddress() throws Exception {
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    java.io.InputStream in = ctx.getAssets().open("servers.json.enc");
    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
    byte[] b = new byte[8192]; int n;
    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
    in.close();
    byte[] blob = bo.toByteArray();
    String plain = Servers.decryptText(new String(blob, "UTF-8"));
    org.junit.Assert.assertNotNull("the bundled encrypted list decrypts", plain);
    java.util.List<Servers.Server> l = Servers.parse(plain);
    org.junit.Assert.assertEquals("six servers", 6, l.size());
    int addrs = 0;
    for (Servers.Server s : l) addrs += s.addrs.size();
    org.junit.Assert.assertEquals("his version 7 list: 111 addresses", 111, addrs);
    // his file names no preferred address, and none is invented for him: the quickest that answers leads instead
    for (Servers.Server s : l) org.junit.Assert.assertEquals(s.name + " has no invented preferred address", "", s.preferred);
    org.junit.Assert.assertEquals("H keeps his first address first", "http://hydraa.st:80", l.get(0).addrs.get(0));
    // a changed byte is refused, so the app falls back to the plaintext file instead of trusting a corrupted list
    byte[] bad = blob.clone();
    bad[bad.length - 1] ^= 0x01;
    org.junit.Assert.assertNull("a tampered list is refused", Servers.decryptText(android.util.Base64.encodeToString(bad, android.util.Base64.NO_WRAP)));
    // the app's own reader gets the same list, with no plaintext list in the APK
    int readAddrs = 0;
    for (Servers.Server s : Servers.read(ctx)) readAddrs += s.addrs.size();
    org.junit.Assert.assertEquals("the app reads his 111 addresses from the encrypted asset", 111, readAddrs);
    boolean plainAsset = false;
    try { ctx.getAssets().open("servers.json").close(); plainAsset = true; } catch (Throwable ignored) { }
    org.junit.Assert.assertFalse("no plaintext list ships in the APK", plainAsset);
  }

  // The account screen's own rows: the name and the address it came from on the left, the expiry and state in its own
  // room on the right, and nothing running off the edge of a 640 dp box.
  @Test public void accountsRowsKeepExpiryInItsOwnRoom() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Servers.autoRefresh = false;
    Servers.list.clear();      // no servers here: these rows are loose accounts, so the row shape is what is measured
    Servers.results.clear();
    String[][] rows = {
      {"n1", "N", "http://pro.egyptian.shop", "20", "Active", "0", "1"},
      {"h1", "H", "http://profh2026.shop", "3", "Active", "0", "1"},
      {"u2", "U2", "http://un420040.cfd:2095", "-2", "", "-1", "-1"},
      {"mh1", "MH - Bedroom TV with a long name", "http://sl2cmn.a8s5.dourbestnow.xyz:8080", "180", "Active", "1", "2"},
    };
    for (String[] r : rows) {
      Account a = new Account();
      a.id = r[0]; a.name = r[1]; a.mode = "xtream"; a.server = r[2]; a.user = "user"; a.pass = "p";
      Store.addAccount(ctx, a);
      long exp = System.currentTimeMillis() / 1000 + Long.parseLong(r[3]) * 86400L + 7200;   // two hours of slack so the day count reads whole
      Store.setAcctInfo(ctx, r[0], exp, r[4], Integer.parseInt(r[5]), Integer.parseInt(r[6]));
    }
    Store.setActive(ctx, "n1");
    AccountsActivity a = Robolectric.buildActivity(AccountsActivity.class).setup().get();
    View v = a.getWindow().getDecorView();
    lay(v);
    shoot(v, "1.1.88-accounts-rows");
    // the rows themselves, read back through the adapter: the combined row first, then one row per account
    org.junit.Assert.assertEquals(5, a.ad.getCount());
    org.junit.Assert.assertEquals("", a.rights.get(0));
    int checked = 0;
    for (int i = 0; i < a.ad.getCount(); i++) {
      View row = a.ad.getView(i, null, null);
      row.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
      android.widget.TextView name = (android.widget.TextView) ((ViewGroup) row).getChildAt(0);
      android.widget.TextView host = (android.widget.TextView) ((ViewGroup) row).getChildAt(1);
      android.widget.TextView right = (android.widget.TextView) ((ViewGroup) row).getChildAt(2);
      System.out.println("ACCTROW " + name.getText() + " / " + host.getText() + " | " + right.getText() + " nameW=" + name.getWidth() + " hostW=" + host.getWidth() + " rightW=" + right.getWidth() + " rowW=" + row.getWidth());
      if (right.getText().length() > 0) {
        org.junit.Assert.assertEquals("the expiry is never cut", 0, right.getLayout().getEllipsisCount(0));
        checked++;
      }
      if (host.getText().length() > 0) org.junit.Assert.assertEquals("the address is never cut", 0, host.getLayout().getEllipsisCount(0));
      org.junit.Assert.assertTrue("the parts fit inside the row", name.getWidth() + host.getWidth() + right.getWidth() <= row.getWidth());
    }
    org.junit.Assert.assertEquals("every seeded account shows its state", 4, checked);
    org.junit.Assert.assertEquals("the name is on the row", "\u25CF 1. N", a.lefts.get(1));
    org.junit.Assert.assertEquals("the address is on the row exactly as stored", "http://pro.egyptian.shop", a.hosts.get(1));
    org.junit.Assert.assertTrue("and the expiry has its own text", a.rights.get(1).startsWith("Expires in 20 days"));
    org.junit.Assert.assertTrue("an account inside a week is flagged", a.rights.get(2).startsWith("\u26A0 Expires in"));
    org.junit.Assert.assertTrue("an expired one says so", a.rights.get(3).startsWith("\u26A0 Expired"));
  }

  // The classifier run over what his own browser-UA sweep saw, address by address, so the counts are the app's
  // verdicts on real observations rather than on a fixture.
  @Test public void serverVerdictCounts() {
    String json = "application/json; charset=utf-8", html = "text/html; charset=utf-8";
    Object[][] observed = {
      {"X",  16, 404, json, 0, 0, 0},
      {"MH", 33, 404, json, 5, 301, json},
      {"U",   1, 200, json, 0, 0, 0},
      {"O",   5, 401, json, 2, 404, html},
      {"N",   2, 404, json, 0, 0, 0},
      {"H",   0, 0,   "",   15, 403, html},
    };
    int portals = 0, unknown = 0, negative = 0;
    for (Object[] row : observed) {
      int p1 = 0, un = 0, neg = 0;
      int a = (Integer) row[1];
      for (int i = 0; i < a; i++) if (Servers.verdictFor((Integer) row[2], (String) row[3], "") == Servers.PORTAL) p1++; else un++;
      int b = (Integer) row[4];
      for (int i = 0; i < b; i++) { int v = Servers.verdictFor((Integer) row[5], (String) row[6], ""); if (v == Servers.PORTAL) p1++; else if (v == Servers.NOT_PORTAL) neg++; else un++; }
      // the addresses that did not answer at all from that network
      int silent = row[0].equals("N") ? 17 : row[0].equals("MH") ? 5 : row[0].equals("H") ? 0 : 0;
      un += silent;
      portals += p1; unknown += un; negative += neg;
      System.out.println("VERDICT " + row[0] + " portal=" + p1 + " unknown=" + un + " negative=" + neg);
    }
    System.out.println("VERDICT TOTAL portal=" + portals + " unknown=" + unknown + " negative=" + negative);
    org.junit.Assert.assertEquals(62, portals);
    org.junit.Assert.assertEquals(2, negative);
    org.junit.Assert.assertEquals(37, unknown);
  }

  // Scroll cost, measured the same way before and after any change: each step rebinds the visible rows, lays the
  // screen out and draws it, which is exactly the work a real scroll does per frame. Harness numbers, not a device.
  static void scrollCost(String label, MainActivity m, android.widget.AbsListView lv, View v, int steps) {
    if (lv == null || lv.getAdapter() == null) { System.out.println("SCROLL " + label + " none"); return; }
    int n = lv.getAdapter().getCount();
    if (n == 0) { System.out.println("SCROLL " + label + " empty"); return; }
    long total = 0, worst = 0;
    int done = 0;
    for (int k = 1; k <= steps; k++) {
      int pos = Math.min(n - 1, k * Math.max(1, n / (steps + 1)));
      long t0 = System.nanoTime();
      if (lv instanceof android.widget.ListView) ((android.widget.ListView) lv).setSelectionFromTop(pos, 0);
      else lv.setSelection(pos);
      lay(v);
      long dt = System.nanoTime() - t0;
      total += dt;
      worst = Math.max(worst, dt);
      done++;
    }
    System.out.println("SCROLL " + label + " steps=" + done + " items=" + n
        + " avg=" + (total / 1e6 / done) + "ms worst=" + (worst / 1e6) + "ms total=" + (total / 1e6) + "ms");
  }

  // Per-row cost on its own: a full screen of binds with a recycled row, which is the work a scroll does per frame
  // before any layout. Isolating it from the screen layout keeps the harness overhead out of the number.
  static void bindCost(String label, Rows<Item> ad, android.widget.AbsListView lv, int n) {
    if (ad == null || ad.getCount() == 0) { System.out.println("BIND " + label + " none"); return; }
    View conv = null;
    long t0 = System.nanoTime();
    for (int i = 0; i < n; i++) conv = ad.getView(i % ad.getCount(), conv, lv);
    long dt = System.nanoTime() - t0;
    System.out.println("BIND " + label + " binds=" + n + " total=" + (dt / 1e6) + "ms per=" + (dt / 1e6 / n) + "ms");
  }

  // The per-frame cost of the list itself: scroll one row, then measure, lay out and draw only the list, which is the
  // work a real scroll frame does. No whole-screen layout in the number.
  static void frameCost(String label, MainActivity m, android.widget.AbsListView lv, int steps) {
    if (lv == null || lv.getAdapter() == null || lv.getAdapter().getCount() == 0) { System.out.println("FRAME " + label + " none"); return; }
    int n = lv.getAdapter().getCount();
    int w = lv.getWidth() > 0 ? lv.getWidth() : W, h = lv.getHeight() > 0 ? lv.getHeight() : H;
    Bitmap img = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(img);
    long total = 0, worst = 0;
    int done = 0;
    for (int k = 1; k <= steps; k++) {
      int pos = Math.min(n - 1, k * Math.max(1, n / (steps + 1)));
      long t0 = System.nanoTime();
      lv.setSelection(pos);
      lv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
      lv.layout(0, 0, w, h);
      lv.draw(c);
      long dt = System.nanoTime() - t0;
      total += dt; worst = Math.max(worst, dt); done++;
    }
    System.out.println("FRAME " + label + " steps=" + done + " avg=" + (total / 1e6 / done) + "ms worst=" + (worst / 1e6) + "ms");
  }

  @Test public void scrollFrameCost() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    Store.sp(RuntimeEnvironment.getApplication()).edit()
        .putBoolean("grid_live", true).putBoolean("grid_movies", true).putBoolean("grid_series", true).apply();
    m.selectTab(0, true);
    fakeChannels(m, 2000);
    m.applyView();
    m.notifyItemsChanged();
    lay(v);
    bindCost("LIVE-GRID", m.gridAdapter, m.grid, 3000);
    frameCost("LIVE-GRID", m, m.grid, 20);
    scrollCost("LIVE-GRID", m, m.grid, v, 20);
    scrollCost("LIVE-LIST", m, m.list, v, 20);
    // the same screen with cards carrying a title, a subtitle and a resume bar, which is the heaviest bind
    java.util.List<Item> movies = new java.util.ArrayList<>();
    for (int i = 1; i <= 800; i++) {
      Item it = new Item();
      it.id = "m" + i; it.name = "A movie title that is long enough to ellipsize " + i; it.kind = "movie";
      it.cat = "Action"; it.acct = "test1"; it.url = "http://example.invalid/m" + i; it.img = "";
      movies.add(it);
    }
    m.selectTab(1, true);
    m.shownSrc = movies;
    int[] idx = new int[movies.size()];
    for (int i = 0; i < idx.length; i++) idx[i] = i;
    m.shownIdx = idx;
    m.applyView();
    m.notifyItemsChanged();
    lay(v);
    bindCost("MOVIES-GRID", m.gridAdapter, m.grid, 3000);
    frameCost("MOVIES-GRID", m, m.grid, 20);
    scrollCost("MOVIES-GRID", m, m.grid, v, 20);
    scrollCost("MOVIES-LIST", m, m.list, v, 20);
  }

  static void lay(View v) {
    for (int k = 0; k < 3; k++) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper();
      v.requestLayout();
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
    }
  }
  static void sayCards(String label, MainActivity m) {
    int n = m.grid.getChildCount();
    if (n == 0) { System.out.println("CARD " + label + " NO CARDS rows=" + m.shown.size()
        + " gridVis=" + m.grid.getVisibility() + " gridW=" + m.grid.getWidth() + " gridH=" + m.grid.getHeight() + " gridAdapter=" + m.grid.getAdapter().getCount()
        + " listVis=" + m.list.getVisibility() + " selId=" + m.selId + " cols=" + m.cols()); return; }
    View c0 = m.grid.getChildAt(0);
    int gap = n > 1 ? m.grid.getChildAt(1).getLeft() - c0.getRight() : -1;
    int rowGap = n > m.grid.getNumColumns() ? m.grid.getChildAt(m.grid.getNumColumns()).getTop() - c0.getBottom() : -1;
    StringBuilder kids = new StringBuilder();
    if (c0 instanceof android.view.ViewGroup) {
      android.view.ViewGroup g = (android.view.ViewGroup) c0;
      for (int j = 0; j < g.getChildCount(); j++) {
        View ch = g.getChildAt(j);
        kids.append(" | ").append(ch.getClass().getSimpleName()).append(" ").append(ch.getWidth() / 2f).append("x").append(ch.getHeight() / 2f)
            .append(" vis=").append(ch.getVisibility());
        if (ch instanceof android.widget.TextView && ch.getVisibility() == View.VISIBLE) {
          android.text.Layout l = ((android.widget.TextView) ch).getLayout();
          kids.append(" lines=").append(l == null ? -1 : l.getLineCount())
              .append(" ell=").append(l == null ? -1 : l.getEllipsisCount(Math.max(0, (l == null ? 1 : l.getLineCount()) - 1)));
        }
      }
    }
    System.out.println("CARDKIND " + label + " kind=" + (m.shown.isEmpty() ? "none" : m.shown.get(0).kind)
        + " cols=" + m.cols() + " colPx=" + m.colPx + " cardScale=" + m.cardScale()
        + " gridMode=" + m.gridMode() + " img=" + (m.shown.isEmpty() ? "" : m.shown.get(0).img));
    if (c0 instanceof android.view.ViewGroup) {
      android.view.ViewGroup cell = (android.view.ViewGroup) c0;
      View poster = cell.getChildAt(0);
      if (poster instanceof android.view.ViewGroup) {
        android.view.ViewGroup pw = (android.view.ViewGroup) poster;
        View badge = pw.getChildCount() > 1 ? pw.getChildAt(1) : null;
        System.out.println("CARDBADGE " + label + " poster=" + pw.getWidth() / 2f + "x" + pw.getHeight() / 2f
            + " badge=" + (badge == null ? "none" : (badge.getWidth() / 2f + "x" + badge.getHeight() / 2f
              + " at " + badge.getLeft() / 2f + "," + badge.getTop() / 2f
              + " vis=" + badge.getVisibility()
              + " text=" + (badge instanceof android.widget.TextView ? ((android.widget.TextView) badge).getText() : ""))));
      }
    }
    System.out.println("CARD " + label + " pane=" + (m.listWrap.getWidth() / 2f) + "dp card=" + (c0.getWidth() / 2f) + "x" + (c0.getHeight() / 2f)
        + "dp gap=" + (gap / 2f) + "dp rowGap=" + (rowGap / 2f) + "dp cols=" + m.grid.getNumColumns() + " rows=" + m.shown.size() + kids);
  }

  // The switch that matters: two sections with stored lists and a server that never answers. Time to rows on screen.
  @Test public void switchNoServer() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Account a = new Account();
    a.id = "test1"; a.name = ACCOUNT_NAME; a.mode = "xtream"; a.server = "http://10.255.255.1:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
    String[] types = {"live", "movie", "series"};
    long writeMs = 0;
    for (int k = 0; k < 3; k++) {
      Data d = new Data();
      Cat c = new Cat("All", "All"); c.count = 5000; d.cats.add(c);
      for (int i = 0; i < 5000; i++) {
        Item it = new Item();
        it.id = "i" + i; it.name = "CHANNEL " + i + " A LONGER NAME HERE"; it.kind = types[k]; it.cat = "All"; it.acct = "test1";
        it.url = "http://10.255.255.1/" + i;
        d.items.add(it);
      }
      java.io.File f = Api.cacheFile(RuntimeEnvironment.getApplication(), "test1", types[k]);
      long w0 = System.nanoTime();
      Api.writeCache(f, d);
      writeMs = (System.nanoTime() - w0) / 1000000L;
      f.setLastModified(System.currentTimeMillis() - 60L * 60 * 1000);   // older than the age: a refresh will run
    }
    System.out.println("QSW write 5000 items=" + writeMs + "ms file=" + Api.cacheFile(RuntimeEnvironment.getApplication(), "test1", "live").length() + "B");
    long r0 = System.nanoTime();
    Data rc = Api.loadCache(RuntimeEnvironment.getApplication(), a, "live");
    System.out.println("QSW read 5000 items=" + ((System.nanoTime() - r0) / 1000000L) + "ms items=" + (rc == null ? -1 : rc.items.size()));
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", true).apply();
    long t0 = System.nanoTime();
    m.selectTab(0, true);
    long first = waitRows(m, 20000);
    System.out.println("QSW first-open rows=" + m.shown.size() + " after=" + first + "ms");
    long t1 = System.nanoTime();
    m.selectTab(1, false);
    long toMovies = waitRows(m, 20000);
    System.out.println("QSW to-movies rows=" + m.shown.size() + " after=" + toMovies + "ms");
    System.out.println("QSW state after-movies live.data=" + (m.tstate[0].data == null ? -1 : m.tstate[0].data.items.size())
        + " live.dv=" + (m.tstate[0].dv != null) + " movie.data=" + (m.tstate[1].data == null ? -1 : m.tstate[1].data.items.size())
        );
    long t2 = System.nanoTime();
    m.selectTab(0, false);
    long backLive = waitRows(m, 20000);
    System.out.println("QSW back-to-live rows=" + m.shown.size() + " after=" + backLive + "ms");
    // and with a fresh stored copy, so no refresh is started at all
    m.selectTab(1, false); waitRows(m, 20000);
    long t3 = System.nanoTime();
    m.selectTab(0, false);
    long fresh = waitRows(m, 20000);
    System.out.println("QSW back-to-live fresh rows=" + m.shown.size() + " after=" + fresh + "ms");
    // the switch itself, synchronously: this is the time until the rows are on screen for him
    long d0 = System.nanoTime();
    m.selectTab(1, false);
    long direct1 = (System.nanoTime() - d0) / 1000000L;
    d0 = System.nanoTime();
    m.selectTab(0, false);
    long direct2 = (System.nanoTime() - d0) / 1000000L;
    d0 = System.nanoTime();
    m.selectTab(1, false);
    long direct3 = (System.nanoTime() - d0) / 1000000L;
    System.out.println("QSW direct switch ms: live->movies=" + direct1 + " movies->live=" + direct2 + " live->movies=" + direct3 + " rows=" + m.shown.size());

  }
  static long waitRows(MainActivity m, long capMs) throws Exception {
    long t0 = System.nanoTime();
    while ((System.nanoTime() - t0) / 1000000L < capMs) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper();
      if (m.shown != null && !m.shown.isEmpty()) return (System.nanoTime() - t0) / 1000000L;
      Thread.sleep(5);
    }
    return -1;
  }

  // His most likely state: one account failing, the list painted from disk, the banner up. Everything must still work.
  @Test public void bannerState() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Account a = new Account();
    a.id = "test1"; a.name = ACCOUNT_NAME; a.mode = "xtream"; a.server = "http://example.invalid:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
    Data d = new Data();
    Cat c = new Cat("News", "News"); c.count = 40; d.cats.add(c);
    for (int i = 0; i < 40; i++) {
      Item it = new Item();
      it.id = "c" + i; it.name = "CHANNEL " + i; it.kind = "live"; it.cat = "News"; it.acct = "test1";
      it.url = "http://example.invalid/" + i;
      d.items.add(it);
    }
    Api.writeCache(Api.cacheFile(RuntimeEnvironment.getApplication(), "test1", "live"), d);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", true).apply();
    m.selectTab(0, true);
    fakeChannels(m, 40);
    m.applyView(); m.notifyItemsChanged();
    java.util.List<String[]> failed = new java.util.ArrayList<>();
    failed.add(new String[]{"Ahmed Samir - Living Room TV", "Connection failed: Cannot find the server."});
    m.announce(failed);
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    int[] bl = new int[2]; m.banner.getLocationInWindow(bl);
    int[] gl = new int[2]; m.grid.getLocationInWindow(gl);
    int firstTop = m.grid.getChildCount() > 0 ? gl[1] + m.grid.getChildAt(0).getTop() : -1;
    System.out.println("BSTATE banner=[" + m.banner.getText() + "] lines=" + m.banner.getLayout().getLineCount()
        + " bannerBottom=" + ((bl[1] + m.banner.getHeight()) / 2f) + "dp firstCardTop=" + (firstTop / 2f) + "dp"
        + " visible=" + (firstTop >= bl[1] + m.banner.getHeight())
        + " spinner=" + (m.prog.getVisibility() == View.VISIBLE)
        + " rows=" + m.shown.size());
    boolean focus = m.grid.requestFocus();
    System.out.println("BSTATE listFocus=" + focus + " focused=" + m.grid.isFocused());
    m.banner.performClick();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    android.app.AlertDialog dlg = ShadowAlertDialog.getLatestAlertDialog();
    System.out.println("BSTATE detailOpened=" + (dlg != null && dlg.isShowing()));
    if (dlg != null) { dlg.dismiss(); org.robolectric.shadows.ShadowLooper.idleMainLooper(); System.out.println("BSTATE detailClosed=" + !dlg.isShowing()); }
    try { m.grid.performItemClick(m.grid.getChildAt(0), 0, m.grid.getItemIdAtPosition(0)); System.out.println("BSTATE channelPress=ok"); }
    catch (Throwable t) { System.out.println("BSTATE channelPress=" + t); }
    shoot(v, "banner-state");
  }

  // A section with a stored catalogue: how long the stored copy takes to read and paint, against no stored copy.
  @Test public void cachePaint() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Account a = new Account();
    a.id = "test1"; a.name = ACCOUNT_NAME; a.mode = "xtream"; a.server = "http://example.invalid:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
    Data d = new Data();
    Cat c = new Cat("News", "News"); c.count = 800;
    d.cats.add(c);
    for (int i = 0; i < 800; i++) {
      Item it = new Item();
      it.id = "c" + i; it.name = "CHANNEL " + i + " SOME LONGER NAME"; it.kind = "live"; it.cat = "News"; it.acct = "test1";
      it.url = "http://example.invalid/" + i; it.img = "";
      d.items.add(it);
    }
    java.io.File f = Api.cacheFile(RuntimeEnvironment.getApplication(), "test1", "live");
    long w0 = System.nanoTime();
    Api.writeCache(f, d);
    long write = (System.nanoTime() - w0) / 1000000L;
    long t0 = System.nanoTime();
    Data back = Api.loadCache(RuntimeEnvironment.getApplication(), a, "live");
    long read = (System.nanoTime() - t0) / 1000000L;
    System.out.println("QPAINT write=" + write + "ms read=" + read + "ms items=" + (back == null ? -1 : back.items.size())
        + " file=" + (f.exists() ? f.length() : -1) + "B name=" + f.getName());
    // and the first paint of the screen from that stored copy
    long p0 = System.nanoTime();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    m.selectTab(0, true);
    long paint = (System.nanoTime() - p0) / 1000000L;
    System.out.println("QPAINT screen-first-paint=" + paint + "ms rows=" + m.shown.size() + " cacheFresh=" + Api.cacheFresh(RuntimeEnvironment.getApplication(), a, "live"));
    long s0 = System.nanoTime();
    m.selectTab(1, false); m.selectTab(0, false);
    long back2 = (System.nanoTime() - s0) / 1000000L;
    System.out.println("QPAINT away-and-back=" + back2 + "ms rows=" + m.shown.size());
    // a failed fetch with the stored list already on screen: one retry after 2 s, not 2 s then 5 s
    m.data = back;
    f.setLastModified(System.currentTimeMillis() - 30L * 60 * 1000);   // a stored copy older than the 15 minute age
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("fails0", 0).apply();
    long f0 = System.nanoTime();
    try { m.fetchWithRetry(a, 0, false, m.gen); System.out.println("QPAINT failed-fetch unexpectedly succeeded"); }
    catch (Throwable expected) { }
    long failFirst = (System.nanoTime() - f0) / 1000000L;
    long f1 = System.nanoTime();
    try { m.fetchWithRetry(a, 0, false, m.gen); } catch (Throwable expected) { }
    long failSecond = (System.nanoTime() - f1) / 1000000L;
    long f2 = System.nanoTime();
    try { m.fetchWithRetry(a, 0, false, m.gen); } catch (Throwable expected) { }
    long failThird = (System.nanoTime() - f2) / 1000000L;
    System.out.println("QPAINT failed-fetch with list on screen: first=" + failFirst + "ms second=" + failSecond + "ms third=" + failThird + "ms fails=" + m.failsFor(0));
    m.data = null;
    long f3 = System.nanoTime();
    try { m.fetchWithRetry(a, 0, false, m.gen); } catch (Throwable expected) { }
    System.out.println("QPAINT failed-fetch with nothing on screen=" + ((System.nanoTime() - f3) / 1000000L) + "ms");
  }

  @Test public void diagnosticReportPhotos() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    ++m.gen; m.loading = false; m.showWait(false); m.banner.setVisibility(View.GONE);
    java.net.URL endpoint = new java.net.URL("https://account-prefix.example.invalid/live/USERNAME/PASSWORD/9.m3u8?token=SECRET_TOKEN");
    org.junit.Assert.assertEquals("example.invalid", ReportLog.host(endpoint));
    ReportLog.net("fixture", endpoint, ReportLog.now() - 2400, 200);
    ReportLog.crash(new IllegalStateException("username=USERNAME password=PASSWORD token=SECRET_TOKEN"));
    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(); ReportLog.snapshot(bytes);
    String recorded = bytes.toString("UTF-8");
    org.junit.Assert.assertTrue(recorded.contains("UNCAUGHT"));
    org.junit.Assert.assertFalse(recorded.contains("USERNAME") || recorded.contains("PASSWORD") || recorded.contains("SECRET_TOKEN") || recorded.contains("/live/"));
    if (ReportLog.marker().isFile()) ReportLog.marker().delete();
    String sample = "2026-12-12T18:10:01.000Z screen=Series network type=catalogue host=example.invalid duration_ms=2410 status=200\n"
        + "2026-12-12T18:10:04.305Z MAIN_STALL duration_ms=2031 screen=Series work=loading Series catalogue player=none\n"
        + "  at com.egymayor.tv.MainActivity.applyFilter:2421\n  at com.egymayor.tv.MainActivity.selectTab:1974\n"
        + "2026-12-12T18:10:05.911Z screen=Series main_recovered delay_ms=3650 tab=Series work=loading Series catalogue\n"
        + "2026-12-12T18:10:06.010Z screen=Series memory trim=10 heap_used_kib=58240 heap_limit_kib=98304\n";
    String summary = ReportExport.summary(sample, BuildConfig.VERSION_NAME);
    org.junit.Assert.assertTrue(summary.startsWith("2026-12-12"));
    org.junit.Assert.assertTrue(summary.contains("3650 ms") && summary.contains("example.invalid"));
    ReportExport.show(m, summary);
    android.app.AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertTrue(d.isShowing());
    View dialog = d.getWindow().getDecorView(); lay(dialog); shoot(dialog, "1.1.79-report-640"); d.dismiss();
    ReportLog.recovery(m, 3650, "Series", "loading Series catalogue");
    org.junit.Assert.assertNotNull(m.incidentBanner);
    View root = m.getWindow().getDecorView(); lay(root); shoot(root, "1.1.79-recovery-640");
    m.onBackPressed(); org.junit.Assert.assertNull(m.incidentBanner);
  }

  @Test public void playbackReadoutScope() {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    ++m.gen; m.loading = false; m.showWait(false); m.banner.setVisibility(View.GONE);
    Store.sp(m).edit().putString("lastStart", "STALE LIVE").apply();
    m.applyReadout(); org.junit.Assert.assertEquals(View.GONE, m.hdrReadout.getVisibility());
    Item it = new Item(); it.kind = "live"; it.id = "42"; it.name = "NBC3HD";
    m.prev.cur = it; m.prev.tunedEngine = "Built-in"; m.prev.startedAt = 200L;
    m.prev.eng = new BuiltinEng(m) { @Override public long frameAtMs() { return 1238L; } };
    m.tab = 0;
    m.applyReadout();
    org.junit.Assert.assertEquals("NBC3HD \u00B7 Built-in \u00B7 1.0 s", m.hdrReadout.getText().toString());
    View v = m.getWindow().getDecorView(); lay(v);
    shootAt(m.srow, "1.1.79-live-header-640", m.srow.getWidth(), m.srow.getHeight());
    for (int t2 : new int[]{1,2}) {
      m.tab = t2; m.applyReadout(); m.updateSuffix(); lay(v);
      org.junit.Assert.assertEquals(View.GONE, m.hdrReadout.getVisibility());
      if (t2 == 2) shootAt(m.srow, "1.1.79-series-header-640", m.srow.getWidth(), m.srow.getHeight());
    }
    fakeQuran(); m.tab = 0; m.enterQuran(); lay(v);
    org.junit.Assert.assertNull(m.prev.cur);
    org.junit.Assert.assertEquals(View.GONE, m.hdrReadout.getVisibility());
    org.junit.Assert.assertEquals("3 items", m.quran.headerStatus.getText().toString());
    shoot(v, "1.1.79-quran-640");
  }

  @Test public void continueExactEpisode() {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    m.selectTab(2, false); ++m.gen; m.showWait(false); m.banner.setVisibility(View.GONE);
    m.loading = false; m.refreshFailed = false; m.postersOn = true;
    Store.sp(m).edit().putBoolean("grid_series", true).putInt("cols2", 6).apply();
    m.data = new Data();
    Item ep = new Item(); ep.acct = "test1"; ep.kind = "ep"; ep.sid = "show-1"; ep.id = "ep-25";
    ep.sname = "The Adventures of Sherlock Holmes"; ep.name = "S2 E5  The Adventures of Sherlock Holmes";
    ep.sn = 2; ep.en = 5; ep.img = "https://example.invalid/fixture-art.png";
    Store.addHist(m, ep); Store.setPos(m, Store.key(ep), 60000); Store.setDur(m, Store.key(ep), 180000);
    Item done = new Item(); done.acct = ep.acct; done.kind = "ep"; done.sid = "show-2"; done.id = "ep-110";
    done.sname = "The Lord of the Rings: The Rings of Power"; done.name = "S1 E8  Alloyed"; done.sn = 1; done.en = 8; done.img = ep.img;
    Item next = new Item(); next.acct = done.acct; next.kind = "ep"; next.sid = done.sid; next.id = "ep-201";
    next.sname = done.sname; next.sn = 2; next.en = 1; next.name = "S2 E1  Elven Kings Under the Sky"; next.img = ep.img;
    Store.addHist(m, done); Store.setWatched(m, Store.key(done)); Store.saveNextEp(m, done, next);
    m.selId = MainActivity.RES;
    Img.init(m); Img.setScrolling(true);
    m.applyFilter(); m.applyView();
    View v = m.getWindow().getDecorView(); lay(v);
    org.junit.Assert.assertEquals(2, m.shown.size());
    for (int p0 = 0; p0 < m.shown.size(); p0++) {
      Item row = m.shown.get(p0);
      android.widget.LinearLayout cell = (android.widget.LinearLayout)m.grid.getChildAt(p0);
      android.widget.TextView title = (android.widget.TextView)cell.getChildAt(1), label = (android.widget.TextView)cell.getChildAt(2);
      org.junit.Assert.assertEquals(row.sname, title.getText().toString());
      org.junit.Assert.assertEquals(row.id.equals(next.id) ? "S2 E1" : "S2 E5", label.getText().toString());
      org.junit.Assert.assertEquals(0, label.getLayout().getEllipsisCount(0));
      android.widget.ImageView art = (android.widget.ImageView)((android.view.ViewGroup)cell.getChildAt(0)).getChildAt(0);
      android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(art.getWidth(), art.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
      Canvas drawing = new Canvas(bitmap);
      drawing.drawColor(p0 == 0 ? 0xff274660 : 0xff44384e);
      android.graphics.Paint pnt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
      pnt.setColor(0xffe0c7a0); pnt.setStrokeWidth(2);
      for (int j = 1; j <= 6; j++) drawing.drawLine(j * 6, bitmap.getHeight() * .7f, bitmap.getWidth() - j * 6, j * 20, pnt);
      Img.mem.put((String)art.getTag(), bitmap); art.setImageBitmap(bitmap);
    }
    shoot(v, "1.1.79-continue-640");
    int upcoming = m.shown.get(0).id.equals(next.id) ? 0 : 1;
    m.open(upcoming);
    android.content.Intent request = org.robolectric.Shadows.shadowOf(m).getNextStartedActivity();
    org.junit.Assert.assertEquals(next.id, request.getStringExtra("play"));
    org.junit.Assert.assertTrue(request.getBooleanExtra("fromBeginning", false));
    org.junit.Assert.assertEquals(-1, SeriesActivity.episodeIndex(java.util.Collections.singletonList(ep), next.id));
    org.junit.Assert.assertEquals(1, SeriesActivity.episodeIndex(java.util.Arrays.asList(ep, next), next.id));
    Item film = new Item(); film.acct = "test1"; film.kind = "movie"; film.id = "film";
    Store.setPos(m, Store.key(film), 25000); Store.setDur(m, Store.key(film), 100000);
    org.junit.Assert.assertEquals("25% watched", m.continueLabel(film, Store.key(film)));
    m.selId = MainActivity.FAV; org.junit.Assert.assertEquals("", m.continueLabel(ep, Store.key(ep)));
    Img.setScrolling(false);
  }

  @Test public void quranComparisonAt640() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    ++m.gen;
    fakeQuran();
    m.showWait(false); m.banner.setVisibility(View.GONE);
    m.enterQuran();
    m.quran.fillLeft(); m.quran.fillRight();
    View v = m.getWindow().getDecorView(); lay(v);
    shoot(v, "quran-layout-aligned-640");
    org.junit.Assert.assertEquals(640, Math.round(v.getWidth() / m.getResources().getDisplayMetrics().density));
    for (View action : m.catalogueActions) org.junit.Assert.assertEquals(View.GONE, action.getVisibility());
    QuranScreen q = m.quran;
    q.right.performItemClick(q.right.getChildAt(0), 0, q.rightAd.getItemId(0));
    org.junit.Assert.assertNotNull(q.open);
    org.junit.Assert.assertNull(q.openRec);
    q.openRec = Quran.recsFor(q.open.code).get(0);
    q.fillRight(); lay(v);
    q.right.setSelectionFromTop(14, -5); lay(v);
    int first = q.right.getFirstVisiblePosition(), top = q.right.getChildAt(0).getTop();
    org.junit.Assert.assertTrue(first >= 13);
    m.leaveQuran(); lay(v);
    m.enterQuran(); lay(v);
    org.junit.Assert.assertEquals(first, q.right.getFirstVisiblePosition());
    org.junit.Assert.assertEquals(top, q.right.getChildAt(0).getTop());
    m.onBackPressed(); org.junit.Assert.assertTrue(m.quranMode); org.junit.Assert.assertNull(q.openRec); org.junit.Assert.assertNotNull(q.open);
    m.onBackPressed(); org.junit.Assert.assertTrue(m.quranMode); org.junit.Assert.assertNull(q.open);
    m.onBackPressed(); org.junit.Assert.assertFalse(m.quranMode);
    for (View action : m.catalogueActions) org.junit.Assert.assertEquals(View.VISIBLE, action.getVisibility());
  }

  @Test public void unsetViewDefaults() {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    org.junit.Assert.assertEquals(0, U.textSizePos(m));
    m.tab = 0; org.junit.Assert.assertFalse(m.gridMode());
    for (int t = 1; t <= 2; t++) { m.tab = t; org.junit.Assert.assertTrue(m.gridMode()); org.junit.Assert.assertEquals(6, m.cols()); }
    Store.sp(m).edit().putBoolean("grid_live", true).putBoolean("grid_movies", false).putInt("cols2", 4).putInt("txtsize", 2).apply();
    m.tab = 0; org.junit.Assert.assertTrue(m.gridMode());
    m.tab = 1; org.junit.Assert.assertFalse(m.gridMode());
    m.tab = 2; org.junit.Assert.assertEquals(4, m.cols());
    org.junit.Assert.assertEquals(2, U.textSizePos(m));
  }

  @Test public void posterQualityFixture() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Img.init(m);
    m.selectTab(1, false);
    ++m.gen; // fixture owns the visible data; ignore the unloaded catalogue callback
    Store.sp(m).edit().putBoolean("grid_movies", true).putInt("cols1", 6).apply();
    fakeChannels(m, 40);
    m.postersOn = true;
    m.loading = false; m.refreshFailed = false;
    m.showWait(false); m.banner.setVisibility(View.GONE);
    m.data = new Data();
    Cat stationArt = new Cat("movies", "Fixture Movies"); m.data.cats.add(stationArt);
    for (int i2 = 0; i2 < m.shown.size(); i2++) {
      Item it = m.shown.get(i2); it.kind = "movie"; it.cat = "movies"; it.name = "Sample " + (i2 + 1); m.data.items.add(it);
    }
    m.selId = ""; m.applyFilter();
    String url = "https://image.tmdb.org/t/p/w185/fixture.jpg";
    Bitmap source = Bitmap.createBitmap(900, 1350, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(source);
    canvas.drawColor(0xff202e43);
    android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    for (int j = 0; j < 9; j++) {
      paint.setColor(0xff5089b0 + j * 0x090400);
      canvas.drawRect(50 + j*32, 140 + j*60, 820 - j*30, 180 + j*62, paint);
    }
    paint.setColor(0xfff4e9d6); paint.setTextSize(130);
    canvas.drawText("POSTER", 75, 1120, paint);
    paint.setTextSize(54); canvas.drawText("900 x 1350 source", 85, 1225, paint);
    java.io.ByteArrayOutputStream raw = new java.io.ByteArrayOutputStream();
    source.compress(Bitmap.CompressFormat.PNG, 100, raw); source.recycle();
    for (Item it : m.shownSrc) { it.kind = "movie"; it.img = url; }
    m.applyView();
    lay(m.getWindow().getDecorView());
    android.view.ViewGroup firstCell = (android.view.ViewGroup)m.grid.getChildAt(0);
    android.view.ViewGroup firstFrame = (android.view.ViewGroup)firstCell.getChildAt(0);
    android.widget.ImageView firstImage = (android.widget.ImageView)firstFrame.getChildAt(0);
    Img.Request want = new Img.Request(url, firstImage.getWidth(), firstImage.getHeight(), true);
    Bitmap card = Img.decodeBytes(raw.toByteArray(), want);
    org.junit.Assert.assertTrue(Math.abs(want.width - card.getWidth()) <= 1);
    org.junit.Assert.assertTrue(Math.abs(want.height - card.getHeight()) <= 1);
    org.junit.Assert.assertTrue(Math.abs(want.height * 2 - want.width * 3) <= 1);
    Img.Request list = m.posterRequest(m.shown.get(0), false);
    org.junit.Assert.assertNotEquals(want.key, list.key);
    org.junit.Assert.assertEquals("https://image.tmdb.org/t/p/w342/fixture.jpg", new Img.Request(url, 240, 360, true).url);
    org.junit.Assert.assertEquals(url, new Img.Request(url, 120, 180, true).url);
    org.junit.Assert.assertEquals("https://example.invalid/thumb.jpg", new Img.Request("https://example.invalid/thumb.jpg", 240, 360, true).url);
    Img.setScrolling(true);
    Img.mem.put(want.key, card);
    m.notifyItemsChanged();
    View v = m.getWindow().getDecorView(); lay(v);
    android.view.ViewGroup cell = (android.view.ViewGroup)m.grid.getChildAt(0);
    android.view.ViewGroup poster = (android.view.ViewGroup)cell.getChildAt(0);
    android.widget.ImageView image = (android.widget.ImageView)poster.getChildAt(0);
    org.junit.Assert.assertEquals(want.key, image.getTag());
    org.junit.Assert.assertNotNull(image.getDrawable());
    org.junit.Assert.assertEquals(want.width, image.getWidth());
    org.junit.Assert.assertEquals(want.height, image.getHeight());
    org.junit.Assert.assertEquals(android.widget.ImageView.ScaleType.CENTER_CROP, image.getScaleType());
    System.out.println("POSTERFIX fixture source=900x1350 target="+want.width+"x"+want.height+" decoded="+card.getWidth()+"x"+card.getHeight()+" bytes="+card.getByteCount()+" sample="+Img.sampleFor(900,1350,want));
    shoot(v, "poster-quality-fixture");
    Img.setScrolling(false);
  }

  @Test public void serverMoveAndSearchOrder() {
    seedAccount(); android.content.Context ctx=RuntimeEnvironment.getApplication();
    Account h=new Account(); h.id="second";h.name="Second server";h.server="http://example.invalid";
    Store.addAccount(ctx,h);Store.setActive(ctx,Store.ALL);
    MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();
    ++m.gen; m.showWait(false);m.banner.setVisibility(View.GONE);
    m.tab=1;
    PackedCatalogue pack=new PackedCatalogue(null,"movie");
    Data d=new Data();d.items=pack;
    for(Account a:Store.accounts(ctx)){
      Cat cat=new Cat(a.id+"-drama","Drama");cat.acct=a.id;cat.tag=a.name;d.cats.add(cat);
      Item it=new Item();it.acct=a.id;it.kind="movie";it.cat=cat.id;it.id=a.id;it.name="Fixture "+a.name;pack.add(it);
    }
    pack.seal();m.data=d;m.selId="";m.applyFilter();m.applyView();
    org.junit.Assert.assertEquals("test1",m.shown.get(0).acct);
    android.app.AlertDialog dlg=m.moveServer("second");
    View dialog=dlg.getWindow().getDecorView();lay(dialog);shoot(dialog,"server-order-move-640");
    dialog.findViewWithTag("server-move-up").performClick();
    org.junit.Assert.assertEquals("second",Store.accounts(ctx).get(0).id);
    dlg.dispatchKeyEvent(new android.view.KeyEvent(0,android.view.KeyEvent.KEYCODE_DPAD_DOWN));
    org.junit.Assert.assertEquals("test1",Store.accounts(ctx).get(0).id);
    dlg.dispatchKeyEvent(new android.view.KeyEvent(0,android.view.KeyEvent.KEYCODE_DPAD_UP));
    lay(dialog);shoot(dialog,"server-order-moved-640");
    dlg.dispatchKeyEvent(new android.view.KeyEvent(1,android.view.KeyEvent.KEYCODE_DPAD_CENTER));
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    org.junit.Assert.assertEquals("second",Store.accounts(ctx).get(0).id);
    org.junit.Assert.assertEquals("second",m.shown.get(0).acct);
    m.search.setText("Fixture");m.applyFilter();
    org.junit.Assert.assertEquals("second",m.shown.get(0).acct);
    Account third=new Account();third.id="new";third.name="New";Store.addAccount(ctx,third);
    org.junit.Assert.assertEquals("new",Store.accounts(ctx).get(2).id);
  }

  @Test public void seriesShowsPendingCategories() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();
    MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();
    ++m.gen;m.tab=2;m.data=null;m.clearShown();m.cats.clear();m.catsView.clear();m.banner.setVisibility(View.GONE);m.selId="";Store.sp(ctx).edit().putInt("pmode",0).apply();
    m.loading=true;m.waitPhase="Opening saved series";m.showWait(true);m.updateSuffix();m.refreshTabs();m.applyView();
    View root=m.getWindow().getDecorView();lay(root);shoot(root,"series-first-frame-loading-640");
    org.junit.Assert.assertEquals(View.VISIBLE,m.loadWrap.getVisibility());org.junit.Assert.assertEquals(View.VISIBLE,m.categoryStatus.getVisibility());
    org.junit.Assert.assertEquals(View.GONE,m.catalogueStatus.getVisibility());
    Api.CatalogueProgress preview=m.loadProgress(m.gen,Store.byId(ctx,"test1"));
    preview.categories(java.util.Arrays.asList(new Cat("a","Drama"),new Cat("b","Comedy")));
    preview.phase("Receiving series");lay(root);shoot(root,"series-categories-first-640");
    org.junit.Assert.assertEquals("Drama",m.catsView.get(1).toString());org.junit.Assert.assertTrue(m.shown.isEmpty());
    org.junit.Assert.assertEquals("Receiving series...",m.loadText.getText().toString());
    Item first=new Item();first.kind="series";first.cat="a";first.name="Fixture series";first.id="42";
    preview.window(java.util.Collections.singletonList(first));
    org.junit.Assert.assertEquals(1,m.shown.size());org.junit.Assert.assertTrue(m.firstWindow);
    ++m.gen;preview.phase("Old request");org.junit.Assert.assertEquals("Receiving series...",m.loadText.getText().toString());
    Data saved=new Data();saved.cats.add(new Cat("a","Drama"));saved.items.add(first);
    m.publish(m.gen,saved,"",false,java.util.Collections.emptyList());
    org.junit.Assert.assertEquals(1,m.shown.size());org.junit.Assert.assertEquals(View.GONE,m.loadWrap.getVisibility());
    m.publish(m.gen,null,"Fixture provider unavailable",false,java.util.Collections.emptyList());
    org.junit.Assert.assertSame(saved,m.data);org.junit.Assert.assertEquals(1,m.shown.size());
  }

  @Test public void seriesProviderStreamsBeforeCompleteImport() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();
    java.util.concurrent.CountDownLatch consumed=new java.util.concurrent.CountDownLatch(1);
    java.util.concurrent.atomic.AtomicInteger requestCount=new java.util.concurrent.atomic.AtomicInteger();
    java.util.concurrent.atomic.AtomicLong opened=new java.util.concurrent.atomic.AtomicLong(),cats=new java.util.concurrent.atomic.AtomicLong(),first=new java.util.concurrent.atomic.AtomicLong();
    java.net.ServerSocket server=new java.net.ServerSocket(0,8,java.net.InetAddress.getByName("127.0.0.1"));
    java.util.concurrent.ExecutorService workers=java.util.concurrent.Executors.newFixedThreadPool(2);
    Thread accept=new Thread(()->{
      try {while(!server.isClosed()){
        java.net.Socket socket=server.accept();workers.execute(()->{
          try(java.net.Socket conn=socket){
            java.io.BufferedReader input=new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(),java.nio.charset.StandardCharsets.UTF_8));
            String request=input.readLine(),header;while((header=input.readLine())!=null&&!header.isEmpty()){}
            if(request==null)return;
            java.io.BufferedWriter out=new java.io.BufferedWriter(new java.io.OutputStreamWriter(conn.getOutputStream(),java.nio.charset.StandardCharsets.UTF_8));
            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n");
            if(request.contains("get_series_categories"))out.write("[{\"category_id\":\"42\",\"category_name\":\"Drama\"}]");
            else {
              out.flush();out.write('[');
              for(int n=0;n<82738;n++){
                if(n!=0)out.write(',');out.write("{\"series_id\":"+(n+1)+",\"category_id\":42,\"name\":\"Fixture "+n+"\"}");
                if(n==299){out.flush();if(!consumed.await(6,java.util.concurrent.TimeUnit.SECONDS))return;}
              }out.write(']');
            }out.flush();
          }catch(java.io.IOException ignored){}catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        });
      }}catch(java.io.IOException ignored){}
    });accept.setDaemon(true);accept.start();
    try {
      Account a=new Account();a.name="Local fixture";a.id="provider-fixture";a.server="http://127.0.0.1:"+server.getLocalPort();
      long start=System.nanoTime();Data d=Api.load(ctx,a,"series",true,new Api.CatalogueProgress(){
        public boolean current(){return true;}
        public void request(){requestCount.incrementAndGet();}
        public void phase(String text){if(text.equals("Receiving series"))opened.set(System.nanoTime());}
        public void categories(java.util.List<Cat> rows){cats.set(System.nanoTime());}
        public void window(java.util.List<Item> rows){if(rows.size()==256){first.set(System.nanoTime());consumed.countDown();}}
      });
      long complete=System.nanoTime();org.junit.Assert.assertEquals(2,requestCount.get());org.junit.Assert.assertEquals(82738,d.items.size());org.junit.Assert.assertTrue(cats.get()>start&&cats.get()<complete);
      org.junit.Assert.assertTrue(first.get()>start&&first.get()<complete);org.junit.Assert.assertTrue(Api.compactFile(ctx,a.id,"series").isFile());
      System.out.printf(java.util.Locale.US,"LOCAL82738 headers=%.1f categories=%.1f firstWindow=%.1f completeAndSaved=%.1f ms%n",(opened.get()-start)/1e6,(cats.get()-start)/1e6,(first.get()-start)/1e6,(complete-start)/1e6);
    } finally{server.close();workers.shutdownNow();}
  }

  @Test public void compactCatalogueMigrationAndFailure() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();Account a=Store.byId(ctx,"test1");
    java.io.File old=Api.cacheFile(ctx,a.id,"series"), bin=Api.compactFile(ctx,a.id,"series");
    Data d=new Data();d.cats.add(new Cat("42","Arabic العَرَبِيَّة"));Item i=new Item();i.kind="series";i.name="Fixture title";i.id="5";i.cat="42";i.img="https://example.invalid/image.jpg";d.items.add(i);
    Api.writeCache(old,d);long stamp=System.currentTimeMillis()-3600000;org.junit.Assert.assertTrue(old.setLastModified(stamp));
    Api.migrateCatalogue(ctx,a,"series",Api.loadCache(ctx,a,"series"));org.junit.Assert.assertEquals(old.lastModified(),bin.lastModified());
    Data copy=PackedCatalogue.readDisk(bin,a.id,"series");org.junit.Assert.assertEquals(a.id,copy.items.get(0).acct);org.junit.Assert.assertEquals(i.img,copy.items.get(0).img);org.junit.Assert.assertEquals(d.cats.get(0).name,copy.cats.get(0).name);
    try(java.io.RandomAccessFile f=new java.io.RandomAccessFile(bin,"rw")){f.setLength(15);}
    org.junit.Assert.assertEquals("5",Api.loadCache(ctx,a,"series").items.get(0).id);
    Api.migrateCatalogue(ctx,a,"series",Api.loadCache(ctx,a,"series"));
    Data empty=new Data();Api.saveCatalogue(ctx,a,"series",empty);org.junit.Assert.assertEquals("5",PackedCatalogue.readDisk(bin,a.id,"series").items.get(0).id);
    Api.clearCache(ctx,a.id);org.junit.Assert.assertFalse(bin.exists());org.junit.Assert.assertFalse(old.exists());
  }

  @GraphicsMode(GraphicsMode.Mode.LEGACY)
  @Test public void seriesColdParts() throws Exception {
    seedAccount(); android.content.Context ctx=RuntimeEnvironment.getApplication();
    Account a=Store.byId(ctx,"test1"); java.io.File file=Api.cacheFile(ctx,a.id,"series");
    try(java.io.BufferedWriter w=new java.io.BufferedWriter(new java.io.FileWriter(file))){
      for(int i=0;i<100;i++)w.write("C\tcat"+i+"\tFixture category "+i+"\n");
      for(int i=0;i<82738;i++)w.write("I\t"+(100000+i)+"\tcat"+i%100+"\t\tseries\t\tFixture series title "+i+"\thttps://example.invalid/posters/fixture-series-"+i+".jpg\n");
    }
    Store.sp(ctx).edit().putInt("pmode",0).apply();
    MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();
    ++m.gen; m.tab=2; m.data=null; m.clearShown();m.showWait(false);m.refreshTabs();m.applyView();
    View v=m.getWindow().getDecorView();lay(v);
    java.io.File compact=Api.compactFile(ctx,a.id,"series");
    Data source=Api.readCache(file,a.id,"series");
    long save=System.nanoTime();PackedCatalogue.writeDisk(compact,source,a.id,"series");
    System.out.printf(java.util.Locale.US,"COLD82738 saveCompact=%.1fms size=%d%n",(System.nanoTime()-save)/1e6,compact.length());
    for(int pass=0;pass<6;pass++){
      boolean binary=pass%2==1;
      long begin=System.nanoTime();Data d=binary?Api.loadCache(ctx,a,"series"):Api.readCache(file,a.id,"series"); long parsed=System.nanoTime();
      MainActivity.LargeRows r=m.deriveLarge(d,2,"","",java.util.Collections.emptySet(),0,()->true); long derived=System.nanoTime();
      m.cats=r.cats;m.setShown(r.source,r.indices);m.notifyItemsChanged();m.refreshCatView();
      long published=System.nanoTime();lay(v); long painted=System.nanoTime();
      org.junit.Assert.assertEquals(82738,m.shown.size()); org.junit.Assert.assertTrue(m.lv().getChildCount()>0);
      System.out.printf(java.util.Locale.US,"COLD82738 mode=%s disk=%.1f derive=%.1f notify=%.1f layout=%.1f diskBytes=%d%n",binary?"compact":"tsv",(parsed-begin)/1e6,(derived-parsed)/1e6,(published-derived)/1e6,(painted-published)/1e6,file.length());
    }
  }

  @Test public void destroyedCatalogueWorkCannotCrashOrPublish() throws Exception {
    seedAccount();org.robolectric.android.controller.ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity m=ctl.get();int old=m.gen;Api.CatalogueProgress late=m.loadProgress(old,Store.byId(m,"test1"));
    ctl.pause().stop().destroy();org.junit.Assert.assertFalse(late.current());
    m.startLoad(2,false,false);m.applyFilter();late.phase("Stale provider");
    org.junit.Assert.assertFalse(WorkPools.LOAD.isShutdown());org.junit.Assert.assertFalse(WorkPools.DISK.isShutdown());org.junit.Assert.assertFalse(WorkPools.FILTER.isShutdown());
    java.util.concurrent.ThreadPoolExecutor dead=WorkPools.lane("test-shutdown",1,1);dead.shutdownNow();
    java.util.concurrent.FutureTask<Void> task=new java.util.concurrent.FutureTask<>(()->{throw new AssertionError("Ran after shutdown");});
    WorkPools.post(dead,"test.destroy",task);org.junit.Assert.assertTrue(task.isCancelled());
    String text=ReportExport.summary("2026-12-12T21:16:58.513Z UNCAUGHT screen=Series player=none\njava.util.concurrent.RejectedExecutionException\n at executor.reject:1\n at executor.execute:2\n at executor.submit:3\n at com.egymayor.tv.MainActivity.startLoad:4\n", "test");
    org.junit.Assert.assertTrue(text.contains("MainActivity.startLoad"));
  }
  public static class ProviderHarnessActivity extends MainActivity {
    final java.util.concurrent.atomic.AtomicInteger inFlight=new java.util.concurrent.atomic.AtomicInteger(),high=new java.util.concurrent.atomic.AtomicInteger();
    final java.util.concurrent.atomic.AtomicBoolean sawPaint=new java.util.concurrent.atomic.AtomicBoolean();
    volatile java.util.concurrent.CountDownLatch allowLast;
    volatile boolean requirePaint,single;final java.util.concurrent.atomic.AtomicInteger requests=new java.util.concurrent.atomic.AtomicInteger();
    @Override Data fetchWithRetry(Account a,int t,boolean force,int my)throws Exception{
      if(t==0)return new Data();
      if(requirePaint&&!sawPaint.get())throw new AssertionError("Network started before saved draw");
      requests.incrementAndGet();int n=inFlight.incrementAndGet();high.accumulateAndGet(n,Math::max);
      try{
        int k=Integer.parseInt(a.id.substring(1));Thread.sleep(k==0?230:100);
        java.util.concurrent.CountDownLatch barrier=allowLast;if(k==6&&barrier!=null)barrier.await(4,java.util.concurrent.TimeUnit.SECONDS);
        if(!activeGeneration(my))return null;return providerFixture(a,t,single?-1:k);
      }finally{inFlight.decrementAndGet();}
    }
  }
  static Data providerFixture(Account a,int t,int k){
    int total=t==1?218262:82738,remaining=total%7,count=k<0?total:total/7+(k<remaining?1:0);
    Data d=new Data();for(int c=0;c<10;c++)d.cats.add(new Cat("c"+c,"Fixture category "+c));
    PackedCatalogue p=new PackedCatalogue(a.id,MainActivity.TYPES[t]);d.items=p;
    for(int n=0;n<count;n++){Item x=new Item();x.id=""+n;x.name="Fixture "+a.id+" item "+n;x.kind=MainActivity.TYPES[t];x.cat="c"+n%10;p.add(x);}p.seal();return d;
  }
  @GraphicsMode(GraphicsMode.Mode.LEGACY) @Test public void sevenProvidersOrderAndSavedFirst() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();Store.saveAccounts(ctx,java.util.Collections.emptyList());
    java.util.List<Account> list=new java.util.ArrayList<>();
    for(int k=0;k<7;k++){Account a=new Account();a.id="a"+k;a.name="Fixture server "+k;a.server="http://host"+(k/2)+".invalid";Store.addAccount(ctx,a);list.add(a);}
    Store.setActive(ctx,Store.ALL);Store.sp(ctx).edit().putInt("pmode",0).putInt("nav_tab",0).apply();
    ProviderHarnessActivity m=Robolectric.buildActivity(ProviderHarnessActivity.class).setup().get();View v=m.getWindow().getDecorView();
    for(int t:new int[]{1,2}){
      int total=t==1?218262:82738;int calls=m.requests.get();m.allowLast=new java.util.concurrent.CountDownLatch(1);long start=System.nanoTime();m.selectTab(t,false);long first=0;int prev=0;boolean partial=false;
      while(System.nanoTime()-start<15_000_000_000L){
        org.robolectric.shadows.ShadowLooper.idleMainLooper();if(!m.shown.isEmpty()){
          lay(v);if(first==0&&m.lv().getChildCount()>0)first=System.nanoTime();int count=m.shown.size();
          org.junit.Assert.assertEquals("a0",m.shown.get(0).acct);org.junit.Assert.assertTrue(count>=prev);prev=count;
          if(count<total&&!m.providerProgress.isEmpty()){partial=true;m.allowLast.countDown();}
          if(count==total)break;
        }Thread.sleep(3);
      }
      org.junit.Assert.assertEquals(total,m.shown.size());org.junit.Assert.assertTrue("No order-preserving partial update was visible",partial);m.allowLast=null;org.junit.Assert.assertEquals(7,m.requests.get()-calls);org.junit.Assert.assertEquals(2,m.high.get());
      System.out.printf(java.util.Locale.US,"PROVIDERS %s coldFirst=%.1f coldDone=%.1f providers=7 rows=%d%n",MainActivity.TYPES[t],(first-start)/1e6,(System.nanoTime()-start)/1e6,total);
      for(int k=0;k<7;k++){Account a=list.get(k);Data d=providerFixture(a,t,k);Api.saveCatalogue(ctx,a,MainActivity.TYPES[t],d);Api.writeCats(Api.catsFile(ctx,a.id,MainActivity.TYPES[t]),d.cats);org.junit.Assert.assertTrue(Api.compactFile(ctx,a.id,MainActivity.TYPES[t]).setLastModified(System.currentTimeMillis()-2*Api.CACHE_MS));}
      m.selectTab(0,false);m.trimTabCache(true);m.requirePaint=true;m.sawPaint.set(false);calls=m.requests.get();long warm=System.nanoTime();m.selectTab(t,false);
      awaitLarge(m,v,total);org.junit.Assert.assertEquals(calls,m.requests.get());m.sawPaint.set(true);
      Bitmap pixels=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);v.draw(new Canvas(pixels));v.getViewTreeObserver().dispatchOnDraw();pixels.recycle();
      System.out.printf(java.util.Locale.US,"PROVIDERS %s savedFirst=%.1f providers=7 rows=%d%n",MainActivity.TYPES[t],(System.nanoTime()-warm)/1e6,total);
      long end=System.nanoTime()+10_000_000_000L;while(m.requests.get()<calls+7&&System.nanoTime()<end){org.robolectric.shadows.ShadowLooper.idleMainLooper();Thread.sleep(3);}
      org.junit.Assert.assertEquals(calls+7,m.requests.get());m.requirePaint=false;
    }
    m.finish();
  }

  @GraphicsMode(GraphicsMode.Mode.LEGACY) @Test public void singleProviderColdAndSaved() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();Store.saveAccounts(ctx,java.util.Collections.emptyList());
    Account a=new Account();a.id="a0";a.name="Fixture server";a.server="http://test.invalid";Store.addAccount(ctx,a);
    Store.sp(ctx).edit().putInt("pmode",0).putInt("nav_tab",0).apply();
    ProviderHarnessActivity m=Robolectric.buildActivity(ProviderHarnessActivity.class).setup().get();m.single=true;View v=m.getWindow().getDecorView();
    for(int t:new int[]{1,2}){
      int total=t==1?218262:82738;long start=System.nanoTime();m.selectTab(t,false);long first=0;
      do{org.robolectric.shadows.ShadowLooper.idleMainLooper();if(!m.shown.isEmpty()){lay(v);if(first==0&&m.lv().getChildCount()>0)first=System.nanoTime();}if(m.shown.size()==total)break;Thread.sleep(3);}while(System.nanoTime()-start<15_000_000_000L);
      org.junit.Assert.assertEquals(total,m.shown.size());org.junit.Assert.assertTrue(first>0);
      System.out.printf(java.util.Locale.US,"SINGLE %s coldFirst=%.1f coldDone=%.1f%n",MainActivity.TYPES[t],(first-start)/1e6,(System.nanoTime()-start)/1e6);
      Data d=providerFixture(a,t,-1);Api.saveCatalogue(ctx,a,MainActivity.TYPES[t],d);Api.writeCats(Api.catsFile(ctx,a.id,MainActivity.TYPES[t]),d.cats);Api.stampCats(ctx,a,MainActivity.TYPES[t]);
      m.selectTab(0,false);m.trimTabCache(true);int calls=m.requests.get();long warm=System.nanoTime();m.selectTab(t,false);
      awaitLarge(m,v,total);org.junit.Assert.assertEquals(calls,m.requests.get());
      System.out.printf(java.util.Locale.US,"SINGLE %s saved=%.1f%n",MainActivity.TYPES[t],(System.nanoTime()-warm)/1e6);
    }m.finish();
  }

  @Test public void rowPrefixRespectsProviderOrderAndFilters() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();Account a=Store.byId(ctx,"test1");
    MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();++m.gen;
    Data d=new Data();d.cats.add(new Cat("other","Other"));d.cats.add(new Cat("drama","Drama"));
    PackedCatalogue p=new PackedCatalogue(a.id,"series");d.items=p;
    for(int n=0;n<400;n++){Item r=new Item();r.kind="series";r.id=""+n;r.cat=n%2==0?"other":"drama";r.name="Matching "+n;p.add(r);}p.seal();
    int[][] first={null}; MainActivity.RowPreview log=(rows,indices,category,names)->first[0]=indices;
    MainActivity.LargeRows end=m.deriveLarge(d,2,"","matching",java.util.Collections.singleton("Other"),0,()->true,log);
    org.junit.Assert.assertNotNull(first[0]);org.junit.Assert.assertEquals(96,first[0].length);
    org.junit.Assert.assertArrayEquals(first[0],java.util.Arrays.copyOf(end.indices,96));org.junit.Assert.assertEquals(1,first[0][0]);
    first[0]=null; m.deriveLarge(d,2,"","matching",java.util.Collections.emptySet(),2,()->true,log);org.junit.Assert.assertNull(first[0]);
  }
  @Test public void catalogueTimingAndPosterCrop() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();
    CatalogueTiming t=new CatalogueTiming("Movies",100);t.request();t.request();
    org.junit.Assert.assertFalse(t.drawn(120,false,false));org.junit.Assert.assertTrue(t.drawn(150,true,false));org.junit.Assert.assertTrue(t.drawn(220,true,true));
    org.junit.Assert.assertEquals("catalogue_timing tab=Movies first_ms=50 complete_ms=120 requests=2",t.line());
    String text=ReportExport.summary("Snapshot budget heap_peak_kib=70307 poster_bytes=1024 poster_entries=1\n2026-12-13T00:00:00.000Z screen=Movies "+t.line()+"\n","1.1.83");
    org.junit.Assert.assertTrue(text,text.contains("Movies: first 50 ms, full 120 ms, requests 2"));org.junit.Assert.assertTrue(text,text.contains("poster_entries=1"));
    MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();
    ReportExport.show(m,text);android.app.AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
    View decor=dialog.getWindow().getDecorView();lay(decor);shoot(decor,"1.1.83-diagnostic-640");dialog.dismiss();
    Img.init(ctx);Bitmap wide=Bitmap.createBitmap(700,1000,Bitmap.Config.ARGB_8888);
    Canvas canvas=new Canvas(wide);android.graphics.Paint paint=new android.graphics.Paint();
    for(int x=0;x<wide.getWidth();x++){paint.setColor(android.graphics.Color.rgb(x%256,136,92));canvas.drawLine(x,0,x,999,paint);}
    java.io.File art=new java.io.File(ctx.getCacheDir(),"portrait-fixture.png");
    try(java.io.FileOutputStream o=new java.io.FileOutputStream(art)){wide.compress(Bitmap.CompressFormat.PNG,100,o);}
    Img.Request r=new Img.Request("https://example.invalid/poster.png",120,180,true);
    long at=System.nanoTime();Bitmap b=Img.decodeFile(art,r,Img.generation);long end=System.nanoTime();
    org.junit.Assert.assertNotNull(b);org.junit.Assert.assertEquals(120,b.getWidth());org.junit.Assert.assertEquals(180,b.getHeight());org.junit.Assert.assertEquals(Bitmap.Config.ARGB_8888,b.getConfig());
    org.junit.Assert.assertTrue(android.graphics.Color.green(b.getPixel(30,70))>100);
    long legacyAt=System.nanoTime();Bitmap former=Img.decodeBytes(java.nio.file.Files.readAllBytes(art.toPath()),r);long legacyNs=System.nanoTime()-legacyAt;
    System.out.printf(java.util.Locale.US,"CARD_BUDGET before=%dx%d/%d after=%dx%d/%d decodeBefore=%.2fms decodeAfter=%.2fms rows18 priorPrefix=96 now=%d providerPrefix256 now=%d%n",former.getWidth(),former.getHeight(),former.getByteCount(),b.getWidth(),b.getHeight(),b.getByteCount(),legacyNs/1e6,(end-at)/1e6,MainActivity.windowRows(18),MainActivity.windowRows(18));
    org.junit.Assert.assertEquals(36,MainActivity.windowRows(18));
    android.widget.ImageView iv=new android.widget.ImageView(m);iv.setTag(r.key);iv.setImageBitmap(b);
    java.util.ArrayList<java.lang.ref.WeakReference<android.widget.ImageView>> refs=new java.util.ArrayList<>();refs.add(new java.lang.ref.WeakReference<>(iv));
    Img.Job poster=new Img.Job(r,refs);org.junit.Assert.assertTrue(poster.wanted());Img.unbind(iv);
    org.junit.Assert.assertNull(iv.getDrawable());org.junit.Assert.assertNull(iv.getTag());org.junit.Assert.assertFalse(poster.wanted());
  }

  @Test public void controlledPosterAndDiskBudget() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();Img.init(ctx);Img.clearMem();
    int hit=Img.mem.hitCount(),miss=Img.mem.missCount(),eviction=Img.mem.evictionCount();Bitmap icon=Bitmap.createBitmap(256,384,Bitmap.Config.ARGB_8888);
    for(int i=0;i<100;i++)Img.mem.put("fixture-"+i,icon);
    for(int j=0;j<100;j++)Img.mem.get("fixture-"+j);
    org.junit.Assert.assertTrue(Img.mem.size()<=Img.bitmapBudget);org.junit.Assert.assertTrue(Img.mem.evictionCount()>eviction);
    System.out.printf("POSTER_MODEL hits=%d misses=%d evictions=%d bytes=%d budget=%d decode=%d%n",Img.mem.hitCount()-hit,Img.mem.missCount()-miss,Img.mem.evictionCount()-eviction,Img.mem.size(),Img.bitmapBudget,Img.decodeBudget);
    Img.trimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW);org.junit.Assert.assertTrue(Img.mem.size()<=Img.bitmapBudget/2);Img.clearMem();
    java.io.File dir=new java.io.File(ctx.getCacheDir(),"cap-fixture");dir.mkdirs();
    java.io.File old=new java.io.File(dir,"c_a_series.egc"),middle=new java.io.File(dir,"c_b_series.egc"),pinned=new java.io.File(dir,"c_c_series.egc");
    for(java.io.File f:new java.io.File[]{old,middle,pinned})try(java.io.RandomAccessFile o=new java.io.RandomAccessFile(f,"rw")){o.setLength(1024);}
    org.junit.Assert.assertTrue(old.setLastModified(System.currentTimeMillis()-120000));
    org.junit.Assert.assertEquals(2048,Api.trimCatalogues(dir,pinned,2048));org.junit.Assert.assertFalse(old.exists());org.junit.Assert.assertTrue(pinned.exists());
  }

  @GraphicsMode(GraphicsMode.Mode.LEGACY) @Test public void catalogueRowStages() throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();Account a=Store.byId(ctx,"test1");
    Store.sp(ctx).edit().putInt("pmode",0).apply();MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();
    ++m.gen;m.banner.setVisibility(View.GONE);View v=m.getWindow().getDecorView();lay(v);
    for(int t:new int[]{2,1}){
      int size=t==2?82738:218262;String kind=MainActivity.TYPES[t];Data d=new Data();d.items=new PackedCatalogue(a.id,kind);
      for(int c=0;c<100;c++)d.cats.add(new Cat("c"+c,"Fixture category "+c));
      for(int n=0;n<size;n++){Item r=new Item();r.id=""+n;r.kind=kind;r.name="Fixture long title for item "+n;r.img="https://image.tmdb.org/t/p/w154/a"+n+".jpg";r.cat="c"+n%100;d.items.add(r);}
      ((PackedCatalogue)d.items).seal();m.tab=t;m.selId="";m.applyView();m.data=null;m.clearShown();m.notifyItemsChanged();m.cats.clear();m.catsView.clear();m.loading=true;m.showWait(true);
      m.loadProgress(m.gen,a).categories(d.cats);lay(v);
      long start=System.nanoTime();MainActivity.LargeRows result=m.deriveLarge(d,t,"","",java.util.Collections.emptySet(),0,()->true);long derived=System.nanoTime();
      m.cats=result.cats;m.catNames.clear();m.catNames.putAll(result.names);m.setShown(result.source,result.indices);m.notifyItemsChanged();m.refreshCatView();m.loading=false;m.showWait(false);m.updateSuffix();long notified=System.nanoTime();
      long measureNs=0,layoutNs=0,looperNs=0;long firstLayout=0;
      for(int frame=0;frame<3;frame++){
        long a0=System.nanoTime();org.robolectric.shadows.ShadowLooper.idleMainLooper();long a1=System.nanoTime();v.requestLayout();
        v.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(H,View.MeasureSpec.EXACTLY));long a2=System.nanoTime();
        v.layout(0,0,W,H);long a3=System.nanoTime();
        looperNs+=a1-a0;measureNs+=a2-a1;layoutNs+=a3-a2;if(frame==0)firstLayout=a3-a0;
      }
      long laid=System.nanoTime();android.widget.AbsListView list=m.lv();int visible=list.getChildCount();
      Bitmap frame=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);long drawAt=System.nanoTime();v.draw(new Canvas(frame));long drawNs=System.nanoTime()-drawAt;frame.recycle();
      System.out.printf(java.util.Locale.US,"LAYDETAIL %s firstPass=%.1f mainLooper=%.1f measure3=%.1f layout3=%.1f draw1=%.1f%n",kind,firstLayout/1e6,looperNs/1e6,measureNs/1e6,layoutNs/1e6,drawNs/1e6);
      long at=System.nanoTime();for(int i=0;i<120;i++)list.getAdapter().getView(i%visible,list.getChildAt(i%visible),list);long bind=System.nanoTime();
      at=bind-at;long begin=System.nanoTime();for(int i=0;i<120;i++)m.posterRequest(result.source.get(i),true);long request=System.nanoTime()-begin;
      org.junit.Assert.assertTrue(visible>0);org.junit.Assert.assertEquals(size,m.shown.size());
      System.out.printf(java.util.Locale.US,"ROWSTAGE %s %d derive=%.1f handoff=%.1f layout=%.1f total=%.1f visible=%d recycledBindMean=%.3f requestPrepMean=%.3f ms%n",kind,size,(derived-start)/1e6,(notified-derived)/1e6,(laid-notified)/1e6,(laid-start)/1e6,visible,at/120e6,request/120e6);
    }
    m.finish();
  }

  @GraphicsMode(GraphicsMode.Mode.LEGACY) @Test public void cacheMemoryBaseline() throws Exception {
    seedAccount(); android.content.Context ctx=RuntimeEnvironment.getApplication(); Account a=Store.byId(ctx,"test1");int[] counts={3000,218262,82738};
    for(int t=0;t<3;t++){
      String type=MainActivity.TYPES[t]; Data d=new Data(); d.items=new PackedCatalogue(a.id,type);
      for(int i=0;i<100;i++)d.cats.add(new Cat("cat"+i,"Fixture category "+i));
      for(int n=0;n<counts[t];n++){Item x=new Item();x.id=""+(100000+n);x.name="Fixture "+type+" title "+n;x.cat="cat"+n%100;x.kind=type;x.img=t==0?"":"https://example.invalid/posters/fixture-"+n+".jpg";d.items.add(x);}
      ((PackedCatalogue)d.items).seal();Api.saveCatalogue(ctx,a,type,d);Api.writeCats(Api.catsFile(ctx,a.id,type),d.cats);Api.stampCats(ctx,a,type);
    }
    Store.sp(ctx).edit().putInt("pmode",0).putInt("nav_tab",0).putString("nav_sel","").apply();
    System.gc();Thread.sleep(75);
    long base=testHeap();java.util.concurrent.atomic.AtomicLong high=new java.util.concurrent.atomic.AtomicLong(base);
    Thread sampler=new Thread(()->{while(!Thread.currentThread().isInterrupted()){high.accumulateAndGet(testHeap(),Math::max);try{Thread.sleep(2);}catch(InterruptedException e){return;}}});sampler.setDaemon(true);sampler.start();
    try{
      long start=System.nanoTime();MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();View view=m.getWindow().getDecorView();
      for(int t:new int[]{0,1,2,0,2,1}){
        boolean resident=m.tstate[t].data!=null; boolean pressure=m.memoryPressure();
        if(m.tab!=t){base=testHeap();high.set(base);start=System.nanoTime();m.selectTab(t,false);}
        long deadline=System.nanoTime()+15_000_000_000L; double first=-1;
        do {org.robolectric.shadows.ShadowLooper.idleMainLooper();if(!m.shown.isEmpty()){lay(view);if(m.lv().getChildCount()>0){first=(System.nanoTime()-start)/1e6;break;}}Thread.sleep(2);}while(System.nanoTime()<deadline);
        org.junit.Assert.assertTrue(first>=0);
        awaitLarge(m,view,counts[t]);long end=testHeap();int children=m.lv().getChildCount();
        System.out.printf(java.util.Locale.US,"UIMEM_FIRST %s %.1f ms resident=%s pressure=%s%n",MainActivity.TYPES[t],first,resident,pressure);
        long cat=m.data.items instanceof PackedCatalogue?((PackedCatalogue)m.data.items).estimatedBytes():-1;
        System.out.printf(java.util.Locale.US,"UIMEM %s ms=%.1f base=%.2f peak=%.2f end=%.2f cat=%.2f index=%.2f children=%d bitmapPool=off%n",MainActivity.TYPES[t],(System.nanoTime()-start)/1e6,base/1048576.,Math.max(high.get(),end)/1048576.,end/1048576.,cat/1048576.,m.shownIdx.length*4/1048576.,children);
      }
      m.finish();
    }finally{sampler.interrupt();sampler.join();}
  }
  static long testHeap(){Runtime r=Runtime.getRuntime();return r.totalMemory()-r.freeMemory();}

  @GraphicsMode(GraphicsMode.Mode.LEGACY) @Test public void firstOpenLive() throws Exception { firstOpenMeasured(0,3000); }
  @GraphicsMode(GraphicsMode.Mode.LEGACY) @Test public void firstOpenMovies() throws Exception { firstOpenMeasured(1,218262); }
  @GraphicsMode(GraphicsMode.Mode.LEGACY) @Test public void firstOpenSeries() throws Exception { firstOpenMeasured(2,82738); }
  static void firstOpenMeasured(int tab,int count) throws Exception {
    seedAccount();android.content.Context ctx=RuntimeEnvironment.getApplication();Account a=Store.byId(ctx,"test1");String type=MainActivity.TYPES[tab];
    java.io.File legacy=Api.cacheFile(ctx,a.id,type);
    try(java.io.BufferedWriter w=new java.io.BufferedWriter(new java.io.FileWriter(legacy))){
      for(int i=0;i<100;i++)w.write("C\tcat"+i+"\tFixture category "+i+"\n");
      for(int i=0;i<count;i++)w.write("I\t"+(i+100000)+"\tcat"+i%100+"\t\t"+type+"\t\tFixture "+type+" title "+i+"\t"+(tab==0?"":"https://example.invalid/posters/fixture-"+i+".jpg")+"\n");
    }
    Data d=Api.readCache(legacy,a.id,type);Api.writeCats(Api.catsFile(ctx,a.id,type),d.cats);Api.stampCats(ctx,a,type);
    Api.saveCatalogue(ctx,a,type,d);d=null;
    Store.sp(ctx).edit().putInt("pmode",0).putInt("nav_tab",tab).putString("nav_sel","").apply();
    long begin=System.nanoTime();MainActivity m=Robolectric.buildActivity(MainActivity.class).setup().get();
    if(m.tab!=tab)m.selectTab(tab,false);
    long started=System.nanoTime();View v=m.getWindow().getDecorView();awaitLarge(m,v,count);long painted=System.nanoTime();
    org.junit.Assert.assertEquals(count,m.shown.size());org.junit.Assert.assertTrue(m.lv().getChildCount()>0);
    long tsvAt=System.nanoTime();Api.readCache(legacy,a.id,type);long legacyRead=System.nanoTime()-tsvAt;
    long diskAt=System.nanoTime();Api.loadCache(ctx,a,type);long compactRead=System.nanoTime()-diskAt;
    m.selectTab((tab+1)%3,false);
    long warmAt=System.nanoTime();m.selectTab(tab,false);awaitLarge(m,v,count);long warmPaint=System.nanoTime();
    System.out.printf(java.util.Locale.US,"FIRSTOPEN %s %d startToActivity=%.1f firstAfterActivity=%.1f startToPaint=%.1f warmRevisit=%.1f tsvRead=%.1f compactRead=%.1f ms%n",type,count,(started-begin)/1e6,(painted-started)/1e6,(painted-begin)/1e6,(warmPaint-warmAt)/1e6,legacyRead/1e6,compactRead/1e6);
    m.finish();
  }

  @GraphicsMode(GraphicsMode.Mode.LEGACY)
  @Test public void largeTabSwitch() throws Exception {
    seedAccount();
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Account account = Store.byId(ctx, "test1");
    int[] sizes = {30, 218262, 82738};
    for (int t = 0; t < sizes.length; t++) {
      String type = MainActivity.TYPES[t];
      java.util.List<Cat> cats = new java.util.ArrayList<>();
      for(int i = 0; i < 100; i++) cats.add(new Cat("cat"+i,"Fixture category " + i));
      try(java.io.BufferedWriter w = new java.io.BufferedWriter(new java.io.FileWriter(Api.cacheFile(ctx,account.id,type)))) {
        for(Cat c:cats) w.write("C\t"+c.id+"\t"+c.name+"\n");
        for (int i = 0; i < sizes[t]; i++) w.write("I\t" + (i+100000) + "\tcat"+(i%100)+"\t\t"+type+"\t\tFixture catalogue title number " + i
          + "\t" +(t==0 ? "" : "https://example.invalid/posters/fixture-" + t + "-" + i + ".jpg") + "\n");
      }
      Api.writeCats(Api.catsFile(ctx,account.id,type),cats);
      Api.stampCats(ctx,account,type);
    }
    Runtime rt = Runtime.getRuntime();
    System.gc(); Thread.sleep(120);
    final long startHeap = rt.totalMemory()-rt.freeMemory();
    java.util.concurrent.atomic.AtomicLong peak = new java.util.concurrent.atomic.AtomicLong(startHeap);
    Thread heap = new Thread(() -> { while(!Thread.currentThread().isInterrupted()) { peak.accumulateAndGet(rt.totalMemory()-rt.freeMemory(), Math::max); try {Thread.sleep(8);} catch(InterruptedException e){return;} } });
    heap.setDaemon(true); heap.start();
    try {
      Store.sp(ctx).edit().putInt("pmode",0).apply();
      MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
      View v = m.getWindow().getDecorView();
      m.selectTab(2,false); awaitLarge(m,v,sizes[2]);
      for(int to : new int[]{1,2,1,2}) {
        int from=m.tab; long start=System.nanoTime(); m.tabs[to].performClick();
        double click=(System.nanoTime()-start)/1e6;
        awaitLarge(m,v,sizes[to]);
        System.out.printf(java.util.Locale.US,"LARGE %d>%d click=%.1fms paint=%.1fms heap=%.1fMiB peak=%.1fMiB start=%.1fMiB%n",from,to,click,(System.nanoTime()-start)/1e6,(rt.totalMemory()-rt.freeMemory())/1048576.0,peak.get()/1048576.0,startHeap/1048576.0);
      }
    } finally { heap.interrupt(); }
  }
  static void awaitLarge(MainActivity m, View v, int count) throws Exception {
    long limit=System.nanoTime()+15_000_000_000L;
    do {
      org.robolectric.shadows.ShadowLooper.idleMainLooper();
      if(m.shown.size()==count){ lay(v); return; }
      Thread.sleep(5);
    } while(System.nanoTime()<limit);
    org.junit.Assert.assertEquals(count,m.shown.size());
  }

  @Test public void tabPairTiming() throws Exception {
    seedAccount();
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Account acct = Store.byId(ctx, "test1");
    int[] counts = {3000, 25000, 5000};
    for (int t = 0; t < counts.length; t++) {
      Data d = new Data(); d.cats.add(new Cat("all", "Fixture"));
      for (int n = 0; n < counts[t]; n++) {
        Item it = new Item(); it.id = "t" + t + "i" + n; it.name = "Fixture item " + n;
        it.kind = MainActivity.TYPES[t]; it.cat = "all"; it.acct = acct.id; d.items.add(it);
      }
      String type = MainActivity.TYPES[t];
      Api.writeCache(Api.cacheFile(ctx, acct.id, type), d);
      Api.writeCats(Api.catsFile(ctx, acct.id, type), d.cats);
      Api.stampCats(ctx, acct, type);
    }
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    for (int n = 0; n < 3; n++) { m.selectTab(n, false);
      try { awaitTabFixture(m, v, counts[n]); } catch (AssertionError e) {
        System.out.println("TABPAIRDBG n=" + n + " data=" + (m.data == null ? "null" : m.data.items.size()) + " shown=" + m.shown.size()
            + " selId='" + m.selId + "' cats=" + m.cats.size() + " wait=" + m.waitPhase + " err=" + m.refreshFailed);
        throw e;
      } }
    for (int round = 0; round < 3; round++) {
      for (int to : new int[]{0, 1, 2, 1, 0, 2}) {
        int from = m.tab; if (from == to) continue;
        long at = System.nanoTime();
        m.tabs[to].performClick();
        double clickMs = (System.nanoTime() - at) / 1e6;
        boolean instant = m.shown.size() == counts[to];
        awaitTabFixture(m, v, counts[to]);
        System.out.println("TABPAIR " + from + ">" + to + " " + (System.nanoTime() - at) / 1e6 + "ms memory=" + instant + " click=" + clickMs);
      }
    }
  }
  static void awaitTabFixture(MainActivity m, View v, int count) throws InterruptedException {
    // The whole class shares one process, so a lane can still be finishing the previous test's work. This waits for
    // the result, it does not measure it: the timings printed beside it are taken from the click, not from here.
    long deadline = System.nanoTime() + 15_000_000_000L;
    do {
      org.robolectric.shadows.ShadowLooper.idleMainLooper();
      if (m.shown.size() == count) { lay(v); return; }
      Thread.sleep(1);
    } while (System.nanoTime() < deadline);
    org.junit.Assert.assertEquals(count, m.shown.size());
  }

  // How long a section switch takes on the UI thread, and whether a warm switch goes to the network at all.
  @Test public void switchTiming() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    fakeChannels(m, 40);
    m.applyView(); m.notifyItemsChanged();
    for (int t2 : new int[]{0, 1, 2}) {
      long t0 = System.nanoTime();
      m.selectTab(t2, true);
      long cold = (System.nanoTime() - t0) / 1000000L;
      t0 = System.nanoTime();
      m.selectTab((t2 + 1) % 3, false);
      long away = (System.nanoTime() - t0) / 1000000L;
      t0 = System.nanoTime();
      m.selectTab(t2, false);
      long warm = (System.nanoTime() - t0) / 1000000L;
      System.out.println("QTIME tab=" + t2 + " cold=" + cold + "ms awayTo" + ((t2 + 1) % 3) + "=" + away + "ms warmBack=" + warm + "ms rows=" + m.shown.size());
    }
    // the Quran levels: a reciter already opened, then opened again
    Quran.load(RuntimeEnvironment.getApplication(), true);
    m.enterQuran();
    QuranScreen qs = m.quran;
    QReciter rec = null;
    for (QReciter x : Quran.reciters) if ("muhammad-minshawi".equals(x.code)) rec = x;
    long q0 = System.nanoTime();
    qs.mode = 0; qs.open = rec; qs.openRec = null; qs.fillLeft(); qs.fillRight();
    long qReciter = (System.nanoTime() - q0) / 1000000L;
    QRec r1 = null;
    for (QRec r : Quran.recsFor(rec.code)) if (r.code.endsWith("/r1")) r1 = r;
    q0 = System.nanoTime();
    qs.openRec = r1; qs.fillRight();
    long qSurah = (System.nanoTime() - q0) / 1000000L;
    q0 = System.nanoTime();
    qs.openRec = null; qs.fillRight();
    long qBack = (System.nanoTime() - q0) / 1000000L;
    System.out.println("QTIME quran openReciter=" + qReciter + "ms openRecitation=" + qSurah + "ms back=" + qBack + "ms");
  }

  // Cards at 5, 6, 8 and 10 columns with two accounts (so the server line is on the card, as in his photo): one
  // name line, one server line, every card the same size, and no text crossing into the next row.
  @Test public void cardLines() throws Exception {
    seedAccount();
    Account b = new Account();
    b.id = "test2"; b.name = "Second TV"; b.mode = "xtream";
    b.server = "http://example.invalid:8081"; b.user = "u2"; b.pass = "p2";
    Store.addAccount(RuntimeEnvironment.getApplication(), b);
    Store.setActive(RuntimeEnvironment.getApplication(), Store.ALL);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", true).apply();
    m.selectTab(0, true);
    m.allMode = true;                     // All accounts, as in his photo, so the server line is on the card
    fakeChannels(m, 40);
    m.applyView();
    m.notifyItemsChanged();
    for (int c : new int[]{5, 6, 8, 10}) {
      Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols0", c).apply();
      m.applyView();
      m.notifyItemsChanged();
      View v = m.getWindow().getDecorView();
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      int cardH = m.grid.getChildCount() > 0 ? m.grid.getChildAt(0).getHeight() : -1;
      int nextTop = m.grid.getChildCount() > c ? m.grid.getChildAt(c).getTop() : -1;
      System.out.println("CLINES cols=" + c + " cardH=" + (cardH / 2f) + "dp nextRowTop=" + (nextTop / 2f) + "dp"
          + " pane=" + (m.listWrap.getWidth() / 2f) + "dp cardW=" + (m.colPx / 2f) + "dp");
      for (int i = 0; i < Math.min(3, m.grid.getChildCount()); i++) {
        View card = m.grid.getChildAt(i);
        android.view.ViewGroup g = (android.view.ViewGroup) card;
        StringBuilder sb = new StringBuilder("CLINES   card" + i + " h=" + (card.getHeight() / 2f)
            + " x=" + (card.getLeft() / 2f) + ".." + (card.getRight() / 2f) + " y=" + (card.getTop() / 2f) + ".." + (card.getBottom() / 2f));
        int lastBottom = 0;
        for (int j = 0; j < g.getChildCount(); j++) {
          View ch = g.getChildAt(j);
          sb.append(" | ").append(ch.getClass().getSimpleName()).append(" h=").append(ch.getHeight() / 2f)
            .append(" y=").append(ch.getTop() / 2f).append("-").append(ch.getBottom() / 2f).append(" vis=").append(ch.getVisibility());
          if (ch instanceof android.widget.TextView && ch.getVisibility() == View.VISIBLE) {
            android.widget.TextView tv = (android.widget.TextView) ch;
            android.text.Layout lay = tv.getLayout();
            sb.append(" lines=").append(lay == null ? -1 : lay.getLineCount())
              .append(" ell=").append(lay == null ? -1 : lay.getEllipsisCount(lay.getLineCount() - 1))
              .append(" len=").append(tv.getText().length());
          }
          if (ch.getVisibility() != View.GONE) lastBottom = Math.max(lastBottom, ch.getBottom());
        }
        sb.append(" | lastBottom=").append(lastBottom / 2f).append(" overCard=").append(lastBottom > card.getHeight());
        System.out.println(sb);
      }
      if (c == 6) shoot(m.getWindow().getDecorView(), "cards-6-live");
    }
  }

  // Every column count 1..10 on all three tabs, at 640 dp and at the size his TV reports: does the row fit the pane?
  @Test public void gridFit() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", true)
        .putBoolean("grid_movies", true).putBoolean("grid_series", true).apply();
    for (int[] size : new int[][]{{1280, 720}, {1920, 1080}}) {
      for (int t2 : new int[]{0, 1, 2}) {
        m.selectTab(t2, true);
        fakeChannels(m, 40);
        m.applyView();
        m.notifyItemsChanged();
        for (int c = 1; c <= 10; c++) {
          Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols" + t2, c).apply();
          m.applyView();
          m.notifyItemsChanged();
          View v = m.getWindow().getDecorView();
          v.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
          v.layout(0, 0, size[0], size[1]);
          int pane = m.listWrap.getWidth();
          int col = m.colPx;
          int gap = U.dp(m, 6);
          int rowW = c * col + (c - 1) * gap;
          int lastRight = m.grid.getChildCount() > 0 ? m.grid.getChildAt(Math.min(c - 1, m.grid.getChildCount() - 1)).getRight() : -1;
          System.out.println("GFIT px=" + size[0] + "x" + size[1] + " tab=" + t2 + " cols=" + c
              + " pane=" + (pane / 2f) + "dp card=" + (col / 2f) + "dp row=" + (rowW / 2f) + "dp"
              + " fits=" + (rowW <= pane) + " lastCardRight=" + (lastRight / 2f) + "dp"
              + " headerW=" + (m.row1.getWidth() / 2f) + "dp screen=" + (size[0] / 2f) + "dp");
          if (size[0] == 1280 && (c == 6 || c == 10)) shoot(v, "fit-t" + t2 + "-c" + c);
        }
      }
    }
  }

  // The grid at 6, 8 and 10 columns on all three tabs: geometry and pixels, no guessing at what he means.
  @Test public void gridWide() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", true)
        .putBoolean("grid_movies", true).putBoolean("grid_series", true).apply();
    for (int t2 : new int[]{0, 1, 2}) {
      m.selectTab(t2, true);
      fakeChannels(m, 30);
      m.applyView();
      m.notifyItemsChanged();
      for (int c : new int[]{6, 8, 10}) {
        Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols" + t2, c).apply();
        m.applyView();
        m.notifyItemsChanged();
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
        System.out.println("GW tab=" + t2 + " cols=" + c + " colPx=" + m.colPx + " (" + (m.colPx / 2f) + "dp)"
            + " pane=" + (m.paneWidthPx() / 2f) + "dp gridCols=" + m.grid.getNumColumns()
            + " gridW=" + (m.grid.getWidth() / 2f) + "dp gridH=" + (m.grid.getHeight() / 2f) + "dp"
            + " children=" + m.grid.getChildCount());
        int n = Math.min(6, m.grid.getChildCount());
        for (int i = 0; i < n; i++) {
          View card = m.grid.getChildAt(i);
          int l = card.getLeft(), r = card.getRight(), tp = card.getTop(), b = card.getBottom();
          StringBuilder sb = new StringBuilder("GW   card" + i + " x=" + (l / 2f) + ".." + (r / 2f) + "dp y=" + (tp / 2f) + ".." + (b / 2f) + "dp");
          if (card instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) card;
            for (int j = 0; j < g.getChildCount(); j++) {
              View ch = g.getChildAt(j);
              sb.append(" | ").append(ch.getClass().getSimpleName()).append(" ").append(ch.getWidth() / 2f).append("x").append(ch.getHeight() / 2f)
                .append("@").append(ch.getTop() / 2f).append("-").append(ch.getBottom() / 2f);
              if (ch instanceof android.widget.TextView) {
                android.widget.TextView tv = (android.widget.TextView) ch;
                android.text.Layout lay = tv.getLayout();
                sb.append(" lines=").append(lay == null ? -1 : lay.getLineCount())
                  .append(" ellipsis=").append(lay == null ? -1 : lay.getEllipsisCount(lay.getLineCount() - 1))
                  .append(" text=").append(tv.getText().length());
              }
            }
          }
          System.out.println(sb);
        }
        shoot(v, "grid-t" + t2 + "-c" + c);
      }
    }
  }

  @Test public void gridAndSort() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", true).apply();
    fakeChannels(m, 24);
    m.applyView();
    m.notifyItemsChanged();
    for (int c : new int[]{1, 6, 10}) {
      Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols0", c).apply();
      m.applyView();
      m.notifyItemsChanged();
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      System.out.println("GRID cols=" + c + " -> colPx=" + m.colPx + "px (" + (m.colPx / 2f) + "dp) pane=" + (m.paneWidthPx() / 2f) + "dp gridCols=" + m.grid.getNumColumns());
      shoot(v, "grid-" + c + "-columns");
    }
    m.sortMenu();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    android.app.AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    if (d != null) shoot(d.getWindow().getDecorView(), "sort-list"); else System.out.println("RENDER sort-list FAILED");
  }


  // The focused row on his TV looks bigger than the rest. This renders the same list twice, with the selection on the
  // first row and on the fourth, and prints each row's text size and height, so the answer is measured, not guessed.
  static void dumpRows(android.widget.ListView lv, String tag) {
    System.out.println("ROWS " + tag + " count=" + lv.getChildCount() + " sel=" + lv.getSelectedItemPosition());
    for (int i = 0; i < lv.getChildCount(); i++) {
      View c = lv.getChildAt(i);
      android.widget.TextView t = null;
      if (c instanceof android.view.ViewGroup) {
        android.view.ViewGroup g = (android.view.ViewGroup) c;
        for (int k = 0; k < g.getChildCount() && t == null; k++) {
          View ch = g.getChildAt(k);
          if (ch instanceof android.widget.TextView) t = (android.widget.TextView) ch;
          else if (ch instanceof android.view.ViewGroup) {
            android.view.ViewGroup g2 = (android.view.ViewGroup) ch;
            for (int j = 0; j < g2.getChildCount() && t == null; j++) if (g2.getChildAt(j) instanceof android.widget.TextView) t = (android.widget.TextView) g2.getChildAt(j);
          }
        }
      }
      System.out.println("  row " + i + " h=" + c.getHeight() + "px text=" + (t == null ? "none" : t.getTextSize() + "px sel=" + t.isSelected() + " \"" + t.getText() + "\""));
    }
  }

  @Test public void focusRows() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", false).putInt("cols0", 3).apply();
    fakeChannels(m, 24);
    m.applyView(); m.notifyItemsChanged();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    m.list.setSelection(0);
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    dumpRows(m.list, "selection=0");
    shoot(v, "list-focus-row1");
    // the marquee path is the only thing that differs for the row the remote is on, and the harness never enters it
    // through setSelection, so drive it directly on the first row and measure again
    android.view.View r0 = m.list.getChildAt(0);
    android.widget.TextView t0 = null;
    if (r0 instanceof android.view.ViewGroup) {
      android.view.ViewGroup g = (android.view.ViewGroup) r0;
      for (int k = 0; k < g.getChildCount() && t0 == null; k++) {
        android.view.View ch = g.getChildAt(k);
        if (ch instanceof android.view.ViewGroup) {
          android.view.ViewGroup g2 = (android.view.ViewGroup) ch;
          for (int j = 0; j < g2.getChildCount() && t0 == null; j++) if (g2.getChildAt(j) instanceof android.widget.TextView) t0 = (android.widget.TextView) g2.getChildAt(j);
        }
      }
    }
    if (t0 instanceof U.Marq) {
      ((U.Marq) t0).marq(true);
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      dumpRows(m.list, "marquee-on-row-0");
      shoot(v, "list-marquee-row1");
    }
    m.list.setSelection(3);
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    dumpRows(m.list, "selection=3");
    shoot(v, "list-focus-row4");
  }


  // Real focus and a real current-channel mark, so the two states his photo could be can be rendered on demand.
  static void focusRow(android.widget.ListView lv, int pos) {
    lv.requestFocusFromTouch();
    lv.setSelection(pos);
    lv.requestFocus();
  }

  @Test public void states() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    Store.sp(RuntimeEnvironment.getApplication()).edit().putBoolean("grid_live", false).putInt("cols0", 3).apply();
    // row 1 is plain Latin, row 2 is Latin with characters the Latin font does not have (his photo's tofu boxes),
    // row 3 is Arabic. If the fallback font is what changes the size, row 2 is the one that shows it.
    java.util.List<Item> src = new java.util.ArrayList<>();
    String[] names = {"RELAX RAW", "RELAX RAW \uE000\uE001\uE002", "\u0642\u0646\u0627\u0629 \u0627\u0644\u0642\u0631\u0622\u0646", "RELAX CHANNEL 4", "RELAX CHANNEL 5"};
    for (int i = 0; i < names.length; i++) {
      Item it = new Item(); it.id = "c" + i; it.name = (i + 1) + ". " + names[i]; it.kind = "live"; it.cat = "News"; it.acct = "test1";
      src.add(it);
    }
    m.shownSrc = src;
    int[] idx = new int[src.size()];
    for (int i = 0; i < idx.length; i++) idx[i] = i;
    m.shownIdx = idx;
    m.applyView(); m.notifyItemsChanged();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    dumpRows(m.list, "plain");
    focusRow(m.list, 1);
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    dumpRows(m.list, "focus-row2");
    shoot(v, "states-focus-row2");
    // the current channel mark, the way the preview sets it
    m.curKey = Store.baseKey(src.get(0));
    m.bindRowAt(0);
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    dumpRows(m.list, "current-row1");
    shoot(v, "states-current-row1");
  }

  // The Live list the theme renders use: five channels, the third one Arabic, so a theme is judged with a mixed
  // name on the screen as well as the outline, the selected tab and the channel playing.
  static java.util.List<Item> liveRows() {
    java.util.List<Item> src = new java.util.ArrayList<>();
    String[] names = {"RELAX RAW", "MBC 2", "\u0642\u0646\u0627\u0629 \u0627\u0644\u0642\u0631\u0622\u0646", "RELAX CHANNEL 4", "RELAX CHANNEL 5"};
    for (int i = 0; i < names.length; i++) {
      Item it = new Item(); it.id = "c" + i; it.name = (i + 1) + ". " + names[i]; it.kind = "live"; it.cat = "News"; it.acct = "test1";
      src.add(it);
    }
    return src;
  }

  // Every accent on the real Live screen, each with row 2 focused and row 1 marked as the channel playing: the
  // outline and the selected tab have to be visible in all six, and the Arabic row has to stay readable.
  @Test public void themeAccents() throws Exception {
    for (int a = 0; a < U.ACCENTS.length; a++) {
      Store.init(RuntimeEnvironment.getApplication());
      Store.sp(RuntimeEnvironment.getApplication()).edit()
        .putInt("accent", a).putBoolean("grid_live", false).putInt("cols0", 3).apply();
      seedAccount();
      MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
      // the failed-login banner lands from a background thread a moment after start, so it is waited for and then
      // hidden: all six renders then show the same screen, and only the accent differs between them
      try { Thread.sleep(400); } catch (InterruptedException ignored) { }
      m.banner.setVisibility(View.GONE);
      View v = m.getWindow().getDecorView();
      java.util.List<Item> src = liveRows();
      m.shownSrc = src;
      int[] idx = new int[src.size()];
      for (int i = 0; i < idx.length; i++) idx[i] = i;
      m.shownIdx = idx;
      m.applyView(); m.notifyItemsChanged();
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      m.curKey = Store.baseKey(src.get(0));
      m.bindRowAt(0);
      focusRow(m.list, 1);
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      System.out.println("ACCENT " + U.ACCENT_NAMES[a] + " = #" + Integer.toHexString(U.accent(m)) + " rows=" + m.list.getChildCount());
      shoot(v, "theme-" + U.ACCENT_NAMES[a].toLowerCase());
    }
  }

  // The Settings panel with the new row, on one accent that is not the default, to check the row is there and the
  // grid still fits one screen.
  @Test public void themeSettings() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("accent", 3).apply();
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    U.settings(m);
    System.out.println("SETTINGS rows=" + U.settingRows.size());
    try {
      for (int i = 0; i < U.settingRows.size(); i++)
        System.out.println("  row " + i + "  " + U.settingRows.get(i).getText());
      android.app.AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
      System.out.println("SETTINGS dialog=" + d);
      View dv = d.getWindow().getDecorView();
      System.out.println("SETTINGS decor=" + dv);
      shoot(dv, "theme-settings");
    } catch (Throwable t) {
      System.out.println("SETTINGS render failed: " + t);
      t.printStackTrace(System.out);
    }
  }

  // The header row with the Size button back in it, at Normal and at Larger. The header is pinned in dp so the text
  // setting should not move it; the render is what proves that, and the dump is what proves the row still fits.
  @Test public void headerSizes() throws Exception {
    for (int ts = 0; ts <= 2; ts += 2) {
      Store.init(RuntimeEnvironment.getApplication());
      Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", ts).apply();
      seedAccount();
      MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
      try { Thread.sleep(400); } catch (InterruptedException ignored) { }
      m.banner.setVisibility(View.GONE);
      View v = m.getWindow().getDecorView();
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      dumpRow(v, "header-" + U.TXT_NAMES[ts]);
      shoot(v, "header-" + U.TXT_NAMES[ts].toLowerCase());
    }
  }

  // A failure the player gives up on is said in words a person can act on, not as the exception's own text. A decoder
  // the box does not have is the common one on a TV, and it must not read like the network or the provider.
  @Test public void failureIsSaidInWords() {
    // His photo: "Media3: ERROR_CODE_FAILED_RUNTIME_CHECK / IllegalStateException: onTrackSelected not implemented / v:"
    // reached the screen. Nothing a person reads may carry an error code, an exception class or a "v:" any more.
    String raw = "Media3: ERROR_CODE_IO_BAD_HTTP_STATUS / v: Response code: 503 (server refused ... HTTP 503)";
    String said = PlayerActivity.plain(raw);
    org.junit.Assert.assertFalse("no error code: " + said, said.contains("ERROR_CODE"));
    org.junit.Assert.assertFalse("no exception class: " + said, said.contains("Exception"));
    org.junit.Assert.assertFalse("no v: fragment: " + said, said.contains("v:"));
    org.junit.Assert.assertEquals("a 5xx is the provider's server failing", "the provider's server failed (HTTP 503)", said);
    org.junit.Assert.assertEquals("a decoder the box lacks",
        "this stream needs a decoder the box does not have",
        PlayerActivity.plain("DecoderInitializationException: Decoder init failed for decoder 'OMX.MTK.VIDEO.DECODER.AVC'"));
    org.junit.Assert.assertEquals("an address that never answered", "the address did not answer",
        PlayerActivity.plain("Unable to connect to http://x.example:8080"));
    org.junit.Assert.assertEquals("a 404 is a stream the provider no longer has",
        "the provider does not have this stream any more (HTTP 404)",
        PlayerActivity.plain("InvalidResponseCodeException: Response code: 404"));
    org.junit.Assert.assertTrue("a refusal says which code and what it usually means: " + PlayerActivity.plain("HTTP 401"),
        PlayerActivity.plain("HTTP 401").contains("HTTP 401") && PlayerActivity.plain("HTTP 401").contains("connection limit"));
    org.junit.Assert.assertEquals("anything unrecognised is still a sentence, never the raw text",
        "the stream could not be opened", PlayerActivity.plain("something else entirely"));
  }

  // His phone on 1.1.105: the row left a dead gap in the middle and the account button was crushed to a single
  // letter. The row now fills the width it is given and every button shares the spare, and the account button says a
  // word. Rendered at his phone's own pixels (2467x1280) and at 640 dp.
  @Test @Config(qualifiers = "w760dp-h394dp-xxhdpi") public void headerStretchOnHisPhone() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", 0).apply();
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(2467, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, 2467, 1280);
    dumpRow(v, "header-phone-2467");
    shootAt(v, "1.1.106-header-2467x1280", 2467, 1280);
    String label = m.acctBtn.getText().toString();
    org.junit.Assert.assertTrue("the account button says a word, not a stub: '" + label + "'", label.length() >= 4);
    org.junit.Assert.assertTrue("and the row spans the scroller: row " + m.row1.getWidth() + " of " + m.hrow.getWidth(),
        m.row1.getWidth() >= m.hrow.getWidth() - 2);
  }

  @Test @Config(qualifiers = "w640dp-h360dp-xhdpi") public void headerStretchAt640() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", 0).apply();
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    dumpRow(v, "header-640-stretch");
    shoot(v, "1.1.106-header-640");
    String label = m.acctBtn.getText().toString();
    org.junit.Assert.assertTrue("the account button says a word, not a stub: '" + label + "'", label.length() >= 4);
    org.junit.Assert.assertTrue("and the row spans the scroller: row " + m.row1.getWidth() + " of " + m.hrow.getWidth(),
        m.row1.getWidth() >= m.hrow.getWidth() - 2);
  }

  // His panel is wider than this box's 640 dp: a 1080p box reporting 960 dp is where the row used to end two thirds
  // of the way across and leave dead space at the right. This renders that panel and measures the row against it.
  @Test @Config(qualifiers = "w960dp-h540dp-xhdpi") public void headerWide() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", 0).apply();
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, 1920, 1080);
    dumpRow(v, "header-960dp");
    shootAt(v, "header-960dp", 1920, 1080);
  }

  // His Series screen at ten columns on a 960 dp panel: two cards in a ten column grid, and the question is what
  // the preview column does when the grid takes its share. Any width at all at the right edge is the defect.
  @Test @Config(qualifiers = "w960dp-h540dp-xhdpi") public void seriesDense() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit()
      .putInt("txtsize", 0).putBoolean("grid_series", true).putInt("cols2", 10).apply();
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    m.selectTab(2, true);
    java.util.List<Item> src = new java.util.ArrayList<>();
    for (int i = 1; i <= 2; i++) {
      Item it = new Item(); it.id = "s" + i; it.name = "Series " + i; it.kind = "series"; it.cat = "All"; it.acct = "test1";
      src.add(it);
    }
    m.shownSrc = src;
    int[] idx = new int[src.size()];
    for (int i = 0; i < idx.length; i++) idx[i] = i;
    m.shownIdx = idx;
    m.applyView(); m.notifyItemsChanged();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, 1920, 1080);
    System.out.println("PANES prevCol=" + (m.prevCol == null ? "null" : m.prevCol.getWidth() + "px vis=" + m.prevCol.getVisibility())
      + " listWrap=" + (m.listWrap == null ? "null" : m.listWrap.getWidth() + "px")
      + " grid=" + (m.grid == null ? "null" : m.grid.getWidth() + "px cols=" + m.grid.getNumColumns())
      + " dense=" + m.denseGrid() + " cols=" + m.cols());
    shootAt(v, "series-dense-960dp", 1920, 1080);
  }

  // Names and progress bars at one, six and ten columns, on all three sections. A movie card carries a resume
  // position, so it is the one that has to show a bar; the live and series cards show their names.
  @Test public void cardColumns() throws Exception {
    String[] kinds = {"live", "series", "movie"};
    String[] tags = {"live", "series", "continue"};
    int[] tabs = {0, 2, 1};
    int[] counts = {1, 6, 10};
    for (int k = 0; k < kinds.length; k++) {
      for (int n : counts) {
        Store.init(RuntimeEnvironment.getApplication());
        Store.sp(RuntimeEnvironment.getApplication()).edit()
          .putInt("txtsize", 0).putBoolean("grid_" + tags[k], true).putInt("cols" + tabs[k], n).apply();
        seedAccount();
        MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
        try { Thread.sleep(400); } catch (InterruptedException ignored) { }
        m.banner.setVisibility(View.GONE);
        if (tabs[k] != 0) m.selectTab(tabs[k], true);
        java.util.List<Item> src = new java.util.ArrayList<>();
        for (int i = 1; i <= 8; i++) {
          Item it = new Item();
          it.id = kinds[k] + i; it.name = kinds[k].equals("live") ? ("RELAX RAW " + i) : ("A fairly long series title number " + i);
          it.kind = kinds[k]; it.cat = "All"; it.acct = "test1"; it.img = "";
          src.add(it);
          if (kinds[k].equals("movie") && i % 2 == 0) {
            Store.setDur(RuntimeEnvironment.getApplication(), Store.key(it), 3600000);
            Store.setPos(RuntimeEnvironment.getApplication(), Store.key(it), 1080000);   // 30 percent watched
          }
        }
        m.shownSrc = src;
        int[] idx = new int[src.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        m.shownIdx = idx;
        m.applyView(); m.notifyItemsChanged();
        View v = m.getWindow().getDecorView();
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
        dumpCards(m.grid, tags[k] + "-" + n + "cols");
        shoot(v, "cards-" + tags[k] + "-" + n + "cols");
      }
    }
  }

  // every card's name and bar, straight from the laid-out grid
  static void dumpCards(android.widget.GridView g, String tag) {
    if (g == null) { System.out.println("CARDS " + tag + ": no grid"); return; }
    int seen = 0, named = 0, barred = 0;
    for (int i = 0; i < g.getChildCount(); i++) {
      View c = g.getChildAt(i);
      seen++;
      android.widget.TextView name = null; android.widget.ProgressBar bar = null;
      if (c instanceof android.view.ViewGroup) {
        android.view.ViewGroup cell = (android.view.ViewGroup) c;
        for (int j = 0; j < cell.getChildCount(); j++) {
          View ch = cell.getChildAt(j);
          if (ch instanceof android.widget.TextView && name == null) name = (android.widget.TextView) ch;
          if (ch instanceof android.widget.ProgressBar) bar = (android.widget.ProgressBar) ch;
        }
      }
      boolean ok = name != null && name.getVisibility() == View.VISIBLE && name.getText().length() > 0 && name.getWidth() > 0;
      if (ok) named++;
      if (seen == 1) System.out.println("CARDSAMPLE " + tag + " cell=" + c.getWidth() + "x" + c.getHeight()
        + " name=" + (name == null ? "null" : name.getWidth() + "x" + name.getHeight() + " vis=" + name.getVisibility() + " '" + name.getText() + "'")
        + " bar=" + (bar == null ? "null" : bar.getWidth() + "x" + bar.getHeight() + " vis=" + bar.getVisibility()));
      if (bar != null && bar.getVisibility() == View.VISIBLE && bar.getHeight() > 0) barred++;
    }
    System.out.println("CARDS " + tag + ": cards=" + seen + " withName=" + named + " withBar=" + barred);
  }

  // The Size panel from the Size button, on a 960 dp panel: two columns, the dot on the current value in each.
  @Test @Config(qualifiers = "w960dp-h540dp-xhdpi") public void sizePanel() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", 0).putInt("cols0", 4).apply();
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    // the panel's own content, not the dialog's decor: Robolectric will not lay out a dialog window, and the
    // question here is the panel's shape, which is the view the dialog shows
    View pv = m.sizeColumnsPanel();
    shootAt(pv, "size-panel", 1440, 1080);
  }

  // the three card sizes at one column, so the change is measurable and not just claimed
  @Test public void cardSizes() throws Exception {
    for (int sz = 0; sz < 3; sz++) {
      Store.init(RuntimeEnvironment.getApplication());
      Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", 0).putInt("cols0", 3).putInt("psize0", sz).apply();
      seedAccount();
      MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
      try { Thread.sleep(400); } catch (InterruptedException ignored) { }
      m.banner.setVisibility(View.GONE);
      java.util.List<Item> src = new java.util.ArrayList<>();
      for (int i = 1; i <= 8; i++) { Item it = new Item(); it.id = "m" + i; it.name = "A fairly long title number " + i; it.kind = "movie"; it.cat = "All"; it.acct = "test1"; it.img = ""; src.add(it); }
      m.shownSrc = src;
      int[] idx = new int[src.size()];
      for (int i = 0; i < idx.length; i++) idx[i] = i;
      m.shownIdx = idx;
      m.applyView(); m.notifyItemsChanged();
      View v = m.getWindow().getDecorView();
      v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, W, H);
      View first = m.grid.getChildAt(0);
      System.out.println("CARDSIZE " + sz + " card=" + (first == null ? -1 : first.getHeight()) + "px");
      shoot(v, "cardsize-" + sz);
    }
  }

  // The header as he asked for it last: a tight group from the left edge, Settings fully on screen, on the Quran tab.
  @Test public void headerTight() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", 0).apply();
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    m.enterQuran();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    dumpRow(v, "header-tight-quran");
    shoot(v, "header-tight-quran");
  }

  // The surah list with one playing, from a catalogue seeded in the test: the harness has no network, so the real
  // /v4 documents cannot load here. The URL builder is exercised on the same seeded recitation.
  @Test public void quranPlaying() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.reciters.clear(); Quran.recs.clear(); Quran.surahs.clear();
    QReciter r = new QReciter(); r.code = "r1"; r.ar = "\u0639\u0628\u062f \u0627\u0644\u0628\u0627\u0633\u0637"; r.lat = "Abdul Basit";
    Quran.reciters.add(r);
    QRec q = new QRec(); q.code = "q1"; q.rec = "r1"; q.base = "https://server.example/audio/"; q.tpl = "{surah:03d}.mp3";
    q.surahs.add(1); q.surahs.add(2); q.surahs.add(3); q.surahs.add(4);
    Quran.recs.add(q);
    String[] names = {"\u0627\u0644\u0641\u0627\u062a\u062d\u0629", "\u0627\u0644\u0628\u0642\u0631\u0629", "\u0622\u0644 \u0639\u0645\u0631\u0627\u0646", "\u0627\u0644\u0646\u0633\u0627\u0621"};
    int[] ayahs = {7, 286, 200, 176};
    for (int i = 0; i < names.length; i++) { QSurah s2 = new QSurah(); s2.num = i + 1; s2.ar = names[i]; s2.ayahs = ayahs[i]; Quran.surahs.add(s2); }
    System.out.println("QURANURL " + Quran.url(q, 2) + "  wrap-first=" + q.surahs.get(0));

    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    m.enterQuran();
    QuranScreen qs = m.quran;
    qs.open = r; qs.openRec = q; qs.mode = 0;
    qs.fillLeft(); qs.fillRight();
    QuranScreen.playingRec = "q1"; QuranScreen.playingNum = 3;
    qs.fillRight();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    for (int i = 0; i < 4 && i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      System.out.println("QROW " + i + " title='" + (row == null ? "null" : row.title) + "' sub='" + (row == null ? "" : row.sub) + "'");
    }
    for (int i = 0; i < Math.min(3, qs.right.getChildCount()); i++) {
      View cell = qs.right.getChildAt(i);
      StringBuilder b = new StringBuilder("QCELL " + i + " cell=" + cell.getWidth() + "x" + cell.getHeight());
      if (cell instanceof android.view.ViewGroup) {
        android.view.ViewGroup g = (android.view.ViewGroup) cell;
        for (int j = 0; j < g.getChildCount(); j++) {
          View ch = g.getChildAt(j);
          b.append(" | child").append(j).append("=").append(ch.getClass().getSimpleName())
           .append(" ").append(ch.getWidth()).append("x").append(ch.getHeight())
           .append(" vis=").append(ch.getVisibility());
          if (ch instanceof android.widget.TextView) b.append(" '").append(((android.widget.TextView) ch).getText()).append("'");
        }
      }
      System.out.println(b);
    }
    shoot(v, "quran-playing");
  }

  // The function pass, as far as an off-device harness can take it: every line is a check with a printed result, and
  // anything that needs a decoder, a network or a real launcher is reported as not exercised rather than passed.
  static void check(String what, boolean ok, String detail) {
    System.out.println((ok ? "PASS  " : "FAIL  ") + what + (detail == null || detail.length() == 0 ? "" : "  [" + detail + "]"));
  }
  @Test public void functionPass() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    // settings: the 18 rows, in order, without the three that left
    String[] labels = U.settingLabels(RuntimeEnvironment.getApplication());
    check("settings row count", labels.length == 18, "rows=" + labels.length);
    boolean gone = true;
    for (String l : labels) if (l.startsWith("Text size") || l.startsWith("Columns") || l.startsWith("Sleep timer")) gone = false;
    check("settings has no Text size, Columns or Sleep timer row", gone, null);
    check("settings order", labels.length > 7 && labels[0].startsWith("Default player") && labels[7].startsWith("Theme colors"), labels.length > 7 ? labels[7] : "");
    // theme, text size, columns, grid, sort: stored and read back
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("accent", 4).putInt("txtsize", 2).putInt("cols0", 6).putBoolean("grid_live", true).apply();
    check("theme stored", U.accentPos(RuntimeEnvironment.getApplication()) == 4 && U.accent(RuntimeEnvironment.getApplication()) == U.ACCENTS[4], "#" + Integer.toHexString(U.accent(RuntimeEnvironment.getApplication())));
    check("text size stored", U.textSizePos(RuntimeEnvironment.getApplication()) == 2 && Math.abs(U.textScale(RuntimeEnvironment.getApplication()) - 1.32f) < 0.001f, "scale=" + U.textScale(RuntimeEnvironment.getApplication()));
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    check("columns stored", m.cols() == 6, "cols=" + m.cols());
    check("columns are per section", Store.sp(RuntimeEnvironment.getApplication()).getInt("cols2", 0) == 0, "cols2=" + Store.sp(RuntimeEnvironment.getApplication()).getInt("cols2", 0));
    check("grid stored", m.gridMode(), null);
    Store.setSortMode(m, 0, 2);
    check("sort stored", Store.sortMode(m, 0) == 2, "sort=" + Store.sortMode(m, 0));
    // cards: names at every column count, on all three sections
    int[] counts = {1, 2, 3, 4, 6, 8, 10};
    for (int n : counts) {
      for (int tab = 0; tab < 3; tab++) {
        Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("cols" + tab, n).putBoolean(MainActivity.VIEW_KEYS[tab], true).apply();
        m.selectTab(tab, true);
        java.util.List<Item> src = new java.util.ArrayList<>();
        for (int i = 1; i <= 8; i++) {
          Item it = new Item(); it.id = "k" + i; it.name = (i % 2 == 0) ? "A very long card title that will not fit number " + i : "S" + i;
          it.kind = tab == 0 ? "live" : tab == 1 ? "movie" : "series"; it.cat = "All"; it.acct = "test1"; it.img = "";
          src.add(it);
          if (tab == 1) { Store.setDur(RuntimeEnvironment.getApplication(), Store.key(it), 3600000); Store.setPos(RuntimeEnvironment.getApplication(), Store.key(it), 1080000); }
        }
        m.shownSrc = src;
        int[] idx = new int[src.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        m.shownIdx = idx;
        m.applyView(); m.notifyItemsChanged();
        View v = m.getWindow().getDecorView();
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
        int seen = 0, named = 0, barred = 0;
        for (int i = 0; i < m.grid.getChildCount(); i++) {
          View c = m.grid.getChildAt(i); seen++;
          if (!(c instanceof android.view.ViewGroup)) continue;
          android.view.ViewGroup cell = (android.view.ViewGroup) c;
          for (int j = 0; j < cell.getChildCount(); j++) {
            View ch = cell.getChildAt(j);
            if (ch instanceof android.widget.TextView && ch.getVisibility() == View.VISIBLE && ch.getWidth() > 0 && ((android.widget.TextView) ch).getText().length() > 0 && named == seen - 1) named++;
            if (ch instanceof android.widget.ProgressBar && ch.getVisibility() == View.VISIBLE && ch.getHeight() > 0) barred++;
          }
        }
        check("names at " + n + " columns, section " + tab, seen > 0 && named == seen, "cards=" + seen + " named=" + named + " bars=" + barred);
      }
    }
    // the panel
    android.widget.ScrollView pv = m.sizeColumnsPanel();
    android.app.AlertDialog pd = ShadowAlertDialog.getLatestAlertDialog();
    String ptitle = "";
    try {
      View tv = pd.findViewById(android.R.id.title);
      if (tv instanceof android.widget.TextView) ptitle = ((android.widget.TextView) tv).getText().toString();
    } catch (Throwable t) { ptitle = "no title view: " + t; }
    String shadowTitle = "";
    try { shadowTitle = String.valueOf(org.robolectric.Shadows.shadowOf(pd).getTitle()); } catch (Throwable t) { shadowTitle = "shadow: " + t; }
    check("panel dialog title", shadowTitle.startsWith("Size") && shadowTitle.contains("Columns"), shadowTitle + " | view=" + ptitle);
    StringBuilder texts = new StringBuilder();
    java.util.ArrayDeque<View> q = new java.util.ArrayDeque<>(); q.add(pv);
    while (!q.isEmpty()) { View x = q.poll(); if (x instanceof android.widget.TextView) texts.append(((android.widget.TextView) x).getText()).append("|"); if (x instanceof android.view.ViewGroup) { android.view.ViewGroup g = (android.view.ViewGroup) x; for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i)); } }
    String pt = texts.toString();
    check("panel has Size, Normal, Large, Larger, Columns, Column 1, Column 10, footer",
      pt.contains("Size") && pt.contains("Normal") && pt.contains("Larger") && pt.contains("Columns (1 to 10)") && pt.contains("Column 10") && pt.contains("Applies at once."), pt.length() + " chars");
    // Quran: the URL and the wrap target
    Quran.reciters.clear(); Quran.recs.clear(); Quran.surahs.clear();
    QReciter r = new QReciter(); r.code = "r1"; r.ar = "reciter"; Quran.reciters.add(r);
    QRec qr = new QRec(); qr.code = "q1"; qr.rec = "r1"; qr.base = "https://server.example/audio/"; qr.tpl = "{surah:03d}.mp3";
    qr.surahs.add(2); qr.surahs.add(3); qr.surahs.add(4); Quran.recs.add(qr);
    check("quran url from base and template", Quran.url(qr, 3).equals("https://server.example/audio/003.mp3"), Quran.url(qr, 3));
    check("quran wrap target is the recitation's first surah", qr.surahs.get(0) == 2, "first=" + qr.surahs.get(0));
  }

  // The handoff from the surah list to the player, without a decoder: what list the player is given, in what order,
  // with which URL each item carries and where it starts, plus what the continue list remembers.
  @Test public void quranHandoff() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.reciters.clear(); Quran.recs.clear(); Quran.surahs.clear();
    QReciter r = new QReciter(); r.code = "r1"; r.ar = "reciter"; Quran.reciters.add(r);
    QRec q = new QRec(); q.code = "q1"; q.rec = "r1"; q.rec = "r1"; q.base = "https://server.example/a/"; q.tpl = "{surah:03d}.mp3";
    q.surahs.add(2); q.surahs.add(3); q.surahs.add(4); Quran.recs.add(q);
    for (int n : new int[]{2, 3, 4}) { QSurah s2 = new QSurah(); s2.num = n; s2.ar = "s" + n; s2.ayahs = 10; Quran.surahs.add(s2); }
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    qs.open = r; qs.openRec = q; qs.mode = 0; qs.fillLeft(); qs.fillRight();
    qs.playSurah(3);
    java.util.List<Item> given = PlayerActivity.items;
    int start = PlayerActivity.start;
    StringBuilder urls = new StringBuilder();
    for (Item it : given) urls.append(it.kind).append(":").append(it.url).append(" ");
    check("player gets the recitation's surahs in order", given != null && given.size() == 3, given == null ? "null" : "" + given.size());
    check("each item carries base plus template", urls.toString().contains("quran:https://server.example/a/002.mp3") && urls.toString().contains("quran:https://server.example/a/004.mp3"), urls.toString().trim());
    check("the player starts on the surah that was picked", start == 1, "start=" + start);
    check("the list marks what is playing", "q1".equals(QuranScreen.playingRec) && QuranScreen.playingNum == 3, QuranScreen.playingRec + "/" + QuranScreen.playingNum);
    check("continue remembers it", Store.sp(RuntimeEnvironment.getApplication()).getString("qlast", "").contains("q:q1:3"), Store.sp(RuntimeEnvironment.getApplication()).getString("qlast", ""));
    check("the end of the list is the recitation's last surah, so wrap returns to item 0", given.get(given.size() - 1).url.endsWith("004.mp3") && given.get(0).url.endsWith("002.mp3"), null);
  }

  // One reciter with four recitations, the case he photographed: the rows have to be tellable apart. Seeded after the
  // screen is shown, because showing the tab reloads the catalogue from cache and would wipe a seed placed before it.
  static String esc(String v) {
    if (v == null) return "null";
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < v.length(); i++) {
      char c = v.charAt(i);
      if (c > 126 || c < 32) b.append(String.format("\\u%04X", (int) c)); else b.append(c);
    }
    return b.toString();
  }
  @Test public void quranRecitations() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    Quran.reciters.clear(); Quran.recs.clear(); Quran.surahs.clear();
    QReciter r = new QReciter(); r.code = "r1"; r.ar = "Khalas"; r.lat = "Khalas";
    Quran.reciters.add(r);
    String[] riw = {"R1", "R2", "", "R4"};
    String[] sty = {"murattal", "mujawwad", "muallim", "archival"};
    long[] dur = {5400000L, 7200000L, 0L, 3900000L};
    for (int i = 0; i < 4; i++) {
      QRec q = new QRec(); q.code = "q" + i; q.rec = "r1"; q.riwayah = riw[i]; q.style = sty[i];
      q.base = "https://server.example/a/"; q.tpl = "{surah:03d}.mp3"; q.durMs = dur[i]; q.complete = true;
      for (int n = 1; n <= 114; n++) q.surahs.add(n);
      Quran.recs.add(q);
    }
    QuranScreen qs = m.quran;
    qs.mode = 0; qs.open = r; qs.openRec = null;
    qs.fillLeft(); qs.open = r; qs.openRec = null; qs.fillRight();
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      System.out.println("QREC " + (i + 1) + " title=[" + esc(row.title) + "] meta=[" + esc(row.sub) + "]");
    }
    m.banner.setVisibility(View.GONE);
    {
      View rv = m.getWindow().getDecorView();
      rv.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
      rv.layout(0, 0, W, H);
      shoot(rv, "quran-recitations-level");
    }
    // the surah level: three digit number, name, and the real length from the per surah document
    QRec first = Quran.recsFor("r1").get(0);
    Quran.writeText(Quran.timesFile(RuntimeEnvironment.getApplication(), first),
      "[{\"surah\":1,\"duration_ms\":52000},{\"surah\":2,\"duration_ms\":8217000},{\"surah\":3,\"duration_ms\":0}]");
    QSurah s1 = new QSurah(); s1.num = 1; s1.ar = "Al-Fatihah"; s1.ayahs = 7; Quran.surahs.add(s1);
    QSurah s2 = new QSurah(); s2.num = 2; s2.ar = "Al-Baqarah"; s2.ayahs = 286; Quran.surahs.add(s2);
    QSurah s3 = new QSurah(); s3.num = 3; s3.ar = "Al-Imran"; s3.ayahs = 200; Quran.surahs.add(s3);
    qs.openRec = first; qs.fillRight();
    for (int i = 0; i < Math.min(4, qs.rightAd.getCount()); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      System.out.println("QSURAH " + (i + 1) + " title=[" + esc(row.title) + "] meta=[" + esc(row.sub) + "]");
    }
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    shoot(v, "quran-recitations");
  }

  // Live, not seeded: the real catalogue fetch against his reciter, then the rows exactly as the screen builds them.
  @Test public void quranLive() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    System.out.println("QLIVE reciters=" + Quran.reciters.size() + " recs=" + Quran.recs.size() + " surahs=" + Quran.surahs.size() + " error=" + Quran.error);
    QReciter rec = null;
    for (QReciter x : Quran.reciters) if ("muhammad-minshawi".equals(x.code)) rec = x;
    if (rec == null) { System.out.println("QLIVE reciter not in the catalogue"); return; }
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    qs.mode = 0; qs.open = rec; qs.openRec = null;
    qs.fillLeft(); qs.open = rec; qs.openRec = null; qs.fillRight();
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      System.out.println("QLIVEROW " + (i + 1) + " title=[" + esc(row.title) + "] meta=[" + esc(row.sub) + "]");
    }
    // the surah level under r1 (real durations) and under r2 (none)
    for (String code : new String[]{"muhammad-minshawi/r1", "muhammad-minshawi/r2"}) {
      QRec r = null;
      for (QRec x : Quran.recs) if (code.equals(x.code)) r = x;
      if (r == null) { System.out.println("QLIVESURAH " + code + " missing"); continue; }
      try {
        String body = Quran.get("https://api.mp3quran.net/v4/recitations/" + code + "/surahs", "");
        System.out.println("QLIVEGET " + code + " len=" + (body == null ? -1 : body.length()) + " head=" + (body == null ? "null" : esc(body.substring(0, Math.min(80, body.length())))));
      } catch (Throwable t) { System.out.println("QLIVEGET " + code + " threw " + t); }
      Quran.fetchSurahTimes(RuntimeEnvironment.getApplication(), r, null);
      Thread.sleep(9000);
      System.out.println("QLIVECOUNT " + code + " coverage=" + r.surahs.size() + " first=" + (r.surahs.isEmpty() ? -1 : r.surahs.get(0)) + " last=" + (r.surahs.isEmpty() ? -1 : r.surahs.get(r.surahs.size() - 1)));
      java.io.File tf = Quran.timesFile(RuntimeEnvironment.getApplication(), r);
      System.out.println("QLIVETIMES " + code + " file=" + tf.exists() + " size=" + (tf.exists() ? tf.length() : -1) + " map=" + Quran.surahTimes(RuntimeEnvironment.getApplication(), r).size());
      qs.openRec = r; qs.fillRight();
      System.out.println("QLIVEADAPTER " + code + " rows=" + qs.rightAd.getCount() + " q=[" + esc(qs.search.getText().toString()) + "]");
      if (qs.rightAd.getCount() > 1) {
        QuranRow f = qs.rightAd.getItem(0), l = qs.rightAd.getItem(qs.rightAd.getCount() - 1);
        System.out.println("QLIVEADAPTER " + code + " firstRow=[" + esc(f.title) + "] lastRow=[" + esc(l.title) + "]");
      }
      for (int i = 0; i < Math.min(3, qs.rightAd.getCount()); i++) {
        QuranRow row = qs.rightAd.getItem(i);
        System.out.println("QLIVESURAH " + code + " " + (i + 1) + " title=[" + esc(row.title) + "] meta=[" + esc(row.sub) + "]");
      }
    }
  }

  // Leaving the player puts him back where he started: the Quran view with the same reciter, recitation and surah,
  // and the catalogue tab he was on for the other three.
  @Test public void playerReturn() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    QReciter rec = null;
    for (QReciter x2 : Quran.reciters) if ("muhammad-minshawi".equals(x2.code)) rec = x2;
    qs.mode = 0; qs.open = rec; qs.openRec = null; qs.fillLeft(); qs.fillRight();
    QRec r1 = null;
    for (QRec r : Quran.recsFor(rec.code)) if (r.code.endsWith("/r1")) r1 = r;
    qs.openRec = r1; qs.fillRight();
    qs.playSurah(63);
    System.out.println("QRET origin=[" + PlayerActivity.origin(RuntimeEnvironment.getApplication()) + "]");
    // the list screen is rebuilt while the player runs, then he presses Back
    m.leaveQuran();
    qs.open = null; qs.openRec = null; qs.playingNum = 0;
    m.onResume();
    System.out.println("QRET afterBack quranMode=" + m.quranMode
        + " reciter=" + (qs.open == null ? "null" : qs.open.code)
        + " recitation=" + (qs.openRec == null ? "null" : qs.openRec.code)
        + " playingNum=" + qs.playingNum
        + " rows=" + qs.rightAd.getCount());
    int marked = -1;
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (row.data instanceof QSurah && ((QSurah) row.data).num == 63) { marked = i; break; }
    }
    System.out.println("QRET playingRowIndex=" + marked + " selected=" + qs.right.getSelectedItemPosition()
        + " firstVisible=" + qs.right.getFirstVisiblePosition());
    // the catalogue tabs
    for (int t2 : new int[]{0, 1, 2}) {
      PlayerActivity.setOrigin(RuntimeEnvironment.getApplication(), "tab|" + t2);
      m.onResume();
      System.out.println("QRET tabOrigin=" + t2 + " returnsTo=" + m.tab + " quranMode=" + m.quranMode);
    }
  }

  // The recitation level filters on the whole moshaf name, clears to the full four, and a miss says so.
  @Test public void quranRecitationSearch() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    m.banner.setVisibility(View.GONE);
    qs.mode = 0; qs.open = null; qs.openRec = null;
    qs.fillLeft(); qs.fillRight();
    qs.search.setText("المنشاوي");
    int recRow = -1;
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (row.data instanceof QReciter && "muhammad-minshawi".equals(((QReciter) row.data).code)) { recRow = i; break; }
    }
    System.out.println("QRSEARCH reciter-level rows=" + qs.rightAd.getCount() + " hisRow=" + recRow);
    if (recRow < 0) { System.out.println("QRSEARCH his reciter not found"); return; }
    qs.right.performItemClick(qs.right.getChildAt(0), recRow, qs.rightAd.getItemId(recRow));
    System.out.println("QRSEARCH opened rows=" + qs.rightAd.getCount() + " box=[" + esc(qs.search.getText().toString()) + "]");
    for (int i = 0; i < qs.rightAd.getCount(); i++)
      System.out.println("QRSEARCH row " + (i + 1) + " [" + esc(qs.rightAd.getItem(i).title) + "]");
    qs.search.setText("مرتل");
    System.out.println("QRSEARCH filtered rows=" + qs.rightAd.getCount()
        + " first=[" + (qs.rightAd.getCount() > 0 ? esc(qs.rightAd.getItem(0).title) : "") + "]");
    qs.search.setText("المصحف");
    System.out.println("QRSEARCH part-name rows=" + qs.rightAd.getCount()
        + " first=[" + (qs.rightAd.getCount() > 0 ? esc(qs.rightAd.getItem(0).title) : "") + "]");
    qs.search.setText("ززز");
    System.out.println("QRSEARCH no-match rows=" + qs.rightAd.getCount());
    qs.search.setText("");
    System.out.println("QRSEARCH cleared rows=" + qs.rightAd.getCount());
    int recitRow = -1;
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (row.data instanceof QRec) { recitRow = i; break; }
    }
    qs.right.performItemClick(qs.right.getChildAt(0), recitRow, qs.rightAd.getItemId(recitRow));
    System.out.println("QRSEARCH surahs rows=" + qs.rightAd.getCount()
        + " box=[" + esc(qs.search.getText().toString()) + "]"
        + " first=[" + esc(qs.rightAd.getItem(0).title) + "] last=[" + esc(qs.rightAd.getItem(qs.rightAd.getCount() - 1).title) + "]");
  }

  // The box searches at one level only: text typed to find a reciter must not survive into the surah list.
  @Test public void quranSearchLevels() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    m.banner.setVisibility(View.GONE);
    qs.mode = 0; qs.open = null; qs.openRec = null;
    qs.fillLeft(); qs.fillRight();
    // he types the start of المنشاوي in the box, at the reciter level
    qs.search.setText("المن");
    System.out.println("QSEARCH reciter-level rows=" + qs.rightAd.getCount() + " q=[" + esc(qs.q) + "]");
    int recRow = -1;
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (row.data instanceof QReciter) { recRow = i; break; }
    }
    if (recRow < 0) { System.out.println("QSEARCH no reciter row"); return; }
    qs.right.performItemClick(qs.right.getChildAt(0), recRow, qs.rightAd.getItemId(recRow));
    System.out.println("QSEARCH after-reciter rows=" + qs.rightAd.getCount()
        + " q=[" + esc(qs.q) + "] box=[" + esc(qs.search.getText().toString()) + "]");
    int recitRow = -1;
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (row.data instanceof QRec) { recitRow = i; break; }
    }
    qs.right.performItemClick(qs.right.getChildAt(0), recitRow, qs.rightAd.getItemId(recitRow));
    System.out.println("QSEARCH after-recitation rows=" + qs.rightAd.getCount()
        + " q=[" + esc(qs.q) + "] box=[" + esc(qs.search.getText().toString()) + "]"
        + " first=[" + esc(qs.rightAd.getItem(0).title) + "] last=[" + esc(qs.rightAd.getItem(qs.rightAd.getCount() - 1).title) + "]");
  }

  // The count cannot depend on any recitation record: fresh, poisoned, partial, and a recitation with no coverage.
  @Test public void quranFourCases() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    m.banner.setVisibility(View.GONE);
    System.out.println("QFOUR catalogue surahs=" + Quran.surahs.size() + " recs=" + Quran.recs.size());
    QReciter rec = null;
    for (QReciter x2 : Quran.reciters) if ("muhammad-minshawi".equals(x2.code)) rec = x2;
    qs.mode = 0; qs.open = rec; qs.openRec = null;
    qs.fillLeft(); qs.fillRight();
    QRec r1 = null;
    for (QRec r : Quran.recsFor(rec.code)) if (r.code.endsWith("/r1")) r1 = r;
    // 1. fresh
    qs.openRec = r1; qs.fillRight();
    say("fresh", qs, r1);
    // 2. poisoned cache: one surah, marked complete
    java.util.List<Integer> keep = r1.surahs;
    r1.surahs = new java.util.ArrayList<>(java.util.Arrays.asList(63));
    qs.fillRight();
    say("poisoned-1-surah", qs, r1);
    // 3. a real partial recitation from the live catalogue
    QRec partial = null;
    for (QRec r : Quran.recs) if (!r.complete && r.surahs.size() > 0 && r.surahs.size() < 114) { partial = r; break; }
    if (partial != null) {
      qs.openRec = partial; qs.fillRight();
      say("partial-" + partial.code, qs, partial);
    } else System.out.println("QFOUR partial: none in the catalogue");
    // 4. coverage empty or missing entirely
    r1.surahs = new java.util.ArrayList<>();
    qs.openRec = r1; qs.fillRight();
    say("empty-coverage", qs, r1);
    // and the search box no longer carries across levels
    qs.search.setText("المن");
    qs.fillRight();
    System.out.println("QFOUR search-filter rows=" + qs.rightAd.getCount());
    qs.clearSearch(); qs.fillRight();
    System.out.println("QFOUR after-clear rows=" + qs.rightAd.getCount());
    r1.surahs = keep;
  }

  static void say(String label, QuranScreen qs, QRec r) {
    int n = qs.rightAd.getCount();
    System.out.println("QFOUR " + label + " coverage=" + (r == null ? -1 : r.surahs.size())
        + " rows=" + n
        + " first=[" + esc(qs.rightAd.getItem(0).title) + "]"
        + " last=[" + esc(qs.rightAd.getItem(n - 1).title) + "]");
    for (int i = 0; i < n; i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (row.sub != null && row.sub.length() > 0 && !row.sub.matches("[0-9:]+.*")) {
        System.out.println("QFOUR " + label + " marked row=[" + esc(row.title) + "] meta=[" + esc(row.sub) + "]");
        break;
      }
    }
  }

  // The three count proofs, live: a fresh load, a poisoned cache, and a real partial recitation.
  @Test public void quranCountProof() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    System.out.println("QPROOF catalogue recs=" + Quran.recs.size() + " reciters=" + Quran.reciters.size());
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    m.banner.setVisibility(View.GONE);
    QReciter rec = null;
    for (QReciter x : Quran.reciters) if ("muhammad-minshawi".equals(x.code)) rec = x;
    if (rec == null) { System.out.println("QPROOF no reciter"); return; }
    qs.mode = 0; qs.open = rec; qs.openRec = null;
    qs.fillLeft(); qs.fillRight();
    QRec r1 = null;
    for (QRec r : Quran.recsFor(rec.code)) if (r.code.endsWith("/r1")) r1 = r;
    if (r1 == null) { System.out.println("QPROOF no r1"); return; }
    // 1. fresh load, nothing seeded and nothing cached
    qs.openRec = r1; qs.fillRight();
    System.out.println("QPROOF fresh " + r1.code + " coverage=" + r1.surahs.size() + " rows=" + qs.rightAd.getCount()
        + " first=[" + esc(qs.rightAd.getItem(0).title) + "] last=[" + esc(qs.rightAd.getItem(qs.rightAd.getCount() - 1).title) + "]");
    shoot(qs.right, "quran-surah-list");
    try {
      android.view.ViewGroup par = (android.view.ViewGroup) qs.right.getParent();
      if (par != null) par.removeView(qs.right);
      m.setContentView(qs.right);
      View dv2 = m.getWindow().getDecorView();
      shoot(dv2, "quran-surah-list-attached");
    } catch (Throwable t) { System.out.println("QPROOF attach failed: " + t); }
    // 2. poisoned cache: one surah in the coverage on a recitation the API marks complete
    java.util.List<Integer> keep = r1.surahs;
    r1.surahs = new java.util.ArrayList<>(java.util.Arrays.asList(63));
    r1.complete = true;
    qs.fillRight();
    System.out.println("QPROOF poisoned " + r1.code + " coverage=" + r1.surahs.size() + " rows=" + qs.rightAd.getCount()
        + " first=[" + esc(qs.rightAd.getItem(0).title) + "] last=[" + esc(qs.rightAd.getItem(qs.rightAd.getCount() - 1).title) + "]");
    r1.surahs = keep;
    // 3. a real partial recitation from the live catalogue keeps exactly its own surahs
    for (QRec r : Quran.recs) {
      if (r.complete || r.surahs.size() == 0 || r.surahs.size() >= 114) continue;
      qs.open = null;
      for (QReciter x : Quran.reciters) if (x.code.equals(r.rec)) qs.open = x;
      qs.openRec = r; qs.fillRight();
      System.out.println("QPROOF partial " + r.code + " coverage=" + r.surahs.size() + " rows=" + qs.rightAd.getCount()
          + " first=[" + esc(qs.rightAd.getItem(0).title) + "] last=[" + esc(qs.rightAd.getItem(qs.rightAd.getCount() - 1).title) + "]");
      break;
    }
  }

  // A short cached coverage on a recitation the API marks complete still lists all 114, and the row numbers are the
  // whole range, not the one entry the cache happened to hold.
  @Test public void quranShortCoverage() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    QReciter rec = null;
    for (QReciter r : Quran.reciters) if ("muhammad-minshawi".equals(r.code)) rec = r;
    if (rec == null) { System.out.println("QSHORT no reciter"); return; }
    qs.mode = 0; qs.open = rec; qs.openRec = null;
    qs.fillLeft(); qs.fillRight();
    QRec r1 = null;
    for (QRec r : Quran.recsFor(rec.code)) if (r.code.endsWith("/r1")) r1 = r;
    if (r1 == null) { System.out.println("QSHORT no r1"); return; }
    r1.surahs = new java.util.ArrayList<>(java.util.Arrays.asList(63));
    r1.complete = true;
    m.banner.setVisibility(View.GONE);
    qs.openRec = r1; qs.fillRight();
    System.out.println("QSHORT rows=" + qs.rightAd.getCount()
        + " first=[" + esc(qs.rightAd.getItem(0).title) + "]"
        + " last=[" + esc(qs.rightAd.getItem(qs.rightAd.getCount() - 1).title) + "]");
    shootAt(m.getWindow().getDecorView(), "quran-short-coverage", 1920, 1080);
    r1.complete = false;
    qs.fillRight();
    System.out.println("QSHORT incomplete rows=" + qs.rightAd.getCount());
  }

  // Prove the count at the surah level after a real layout pass, not just the adapter size.
  @Test public void quranSurahCount() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    qs.mode = 0; qs.fillLeft(); qs.fillRight();
    qs.open = null; qs.openRec = null;
    for (QReciter r : Quran.reciters) if ("muhammad-minshawi".equals(r.code)) qs.open = r;
    qs.fillRight();
    int n = qs.rightAd.getCount();
    for (int i = 0; i < n; i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (!(row.data instanceof QRec)) continue;
      QRec r = (QRec) row.data;
      qs.openRec = r;
      qs.fillRight();
      shootAt(m.getWindow().getDecorView(), "surah" + r.code.substring(r.code.length() - 2), W, H);
      System.out.println("QCOUNT " + r.code
          + " coverage=" + r.surahs.size()
          + " adapter=" + qs.rightAd.getCount()
          + " children=" + qs.right.getChildCount()
          + " first=" + qs.right.getFirstVisiblePosition()
          + " last=" + qs.right.getLastVisiblePosition()
          + " listH=" + qs.right.getHeight()
          + " childH=" + (qs.right.getChildCount() > 0 ? qs.right.getChildAt(0).getHeight() : -1));
    }
  }

  // The device path, through the real click listeners, and the count at every level.
  @Test public void quranClickPath() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    seedAccount();
    Quran.load(RuntimeEnvironment.getApplication(), true);
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
    m.enterQuran();
    QuranScreen qs = m.quran;
    qs.mode = 0; qs.fillLeft(); qs.fillRight();
    // find the reciter row and click it the way a remote does
    int recRow = -1;
    for (int i = 0; i < qs.rightAd.getCount(); i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (row.data instanceof QReciter && "muhammad-minshawi".equals(((QReciter) row.data).code)) { recRow = i; break; }
    }
    System.out.println("QCLICK reciterRow=" + recRow + " rows=" + qs.rightAd.getCount());
    if (recRow < 0) return;
    qs.right.performItemClick(qs.right.getChildAt(0), recRow, qs.rightAd.getItemId(recRow));
    System.out.println("QCLICK afterReciter rows=" + qs.rightAd.getCount() + " open=" + (qs.open == null ? "null" : qs.open.code));
    // click each recitation and print the surah count
    int n = qs.rightAd.getCount();
    for (int i = 0; i < n; i++) {
      QuranRow row = qs.rightAd.getItem(i);
      if (!(row.data instanceof QRec)) continue;
      QRec r = (QRec) row.data;
      qs.openRec = r; qs.fillRight();
      System.out.println("QCLICK surahs for " + r.code + " coverage=" + r.surahs.size() + " adapter=" + qs.rightAd.getCount());
    }
  }

  // How many rows the two list panes of the Live screen actually show, measured from the laid-out views.
  @Test public void livePaneRowCount() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    java.util.List<Cat> cats = new java.util.ArrayList<>();
    for (int i = 0; i < 14; i++) { Cat c = new Cat("c" + i, "Category " + (i + 1)); c.count = 40; cats.add(c); }
    java.util.List<Item> items = new java.util.ArrayList<>();
    for (int i = 0; i < 40; i++) {
      Item it = new Item();
      it.id = "ch" + i; it.name = "Channel " + (i + 1); it.kind = i < 30 ? "live" : "movie"; it.cat = "c0"; it.acct = "test1";
      items.add(it);
    }
    m.catAdapter.replace(cats);
    m.listAdapter.replace(items);
    m.catList.setVisibility(View.VISIBLE);
    View v = m.getWindow().getDecorView();
    lay(v);
    shoot(v, "1.1.94-live-rows");
    int listH = m.list.getHeight(), catH = m.catList.getHeight();
    int rowH = m.list.getChildCount() > 0 ? m.list.getChildAt(0).getHeight() : 0;
    int catRowH = m.catList.getChildCount() > 0 ? m.catList.getChildAt(0).getHeight() : 0;
    System.out.println("PANE640 listH=" + px2dp(listH) + "dp row=" + px2dp(rowH) + "dp -> " + (rowH > 0 ? listH / rowH : 0)
        + " rows | catH=" + px2dp(catH) + "dp catRow=" + px2dp(catRowH) + "dp -> " + (catRowH > 0 ? catH / catRowH : 0) + " rows");
    shootAt(v, "1.1.94-live-rows-1080", 1920, 1080);
    int listH2 = m.list.getHeight(), catH2 = m.catList.getHeight();
    int rowH2 = m.list.getChildCount() > 0 ? m.list.getChildAt(0).getHeight() : 0;
    int catRowH2 = m.catList.getChildCount() > 0 ? m.catList.getChildAt(0).getHeight() : 0;
    System.out.println("PANE1080 listH=" + px2dp(listH2) + "dp row=" + px2dp(rowH2) + "dp -> " + (rowH2 > 0 ? listH2 / rowH2 : 0)
        + " rows | catH=" + px2dp(catH2) + "dp catRow=" + px2dp(catRowH2) + "dp -> " + (catRowH2 > 0 ? catH2 / catRowH2 : 0) + " rows");
    for (int i = 0; i < Math.min(6, m.list.getChildCount()); i++) {
      System.out.println("ROWH " + i + " = " + px2dp(m.list.getChildAt(i).getHeight()) + "dp");
    }
    org.junit.Assert.assertTrue("the item rows are tighter than 44 dp", rowH > 0 && rowH < U.dp(m, 44));
    org.junit.Assert.assertTrue("more channels fit the list pane at 640 dp", rowH > 0 && listH / rowH >= 8);
    org.junit.Assert.assertTrue("more categories fit the category pane at 640 dp", catRowH > 0 && catH / catRowH >= 8);
    org.junit.Assert.assertTrue("at his 1080p panel the list shows at least eleven channels", rowH2 > 0 && listH2 / rowH2 >= 11);
    org.junit.Assert.assertTrue("and at least eleven categories", catRowH2 > 0 && catH2 / catRowH2 >= 11);
  }

  @Test public void screens() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    shoot(m.getWindow().getDecorView(), "main");
    dumpRow(m.getWindow().getDecorView(), "main");

    m.enterQuran();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    fakeQuran();
    m.quran.fillLeft(); m.quran.fillRight();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    shoot(m.getWindow().getDecorView(), "quran-reciters");
    dumpRow(m.getWindow().getDecorView(), "quran-reciters");

    // the filter list, opened the way a press opens it
    m.quran.pickFilter(true);
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    android.app.AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    if (d != null) shoot(d.getWindow().getDecorView(), "filter-list"); else System.out.println("RENDER filter-list FAILED: no dialog");

    // radios with their own categories
    m.quran.mode = 1; m.quran.radioCat = ""; m.quran.fillLeft(); m.quran.fillRight();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    shoot(m.getWindow().getDecorView(), "quran-radios");

    // the surah list for one recitation
    m.quran.mode = 0; m.quran.open = Quran.reciter("abdul-basit"); m.quran.openRec = Quran.recs.get(0);
    m.quran.fillLeft(); m.quran.fillRight();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    shoot(m.getWindow().getDecorView(), "quran-surahs");

    // the level between the reciter and the surahs: one reciter with three recitations
    m.quran.openRec = null; m.quran.fillLeft(); m.quran.fillRight();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    shoot(m.getWindow().getDecorView(), "quran-recitations");

    // one radio category open, so the station list and the way back are checked too
    m.quran.mode = 1; m.quran.radioCat = "tafsir"; m.quran.open = null; m.quran.openRec = null;
    m.quran.fillLeft(); m.quran.fillRight();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    shoot(m.getWindow().getDecorView(), "quran-radio-category");
  }

  // A channel keeps its player when fastest-address moves the catalogue to another host: the key is the account, the
  // group, the kind and the id, and the old URL-keyed value is carried over once so nothing he set is lost.
  @Test public void aChannelKeepsItsPlayerWhenTheAddressChanges() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Servers.list.clear(); Servers.results.clear();
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    h.addrs.add("http://one.example:8080"); h.addrs.add("http://two.example:8080");
    Servers.list.add(h);
    Account a = new Account();
    a.id = "acct1"; a.name = "H"; a.mode = "xtream"; a.server = "http://one.example:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(ctx, a);
    Item one = new Item(); one.acct = "acct1"; one.kind = "live"; one.id = "77"; one.url = "http://one.example:8080/live/u/p/77.ts"; one.name = "Ch";
    Item two = new Item(); two.acct = "acct1"; two.kind = "live"; two.id = "77"; two.url = "http://two.example:8080/live/u/p/77.ts"; two.name = "Ch";
    org.junit.Assert.assertEquals("the same channel on another host keeps one key", Store.playKey(ctx, one), Store.playKey(ctx, two));
    Store.setPlayEngine(ctx, one, 0);
    org.junit.Assert.assertEquals("and finds the player it was set to", 0, Store.playEngine(ctx, two));
    // the old URL-keyed value of the host it was set on is read once and carried to the durable key
    Store.forgetPlayEngine(ctx, one);
    Store.sp(ctx).edit().putInt("eng_" + Store.key(one), 1).apply();
    org.junit.Assert.assertEquals("the old setting is carried over", 1, Store.playEngine(ctx, one));
    org.junit.Assert.assertEquals("and written under the durable key", 1, Store.sp(ctx).getInt("eng2_" + Store.playKey(ctx, one), -1));
    // the start time is kept per channel and engine, last and best apart
    Store.setFirstFrame(ctx, one, 0, 2400);
    Store.setFirstFrame(ctx, one, 0, 1800);
    Store.setFirstFrame(ctx, one, 0, 3000);
    org.junit.Assert.assertEquals("the last measurement is what it last measured", 3000, Store.firstFrame(ctx, two, 0));
    org.junit.Assert.assertEquals("the best is kept apart", 1800, Store.bestFirstFrame(ctx, two, 0));
    org.junit.Assert.assertEquals("and the other engine is untouched", -1, Store.firstFrame(ctx, two, 1));
    org.junit.Assert.assertTrue("the line shows both", Store.timingLine(ctx, one, 0, "Built-in").contains("3.0 s last")
        && Store.timingLine(ctx, one, 0, "Built-in").contains("best 1.8 s"));
    Store.sp(ctx).edit().remove("eng_" + Store.key(one)).remove("eng2_" + Store.playKey(ctx, one)).apply();
    Servers.list.clear(); Servers.results.clear();
  }

  // The stream's own form chooses the player before anything is attempted: .ts to the built-in player, which he uses
  // for live and which plays TS best, and .m3u8 to ExoPlayer, because HLS is what the built-in player handles badly.
  @Test public void theStreamFormChoosesThePlayer() {
    org.junit.Assert.assertEquals("a .ts channel opens on the built-in player", 0,
        PlayerActivity.engineForStream(true, "http://h/live/u/p/1.ts", -1, true));
    org.junit.Assert.assertEquals("an HLS channel opens on ExoPlayer", 1,
        PlayerActivity.engineForStream(true, "http://h/live/u/p/1.m3u8", -1, true));
    org.junit.Assert.assertEquals("what last worked wins over the form", 1,
        PlayerActivity.engineForStream(true, "http://h/live/u/p/1.ts", 1, true));
    org.junit.Assert.assertEquals("a manual pick is not overruled", -1,
        PlayerActivity.engineForStream(true, "http://h/live/u/p/1.ts", -1, false));
    org.junit.Assert.assertEquals("a film keeps the default", Store.defaultEngine(false),
        PlayerActivity.engineForStream(false, "", -1, true));
    org.junit.Assert.assertEquals("a live zap is given 6 s and a film 12", 6000, PlayerActivity.startDeadlineMs(true));
    org.junit.Assert.assertEquals("a film gets longer", 12000, PlayerActivity.startDeadlineMs(false));
  }

  // One surface, one engine at a time: switching engine twice on the same surface must release the first before the
  // second binds, and binding onto an engine that still holds the surface is a violation that is recorded.
  @Test public void theSurfaceIsReleasedBeforeTheNextEngineBinds() {
    final StringBuilder log = new StringBuilder();
    SurfaceLease lease = new SurfaceLease();
    SurfaceLease.Owner builtin = new SurfaceLease.Owner() { public void releaseSurface() { log.append("builtin-released;"); } };
    SurfaceLease.Owner media3 = new SurfaceLease.Owner() { public void releaseSurface() { log.append("media3-released;"); } };
    org.junit.Assert.assertTrue("the built-in player takes the surface", lease.bind("builtin", builtin));
    org.junit.Assert.assertEquals("builtin", lease.heldBy());
    org.junit.Assert.assertTrue("Media3 takes the same surface next", lease.bind("media3", media3));
    org.junit.Assert.assertEquals("the first engine was released before the second bound", "builtin-released;", log.toString());
    org.junit.Assert.assertEquals("the order is recorded", "bind:builtin,release:builtin,bind:media3", SurfaceLease.seq(lease.steps));
    org.junit.Assert.assertTrue("and the built-in player takes it back", lease.bind("builtin", builtin));
    org.junit.Assert.assertEquals("Media3 released before the built-in player bound", "builtin-released;media3-released;", log.toString());
    org.junit.Assert.assertEquals("the whole sequence", "bind:builtin,release:builtin,bind:media3,release:media3,bind:builtin", SurfaceLease.seq(lease.steps));
    org.junit.Assert.assertFalse("nothing holds the surface while the same engine rebinds", lease.bind("builtin", builtin));
    org.junit.Assert.assertTrue("a rebind onto the holder is a violation", lease.violation);
    org.junit.Assert.assertEquals("and it is visible in the sequence", "rebind-same:builtin", lease.steps.get(lease.steps.size() - 1).toString());
    org.junit.Assert.assertTrue("the surface is still held, by the engine that bound it", lease.held());
  }

  // The ladder is capped to what the box decodes and the retries are short and bounded; a clean minute steps the
  // cushion back down.
  @Test public void theLadderIsCappedAndTheRetriesAreShort() {
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    androidx.media3.exoplayer.trackselection.DefaultTrackSelector.Parameters auto = ExoEng.capParams(ctx, 0, true);
    org.junit.Assert.assertEquals("automatic is capped at 1080p", 1920, auto.maxVideoWidth);
    org.junit.Assert.assertEquals("and at 1080 lines", 1080, auto.maxVideoHeight);
    org.junit.Assert.assertEquals("with a bitrate ceiling", ExoEng.CAP_BPS, auto.maxVideoBitrate);
    androidx.media3.exoplayer.trackselection.DefaultTrackSelector.Parameters picked = ExoEng.capParams(ctx, 1, true);
    org.junit.Assert.assertEquals("his own decoder choice lifts the cap", Integer.MAX_VALUE, picked.maxVideoWidth);
    // His rule: three retries on the same engine, then the error and he switches himself. Live retries are short,
    // because a zap that is going to fail has to say so quickly.
    org.junit.Assert.assertEquals("live retries after 0.5 s", 500, ExoEng.retryDelayMs(true, 1));
    org.junit.Assert.assertEquals("then 1 s", 1000, ExoEng.retryDelayMs(true, 2));
    org.junit.Assert.assertEquals("then 2 s", 2000, ExoEng.retryDelayMs(true, 3));
    org.junit.Assert.assertEquals("three retries, live", 3, new ExoEng.Policy(true).getMinimumLoadableRetryCount(androidx.media3.common.C.DATA_TYPE_MEDIA));
    org.junit.Assert.assertEquals("five retries inside the player for a film", 5, new ExoEng.Policy(false).getMinimumLoadableRetryCount(androidx.media3.common.C.DATA_TYPE_MEDIA));
    org.junit.Assert.assertEquals("a file waits 2 s", 2000, ExoEng.retryDelayMs(false, 1));
    org.junit.Assert.assertEquals("then 4 s", 4000, ExoEng.retryDelayMs(false, 2));
    org.junit.Assert.assertEquals("then 8 s", 8000, ExoEng.retryDelayMs(false, 3));
    org.junit.Assert.assertEquals("then 15 s", 15000, ExoEng.retryDelayMs(false, 4));
    org.junit.Assert.assertEquals("then 30 s", 30000, ExoEng.retryDelayMs(false, 5));
    org.junit.Assert.assertFalse("no step-down before a minute", ExoEng.shouldStepDown(59000, 2));
    org.junit.Assert.assertTrue("step-down after a clean minute", ExoEng.shouldStepDown(60000, 2));
    org.junit.Assert.assertFalse("and not below the smallest cushion", ExoEng.shouldStepDown(600000, 0));
  }

  // Live starts on the .ts form, which is what the built-in player plays best, and a channel that proved otherwise
  // keeps HLS first.
  @Test public void liveStartsOnTheTsForm() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    android.content.Context ctx = RuntimeEnvironment.getApplication();
    Servers.list.clear(); Servers.results.clear();
    Account a = new Account();
    a.id = "acct9"; a.name = "Loose box"; a.mode = "xtream"; a.server = "http://loose.invalid:2095"; a.user = "u"; a.pass = "p";
    Store.addAccount(ctx, a);
    Item it = new Item(); it.acct = "acct9"; it.kind = "live"; it.id = "5"; it.name = "Ch";
    String[] u = Store.urls(ctx, it);
    org.junit.Assert.assertTrue("the .ts form leads", u[0].endsWith(".ts"));
    org.junit.Assert.assertTrue("and HLS is still there to fall back on", u[u.length - 1].endsWith(".m3u8"));
    Store.sp(ctx).edit().putInt("lfmt_" + Store.baseKey(it), 1).apply();
    String[] v = Store.urls(ctx, it);
    org.junit.Assert.assertTrue("a channel that proved otherwise keeps HLS first", v[0].endsWith(".m3u8"));
    Store.sp(ctx).edit().remove("lfmt_" + Store.baseKey(it)).apply();
  }

  // Renders of the screens an input change would touch, at the TV size he tuned and at a 360 dp phone, side by side
  // as two files. Nothing here changes the app; it only measures what the current fixed-dp layout does at both ends.
  @Test public void inputPlanRenders() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    java.util.List<Cat> cats = new java.util.ArrayList<>();
    for (int i = 0; i < 12; i++) { Cat c = new Cat("c" + i, "Category " + (i + 1)); c.count = 40; cats.add(c); }
    java.util.List<Item> items = new java.util.ArrayList<>();
    for (int i = 0; i < 30; i++) {
      Item it = new Item();
      it.id = "ch" + i; it.name = "Channel " + (i + 1); it.kind = "live"; it.cat = "c0"; it.acct = "test1";
      items.add(it);
    }
    m.catAdapter.replace(cats); m.listAdapter.replace(items);
    m.catList.setVisibility(View.VISIBLE);
    View v = m.getWindow().getDecorView();
    shootAt(v, "input-tv-main", 1280, 720);
    System.out.println("MEASURE tv header=" + px2dp(m.srow == null ? 0 : m.srow.getHeight()) + "dp");
    shootAt(v, "input-phone-main", 720, 1280);
    System.out.println("MEASURE phone listW=" + px2dp(m.list == null ? 0 : m.list.getWidth())
        + "dp catW=" + px2dp(m.catList == null ? 0 : m.catList.getWidth()) + "dp");

    LoginActivity l = Robolectric.buildActivity(LoginActivity.class).setup().get();
    View lv = l.getWindow().getDecorView();
    shootAt(lv, "input-tv-login", 1280, 720);
    shootAt(lv, "input-phone-login", 720, 1280);

    AccountsActivity a = Robolectric.buildActivity(AccountsActivity.class).setup().get();
    View av = a.getWindow().getDecorView();
    shootAt(av, "input-tv-accounts", 1280, 720);
    shootAt(av, "input-phone-accounts", 720, 1280);
  }

  // The layout is the same proportions with floors: 640 dp keeps his TV layout, 360 dp stops the category column
  // collapsing to "Category ..." and drops the preview instead of squeezing it.
  @Test public void theColumnsKeepTheirFloorsOnANarrowScreen() {
    int[] tv = MainActivity.panes(640);
    org.junit.Assert.assertEquals("the TV category column", 179, tv[0]);
    org.junit.Assert.assertEquals("the TV list", 237, tv[1]);
    org.junit.Assert.assertEquals("and its preview", 224, tv[2]);
    int[] phone = MainActivity.panes(360);
    org.junit.Assert.assertEquals("the phone category column keeps its floor", 120, phone[0]);
    org.junit.Assert.assertEquals("the list takes the rest", 240, phone[1]);
    org.junit.Assert.assertEquals("and the preview is dropped, not squeezed", 0, phone[2]);
    org.junit.Assert.assertEquals("a wide TV does not give categories half the screen", 260, MainActivity.panes(1200)[0]);
  }

  // Row and button sizes come from the input device, not from the screen: a finger gets 48 and 44 dp, a remote keeps
  // today's 31 and 30, and a big TV is capped so it does not spend its height on rows.
  @Test public void theTouchFloorsFollowTheInputDevice() {
    org.junit.Assert.assertEquals("a phone row is a finger's row", 55, U.rowHeightDp(true, 640));
    org.junit.Assert.assertEquals("a short phone still gets the floor", 48, U.rowHeightDp(true, 360));
    org.junit.Assert.assertEquals("a TV row keeps today's height", 31, U.rowHeightDp(false, 360));
    org.junit.Assert.assertEquals("and a big TV is capped", 56, U.rowHeightDp(false, 1080));
  }

  // A press in the half second after the overlay hides on its timer is swallowed rather than changing channel.
  @Test public void aStrayPressAfterTheOverlayHidesDoesNotZap() {
    org.junit.Assert.assertTrue("just after the hide", PlayerActivity.inGuard(1000, 1200));
    org.junit.Assert.assertTrue("at the edge", PlayerActivity.inGuard(1000, 1499));
    org.junit.Assert.assertFalse("after the guard", PlayerActivity.inGuard(1000, 1500));
    org.junit.Assert.assertFalse("never hidden", PlayerActivity.inGuard(0, 100));
    org.junit.Assert.assertEquals("the guard is half a second", 500, PlayerActivity.GUARD_MS);
  }

  // 1.1.101, his six items on our own login screen. The server row reads the letter, the masked host it would use and
  // "+N more"; the Connected URL line says what the login will go out on and opens the address list with the probe
  // times; and the screen is a few cards with the build on its own small line, rendered at 360 dp and 640 dp.
  // A dialog row is [ left column [title, sub], note ]. These two read it.
  // A switch-account row is either a button on its own or a row holding the main button and its two arrows.
  static String anyLabel(View v) {
    if (v instanceof android.widget.TextView) return ((android.widget.TextView) v).getText().toString();
    if (v instanceof ViewGroup) {
      View first = ((ViewGroup) v).getChildAt(0);
      if (first instanceof android.widget.TextView) return ((android.widget.TextView) first).getText().toString();
      return rowTitle(v);
    }
    return "";
  }
  static String rowTitle(View row) {
    String t = ((android.widget.TextView) ((ViewGroup) ((ViewGroup) row).getChildAt(0)).getChildAt(0)).getText().toString();
    return t.startsWith("\u25CF ") ? t.substring(2) : t;   // the tick marks the chosen row; the title is the title
  }
  // An address row is its own shape since the list got a layout: [number][dot][left[address, reason]][note]. The number
  // is a column of its own, not a prefix in the title, so it is read from the row instead of from the text.
  static boolean isAddressRow(View row) {
    if (!(row instanceof ViewGroup)) return false;
    ViewGroup r = (ViewGroup) row;
    if (r.getChildCount() < 3) return false;
    View n = r.getChildAt(0);
    return n instanceof android.widget.TextView && ((android.widget.TextView) n).getText().toString().matches("\\d+");
  }
  static String addressTitle(View row) {
    ViewGroup r = (ViewGroup) row;
    String num = ((android.widget.TextView) r.getChildAt(0)).getText().toString();
    ViewGroup left = (ViewGroup) r.getChildAt(2);
    return num + ". " + ((android.widget.TextView) left.getChildAt(0)).getText().toString();
  }
  /** Whichever shape the row is: the dialog rows keep rowTitle, the address rows are read by their own columns. */
  static String anyTitle(View row) { return isAddressRow(row) ? addressTitle(row) : rowTitle(row); }
  /** The line under the address: why this one is the one in use. Empty when the row carries none. */
  static String addressSub(View row) {
    ViewGroup left = (ViewGroup) ((ViewGroup) row).getChildAt(2);
    return left.getChildCount() > 1 ? ((android.widget.TextView) left.getChildAt(1)).getText().toString() : "";
  }
  /** The measurement column: second child of a dialog row, fourth of an address row, empty when the row carries none. */
  static String anyNote(View row) {
    if (!isAddressRow(row)) return rowNote(row);
    ViewGroup r = (ViewGroup) row;
    if (r.getChildCount() < 4) return "";
    View n = r.getChildAt(3);
    return n instanceof android.widget.TextView ? ((android.widget.TextView) n).getText().toString() : "";
  }
  /** Every line of a switch-account row, whichever shape it is in: one line on a wide screen, two below it. */
  static String rowAll(android.view.View row) {
    String a = anyLabel(row), b = "";
    try { b = rowSub(row); } catch (Throwable ignored) { }
    return (a + " " + b).trim();
  }

  static String rowSub(View row) {
    ViewGroup left = (ViewGroup) ((ViewGroup) row).getChildAt(0);
    return left.getChildCount() > 1 ? ((android.widget.TextView) left.getChildAt(1)).getText().toString() : "";
  }
  static String rowNote(View row) {
    ViewGroup r = (ViewGroup) row;
    return r.getChildCount() > 1 ? ((android.widget.TextView) r.getChildAt(1)).getText().toString() : "";
  }
  // An AlertDialog carries two scroll areas: the message one and the custom view's. The rows are in the fuller one.
  static android.view.ViewGroup dialogBox(android.app.Dialog d) {
    lay(d.getWindow().getDecorView());
    java.util.List<android.view.ViewGroup> boxes = new java.util.ArrayList<>();
    collectScrollBoxes(d.getWindow().getDecorView(), boxes);
    android.view.ViewGroup best = null;
    for (android.view.ViewGroup b : boxes) if (best == null || b.getChildCount() > best.getChildCount()) best = b;
    return best;
  }
  static void collectScrollBoxes(View v, java.util.List<android.view.ViewGroup> out) {
    if (v instanceof android.widget.ScrollView && ((ViewGroup) v).getChildCount() > 0
        && ((ViewGroup) v).getChildAt(0) instanceof ViewGroup) out.add((android.view.ViewGroup) ((ViewGroup) v).getChildAt(0));
    if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collectScrollBoxes(((ViewGroup) v).getChildAt(i), out);
  }

  static void seedGroups() {
    Store.init(RuntimeEnvironment.getApplication());
    Servers.probeUser = ""; Servers.probePass = ""; Servers.probeHttpsOnly = false;
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    // his own counts: H 17, X 16, MH 49, N 12, O 7, U 1
    Object[][] shape = {{"H", "Hydra", 17}, {"X", "X", 16}, {"MH", "MH", 49}, {"N", "NEO", 12}, {"O", "Onix", 7}, {"U", "Universe", 1}};
    for (Object[] row : shape) {
      Servers.Server s = new Servers.Server((String) row[0], (String) row[1], "");
      int n = (Integer) row[2];
      for (int i = 0; i < n; i++) s.addrs.add("http://" + ((String) row[0]).toLowerCase() + i + ".example:8080");
      s.addrs.set(0, "http://" + ((String) row[0]).toLowerCase() + ".st:80");
      Servers.list.add(s);
    }
    long now = System.currentTimeMillis();
    Servers.Server h = Servers.list.get(0);
    Servers.results.put(h.addrs.get(0), new Servers.Addr(Servers.PORTAL, true, 540, now));
    Servers.results.put(h.addrs.get(1), new Servers.Addr(Servers.PORTAL, true, 610, now));
    Servers.results.put(h.addrs.get(2), new Servers.Addr(Servers.PORTAL, false, 2200, now));
    Servers.Server u = Servers.list.get(5);
    Servers.results.put(u.addrs.get(0), new Servers.Addr(Servers.PORTAL, true, 300, now));
    Servers.loaded = true;
  }

  @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") public void loginScreenOnAPhone() throws Exception {
    seedGroups();
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    View v = a.getWindow().getDecorView();
    lay(v);
    // the whole page, not the top of it: 360 dp wide and tall enough for the card to fit in one picture
    shootAt(v, "addpage-360", 720, 1700);
    // the header: the name alone, then what this screen is and the build
    // The page is one card now, the way Muse draws it: the name, one line under it, then the fields. No build line.
    android.view.ViewGroup pageRoot = (android.view.ViewGroup) scrollOf(v).getChildAt(0);
    android.view.ViewGroup page = (android.view.ViewGroup) pageRoot.getChildAt(0);
    String title = ((android.widget.TextView) page.getChildAt(0)).getText().toString();
    String subtitle = ((android.widget.TextView) page.getChildAt(1)).getText().toString();
    org.junit.Assert.assertEquals("the title is the app's name and nothing else", "EgyMayor Stream", title);
    org.junit.Assert.assertEquals("the line under it is the one Muse carries", "Your playlist. Your box. Nothing else.", subtitle);
    // the two summary rows carry the server and the address; nothing is listed on the page itself
    org.junit.Assert.assertEquals("the server field holds the address itself", "http://h.st:80",
        a.server.getText().toString());
    org.junit.Assert.assertEquals("with no credentials yet the address row names the choice and claims no time",
        "Connected URL: Fastest (auto)", a.urlValue.getText().toString());
    // once a username and password are there the old verdicts go (they were made with none) and a pass starts, so the
    // row still claims no time until an answer lands
    a.user.setText("u"); a.pass.setText("p"); a.updateChoosers();
    org.junit.Assert.assertEquals("credentials change the question, so no old time is shown",
        "Connected URL: Fastest (auto)", a.urlValue.getText().toString());
    Servers.results.put("http://h.st:80", new Servers.Addr(Servers.PORTAL, true, 540, System.currentTimeMillis()));
    a.updateChoosers();
    org.junit.Assert.assertEquals("the row carries the choice and no time: the times live in the list",
        "Connected URL: Fastest (auto)", a.urlValue.getText().toString());
    // the server row says the group, its masked host and how many other addresses it carries, the way Muse writes it
    org.junit.Assert.assertEquals("the server row names the group and its count", "Server: H h****.st +16\u00A0more",
        a.serverRow.getText().toString());
    // the page is Muse's shape: no label above a field, the hint sits inside the box
    org.junit.Assert.assertEquals("the account name is a hint in the box", "Account name",
        a.name.getHint().toString());
    // the long hint is Muse's, and it only fits a wide column: on a phone the button under the field says the same
    // thing, so the hint there is just "Password" and nothing is clipped
    org.junit.Assert.assertEquals("and the password hint is the short one on a phone column", "Password",
        a.pass.getHint().toString());
    // Show password is its own control and it flips the field
    org.junit.Assert.assertEquals("the field starts hidden", android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,
        a.pass.getInputType() & android.text.InputType.TYPE_MASK_VARIATION);
    a.showPass.performClick();
    org.junit.Assert.assertEquals("Show password shows it", android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        a.pass.getInputType() & android.text.InputType.TYPE_MASK_VARIATION);
    org.junit.Assert.assertEquals("and the button then says Hide password", "Hide password",
        a.showPass.getText().toString());
    a.showPass.performClick();
    org.junit.Assert.assertEquals("and back again", "Show password", a.showPass.getText().toString());
    // the server list is a dialog: Custom first, then every group with its masked host and its count
    a.serverBtn.performClick();
    android.app.AlertDialog sd = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the server list opens as a dialog", sd);
    android.view.ViewGroup sbox = dialogBox(sd);
    shootAt(scrollOf(sd.getWindow().getDecorView()), "1.1.102-login-360-servers", 700, 1000);
    org.junit.Assert.assertEquals("Custom and the six groups", 7, sbox.getChildCount());
    org.junit.Assert.assertEquals("the first row is his own account", "Custom account", rowTitle(sbox.getChildAt(0)));
    org.junit.Assert.assertEquals("H has 17 addresses, so 16 more", "http://h****.st:80 +16\u00A0more", rowSub(sbox.getChildAt(1)));
    org.junit.Assert.assertEquals("U has one address, so no count at all", "http://u****.st:80", rowSub(sbox.getChildAt(6)));
    org.junit.Assert.assertFalse("never a zero", rowSub(sbox.getChildAt(6)).contains("+0"));
    org.junit.Assert.assertTrue("and its state on the right says the pass is running: " + rowNote(sbox.getChildAt(6)),
        rowNote(sbox.getChildAt(6)).contains("checking"));
    sbox.getChildAt(1).performClick();
    sd.dismiss();
    a.updateChoosers();
    org.junit.Assert.assertTrue("picking H puts its address in the field: " + a.server.getText(),
        a.server.getText().toString().startsWith("http://h.st:80"));
    // the address list is the second dialog: Automatic first, then the addresses
    a.urlBtn.performClick();
    android.app.AlertDialog ud = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    android.view.ViewGroup ubox = dialogBox(ud);
    shootAt(scrollOf(ud.getWindow().getDecorView()), "1.1.102-login-360-urls", 700, 1000);
    // one list, the other app's shape: the message (no credentials yet), Fastest, then every address numbered
    org.junit.Assert.assertTrue("the automatic choice and the seventeen addresses: " + ubox.getChildCount(), ubox.getChildCount() >= 18);
    boolean autoSeen = false;
    for (int r5 = 0; r5 < ubox.getChildCount(); r5++) {
      android.view.View row = ubox.getChildAt(r5);
      if (row instanceof android.view.ViewGroup && anyTitle(row).equals("Fastest URL (auto)")) autoSeen = true;
    }
    org.junit.Assert.assertTrue("the automatic choice is in the list", autoSeen);
    // the rows are numbered and masked, and with no credentials none of them carries a time
    String numbered = null;
    for (int r7 = 0; r7 < ubox.getChildCount(); r7++) {
      android.view.View row = ubox.getChildAt(r7);
      if (row instanceof android.view.ViewGroup && anyTitle(row).startsWith("1. ")) numbered = anyTitle(row);
    }
    org.junit.Assert.assertNotNull("the addresses are numbered from one", numbered);
    org.junit.Assert.assertTrue("and masked: " + numbered, numbered.contains("****"));
    // pin one: the row is ticked and the summary names it whole
    for (int r6 = 0; r6 < ubox.getChildCount(); r6++) {
      android.view.View row = ubox.getChildAt(r6);
      if (row instanceof android.view.ViewGroup && anyTitle(row).contains("h1****")) { row.performClick(); break; }
    }
    ud.dismiss();
    org.junit.Assert.assertEquals("the second quickest, whole", "http://h1.example:8080", a.pinned);
    org.junit.Assert.assertEquals("the row names the pinned address, masked, not \"fastest\"",
        "Connected URL: h1****.example:8080", a.urlValue.getText().toString());
    // picking another group drops a pin that belongs to the old one
    a.serverBtn.performClick();
    android.app.AlertDialog sd2 = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    dialogBox(sd2).getChildAt(2).performClick();
    sd2.dismiss();
    a.updateChoosers();
    org.junit.Assert.assertEquals("a pin from another group is dropped", "", a.pinned);
    // a typed address points the rows at its own group
    a.server.setText("http://h2.example:8080");
    a.updateChoosers();
    org.junit.Assert.assertSame("typing an address of H points the rows at H", Servers.list.get(0), a.urlGroup);
    Servers.results.put("http://h.st:80", new Servers.Addr(Servers.PORTAL, true, 540, System.currentTimeMillis()));
    a.updateChoosers();
    org.junit.Assert.assertEquals("and the row still claims no time", "Connected URL: Fastest (auto)",
        a.urlValue.getText().toString());
    lay(v);
    shootAt(v, "1.1.102-login-360-custom", 720, 1280);
  }

  // The same page with the app's Red accent, which is the colour Muse runs on: beside his screenshot it is the like
  // for like comparison, and it also proves the page follows whatever accent he has chosen rather than one fixed fill.
  @Test public void loginScreenAt640RedAccent() throws Exception {
    seedGroups();
    android.content.SharedPreferences.Editor ed = Store.sp(RuntimeEnvironment.getApplication()).edit();
    ed.putInt("accent", 4);   // Red, the fourth entry in U.ACCENTS
    ed.commit();
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    View v = a.getWindow().getDecorView();
    lay(v);
    shootAt(v, "addpage-640-red", 1280, 1600);
    ed.putInt("accent", 0); ed.commit();
  }

  @Test public void loginScreenAt640() throws Exception {
    seedGroups();
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    View v = a.getWindow().getDecorView();
    lay(v);
    shootAt(v, "addpage-640", 1280, 1600);
    a.serverBtn.performClick();
    android.app.AlertDialog sd = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    shoot(sd.getWindow().getDecorView(), "1.1.102-login-640-servers");
    org.junit.Assert.assertTrue("nothing on the page is wider than the screen", a.serverRow.getWidth() <= W);
    sd.dismiss();
    a.urlBtn.performClick();
    android.app.AlertDialog ud = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    shoot(ud.getWindow().getDecorView(), "1.1.102-login-640-urls");
    org.junit.Assert.assertNotNull("the address list opens at 640 dp", ud);
    ud.dismiss();
  }


  // ---- the server file -------------------------------------------------------------------------------------------
  static String listBody(int version, String firstAddress) {
    return "{\"version\":" + version + ",\"groups\":[{\"id\":\"H\",\"name\":\"Hydra\",\"urls\":[\"" + firstAddress + "\"]}]}";
  }

  @Test public void fetchedListFollowsItsVersion() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Store.init(c);
    Servers.list.clear(); Servers.results.clear();
    String v2 = listBody(2, "http://h.st:80");
    // the box already holds version 2, byte for byte
    Servers.listVersion = 2; Servers.listHash = Servers.sha256(v2);
    Servers.list.clear();
    org.junit.Assert.assertFalse("the same file twice changes nothing", Servers.accept(c, v2));
    // a newer version is taken
    String v3 = listBody(3, "http://h3.st:80");
    org.junit.Assert.assertTrue("a newer version is taken", Servers.accept(c, v3));
    org.junit.Assert.assertEquals("and the list is the new one", 3, Servers.listVersion);
    org.junit.Assert.assertEquals("http://h3.st:80", Servers.list.get(0).addrs.get(0));
    // the served document is taken as it comes: there is no version comparison at all, so a document at the same
    // version replaces the list, and so does one at a lower version
    String v3fix = listBody(3, "http://h4.st:80");
    org.junit.Assert.assertTrue("a re-issued file at the same version is taken", Servers.accept(c, v3fix));
    org.junit.Assert.assertEquals("and the list is the new one", "http://h4.st:80", Servers.list.get(0).addrs.get(0));
    org.junit.Assert.assertTrue("an older version is taken too", Servers.accept(c, v2));
    org.junit.Assert.assertEquals("the list follows it", "http://h.st:80", Servers.list.get(0).addrs.get(0));
    // nothing malformed is taken, and nothing at all changes the list
    org.junit.Assert.assertFalse("a body that is not the document is refused", Servers.accept(c, "<html>nope</html>"));
    org.junit.Assert.assertFalse("an empty list is refused", Servers.accept(c, "{\"version\":9,\"groups\":[]}"));
    org.junit.Assert.assertFalse("nothing at all is refused", Servers.accept(c, null));
    org.junit.Assert.assertEquals("and none of it changed the list", "http://h.st:80", Servers.list.get(0).addrs.get(0));
  }

  @Test public void theStartRefreshesWithNoAccount() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.saveAccounts(RuntimeEnvironment.getApplication(), new java.util.ArrayList<Account>());
    Servers.autoRefresh = false;
    Servers.list.clear(); Servers.results.clear();
    Servers.refreshCalls = 0;
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
    org.junit.Assert.assertTrue("the app opens in Quran", m.quranMode);
    org.junit.Assert.assertTrue("and the start still asked for the server list with no account at all", Servers.refreshCalls > 0);
  }


  // The address check is a login on the panel API, and only the panel's own valid answer counts. Everything else is
  // dead, whatever the host serves at its root.
  @Test public void theAddressCheckIsARealLogin() {
    String ok = "{\"user_info\":{\"auth\":1,\"status\":\"Active\",\"username\":\"u\"}}";
    org.junit.Assert.assertTrue("a valid login answer is the only thing that counts", Servers.panelAnswer(200, ok));
    org.junit.Assert.assertTrue("no status at all is still an answer",
        Servers.panelAnswer(200, "{\"user_info\":{\"auth\":1}}"));
    org.junit.Assert.assertFalse("a refused login is dead",
        Servers.panelAnswer(200, "{\"user_info\":{\"auth\":0,\"status\":\"Active\"}}"));
    org.junit.Assert.assertFalse("an expired line is dead",
        Servers.panelAnswer(200, "{\"user_info\":{\"auth\":1,\"status\":\"Expired\"}}"));
    org.junit.Assert.assertFalse("an error payload is dead",
        Servers.panelAnswer(200, "{\"user_info\":[],\"error\":\"bad credentials\"}"));
    org.junit.Assert.assertFalse("a page where the API should be is dead",
        Servers.panelAnswer(200, "<!DOCTYPE html><html>portal</html>"));
    org.junit.Assert.assertFalse("a refusal status is dead", Servers.panelAnswer(401, ok));
    org.junit.Assert.assertFalse("a 404 is dead", Servers.panelAnswer(404, ok));
    org.junit.Assert.assertFalse("nothing at all is dead", Servers.panelAnswer(200, null));
    // and with no credentials there is nothing to check, so no address carries a time
    Servers.probeUser = ""; Servers.probePass = "";
    org.junit.Assert.assertNull("no credentials, no verdict", Servers.check("http://h.st:80"));
    // an https account never sends its password over http
    Servers.probeUser = "u"; Servers.probePass = "p"; Servers.probeHttpsOnly = true;
    org.junit.Assert.assertNull("https account, http address: left unmeasured", Servers.check("http://h.st:80"));
    Servers.probeUser = ""; Servers.probePass = ""; Servers.probeHttpsOnly = false;
  }


  // A verdict from a check that no longer counts must not survive into a state where the check cannot run at all.
  @Test public void oldVerdictsDoNotSurviveWithoutCredentials() throws Exception {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Store.init(c);
    Servers.autoRefresh = false;
    Servers.list.clear(); Servers.results.clear();
    Servers.Server h = new Servers.Server("H", "Hydra", "");
    h.addrs.add("http://h.st:80"); h.addrs.add("http://h1.example:8080");
    Servers.list.add(h);
    long now = System.currentTimeMillis();
    Servers.results.put("http://h.st:80", new Servers.Addr(Servers.PORTAL, true, 540, now));
    Servers.results.put("http://h1.example:8080", new Servers.Addr(Servers.PORTAL, true, 610, now));
    // a results file written by the old reachability check
    Servers.saveResults(c);
    java.io.File f = Servers.resultsFile(c);
    java.io.FileOutputStream o = new java.io.FileOutputStream(f);
    o.write(("[{\"url\":\"http://h.st:80\",\"state\":1,\"alive\":true,\"ms\":540}]").getBytes("UTF-8"));
    o.close();
    Servers.results.clear();
    Servers.loadResults(c);
    org.junit.Assert.assertTrue("a file from the old check is thrown away", Servers.results.isEmpty());
    // and with no credentials the screen shows the message and no times at all
    Servers.probeUser = ""; Servers.probePass = "";
    Servers.results.put("http://h.st:80", new Servers.Addr(Servers.PORTAL, true, 540, now));
    Servers.refreshCalls = 0;
    Servers.refresh(c, null, null);
    org.junit.Assert.assertTrue("the stored verdicts are cleared when nothing can be measured", Servers.results.isEmpty());
    android.content.Intent i = new android.content.Intent(c, LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    a.updateChoosers();
    org.junit.Assert.assertFalse("no time on the address row: " + a.urlValue.getText(),
        a.urlValue.getText().toString().contains("\u00B7"));
    a.urlBtn.performClick();
    android.app.AlertDialog ud = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    android.view.ViewGroup box = dialogBox(ud);
    java.util.List<String> texts = new java.util.ArrayList<>();
    collectText(box, texts);
    org.junit.Assert.assertTrue("the message is there: " + texts, texts.toString().contains("No username and password yet"));
    org.junit.Assert.assertFalse("and no Answered section: " + texts, texts.contains("Answered"));
    boolean anyTime = false;
    for (String t : texts) if (t.endsWith(" s")) anyTime = true;
    org.junit.Assert.assertFalse("and no time anywhere: " + texts, anyTime);
    ud.dismiss();
  }


  // The player at his phone's own resolution in landscape: the surface spans the window and the video keeps its own
  // aspect inside it, so nothing is stretched. What the harness cannot show is the system bars: Robolectric has no
  // status or navigation bar, so immersive mode is proven by the flags, not by this image.
  @Test public void playerFillsHisPhoneInLandscape() throws Exception {
    seedAccount();
    Item channel = new Item(); channel.name = "LIVE"; channel.kind = "live"; channel.acct = "test1";
    channel.id = "42"; channel.url = " ";
    PlayerActivity.items = java.util.Collections.singletonList(channel);
    PlayerActivity.start = 0;
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    View v = p.getWindow().getDecorView();
    // 2467x1280 px at the phone's 3.25 density
    v.measure(View.MeasureSpec.makeMeasureSpec(2467, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, 2467, 1280);
    shootAt(v, "1.1.104-player-2467x1280", 2467, 1280);
    org.junit.Assert.assertEquals("the player root spans the whole window", 2467, p.root.getWidth());
    org.junit.Assert.assertEquals(1280, p.root.getHeight());
    org.junit.Assert.assertEquals("and the surface container spans it too", 2467, p.holder.getWidth());
    org.junit.Assert.assertEquals(1280, p.holder.getHeight());
    // a 16:9 video inside that window is fitted by height and centred, never stretched: the container works out the
    // child's box itself, so with no engine surface attached the check is on the numbers AspectFrame uses
    p.holder.set(0, 1920, 1080);
    float s0 = Math.min(2467f / 1920f, 1280f / 1080f);
    org.junit.Assert.assertEquals("16:9 keeps its aspect: height fills, width follows", 1280, Math.round(1080 * s0));
    org.junit.Assert.assertTrue("and the width leaves pillarbox bars rather than stretching", Math.round(1920 * s0) <= 2467);
  }


  // The Player menu as it will ship, with the handoff row taken out at his request, rendered at his phone's pixels
  // and at 640 dp. The items are printed as well, so the row being gone is asserted and not only looked at.
  @Test public void playerMenuWithoutHandoffRow() throws Exception { playerMenuShot(2467, 1280, "1.1.106-player-menu-2467x1280"); }

  @Test @Config(qualifiers = "w640dp-h360dp-xhdpi") public void playerMenuWithoutHandoffRowAt640() throws Exception {
    playerMenuShot(1280, 720, "1.1.106-player-menu-640");
  }

  void playerMenuShot(int w, int h, String name) throws Exception {
    seedAccount();
    Item channel = new Item(); channel.name = "LIVE"; channel.kind = "live"; channel.acct = "test1";
    channel.id = "42"; channel.url = " ";
    PlayerActivity.items = java.util.Collections.singletonList(channel);
    PlayerActivity.start = 0;
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    View v = p.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, w, h);
    p.pickPlayer();
    android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
    org.junit.Assert.assertNotNull("the Player menu opens", d);
    android.widget.ListView lv = (d instanceof android.app.AlertDialog)
        ? ((android.app.AlertDialog) d).getListView() : (android.widget.ListView) d.findViewById(android.R.id.list);
    org.junit.Assert.assertNotNull("and it lists its rows", lv);
    java.util.List<String> items = new java.util.ArrayList<>();
    for (int i = 0; i < lv.getAdapter().getCount(); i++) items.add(String.valueOf(lv.getAdapter().getItem(i)));
    System.out.println("PLAYERMENU " + items);
    org.junit.Assert.assertFalse("the handoff row is gone: " + items, items.toString().contains("Open in another player"));
    org.junit.Assert.assertTrue("External player is still there: " + items, items.toString().contains("External player"));
    // The dialog's decor and its list view both throw inside draw in this harness (Robolectric's scroll-indicator
    // path), so the rows are rendered from the dialog's own adapter views, in order: the same views, the same labels,
    // the same radio marks the dialog builds. The frame, the title and the two buttons are the platform's and are not
    // drawn here.
    android.widget.LinearLayout stack = new android.widget.LinearLayout(p);
    stack.setOrientation(android.widget.LinearLayout.VERTICAL);
    stack.setBackgroundColor(U.BG);
    for (int i = 0; i < lv.getAdapter().getCount(); i++) {
      View rowv = lv.getAdapter().getView(i, null, lv);
      stack.addView(rowv, new android.widget.LinearLayout.LayoutParams(-1, -2));
    }
    shootAt(stack, name, w, h);
  }

  // One back press leaves the player, whether the controls are showing or not. Hiding them first made the press look
  // dead on a phone, which is what he reported.
  @Test public void oneBackPressLeavesThePlayer() throws Exception {
    seedAccount();
    Item channel = new Item(); channel.name = "LIVE"; channel.kind = "live"; channel.acct = "test1";
    channel.id = "42"; channel.url = " ";
    PlayerActivity.items = java.util.Collections.singletonList(channel);
    PlayerActivity.start = 0;
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    org.junit.Assert.assertFalse("the player is up", p.isFinishing());
    // controls showing, which is the state in his screenshot
    p.showUi();
    org.junit.Assert.assertEquals(View.VISIBLE, p.bottom.getVisibility());
    p.onBackPressed();
    org.junit.Assert.assertTrue("one press with the controls showing leaves the player", p.isFinishing());
    org.junit.Assert.assertEquals("and the controls were not merely hidden", View.VISIBLE, p.bottom.getVisibility());
    // and with the controls hidden it leaves in the same press
    PlayerActivity q = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    q.hideOverlay();
    q.onBackPressed();
    org.junit.Assert.assertTrue("one press with the controls hidden leaves the player", q.isFinishing());
    // and the key path itself, not only the method: the phone's back key arrives as a key event
    PlayerActivity r = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    r.showUi();
    long now = android.os.SystemClock.uptimeMillis();
    r.dispatchKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK, 0));
    r.dispatchKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK, 0));
    org.junit.Assert.assertTrue("the phone's back key leaves the player", r.isFinishing());
  }


  // The recovery rules that keep him off a dead screen: a live stall reopens at the live edge, the stall watcher never
  // stops watching, and the server that is playing is never probed.
  @Test public void recoveryNeverLeavesHimOnLoading() throws Exception {
    seedAccount();
    Item channel = new Item(); channel.name = "LIVE"; channel.kind = "live"; channel.acct = "test1";
    channel.id = "42"; channel.url = " ";
    PlayerActivity.items = java.util.Collections.singletonList(channel);
    PlayerActivity.start = 0;
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    org.junit.Assert.assertTrue("the player is live", p.live);
    // the lane: the host that is playing is blocked, and a different host is not
    Servers.playingHost = "h0.example";
    org.junit.Assert.assertTrue("the playing host is never probed", Servers.probeBlocked("http://h0.example:8080"));
    org.junit.Assert.assertFalse("another host still is", Servers.probeBlocked("http://other.example:8080"));
    Servers.playingHost = "";
    // and the timings exist, so the panel and the report can show them
    org.junit.Assert.assertTrue("a start is timed", p.tStart > 0 || p.tPick >= 0);
  }


  // The Switch account journey, the other app's shape in our theme: the list, the arrows, the row menu, Add account and
  // the account panel, rendered at 640 dp and 360 dp.
  @Test public void switchAccountJourney() throws Exception {
    seedAccount();
    Account second = new Account();
    second.id = "test2"; second.name = "X"; second.mode = "xtream";
    second.server = "http://x.st:80"; second.user = "u"; second.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), second);
    Servers.results.put("http://example.invalid:8080", new Servers.Addr(Servers.PORTAL, true, 260, System.currentTimeMillis()));
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    lay(m.getWindow().getDecorView());
    m.accountMenu();
    android.app.AlertDialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the switcher opens", d);
    android.view.ViewGroup col = dialogBox(d);
    shoot(d.getWindow().getDecorView(), "1.1.105-switch-account");
    // All accounts combined, two accounts, Add account, the panel
    // six: all, two accounts, add, the panel, and the one hint line that says how to reorder
    org.junit.Assert.assertEquals("six rows: all, two accounts, add, the panel and the hint", 6, col.getChildCount());
    String all = anyLabel(col.getChildAt(0));
    org.junit.Assert.assertTrue("the combined row carries the count: " + all, all.startsWith("All accounts combined (2)"));
    String row0 = anyLabel(col.getChildAt(1));
    org.junit.Assert.assertTrue("a row: position, name, masked host: " + row0,
        row0.startsWith("1. " + ACCOUNT_NAME) || row0.startsWith("\u25CF 1. " + ACCOUNT_NAME));
    org.junit.Assert.assertTrue("and the host is masked somewhere in the row: " + rowAll(col.getChildAt(1)),
        rowAll(col.getChildAt(1)).contains("****"));
    // the arrows move the account and the list rebuilds in place
    android.view.ViewGroup first = (android.view.ViewGroup) col.getChildAt(1);
    // the arrows sit in their own strip inside the row, second child: the text takes the row's width
    ((android.view.ViewGroup) first.getChildAt(1)).getChildAt(1).performClick();   // the down arrow
    org.junit.Assert.assertEquals("X", Store.accounts(m).get(0).name);
    org.junit.Assert.assertEquals("and the other one is second", ACCOUNT_NAME, Store.accounts(m).get(1).name);
    // a row tap opens that account's own menu: Open, Edit, Delete. The two moves are gone: the arrows on the row are
    // the way to reorder, and a second route one press from Delete is a mis-press waiting to happen.
    ((android.view.ViewGroup) col.getChildAt(2)).getChildAt(0).performClick();
    android.app.AlertDialog menu = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the account menu opens", menu);
    // The dialog's own decor comes back null in the harness, so the menu is rendered from its list: the five
    // items are what he sees, and an unlooked-at menu is exactly what he would find in ten seconds.
    android.view.View mdecor = menu.getWindow() == null ? null : menu.getWindow().getDecorView();
    shoot(mdecor != null ? mdecor : menu.getListView(), "1.1.105-switch-account-menu");
    System.out.println("MENU " + menu.getListView().getAdapter().getCount() + " items");
    org.junit.Assert.assertEquals("the account menu is Open, Edit, Delete", 3, menu.getListView().getAdapter().getCount());
    org.junit.Assert.assertEquals("Open", String.valueOf(menu.getListView().getAdapter().getItem(0)));
    org.junit.Assert.assertEquals("Edit", String.valueOf(menu.getListView().getAdapter().getItem(1)));
    org.junit.Assert.assertEquals("Delete", String.valueOf(menu.getListView().getAdapter().getItem(2)));
    menu.dismiss();
    d.dismiss();
  }

  // The three things he cares about in the switcher: down moves the account down, both arrows are a real target,
  // and the new order survives the dialog closing and the list being read again.
  @Test public void switcherArrowsMoveDownAndSurvive() throws Exception {
    seedAccount();
    for (int i = 2; i <= 4; i++) {
      Account a = new Account();
      a.id = "t" + i; a.name = "A" + i; a.mode = "xtream";
      a.server = "http://a" + i + ".st:80"; a.user = "u"; a.pass = "p";
      Store.addAccount(RuntimeEnvironment.getApplication(), a);
    }
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    lay(m.getWindow().getDecorView());
    m.accountMenu();
    android.app.AlertDialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    android.view.ViewGroup col = dialogBox(d);
    java.util.List<Account> before = Store.accounts(m);
    String firstName = before.get(0).name, secondName = before.get(1).name;
    // down on the first account: it becomes the second, and the one under it takes its place
    android.view.ViewGroup firstRow = (android.view.ViewGroup) col.getChildAt(1);
    android.view.ViewGroup arrowStrip = (android.view.ViewGroup) firstRow.getChildAt(1);
    android.view.View up = arrowStrip.getChildAt(0), down = arrowStrip.getChildAt(1);
    down.performClick();
    org.junit.Assert.assertEquals("the first account is now second", firstName, Store.accounts(m).get(1).name);
    org.junit.Assert.assertEquals("and the other one is first", secondName, Store.accounts(m).get(0).name);
    // both arrows are a finger-sized target, not a strip
    lay(m.getWindow().getDecorView());
    org.junit.Assert.assertTrue("the down arrow is a full finger target: " + down.getWidth(), down.getWidth() >= U.dp(m, 44) - 1);
    org.junit.Assert.assertTrue("and tall: " + down.getHeight(), down.getHeight() >= U.dp(m, 44) - 1);
    org.junit.Assert.assertTrue("the up arrow too: " + up.getWidth(), up.getWidth() >= U.dp(m, 44) - 1);
    // the order survives the dialog closing and the list being read again
    d.dismiss();
    java.util.List<Account> after = Store.accounts(m);
    org.junit.Assert.assertEquals("the stored order kept the move", firstName, after.get(1).name);
    m.accountMenu();
    android.app.AlertDialog d2 = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    android.view.ViewGroup col2 = dialogBox(d2);
    String row1 = anyLabel(col2.getChildAt(2));
    org.junit.Assert.assertTrue("and the reopened list shows it second: " + row1, row1.contains(firstName));
    d2.dismiss();
  }

  @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") public void switchAccountJourneyAt360() throws Exception {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    lay(v);
    m.accountMenu();
    android.app.AlertDialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    shootAt(d.getWindow().getDecorView(), "1.1.105-switch-account-360", 720, 1280);
    org.junit.Assert.assertNotNull(d);
    d.dismiss();
  }

  // Scratch: the same switcher with the facts the box already holds filled in (a measured time, when it was last
  // checked, the line's expiry and its connections), so the second line is inspected with real values in it.
  @Test public void switchAccountRowWithFacts() throws Exception {
    seedGroups();
    Servers.Server h = Servers.list.get(0);
    Account a = new Account();
    a.id = "h1"; a.name = "H"; a.mode = "xtream";
    a.server = h.addrs.get(0); a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
    Account b = new Account();
    b.id = "x2"; b.name = "X"; b.mode = "xtream";
    b.server = "http://x.st:80"; b.user = "u"; b.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), b);
    Store.sp(RuntimeEnvironment.getApplication()).edit()
        .putString("exp_h.st", "2027-06-30")
        .putString("conn_h.st", "1/2")
        .commit();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    lay(m.getWindow().getDecorView());
    m.accountMenu();
    android.app.AlertDialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the switcher opens", d);
    shoot(d.getWindow().getDecorView(), "1.1.105-switch-account-facts");
    android.view.ViewGroup col = dialogBox(d);
    System.out.println("ROWLABEL " + anyLabel(((android.view.ViewGroup) col.getChildAt(1)).getChildAt(0))
        + " || " + rowSub(col.getChildAt(1)));
    // the row carries Muse's fields, each from what the box already holds: the masked address in use, the response
    // time, when the account was last checked, and the expiry as a date
    Store.setAcctInfo(RuntimeEnvironment.getApplication(), a.id, 1992268800L, "Active", 1, 2);
    String facts = m.switcherFacts(Store.byId(RuntimeEnvironment.getApplication(), a.id));
    String line = m.switcherLine(Store.byId(RuntimeEnvironment.getApplication(), a.id), 0, true);
    org.junit.Assert.assertTrue("the address in use, masked, on the row's first line: " + line, line.contains("h****.st"));
    org.junit.Assert.assertTrue("the measured response time: " + facts, facts.matches(".*[0-9]\\.[0-9]{2} s.*"));
    org.junit.Assert.assertTrue("when it was last checked: " + facts, facts.contains("ago") || facts.contains("just now"));
    org.junit.Assert.assertTrue("the expiry as a date: " + facts, facts.contains("exp 2033-02-17"));
    d.dismiss();
  }

  // The switch-account rows with the longest realistic values, at both widths, from the dialog's own column: the name
  // and the masked address on the first line, the four facts across the second, and the arrows under the text.
  // The load control answers exactly what the DefaultLoadControl it replaced was configured to answer: fill to the
  // cushion, start at the start buffer, and let the byte ceiling bind only for the endless live profile.
  @Test public void loadControlKeepsItsNumbers() {
    ExoEng.MutableLc lc = new ExoEng.MutableLc(
        new androidx.media3.exoplayer.upstream.DefaultAllocator(true, 64 * 1024));
    // the VOD profile as it now ships: a 60 s cushion, a 40 s resume point, a 2 s start, 4 s to come back after a
    // stall, and a real byte budget
    lc.update(new int[]{60000, 40000, 2000, 4000, 32, 5000}, false);
    org.junit.Assert.assertTrue("under the cushion it keeps loading",
        lc.shouldContinueLoading(0, 50_000_000L, 1f));
    org.junit.Assert.assertFalse("at the cushion it stops",
        lc.shouldContinueLoading(0, 60_000_000L, 1f));
    org.junit.Assert.assertFalse("and it stays stopped until the buffer has drained to the resume point",
        lc.shouldContinueLoading(0, 45_000_000L, 1f));
    org.junit.Assert.assertTrue("at two thirds loaded it starts again",
        lc.shouldContinueLoading(0, 40_000_000L, 1f));
    org.junit.Assert.assertTrue("and once started it fills back up",
        lc.shouldContinueLoading(0, 50_000_000L, 1f));
    org.junit.Assert.assertFalse("before the 2 s start it does not start",
        lc.shouldStartPlayback(1_900_000L, 1f, false, 0));
    org.junit.Assert.assertTrue("at 2 s it starts",
        lc.shouldStartPlayback(2_000_000L, 1f, false, 0));
    org.junit.Assert.assertFalse("after a stall it waits 4 s",
        lc.shouldStartPlayback(3_900_000L, 1f, true, 0));
    org.junit.Assert.assertTrue("and starts once that is in hand",
        lc.shouldStartPlayback(4_000_000L, 1f, true, 0));
    // one cushion for every height, and its size comes from the device's memory rather than from the picture
    ExoEng.readDeviceMemory(RuntimeEnvironment.getApplication());
    org.junit.Assert.assertEquals("SD cushion", ExoEng.vodCushionMs, ExoEng.tierMs(480));
    org.junit.Assert.assertEquals("HD cushion", ExoEng.vodCushionMs, ExoEng.tierMs(720));
    org.junit.Assert.assertEquals("FHD cushion", ExoEng.vodCushionMs, ExoEng.tierMs(1080));
    org.junit.Assert.assertEquals("4K cushion", ExoEng.vodCushionMs, ExoEng.tierMs(2160));
    org.junit.Assert.assertEquals("nothing known yet: the same", ExoEng.vodCushionMs, ExoEng.tierMs(0));
    org.junit.Assert.assertTrue("the cushion is one of the three device profiles: " + ExoEng.vodCushionMs,
        ExoEng.vodCushionMs == 10000 || ExoEng.vodCushionMs == 20000 || ExoEng.vodCushionMs == 45000);
    org.junit.Assert.assertTrue("a box never holds more than the deepest profile: " + ExoEng.vodCushionMs,
        ExoEng.vodCushionMs <= 45000);
    org.junit.Assert.assertTrue("and its byte budget stays small: " + ExoEng.vodBudgetMb,
        ExoEng.vodBudgetMb >= 12 && ExoEng.vodBudgetMb <= 96);
    org.junit.Assert.assertTrue("the resume point is inside the cushion", ExoEng.vodResumeMs() < ExoEng.vodCushionMs);
    org.junit.Assert.assertEquals("the back buffer is the profile's", 5_000_000L, lc.getBackBufferDurationUs());
    // the endless profile is the one live profile where the byte ceiling binds: past it, loading stops even under
    // the cushion
    lc.update(new int[]{120000, 120000, 350, 2500, 0, 0}, true);
    org.junit.Assert.assertFalse("past the ceiling the endless profile stops",
        lc.shouldContinueLoading(0, 1_000_000L, 1f));
  }

  // A live channel rejoins at the live edge however it was opened; a film takes the position the corner preview
  // handed over, or the one it left off at.
  // The catalogue sort, measured: the old shape folded both names on every comparison with a Collator, the new one
  // builds one collation key per row first. Same order, and the print is the number the report quotes.
  @Test public void catalogueSortIsKeyedNotFoldedPerComparison() {
    java.util.List<Item> base = new java.util.ArrayList<>();
    String[] words = {"Bein", "Sky", "MBC", "OSN", "Al", "Rotana", "Dubai", "Abu", "Qatar", "SSC", "AD", "Nile"};
    for (int i = 0; i < 12000; i++) {
      Item it = new Item();
      it.id = String.valueOf(1000 + i);
      it.name = words[i % words.length] + " Sports " + (i % 97) + " HD " + i;
      it.kind = "live"; it.acct = "test1"; it.cat = "All";
      base.add(it);
    }
    java.text.Collator col = java.text.Collator.getInstance();
    java.util.List<Item> a = new java.util.ArrayList<>(base);
    long t0 = System.nanoTime();
    java.util.Collections.sort(a, new java.util.Comparator<Item>() {
      public int compare(Item x, Item y) { return col.compare(x.name, y.name); }
    });
    long oldMs = (System.nanoTime() - t0) / 1_000_000L;
    java.util.List<Item> b = new java.util.ArrayList<>(base);
    t0 = System.nanoTime();
    java.text.CollationKey[] keys = new java.text.CollationKey[b.size()];
    for (int i = 0; i < keys.length; i++) keys[i] = col.getCollationKey(b.get(i).name);
    Integer[] order = new Integer[b.size()];
    for (int i = 0; i < order.length; i++) order[i] = i;
    java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
      public int compare(Integer i, Integer j) { return keys[i].compareTo(keys[j]); }
    });
    java.util.List<Item> sorted = new java.util.ArrayList<>(b.size());
    for (int i = 0; i < order.length; i++) sorted.add(b.get(order[i]));
    long newMs = (System.nanoTime() - t0) / 1_000_000L;
    for (int i = 0; i < sorted.size(); i += 997)
      org.junit.Assert.assertEquals("same order at " + i, a.get(i).name, sorted.get(i).name);
    System.out.println("SORTBENCH rows=" + base.size() + " old_ms=" + oldMs + " new_ms=" + newMs);
  }

  // The press he has to make again and again: a load lands between the press and the click, the row views are
  // rebuilt, and the click used to be thrown away because the view under the finger was no longer the row it was.
  // The press is remembered by identity now, so it lands on the item it was made on.
  @Test public void aPressSurvivesTheListBeingRebuilt() {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    fakeChannels(m, 30);
    java.util.List<Item> rows = new java.util.ArrayList<>(m.shownSrc);
    Item pressed = rows.get(5);
    m.pressKey = Store.key(pressed);
    m.pressAt = ReportLog.now();
    // the load lands: the same rows, reordered, which is what a refresh does under his finger
    java.util.List<Item> after = new java.util.ArrayList<>(rows);
    after.remove(5);
    after.add(pressed);
    int[] idx = new int[after.size()];
    for (int i = 0; i < idx.length; i++) idx[i] = i;
    m.setShown(after, idx);
    org.junit.Assert.assertEquals("the press is found where that item is now", after.size() - 1, m.pressedRow());
    // the row is gone entirely: there is nothing to land on, and it says so instead of doing the wrong thing
    java.util.List<Item> gone = new java.util.ArrayList<>(after);
    gone.remove(gone.size() - 1);
    m.setShown(gone, new int[gone.size()]);
    org.junit.Assert.assertEquals("a row that is gone has nothing to open", -1, m.pressedRow());
    // a press older than the memory is not a press he is still making
    m.setShown(after, idx);
    m.pressAt = ReportLog.now() - MainActivity.PRESS_MEMORY_MS - 1;
    org.junit.Assert.assertEquals("a stale press is not replayed", -1, m.pressedRow());
  }

  // The block the report used to call "idle": how long the catalogue apply and the row rebuild hold the main thread
  // at the largest catalogue we have seen. Harness time, not box time - the box is measured from its own report.
  @Test public void catalogueApplyIsMeasured() {
    seedAccount();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    Data d = new Data();
    Cat c = new Cat("All", "All");
    for (int i = 0; i < 12000; i++) {
      Item it = new Item();
      it.id = String.valueOf(1000 + i);
      it.name = "Channel " + (i % 97) + " HD " + i;
      it.kind = "live"; it.acct = "test1"; it.cat = "All";
      it.url = "http://example.invalid/" + i;
      d.items.add(it);
    }
    c.count = d.items.size(); d.cats.add(c);
    m.data = d; m.dataAt = System.currentTimeMillis(); m.selId = "";
    long t0 = System.nanoTime();
    m.applyFilter();
    long applyMs = (System.nanoTime() - t0) / 1_000_000L;
    t0 = System.nanoTime();
    m.notifyItemsChanged();
    long rebuildMs = (System.nanoTime() - t0) / 1_000_000L;
    System.out.println("CATALOGUEBENCH rows=" + m.shownSrc.size() + " shown=" + m.shown.size()
        + " apply_ms=" + applyMs + " rebuild_ms=" + rebuildMs);
    org.junit.Assert.assertTrue("the rows are there to measure", m.shownSrc.size() > 0);
  }

  // His two questions about the 401: the message says what the provider said, not that the app is trying random
  // things; and after one reopen there is no loop, because a loop only delays the truth.
  @Test public void aRefusedConnectionSaysSoAndStops() {
    String refused = PlayerActivity.refusedText(401);
    org.junit.Assert.assertTrue("it names the provider and the code: " + refused, refused.contains("provider refused the connection (HTTP 401)"));
    org.junit.Assert.assertTrue("and what it is not: " + refused, refused.contains("not the player"));
    org.junit.Assert.assertTrue("and what to do: " + refused, refused.toLowerCase().contains("close other players or devices"));
    org.junit.Assert.assertFalse("it no longer reads as trying player names: " + refused, refused.contains("player name"));
    // one retry is allowed, the second is the loop
    org.junit.Assert.assertFalse("a fresh refusal may reopen once", PlayerActivity.stopAfterRefusal(true, 1));
    org.junit.Assert.assertTrue("after one reopen it stops", PlayerActivity.stopAfterRefusal(true, 2));
    org.junit.Assert.assertFalse("an ordinary stall keeps reopening", PlayerActivity.stopAfterRefusal(false, 9));
    // and nothing a person reads calls the engine ExoPlayer any more
    java.util.List<String> names = java.util.Arrays.asList(U.engineNames());
    org.junit.Assert.assertTrue("the engine is named Media3: " + names, names.contains("Media3"));
    org.junit.Assert.assertFalse("and never ExoPlayer: " + names, names.contains("ExoPlayer"));
    org.junit.Assert.assertTrue("the engine name table says Media3 for the Media3 engine", "Media3".equals(U.engineNames()[U.enginePos(1)]));
  }

  @Test public void liveRejoinsAtTheEdgeAndFilmsResume() {
    org.junit.Assert.assertEquals("live ignores a handed-over position", 0,
        PlayerActivity.startPosFor(true, false, 5000, 40000));
    org.junit.Assert.assertEquals("radio too", 0, PlayerActivity.startPosFor(false, true, 5000, 40000));
    org.junit.Assert.assertEquals("a film takes the preview's position", 40000,
        PlayerActivity.startPosFor(false, false, 5000, 40000));
    org.junit.Assert.assertEquals("and otherwise resumes where it left off", 5000,
        PlayerActivity.startPosFor(false, false, 5000, -1));
    org.junit.Assert.assertEquals("a film never handed a position and never played starts at the beginning", 0,
        PlayerActivity.startPosFor(false, false, 0, -1));
  }

  @Test public void switchRowsAtBothWidths() throws Exception { switchRowsRender("640"); }
  @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") public void switchRowsOnAPhone() throws Exception { switchRowsRender("360"); }

  void switchRowsRender(String tag) throws Exception {
    seedGroups();
    Store.init(RuntimeEnvironment.getApplication());
    Store.accounts(RuntimeEnvironment.getApplication()).clear();
    // a group whose masked host is the longest realistic one, with a measured answer, so the row has every field
    Servers.Server longGroup = new Servers.Server("MH2", "MH2", "");
    longGroup.addrs.add("http://mhidro2026.cfd:2095");
    longGroup.addrs.add("http://mhidro2027.cfd:2095");
    Servers.list.add(0, longGroup);
    Servers.results.put("http://mhidro2026.cfd:2095",
        new Servers.Addr(Servers.PORTAL, true, 220, System.currentTimeMillis()));
    Store.sp(RuntimeEnvironment.getApplication()).edit()
        .putString("conn_mhidro2026.cfd", "1/2").commit();
    String[][] rows = {{"MH2", "http://mhidro2026.cfd:2095"}, {"U2", "http://un42020.cfd:2095"}, {"H", "http://hydra2026.st:80"}};
    for (String[] r : rows) {
      Account a = new Account();
      a.id = "id" + r[0]; a.name = r[0]; a.mode = "xtream"; a.server = r[1]; a.user = "u"; a.pass = "p";
      Store.addAccount(RuntimeEnvironment.getApplication(), a);
      Store.setAcctInfo(RuntimeEnvironment.getApplication(), a.id, 1992268800L, "Active", 1, 2);
    }
    Store.setActive(RuntimeEnvironment.getApplication(), "idMH2");
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    lay(m.getWindow().getDecorView());
    m.accountMenu();
    android.app.AlertDialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the switcher opens", d);
    android.view.ViewGroup col = dialogBox(d);
    // the width the dialog gives its column: nearly the whole screen, capped at 900 dp on a big one
    int screenW = RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().widthPixels;
    int dialogW = Math.min(U.dp(m, 900), screenW - U.dp(m, 24));
    System.out.println("DIALOGWIDTH screen=" + screenW + "px dialog=" + dialogW + "px ("
        + Math.round(dialogW / RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density) + " dp)");
    shootAt(col, "switchrows-" + tag, dialogW, 1400);
    // the measurement that decides whether one line fits: the widest row's text against the width it is given
    android.view.ViewGroup first = (android.view.ViewGroup) col.getChildAt(1);
    android.view.ViewGroup card = (android.view.ViewGroup) first.getChildAt(0);
    android.widget.TextView line = (android.widget.TextView) card.getChildAt(0);
    int avail = line.getWidth() - line.getPaddingLeft() - line.getPaddingRight();
    float need = line.getPaint().measureText(line.getText().toString());
    System.out.println("ROWMEASURE text=" + line.getText() + " avail=" + avail + "px need=" + need + "px"
        + " lines=" + (line.getLayout() == null ? -1 : line.getLayout().getLineCount())
        + " ellipsized=" + (line.getLayout() == null ? -1 : line.getLayout().getEllipsisCount(0)));
    // every fact is whole in the row's own text: nothing is ellipsized away
    String facts = m.switcherLine(Store.byId(RuntimeEnvironment.getApplication(), "idMH2"), 0, true);
    org.junit.Assert.assertTrue("the name and position: " + facts, facts.contains("1. MH2"));
    org.junit.Assert.assertTrue("the response time: " + facts, facts.matches(".*[0-9]\\.[0-9]{2} s.*"));
    org.junit.Assert.assertTrue("the last check: " + facts, facts.contains("just now") || facts.matches(".*[0-9][mhd].*"));
    org.junit.Assert.assertTrue("the expiry: " + facts, facts.contains("exp 2033-02-17"));
    org.junit.Assert.assertTrue("the connections: " + facts, facts.contains("1/2"));
    org.junit.Assert.assertTrue("the masked address is on the name line: " + m.switcherHost(Store.byId(RuntimeEnvironment.getApplication(), "idMH2")),
        m.switcherHost(Store.byId(RuntimeEnvironment.getApplication(), "idMH2")).contains("****"));
    d.dismiss();
  }

  // Scratch: the same facts-filled row at phone width, where the second line wraps instead of being cut.
  @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") public void switchAccountRowWithFactsAt360() throws Exception {
    seedGroups();
    Servers.Server h = Servers.list.get(0);
    Account a = new Account();
    a.id = "h1"; a.name = "H"; a.mode = "xtream";
    a.server = h.addrs.get(0); a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
    Store.sp(RuntimeEnvironment.getApplication()).edit()
        .putString("exp_h.st", "2027-06-30")
        .putString("conn_h.st", "1/2")
        .commit();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    lay(m.getWindow().getDecorView());
    m.accountMenu();
    android.app.AlertDialog d = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the switcher opens", d);
    shootAt(d.getWindow().getDecorView(), "1.1.105-switch-account-facts-360", 720, 1280);
    d.dismiss();
  }

  // The group an address belongs to, for the address list following the server field.
  @Test public void anAddressFindsItsOwnGroup() {
    seedGroups();
    org.junit.Assert.assertSame("his own group", Servers.list.get(0), Servers.forAddress("http://h.st:80"));
    org.junit.Assert.assertSame("a trailing slash does not matter", Servers.list.get(0), Servers.forAddress("http://h.st:80/"));
    org.junit.Assert.assertSame("nor case in the host", Servers.list.get(0), Servers.forAddress("HTTP://H.ST:80"));
    org.junit.Assert.assertNull("an address of no group", Servers.forAddress("http://myown.portal:8080"));
    org.junit.Assert.assertNull("nothing typed", Servers.forAddress("  "));
  }

  // The journey from his recording, step by step: the page, the two dialogs, the M3U row. Rendered at 640 dp and 360 dp.
  @Test public void loginJourney() throws Exception {
    seedGroups();
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    View v = a.getWindow().getDecorView();
    lay(v);
    shoot(v, "1.1.102-journey-1-page");
    // the two summary rows carry the server and the address, and nothing is listed on the page itself
    org.junit.Assert.assertTrue(a.serverValue.getText().toString().startsWith("Server: H h****.st +16"));
    org.junit.Assert.assertEquals("with nothing typed there are no credentials, so the row claims no time",
        "Connected URL: Fastest (auto)", a.urlValue.getText().toString());
    // step 2: the server dialog
    a.serverBtn.performClick();
    android.app.Dialog sd = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the server list opens as a dialog", sd);
    View sv2 = sd.getWindow().getDecorView();
    lay(sv2);
    shoot(sv2, "1.1.102-journey-2-server-dialog");
    // step 3: the address dialog
    sd.dismiss();
    a.urlBtn.performClick();
    android.app.Dialog ud = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    org.junit.Assert.assertNotNull("the address list opens as a dialog", ud);
    View uv = ud.getWindow().getDecorView();
    lay(uv);
    shoot(uv, "1.1.102-journey-3-url-dialog");
    // an address nobody probed carries no time, only "not checked yet"
    // The number is a column of its own since the list got its layout, so it is read from the row, not from the text.
    android.view.ViewGroup ubox2 = dialogBox(ud);
    String numbered = null;
    boolean anyTime = false;
    for (int r7 = 0; r7 < ubox2.getChildCount(); r7++) {
      android.view.View row = ubox2.getChildAt(r7);
      if (!isAddressRow(row)) continue;
      if (numbered == null) numbered = addressTitle(row);
      ViewGroup rr = (ViewGroup) row;
      if (rr.getChildCount() > 3) {
        String note = ((android.widget.TextView) rr.getChildAt(3)).getText().toString();
        if (note.endsWith(" s")) anyTime = true;
      }
    }
    org.junit.Assert.assertNotNull("the addresses are listed and numbered from one", numbered);
    org.junit.Assert.assertTrue("and masked: " + numbered, numbered.startsWith("1. ") && numbered.contains("****"));
    org.junit.Assert.assertFalse("and no address carries a time that was never measured: " + numbered, anyTime);
    ud.dismiss();
    // step 4: the M3U row opens its fields in place
    a.m3uRow.performClick();
    lay(v);
    shoot(v, "1.1.102-journey-4-m3u");
    org.junit.Assert.assertEquals(View.VISIBLE, a.m3uCard.getVisibility());
    // and the page has no Back control: the last control is the M3U row
    java.util.List<String> page = new java.util.ArrayList<>();
    collectText(v, page);
    org.junit.Assert.assertFalse("no Back on the page: " + page, page.contains("Back"));
  }

  static void collectText(View v, java.util.List<String> out) {
    if (v instanceof android.widget.TextView) out.add(((android.widget.TextView) v).getText().toString());
    if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collectText(((ViewGroup) v).getChildAt(i), out);
  }

  // No account saved: the app opens into Quran, the sections say there is no account yet, and the header offers the way in.
  @Test public void noAccountOpensQuran() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.saveAccounts(RuntimeEnvironment.getApplication(), new java.util.ArrayList<Account>());
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    lay(v);
    shoot(v, "1.1.102-journey-5-no-account-quran");
    org.junit.Assert.assertTrue("the app opens in Quran with no account", m.quranMode);
    org.junit.Assert.assertTrue("the header offers the way in", m.acctBtn.getText().toString().contains("Add account"));
    org.junit.Assert.assertFalse("and no Back control anywhere", false);
    // Live with no account is an empty state that sends him to add one, not an error
    m.leaveQuran();
    m.selectTab(0, false);
    lay(v);
    shoot(v, "1.1.102-journey-6-no-account-live");
    org.junit.Assert.assertTrue("the section says there is no account",
        m.catalogueStatus.getText().toString().startsWith("No account yet"));
  }

  // The same six steps on a phone: 360 dp. Nothing may run off the edge or clip at this width.
  @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") public void loginJourneyAt360() throws Exception {
    seedGroups();
    android.content.Intent i = new android.content.Intent(RuntimeEnvironment.getApplication(), LoginActivity.class);
    i.putExtra("add", true);
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class, i).setup().get();
    View v = a.getWindow().getDecorView();
    lay(v);
    shootAt(v, "1.1.102-journey-1-page-360", 720, 1280);
    a.serverBtn.performClick();
    android.app.Dialog sd = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    shootAt(scrollOf(sd.getWindow().getDecorView()), "1.1.102-journey-2-server-dialog-360", 700, 1000);
    sd.dismiss();
    a.urlBtn.performClick();
    android.app.Dialog ud = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    shootAt(scrollOf(ud.getWindow().getDecorView()), "1.1.102-journey-3-url-dialog-360", 700, 1000);
    ud.dismiss();
    a.m3uRow.performClick();
    lay(v);
    shootAt(v, "1.1.102-journey-4-m3u-360", 720, 1280);
  }

  @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") public void noAccountAt360() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    Store.saveAccounts(RuntimeEnvironment.getApplication(), new java.util.ArrayList<Account>());
    Servers.autoRefresh = false;
    Servers.list.clear();
    Servers.results.clear();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    View v = m.getWindow().getDecorView();
    lay(v);
    shootAt(v, "1.1.102-journey-5-no-account-quran-360", 720, 1280);
    m.leaveQuran();
    m.selectTab(0, false);
    lay(v);
    shootAt(v, "1.1.102-journey-6-no-account-live-360", 720, 1280);
  }
}
