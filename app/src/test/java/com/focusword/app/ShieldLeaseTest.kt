package com.focusword.app

import org.junit.Assert.*
import org.junit.Test

class ShieldLeaseTest {
 @Test fun budgetExhaustionDoesNotRemoveTouchBarrier(){
  val lease=ShieldLease();val budget=ActionBudget();lease.attach("bili");budget.observe("bili")
  listOf(1000L,1350L,1700L).forEach{assertTrue(budget.claim("bili",it))}
  assertFalse(budget.claim("bili",2000));assertTrue(lease.keeps("bili"))
 }
 @Test fun staleRetryEvidenceDoesNotRemoveExistingBarrier(){
  val lease=ShieldLease();val signals=ForegroundWindowSignals();lease.attach("bili");signals.observeState("bili",4,1000,1000)
  assertFalse(signals.fresh("bili",3500));assertTrue(lease.keeps("bili"))
 }
 @Test fun rapidReopenWhileHomeBudgetCoolsIsStillShielded(){
  val lease=ShieldLease();val budget=ActionBudget();budget.observe("bili")
  listOf(1000L,1350L,1700L).forEach{lease.attach("bili");assertTrue(budget.claim("bili",it))}
  for(t in 1800L..3000L step 100){lease.attach("bili");assertFalse(budget.claim("bili",t));assertTrue(lease.keeps("bili"))}
 }
 @Test fun ownOverlayWindowCannotBecomeAnAllowedAppEscape(){
  val lease=ShieldLease();lease.attach("bili")
  assertTrue(lease.keeps("com.focusword.app",ownShieldWindow=true));assertEquals("bili",lease.target)
  assertFalse(lease.keeps("com.focusword.app",ownShieldWindow=false))
 }
 @Test fun allowedAppsAndEmergencyComponentsDoNotKeepBarrier(){
  val lease=ShieldLease();lease.attach("bili")
  listOf("wechat","com.maimemo.android.momo","home","com.android.settings","dialer","android").forEach{assertFalse(lease.keeps(it))}
 }
 @Test fun completionEmergencyAndServiceStopCanReleaseWithoutWindowEvent(){
  for(reason in listOf("completed","emergency","service_off","screen_off","date_recovery")){
   val lease=ShieldLease();lease.attach("bili");lease.clear();assertEquals(reason,"",lease.target);assertFalse(lease.keeps("bili"))
  }
 }
 @Test fun repeatedSameTargetDoesNotNeedAnIntermediateDeparture(){
  val lease=ShieldLease();repeat(100){lease.attach("bili");assertTrue(lease.keeps("bili"))}
 }
 @Test fun staleOwnWindowCannotKeepAReleasedBarrier(){
  val lease=ShieldLease();lease.attach("bili");lease.clear();assertFalse(lease.keeps("com.focusword.app",true))
 }
 @Test fun openingMemoRejectsQueuedOldAdWindowButAcceptsNextRealLaunch(){
  val navigation=NavigationFence();navigation.begin(2000)
  assertFalse(navigation.accepts(1800));assertFalse(navigation.accepts(2000))
  assertTrue(navigation.accepts(2100));assertTrue(navigation.accepts(3000))
 }
 @Test fun repeatedNavigationCannotMoveFenceBackwards(){
  val navigation=NavigationFence();navigation.begin(2000);navigation.begin(1900)
  assertFalse(navigation.accepts(1950));assertTrue(navigation.accepts(2001))
 }
 @Test fun barrierCanRetargetAnotherRestrictedAppWithoutAnEmptyLease(){
  val lease=ShieldLease();lease.attach("bili");assertTrue(lease.keeps("bili"))
  lease.attach("otherRestricted");assertTrue(lease.keeps("otherRestricted"));assertFalse(lease.keeps("bili"));assertTrue(lease.keeps("com.focusword.app",true))
 }
}
