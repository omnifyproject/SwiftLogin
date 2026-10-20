package com.swiftlogin.platform.paper.scheduler;

public interface SchedulerAdapter {

  Task runSync(Runnable runnable);

  Task runSyncLater(Runnable runnable, long delayTicks);

  Task runSyncTimer(Runnable runnable, long delayTicks, long periodTicks);

  Task runAsync(Runnable runnable);

  boolean isMainThread();

  void cancelAll();
}
