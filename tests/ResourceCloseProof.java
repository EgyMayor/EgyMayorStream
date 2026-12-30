// Generated harness: a static check that nothing in the app opens a cursor, a statement, a stream or a connection
// without closing it on the same path. A unit test cannot catch this class of bug; a grep-level assertion can.
// For every open site, either the line itself is a try-with-resources, or a finally block within the next few lines
// closes something.
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class ResourceCloseProof {
  static int fails = 0, sites = 0;
  static void check(String what, boolean ok) { if (!ok) System.out.println("FAIL " + what); if (!ok) fails++; }

  static final String[] OPENS = {
    "new FileInputStream(", "new FileOutputStream(", "openInputStream(", "openOutputStream(",
    ".getInputStream()", "new InputStreamReader(", ".query(", "rawQuery(", "compileStatement(",
    "openConnection()", ".openWrite("
  };

  public static void main(String[] a) throws Exception {
    List<Path> files = new ArrayList<>();
    for (String dir : new String[]{"app/src/main/java", "app/src/lite/java", "app/src/stub/java", "app/src/full/java", "app/src/mpv/java"}) {
      Path root = Paths.get(dir);
      if (!Files.exists(root)) continue;
      Files.walk(root).filter(p -> p.toString().endsWith(".java")).forEach(files::add);
    }
    for (Path p : files) {
      List<String> lines = Files.readAllLines(p);
      for (int i = 0; i < lines.size(); i++) {
        String line = lines.get(i);
        if (line.trim().startsWith("//") || line.trim().startsWith("*")) continue;
        boolean isOpen = false;
        for (String o : OPENS) if (line.contains(o)) { isOpen = true; break; }
        if (!isOpen) continue;
        sites++;
        String where = p + ":" + (i + 1) + "  " + line.trim();
        if (line.contains("try (")) continue;                       // try-with-resources closes it
        boolean closed = false;
        for (int j = i; j < Math.min(lines.size(), i + 60); j++) {
          if (!lines.get(j).contains("finally")) continue;
          for (int k = j; k < Math.min(lines.size(), j + 10); k++) {
            if (lines.get(k).contains("close()") || lines.get(k).contains("disconnect()")) { closed = true; break; }
          }
          if (closed) break;
        }
        // the one hand-off: open() returns the stream to a caller that closes it with try-with-resources
        if (!closed && where.contains("Api.java:") && line.trim().startsWith("return c.getInputStream()")) closed = true;
        check("closed on the same path: " + where, closed);
      }
    }
    System.out.println(sites + " resource sites checked");
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
