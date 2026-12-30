package com.egymayor.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/**
 * The category column, sized from the names he actually has: counts in brackets, an Arabic name and a mixed one, all
 * with the count on the end. Before and after, at his surface, so the pair can be looked at side by side.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CategoryWidthTest {
  static final int W = 1280, H = 720;

  static void seed() {
    Store.init(RuntimeEnvironment.getApplication());
    Account a = new Account();
    a.id = "test1"; a.name = "H"; a.mode = "xtream";
    a.server = "http://example.invalid:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
  }

  static java.util.List<Cat> cats() {
    java.util.List<Cat> out = new java.util.ArrayList<>();
    Cat recent = new Cat("", "\u25C0 Recently watched"); recent.count = 40; out.add(recent);
    Cat fav = new Cat("fav", "\u2605 Favorites"); fav.count = 0; out.add(fav);
    Cat all = new Cat("all", "All"); all.count = 8091; out.add(all);
    String[] names = {
        "BEIN SPORTS HD", "BEIN SPORTS 4K", "BEIN SPORTS 1080I", "BEIN SPORTS SD", "BEIN SPORTS LOW",
        "Alwan Sport | \u0627\u0644\u0642\u0646\u0648\u0627\u062A",
        "\u0642\u0646\u0627\u0629 \u0627\u0644\u062F\u0648\u0631\u064A \u0627\u0644\u0633\u0639\u0648\u062F\u064A",
        "KASS SPORTS | \u0627\u0644\u0643\u0623\u0633", "Shahid Sport | \u0627\u0644\u062F\u0648\u0631\u064A",
        "Starz Sports | \u0627\u0644\u062F\u0648\u0631\u064A", "AD SPORTS | \u0623\u0628\u0648\u0637\u0628\u064A",
        "BEIN ENTERTAINMENT HD", "BEIN ENTERTAINMENT 2 HD"};
    int[] counts = {3, 25, 25, 14, 9, 6, 4, 11, 3, 7, 5, 12, 12};
    for (int i = 0; i < names.length; i++) {
      Cat c = new Cat("c" + i, names[i]); c.count = counts[i]; out.add(c);
    }
    return out;
  }

  static void shoot(View v, String name) {
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    Bitmap img = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
    img.eraseColor(0xFF141414);
    v.draw(new Canvas(img));
    try {
      File out = new File("/tmp/render-" + name + ".png");
      FileOutputStream o = new FileOutputStream(out);
      img.compress(Bitmap.CompressFormat.PNG, 100, o);
      o.close();
      System.out.println("RENDER " + name + " -> " + out + " " + out.length() + " bytes");
    } catch (Throwable t) { System.out.println("RENDER " + name + " FAILED: " + t); }
  }

  /** The column at a given share of the width, drawn: 30 is what it was, 35 is what it is. */
  static void shootAtShare(MainActivity m, View v, int pct, String name) {
    android.widget.LinearLayout.LayoutParams lp = (android.widget.LinearLayout.LayoutParams) m.catCol.getLayoutParams();
    lp.weight = pct;
    m.catCol.setLayoutParams(lp);
    android.widget.LinearLayout.LayoutParams rp = (android.widget.LinearLayout.LayoutParams) m.listWrap.getLayoutParams();
    rp.weight = 100 - pct - 30;
    m.listWrap.setLayoutParams(rp);
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    System.out.println("SHARE " + pct + "% catW=" + (m.catCol.getWidth() / 2f) + "dp listW=" + (m.listWrap.getWidth() / 2f) + "dp");
    shoot(v, name);
  }

  @Test public void beforeAndAfter() throws Exception {
    seed();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    m.selectTab(0, true);
    ScreenRenderTest.fakeChannels(m, 40);
    m.applyView(); m.notifyItemsChanged();
    // After the app has applied its own empty state: the categories are what this render is about, so they are set last
    // and the wait block is taken off the screen.
    m.catsView = cats();
    m.selId = m.catsView.get(0).id;
    m.catAdapter.replace(m.catsView);
    m.categoryStatus.setVisibility(View.GONE);
    m.catList.setVisibility(View.VISIBLE);
    try { m.loadWrap.setVisibility(View.GONE); } catch (Throwable ignored) { }
    View v = m.getWindow().getDecorView();
    shootAtShare(m, v, 30, "cat-before");
    shootAtShare(m, v, 35, "cat-after");
  }
}
