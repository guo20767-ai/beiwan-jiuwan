package com.focusword.app

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/** Opaque application window: app background fills the display beneath the real system bars. */
class FocusBlockActivity:ComponentActivity(){
 companion object{
  const val EXTRA_PACKAGE="restricted_package"
  private var current=WeakReference<FocusBlockActivity>(null)
  fun isShowing(pkg:String)=current.get()?.let{it.resumed&&it.target==pkg}==true
  fun ownsWindow(id:Int)=current.get()?.ownsPageWindow(id)==true
 }
 private var target=""
 private var resumed=false
 private var lastDark=false
 private var checking=false
 private lateinit var page:FocusShield
 private fun ownsPageWindow(id:Int)=resumed&&::page.isInitialized&&page.ownsWindow(id)
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  target=intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
  if(!valid()){finish();return}
  current=WeakReference(this);render()
  onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){override fun handleOnBackPressed(){goHome()}})
  lifecycleScope.launch{
   repeatOnLifecycle(Lifecycle.State.STARTED){
    repo.state.collect{state->
     if(!valid()){finish();return@collect}
     page.update(FocusRules.remaining(state.session,state.progress))
    }
   }
  }
 }
 override fun onNewIntent(intent:Intent){
  super.onNewIntent(intent);setIntent(intent)
  target=intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
  if(!valid()){finish();return}
  page.show(target,FocusRules.remaining(repo.state.value.session,repo.state.value.progress))
 }
 private fun valid():Boolean{
  val s=repo.state.value
  return s.session.active&&!s.session.recovery&&s.consent&&s.windowTrackingConsent&&target in s.session.restricted&&AppCatalog(this).protectedReason(target)==null
 }
 private fun dark()=AppearanceMode.fromStored(getSharedPreferences("focus_ui",MODE_PRIVATE).getString("appearance",null)).isDark(resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES)
 private fun render(){
  lastDark=dark()
  val background=Color.parseColor(if(lastDark)"#171918" else "#F7F6F2")
  window.setBackgroundDrawable(ColorDrawable(background))
  val bars=if(lastDark)SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT,Color.TRANSPARENT)
  enableEdgeToEdge(statusBarStyle=bars,navigationBarStyle=bars)
  page=FocusShield(this,{},::goHome,::goStudy,::checkCompletion,{
   val result=repo.emergencyExit()
   if(!repo.state.value.session.active)finish() else page.feedback(result)
  },this)
  if(!page.show(target,FocusRules.remaining(repo.state.value.session,repo.state.value.progress))){repo.blockPage("FAILED");finish()}
 }
 override fun onResume(){
  super.onResume()
  if(!valid()){finish();return}
  current=WeakReference(this);resumed=true
  if(::page.isInitialized&&lastDark!=dark()){page.hide();render()}
  repo.blockPage("VISIBLE")
 }
 override fun onPause(){resumed=false;repo.blockPage("HIDDEN");super.onPause()}
 override fun onDestroy(){
  resumed=false
  if(current.get()===this)current.clear()
  if(::page.isInitialized)page.hide()
  super.onDestroy()
 }
 private fun goHome(){
  try{startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
  catch(_:RuntimeException){page.feedback("系统未能打开桌面，请使用系统 Home 手势或安全应急退出。")}
 }
 private fun goStudy(){
  val launch=packageManager.getLaunchIntentForPackage("com.maimemo.android.momo")
  if(launch==null){page.feedback("暂时无法取得墨墨入口，可先返回桌面手动打开墨墨。");return}
  try{startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
  catch(_:RuntimeException){page.feedback("系统未能打开墨墨，可先返回桌面手动打开。")}
 }
 private fun checkCompletion(){
  if(checking)return
  checking=true;page.feedback("正在向墨墨验证完成情况…",true)
  lifecycleScope.launch{
   try{val result=repo.checkCompletion();if(!repo.state.value.session.active)finish() else page.feedback(result.title+"\n"+result.message)}
   catch(e:CancellationException){throw e}
   catch(_:Exception){page.feedback("验证失败，尚未确认解锁。请检查网络或使用安全应急退出。")}
   finally{checking=false;page.feedbackButtonReady()}
  }
 }
}
