package com.focusword.app

import java.time.LocalDate
import kotlin.math.max

data class Session(val active:Boolean=false,val day:String="",val startTotal:Long=0,val startFinished:Long=0,val restricted:Set<String> = emptySet(),val startedAt:Long=0,val outcome:String="",val recovery:Boolean=false,val id:String="",val accountGeneration:Long=0,val requiredTotal:Long=startTotal,val verifiedAt:Long=0,val verificationSource:String="")
data class DailyProgress(val finished:Long,val total:Long,val millis:Long,val day:String,val checkedAt:Long)
enum class CompletionDecision { KEEP_ACTIVE, COMPLETE, DATE_CHANGED, INVALID }
object FocusRules {
 fun decide(session:Session,p:DailyProgress,currentDay:String=p.day):CompletionDecision {
  if(!session.active || session.startTotal<=0)return CompletionDecision.INVALID
  if(p.day!=session.day || p.day!=currentDay)return CompletionDecision.DATE_CHANGED
  if(session.recovery || !valid(p))return CompletionDecision.INVALID
  return if(p.finished>=target(session,p))CompletionDecision.COMPLETE else CompletionDecision.KEEP_ACTIVE
 }
 fun selection(active:Boolean,existing:Set<String>,requested:Set<String>):Set<String> = if(active)existing+requested else requested
 fun sameTask(a:Session,b:Session):Boolean = a.id==b.id && a.accountGeneration==b.accountGeneration && a.startedAt==b.startedAt && a.day==b.day && a.startTotal==b.startTotal && a.startFinished==b.startFinished
 fun valid(p:DailyProgress):Boolean = p.total>0 && p.finished>=0 && p.millis>=0 && p.finished<=1_000_000 && p.total<=1_000_000 && p.millis<=172_800_000
 fun target(session:Session,p:DailyProgress?=null):Long = max(max(session.startTotal,session.requiredTotal),p?.total?:0)
 fun remaining(session:Session,p:DailyProgress?):Long = if(p==null || p.day!=session.day || !valid(p))target(session) else (target(session,p)-p.finished).coerceAtLeast(0)
 fun shouldBlock(active:Boolean,consent:Boolean,recovery:Boolean,selected:Boolean,protected:Boolean,locked:Boolean):Boolean = active && consent && !recovery && selected && !protected && !locked
}
class EventGate(private val intervalMillis:Long=350) {
 private var foreground=""
 private var lastAttempt=Long.MIN_VALUE
 fun observe(pkg:String):Boolean {val changed=pkg!=foreground;foreground=pkg;return changed}
 fun isForeground(pkg:String):Boolean = pkg==foreground
 fun clearForeground(){foreground=""}
 fun waitMillis(pkg:String,now:Long):Long? {
  if(!isForeground(pkg))return null
  if(lastAttempt==Long.MIN_VALUE)return 0
  return (intervalMillis-(now-lastAttempt)).coerceIn(0,intervalMillis)
 }
 fun recordAttempt(now:Long){lastAttempt=now}
}
data class CheckFeedback(val title:String,val message:String,val unlocked:Boolean=false)
object CompletionFeedback {
 fun describe(before:Session,after:Session,p:DailyProgress?,reason:String,today:String):CheckFeedback {
  if(!FocusRules.sameTask(before,after))return CheckFeedback("任务已变化，未确认本次解锁","请重新检查当前专注任务。")
  if(!after.active){
   return if(after.outcome=="completed")CheckFeedback("解锁成功","墨墨 API 已确认学习目标完成，本次 ${after.restricted.size} 个受限应用已恢复访问。",true)
    else if(after.outcome=="emergency")CheckFeedback("已应急退出","本次限制已解除；这不是 API 学习完成解锁。")
    else CheckFeedback("当前没有专注任务","当前未运行专注限制。")
  }
  if(p==null)return CheckFeedback("未能验证，尚未解锁",reason)
  if(after.recovery || p.day!=today || p.day!=after.day)return CheckFeedback("日期或任务需恢复，尚未解锁",reason+" 请查看设置中的恢复方式。")
  return when(FocusRules.decide(after,p,today)){
   CompletionDecision.KEEP_ACTIVE->CheckFeedback("学习尚未完成，未解锁","已完成 ${p.finished} / ${FocusRules.target(after,p)}，还剩 ${FocusRules.remaining(after,p)} 个单词。\n$reason")
   CompletionDecision.COMPLETE->CheckFeedback("尚未解锁","API 进度符合目标，但专注状态仍未解除。\n$reason")
   else->CheckFeedback("数据无效，尚未解锁",reason+" 今日总量须大于零，不能以无效数据解锁。")
  }
 }
}
