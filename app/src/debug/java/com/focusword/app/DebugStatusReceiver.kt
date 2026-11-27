package com.focusword.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Debug build only, restricted to callers holding the system DUMP permission (e.g. authorized adb). */
class DebugStatusReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){resultData=context.repo.diagnosticText()}
}
