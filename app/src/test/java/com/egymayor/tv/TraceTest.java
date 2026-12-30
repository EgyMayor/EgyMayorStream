package com.egymayor.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The rolling event list: order, the cap, and a reset per channel. Robolectric, because SystemClock is a device call. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class TraceTest {
  @Test public void eventsReadOldestFirst() {
    Trace.reset();
    Trace.add("open live");
    Trace.add("start Built-in cand 0");
    String l = Trace.lines();
    assertTrue(l, l.indexOf("open live") < l.indexOf("start Built-in"));
  }

  @Test public void theListKeepsTheNewestAndDropsTheOldest() {
    Trace.reset();
    for (int i = 0; i < Trace.MAX + 5; i++) Trace.add("e" + i);
    String l = Trace.lines();
    assertEquals(Trace.MAX, Trace.size());
    assertTrue("the oldest five are gone", l.indexOf("e0 ") < 0 && l.indexOf("e4 ") < 0);
    assertTrue("the newest is there", l.indexOf("e" + (Trace.MAX + 4)) >= 0);
    assertTrue("and the order still reads forward", l.indexOf("e5 ") < l.indexOf("e6 "));
  }

  @Test public void aNewChannelStartsAnEmptyList() {
    Trace.reset();
    Trace.add("open live");
    Trace.reset();
    assertEquals(0, Trace.size());
    assertEquals("", Trace.lines());
  }

  @Test public void anEmptyLabelIsIgnored() {
    Trace.reset();
    Trace.add("");
    Trace.add(null);
    assertEquals(0, Trace.size());
  }
}
