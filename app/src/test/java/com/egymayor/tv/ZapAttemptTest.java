package com.egymayor.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * Two decisions the panel and the reconnect path depend on. His INFO panel read "pick to engine 355547 ms" on a channel
 * that had been playing: the number was the age of an old press, carried into a reconnect that never had a press of its
 * own.
 */
public class ZapAttemptTest {
  @Test public void theFirstStartAfterAPressKeepsThatPress() {
    Zap.tapNew();
    long press = Zap.at[Zap.PICK];
    assertNotEquals(0L, press);
    Zap.begin();
    assertEquals("the press belongs to this attempt", press, Zap.at[Zap.PICK]);
  }

  @Test public void anAttemptThatNeverReachedAPictureHandsNoMarksOn() {
    Zap.tapNew();
    Zap.begin();                       // the first attempt starts and never marks a frame
    assertNotEquals(0L, Zap.at[Zap.PICK]);
    Zap.begin();                       // the automatic reconnect: no press of its own
    assertEquals("a reconnect is measured only within itself", 0L, Zap.at[Zap.PICK]);
    assertEquals(0L, Zap.at[Zap.URL_A]);
    assertEquals(0L, Zap.at[Zap.URL_B]);
  }

  @Test public void aFinishedZapIsNotCarriedEither() {
    Zap.tapNew();
    Zap.begin();
    Zap.mark(Zap.FRAME);               // the picture came: this zap is done
    Zap.begin();                       // a later start
    assertEquals(0L, Zap.at[Zap.PICK]);
  }

  @Test public void aLiveChannelThatPlayedKeepsItsReconnects() {
    assertTrue("played, then dropped again before the picture came back", PlayerActivity.liveRetryAllowed(false, true, 0));
    assertTrue("still playing at this start", PlayerActivity.liveRetryAllowed(true, false, 2));
    assertFalse("never played at all: it gets no reconnects", PlayerActivity.liveRetryAllowed(false, false, 0));
    assertFalse("three already used", PlayerActivity.liveRetryAllowed(true, true, 3));
  }
}
