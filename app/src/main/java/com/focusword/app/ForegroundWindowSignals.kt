package com.focusword.app

/** Package/window metadata only. Content events cannot establish a foreground app. */
class ForegroundWindowSignals(private val freshnessMillis:Long=1500) {
 private var pkg=""
 private var window=-1
 private var stateAt=-1L
 private var signalAt=-1L
 fun observeState(packageName:String,windowId:Int,eventAt:Long,now:Long):Boolean {
  if(eventAt<stateAt || now-eventAt !in 0..freshnessMillis)return false
  pkg=packageName;window=windowId;stateAt=eventAt;signalAt=eventAt
  return true
 }
 fun observeContent(packageName:String,windowId:Int,eventAt:Long,now:Long):Boolean {
  if(pkg!=packageName || window<0 || windowId!=window || eventAt<stateAt || eventAt<signalAt || now-eventAt !in 0..freshnessMillis)return false
  signalAt=eventAt
  return true
 }
 fun fresh(packageName:String,now:Long)=pkg==packageName && signalAt>=0 && now-signalAt in 0..freshnessMillis
 fun clear(){pkg="";window=-1;stateAt=-1;signalAt=-1}
}
