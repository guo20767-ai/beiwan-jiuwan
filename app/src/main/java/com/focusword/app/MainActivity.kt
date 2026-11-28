package com.focusword.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*

class MainActivity:ComponentActivity() {
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState);enableEdgeToEdge()
  val preferences=getSharedPreferences("focus_ui",MODE_PRIVATE)
  setContent{
   var appearance by remember{mutableStateOf(AppearanceMode.fromStored(preferences.getString("appearance",null)))}
   val dark=appearance.isDark(isSystemInDarkTheme())
   SideEffect{
    val bars=if(dark)SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle=bars,navigationBarStyle=bars)
   }
   FocusTheme(dark=dark){Surface(color=MaterialTheme.colorScheme.background){FocusWordScreen(window,appearance){
    preferences.edit().putString("appearance",it.name).apply();appearance=it
   }}}
  }
 }
 override fun onResume(){super.onResume();repo.checkHealth();packageControl.retry()}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun FocusWordScreen(window:android.view.Window,appearance:AppearanceMode=AppearanceMode.SYSTEM,onAppearance:(AppearanceMode)->Unit={}){
 val context=LocalContext.current
 val repository=context.repo
 val s by repository.state.collectAsStateWithLifecycle()
 val workFlow=remember(context){androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("focus-progress")}
 val workInfos by workFlow.collectAsStateWithLifecycle(initialValue=emptyList())
 val workStatus=if(!s.session.active)"未启用专注后台同步" else when((workInfos.firstOrNull{!it.state.isFinished}?:workInfos.lastOrNull())?.state){
  androidx.work.WorkInfo.State.ENQUEUED->"已排队，等待系统调度"
  androidx.work.WorkInfo.State.RUNNING->"正在执行后台检查"
  androidx.work.WorkInfo.State.CANCELLED->"已取消后台检查，查看任务恢复状态"
  androidx.work.WorkInfo.State.FAILED->"后台检查失败"
  androidx.work.WorkInfo.State.BLOCKED->"等待约束或前置任务"
  androidx.work.WorkInfo.State.SUCCEEDED->"上次后台检查已完成"
  null->"尚无后台调度记录"
 }
 val scope=rememberCoroutineScope()
 var page by remember {mutableIntStateOf(0)}

 var apps by remember {mutableStateOf<List<LaunchableApp>>(emptyList())}
 var loadingApps by remember {mutableStateOf(true)}
 var appError by remember {mutableStateOf("")}
 var token by remember {mutableStateOf("")}
 var notice by remember {mutableStateOf("")}
 var returningFromMemo by rememberSaveable {mutableStateOf(false)}
 var tokenEntryOpen by rememberSaveable {mutableStateOf(false)}
 var tokenHelp by remember {mutableStateOf<String?>(null)}
 val exportLog=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){ uri ->
  if(uri!=null)scope.launch{
   val log=repository.diagnosticText()
   notice=try{withContext(Dispatchers.IO){context.contentResolver.openOutputStream(uri)?.use{it.write(log.toByteArray(Charsets.UTF_8))}?:error("document unavailable")};"脱敏诊断已导出，不含 Token、聊天内容或应用切换历史。"}catch(_:Exception){"诊断导出失败，请重新选择保存位置。"}
  }
 }
 val snackbar=remember {SnackbarHostState()}
 LaunchedEffect(notice){if(notice.isNotEmpty()){
  val message=notice
  // Bound transient notices even if the system extends accessibility timeouts.
  // Cancelling showSnackbar removes its current/queued item without touching a newer notice.
  withTimeoutOrNull(4000L){
   snackbar.showSnackbar(message,withDismissAction=true,duration=SnackbarDuration.Short)
  }
  if(notice==message)notice=""
 }}
 var consentDialog by remember {mutableStateOf(false)}

 var emergencyDialog by remember {mutableStateOf(false)}
 var startDialog by remember {mutableStateOf(false)}
 var startBusy by remember {mutableStateOf(false)}
 var emergencyChecked by remember {mutableStateOf(false)}
 var checkingCompletion by remember {mutableStateOf(false)}
 var completionDialog by remember {mutableStateOf<CheckFeedback?>(null)}
 val enabled=repository.accessibilityEnabled()
 var pollingJob by remember {mutableStateOf<Job?>(null)}
 LifecycleResumeEffect(Unit){
  repository.checkHealth()
  if(returningFromMemo){
   returningFromMemo=false;tokenEntryOpen=true;page=2
   notice="从墨墨复制 Token 后，请在下方输入框粘贴，再点“绑定并同步”。"
  }
  pollingJob=scope.launch{while(isActive){repository.request().await();delay(60000)}}
  onPauseOrDispose{pollingJob?.cancel();pollingJob=null}
 }
 LaunchedEffect(Unit){
  try{apps=withContext(Dispatchers.IO){AppCatalog(context).load()}}
  catch(_:Exception){appError="应用列表读取失败，请重新打开页面。"}
  loadingApps=false
 }
 val outcomeNotices=remember{OutcomeNoticeTracker(s.session.outcome)}
 LaunchedEffect(s.session.outcome){
  if(outcomeNotices.completedNow(s.session.outcome)){
   notice="学习目标已达成，正在核对应用恢复状态。";page=3
  }
 }
 val checkCompletion:()->Unit = {
  if(!checkingCompletion){
   checkingCompletion=true;completionDialog=CheckFeedback("正在检查完成情况","正在向墨墨验证，请稍候…")
   scope.launch{try{completionDialog=repository.checkCompletion()}catch(_:Exception){completionDialog=CheckFeedback("检查失败，未确认解锁","请检查网络与凭证，任务状态以首页为准。")}finally{checkingCompletion=false}}
  }
 }
 val prepareStart:()->Unit = {
  when {
   !s.bound->{page=2;notice="请先绑定 Token 并同步真实进度。"}
   s.selected.isEmpty()->{page=1;notice="请先选择至少一个可限制的应用。"}
   !context.packageControl.authorized()->{notice=context.packageControl.authorize();page=2}
   else->startDialog=true
  }
 }
 val actions=FocusUiActions(
  navigate={page=it},start=prepareStart,check=checkCompletion,
  refresh={scope.launch{notice=repository.request(manual=true).await().message}},
  consent={consentDialog=true},
  emergency={emergencyChecked=false;emergencyDialog=true},
  select={notice=repository.setSelection(it)},
  bind={notice=repository.bind(token);token="";tokenEntryOpen=false;scope.launch{repository.request(manual=true).await()}},
  unbind={repository.unbind();notice=repository.state.value.status},
  openMemoForToken={
   if(s.session.active)notice="专注期间不能更换账号，请先完成任务或明确应急退出。"
   else{
    returningFromMemo=true;tokenEntryOpen=true
    val error=openMaimemo(context)
    if(error!=null){returningFromMemo=false;tokenHelp=error}
   }
  },
  batterySettings={openSystemSettings(context,Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS){notice=it}},
  appSettings={openSystemSettings(context,Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.packageName)){notice=it}},
  health={notice=repository.checkHealth()},export={exportLog.launch("背完就玩-诊断日志.txt")}
 )
 androidx.activity.compose.BackHandler(enabled=page!=0){page=0}
 Scaffold(modifier=Modifier.imePadding(),containerColor=MaterialTheme.colorScheme.background,
  snackbarHost={SnackbarHost(snackbar)},bottomBar={FocusBottomBar(page){page=it}}){padding->
  val contentModifier=Modifier.padding(padding)
  when(page){
   0->FocusHome(s,enabled,apps,startBusy,checkingCompletion,actions,contentModifier)
   1->FocusApps(s,apps,loadingApps,appError,actions,contentModifier)
   2->{
    // Settings can display and edit the API credential. Other pages can be shared in screenshots.
    DisposableEffect(window) {
     window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
     onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    FocusSettings(s,enabled,token,{token=it},actions,contentModifier,requestTokenEntry=tokenEntryOpen,appearance=appearance,onAppearance=onAppearance)
   }
   3->FocusComplete(s,actions,contentModifier)
   else->FocusDiagnostics(s,enabled,workStatus,checkingCompletion,actions,contentModifier)
  }
 }
 tokenHelp?.let { message ->
  AlertDialog(onDismissRequest={tokenHelp=null},title={Text("从墨墨获取 Token")},text={Text(message+"\n\n在墨墨中进入：我的 → 更多设置 → 实验功能 → 开放 API。复制 Token 后返回此处粘贴绑定。",modifier=Modifier.verticalScroll(rememberScrollState()))},confirmButton={TextButton(onClick={tokenHelp=null}){Text("知道了")}},dismissButton={TextButton(onClick={tokenHelp=null;openSystemSettings(context,Intent.ACTION_VIEW,Uri.parse("https://open.maimemo.com/open/api/v1/tokens/openapi")){notice=it}}){Text("使用网页备用入口")}})
 }
 completionDialog?.let { feedback ->
  AlertDialog(onDismissRequest={completionDialog=null},title={Text(feedback.title)},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){if(checkingCompletion)CircularProgressIndicator(Modifier.size(28.dp));Text(feedback.message)}},confirmButton={TextButton(onClick={completionDialog=null}){Text(if(checkingCompletion)"关闭" else "知道了")}})
 }
 if(startDialog)AlertDialog(onDismissRequest={startDialog=false},title={Text("开始本次专注？")},text={Text("先验证今日总量大于零，通过已授权的调试连接暂停所选应用，系统也会隐藏这些应用的通知。专注中可继续新增，已有应用不能中途移除。只有 API 确认完成本次已验证的最高目标才正常解锁。电话、墨墨、未选应用和安全退出不受限制。",modifier=Modifier.verticalScroll(rememberScrollState()))},confirmButton={TextButton(onClick={startDialog=false;startBusy=true;scope.launch{try{val result=repository.request(manual=true,source="start").await();notice=if(result.progress!=null)repository.start(result.progress) else result.message}finally{startBusy=false}}}){Text("验证并开始")}},dismissButton={TextButton(onClick={startDialog=false}){Text("取消")}})
 if(consentDialog)AlertDialog(onDismissRequest={consentDialog=false},title={Text("无障碍使用说明与同意")},text={Text("为修复最近任务切回和音量条导致的漏拦截，本版新增系统窗口焦点检测。Android 将窗口列表访问与较大的屏幕内容访问能力绑定，系统可能提示可读取屏幕；本软件实现不请求其他应用根节点、不遍历节点、不读取页面文字，只使用窗口编号、类型、实际焦点与窗口事件中的应用包名。此功能仅在你同意且专注开启后运行，对本次选中的应用显示稳定停留的触摸遮挡层，防止连续重开；显示失败时才尝试返回桌面。遮挡层提供返回桌面、打开墨墨和明确确认的应急退出。不会读取聊天、输入文字或页面内容；不会限制墨墨、电话、紧急功能、系统设置或未选应用。你可以随时关闭权限或卸载，系统可能拒绝拦截。点击同意后仍需你在系统无障碍页面手动启用。",modifier=Modifier.verticalScroll(rememberScrollState()))},confirmButton={TextButton(onClick={repository.consent(true);consentDialog=false;context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}){Text("同意并前往系统设置")}},dismissButton={TextButton(onClick={consentDialog=false}){Text("暂不启用")}})
 if(emergencyDialog)AlertDialog(onDismissRequest={emergencyDialog=false},title={Text("确认应急退出")},text={Column(Modifier.verticalScroll(rememberScrollState())){Text("确认后立即解除本次选择应用的限制，不标记学习完成。如无线调试已断开，请重新连接并在首页重试恢复。");Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=emergencyChecked,onCheckedChange={emergencyChecked=it});Text("我确认需要安全应急退出")}}},confirmButton={TextButton(enabled=emergencyChecked,onClick={notice=repository.emergencyExit();emergencyDialog=false}){Text("确认应急退出")}},dismissButton={TextButton(onClick={emergencyDialog=false}){Text("继续专注")}})
}

private fun openSystemSettings(context:android.content.Context,action:String,uri:Uri?=null,onFailure:(String)->Unit){try{context.startActivity(Intent(action,uri))}catch(_:Exception){onFailure("系统未提供此入口，请在手机设置中搜索对应选项。")}}
private fun openMaimemo(context:android.content.Context):String? = try{
 val launch=context.packageManager.getLaunchIntentForPackage("com.maimemo.android.momo")
 if(launch==null)"没有找到可直接打开的墨墨背单词。请确认它已安装在当前手机用户空间，或手动打开墨墨。"
 else{context.startActivity(launch);null}
}catch(_:android.content.ActivityNotFoundException){"墨墨启动入口不可用，请手动打开墨墨。"}
 catch(_:SecurityException){"系统不允许本次跳转，请手动打开墨墨；未绕过系统限制。"}
 catch(_:RuntimeException){"暂时无法启动墨墨，请手动打开后复制 Token。"}
