package com.egymayor.tv;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * One vector source for the row's glyphs.
 *
 * Every glyph is drawn inside the same square with the same stroke width, round caps and round joins, so the five
 * carry one optical weight beside the same 14 dp label. Nothing is a bitmap and nothing is a scaled copy of a larger
 * drawing: every coordinate is a fraction of the box, so the same source is correct at 14 dp on a 720p set and at any
 * larger size the app may ask for. The letters in SORT are stroked paths, not a typeface, so they keep that weight.
 */
class IconGlyph extends Drawable {
  static final int GRID = 0;        // All: four squares
  static final int LINES = 1;       // List: three lines
  static final int BARS = 2;        // Size: three bars, growing
  static final int SORT = 3;        // Sort: A over Z
  static final int GEAR = 4;        // Settings: gear
  static final int GRID_ARROW = 5;  // Size, the other candidate: four squares with a diagonal double arrow

  private final int kind;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path path = new Path();
  private int tint;

  IconGlyph(int kind, int tint) {
    this.kind = kind;
    this.tint = tint;
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
  }

  void tint(int color) { tint = color; invalidateSelf(); }

  @Override public void draw(Canvas c) {
    Rect b = getBounds();
    float s = Math.min(b.width(), b.height());
    float ox = b.left + (b.width() - s) / 2f, oy = b.top + (b.height() - s) / 2f;
    float pad = s * 0.08f;
    float l = ox + pad, t = oy + pad, r = ox + s - pad, bo = oy + s - pad;
    float w = r - l, h = bo - t;
    p.setColor(tint);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(Math.max(1f, s * 0.115f));   // one weight for every glyph in the row
    switch (kind) {
      case GRID: grid(c, l, t, w, h, false); break;
      case GRID_ARROW: grid(c, l, t, w, h, true); break;
      case LINES: {
        float g = h / 3f;
        for (int i = 0; i < 3; i++) { float y = t + g * (i + 0.5f); c.drawLine(l, y, r, y, p); }
        break;
      }
      case BARS: {
        float bw = w * 0.17f;
        float[] hh = {h * 0.42f, h * 0.68f, h};
        for (int i = 0; i < 3; i++) {
          float x = l + bw / 2f + i * (w - bw) / 2f;
          c.drawLine(x, bo, x, bo - hh[i], p);
        }
        break;
      }
      case SORT: {
        // A and Z side by side on one line, not stacked: stacked, the two letters ran together into one blob at the
        // size this row is drawn at, and neither could be read. Each letter is 0.42 of the width, the gap 0.16, and
        // the pair is 0.62 of the height, which is the largest the two letters can be and still stay apart.
        float lh = h * 0.62f, cw = w * 0.42f, gap = w * 0.16f;
        float top = t + (h - lh) / 2f, bot = top + lh;
        path.reset();
        path.moveTo(l, bot); path.lineTo(l + cw / 2f, top); path.lineTo(l + cw, bot);
        c.drawPath(path, p);
        c.drawLine(l + cw * 0.18f, top + lh * 0.62f, l + cw * 0.82f, top + lh * 0.62f, p);
        float zl = l + cw + gap, zr = r;
        path.reset();
        path.moveTo(zl, top); path.lineTo(zr, top); path.lineTo(zl, bot); path.lineTo(zr, bot);
        c.drawPath(path, p);
        break;
      }
      case GEAR: {
        // A cog, not a sun: a ring with a hub hole and eight short teeth. The long teeth of the first drawing read
        // as an asterisk at 14 dp; short teeth on a ring read as a gear.
        float cx = l + w / 2f, cy = t + h / 2f, ring = Math.min(w, h) * 0.27f;
        c.drawCircle(cx, cy, ring, p);
        c.drawCircle(cx, cy, Math.min(w, h) * 0.09f, p);
        for (int i = 0; i < 8; i++) {
          double a = Math.PI / 4 * i;
          float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
          c.drawLine(cx + dx * ring * 0.98f, cy + dy * ring * 0.98f,
                     cx + dx * ring * 1.40f, cy + dy * ring * 1.40f, p);
        }
        break;
      }
    }
  }

  private void grid(Canvas c, float l, float t, float w, float h, boolean arrow) {
    float g = Math.min(w, h) * 0.16f, cw = (w - g) / 2f, ch = (h - g) / 2f;
    c.drawRect(l, t, l + cw, t + ch, p);
    c.drawRect(l + cw + g, t, l + w, t + ch, p);
    c.drawRect(l, t + ch + g, l + cw, t + h, p);
    if (!arrow) { c.drawRect(l + cw + g, t + ch + g, l + w, t + h, p); return; }
    float x0 = l + cw + g, y0 = t + ch + g, x1 = l + w, y1 = t + h;
    c.drawLine(x0, y1, x1, y0, p);
    float hd = Math.min(cw, ch) * 0.45f;
    c.drawLine(x0, y1, x0 + hd, y1, p);
    c.drawLine(x0, y1, x0, y1 - hd, p);
    c.drawLine(x1, y0, x1 - hd, y0, p);
    c.drawLine(x1, y0, x1, y0 + hd, p);
  }

  @Override public void setAlpha(int a) { p.setAlpha(a); }
  @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
  @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
