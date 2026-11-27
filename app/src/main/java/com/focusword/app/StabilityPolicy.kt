package com.focusword.app

import kotlinx.coroutines.*

class SyncFlight<T> {
 private var running:Deferred<T>?=null
 @Synchronized fun active():Deferred<T>? = running?.takeIf{it.isActive}
 @Synchronized fun start(scope:CoroutineScope,block:suspend ()->T):Deferred<T> {
  active()?.let{return it}
  val deferred=scope.async(start=CoroutineStart.LAZY){block()}
  running=deferred;deferred.start();return deferred
 }
}

/** No cached UI value is sufficient evidence: callers must supply a fresh network receipt. */
object VerificationPolicy {
 const val MIN_INTERVAL=30_000L
 fun automaticWait(now:Long,lastAttempt:Long,manual:Boolean):Long =
  if(manual || lastAttempt==Long.MIN_VALUE) 0 else (MIN_INTERVAL-(now-lastAttempt)).coerceAtLeast(0)
 fun fresh(now:Long,checkedAt:Long,elapsedNow:Long,elapsedReceipt:Long):Boolean =
  now-checkedAt in 0..60_000 && elapsedReceipt>=0 && elapsedNow-elapsedReceipt in 0..60_000
 fun accepts(session:Session,requestSession:Session,requestAccount:Long,currentAccount:Long):Boolean =
  session.active && !session.recovery && FocusRules.sameTask(session,requestSession) &&
   requestAccount==currentAccount && session.accountGeneration==currentAccount
 fun backoff(failures:Int,status:Int,retryAfter:Long=0):Long = when {
  status==401 || status==403 -> 0
  status==429 -> maxOf(60_000,retryAfter)
  else -> (30_000L shl (failures-1).coerceIn(0,5)).coerceAtMost(900_000)
 }
 fun deadline(now:Long,wait:Long):Long = if(wait>Long.MAX_VALUE-now)Long.MAX_VALUE else now+wait
}

class ForegroundTransitions {
 private var last=""
 fun observe(pkg:String):Boolean {
  val leftMemo=isMemo(last) && pkg!=last && !isMemo(pkg)
  last=pkg
  return leftMemo
 }
 fun clear(){last=""}
 private fun isMemo(pkg:String)=pkg.startsWith("com.maimemo.")
}

/** Bound each burst without permanently exempting an app that keeps emitting fresh events. */
class ActionBudget(private val maximum:Int=3,private val cooldownMillis:Long=2500) {
 private var pkg=""
 private var attempts=0
 private var burstAt=-1L
 fun observe(packageName:String){if(pkg!=packageName){pkg=packageName;attempts=0;burstAt=-1}}
 fun waitMillis(packageName:String,now:Long):Long? {
  if(pkg!=packageName)return null
  return if(attempts<maximum||burstAt<0)0 else (cooldownMillis-(now-burstAt)).coerceIn(0,cooldownMillis)
 }
 fun claim(packageName:String,now:Long=0):Boolean {
  if(waitMillis(packageName,now)!=0L)return false
  if(burstAt<0 || now-burstAt>=cooldownMillis){burstAt=now;attempts=0}
  attempts++;return true
 }
 fun clear(){pkg="";attempts=0;burstAt=-1}
}

data class DiagnosticEntry(val at:Long,val module:String,val code:String,val httpStatus:Int=0,val latencyMs:Long=-1)
/** Structured codes only; no response bodies, package history, credentials or exception messages. */
class DiagnosticBuffer(private val capacity:Int=160) {
 private val entries=ArrayDeque<DiagnosticEntry>()
 @Synchronized fun add(entry:DiagnosticEntry){
  if(!entry.module.matches(Regex("[a-z_]{1,24}")) || !entry.code.matches(Regex("[A-Z_]{1,48}")))return
  if(entries.size>=capacity)entries.removeFirst()
  entries.addLast(entry)
 }
 @Synchronized fun snapshot():List<DiagnosticEntry> = entries.toList()
}
