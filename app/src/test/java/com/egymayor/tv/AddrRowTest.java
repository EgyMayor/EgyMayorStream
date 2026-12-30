package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The address list he asked for: milliseconds beside each address, "failed" when one does not answer, fastest first.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class AddrRowTest {
  // A row's answer only counts when it came from the account's own login: the tests build login answers, because that
  // is the only kind the dialog may show.
  static Servers.Addr a(int state, boolean alive, long ms) {
    Servers.Addr r = new Servers.Addr(state, alive, ms, System.currentTimeMillis());
    r.login = true;
    return r;
  }

  @Test public void aTimeReadsInMilliseconds() {
    org.junit.Assert.assertEquals("412 ms", Servers.msText(412));
    org.junit.Assert.assertEquals("1530 ms", Servers.msText(1530));
    org.junit.Assert.assertEquals("nothing measured prints nothing", "", Servers.msText(0));
  }
  @Test public void fastestAnswersFirst() {
    Servers.Addr fast = a(Servers.PORTAL, true, 90), slow = a(Servers.PORTAL, true, 800);
    org.junit.Assert.assertTrue(Servers.compareAddrs(fast, slow) < 0);
    org.junit.Assert.assertTrue(Servers.compareAddrs(slow, fast) > 0);
  }
  @Test public void anAnswerWithoutALoginNeverOrdersTheList() {
    // A host answer is not a working address: it must never sort ahead of one that logged in, whatever its time.
    Servers.Addr host = new Servers.Addr(Servers.UNKNOWN, true, 120, System.currentTimeMillis());
    Servers.Addr proven = a(Servers.PORTAL, true, 900);
    org.junit.Assert.assertTrue("the proven address leads", Servers.compareAddrs(proven, host) < 0);
  }
  @Test public void aDeadVerdictNeverLeads() {
    Servers.Addr dead = a(Servers.NOT_PORTAL, true, 5), ok = a(Servers.PORTAL, true, 900);
    org.junit.Assert.assertTrue("a fast refusal is still not the fastest URL", Servers.compareAddrs(ok, dead) < 0);
  }
  @Test public void equalOrUnknownKeepsTheFilesOrder() {
    org.junit.Assert.assertEquals(0, Servers.compareAddrs(null, null));
    org.junit.Assert.assertEquals(0, Servers.compareAddrs(a(Servers.UNKNOWN, false, 0), a(Servers.UNKNOWN, false, 0)));
  }
}
