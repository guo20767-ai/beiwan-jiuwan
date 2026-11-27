package com.focusword.app
import org.junit.Assert.*
import org.junit.Test
class FocusRulesTest {
 private val session=Session(active=true,day="2026-10-14",startTotal=100,startFinished=10,restricted=setOf("tv.danmaku.bili"))
 private fun progress(f:Long,t:Long=100,day:String="2026-10-14")=DailyProgress(f,t,10000,day,1000)
 @Test fun unfinishedStaysActive(){assertEquals(CompletionDecision.KEEP_ACTIVE,FocusRules.decide(session,progress(99)))}
 @Test fun finishedUnlocks(){assertEquals(CompletionDecision.COMPLETE,FocusRules.decide(session,progress(100)))}
 @Test fun loweredGoalCannotUnlock(){assertEquals(CompletionDecision.KEEP_ACTIVE,FocusRules.decide(session,progress(50,50)))}
 @Test fun raisedGoalMustFinish(){assertEquals(CompletionDecision.KEEP_ACTIVE,FocusRules.decide(session,progress(100,120)));assertEquals(CompletionDecision.COMPLETE,FocusRules.decide(session,progress(120,120)))}
 @Test fun zeroTotalDoesNotUnlock(){assertEquals(CompletionDecision.INVALID,FocusRules.decide(session,progress(100,0)))}
 @Test fun changedDateNeedsRecovery(){assertEquals(CompletionDecision.DATE_CHANGED,FocusRules.decide(session,progress(100,100,"2026-10-15")))}
 @Test fun midnightDuringRequestCannotUnlock(){assertEquals(CompletionDecision.DATE_CHANGED,FocusRules.decide(session,progress(100),"2026-10-15"))}
 @Test fun dateChangeWithZeroGoalNeedsRecovery(){assertEquals(CompletionDecision.DATE_CHANGED,FocusRules.decide(session,progress(0,0,"2026-10-15")))}
 @Test fun inactiveCannotCompleteAgain(){assertEquals(CompletionDecision.INVALID,FocusRules.decide(session.copy(active=false),progress(100)))}
 @Test fun selectedBiliIsEligible(){assertTrue(FocusRules.shouldBlock(true,true,false,"tv.danmaku.bili" in session.restricted,false,false))}
 @Test fun unselectedWechatIsAllowed(){assertFalse(FocusRules.shouldBlock(true,true,false,"com.tencent.mm" in session.restricted,false,false))}
 @Test fun protectedMemoIsAllowed(){assertFalse(FocusRules.shouldBlock(true,true,false,true,true,false))}
 @Test fun permissionOrConsentOffAllowsSafety(){assertFalse(FocusRules.shouldBlock(true,false,false,true,false,false))}
 @Test fun screenLockedDoesNotIntercept(){assertFalse(FocusRules.shouldBlock(true,true,false,true,false,true))}
 @Test fun recoveryDoesNotIntercept(){assertFalse(FocusRules.shouldBlock(true,true,true,true,false,false))}
 @Test fun emergencyExitStopsIntercept(){assertFalse(FocusRules.shouldBlock(false,true,false,true,false,false))}
 @Test fun remainingUsesLargerGoal(){assertEquals(50,FocusRules.remaining(session,progress(50,50)));assertEquals(70,FocusRules.remaining(session,progress(50,120)));assertEquals(0,FocusRules.remaining(session,progress(120)))}
 @Test fun invalidFieldsStayLocked(){assertEquals(CompletionDecision.INVALID,FocusRules.decide(session,progress(-1)))}
}
