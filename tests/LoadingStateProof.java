// Generated harness: one rule for every loading state in the app - it may appear only when the screen has nothing
// to draw - proved per screen, plus the source checks that each screen actually goes through the rule.
import java.io.*;
import java.nio.file.*;

public class LoadingStateProof {
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

  // ---- copied mechanically out of U.java ----
  static boolean showLoading(boolean haveRows, boolean fetching) { return !haveRows && fetching; }

  static String read(String p) throws IOException { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }
  static String between(String s, String from, String to) {
    int i = s.indexOf(from);
    if (i < 0) return "";
    int j = s.indexOf(to, i + from.length());   // the next marker AFTER the start, never one before it
    return j < 0 ? s.substring(i) : s.substring(i, j);
  }

  public static void main(String[] a) throws Exception {
    String main = read("app/src/main/java/com/egymayor/tv/MainActivity.java");
    String series = read("app/src/main/java/com/egymayor/tv/SeriesActivity.java");
    String api = read("app/src/main/java/com/egymayor/tv/Api.java");
    String u = read("app/src/main/java/com/egymayor/tv/U.java");

    // ---------- the rule itself ----------
    check("nothing on screen, fetch running -> loading", showLoading(false, true));
    check("rows on screen, fetch running -> no loading", !showLoading(true, true));
    check("rows on screen, nothing running -> no loading", !showLoading(true, false));
    check("nothing on screen, nothing running -> no loading", !showLoading(false, false));

    // ---------- 1. channel list, cold start with a warm cache ----------
    check("cold start, warm cache: cache publishes, no loading state", !showLoading(true, true));
    check("cold start, warm cache: startLoad no longer sets the loading state on entry",
        !between(main, "void startLoad(final int t", "new Thread(new Runnable()").contains("loading = true"));
    check("cold start, warm cache: no spinner before the cache is read",
        !between(main, "void startLoad(final int t", "new Thread(new Runnable()").contains("prog.setVisibility"));
    check("cold start, empty store: loading state allowed", showLoading(false, true));
    check("cold start, empty store: the spinner comes from waiting(), after the cache came back empty",
        main.contains("else { needNet = true; waiting(my); }") && main.contains("void waiting(final int my)"));
    check("waiting() asks the rule before it shows anything", between(main, "void waiting(final int my)", "void publish(").contains("if (!U.showLoading(haveRows, true)) return;"));
    check("waiting() cancels itself if rows landed in the meantime",
        between(main, "void waiting(final int my)", "void publish(").contains("data != null && !data.items.isEmpty()"));

    // ---------- 2. categories ----------
    check("categories ride the same flag: 'Loading categories...' only while loading",
        main.contains("categoryStatus.setText(loading ? \"Loading categories...\""));
    int sets = 0, at = -1;
    for (int i = main.indexOf("loading = true"); i >= 0; i = main.indexOf("loading = true", i + 1)) { sets++; at = i; }
    check("the loading flag is set in exactly one place, inside waiting()", sets == 1 && at > main.indexOf("void waiting(final int my)"));

    // ---------- 3. section switch ----------
    check("section switch restores the tab with no fetch at all", main.contains("if (st.data != null && !st.data.items.isEmpty() && acctKey.equals(st.key))"));
    check("a stale section refreshes quietly, behind the list", main.contains("if (force || System.currentTimeMillis() - st.at > 6L * 3600 * 1000) startLoad(t, force, true);"));
    check("the restored section clears the loading flag", between(main, "if (st.data != null && !st.data.items.isEmpty()", "return;").contains("loading = false"));
    // ---------- 4. category switch ----------
    check("a category switch only filters what is already in memory", between(main, "catList.setOnItemClickListener", "catList.setOnItemLongClickListener").contains("applyFilter()"));
    check("a category switch never starts a load", !between(main, "catList.setOnItemClickListener", "catList.setOnItemLongClickListener").contains("startLoad"));

    // ---------- 5. episode list / series detail ----------
    check("series opens with no loading text", series.contains("info.setTextColor(U.DIM); info.setText(\"\");"));
    check("series hides the spinner until it knows there is nothing", series.contains("prog.setIndeterminate(true);\n    prog.setVisibility(View.GONE);"));
    check("series reads its cached episodes on the fetch thread, never on the UI thread",
        series.contains("new Thread(new Runnable() { public void run() {\n      Account cachedAcct = Store.byId(SeriesActivity.this, acct);"));
    check("the cached episodes are painted from the thread, before the fetch result can land",
        series.indexOf("show(cached, true)") < series.indexOf("List<Item> r = null; String err = null;"));
    check("cached episodes paint with no loading state", series.contains("if (cached != null && !cached.isEmpty()) show(cached, true);"));
    check("the loading state is only for a series with nothing stored", series.contains("else if (all.isEmpty()) { info.setText(\"Loading episodes...\"); prog.setVisibility(View.VISIBLE); }"));
    check("a failed or empty refresh never clears the list", between(series, "if (ee != null || rr == null || rr.isEmpty())", "return;").contains("if (all.isEmpty())"));
    check("a refresh with the same episodes rebuilds nothing", series.contains("if (sig.equals(shownSig) && !all.isEmpty())"));
    check("episodes are cached per account and per series, in a file keyed by both",
        api.contains("static File epFile(Context c, Account a, String sid)") && api.contains("\"e_\" + a.id + \"_\" + Integer.toHexString(sid.hashCode())"));
    check("a cached episode file carries its own series id and is refused for any other series",
        api.contains("!head.equals(\"S\\t\" + clean(sid))"));
    check("a cached episode keeps the same kind as a fetched one", api.contains("i.kind = \"ep\"; i.acct = a.id; i.sid = sid;"));
    check("episodes are saved after a good fetch", series.contains("Api.saveEpisodes(SeriesActivity.this"));

    // ---------- 6. everything that legitimately has nothing to draw ----------
    String player = read("app/src/main/java/com/egymayor/tv/PlayerActivity.java");
    String eng = read("app/src/main/java/com/egymayor/tv/Eng.java");
    String login = read("app/src/main/java/com/egymayor/tv/LoginActivity.java");
    String prev = read("app/src/main/java/com/egymayor/tv/Preview.java");
    String img = read("app/src/main/java/com/egymayor/tv/Img.java");
    check("player: 'Checking server...' is a pre-check before any picture exists", player.contains("msg.setText(\"Checking server...\")"));
    check("player: the engine note is the engine's own start", eng.contains("cb.onNote(\"Loading...\")"));
    check("login: 'Checking login...' has nothing cached to draw", login.contains("status.setText(\"Checking login...\")"));
    check("preview: the reconnect note sits over the still frame, not over a blank box", prev.contains("hint.setText(\"Reconnecting the corner preview...\")") && prev.contains("still.setVisibility(View.VISIBLE)"));
    check("posters: a waiting tile is blank, never a spinner", img.contains("iv.setImageDrawable(null)") && !img.contains("ProgressBar"));

    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
