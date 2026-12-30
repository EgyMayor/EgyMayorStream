package com.egymayor.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;

/**
 * The upgrade case: a line already on disk from a build that wrote before the fix. The export is a copy of those files,
 * so scrubbing only on write leaves every older line dirty for anyone who upgraded rather than installed fresh.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ExportUpgradeTest {
  static final String HOST = "myhost.example";
  static final String DIRTY = "2026-12-20T21:00:00.000Z screen=Player engine error java.io.IOException: unable to connect to "
      + "http://" + HOST + ":2095/live/USERNAME/PASSWORD/1234.ts\n";

  private static File logFile() {
    File dir = new File(RuntimeEnvironment.getApplication().getFilesDir(), "reports");
    dir.mkdirs();
    return new File(dir, "current.log");
  }

  @Test public void aLineAlreadyOnDiskIsCleanedByTheExport() throws Exception {
    ReportLog.init(RuntimeEnvironment.getApplication());
    // The report's directory is a static set once for the whole process, by whichever test initialised it first, so a
    // suite run could read one application's file while this test writes into another's. This test is about the export
    // reading the file it wrote, so it points the report at its own application's directory and stops depending on order.
    java.io.File reports = new java.io.File(RuntimeEnvironment.getApplication().getFilesDir(), "reports");
    reports.mkdirs();
    ReportLog.dir = reports;
    // written straight into the file, the way the build before the fix left it: no logger, no scrub
    try (FileOutputStream out = new FileOutputStream(logFile(), true)) { out.write(DIRTY.getBytes("UTF-8")); }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ReportLog.snapshot(out);
    String text = out.toString("UTF-8");
    assertTrue("the host is still named: " + text, text.contains(HOST + ":2095"));
    for (String bad : new String[]{"USERNAME", "PASSWORD", "/live/", "1234.ts"}) {
      assertFalse("the export must not carry " + bad, text.contains(bad));
    }
    assertTrue("and the ordinary words survive", text.contains("unable to connect to"));
  }

  @Test public void theStoredLogIsNotDeletedOrRewritten() throws Exception {
    ReportLog.init(RuntimeEnvironment.getApplication());
    File f = logFile();
    long before = f.length();
    try (FileOutputStream out = new FileOutputStream(f, true)) { out.write(DIRTY.getBytes("UTF-8")); }
    long after = f.length();
    ByteArrayOutputStream sink = new ByteArrayOutputStream();
    ReportLog.snapshot(sink);
    assertTrue("the log grew and was left alone", after > before);
    assertTrue("the stored file still holds what was written", f.length() == after);
  }
}
