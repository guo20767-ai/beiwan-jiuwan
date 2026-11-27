package com.focusword.app;
public final class ProgressSnapshot {
 public final long finished,total,studyTime;
 public ProgressSnapshot(long f,long t,long s) {
  if(f<0 || t<0 || s<0) throw new IllegalArgumentException("negative progress");
  finished=f; total=t; studyTime=s;
 }
 public int percent() { return total==0?0:(int)Math.min(100, Math.round((double)finished/total*100)); }
 public boolean hasTask() { return total>0; }
}
