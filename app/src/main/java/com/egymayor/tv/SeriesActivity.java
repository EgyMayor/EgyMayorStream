package com.egymayor.tv;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class SeriesActivity extends BaseActivity {
  List<Item> all = new ArrayList<>();      // every episode, ordered by season then episode
  List<Item> shown = new ArrayList<>();    // episodes of the selected season
  List<Integer> seasons = new ArrayList<>();
  List<String> seasonLabels = new ArrayList<>();
  int selSeason = 0;
  // Back steps up a ladder the app owns: 0 = the episode list is the working pane, 1 = the season column is.
  // It is deliberately NOT read back from focus. A pointer drifting over the episode list re-focuses it a moment
  // after Back, so the old focus test put the next Back back on the same step and the screen never closed.
  int stage = 0;
  Rows<Item> adapter;
  Rows<String> sAdapter;
  TextView info, titleTv;
  Item seriesItem() { Item s = new Item(); s.acct = getIntent().getStringExtra("acct"); s.kind = "series"; s.id = getIntent().getStringExtra("id"); s.name = getIntent().getStringExtra("name"); String im = getIntent().getStringExtra("img"); s.img = im == null ? "" : im; if (s.acct == null) s.acct = ""; if (s.id == null) s.id = ""; if (s.name == null) s.name = ""; return s; }
  String titleText() { return (Store.isFav(this, seriesItem()) ? "\u2605 " : "") + seriesItem().name; }
  void toggleSeriesFav() {
    boolean on = Store.toggleFav(this, seriesItem());
    U.toast(this, (on ? "Series added to Favorites: " : "Series removed from Favorites: ") + seriesItem().name);
    if (titleTv != null) titleTv.setText(titleText());
  }
  ListView list, sList;
  ProgressBar prog;
  boolean autoDone = false;
  String lastPlayedId = "";

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Store.init(this);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(U.BG);
    U.overscan(root);   // TV safe area
    TextView t = new TextView(this); titleTv = t;
    t.setText(titleText()); t.setTextSize(22); t.setTextColor(U.TXT);
    t.setHorizontallyScrolling(false); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END);   // a long name wraps to two lines, never more
    t.setPadding(U.dp(this, 6), U.dp(this, 2), 0, U.dp(this, 2));
    root.addView(t);
    info = new TextView(this); info.setTextColor(U.DIM); info.setText("");
    info.setPadding(U.dp(this, 6), 0, 0, U.dp(this, 2));
    root.addView(info);
    prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    prog.setIndeterminate(true);
    prog.setVisibility(View.GONE);
    root.addView(prog, new LinearLayout.LayoutParams(-1, U.dp(this, 4)));
    LinearLayout panes = new LinearLayout(this);
    sList = new ListView(this);
    sList.setBackgroundDrawable(U.rr(this, U.SURF));
    U.style(this, sList);
    sAdapter = new Rows<String>(this) {
      @Override public View getView(int p, View cv, ViewGroup par) {
        TextView tv = cv instanceof TextView ? (TextView) cv : new U.Marq(SeriesActivity.this);
        U.row(SeriesActivity.this, tv); tv.setTextSize(15);
        tv.setText(U.s(getItem(p)));
        if (tv instanceof U.Marq) ((U.Marq) tv).marq(p == selSeason);
        tv.setTextColor(p == selSeason ? U.accent(SeriesActivity.this) : U.TXT);
        tv.setBackgroundColor(p == selSeason ? U.tint(SeriesActivity.this) : Color.TRANSPARENT);
        return tv;
      }
    };
    sList.setAdapter(sAdapter);
    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -1, 26); sp.rightMargin = U.dp(this, 6);
    panes.addView(sList, sp);
    list = new ListView(this);
    U.style(this, list);
    list.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() { public boolean onItemLongClick(android.widget.AdapterView<?> pp, View v, int ps, long id) { Item it = adapter.getItem(ps); if (it != null) itemMenu(it); return true; } });
    adapter = new Rows<Item>(this) {
      @Override public View getView(int p, View cv, ViewGroup par) {
        TextView tv = cv instanceof TextView ? (TextView) cv : new U.Marq(SeriesActivity.this);
        U.row(SeriesActivity.this, tv);
        Item ep = getItem(p);
        if (ep == null) return Rows.empty(SeriesActivity.this);
        String k = Store.key(ep);
        long pos = Store.pos(SeriesActivity.this, k);
        tv.setText(U.s((Store.watched(SeriesActivity.this, k) ? "\u2713  " : pos > 10000 ? "\u25B6  " : "") + ep.name));
        if (tv instanceof U.Marq) ((U.Marq) tv).marq(p == list.getSelectedItemPosition());
        boolean last = ep.id.equals(lastPlayedId);
        tv.setTextColor(last ? U.accent(SeriesActivity.this) : U.TXT);
        // the episode he is on is the selected one, and selection is the only thing that fills a row
        tv.setBackgroundColor(last ? U.tint(SeriesActivity.this) : Color.TRANSPARENT);
        return tv;
      }
    };
    list.setAdapter(adapter);
    panes.addView(list, new LinearLayout.LayoutParams(0, -1, 74));
    root.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
    FrameLayout wrap = new FrameLayout(this);
    wrap.addView(root, new FrameLayout.LayoutParams(-1, -1));
    setContentView(wrap);
    list.requestFocus();   // the episode list, not the season column: nothing above the list opens looking chosen
    sList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
      public void onItemClick(AdapterView<?> p, View v, int pos, long id) { if (pos < 0 || pos >= seasons.size()) return; pickSeason(pos); holdPointerFocusUntilMove(); list.requestFocus(); }
    });
    list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
      public void onItemClick(AdapterView<?> p, View v, int pos, long id) { Item it = adapter.getItem(pos); if (it != null) play(it); }
    });
    // extras read once and never null: a missing one used to reach Store.enc() as null and turn into a
    // misleading "Couldn't load episodes" instead of the real problem
    final String sid = U.s(getIntent().getStringExtra("id")), name = U.s(getIntent().getStringExtra("name")), acct = U.s(getIntent().getStringExtra("acct"));
    lastPlayedId = Store.lastEp(this, acct, sid);
    // The episodes he already had for this series are drawn before the network is asked anything, so opening a
    // series he has opened before never shows a loading state. The fetch runs underneath and only replaces the list
    // when it comes back with episodes of its own: a failed or empty refresh never clears what is on screen.
    // The cached copy is read on the fetch thread, not on the UI thread: the episode store is SQLite, and a read on
    // the main thread can wait behind a catalogue write that is running in the background.
    new Thread(new Runnable() { public void run() {
      Account cachedAcct = Store.byId(SeriesActivity.this, acct);
      final List<Item> cached = cachedAcct == null ? null : Api.episodesCache(SeriesActivity.this, cachedAcct, sid);
      runOnUiThread(new Runnable() { public void run() {
        if (isFinishing() || isDestroyed()) return;
        if (cached != null && !cached.isEmpty()) show(cached, true);
        // nothing stored for this series: only now may the screen say it is loading
        else if (all.isEmpty()) { info.setText("Loading episodes..."); prog.setVisibility(View.VISIBLE); }
      } });
      List<Item> r = null; String err = null;
      try {
        Account a = Store.byId(SeriesActivity.this, acct);
        if (a == null) throw new Exception("account not found");
        r = Api.episodes(a, sid);
        for (Item it : r) { it.acct = acct; it.sid = sid; it.sname = name; }
      } catch (Throwable e) { err = Api.friendly(e); }
      // the write happens here, on the fetch thread, so a long series never blocks the screen that is drawing
      if (r != null && !r.isEmpty()) { try { Api.saveEpisodes(SeriesActivity.this, Store.byId(SeriesActivity.this, acct), sid, r); } catch (Throwable t) { } }
      final List<Item> rr = r; final String ee = err;
      runOnUiThread(new Runnable() { public void run() {
        if (isFinishing() || isDestroyed()) return;
        if (ee != null || rr == null || rr.isEmpty()) {
          // nothing came back: the list on screen stays exactly as it is, and the note only speaks when it is empty
          if (all.isEmpty()) { prog.setVisibility(View.GONE); info.setText(ee != null ? "Couldn't load episodes. Go back and reopen the series to retry." : "No episodes found"); }
          if (resumeRequested()) info.setText("Saved episode could not be verified. Choose an episode to play.");
          return;
        }
        show(rr, true);
      } });
    } }).start();
  }

  // What the screen last drew, so a refresh that brings back the same episodes rebuilds nothing and moves nothing.
  String shownSig = "";
  static String sigOf(List<Item> l) {
    StringBuilder b = new StringBuilder();
    for (Item it : l) b.append(it.id).append('\u0001').append(it.sn).append(':').append(it.en).append('\u0001').append(U.s(it.name)).append('\u0002');
    return b.toString();
  }
  // Draw an episode list. Used for the cached copy at once and for the refresh when it has something to say.
  void show(List<Item> rr, boolean allowAuto) {
    prog.setVisibility(View.GONE);
    if (rr == null || rr.isEmpty()) return;
    String sig = sigOf(rr);
    if (sig.equals(shownSig) && !all.isEmpty() && !(allowAuto && resumeRequested())) { if (stage == 0 && !list.isFocused()) list.requestFocus(); return; }
    shownSig = sig;
    all.clear(); all.addAll(rr);
    seasons.clear(); seasonLabels.clear();
    for (Item it : all) if (!seasons.contains(it.sn)) seasons.add(it.sn);
    for (int s : seasons) { int n = 0; for (Item it : all) if (it.sn == s) n++; seasonLabels.add((s == 0 ? "Specials" : "Season " + s) + " (" + n + ")"); }
    String want = resumeRequested() ? getIntent().getStringExtra("play") : null;
    int exact = episodeIndex(all, want), target = exact;
    if (target < 0) for (int i = all.size() - 1; i >= 0; i--) if (Store.pos(SeriesActivity.this, Store.key(all.get(i))) > 10000) { target = i; break; }
    int si = target < 0 ? 0 : seasons.indexOf(all.get(target).sn);
    pickSeason(si);
    if (target >= 0) { int row = shown.indexOf(all.get(target)); if (row >= 0) U.keepSelected(list, row); }
    if (allowAuto && exact >= 0 && !autoDone) {
      Store.sp(this).edit().putLong("series_nonce", getIntent().getLongExtra("nonce", 0)).apply();
      if (getIntent().getBooleanExtra("fromBeginning", false)) PlayerActivity.startAt = 0;
      play(all.get(exact));
    }
    else if (want != null && allowAuto && !autoDone) info.setText("Saved episode not in this list. Choose an episode to play.");
    // the episodes arrived late: take focus only if he has not already gone up to the seasons meanwhile
    else if (stage == 0) list.requestFocus();
  }

  boolean resumeRequested() {
    long n = getIntent().getLongExtra("nonce", 0);
    return !autoDone && getIntent().getStringExtra("play") != null && n != 0 && Store.sp(this).getLong("series_nonce", 0) != n;
  }
  static int episodeIndex(List<Item> episodes, String want) {
    if (want != null) for (int i = 0; i < episodes.size(); i++) if (want.equals(episodes.get(i).id)) return i;
    return -1;
  }

  void pickSeason(int si) {
    stage = 0;                 // a season was chosen, so the episodes are the working pane again
    selSeason = si;
    shown.clear();
    if (si >= 0 && si < seasons.size()) for (Item it : all) if (it.sn == seasons.get(si)) shown.add(it);
    sAdapter.replace(seasonLabels); adapter.replace(shown);
    list.setSelection(0);
    info.setText(all.size() + " episodes, " + seasons.size() + " seasons. Playing continues into the next season. MENU or long-press OK: favorite this series");
  }

  // series and episodes open full screen on the first OK, exactly as before the corner preview existed
  void play(Item it) { autoDone = true; openFull(it); }
  void openFull(Item it) {
    PlayerActivity.allLive = null;
    PlayerActivity.items = new ArrayList<>(all);   // whole series in order: auto-next crosses seasons
    PlayerActivity.start = Math.max(0, all.indexOf(it));
    startActivity(new Intent(this, PlayerActivity.class));
  }
  // long-press on an episode: favorite the series, or take the series out of the watch history
  void itemMenu(final Item ep) {
    final Item s = seriesItem();
    boolean fav = Store.isFav(this, s);
    boolean inHist = Store.pos(this, Store.key(ep)) > 10000 || Store.lastEp(this, s.acct, s.id).length() > 0;
    List<String> opts = new ArrayList<>();
    opts.add(fav ? "Remove from favorites" : "Add to favorites");
    if (inHist) opts.add("Remove this series from Continue watching");
    final String[] arr = opts.toArray(new String[0]);
    U.dlg(new AlertDialog.Builder(this).setTitle(s.name).setItems(arr, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { toggleSeriesFav(); return; }
      U.confirm(SeriesActivity.this, "Remove " + s.name + " from watch history?\nAll its episodes go. Favorites, accounts and settings stay.", "Remove", new Runnable() { public void run() {
        List<Item> one = new ArrayList<>(); one.add(ep);
        int n = Store.removeHistory(SeriesActivity.this, one);
        U.toast(SeriesActivity.this, "Removed " + n + " from history");
        adapter.notifyDataSetChanged();
      } });
    } }).setNegativeButton("Cancel", null).show());
  }
  @Override public boolean onKeyDown(int k, android.view.KeyEvent e) {
    if (k == android.view.KeyEvent.KEYCODE_MENU) { toggleSeriesFav(); return true; }
    return super.onKeyDown(k, e);
  }
  // Back, stepped by stage: episodes -> seasons -> out. Focus can only lift the stage, never lower it, so a
  // pointer that puts focus back on the episodes cannot make Back repeat the step it already took.
  @Override public void onBackPressed() {
    if (dismissRecovery()) return;
    holdPointerFocusUntilMove();
    if (sList.hasFocus()) stage = 1;
    if (stage == 0) { stage = 1; sList.requestFocus(); U.keepSelected(sList, Math.max(0, selSeason)); return; }
    finish();
  }
  // rotation keeps the activity, so the episode list is never fetched again for a turn of the screen
  @Override public void onConfigurationChanged(android.content.res.Configuration cfg) { super.onConfigurationChanged(cfg); }
  @Override protected void onResume() { super.onResume(); if (PlayerActivity.wantNewSearch) { finish(); return; } if (adapter != null) adapter.notifyDataSetChanged(); }
}
