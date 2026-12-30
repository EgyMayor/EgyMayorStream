package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The wait before the stream work, printed so a slow zap is readable: his press to the screen, the screen to the ask,
// the ask itself, and the ask to the engine starting.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ZapWaitTest {
  @Test public void everyPhaseBeforeTheStreamIsOnTheLine() throws Exception {
    Zap.tapNew();
    Thread.sleep(30);
    Zap.screen();                       // the player screen appeared
    Thread.sleep(20);
    Zap.mark(Zap.URL_A);                // the address is asked for
    Thread.sleep(40);
    Zap.mark(Zap.URL_B);                // and answered
    Thread.sleep(10);
    Zap.begin();                        // the engine starts
    Zap.mark(Zap.CONNECT); Zap.mark(Zap.BYTES); Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("ZAPWAIT \"" + l + "\"");
    org.junit.Assert.assertTrue("the press to the screen", l.contains("tap to screen"));
    org.junit.Assert.assertTrue("the screen to the ask", l.contains("screen to ask"));
    org.junit.Assert.assertTrue("the ask itself", l.contains("ask "));
    org.junit.Assert.assertTrue("the ask to the engine", l.contains("ask to engine"));
    org.junit.Assert.assertTrue("and the picture figure still leads", l.startsWith("ZAP picture "));
  }
  @Test public void theWaitBeforeTheStreamNeverCountsAsASegmentOfIt() throws Exception {
    Zap.tapNew(); Thread.sleep(50); Zap.screen(); Thread.sleep(50); Zap.begin();
    Zap.mark(Zap.CONNECT); Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("ZAPWAIT short \"" + l + "\"");
    org.junit.Assert.assertTrue("no negative numbers anywhere", !l.contains("-"));
  }
}
