package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The figure he judges us by: the first picture drawn, counted from his press. Not from the request, not from
// onPrepared, not from the first byte.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PictureTapTest {
  @Test public void thePictureIsCountedFromTheTap() throws Exception {
    Zap.tapNew();
    long tap = Zap.tapAt;
    Thread.sleep(30);
    Zap.screen();
    Zap.begin();
    Thread.sleep(20);
    Zap.mark(Zap.CONNECT); Zap.mark(Zap.BYTES);
    Thread.sleep(40);
    Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("PICTURE \"" + l + "\"");
    org.junit.Assert.assertTrue("the picture figure leads the line", l.contains("picture "));
    long shown = Zap.at[Zap.FRAME] - tap;
    org.junit.Assert.assertTrue("and it is the whole wait from the press", shown >= 80);
    org.junit.Assert.assertTrue("it carries the open before the zap too, not just the request", shown > Zap.at[Zap.FRAME] - Zap.begin);
  }

  @Test public void aSecondPressWhileStillWaitingIsTheSameZap() throws Exception {
    Zap.tapNew();
    long first = Zap.tapAt;
    Thread.sleep(10);
    Zap.tap();                       // a repeat press before any picture: the same zap, same start
    org.junit.Assert.assertEquals("the first press owns the measurement", first, Zap.tapAt);
  }

  @Test public void aPressAfterAPictureStartsANewZap() throws Exception {
    Zap.tapNew();
    Zap.begin(); Zap.mark(Zap.FRAME);
    Thread.sleep(5);
    Zap.tap();
    org.junit.Assert.assertTrue("a press after a picture is a new zap", Zap.tapAt > Zap.begin);
  }
}
