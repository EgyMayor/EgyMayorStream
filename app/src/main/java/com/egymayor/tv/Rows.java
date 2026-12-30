package com.egymayor.tv;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.AbsListView;
import android.widget.ArrayAdapter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// Layout reads one published snapshot, never a list being cleared/refilled by the screen.
abstract class Rows<T> extends ArrayAdapter<T> {
  private List<T> snapshot = Collections.emptyList();
  Rows(Context c) { super(c, 0); }
  void replace(List<T> rows) {
    replaceSnapshot(new ArrayList<>(rows));
  }
  // Only use with a snapshot whose index array and source references will never be mutated.
  void replaceSnapshot(List<T> rows) {
    if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Rows must be published on the UI thread");
    snapshot = rows;
    notifyDataSetChanged();
  }
  @Override public int getCount() { return snapshot.size(); }
  @Override public T getItem(int p) { return at(snapshot, p); }
  @Override public boolean isEnabled(int p) { return p >= 0 && p < getCount(); }
  @Override public boolean areAllItemsEnabled() { return false; }
  static <E> E at(List<E> list, int p) { return p >= 0 && p < list.size() ? list.get(p) : null; }
  static View empty(Context c) {
    View v = new View(c);
    v.setLayoutParams(new AbsListView.LayoutParams(-1, 1));
    v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    return v;
  }
}
