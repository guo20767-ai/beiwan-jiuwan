package com.focusword.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

open class FocusAccessibilityService:AccessibilityService() {
 private val serviceScope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private val gate=EventGate()
 private val budget=ActionBudget()
 private val windows=ForegroundWindowSignals()
 private val ownership=WindowOwnership()
 private val memoWindows=mutableSetOf<Int>()
 private var focusCheck:Job?=null
 private var trackingCapable=false
 private var navigationUntil=0L
 private var pageRequestedPackage=""
 private var pageRequestedAt=Long.MIN_VALUE
 private val navigation=NavigationFence()
 private val transitions=ForegroundTransitions()
 private val catalog by lazy{AppCatalog(this)}
 private val protectedCache=mutableMapOf<String,Pair<Long,Boolean>>()
 private var pendingBlock:Job?=null
 private var lastHint=0L
 private var currentPackage=""
 private var currentEventTime=0L
 private var pendingMemoCheck=false
 private var receiverRegistered=false
 private var screenReceiverRegistered=false
 private var rulesJob:Job?=null
 private var progressJob:Job?=null
 private var checking=false
 private val shield:FocusShield by lazy{FocusShield(this,{repo.shieldStatus(it)},::leaveForHome,::leaveForStudy,::checkFromShield,{
  val result=repo.emergencyExit()
  if(!repo.state.value.session.active){hideShield("USER_EMERGENCY");clearForeground()}
  else shield.feedback(result)
 })}
 private val screenEvents=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){if(intent.action==Intent.ACTION_SCREEN_OFF){focusCheck?.cancel();navigation.begin(SystemClock.uptimeMillis());hideShield("SCREEN_OFF");clearForeground();watchContent(false)}}}
 private val packageChanges=object:BroadcastReceiver(){
  override fun onReceive(context:Context,intent:Intent){protectedCache.clear()}
 }
 override fun onServiceConnected(){
  super.onServiceConnected();repo.service(true);repo.schedule()
  val filter=IntentFilter().apply{addAction(Intent.ACTION_PACKAGE_ADDED);addAction(Intent.ACTION_PACKAGE_REMOVED);addAction(Intent.ACTION_PACKAGE_CHANGED);addDataScheme("package")}
  if(!receiverRegistered){ContextCompat.registerReceiver(this,packageChanges,filter,ContextCompat.RECEIVER_NOT_EXPORTED);receiverRegistered=true}
  if(!screenReceiverRegistered){ContextCompat.registerReceiver(this,screenEvents,IntentFilter(Intent.ACTION_SCREEN_OFF),ContextCompat.RECEIVER_NOT_EXPORTED);screenReceiverRegistered=true}
  rulesJob?.cancel()
  rulesJob=serviceScope.launch {
   repo.state.map{Triple(it.session.active&&it.consent&&it.windowTrackingConsent&&!it.session.recovery,it.session.id,it.session.restricted)}.distinctUntilChanged().collect { rule ->
    focusCheck?.cancel();ownership.clear();memoWindows.clear()
    val info=serviceInfo
    val capability=(info.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT)!=0
    repo.windowCapability(capability)
    trackingCapable=rule.first&&capability
    info.packageNames=if(rule.first)null else arrayOf(packageName)
    info.flags=if(trackingCapable)info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS else info.flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS.inv()
    serviceInfo=info
    watchContent(false)
    pendingBlock?.cancel();pendingBlock=null
    if(!rule.first){hideShield("RULE_DISABLED");clearForeground();repo.windowTracking(if(repo.state.value.session.active&&!repo.state.value.windowTrackingConsent)"CONSENT" else "IDLE")}
    else if(!trackingCapable){hideShield("RULE_DISABLED");clearForeground();repo.windowTracking("MISSING")}
    else{repo.windowTracking("READY");scheduleFocusCheck()}
   }
  }
  progressJob?.cancel()
  progressJob=serviceScope.launch{repo.state.map{FocusRules.remaining(it.session,it.progress)}.distinctUntilChanged().collect{shield.update(it)}}
  if(repo.state.value.session.active)repo.triggerProgressCheck("service")
 }
 override fun onAccessibilityEvent(event:AccessibilityEvent?){
  if(event==null)return
  val type=event.eventType
  if(type!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED&&type!=AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&type!=AccessibilityEvent.TYPE_WINDOWS_CHANGED)return
  if(!navigation.accepts(event.eventTime))return
  if(!repo.state.value.session.active){hideShield("RULE_DISABLED");return}
  if(!repo.state.value.windowTrackingConsent||!trackingCapable)return
  if(type==AccessibilityEvent.TYPE_WINDOWS_CHANGED){
   repo.traceWindow(type,event.windowId,"WINDOWS")
   if(android.os.Build.VERSION.SDK_INT>=28){
    val changed=event.windowChanges
    if(changed and AccessibilityEvent.WINDOWS_CHANGE_REMOVED!=0){ownership.removed(event.windowId);memoWindows.remove(event.windowId)}
    val relevant=AccessibilityEvent.WINDOWS_CHANGE_ACTIVE or AccessibilityEvent.WINDOWS_CHANGE_FOCUSED or AccessibilityEvent.WINDOWS_CHANGE_ADDED or AccessibilityEvent.WINDOWS_CHANGE_REMOVED or AccessibilityEvent.WINDOWS_CHANGE_LAYER
    if(changed and relevant!=0)scheduleFocusCheck()
   }else scheduleFocusCheck()
   return
  }
  val pkg=event.packageName?.toString()?:return
  repo.traceWindow(type,event.windowId,if(pkg==packageName)"SELF" else if(pkg in repo.state.value.session.restricted)"RESTRICTED" else "ALLOWED")
  if(pkg==packageName&&shield.ownsEvent(pkg,event.windowId,event.className))return
  // Only event metadata establishes identity. No event source, text or view tree is read.
  ownership.remember(event.windowId,pkg,pkg in repo.state.value.session.restricted)
  if(pkg.startsWith("com.maimemo."))memoWindows.add(event.windowId) else memoWindows.remove(event.windowId)
  scheduleFocusCheck()
 }
 private fun scheduleFocusCheck(){
  if(focusCheck?.isActive==true)return
  focusCheck=serviceScope.launch{
   try{
    delay(maxOf(40L,navigationUntil-SystemClock.uptimeMillis()))
    inspectFocusedWindow()
    delay(180);inspectFocusedWindow()
   }finally{if(focusCheck===currentCoroutineContext()[Job])focusCheck=null}
  }
 }
 private fun inspectFocusedWindow(){
  val state=repo.state.value
  if(!trackingCapable||!state.windowTrackingConsent||!state.consent||!state.session.active||state.session.recovery)return
  if(!getSystemService(android.os.PowerManager::class.java).isInteractive||getSystemService(KeyguardManager::class.java).isKeyguardLocked)return
  // Window IDs, types and actual input focus only. Never call getRoot(), getTitle() or getText().
  val snapshot=try{getWindows()}catch(_:RuntimeException){repo.windowTracking("DENIED");return}
  repo.windowSnapshot(snapshot.take(16).joinToString(";"){"id=${it.id} type=${it.type} focused=${it.isFocused} active=${it.isActive} own=${shield.ownsWindow(it.id)} identity=${when(ownership.resolve(it.id)){null->"UNKNOWN";""->"ALLOWED";else->"RESTRICTED"}}"})
  val focused=snapshot.firstOrNull{it.isFocused}?:run{repo.windowTracking("UNKNOWN");watchContent(true);return}
  if(FocusBlockActivity.ownsWindow(focused.id)){
   hideShield("PAGE_VISIBLE");clearForeground();watchContent(false);repo.windowTracking("PAGE");return
  }
  if(shield.ownsWindow(focused.id))return
  val pkg=if(focused.type==AccessibilityWindowInfo.TYPE_APPLICATION)ownership.resolve(focused.id) else ""
  if(pkg==null){
   hideShield("UNKNOWN_WINDOW");clearForeground();watchContent(true);repo.windowTracking("UNKNOWN");return
  }
  if(pkg.isEmpty()||!eligible(pkg)){
   val next=if(focused.id in memoWindows)"com.maimemo.android.momo" else "@allowed"
   val leftMemo=transitions.observe(next)
   hideShield("ALLOWED_WINDOW");clearForeground();transitions.observe(next);watchContent(false);repo.windowTracking("ALLOWED")
   if(leftMemo)repo.triggerProgressCheck("memo_leave")
   return
  }
  val now=SystemClock.uptimeMillis()
  windows.observeState(pkg,focused.id,now,now)
  currentPackage=pkg;currentEventTime=now;repo.eventReceived();repo.windowTracking("FOCUSED")
  if(transitions.observe(pkg))pendingMemoCheck=true
  if(gate.observe(pkg)){pendingBlock?.cancel();pendingBlock=null}
  budget.observe(pkg);watchContent(true);dispatch(pkg)
 }
 private fun watchContent(enabled:Boolean){
  val types=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or (if(trackingCapable)AccessibilityEvent.TYPE_WINDOWS_CHANGED else 0) or (if(enabled&&trackingCapable)AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else 0)
  val info=serviceInfo
  if(info.eventTypes!=types){info.eventTypes=types;serviceInfo=info}
 }
 private fun dispatch(pkg:String){
  // The touch barrier is independent of HOME's cooldown and must come first.
  if(!eligible(pkg)||!windows.fresh(pkg,SystemClock.uptimeMillis()))return
  val session=repo.state.value
  if(shield.show(pkg,FocusRules.remaining(session.session,session.progress))){
   pendingBlock?.cancel();pendingBlock=null
   val latency=(SystemClock.uptimeMillis()-currentEventTime).takeIf{currentEventTime>0&&it in 0..60000}?:-1L
   repo.barrierRequested(latency)
   requestBlockPage(pkg)
   repo.triggerProgressCheck(if(pendingMemoCheck)"memo_leave" else "intercept");pendingMemoCheck=false
   return
  }
  val now=SystemClock.elapsedRealtime()
  val wait=maxOf(gate.waitMillis(pkg,now)?:return,budget.waitMillis(pkg,now)?:return)
  if(wait==0L){pendingBlock?.cancel();pendingBlock=null;restrict(pkg)}
  else if(pendingBlock?.isActive!=true){
   pendingBlock=serviceScope.launch{
    delay(wait)
    if(gate.isForeground(pkg)&&windows.fresh(pkg,SystemClock.uptimeMillis())&&eligible(pkg))restrict(pkg)
    pendingBlock=null
   }
  }
 }
 private fun requestBlockPage(pkg:String){
  if(FocusBlockActivity.isShowing(pkg))return
  val now=SystemClock.elapsedRealtime()
  if(pkg==pageRequestedPackage&&pageRequestedAt!=Long.MIN_VALUE&&now-pageRequestedAt<800)return
  pageRequestedPackage=pkg;pageRequestedAt=now
  try{
   startActivity(Intent(this,FocusBlockActivity::class.java).putExtra(FocusBlockActivity.EXTRA_PACKAGE,pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION))
   repo.blockPage("REQUESTED")
  }catch(_:RuntimeException){repo.blockPage("FAILED")}
 }
 private fun eligible(pkg:String):Boolean{
  val s=repo.state.value
  if(!s.session.active||!s.consent||!s.windowTrackingConsent||!trackingCapable||s.session.recovery)return false
  if(repo.deviceDay()!=s.session.day){repo.markDateRecovery();return false}
  if(pkg !in s.session.restricted)return false
  val now=SystemClock.elapsedRealtime()
  val cached=protectedCache[pkg]
  val protected=if(cached!=null && now-cached.first<30000)cached.second else{
   val result=try{catalog.protectedReason(pkg)!=null}catch(_:Exception){true}
   protectedCache[pkg]=now to result;result
  }
  return FocusRules.shouldBlock(true,s.consent,s.session.recovery,true,protected,getSystemService(KeyguardManager::class.java).isKeyguardLocked||!getSystemService(android.os.PowerManager::class.java).isInteractive)
 }
 private fun restrict(pkg:String){
  if(!gate.isForeground(pkg)||!windows.fresh(pkg,SystemClock.uptimeMillis())||!eligible(pkg))return
  val now=SystemClock.elapsedRealtime()
  if(!budget.claim(pkg,now)){repo.retryExhausted();return}
  gate.recordAttempt(now)
  val latency=(SystemClock.uptimeMillis()-currentEventTime).takeIf{currentEventTime>0&&it in 0..60000}?:-1L
  val accepted=try{performGlobalAction(GLOBAL_ACTION_HOME)}catch(_:Exception){false}
  repo.action(accepted,latency)
  if(now-lastHint>3000&&!shield.visible){
   val s=repo.state.value
   Toast.makeText(this,if(accepted)"正在学习，还需完成 ${FocusRules.remaining(s.session,s.progress)} 个单词。已请求返回桌面。" else "系统未接受返回桌面请求，请在运行状态页检查权限。",Toast.LENGTH_LONG).show()
   lastHint=now
  }
  repo.request(source="intercept")
  repo.triggerProgressCheck(if(pendingMemoCheck)"memo_leave" else "intercept");pendingMemoCheck=false
 }
 private fun clearForeground(){pendingBlock?.cancel();pendingBlock=null;gate.clearForeground();budget.clear();windows.clear();transitions.clear();currentPackage="";pendingMemoCheck=false}
 private fun hideShield(reason:String){if(shield.visible)repo.shieldRelease(reason);shield.hide()}
 private fun leaveForHome(){
  focusCheck?.cancel();focusCheck=null;navigationUntil=SystemClock.uptimeMillis()+250
  navigation.begin(SystemClock.uptimeMillis())
  val pkg=shield.target;hideShield("USER_HOME")
  val accepted=try{performGlobalAction(GLOBAL_ACTION_HOME)}catch(_:RuntimeException){false}
  repo.action(accepted,-1)
  if(!accepted&&gate.isForeground(pkg)&&eligible(pkg)){
   val s=repo.state.value;shield.show(pkg,FocusRules.remaining(s.session,s.progress));shield.feedback("系统拒绝返回桌面，请使用系统 Home 键或安全应急退出。")
  }else clearForeground()
 }
 private fun leaveForStudy(){
  val launch=try{packageManager.getLaunchIntentForPackage("com.maimemo.android.momo")}catch(_:RuntimeException){null}
  if(launch==null){shield.feedback("没有取得墨墨启动入口，可先返回桌面手动打开墨墨。");return}
  focusCheck?.cancel();focusCheck=null;navigationUntil=SystemClock.uptimeMillis()+250
  navigation.begin(SystemClock.uptimeMillis())
  val pkg=shield.target;hideShield("USER_STUDY")
  try{startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));clearForeground()}
  catch(_:RuntimeException){if(eligible(pkg)){val s=repo.state.value;shield.show(pkg,FocusRules.remaining(s.session,s.progress));shield.feedback("系统拒绝启动墨墨，请先返回桌面手动打开。")}}
 }
 private fun checkFromShield(){
  if(checking)return
  checking=true;shield.feedback("正在向墨墨验证完成情况…",true)
  serviceScope.launch{try{
   val result=repo.checkCompletion()
   if(!repo.state.value.session.active)hideShield("RULE_DISABLED") else shield.feedback(result.title+"\n"+result.message)
  }catch(e:CancellationException){throw e}catch(_:Exception){shield.feedback("检查失败，尚未确认解锁。请检查网络或使用安全应急退出。")}
  finally{checking=false;shield.feedbackButtonReady()}}
 }
 override fun onInterrupt(){hideShield("SERVICE_OFF");clearForeground();watchContent(false);repo.serviceInterrupted()}
 override fun onUnbind(intent:Intent?):Boolean{hideShield("SERVICE_OFF");clearForeground();repo.service(false);return super.onUnbind(intent)}
 override fun onDestroy(){
  if(receiverRegistered)try{unregisterReceiver(packageChanges)}catch(_:IllegalArgumentException){}
  if(screenReceiverRegistered)try{unregisterReceiver(screenEvents)}catch(_:IllegalArgumentException){}
  hideShield("SERVICE_OFF");clearForeground()
  serviceScope.cancel();repo.service(false);super.onDestroy()
 }
}
