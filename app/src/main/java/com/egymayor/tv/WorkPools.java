package com.egymayor.tv;

import java.util.concurrent.*;

/** Process-owned lanes; a slow provider must never block a disk lookup or a filter. */
final class WorkPools {
  static final ThreadPoolExecutor DISK=lane("catalogue-cache",1,8);
  static final ThreadPoolExecutor LOAD=lane("catalogue-load",1,8);
  static final ThreadPoolExecutor FILTER=lane("catalogue-filter",1,8);
  static final ThreadPoolExecutor ACCOUNTS=lane("catalogue-account",2,8);
  static ThreadPoolExecutor lane(String name,int threads,int queue){
    ThreadPoolExecutor p=new ThreadPoolExecutor(threads,threads,20,TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(queue),r->{Thread t=new Thread(r,name);t.setDaemon(true);return t;},
      (r,pool)->{
        if(pool.isShutdown()){ReportLog.workDropped(name,"shutdown");return;}
        Runnable old=pool.getQueue().poll();
        if(old!=null){if(old instanceof Future<?>)((Future<?>)old).cancel(false);ReportLog.workDropped(name,"superseded");}
        if(!pool.getQueue().offer(r)){if(r instanceof Future<?>)((Future<?>)r).cancel(false);ReportLog.workDropped(name,"queue-full");}
      });
    p.allowCoreThreadTimeOut(true);return p;
  }
  static void post(ThreadPoolExecutor pool,String site,Runnable run){
    if(pool.isShutdown()){if(run instanceof Future<?>)((Future<?>)run).cancel(false);ReportLog.workDropped(site,"shutdown");return;}
    try{pool.execute(run);}catch(RejectedExecutionException rejected){ReportLog.workDropped(site,"rejected");}
  }
  private WorkPools(){}
}
