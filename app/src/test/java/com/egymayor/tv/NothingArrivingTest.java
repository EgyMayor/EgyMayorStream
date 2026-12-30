package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The panel names a connection that produced nothing as what it is, and does not call it buffering. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class NothingArrivingTest {
  @Test public void zeroBytesForSeventeenSecondsIsNotBuffering() {
    String s = Eng.nothingArriving(0, 17_000);
    assertNotNull("it says something", s);
    assertTrue("it names the state", s.startsWith("NOTHING ARRIVING"));
    assertTrue("with the time it has been waiting", s.contains("17 s"));
    assertTrue("and the one thing he can do", s.contains("Player > Built-in"));
  }

  @Test public void theFirstSecondsAreNotCalledDead() {
    assertNull("under six seconds it is still a start", Eng.nothingArriving(0, 5_000));
  }

  @Test public void aFilmIsToldTheWayOutThatFitsAFilm() {
    String s = Eng.nothingArriving(0, 20_000, false);
    assertNotNull(s);
    assertTrue("the film's own way out", s.contains("Player menu"));
    assertTrue("not the channel's", !s.contains("this channel played on Built-in"));
  }

  @Test public void bytesOnTheWireMeanItIsBuffering() {
    assertNull("a byte read is not nothing arriving", Eng.nothingArriving(1, 30_000));
  }
}
