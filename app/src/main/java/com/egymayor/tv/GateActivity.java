package com.egymayor.tv;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

// The launcher screen and the hard update gate.
//
// The rule this class lives by: a failed gate must never stop the app from opening. Only a version.json that was
// fetched, parsed and carried a versionCode HIGHER than the installed one may block; a timeout, a network error, a
// bad file, a missing field or any exception at all opens the app. Everything here is wrapped, and the check has its
// own 8 second clock, so no path can leave the screen on "Checking for updates..." or close the app.
class GateActivity extends BaseActivity {
  static final long GATE_TIMEOUT_MS = 8000;
  final Handler ui = new Handler(Looper.getMainLooper());
  LinearLayout root;
  TextView status;
  boolean blocked, moved;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    try { build(); } catch (Throwable t) { proceed(); return; }
    try { check(); } catch (Throwable t) { proceed(); }
  }

  void build() {
    root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setGravity(Gravity.CENTER);
    root.setBackgroundColor(U.BG);
    root.setPadding(U.dp(this, 48), U.dp(this, 48), U.dp(this, 48), U.dp(this, 48));
    TextView t = new TextView(this);
    t.setText("EgyMayor Stream");
    t.setTextColor(U.TXT); t.setTextSize(28); t.setGravity(Gravity.CENTER);
    root.addView(t);
    status = new TextView(this);
    status.setText("Checking for updates...");
    status.setTextColor(U.DIM); status.setTextSize(16); status.setGravity(Gravity.CENTER);
    status.setPadding(0, U.dp(this, 16), 0, 0);
    root.addView(status);
    setContentView(root);
  }

  void check() {
    // The clock starts before the request: whatever happens, the app opens within eight seconds of launch.
    ui.postDelayed(new Runnable() { public void run() { if (!blocked) proceed(); } }, GATE_TIMEOUT_MS);
    new Thread(new Runnable() { public void run() {
      Updater.Gate g = null;
      try { g = Updater.gateCheck(GateActivity.this); } catch (Throwable ignored) { }
      final Updater.Gate res = g;
      ui.post(new Runnable() { public void run() {
        if (moved) return;
        // blocking needs a real answer: a parsed code, from a successful check, higher than the installed one
        if (res != null && res.blocked && res.required > Updater.curCode(GateActivity.this)) showBlocked(res);
        else proceed();
      } });
    } }, "gate").start();
  }

  void proceed() {
    if (moved) return;
    moved = true;
    try { startActivity(new Intent(this, LoginActivity.class)); } catch (Throwable ignored) { }
    finish();
  }

  // The blocking screen: what he has, what is required, one way forward and one way out. Back does nothing and there
  // is no path from here into the app.
  void showBlocked(final Updater.Gate g) {
    try {
      blocked = true;
      root.removeAllViews();
      TextView t = new TextView(this);
      t.setText("Update required");
      t.setTextColor(U.TXT); t.setTextSize(30); t.setGravity(Gravity.CENTER);
      root.addView(t);
      TextView m = new TextView(this);
      m.setText("You have version " + Updater.curName(this) + " (" + Updater.curCode(this) + ").\n"
          + "Version " + (g.name.length() > 0 ? g.name + " (" + g.required + ")" : String.valueOf(g.required)) + Updater.sizeText(g.size) + " is required.\n\n"
          + "This app has to be on the latest version to keep working, so it cannot be opened until the update is installed.");
      m.setTextColor(U.DIM); m.setTextSize(17); m.setGravity(Gravity.CENTER);
      m.setPadding(0, U.dp(this, 20), 0, U.dp(this, 28));
      root.addView(m);
      Button up = U.btn(this, "Update now");
      up.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        try { Updater.download(GateActivity.this, Updater.lastInfo); } catch (Throwable t) { status.setText("The update could not be started. Try again."); }
      } });
      root.addView(up, new LinearLayout.LayoutParams(U.dp(this, 280), -2));
      Button exit = U.btn(this, "Exit");
      exit.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finishAffinity(); } });
      LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(U.dp(this, 280), -2);
      el.topMargin = U.dp(this, 12);
      root.addView(exit, el);
      TextView note = new TextView(this);
      note.setText("If the install is cancelled, this screen stays.");
      note.setTextColor(U.DIM); note.setTextSize(13); note.setGravity(Gravity.CENTER);
      note.setPadding(0, U.dp(this, 20), 0, 0);
      root.addView(note);
      up.requestFocus();
    } catch (Throwable t) { proceed(); }
  }

  // Back must not get past the gate. The home key is the system's and no app can block it; coming back lands here.
  @Override public void onBackPressed() { if (blocked) return; super.onBackPressed(); }
  @Override public boolean onKeyDown(int code, KeyEvent e) {
    if (blocked && code == KeyEvent.KEYCODE_BACK) return true;
    return super.onKeyDown(code, e);
  }
}
