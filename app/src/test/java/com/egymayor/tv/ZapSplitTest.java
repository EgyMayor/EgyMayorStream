package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// Where the zap time goes on the harness. The pre-read and the engine construction are measurable here; the player's own
// connection and its first frame need a device, because MediaPlayer/Media3 do not run under Robolectric.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ZapSplitTest {
  @Test public void theSplitBeforeThePlayerIsAsked() throws Exception {
    for (int round = 0; round < 3; round++) {
      SniffCostTest.Srv s = new SniffCostTest.Srv(0, 4096, 0);
      try {
        String url = "http://127.0.0.1:" + s.port() + "/live/p/1.ts";
        long t0 = System.nanoTime();
        String mime = ExoEng.sniffMime(url, true);
        long tPre = (System.nanoTime() - t0) / 1000000;
        long t1 = System.nanoTime();
        BuiltinEng e = new BuiltinEng(RuntimeEnvironment.getApplication());
        long tEng = (System.nanoTime() - t1) / 1000000;
        long t2 = System.nanoTime();
        e.release();
        long tRel = (System.nanoTime() - t2) / 1000000;
        System.out.println("ZAP round=" + round + " preread=" + tPre + "ms engine_new=" + tEng + "ms release=" + tRel + "ms mime=" + mime);
      } finally { s.close(); }
    }
  }
}
