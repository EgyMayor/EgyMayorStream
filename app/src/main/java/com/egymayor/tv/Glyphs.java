package com.egymayor.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.widget.Button;

/**
 * The two header pictures: a phone turning to landscape (the usual auto-rotate mark, the one he picked) and a circular
 * arrow. No font is involved, so nothing depends on a glyph being installed on the box, and the art is a bitmap the
 * framework blits over the button's own surface, so it draws exactly like every other image in the app.
 */
class Glyphs {
  static final int ORIENTATION = 0;
  static final int REFRESH = 1;

  static void icon(Button b, int kind) {
    Drawable chip = b.getBackground();
    int px = Math.max(U.dp(b.getContext(), 26), 1);
    // The art is drawn to fit whatever box the button ends up with, less a margin, instead of being blitted at a fixed
    // 26 dp and centred: a picture bigger than the button it sits in is the cut he photographed on both icons. A Fit
    // scales the bitmap into the bounds, so the whole picture is always inside the button.
    Fit art = new Fit(draw(kind, px, 0xFFECEEF2), U.dp(b.getContext(), 5));
    b.setBackgroundDrawable(new LayerDrawable(new Drawable[]{chip, art}));
    b.setText("");
    b.setPadding(0, 0, 0, 0);
    // Narrow enough that the two pictures cost the header less than the words they replace: at 52 dp each the row
    // ran "Settings" off the right edge at 640 dp, which the render showed as "Setting".
    int w = px + U.dp(b.getContext(), 8);
    b.setMinWidth(w);
    b.setMinimumWidth(w);
    // And the button is at least as tall as the picture plus the same margin top and bottom, so the art is never the
    // reason it is short. The row then raises every button to the tallest label, and all of them stay one height.
    int h = px + 2 * U.dp(b.getContext(), 5);
    if (b.getMinimumHeight() < h) { b.setMinHeight(h); b.setMinimumHeight(h); }
  }

  /** One bitmap drawn into the view's own bounds, less an inset, centred: it cannot be bigger than the button. */
  static class Fit extends Drawable {
    private final Bitmap art;
    private final int inset;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    Fit(Bitmap art, int inset) { this.art = art; this.inset = inset; }
    public void draw(Canvas c) {
      android.graphics.Rect b = getBounds();
      int w = b.width() - 2 * inset, h = b.height() - 2 * inset;
      int s = Math.min(w, h);
      if (s <= 0 || art == null) return;
      float l = b.centerX() - s / 2f, t = b.centerY() - s / 2f;
      c.drawBitmap(art, null, new android.graphics.RectF(l, t, l + s, t + s), p);
    }
    public void setAlpha(int a) { p.setAlpha(a); }
    public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
    public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    public int getIntrinsicWidth() { return art == null ? 0 : art.getWidth(); }
    public int getIntrinsicHeight() { return art == null ? 0 : art.getHeight(); }
  }

  static Bitmap draw(int kind, int px, int color) {
    Bitmap img = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(img);
    Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    ink.setColor(color);
    ink.setStyle(Paint.Style.STROKE);
    ink.setStrokeCap(Paint.Cap.ROUND);
    float s = px / 2f * 0.78f;          // the icon's half-size
    ink.setStrokeWidth(Math.max(1f, s * 0.16f));
    float cx = px / 2f, cy = px / 2f;
    if (kind == REFRESH) {
      c.drawArc(new RectF(cx - s, cy - s, cx + s, cy + s), 300, 260, false, ink);
      head(c, ink, cx + s * 0.86f, cy - s * 0.5f, s * 0.5f, (float) Math.toRadians(-30));
    } else {
      float pw = s * 0.72f, ph = s * 1.25f;
      RectF phone = new RectF(cx - pw * 0.85f, cy - ph / 2f, cx - pw * 0.85f + pw, cy + ph / 2f);
      c.drawRoundRect(phone, s * 0.16f, s * 0.16f, ink);
      c.drawLine(phone.left + pw * 0.28f, phone.top + s * 0.18f, phone.right - pw * 0.28f, phone.top + s * 0.18f, ink);
      RectF o = new RectF(cx - s * 0.05f, cy - s * 0.95f, cx + s * 1.05f, cy + s * 0.15f);
      c.drawArc(o, 195, 105, false, ink);
      head(c, ink, cx + s * 0.98f, cy - s * 0.42f, s * 0.46f, (float) Math.toRadians(20));
    }
    return img;
  }

  static void head(Canvas c, Paint ink, float x, float y, float h, double a) {
    Path p = new Path();
    p.moveTo(x, y);
    p.lineTo(x - (float) (h * Math.cos(a - 0.7)), y - (float) (h * Math.sin(a - 0.7)));
    p.lineTo(x - (float) (h * Math.cos(a + 0.7)), y - (float) (h * Math.sin(a + 0.7)));
    p.close();
    Paint fill = new Paint(ink);
    fill.setStyle(Paint.Style.FILL);
    c.drawPath(p, fill);
  }
}
