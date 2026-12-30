package com.egymayor.tv;

import android.content.Context;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.*;

// The Quran tab. A fourth tab button switches the main screen into this, rather than teaching the three-wide section
// paths about a fourth section: the same header stays, and this view takes the place of the catalogue panes.
// Left pane: Reciters, Radios, Favourites, Continue. Right pane: reciter cards, the riwayah and style list for the
// reciters that have more than one, the 114 surahs and radio stations.
class QuranRow { String title = "", sub = ""; Object data; QuranRow(String t, String s, Object d) { title = t; sub = s; data = d; } }

class QuranScreen {
  final MainActivity a;
  final LinearLayout root;
  final EditText search;
  final Button riwBtn, styBtn;
  TextView paneTitle;                 // the reciter whose recitations are listed, written once above the pane
  final ListView left, right;
  final TextView status, credit, headerStatus;
  boolean shownOnce;
  final java.util.Map<String, Viewport> viewports = new java.util.HashMap<>();
  Viewport hiddenLeft, hiddenRight;
  static final class Viewport {
    final int first, top;
    Viewport(ListView v) { first = v.getFirstVisiblePosition(); top = v.getChildAt(0) == null ? 0 : v.getChildAt(0).getTop() - v.getPaddingTop(); }
    void restore(ListView v) { if (v.getCount() > 0) v.setSelectionFromTop(Math.min(first, v.getCount() - 1), top); }
  }
  String levelKey() { return mode + "|" + radioCat + "|" + (open == null ? "" : open.code) + "|" + (openRec == null ? "" : openRec.code); }
  void rememberRight() { viewports.put(levelKey(), new Viewport(right)); }
  void restoreRight() { Viewport vp = viewports.get(levelKey()); if (vp != null) vp.restore(right); else if (right.getCount() > 0) right.setSelectionFromTop(0, 0); }
  void changeLevel() { clearSearch(); fillLeft(); fillRight(); restoreRight(); }
  Rows<QuranRow> leftAd, rightAd;

  int mode = 0;                       // 0 reciters, 1 radios, 2 favourites, 3 continue
  // What is playing right now, kept across the trip into the player and back, so the surah list can mark it and the
  // row can be found again when he returns.
  static String playingRec = "";
  static int playingNum = -1;
  static String playingRadio = "";   // the station the player has open, so the row still shows it after the trip back
  QReciter open;                      // reciter whose recitations are shown
  QRec openRec;                       // the chosen recitation, when a reciter has more than one
  String q = "", fRiw = "", fSty = "";
  boolean loadStarted;

  static final String[] MODES = {"Reciters", "Radios", "Favourites", "Continue"};
  String radioCat = "";                       // the station category being shown, empty for all

