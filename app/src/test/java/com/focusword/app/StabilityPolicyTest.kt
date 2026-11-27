package com.focusword.app

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class StabilityPolicyTest {
 private val session=Session(true,"2026-10-14",100,10,setOf("bili"),1000,id="one",accountGeneration=2)
 private fun p(f:Long,t:Long=100,day:String=session.day)=DailyProgress(f,t,10000,day,2000)
 @Test fun yesterdayCompleteCannotUnlockToday(){assertEquals(CompletionDecision.DATE_CHANGED,FocusRules.decide(session,p(100,100,"2026-10-13")))}
 @Test fun midnightRequestNeedsRecovery(){assertEquals(CompletionDecision.DATE_CHANGED,FocusRules.decide(session,p(100),"2026-10-15"))}
 @Test fun recoveryCannotNormalUnlock(){assertEquals(CompletionDecision.INVALID,FocusRules.decide(session.copy(recovery=true),p(100)))}
 @Test fun observedRaisedThenLoweredGoalKeepsHighest(){val raised=session.copy(requiredTotal=120);assertEquals(CompletionDecision.KEEP_ACTIVE,FocusRules.decide(raised,p(100)));assertEquals(CompletionDecision.COMPLETE,FocusRules.decide(raised,p(120)))}
 @Test fun invalidHugeCountCannotUnlock(){assertEquals(CompletionDecision.INVALID,FocusRules.decide(session,p(Long.MAX_VALUE)))}
 @Test fun invalidStudyTimeCannotUnlock(){assertEquals(CompletionDecision.INVALID,FocusRules.decide(session,p(100).copy(millis=Long.MAX_VALUE)))}
 @Test fun cacheCannotHaveFreshMonotonicReceipt(){assertFalse(VerificationPolicy.fresh(2000,2000,1000,-1))}
 @Test fun wallTimeBackwardCannotUseReceipt(){assertFalse(VerificationPolicy.fresh(1000,2000,2000,1000))}
 @Test fun wallTimeForwardCannotUseReceipt(){assertFalse(VerificationPolicy.fresh(100000,2000,2000,1000))}
 @Test fun oldMonotonicReceiptCannotStart(){assertFalse(VerificationPolicy.fresh(2000,2000,62001,1000))}
 @Test fun freshReceiptCanStart(){assertTrue(VerificationPolicy.fresh(3000,2000,2000,1000))}
 @Test fun newAccountRejectsOldRequest(){assertFalse(VerificationPolicy.accepts(session,session,2,3))}
 @Test fun sameAccountAndTaskAccept(){assertTrue(VerificationPolicy.accepts(session,session,2,2))}
 @Test fun newSessionIdRejectsOldResponse(){assertFalse(VerificationPolicy.accepts(session.copy(id="two"),session,2,2))}
 @Test fun emergencyExitRejectsInFlightCompletion(){assertFalse(VerificationPolicy.accepts(session.copy(active=false,outcome="emergency"),session,2,2))}
 @Test fun newSelectionRetainsApiIdentity(){assertTrue(VerificationPolicy.accepts(session.copy(restricted=setOf("bili","other")),session,2,2))}
 @Test fun recoveryRejectsReceipt(){assertFalse(VerificationPolicy.accepts(session.copy(recovery=true),session,2,2))}
 @Test fun exponentialBackoffIsBounded(){assertEquals(30000,VerificationPolicy.backoff(1,500));assertEquals(60000,VerificationPolicy.backoff(2,500));assertEquals(900000,VerificationPolicy.backoff(30,500))}
 @Test fun rateLimitHonorsLongServerDelay(){assertEquals(172800000,VerificationPolicy.backoff(1,429,172800000))}
 @Test fun missingRetryHasConservativeMinimum(){assertEquals(60000,VerificationPolicy.backoff(1,429,0))}
 @Test fun unauthorizedPausesInsteadOfAutoRetry(){assertEquals(0,VerificationPolicy.backoff(1,401))}
 @Test fun deadlineCannotOverflow(){assertEquals(Long.MAX_VALUE,VerificationPolicy.deadline(2000,Long.MAX_VALUE))}
 @Test fun memoDepartureOnlyTriggersOnce(){val t=ForegroundTransitions();assertFalse(t.observe("com.maimemo.android.memonote"));assertFalse(t.observe("com.maimemo.android.memonote"));assertTrue(t.observe("home"));assertFalse(t.observe("home"));assertFalse(t.observe("bili"))}
 @Test fun transitionBetweenMemoPackagesDoesNotDepart(){val t=ForegroundTransitions();t.observe("com.maimemo.android.memonote");assertFalse(t.observe("com.maimemo.other"))}
 @Test fun memoDirectToBlockedTriggers(){val t=ForegroundTransitions();t.observe("com.maimemo.android.memonote");assertTrue(t.observe("tv.danmaku.bili"))}
 @Test fun actionBudgetStopsUnconfirmedLoop(){val b=ActionBudget();b.observe("bili");repeat(3){assertTrue(b.claim("bili"))};assertFalse(b.claim("bili"));b.observe("bili");assertFalse(b.claim("bili"))}
 @Test fun actionBudgetAllowsRealReentries(){val b=ActionBudget();repeat(20){b.observe("bili");assertTrue(b.claim("bili"));b.observe("home")}}
 @Test fun actionBudgetDoesNotActOnDepartedApp(){val b=ActionBudget();b.observe("bili");b.observe("wechat");assertFalse(b.claim("bili"))}
 @Test fun logRejectsArbitraryContent(){val b=DiagnosticBuffer();b.add(DiagnosticEntry(1,"api","Authorization: secret"));assertTrue(b.snapshot().isEmpty())}
 @Test fun logKeepsBoundedCodesOnly(){val b=DiagnosticBuffer(2);repeat(3){b.add(DiagnosticEntry(it.toLong(),"api","REQUEST_FAILED",429))};assertEquals(2,b.snapshot().size);assertEquals(1,b.snapshot().first().at)}
 @Test fun manualCheckSkipsLocalCooldownButAutomaticSyncWaits(){
  assertEquals(0L,VerificationPolicy.automaticWait(11_000,10_000,manual=true))
  assertEquals(29_000L,VerificationPolicy.automaticWait(11_000,10_000,manual=false))
  assertEquals(0L,VerificationPolicy.automaticWait(40_000,10_000,manual=false))
 }
 @Test fun concurrentQueriesJoinRealFlight()=runBlocking {
  val release=CompletableDeferred<Unit>();val flight=SyncFlight<Int>();var calls=0
  val first=flight.start(this){calls++;release.await();42}
  val results=(1..20).map{flight.start(this){calls++;-1}}
  results.forEach{assertSame(first,it)};release.complete(Unit)
  assertEquals(42,first.await());assertEquals(1,calls)
 }
 @Test fun completedFlightAllowsNewRequest()=runBlocking {
  val flight=SyncFlight<Int>();assertEquals(1,flight.start(this){1}.await());assertEquals(2,flight.start(this){2}.await())
 }
 @Test fun cancellingOneWaiterDoesNotCancelSharedQuery()=runBlocking {
  val release=CompletableDeferred<Unit>();val flight=SyncFlight<Int>();val query=flight.start(this){release.await();9}
  val waiter=launch{query.await()};yield();waiter.cancelAndJoin();assertTrue(query.isActive);release.complete(Unit);assertEquals(9,query.await())
 }
}
