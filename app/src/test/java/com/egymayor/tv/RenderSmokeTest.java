import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.Button;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;

import static org.junit.Assert.assertTrue;

// Can this box draw a real Android view without a device? If this passes, the same harness can render the app's own
// screens, because every screen here is built in code rather than inflated from XML.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderSmokeTest {
  @Test public void drawsAButton() throws Exception {
    Activity a = Robolectric.buildActivity(Activity.class).setup().get();
    Button b = new Button(a);
    b.setText("Live");
    b.measure(View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
    b.layout(0, 0, 200, 96);
    Bitmap img = Bitmap.createBitmap(200, 96, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(img);
    b.draw(c);
    File out = new File("/tmp/render-smoke.png");
    java.io.FileOutputStream o = new java.io.FileOutputStream(out);
    img.compress(Bitmap.CompressFormat.PNG, 100, o);
    o.close();
    int px = img.getPixel(100, 48);
    System.out.println("pixel at centre: " + Integer.toHexString(px) + "  file " + out.length() + " bytes");
    assertTrue(out.length() > 0);
  }
}
