package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The instrument: the marks produce one readable line, show what has happened so far, and cost nothing to take.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ZapLineTest {
  @Test public void theLineShowsTheSplitAndTheTotal() throws Exception {
    Zap.begin();
    Thread.sleep(5); Zap.mark(Zap.READ_A);
    Thread.sleep(20); Zap.mark(Zap.READ_B);
    Thread.sleep(15); Zap.mark(Zap.ENGINE);
    Thread.sleep(10); Zap.mark(Zap.CONNECT);
    Thread.sleep(30); Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("ZAPLINE \"" + l + "\"");
    org.junit.Assert.assertTrue("read shown", l.contains("read"));
    org.junit.Assert.assertTrue("the last start is shown and named", l.contains("last start"));
    org.junit.Assert.assertTrue("engine shown", l.contains("engine"));
    org.junit.Assert.assertTrue("no negative segment", !l.contains("-"));
  }

  @Test public void beforeAnythingHappensItSaysSoInsteadOfLying() {
    Zap.begin();
    String l = Zap.line();
    System.out.println("ZAPLINE empty \"" + l + "\"");
    org.junit.Assert.assertTrue(l.startsWith("ZAP"));
  }

  @Test public void aMarkCostsNothingMeasurable() {
    Zap.begin();
    long t0 = System.nanoTime();
    for (int i = 0; i < 100000; i++) { Zap.at[0] = 0; Zap.mark(Zap.READ_A); }
    double per = (System.nanoTime() - t0) / 100000.0;
    System.out.println("ZAPLINE per mark = " + per + " ns");
    org.junit.Assert.assertTrue("a mark is tens of nanoseconds, not microseconds: " + per + " ns", per < 2000);
  }

  @Test public void theTotalFreezesAtTheFirstFrame() throws Exception {
    Zap.begin();
    Thread.sleep(10); Zap.mark(Zap.CONNECT);
    Thread.sleep(20); Zap.mark(Zap.BYTES);
    Thread.sleep(30); Zap.mark(Zap.FRAME);
    String first = Zap.line();
    Thread.sleep(60);                       // the channel keeps playing
    String later = Zap.line();
    System.out.println("ZAPLINE frozen \"" + first + "\" then \"" + later + "\"");
    org.junit.Assert.assertEquals("the total must not keep counting while the channel plays", first, later);
    org.junit.Assert.assertTrue("bytes are split out", first.contains("bytes"));
  }

  @Test public void theWaitBeforeTheZapIsShownOnceAsScreen() throws Exception {
    Zap.tapNew();                 // a press first: the screen time only belongs to a zap that has one
    Thread.sleep(10);
    Zap.screen();
    Thread.sleep(20);
    Zap.begin();
    Zap.mark(Zap.CONNECT); Zap.mark(Zap.BYTES); Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("ZAPLINE screen \"" + l + "\"");
    org.junit.Assert.assertTrue("the open time is labelled as elapsed, in seconds", l.contains("open "));
    org.junit.Assert.assertTrue("and reads in seconds, not milliseconds", l.contains(" s  "));
  }

  // His panel printed "screen to ask 32810 ms" and "open 32.8 s" next to a picture of 5273 ms: a reused player screen
  // kept an old screenAt, and the two fields measured the age of that screen instead of a step of the zap.
  // His film panel read "pick to engine 61194 ms" while the picture was playing: the previous zap never reached a
  // picture, so it never completed, so the next press inherited its marks. A new screen must start them clean.
  @Test public void aNewScreenClearsTheWaitMarksOfTheZapBeforeIt() throws Exception {
    Zap.tapNew();
    Zap.mark(Zap.URL_A); Thread.sleep(5); Zap.mark(Zap.URL_B); Thread.sleep(5); Zap.mark(Zap.PICK);
    Thread.sleep(30);
    Zap.screen();                       // the player screen is created for the next press
    Zap.begin();                        // and the engine is asked for it
    Zap.mark(Zap.CONNECT); Zap.mark(Zap.BYTES); Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("ZAPLINE after a new screen \"" + l + "\"");
    org.junit.Assert.assertFalse("no pick-to-engine time carried over from the zap before: " + l, l.contains("pick to engine"));
    org.junit.Assert.assertFalse("and no stale ask either: " + l, l.contains("ask to pick"));
  }

  @Test public void aScreenOlderThanThePressIsNotPartOfThisZap() throws Exception {
    Zap.screen();
    Thread.sleep(60);             // a screen that was created well before he pressed
    Zap.tapNew();
    Thread.sleep(10);
    Zap.begin();
    Zap.mark(Zap.CONNECT); Zap.mark(Zap.BYTES); Zap.mark(Zap.FRAME);
    String l = Zap.line();
    System.out.println("ZAPLINE stale screen \"" + l + "\"");
    org.junit.Assert.assertFalse("no open time from a screen that predates the press: " + l, l.contains("open "));
    org.junit.Assert.assertFalse("and no screen to ask either: " + l, l.contains("screen to ask"));
  }
}
