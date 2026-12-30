package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The megabytes beside the milliseconds must describe the same buffer. 15 MB at 16 Mbit/s is about seven seconds, so a
// line reading "18 ms / 15 MB" was mixing a duration with the allocator's total.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class BufferMbTest {
  @Test public void megabytesAgreeWithTheDurationAtTheStreamsOwnRate() {
    long ms = 7000, bitrate = 16_000_000;   // 7 s at 16 Mbit/s is about 14 MB
    long mb = (bitrate / 8L) * ms / 1000L / (1024L * 1024L);
    System.out.println("BUFMB 7000 ms @16Mbit = " + mb + " MB");
    org.junit.Assert.assertEquals("about 13 MB", 13L, mb);
  }

  @Test public void aNearlyEmptyBufferReadsAsNearlyEmpty() {
    long ms = 18, bitrate = 16_000_000;
    long mb = (bitrate / 8L) * ms / 1000L / (1024L * 1024L);
    System.out.println("BUFMB 18 ms @16Mbit = " + mb + " MB");
    org.junit.Assert.assertEquals("no megabytes for milliseconds", 0L, mb);
  }
}