  QuranScreen(MainActivity act) {
    a = act;
    root = new LinearLayout(act);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setVisibility(View.GONE);

    LinearLayout tools = new LinearLayout(act);
    tools.setGravity(Gravity.CENTER_VERTICAL);
    search = new EditText(act);
    search.setSingleLine(true); search.setTextSize(14); search.setHint("Search reciters");
    search.setTextColor(U.TXT); search.setHintTextColor(U.DIM);
    search.setBackgroundDrawable(U.box(act, U.SURF));
    search.setPadding(U.dp(act, 8), U.dp(act, 5), U.dp(act, 8), U.dp(act, 5));
    search.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
      public void onTextChanged(CharSequence s, int x, int y, int z) { }
      public void afterTextChanged(android.text.Editable e) { q = e.toString().trim().toLowerCase(java.util.Locale.US); fillRight(); }
    });
    search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    tools.addView(U.searchRow(act, search), new LinearLayout.LayoutParams(0, -2, 1));
    riwBtn = U.quietBtn(act, "Riwayah");
    smallTool(riwBtn);
    riwBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickFilter(true); } });
    LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2); rl.leftMargin = U.dp(act, 6);
    tools.addView(riwBtn, rl);
    styBtn = U.quietBtn(act, "Style");
    smallTool(styBtn);
    styBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickFilter(false); } });
    LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.leftMargin = U.dp(act, 6);
    tools.addView(styBtn, sl);
    headerStatus = new TextView(act);
    headerStatus.setTextColor(U.DIM); headerStatus.setTextSize(11); headerStatus.setSingleLine(true);
    headerStatus.setPadding(U.dp(act, 6), 0, U.dp(act, 8), 0);
    tools.addView(headerStatus, new LinearLayout.LayoutParams(-2, -2));
    TextView ver = new TextView(act);
    ver.setTextColor(U.DIM); ver.setTextSize(11); ver.setSingleLine(true);
    ver.setPadding(0, 0, U.dp(act, 10), 0); ver.setText(Updater.versionLabel(act));
    tools.addView(ver, new LinearLayout.LayoutParams(-2, -2));
    root.addView(tools, new LinearLayout.LayoutParams(-1, -2));

    LinearLayout panes = new LinearLayout(act);
    left = new ListView(act); U.style(act, left);
    left.setBackgroundDrawable(U.rr(act, U.SURF));
    leftAd = new Rows<QuranRow>(act) {
      @Override public View getView(int p, View cv, ViewGroup par) { return rowView(cv, getItem(p), true, p == mode); }
    };
    left.setAdapter(leftAd);
    left.setOnItemClickListener(new AdapterView.OnItemClickListener() { public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
      if (mode == pos) return;
      rememberRight(); mode = pos; open = null; openRec = null; radioCat = ""; changeLevel();
    } });
    LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, -1, 30); llp.rightMargin = U.dp(act, 3);
    panes.addView(left, llp);

    FrameLayout rightWrap = new FrameLayout(act);
    right = new ListView(act); U.style(act, right);
    right.setClipToPadding(false);
    right.setPadding(0, 0, 0, U.dp(act, 6));
    rightAd = new Rows<QuranRow>(act) {
      @Override public View getView(int p, View cv, ViewGroup par) { return rowView(cv, getItem(p), false, false); }
    };
    right.setAdapter(rightAd);
    search.setOnEditorActionListener((v, action, event) -> { right.requestFocus(); return true; });
    right.setOnItemClickListener(new AdapterView.OnItemClickListener() { public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
      QuranRow r = rightAd.getItem(pos);
      if (r == null || r.data == null) return;
      if (r.data instanceof QReciter) { rememberRight(); open = (QReciter) r.data; openRec = null; openReciter(); restoreRight(); }
      else if (r.data instanceof QRec) {
        rememberRight(); openRec = (QRec) r.data; changeLevel();
        final QRec requested = openRec;
        Quran.fetchSurahTimes(a, requested, new Runnable() { public void run() {
          a.runOnUiThread(new Runnable() { public void run() { if (openRec == requested) { Viewport v = new Viewport(right); fillRight(); if (root.isShown()) v.restore(right); } } });
        } });
      }
      else if (r.data instanceof QSurah) { playSurah(((QSurah) r.data).num); }
      else if (r.data instanceof Item) { playQuranItem((Item) r.data); }
      else if (r.data instanceof QRadio) { playRadio((QRadio)r.data); }
      else if (r.data instanceof String) {
        String tag = (String) r.data;
        rememberRight();
        if (tag.equals("back")) radioCat = ""; else radioCat = tag;
        changeLevel();
      }
    } });
    right.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() { public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
      QuranRow r = rightAd.getItem(pos);
      if (r == null || r.data == null) return false;
      if (r.data instanceof QSurah) {
        Item it = quranItem((QSurah) r.data);
        if (it == null) return false;
        boolean on = Store.toggleFav(act, it);
        U.toast(act, on ? "Added to favourites: " + it.name : "Removed from favourites: " + it.name);
        if (mode == 2) fillRight();
        return true;
      }
      if (r.data instanceof Item) {
        Item it = (Item) r.data;
        boolean on = Store.toggleFav(act, it);
        U.toast(act, on ? "Added to favourites: " + it.name : "Removed from favourites: " + it.name);
        fillRight();
        return true;
      }
      return false;
    } });
    // The reciter's name is written once here, not on every row: every row in this pane is the same reciter, and
    // repeating it cost the row the space its riwayah and style need.
    paneTitle = new TextView(act);
    paneTitle.setTextColor(U.DIM); paneTitle.setTextSize(12); paneTitle.setSingleLine(true);
    paneTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
    paneTitle.setPadding(U.dp(act, 10), U.dp(act, 2), U.dp(act, 10), U.dp(act, 2));
    paneTitle.setVisibility(View.GONE);
    LinearLayout rightCol = new LinearLayout(act);
    rightCol.setOrientation(LinearLayout.VERTICAL);
    rightCol.addView(paneTitle, new LinearLayout.LayoutParams(-1, -2));
    rightCol.addView(right, new LinearLayout.LayoutParams(-1, 0, 1));
    rightWrap.addView(rightCol, new FrameLayout.LayoutParams(-1, -1));
    status = new TextView(act); status.setTextColor(U.DIM); status.setTextSize(15); status.setGravity(Gravity.CENTER);
    status.setPadding(U.dp(act, 12), U.dp(act, 12), U.dp(act, 12), U.dp(act, 12));
    rightWrap.addView(status, new FrameLayout.LayoutParams(-1, -1));
    panes.addView(rightWrap, new LinearLayout.LayoutParams(0, -1, 70));
    root.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));

    credit = new TextView(act);
    credit.setText("Audio from mp3quran.net");
    credit.setTextColor(U.DIM); credit.setTextSize(11);
    credit.setPadding(U.dp(act, 8), U.dp(act, 2), U.dp(act, 8), U.dp(act, 2));
    root.addView(credit, new LinearLayout.LayoutParams(-1, -2));
  }

  View view() { return root; }

  void smallTool(Button b) {
    b.setTextSize(14); b.setMinHeight(0); b.setMinimumHeight(0);
    b.setPadding(U.dp(a, 8), U.dp(a, 5), U.dp(a, 8), U.dp(a, 5));
  }
  View rowView(View cv, QuranRow r, boolean leftPane, boolean active) {
    LinearLayout row = cv instanceof LinearLayout ? (LinearLayout)cv : null;
    if (row == null) {
      row = new LinearLayout(a); row.setOrientation(LinearLayout.VERTICAL);
      row.setPadding(U.dp(a, 14), U.dp(a, 11), U.dp(a, 10), U.dp(a, 11));
      for (int i = 0; i < 3; i++) {
        TextView t = new TextView(a); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(t, new LinearLayout.LayoutParams(-1, -2));
      }
    }
    TextView title = (TextView) row.getChildAt(0), sub = (TextView) row.getChildAt(1), mark = (TextView) row.getChildAt(2);
    boolean playing = !leftPane && r != null && ((r.data instanceof QSurah && openRec != null
        && playingRec.equals(openRec.code) && playingNum == ((QSurah)r.data).num)
        || (r.data instanceof QRadio && playingRadio.length() > 0 && playingRadio.equals(radioId((QRadio)r.data))));
    row.setBackgroundColor(active ? U.tint(a) : Color.TRANSPARENT);
    title.setText(r == null ? "" : U.s(r.title)); title.setTextSize(16);
    title.setTextColor(playing || active ? U.accent(a) : U.TXT);
    title.setTypeface(android.graphics.Typeface.DEFAULT, playing ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    sub.setText(r == null ? "" : r.sub); sub.setTextSize(11); sub.setTextColor(U.DIM);
    sub.setVisibility(sub.length() == 0 ? View.GONE : View.VISIBLE);
    mark.setText("Playing"); mark.setTextSize(11); mark.setTextColor(U.accent(a));
    mark.setVisibility(playing ? View.VISIBLE : View.GONE);
    return row;
  }

  static String radioId(QRadio station){return station.id.isEmpty()?Integer.toHexString((station.name+"|"+station.url).hashCode()):station.id;}
  static Item radioItem(QRadio station){
    if(station==null||station.url==null||!(station.url.startsWith("https://")||station.url.startsWith("http://")))return null;
    Item it=new Item();it.id="qr:"+radioId(station);it.kind="quranradio";it.name=station.name;it.cat="Quran radio";it.url=station.url;return it;
  }
  void playRadio(QRadio station){
    Item it=radioItem(station);
    // No address in the list (an upgraded box can still hold the older document): ask the provider for it here and
    // play it in this same click. He is never told to refresh the catalogue himself.
    if(it==null){resolveAndPlay(station);return;}
    openRadio(it,station);
  }
  void resolveAndPlay(final QRadio station){
    if(resolvingRadio){U.toast(a,"Still getting the station address...");return;}
    resolvingRadio=true;
    U.toast(a,"Getting the station address...");
    new Thread(new Runnable(){public void run(){
      final QRadio fresh=Quran.resolveRadio(a,station.id,station.name);
      a.runOnUiThread(new Runnable(){public void run(){
        resolvingRadio=false;
        ReportLog.quranRadio(station.id.length()>0?station.id:station.name,"on_demand",fresh!=null);
        Item it=fresh==null?null:radioItem(fresh);
        if(it==null){U.toast(a,"This station has no address from the provider right now.");return;}
        openRadio(it,fresh);
      }});
    }},"quran-radio").start();
  }
  volatile boolean resolvingRadio;
  void openRadio(Item it,QRadio station){
    try{
      org.json.JSONObject origin=new org.json.JSONObject();origin.put("cat",radioCat);origin.put("id",radioId(station));origin.put("query",search.getText().toString());
      origin.put("first",right.getFirstVisiblePosition());origin.put("top",right.getChildAt(0)==null?0:right.getChildAt(0).getTop()-right.getListPaddingTop());
      playingRec = ""; playingNum = -1; playingRadio = radioId(station);
      PlayerActivity.setOrigin(a,"radio|"+origin);PlayerActivity.items=java.util.Collections.singletonList(it);PlayerActivity.start=0;PlayerActivity.startAt=-1;
      a.startActivity(new android.content.Intent(a,PlayerActivity.class));
    }catch(Exception e){PlayerActivity.clearOrigin(a);U.toast(a,"Could not open the player");}
  }
  void place(int selection,int first,int top){
    if(selection>=0){right.setSelection(selection);if(selection==first)right.setSelectionFromTop(first,top);}
    else right.setSelectionFromTop(first,top);
  }
  void restoreRadio(String saved){
    try{
      org.json.JSONObject old=new org.json.JSONObject(saved);mode=1;open=null;openRec=null;radioCat=old.optString("cat","all");
      search.setText(old.optString("query"));q=search.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
      fillLeft();fillRight();right.requestFocus();
      int target=-1;for(int i=0;i<rightAd.getCount();i++){QuranRow row=rightAd.getItem(i);if(row.data instanceof QRadio&&radioId((QRadio)row.data).equals(old.optString("id"))){target=i;break;}}
      final int selection=target,first=old.optInt("first"),top=old.optInt("top");
      // set now, and again once the rebuilt list has been laid out: the first call keeps the station under the
      // remote when the list is already there, the second puts it back at the exact row offset after a rebuild
      place(selection,first,top);
      right.post(()->{if(mode==1)place(selection,first,top);});
    }catch(org.json.JSONException ignored){}
  }
  // A surah plays through the app's own player, not a second one: the whole recitation's coverage goes to it as the
  // item list, so the player's own seek bar, INFO panel, back behaviour and auto-next are the ones in use, and the
  // next surah is simply the next item. The URL is the recitation's audio.base plus audio.files.original with the
  // number substituted, which is what the API itself sends.
  Item quranItem(QSurah s) {
    if (openRec == null || s == null) return null;
    String u = Quran.url(openRec, s.num);
    if (u.length() == 0) return null;
    Item it = new Item();
    it.id = "q:" + openRec.code + ":" + s.num;
    it.kind = "quran";
    QSurah qs = Quran.surah(s.num);
    it.name = s.num + ". " + (qs == null ? "" : qs.ar);
    it.cat = styleAr(openRec.style).length() > 0 ? styleAr(openRec.style) : "Quran";
    it.acct = "";
    it.url = u;
    return it;
  }
  void playSurah(int num) {
    if (openRec == null) return;
    if (!playable(openRec, num)) { U.toast(a, "This surah is not in this recitation"); return; }
    java.util.List<Item> list = new java.util.ArrayList<>();
    int start = 0, i = 0;
    for (int n : surahOrder()) {
      if (!playable(openRec, n)) continue;
      QSurah qs = Quran.surah(n);
      Item it = quranItem(qs == null ? new QSurah() {{ num = n; }} : qs);
      if (it == null) continue;
      if (n == num) start = i;
      list.add(it);
      i++;
    }
    if (list.isEmpty()) { U.toast(a, "This recitation has no audio address for that surah"); return; }
    playingRec = openRec.code;
    playingNum = num;
    playingRadio = "";
    rememberQuran(list.get(start));
    // leaving the player must come back to this reciter, this recitation and this surah, not to whatever tab was last
    PlayerActivity.setOrigin(a, "quran|" + (open == null ? "" : open.code) + "|" + openRec.code + "|" + num);
    PlayerActivity.items = list;
    PlayerActivity.start = start;
    fillRight();
    try { a.startActivity(new android.content.Intent(a, PlayerActivity.class)); }
    catch (Throwable t) { U.toast(a, "Could not open the player"); }
  }
  // resuming one from the favourites or continue list: the same recitation list is rebuilt so next and wrap work
  void playQuranItem(Item it) {
    if (it == null) return;
    String[] parts = it.id.split(":");
    if (parts.length < 3) return;
    QRec r = null;
    for (QRec x : Quran.recs) if (x.code.equals(parts[1])) { r = x; break; }
    if (r == null) { U.toast(a, "That recitation is not in the catalogue any more"); return; }
    int num;
    try { num = Integer.parseInt(parts[2]); } catch (Throwable t) { return; }
    openRec = r;
    for (QReciter q : Quran.reciters) if (q.code.equals(r.rec)) { open = q; break; }
    playSurah(num);
  }
  // the continue list is the last few surahs played, newest first, with the position the player saved
  void rememberQuran(Item it) {
    try {
      org.json.JSONArray a2 = new org.json.JSONArray(Store.sp(a).getString("qlast", "[]"));
      org.json.JSONArray out = new org.json.JSONArray();
      out.put(it.id);
      for (int i = 0; i < a2.length() && out.length() < 12; i++) if (!it.id.equals(a2.optString(i))) out.put(a2.optString(i));
      Store.sp(a).edit().putString("qlast", out.toString()).apply();
    } catch (Throwable t) { }
  }
  Item quranItemById(String id) {
    String[] parts = id.split(":");
    if (parts.length < 3) return null;
    QRec r = null;
    for (QRec x : Quran.recs) if (x.code.equals(parts[1])) { r = x; break; }
    if (r == null) return null;
    int num;
    try { num = Integer.parseInt(parts[2]); } catch (Throwable t) { return null; }
    QRec save = openRec;
    openRec = r;
    QSurah qs = Quran.surah(num);
    Item it = quranItem(qs == null ? new QSurah() {{ num = num; }} : qs);
    openRec = save;
    return it;
  }
  // the riwayah written once above the pane, and only when every recitation in it carries the same one
  static String commonRiwayah(String reciterCode) {
    String one = null;
    for (QRec r : Quran.recsFor(reciterCode)) {
      String rw = r.riwayah == null ? "" : r.riwayah.trim();
      if (rw.length() == 0) continue;
      if (one == null) one = rw;
      else if (!one.equals(rw)) return "";
    }
    return one == null ? "" : one;
  }
  static String length(long ms) {
    long s2 = Math.max(0, ms / 1000);
    long h = s2 / 3600, m = (s2 % 3600) / 60, sec = s2 % 60;
    return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(java.util.Locale.US, "%d:%02d", m, sec);
  }
  static String clock(long ms) {
    long s = Math.max(0, ms / 1000);
    long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
    return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(java.util.Locale.US, "%d:%02d", m, sec);
  }
  // Put the Quran view back exactly where the player was launched from.
  void restoreFrom(String reciterCode, String recCode, int surah) {
    if (reciterCode == null || reciterCode.length() == 0) return;
    mode = 0;
    open = null;
    for (QReciter r : Quran.reciters) if (r.code.equals(reciterCode)) { open = r; break; }
    openRec = null;
    for (QRec r : Quran.recsFor(reciterCode)) if (r.code.equals(recCode)) { openRec = r; break; }
    playingRec = recCode == null ? "" : recCode;
    playingNum = surah;
    clearSearch();
    fillLeft();
    fillRight();
    // the playing surah is brought into view after the list has been laid out, not while it is being replaced
    final int at = indexOfNum(surah);
    if (at >= 0) right.post(new Runnable() { public void run() { try { right.setSelection(at); } catch (Throwable ignored) { } } });
  }
  int indexOfNum(int num) {
    for (int i = 0; i < rightAd.getCount(); i++) {
      QuranRow row = rightAd.getItem(i);
      if (row != null && row.data instanceof QSurah && ((QSurah) row.data).num == num) return i;
    }
    return -1;
  }

  void show() {
    root.setVisibility(View.VISIBLE);
    if (shownOnce && Quran.loaded() && !Quran.radios.isEmpty()) {
      if (hiddenLeft != null) hiddenLeft.restore(left);
      if (hiddenRight != null) hiddenRight.restore(right);
      return;
    }
    shownOnce = true;
    fillLeft(); fillRight();
    if (!Quran.loaded() || Quran.radios.isEmpty()) load();
  }
  void hide() {
    hiddenLeft = new Viewport(left); hiddenRight = new Viewport(right);
    root.setVisibility(View.GONE);
  }
  boolean back() {
    if (search.hasFocus() && search.length() > 0) { clearSearch(); return true; }
    if (mode == 0 && openRec != null) { rememberRight(); openRec = null; changeLevel(); right.requestFocus(); return true; }
    if (mode == 0 && open != null) { rememberRight(); open = null; changeLevel(); right.requestFocus(); return true; }
    if (mode == 1 && !radioCat.isEmpty()) { rememberRight(); radioCat = ""; changeLevel(); right.requestFocus(); return true; }
    if (mode != 0) { rememberRight(); mode = 0; open = null; openRec = null; changeLevel(); left.requestFocus(); return true; }
    return false;
  }

  // Refresh from the header: pull the Quran list again, forced, the same call the first load makes.
  void refresh() {
    loadStarted = false;
    new Thread(new Runnable() { public void run() {
      try { Quran.load(a, true); } catch (Throwable t) { Quran.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage(); }
      a.runOnUiThread(new Runnable() { public void run() { loadStarted = false; fillLeft(); fillRight(); } });
    } }).start();
  }

  void load() {
    if (loadStarted) return;
    loadStarted = true;
    new Thread(new Runnable() { public void run() {
      try { Quran.load(a, false); } catch (Throwable t) { Quran.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage(); }
      a.runOnUiThread(new Runnable() { public void run() { loadStarted = false; fillLeft(); fillRight(); } });
    } }).start();
  }

  // Every control on this line belongs to the level on screen, not to the tab: riwayah and style only exist for a
  // reciter, and the search says what it will search. Showing the reciter filters over a surah list is what he
  // caught on the radios, so the rule is applied by level here and not by tab.
  void applyTools() {
    boolean reciters = mode == 0;
    boolean reciterList = reciters && open == null;
    ((View)search.getParent()).setVisibility(reciters ? View.VISIBLE : View.INVISIBLE);
    riwBtn.setVisibility(reciterList ? View.VISIBLE : View.GONE);
    styBtn.setVisibility(reciterList ? View.VISIBLE : View.GONE);
    search.setHint(open == null ? "Search reciters" : openRec == null ? "Search recitations" : "Search surahs");
  }
  void fillLeft() {
    applyTools();
    List<QuranRow> rows = new ArrayList<>();
    for (int i = 0; i < MODES.length; i++) {
      String t = MODES[i];
      String sub = i == 0 ? reciters(Quran.reciters.size()) : i == 1 ? stations(Quran.radios.size()) : "";
      rows.add(new QuranRow(t, sub, null));
    }
    leftAd.replace(rows);
  }

  void openReciter() {
    List<QRec> rs = Quran.recsFor(open.code);
    if (rs.size() == 1) { openRec = rs.get(0); }
    changeLevel();
  }

  void fillRight() {
    applyTools();
    List<QuranRow> rows = new ArrayList<>();
    String msg = "";
    if (mode == 0) {
      if (open == null) {
        // Sort acts on this list: A-Z by the name he reads, or the site's own order. The pref is his, set from the
        // header's Sort button while the Quran list is on screen.
        java.util.List<QReciter> recs = new java.util.ArrayList<>(Quran.reciters);
        if (Store.sp(a).getBoolean("quranAZ", false)) {
          java.util.Collections.sort(recs, new java.util.Comparator<QReciter>() {
            public int compare(QReciter x, QReciter y) {
              return Quran.nameOf(x).compareToIgnoreCase(Quran.nameOf(y));
            }
          });
        }
        for (QReciter r : recs) {
          if (q.length() > 0 && !matches(r, q)) continue;
          if (!passesFilters(r)) continue;
          String sub = Quran.latinOf(r);
          List<QRec> rs = Quran.recsFor(r.code);
          if (rs.size() > 0) sub = sub + (sub.length() > 0 ? "  \u00B7  " : "") + rs.size() + (rs.size() == 1 ? " recitation" : " recitations");
          rows.add(new QuranRow(Quran.nameOf(r), sub, r));
        }
        if (rows.isEmpty()) msg = Quran.reciters.isEmpty() ? (Quran.error.length() > 0 ? "Could not load the catalogue: " + Quran.error : "Loading the catalogue...") : "No reciter matches that.";
      } else if (openRec == null) {
        // The box searches this level too, on the whole name the site gives the moshaf (حفص عن عاصم - المصحف المجود)
        // and on the line under it, so part of either narrows the list. An empty box keeps every recitation, and a
        // miss says so instead of leaving a blank pane.
        for (QRec r : Quran.recsFor(open.code)) {
          String title = recTitle(r), detail = recDetail(r);
          if (q.length() > 0
              && !title.toLowerCase(java.util.Locale.US).contains(q)
              && !detail.toLowerCase(java.util.Locale.US).contains(q)
              && !(r.riwayah != null && r.riwayah.contains(q))
              && !(r.style != null && r.style.toLowerCase(java.util.Locale.US).contains(q))) continue;
          rows.add(new QuranRow(title, detail, r));
        }
        if (rows.isEmpty()) msg = q.length() > 0 ? "No recitation matches that." : "No recitations for this reciter.";
      } else {
        java.util.Map<Integer, Long> times = Quran.surahTimes(a, openRec);
        // The list is the Quran itself, all 114, in order, whatever this recitation covers. The recitation decides
        // what plays and what carries a length; it never decides what is on the list, so no cached record can leave
        // the pane with one row or hide most of the Quran.
        for (int n : surahOrder()) {
          QSurah s = Quran.surah(n);
          String name = s == null || s.ar == null || s.ar.length() == 0 ? "Surah " + n : s.ar;
          // the box on this level searches surahs: the number he types or the Arabic name
          if (q.length() > 0 && !String.valueOf(n).equals(q) && !name.contains(q) && !("surah " + n).contains(q)) continue;
          // the number is three digits, then the name, then the real length when the recitation has one: no counts
          // where a duration exists, and nothing at all where it does not
          Long d = times.get(n);
          boolean canPlay = playable(openRec, n);
          String meta = !canPlay ? "Not in this recitation" : d == null ? "" : length(d);
          rows.add(new QuranRow(String.format(java.util.Locale.US, "%03d", n) + ". " + name, meta, s == null ? new QSurah() : s));
        }
        if (rows.isEmpty()) msg = q.length() > 0 ? "No surah matches that." : "The surah list is not available right now.";
      }
    } else if (mode == 1) {
      if (radioCat.length() == 0) {
        // the API groups the stations itself, so its categories are the filters, with the same counts the channel
        // categories show
        java.util.LinkedHashMap<String, Integer> cats = new java.util.LinkedHashMap<>();
        for (QRadio r : Quran.radios) {
          String c = r.cat.length() == 0 ? "other" : r.cat;
          Integer n = cats.get(c);
          cats.put(c, n == null ? 1 : n + 1);
        }
        // One line per category: the code the API sends is a key, not a label, so it gets a display name, and the
        // count gets a singular and a plural. One line keeps the whole list inside the pane at 640 dp.
        rows.add(new QuranRow("All stations", "", "all"));
        for (java.util.Map.Entry<String, Integer> e : cats.entrySet())
          rows.add(new QuranRow(catName(e.getKey()) + "  \u00B7  " + stations(e.getValue()), "", e.getKey()));
        if (rows.isEmpty()) msg = "The station list is not available right now.";
      } else {
        rows.add(new QuranRow("\u2190 All categories", "", "back"));
        for (QRadio r : Quran.radios) {
          if (!radioCat.equals("all") && !r.cat.equals(radioCat)) continue;
          rows.add(new QuranRow(r.name, r.catAr.length() > 0 ? r.catAr : catName(r.cat), r));
        }
        if (rows.size() <= 1) msg = "No stations in this category.";
      }
    } else if (mode == 2) {
      for (Item it : Store.favs(a, "quran")) rows.add(new QuranRow(it.name, it.cat, it));
      if (rows.isEmpty()) msg = "Nothing saved yet. Press and hold a surah to add it here.";
    } else {
      try {
        org.json.JSONArray last = new org.json.JSONArray(Store.sp(a).getString("qlast", "[]"));
        for (int i = 0; i < last.length(); i++) {
          Item it = quranItemById(last.optString(i));
          if (it == null) continue;
          long p = Store.pos(a, Store.key(it));
          rows.add(new QuranRow(it.name, p > 0 ? "Continue from " + clock(p) : "From the start", it));
        }
      } catch (Throwable t) { }
      if (rows.isEmpty()) msg = "Nothing to continue yet. A surah you play is listed here.";
    }
    rightAd.replace(rows);
    if (paneTitle != null) {
      boolean show = mode == 0 && open != null;
      String head = show ? Quran.nameOf(open) : "";
      String common = show ? commonRiwayah(open.code) : "";
      if (common.length() > 0) head = head + "  \u00B7  " + common;
      paneTitle.setText(head);
      paneTitle.setVisibility(show ? View.VISIBLE : View.GONE);
    }
    boolean empty = rows.isEmpty();
    headerStatus.setText(empty ? (msg.startsWith("Loading") ? "Loading..." : "No results") : rows.size() + (rows.size() == 1 ? " item" : " items"));
    status.setText(msg);
    status.setVisibility(empty ? View.VISIBLE : View.GONE);
    right.setVisibility(empty ? View.GONE : View.VISIBLE);
  }

  // The box searches one level at a time: text typed to find a reciter must not silently filter the surahs he opens
  // next, which is what turned a full list into the one surah whose name matched.
  void clearSearch() {
    q = "";
    if (search != null && search.getText().length() > 0) search.setText("");
  }

  // The surah list, always: 1 to 114 in order, from the Quran catalogue the tab already loads. Nothing about the
  // count comes from a recitation, so no cached record can shorten it.
  static java.util.List<Integer> surahOrder() {
    java.util.List<Integer> out = new ArrayList<>();
    java.util.List<QSurah> all = new ArrayList<>(Quran.surahs);
    if (all.isEmpty()) { for (int n = 1; n <= 114; n++) out.add(n); return out; }
    java.util.Collections.sort(all, new java.util.Comparator<QSurah>() {
      public int compare(QSurah x, QSurah y) { return x.num - y.num; }
    });
    for (QSurah s : all) if (s.num > 0) out.add(s.num);
    return out;
  }
  // What the recitation can actually play. A record with no coverage at all is not evidence that a surah is missing,
  // so it blocks nothing; a record that lists surahs marks the rest unplayable instead of dropping them.
  static boolean playable(QRec r, int n) {
    return r == null || r.surahs.isEmpty() || r.surahs.contains(n);
  }

  // What the site puts under a recitation: how much of the Quran it covers, how long it runs, whether it carries
  // ayah timings, and the year when it is an old recording. A field the API leaves out is left out of the line: no
  // placeholder, no invented duration.
  // The style the API sends as a code, in Arabic: it is the one thing on the row a person reads to tell one
  // recitation of the same reciter from another when the riwayah is the same.
  static String styleAr(String style) {
    if (style == null) return "";
    String s2 = style.trim().toLowerCase(java.util.Locale.US);
    if (s2.equals("murattal")) return "\u0645\u0631\u062A\u0644";
    if (s2.equals("mujawwad")) return "\u0627\u0644\u0645\u0635\u062D\u0641 \u0627\u0644\u0645\u062C\u0648\u062F";
    if (s2.equals("muallim")) return "\u0627\u0644\u0645\u0635\u062D\u0641 \u0627\u0644\u0645\u0639\u0644\u0645";
    if (s2.equals("archival")) return "\u062A\u0633\u062C\u064A\u0644";
    if (s2.equals("featured")) return "\u062A\u0644\u0627\u0648\u0629 \u0645\u0645\u064A\u0632\u0629";
    return style;
  }
  // The style is what tells one of his recitations from another: every one of them carries the same riwayah, so a
  // riwayah title would give four identical rows. The label is the site's own fuller wording, in one mapping.
  static String recTitle(QRec r) {
    // the v3 moshaf name is the site's own wording: riwayah, style, and the year on the archival one. It is the title
    // when the join found it; the style label is the fallback when v3 is down or has no match.
    String v3 = Quran.v3Names.get(r.code);
    if (v3 != null && v3.trim().length() > 0) return v3;
    String st = styleAr(r.style);
    if (st.length() > 0) return st;
    if (r.riwayah != null && r.riwayah.trim().length() > 0) return r.riwayah;
    return "Recitation";
  }
  static String recDetail(QRec r) {
    StringBuilder b = new StringBuilder();
    int n = r.surahs.size();
    if (n > 0) b.append(r.complete ? "\u0661\u0661\u0664 \u0633\u0648\u0631\u0629" : n + " \u0633\u0648\u0631\u0629");
    if (r.durMs > 0) {
      long mins = r.durMs / 60000L, h = mins / 60, m = mins % 60;
      if (b.length() > 0) b.append("  \u00B7  ");
      b.append(h > 0 ? (m > 0 ? h + " \u0633 " + m + " \u062F" : h + " \u0633") : m + " \u062F");
    }
    if (r.timings) { if (b.length() > 0) b.append("  \u00B7  "); b.append("\u062A\u0648\u0642\u064A\u062A"); }
    String year = yearOf(r.updated);
    if (year.length() > 0) { if (b.length() > 0) b.append("  \u00B7  "); b.append(year); }
    return b.toString();
  }
  // the archival recording carries its year in the title on the site; ours comes from updated_at when it is old
  static String yearOf(String updated) {
    if (updated == null || updated.length() < 4) return "";
    try { int y = Integer.parseInt(updated.substring(0, 4)); return y > 1900 && y < 2000 ? String.valueOf(y) : ""; } catch (Throwable t) { return ""; }
  }

  // The API's category codes, in the language the rest of this tab speaks. An unknown code is not hidden: it is
  // title-cased, so a category the API adds later still appears instead of vanishing.
  static String catName(String code) {
    if (code.equals("reciters")) return "Reciters";
    if (code.equals("translations")) return "Translations";
    if (code.equals("ten_qiraahs")) return "Ten Qiraahs";
    if (code.equals("featured_recitations")) return "Featured recitations";
    if (code.equals("seerah")) return "Seerah";
    if (code.equals("duas_and_adhkar")) return "Duas and adhkar";
    if (code.equals("sunnah")) return "Sunnah";
    if (code.equals("tafsir")) return "Tafsir";
    if (code.equals("seasons_of_goodness")) return "Seasons of goodness";
    if (code.equals("ruqyah")) return "Ruqyah";
    if (code.equals("fatwas")) return "Fatwas";
    if (code.equals("saudi_quran_radio")) return "Saudi Quran Radio";
    if (code.equals("other")) return "Other";
    String t = code.replace('_', ' ').trim();
    return t.length() == 0 ? "Other" : Character.toUpperCase(t.charAt(0)) + t.substring(1);
  }
  static String stations(int n) { return n + (n == 1 ? " station" : " stations"); }
  static String reciters(int n) { return n + (n == 1 ? " reciter" : " reciters"); }

  boolean matches(QReciter r, String query) {
    return r.ar.toLowerCase(java.util.Locale.US).contains(query) || r.lat.toLowerCase(java.util.Locale.US).contains(query) || r.code.contains(query);
  }
  boolean passesFilters(QReciter r) {
    if (fRiw.length() == 0 && fSty.length() == 0) return true;
    for (QRec x : Quran.recsFor(r.code)) {
      if (fRiw.length() > 0 && !x.riwayah.equalsIgnoreCase(fRiw)) continue;
      if (fSty.length() > 0 && !x.style.equalsIgnoreCase(fSty)) continue;
      return true;
    }
    return false;
  }
  // The filters are lists, not cycling buttons: a cycling button had to put the chosen value on its face, and an
  // Arabic value with an English name on one line is what truncated in his photo. The button keeps the English name,
  // adds the value only when the whole label fits, and the list marks the current one and applies on the press.
  static final float LABEL_MAX_DP = 150f;
  void pickFilter(final boolean riwayah) {
    final List<String> vals = new ArrayList<>();
    if (riwayah) { for (QRec r : Quran.recs) if (r.riwayah.length() > 0 && !vals.contains(r.riwayah)) vals.add(r.riwayah); }
    else { for (QRec r : Quran.recs) if (r.style.length() > 0 && !vals.contains(r.style)) vals.add(r.style); }
    final String cur = riwayah ? fRiw : fSty;
    final List<String> items = new ArrayList<>();
    // The options in these two lists are Arabic names, so "All" is Arabic too: one list, one direction, no row
    // sitting on the opposite edge from the rest.
    items.add((cur.length() == 0 ? "\u25CF " : "") + "\u0627\u0644\u0643\u0644");
    for (String v : vals) items.add((v.equals(cur) ? "\u25CF " : "") + v);
    android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a).setTitle(riwayah ? "Riwayah" : "Style");
    b.setItems(items.toArray(new String[0]), new android.content.DialogInterface.OnClickListener() {
      public void onClick(android.content.DialogInterface d, int w) {
        if (w == 0) { if (riwayah) fRiw = ""; else fSty = ""; }
        else { String v = vals.get(w - 1); if (riwayah) fRiw = v; else fSty = v; }
        refreshFilterLabels();
        fillRight();
      } });
    U.dlg(b.show());
  }
  void refreshFilterLabels() {
    riwBtn.setText(filterLabel("Riwayah", fRiw));
    styBtn.setText(filterLabel("Style", fSty));
  }
  // The name, then the value only if the two together fit the width the button is allowed: the value is never
  // shortened, the name is what gives way.
  String filterLabel(String name, String value) {
    if (value.length() == 0) return name;
    android.text.TextPaint p = new android.text.TextPaint();
    p.setTextSize(U.dp(a, 14));
    float max = U.dp(a, (int) LABEL_MAX_DP);
    String full = name + ": " + value;
    if (p.measureText(full) <= max) return full;
    if (p.measureText(value) <= max) return value;
    return name;
  }
  static String next(List<String> all, String cur) {
    if (all.isEmpty()) return "";
    if (cur.length() == 0) return all.get(0);
    int i = all.indexOf(cur);
    return i < 0 || i == all.size() - 1 ? "" : all.get(i + 1);
  }
}
