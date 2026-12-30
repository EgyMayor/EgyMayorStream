package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A target the allocator cannot hold is a wait with no end: his panel showed a 25 MB target at 40 Mbit/s while the
 * player held 4 MB, and it sat in "buffering". The target is clamped to what the player holds, and the panel says in
 * words when even that is under a second of media.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class BufferTargetTest {
  @Test public void underASecondOfMediaIsTooLittleToBuffer() {
    assertTrue(ExoEng.tooLittleToBuffer(800));    // 4 MB at 40 Mbit/s
    assertFalse(ExoEng.tooLittleToBuffer(1500));
    assertFalse(ExoEng.tooLittleToBuffer(0));     // unknown is not a verdict
  }

  @Test public void fourMegabytesAtFortyMegabitsIsUnderASecond() {
    long bytes = 4L * 1024 * 1024, rate = 40_000_000L;
    int reach = (int) (bytes * 8L * 1000L / rate);
    assertEquals(838, reach);
    assertTrue("a 4 MB hold cannot play this stream", ExoEng.tooLittleToBuffer(reach));
  }

  @Test public void twentyFiveMegabytesAtFortyMegabitsIsFiveSeconds() {
    long bytes = 25L * 1024 * 1024, rate = 40_000_000L;
    int reach = (int) (bytes * 8L * 1000L / rate);
    assertEquals(5242, reach);
    assertFalse(ExoEng.tooLittleToBuffer(reach));
  }
}
