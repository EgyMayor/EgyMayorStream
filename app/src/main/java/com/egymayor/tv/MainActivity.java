package com.egymayor.tv;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends BaseActivity {
  static final String[] TYPES = {"live", "movie", "series"};
  static final String[] LABELS = {"Live", "Movies", "Series"};
  static final String RES = "\u0001resume", FAV = "\u0001fav", LREC = "\u0001lrec";
  int tab = 0;
  // Back's ladder, stepped by the app: 0 = the item list, 1 = the category column, 2 = the tab bar, then out.
  // Reading it back from focus let a drifting pointer undo a step, so Back repeated itself instead of closing.
  int navStage = 0;
  Data data;
  long dataAt;                    // when the catalogue on screen was last known fresh (cache hit or network)
  // One entry per section, kept in memory once that section has been loaded. Switching back to a section renders
  // from here at once, at the same category and the same scroll position, instead of blanking and re-fetching.
  // These hold the very catalogue object that section already had, not a second copy of it.
  static class TabState { Data data; String selId; int pos, top, srcCount; Set<String> favKeys; String query, catQuery; long at, used; String key; Derived dv; int seq = -1; }
  // What a section worked out about the catalogue: the visible items, the per-category counts, the category rows and
  // the signature they were built from. Kept per tab, so a switch back to a section reuses them instead of walking
  // every item of the catalogue again. The objects move to the tab that built them: no list is ever shared.
  static final class Derived {
    List<Item> vis; Map<String, Integer> cnt; Set<String> known; List<Cat> cats; String catSig = "";
    // the rows themselves, and the signature they were built from: without these a switch back had to walk the
    // whole catalogue again to rebuild the list it had already built once
    List<Item> shownSrc; int[] shownIdx; int[] liveNo; String selSig = "";
  }
  final TabState[] tstate = new TabState[]{new TabState(), new TabState(), new TabState()};
  String headerAccountKey, headerActive;
  long headerOrderRevision = -1;
  java.util.List<Account> headerAccounts = Collections.emptyList();
  void invalidateAccountHeader() { headerAccountKey = null; }
  String accountContext() {
    String active = Store.activeId(this);
    long revision = Store.accountRevision(this);
    long orderRevision = Store.accountOrderRevision(this);
    if (headerAccountKey == null || !headerAccountKey.equals(active + "|" + revision) || headerOrderRevision != orderRevision) {
      headerOrderRevision=orderRevision;
      headerActive = active; headerAccounts = Store.accounts(this);
      headerAccountKey = active + "|" + Store.accountRevision(this);
      acctNames.clear();
      for (Account a : headerAccounts) acctNames.put(a.id, a.name == null ? "" : a.name);
      allMode = Store.ALL.equals(active) && headerAccounts.size() >= 2;
      setAccountLabel();
    }
    return headerAccountKey;
  }
  /** The key of the row that is selected now, or "" when nothing is. */
  String selectedRowKey() {
    try {
      if (lv() == null) return "";
      int p = lv().getSelectedItemPosition();
      if (p < 0 || p >= shown.size()) return "";
      return Store.key(shown.get(p));
    } catch (Throwable t) { return ""; }
  }
  /**
   * Put the list back where he left it: the category, then the row itself, found by what it is rather than by its
   * position, because a refresh can reorder or renumber the list under him. Nothing is invented: a category that no
   * longer exists is left alone, and a row that is gone keeps the list where it is.
   */
  void restoreSelection(String cat, String rowKey) {
    try {
      if (search.getText().length() > 0) return;              // a search is its own list, with its own results
      if (cat != null && cat.length() > 0 && (selId == null || selId.length() == 0)) {
        for (Cat c : cats) if (cat.equals(c.id)) { selId = cat; refreshCatView(); applyFilter(); break; }
      }
      if (rowKey == null || rowKey.length() == 0 || lv() == null) return;
      for (int i = 0; i < shown.size(); i++) {
        if (rowKey.equals(Store.key(shown.get(i)))) { U.keepSelected(lv(), i); return; }
      }
    } catch (Throwable ignored) { }
  }
  boolean quietLoad;              // a refresh behind content that is already on screen: no spinner, no blanking
  // The rows on screen are an index into one backing list, not a second copy of the catalogue: on a large
  // catalogue the filtered list was a full extra array of the same items, rebuilt on every filter pass.
  List<Item> shownSrc = Collections.emptyList();
  int[] shownIdx = new int[0];
  final List<Item> shown = new AbstractList<Item>() {
    @Override public Item get(int i) { return shownSrc.get(shownIdx[i]); }
    @Override public int size() { return shownIdx.length; }
  };
  void setShown(List<Item> src, int[] idx) { shownSrc = src == null ? Collections.<Item>emptyList() : src; shownIdx = idx == null ? new int[0] : idx; }
  void clearShown() { shownSrc = Collections.emptyList(); shownIdx = new int[0]; }
  List<Cat> cats = new ArrayList<>();
  TextView banner;
  final Set<String> announced = new HashSet<>();   // failing accounts already announced (no repeat banner)
  static boolean startChecked = false;
  List<Cat> catsView = new ArrayList<>();   // cats after the category search box
  EditText catSearch;
  LinearLayout catCol;
  String selId = null; // null = default choice, "" = All, RES = resume
  int catSel = 0;
  String loadedFor = "";
  Button[] tabs = new Button[3];
  Button acctBtn;
  EditText search;
  FieldSuffix suffix;             // the one inline slot at the right end of the search field
  boolean refreshFailed, loading; // what that slot says when there is no count to show
  int srcCount;                   // how many rows the current search ran over
  ListView list, catList;
  GridView grid;
  Button viewBtn, sizeBtn;
  View[] catalogueActions = new View[0];
  TabState beforeQuran;
  LinearLayout mainRoot;
  LinearLayout row1;                       // the header row: tabs and every action button
  android.widget.HorizontalScrollView hrow; // its scroller, so a narrow panel can reach every button
  boolean initialContentFocus;
  static final String[] SZ = {"S", "M", "L"};
  static final int[] LISTH = {64, 96, 132}, GRIDW = {100, 140, 190};
  static final String[] VIEW_KEYS = {"grid_live", "grid_movies", "grid_series"};
  // The old shared value cannot tell us which tab the user meant. Leave it unread and start with tab defaults.
  boolean gridMode() { return Store.sp(this).getBoolean(VIEW_KEYS[tab], tab != 0); }
  // Columns is the only card-size control: the count he picks is the count across, and the card width follows from
  // the pane. Preserve an explicit saved count; Movies and Series default to six, Live remains adaptive if Grid is chosen.
  int cols() {
    int v = Store.sp(this).getInt("cols" + tab, 0);
    if (v >= 1 && v <= 10) return v;
    if (tab != 0) return 6;
    int listPx = paneWidthPx();
    int card = Math.max(U.dp(this, 72), Math.min(U.dp(this, 140), (int) ((long) listPx * U.dp(this, 140) / U.dp(this, 1335))));
    return Math.max(1, Math.min(10, listPx / Math.max(1, card)));
  }
  // A dense grid gets the preview column's share as well: at six columns and up the corner picture is worth less
  // than the cards, and on this box the list pane is only 243 dp with the preview taking its 30%.
  boolean denseGrid() {
    // reads the stored count, not cols(): cols() falls back to a default that is worked out from the pane width,
    // and the pane width is what asks this question. Asking cols() here was an endless loop.
    int v = Store.sp(this).getInt("cols" + tab, 0);
    return gridMode() && (v >= 6 || (tab != 0 && (v < 1 || v > 10)));
  }
  int paneWidthPx() {
    // The pane he actually has: the container the list and the grid sit in, measured after layout. The arithmetic
    // below is only the first-pass fallback, before anything has a width, and it is wrong by a card or more whenever
    // the header or the paddings differ from what it assumes - which is how a six column row ran off his screen.
    if (listWrap != null && listWrap.getWidth() > 0)
      return Math.max(1, listWrap.getWidth() - (grid == null ? 0 : grid.getPaddingLeft() + grid.getPaddingRight()));
    int screen = getResources().getDisplayMetrics().widthPixels;
    int pane = screen - U.dp(this, 12);
    // The preview keeps its column at every column count, one to ten: the grid fits inside what is left of the pane
    // instead of taking the preview's share. A dense grid used to swallow it, which left a sliver of the column
    // behind with nothing in it.
    int preview = tab == 0 ? 30 : 0;
    return pane * (100 - catWeight() - preview) / 100 - U.dp(this, 8);
  }
  // Card size follows the column count and nothing else: one or two columns read as large cards, three or four as
  // medium, five and up as small. The Size panel carries text size, not a second card size control.
  int cardScale() { int n = cols(); return n <= 2 ? 2 : n <= 4 ? 1 : 0; }
  AbsListView lv() { return gridMode() ? (AbsListView) grid : (AbsListView) list; }
  int lastGridMode = -1;   // which widget the adapters were last filled for
  void applyView() {
    boolean g = gridMode();
    int prevCol = colPx;
    // Show the new content view before hiding the old one. A pointer can change View while DPAD focus
    // is still in the content, so carry the focused item across if its view is about to disappear.
    AbsListView next = g ? grid : list, old = g ? list : grid;
    boolean moveFocus = old.hasFocus();
    int oldPos = old.getSelectedItemPosition();
    if (oldPos < 0) oldPos = old.getFirstVisiblePosition();
    next.setVisibility(View.VISIBLE);
    if (moveFocus) {
      if (!shown.isEmpty()) U.keepSelected(next, Math.max(0, Math.min(oldPos, shown.size() - 1)));
      if (!next.requestFocus() && tabs[tab] != null) tabs[tab].requestFocus();
    }
    old.setVisibility(View.GONE);
    colPx = gridColPx();
    int columns = Math.max(1, cols());
    if (grid.getNumColumns() != columns) grid.setNumColumns(columns);
    if (grid.getRequestedColumnWidth() != colPx) grid.setColumnWidth(colPx);
    if (viewBtn != null) viewBtn.setText(g ? "Grid" : "List");
    // The adapter is refilled only when what it holds actually changed: the widget, the card width or the poster
    // width. applyFilter has already filled it, so refilling it here replaced every row a second time on every
    // section switch, and threw away the row text the first pass had just built.
    boolean rowsDirty = lastGridMode != (g ? 1 : 0) || prevCol != colPx;
    lastGridMode = g ? 1 : 0;
    if (rowsDirty) notifyItemsChanged();
    applyPreviewPad();
  }
  LinearLayout srow;             // the second header line: category search and list search side by side
  static final int ACCT_MAX_DP = 95;   // kept for the record; the row is measured, not capped, now
  View hspacer;                  // the row's flexible cell: it holds no width of its own any more
  boolean acctShort;             // the account button is showing the short word because its own name cannot fit
  View catSearchWrap, listSearchWrap;
  // the strip under the search is gone: its job is done by the field's suffix slot
  FrameLayout prevCol;             // the preview's own column: always 30%, whether or not the box is showing
  LinearLayout prevIdle;           // what the reserved column shows when there is no picture in it
  TextView idleTitle, idleHint;
  boolean prevOn;
  // true from the moment the full-screen player is asked for until the main screen is back: while it is set the
  // column layout is frozen, so the preview column cannot collapse and the list cannot jump to full width in the
  // frames between the press and the player appearing
  boolean toPlayer;
  FrameLayout listWrap;          // holds list and grid; gets a bottom margin so the viewport ends above the preview
  Preview prev;
  int[] liveNo = new int[0];   // Live only: the channel number of each row, at the row's own position in the list the player gets
  final Map<String, String> acctNames = new HashMap<>(); // account id -> name, refreshed once per filter
  boolean allMode;                                       // All accounts is active and there is more than one account
  ProgressBar prog;
  LinearLayout loadWrap;           // the centred "loading" block: a spinner and a line of text, in the place the rows appear
  final TextView[] loadSteps = new TextView[3];   // the three named steps of an open: saved list, provider, the section
  Button loadRetry;                              // shown with a failure, hidden the rest of the time
  int waitStep;                                  // which of the three is running
  ProgressBar loadSpin;
  TextView loadText;
  String waitPhase="";
  String providerProgress="";
  Runnable refreshAfterPaint;
  int refreshPaintGeneration;
  volatile CatalogueTiming tabTiming;
  boolean timingFinal;
  Data timingTarget;
  private void armTimingDraw(){
    CatalogueTiming t=tabTiming;View v=lv();if(t==null||v==null||t.done())return;
    if(timingView==v&&timingListener!=null){v.invalidate();return;}
    removeTimingDraw();timingView=v;
    timingListener=()->{
      if(tabTiming!=t||closed||isDestroyed()||v!=lv())return;
      boolean rows=!shown.isEmpty()&&lv().getChildCount()>0;
      if(t.drawn(ReportLog.now(),rows,timingFinal&&!firstWindow&&(shown.isEmpty()||rows)))ReportLog.catalogueTiming(t);
      if(t.done())v.post(()->{if(tabTiming==t)removeTimingDraw();});
    };
    v.getViewTreeObserver().addOnDrawListener(timingListener);v.invalidate();
  }
  private View timingView;
  private android.view.ViewTreeObserver.OnDrawListener timingListener;
  private void removeTimingDraw(){if(timingView!=null&&timingListener!=null&&timingView.getViewTreeObserver().isAlive())timingView.getViewTreeObserver().removeOnDrawListener(timingListener);timingView=null;timingListener=null;}

  boolean firstWindow;

  final Map<String,List<Cat>> pendingCategories=new LinkedHashMap<>();
  Rows<Item> listAdapter, gridAdapter;
  // Only the widget on screen is filled. Both used to be, which copied the whole row list into an adapter for a
  // view that is GONE, on every filter pass and every section switch, on the UI thread.
  // What a press on a category does, from the remote or from the mouse: the same path the click listener used to hold
  // inline, kept as its own method so a test can open a category exactly the way he does.
  void openCategory(int pos) {
    if (pos < 0 || pos >= catsView.size()) return;
    navStage = 0;          // he went into a category, so Back starts again from the item list
    pendingPos = -1; selId = catsView.get(pos).id; catSel = Math.max(0, cats.indexOf(catsView.get(pos))); saveNav(0); catAdapter.replace(catsView);
    applyFilter(); lv().setSelection(0);
    if (!shown.isEmpty()) lv().requestFocus();
  }
  void notifyItemsChanged() {
    long t0 = ReportLog.now();
    String was = ReportLog.action;
    ReportLog.action = "rebuilding " + LABELS[tab] + " rows";
    try { notifyItemsChangedBody(); }
    finally {
      long ms = ReportLog.now() - t0;
      if (ms >= 50) ReportLog.note("list_rebuild ms=" + ms + " rows=" + shown.size() + " grid=" + gridMode() + " tab=" + tab);
      ReportLog.action = was;
    }
  }
  void notifyItemsChangedBody() {
    rowText.clear();
    final List<Item> src = shownSrc; final int[] idx = shownIdx;
    List<Item> view = snapshotRows(src,idx);
    if (gridMode()) { gridAdapter.replaceSnapshot(view); listAdapter.replaceSnapshot(Collections.<Item>emptyList()); }
    else { listAdapter.replaceSnapshot(view); gridAdapter.replaceSnapshot(Collections.<Item>emptyList()); }
    armTimingDraw();
  }
  static List<Item> snapshotRows(List<Item> src,int[] idx) {
    return new AbstractList<Item>() {
      @Override public Item get(int i) { return src.get(idx[i]); }
      @Override public int size() { return idx.length; }
    };
  }
  Rows<Cat> catAdapter;
  volatile int gen = 0;
  volatile int filterGen;
  volatile boolean closed;
  boolean activeGeneration(int token){return !closed&&token==gen;}
  static final int LARGE_ROWS = 12000;
  static final long TAB_CACHE_BYTES = 8L * 1024 * 1024;
  boolean memoryPressure() {
    Runtime r = Runtime.getRuntime();
    return r.totalMemory() - r.freeMemory() > r.maxMemory() * 7 / 10;
  }
  void trimTabCache(boolean dropAll) {
    long bytes=0;int keep=-1;boolean pressure=dropAll||memoryPressure();
    // Keep the immediately previous large tab, not whichever one has the smaller tab number.
    for(int i=0;i<tstate.length;i++)if(i!=tab && tstate[i].data!=null && tstate[i].data.items.size()>LARGE_ROWS && (keep<0||tstate[i].used>tstate[keep].used))keep=i;
    for(int i=0;i<tstate.length;i++){
      TabState st=tstate[i];
      if(i==tab||pressure){st.data=null;st.dv=null;continue;}
      if(st.data==null)continue;
      long weight=st.data.items instanceof PackedCatalogue?((PackedCatalogue)st.data.items).estimatedBytes():st.data.items instanceof AccountCatalogue?((AccountCatalogue)st.data.items).heapEstimate():st.data.items.size()*512L;
      if(st.dv!=null&&st.dv.shownIdx!=null)weight+=4L*st.dv.shownIdx.length;
      if((st.data.items.size()>LARGE_ROWS&&i!=keep)||bytes+weight>TAB_CACHE_BYTES){st.data=null;st.dv=null;}
      else bytes+=weight;
    }
  }
  // The width one grid card gets, in px. He picks the size; the card is then capped so three columns always fit the
  // list pane. On the TV the cap is far wider than the card, so the size he picked is what he gets; on a phone the
  // card shrinks and three columns fit where one fixed 140 dp card would not.
  int colPx;
  int lastPaneW = -1;   // the pane width the card width was last derived from
  int gridColPx() {
    // The count is his, so the width is the pane split by it, gaps taken out. There is no floor: a floor is what put
    // the row past the pane edge at six columns and beyond. If a count makes a card too narrow to read, that is a
    // choice to put to him, not something to solve by letting the row overflow.
    int listPx = paneWidthPx();
    int n = Math.max(1, cols());
    int gap = U.dp(this, 6);
    return Math.max(1, (listPx - gap * (n - 1)) / n);
  }
  Handler hd = new Handler(Looper.getMainLooper());
  Runnable filterRun = new Runnable() { public void run() { applyFilter(); } };
  final Runnable hideBanner = new Runnable() { public void run() { if (banner != null) banner.setVisibility(View.GONE); } };
  LinearLayout.LayoutParams cp;
  Map<String, String> catNames = new HashMap<>();
  // The current tab gets the blue selection tint, independent of the remote's focus ring.
  void refreshTabs() {
    for (int i = 0; i < 3; i++) U.mark(tabs[i], !quranMode && i == tab);
    if (quranTab != null) U.mark(quranTab, quranMode);
  }
  // The Quran tab is a mode of this screen, not a fourth catalogue section: the header stays, the catalogue panes and
  // their two search boxes and the section actions step aside, and the Quran view takes their place.
  void ensureQuran() {
    if (quran != null) return;
    quran = new QuranScreen(this);
    if (quranHost != null) { quranHost.addView(quran.view(), new LinearLayout.LayoutParams(-1, -1)); quranHost.setVisibility(View.VISIBLE); }
  }
  void enterQuran() {
    ensureQuran();
    if (quran == null || quranMode) return;
    beforeQuran = new TabState(); captureTabPosition(beforeQuran);
    quranMode = true;
    CrashReport.screen("Quran");
    if (prev != null && prev.isShowing()) prev.stop();
    applyReadout();
    try { Store.sp(this).edit().putBoolean("quranMode", true).apply(); } catch (Throwable ignored) { }
    qPanes.setVisibility(View.GONE);
    srow.setVisibility(View.GONE);
    if (hrow2 != null) hrow2.setVisibility(View.GONE);
    for (View action : catalogueActions) action.setVisibility(View.GONE);
    quran.show();
    refreshTabs();
    if (mainRoot != null && !mainRoot.isInTouchMode()) quranTab.requestFocus();
  }
  void leaveQuran() {
    if (!quranMode) return;
    quranMode = false;
    CrashReport.screen(LABELS[tab]);
    applyReadout();
    try { Store.sp(this).edit().putBoolean("quranMode", false).apply(); } catch (Throwable ignored) { }
    if (quran != null) quran.hide();
    if (quranHost != null) quranHost.setVisibility(View.GONE);
    qPanes.setVisibility(View.VISIBLE);
    srow.setVisibility(View.VISIBLE);
    if (hrow2 != null) hrow2.setVisibility(View.VISIBLE);
    for (View action : catalogueActions) action.setVisibility(View.VISIBLE);
    if (beforeQuran != null) { restoreTabPosition(beforeQuran); beforeQuran = null; }
    refreshTabs();
  }
  // the category column is a share of the pane: 30% normally so long category names fit, 18% when the wide list is
  // on. The list takes whatever is left, and the category search box is kept on exactly the same width.
  int catWeight() { return U.catWeight(this); }
  // Some servers repeat the episode code at the end of a title, in the dotted form, after a copy of the name:
  // "Agent Kim Reactivated - S1 E4 Agent Kim Reactivated.S01.E04". When the title already carries the season and
  // episode, the trailing copy is dropped and nothing else is touched. A title with no earlier marker is left
  // exactly as it is, so a real "S01.E04" ending is never eaten.
  static final java.util.regex.Pattern EP_TAIL = java.util.regex.Pattern.compile("^(.*?)[\\s.\\-|\u00b7:]*S\\d{1,2}[\\s.]*E\\d{1,3}\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE);
  static final java.util.regex.Pattern EP_ANY = java.util.regex.Pattern.compile("\\bS\\d{1,2}[\\s.]*E\\d{1,3}\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
  static String stripDupEp(String t) {
    if (t == null || t.length() < 8) return t;
    java.util.regex.Matcher m = EP_TAIL.matcher(t);
    if (!m.matches()) return t;
    String head = m.group(1);
    if (!EP_ANY.matcher(head).find()) return t;   // only one code in the title: keep it
    return head.trim();
  }
  // "1 movie" / "2 movies", "1 channel" / "2 channels", "series" for one and for many
  String noun(int t, int n) { String w = t == 0 ? "channel" : t == 1 ? "movie" : "series"; return (t == 2 || n == 1) ? w : w + "s"; }
  // The one suffix slot in the search field. Same slot for every state, so the field's height and the row never
  // change: the count normally, "12 of 1200" while a query is in, "No channels" when the list is empty, "Loading..."
  // while it loads, and "Refresh failed" in the error tint when the last refresh failed, with the number of accounts
  // that failed when there is more than one. It ellipsizes inside the
  // field, so it can never push or shrink the box.
  TextView catalogueStatus, categoryStatus;
  TextView emptyStatus() {
    TextView status = new TextView(this);
    status.setGravity(Gravity.CENTER);
    status.setTextSize(14);
    int pad = U.dp(this, 8);
    status.setPadding(pad, pad, pad, pad);
    status.setVisibility(View.GONE);
    return status;
  }
  // "Updated 14:32" for this section, from the accounts actually in the view. Empty when nothing has been brought in
  // yet, so the screen never claims a freshness it does not have.
  String freshLine() {
    try {
      long newest = 0;
      for (Account a : Store.selected(this)) newest = Math.max(newest, Store.lastUpdated(this, a.id, TYPES[tab]));
      if (newest <= 0) return "";
      java.util.Calendar c = java.util.Calendar.getInstance();
      c.setTimeInMillis(newest);
      return "Updated " + String.format("%02d:%02d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE));
    } catch (Throwable t) { return ""; }
  }
  void updateCatalogueStatus() {
    if (catalogueStatus == null) return;
    boolean failed = refreshFailed;
    boolean empty = shown.isEmpty();
    catalogueStatus.setVisibility(empty && !loading ? View.VISIBLE : View.GONE);
    if (empty) {
      String section = LABELS[tab];
      String fresh = freshLine();
      String message = noAccount ? "No account yet. Add one from the Account button to watch " + section + "."
          : failed ? "Couldn't load " + section + ". Press Refresh to try again."
          : search.getText().toString().trim().isEmpty() ? "No " + noun(tab, 2) + " in this view." : "No matching " + noun(tab, 2) + ".";
      if (!loading && !failed && fresh.length() > 0) message = message + "  \u00B7  " + fresh;
      catalogueStatus.setText(U.s(message));
      catalogueStatus.setTextColor(noAccount ? U.DIM : failed ? U.ERR : U.DIM);
    }
    categoryStatus.setVisibility(catsView.isEmpty() ? View.VISIBLE : View.GONE);
    categoryStatus.setText(loading ? "Loading categories..." : failed ? "Categories unavailable" : "No categories to show");
    categoryStatus.setTextColor(failed ? U.ERR : U.DIM);
    catList.setVisibility(catsView.isEmpty() ? View.GONE : View.VISIBLE);
  }
  // The wait block, on only for a genuine wait: nothing on screen and a fetch running. The text says what is coming.
  void showWait(boolean on) {
    if(loadWrap==null)return;
    if(on){ loadText.setTextColor(U.DIM);
      loadText.setText(waitPhase.isEmpty()?"Loading " + LABELS[tab].toLowerCase(Locale.ROOT)+"...":waitPhase+"...");
      markSteps(); if (loadRetry != null) loadRetry.setVisibility(View.GONE); }
    loadWrap.setVisibility(on?View.VISIBLE:View.GONE);
  }
  /** The three steps, marked: a tick for what is done, a dot for what is running, plain for what is still to come. */
  void markSteps() {
    String[] names = {"Saved list", "Provider", LABELS[tab]};
    for (int i = 0; i < loadSteps.length; i++) {
      TextView st = loadSteps[i];
      if (st == null) continue;
      boolean done = i < waitStep, now = i == waitStep;
      st.setText((done ? "\u2713 " : now ? "\u25CF " : "") + names[i]);
      st.setTextColor(now ? U.TXT : U.DIM);
      st.setTypeface(null, now ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }
  }
  /** The failure, where the wait was: the steps as they stand, the sentence, and the button that tries again. */
  void showFailedWait() {
    if (loadWrap == null) return;
    markSteps();
    for (TextView st : loadSteps) if (st != null) st.setTextColor(U.DIM);
    loadText.setTextColor(U.TXT);
    loadText.setText("The provider did not answer.");
    if (loadRetry != null) loadRetry.setVisibility(View.VISIBLE);
    loadWrap.setVisibility(View.VISIBLE);
  }
  void updateSuffix() {
    updateCatalogueStatus();
    if (suffix == null) return;
    String q = search.getText().toString().trim();
    String s; int col = U.DIM;
    if(loading && (shown.isEmpty()||firstWindow))s="Loading...";
    else if(!providerProgress.isEmpty()&&!shown.isEmpty())s=providerProgress;
    else if (q.length() > 0) s = shown.size() + " of " + Math.max(shown.size(), srcCount);
    else if (noAccount) s = "No account";
    // The words are the catalogue refresh's, not the app update's: "Update failed" beside the version read as the
    // update check failing, and it is the provider list that failed to come back. The count of failing accounts comes
    // from the same list the yellow banner carries, so the two can never disagree.
    else if (refreshFailed) {
      int bad = bannerDetail == null ? 0 : bannerDetail.size();
      s = bad > 1 ? "Refresh failed (" + bad + ")" : "Refresh failed";
      col = U.ERR;
    }
    else if (loading) s = "Loading...";
    else if (shown.isEmpty()) s = "No " + noun(tab, 2);
    else s = shown.size() + " " + noun(tab, shown.size());
    // the status is its own label now: nothing is drawn inside the search field's right edge
    if (hdrStatus != null) {
      hdrStatus.setText("\u25CF " + s);
      hdrStatus.setTextColor(col);
      hdrStatus.setVisibility(s == null || s.length() == 0 ? View.GONE : View.VISIBLE);
    }
  }
  // 30 / 40 / 30 always: the preview column keeps its share whether or not a picture is in it, so the channel list
  // never changes width on open, when the preview starts, when it stops, or coming back from the player. The list
  // search box always spans the channel and preview columns together.
  /**
   * Column widths in dp for a given screen width: the same proportions as the weights, with floors so a narrow screen
   * does not turn the category column into "Category ...", and with the preview dropped rather than squeezed when it
   * would be a sliver. 640 dp gives 179 / 237 / 224, 360 dp gives 120 / 240 / none.
   */
  static int[] panes(int w) {
    int cat = Math.max(120, Math.min(260, Math.round(w * 0.28f)));
    int list = Math.max(200, Math.min(520, Math.round(w * 0.37f)));
    int prev = w - cat - list;
    if (prev < 160) { prev = 0; list = Math.max(200, w - cat); }
    if (cat + list > w) list = Math.max(120, w - cat);
    return new int[]{cat, list, prev};
  }

  void applyWidths() {
    if (cp == null) return;
    // 30 / 40 / 30 on Home, where the corner preview lives. Movies and Series have no preview panel, so the list
    // takes the whole content width there: 36 / 64 with the normal category column, 18 / 82 with the wide one.
    // A narrow screen gets dp widths with floors instead of weights: below 480 dp the proportions alone leave the
    // category column at 96 dp and the preview at 112 dp, which is the phone render in the plan.
    int widthDp = Math.round((getResources().getDisplayMetrics().widthPixels - U.dp(this, 40)) / getResources().getDisplayMetrics().density);
    if (widthDp > 0 && widthDp < 480) {
      int[] p = panes(widthDp);
      (catCol != null ? catCol : catList).setLayoutParams(new LinearLayout.LayoutParams(U.dp(this, p[0]), -1));
      if (listWrap != null) listWrap.setLayoutParams(new LinearLayout.LayoutParams(U.dp(this, p[1]), -1));
      if (prevCol != null) { prevCol.setLayoutParams(new LinearLayout.LayoutParams(p[2] == 0 ? 0 : U.dp(this, p[2]), -1)); prevCol.setVisibility(p[2] == 0 ? View.GONE : View.VISIBLE); }
      return;
    }
    int cat = catWeight(), strip = tab == 0 ? 30 : 0;
    cp.weight = cat;
    (catCol != null ? catCol : catList).setLayoutParams(cp);
    if (listWrap != null) {
      LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) listWrap.getLayoutParams();
      if (l.weight != 100 - cat - strip) { l.weight = 100 - cat - strip; listWrap.setLayoutParams(l); }
    }
    if (prevCol != null) {
      LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) prevCol.getLayoutParams();
      if (p.weight != strip) { p.weight = strip; prevCol.setLayoutParams(p); }
    }
    if (catSearchWrap != null) {
      LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) catSearchWrap.getLayoutParams();
      p.weight = cat; catSearchWrap.setLayoutParams(p);
    }
    if (listSearchWrap != null) {   // this one used to stay at 72 while the column under it went to 64 or 82
      LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) listSearchWrap.getLayoutParams();
      p.weight = 100 - cat; listSearchWrap.setLayoutParams(p);
    }
  }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Diag.begin("onCreate");
    Store.init(this);
    // No account is a state of this screen, not a reason to leave it: Quran comes from mp3quran and needs none, so
    // the app opens into Quran, the sections say there is no account yet, and the header's Account button is the one
    // route to adding one.
    noAccount = Store.accounts(this).isEmpty();
    try { setRequestedOrientation(isLandscapeLocked() ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); } catch (Throwable ignored) { }
    if (!noAccount && (Store.selected(this).isEmpty() || Store.activeId(this).length() == 0)) Store.setActive(this, Store.accounts(this).get(0).id);
    LinearLayout root = new LinearLayout(this);
    mainRoot = root;
    U.noGlow(root);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(U.BG);
    // TV safe area: the background still fills the screen, the content sits inside it. 20 dp of side inset and 10 dp
    // top and bottom instead of 48 and 27: on a box that reports 640 dp wide, the old numbers took a sixth of the
    // width and a seventh of the height before a single control was drawn, and the header row could not fit.
    U.overscan(root, 20, 10);
    // one header line: the tabs on the left and the account controls on the right, as in the approved mockup
    row1 = new LinearLayout(this);
    row1.setGravity(Gravity.CENTER_VERTICAL);
    for (int i = 0; i < 3; i++) {
      final int ti = i;
      tabs[i] = U.btn(this, LABELS[i]);
      U.header(tabs[i]);
      tabs[i].setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        // the category is not reset here: the section he is leaving must keep its own, and a section he has
        // already opened comes back to the one he left it on
        // Explicit focus owner while reloading. A pointer click does not necessarily focus its target.
        if (!root.isInTouchMode()) v.requestFocus();
        selectTab(ti, false);
      } });
      row1.addView(tabs[i], U.lp(this, -2, -2, 0, 1));
    }
    quranTab = U.btn(this, "Quran");
    U.header(quranTab);
    quranTab.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { enterQuran(); } });
    row1.addView(quranTab, U.lp(this, -2, -2, 0, 1));
    // His order: Quran, Refresh, Orientation, then Account and the rest. Refresh re-pulls the list he is on, and in
    // the no-account state that is the Quran list; Orientation flips the screen lock and says which one is on.
    // Icon only, in his order: the orientation lock, then refresh. Both keep a content description, so a screen
    // reader and any tooltip still say what they are, and both are ordinary header buttons to the remote.
    orientBtn = U.btn(this, "");
    U.header(orientBtn);
    Glyphs.icon(orientBtn, Glyphs.ORIENTATION);
    orientBtn.setContentDescription(orientationLabel());
    orientBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      boolean land = !isLandscapeLocked();
      Store.sp(MainActivity.this).edit().putBoolean("orientLandscape", land).apply();
      setRequestedOrientation(land ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
          : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
      orientBtn.setContentDescription(orientationLabel());
    } });
    row1.addView(orientBtn, U.lp(this, -2, -2, 0, 1));
    Button ref = U.btn(this, "");
    U.header(ref);
    Glyphs.icon(ref, Glyphs.REFRESH);
    ref.setContentDescription("Refresh");
    ref.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      announced.clear();
      if (quranMode) { ensureQuran(); if (quran != null) quran.refresh(); }
      else selectTab(tab, true);
    } });
    row1.addView(ref, U.lp(this, -2, -2, 0, 1));
    // One control for the account state. "All accounts" is the first entry inside it, so the header keeps a
    // single button, and its label always says which state is on.
    // The button shows the account name and nothing else: at 95 dp the word "Account: " took most of the width and
    // left "A…" on screen, which told him nothing. The full "Account: <name>" stays as the content description, so a
    // screen reader and any tooltip still get the whole thing.
    acctBtn = U.btn(this, noAccount ? "Add account" : "Account");
    // A one-letter account name made this button narrower than twice its corner radius, so it drew as a pill in the
    // middle of the row - the "narrow tall pill" in his photo, which is this button and not the orientation one. A
    // floor of 40 dp keeps it a rounded box; his own words are still never shortened.
    acctBtn.setMinWidth(U.dp(this, 40)); acctBtn.setMinimumWidth(U.dp(this, 40));
    U.header(acctBtn);
    // A long account name costs the account button its own width and nothing else. The ceiling is read off the
    // rendered row at 640 dp (ScreenRenderTest dumps every button's measured width), so the other ten buttons keep
    // exactly the space they have now and the name ellipsizes inside this one.
    acctBtn.setSingleLine(true);
    acctBtn.setEllipsize(android.text.TextUtils.TruncateAt.END);
    // no width cap here: spreadHeader gives the row's spare width to every button and shortens this one's label to
    // "Account" when its own name cannot fit, which is what stops it being crushed to a stub.
    // Account always shows the active account scope, in the same style as the current tab.
    U.mark(acctBtn, true);
    acctBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { accountMenu(); } });
    // The row is two groups on one line: the tabs packed against the left edge, the account and the tools packed
    // against the right edge, with the free space between them. The spacer takes every spare pixel, so nothing
    // drifts into the middle and the row still spans the width.
    hspacer = new View(this);
    row1.addView(hspacer, new LinearLayout.LayoutParams(0, 0, 0));
    // the start readout lives in the gap between the two groups, right-aligned before the account chip, and it is
    // dropped rather than allowed to overlap anything when the gap cannot hold it

    row1.addView(acctBtn, U.lp(this, -2, -2, 0, 1));   // the account opens the right-hand group
    // One header row with every button in it, in his order: Live, Movies, Series, Quran, Account, Refresh, Grid, L,
    // Sort, Clear, Settings. Measured at 640 dp with the header pinned at 14 dp and 5 dp of padding: 628.0 dp, 12.0 dp
    // to spare. At 8 dp of padding the same row is 694.0 dp, 54 dp over, which is why the padding is 5.
    // View carries what three buttons used to: the layout, the card size and the sort order, with the order he is on
    // marked inside the menu, so it is visible the moment it opens without pressing anything else.
    // Labels carry the value only, which is what makes eleven buttons fit one row. View says Grid or List, Size says
    // S, M or L, Sort says Sort or the short order when it is not the default, so all three are readable at a glance.
    viewBtn = U.btn(this, "List");
    U.header(viewBtn);
    viewBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      Store.sp(MainActivity.this).edit().putBoolean(VIEW_KEYS[tab], !gridMode()).apply();
      holdPointerFocusUntilMove(); applyView(); refreshViewLabels();
    } });
    // Size is a shortcut to the text-size setting, not a second setting: it opens the same three choices the
    // Settings row opens, with the current one marked, and applies the choice the same way.
    sizeBtn = U.btn(this, "Size");
    U.header(sizeBtn);
    sizeBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { sizeColumnsPanel(); } });
    Button set = U.btn(this, "Settings");
    U.header(set);
    set.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      // Settings' clear row clears the section he is on: Clear is no longer a header button.
      U.sectionClearRun = new Runnable() { public void run() { tabClearMenu(); } };
      U.settings(MainActivity.this); } });
    // Clearing belongs to the section he is looking at, so it lives here and names that section. Settings keeps its
    // clear-everything entry untouched.
    sortBtn = U.btn(this, "Sort");
    U.header(sortBtn);
    sortBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      // In Quran mode Sort orders the list that is on screen, the reciters, A-Z or the site's own order. In the
      // catalogue it is the section's sort, exactly as before.
      if (quranMode && quran != null) {
        boolean az = !Store.sp(MainActivity.this).getBoolean("quranAZ", false);
        Store.sp(MainActivity.this).edit().putBoolean("quranAZ", az).apply();
        quran.fillLeft(); quran.fillRight();
        U.toast(MainActivity.this, az ? "Reciters A-Z" : "Reciters in the site's order");
        return;
      }
      sortMenu();
    } });
    // Clear has left the header for Settings (U.sectionClearLabel / U.sectionClearRun are what Settings shows and runs).
    Button more = null;
    // The order is written once, here, and it is his final order: Refresh, View, Size, Sort, Clear, Settings at the
    // right end. Before this the order was whatever order the buttons happened to be created in, which is how Settings
    // shipped in the middle of the row in 1.1.54 instead of where he asked for it.
    // His order: Sort, then the layout word, then Size, then Clear. Size is the text size: the same setting the
    // Settings row carries, opened here as a shortcut so it is one press from the list.
    // His order after Account: the layout, the size, the order, then Settings. Clear is not a header button any more:
    // a destructive action one press from Settings on a remote is a mis-press waiting to happen, so it lives inside
    // Settings as this section's own entry.
    // One vector source for the row's glyphs (IconGlyph), drawn after every button is styled so the tint is the
    // label's own colour: List is the three lines, Size the three growing bars, Sort A over Z, Settings the gear.
    // The account button carries no glyph - his answer was "All accounts no icon".
    U.icon(viewBtn, IconGlyph.LINES);
    U.icon(sizeBtn, IconGlyph.BARS);
    U.icon(sortBtn, IconGlyph.SORT);
    U.icon(set, IconGlyph.GEAR);
    row1.addView(viewBtn, U.lp(this, -2, -2, 0, 1));
    row1.addView(sizeBtn, U.lp(this, -2, -2, 0, 1));
    row1.addView(sortBtn, U.lp(this, -2, -2, 0, 1));



    row1.addView(set, U.lp(this, -2, -2, 0, 1));
    // Nothing steps aside in Quran mode. He corrected this: the header carries the same set everywhere, so Sort,
    // List, Size and Clear stay visible and reachable on the Quran screen too. Hiding them was my idea and it was
    // wrong. Size is the app's text size, so it changes the Quran lists as well; List and Sort keep their catalogue
    // meaning and simply have nothing to reorder while the Quran list is the one on screen.
    catalogueActions = new View[]{};
    // Each line is its own scroller, so neither can clip a button with no way to reach it on a screen with fewer dp
    // than the line needs. fillViewport keeps the spacer in row one working, so Account stays at the right edge.
    hrow = new android.widget.HorizontalScrollView(this);
    hrow.setHorizontalScrollBarEnabled(false);
    hrow.setFillViewport(true);
    hrow.addView(row1);
    root.addView(hrow, new LinearLayout.LayoutParams(-1, -2));
    // The row spans the panel. Its width is only known after a layout pass, and it changes on rotation, so the
    // spread is applied whenever the row's width changes.
    hrow.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
      if (r - l != or - ol) spreadHeader();
    } });
    refreshViewLabels();

    search = new EditText(this);
    search.setHint("Search (Enter: all accounts)"); search.setSingleLine(true); search.setTextColor(U.TXT); search.setHintTextColor(U.DIM);
    search.setTextSize(15);
    search.setBackgroundDrawable(U.box(this, U.SURF));
    search.setPadding(U.dp(this, 8), U.dp(this, 5), U.dp(this, 8), U.dp(this, 5));
    // the one inline slot at the right end of the field: the count, the search count, or one word when there is
    // nothing to count or a refresh failed. A compound drawable, so it can never eat a click, and it ellipsizes
    // inside the field instead of pushing it, so the field and the row keep exactly the same size in every state.
    suffix = new FieldSuffix(this, U.dp(this, 13));
    suffix.host = search;
    search.setCompoundDrawablesWithIntrinsicBounds(null, null, suffix, null);
    // second header line: the category search over the category column, the list search across the list, so the
    // header is two lines instead of three and both searches sit on one line
    catSearch = new EditText(this); catSearch.setSingleLine(true); catSearch.setHint("Search categories"); catSearch.setTextSize(14);
    catSearch.setTextColor(U.TXT); catSearch.setHintTextColor(U.DIM);
    catSearch.setBackgroundDrawable(U.box(this, U.SURF));
    catSearch.setPadding(U.dp(this, 8), U.dp(this, 5), U.dp(this, 8), U.dp(this, 5));
    catSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    catSearch.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
      public void onTextChanged(CharSequence s, int a, int b2, int c) { }
      public void afterTextChanged(Editable e) { refreshCatView(); }
    });
    catSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int a, KeyEvent e) { catList.requestFocus(); return true; } });
    srow = new LinearLayout(this); srow.setGravity(Gravity.CENTER_VERTICAL);
    catSearchWrap = U.searchRow(this, catSearch);
    // the two search boxes split on the same constant as the two columns under them, so the divider above and
    // the divider below land on the same x whatever the wide-list setting is
    LinearLayout.LayoutParams csp = new LinearLayout.LayoutParams(0, -2, catWeight());
    csp.rightMargin = U.dp(this, 3);
    srow.addView(catSearchWrap, csp);
    listSearchWrap = U.searchRow(this, search);
    // the search field gives up the room the readout and the version need: field, gap, readout, version
    srow.addView(listSearchWrap, new LinearLayout.LayoutParams(0, -2, 100 - catWeight()));
    hdrStatus = new TextView(this);
    hdrStatus.setTextColor(U.DIM); hdrStatus.setTextSize(11); hdrStatus.setSingleLine(true);
    hdrStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
    hdrStatus.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    // A quiet chip behind the count: the same words at the end of a row of controls read as a stray label without it,
    // and this is the line that says how many channels there are.
    hdrStatus.setPadding(U.dp(this, 8), U.dp(this, 2), U.dp(this, 8), U.dp(this, 2));
    hdrStatus.setBackgroundDrawable(U.rr(this, U.tint(this)));
    hdrStatus.setVisibility(View.GONE);
    // Its own slot on the right, a fixed width: the count, "Loading..." and "Refresh failed" are different lengths,
    // and with a wrap_content label the search field changed width every time the text changed.
    srow.addView(hdrStatus, new LinearLayout.LayoutParams(U.dp(this, 132), -2));
    hdrReadout = new TextView(this);
    hdrReadout.setTextColor(U.DIM); hdrReadout.setTextSize(11); hdrReadout.setSingleLine(true);
    hdrReadout.setEllipsize(android.text.TextUtils.TruncateAt.END);
    hdrReadout.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    hdrReadout.setPadding(U.dp(this, 8), 0, U.dp(this, 8), 0);
    hdrReadout.setVisibility(View.GONE);
    srow.addView(hdrReadout, new LinearLayout.LayoutParams(-2, -2));
    hdrVersion = new TextView(this);
    hdrVersion.setTextColor(U.DIM); hdrVersion.setTextSize(11); hdrVersion.setSingleLine(true);
    hdrVersion.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    hdrVersion.setPadding(U.dp(this, 0), 0, U.dp(this, 10), 0);
    refreshVersion();
    srow.addView(hdrVersion, new LinearLayout.LayoutParams(-2, -2));
    root.addView(srow);
    // yellow "problem with account" banner: reachable with the remote and it hides itself after 15 s
    banner = new TextView(this); banner.setTextColor(Color.BLACK); banner.setTextSize(14);
    // the banner is a note over the list, never a thing that can hold the focus: a channel stays pressable under it
    banner.setFocusable(false); banner.setFocusableInTouchMode(false); banner.setClickable(false);
    banner.setPadding(U.dp(this, 10), U.dp(this, 6), U.dp(this, 10), U.dp(this, 6));
    android.graphics.drawable.StateListDrawable bs = new android.graphics.drawable.StateListDrawable();
    bs.addState(new int[]{android.R.attr.state_focused}, U.over(U.rr(this, Color.rgb(255, 236, 140)), U.outline(this)));
    bs.addState(new int[]{}, U.rr(this, Color.rgb(255, 204, 0)));
    banner.setBackgroundDrawable(bs);
    banner.setFocusable(true);
    U.pointerFocus(banner);
    banner.setVisibility(View.GONE);
    banner.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showBannerDetail(); } });
    root.addView(banner);
    prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    prog.setIndeterminate(true); prog.setVisibility(View.GONE);
    root.addView(prog, new LinearLayout.LayoutParams(-1, U.dp(this, 4)));

    LinearLayout panes = new LinearLayout(this);
    qPanes = panes;
    catList = new ListView(this);
    catList.setBackgroundDrawable(U.rr(this, U.SURF));
    U.style(this, catList);
    catAdapter = new Rows<Cat>(this) {
      // two shapes: one line for a single account, and in the all-accounts view two lines, the category and its
      // count on the first and the account name small and grey on the second, the same shape as the player pane
      @Override public int getViewTypeCount() { return 2; }
      @Override public int getItemViewType(int p) { Cat c = getItem(p); return c != null && c.tag.length() > 0 ? 1 : 0; }
      @Override public View getView(int p, View cv, ViewGroup par) {
        Cat c = getItem(p);
        if (c == null) return Rows.empty(MainActivity.this);
        boolean sel = c.id.equals(selId);
        if (c.tag.length() > 0) {
          // all-accounts view: two lines, the category and its count, then the account name small and grey,
          // the same shape as the player's category pane
          LinearLayout box; TextView t, sb;
          if (cv instanceof LinearLayout && "c2".equals(cv.getTag())) { box = (LinearLayout) cv; t = (TextView) box.getChildAt(0); sb = (TextView) box.getChildAt(1); }
          else {
            box = new LinearLayout(MainActivity.this); box.setOrientation(LinearLayout.VERTICAL); box.setTag("c2");
            t = new U.Marq(MainActivity.this); U.row(MainActivity.this, t);
            t.setPadding(U.dp(MainActivity.this, 14), U.dp(MainActivity.this, 3), U.dp(MainActivity.this, 10), 0);
            sb = new TextView(MainActivity.this); sb.setTextColor(U.DIM); sb.setTextSize(10); sb.setSingleLine(true);
            sb.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sb.setPadding(U.dp(MainActivity.this, 14), 0, U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 3));
            box.addView(t, new LinearLayout.LayoutParams(-1, -2));
            box.addView(sb, new LinearLayout.LayoutParams(-1, -2));
          }
          t.setTextSize(14); t.setText(U.s(c.toString()));
          t.setTextColor(sel ? U.accent(MainActivity.this) : U.TXT);
          if (t instanceof U.Marq) ((U.Marq) t).marq(sel);
          // All is the same glyph as the header row's grid; every other category carries none
          if (c.id.length() == 0) U.icon(t, IconGlyph.GRID); else t.setCompoundDrawablesRelative(null, null, null, null);
          sb.setText(U.s(c.tag));
          box.setBackgroundDrawable(sel ? U.selectedCategory(MainActivity.this) : null);
          return box;
        }
        TextView t = cv instanceof TextView ? (TextView) cv : new U.Marq(MainActivity.this);
        U.row(MainActivity.this, t);
        // the category pane keeps one line per category and the same air as the list beside it
        t.setPadding(U.dp(MainActivity.this, 14), U.dp(MainActivity.this, 4), U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 4));
        t.setText(U.s(c.toString()));
        t.setTextSize(14);
        t.setTextColor(sel ? U.accent(MainActivity.this) : U.TXT);
        t.setBackgroundDrawable(sel ? U.selectedCategory(MainActivity.this) : null);
        if (t instanceof U.Marq) ((U.Marq) t).marq(sel);
        if (c.id.length() == 0) U.icon(t, IconGlyph.GRID); else t.setCompoundDrawablesRelative(null, null, null, null);
        return t;
      }
    };
    catList.setAdapter(catAdapter);
    cp = new LinearLayout.LayoutParams(0, -1, catWeight()); cp.rightMargin = U.dp(this, 3);
    catCol = new LinearLayout(this); catCol.setOrientation(LinearLayout.VERTICAL);
    FrameLayout categoryPane = new FrameLayout(this);
    categoryPane.addView(catList, new FrameLayout.LayoutParams(-1, -1));
    categoryStatus = emptyStatus();
    categoryPane.addView(categoryStatus, new FrameLayout.LayoutParams(-1, -1));
    catCol.addView(categoryPane, new LinearLayout.LayoutParams(-1, 0, 1));
    panes.addView(catCol, cp);
    applyWidths();
    list = new ListView(this);
    U.style(this, list);
    U.oneAtATime(this, catList, list);   // categories and items side by side: only the list with focus draws a row
    listAdapter = makeItemAdapter(false);
    gridAdapter = makeItemAdapter(true);
    list.setAdapter(listAdapter);
    list.setRecyclerListener(this::releaseRowPoster);
    list.setOnScrollListener(new AbsListView.OnScrollListener() {
      public void onScrollStateChanged(AbsListView v, int st) { scrollSettled(st); }
      public void onScroll(AbsListView v, int a, int b, int c) { prefetchAhead(v, a, b, c); }
    });
    grid = new GridView(this);
    grid.setNumColumns(GridView.AUTO_FIT); grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    grid.setHorizontalSpacing(U.dp(this, 2)); grid.setVerticalSpacing(U.dp(this, 2));
    grid.setCacheColorHint(Color.TRANSPARENT);
    android.graphics.drawable.StateListDrawable gs = new android.graphics.drawable.StateListDrawable();
    gs.addState(new int[]{android.R.attr.state_focused}, U.outline(this));
    gs.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    grid.setSelector(gs);
    U.pointerRows(grid);
    grid.setDrawSelectorOnTop(true);   // the frame stays visible over artwork
    grid.setAdapter(gridAdapter);
    grid.setRecyclerListener(this::releaseRowPoster);
    grid.setOnScrollListener(new AbsListView.OnScrollListener() {
      public void onScrollStateChanged(AbsListView v, int st) { scrollSettled(st); }
      public void onScroll(AbsListView v, int a, int b, int c) { prefetchAhead(v, a, b, c); }
    });
    FrameLayout lf = new FrameLayout(this);
    listWrap = lf;
    // The pane changes width between sections: Live carries the preview column, Movies and Series do not. The card
    // width is derived from the pane, so it has to be re-derived when the pane's width actually changes - otherwise
    // the first bind after a switch uses the previous section's width and the names are cut to fit a narrower card.
    listWrap.addOnLayoutChangeListener(new android.view.View.OnLayoutChangeListener() {
      public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        int w = r - l;
        if (w <= 0 || w == lastPaneW) return;
        lastPaneW = w;
        int nw = gridColPx();
        if (nw != colPx && grid != null) {
          colPx = nw;
          grid.setNumColumns(Math.max(1, cols()));
          grid.setColumnWidth(colPx);
          notifyItemsChanged();
        }
      }
    });
    // clipToPadding stays on so nothing is ever drawn into an inset area, and the inset itself is a margin on
    // this container (see applyPreviewPad), which cannot be defeated by the list's own scroll behaviour
    list.setClipToPadding(true); grid.setClipToPadding(true);
    lf.addView(list, new FrameLayout.LayoutParams(-1, -1)); lf.addView(grid, new FrameLayout.LayoutParams(-1, -1));
    catalogueStatus = emptyStatus();
    lf.addView(catalogueStatus, new FrameLayout.LayoutParams(-1, -1));
    // A genuine wait - nothing on screen and a fetch running - shows a centred spinner with a line of text, where the
    // rows will appear. The 4 dp bar at the top is retired: two indicators for one wait is what looked unfinished.
    loadWrap = new LinearLayout(this);
    loadWrap.setOrientation(LinearLayout.VERTICAL);
    loadWrap.setGravity(Gravity.CENTER_HORIZONTAL);
    loadWrap.setVisibility(View.GONE);
    loadSpin = new ProgressBar(this);
    loadSpin.setIndeterminate(true);
    loadWrap.addView(loadSpin, new LinearLayout.LayoutParams(U.dp(this, 56), U.dp(this, 56)));
    loadText = new TextView(this);
    loadText.setTextColor(U.DIM); loadText.setTextSize(15); loadText.setGravity(Gravity.CENTER);
    loadText.setPadding(0, U.dp(this, 12), 0, 0);
    loadWrap.addView(loadText, new LinearLayout.LayoutParams(-2, -2));
    // The three steps of an open, named once and marked as they pass, so a wait is a place in a sequence instead of one
    // word that keeps changing. Nothing here replaces the line above it: the line still says the phase in words.
    LinearLayout steps = new LinearLayout(this);
    steps.setOrientation(LinearLayout.HORIZONTAL);
    steps.setGravity(Gravity.CENTER);
    steps.setPadding(0, U.dp(this, 10), 0, 0);
    for (int i = 0; i < 3; i++) {
      if (i > 0) {
        TextView ar = new TextView(this); ar.setText("\u2192"); ar.setTextColor(U.DIM); ar.setTextSize(13);
        ar.setPadding(U.dp(this, 6), 0, U.dp(this, 6), 0);
        steps.addView(ar, new LinearLayout.LayoutParams(-2, -2));
      }
      TextView st = new TextView(this); st.setTextSize(13); st.setTextColor(U.DIM);
      loadSteps[i] = st;
      steps.addView(st, new LinearLayout.LayoutParams(-2, -2));
    }
    loadWrap.addView(steps, new LinearLayout.LayoutParams(-2, -2));
    // The way back when it fails, in the same place the wait was, so the screen never just goes quiet.
    loadRetry = U.btn(this, "Retry");
    loadRetry.setVisibility(View.GONE);
    loadRetry.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { startLoad(tab, true, false); } });
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
    rlp.topMargin = U.dp(this, 10); rlp.gravity = Gravity.CENTER_HORIZONTAL;
    loadWrap.addView(loadRetry, rlp);
    lf.addView(loadWrap, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    // 30 / 40 / 30 from the first frame: the list is never 70% wide, not even for the frame before applyWidths runs
    panes.addView(lf, new LinearLayout.LayoutParams(0, -1, 100 - catWeight() - 30));
    // the preview gets a column of its own instead of a strip carved out of the list
    prevCol = new FrameLayout(this);
    // The reserved column, when nothing is playing: no card and no border, just a dim play mark and two short
    // lines in the middle of it, so the space reads as waiting for the preview rather than as a broken pane.
    prevIdle = new LinearLayout(this); prevIdle.setOrientation(LinearLayout.VERTICAL); prevIdle.setGravity(Gravity.CENTER);
    IconV idleMark = new IconV(this, IconV.PLAY, false);
    idleMark.setAlpha(0.20f);
    idleMark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // decoration: the two lines under it are the text
    prevIdle.addView(idleMark, new LinearLayout.LayoutParams(U.dp(this, 40), U.dp(this, 40)));
    idleTitle = new TextView(this); idleTitle.setTextColor(U.DIM); idleTitle.setTextSize(13); idleTitle.setGravity(Gravity.CENTER);
    idleTitle.setPadding(0, U.dp(this, 12), 0, 0);
    prevIdle.addView(idleTitle, new LinearLayout.LayoutParams(-2, -2));
    idleHint = new TextView(this); idleHint.setTextColor(0x8CA0A6B4); idleHint.setTextSize(11); idleHint.setGravity(Gravity.CENTER);
    idleHint.setPadding(U.dp(this, 20), U.dp(this, 4), U.dp(this, 20), 0); idleHint.setMaxLines(2);
    prevIdle.addView(idleHint, new LinearLayout.LayoutParams(-2, -2));
    prevCol.addView(prevIdle, new FrameLayout.LayoutParams(-1, -1));
    panes.addView(prevCol, new LinearLayout.LayoutParams(0, -1, 30));
    root.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
    // The Quran screen is built the first time he opens it, not at launch. It is two ListViews, two adapters and two
    // search rows, and building it here put all of that on the launch path for a screen he may never open. The host
    // keeps its place in the layout, so the view lands exactly where it used to.
    quranHost = new FrameLayout(this);
    // The Quran view was GONE until it was opened, so the host is too: an empty visible host would take its share of
    // the column and change how many channels fit the list pane, which is not this change's business.
    quranHost.setVisibility(View.GONE);
    root.addView(quranHost, new LinearLayout.LayoutParams(-1, 0, 1));
    FrameLayout wrap = new FrameLayout(this);
    wrap.addView(root, new FrameLayout.LayoutParams(-1, -1));
    setContentView(wrap);
    // the corner preview lives INSIDE the list band, not over the whole screen: it is clipped to the area below
    // the header, so it cannot cover the header lines whatever the header measures or whatever the density is
    prev = Preview.make(this, prevCol);
    prev.readoutChanged = new Runnable() { public void run() { applyReadout(); } };
    prev.layoutAction = new Runnable() { public void run() { applyPreviewPad(); } };
    // OK on the preview box, or Play, or OK on the row that is already playing: all three open full screen
    prev.openAction = new Runnable() { public void run() { if (prev != null && prev.current() != null) expandItem(prev.current()); } };
    prev.backAction = new Runnable() { public void run() {
      int p = prev != null && prev.current() != null ? PlayerActivity.find(shown, prev.current()) : -1;
      if (p >= 0) lv().setSelection(p);
      lv().requestFocus();
    } };
    // The update check used to fire here, in the middle of the launch, competing with the catalogue's own requests for
    // the same line and the same CPU. It now waits until the screen has laid out and the list has had its first moment.
    if (root != null) root.postDelayed(new Runnable() { public void run() {
      try { if (!isFinishing() && !isDestroyed()) Updater.autoCheck(MainActivity.this); } catch (Throwable ignored) { }
    } }, 2500);
    Img.trimAsync(this);   // keep the poster cache under its cap, off the main thread, no service or job needed

    search.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
      public void onTextChanged(CharSequence s, int a, int b2, int c) { }
      public void afterTextChanged(Editable e) { hd.removeCallbacks(filterRun); hd.postDelayed(filterRun, 250); }
    });
    catList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
      public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
        if (pos < 0 || pos >= catsView.size() || catList.getChildAt(pos - catList.getFirstVisiblePosition()) != v) {
          // The column changed between the press and the click. The press still lands, on the category it was made on.
          int at = pressedCat();
          if (at < 0) { ReportLog.note("press_lost how=category reason=column_changed"); return; }
          pos = at;
          ReportLog.note("press_kept how=category reason=column_changed");
        }
        openCategory(pos);
      }
    });
    catList.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() { public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
      if (pos < 0 || pos >= catsView.size() || catList.getChildAt(pos - catList.getFirstVisiblePosition()) != v) return true;
      Cat c = catsView.get(pos);
      if (c.id.equals(RES) || c.id.equals(FAV) || c.id.length() == 0 || c.id.equals("\u0001other")) { U.toast(MainActivity.this, "This entry cannot be hidden"); return true; }
      // in the all-accounts view a category belongs to one account, so hiding it is stored per account; a plain
      // name entry (written before this, or in the single-account view) still hides that name on every account
      Store.toggleHidden(MainActivity.this, tab, c.acct.length() > 0 ? c.acct + U.QSEP + c.name : c.name, true);
      if (selId != null && selId.equals(c.id)) selId = "";
      U.toast(MainActivity.this, "Hidden: " + c.name + (c.tag.length() > 0 ? " (" + c.tag + ")" : "") + ". Undo: Settings > Hidden categories");
      applyFilter(); return true;
    } });
    AdapterView.OnItemClickListener oic = new AdapterView.OnItemClickListener() {
      public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
        if (p != lv()) return;
        if (pos < 0 || pos >= shown.size() || p.getChildAt(pos - p.getFirstVisiblePosition()) != v) {
          // A load landed, the rows were rebuilt and the view under the finger is gone. That dropped press is the
          // one he had to make again and again. It lands now, on the item it was made on.
          int at = pressedRow();
          if (at < 0) { ReportLog.note("press_lost how=row reason=rows_changed"); return; }
          ReportLog.note("press_kept how=row reason=rows_changed");
          open(at);
          return;
        }
        open(pos);
      }
    };
    list.setOnItemClickListener(oic); grid.setOnItemClickListener(oic);
    // What a press went down on, kept by identity so the click can find it again after the rows move under it.
    list.setOnTouchListener((v, e) -> { rememberPress((AbsListView) v, e); return false; });
    grid.setOnTouchListener((v, e) -> { rememberPress((AbsListView) v, e); return false; });
    catList.setOnTouchListener((v, e) -> { rememberPress((AbsListView) v, e); return false; });
    AdapterView.OnItemLongClickListener olc = new AdapterView.OnItemLongClickListener() { public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) { itemMenu(pos); return true; } };
    list.setOnItemLongClickListener(olc); grid.setOnItemLongClickListener(olc);
    search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    search.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int a, KeyEvent e) {
      if (Store.accounts(MainActivity.this).size() > 1 && !Store.activeId(MainActivity.this).equals(Store.ALL)) {
        Store.setActive(MainActivity.this, Store.ALL); selId = ""; selectTab(tab, false); U.toast(MainActivity.this, "Searching all accounts");
      }
      return false;
    } });
    android.content.SharedPreferences sp = Store.sp(this);
    int t0 = sp.getInt("nav_tab", 0); if (t0 < 0 || t0 > 2) t0 = 0;
    String ns = sp.getString("nav_sel", "\u0002"); selId = ns.equals("\u0002") ? null : ns;
    pendingPos = sp.getInt("nav_pos", -1);
    // the system may have killed this screen while the player/series screen was on top (low-memory TV boxes): bring the search text back
    if (b != null && b.getString("q", "").length() > 0) search.setText(b.getString("q", ""));
    initialContentFocus = !root.isInTouchMode();
    if (initialContentFocus) {
      // AbsListView cannot reliably take focus with an empty adapter. Park focus on the root without a ring
      // while the first items load instead of letting Android choose the first header control (Live).
      root.setFocusable(true);
      root.requestFocus();
    }
    selectTab(t0, false);
    applyView();
    // No start-up sweep of every account any more: the other app logs in when an account is opened, and an alarm on the
    // browse screen about an account he is not using is noise he cannot act on. Each account's own state stays on the
    // Accounts screen, and the error for a catalogue that fails to load still shows on the screen he is on, in the same
    // line it always used.
    startLaunchSweep();
    // the screen can be rebuilt while the player is open: come back into the Quran view he left, not the catalogue
    try { if (noAccount || Store.sp(this).getBoolean("quranMode", false)) enterQuran(); } catch (Throwable ignored) { }
    Diag.end("onCreate", "tab=" + tab);
  }
  final class CardGeometry {
    final int width,inset,textWidth,posterHeight,titleHeight,subtitleHeight,barHeight,height,badgeTextWidth;
    final boolean badge;
    CardGeometry(int col,int actual,boolean live,boolean resume,int line,int subLine){
      inset=U.dp(MainActivity.this,4); width=Math.max(1,(actual>0?actual:col)-inset*2);textWidth=Math.max(1,width-inset*2);
      posterHeight=Math.max(1,live?col*9/16:(width*3+1)/2);titleHeight=line+U.dp(MainActivity.this,3);
      subtitleHeight=resume?subLine+U.dp(MainActivity.this,2):0;barHeight=inset;
      height=posterHeight+titleHeight+subtitleHeight+barHeight+inset*2;
      badge=width>=U.dp(MainActivity.this,44)&&posterHeight>=U.dp(MainActivity.this,28);badgeTextWidth=width-U.dp(MainActivity.this,6);
    }
  }
  // Keep each widget's recycler on one row format even while tabs or View are changing.
  Rows<Item> makeItemAdapter(final boolean cards) {
    return new Rows<Item>(this) {
      final java.util.WeakHashMap<View, int[]> cardShape = new java.util.WeakHashMap<>();
      CardGeometry geometry;
      int lastCol,lastActual,lastScale,lastDensity,lastFont;boolean lastLive,lastResume;
      @Override public View getView(int p, View cv, ViewGroup par) {
        Item it = getItem(p);
        if (it == null) return Rows.empty(MainActivity.this);
        boolean liveItem = it.kind.equals("live");
        boolean pic = postersOn && it.img.length() > 0;
        int ps = cardScale();
        if (cards) {
          // Every card carries its name at every column count from one to ten: at ten columns a name is a letter and
          // an ellipsis, and a letter and an ellipsis is still the name. Above six columns a live channel keeps its
          // number in the poster's corner, beside the name instead of in place of it, and the quiet lines step aside
          // so the card stays a card. The progress bar is on every card with a resume position, at every count.
          LinearLayout cell; FrameLayout pw; ImageView iv; TextView t, sb, num; ProgressBar pb;
          if (cv instanceof LinearLayout && "g".equals(cv.getTag())) {
            cell = (LinearLayout) cv;
            pw = (FrameLayout) cell.getChildAt(0); iv = (ImageView) pw.getChildAt(0); num = (TextView) pw.getChildAt(1);
            t = (TextView) cell.getChildAt(1); sb = (TextView) cell.getChildAt(2); pb = (ProgressBar) cell.getChildAt(3);
          } else {
            cell = new LinearLayout(MainActivity.this); cell.setOrientation(LinearLayout.VERTICAL); cell.setTag("g");
            int m = U.dp(MainActivity.this, 2); cell.setPadding(m, m, m, m);
            // the poster, with the channel number in its corner when the grid is dense
            pw = new FrameLayout(MainActivity.this);
            iv = new ImageView(MainActivity.this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pw.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            num = new TextView(MainActivity.this);
            num.setTextColor(Color.WHITE); num.setTextSize(10); num.setSingleLine(true);
            num.setPadding(U.dp(MainActivity.this, 3), U.dp(MainActivity.this, 1), U.dp(MainActivity.this, 3), U.dp(MainActivity.this, 1));
            num.setBackgroundColor(0x99000000);
            pw.addView(num, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.TOP));
            cell.addView(pw, new LinearLayout.LayoutParams(-1, 10));
            t = new TextView(MainActivity.this); t.setTextColor(U.TXT); t.setTextSize(ps == 0 ? 11 : 13);
            t.setSingleLine(true); t.setMaxLines(1); t.setIncludeFontPadding(false); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(0, U.dp(MainActivity.this, 3), 0, 0);
            cell.addView(t, new LinearLayout.LayoutParams(-1, -2));
            sb = new TextView(MainActivity.this); sb.setTextColor(U.DIM); sb.setTextSize(11); sb.setSingleLine(true); sb.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cell.addView(sb, new LinearLayout.LayoutParams(-1, -2));
            pb = new ProgressBar(MainActivity.this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(1000);
            cell.addView(pb, new LinearLayout.LayoutParams(-1, U.dp(MainActivity.this, 4)));
          }
          // The corner badge: the channel number for a live channel in a dense grid, the server's name for a movie or
          // an episode at every column count. Drawn on the poster, so the poster carries the server and the line under
          // the card is the title alone.
          // the server, inside the poster's top-left corner, on every card; a live channel in a dense grid keeps its
          // number there instead when it has one, and falls back to the server
          // the rating or category line stays on a movie or an episode; a live channel in a dense grid gives it up
          RowText rt = textOf(it, true, p);
          setBar(pb, it, rt.key);
          if (pb.getVisibility() == View.GONE) pb.setVisibility(View.GONE); // EXPERIMENT: no reserved bar
          // the bar is the accent, at a real height, so a half watched card reads as half watched at any column count
          int accent = U.accent(MainActivity.this);
          if (pb.getTag() == null || !(pb.getTag() instanceof Integer) || ((Integer) pb.getTag()).intValue() != accent) {
            pb.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
            pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
            pb.setTag(Integer.valueOf(accent));
          }

          int size=ps==0?11:13,actual=grid.getColumnWidth(),col=colPx>0?colPx:gridColPx();
          boolean resumeRow=RES.equals(selId)&&!liveItem;
          android.util.DisplayMetrics metrics=getResources().getDisplayMetrics();
          int density=Float.floatToIntBits(metrics.density),font=Float.floatToIntBits(metrics.scaledDensity);
          if(t.getTextSize()!=size*metrics.scaledDensity)t.setTextSize(size);
          if(geometry==null||lastCol!=col||lastActual!=actual||lastScale!=ps||lastDensity!=density||lastFont!=font||lastLive!=liveItem||lastResume!=resumeRow){
            sb.setTextSize(11);sb.setIncludeFontPadding(false);
            geometry=new CardGeometry(col,actual,liveItem,resumeRow,t.getLineHeight(),sb.getLineHeight());
            lastCol=col;lastActual=actual;lastScale=ps;lastDensity=density;lastFont=font;lastLive=liveItem;lastResume=resumeRow;
          }
          CardGeometry g=geometry;int boxW=g.width,textIn=g.inset,textW=g.textWidth,posterH=g.posterHeight;
          String progressText=continueLabel(it, rt.key);
          // The card's own geometry is applied once per shape, not once per bind: writing widths and paddings on a
          // recycled row asks the framework for a layout pass on every child on every bind, which is the work that
          // shows up as a stutter while the grid moves. The shape a row was last built for is remembered with it.
          int[] applied = cardShape.get(cell);
          if (applied == null || applied[0] != boxW || applied[1] != posterH || applied[2] != g.titleHeight
              || applied[3] != g.subtitleHeight || applied[4] != g.barHeight || applied[5] != textIn || applied[6] != g.height) {
            LinearLayout.LayoutParams pwp = (LinearLayout.LayoutParams) pw.getLayoutParams();
            LinearLayout.LayoutParams tp = (LinearLayout.LayoutParams) t.getLayoutParams();
            LinearLayout.LayoutParams sbp = (LinearLayout.LayoutParams) sb.getLayoutParams();
            LinearLayout.LayoutParams pbp = (LinearLayout.LayoutParams) pb.getLayoutParams();
            pwp.width = boxW; pwp.height = posterH;
            tp.width = boxW; tp.height = g.titleHeight;
            sbp.width = boxW; sbp.height = g.subtitleHeight;
            pbp.width = boxW; pbp.height = g.barHeight;
            // the same inset on every drawn child, so nothing sits against the edge the card is clipped at
            t.setPadding(textIn, U.dp(MainActivity.this, 3), textIn, 0);
            sb.setPadding(textIn, 0, textIn, 0);
            pb.setPadding(textIn, 0, textIn, 0);
            if (cell.getLayoutParams() == null || cell.getLayoutParams().height != g.height)
              cell.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, g.height));
            cardShape.put(cell, new int[]{boxW, posterH, g.titleHeight, g.subtitleHeight, g.barHeight, textIn, g.height});
          }
          // A film the built-in player cannot decode says so on its own row, so the player it opens on is never a
          // surprise. The word is part of the title line, which every row format already draws, and the line is the
          // cached one: a rebind of the same card writes no text at all.
          if (t.getTag() != rt) { t.setText(rt.cardTitle); t.setTag(rt); }
          t.setTextColor(curKey != null && curKey.equals(rt.bkey) ? accent : U.TXT);
          // the sub line keeps its space even when it is empty, so the card height never moves
          if(resumeRow)sb.setTextSize(11);
          if (sb.getTag() == null || !sb.getTag().equals(progressText)) { sb.setText(progressText); sb.setTag(progressText); }
          sb.setTextDirection(View.TEXT_DIRECTION_LTR);
          sb.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
          if (resumeRow && !progressText.isEmpty()) {
            float width = sb.getPaint().measureText(progressText);
            if (width > textW) sb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sb.getTextSize() * textW / (width + 1));
          }
          sb.setVisibility(resumeRow ? (progressText.isEmpty() ? View.INVISIBLE : View.VISIBLE) : View.GONE);
          // the card's edge belongs to the card, not to the picture: the surface is on the poster frame and the image
          // fills it, so a logo with a different aspect ratio no longer draws a different sized box
          pw.setBackgroundColor(U.SURF2);
          // The server, inside the poster's top-left corner. It has a minimum readable size: below that the badge is
          // not drawn at all rather than covering the picture and clipping its own text, and above it the label is
          // shortened to the room the badge really has.
          String no = shortServer(rt.srv);
          boolean badgeFits = g.badge;
          if (badgeFits && no != null && no.length() > 0) {
            int badgeTextW = g.badgeTextWidth;
            num.setTextSize(boxW < U.dp(MainActivity.this, 44) ? 8 : 10);
            no = U.fit(num.getPaint(), no, Math.max(1, badgeTextW));
          }
          num.setText(no == null ? "" : no);
          num.setVisibility(!badgeFits || no == null || no.length() == 0 ? View.GONE : View.VISIBLE);
          iv.setBackgroundColor(android.graphics.Color.TRANSPARENT);
          iv.setScaleType(liveItem ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
          if (pic) Img.load(MainActivity.this, iv, it.img, fetchOk(), boxW, posterH, !liveItem); else Img.unbind(iv);
          return cell;
        }
        LinearLayout row; TextView t, sb; ImageView iv; ProgressBar pb;
        if (cv instanceof LinearLayout && "l".equals(cv.getTag())) { row = (LinearLayout) cv; iv = (ImageView) row.getChildAt(0); LinearLayout col = (LinearLayout) row.getChildAt(1); t = (TextView) col.getChildAt(0); sb = (TextView) col.getChildAt(1); pb = (ProgressBar) col.getChildAt(2); }
        else {
          row = new LinearLayout(MainActivity.this); row.setGravity(Gravity.CENTER_VERTICAL); row.setTag("l");
          iv = new ImageView(MainActivity.this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
          LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(10, 10); ip.leftMargin = U.dp(MainActivity.this, 8); ip.topMargin = ip.bottomMargin = U.dp(MainActivity.this, 3);
          row.addView(iv, ip);
          LinearLayout col = new LinearLayout(MainActivity.this); col.setOrientation(LinearLayout.VERTICAL);
          t = new U.Marq(MainActivity.this); U.row(MainActivity.this, t);
          // A list row is title over subtitle, tightened so more of the list fits the pane on a 1080p panel: the same
          // two lines, less air above and below them, and no smaller than a television can still read at distance.
          t.setPadding(U.dp(MainActivity.this, 14), U.dp(MainActivity.this, 5), U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 2));
          col.addView(t, new LinearLayout.LayoutParams(-1, -2));
          sb = new TextView(MainActivity.this); sb.setTextColor(U.DIM); sb.setTextSize(11); sb.setSingleLine(true); sb.setEllipsize(android.text.TextUtils.TruncateAt.END);
          sb.setPadding(U.dp(MainActivity.this, 14), 0, U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 4));
          col.addView(sb, new LinearLayout.LayoutParams(-1, -2));
          pb = new ProgressBar(MainActivity.this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(1000);
          LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, U.dp(MainActivity.this, 3)); pp.leftMargin = U.dp(MainActivity.this, 14); pp.rightMargin = U.dp(MainActivity.this, 10);
          col.addView(pb, pp);
          row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams ip = (LinearLayout.LayoutParams) iv.getLayoutParams();
        int iph = U.dp(MainActivity.this, LISTH[ps]);
        if (ip.height != iph) { ip.height = iph; ip.width = iph * 2 / 3; }
        RowText rt = textOf(it, false, p);
        // The title and the sub line are the cached, already bidi-wrapped ones, and the size and marquee flags are only
        // written when they really change: a rebind of an unchanged row now allocates nothing and re-lays no text.
        if (t.getTag() != rt) { t.setText(rt.listTitle); t.setTag(rt); }
        t.setTextColor(curKey != null && curKey.equals(rt.bkey) ? U.accent(MainActivity.this) : U.TXT);   // the channel playing in the corner, and nothing else
        String progressText = continueLabel(it, rt.key);
        CharSequence subText;
        if (progressText.isEmpty()) subText = rt.subBidi;
        else { if (!progressText.equals(rt.progSrc)) { rt.progSrc = progressText; rt.progBidi = bidi(progressText); } subText = rt.progBidi; }
        if (sb.getTag() != subText) { sb.setText(subText); sb.setTag(subText); }
        sb.setVisibility(!progressText.isEmpty() || rt.subOn ? View.VISIBLE : View.GONE);
        float wantPx = (ps == 2 ? 16 : 14) * getResources().getDisplayMetrics().scaledDensity;
        if (t.getTextSize() != wantPx) t.setTextSize(ps == 2 ? 16 : 14);
        if (t instanceof U.Marq) ((U.Marq) t).marq(p == list.getSelectedItemPosition());
        setBar(pb, it, rt.key);
        pic = pic && !liveItem;   // Live list retains its text-only layout; channel logos are for Live grid cards.
        iv.setVisibility(pic ? View.VISIBLE : View.GONE);
        if (pic) { iv.setBackgroundColor(U.SURF2); Img.load(MainActivity.this, iv, it.img, fetchOk(), ip.width, ip.height, true); }
        else Img.unbind(iv);
        return row;
      }
    };
  }
  // one banner naming accounts that fail; shown again only when a different account fails or on Refresh
  // The server, shortened for the corner of a poster: its first word, cut short so it reads inside the badge.
  static String shortServer(String srv) {
    if (srv == null) return "";
    String s2 = srv.trim();
    int sp = s2.indexOf(' ');
    if (sp > 0) s2 = s2.substring(0, sp);
    if (s2.length() > 6) s2 = s2.substring(0, 6);
    return s2.toUpperCase(java.util.Locale.US);
  }

  // One line, always: the count of failing accounts and a way to see the detail. A three line banner took 64 dp out
  // of the list pane and pushed the grid down every time a server blinked; the detail belongs behind a press, not on
  // top of the channels.
  List<String[]> bannerDetail = new ArrayList<>();
  void announce(final List<String[]> failed) {
    if (failed.isEmpty()) return;
    boolean fresh = false;
    for (String[] f : failed) if (announced.add(f[0])) fresh = true;
    if (!fresh) return;
    final List<String[]> copy = new ArrayList<>(failed);
    final String line = failed.size() == 1
        ? "Problem with " + failed.get(0)[0] + "  (press for detail)"
        : "Problem with " + failed.size() + " accounts  (press for detail)";
    runOnUiThread(new Runnable() { public void run() {
      bannerDetail = copy;
      banner.setText(line);
      banner.setSingleLine(true);
      banner.setEllipsize(android.text.TextUtils.TruncateAt.END);
      banner.setVisibility(View.VISIBLE);
      hd.removeCallbacks(hideBanner);
      hd.postDelayed(hideBanner, 15000);
    } });
  }
  // the detail behind the banner: which accounts failed and what each said
  void showBannerDetail() {
    if (bannerDetail.isEmpty()) { hideBanner.run(); return; }
    StringBuilder b = new StringBuilder();
    for (String[] f : bannerDetail) { if (b.length() > 0) b.append("\n\n"); b.append(f[0]).append("\n").append(f[1]); }
    try {
      new AlertDialog.Builder(this).setTitle("Problem with").setMessage(b.toString())
          .setPositiveButton("Hide", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { hideBanner.run(); } })
          .setNegativeButton("Refresh", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { hideBanner.run(); selectTab(tab, true); } })
          .show();
    } catch (Throwable t) { hideBanner.run(); }
  }
  // once per app start: quick login check per Xtream account, in parallel, never blocks the list
  // The start-up login sweep is gone (see onCreate): an account is checked when he opens it, not at launch. The method
  // is kept, unused, so the detail format it fed the banner with is still here if a launch warning ever comes back.
  void startLoginCheck() {
    if (startChecked) return;
    startChecked = true;
    final List<Account> accts = Store.accounts(this);
    final List<String[]> bad = Collections.synchronizedList(new ArrayList<String[]>());
    final java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(0);
    for (final Account a : accts) if (a.mode.equals("xtream")) left.incrementAndGet();
    if (left.get() == 0) return;
    for (final Account a : accts) {
      if (!a.mode.equals("xtream")) continue;
      new Thread(new Runnable() { public void run() {
        String err = null;
        try { err = Api.auth(a); } catch (Throwable t) { err = Api.friendly(t); }
        if (err != null) bad.add(new String[]{a.name, err});
        if (left.decrementAndGet() == 0) {
          final List<String[]> snapshot = new ArrayList<>(bad);
          hd.post(() -> { if (!isFinishing() && !isDestroyed()) announce(snapshot); });
        }
      } }).start();
    }
  }
  // The pictures the first screen draws are put in the download queue the moment its rows exist, in the order they are
  // drawn, so the first frame is already filling instead of waiting for each row's own bind. On a cold start and on a
  // section switch that is the difference between a screen of grey cards and one that fills as it appears.
  void warmFirstScreen() {
    try {
      if (!postersOn || !Img.enabled(this) || shown.isEmpty()) return;
      boolean cards = gridMode();
      if (tab == 0 && !cards) return;              // the Live list is text only: no posters to warm
      int n=Math.max(1,rowWindowBudget/2);
      java.util.ArrayList<Img.Request> u = new java.util.ArrayList<>();
      for (int i = 0; i < Math.min(n, shown.size()); i++) {
        Item it = shown.get(i);
        if (it != null && !it.img.isEmpty() && (!"live".equals(it.kind) || cards)) u.add(posterRequest(it, cards));
      }
      Img.warmViewport(this, u);
    } catch (Throwable t) { }
  }
  Img.Request posterRequest(Item it, boolean cards) {
    boolean liveItem = "live".equals(it.kind);
    int col = colPx > 0 ? colPx : gridColPx();
    // A hidden or not-yet-laid-out grid may still report its old columns; the actual load uses the final frame.
    int actual = grid.getColumnWidth();
    int box = Math.max(1, (actual > 0 ? actual : col) - U.dp(this, 4) * 2);
    int listH = U.dp(this, LISTH[cardScale()]);
    return new Img.Request(it.img, cards ? box : listH * 2 / 3,
        cards ? Math.max(1, liveItem ? col * 9 / 16 : (box * 3 + 1) / 2) : listH, !liveItem);
  }
  boolean fetchOk() { return Img.mode(this) == 2 || !flinging; }
  // Posters a few rows past the visible ones are fetched in the background while the list sits still, so a scroll
  // lands on pictures instead of on grey cards. Bounded both ways: a fixed number of rows ahead, and a queue of its
  // own inside Img, so this never competes with a poster he is actually looking at.
  volatile int rowWindowBudget=24;
  static int windowRows(int visible){return Math.max(2,Math.min(128,visible*2));}
  AbsListView prefetchView; int prefetchStart=-1,prefetchEnd=-1,prefetchWidth=-1;
  int[] prefetchSnapshot;
  void prefetchAhead(AbsListView v, int first, int visible, int total) {
    try {
      if (!fetchOk() || !Img.enabled(this) || visible <= 0 || total <= 0) return;
      if (tab == 0 && v == list) return;      // the Live list is text only: no posters to warm
      rowWindowBudget=windowRows(visible);
      int ahead = Math.min(visible,64);
      int start=first+visible,end=Math.min(total,start+ahead);
      if(v==prefetchView&&start==prefetchStart&&end==prefetchEnd&&prefetchSnapshot==shownIdx&&prefetchWidth==colPx)return;
      prefetchView=v;prefetchStart=start;prefetchEnd=end;prefetchSnapshot=shownIdx;prefetchWidth=colPx;
      java.util.ArrayList<Img.Request> u = new java.util.ArrayList<>();
      for (int i = first; i < end; i++) {
        Object o = v.getAdapter() == null ? null : v.getAdapter().getItem(i);
        if (o instanceof Item) {
          Item it = (Item)o;
          if (it.img != null && !it.img.isEmpty() && (!"live".equals(it.kind) || v instanceof GridView)) u.add(posterRequest(it, v instanceof GridView));
        }
      }
      Img.warmViewport(this, u);
    } catch (Throwable t) { }
  }
  @Override public void onTrimMemory(int level) {
    super.onTrimMemory(level);
    if (level >= TRIM_MEMORY_RUNNING_LOW) Img.trimMemory(level);
    if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_BACKGROUND) {
      trimTabCache(true); dropPosterIndex();
    }
  }
  @Override public void onLowMemory(){super.onLowMemory();Img.clearMem();Img.purgeQueue();trimTabCache(true);dropPosterIndex();}
  Item seriesOf(Item it) {
    if (it.sid.length() == 0) return null;
    Item s = new Item(); s.acct = it.acct; s.kind = "series"; s.id = it.sid; s.name = it.sname; s.img = it.img; return s;
  }
  final Set<String> favKeys = new HashSet<>();   // filled once per filter: Store.isFav parses the whole favourites JSON
  // Row text is built once per item and reused on every rebind. Building it inside getView meant looking up the
  // category map, re-reading the favourite and dead marks and allocating a Spannable on every bind, which is what
  // a scroll step costs. The cache is dropped whenever the snapshot is republished or the screen resumes.
  static final class RowText {
    CharSequence title; String sub = ""; boolean subOn; String srv = "";
    // Everything a rebind of the same row used to build again: the bidi-wrapped title and sub line, the card's title
    // with its Media3 note, the shortened server label, and the two history keys. Built once per item per snapshot.
    boolean cards; int pos = -1; CharSequence listTitle, subBidi, cardTitle; String key, bkey, badge;
    String progSrc; CharSequence progBidi;
  }
  private final java.util.IdentityHashMap<Item, RowText> rowText = new java.util.IdentityHashMap<>();
  RowText textOf(Item it, boolean cards, int pos) {
    RowText r = rowText.get(it);
    // The position is part of what the cached text says, because the channel number is read at the position: a row
    // that moved is a miss, never a stale number.
    if (r != null && r.cards == cards && r.pos == pos) return r;
    r = new RowText();
    r.cards = cards; r.pos = pos;
    if (cards) {
      // A movie or an episode carries its server on the poster, top left, so the line under the card is the title
      // alone. A live channel keeps the server on the text line, because a logo has no room to carry a label.
      r.title = it.kind.equals("live") ? U.s(gridTitle(it, pos)) : U.s(RES.equals(selId) && "ep".equals(it.kind) && !it.sname.isEmpty() ? it.sname : it.toString());
      String gcn = catNames.get(it.cat); if (gcn == null) gcn = it.cat;
      if (gcn.length() > 0 && catOnRow()) { r.sub = U.s(gcn); r.subOn = true; }
      else if (it.when > 0) { r.sub = U.s(U.whenLabel(it.when)); r.subOn = true; }
      r.srv = U.s(serverOf(it));
    } else {
      // The dead mark is not in the row any more: he asked for the X to go. The favourite star stays exactly where it
      // was in the same expression, and the number keeps its own place, so nothing in the row shifts.
      String nm = (tab == 0 ? no(it, pos) : "") + (isFavItem(it) ? "\u2605 " : "") + (RES.equals(selId) && "ep".equals(it.kind) && !it.sname.isEmpty() ? it.sname : it.toString());
      String tg = tagOf(it);
      if (tg.length() > 0) {
        String cn = catNames.get(it.cat); if (cn == null) cn = it.cat;
        if (!catOnRow()) cn = "";
        r.title = U.s(nm);
        r.sub = U.s((cn.length() > 0 ? cn + " \u00B7 " : "") + tg); r.subOn = true;
      } else if (it.when > 0) {
        r.title = U.s(nm); r.sub = U.s(U.whenLabel(it.when)); r.subOn = true;
      } else if (it.kind.equals("live") && it.cat.length() > 0 && catOnRow()) {
        String cn = catNames.get(it.cat); if (cn == null) cn = it.cat;
        if (cn.length() > 0) {
          android.text.SpannableString ss = new android.text.SpannableString(nm + "    " + cn);
          ss.setSpan(new android.text.style.ForegroundColorSpan(U.DIM), nm.length(), ss.length(), 0);
          ss.setSpan(new android.text.style.AbsoluteSizeSpan(13, true), nm.length(), ss.length(), 0);
          r.title = ss;
        } else r.title = U.s(nm);
      } else r.title = U.s(nm);
    }
    // The two history keys, the bidi wrappers and the badge label are what a rebind used to rebuild: two Spannable
    // allocations, up to four preference reads and a paint measurement per row. They are made here, once.
    r.key = Store.key(it);
    r.bkey = Store.baseKey(it);
    r.badge = shortServer(r.srv);
    r.listTitle = bidi(r.title);
    r.subBidi = bidi(r.sub);
    r.cardTitle = cards ? (U.media3Only(it) ? android.text.TextUtils.concat(r.title, "  \u00B7 Media3") : r.title) : r.title;
    if (rowText.size() >= 192) rowText.clear();
    rowText.put(it, r);
    return r;
  }
  // the account or server an item came from: the grid card's own line, so it shows in a single account too
  String gridTitle(Item it, int pos) {
    boolean live = it.kind.equals("live");
    // Same here: the dead mark is gone, the star and the number are untouched.
    String marks = (live ? no(it, pos) : "") + (isFavItem(it) ? "\u2605 " : "");
    return marks + (live ? it.toString() : stripDupEp(it.toString()));
  }
  String serverOf(Item it) {
    if (it == null || it.acct == null || it.acct.length() == 0) return "";
    String n = acctNames.get(it.acct);
    return n == null ? "" : n;
  }
  // The category belongs on the row only where the rows come from more than one category: All, Recently watched,
  // Favourites, and search results. Inside a single category the pane already says it, and printing it on every row
  // says the same thing twice - which is what he pointed at in the photo.
  boolean catOnRow() {
    if (search != null && search.getText().toString().trim().length() > 0) return true;
    return selId.length() == 0 || RES.equals(selId) || FAV.equals(selId) || LREC.equals(selId);
  }
  String tagOf(Item it) {
    if (!allMode || it.acct == null || it.acct.length() == 0) return "";
    String n = acctNames.get(it.acct);
    return n == null ? "" : n;
  }
  boolean isFavItem(Item it) { Item x = it.kind.equals("ep") ? seriesOf(it) : it; return x != null && favKeys.contains(Store.key(x)); }
  // The item playing in the corner preview, as a key. This is row state of its own, like the favourite star or the
  // dead mark: when it moves, exactly two rows change, and they are rebound in place. Nothing is replaced, no row
  // text is dropped and no height is measured again, so following the current channel cannot cost the list anything.
  String curKey;
  // A channel name that is Arabic, or Arabic and Latin together, used to drag the number to the wrong end of the
  // line: the paragraph took the direction of the first strong character in the name, not of the row. Wrapping the
  // text with an LTR base direction keeps the number first and lets the Arabic run read in its own order.
  static CharSequence bidi(CharSequence s) {
    if (s == null || s.length() == 0) return "";
    // A leading LRM is a strong left-to-right character, so the paragraph's base direction is LTR whatever script
    // the name itself starts with: the number and the dot stay at the left, and an Arabic run inside the name still
    // reads right-to-left in its own order. A SpannableStringBuilder keeps any styling the title already carries.
    android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(s);
    b.insert(0, "\u200E");
    return b;
  }
  boolean isCurrent(Item it) { return curKey != null && curKey.equals(Store.baseKey(it)); }
  void syncCurrent() { syncCurrent(prev == null ? null : prev.current()); }
  void syncCurrent(Item cur) {
    String now = cur == null ? null : Store.baseKey(cur);
    if (now == null ? curKey == null : now.equals(curKey)) return;
    String old = curKey;
    curKey = now;
    for (int p : curPositions(old, now, shown)) bindRowAt(p);
  }
  // the positions, in the rows currently published, of the item that lost the mark and the one that gained it
  int[] curPositions(String oldKey, String newKey, List<Item> rows) {
    if (oldKey == null && newKey == null) return new int[0];
    int a = -1, b = -1;
    for (int i = 0; i < rows.size(); i++) {
      String k = Store.baseKey(rows.get(i));
      if (a < 0 && oldKey != null && k.equals(oldKey)) a = i;
      if (b < 0 && newKey != null && k.equals(newKey)) b = i;
      if ((oldKey == null || a >= 0) && (newKey == null || b >= 0)) break;
    }
    if (a < 0) return b < 0 ? new int[0] : new int[]{b};
    if (b < 0) return new int[]{a};
    return a == b ? new int[]{a} : new int[]{a, b};
  }
  // rebind one row in place: the same child view, the same measured height, the same cached row text
  void bindRowAt(int pos) {
    AbsListView l = lv();
    if (l == null || pos < 0) return;
    int i = pos - l.getFirstVisiblePosition();
    if (i < 0 || i >= l.getChildCount()) return;
    View child = l.getChildAt(i);
    if (child == null || l.getAdapter() == null) return;
    try { l.getAdapter().getView(pos, child, l); } catch (Throwable t) { }
  }
  // Rows whose cached text was dropped on the way in, and the item he was watching, are rebound in place: with the
  // list no longer rebuilt on every return, nothing else would repaint them.
  final List<Item> textDropped = new ArrayList<>();
  boolean textDroppedAll;
  void rebindReturned() {
    Item played = PlayerActivity.lastPlayed;
    PlayerActivity.lastPlayed = null;
    if (played != null) bindRowAt(posOfKey(Store.baseKey(played), shown));   // the progress bar of what he watched
    if (textDroppedAll) {
      AbsListView l = lv();
      if (l != null) for (int i = 0; i < l.getChildCount(); i++) bindRowAt(l.getFirstVisiblePosition() + i);
    } else for (Item it : textDropped) bindRowAt(posOfItem(it, shown));
    textDropped.clear(); textDroppedAll = false;
  }
  int posOfItem(Item it, List<Item> rows) {
    for (int i = 0; i < rows.size(); i++) if (rows.get(i) == it) return i;
    return -1;
  }
  int posOfKey(String k, List<Item> rows) {
    if (k == null) return -1;
    for (int i = 0; i < rows.size(); i++) if (k.equals(Store.baseKey(rows.get(i)))) return i;
    return -1;
  }
  // The favourite star is row state too, and it is not in the catalogue signature any more. When the set changes,
  // only the rows that gained or lost a star are rebuilt, in place, and nothing else is touched.
  private final java.util.Set<String> favKeysShown = new java.util.HashSet<>();
  void syncFavMarks() {
    if (favKeysShown.equals(favKeys)) return;
    for (String k : favKeys) if (!favKeysShown.contains(k)) rebindFav(k);
    for (String k : favKeysShown) if (!favKeys.contains(k)) rebindFav(k);
    favKeysShown.clear(); favKeysShown.addAll(favKeys);
  }
  void rebindFav(String key) {
    for (int i = 0; i < shown.size(); i++) {
      Item it = shown.get(i);
      Item f = it.kind.equals("ep") ? seriesOf(it) : it;
      if (f != null && key.equals(Store.key(f))) { rowText.remove(it); bindRowAt(i); return; }
    }
  }
  // long-press on an item: favorite it, or take it out of the watch history. The category column keeps its own long-press (hide category).
  void itemMenu(int pos) {
    if (pos < 0 || pos >= shown.size()) return;
    final Item it = shown.get(pos);
    final boolean live = it.kind.equals("live");
    boolean hasHist = live ? inLiveHist(it) : Store.pos(this, Store.key(it)) > 10000;
    List<String> opts = new ArrayList<>();
    opts.add(isFavItem(it) ? "Remove from favorites" : "Add to favorites");
    if (hasHist) opts.add(live ? "Remove from Recently watched" : it.kind.equals("ep") ? "Remove this series from Continue watching" : "Remove from Continue watching");
    final String[] arr = opts.toArray(new String[0]);
    U.dlg(new AlertDialog.Builder(this).setTitle(it.toString()).setItems(arr, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { toggleFav(pos); return; }
      U.confirm(MainActivity.this, "Remove " + it.toString() + " from watch history?\nFavorites, accounts and settings stay.", "Remove", new Runnable() { public void run() {
        List<Item> one = new ArrayList<>(); one.add(it);
        int n = Store.removeHistory(MainActivity.this, one);
        U.toast(MainActivity.this, "Removed " + n + " from history");
        applyFilter();
      } });
    } }).setNegativeButton("Cancel", null).show());
  }
  boolean inLiveHist(Item it) {
    String k = Store.baseKey(it);
    for (Item x : Store.liveHist(this)) if (Store.baseKey(x).equals(k)) return true;
    return false;
  }
  // the channel number as the player counts it, so the number on screen is the number he can type
  String continueLabel(Item it, String key) {
    if (!RES.equals(selId)) return "";
    if ("ep".equals(it.kind) && it.sn >= 0 && it.en > 0) return "S" + it.sn + " E" + it.en;
    if ("movie".equals(it.kind)) {
      long p = Store.pos(this, key), d = Store.dur(this, key);
      if (p > 0 && d > 0) return Math.min(100, Math.round(100.0 * p / d)) + "% watched";
    }
    return "";
  }
  // The number belongs to the row's own position in the list the player gets, so it is read at that position.
  String no(Item it, int pos) { int n = pos >= 0 && pos < liveNo.length ? liveNo[pos] : 0; return n <= 0 ? "" : n + ".  "; }
  void setBar(ProgressBar pb, Item it, String key) {
    if(it.continueNext || "live".equals(it.kind) || "series".equals(it.kind)){pb.setVisibility(View.GONE);return;}
    long d=Store.dur(this,key), p=d>0?Store.pos(this,key):0;
    if (!it.continueNext && d > 0 && p > 10000) { pb.setProgress((int) Math.min(1000, p * 1000 / d)); pb.setVisibility(View.VISIBLE); } else pb.setVisibility(View.GONE);
  }
  void toggleFav(int pos) {
    if (pos < 0 || pos >= shown.size()) return;
    Item it = shown.get(pos);
    String shownName = it.toString();
    if (it.kind.equals("ep")) { Item s = seriesOf(it); if (s == null) { U.toast(this, "Open the series and add it to Favorites from there"); return; } it = s; shownName = s.name; }
    boolean on = Store.toggleFav(this, it);
    U.toast(this, (on ? (it.kind.equals("series") ? "Series added to Favorites: " : "Added to Favorites: ") : (it.kind.equals("series") ? "Series removed from Favorites: " : "Removed from Favorites: ")) + shownName);
    // The rows can shift when the list is filtered, so the row that was selected is found again by what it is, not by
    // the position it had: a favourite removed from the Favorites section would otherwise leave the mark one row off.
    String wasId = Store.key(it);
    int wasTop = topOfSelected();
    applyFilter();
    int again = indexOfKey(wasId);
    if (again >= 0) selectKeepingScroll(again, wasTop);
    else U.keepSelected(lv(), Math.min(pos, Math.max(0, shown.size() - 1)));
  }
  // the item that is selected now, by key, and where its row sits on screen: what has to survive a rebuild
  String selectedKey() {
    AbsListView l = lv();
    if (l == null) return null;
    int p = l.getSelectedItemPosition();
    if (p < 0 || p >= shown.size()) return null;
    return Store.key(shown.get(p));
  }
  int topOfSelected() {
    AbsListView l = lv();
    if (l == null) return 0;
    int p = l.getSelectedItemPosition(), first = l.getFirstVisiblePosition();
    if (p < first) return 0;
    View v = l.getChildAt(p - first);
    return v == null ? 0 : v.getTop();
  }
  int indexOfKey(String key) {
    if (key == null) return -1;
    for (int i = 0; i < shown.size(); i++) if (key.equals(Store.key(shown.get(i)))) return i;
    return -1;
  }
  // select a row and put its top back where it was, so a rebuild does not move the list under him
  void selectKeepingScroll(int pos, int top) {
    AbsListView l = lv();
    if (l == null || pos < 0 || pos >= shown.size()) return;
    if (l instanceof ListView) ((ListView) l).setSelectionFromTop(pos, Math.max(0, top));
    else U.keepSelected(l, pos);
  }
  int pendingPos = -1;
  boolean flinging = false, postersOn = true;
  // A fling ending used to rebind every visible row, which is a hitch exactly when he stops scrolling. Nothing
  // needs that rebind: only the posters that were skipped while the list was moving have to be filled in, and
  // they are filled in place, one row at a time.
  void scrollSettled(int st) {
    if (st != AbsListView.OnScrollListener.SCROLL_STATE_IDLE) { flinging = true; prefetchStart=-1;Img.setScrolling(true); return; }
    Img.setScrolling(false);
    boolean was = flinging;
    flinging = false;
    if (was) fillVisiblePosters();
    if (BaseActivity.pointerRecent()) syncSelectionToVisible();
  }
  void releaseRowPoster(View v){
    if(!(v instanceof LinearLayout))return;
    View child=((LinearLayout)v).getChildAt(0);
    if(child instanceof FrameLayout)child=((FrameLayout)child).getChildAt(0);
    if(child instanceof ImageView)Img.unbind((ImageView)child);
  }
  void fillVisiblePosters() {
    if (!postersOn || shown.isEmpty()) return;
    AbsListView l = lv();
    if (l == null) return;
    for (int i = 0; i < l.getChildCount(); i++) {
      int p = l.getFirstVisiblePosition() + i;
      if (p < 0 || p >= shown.size()) continue;
      Item it = shown.get(p);
      boolean liveItem = it.kind.equals("live");
      if ((liveItem && l == list) || it.img.length() == 0) continue;
      View v = l.getChildAt(i);
      if (!(v instanceof LinearLayout)) continue;
      Object tag = v.getTag();
      if (!"l".equals(tag) && !"g".equals(tag)) continue;
      View c0 = ((LinearLayout) v).getChildAt(0);
      if (c0 instanceof FrameLayout) c0 = ((FrameLayout)c0).getChildAt(0);
      if (!(c0 instanceof ImageView)) continue;
      ImageView iv = (ImageView) c0;
      if (iv.getDrawable() != null || iv.getWidth() <= 0 || iv.getHeight() <= 0) continue;
      Img.load(this, iv, it.img, true, iv.getWidth(), iv.getHeight(), !liveItem);
    }
  }
  // After a wheel or drag scroll the selection stayed on the row it was on before: the highlight scrolled away
  // and the next key press jumped the list back to it. The selection now follows the top row that is fully
  // visible, and setting it to a row that is already on screen does not move the list.
  void syncSelectionToVisible() {
    AbsListView l = lv();
    if (l == null || shown.isEmpty() || !l.hasFocus()) return;
    int f = l.getFirstVisiblePosition();
    View c = l.getChildAt(0);
    if (c != null && c.getTop() < 0 && f + 1 < shown.size()) f++;
    if (f >= 0 && f < shown.size() && l.getSelectedItemPosition() != f) l.setSelection(f);
  }
  void saveNav(int pos) {
    Store.sp(this).edit().putInt("nav_tab", tab).putString("nav_sel", selId == null ? "\u0002" : selId).putInt("nav_pos", pos).apply();
  }
  // What a press went down on, remembered by identity instead of by view. A load landing between the press and the
  // click replaces the row views, and the click that arrived afterwards used to be thrown away by the "is this still
  // the view I pressed" guard - that is the press he had to make again and again. Remembering the item and the
  // category means the press lands on the thing he pressed, whatever the list looks like by the time the click
  // arrives. The memory is short: a press more than a few seconds old is not a press he is still making.
  String pressKey, pressCat;
  long pressAt;
  static final long PRESS_MEMORY_MS = 4000;

  void rememberPress(AbsListView p, android.view.MotionEvent e) {
    if (e == null || e.getActionMasked() != android.view.MotionEvent.ACTION_DOWN) return;
    int pos = p.pointToPosition((int) e.getX(), (int) e.getY());
    pressAt = ReportLog.now();
    if (p == catList) { pressCat = pos >= 0 && pos < catsView.size() ? catsView.get(pos).id : null; pressKey = null; }
    else { pressKey = pos >= 0 && pos < shown.size() ? Store.key(shown.get(pos)) : null; pressCat = null; }
  }
  int pressedRow() {
    if (pressKey == null || ReportLog.now() - pressAt > PRESS_MEMORY_MS) return -1;
    for (int i = 0; i < shown.size(); i++) if (pressKey.equals(Store.key(shown.get(i)))) return i;
    return -1;
  }
  int pressedCat() {
    if (pressCat == null || ReportLog.now() - pressAt > PRESS_MEMORY_MS) return -1;
    for (int i = 0; i < catsView.size(); i++) if (pressCat.equals(catsView.get(i).id)) return i;
    return -1;
  }

  @Override public boolean onKeyDown(int k, KeyEvent e) {
    // A rebuild can leave the list focused with no row selected, and a press of OK then did nothing at all - one of
    // the presses he had to make again. It lands on the first row on screen instead.
    if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
      AbsListView l = lv();
      if (l != null && l.hasFocus() && !shown.isEmpty()) {
        int sel = l.getSelectedItemPosition();
        if (sel < 0 || sel >= shown.size()) {
          int first = Math.max(0, l.getFirstVisiblePosition());
          if (first < shown.size()) {
            l.setSelection(first);
            ReportLog.note("press_kept how=key reason=no_selection row=" + first);
            open(first);
            return true;
          }
        }
      }
    }
    if (k == KeyEvent.KEYCODE_MENU && lv().hasFocus()) { toggleFav(lv().getSelectedItemPosition()); return true; }
    if (!quranMode && tab == 0 && (k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) && prev != null && prev.isShowing()) {
      if (prev.current() != null) expandItem(prev.current());
      return true;
    }
    if (k == KeyEvent.KEYCODE_ESCAPE) { onBackPressed(); return true; }
    return super.onKeyDown(k, e);
  }

  // coming back from the player: put the preview column back (or take it away) here, before the window is
  // laid out again, so the list never draws at full width and then jumps to 30 / 40 / 30
  @Override protected void onStart() {
    super.onStart();
    if (!toPlayer) return;
    toPlayer = false;
    Item back = PlayerActivity.peekBack();
    if (back != null && prev != null && prev.enabled()) prev.play(back);
    applyPreviewPad();
  }
  @Override protected void onPause() { super.onPause(); rememberRowState(); if (data != null) saveNav(Math.max(0, lv().getFirstVisiblePosition() == 0 && !lv().hasFocus() ? 0 : lv().getSelectedItemPosition())); }
  // What can change about a row while he is away: its favourite mark and, on Live, its dead mark. The snapshot is
  // taken on the way out, so coming back only rebuilds the rows that actually changed.
  private java.util.Set<String> favAtPause, deadAtPause;
  void rememberRowState() {
    try {
      favAtPause = new java.util.HashSet<>(favKeys);
      deadAtPause = Store.deadMarks(this);
    } catch (Throwable t) { favAtPause = null; deadAtPause = null; }
  }
  // The whole row-text cache used to be dropped on every return from the player, so every visible row rebuilt its
  // text and its measured height on the way back. Now only the rows whose favourite or dead mark changed are dropped,
  // and when nothing changed nothing is dropped at all.
  void dropChangedRowText() {
    textDropped.clear(); textDroppedAll = false;
    if (favAtPause == null || deadAtPause == null) { rowText.clear(); textDroppedAll = true; return; }   // no snapshot: fall back to a full drop
    java.util.HashSet<String> favNow = new java.util.HashSet<>();
    for (Item f : Store.favs(this, TYPES[tab])) favNow.add(Store.key(f));
    java.util.Set<String> deadNow = Store.deadMarks(this);
    java.util.HashSet<String> favDiff = new java.util.HashSet<>(favNow); favDiff.removeAll(favAtPause);
    java.util.HashSet<String> favGone = new java.util.HashSet<>(favAtPause); favGone.removeAll(favNow);
    java.util.HashSet<String> deadDiff = new java.util.HashSet<>(deadNow); deadDiff.removeAll(deadAtPause);
    java.util.HashSet<String> deadGone = new java.util.HashSet<>(deadAtPause); deadGone.removeAll(deadNow);
    boolean favChanged = !favDiff.isEmpty() || !favGone.isEmpty();
    boolean deadChanged = !deadDiff.isEmpty() || !deadGone.isEmpty();
    if (!favChanged && !deadChanged) return;      // nothing changed while he was away: keep every row's text
    java.util.Iterator<java.util.Map.Entry<Item, RowText>> it = rowText.entrySet().iterator();
    while (it.hasNext()) {
      Item x = it.next().getKey();
      if (deadChanged && x.kind.equals("live")) {
        String b = Store.baseKey(x);
        if (deadDiff.contains(b) || deadGone.contains(b)) { it.remove(); textDropped.add(x); continue; }
      }
      if (favChanged) {
        Item f = x.kind.equals("ep") ? seriesOf(x) : x;
        if (f != null) { String k = Store.key(f); if (favDiff.contains(k) || favGone.contains(k)) { it.remove(); textDropped.add(x); } }
      }
    }
    favAtPause = favNow;
    deadAtPause = deadNow;
  }
  // The header says which build is running, and when a newer one is known it says so and can be pressed with the
  // pointer. The offer must not depend on a dialog he might not be looking at when it appears: he never saw one at all.
  void refreshVersion() {
    try {
      final String n = Updater.newerName();
      hdrVersion.setText(n.length() > 0 ? "Update: " + n : Updater.versionLabel(this));
      hdrVersion.setTextColor(n.length() > 0 ? 0xFF7CD992 : U.DIM);
      // clickable, never focusable: the remote's path through the header must not change because a version is waiting
      hdrVersion.setFocusable(false); hdrVersion.setClickable(true);
      hdrVersion.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Updater.offerNow(MainActivity.this); } });
    } catch (Throwable ignored) { }
  }
  boolean firstResume = true;
  @Override protected void onResume() {
    super.onResume();
    Diag.begin("resume");
    dropChangedRowText();      // only the rows whose favourite or dead mark changed while he was away
    for (int i = 0; i < tstate.length; i++) if (i != tab) tstate[i].query = null; // player/settings may change saved rows
    // The update check is a network round trip and it must never stand in front of the first picture or the first list.
    // On the first resume it waits until the screen has drawn; later resumes check as they always did.
    if (firstResume) { firstResume = false; if (mainRoot != null) mainRoot.postDelayed(new Runnable() { public void run() {
      try { if (!isFinishing() && !isDestroyed()) Updater.autoCheck(MainActivity.this); } catch (Throwable ignored) { }
    } }, 2500); }
    else Updater.autoCheck(this);   // every later return from the background, throttled inside
    refreshVersion();               // a version found at launch is named in the header, not only in a dialog
    postersOn = Img.enabled(this);
    applyPreviewPad();
    boolean newSearch = PlayerActivity.wantNewSearch;
    PlayerActivity.wantNewSearch = false;
    if (gridAdapter == null) return;
    invalidateAccountHeader();
    String key = accountContext();
    if (headerAccounts.isEmpty()) { noAccount = true; invalidateAccountHeader(); return; }
    // What he left: the category he opened the channel from, and the row that was selected. Every rebuild below - an
    // account-scope change, a re-fetch, a new filter pass - has to put both back. Landing on All with nothing selected
    // after watching a channel is the fault this keeps from happening.
    final String keepCat = selId;
    final String keepRow = search.getText().length() == 0 ? selectedRowKey() : "";
    if (!key.equals(loadedFor)) { selId = keepCat; selectTab(tab, false); }
    else if (data != null) {
      // coming back from the player/series screen: same search text, same results, same scroll/focus position
      boolean hadFocus = lv().hasFocus();
      int fv = lv().getFirstVisiblePosition(), selp = lv().getSelectedItemPosition();
      applyFilter();
      int want = hadFocus && selp >= 0 ? selp : fv;
      boolean searching = search.getText().length() > 0;
      if (want >= 0 && want < shown.size()) { U.keepSelected(lv(), want); if (hadFocus || searching) lv().requestFocus(); }
      else if (searching && !shown.isEmpty()) lv().requestFocus();
    }
    restoreSelection(keepCat, keepRow);
    rebindReturned();          // the rows whose mark changed, and the progress bar of what he just watched
    syncCurrent();             // the channel in the corner is row state: keep it in step with what is playing
    revealCategory();          // the category column follows the category he is on, the list keeps its own scroll
    if (newSearch) { navStage = 0; search.requestFocus(); search.selectAll(); U.showIme(search); }
    // The corner preview starts after the list has been drawn: building an engine on the drawing thread used to
    // hold the whole screen on a return from Live.
    if (PlayerActivity.peekBack() != null) {
      android.view.View host = lv() != null ? lv() : mainRoot;
      if (host != null) host.post(new Runnable() { public void run() {
        if (isFinishing() || isDestroyed()) return;
        pickUpPlayerBack();
      } });
      else pickUpPlayerBack();
    }
    restorePlayerOrigin();
    applyReadout();
    Diag.end("resume", "tab=" + tab + " shown=" + shown.size());
    Diag.flush(this);
  }
  // Leaving the player puts him back where he started, from what the launch recorded: the Quran view with the same
  // reciter, recitation and surah, or the catalogue tab he was on. The origin is consumed here, so a later resume
  // (a call, the updater) cannot drag him back to the player's screen.
  // Put the last start readout in the header gap. It is measured against the space the row actually has left once
  // every button has taken its width: if it does not fit, it is not shown at all.
  void applyReadout() {
    if (hdrReadout == null || row1 == null) return;
    String txt = tab == 0 && !quranMode && prev != null && prev.enabled() ? prev.playbackReadout() : "";
    if (txt == null || txt.trim().length() == 0) { hdrReadout.setVisibility(View.GONE); return; }
    // the search field shrinks by weight to make this room, so the label only has to fit its own text
    hdrReadout.setText(txt);
    hdrReadout.setMaxWidth(U.dp(this, 220));
    hdrReadout.setVisibility(View.VISIBLE);
  }

  void restorePlayerOrigin() {
    String o;
    try { o = PlayerActivity.origin(this); } catch (Throwable t) { return; }
    if (o == null || o.length() == 0) return;
    PlayerActivity.clearOrigin(this);
    if(o.startsWith("radio|")){enterQuran();if(quran!=null)quran.restoreRadio(o.substring(6));}
    else if (o.startsWith("quran|")) {
      String[] p = o.split("\\|");
      enterQuran();
      if (quran != null && p.length >= 4) {
        int n = 0;
        try { n = Integer.parseInt(p[3]); } catch (Throwable ignored) { }
        quran.restoreFrom(p[1], p[2], n);
      }
      Diag.begin("return");
      Diag.end("return", "quran " + (p.length >= 3 ? p[2] : ""));
    } else if (o.startsWith("tab|")) {
      int t = -1;
      try { t = Integer.parseInt(o.substring(4)); } catch (Throwable ignored) { }
      if (t >= 0 && t <= 2) {
        if (quranMode) leaveQuran();
        if (t != tab) selectTab(t, false);
      }
      Diag.begin("return");
      Diag.end("return", "tab " + t);
    }
  }

  // Back in the full player hands the live channel back here, so it keeps running in the corner preview and
  // he can switch channels without waiting for the list. The list stays on what he came from (his category or
  // his search results); the category only moves when the playing channel is not in the current list, which
  // happens when he zapped into another category inside the player.
  void pickUpPlayerBack() {
    Item back = PlayerActivity.peekBack();
    if (back == null) return;
    Diag.begin("preview");
    boolean on = prev != null && prev.enabled();
    PlayerActivity.takeBack();          // consumed either way: a stale handover must never come back later
    if (!on || quranMode) { syncCurrent(); Diag.end("preview", "off"); return; }   // no corner preview: the channel is closed
    if (tab != 0) { syncCurrent(); Diag.end("preview", "not live"); return; } // Movies and Series have no preview panel
    restoreSelection(back);
    prev.play(back);
    syncCurrent();                      // the row that gained the mark, and the one that lost it
    Diag.end("preview", "played");
  }
  // coming back from full screen puts the list back where he was: the channel he was watching is selected and
  // centred in the list, and its category is highlighted in the category column, so he sees where he is without
  // scrolling. Works whether or not the corner preview is switched on.
  void restoreSelection(Item back) {
    if (back == null) return;
    int p = PlayerActivity.find(shown, back);
    if (p < 0 && search.getText().length() > 0) {          // a search is hiding it: drop the search so it can show
      search.setText(""); applyFilter(); p = PlayerActivity.find(shown, back);
    }
    String want = back.cat;
    if (p < 0 && want != null && want.length() > 0 && !want.equals(selId)) {
      for (Cat c : cats) if (c.id.equals(want)) { selId = want; applyFilter(); break; }
      p = PlayerActivity.find(shown, back);
    }
    if (p >= 0) revealItem(p);
    int ci = catsView.indexOf(cats.isEmpty() ? null : cats.get(Math.min(catSel, cats.size() - 1)));
    if (ci < 0 && catSearch != null && catSearch.getText().length() > 0) {   // category search is hiding it
      catSearch.setText(""); refreshCatView();
      ci = catsView.indexOf(cats.isEmpty() ? null : cats.get(Math.min(catSel, cats.size() - 1)));
    }
    if (ci >= 0) revealCategory();
    catAdapter.replace(catsView);
    if (!lv().requestFocus() && lv().isInTouchMode()) lv().requestFocusFromTouch();   // the remote, or the pointer
  }
  // Bring the highlighted category into view without touching the item list: on a return from the player, and on
  // open with a saved category, he should not have to scroll the category column to find where he is.
  int lastRevealedCat = -1;   // the category row the column was last brought to
  void revealCategory() {
    if (catList == null || cats.isEmpty()) return;
    int ci = catsView.indexOf(cats.get(Math.max(0, Math.min(catSel, cats.size() - 1))));
    if (ci < 0) return;
    // Only when the category itself changed. This is called from the list's own selection change too, and moving the
    // column on every list scroll is what made the two panes scroll as one.
    if (ci == lastRevealedCat && catList.getFirstVisiblePosition() <= ci && catList.getLastVisiblePosition() >= ci) return;
    lastRevealedCat = ci;
    int first = catList.getFirstVisiblePosition(), last = catList.getLastVisiblePosition();
    if (last > first && ci >= first && ci <= last) return;      // already on screen: leave the column alone
    int h = catList.getHeight();
    View v = catList.getChildAt(0);
    int rh = v != null && v.getHeight() > 0 ? v.getHeight() : U.dp(this, 48);
    int rows = h > 0 ? Math.max(1, h / rh) : 1;
    catList.setSelection(Math.max(0, ci - rows / 2));            // centred, so it is obvious which one is current
  }
  // bring the row into view with a little context above and below instead of jamming it against the top edge
  void revealItem(int p) {
    if (p < 0) return;
    if (gridMode()) { grid.setSelection(p); return; }
    int h = list.getHeight(), rh = U.dp(this, 48);
    View v = list.getChildAt(0);
    if (v != null && v.getHeight() > 0) rh = v.getHeight();
    list.setSelectionFromTop(p, Math.max(0, h / 2 - rh / 2));
  }
  @Override protected void onDestroy() { closed=true;++gen;++filterGen;removeTimingDraw();hd.removeCallbacks(filterRun);super.onDestroy(); }
  @Override protected void onStop() { super.onStop(); if (prev != null) prev.stop(); Preview.dropParked(); Store.sp(this).edit().putInt("startfail", 0).apply(); Img.trimAsync(this); }
  @Override String crashScreen() { return quranMode ? "Quran" : "Catalogue / " + LABELS[tab]; }
  @Override public void onWindowFocusChanged(boolean has) { super.onWindowFocusChanged(has); if (has) applyPreviewPad(); }
  @Override protected void onSaveInstanceState(Bundle o) {
    super.onSaveInstanceState(o);
    if (search != null) o.putString("q", search.getText().toString());
  }

  // the corner preview sits bottom right over the list, so the live list reserves that band at the
  // bottom and no row can ever be drawn under it. Other tabs have no preview and keep their height.
  // the preview is anchored bottom right, and the list narrows beside it instead of stopping above it: the
  // list keeps its full height and loses width exactly where the box sits, so no row can ever be under the box
  void applyPreviewPad() {
    // the player is opening or closing: keep the layout exactly as it is, so there is no reflow to see
    if (toPlayer) return;
    // The preview panel is the Home tab's. On Movies and Series the list takes the whole content width, so a live
    // channel running in the corner is stopped when he moves to those tabs: leaving it playing with no box on
    // screen would hide the picture and keep the sound going.
    boolean liveTab = tab == 0 && !quranMode;
    if (!liveTab && prev != null && prev.isShowing()) prev.stop();
    boolean on = liveTab && prev != null && prev.enabled() && prev.isShowing();
    prevOn = on;
    // on Home the column never goes away; only what sits in it changes, so nothing beside it can move
    // the column keeps its place on Home whatever the column count; on the other sections there is no preview at
    // all, and the column is taken out of the layout so not one pixel of it is left at the right edge
    if (prevCol != null) {
      prevCol.setVisibility(liveTab ? View.VISIBLE : View.GONE);
      if (!liveTab) {
        android.view.ViewGroup.LayoutParams pl = prevCol.getLayoutParams();
        if (pl instanceof LinearLayout.LayoutParams && ((LinearLayout.LayoutParams) pl).weight != 0) {
          ((LinearLayout.LayoutParams) pl).weight = 0; prevCol.setLayoutParams(pl);
        }
      }
    }
    if (prevIdle != null) {
      boolean off = !Store.sp(this).getBoolean("preview", true);
      prevIdle.setVisibility(on ? View.GONE : View.VISIBLE);
      idleTitle.setText(off ? "Preview is off" : "Nothing playing");
      idleHint.setText(off ? "Turn it on in Settings > Preview" : "Press OK on a channel to see it here");
    }
    // the list and the grid keep their whole band: the strip is a column of its own now, never a margin
    if (list != null) {
      FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) list.getLayoutParams();
      if (lp.rightMargin != 0) { lp.rightMargin = 0; list.setLayoutParams(lp); }
      list.setPadding(0, 0, 0, 0); list.setClipToPadding(true);
    }
    if (grid != null) {
      FrameLayout.LayoutParams gp = (FrameLayout.LayoutParams) grid.getLayoutParams();
      if (gp.rightMargin != 0) { gp.rightMargin = 0; grid.setLayoutParams(gp); }
      grid.setPadding(0, 0, 0, 0); grid.setClipToPadding(true);
    }
    applyWidths();
    applyReadout();
    if (U.diagOn(this) && com.egymayor.tv.BuildConfig.DEBUG) android.util.Log.i("EgyMayorPad", "previewCol=" + on + " tab=" + tab + " listW=" + (list == null ? -1 : list.getWidth()));
  }
  // The suffix slot in the search field: a compound drawable, so there is no overlay to eat a click and no second
  // view to take the field's width. Empty text means zero width. Long text ellipsizes to the cap instead of pushing
  // the field, and the height is always the same, so the row cannot move when the words change.
  static class FieldSuffix extends android.graphics.drawable.Drawable {
    final android.text.TextPaint p = new android.text.TextPaint();
    final android.text.TextPaint vp = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    final String version;
    String t = ""; View host; int pad, maxW, curColor;
    FieldSuffix(Context c, float sizePx) {
      p.setAntiAlias(true); p.setColor(U.DIM); curColor = U.DIM; p.setTextSize(sizePx);
      p.setTextAlign(android.graphics.Paint.Align.RIGHT);
      pad = U.dp(c, 10); maxW = U.dp(c, 200);
      version = Updater.versionLabel(c);
      vp.setTextSize(U.dp(c, 11)); vp.setColor(U.DIM); vp.setTextAlign(android.graphics.Paint.Align.RIGHT);
    }
    void set(String s, int color) {
      s = s == null ? "" : s;
      CharSequence cut = s.length() == 0 ? "" : android.text.TextUtils.ellipsize(s, p, maxW, android.text.TextUtils.TruncateAt.END);
      String ns = cut.toString();
      if (ns.equals(t) && color == curColor) return;
      t = ns; curColor = color; p.setColor(color); invalidateSelf();
      if (host instanceof TextView) ((TextView) host).setCompoundDrawablesWithIntrinsicBounds(null, null, this, null);
    }
    public int getIntrinsicWidth() {
      return (int) Math.ceil(vp.measureText(version) + p.measureText(t)) + pad * (t.length() == 0 ? 1 : 2);
    }
    // the last channel's start readout, or empty when the player has not reported one yet

    // never taller than the field's own line, so the field and the row keep the same height in every state
    public int getIntrinsicHeight() { return host instanceof TextView ? ((TextView) host).getLineHeight() : (int) Math.ceil(p.getTextSize()); }
    public void draw(android.graphics.Canvas c) {
      android.graphics.Rect b = getBounds();
      float right = b.right - pad / 2f;
      float mid = b.top + b.height() / 2f;
      // the version, and beside it the last channel's start readout: channel, decoder, seconds to first frame
      // the version is its own label beside the readout now, so the field's suffix carries the status only
      // nothing is drawn inside the field's right edge any more: the status, the readout and the version are labels
      // of their own in the row, so the field's own text is never covered
    }
    public void setAlpha(int a) { }
    public void setColorFilter(android.graphics.ColorFilter f) { }
    public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
  }

  // The account control: one list with All accounts as its first entry, then every account, then the way to the
  // accounts screen. The dot marks the state that is on, and the button itself carries the same state in words.
  TextView hdrStatus;    // "40 channels", "Loading...", "Refresh failed": its own label, not inside the field
  TextView hdrReadout;   // channel, decoder and seconds to first frame, at the right end of the search row
  TextView hdrVersion;   // the version label, beside the readout
  Button sortBtn;
  Button quranTab;            // the fourth tab: it switches this screen into the Quran view, not a fourth section
  QuranScreen quran;
  FrameLayout quranHost;   // holds the Quran view, which is built on first use
  LinearLayout qPanes;        // the catalogue panes, hidden while the Quran view is showing
  boolean quranMode;
  Button orientBtn;    // the screen lock, and which one is on
  TextView sizeColSummary;   // what the Size and Columns panel is set to, under both groups
  boolean noAccount;   // no account saved: Quran works, the sections say so, the header offers the way in
  android.widget.HorizontalScrollView hrow2;
  static final String[] SORT_SHORT = {"Sort", "A-Z", "Z-A", "Channel", "Newest"};
  // The Size button opens the panel the old build had: card size on the left, columns on the right, both applied the
  // moment one is picked and the panel left open. Both are the settings the Settings rows carry, per section, so
  // nothing here is a second copy: it writes the same keys the rows write.
  android.widget.ScrollView sizeColumnsPanel() {
    final Button[] sizeBtns = new Button[3];
    final Button[] colBtns = new Button[10];
    LinearLayout cols = new LinearLayout(this);
    cols.setOrientation(LinearLayout.HORIZONTAL);
    int gap = U.dp(this, 14);
    cols.setPadding(gap, gap / 2, gap, gap / 2);
    cols.setBackgroundColor(U.BG);   // the panel's own ground, so its headings read on it wherever it is shown

    LinearLayout left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    TextView hs = new TextView(this); hs.setText("Size"); hs.setTextColor(U.TXT); hs.setTextSize(15);
    hs.setPadding(U.dp(this, 2), 0, 0, U.dp(this, 6));
    left.addView(hs, new LinearLayout.LayoutParams(-1, -2));
    for (int i = 0; i < 3; i++) {
      final int v = i;
      Button b = U.btn(this, U.TXT_NAMES[i]);
      U.header(b);
      b.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
      b.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
        // the same setting the Settings row used to carry: stored, applied, and the screen rebuilt, because every
        // view is built at the old font scale and only a rebuild gives them the new one
        Store.sp(MainActivity.this).edit().putInt("txtsize", v).apply();
        U.applyTextScale(MainActivity.this);
        recreate();
      } });
      sizeBtns[i] = b;
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, U.dp(this, 44));
      lp.bottomMargin = U.dp(this, 8);
      left.addView(b, lp);
    }
    TextView foot = new TextView(this);
    foot.setText("Applies at once.\nBack or Close when done.");
    foot.setTextColor(U.DIM); foot.setTextSize(12);
    foot.setPadding(U.dp(this, 2), U.dp(this, 4), 0, 0);
    left.addView(foot, new LinearLayout.LayoutParams(-1, -2));
    sizeColSummary = new TextView(this);
    sizeColSummary.setTextColor(U.DIM); sizeColSummary.setTextSize(12);
    sizeColSummary.setPadding(U.dp(this, 2), U.dp(this, 4), 0, 0);
    left.addView(sizeColSummary, new LinearLayout.LayoutParams(-1, -2));

    LinearLayout right = new LinearLayout(this);
    right.setOrientation(LinearLayout.VERTICAL);
    TextView hc = new TextView(this); hc.setText("Columns (1 to 10)"); hc.setTextColor(U.TXT); hc.setTextSize(15);
    hc.setPadding(U.dp(this, 2), 0, 0, U.dp(this, 6));
    right.addView(hc, new LinearLayout.LayoutParams(-1, -2));
    for (int i = 1; i <= 10; i++) {
      final int n = i;
      Button b = U.btn(this, "Column " + n);
      U.header(b);
      b.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
      b.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
        Store.sp(MainActivity.this).edit().putInt("cols" + tab, n).apply();
        applyCards(); markSize(sizeBtns, colBtns);
      } });
      colBtns[i - 1] = b;
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, U.dp(this, 40));
      lp.bottomMargin = U.dp(this, 6);
      right.addView(b, lp);
    }
    LinearLayout.LayoutParams lpLeft = new LinearLayout.LayoutParams(0, -2, 1);
    lpLeft.rightMargin = gap;
    cols.addView(left, lpLeft);
    cols.addView(right, new LinearLayout.LayoutParams(0, -2, 1));

    android.widget.ScrollView sc = new android.widget.ScrollView(this);
    sc.setVerticalScrollBarEnabled(false);
    sc.addView(cols);
    android.app.AlertDialog d = U.dlg(new android.app.AlertDialog.Builder(this)
      .setTitle("Size \u00b7 Columns").setView(sc).setNegativeButton("Close", null).create());
    d.show();
    try { d.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.75f), android.view.WindowManager.LayoutParams.WRAP_CONTENT); } catch (Throwable t) { }
    markSize(sizeBtns, colBtns);
    return sc;
  }
  // the dot marks what is on in each column, exactly as the old panel did
  void markSize(Button[] sizeBtns, Button[] colBtns) {
    int curS = U.textSizePos(this), curC = cols();
    // The chosen value is the one filled with the accent, not the one with a dot in front of its own label: the dot
    // put the state inside the text, so Size and Columns looked like two identical columns of buttons.
    for (int i = 0; i < sizeBtns.length; i++) markOne(sizeBtns[i], i == curS, U.TXT_NAMES[i]);
    for (int i = 0; i < colBtns.length; i++) markOne(colBtns[i], i + 1 == curC, "Column " + (i + 1));
    if (sizeColSummary != null) sizeColSummary.setText(U.TXT_NAMES[curS] + " \u00B7 " + curC + (curC == 1 ? " column" : " columns"));
  }
  void markOne(Button b, boolean on, String label) {
    if (b == null) return;
    b.setText(label);
    b.setTextColor(on ? Color.WHITE : U.TXT);
    b.setBackgroundDrawable(on ? U.rr(this, U.accent(this), U.accent(this), 0) : U.rr(this, U.SURF2));
  }
  // both settings are layout, so the screen is re-laid out behind the open panel instead of being rebuilt
  void applyCards() {
    applyView();
    notifyItemsChanged();
    refreshViewLabels();
  }
  void setAccountLabel() {
    if (noAccount) { acctBtn.setText("Add account"); acctBtn.setContentDescription("Add account"); return; }
    String n = Store.ALL.equals(headerActive) ? "All accounts" : acctNames.get(headerActive);
    if (n == null) n = headerAccounts.isEmpty() ? "" : headerAccounts.get(0).name;
    acctBtn.setText(acctShort ? "Account" : n);
    acctBtn.setContentDescription("Account: " + n);
  }
  void refreshViewLabels() {
    if (viewBtn != null) viewBtn.setText(gridMode() ? "Grid" : "List");
    if (sortBtn != null) sortBtn.setText("Sort");
    if (row1 != null) row1.post(new Runnable() { public void run() { spreadHeader(); } });
  }
  // The header row is one tight group starting at the left edge: every button keeps the width it measured at and the
  // gap between two buttons is the same everywhere and small, so the whole row fits inside the screen instead of
  // being spread across it. Nothing is stretched, shrunk or dropped to make it fit. If a panel is ever narrower than
  // the row, the row scrolls rather than cutting a label, which is what the scroller above it is for.
  void spreadHeader() {
    if (row1 == null || hrow == null) return;
    final int n = row1.getChildCount();
    if (n == 0) return;
    // The space between controls is the first place the row takes room from, and it is taken by measurement, not by a
    // number guessed here: the row's total is measured at 8 dp and the gap comes down a dp at a time until the row
    // fits the viewport, and never below 2 dp. This is what makes the row fit by construction on a 640 dp box with
    // the glyphs on, in both account scopes, without cutting a word or leaving a button off the screen.
    int gap = U.dp(this, 8);
    setGaps(gap);
    if (row1.getPaddingLeft() != 0) row1.setPadding(0, 0, 0, 0);
    // The row keeps an inset at both ends. With the row exactly the viewport wide, the first and last buttons sat flush
    // against the screen's edge and their rounded corners were cut by it - and a TV overscans, so the last one is
    // partly off the picture on his box. 12 dp a side is inside the 16 dp frame the app already keeps for its dialogs.
    int inset = U.dp(this, 12);
    if (row1.getPaddingLeft() != inset || row1.getPaddingRight() != inset) row1.setPadding(inset, 0, inset, 0);
    int avail = hrow.getWidth() - hrow.getPaddingLeft() - hrow.getPaddingRight() - 2 * inset;
    if (avail <= 0) { row1.requestLayout(); return; }
    // The gap between controls is the first space the row takes back when it does not fit: it comes down a dp at a
    // time by measurement, never below 1 dp. Nothing else about the buttons changes.

    // The account button's label is his own words: it is never shortened and never cut. Its width is the width the
    // word lays itself out at - a StaticLayout on the button's own paint - plus the button's padding, and every other
    // button in the row takes what is left. If the labels together are wider than the viewport the row keeps its
    // widths and scrolls, which is what the scroller above it is for.
    if (acctBtn != null && !noAccount) { acctShort = false; setAccountLabel(); }
    int[] nat = naturalWidths();
    int acctAt = -1;
    for (int i = 0; i < n; i++) if (row1.getChildAt(i) == acctBtn) acctAt = i;
    if (acctAt >= 0) {
      nat[acctAt] = Math.max((int) Math.ceil(layoutWidth(acctBtn.getText().toString(), acctBtn.getPaint()))
          + acctBtn.getTotalPaddingLeft() + acctBtn.getTotalPaddingRight(), acctBtn.getMinimumWidth());
    }
    // The row is the viewport, exactly. The account button keeps the width its label needs and takes no weight; every
    // other control takes a weight in proportion to what it needs. LinearLayout then distributes the space that is
    // actually there, so the row cannot be wider than the screen and nothing can leave it - there is no arithmetic
    // here to disagree with the layout.
    int total = naturalSum(nat, gap);
    while (total > avail && gap > 1) {
      gap -= U.dp(this, 1);
      setGaps(gap);
      total = naturalSum(nat, gap);
    }
    // The row is the viewport, padding inside it: the children share what is left after the inset, so nothing sits on
    // the screen's edge and the row still cannot be wider than the screen.
    int full = hrow.getWidth() - hrow.getPaddingLeft() - hrow.getPaddingRight();
    ViewGroup.LayoutParams rlp = row1.getLayoutParams();
    if (rlp.width != full) { rlp.width = full; row1.setLayoutParams(rlp); }
    for (int i = 0; i < n; i++) {
      View c = row1.getChildAt(i);
      LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) c.getLayoutParams();
      int w, wt;
      // An icon button carries no label, so its share of the row is nothing to divide: it keeps the width its own
      // minimum asks for. Squeezed into a weighted share it was narrower than its corner radius and drew as a pill.
      boolean iconOnly = c instanceof Button && ((Button) c).getText().length() == 0;
      if (c == hspacer) { w = 0; wt = 0; }
      else if (i == acctAt || iconOnly) { w = nat[i]; wt = 0; }   // the whole label, and nothing takes it away
      else { w = 0; wt = Math.max(1, nat[i]); }              // its share of what is left, in proportion to its need
      if (lp.width != w || lp.weight != wt) { lp.width = w; lp.weight = wt; c.setLayoutParams(lp); }
    }
    // The text is set once more after its width is fixed, so the button lays the word out at the width it now has.
    // A Layout built before that width was set centres the word on the old, wider box, and the first letters fall
    // outside the button - which is exactly what the render showed.
    // The label is set once more and the view is marked dirty, so its internal Layout is rebuilt at the width the
    // button now has. Measuring a view with no limit - which is how its natural width is taken - leaves a Layout as
    // wide as the limit was, and a centred Layout that wide draws the word off the middle of its own button.
    // The button is measured once at the width it has been given. A TextView measured with no limit keeps a temporary
    // Layout as wide as VERY_WIDE, and a centred Layout that wide draws the word off the middle of its own button -
    // which is what "counts" in the render was. This measure replaces it with one built at the real width.
    if (acctBtn != null && !noAccount && acctAt >= 0) {
      final int aw = ((LinearLayout.LayoutParams) acctBtn.getLayoutParams()).width;
      if (aw > 0) acctBtn.measure(View.MeasureSpec.makeMeasureSpec(aw, View.MeasureSpec.EXACTLY),
                                  View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      // And once more after the row has laid itself out: the text is set again and the view is measured at the width
      // it ended up with, so its Layout is built there and the word cannot be centred on a wider box.
      row1.post(new Runnable() { public void run() {
        if (acctBtn == null) return;
        acctBtn.setText(acctBtn.getText());
        if (aw > 0) acctBtn.measure(View.MeasureSpec.makeMeasureSpec(aw, View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      } });
    }
    fitHeaderHeight();
  }
  // The row's height is its tallest label, measured from the text that is actually laid out, and every button in the
  // row takes that height. A button can then never be shorter than the line it draws - the cut labels he sent a photo
  // of - and the row carries no air a label does not need. Called after the widths are fixed, because a button's own
  // label layout, and so its height, is only final at the width it was given.
  void fitHeaderHeight() {
    if (row1 == null) return;
    int n = row1.getChildCount();
    if (n == 0) return;
    int need = 0;
    for (int i = 0; i < n; i++) {
      View c = row1.getChildAt(i);
      if (!(c instanceof Button)) continue;
      Button b = (Button) c;
      int w = b.getWidth();
      if (w > 0) b.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                           View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      android.text.Layout l = b.getLayout();
      // The Layout's own height, which already carries the font's padding, plus the button's raw padding and 2 dp of
      // air. The row's floor is 30 dp, so the row cannot collapse on a box whose font is small either.
      int text = l != null ? l.getHeight() : Math.round(b.getPaint().descent() - b.getPaint().ascent());
      int h = text + b.getPaddingTop() + b.getPaddingBottom() + U.dp(this, 2);
      if (h > need) need = h;
    }
    if (need <= 0) return;
    need = Math.max(need, U.dp(this, 30));
    // A minimum on every button, never a fixed height: the button is then free to grow to the line it draws, and a
    // label can never be drawn past its own button's bottom edge whatever the box's font metrics are.
    for (int i = 0; i < n; i++) {
      View c = row1.getChildAt(i);
      if (!(c instanceof Button)) continue;
      Button b = (Button) c;
      if (b.getMinimumHeight() == need) continue;
      b.setMinHeight(need); b.setMinimumHeight(need);
      b.requestLayout();
    }
  }
  // The width a string lays itself out at, with the paint that will draw it: one line, no wrapping, no ellipsis.
  static float layoutWidth(String t, android.text.TextPaint p) {
    if (t == null || t.length() == 0) return 0;
    if (android.os.Build.VERSION.SDK_INT >= 23) {
      android.text.StaticLayout sl = android.text.StaticLayout.Builder
          .obtain(t, 0, t.length(), p, 1 << 20).setIncludePad(false).build();
      return sl.getLineWidth(0);
    }
    return p.measureText(t);
  }
  // The same gap on both sides of every control in the row, so the spacing is one number and one pass., so the spacing is one number and one pass.
  void setGaps(int gap) {
    int last = row1.getChildCount() - 1;
    for (int i = 0; i <= last; i++) {
      View c = row1.getChildAt(i);
      LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) c.getLayoutParams();
      // The row's own ends carry no gap: that is the row's outer padding, and it is space spent on nothing.
      int l = i == 0 ? 0 : gap, r = i == last ? 0 : gap;
      if (lp.leftMargin != l || lp.rightMargin != r) { lp.leftMargin = l; lp.rightMargin = r; c.setLayoutParams(lp); }
    }
  }
  // Each button's own width, with no limit from the row: the label's width plus its padding.
  int[] naturalWidths() {
    int n = row1.getChildCount();
    int[] out = new int[n];
    for (int i = 0; i < n; i++) {
      View c = row1.getChildAt(i);
      if (c == hspacer) { out[i] = 0; continue; }
      // The account button is never measured with no limit: that measure leaves its internal Layout as wide as the
      // limit was, and a centred Layout that wide draws the word off the middle of its own button. Its width comes
      // from the word itself, below.
      if (c == acctBtn) { out[i] = 0; continue; }
      // forceLayout first: a view that has already been measured answers the same UNSPECIFIED spec from its measure
      // cache with the width it already has, which is how the account button reported 20 dp for a 39 dp word.
      c.forceLayout();
      c.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      out[i] = c.getMeasuredWidth();
    }
    return out;
  }
  int naturalSum(int[] nat, int gap) {
    int t = 0;
    for (int i = 0; i < nat.length; i++) if (row1.getChildAt(i) != hspacer) t += nat[i] + 2 * gap;
    return t;
  }
  // The order is a list, not a cycle: the button says Sort, the list says which order is on, and pressing one
  // applies it. A cycling button could only show the order on its face, which is where the label had to shrink.
  void sortMenu() {
    final int cur = Store.sortMode(this, tab);
    String[] items = new String[Store.SORTS.length];
    for (int i = 0; i < items.length; i++) items[i] = (i == cur ? "\u25CF " : "") + Store.SORTS[i];
    U.dlg(new AlertDialog.Builder(this).setTitle("Sort " + LABELS[tab]).setItems(items, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        Store.setSortMode(MainActivity.this, tab, w);
        holdPointerFocusUntilMove(); catSig = ""; applyFilter(); refreshSortLabel();
      } }).show());
  }
  void refreshSortLabel() { refreshViewLabels(); }
  // The order he asked for, applied once to the visible list the catalogue is built from, so every category, count and
  // channel number below it is in the same order. Channel number sorts on the numeric id where it is numeric.
  void sortVis() {
    int mode = Store.sortMode(this, tab);
    if (mode == 0 || vis.size() < 2) return;
    ReportLog.action = "sort";
    final long t0 = ReportLog.now();
    final java.text.Collator col = java.text.Collator.getInstance();
    final int n = vis.size();
    // One collation key per row and one number per id, computed once. Collator.compare re-folds both strings on every
    // comparison, and a 12,000 row catalogue is about 150,000 comparisons: that is seconds on a TV box's CPU, and it
    // ran on the main thread. The keys sort to exactly the same order and cost one pass to build.
    final java.text.CollationKey[] key = new java.text.CollationKey[n];
    final long[] num = new long[n];
    final String[] acct = new String[n];
    for (int i = 0; i < n; i++) {
      Item it = vis.get(i);
      key[i] = col.getCollationKey(it.name == null ? "" : it.name);
      num[i] = numOf(it.id);
      acct[i] = it.acct == null ? "" : it.acct;
    }
    final Map<String,Integer> rank = new HashMap<>();
    for (int j = 0; j < headerAccounts.size(); j++) rank.put(headerAccounts.get(j).id, j);
    Integer[] order = new Integer[n];
    for (int i = 0; i < n; i++) order[i] = i;
    final int m = mode;
    java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
      public int compare(Integer ia, Integer ib) {
        int a = ia, b = ib;
        if (allMode && !acct[a].equals(acct[b])) {
          Integer ra = rank.get(acct[a]), rb = rank.get(acct[b]);
          return Integer.compare(ra == null ? Integer.MAX_VALUE : ra, rb == null ? Integer.MAX_VALUE : rb);
        }
        if (m == 1) return key[a].compareTo(key[b]);
        if (m == 2) return key[b].compareTo(key[a]);
        if (m == 3) {
          if (num[a] != num[b]) return num[a] < num[b] ? -1 : 1;
          return key[a].compareTo(key[b]);
        }
        if (num[a] != num[b]) return num[a] > num[b] ? -1 : 1;
        return key[a].compareTo(key[b]);
      }
    });
    List<Item> sorted = new ArrayList<>(n);
    for (int i = 0; i < n; i++) sorted.add(vis.get(order[i]));
    vis.clear();
    vis.addAll(sorted);
    ReportLog.action = "idle";
    if (n > 2000) ReportLog.note("sort_ms=" + (ReportLog.now() - t0) + " rows=" + n + " mode=" + m + " tab=" + LABELS[tab]);
  }
  static long numOf(String id) { try { return Long.parseLong(id.trim()); } catch (Throwable t) { return 0; } }
  String tabName() { return tab == 0 ? "Live" : tab == 1 ? "Movies" : "Series"; }
  // Two entries, named after the section he is on. Each one asks first and shows the count, because a clear cannot be
  // undone.
  void tabClearMenu() {
    final String t = tabName();
    final String[] items = {"Clear " + t + " history", "Clear " + t + " favourites"};
    U.dlg(new AlertDialog.Builder(this).setTitle(t).setItems(items, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        if (w == 0) confirmClear(false); else confirmClear(true);
      }
    }).setNegativeButton("Cancel", null).show());
  }
  void confirmClear(final boolean favs) {
    final String t = tabName();
    final int n = favs ? Store.favCount(this, tab) : Store.histCount(this, tab);
    if (n == 0) { U.toast(this, "There is no " + t + (favs ? " favourite" : " history") + " to clear"); return; }
    String what = favs ? (n == 1 ? "1 " + t + " favourite" : n + " " + t + " favourites")
                       : (n == 1 ? "1 " + t + " item in your history" : n + " " + t + " items in your history");
    U.dlg(new AlertDialog.Builder(this).setTitle("Clear " + t + " " + (favs ? "favourites" : "history") + "?")
        .setMessage("This removes " + what + " and any saved playback positions for " + t + ". It cannot be undone, and nothing on the other sections is touched.")
        .setPositiveButton("Clear", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
          if (favs) { Store.clearFavs(MainActivity.this, tab); Store.clearPositions(MainActivity.this, tab); }
          else Store.clearHistory(MainActivity.this, Store.kindOfTab(tab));   // history, positions, the live list and dead marks for this section only
          // the list updates in place through the ordinary filter pass: the rows of this section are rebound, the
          // other sections keep their own catalogues and nothing is rebuilt
          applyFilter();
          updateSuffix();
          U.toast(MainActivity.this, t + (favs ? " favourites cleared" : " history cleared"));
        } })
        .setNegativeButton("Cancel", null).show());
  }
  // The orientation lock: landscape by default, which is what a TV box is, and the phone or tablet can be flipped.
  boolean isLandscapeLocked() {
    try { return Store.sp(this).getBoolean("orientLandscape", true); } catch (Throwable t) { return true; }
  }
  String orientationLabel() { return "Orientation: " + (isLandscapeLocked() ? "landscape" : "portrait"); }

  /**
   * Switch account, the other app's journey in our theme. One list: "All accounts combined (N)" first, then one row
   * per account with its position, name, masked host, the measured address time, when it was last checked, the panel's
   * expiry and connection count, and a dot on the active one. Each account row carries its own up and down buttons,
   * which move it in the stored order and nothing else; the row itself opens that account's menu. "+ Add account" is
   * the way in, and "Import / export / updates..." opens the account panel.
   *
   * Remote: Up and Down walk the rows and wrap, Left and Right move between a row's own buttons, OK presses the one
   * in focus. Mouse and touch press the same buttons.
   */
  void accountMenu() {
    if (noAccount) { startActivity(new Intent(this, LoginActivity.class).putExtra("add", true)); return; }
    final List<Account> accts = Store.accounts(this);
    if (accts.isEmpty()) { startActivity(new Intent(this, LoginActivity.class).putExtra("add", true)); return; }
    final boolean all = Store.activeId(this).equals(Store.ALL);
    final AlertDialog[] hold = new AlertDialog[1];
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(U.dp(this, 10), U.dp(this, 10), U.dp(this, 10), U.dp(this, 10));
    switcherProbed = false;
    fillSwitcher(col, hold, all);
    ScrollView sc = new ScrollView(this);
    sc.addView(col);
    AlertDialog d = new AlertDialog.Builder(this).setTitle("Switch account").setView(sc).create();
    hold[0] = d;
    d.show();
    // The rows carry six facts on one line, so the dialog takes the width it needs: nearly the whole screen on a
    // phone, and no more than 900 dp on a big one, where a wider box would only stretch into a letterbox.
    try {
      int screen = getResources().getDisplayMetrics().widthPixels;
      d.getWindow().setLayout(Math.min(U.dp(this, 900), screen - U.dp(this, 24)),
          android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
    } catch (Throwable ignored) { }
    if (!col.isInTouchMode()) col.post(new Runnable() { public void run() {
      if (col.getChildCount() > 0) col.getChildAt(0).requestFocus();
    } });
  }

  /** One switch row: the shared button shape, left-aligned, one line. */
  Button switcherRow(String label) {
    Button b = U.btn(this, label);
    b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    b.setSingleLine(true);
    b.setEllipsize(android.text.TextUtils.TruncateAt.END);
    return b;
  }

  /** One account row: the name on its own line, the facts on the next. Two labels rather than one that wraps, because
   *  at 360 dp the long name alone took both lines of a wrapping label and pushed the masked host off the row
   *  entirely, which the render showed. The name may be shortened by the screen; the host and the facts never are. */
  LinearLayout switcherCard(String name, String facts) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    Button look = U.btn(this, "");
    box.setBackgroundDrawable(look.getBackground());
    int px = U.dp(this, 10), py = U.dp(this, 6);
    box.setPadding(px, py, px, py);
    box.setFocusable(true);
    // Focusable in touch mode as well: a box driven with an air pointer sits in touch mode, and a view that is only
    // focusable cannot take the focus there - the ring shows, the press does nothing. This costs nothing on a remote.
    box.setFocusableInTouchMode(true);
    box.setClickable(true);
    U.pointerFocus(box);
    android.widget.TextView l1 = new android.widget.TextView(this);
    l1.setText(name);
    l1.setTextSize(14);
    l1.setTextColor(android.graphics.Color.WHITE);
    // The first line carries the name and the masked address, so it wraps rather than ending in an ellipsis: a masked
    // host that is cut is a value he cannot read.
    l1.setSingleLine(true);
    l1.setMaxLines(1);
    android.widget.TextView l2 = new android.widget.TextView(this);
    l2.setText(facts);
    l2.setTextSize(13);
    l2.setTextColor(U.DIM);
    // On a narrow screen the second line wraps rather than ends in an ellipsis: a masked host that is cut is a value
    // he cannot read, and the rule is that the host and the facts are never shortened by the screen.
    // The facts line has the row's full width now that the arrows sit under it, and it wraps instead of truncating
    // at every width: the response time, the last check, the expiry and the connections are all read whole.
    l2.setSingleLine(false);
    l2.setMaxLines(3);
    box.addView(l1, new LinearLayout.LayoutParams(-1, -2));
    if (facts != null && facts.length() > 0) box.addView(l2, new LinearLayout.LayoutParams(-1, -2));
    return box;
  }

  /** The first line of one account's row: the dot when it is the active account, the position, the name. */
  String switcherName(Account a, int pos, boolean active) {
    return (active ? "\u25CF " : "") + (pos + 1) + ". " + a.name;
  }

  /** The second line, Muse's five fields: the address in use, its response time, when the account was last checked,
   *  when the line expires and what the panel allows. Every one of them comes from what the box already holds, with no
   *  probing from this dialog. */
  String switcherFacts(Account a) {
    Servers.Server g = Servers.forAccount(a);
    if (g == null) g = Servers.forAddress(a.server);
    String host = "";
    // A row that has never been measured shows a dash until its first result, rather than leaving the slot empty and
    // then growing the line when a number arrives.
    String speed = "  \u00B7  \u2014";
    if (g != null) {
      String best = Servers.best(g);
      Servers.Addr ba = best == null ? null : Servers.results.get(best);
      // any answer counts, not only a portal login: a firewall's 403 proves the host replied, and its time is real
      if (ba != null && ba.alive && ba.ms > 0) speed = "  \u00B7  " + String.format(java.util.Locale.US, "%.2f s", ba.ms / 1000f);
    }
    // when this account was last checked: the moment its own info came back from the panel, and if that never
    // happened, the last sweep of its group
    long at = Store.acctChecked(this, a.id);
    if (at == 0) at = Servers.checkedAt(g);
    String when = at == 0 ? "" : "  \u00B7  " + age(at);
    // the expiry the panel gave for this account, as a date; the per-host copy is only the fallback
    String exp = "";
    long expAt = Store.acctExp(this, a.id);
    if (expAt > 0) exp = ymd(expAt);
    String conns = "";
    try {
      String h = new java.net.URL(a.server.startsWith("http") ? a.server : "http://" + a.server).getHost();
      if (exp.length() == 0) exp = Store.sp(this).getString("exp_" + h, "");
      conns = Store.sp(this).getString("conn_" + h, "");
    } catch (Throwable ignored) { }
    // WHY this address. A row that says only "in use on 1.82 s" cannot answer the question he asked of it: the list
    // showed a faster address, and nothing said whether the account was pinned there by him or chosen by the app. One
    // short note names the reason, and it is the same wording on both screens.
    String pv = a.pin == null ? "" : a.pin.trim();
    String why = pv.length() > 0 ? "pinned by you" : (g == null ? "" : "quickest that lets you in");
    // the facts line: no address, because the address rides on the name line above it
    String out = (speed + when).replaceFirst("^  \u00B7  ", "");
    if (why.length() > 0) out = (out.length() > 0 ? out + "  \u00B7  " : "") + why;
    return out
        + (exp.length() > 0 ? (out.length() > 0 ? "  \u00B7  " : "") + "exp " + exp : "")
        + (conns.length() > 0 ? (out.length() > 0 || exp.length() > 0 ? "  \u00B7  " : "") + "conn " + conns : "");
  }

  /** The address this account actually goes out on, masked the way every other screen masks one. */
  String switcherHost(Account a) {
    String use = Servers.inUse(a);
    String m = Servers.mask(use.length() > 0 ? use : a.server);
    // the scheme is the same on every row of a panel, so the single line drops it: mhi****.cfd:2095, not http://...
    return m.replaceFirst("^https?://", "");
  }

  /** The month a panel date falls in: the single-line row says exp 2033-02, not the whole day. */
  static String ym(long seconds) {
    java.util.Calendar c = java.util.Calendar.getInstance();
    c.setTimeInMillis(seconds * 1000L);
    return String.format(java.util.Locale.US, "%04d-%02d",
        c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1);
  }

  /** An age in as few characters as it can be said: just now, 7m, 4h, 2d. */
  static String ageShort(long at) {
    long m = Math.max(0, (System.currentTimeMillis() - at) / 60000L);
    if (m < 1) return "just now";
    if (m < 60) return m + "m";
    long h = m / 60;
    if (h < 24) return h + "h";
    return (h / 24) + "d";
  }

  /** One account on one line, Muse's fields abbreviated so the line stays whole: the name, the masked address in
   *  use, the response time, when it was last checked, the expiry month and the connections. */
  String switcherLine(Account a, int pos, boolean active) {
    Servers.Server g = Servers.forAccount(a);
    if (g == null) g = Servers.forAddress(a.server);
    String host = switcherHost(a);
    StringBuilder b = new StringBuilder();
    b.append(active ? "\u25CF " : "").append(pos + 1).append(". ").append(a.name).append(" \u00B7 ").append(host);
    if (g != null) {
      String best = Servers.best(g);
      Servers.Addr ba = best == null ? null : Servers.results.get(best);
      if (ba != null && ba.portal() && ba.alive)
        b.append(" \u00B7 ").append(String.format(java.util.Locale.US, "%.2f s", ba.ms / 1000f));
    }
    long at = Store.acctChecked(this, a.id);
    if (at == 0) at = Servers.checkedAt(g);
    if (at > 0) b.append(" \u00B7 ").append(age(at));
    long expAt = Store.acctExp(this, a.id);
    String exp = expAt > 0 ? ymd(expAt) : "";
    String conns = "";
    try {
      String h = new java.net.URL(a.server.startsWith("http") ? a.server : "http://" + a.server).getHost();
      if (exp.length() == 0) exp = Store.sp(this).getString("exp_" + h, "");
      conns = Store.sp(this).getString("conn_" + h, "");
    } catch (Throwable ignored) { }
    if (exp.length() > 0) b.append(" \u00B7 exp ").append(exp);
    if (conns.length() > 0) b.append(" \u00B7 ").append(conns);
    return b.toString();
  }

  /** A panel date as a date: exp_date comes as seconds since the epoch, and the row says 2033-03-09. */
  static String ymd(long seconds) {
    java.util.Calendar c = java.util.Calendar.getInstance();
    c.setTimeInMillis(seconds * 1000L);
    return String.format(java.util.Locale.US, "%04d-%02d-%02d",
        c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH));
  }

  static String age(long at) {
    long m = Math.max(0, (System.currentTimeMillis() - at) / 60000L);
    if (m < 1) return "just now";      // a check that has just finished is not "0m ago"
    if (m < 60) return m + "m ago";
    long h = m / 60, r = m % 60;
    return r == 0 ? h + "h ago" : h + "h " + r + "m ago";
  }

  // One probe sweep per time the switcher opens, never one per rebuild: a rebuild happens when a result lands.
  boolean switcherProbed = false;
  void probeSwitcher(final LinearLayout col, final AlertDialog[] hold, final boolean all) {
    if (switcherProbed) return;
    switcherProbed = true;
    final java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(0);
    for (Account a : Store.accounts(this)) {
      String u = Servers.inUse(a);
      if (u == null || u.length() == 0) u = a.server;
      if (u == null || u.length() == 0 || Servers.fresh(u, 5 * 60 * 1000L)) continue;
      left.incrementAndGet();
      Servers.probeForDisplay(u, hd, new Runnable() { public void run() {
        if (left.decrementAndGet() <= 0) fillSwitcher(col, hold, all);
      } });
    }
  }

  /** The whole list, rebuilt in place after a move so the order and the focus stay put. */
  void fillSwitcher(final LinearLayout col, final AlertDialog[] hold, final boolean all) {
    col.removeAllViews();
    final List<Account> accts = Store.accounts(this);
    final String active = Store.activeId(this);
    final List<View[]> grid = new ArrayList<>();
    final boolean narrowArrow = getResources().getConfiguration().screenWidthDp < 480;
    Button allBtn = switcherRow((all ? "\u25CF " : "") + "All accounts combined (" + accts.size() + ")");
    allBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      if (hold[0] != null) hold[0].dismiss();
      if (!all) { Store.setActive(MainActivity.this, Store.ALL); selId = null; pendingPos = -1; selectTab(tab, false); }
      U.toast(MainActivity.this, "All accounts combined");
    } });
    col.addView(allBtn, U.lp(this, -1, -2, 0, 4));
    grid.add(new View[]{allBtn});
    for (int i = 0; i < accts.size(); i++) {
      final Account a = accts.get(i);
      final int pos = i;
      // The row is one line only where a line can hold every field whole. Measured: the longest realistic row needs
      // 878 px of text at 14 sp plus the 44 dp arrow pair and the padding, which is a dialog of about 525 dp and so a
      // screen of 550 dp. At or above that, Muse's single line; below it, the same facts on two lines, because a
      // value that is cut is worth less than a line that is not.
      boolean oneLine = getResources().getConfiguration().screenWidthDp >= 550;
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(oneLine ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
      row.setGravity(oneLine ? Gravity.CENTER_VERTICAL : Gravity.NO_GRAVITY);
      LinearLayout main = oneLine
          ? switcherCard(switcherLine(a, i, !all && a.id.equals(active)), "")
          : switcherCard(switcherName(a, i, !all && a.id.equals(active)) + "  \u00B7  " + switcherHost(a), switcherFacts(a));
      main.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { accountRowMenu(a); } });
      row.addView(main, oneLine ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2));
      LinearLayout arrows = new LinearLayout(this);
      arrows.setOrientation(LinearLayout.HORIZONTAL);
      arrows.setGravity(oneLine ? Gravity.CENTER_VERTICAL : Gravity.END);
      Button up = U.btn(this, "\u2191");
      up.setFocusableInTouchMode(true);   // the same reason as the card: a pointer leaves this window in touch mode
      up.setContentDescription("Move " + a.name + " up");
      up.setTextSize(18);
      // At the ends the arrow is really off: not focusable, not clickable, no press feedback - not just dimmed.
      if (pos == 0) { up.setTextColor(U.DIM); up.setEnabled(false); up.setFocusable(false); up.setClickable(false); }
      up.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { moveFromSwitcher(col, hold, a.id, -1, all); } });
      Button down = U.btn(this, "\u2193");
      down.setFocusableInTouchMode(true);
      down.setContentDescription("Move " + a.name + " down");
      down.setTextSize(18);
      if (pos == accts.size() - 1) { down.setTextColor(U.DIM); down.setEnabled(false); down.setFocusable(false); down.setClickable(false); }
      down.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { moveFromSwitcher(col, hold, a.id, 1, all); } });
      // 56 dp is the smallest target a finger or a mouse can hit reliably; the old 44 dp strip next to a row that
      // takes the whole rest of the width was easy to miss.
      // 44 dp square: the smallest a finger or a mouse hits reliably, and small enough that the strip under the text
      // costs one line of height rather than a third of the row.
      // A thin pair at the right edge: 30 dp wide and 44 tall, so a finger still hits it and the text keeps its width.
      LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(U.dp(this, 44), U.dp(this, 44));
      alp.leftMargin = U.dp(this, narrowArrow ? 4 : 6);
      up.setMinWidth(U.dp(this, 44)); up.setMinHeight(U.dp(this, 44));
      down.setMinWidth(U.dp(this, 44)); down.setMinHeight(U.dp(this, 44));
      up.setPadding(0, 0, 0, 0); down.setPadding(0, 0, 0, 0);
      arrows.addView(up, alp);
      arrows.addView(down, new LinearLayout.LayoutParams(alp));
      row.addView(arrows, oneLine ? new LinearLayout.LayoutParams(-2, -2) : new LinearLayout.LayoutParams(-1, -2));
      col.addView(row, U.lp(this, -1, -2, 0, 4));
      grid.add(new View[]{main, up, down});
    }
    Button add = switcherRow("+ Add account");
    add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      if (hold[0] != null) hold[0].dismiss();
      startActivity(new Intent(MainActivity.this, LoginActivity.class).putExtra("add", true));
    } });
    col.addView(add, U.lp(this, -1, -2, 0, 4));
    grid.add(new View[]{add});
    Button panel = switcherRow("Import / export / updates...");
    panel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      if (hold[0] != null) hold[0].dismiss();
      startActivity(new Intent(MainActivity.this, AccountsActivity.class));
    } });
    col.addView(panel, U.lp(this, -1, -2, 0, 4));
    // Measure every address this dialog is about, in the background, without holding the list back. Each result
    // rebuilds the rows in place, so a dash turns into a time where the row already is.
    probeSwitcher(col, hold, all);
    grid.add(new View[]{panel});
    // How to reorder, said once at the bottom: the arrows are one press away and the rows are what Up and Down walk.
    TextView hint = new TextView(this);
    hint.setText("Up / Down to choose  \u00B7  Right for this account's arrows");
    hint.setTextColor(U.DIM); hint.setTextSize(11);
    hint.setPadding(U.dp(this, 6), U.dp(this, 6), U.dp(this, 6), 0);
    col.addView(hint, U.lp(this, -1, -2, 0, 4));
    // Remote: the decision is SwitcherFocus, which the focus test asserts. The two arrows are one column, so Down on
    // the up arrow reaches the down arrow of the same row and only then the next row's up arrow. An arrow that is off
    // at the end of the list is not a cell, so the press skips it instead of landing on nothing.
    final boolean[][] cells = new boolean[grid.size()][];
    for (int r = 0; r < grid.size(); r++) {
      cells[r] = new boolean[grid.get(r).length];
      for (int c = 0; c < grid.get(r).length; c++) {
        View v = grid.get(r)[c];
        cells[r][c] = v.isFocusable() && v.isEnabled();
      }
    }
    for (int r = 0; r < grid.size(); r++) for (int c = 0; c < grid.get(r).length; c++) {
      final int row = r, column = c;
      grid.get(r)[c].setOnKeyListener(new View.OnKeyListener() { public boolean onKey(View v, int key, android.view.KeyEvent ev) {
        if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
        if (key != android.view.KeyEvent.KEYCODE_DPAD_DOWN && key != android.view.KeyEvent.KEYCODE_DPAD_UP
            && key != android.view.KeyEvent.KEYCODE_DPAD_LEFT && key != android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return false;
        int[] to = SwitcherFocus.next(cells, row, column, key);
        if (to == null) return false;  // nowhere that way: leave the press to the platform's own search, never eat it
        // Consumed only when the focus really moved. requestFocus returns false when the target cannot take the focus
        // - a view that is not laid out yet, or a window in touch mode - and eating the key there is a press that does
        // nothing at all, which is what he saw. Handing it back lets the platform's own focus search do its job.
        return grid.get(to[0])[to[1]].requestFocus();
      } });
    }
  }

  /** An arrow press: move that account one step, rebuild in place, keep the focus on the same arrow. */
  void moveFromSwitcher(LinearLayout col, AlertDialog[] hold, String id, int dir, boolean all) {
    // The position is read now, not when the row was built: the list is rebuilt after every move, and an index held
    // from the previous build pointed at the row that used to be there.
    int at = -1;
    List<Account> before = Store.accounts(this);
    for (int i = 0; i < before.size(); i++) if (before.get(i).id.equals(id)) at = i;
    Account a = at < 0 ? null : before.get(at);
    if (at < 0) return;
    int target = at + dir;
    if (target < 0 || target >= before.size()) {
      U.toast(this, dir < 0 ? "Already first." : "Already last.");
      return;
    }
    Store.moveAccount(this, a.id, dir);
    fillSwitcher(col, hold, all);
    // The same arrow keeps the focus, so repeated presses keep moving the same account. The two arrows live inside
    // their own row, so the button is the container's child, not the row's: asking the row for child 1 handed back the
    // arrows container, which cannot take focus, and the focus was dropped after every move - which is why a row could
    // not be walked downward with the remote.
    ViewGroup last = (ViewGroup) col.getChildAt(1 + target);
    if (last != null && !col.isInTouchMode()) {
      View want = null;
      if (last.getChildCount() > 1 && last.getChildAt(1) instanceof ViewGroup) {
        ViewGroup pair = (ViewGroup) last.getChildAt(1);
        // the arrow he pressed, then its twin, then the row itself: at the top and the bottom of the list the arrow he
        // pressed is switched off by the move, and focus must land on something he can press again
        want = pair.getChildAt(dir < 0 ? 0 : 1);
        if (want == null || !want.isFocusable() || !want.isEnabled()) want = pair.getChildAt(dir < 0 ? 1 : 0);
      }
      if (want == null || !want.isFocusable() || !want.isEnabled()) want = last.getChildAt(0);
      if (want != null && want.isFocusable() && want.isEnabled()) want.requestFocus();
    }
    U.toast(this, a.name + " \u00B7 position " + (target + 1) + " of " + before.size());
  }

  /** A row tap opens that account's own menu, exactly as the other app does: Open, Edit, the two moves, Delete. */
  void accountRowMenu(final Account a) {
    // Open, Edit, Delete only: the arrows on the row are the way to reorder, and a second route to the same thing in a
    // menu one press from Delete is a mis-press waiting to happen.
    final String[] items = {"Open", "Edit", "Delete"};
    new AlertDialog.Builder(this).setTitle(a.name).setItems(items, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        if (w == 0) {
          Store.setActive(MainActivity.this, a.id); selId = null; pendingPos = -1; selectTab(tab, false);
          U.toast(MainActivity.this, a.name);
        } else if (w == 1) {
          startActivity(new Intent(MainActivity.this, LoginActivity.class).putExtra("edit", a.id));
        } else {
          new AlertDialog.Builder(MainActivity.this).setTitle("Delete " + a.name + "?")
              .setMessage("Its saved lists are deleted. Favourites and history are kept.")
              .setPositiveButton("Delete", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d2, int w2) {
                Store.removeAccount(MainActivity.this, a.id);
                noAccount = Store.accounts(MainActivity.this).isEmpty();
                setAccountLabel();
                selectTab(tab, false);
              } })
              .setNegativeButton("Cancel", null).show();
        }
      }
    }).show();
  }

  void reorderServers() {
    List<Account> all=Store.accounts(this);
    if(all.size()<2){U.toast(this,"Add another server to change the order");return;}
    String[] names=new String[all.size()];for(int i=0;i<names.length;i++)names[i]=(i+1)+". "+all.get(i).name;
    U.dlg(new AlertDialog.Builder(this).setTitle("Reorder servers").setItems(names,(d,w) -> moveServer(all.get(w).id))
      .setNegativeButton("Done",null).show());
  }
  interface MoveStep { void move(int delta); }
  AlertDialog moveServer(String id) {
    if(Store.byId(this,id)==null)return null;
    LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(U.dp(this,24),U.dp(this,2),U.dp(this,24),U.dp(this,16));
    TextView help=new TextView(this);help.setTextColor(U.DIM);help.setTextSize(13);
    help.setText("Up / Down to move · OK / Back when done");panel.addView(help);
    ListView servers=new ListView(this);servers.setFocusable(false);servers.setFocusableInTouchMode(false);
    servers.setPadding(0,U.dp(this,6),0,U.dp(this,6));servers.setDivider(null);servers.setCacheColorHint(Color.TRANSPARENT);
    panel.addView(servers,new LinearLayout.LayoutParams(-1,U.dp(this,38*Math.min(5,Store.accounts(this).size())+12)));
    LinearLayout buttons=new LinearLayout(this);buttons.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    panel.addView(buttons,new LinearLayout.LayoutParams(-1,-2));
    Button up=U.btn(this,"Move up"),down=U.btn(this,"Move down"),done=U.btn(this,"Done");
    up.setTag("server-move-up");down.setTag("server-move-down");done.setTag("server-move-done");
    for(Button b:new Button[]{up,down,done}){
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,U.dp(this,42));lp.rightMargin=U.dp(this,8);buttons.addView(b,lp);
      b.setPadding(U.dp(this,14),0,U.dp(this,14),0);
    }
    AlertDialog d=new AlertDialog.Builder(this).setTitle("Reorder servers").setView(panel).create();
    Runnable bind=()->{
      List<Account> current=Store.accounts(this);int pos=-1;
      for(int i=0;i<current.size();i++)if(id.equals(current.get(i).id)){pos=i;break;}
      d.setTitle(pos<0?"Reorder servers":"Move " + current.get(pos).name + " (" + (pos+1) + " of " + current.size() + ")");
      servers.setAdapter(new BaseAdapter(){
        public int getCount(){return current.size();}
        public Account getItem(int i){return current.get(i);}
        public long getItemId(int i){return i;}
        public boolean isEnabled(int i){return false;}
        public View getView(int i,View view,ViewGroup parent){
          TextView row=view instanceof TextView?(TextView)view:new TextView(MainActivity.this);
          Account a=getItem(i);boolean moving=id.equals(a.id);
          row.setLayoutParams(new AbsListView.LayoutParams(-1,U.dp(MainActivity.this,38)));
          row.setText((i+1)+".  "+a.name);row.setTextSize(16);row.setTextColor(moving?U.TXT:U.DIM);
          row.setSingleLine(true);row.setEllipsize(android.text.TextUtils.TruncateAt.END);
          row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(U.dp(MainActivity.this,10),0,U.dp(MainActivity.this,10),0);
          row.setBackgroundDrawable(moving?U.outline(MainActivity.this):null);return row;
        }
      });
      if(pos>=0)servers.setSelection(Math.max(0,pos-2));
      up.setEnabled(pos>0);down.setEnabled(pos>=0&&pos+1<current.size());
      up.setAlpha(up.isEnabled()?1f:.48f);down.setAlpha(down.isEnabled()?1f:.48f);
    };
    final boolean[] changed={false};
    MoveStep step=(by)->{if(Store.moveAccount(this,id,by)){changed[0]=true;bind.run();}};
    up.setOnClickListener(v->step.move(-1));down.setOnClickListener(v->step.move(1));done.setOnClickListener(v->d.dismiss());
    d.setOnDismissListener(x->{if(changed[0])applyNewServerOrder();if(!isFinishing()&&!isDestroyed())accountMenu();});
    d.setOnKeyListener((x,key,event)->{
      if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){
        if(event.getAction()==KeyEvent.ACTION_DOWN)step.move(key==KeyEvent.KEYCODE_DPAD_UP?-1:1);
        return true;
      }
      if(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER||key==KeyEvent.KEYCODE_BACK){
        if(event.getAction()==KeyEvent.ACTION_UP)d.dismiss();return true;
      }
      return false;
    });
    d.show();U.dlg(d);bind.run();done.requestFocus();
    return d;
  }
  void reorderData(Data d) { reorderData(d,headerAccounts); }
  void reorderData(Data d,List<Account> order) {
    if(d==null)return;
    if(d.items instanceof PackedCatalogue)d.items=((PackedCatalogue)d.items).orderedView(order);
    else if(d.items instanceof AccountCatalogue)d.items=((AccountCatalogue)d.items).ordered(order);
    else return;
    Map<String,Integer> rank=new HashMap<>();for(int i=0;i<order.size();i++)rank.put(order.get(i).id,i);
    List<Cat> ordered=new ArrayList<>(d.cats);
    ordered.sort((a,b)->Integer.compare(rank.containsKey(a.acct)?rank.get(a.acct):Integer.MAX_VALUE,rank.containsKey(b.acct)?rank.get(b.acct):Integer.MAX_VALUE));
    d.cats=ordered;
  }
  void applyNewServerOrder() {
    accountContext();
    if(!allMode)return;
    for(TabState st:tstate){st.dv=null;st.query=null;}
    catSig=""; selSig=""; dropPosterIndex();
    applyFilter();
  }
  // Launch order: the cached catalogue paints first (selectTab above), then the addresses are checked in the
  // background, then the account moves to the fastest address that answered, and only then the content refreshes
  // against it. A refresh already in flight belongs to the address it started on: when the account moves, the old
  // generation is dropped rather than its answer landing under the new address.
  String launchBase = "";
  boolean movedToFastest = false;

  void startLaunchSweep() {
    Account a = Store.byId(this, Store.activeId(this));
    launchBase = a == null ? "" : Servers.inUse(a);
    hd.postDelayed(new Runnable() { public void run() {
      if (closed || isFinishing() || isDestroyed()) return;
      Servers.refresh(MainActivity.this, null, new Runnable() { public void run() { onSweepAnswer(); } });
    } }, 800);
  }

  void onSweepAnswer() {
    if (movedToFastest) return;
    Account a = Store.byId(this, Store.activeId(this));
    if (a == null || "m3u".equals(a.mode)) return;
    String now = Servers.inUse(a);
    if (now.length() == 0 || now.equals(launchBase)) return;
    movedToFastest = true;
    runOnUiThread(new Runnable() { public void run() {
      if (closed || isFinishing() || isDestroyed()) return;
      selectTab(tab, true);
    } });
  }

  void selectTab(final int t, boolean force) {
    if(closed||isFinishing()||isDestroyed())return;
    Diag.begin("switch");
    removeTimingDraw();tabTiming=new CatalogueTiming(LABELS[t],ReportLog.now());timingFinal=false;timingTarget=null;
    TabState priorViewport = beforeQuran;
    leaveQuran();
    boolean changedTab = tab != t;
    if (changedTab) {
      saveTab();
      if (priorViewport != null) { tstate[tab].pos = priorViewport.pos; tstate[tab].top = priorViewport.top; }
      ++gen; ++filterGen; flinging = false; Img.purgeQueue();
    }
    // A switch cancels whatever scroll the outgoing list was in, and the scroll listener is not guaranteed to
    // deliver IDLE for it. The poster gate is released here for that reason: left set, every row of the section he
    // switched to refused to load a poster until he scrolled again, which read as a slow switch.
    Img.setScrolling(false);
    // A preview belongs to the section that started it. Stopping it here, before either path, means the cached path can no
    // longer leave a live preview running over the section he switched to - it returned early and skipped the stop.
    if (changedTab && prev != null && prev.isShowing()) prev.stop();
    tab = t; catSel = 0; navStage = 0;
    if(changedTab)rowWindowBudget=24;
    TabState requestedState = tstate[t];
    Data requestedData = requestedState.data; Derived requestedDerived = requestedState.dv;
    if (changedTab) trimTabCache(false);
    if (changedTab && !memoryPressure()) { requestedState.data = requestedData; requestedState.dv = requestedDerived; }
    CrashReport.screen(crashScreen());
    final String acctKey = accountContext();
    if (!changedTab && force && acctKey.equals(loadedFor) && data != null) saveTab();
    if (!acctKey.equals(loadedFor)) {
      for (TabState cached : tstate) if (!acctKey.equals(cached.key)) { cached.data = null; cached.dv = null; }
    }
    // A section he has already opened is put back exactly as he left it: same catalogue, same category, same
    // scroll position, no clearing, no adapter rebuild and no fetch. Only a copy that has gone stale is
    // refreshed, and that happens behind the list.
    TabState st = tstate[t];
    if (st.data != null && acctKey.equals(st.key)) {
      data = st.data; dataAt = st.at;
      selId = st.selId;
      // The rows, counts and category list this section already worked out, put back in place: switching back no
      // longer walks every item of the catalogue again. A publish that landed while he was away drops them (seq).
      // The row signature is always cleared, because the rows on screen belong to the section he is leaving.
      if (st.dv != null) {
        vis = st.dv.vis; cnt = st.dv.cnt; known = st.dv.known; cats = st.dv.cats; catSig = st.dv.catSig;
        tabSeq = st.seq;
        // The rows come back with the signature they were built from. Clearing that signature is what made every
        // switch back walk the whole catalogue and rebuild the adapter on the UI thread, which is the freeze.
        shownSrc = st.dv.shownSrc == null ? Collections.<Item>emptyList() : st.dv.shownSrc;
        shownIdx = st.dv.shownIdx == null ? new int[0] : st.dv.shownIdx;
        liveNo = st.dv.liveNo == null ? new int[0] : st.dv.liveNo;
        selSig = st.dv.selSig == null ? "" : st.dv.selSig;
        srcCount = st.srcCount;
        favKeys.clear(); if (st.favKeys != null) favKeys.addAll(st.favKeys);
        catNames.clear(); for (Cat c : data.cats) catNames.put(c.id, c.name);
        catSel = 0; for (int i = 0; i < cats.size(); i++) if (cats.get(i).id.equals(selId)) { catSel = i; break; }
        refreshCatView();
        showWait(false);
      } else {
        vis = new ArrayList<>(); cnt = new HashMap<>(); known = new HashSet<>(); cats = new ArrayList<>(); catSig = "";
        clearShown(); liveNo = new int[0]; selSig = "";
      }
      loading = false; refreshFailed = false;
      loadedFor = acctKey;
      refreshTabs();
      boolean recalc = st.dv == null || !search.getText().toString().equals(st.query)
          || !catSearch.getText().toString().equals(st.catQuery);
      int oldCol = colPx, oldMode = lastGridMode;
      applyView();
      if (recalc) applyFilter();
      else if (oldCol == colPx && oldMode == lastGridMode) notifyItemsChanged();
      restoreTabPosition(st);
      updateSuffix();
      // fetch only on an explicit refresh or when this copy is old, and even then behind the list, never as a
      // blank screen
      // the same age the stored file uses: a copy younger than that is shown and left alone, older is refreshed behind
      if (force || System.currentTimeMillis() - st.at > Api.CACHE_MS) startLoad(t, force, true);
      else {timingTarget=data;timingFinal=!recalc||data.items.size()<=LARGE_ROWS||tab==0;armTimingDraw();}
      Diag.end("switch", "cached tab=" + t + " shown=" + shown.size());
      Diag.flush(this);
      return;
    }
    // First visit to this section for this account: nothing to put back, so it starts on its default category.
    selId = acctKey.equals(st.key) ? st.selId : null; pendingPos = -1;
    dropPosterIndex();
    // Clear the outgoing tab before the new widget can draw or take focus.
    data = null; clearShown(); catsView.clear(); liveNo = new int[0]; srcCount = 0;
    // fresh containers: the section he is leaving keeps its own, so switching back to it restores them
    vis = new ArrayList<>(); cnt = new HashMap<>(); known = new HashSet<>(); cats = new ArrayList<>();
    catNames.clear(); catSig = ""; selSig = "";
    notifyItemsChanged(); catAdapter.replace(catsView);
    if (changedTab) {
      holdPointerFocusUntilMove();
      // Series and Movies may reuse the same widget. Drop its old selection and recycler,
      // including layout state tied to positions in the outgoing catalogue.
      grid.setSelection(0);
      list.setSelection(0);
      catList.setSelection(0);
      flinging = false;
    }
    if (prev != null) prev.stop();
    syncCurrent();                      // the preview is gone, so the row that carried its mark is rebound
    if (viewBtn != null) applyView();
    refreshTabs();
    refreshSortLabel();
    applyPreviewPad();
    loadedFor = acctKey;
    startLoad(t, force, false);
    Diag.end("switch", "fresh tab=" + t);
    Diag.flush(this);
  }

  // What the section he is on looks like right now, so switching away and back does not lose it.
  void saveTab() {
    try {
      TabState st = tstate[tab];
      st.used=System.nanoTime();st.data = data; st.selId = selId; st.at = dataAt; st.key = loadedFor;
      // the catalogue work moves to the tab that did it, so a switch back does not have to do it again
      Derived dv = new Derived();
      dv.vis = vis; dv.cnt = cnt; dv.known = known; dv.cats = cats; dv.catSig = catSig;
      dv.shownSrc = shownSrc; dv.shownIdx = shownIdx; dv.liveNo = liveNo; dv.selSig = selSig;
      st.dv = dv; st.seq = tabSeq;
      captureTabPosition(st);
      st.srcCount = srcCount; st.favKeys = new HashSet<>(favKeys); st.query = search.getText().toString(); st.catQuery = catSearch.getText().toString();
    } catch (Throwable t) { }
  }

  void captureTabPosition(TabState st) {
    AbsListView l = lv();
    st.pos = l == null ? 0 : l.getFirstVisiblePosition();
    st.top = l == null || l.getChildAt(0) == null ? 0 : l.getChildAt(0).getTop() - l.getPaddingTop();
  }
  void restoreTabPosition(TabState st) {
    if (shown.isEmpty()) return;
    AbsListView listView = lv();
    int pos = Math.max(0, Math.min(st.pos, shown.size() - 1));
    if (listView instanceof ListView) ((ListView) listView).setSelectionFromTop(pos, st.top);
    else if (android.os.Build.VERSION.SDK_INT >= 21) listView.setSelectionFromTop(pos, st.top);
    else listView.setSelection(pos);
  }

  // quiet: refresh behind content that is already on screen, with no spinner and nothing cleared
  void startLoad(final int t, final boolean force, final boolean quiet) {
    if(closed||isFinishing()||isDestroyed())return;
    final int my = ++gen;
    trimTabCache(false);
    final boolean onScreen = quiet;
    quietLoad = quiet;
    ReportLog.action = "loading " + LABELS[t] + " catalogue";
    refreshFailed = false;
    pendingCategories.clear();providerProgress="";refreshAfterPaint=null;
    if(firstWindow){firstWindow=false;clearShown();notifyItemsChanged();}
    if(!quiet && shown.isEmpty()){loading=true;waitStep=0;waitPhase="Opening saved " + LABELS[t].toLowerCase(Locale.ROOT);showWait(true);updateSuffix();}
    final List<Account> accts = new ArrayList<>();
    for (Account a : headerAccounts) if (Store.ALL.equals(headerActive) || a.id.equals(headerActive)) accts.add(a);
    if (accts.isEmpty() && !headerAccounts.isEmpty()) accts.add(headerAccounts.get(0));
    WorkPools.post(quiet?WorkPools.LOAD:WorkPools.DISK,"MainActivity.startLoad",new Runnable() { public void run() {
      try {
      if (my != gen) return;
      boolean needNet = force;boolean cachedVisible=false;
      if (!quiet) {
        // Show the saved list right away, even if old, then refresh in the background. This runs on a forced
        // refresh too: a manual refresh used to blank the tab and wait on the network.
        Diag.begin("cache");
        Data cd = merge(accts, t, true, false, new StringBuilder(), new ArrayList<>(),my);
        Diag.end("cache", "items=" + cd.items.size());
        // A section whose stream list is current but whose category list is not still needs one small request: that
        // is the whole point of the two stages, refreshing only the one that is out of date.
        for (Account a : accts) if (!Api.cacheFresh(MainActivity.this, a, TYPES[t]) || !Api.catsFresh(MainActivity.this, a, TYPES[t])) needNet = true;
        if (!cd.items.isEmpty()) {
          cachedVisible=true;publish(my, cd, "", needNet, Collections.emptyList());
          if(accts.size()==1 && my==gen)Api.migrateCatalogue(MainActivity.this,accts.get(0),TYPES[t],cd);
        } else { needNet = true; waiting(my); }
      } else {
        needNet = true;   // a quiet load is always the network refresh behind content that is already on screen
      }
      if (needNet && activeGeneration(my)) {
      Runnable refresh=() -> WorkPools.post(WorkPools.LOAD,"MainActivity.startLoad.refresh",() -> {
        if(my!=gen)return;
        try {
          StringBuilder errors=new StringBuilder(); List<String[]> failed=new ArrayList<>();
          Data refreshed=accts.size()>1?mergeProviders(accts,t,force,errors,failed,my,!onScreen):merge(accts,t,false,force,errors,failed,my);
          if(onScreen && (refreshed==null||refreshed.items.isEmpty())&&errors.length()==0){runOnUiThread(()->{if(activeGeneration(my)){timingFinal=true;armTimingDraw();}});return;}
          if(refreshed!=null && refreshed.items.isEmpty() && !errors.toString().isEmpty())refreshed=null;
          runOnUiThread(()->{if(activeGeneration(my)){providerProgress="";updateSuffix();}});
          publish(my,refreshed,errors.toString(),false,failed);
        }catch(OutOfMemoryError oom){publish(my,null,"Not enough memory for this section. Try one account at a time.",false,Collections.emptyList());}
      });
      if(cachedVisible)runOnUiThread(()->afterCachedPaint(my,refresh));else refresh.run();
      }
      } catch (OutOfMemoryError oom) {
        // A catalogue too big to hold is a message, never a crash. The partial lists are dropped here so the screen
        // keeps whatever it was already showing.
        publish(my, null, "Not enough memory for this section. Try one account at a time.", false, Collections.emptyList());
      }
    } });
  }

  void afterCachedPaint(int my,Runnable refresh){
    if(!activeGeneration(my))return;
    refreshPaintGeneration=my;refreshAfterPaint=refresh;
    maybeRefreshAfterPaint();
  }
  void maybeRefreshAfterPaint(){
    if(refreshAfterPaint==null||!activeGeneration(refreshPaintGeneration)||loading||data==null)return;
    final int my=refreshPaintGeneration;final Runnable next=refreshAfterPaint;refreshAfterPaint=null;
    final View host=lv();if(host==null)return;
    final android.view.ViewTreeObserver.OnDrawListener listener=new android.view.ViewTreeObserver.OnDrawListener(){
      boolean fired;
      public void onDraw(){if(fired)return;fired=true;host.post(()->{
        if(host.getViewTreeObserver().isAlive())host.getViewTreeObserver().removeOnDrawListener(this);
        if(activeGeneration(my))next.run();
      });}
    };
    host.getViewTreeObserver().addOnDrawListener(listener);host.invalidate();
  }
  // Two automatic retries before the error is shown, 2 s then 5 s, on a cold start and on a refresh alike: a
  // line that dropped for a second used to leave the tab empty until the user refreshed by hand.
  // Retries are for a screen with nothing on it: there the fetch is the only thing that can produce a list, so it
  // gets three attempts. With a stored list already painted underneath, waiting again buys nothing he can read, so it
  // gets one retry after two seconds and the banner carries the failure. A section that has failed twice in a row is
  // not retried at all on the next switch: only Refresh tries again.
  Data fetchWithRetry(Account a, int t, boolean force,int my) throws Exception {
    Api.CatalogueProgress p = loadProgress(my,a);
    boolean onScreen = data != null && !data.items.isEmpty();
    int attempts = 3;
    if (onScreen) attempts = failsFor(t) >= 2 ? 1 : 2;
    Throwable last = null;
    for (int attempt = 0; attempt < attempts; attempt++) {
      if(my!=gen)return null;
      try { Data d = Api.load(this, a, TYPES[t], force,p); noteOk(t); return d; }
      catch (Exception e) {
        last = e;
        if (attempt < attempts - 1 && my==gen) {
          p.phase("Retrying provider connection");
          try { Thread.sleep(onScreen ? 2000 : (attempt == 0 ? 2000 : 5000)); }
          catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
        }
      }
    }
    noteFail(t);
    throw last instanceof Exception ? (Exception) last : new Exception(last);
  }
  int failsFor(int t) { try { return Store.sp(this).getInt("fails" + t, 0); } catch (Throwable e) { return 0; } }
  void noteFail(int t) { try { Store.sp(this).edit().putInt("fails" + t, Math.min(9, failsFor(t) + 1)).apply(); } catch (Throwable ignored) { } }
  void noteOk(int t) { try { if (failsFor(t) != 0) Store.sp(this).edit().putInt("fails" + t, 0).apply(); } catch (Throwable ignored) { } }

  Data merge(List<Account> accts, int t, boolean cacheOnly, boolean force, StringBuilder errs, List<String[]> failed,int my) {
    Data merged = new Data();
    boolean multi = accts.size() > 1;
    if (!multi) {
      for (Account a : accts) {
        if(my!=gen)return merged;
        try {
          if(cacheOnly)previewSavedCategories(a,t,my);
          Data d = cacheOnly ? Api.loadCache(this, a, TYPES[t]) : fetchWithRetry(a, t, force,my);
          if (d != null) { merged = d; break; }
        } catch (Exception e) { note(errs, failed, a, e, cacheOnly); }
      }
      return merged;
    }
    List<AccountCatalogue.Block> blocks=new ArrayList<>();List<Cat> cats=new ArrayList<>();
    for(Account a:accts){
      if(!activeGeneration(my))return new Data();
      try{if(cacheOnly)previewSavedCategories(a,t,my);Data d=cacheOnly?Api.loadCache(this,a,TYPES[t]):fetchWithRetry(a,t,force,my);appendAccount(blocks,cats,a,d);}
      catch(Exception e){note(errs,failed,a,e,cacheOnly);}
    }
    return prefix(blocks,cats);
  }
  static void appendAccount(List<AccountCatalogue.Block> blocks,List<Cat> cats,Account a,Data d){
    if(d==null||d.items.isEmpty())return;
    AccountCatalogue.Block block=new AccountCatalogue.Block(a,d);blocks.add(block);
    HashSet<String> mapped=new HashSet<>();for(Cat c:d.cats)if(mapped.add(c.id)){
      Cat row=new Cat(block.category(c.id),c.name);row.tag=a.name;row.acct=a.id;cats.add(row);
    }
    if(!mapped.contains("Other")){Cat row=new Cat(block.other,"Other");row.tag=a.name;row.acct=a.id;cats.add(row);}
  }
  static Data prefix(List<AccountCatalogue.Block> blocks,List<Cat> cats){
    Data d=new Data();d.items=new AccountCatalogue(blocks);d.cats=new ArrayList<>(cats);return d;
  }
  static String providerHost(Account a){
    try{return new java.net.URL(a.mode.equals("m3u")?a.m3u:Store.base(a)).getHost().toLowerCase(Locale.ROOT);}
    catch(Exception bad){return "";}
  }
  static final class ProviderResult {final Data data;final Exception failure;ProviderResult(Data d,Exception e){data=d;failure=e;}}
  Data mergeProviders(List<Account> accounts,int t,boolean force,StringBuilder errors,List<String[]> failed,int my,boolean mayPublish){
    // At most two providers in flight. Group by host before scheduling so same-host accounts never overlap.
    LinkedHashMap<String,List<Integer>> hosts=new LinkedHashMap<>();
    for(int i=0;i<accounts.size();i++)hosts.computeIfAbsent(providerHost(accounts.get(i)),h->new ArrayList<>()).add(i);
    List<java.util.concurrent.BlockingQueue<ProviderResult>> replies=new ArrayList<>();
    for(Account a:accounts)replies.add(new java.util.concurrent.ArrayBlockingQueue<>(1));
    List<java.util.concurrent.FutureTask<Void>> tasks=new ArrayList<>();
    for(List<Integer> group:hosts.values()){
      java.util.concurrent.FutureTask<Void> task=new java.util.concurrent.FutureTask<>(()->{
        for(int i:group){
          if(!activeGeneration(my))break;
          Account a=accounts.get(i);Data d=null;Exception err=null;
          try{d=fetchWithRetry(a,t,force,my);}catch(Exception e){err=e;}
          if(activeGeneration(my)&&(d==null||d.items.isEmpty()))d=Api.loadCache(MainActivity.this,a,TYPES[t]);
          replies.get(i).offer(new ProviderResult(d,err));
        }
        return null;
      });tasks.add(task);WorkPools.post(WorkPools.ACCOUNTS,"MainActivity.mergeProviders",task);
    }
    List<AccountCatalogue.Block> blocks=new ArrayList<>();List<Cat> cats=new ArrayList<>();
    try{
      // Consume in saved order even if a later host finishes first. Do not scan or copy earlier item payloads.
      for(int i=0;i<accounts.size()&&activeGeneration(my);i++){
        ProviderResult r=null;
        while(activeGeneration(my)&&r==null){r=replies.get(i).poll(100,java.util.concurrent.TimeUnit.MILLISECONDS);
          if(r==null&&allDone(tasks)){r=replies.get(i).poll();if(r==null)break;}
        }
        if(!activeGeneration(my))break;
        if(r!=null){if(r.failure!=null)note(errors,failed,accounts.get(i),r.failure,false);appendAccount(blocks,cats,accounts.get(i),r.data);}
        else note(errors,failed,accounts.get(i),new java.io.IOException("Catalogue task did not finish"),false);
        if(mayPublish && i+1<accounts.size() && !blocks.isEmpty()){
          final int done=i+1;final Data ready=prefix(blocks,cats);
          runOnUiThread(()->{
            if(!activeGeneration(my)||tab!=t||Store.sortMode(this,t)!=0)return;
            if(data!=null && providerProgress.isEmpty())return; // keep every saved row until the complete refresh arrives
            if(selId!=null&&!selId.isEmpty()&&!hasCategory(ready.cats,selId))return;
            providerProgress="Servers " + done + "/" + accounts.size();
            publish(my,ready,"",true,Collections.emptyList());
          });
        }
      }
    }catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
    finally{for(java.util.concurrent.Future<?> task:tasks)if(!task.isDone())task.cancel(true);}
    return prefix(blocks,cats);
  }
  static boolean hasCategory(List<Cat> rows,String id){for(Cat c:rows)if(c.id.equals(id))return true;return false;}
  static boolean allDone(List<? extends java.util.concurrent.Future<?>> tasks){for(java.util.concurrent.Future<?> f:tasks)if(!f.isDone())return false;return true;}
  void note(StringBuilder errs, List<String[]> failed, Account a, Throwable e, boolean cacheOnly) {
    errs.append(a.name).append(": ").append(Api.friendly(e)).append("  ");
    if (!cacheOnly) failed.add(new String[]{a.name, Api.friendly(e)});
  }
  // The store had nothing for this tab: only now may the screen say it is loading, and only if it is still empty
  // when the word arrives. A publish that landed in the meantime cancels it, so a loading state can never appear
  // over rows that are already drawn.
  void previewSavedCategories(Account a,int t,int my){
    List<Cat> quick=Api.loadCatsCache(this,a,TYPES[t]);if(!quick.isEmpty())loadProgress(my,a).categories(quick);
  }
  Api.CatalogueProgress loadProgress(int my,Account a){
    final CatalogueTiming timing=tabTiming;final int budget=rowWindowBudget;
    return new Api.CatalogueProgress(){
      public void request(){if(activeGeneration(my)&&timing!=null)timing.request();}
      public int previewLimit(){return budget;}
      public boolean current(){return activeGeneration(my)&&!Thread.currentThread().isInterrupted();}
      public void phase(String text){runOnUiThread(()->{
        if(my!=gen||isFinishing()||isDestroyed()||(!shown.isEmpty()&&!firstWindow)||!loading)return;
        waitStep=1;waitPhase=text;showWait(shown.isEmpty());updateSuffix();
      });}
      public void window(List<Item> rows){runOnUiThread(()->{
        if(my!=gen||isFinishing()||isDestroyed()||data!=null||!loading||!shown.isEmpty()||allMode||tab==0)return;
        if(Store.sortMode(MainActivity.this,tab)!=0||search.getText().length()>0||!Store.hist(MainActivity.this).isEmpty())return;
        if((selId!=null&&!selId.isEmpty())||!Store.hidden(MainActivity.this,tab).isEmpty())return;
        List<Item> preview=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(Item row:rows)if(ids.add(row.id)){Item it=row.copy();it.acct=a.id;preview.add(it);}
        if(preview.isEmpty())return;
        int[] idx=new int[preview.size()];for(int i=0;i<idx.length;i++)idx[i]=i;
        firstWindow=true;liveNo=new int[0];setShown(preview,idx);notifyItemsChanged();showWait(false);updateSuffix();
      });}
      public void categories(List<Cat> entries){runOnUiThread(()->{
        if(my!=gen||isFinishing()||isDestroyed()||(data!=null&&providerProgress.isEmpty())||(!loading&&providerProgress.isEmpty()))return;
        pendingCategories.put(a.id,entries);List<Cat> stage=new ArrayList<>();
        Cat all=new Cat("","All");all.count=-1;stage.add(all);
        Set<String> hidden=Store.hidden(MainActivity.this,tab);
        for(Account account:headerAccounts){List<Cat> rows=pendingCategories.get(account.id);if(rows==null)continue;
          for(Cat c:rows){if(hidden.contains(c.name)||hidden.contains(account.id+U.QSEP+c.name))continue;
            Cat x=new Cat(allMode?U.qcat(account.id,c.id):c.id,c.name);x.count=-1;
            if(allMode){x.acct=account.id;x.tag=account.name;}stage.add(x);}
        }
        if(stage.size()==1)return;
        cats=stage;catSel=0;for(int i=0;i<cats.size();i++)if(cats.get(i).id.equals(selId)){catSel=i;break;}
        refreshCatView();revealCategory();
      });}
    };
  }
  void waiting(final int my) {
    runOnUiThread(() -> {
      if(my!=gen||isFinishing()||isDestroyed()||!shown.isEmpty())return;
      loading=true;waitStep=1;waitPhase="Connecting to provider";showWait(true);updateSuffix();
    });
  }
  void publish(final int my, final Data dd, final String ee, final boolean updating, final List<String[]> failed) {
    runOnUiThread(new Runnable() { public void run() {
      if (my != gen || isFinishing() || isDestroyed()) return;
      // The spinner belongs to "there is nothing on screen yet". As soon as a list is published - the cache, or a
      // refresh that came back with rows - a refresh still running behind it stays invisible.
      boolean painted = dd != null && !dd.items.isEmpty();
      if(!updating){timingTarget=dd;timingFinal=!painted||tab==0||dd.items.size()<=LARGE_ROWS;armTimingDraw();}
      if(!painted && data!=null && !data.items.isEmpty()){
        if(!ee.isEmpty()){announce(failed);refreshFailed=true;updateSuffix();}
        return; // an empty or failed refresh cannot erase the last good screen
      }
      if ((dd == null || dd.items.isEmpty()) && (ee.length() > 0 || dd == null)) {
        showFailedWait();  // the wait becomes the failure in the same place, with the way to try again under it
        if(firstWindow){firstWindow=false;clearShown();notifyItemsChanged();}
        announce(failed); loading = false; refreshFailed = true; updateSuffix();
        if (!updating) finishInitialFocus();
        return;
      }
      boolean first = data == null;
      if (!updating) { announce(failed); }
      TabState viewport = null;
      if (!first && !shown.isEmpty()) { viewport = new TabState(); captureTabPosition(viewport); }
      firstWindow=false;
      loading=painted && shown.isEmpty() && tab!=0 && dd.items.size()>LARGE_ROWS;
      waitStep=2;waitPhase="Preparing " + LABELS[tab].toLowerCase(Locale.ROOT);showWait(loading);
      refreshFailed = ee.length() > 0;
      dropPosterIndex();
      ReportLog.action = "catalogue shown";
      reorderData(dd);
      data = dd; dataSeq++; tabSeq = dataSeq; if (!updating) dataAt = System.currentTimeMillis(); applyFilter();
      if (viewport != null && !flinging && dd.items.size() <= LARGE_ROWS) restoreTabPosition(viewport);
      if (first) { Diag.since("firstList", "items=" + dd.items.size() + " shown=" + shown.size()); Diag.flush(MainActivity.this); }
      Store.sp(MainActivity.this).edit().putInt("startfail", 0).apply();
      if (dd.items.size() <= LARGE_ROWS && initialContentFocus && (!shown.isEmpty() || !updating)) finishInitialFocus();
      pendingPos = -1;
      if (first) catList.post(new Runnable() { public void run() { revealCategory(); } });   // saved category on open
    } });
  }

  void finishInitialFocus() {
    if (!initialContentFocus) return;
    initialContentFocus = false;
    if (mainRoot.isFocused() && !mainRoot.isInTouchMode()) {
      if (!shown.isEmpty()) {
        // The list may already be restored to a scroll position; marking row 0 then would leave the mark off screen
        // while a different row is focused.
        int firstRow = Math.max(0, lv().getFirstVisiblePosition());
        int mark = pendingPos >= 0 && pendingPos < shown.size() ? pendingPos : firstRow;
        U.keepSelected(lv(), Math.min(mark, Math.max(0, shown.size() - 1)));
        if (!lv().requestFocus()) tabs[tab].requestFocus();
      } else if (!catList.requestFocus()) tabs[tab].requestFocus();
    }
    mainRoot.setFocusable(false);
  }

  // Poster lookup for a history or favourite entry that has no picture of its own. Built once per catalogue and kept:
  // it walks every item, and it used to be built again on every filter pass.
  private Map<String, String> posterIdx;
  private Data posterIdxFor;
  void dropPosterIndex() { posterIdx = null; posterIdxFor = null; }
  Map<String, String> posterIndex() {
    if (posterIdx != null && posterIdxFor == data) return posterIdx;
    Map<String, String> m = new HashMap<>();
    if (data != null) for (Item d : data.items) if (d.img.length() > 0) m.put(d.acct + "|" + d.id, d.img);
    posterIdx = m; posterIdxFor = data;
    return m;
  }

  List<Item> resumeItems() {
    List<Item> r = new ArrayList<>();
    if (tab == 0 || data == null) return r;
    String kind = tab == 1 ? "movie" : "ep";
    List<Item> hist = Store.hist(this);
    if (hist.isEmpty()) return r;                // nothing to resume: never walk the whole catalogue for posters
    Set<String> ok = new HashSet<>();
    for (Account a : Store.selected(this)) ok.add(a.id);
    // poster lookup from the loaded list (old history entries have none), built only when a row needs one
    Map<String, String> pics = null;
    for (Item it : hist) {
      if (!it.kind.equals(kind) || !ok.contains(it.acct)) continue;
      if (kind.equals("ep") || it.img.length() == 0) {
        if (pics == null) pics = posterIndex();
        String pic = pics.get(it.acct + "|" + (kind.equals("ep") ? it.sid : it.id));
        if (pic != null) it.img = pic;
      }
      r.add(it);
    }
    return r;
  }

  List<Item> favItems() {
    List<Item> r = new ArrayList<>();
    List<Item> raw = Store.favs(this, TYPES[tab]);
    if (raw.isEmpty()) return r;                 // no favourites: never walk the whole catalogue for posters
    Set<String> ok = new HashSet<>();
    for (Account a : Store.selected(this)) ok.add(a.id);
    Map<String, String> pics = null;             // built on the first favourite that has no poster of its own
    for (Item it : raw) {
      if (!ok.contains(it.acct)) continue;
      if (it.img.length() == 0) {
        if (pics == null) pics = posterIndex();
        String pi = pics.get(it.acct + "|" + it.id); if (pi != null) it.img = pi;
      }
      r.add(it);
    }
    return r;
  }

  // type-to-filter the category list; Resume/Favorites/All and the selected category stay visible
  void refreshCatView() {
    String q = catSearch == null ? "" : catSearch.getText().toString().trim().toLowerCase();
    catsView.clear();
    for (Cat c : cats) {
      boolean pinned = c.id.equals(RES) || c.id.equals(FAV) || c.id.equals(LREC) || c.id.length() == 0;
      if (q.length() == 0 || pinned || c.name.toLowerCase().contains(q) || c.tag.toLowerCase().contains(q)) catsView.add(c);
    }
    catAdapter.replace(catsView);
    updateCatalogueStatus();
  }
  // The catalogue column (which items are visible, the count per category, the category list) only changes when
  // the data, the tab, the hidden categories, the favourites or the history change, so it is rebuilt only then.
  // A resume with nothing changed, and a category switch, no longer walk the whole catalogue again.
  List<Item> vis = new ArrayList<>();
  Map<String, Integer> cnt = new HashMap<>();
  Set<String> known = new HashSet<>();
  String catSig = "", selSig = "";
  int dataSeq = 0;
  // The catalogue version this section is showing. It is bumped only when this section publishes, so a refresh of
  // another section does not make this one look stale and does not force it to be rebuilt.
  int tabSeq = 0;

  // What the catalogue itself is built from: the section, its data generation, the account count and the hidden
  // categories. History and favourites are deliberately not in here. They change nothing about the catalogue - only
  // the counts on the three built-in rows and the contents of those rows - and having them in the signature meant a
  // return from the player (which always writes history) rebuilt the catalogue and cleared every row's text.
  String catalogueSig(int acctCount, Set<String> hid) {
    StringBuilder b = new StringBuilder(96);
    b.append(tab).append('|').append(tabSeq).append('|').append(acctCount);
    b.append("|H").append(hid.size()); for (String x : hid) b.append(x).append('\u0001');
    return b.toString();
  }
  // The three built-in rows carry a count of history or favourites. It is updated in place, without rebuilding the
  // catalogue and without touching a single row.
  void setSpecialCounts(List<Item> res, List<Item> lh, List<Item> fav) {
    for (Cat c : cats) {
      if (FAV.equals(c.id)) c.count = fav.size();
      else if (RES.equals(c.id)) c.count = res.size();
      else if (LREC.equals(c.id)) c.count = lh.size();
    }
  }
  // The keys of the built-in row he is on, or "" for an ordinary category. Only that one row's contents come from
  // history or favourites, so only that one row is allowed to refresh when they change.
  String specialKeys(String selId, List<Item> res, List<Item> lh, List<Item> fav) {
    List<Item> src = RES.equals(selId) ? res : LREC.equals(selId) ? lh : FAV.equals(selId) ? fav : null;
    if (src == null) return "";
    StringBuilder b = new StringBuilder(64);
    for (Item it : src) b.append(Store.key(it)).append('\u0001');
    return b.toString();
  }

  void buildCatalogue(Set<String> hid, List<Item> res, List<Item> lh, List<Item> fav) {
    vis = new ArrayList<>();
    for (Item it : data.items) {
      if (!hid.isEmpty()) {
        String cn0 = catNames.get(it.cat); if (cn0 == null) cn0 = it.cat;
        if (hid.contains(cn0)) continue;
        if (it.acct.length() > 0 && hid.contains(it.acct + U.QSEP + cn0)) continue;
      }
      vis.add(it);
    }
    cnt.clear();
    for (Item it : vis) { Integer c = cnt.get(it.cat); cnt.put(it.cat, c == null ? 1 : c + 1); }
    cats.clear();
    if (tab == 0) { Cat lc = new Cat(LREC, "Recently watched"); lc.count = lh.size(); cats.add(lc); }
    if (tab != 0) { Cat rc = new Cat(RES, "\u25B6 Continue watching"); rc.count = res.size(); cats.add(rc); }
    Cat fc = new Cat(FAV, "\u2605 Favorites"); fc.count = fav.size(); cats.add(fc);
    Cat all = new Cat("", "All"); all.count = vis.size(); cats.add(all);
    known.clear();
    for (Cat c : data.cats) {
      known.add(c.id);
      if (hid.contains(c.name) || (c.acct.length() > 0 && hid.contains(c.acct + U.QSEP + c.name))) continue;
      Integer n = cnt.get(c.id);
      // the account the category belongs to travels with it: without this the all-accounts category rows lost
      // their server line, because every row here is a fresh Cat and only the count was being copied over
      if (n != null && n > 0) { Cat cc = new Cat(c.id, c.name); cc.count = n; cc.tag = c.tag; cc.acct = c.acct; cats.add(cc); }
    }
    sortVis();
    int other = 0;
    for (Map.Entry<String, Integer> e : cnt.entrySet()) if (!known.contains(e.getKey())) other += e.getValue();
    if (other > 0) { Cat oc = new Cat("\u0001other", "Uncategorized"); oc.count = other; cats.add(oc); }
  }

  static final class LargeRows {
    List<Item> source; int[] indices; List<Cat> cats; String category;
    Map<String,String> names; Set<String> favorites; int count;
    int[] liveNo;   // Live only: the channel number per row, at the row's own position, built on the worker
  }
  void applyLargeFilter() {
    accountContext();
    final Data source=data, input=new Data(); input.items=source.items; input.cats=source.cats;
    final int token=filterGen, section=tab, load=gen;
    final String selected=selId, query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
    final int sort=Store.sortMode(this,section);
    final List<Account> orderAccounts = new ArrayList<>(headerAccounts);
    final LoadCurrent current=()->token==filterGen&&activeGeneration(load);
    final Set<String> hidden=Store.hidden(this,section);
    final TabState viewport = new TabState();
    if (shown.isEmpty() && loadedFor.equals(tstate[section].key)) { viewport.pos=tstate[section].pos; viewport.top=tstate[section].top; }
    else captureTabPosition(viewport);
    ReportLog.action = "filtering " + LABELS[section] + " catalogue";
    final boolean mayPreview=shown.isEmpty() && sort==0 && viewport.pos==0;
    RowPreview preview=mayPreview?(rows,positions,category,names)->runOnUiThread(()->{
      if(!current.ok()||data!=source||tab!=section||isDestroyed()||isFinishing()||!shown.isEmpty())return;
      firstWindow=true;selId=category;catNames.clear();catNames.putAll(names);
      // The rows here carry no channel numbers yet, and the array from the list they are replacing must not be read
      // against them: an empty array shows no number for a frame, a stale one would show the wrong number.
      liveNo=new int[0];
      setShown(rows,positions);notifyItemsChanged();showWait(false);updateSuffix();
    }):null;
    final int previewBudget=rowWindowBudget;
    WorkPools.post(WorkPools.FILTER,"MainActivity.applyLargeFilter",() -> {
      if(!current.ok())return;
      LargeRows result;
      try { reorderData(input,orderAccounts); result = deriveLarge(input,section,selected,query,hidden,sort,current,preview,previewBudget); if(result==null)return; }
      catch (OutOfMemoryError oom) { runOnUiThread(() -> { if (token==filterGen && load==gen) { trimTabCache(true); Img.clearMem(); loading=false; refreshFailed=true; showWait(false); updateSuffix(); } }); return; }
      runOnUiThread(() -> {
        if (isDestroyed() || isFinishing() || token!=filterGen || load!=gen || data!=source || tab!=section) return;
        // The worker's result is published here, on the main thread: the row set, the categories, the cache trim and
        // the poster warm-up. Measured, because this is the block a press lands in after a large catalogue loads.
        long t0 = ReportLog.now();
        if(firstWindow&&!shown.isEmpty())captureTabPosition(viewport);
        if(timingTarget==source)timingFinal=true;
        firstWindow=false; loading=false; showWait(false); ReportLog.action = "catalogue shown";
        vis=input.items; cats=result.cats; catNames.clear(); catNames.putAll(result.names);
        selId=result.category; catSel=0; for (int i=0;i<cats.size();i++) if (cats.get(i).id.equals(selId)) {catSel=i; break;}
        favKeys.clear(); favKeys.addAll(result.favorites);
        srcCount=result.count; liveNo=result.liveNo==null?new int[0]:result.liveNo;
        setShown(result.source,result.indices); notifyItemsChanged(); refreshCatView(); updateSuffix();
        if (!flinging) restoreTabPosition(viewport);
        if (initialContentFocus) finishInitialFocus();
        warmFirstScreen(); trimTabCache(false);maybeRefreshAfterPaint();
        // The rows the worker just published may be the same rows already on screen, so ask for one more draw:
        // the completion mark is taken from a draw that actually carries rows.
        armTimingDraw();
        long publishMs = ReportLog.now() - t0;
        if (publishMs >= 50) ReportLog.note("catalogue_publish ms=" + publishMs + " rows=" + shown.size() + " tab=" + section);
      });
    });
  }
  interface LoadCurrent { boolean ok(); }
  LargeRows deriveLarge(Data d, int section, String selected, String query, Set<String> hidden, int mode, LoadCurrent current) {
    return deriveLarge(d,section,selected,query,hidden,mode,current,null,96);
  }
  interface RowPreview { void show(List<Item> rows,int[] positions,String category,Map<String,String> names); }
  LargeRows deriveLarge(Data d, int section, String selected, String query, Set<String> hidden, int mode, LoadCurrent current,RowPreview preview) {return deriveLarge(d,section,selected,query,hidden,mode,current,preview,96);}
  LargeRows deriveLarge(Data d, int section, String selected, String query, Set<String> hidden, int mode, LoadCurrent current,RowPreview preview,int limit) {
    LargeRows out=new LargeRows(); out.cats=new ArrayList<>(); out.names=new HashMap<>(); out.favorites=new HashSet<>();
    Map<String,Cat> original=new HashMap<>();
    for(Cat c:d.cats){out.names.put(c.id,c.name);original.put(c.id,c);}
    Set<String> accounts=new HashSet<>(); for(Account a:Store.selected(this)) accounts.add(a.id);
    List<Item> favorites=new ArrayList<>(); for(Item i:Store.favs(this,TYPES[section])) if(accounts.contains(i.acct)){favorites.add(i);out.favorites.add(Store.key(i));}
    List<Item> resume=new ArrayList<>(); String kind=section==1?"movie":"ep";
    for(Item i:Store.hist(this)) if(kind.equals(i.kind) && accounts.contains(i.acct))resume.add(i);
    // Live keeps its own recently-watched list, which is a first-class category there.
    List<Item> liveHist=new ArrayList<>();
    if(section==0) for(Item i:Store.liveHist(this)) if(accounts.contains(i.acct))liveHist.add(i);
    // Only look up the handful of missing resume/favorite images, not 200,000 keys in a permanent HashMap.
    Map<String,Map<String,Item>> byAccount=new HashMap<>();
    for(Item i:resume) if(i.img.isEmpty() || "ep".equals(i.kind)) byAccount.computeIfAbsent(i.acct,x->new HashMap<>()).put("ep".equals(i.kind)?i.sid:i.id,i);
    for(Item i:favorites) if(i.img.isEmpty()) byAccount.computeIfAbsent(i.acct,x->new HashMap<>()).put(i.id,i);
    // Live never opens on Continue watching: it has no such row, and choosing it there left the tab showing his
    // series episodes as the "selected category" with nothing in the column to explain it.
    out.category=selected==null?(section==0?"":(resume.isEmpty()?"":RES)):selected;
    if(section==0 && RES.equals(out.category))out.category="";
    if(!RES.equals(out.category)&&!FAV.equals(out.category)&&!"\u0001other".equals(out.category)&&!original.containsKey(out.category))out.category="";
    Cat requested=original.get(out.category);
    if(requested!=null && (hidden.contains(requested.name)||hidden.contains(requested.acct+U.QSEP+requested.name)))out.category=RES;
    boolean special=RES.equals(out.category)||FAV.equals(out.category)||LREC.equals(out.category);
    HashMap<String,Integer> counts=new HashMap<>(); int total=0, other=0;
    List<Item> catalogue=d.items; CatalogueRows pack=catalogue instanceof CatalogueRows?(CatalogueRows)catalogue:null;
    int[] index=new int[special ? Math.max(resume.size(),favorites.size()) : catalogue.size()]; int n=0;
    for(int i=0;i<catalogue.size();i++){
      if((i&1023)==0&&!current.ok())return null;
      Item row=pack==null?catalogue.get(i):null;
      String cat=pack==null?row.cat:pack.cat(i), acct=pack==null?row.acct:pack.account(i);
      String name=out.names.containsKey(cat)?out.names.get(cat):cat;
      if(hidden.contains(name)||(!hidden.isEmpty()&&hidden.contains(acct+U.QSEP+name)))continue;
      total++; counts.put(cat,counts.containsKey(cat)?counts.get(cat)+1:1); if(!original.containsKey(cat))other++;
      Map<String,Item> missing=byAccount.get(acct);
      if(missing!=null&&!missing.isEmpty()){
        String id=pack==null?row.id:pack.id(i); Item m=missing.remove(id); if(m!=null)m.img=pack==null?row.img:pack.art(i);
      }
      if(special)continue;
      if(query.isEmpty()&&!out.category.isEmpty()&&("\u0001other".equals(out.category)?original.containsKey(cat):!out.category.equals(cat)))continue;
      if(!query.isEmpty()){
        // The packed name is searched where it is stored, byte by byte, so a keystroke no longer builds 97,798
        // strings to fold and throw away. A query with a non-ASCII letter takes the old path, so the folding is
        // exactly what it was.
        boolean hit=pack!=null?pack.nameContainsFolded(i,query):row.toString().toLowerCase(Locale.ROOT).contains(query);
        if(!hit)continue;
      }
      index[n++]=i;
      if(n==limit && preview!=null && mode==0)preview.show(catalogue,Arrays.copyOf(index,n),out.category,out.names);
    }
    if(section==0){Cat lc=new Cat(LREC,"Recently watched");lc.count=liveHist.size();out.cats.add(lc);}
    // Continue watching belongs to the sections that have something to continue: films and episodes. Live has its
    // own Recently watched list and never had this row; adding it here put his series episodes under Live.
    if(section!=0){Cat r=new Cat(RES,"\u25B6 Continue watching");r.count=resume.size();out.cats.add(r);}
    Cat f=new Cat(FAV,"\u2605 Favorites");f.count=favorites.size();out.cats.add(f);
    Cat all=new Cat("","All");all.count=total;out.cats.add(all);
    for(Cat c:d.cats){Integer cnt=counts.get(c.id);if(cnt!=null&&cnt>0){Cat x=new Cat(c.id,c.name);x.count=cnt;x.tag=c.tag;x.acct=c.acct;out.cats.add(x);}}
    if(other>0){Cat x=new Cat("\u0001other","Uncategorized");x.count=other;out.cats.add(x);}
    if(special){
      out.source=RES.equals(out.category)?resume:FAV.equals(out.category)?favorites:liveHist;n=0;
      for(int i=0;i<out.source.size();i++)if(query.isEmpty()||out.source.get(i).toString().toLowerCase(Locale.ROOT).contains(query))index[n++]=i;
      out.count=out.source.size();
    } else {out.source=catalogue;out.count=total;}
    if(mode!=0&&!special) {
      int begin=0;
      while(begin<n){
        String account=pack==null?out.source.get(index[begin]).acct:pack.account(index[begin]); int end=begin+1;
        while(end<n&&account.equals(pack==null?out.source.get(index[end]).acct:pack.account(index[end])))end++;
        int[] segment=Arrays.copyOfRange(index,begin,end); if(!sortLarge(out.source,segment,segment.length,mode,current))return null;
        System.arraycopy(segment,0,index,begin,segment.length);begin=end;
      }
    }
    out.indices=n==index.length?index:Arrays.copyOf(index,n);
    // Channel numbers for Live, counted the way the player counts them, once per filter and off the UI thread.
    if(section==0 && !special){
      boolean byCat=out.category==null||out.category.length()==0;
      Map<String,Integer> seq=new HashMap<>(); int[] nums=new int[n];
      CatalogueRows p2=out.source instanceof CatalogueRows?(CatalogueRows)out.source:null;
      // One int per row, at the row's own position. The number used to be a String key and a String value in a map
      // with one entry per row, so a 97,798-channel list held two strings and a map entry for every channel.
      for(int k=0;k<n;k++){int at=out.indices[k];
        String cat=byCat?(p2==null?out.source.get(at).cat:p2.cat(at)):"";
        Integer c=seq.get(cat); c=c==null?1:c+1; seq.put(cat,c);
        nums[k]=c;
      }
      out.liveNo=nums;
    }
    return out;
  }
  static boolean sortLarge(List<Item> src,int[] index,int n,int mode,LoadCurrent current) {
    // Primitive index merge sort. No boxed row objects held across tabs.
    // A name sort folds every name once, up front, and compares the folded keys. Collator.compare re-folds both
    // strings on every comparison, and at 97,798 rows that is 1.66 million folds instead of 97,798: measured on the
    // JVM, the same sort took 2.0-2.3 s that way and 0.23-0.28 s this way. The keys live for this call only.
    int[] work=new int[n]; java.text.Collator collator=java.text.Collator.getInstance();
    CatalogueRows pack=src instanceof CatalogueRows?(CatalogueRows)src:null;
    if(mode<3){
      java.text.CollationKey[] keys=new java.text.CollationKey[n];
      for(int k=0;k<n;k++){String nm=pack==null?src.get(index[k]).name:pack.name(index[k]);keys[k]=collator.getCollationKey(nm==null?"":nm);}
      int[] pos=new int[n]; for(int k=0;k<n;k++)pos[k]=k;
      for(int width=1;width<n;width*=2){
        for(int start=0;start<n;start+=2*width){
          if(!current.ok())return false;
          int mid=Math.min(n,start+width),end=Math.min(n,mid+width),a=start,b=mid;
          for(int k=start;k<end;k++){
            boolean left=b>=end;
            if(a<mid&&b<end)left=(mode==2?keys[pos[b]].compareTo(keys[pos[a]]):keys[pos[a]].compareTo(keys[pos[b]]))<=0;
            work[k]=(a<mid&&left)?pos[a++]:pos[b++];
          }
        }
        System.arraycopy(work,0,pos,0,n);
      }
      int[] sorted=new int[n]; for(int k=0;k<n;k++)sorted[k]=index[pos[k]];
      System.arraycopy(sorted,0,index,0,n);
      return true;
    }
    for(int width=1;width<n;width*=2){
      for(int start=0;start<n;start+=2*width){
        if(!current.ok())return false;
        int mid=Math.min(n,start+width),end=Math.min(n,mid+width),a=start,b=mid;
        for(int k=start;k<end;k++){
          boolean left=b>=end;
          if(a<mid&&b<end){
            int x=index[a],y=index[b]; int cmp=0;
            if(mode>=3){long xi=PackedCatalogue.numericId(pack==null?src.get(x).id:pack.id(x)),yi=PackedCatalogue.numericId(pack==null?src.get(y).id:pack.id(y));cmp=mode==3?Long.compare(xi,yi):Long.compare(yi,xi);}
            if(cmp==0){String xn=pack==null?src.get(x).name:pack.name(x),yn=pack==null?src.get(y).name:pack.name(y);cmp=mode==2?collator.compare(yn,xn):collator.compare(xn,yn);}
            left=cmp<=0;
          }
          work[k]=(a<mid&&left)?index[a++]:index[b++];
        }
      }
      System.arraycopy(work,0,index,0,n);
    }
    return true;
  }

  void applyFilter() {
    // Named and measured: this is the block that runs when a catalogue is applied, and the report used to call it
    // "idle" while it held the main thread. A stall inside it now names it and its length.
    long t0 = ReportLog.now();
    String was = ReportLog.action;
    ReportLog.action = "applying " + LABELS[tab] + " catalogue";
    try { applyFilterBody(); }
    finally {
      long ms = ReportLog.now() - t0;
      if (ms >= 50) ReportLog.note("catalogue_apply ms=" + ms + " rows=" + shown.size() + " tab=" + tab
          + " items=" + (data == null ? 0 : data.items.size()) + " loading=" + loading);
      ReportLog.action = was;
    }
  }
  void applyFilterBody() {
    if(closed||isFinishing()||isDestroyed())return;
    ++filterGen;
    // Every large section, Live included, is filtered on a worker. Live used to be excluded and its row pass, its
    // channel numbering and its category walk all ran here, on the main thread: on his box that was the 2 s hang.
    if (data != null && data.items.size() > LARGE_ROWS) { applyLargeFilter(); return; }
    if(allMode && !catSig.equals(catalogueSig(headerAccounts.size(),Store.hidden(this,tab)))) reorderData(data);
    Diag.begin("filter");
    if(data==null && loading){
      if(firstWindow && ((selId!=null && !selId.isEmpty()) || search.getText().length()>0)){firstWindow=false;clearShown();notifyItemsChanged();showWait(true);}
      refreshCatView();updateSuffix();return;
    }
    if (data == null) { clearShown(); liveNo = new int[0]; notifyItemsChanged(); updateSuffix(); Diag.end("filter", "no data"); return; }
    catNames.clear();
    for (Cat c : data.cats) catNames.put(c.id, c.name);
    accountContext();
    List<Item> res = resumeItems();
    List<Item> lh = tab == 0 ? Store.liveHist(this) : new ArrayList<Item>();
    // hidden categories are left out of the lists, counts and search
    Set<String> hid = Store.hidden(this, tab);
    List<Item> fav = favItems();
    favKeys.clear();
    for (Item fv : fav) favKeys.add(Store.key(fv));
    syncFavMarks();            // a star that changed is repainted on its own row, not by rebuilding the list
    String sig = catalogueSig(headerAccounts.size(), hid);
    boolean built = false;
    if (cats.isEmpty() || !sig.equals(catSig)) { buildCatalogue(hid, res, lh, fav); catSig = sig; built = true; }
    else setSpecialCounts(res, lh, fav);   // history or favourites moved: counts only, no rebuild, no row work
    // selection defaults and the category column are cheap, so they stay in step on every call
    if (selId == null) selId = (tab != 0 && !res.isEmpty()) ? RES : "";
    catSel = 0;
    for (int i = 0; i < cats.size(); i++) if (cats.get(i).id.equals(selId)) catSel = i;
    Cat selected = Rows.at(cats, catSel);
    if (selected == null) return;
    if (!selected.id.equals(selId)) selId = selected.id;
    refreshCatView();
    String q = search.getText().toString().trim().toLowerCase();
    String ssig = sig + "|" + selId + "|" + q + "|" + specialKeys(selId, res, lh, fav);
    if (ssig.equals(selSig)) { updateSuffix(); Diag.end("filter", "rows unchanged built=" + built); return; }   // nothing that shapes the rows changed: keep the rows as they are
    selSig = ssig;
    boolean wholeTab = q.length() > 0;   // a search covers the whole tab, not only the highlighted category
    List<Item> src = selId.equals(RES) ? res : selId.equals(LREC) ? lh : selId.equals(FAV) ? fav : vis;
    srcCount = src.size();
    liveNo = new int[0];
    int[] idx = new int[0];
    int rn = 0;
    for (int p = 0; p < src.size(); p++) {
      Item it = src.get(p);
      if (!wholeTab && !selId.equals(RES) && !selId.equals(LREC) && !selId.equals(FAV) && selId.length() > 0) {
        if (selId.equals("\u0001other") ? known.contains(it.cat) : !selId.equals(it.cat)) continue;
      }
      if (q.length() > 0 && !it.lc().contains(q)) continue;
      if (rn == idx.length) idx = java.util.Arrays.copyOf(idx, rn == 0 ? 64 : rn * 2);
      idx[rn++] = p;
    }
    int[] want = rn == idx.length ? idx : java.util.Arrays.copyOf(idx, rn);
    // The same rows in the same order: keep the adapter, the row-text cache and every measured height exactly as
    // they are. A refresh that came back with the same catalogue used to bump the signature and throw all of it away.
    if (src == shownSrc && java.util.Arrays.equals(want, shownIdx)) {
      updateSuffix();
      Diag.end("filter", "rows identical shown=" + shown.size());
      return;
    }
    // the backing list is about to be replaced, so the view must not point into the old one while that happens
    clearShown();
    liveNo = new int[0];   // the numbers below belong to these rows; until they are counted, no number is shown
    setShown(src, want);
    // channel numbers, counted the same way the player counts them
    if (tab == 0) {
      boolean byCat = selId == null || selId.length() == 0;
      Map<String, Integer> seq = new HashMap<>();
      int[] nums = new int[shown.size()];
      for (int p = 0; p < shown.size(); p++) {
        String k = byCat ? shown.get(p).cat : "";
        Integer n = seq.get(k); n = n == null ? 1 : n + 1; seq.put(k, n);
        nums[p] = n;
      }
      liveNo = nums;
    }
    notifyItemsChanged();
    updateSuffix();
    warmFirstScreen();
    Diag.end("filter", "tab=" + tab + " shown=" + shown.size() + " built=" + built + " liveNo=" + liveNo.length);
  }

  void open(int pos) {
    // the list can shrink between the click and this handler (a filter, a refresh, a history change): the other
    // row handlers all guard this, these three did not
    if (pos < 0 || pos >= shown.size()) return;
    navStage = 0;              // he went into an item, so Back starts again from the item list
    Item it = shown.get(pos);
    ReportLog.item(it);
    saveNav(pos);
    // a playback started from a search keeps the query and the results, so the player panel can show them
    String q = search.getText().toString().trim();
    PlayerActivity.searchQuery = q;
    PlayerActivity.searchResults = q.length() > 0 ? snapshotRows(shownSrc,shownIdx) : null;
    if (it.kind.equals("series")) {
      Intent i = new Intent(this, SeriesActivity.class);
      i.putExtra("id", it.id); i.putExtra("name", it.name); i.putExtra("acct", it.acct); i.putExtra("img", it.img);
      startActivity(i);
    } else if (it.kind.equals("ep") && it.sid.length() > 0) {
      Intent i = new Intent(this, SeriesActivity.class);
      i.putExtra("id", it.sid); i.putExtra("name", it.sname); i.putExtra("acct", it.acct); i.putExtra("img", it.img); i.putExtra("play", it.id); i.putExtra("nonce", System.currentTimeMillis()); i.putExtra("fromBeginning", it.continueNext);
      startActivity(i);
    } else if (it.kind.equals("live") && prev != null && prev.enabled()) {
      // live channels only: the first OK plays the channel small in the corner, OK again opens it full
      // screen. Movies, series and episodes open full screen on the first OK, as they always did.
      if (prev.isShowing() && same(it, prev.current())) { expand(pos); return; }
      prev.play(it);
    } else openFull(pos);
  }
  static boolean same(Item a, Item b) { return a != null && b != null && a.id.equals(b.id) && a.acct.equals(b.acct) && a.kind.equals(b.kind); }
  // full screen, carrying on from the corner preview's position
  void expand(int pos) { if (pos < 0 || pos >= shown.size()) return; expandItem(shown.get(pos)); }
  // opens this exact item full screen, whether or not it is in the list on screen (he may have zapped into
  // another category in the player and come back to a preview of a channel that is not in this list)
  void expandItem(Item it) {
    if (it == null) return;
    Zap.tap();                 // his press: the start figure is counted from here, not from the request
    toPlayer = true;
    long at = -1;
    if (prev != null && prev.isShowing()) {
      // preferred: carry the running stream into the full-screen player, no new connection and no gap.
      // only when that is not possible (another engine, a different channel) fall back to a fresh start.
      if (prev.canCarry(it)) prev.carryToPlayer();   // now includes the built-in player: one engine, one connection
      else {
        // Live runs on the built-in player, and MediaPlayer cannot be pointed at a new surface without stalling, so a
        // live expand does not carry the stream: the preview freezes its frame, lets go of the connection, and the
        // player opens the same address at the live edge underneath that still. One connection at a time, no swap.
        at = prev.pos();
        if ("live".equals(it.kind)) prev.freezeAndStop(); else prev.stop();
      }
    }
    // Only a film takes its position from the corner preview; a live channel always rejoins at the live edge.
    if (at > 0 && !"live".equals(it.kind)) PlayerActivity.startAt = at;
    PlayerActivity.fromPreview = true;
    openFullItem(it);
  }
  void openFull(int pos) { if (pos < 0 || pos >= shown.size()) return; openFullItem(shown.get(pos)); }
  void openFullItem(Item it) {
    if (it == null) return;
    toPlayer = true;                                     // freeze the column layout through the transition
    // Never run the corner preview and the player together - and take the preview's last drawn frame first, so the cut
    // to the player window is covered by the picture that was already on screen instead of black.
    if (prev != null && prev.isShowing()) prev.freezeAndStop();
    else if (prev != null) prev.stop();
    // by reference, not a copy: the player only reads these, and a copy of a large catalogue is memory the
    // 32-bit box does not have to spare while a stream is running
    PlayerActivity.liveCats = data == null ? null : data.cats;
    boolean isLive = it.kind.equals("live") && data != null;
    PlayerActivity.allLive = isLive ? data.items : null;
    boolean allOrRes = selId == null || selId.length() == 0 || selId.equals(RES);
    if (isLive && allOrRes && search.getText().toString().trim().length() == 0) {
      // Zap stays inside the category being watched, but building that list means walking the WHOLE catalogue - every
      // entry is materialised out of the packed file - and doing it here put two seconds of work on the UI thread
      // exactly while the channel was starting (his hang report: 2012 ms, PackedCatalogue.get on the main thread).
      // The player starts with the channel he pressed and nothing else; the zap list is built on a worker and swapped in
      // when it is ready, which is long before he can press Next.
      PlayerActivity.items = new ArrayList<>();
      PlayerActivity.items.add(it);
      PlayerActivity.start = 0;
      final Item pressed = it;
      final Object catalogue = data.items;
      Thread t = new Thread(new Runnable() { public void run() {
        try {
          List<Item> l = new ArrayList<>();
          @SuppressWarnings("unchecked") java.util.List<Item> all = (java.util.List<Item>) catalogue;
          for (Item x : all) if (x.cat.equals(pressed.cat)) l.add(x);
          int at = PlayerActivity.find(l, pressed);
          if (at < 0) { l.add(pressed); at = l.size() - 1; }
          final List<Item> built = l;
          final int startAt = at;
          runOnUiThread(new Runnable() { public void run() {
            // only if the player is still on the channel he pressed with the one-item list: never clobber a zap
            if (PlayerActivity.items != null && PlayerActivity.items.size() == 1
                && PlayerActivity.items.get(0) == pressed) {
              PlayerActivity.items = built;
              PlayerActivity.start = startAt;
            }
          } });
        } catch (Throwable ignored) { }
      } }, "zap-list");
      t.setDaemon(true);
      t.start();
    }
    else if (selId != null && selId.equals(RES)) { PlayerActivity.items = new ArrayList<>(); PlayerActivity.items.add(it); PlayerActivity.start = 0; }
    else {
      int p2 = PlayerActivity.find(shown, it);
      if (p2 >= 0) {
        // Same rule: never copy a whole section on the press path. The player gets the pressed item and the real list
        // is swapped in from a worker when it exists.
        PlayerActivity.items = new ArrayList<>();
        PlayerActivity.items.add(it);
        PlayerActivity.start = 0;
        final Item pressed2 = it;
        final List<Item> from = shown;
        Thread t2 = new Thread(new Runnable() { public void run() {
          try {
            int q = PlayerActivity.find(from, pressed2);
            if (q < 0) return;
            final List<Item> built = new ArrayList<>(from);
            final int startAt = q;
            runOnUiThread(new Runnable() { public void run() {
              if (PlayerActivity.items != null && PlayerActivity.items.size() == 1
                  && PlayerActivity.items.get(0) == pressed2) {
                PlayerActivity.items = built;
                PlayerActivity.start = startAt;
              }
            } });
          } catch (Throwable ignored) { }
        } }, "zap-list");
        t2.setDaemon(true);
        t2.start();
      }
      else { List<Item> one = new ArrayList<>(); one.add(it); PlayerActivity.items = one; PlayerActivity.start = 0; }
    }
    PlayerActivity.setOrigin(this, "tab|" + tab);
    Zap.tap();                 // his press on the channel: everything after this is our time
    try {
      startActivity(new Intent(this, PlayerActivity.class));
    } catch (Throwable t) {
      // the player never came up, so the frozen layout has to be released here or the preview column would
      // stay where it is for the rest of the session
      toPlayer = false;
      applyPreviewPad();
      U.toast(this, "Could not open the player");
    }
  }

  // rotation: the activity is kept (no recreate, so no refetch and no lost position), so the two things that are
  // measured from the screen width are measured again here
  @Override public void onConfigurationChanged(android.content.res.Configuration cfg) {
    super.onConfigurationChanged(cfg);
    if (prev != null) prev.resize();
    applyWidths(); applyView(); applyPreviewPad(); spreadHeader();
    U.relayoutDialogs(this);
  }

  @Override public void onBackPressed() {
    if (dismissRecovery()) return;
    holdPointerFocusUntilMove();
    if (quranMode && quran != null) {
      if (!quran.back()) { leaveQuran(); tabs[tab].requestFocus(); }
      return;
    }
    if (prev != null && prev.isShowing()) { prev.stop(); return; }   // first Back closes the corner preview
    // the query survives going up a level; it is cleared only while the cursor is in the box itself
    if (search.hasFocus() && search.getText().length() > 0) { search.setText(""); return; }
    // One level up each press: items -> categories -> tab bar -> exit. The stage is what decides, and focus can
    // only lift it: a pointer drifting back over the item list used to put the stage back to items, so every Back
    // went to the categories again and the screen never closed.
    if (catList.hasFocus()) navStage = Math.max(navStage, 1);
    if (tabs[tab].hasFocus() || acctBtn.hasFocus() || (viewBtn != null && viewBtn.hasFocus())) navStage = Math.max(navStage, 2);
    if (navStage == 0) {
      navStage = 1;
      if (catsView.isEmpty() || !catList.requestFocus()) { navStage = 2; tabs[tab].requestFocus(); }
      else { catSel = Math.max(0, Math.min(catSel, Math.max(0, cats.size() - 1))); revealCategory(); }
      return;
    }
    if (navStage == 1) { navStage = 2; tabs[tab].requestFocus(); return; }
    finish();
  }
}
