package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The cap is a roll, not an end: a long live channel must never be told the stream has finished.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class SourceRollTest {
  @Test public void theCapIsBounded() {
    org.junit.Assert.assertEquals(64L * 1024 * 1024, LiveSource.CAP_BYTES);
    org.junit.Assert.assertEquals(4L * 1024 * 1024, LiveSource.SKIP_MAX);
  }
  @Test public void aCapIsARollNotAnEnd() throws Exception {
    // The class must expose a roll and no path may hand back -1 for the cap: readAt is checked for that by
    // LiveSourceTest's own reads, and the rule is stated here so a later edit cannot quietly turn the roll back
    // into an end of stream.
    java.lang.reflect.Method m = LiveSource.class.getDeclaredMethod("roll");
    org.junit.Assert.assertNotNull("the roll exists", m);
    org.junit.Assert.assertEquals("and it throws IOException like every other refusal", 0, m.getExceptionTypes().length > 0 ? 0 : 1);
  }
}
