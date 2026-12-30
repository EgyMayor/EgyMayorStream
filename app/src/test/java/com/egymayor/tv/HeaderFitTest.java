package com.egymayor.tv;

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

import java.io.File;
import java.io.FileOutputStream;

// The header row has to fit his box whole: every button on screen, every label complete, with the glyphs on. These are
// the two labels it really carries - his account name, which is one letter, and "All accounts" in the all-accounts
// scope - measured and rendered at 640 dp, which is what a 1080p box at 480 dpi reports.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HeaderFitTest {
  static final int W = 1280, H = 720;

  static void seed(String name) {
    Store.init(RuntimeEnvironment.getApplication());
    Store.sp(RuntimeEnvironment.getApplication()).edit().putInt("txtsize", 0).apply();
    Account a = new Account();
    a.id = "test1"; a.name = name; a.mode = "xtream";
    a.server = "http://example.invalid:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(RuntimeEnvironment.getApplication(), a);
    Store.setActive(RuntimeEnvironment.getApplication(), a.id);
  }

  static void shoot(View v, String name) {
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    Bitmap img = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(img));
    try {
      File out = new File("/tmp/render-" + name + ".png");
      FileOutputStream o = new FileOutputStream(out);
      img.compress(Bitmap.CompressFormat.PNG, 100, o);
      o.close();
      System.out.println("RENDER " + name + " -> " + out);
    } catch (Throwable t) { System.out.println("RENDER " + name + " FAILED: " + t); }
  }

  static void dump(MainActivity m, String tag) {
    System.out.println("CASE " + tag + " label=\"" + m.acctBtn.getText() + "\""
        + " viewport=" + dp(m.hrow.getWidth()) + "dp row=" + dp(m.row1.getMeasuredWidth()) + "dp");
    for (int i = 0; i < m.row1.getChildCount(); i++) {
      View c = m.row1.getChildAt(i);
      ViewGroup.LayoutParams lp = c.getLayoutParams();
      int margins = lp instanceof ViewGroup.MarginLayoutParams
          ? ((ViewGroup.MarginLayoutParams) lp).leftMargin + ((ViewGroup.MarginLayoutParams) lp).rightMargin : 0;
      String t = c instanceof android.widget.TextView ? ((android.widget.TextView) c).getText().toString() : c.getClass().getSimpleName();
      System.out.println("  " + dp(c.getMeasuredWidth()) + "dp +" + dp(margins) + "m  " + t
          + (c == m.acctBtn ? "  <== acctBtn" : "")
          + (c instanceof android.widget.TextView ? "  textSize=" + ((android.widget.TextView) c).getTextSize()
             + " paint=" + Math.round(((android.widget.TextView) c).getPaint().getTextSize() * 10) / 10.0
             + " typeface=" + (((android.widget.TextView) c).getPaint().getTypeface() == null ? "null" : ((android.widget.TextView) c).getPaint().getTypeface().toString())
             + " scaleX=" + ((android.widget.TextView) c).getPaint().getTextScaleX()
             : ""));
    }
  }

  static String dp(int px) { return String.valueOf(Math.round(px / 2f * 10) / 10.0); }

  // The drawn text has to sit inside the button with the padding respected. The row's widths being right is not enough:
  // the text lays itself out at its own width and centres on it, so the check is where the word draws, not what width
  // the button asked for. An ellipsis is a cut word, so the layout must report none.
  static void textInside(MainActivity m, String tag) {
    android.widget.Button b = m.acctBtn;
    android.text.Layout lay = b.getLayout();
    org.junit.Assert.assertNotNull(tag + ": the button has no layout", lay);
    org.junit.Assert.assertEquals(tag + ": the label is on one line", 1, lay.getLineCount());
    org.junit.Assert.assertEquals(tag + ": the label is not ellipsized", 0, lay.getEllipsisCount(0));
    float lineW = MainActivity.layoutWidth(b.getText().toString(), b.getPaint());
    float left = b.getWidth() / 2f - lineW / 2f;                 // the button centres its label
    float right = left + lineW;
    System.out.println("INK " + tag + " paintW=" + dp((int) lineW) + "dp inkW=" + dp(inkWidth(b)) + "dp");
    System.out.println("TEXT " + tag + " button=" + dp(b.getWidth()) + "dp line=" + dp((int) lineW)
        + "dp left=" + dp((int) left) + "dp right=" + dp((int) right) + "dp"
        + " padL=" + dp(b.getTotalPaddingLeft()) + " padR=" + dp(b.getTotalPaddingRight()));
    org.junit.Assert.assertTrue(tag + ": the text starts inside the button's left padding (left " + left + ", pad "
        + b.getTotalPaddingLeft() + ")", left >= b.getTotalPaddingLeft() - 0.5f);
    org.junit.Assert.assertTrue(tag + ": the text ends inside the button's right padding (right " + right + ", edge "
        + (b.getWidth() - b.getTotalPaddingRight()) + ")", right <= b.getWidth() - b.getTotalPaddingRight() + 0.5f);
  }

  // The width the text actually inks, drawn with the button's own paint: the answer the paint reports and the answer
  // the renderer produces are not always the same number, and this is the one that decides whether a word is cut.
  static int inkWidth(android.widget.TextView v) {
    String s = v.getText().toString();
    android.text.TextPaint p = v.getPaint();
    android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
    int w = 900, h = (int) Math.ceil(fm.descent - fm.ascent) + 8;
    Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bm);
    c.drawColor(0xFF000000);
    p.setColor(0xFFFFFFFF);
    c.drawText(s, 4, 4 - fm.ascent, p);
    int min = w, max = -1;
    int[] row = new int[w];
    for (int y = 0; y < h; y++) {
      bm.getPixels(row, 0, w, 0, y, w, 1);
      for (int x = 0; x < w; x++) if ((row[x] & 0x00FFFFFF) != 0) { if (x < min) min = x; if (x > max) max = x; }
    }
    return max < 0 ? 0 : max - min + 1;
  }

  // Every label in the row has to be whole, not only the account one: a weighted row that gives a button too little
  // shows it as an ellipsis on that button's own text.
  static void allLabelsWhole(MainActivity m, String tag) {
    for (int i = 0; i < m.row1.getChildCount(); i++) {
      View c = m.row1.getChildAt(i);
      if (!(c instanceof android.widget.TextView)) continue;
      android.widget.TextView t = (android.widget.TextView) c;
      android.text.Layout lay = t.getLayout();
      if (lay == null || t.getText().length() == 0) continue;
      System.out.println("LABEL " + tag + " \"" + t.getText() + "\" w=" + dp(t.getWidth())
          + "dp ellipsis=" + lay.getEllipsisCount(0) + " drawablePad=" + t.getCompoundDrawablePadding());
      org.junit.Assert.assertEquals(tag + ": the label \"" + t.getText() + "\" is whole", 0, lay.getEllipsisCount(0));
    }
  }

  static void measure(MainActivity m) {
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
  }

  // The same row at 42 px per 14 dp: a 1080p box at 480 dpi, which is what his box reports and the size the icons and
  // labels are actually drawn at.
  @Test @Config(sdk = 29, qualifiers = "w640dp-h360dp-xxhdpi") public void allAccountsAt42px() throws Exception {
    seed("H");
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);
    m.headerActive = Store.ALL;
    m.setAccountLabel();
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, 1920, 1080);
    m.spreadHeader();
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, 1920, 1080);
    Bitmap img = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(img));
    try {
      File out = new File("/tmp/render-headerfit-all-42px.png");
      FileOutputStream o = new FileOutputStream(out);
      img.compress(Bitmap.CompressFormat.PNG, 100, o);
      o.close();
      System.out.println("RENDER 42px -> " + out);
    } catch (Throwable t) { System.out.println("RENDER 42px FAILED: " + t); }
    System.out.println("AT42 row=" + m.row1.getWidth() + "px viewport=" + m.hrow.getWidth() + "px acct=" + m.acctBtn.getWidth() + "px");
  }

  @Test public void bothScopesFitAt640() throws Exception {
    seed("H");
    MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
    try { Thread.sleep(400); } catch (InterruptedException ignored) { }
    m.banner.setVisibility(View.GONE);

    // the account scope: the label is his account name
    m.headerActive = "test1";
    m.setAccountLabel();
    measure(m);
    m.spreadHeader();
    measure(m);
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    measure(m);
    dump(m, "account");
    textInside(m, "account");
    allLabelsWhole(m, "account");
    shoot(m.getWindow().getDecorView(), "headerfit-account-640");

    // the all-accounts scope
    m.headerActive = Store.ALL;
    m.setAccountLabel();
    measure(m);
    m.spreadHeader();
    measure(m);
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    measure(m);
    dump(m, "all-accounts");
    textInside(m, "all-accounts");
    shoot(m.getWindow().getDecorView(), "headerfit-all-640");
    // what the drawing actually had: the button's width, its layout's width and whether it was ellipsized at that moment
    android.text.Layout after = m.acctBtn.getLayout();
    System.out.println("AFTER all-accounts buttonW=" + dp(m.acctBtn.getWidth()) + "dp layoutW="
        + (after == null ? -1 : dp(after.getWidth())) + "dp ellipsis=" + (after == null ? -1 : after.getEllipsisCount(0))
        + " lineW=" + (after == null ? -1 : dp((int) after.getLineWidth(0))) + "dp");

    allLabelsWhole(m, "all-accounts");
    org.junit.Assert.assertTrue("the row fits the viewport: row " + dp(m.row1.getMeasuredWidth())
        + "dp of " + dp(m.hrow.getWidth()) + "dp", m.row1.getMeasuredWidth() <= m.hrow.getWidth());
  }
}
