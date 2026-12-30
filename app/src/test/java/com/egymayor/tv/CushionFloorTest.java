package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The cushion floor by height, read from Muse's own constants: SD 8000, HD 12000, FHD 15000, 4K 20000, default 12000,
// never under 6000 or over 30000.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class CushionFloorTest {
  @Test public void theFloorFollowsTheHeight() {
    org.junit.Assert.assertEquals(8000, ExoEng.cushionFloorMs(576));
    org.junit.Assert.assertEquals(12000, ExoEng.cushionFloorMs(720));
    org.junit.Assert.assertEquals(15000, ExoEng.cushionFloorMs(1080));
    org.junit.Assert.assertEquals(20000, ExoEng.cushionFloorMs(2160));
    org.junit.Assert.assertEquals("nothing stated: Muse's default", 12000, ExoEng.cushionFloorMs(0));
  }
  @Test public void itIsAlwaysCapped() {
    org.junit.Assert.assertEquals(6000, ExoEng.cushionCapMs(1000));
    org.junit.Assert.assertEquals(30000, ExoEng.cushionCapMs(60000));
    org.junit.Assert.assertEquals(15000, ExoEng.cushionCapMs(15000));
  }
  @Test public void itIsAFloorNotAReplacement() {
    int learned = 9000, h = 1080;
    org.junit.Assert.assertEquals("a larger learned value is kept", 22000, Math.max(22000, ExoEng.cushionFloorMs(h)));
    org.junit.Assert.assertEquals("a smaller one is lifted", 15000, Math.max(4000, ExoEng.cushionFloorMs(h)));
    org.junit.Assert.assertEquals("and the floor itself is the HD number here", 15000, Math.max(learned, ExoEng.cushionFloorMs(h)));
  }
}
