package com.focusword.app

import org.junit.Assert.*
import org.junit.Test

class SplashInterceptionTest {
 @Test fun sameWindowAdFinishRemainsEligible(){
  val w=ForegroundWindowSignals();assertTrue(w.observeState("bili",7,1000,1000))
  assertTrue(w.observeContent("bili",7,4500,4500));assertTrue(w.fresh("bili",4500))
 }
 @Test fun backgroundContentCannotEstablishForeground(){
  val w=ForegroundWindowSignals();assertFalse(w.observeContent("bili",7,1000,1000))
  assertFalse(w.fresh("bili",1000))
 }
 @Test fun switchingToWechatCancelsAdSignals(){
  val w=ForegroundWindowSignals();w.observeState("bili",7,1000,1000);w.observeState("wechat",8,1200,1200)
  assertFalse(w.observeContent("bili",7,1300,1300));assertFalse(w.fresh("bili",1300))
 }
 @Test fun homeCancelsLateAdContent(){
  val w=ForegroundWindowSignals();w.observeState("bili",7,1000,1000);w.observeState("home",8,1200,1200)
  assertFalse(w.observeContent("bili",7,1300,1300))
 }
 @Test fun differentWindowCannotRefreshForegroundEvidence(){
  val w=ForegroundWindowSignals();w.observeState("bili",7,1000,1000)
  assertFalse(w.observeContent("bili",9,1200,1200))
 }
 @Test fun stateWindowReplacementAllowsNewMainWindow(){
  val w=ForegroundWindowSignals();w.observeState("bili",7,1000,1000);w.observeState("bili",9,5000,5000)
  assertFalse(w.observeContent("bili",7,5100,5100));assertTrue(w.observeContent("bili",9,5100,5100))
 }
 @Test fun staleAndOutOfOrderStateCannotOverrideAllowedApp(){
  val w=ForegroundWindowSignals();w.observeState("wechat",8,3000,3000)
  assertFalse(w.observeState("bili",7,2900,3100));assertFalse(w.observeState("bili",7,3200,5000))
 }
 @Test fun staleAndFutureContentCannotRefreshEvidence(){
  val w=ForegroundWindowSignals();w.observeState("bili",7,1000,1000)
  assertFalse(w.observeContent("bili",7,1100,4000));assertFalse(w.observeContent("bili",7,5000,4000))
 }
 @Test fun delayedRequestNeedsRecentEvidence(){
  val w=ForegroundWindowSignals();w.observeState("bili",7,1000,1000)
  assertTrue(w.fresh("bili",2500));assertFalse(w.fresh("bili",2501));w.clear();assertFalse(w.fresh("bili",1000))
 }
 @Test fun retryBudgetRearmsAfterCooldownWithoutDeparture(){
  val b=ActionBudget();b.observe("bili")
  listOf(1000L,1350L,1700L).forEach{assertTrue(b.claim("bili",it))}
  assertFalse(b.claim("bili",2000));assertEquals(1500L,b.waitMillis("bili",2000))
  assertTrue(b.claim("bili",3500));assertTrue(b.claim("bili",3850));assertTrue(b.claim("bili",4200));assertFalse(b.claim("bili",4550))
 }
 @Test fun continuousEventFloodStaysBounded(){
  val b=ActionBudget();b.observe("bili");var calls=0
  for(t in 1000L..3499L)if(b.claim("bili",t))calls++
  assertEquals(3,calls)
 }
 @Test fun adBurstThenMainWindowStillGetsAnotherAttempt(){
  val w=ForegroundWindowSignals();val b=ActionBudget();val gate=EventGate()
  w.observeState("bili",7,1000,1000);gate.observe("bili");b.observe("bili")
  listOf(1000L,1350L,1700L).forEach{assertTrue(b.claim("bili",it));gate.recordAttempt(it)}
  assertTrue(w.observeContent("bili",7,3400,3400))
  assertTrue(w.fresh("bili",3500));assertEquals(0L,gate.waitMillis("bili",3500));assertTrue(b.claim("bili",3500))
  w.observeState("home",8,3600,3600);gate.observe("home");b.observe("home")
  assertFalse(w.fresh("bili",3700));assertFalse(b.claim("bili",3700));assertNull(gate.waitMillis("bili",3700))
 }
}
