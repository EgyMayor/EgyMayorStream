package com.egymayor.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.LinearLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/** Draws the Change connected URL rows so the layout can be looked at, not only asserted. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w960dp-h540dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AddressRowRenderTest {
  @Test public void theAddressRowsDraw() throws Exception {
    Store.init(RuntimeEnvironment.getApplication());
    LoginActivity a = Robolectric.buildActivity(LoginActivity.class).setup().get();
    LinearLayout col = new LinearLayout(a);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setBackgroundColor(U.BG);
    col.setPadding(U.dp(a, 16), U.dp(a, 16), U.dp(a, 16), U.dp(a, 16));
    View.OnClickListener none = new View.OnClickListener() { public void onClick(View v) { } };
    col.addView(a.dialogRow("Fastest URL (auto)", "quickest that answers", "307 ms", true, none), lp(a));
    col.addView(a.addressRow(1, "pro.egyptian.shop:2095", "307 ms", "", false, none), lp(a));
    col.addView(a.addressRow(2, "mhi****.cfd:2095", "1.82 s", "quickest that lets you in", true, none), lp(a));
    col.addView(a.addressRow(3, "line****.tv:8080", "failed", "", false, none), lp(a));
    col.addView(a.addressRow(4, "profh****.shop:25461", "not measured", "", false, none), lp(a));
    col.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
    col.layout(0, 0, 1280, 720);
    Bitmap img = Bitmap.createBitmap(1280, 520, Bitmap.Config.ARGB_8888);
    col.draw(new Canvas(img));
    File out = new File("/downloads/render-address-rows.png");
    FileOutputStream o = new FileOutputStream(out);
    img.compress(Bitmap.CompressFormat.PNG, 100, o);
    o.close();
    System.out.println("RENDER -> " + out + " " + out.length() + " bytes");
  }

  private static LinearLayout.LayoutParams lp(android.content.Context c) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = U.dp(c, 8);
    return p;
  }
}
