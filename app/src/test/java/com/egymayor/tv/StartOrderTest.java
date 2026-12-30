package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The start order: the stream is asked for before the side panel exists, and the total in the ZAP line starts when the
// screen was created rather than when the request was made.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class StartOrderTest {
  @Test public void theTotalStartsAtTheScreenWhenItCameFirst() {
    Zap.screen();
    long screenAt = Zap.screenAt;
    org.junit.Assert.assertTrue("the screen time is recorded", screenAt > 0);
    Zap.begin();
    org.junit.Assert.assertTrue("the zap began at or after the screen", Zap.begin >= screenAt);
    Zap.mark(Zap.READ_A); Zap.mark(Zap.READ_B); Zap.mark(Zap.ENGINE); Zap.mark(Zap.CONNECT); Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("STARTORDER \"" + l + "\"");
    org.junit.Assert.assertTrue("the line still reads as a split", l.contains("read") && l.contains("last start"));
  }

  @Test public void aLaterZapOnTheSameScreenMeasuresItself() throws Exception {
    Zap.screen();
    Thread.sleep(5);
    Zap.begin();
    long begin = Zap.begin;
    org.junit.Assert.assertTrue("begin is after the screen", begin >= Zap.screenAt);
    Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("STARTORDER second \"" + l + "\"");
    org.junit.Assert.assertTrue("the last start is named", l.contains("last start"));
  }
}
