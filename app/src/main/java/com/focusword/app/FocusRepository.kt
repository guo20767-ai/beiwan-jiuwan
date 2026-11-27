package com.focusword.app

import android.app.Application
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit

data class StudyBreakdown(val review:Int,val newStudy:Int,val day:String,val finished:Long,val total:Long) {
 fun matches(progress:DailyProgress) = day==progress.day && finished==progress.finished && total==progress.total
 fun estimatedUnselected():Long? = ((total-finished).coerceAtLeast(0)-review-newStudy).takeIf{it>=0}
}

data class AppState(
 val session:Session=Session(),val selected:Set<String> = emptySet(),val consent:Boolean=false,
 val progress:DailyProgress?=null,val status:String="尚未同步",val bound:Boolean=false,val busy:Boolean=false,
 val serviceConnected:Boolean=false,val actionStatus:String="尚无拦截请求",val retryAfter:Long=0,
 val authPaused:Boolean=false,val lastEventAt:Long=0,val lastActionAt:Long=0,val actionLatencyMs:Long=-1,
 val actionAccepted:Boolean?=null,val shieldStatus:String="尚无专注遮挡层记录",val requestAt:Long=0,val requestSuccess:Boolean?=null,val httpStatus:Int=0,
 val apiError:String="",val anomaly:String="",val failureCount:Int=0,
 val windowTrackingConsent:Boolean=false,val windowTrackingStatus:String="尚未启用窗口焦点检测",val windowCapabilityReady:Boolean=false,val blockPageStatus:String="尚未显示完整拦截页",
 val studyBreakdown:StudyBreakdown?=null,val breakdownUnavailable:Boolean=false
)
data class SyncResult(val progress:DailyProgress?=null,val message:String="",val limited:Boolean=false,val httpStatus:Int=0)

class FocusRepository(private val context:Context) {
 private val prefs=context.getSharedPreferences("focus_v2",Context.MODE_PRIVATE)
 private val credentials=CredentialStore(context)
 private val api=MaiMemoClient()
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private val catalog=AppCatalog(context)
 private val diagnostics=DiagnosticBuffer()
 private val windowTrace=java.util.ArrayDeque<String>()
 private var windowSnapshot=""
 private val flight=SyncFlight<SyncResult>()
 private var lastAttempt=Long.MIN_VALUE
 private var revision=prefs.getLong("account_generation",0)
 private var lastResult:SyncResult?=null
 private var receiptElapsed=-1L
 private var clockGeneration=0L
 private var queuedCheck:Job?=null
 private var breakdownJob:Job?=null
 private var nextBreakdownAt=0L
 private val zone=ZoneId.of("Asia/Shanghai")
 private val flow=MutableStateFlow(readState())
 val state=flow.asStateFlow()

