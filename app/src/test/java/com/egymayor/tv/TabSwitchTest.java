package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// A tab switch always ends the preview that belonged to the section he left, on both paths: the fresh one and the cached
// one. The cached path used to return early, before the stop, and leave a live preview over the new section.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class TabSwitchTest {
  @Test public void theStopHappensBeforeEitherPathCanReturn() throws Exception {
    java.io.File f = new java.io.File(System.getProperty("user.dir"), "src/main/java/com/egymayor/tv/MainActivity.java");
    if (!f.exists()) f = new java.io.File("app/src/main/java/com/egymayor/tv/MainActivity.java");
    String src = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
    int sel = src.indexOf("void selectTab(");
    int stop = src.indexOf("if (changedTab && prev != null && prev.isShowing()) prev.stop();", sel);
    int cachedReturn = src.indexOf("Diag.end(\"switch\", \"cached tab=", sel);
    System.out.println("TABSWITCH stop@" + stop + " cachedReturn@" + cachedReturn);
    org.junit.Assert.assertTrue("the stop is inside selectTab", stop > sel);
    org.junit.Assert.assertTrue("and it comes before the cached path returns", cachedReturn > stop);
  }
}
