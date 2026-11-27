package com.focusword.app

enum class AppearanceMode(val label:String) {
 SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色");
 fun isDark(systemDark:Boolean)=when(this){SYSTEM->systemDark;LIGHT->false;DARK->true}
 companion object {
  fun fromStored(value:String?)=entries.firstOrNull{it.name==value}?:SYSTEM
 }
}

// Persisted outcomes describe history; only a new completion triggers transient UI.
class OutcomeNoticeTracker(initialOutcome:String) {
 private var previous=initialOutcome
 fun completedNow(outcome:String):Boolean {
  val completed=outcome=="completed" && previous!="completed"
  previous=outcome
  return completed
 }
}
