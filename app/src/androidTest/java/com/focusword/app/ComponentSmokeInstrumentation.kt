package com.focusword.app

import android.app.Instrumentation
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle

/** Native instrumentation; test preferences live exclusively in the test APK sandbox. */
class ComponentSmokeInstrumentation:Instrumentation(){
 private var probeOnly = false
 private var systemFocus = false
 private var localPairing:Bundle? = null
 override fun onStart(){
  localPairing?.let{testLocalPairing(it);return}
  if(systemFocus){testSelectedPackageControl();return}
  if (probeOnly) {
   runSuspensionProbe()
   return
  }
  val results=Bundle()
  try{
   val isolated=object:ContextWrapper(targetContext){override fun getSharedPreferences(name:String,mode:Int):SharedPreferences = context.getSharedPreferences("component_"+name,mode)}
   val prefs=isolated.getSharedPreferences("focus_v2",Context.MODE_PRIVATE)
   prefs.edit().clear().putBoolean("active",true).putString("session_day",java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString()).putLong("start_total",100).putLong("start_finished",10).putLong("started_at",1000).putStringSet("restricted",setOf("tv.danmaku.bili")).commit()
   val first=FocusRepository(isolated).state.value.session
   check(first.active && first.id.isNotEmpty() && first.startTotal==100L && "tv.danmaku.bili" in first.restricted)
   val second=FocusRepository(isolated).state.value.session
   check(first.id==second.id && second.requiredTotal==100L)
   val info=targetContext.packageManager.getServiceInfo(ComponentName(targetContext,FocusGuardService::class.java),PackageManager.GET_META_DATA)
   check(info.permission=="android.permission.BIND_ACCESSIBILITY_SERVICE")
   info.loadXmlMetaData(targetContext.packageManager,"android.accessibilityservice").use { xml ->
    while(xml.next()!=org.xmlpull.v1.XmlPullParser.START_TAG){}
    check(xml.getAttributeValue("http://schemas.android.com/apk/res/android","canRetrieveWindowContent")=="true")
    check(xml.getAttributeValue("http://schemas.android.com/apk/res/android","canPerformGestures")=="false")
    check(xml.getAttributeIntValue("http://schemas.android.com/apk/res/android","notificationTimeout",0)==50)
   }
   val registered=targetContext.getSystemService(AccessibilityManager::class.java).installedAccessibilityServiceList.first{it.resolveInfo.serviceInfo.name==FocusGuardService::class.java.name}
   check(registered.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT!=0)
   check(AppCatalog(targetContext).protectedReason(targetContext.packageName)!=null)
   check(AppCatalog(targetContext).protectedReason("com.maimemo.android.memonote")!=null)
   results.putString("stream","PASS: isolated session migration/recreation, service permission, device-selected XML and actual registered window capability, protected learning apps. No target prefs changed.")
   finish(-1,results)
  }catch(_:Throwable){results.putString("stream","FAIL: component smoke assertions; no private exception payload exported.");finish(0,results)}
 }
 private fun runSuspensionProbe() {
  val result = Bundle()
  try {
   val automation = getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
   val app = "com.focusword.app"
   fun ownNode(label: String, exact: Boolean = true): android.view.accessibility.AccessibilityNodeInfo? {
    val root = automation.rootInActiveWindow ?: return null
    if (root.packageName?.toString() != app) return null
    return root.findAccessibilityNodeInfosByText(label).firstOrNull {
     it.packageName?.toString() == app && (!exact || it.text?.toString() == label)
    }
   }
   fun click(label: String) {
    repeat(30) {
     var n = ownNode(label)
     while (n != null) {
      if (n.isClickable && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return
      n = n.parent
     }
     Thread.sleep(200)
    }
    error("入口没有找到：$label")
   }
   val launch = targetContext.packageManager.getLaunchIntentForPackage(app) ?: error("应用入口缺失")
   targetContext.startActivity(launch)
   click("设置")
   click("授权并验证测试应用")
   val deadline = android.os.SystemClock.elapsedRealtime() + 100000
   var retried = false
   while (android.os.SystemClock.elapsedRealtime() < deadline) {
    Thread.sleep(300)
    val owner = automation.rootInActiveWindow?.packageName?.toString()
    if (owner == "com.focusword.smoketest") targetContext.startActivity(launch)
    if (owner != app) continue
    if (ownNode("请在 Shizuku 弹窗授权后", false) != null && !retried &&
        rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
     retried = true
     click("授权并验证测试应用")
    }
    for (prefix in listOf("真机验证通过", "验证未完成", "测试应用已恢复", "上次验证留下")) {
     val node = ownNode(prefix, false) ?: continue
     result.putString("stream",node.text.toString())
     finish(if(prefix == "真机验证通过") -1 else 0,result)
     return
    }
   }
   error("等待用户授权或验证结果超时")
  } catch (e:Exception) {
   result.putString("stream",e.message)
   finish(0,result)
  }
 }
 private fun testSelectedPackageControl() {
  val result = Bundle()
  var phase = "等待应用初始化"
  fun step(name:String) {
   phase = name
   sendStatus(1,Bundle().apply{putString("stage",name)})
  }
  try {
   val ctx = targetContext
   step("等待应用初始化")
   // Instrumentation starts its worker before the target Application.onCreate has returned.
   waitUntil { runCatching { ctx.packageControl }.isSuccess }
   val live = ctx.repo.state.value
   check(!live.session.active || live.session.recovery) { "正在专注，请勿干扰实际任务" }
   val automation = getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
   ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName))
   val engine = ctx.packageControl
   if (!engine.authorized()) {
    step("等待 Shizuku 服务连接")
    waitUntil { rikka.shizuku.Shizuku.pingBinder() }
    runOnMainSync { step(engine.authorize()) }
    waitUntil(90000) { engine.authorized() }
   }
   val fixture = "com.focusword.smoketest"
   val bili = "tv.danmaku.bili"
   val targets = if(bili in live.selected || bili in live.session.restricted) setOf(fixture,bili) else setOf(fixture)
   val suspended = { name:String -> ctx.packageManager.isPackageSuspended(name) }
   check(targets.none(suspended)) { "目标应用原本已暂停，停止测试" }
   val day = ctx.repo.deviceDay()
   val input = kotlinx.coroutines.flow.MutableStateFlow(Session())
   val control = SystemSuspension(ctx,input,{input.value},{day},"instrumentation_suspension")
   try {
    step("测试包系统暂停")
    input.value = Session(active=true,day=day,restricted=setOf(fixture))
    waitUntil {
     check(!control.state.value.text.contains("待处理")) { control.state.value.text }
     control.state.value.confirmed && suspended(fixture)
    }
    step("添加已选应用")
    input.value = input.value.copy(restricted=targets)
    waitUntil { targets.all(suspended) }
    val component = if(bili in targets) "$bili/.MainActivityV2" else "$fixture/.MainActivity"
    repeat(2) {
     step("验证第 ${it+1} 次打开")
     val fd=automation.executeShellCommand("am start --user current -W -n $component")
     val output=android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
     check(output.contains("SuspendedAppActivity") || (output.contains("Activity not started") &&
      android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("dumpsys activity activities android")).bufferedReader().use { reader -> reader.lineSequence().any { line -> "ResumedActivity" in line && "SuspendedAppActivity" in line } })) { "系统启动结果未确认" }
    }
   } finally {
    input.value = Session()
    control.retry()
    waitUntil { targets.none(suspended) }
    ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName))
   }
   result.putString("stream","PASS selected-package Shizuku suspend, two launch attempts, restore; targets="+targets.joinToString())
   finish(-1,result)
  } catch(e:Exception){result.putString("stream","FAIL $phase "+e.message);finish(0,result)}
 }
 private fun waitUntil(timeout:Long=15000, condition:()->Boolean) {
  val end=android.os.SystemClock.elapsedRealtime()+timeout
  while(!condition()){check(android.os.SystemClock.elapsedRealtime()<end){"等待授权或系统包状态超时"};Thread.sleep(150)}
 }
 private fun testLocalPairing(args:Bundle) {
  val result=Bundle()
  var step="initialization"
  try {
   val ctx=targetContext
   waitUntil { runCatching { ctx.packageControl }.isSuccess }
   val local=ctx.packageControl.local
   val fixture="com.focusword.smoketest"
   fun suspended()=ctx.packageManager.getApplicationInfo(fixture,0).flags and android.content.pm.ApplicationInfo.FLAG_SUSPENDED != 0
   check(!suspended())
   val automation=getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
   fun shellOutput(command:String):String {
    val descriptor=automation.executeShellCommand(command)
    return android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
   }
   fun launchFixture()=shellOutput("am start --user current -W -n $fixture/.MainActivity")
   kotlinx.coroutines.runBlocking {
    val code=args.getString("pin")
    if(code==null) {
     step="reconnect with the authorization granted in the app"
     local.reconnect()
    } else {
     step="authorize this test application with the Android system pairing dialog"
     local.connect(requireNotNull(args.getString("pair")).toInt(),code,requireNotNull(args.getString("connect")).toInt())
    }
    step="suspend"
    try {
     local.setSuspended(fixture,true)
     waitUntil(3000){suspended()}
     repeat(2) {
      step="verify blocked launch ${it+1}"
      val output=launchFixture()
      check(output.contains("SuspendedAppActivity") || (output.contains("Activity not started") &&
       shellOutput("dumpsys activity activities android").lineSequence().any {
        "ResumedActivity" in it && "SuspendedAppActivity" in it
       })){"Android did not report a system suspension screen"}
     }
    } finally {
     if(suspended()) {
      val previousStep=step
      step="restore"
      local.setSuspended(fixture,false)
      waitUntil(3000){!suspended()}
      step=previousStep
     }
    }
    step="verify restored launch"
    check(launchFixture().contains("$fixture/.MainActivity")){"Test application launch was not confirmed after recovery"}
   }
   result.putString("stream","PASS local reconnection, two blocked launches and restored launch; Shizuku service not used by test")
   finish(-1,result)
  } catch(e:Exception){
   val clue = generateSequence<Throwable>(e){it.cause}.take(4).joinToString(" -> "){
    it.javaClass.simpleName + " " + (it.message ?: "").replace(Regex("\\b[0-9]{6}\\b"),"[redacted]").take(180)
   }
   result.putString("stream","FAIL $step $clue");finish(0,result)
  }
 }
 override fun onCreate(arguments:Bundle?){
  super.onCreate(arguments)
  probeOnly=arguments?.getString("probe")=="system"
  systemFocus=arguments?.getString("probe")=="selected"
  localPairing=arguments?.takeIf{it.getString("probe")=="local"}
  start()
 }
}
