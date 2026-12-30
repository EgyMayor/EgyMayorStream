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

/** The enhancement pass, drawn at his surface: the selected category's mark and the counts chip, and the transport row
 *  in its two groupings so he can pick one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EnhanceRenderTest {
  static final int W = 1280, H = 720;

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

  @Test public void listWithMarks() throws Exception {
    CategoryWidthTest.seed();
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    m.selectTab(0, true);
    ScreenRenderTest.fakeChannels(m, 40);
    m.applyView(); m.notifyItemsChanged();
    m.catsView = CategoryWidthTest.cats();
    m.selId = m.catsView.get(0).id;
    m.catAdapter.replace(m.catsView);
    m.categoryStatus.setVisibility(View.GONE);
    m.catList.setVisibility(View.VISIBLE);
    try { m.loadWrap.setVisibility(View.GONE); } catch (Throwable ignored) { }
    m.hdrStatus.setText("\u25CF 8026 channels");
    m.hdrStatus.setTextColor(U.DIM);
    m.hdrStatus.setVisibility(View.VISIBLE);
    View v = m.getWindow().getDecorView();
    shoot(v, "enh-list");
  }

  PlayerActivity player() {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = "";
    it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    PlayerActivity a = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    try { a.showUi(); } catch (Throwable ignored) { }
    return a;
  }

  @Test public void transportTighter() throws Exception {
    PlayerActivity a = player();
    a.groupTransport(a.row, 2, 24);
    shoot(a.getWindow().getDecorView(), "enh-transport-tight");
  }

  @Test public void transportLooser() throws Exception {
    PlayerActivity a = player();
    a.groupTransport(a.row, 9, 10);
    shoot(a.getWindow().getDecorView(), "enh-transport-loose");
  }
}
