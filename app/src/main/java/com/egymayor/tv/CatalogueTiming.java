package com.egymayor.tv;

import java.util.concurrent.atomic.AtomicInteger;

/** Process-local, credential-free counters for a single catalogue open. */
final class CatalogueTiming {
  final String tab;
  final long start;
  final AtomicInteger requests=new AtomicInteger();
  private long firstMs=-1,completeMs=-1;
  private boolean firstDraw,completeDraw;
  CatalogueTiming(String tab,long start){this.tab=tab;this.start=start;}
  void request(){requests.incrementAndGet();}
  boolean drawn(long now,boolean rows,boolean ready){
    boolean changed=false;
    if(rows&&!firstDraw){firstMs=Math.max(0,now-start);firstDraw=true;changed=true;}
    // A section with rows is not "complete" until those rows have actually been drawn: recording it on a frame
    // that drew nothing is what left Live's first-row mark pending while its full mark arrived.
    if(ready&&rows&&!completeDraw){completeMs=Math.max(0,now-start);completeDraw=true;changed=true;}
    return changed;
  }
  boolean done(){return completeDraw;}
  String line(){return "catalogue_timing tab="+tab+" first_ms="+firstMs+" complete_ms="+completeMs+" requests="+requests.get();}
}