 private fun readState():AppState {
  val day=prefs.getString("session_day","")!!
  val active=prefs.getBoolean("active",false)
  val boot=Settings.Global.getInt(context.contentResolver,Settings.Global.BOOT_COUNT,-1)
  val sameBoot=prefs.getInt("clock_boot",-2)==boot
  val drift=if(sameBoot && prefs.contains("clock_wall"))kotlin.math.abs((System.currentTimeMillis()-prefs.getLong("clock_wall",0))-(SystemClock.elapsedRealtime()-prefs.getLong("clock_elapsed",0))) else 0
  val zoneChanged=prefs.contains("clock_zone") && prefs.getString("clock_zone","")!=ZoneId.systemDefault().id
  var storageFailure=false
  val recovery=active && (prefs.getBoolean("recovery",false)||day!=deviceDay()||drift>300000||zoneChanged)
  if(recovery && !prefs.edit().putBoolean("recovery",true).commit())storageFailure=true
  val restart=active && prefs.getInt("boot",boot)!=boot
  var id=prefs.getString("session_id","")!!
  if(active && id.isEmpty()){id=UUID.randomUUID().toString();if(!prefs.edit().putString("session_id",id).putLong("session_account",revision).commit())storageFailure=true}
  val session=Session(active,day,prefs.getLong("start_total",0),prefs.getLong("start_finished",0),
   prefs.getStringSet("restricted",emptySet())!!.toSet(),prefs.getLong("started_at",0),
   prefs.getString("outcome","")!!,recovery||storageFailure,id,prefs.getLong("session_account",revision),
   prefs.getLong("required_total",prefs.getLong("start_total",0)),prefs.getLong("verified_at",0),prefs.getString("verification_source","")!!)
  val bound=try{credentials.load().isNotEmpty()}catch(_:Exception){false}
  val cached=if(prefs.contains("progress_day"))DailyProgress(prefs.getLong("finished",0),prefs.getLong("total",0),prefs.getLong("millis",0),prefs.getString("progress_day","")!!,prefs.getLong("checked_at",0)) else null
  return AppState(session,prefs.getStringSet("selected",emptySet())!!.toSet(),prefs.getBoolean("consent",false),
   progress=cached,status=when{storageFailure->"会话迁移或恢复保存失败，限制暂停；请应急退出后恢复。";recovery->"日期或时间变化，限制已暂停。请应急退出后重新开始当天任务。";restart->"重启后保留任务，请核查权限并重新验证 API。";active->"已恢复专注任务，缓存只供显示，等待新请求";else->"尚未同步"},
   bound=bound,retryAfter=prefs.getLong("retry_after",0),authPaused=prefs.getBoolean("auth_paused",false),
   requestAt=prefs.getLong("request_at",0),httpStatus=prefs.getInt("http_status",0),
   apiError=prefs.getString("api_error","")!!,anomaly=prefs.getString("anomaly","")!!,failureCount=prefs.getInt("failures",0),windowTrackingConsent=prefs.getBoolean("window_tracking_consent",false))
 }
 private fun publish(s:AppState){flow.value=s}
 private fun persist(s:Session):Boolean {
  val edit=prefs.edit().putBoolean("active",s.active).putString("session_day",s.day)
  .putLong("start_total",s.startTotal).putLong("start_finished",s.startFinished).putStringSet("restricted",s.restricted)
  .putLong("started_at",s.startedAt).putString("outcome",s.outcome).putBoolean("recovery",s.recovery)
  .putString("session_id",s.id).putLong("session_account",s.accountGeneration).putLong("required_total",s.requiredTotal)
  .putLong("verified_at",s.verifiedAt).putString("verification_source",s.verificationSource)
  .putInt("boot",Settings.Global.getInt(context.contentResolver,Settings.Global.BOOT_COUNT,-1))
  if(s.active && s.id!=prefs.getString("session_id",""))edit.putLong("clock_wall",System.currentTimeMillis()).putLong("clock_elapsed",SystemClock.elapsedRealtime()).putString("clock_zone",ZoneId.systemDefault().id).putInt("clock_boot",Settings.Global.getInt(context.contentResolver,Settings.Global.BOOT_COUNT,-1))
  return edit.commit()
 }
 private fun log(module:String,code:String,http:Int=0,latency:Long=-1){diagnostics.add(DiagnosticEntry(System.currentTimeMillis(),module,code,http,latency))}
 @Synchronized fun setSelection(packages:Set<String>):String {
  val current=flow.value
  val safe=catalog.safeSelection(packages)
  val selected=FocusRules.selection(current.session.active,current.session.restricted,safe)
  val session=if(current.session.active)current.session.copy(restricted=selected) else current.session
  val edit=prefs.edit().putStringSet("selected",selected)
  if(session.active)edit.putStringSet("restricted",session.restricted)
  if(!edit.commit())return "应用选择保存失败，名单未改变。"
  publish(current.copy(selected=selected,session=session));log("session","SELECTION_SAVED")
  return if(session.active)"已添加到本次名单，系统暂停结果见首页；已有应用不能中途移除。" else "应用选择已保存。"
 }
 @Synchronized fun consent(accepted:Boolean){prefs.edit().putBoolean("consent",accepted).putBoolean("window_tracking_consent",accepted).apply();publish(flow.value.copy(consent=accepted,windowTrackingConsent=accepted))}
 @Synchronized fun windowCapability(ready:Boolean){if(flow.value.windowCapabilityReady!=ready)publish(flow.value.copy(windowCapabilityReady=ready))}
 @Synchronized fun blockPage(code:String){
  val text=when(code){"REQUESTED"->"已请求打开完整拦截页，等待系统显示";"VISIBLE"->"完整拦截页已进入前台";"HIDDEN"->"完整拦截页已离开前台";"FAILED"->"系统未能打开完整拦截页，保留遮挡层退路";else->return}
  if(flow.value.blockPageStatus==text)return
  publish(flow.value.copy(blockPageStatus=text));log("block_page",code)
 }
 @Synchronized fun traceWindow(type:Int,id:Int,role:String){
  windowTrace.addLast("type=$type id=$id role=$role")
  while(windowTrace.size>24)windowTrace.removeFirst()
 }
 @Synchronized fun windowSnapshot(value:String){windowSnapshot=value.take(2000)}
 @Synchronized fun windowTracking(code:String){
  val text=when(code){
   "READY"->"已取得系统窗口焦点检测能力"
   "FOCUSED"->"已确认受限窗口正在前台"
   "ALLOWED"->"当前为允许的应用或系统窗口"
   "PAGE"->"完整专注提示页正在显示"
   "UNKNOWN"->"当前窗口身份尚未确认，不能保证拦截；等待包名事件"
   "MISSING"->"窗口能力尚未生效，请手动关闭再开启无障碍服务"
   "DENIED"->"系统拒绝获取窗口焦点，不能保证后台切回拦截"
   "CONSENT"->"需先同意更新后的窗口焦点检测说明"
   "IDLE"->"专注未启用，窗口检测已停止"
   else->return
  }
  if(flow.value.windowTrackingStatus==text)return
  publish(flow.value.copy(windowTrackingStatus=text));log("window",code)
 }
 @Synchronized fun bind(raw:String):String {
  if(flow.value.session.active)return "专注期间不能更换 Token，请先完成任务或明确应急退出。"
  val token=raw.trim().removePrefix("Bearer ").trim()
  if(token.isEmpty()||token.any{it.code !in 33..126})return "请输入有效 Token。"
  return try{
   credentials.save(token);revision++;invalidateReceipt()
   val saved=prefs.edit().putLong("account_generation",revision).putLong("retry_after",0).putBoolean("auth_paused",false).putInt("failures",0).remove("progress_day").commit()
   val message=if(saved)"绑定已保存" else "Token 已加密保存，但账号配置保存失败，请检查存储后重新绑定。"
   publish(flow.value.copy(bound=true,progress=null,studyBreakdown=null,breakdownUnavailable=false,retryAfter=0,authPaused=false,failureCount=0,apiError="",status=message))
   log("api","ACCOUNT_CHANGED");message
  }catch(_:Exception){"凭证加密保存失败"}
 }
 @Synchronized fun unbind(){
  if(flow.value.session.active)return
  credentials.clear();revision++;invalidateReceipt()
  val saved=prefs.edit().putLong("account_generation",revision).remove("progress_day").putLong("retry_after",0).putBoolean("auth_paused",false).putInt("failures",0).commit()
  publish(flow.value.copy(bound=false,progress=null,studyBreakdown=null,breakdownUnavailable=false,retryAfter=0,authPaused=false,failureCount=0,status=if(saved)"已解除本机绑定" else "本机凭证已解除，但缓存配置保存失败。"));log("api","ACCOUNT_REMOVED")
 }
 private fun invalidateReceipt(resetAttempt:Boolean=true){
  lastResult=null;receiptElapsed=-1
  breakdownJob?.cancel();breakdownJob=null
  if(resetAttempt){lastAttempt=Long.MIN_VALUE;nextBreakdownAt=0}
 }
 @Synchronized fun accessibilityEnabled():Boolean = context.getSystemService(AccessibilityManager::class.java)
  .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any{it.resolveInfo.serviceInfo.packageName==context.packageName && it.resolveInfo.serviceInfo.name==FocusGuardService::class.java.name}
 @Synchronized fun checkHealth():String {
  if(flow.value.session.active && flow.value.session.day!=deviceDay())markDateRecovery()
  if(!accessibilityEnabled())service(false)
  log("system","HEALTH_CHECKED")
  return if(!accessibilityEnabled())"无障碍未授权：当前不能拦截。" else if(!flow.value.serviceConnected)"系统开关已开，但服务未连接；请重新手动启用。" else "服务已连接；请结合最近事件和拦截结果确认实际运行。"
 }
 @Synchronized fun service(connected:Boolean){
  if(flow.value.serviceConnected==connected)return
  val anomaly=if(!connected&&flow.value.session.active)"无障碍服务已断开，任务保留但当前无法拦截。" else flow.value.anomaly
  prefs.edit().putString("anomaly",anomaly).apply()
  publish(flow.value.copy(serviceConnected=connected,windowCapabilityReady=connected&&flow.value.windowCapabilityReady,anomaly=anomaly));log("service",if(connected)"CONNECTED" else "DISCONNECTED")
 }
 @Synchronized fun eventReceived(){
  val now=System.currentTimeMillis()
  if(now-flow.value.lastEventAt>=1000 || !flow.value.serviceConnected){publish(flow.value.copy(lastEventAt=now,serviceConnected=true));log("service","WINDOW_EVENT")}
 }
 @Synchronized fun serviceInterrupted(){
  val text="系统中断了服务反馈，连接状态需结合后续事件确认。"
  publish(flow.value.copy(anomaly=text));prefs.edit().putString("anomaly",text).apply();log("service","INTERRUPTED")
 }
 @Synchronized fun action(accepted:Boolean,latency:Long){
  val text=if(accepted)"系统已接受返回桌面请求；未独立确认最终前台" else "系统拒绝返回桌面请求，未确认拦截成功"
  val anomaly=if(accepted)flow.value.anomaly else text
  prefs.edit().putString("anomaly",anomaly).apply()
  publish(flow.value.copy(actionStatus=text,lastActionAt=System.currentTimeMillis(),actionLatencyMs=latency,actionAccepted=accepted,anomaly=anomaly))
  log("intercept",if(accepted)"HOME_ACCEPTED" else "HOME_REJECTED",latency=latency)
 }
 @Synchronized fun barrierRequested(latency:Long){
  val text="已请求显示专注提示页；返回桌面由你选择，显示状态见遮挡层记录"
  if(flow.value.actionStatus==text)return
  publish(flow.value.copy(actionStatus=text,lastActionAt=System.currentTimeMillis(),actionLatencyMs=latency,actionAccepted=null))
  log("intercept","SHIELD_PRIMARY",latency=latency)
 }
 @Synchronized fun retryExhausted(){
  val text="连续返回桌面请求已限频，等待冷却及新的窗口信号；未确认拦截成功。"
  if(flow.value.actionStatus==text)return
  publish(flow.value.copy(actionStatus=text,anomaly=text));prefs.edit().putString("anomaly",text).apply();log("intercept","RETRY_EXHAUSTED")
 }
 @Synchronized fun shieldStatus(code:String){
  val text=when(code){
   "REQUESTED"->"遮挡层已提交，等待挂载"
   "ATTACHED"->"专注遮挡层已挂载；返回桌面结果另行记录"
   "REMOVED","DETACHED"->"专注遮挡层已撤下"
   "FAILED"->"系统拒绝创建专注遮挡层；仍尝试返回桌面，未确认拦截成功"
   "REMOVE_FAILED"->"遮挡层移除失败，已尝试隐藏并释放触摸；请用系统设置关闭服务"
   "DIALOG_FAILED"->"无法显示应急确认框，可从本应用设置页应急退出"
   else->return
  }
  if(flow.value.shieldStatus==text)return
  val failed=code in setOf("FAILED","REMOVE_FAILED","DIALOG_FAILED")
  publish(flow.value.copy(shieldStatus=text,anomaly=if(failed)text else flow.value.anomaly))
  log("shield",code)
 }
 @Synchronized fun shieldRelease(reason:String){
  if(reason in setOf("USER_EMERGENCY","SCREEN_OFF","RULE_DISABLED","ALLOWED_WINDOW","UNKNOWN_WINDOW","PAGE_VISIBLE","USER_HOME","USER_STUDY","SERVICE_OFF"))log("shield",reason)
 }
 @Synchronized fun markDateRecovery(){markRecovery("学习日期变化，限制暂停。未正常解锁，请应急退出后重新开始。")}
 @Synchronized fun timeChanged(){
  clockGeneration++;invalidateReceipt(resetAttempt=false)
  if(flow.value.session.active)markRecovery("系统时间或时区变化，限制暂停；请核对自动时间后应急退出并重新验证当天任务。")
  else publish(flow.value.copy(status="系统时间变化，旧缓存仅供显示；请重新同步。"))
  log("system","CLOCK_CHANGED")
 }
 private fun markRecovery(message:String){
  val s=flow.value.session
  if(s.active&&!s.recovery){val next=s.copy(recovery=true);if(persist(next)){queuedCheck?.cancel();queuedCheck=null;publish(flow.value.copy(session=next,status=message,anomaly=message));log("session","RECOVERY_REQUIRED");schedule()}}
 }
 fun deviceDay():String=LocalDate.now(zone).toString()
 @Synchronized fun start(p:DailyProgress):String {
  val current=flow.value
  if(current.session.active)return "已有专注任务"
  if(!context.packageControl.authorized())return "专注未开始：请启动 Shizuku 并授权背完就玩。"
  if(lastResult?.progress!=p || !VerificationPolicy.fresh(System.currentTimeMillis(),p.checkedAt,SystemClock.elapsedRealtime(),receiptElapsed) || p.day!=deviceDay())return "当日验证已过期或不属于本次授权，请重新同步。"
  if(!FocusRules.valid(p))return "今日任务总量须大于零且数据有效，请在墨墨初始化并自动同步。"
  if(p.finished>=p.total)return "今日学习任务已完成，无需开始限制。"
  val safe=catalog.safeSelection(current.selected)
  if(safe.isEmpty())return "请至少选择一个可限制的普通应用。"
  val s=Session(true,p.day,p.total,p.finished,safe,System.currentTimeMillis(),"",false,UUID.randomUUID().toString(),revision,p.total)
  if(!persist(s))return "专注状态保存失败，未开启限制。"
  queuedCheck?.cancel();queuedCheck=null
  publish(current.copy(session=s,status="专注已开始：仅限制选中的应用"));log("session","STARTED");schedule();return "专注已开始"
 }
 @Synchronized fun emergencyExit():String {
  val next=flow.value.session.copy(active=false,outcome="emergency",recovery=false)
  if(!persist(next)){publish(flow.value.copy(status="应急状态保存失败，请在系统设置关闭无障碍服务。"));return flow.value.status}
  queuedCheck?.cancel();queuedCheck=null
  publish(flow.value.copy(session=next,status="已明确应急退出；这不是 API 完成解锁"));log("session","EMERGENCY_EXIT")
  WorkManager.getInstance(context).cancelUniqueWork("focus-progress");return flow.value.status
 }
 @Synchronized fun request(manual:Boolean=false,source:String="ui"):Deferred<SyncResult> {
  flight.active()?.let{return it}
  if(flow.value.session.active && flow.value.session.day!=deviceDay())markDateRecovery()
  if(flow.value.authPaused&&!manual)return CompletableDeferred(SyncResult(message="Token 授权失败，自动检查暂停；请手动重试或应急退出后重新绑定。",httpStatus=401))
  val now=System.currentTimeMillis()
  if(now<flow.value.retryAfter){
   val status=flow.value.httpStatus
   val remaining=(flow.value.retryAfter-now-1)/1000+1
   val reason=if(status==429)"墨墨接口正在限流" else "上次同步失败，正在等待重试"
   return CompletableDeferred(SyncResult(message="$reason，约 $remaining 秒后可再次检查。",limited=true,httpStatus=status))
  }
  val elapsed=SystemClock.elapsedRealtime()
  val wait=VerificationPolicy.automaticWait(elapsed,lastAttempt,manual=false)
  if(wait>0 && source=="start" && !flow.value.session.active){
    lastResult?.progress?.let { if(VerificationPolicy.fresh(now,it.checkedAt,elapsed,receiptElapsed))return CompletableDeferred(lastResult!!) }
  }
  if(VerificationPolicy.automaticWait(elapsed,lastAttempt,manual)>0)
   return CompletableDeferred(SyncResult(message="后台同步将在约 ${(wait+999)/1000} 秒后可再次请求。",limited=true))
  if(!flow.value.bound)return CompletableDeferred(SyncResult(message="请先绑定 Token。"))
  lastAttempt=elapsed
  val requestAccount=revision
  val requestClock=clockGeneration
  val sessionAtRequest=flow.value.session
  val started=SystemClock.elapsedRealtime()
  publish(flow.value.copy(busy=true,status="正在验证墨墨今日数据…",requestAt=now));log("api","REQUEST_STARTED")
  val deferred=flight.start(scope) {
   var result:SyncResult
   var serverRetry=0L
   try {
    val token=credentials.load()
    if(token.isEmpty())throw IllegalStateException("credential")
    val verified=api.fetchVerified(token)
    val p=DailyProgress(verified.progress.finished,verified.progress.total,verified.progress.studyTime,verified.serverDay,System.currentTimeMillis())
    if(p.finished>1_000_000 || p.total>1_000_000 || p.millis>172_800_000)throw IllegalStateException("invalid progress")
    result=SyncResult(p,"已同步墨墨今日数据",httpStatus=200)
   }catch(e:MaiMemoClient.ApiFailure){result=SyncResult(message=e.message?:"API 请求失败",limited=e.status==429,httpStatus=e.status);serverRetry=e.retryAfterMillis}
    catch(_:java.io.IOException){result=SyncResult(message="网络不可用或超时，任务未解锁；恢复网络后重新检查。")}
    catch(_:Exception){result=SyncResult(message="凭证、服务器日期或响应无效，未更新和未解锁。")}
   synchronized(this@FocusRepository){
    val current=flow.value
    if(requestAccount!=revision || requestClock!=clockGeneration){publish(current.copy(busy=false));result=SyncResult(message="授权身份或系统时间已变化，旧请求结果已丢弃。");return@synchronized}
    val success=result.progress!=null
    val failures=if(success)0 else (current.failureCount+1).coerceAtMost(30)
    val authFailure=result.httpStatus==401||result.httpStatus==403
    val authPaused=authFailure || (current.authPaused&&!success)
    val cooldown=if(success||authFailure)0 else VerificationPolicy.deadline(System.currentTimeMillis(),VerificationPolicy.backoff(failures,result.httpStatus,serverRetry))
    lastResult=result;receiptElapsed=if(success)SystemClock.elapsedRealtime() else -1
    var session=current.session
    var message=result.message
    result.progress?.let{p->
     prefs.edit().putLong("finished",p.finished).putLong("total",p.total).putLong("millis",p.millis).putString("progress_day",p.day).putLong("checked_at",p.checkedAt).apply()
     if(VerificationPolicy.accepts(session,sessionAtRequest,requestAccount,revision)){
      val updated=if(FocusRules.valid(p)&&p.day==session.day)session.copy(requiredTotal=FocusRules.target(session,p)) else session
      when(FocusRules.decide(updated,p,deviceDay())){
       CompletionDecision.COMPLETE->{
        val done=updated.copy(active=false,outcome="completed",recovery=false,verifiedAt=p.checkedAt,verificationSource="maimemo_https_200")
        if(persist(done)){session=done;message="API 已确认完成目标，正在恢复所选应用。";log("session","API_UNLOCKED");WorkManager.getInstance(context).cancelUniqueWork("focus-progress")}
        else message="完成状态保存失败，未确认解锁。请重试或应急退出。"
       }
       CompletionDecision.DATE_CHANGED->{val recovery=session.copy(recovery=true);if(persist(recovery))session=recovery;message="API 日期变化，限制暂停；请应急退出后开始新任务。"}
       CompletionDecision.KEEP_ACTIVE->{
        if(updated.requiredTotal!=session.requiredTotal && !persist(updated)){session=updated.copy(recovery=true);message="更高目标保存失败，限制暂停且未正常解锁；请应急退出并安全恢复。"}
        else{session=updated;message="学习尚未完成，还剩 ${FocusRules.remaining(session,p)} 个；若刚在墨墨完成，请等待自动同步后重试。"}
       }
       CompletionDecision.INVALID->message="API 总量或数据无效，保持未解锁；请先在墨墨初始化今日任务。"
      }
     }
    }
    prefs.edit().putLong("retry_after",cooldown).putBoolean("auth_paused",authPaused).putInt("failures",failures)
     .putLong("request_at",now).putInt("http_status",result.httpStatus).putString("api_error",if(success)"" else result.message).apply()
    val progress=result.progress?:current.progress
    publish(current.copy(session=session,progress=progress,busy=false,status=message,retryAfter=cooldown,authPaused=authPaused,failureCount=failures,requestSuccess=success,httpStatus=result.httpStatus,apiError=if(success)"" else result.message,
     studyBreakdown=current.studyBreakdown?.takeIf{progress!=null&&it.matches(progress)}))
    result.progress?.let{p-> if(p.day==deviceDay()&&source in setOf("ui","start"))requestBreakdown(p)}
    log("api",if(success)"RESPONSE_VALID" else "REQUEST_FAILED",result.httpStatus,SystemClock.elapsedRealtime()-started)
    if(authPaused)WorkManager.getInstance(context).cancelUniqueWork("focus-progress") else if(current.authPaused)schedule()
    if(source=="memo_leave")log("api","MEMO_LEAVE_CHECK")
   }
   result
  }
  return deferred
 }
 /** Optional, rate-limited list counts. This response never participates in unlocking. */
 private fun requestBreakdown(progress:DailyProgress) {
  val now=SystemClock.elapsedRealtime()
  if(breakdownJob?.isActive==true||now<nextBreakdownAt)return
  nextBreakdownAt=now+60_000
  val account=revision
  val clock=clockGeneration
  breakdownJob=scope.launch {
   val reply=runCatching{api.fetchRemainingCounts(credentials.load(),progress.day)}
   synchronized(this@FocusRepository){
    if(account!=revision||clock!=clockGeneration||progress.day!=deviceDay())return@synchronized
    val failure=reply.exceptionOrNull()
    if(failure is MaiMemoClient.ApiFailure&&failure.status==429)
     nextBreakdownAt=VerificationPolicy.deadline(SystemClock.elapsedRealtime(),maxOf(60_000,failure.retryAfterMillis))
    val current=flow.value
    val counts=reply.getOrNull()?.let{StudyBreakdown(it[0],it[1],progress.day,progress.finished,progress.total)}
    val displayed=current.progress
    if(displayed!=null&&displayed.day==progress.day&&displayed.finished==progress.finished&&displayed.total==progress.total)
     publish(current.copy(studyBreakdown=counts,breakdownUnavailable=failure!=null))
   }
  }
 }
 suspend fun checkCompletion():CheckFeedback {
  val before=state.value.session
  val response=request(manual=true).await()
  return synchronized(this){
   val result=CompletionFeedback.describe(before,flow.value.session,response.progress,if(response.progress==null)response.message else flow.value.status+"\n"+response.message,deviceDay())
   if(result.unlocked && context.packageControl.needsRestore())
    CheckFeedback("学习目标已达成","正在恢复本次暂停的应用，请查看首页的系统恢复结果。",true)
   else result
  }
 }
 @Synchronized fun triggerProgressCheck(source:String){
  val task=flow.value.session
  if(!task.active||task.recovery||flow.value.authPaused||queuedCheck?.isActive==true)return
  queuedCheck=scope.launch {
   val result=request(source=source).await()
   if(result.limited){
    val wait=synchronized(this@FocusRepository){maxOf(flow.value.retryAfter-System.currentTimeMillis(),VerificationPolicy.automaticWait(SystemClock.elapsedRealtime(),lastAttempt,manual=false),1000)}
    delay(wait)
    val current=flow.value
    if(current.session.active&&!current.session.recovery&&!current.authPaused&&FocusRules.sameTask(task,current.session))request(source=source).await()
   }else if(source=="memo_leave" && result.progress!=null && flow.value.session.active){
    // One delayed retry accommodates MaiMemo auto-sync, without creating a background poller.
    delay(60000)
    val current=flow.value
    if(current.session.active&&!current.session.recovery&&FocusRules.sameTask(task,current.session))request(source="memo_followup").await()
   }
  }
 }
 fun schedule(){
  if(!state.value.session.active||state.value.session.recovery||state.value.authPaused){WorkManager.getInstance(context).cancelUniqueWork("focus-progress");return}
  val work=PeriodicWorkRequestBuilder<ProgressWorker>(15,TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
  WorkManager.getInstance(context).enqueueUniquePeriodicWork("focus-progress",ExistingPeriodicWorkPolicy.KEEP,work)
 }
 @Synchronized fun diagnosticText():String = buildString {
  val s=flow.value
  appendLine("背完就玩 0.2.25 / V2.1 · 脱敏诊断")
  appendLine("Android API=${android.os.Build.VERSION.SDK_INT}")
  appendLine("active=${s.session.active} recovery=${s.session.recovery} restrictedCount=${s.session.restricted.size} goal=${FocusRules.target(s.session)}")
  appendLine("authorized=${accessibilityEnabled()} connected=${s.serviceConnected} lastEventAt=${s.lastEventAt}")
  appendLine("bound=${s.bound} lastRequestAt=${s.requestAt} http=${s.httpStatus} retryAfter=${s.retryAfter}")
  appendLine("HOME acceptance=${s.actionAccepted} eventToActionMs=${s.actionLatencyMs}; not final-screen proof")
  appendLine("shield=${s.shieldStatus}")
  appendLine("blockPage=${s.blockPageStatus}")
  appendLine("windowTrackingConsent=${s.windowTrackingConsent} capabilityReady=${s.windowCapabilityReady} windowTracking=${s.windowTrackingStatus}")
  appendLine("windowSnapshot=$windowSnapshot")
  windowTrace.forEach{appendLine("windowEvent $it")}
  diagnostics.snapshot().forEach{appendLine("${it.at} ${it.module} ${it.code} http=${it.httpStatus} latencyMs=${it.latencyMs}")}
 }
}
class FocusWordApplication:Application(){
 lateinit var packageControl:SystemSuspension
 lateinit var repository:FocusRepository
 override fun onCreate(){
  super.onCreate()
  repository=FocusRepository(this)
  packageControl=SystemSuspension(this,repository.state.map { it.session },
      { repository.state.value.session }, repository::deviceDay)
  CoroutineScope(SupervisorJob()+Dispatchers.IO).launch {
   repository.state.map { it.session }.distinctUntilChanged().collect {
    if(packageControl.needsRestore()){
     val work=OneTimeWorkRequestBuilder<PackageRestoreWorker>()
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
     WorkManager.getInstance(this@FocusWordApplication)
      .enqueueUniqueWork("restore-system-pauses",ExistingWorkPolicy.KEEP,work)
    }
   }
  }
  repository.schedule()
  val filter=IntentFilter().apply{addAction(Intent.ACTION_TIME_CHANGED);addAction(Intent.ACTION_TIMEZONE_CHANGED);addAction(Intent.ACTION_DATE_CHANGED)}
  ContextCompat.registerReceiver(this,object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){if(intent.action==Intent.ACTION_DATE_CHANGED)repository.checkHealth() else repository.timeChanged()}},filter,ContextCompat.RECEIVER_NOT_EXPORTED)
 }
}
val Context.repo:FocusRepository get()=(applicationContext as FocusWordApplication).repository
class PackageRestoreWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){
 override suspend fun doWork():Result {
  val control=applicationContext.packageControl
  if(!control.needsRestore())return Result.success()
  control.retry()
  repeat(20){
   delay(500)
   if(!control.needsRestore())return Result.success()
  }
  return Result.retry()
 }
}
class ProgressWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){
 override suspend fun doWork():Result{
  val repository=applicationContext.repo
  val s=repository.state.value
  if(!s.session.active||s.session.recovery||s.authPaused)return Result.success()
  val r=repository.request(source="worker").await()
  return if(r.progress!=null||r.limited||repository.state.value.authPaused)Result.success() else Result.retry()
 }
}
