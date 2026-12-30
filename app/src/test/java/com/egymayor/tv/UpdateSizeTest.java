package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The size on the update screen: it comes from the same document the check already fetched, and an older document with
// no size shows exactly what it showed before.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class UpdateSizeTest {
  static Updater.Info info(long size) { Updater.Info i = new Updater.Info(); i.name = "1.1.161"; i.size = size; return i; }

  @Test public void theSizeIsShownAsAPlainNumber() {
    String a = Updater.sizeLine(info(2569714L));
    System.out.println("UPSIZE 2569714 -> \"" + a + "\"");
    org.junit.Assert.assertTrue("about 2.5 MB", a.contains("2.5 MB"));
  }

  @Test public void aDocumentWithNoSizeAddsNothing() {
    String a = Updater.sizeLine(info(0));
    System.out.println("UPSIZE 0 -> \"" + a + "\"");
    org.junit.Assert.assertEquals("an older document shows what it always showed", "", a);
  }

  @Test public void theGateAndTheLoginBlockUseTheSameNumber() {
    // The blocking screens print the required version; the size comes from the same field and reads the same way.
    String gate = "Version " + "1.1.168" + " (" + 193 + ")" + Updater.sizeText(2571049L) + " is required.";
    System.out.println("UPSIZE gate -> \"" + gate + "\"");
    org.junit.Assert.assertTrue("the gate line carries the size", gate.contains("2.5 MB"));
    String old = "Version " + "1.1.168" + " (" + 193 + ")" + Updater.sizeText(0) + " is required.";
    org.junit.Assert.assertEquals("Version 1.1.168 (193) is required.", old);
  }

  @Test public void largeBuildsReadAsWholeMegabytes() {
    String a = Updater.sizeLine(info(12L * 1024 * 1024));
    System.out.println("UPSIZE 12MB -> \"" + a + "\"");
    org.junit.Assert.assertTrue(a.contains("12 MB"));
  }
}
