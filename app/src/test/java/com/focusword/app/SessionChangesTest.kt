package com.focusword.app
import org.junit.Assert.*
import org.junit.Test
class SessionChangesTest {
 private val original=Session(active=true,day="2026-10-14",startTotal=100,startFinished=10,restricted=setOf("bili"),startedAt=1000)
 private fun progress(f:Long,t:Long=100)=DailyProgress(f,t,1000,"2026-10-14",2000)
 @Test fun addDuringFocusPreservesExisting(){assertEquals(setOf("bili","other"),FocusRules.selection(true,setOf("bili"),setOf("other")))}
 @Test fun removingDuringFocusCannotDropRestrictions(){assertEquals(setOf("bili"),FocusRules.selection(true,setOf("bili"),emptySet()))}
 @Test fun inactiveSelectionCanBeRemoved(){assertEquals(emptySet<String>(),FocusRules.selection(false,setOf("bili"),emptySet()))}
 @Test fun listAdditionDoesNotInvalidateInFlightApiTask(){assertTrue(FocusRules.sameTask(original,original.copy(restricted=setOf("bili","other"))))}
 @Test fun newTaskInvalidatesOldCheck(){assertFalse(FocusRules.sameTask(original,original.copy(startedAt=3000)))}
 @Test fun unfinishedPopupCannotClaimUnlock(){val result=CompletionFeedback.describe(original,original,progress(40),"验证完成",original.day);assertFalse(result.unlocked);assertTrue(result.title.contains("未解锁"));assertTrue(result.message.contains("60"))}
 @Test fun realCompletedStateShowsSuccess(){val result=CompletionFeedback.describe(original,original.copy(active=false,outcome="completed"),progress(100),"完成",original.day);assertTrue(result.unlocked);assertEquals("解锁成功",result.title)}
 @Test fun meetingApiGoalWithoutPersistedExitIsNotSuccess(){val result=CompletionFeedback.describe(original,original,progress(100),"状态保存失败",original.day);assertFalse(result.unlocked);assertTrue(result.message.contains("仍未解除"))}
 @Test fun failedNetworkDoesNotClaimUnlock(){val result=CompletionFeedback.describe(original,original,null,"网络失败",original.day);assertFalse(result.unlocked);assertEquals("网络失败",result.message)}
 @Test fun emergencyDuringCheckIsDistinctFromNormalSuccess(){val result=CompletionFeedback.describe(original,original.copy(active=false,outcome="emergency"),progress(100),"同步",original.day);assertFalse(result.unlocked);assertEquals("已应急退出",result.title)}
 @Test fun raisedGoalShowsRemainingFromActualTarget(){val result=CompletionFeedback.describe(original,original,progress(100,120),"验证",original.day);assertFalse(result.unlocked);assertTrue(result.message.contains("20"))}
}
