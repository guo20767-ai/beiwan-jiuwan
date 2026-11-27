package com.focusword.app

import org.junit.Assert.*
import org.junit.Test

class UiPreferencesTest {
 @Test fun reopeningAfterEmergencyDoesNotReplayNotification(){
  repeat(3){val tracker=OutcomeNoticeTracker("emergency");assertFalse(tracker.completedNow("emergency"))}
 }
 @Test fun emergencyRemainsAnExplicitActionNotAnOutcomeNotification(){
  val tracker=OutcomeNoticeTracker("")
  assertFalse(tracker.completedNow("emergency"));assertFalse(tracker.completedNow("emergency"))
 }
 @Test fun completionNotifiesOnceAndCanNotifyForNextSession(){
  val tracker=OutcomeNoticeTracker("")
  assertTrue(tracker.completedNow("completed"));assertFalse(tracker.completedNow("completed"))
  assertFalse(tracker.completedNow(""));assertTrue(tracker.completedNow("completed"))
 }
 @Test fun reopeningCompletedSessionDoesNotReplayCompletion(){
  assertFalse(OutcomeNoticeTracker("completed").completedNow("completed"))
 }
 @Test fun systemAppearanceTracksBothSystemValues(){
  assertFalse(AppearanceMode.SYSTEM.isDark(false));assertTrue(AppearanceMode.SYSTEM.isDark(true))
 }
 @Test fun explicitAppearanceOverridesSystem(){
  for(system in listOf(false,true)){
   assertFalse(AppearanceMode.LIGHT.isDark(system));assertTrue(AppearanceMode.DARK.isDark(system))
  }
 }
 @Test fun savedAppearanceRoundTrips(){
  AppearanceMode.entries.forEach{assertEquals(it,AppearanceMode.fromStored(it.name))}
 }
 @Test fun existingInstallAndUnknownSettingsDefaultToSystem(){
  assertEquals(AppearanceMode.SYSTEM,AppearanceMode.fromStored(null))
  assertEquals(AppearanceMode.SYSTEM,AppearanceMode.fromStored("unrecognized"))
 }
}
