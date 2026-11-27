package com.focusword.app
import org.junit.Assert.*
import org.junit.Test
class EventGateTest {
 @Test fun firstEntryActsImmediately(){val g=EventGate();g.observe("bili");assertEquals(0L,g.waitMillis("bili",1000))}
 @Test fun quickSecondEntryHasBoundedReplayInsteadOfDiscard(){
  val g=EventGate();g.observe("bili");g.recordAttempt(1000);g.observe("home");g.observe("bili")
  assertEquals(250L,g.waitMillis("bili",1100));assertTrue(g.isForeground("bili"));assertEquals(0L,g.waitMillis("bili",1350))
 }
 @Test fun laterReentryDoesNotWaitForOld1500msCooldown(){val g=EventGate();g.observe("bili");g.recordAttempt(1000);g.observe("home");g.observe("bili");assertEquals(0L,g.waitMillis("bili",1400))}
 @Test fun departureToUnselectedWechatCancelsEligibility(){val g=EventGate();g.observe("bili");g.recordAttempt(1000);g.observe("wechat");assertFalse(g.isForeground("bili"));assertNull(g.waitMillis("bili",1350))}
 @Test fun duplicateWindowBurstKeepsFixedDeadline(){val g=EventGate();g.observe("bili");g.recordAttempt(1000);for(t in 1001L..1349L){g.observe("bili");assertEquals(1350-t,g.waitMillis("bili",t))};assertEquals(0L,g.waitMillis("bili",1350))}
 @Test fun permissionShutdownInvalidatesDelayedTarget(){val g=EventGate();g.observe("bili");g.recordAttempt(1000);g.clearForeground();assertNull(g.waitMillis("bili",1350))}
}
