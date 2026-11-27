package com.focusword.app

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.*
import android.widget.*

/** Touch barrier over a confirmed restricted app. Never queries another app's views or nodes. */
class FocusShield(
 private val context:Context,
 private val status:(String)->Unit,
 private val home:()->Unit,
 private val study:()->Unit,
 private val check:()->Unit,
 private val emergency:()->Unit,
 private val host:android.app.Activity?=null
) {
 private val manager=context.getSystemService(WindowManager::class.java)
 private val lease=ShieldLease()
 private var root:View?=null
 private var remaining:TextView?=null
 private var message:TextView?=null
 private var checkButton:Button?=null
 private var emergencyDialog:AlertDialog?=null
 private var targetLabel:TextView?=null
 private var targetIcon:ImageView?=null
 private val ownWindows=mutableSetOf<Int>()
 val visible get()=root?.visibility==View.VISIBLE
 val target get()=lease.target
 private fun dp(value:Int)=(value*context.resources.displayMetrics.density).toInt()
 private fun dark():Boolean=AppearanceMode.fromStored(context.getSharedPreferences("focus_ui",Context.MODE_PRIVATE).getString("appearance",null)).isDark(context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES)
 fun show(pkg:String,left:Long):Boolean {
  if(root!=null&&!visible){hide();if(root!=null){status("FAILED");return false}}
  if(root!=null){if(lease.target!=pkg)updateTarget(pkg);lease.attach(pkg);update(left);return true}
  val dark=dark()
  val pageBackground=Color.parseColor(if(dark)"#171918" else "#F7F6F2")
  val surface=Color.parseColor(if(dark)"#232623" else "#FFFFFF")
  val foreground=Color.parseColor(if(dark)"#F0F1EA" else "#232821")
  val muted=Color.parseColor(if(dark)"#B2B8AC" else "#6F776A")
  val accent=Color.parseColor(if(dark)"#E9C679" else "#D9AD58")
  val accentSoft=Color.parseColor(if(dark)"#373124" else "#F2E8D1")
  val danger=Color.parseColor(if(dark)"#D6ADA2" else "#91665B")
  fun rounded(color:Int,radius:Int=24)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
  fun label(value:String,size:Float,color:Int=foreground,bold:Boolean=false):TextView=TextView(context).apply{
   text=value;textSize=size;setTextColor(color);includeFontPadding=false
   if(bold)setTypeface(Typeface.create("sans-serif",Typeface.NORMAL),Typeface.BOLD)
  }
  fun gap(parent:LinearLayout,height:Int){parent.addView(View(context),LinearLayout.LayoutParams(1,dp(height)))}
  fun action(title:String,fill:Int,color:Int,callback:()->Unit):Button=Button(context).apply{
   text=title;isAllCaps=false;textSize=16f;setTextColor(color);setTypeface(typeface,Typeface.BOLD)
   minHeight=dp(52);minimumHeight=dp(52);minWidth=0;minimumWidth=0;stateListAnimator=null
   background=RippleDrawable(ColorStateList.valueOf(if(dark)0x22FFFFFF else 0x15000000),rounded(fill,18),null)
   setPadding(dp(16),dp(10),dp(16),dp(10));setOnClickListener{callback()}
  }
  val content=ShieldView(context).apply{
   orientation=LinearLayout.VERTICAL;isClickable=true;setBackgroundColor(pageBackground)
   setPadding(dp(20),dp(24),dp(20),dp(16))
  }
  val header=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  val back=label("‹  返回桌面",16f,foreground,true).apply{
   gravity=Gravity.CENTER_VERTICAL;minHeight=dp(48);setPadding(dp(4),0,dp(12),0)
   contentDescription="返回桌面，保持专注";isClickable=true;isFocusable=true
   background=RippleDrawable(ColorStateList.valueOf(if(dark)0x22FFFFFF else 0x15000000),null,rounded(Color.WHITE,14))
   setOnClickListener{home()}
  }
  header.addView(back,LinearLayout.LayoutParams(0,-2,1f))
  header.addView(label("专注中",12f,muted,true).apply{
   background=rounded(surface,24);setPadding(dp(13),dp(9),dp(13),dp(9))
  })
  content.addView(header,LinearLayout.LayoutParams(-1,-2))
  val scroll=ScrollView(context).apply{isFillViewport=true;isVerticalScrollBarEnabled=false;overScrollMode=View.OVER_SCROLL_NEVER}
  val column=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(16),dp(4),dp(20))}
  column.addView(FocusMark(context,accentSoft,accent,foreground),LinearLayout.LayoutParams(dp(72),dp(72)))
  gap(column,22)
  column.addView(label("先背完，\n再放心玩。",32f,foreground,true).apply{setLineSpacing(dp(3).toFloat(),1f)})
  gap(column,12)
  column.addView(label("把这一小段时间，留给单词。",14f,muted))
  gap(column,24)
  val progressCard=LinearLayout(context).apply{
   orientation=LinearLayout.VERTICAL;background=rounded(surface);setPadding(dp(22),dp(18),dp(22),dp(18))
  }
  progressCard.addView(label("距离本次目标还剩",13f,muted))
  gap(progressCard,10)
  val numberRow=LinearLayout(context).apply{gravity=Gravity.BOTTOM;orientation=LinearLayout.HORIZONTAL}
  remaining=label("",44f,foreground,true).also{numberRow.addView(it)}
  numberRow.addView(label("个单词",14f,muted).apply{setPadding(dp(10),0,0,dp(7))})
  progressCard.addView(numberRow)
  message=label("完成后会自动恢复受限应用。",13f,muted).apply{setLineSpacing(dp(3).toFloat(),1f)}.also{
   progressCard.addView(it,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
  }
  column.addView(progressCard,LinearLayout.LayoutParams(-1,-2))
  gap(column,16)
  val appRow=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),0,dp(4),0)}
  targetIcon=ImageView(context).apply{importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}.also{appRow.addView(it,LinearLayout.LayoutParams(dp(38),dp(38)))}
  val appCopy=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),0,0,0)}
  targetLabel=label("",14f,foreground,true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}.also{appCopy.addView(it)}
  appCopy.addView(label("已为这次专注暂时收起",12f,muted),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4)})
  appRow.addView(appCopy,LinearLayout.LayoutParams(0,-2,1f));column.addView(appRow,LinearLayout.LayoutParams(-1,-2))
  scroll.addView(column,FrameLayout.LayoutParams(-1,-1));content.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  val footer=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
  footer.addView(action("去墨墨，继续学习  →",accent,Color.parseColor("#2E291D"),study),LinearLayout.LayoutParams(-1,-2))
  checkButton=action("检查完成并解锁",surface,foreground,check).also{
   footer.addView(it,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(10)})
  }
  val safety=label("安全应急退出",13f,danger).apply{gravity=Gravity.CENTER;minHeight=dp(44);isClickable=true;isFocusable=true;setOnClickListener{confirmEmergency()}}
  footer.addView(safety,LinearLayout.LayoutParams(-1,-2))
  footer.addView(label("返回桌面不会结束专注 · 电话与紧急功能始终可用",11f,muted).apply{gravity=Gravity.CENTER;setLineSpacing(dp(2).toFloat(),1f)},LinearLayout.LayoutParams(-1,-2))
  content.addView(footer,LinearLayout.LayoutParams(-1,-2))
  content.setOnApplyWindowInsetsListener{v,insets->
   if(Build.VERSION.SDK_INT>=30){val bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(dp(20)+bars.left,dp(12)+bars.top,dp(20)+bars.right,dp(8)+bars.bottom)}
   insets
  }
  content.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{
   override fun onViewAttachedToWindow(v:View){if(root===v){rememberWindow(v);status("ATTACHED")}}
   override fun onViewDetachedFromWindow(v:View){if(root===v){root=null;lease.clear();ownWindows.clear();remaining=null;message=null;checkButton=null;status("DETACHED")}}
  })
  val params=WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.OPAQUE).apply{
   gravity=Gravity.CENTER;setTitle("背完就玩专注遮挡层")
  }
  root=content;lease.attach(pkg);updateTarget(pkg);update(left)
  return try{if(host!=null)host.setContentView(content) else manager.addView(content,params);if(content.isAttachedToWindow)status("ATTACHED") else status("REQUESTED");true}
  catch(_:RuntimeException){root=null;lease.clear();ownWindows.clear();remaining=null;message=null;checkButton=null;status("FAILED");false}
 }
 private fun updateTarget(pkg:String){
  try{val info=context.packageManager.getApplicationInfo(pkg,0);targetLabel?.text=context.packageManager.getApplicationLabel(info);targetIcon?.setImageDrawable(context.packageManager.getApplicationIcon(info))}
  catch(_:RuntimeException){targetLabel?.text="受限应用";targetIcon?.setImageDrawable(null)}
  catch(_:android.content.pm.PackageManager.NameNotFoundException){targetLabel?.text="受限应用";targetIcon?.setImageDrawable(null)}
 }
 fun update(left:Long){val value=java.text.NumberFormat.getIntegerInstance(java.util.Locale.CHINA).format(left.coerceAtLeast(0));remaining?.let{if(it.text.toString()!=value)it.text=value}}
 fun feedback(value:String,busy:Boolean=false){message?.text=value;checkButton?.isEnabled=!busy;checkButton?.text=if(busy)"正在检查…" else "检查完成并解锁"}
 fun feedbackButtonReady(){checkButton?.isEnabled=true;checkButton?.text="检查完成并解锁"}
 // Metadata from our own View only; canRetrieveWindowContent remains false.
 @Suppress("DEPRECATION") private fun rememberWindow(view:View?) {
  if(view?.isAttachedToWindow!=true)return
  try{val info=view.createAccessibilityNodeInfo();try{if(info.windowId>=0)ownWindows.add(info.windowId)}finally{info.recycle()}}catch(_:RuntimeException){}
 }
 fun ownsEvent(pkg:String,windowId:Int,className:CharSequence?):Boolean {
  if(pkg!=context.packageName||!visible)return false
  rememberWindow(root);rememberWindow(emergencyDialog?.window?.decorView)
  return (windowId>=0&&windowId in ownWindows)||
   className?.toString()==ShieldView::class.java.name||
   (emergencyDialog?.isShowing==true&&className?.toString()==AlertDialog::class.java.name)
 }
 fun ownsWindow(windowId:Int):Boolean{
  if(!visible)return false
  rememberWindow(root);rememberWindow(emergencyDialog?.window?.decorView)
  return windowId>=0&&windowId in ownWindows
 }
 fun keeps(pkg:String)=lease.keeps(pkg)
 fun hide(){
  emergencyDialog?.dismiss();emergencyDialog=null
  val view=root?:return
  if(host!=null){(view.parent as? ViewGroup)?.removeView(view);root=null;lease.clear();ownWindows.clear();remaining=null;message=null;checkButton=null;targetLabel=null;targetIcon=null;return}
  try{manager.removeViewImmediate(view)}catch(_:RuntimeException){
   if(view.isAttachedToWindow){
    // Emergency/safety release must not leave a failed-to-remove window accepting touches.
    view.visibility=View.GONE;view.isClickable=false
    try{val params=view.layoutParams as WindowManager.LayoutParams;params.flags=params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;manager.updateViewLayout(view,params)}catch(_:RuntimeException){}
    lease.clear();status("REMOVE_FAILED");return
   }
  }
  if(root===view){root=null;lease.clear();ownWindows.clear();remaining=null;message=null;checkButton=null;status("REMOVED")}
 }
 private fun confirmEmergency(){
  if(emergencyDialog?.isShowing==true)return
  val theme=ContextThemeWrapper(context,if(dark())android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert)
  val checkbox=CheckBox(theme).apply{text="我确认需要安全应急退出，不标记学习完成";setPadding(dp(18),dp(14),dp(18),dp(14))}
  val dialog=AlertDialog.Builder(theme).setTitle("确认应急退出").setView(checkbox).setNegativeButton("继续专注",null).setPositiveButton("确认退出"){_,_->emergency()}.create()
  emergencyDialog=dialog
  if(host==null)dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
  dialog.setOnShowListener{rememberWindow(dialog.window?.decorView);dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=false;checkbox.setOnCheckedChangeListener{_,checked->dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=checked}}
  dialog.setOnDismissListener{if(emergencyDialog===dialog)emergencyDialog=null}
  try{dialog.show()}catch(_:RuntimeException){emergencyDialog=null;feedback("无法显示确认框，请返回桌面后在背完就玩设置中应急退出。");status("DIALOG_FAILED")}
 }
 private class ShieldView(context:Context):LinearLayout(context){override fun getAccessibilityClassName():CharSequence=ShieldView::class.java.name}
 private class FocusMark(context:Context,private val soft:Int,private val accent:Int,private val ink:Int):View(context){
  private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
  private val book=Path().apply{moveTo(17f,23f);quadTo(27f,19f,36f,25f);quadTo(45f,19f,55f,23f);lineTo(55f,48f);quadTo(45f,44f,36f,50f);quadTo(27f,44f,17f,48f);close()}
  private val play=Path().apply{moveTo(52f,46f);lineTo(60f,51f);lineTo(52f,56f);close()}
  override fun onDraw(canvas:Canvas){
   super.onDraw(canvas);canvas.save();canvas.scale(width/72f,height/72f)
   paint.style=Paint.Style.FILL;paint.color=soft;canvas.drawRoundRect(0f,0f,72f,72f,24f,24f,paint)
   paint.style=Paint.Style.STROKE;paint.color=ink;paint.strokeWidth=2.2f;paint.strokeJoin=Paint.Join.ROUND;paint.strokeCap=Paint.Cap.ROUND
   canvas.drawPath(book,paint);canvas.drawLine(36f,26f,36f,48f,paint)
   paint.style=Paint.Style.FILL;paint.color=accent;canvas.drawCircle(55f,51f,12f,paint)
   paint.color=ink;canvas.drawPath(play,paint);canvas.restore()
  }
 }
}
