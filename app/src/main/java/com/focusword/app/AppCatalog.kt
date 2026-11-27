package com.focusword.app

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

 data class LaunchableApp(val packageName: String, val label: String, val icon: Drawable, val protectedReason: String?,val searchKey:AppSearchKey=AppSearchKey(label,packageName))
class AppCatalog(private val context: Context) {
 private val pm = context.packageManager
 fun protectedReason(pkg: String): String? {
  if(pkg == "moe.shizuku.privileged.api") return "系统暂停授权与恢复工具"
  if(pkg == context.packageName || pkg.startsWith("com.maimemo.")) return "学习应用，始终允许"
  if(pkg == "android" || pkg.startsWith("com.android.") || pkg.startsWith("com.google.android.permissioncontroller")) return "系统安全组件"
  val info = try { pm.getApplicationInfo(pkg,0) } catch(_:Exception) { return "无法确认应用身份，保守放行" }
  if(info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return "系统应用，保护不限制"
  if(pm.getApplicationLabel(info).toString().contains("墨墨背单词")) return "墨墨，始终允许"
  val intents=listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),Intent(Intent.ACTION_DIAL),Intent(Settings.ACTION_SETTINGS),Intent("android.intent.action.EMERGENCY_DIAL"))
  if(intents.any { i -> pm.queryIntentActivities(i,0).any { it.activityInfo.packageName==pkg } })return "桌面、电话、设置或紧急功能"
  if(context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage==pkg)return "默认电话"
  if(context.getSystemService(InputMethodManager::class.java).inputMethodList.any { it.packageName==pkg })return "输入法"
  return null
 }
 fun load(): List<LaunchableApp> {
  val romanize:(String)->String = if(android.os.Build.VERSION.SDK_INT>=29){
   try{
    val converter=android.icu.text.Transliterator.getInstance("Han-Latin; Latin-ASCII; Lower")
    val convert:(String)->String={name->converter.transliterate(name)}
    convert
   }catch(_:RuntimeException){{name:String->name}}
  }else{{name:String->name}}
  return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
  .distinctBy { it.activityInfo.packageName }
  .map {
   val name=it.loadLabel(pm).toString();val pkg=it.activityInfo.packageName
   val romanized=try{romanize(name)}catch(_:RuntimeException){name}
   LaunchableApp(pkg,name,it.loadIcon(pm),protectedReason(pkg),AppSearchKey.fromRomanized(name,pkg,romanized))
  }
  .sortedWith(compareBy<LaunchableApp> { it.protectedReason!=null }.thenBy { it.label })
 }
 fun safeSelection(packages: Set<String>): Set<String> = packages.filter { protectedReason(it)==null }.toSet()
}
