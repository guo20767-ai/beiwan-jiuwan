package com.focusword.app

import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class FocusUiActions(
 val navigate:(Int)->Unit,val start:()->Unit,val check:()->Unit,val refresh:()->Unit,
 val consent:()->Unit,val emergency:()->Unit,val select:(Set<String>)->Unit,
 val bind:()->Unit,val unbind:()->Unit,val openMemoForToken:()->Unit,
 val batterySettings:()->Unit,val appSettings:()->Unit,val health:()->Unit,val export:()->Unit
)

@Composable fun FocusBottomBar(page:Int,onSelect:(Int)->Unit){
 val c=MaterialTheme.colorScheme
 Surface(color=c.background){
  Surface(Modifier.navigationBarsPadding().padding(start=20.dp,end=20.dp,top=10.dp,bottom=10.dp),color=c.surface,shape=RoundedCornerShape(28.dp)){
   Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal=6.dp,vertical=8.dp)){
    listOf(0,1,4,2).forEachIndexed { index,target ->
     val selected=page==target
     val tint by animateColorAsState(if(selected)c.primary else c.onSurfaceVariant,label="navigation")
     Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).selectable(selected=selected,role=Role.Tab,onClick={onSelect(target)}).padding(vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
      Box(Modifier.background(if(selected)c.primaryContainer else Color.Transparent,RoundedCornerShape(14.dp)).padding(horizontal=16.dp,vertical=4.dp)){
       FocusGlyph(listOf("focus","apps","activity","settings")[index],tint,24.dp)
      }
      Text(listOf("专注","应用","状态","设置")[index],color=tint,style=MaterialTheme.typography.labelMedium)
     }
    }
   }
  }
 }
}

@Composable fun FocusHome(s:AppState,enabled:Boolean,apps:List<LaunchableApp>,starting:Boolean,checking:Boolean,actions:FocusUiActions,modifier:Modifier=Modifier){
 val c=MaterialTheme.colorScheme
 val control=LocalContext.current.packageControl
 val suspension by control.state.collectAsState()
 val ready=suspension.confirmed
 val packages=if(s.session.active)s.session.restricted else s.selected
 val p=s.progress
 val fresh=p!=null&&p.day==java.time.LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()
 val displayedRemaining=if(fresh)(p!!.total-p.finished-1).coerceAtLeast(0).toString() else "—"
 val stateTitle=when{s.session.recovery->"需要恢复";s.session.active&&!ready->"系统暂停待确认";s.session.active->"专注进行中";s.session.outcome=="emergency"->"已应急退出";s.session.outcome=="completed"->"本次专注已完成";else->"准备好，开始专注"}
 val stateSubtitle=when{s.session.recovery->"日期或时间发生变化，请先安全恢复任务。";s.session.active&&!ready->"请查看下方的系统暂停结果。";s.session.active->"只限制你选择的应用，墨墨与电话始终可用。";else->"让每一个新单词，都成为今天的小进步。"}
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=14.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  item{PageHeading("背完就玩","先把单词背好，再放心玩。")}
  item{FocusPanel{
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    Text("今日学习",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
    if(s.busy)CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp),strokeWidth=2.dp)
    else IconButton(onClick=actions.refresh,modifier=Modifier.semantics{contentDescription="刷新学习进度"}){FocusGlyph("refresh",c.onSurfaceVariant)}
   }
   BoxWithConstraints(Modifier.fillMaxWidth()){
    if(maxWidth<300.dp||LocalDensity.current.fontScale>1.25f)Column{
     RemainingNumber(displayedRemaining,48)
     LinearProgressIndicator(progress={if(fresh&&p!!.total>0)(p.finished.toDouble()/p.total).coerceIn(0.0,1.0).toFloat() else 0f},trackColor=c.surfaceVariant,strokeCap=StrokeCap.Round,modifier=Modifier.fillMaxWidth().padding(top=16.dp).height(6.dp))
    }
    else Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
     Column(Modifier.weight(1f)){RemainingNumber(displayedRemaining,64)}
     LearningRing(if(fresh&&p!!.total>0)(p.finished.toDouble()/p.total).coerceIn(0.0,1.0).toFloat() else 0f,fresh,114.dp)
    }
   }
   if(fresh){
    Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=6.dp)){
     Metric("已完成",p!!.finished.toString(),Modifier.weight(1f));Metric("今日目标",p.total.toString(),Modifier.weight(1f));Metric("学习分钟",(p.millis/60000).toString(),Modifier.weight(1f))
    }
    val counts=s.studyBreakdown?.takeIf{it.matches(p!!)}
    Row(Modifier.fillMaxWidth().padding(top=12.dp,bottom=4.dp)){
     Metric("待复习",counts?.review?.let{(it-1).coerceAtLeast(0).toString()}?:"—",Modifier.weight(1f))
     Metric("待选词（估算）",counts?.estimatedUnselected()?.toString()?:"—",Modifier.weight(1f))
    }
    Text(when{
     counts!=null->"已选待新学 ${counts.newStudy} 个。待选词按总剩余减去今日清单内未完成数估算。"
     s.breakdownUnavailable->"墨墨明细暂不可用，解锁仍按总进度验证。"
     else->"等待墨墨返回复习和待新学明细。"
    },color=c.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
    Text("墨墨同步于 "+uiTime(p!!.checkedAt,"HH:mm")+" · 剩余与待复习显示减 1，解锁按原始进度",color=c.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=12.dp))
   }else{
    Text(if(p==null)"连接墨墨后，自动同步真实学习进度。" else "当前为历史缓存，请刷新今日进度。",color=c.onSurfaceVariant,modifier=Modifier.padding(top=16.dp))
    if(!s.bound)TextButton(onClick={actions.navigate(2)}){Text("连接墨墨背单词");FocusGlyph("chevron",c.primary,16.dp)}
   }
  }}
  item{FocusPanel{
   StatusPill(stateTitle,if(s.session.recovery||s.session.active&&!ready)"warning" else if(s.session.active)"blue" else "neutral")
   Text(if(s.session.active)"继续这一次专注" else "给学习留一点时间",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(top=18.dp))
   Text(suspension.text)
   var authNotice by remember { mutableStateOf("") }
   if(!ready)TextButton(onClick={authNotice=control.authorize()}){Text("Shizuku 授权或重试")}
   if(authNotice.isNotEmpty())Text(authNotice)
   Text(stateSubtitle,style=MaterialTheme.typography.bodyMedium,color=c.onSurfaceVariant,modifier=Modifier.padding(top=8.dp,bottom=20.dp))
   if(s.session.active){
    Text("本次还需 "+FocusRules.remaining(s.session,p)+" 个词",fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=18.dp))
    PrimaryAction(if(checking)"正在检查…" else "检查完成并解锁",actions.check,!checking,if(checking)"loading" else "check")

    if(s.session.recovery)TextButton(onClick=actions.emergency){Text("结束旧任务，准备重新开始")}
   }else PrimaryAction(if(starting)"正在验证…" else "开始专注",actions.start,!starting&&!s.busy,if(starting)"loading" else "play")
  }}
  item{FocusPanel{
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){
     Text(if(s.session.active)"本次受限应用" else "专注时限制",style=MaterialTheme.typography.titleMedium)
     Text(packages.size.toString()+" 个应用 · 其余应用正常使用",color=c.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=4.dp))
    }
    TextButton(onClick={actions.navigate(1)}){Text(if(s.session.active)"添加" else "管理");FocusGlyph("chevron",c.primary,16.dp)}
   }
   if(packages.isEmpty())Row(Modifier.fillMaxWidth().padding(top=20.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){IconTile("apps");Spacer(Modifier.width(14.dp));Text("选择容易让你分心的应用",color=c.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)}
   else LazyRow(contentPadding=PaddingValues(top=20.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)){
    items(packages.sortedBy{pkg->apps.firstOrNull{it.packageName==pkg}?.label?:pkg},key={it}){pkg->
     val app=apps.firstOrNull{it.packageName==pkg}
     Column(Modifier.width(62.dp).clip(RoundedCornerShape(12.dp)).clickable{actions.navigate(1)}.padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally){
      AppImage(app,48.dp)
      Text(app?.label?:"应用不可见",maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=8.dp))
     }
    }
   }
  }}

  if(s.apiError.isNotEmpty())item{InlineNotice("学习进度暂未更新",s.apiError,"info",onClick={actions.navigate(4)})}
  item{Row(Modifier.fillMaxWidth().clickable{actions.navigate(4)}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
   FocusGlyph("shield",c.onSurfaceVariant,17.dp);Spacer(Modifier.width(8.dp));Text("电话、墨墨与紧急功能始终允许",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant,modifier=Modifier.weight(1f));FocusGlyph("chevron",c.onSurfaceVariant,16.dp)
  }}
 }
}

@Composable fun FocusApps(s:AppState,apps:List<LaunchableApp>,loading:Boolean,error:String,actions:FocusUiActions,modifier:Modifier=Modifier){
 val c=MaterialTheme.colorScheme
 var query by rememberSaveable{mutableStateOf("")}
 var filter by rememberSaveable{mutableIntStateOf(0)}
 val selected=if(s.session.active)s.session.restricted else s.selected
 val visible=remember(apps,query,filter,selected){apps.filter{it.searchKey.matches(query)&&when(filter){1->it.packageName in selected;2->it.protectedReason!=null;else->it.protectedReason==null}}}
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=14.dp,bottom=24.dp)){
  item{PageHeading("应用限制","只限制你选择的，其他照常。")}
  item{TextField(value=query,onValueChange={query=it},placeholder={Text("名称 / 拼音 / 首字母，如 wx")},singleLine=true,leadingIcon={FocusGlyph("search",c.onSurfaceVariant)},
   trailingIcon={if(query.isNotEmpty())IconButton(onClick={query=""},modifier=Modifier.semantics{contentDescription="清空搜索"}){FocusGlyph("close",c.onSurfaceVariant)}},modifier=Modifier.fillMaxWidth().padding(top=8.dp,bottom=16.dp),shape=RoundedCornerShape(20.dp),
   colors=TextFieldDefaults.colors(focusedContainerColor=c.surface,unfocusedContainerColor=c.surface,focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))}
  if(query.isNotBlank())item{Text("找到 ${visible.size} 个应用 · 当前分类内搜索",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant,modifier=Modifier.padding(bottom=12.dp))}
  item{Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom=18.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
   listOf("可限制","已选择 "+selected.size,"始终允许").forEachIndexed{index,label->FilterChip(selected=filter==index,onClick={filter=index},label={Text(label)},shape=RoundedCornerShape(16.dp),border=null,colors=FilterChipDefaults.filterChipColors(containerColor=c.surface,selectedContainerColor=c.primaryContainer,selectedLabelColor=c.onPrimaryContainer))}
  }}
  if(s.session.active)item{InlineNotice("专注中可继续添加","本次已选应用，需完成学习或应急退出后才能移除。","shield");Spacer(Modifier.height(16.dp))}
  if(loading)item{Box(Modifier.fillMaxWidth().padding(32.dp),contentAlignment=Alignment.Center){CircularProgressIndicator(strokeWidth=3.dp)}}
  if(error.isNotEmpty())item{InlineNotice("暂时无法读取应用",error,"info")}
  if(!loading&&visible.isEmpty())item{FocusPanel{Text(if(query.isNotEmpty())"没有找到相关应用" else if(filter==1)"还没有选择应用" else "暂无应用",style=MaterialTheme.typography.titleMedium);Text("试试其他分类或搜索词。",color=c.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))}}
  itemsIndexed(visible,key={_,app->app.packageName}){index,app->
   val checked=app.packageName in selected
   val selectable=app.protectedReason==null&&(!s.session.active||!checked)
   val shape=RoundedCornerShape(topStart=if(index==0)26.dp else 0.dp,topEnd=if(index==0)26.dp else 0.dp,bottomStart=if(index==visible.lastIndex)26.dp else 0.dp,bottomEnd=if(index==visible.lastIndex)26.dp else 0.dp)
   Column(Modifier.fillMaxWidth().clip(shape).background(c.surface)){
    Row(Modifier.fillMaxWidth().toggleable(value=checked,enabled=selectable,role=Role.Checkbox,onValueChange={actions.select(if(checked)s.selected-app.packageName else s.selected+app.packageName)}).padding(horizontal=16.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically){
     AppImage(app,46.dp)
     Column(Modifier.weight(1f).padding(horizontal=14.dp)){
      Text(app.label,style=MaterialTheme.typography.titleMedium)
      Text(app.protectedReason?:if(s.session.active&&checked)"本次已限制" else if(checked)"专注时限制" else "点击加入受限名单",color=c.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
     }
     if(app.protectedReason!=null)FocusGlyph("shield",c.onSurfaceVariant,20.dp)
    else Checkbox(checked=checked,onCheckedChange=null,enabled=selectable,colors=CheckboxDefaults.colors(disabledCheckedColor=c.primary,checkmarkColor=c.onPrimary))
    }
    if(index<visible.lastIndex)HorizontalDivider(Modifier.padding(start=76.dp,end=16.dp),color=c.outlineVariant.copy(alpha=.6f))
   }
  }
  item{Text("系统、桌面、输入法、电话和墨墨始终允许。选择自动保存。",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant,modifier=Modifier.padding(top=20.dp))}
 }
}

@Composable fun FocusSettings(s:AppState,enabled:Boolean,token:String,onToken:(String)->Unit,actions:FocusUiActions,modifier:Modifier=Modifier,requestTokenEntry:Boolean=false,appearance:AppearanceMode=AppearanceMode.SYSTEM,onAppearance:(AppearanceMode)->Unit={}){
 val c=MaterialTheme.colorScheme
 var manageToken by rememberSaveable{mutableStateOf(requestTokenEntry)}
 LaunchedEffect(requestTokenEntry){if(requestTokenEntry)manageToken=true}
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=14.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  item{PageHeading("设置","按你的节奏，安心专注。")}
  item{FocusPanel{SuspensionProbePanel()}}
  item{FocusPanel{
   Text("外观",style=MaterialTheme.typography.titleMedium)
   Text("立即切换并自动保存，下次打开继续使用。",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant,modifier=Modifier.padding(top=6.dp,bottom=8.dp))
   AppearanceMode.entries.forEach{mode->
    Row(Modifier.fillMaxWidth().selectable(selected=appearance==mode,onClick={onAppearance(mode)},role=androidx.compose.ui.semantics.Role.RadioButton).heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically){
     RadioButton(selected=appearance==mode,onClick=null)
     Text(mode.label,modifier=Modifier.padding(start=12.dp),style=MaterialTheme.typography.bodyLarge)
    }
   }
  }}
  item{FocusPanel{
   Row(verticalAlignment=Alignment.CenterVertically){
    IconTile("book")
    Column(Modifier.weight(1f).padding(start=14.dp)){
     Text("墨墨背单词",style=MaterialTheme.typography.titleMedium)
     Text(if(s.bound)"已连接 · Token 加密保存在本机" else "连接后，同步你的真实学习进度",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)
    }
    if(s.bound)FocusGlyph("check",c.secondary,22.dp)
   }
   if(!s.bound||manageToken){
    Spacer(Modifier.height(18.dp))
    Text("先在墨墨中获取 Token",style=MaterialTheme.typography.titleMedium)
    Text("我的 → 更多设置 → 实验功能 → 开放 API\n复制后返回这里粘贴，无需在网页重新登录。",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant,modifier=Modifier.padding(top=6.dp,bottom=8.dp))
    OutlinedButton(onClick=actions.openMemoForToken,enabled=!s.session.active,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)){
     FocusGlyph("book",c.primary,20.dp);Spacer(Modifier.width(8.dp));Text("打开墨墨获取 Token")
    }
    OutlinedTextField(value=token,onValueChange=onToken,label={Text("官方 API Token")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),enabled=!s.session.active,singleLine=true,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth().padding(top=20.dp))
    Spacer(Modifier.height(14.dp));PrimaryAction("绑定并同步",actions.bind,!s.session.active&&!s.busy)
    if(s.bound)TextButton(onClick=actions.unbind,enabled=!s.session.active){Text("解除本机绑定")}
   }else TextButton(onClick={manageToken=true},modifier=Modifier.padding(top=12.dp)){Text("管理 Token");FocusGlyph("chevron",c.primary,16.dp)}
   if(s.session.active)Text("专注期间不能更换账号。需要时，请先明确应急退出。",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant,modifier=Modifier.padding(top=10.dp))
  }}
  item{
   SectionCaption("权限与后台")
   Surface(shape=RoundedCornerShape(26.dp),color=c.surface){Column{
    SettingsRow("shield","专注服务",if(!enabled)"尚未授权" else if(!s.serviceConnected)"已授权，服务未连接" else if(!s.consent||!s.windowTrackingConsent)"等待同意说明" else if(!s.windowCapabilityReady)"窗口能力未就绪" else "已授权并连接",actions.consent)
    RowDivider();SettingsRow("battery","后台运行","电池优化与系统设置",actions.batterySettings)
    RowDivider();SettingsRow("activity","运行状态","连接、同步与故障诊断",{actions.navigate(4)})
   }}
  }
  item{FocusPanel{
   Row(verticalAlignment=Alignment.CenterVertically){
    IconTile("exit",danger=true)
    Column(Modifier.padding(start=14.dp).weight(1f)){
     Text("安全应急退出",style=MaterialTheme.typography.titleMedium,color=c.error)
     Text("异常时可解除限制，不标记学习完成。",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)
    }
   }
   Spacer(Modifier.height(18.dp))
   FilledTonalButton(onClick=actions.emergency,enabled=s.session.active,shape=RoundedCornerShape(18.dp),colors=ButtonDefaults.filledTonalButtonColors(containerColor=c.errorContainer,contentColor=c.onErrorContainer),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("应急退出")}
  }}
  item{Text("背完就玩 0.2.25\n先把单词背好，再放心玩。",textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant,modifier=Modifier.fillMaxWidth().padding(vertical=12.dp))}
 }
}

@Composable fun FocusDiagnostics(s:AppState,enabled:Boolean,workStatus:String,checking:Boolean,actions:FocusUiActions,modifier:Modifier=Modifier){
 val c=MaterialTheme.colorScheme
 val context=LocalContext.current
 val battery=context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=14.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  item{PageHeading("运行状态","每一次连接，都有迹可循。")}
  item{FocusPanel{
   StatusPill(if(s.session.recovery)"任务待恢复" else if(!enabled||!s.serviceConnected)"服务未就绪" else "服务已连接",if(!enabled||!s.serviceConnected||s.session.recovery)"warning" else "blue")
   Text(if(s.session.active)"专注任务进行中" else "当前未在专注中",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(top=16.dp,bottom=8.dp))
   Text("授权与连接不等于每个入口都能成功拦截。",color=c.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
   Spacer(Modifier.height(18.dp));PrimaryAction("重新检查状态",actions.health,icon="refresh")
  }}
  item{FocusPanel{
   PanelTitle("focus","本次专注")
   Detail("受限应用",s.session.restricted.size.toString()+" 个")
   Detail("任务目标",FocusRules.target(s.session).toString()+" 个词")
   Detail("开始时间",uiTime(s.session.startedAt));Detail("学习日期",s.session.day.ifEmpty{"—"})
   Detail("正常解锁验证",uiTime(s.session.verifiedAt));Detail("验证来源",s.session.verificationSource.ifEmpty{"尚无有效完成记录"})
  }}
  item{FocusPanel{
   PanelTitle("shield","系统与服务")
   Detail("无障碍授权",if(enabled)"已开启" else "未开启");Detail("服务连接",if(s.serviceConnected)"已连接" else "未连接，当前无法拦截")
   Detail("最近窗口事件",uiTime(s.lastEventAt));Detail("最近限制请求",uiTime(s.lastActionAt))
   Detail("请求处理",s.actionStatus);Detail("事件至请求耗时",if(s.actionLatencyMs>=0)s.actionLatencyMs.toString()+" ms" else "暂无记录")
   Detail("专注遮挡层",s.shieldStatus)
   Detail("完整拦截页",s.blockPageStatus)
   Detail("窗口焦点检测",s.windowTrackingStatus)
   Text("该耗时不是应用启动到实际拦截完成的延迟。",color=c.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
   Detail("电池优化",if(battery)"已获豁免" else "可能延迟后台检查");Detail("后台调度",workStatus)
   Detail("设备",Build.MODEL+" · Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT)
   Detail("上次异常",s.anomaly.ifEmpty{"尚无记录"})
  }}
  item{FocusPanel{
   PanelTitle("refresh","墨墨同步")
   Detail("Token",if(s.bound)"已加密配置" else "未配置");Detail("最近请求",uiTime(s.requestAt))
   Detail("请求结果",when(s.requestSuccess){true->"成功";false->"失败";null->"本进程尚未验证"})
   Detail("HTTP 状态",s.httpStatus.takeIf{it>0}?.toString()?:"—");Detail("最近同步",uiTime(s.progress?.checkedAt?:0));Detail("缓存学习日",s.progress?.day?:"—")
   Detail("缓存进度",(s.progress?.finished?.toString()?:"—")+" / "+(s.progress?.total?.toString()?:"—"))
   if(s.retryAfter>System.currentTimeMillis())Detail("退避至",uiTime(s.retryAfter))
   Detail("当前状态",s.status);if(s.apiError.isNotEmpty())Detail("错误原因",s.apiError)
   Spacer(Modifier.height(14.dp));PrimaryAction(if(checking)"正在验证…" else "同步并检查完成情况",actions.check,!checking,if(checking)"loading" else "refresh")
  }}
  item{
   SectionCaption("故障处理")
   Surface(shape=RoundedCornerShape(26.dp),color=c.surface){Column{
    SettingsRow("shield","权限设置","查看说明并手动授权",actions.consent);RowDivider()
    SettingsRow("battery","电池优化","查看系统设置",actions.batterySettings);RowDivider()
    SettingsRow("settings","应用系统设置","后台活动与应用信息",actions.appSettings);RowDivider()
    SettingsRow("download","导出诊断日志","仅时间与状态，不含私人内容",actions.export)
   }}
  }
  item{FocusPanel{
   Text("遇到问题，可以这样处理",style=MaterialTheme.typography.titleMedium)
   Text("没有事件可能是尚未切换应用或服务被系统停止。已授权但未连接时，可手动重新开启服务。\n\n网络、授权或限流错误不会正常解锁。若刚在墨墨完成，需等待墨墨同步到服务端；也可稍后主动检查。\n\n日期或系统时间变化时，请核对自动时间，应急退出后重新开始。\n\nMagicOS 可在设置中搜索“应用启动管理”，按需允许自启动、关联启动和后台活动；WorkManager 最短15分钟，由系统调度，无法保证永久运行。\n\n分屏、小窗、分身等入口尚需实际验证。",style=MaterialTheme.typography.bodyMedium,color=c.onSurfaceVariant,modifier=Modifier.padding(top=12.dp))
   TextButton(onClick=actions.emergency,enabled=s.session.active){Text("安全应急退出",color=if(s.session.active)c.error else c.onSurfaceVariant)}
  }}
 }
}

@Composable fun FocusComplete(s:AppState,actions:FocusUiActions,modifier:Modifier=Modifier){
 val c=MaterialTheme.colorScheme
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(20.dp),horizontalAlignment=Alignment.CenterHorizontally){
  item{Spacer(Modifier.height(48.dp))}
  item{Box(Modifier.size(104.dp).background(c.secondaryContainer,CircleShape),contentAlignment=Alignment.Center){FocusGlyph("check",c.onSecondaryContainer,48.dp)}}
  item{Text(if(s.session.day==java.time.LocalDate.now(ZoneId.of("Asia/Shanghai")).toString())"今天，很棒。" else "这一次，很棒。",style=MaterialTheme.typography.headlineLarge)}
  item{val system by LocalContext.current.packageControl.state.collectAsState();Text("学习目标已达成\n"+system.text,textAlign=TextAlign.Center,color=c.onSurfaceVariant,style=MaterialTheme.typography.bodyLarge)}
  item{FocusPanel{
   Detail("任务日期",s.session.day);Detail("本次目标",FocusRules.target(s.session).toString()+" 个词");Detail("确认方式","墨墨官方 API");Detail("本次所选",s.session.restricted.size.toString()+" 个应用")
  }}
  item{PrimaryAction("回到首页",{actions.navigate(0)},icon="focus")}
  item{TextButton(onClick={actions.navigate(1)}){Text("查看应用选择")}}
 }
}


@Composable private fun PageHeading(title:String,subtitle:String){
 val c=MaterialTheme.colorScheme
 Column(Modifier.fillMaxWidth().padding(top=12.dp,bottom=14.dp)){
  Text(title,style=MaterialTheme.typography.headlineLarge)
  Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=c.onSurfaceVariant,modifier=Modifier.padding(top=7.dp))
 }
}
@Composable private fun FocusPanel(content:@Composable ColumnScope.()->Unit){
 Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.surface){Column(Modifier.padding(22.dp),content=content)}
}
@Composable private fun RemainingNumber(value:String,fontSize:Int){
 Text("还剩单词",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
 Text(value,fontSize=fontSize.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-2).sp,lineHeight=(fontSize+8).sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=4.dp))
}
@Composable private fun Metric(label:String,value:String,modifier:Modifier){
 Column(modifier){Text(value,style=MaterialTheme.typography.titleLarge);Text(label,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=4.dp))}
}
@Composable private fun LearningRing(value:Float,valid:Boolean,size:Dp){
 val c=MaterialTheme.colorScheme
 val progress by animateFloatAsState(value,label="study progress")
 Box(Modifier.size(size).semantics(mergeDescendants=true){if(valid)progressBarRangeInfo=ProgressBarRangeInfo(value,0f..1f)},contentAlignment=Alignment.Center){
  Canvas(Modifier.fillMaxSize().padding(5.dp)){
   val stroke=8.dp.toPx()
   val bounds=Size(this.size.width-stroke,this.size.height-stroke)
   drawArc(c.surfaceVariant,0f,360f,false,topLeft=Offset(stroke/2,stroke/2),size=bounds,style=Stroke(stroke,cap=StrokeCap.Round))
   if(progress>0)drawArc(c.primary,-90f,progress*360f,false,topLeft=Offset(stroke/2,stroke/2),size=bounds,style=Stroke(stroke,cap=StrokeCap.Round))
  }
  Column(horizontalAlignment=Alignment.CenterHorizontally){
   Text(if(valid)(value*100).toInt().toString()+"%" else "—",fontSize=25.sp,fontWeight=FontWeight.SemiBold)
   Text("今日进度",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)
  }
 }
}
@Composable private fun StatusPill(text:String,tone:String){
 val c=MaterialTheme.colorScheme
 val fg=when(tone){"blue"->c.onPrimaryContainer;"warning"->c.onErrorContainer;else->c.onSurfaceVariant}
 val bg=when(tone){"blue"->c.primaryContainer;"warning"->c.errorContainer;else->c.surfaceVariant}
 Row(Modifier.background(bg,RoundedCornerShape(20.dp)).padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
  Box(Modifier.size(6.dp).background(fg,CircleShape));Spacer(Modifier.width(7.dp));Text(text,color=fg,style=MaterialTheme.typography.labelMedium)
 }
}
@Composable private fun PrimaryAction(text:String,action:()->Unit,enabled:Boolean=true,icon:String?=null){
 val dark=LocalFocusDarkTheme.current
 Button(onClick=action,enabled=enabled,shape=RoundedCornerShape(19.dp),elevation=ButtonDefaults.buttonElevation(0.dp),colors=ButtonDefaults.buttonColors(containerColor=if(dark)Color(0xFF2D6DE6) else MaterialTheme.colorScheme.primary,contentColor=if(dark)Color.White else MaterialTheme.colorScheme.onPrimary),contentPadding=PaddingValues(horizontal=18.dp,vertical=15.dp),modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){
  if(icon=="loading"){CircularProgressIndicator(Modifier.size(19.dp),strokeWidth=2.dp);Spacer(Modifier.width(9.dp))}
  else if(icon!=null){FocusGlyph(icon,LocalContentColor.current,20.dp);Spacer(Modifier.width(9.dp))}
  Text(text,textAlign=TextAlign.Center)
 }
}
@Composable private fun AppImage(app:LaunchableApp?,size:Dp){
 if(app==null)Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceVariant,RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){FocusGlyph("apps",MaterialTheme.colorScheme.onSurfaceVariant)}
 else{val bitmap=remember(app.packageName,app.icon){app.icon.toBitmap(128,128).asImageBitmap()};Image(bitmap,contentDescription=null,modifier=Modifier.size(size).clip(RoundedCornerShape(13.dp)))}
}
@Composable private fun IconTile(icon:String,danger:Boolean=false){
 val c=MaterialTheme.colorScheme
 Box(Modifier.size(44.dp).background(if(danger)c.errorContainer else c.primaryContainer,RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center){FocusGlyph(icon,if(danger)c.onErrorContainer else c.onPrimaryContainer,22.dp)}
}
@Composable private fun InlineNotice(title:String,message:String,icon:String,onClick:(()->Unit)?=null){
 val c=MaterialTheme.colorScheme
 Surface(shape=RoundedCornerShape(24.dp),color=c.primaryContainer){
  Row(Modifier.fillMaxWidth().then(if(onClick!=null)Modifier.clickable(onClick=onClick) else Modifier).padding(18.dp),verticalAlignment=Alignment.CenterVertically){
   FocusGlyph(icon,c.onPrimaryContainer,22.dp)
   Column(Modifier.weight(1f).padding(start=12.dp)){
    Text(title,color=c.onPrimaryContainer,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyMedium)
    Text(message,color=c.onPrimaryContainer,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=4.dp))
   }
   if(onClick!=null)FocusGlyph("chevron",c.onPrimaryContainer,18.dp)
  }
 }
}
@Composable private fun SettingsRow(icon:String,title:String,subtitle:String,onClick:()->Unit){
 val c=MaterialTheme.colorScheme
 Row(Modifier.fillMaxWidth().clickable(onClick=onClick).padding(horizontal=18.dp,vertical=18.dp),verticalAlignment=Alignment.CenterVertically){
  IconTile(icon)
  Column(Modifier.weight(1f).padding(horizontal=13.dp)){Text(title,style=MaterialTheme.typography.titleMedium);Text(subtitle,color=c.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=2.dp))}
  FocusGlyph("chevron",c.onSurfaceVariant,18.dp)
 }
}
@Composable private fun RowDivider(){HorizontalDivider(Modifier.padding(start=75.dp,end=18.dp),color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.6f))}
@Composable private fun SectionCaption(title:String){Text(title,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(start=10.dp,bottom=10.dp))}
@Composable private fun PanelTitle(icon:String,title:String){Row(Modifier.padding(bottom=14.dp),verticalAlignment=Alignment.CenterVertically){FocusGlyph(icon,MaterialTheme.colorScheme.primary,20.dp);Text(title,style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(start=8.dp))}}
@Composable private fun Detail(label:String,value:String){
 Column(Modifier.fillMaxWidth().padding(vertical=8.dp)){Text(label,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall);Text(value,style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(top=3.dp))}
}
private fun uiTime(millis:Long,format:String="MM-dd HH:mm:ss"):String = if(millis<=0)"—" else DateTimeFormatter.ofPattern(format).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))

/** Local vector icons with no font or network dependency. The parent supplies accessible labels. */
@Composable fun FocusGlyph(kind:String,color:Color,size:Dp=24.dp){
 Canvas(Modifier.size(size).clearAndSetSemantics{}){
  scale(this.size.width/24f,this.size.height/24f,pivot=Offset.Zero){
   val stroke=Stroke(1.8f,cap=StrokeCap.Round)
   fun line(x:Float,y:Float,x2:Float,y2:Float){drawLine(color,Offset(x,y),Offset(x2,y2),1.8f,StrokeCap.Round)}
   fun path(vararg points:Float){val p=Path();p.moveTo(points[0],points[1]);for(i in 2 until points.size step 2)p.lineTo(points[i],points[i+1]);drawPath(p,color,style=stroke)}
   when(kind){
    "focus"->{drawCircle(color,8.5f,Offset(12f,12f),style=stroke);drawCircle(color,3f,Offset(12f,12f),style=stroke)}
    "apps"->{for(x in listOf(3f,14f))for(y in listOf(3f,14f))drawRoundRect(color,Offset(x,y),Size(7f,7f),CornerRadius(2f,2f),style=stroke)}
    "activity"->{path(3f,13f,7f,13f,10f,6f,14f,19f,17f,11f,21f,11f)}
    "settings"->{drawCircle(color,7.5f,Offset(12f,12f),style=stroke);drawCircle(color,2.8f,Offset(12f,12f),style=stroke);for(i in 0..7){val angle=i*Math.PI/4;val x=kotlin.math.cos(angle).toFloat();val y=kotlin.math.sin(angle).toFloat();line(12f+x*8,12f+y*8,12f+x*10,12f+y*10)}}
    "chevron"->path(9f,5f,16f,12f,9f,19f)
    "check"->path(5f,12f,10f,17f,20f,7f)
    "close"->{line(6f,6f,18f,18f);line(6f,18f,18f,6f)}
    "search"->{drawCircle(color,6.5f,Offset(10f,10f),style=stroke);line(15f,15f,21f,21f)}
    "refresh"->{
     val tip=Offset(12f+8f*.7071068f,12f-8f*.7071068f)
     drawArc(color,45f,270f,false,Offset(4f,4f),Size(16f,16f),style=stroke)
     path(tip.x-4.5f,tip.y,tip.x,tip.y,tip.x,tip.y-4.5f)
    }
    "shield"->{val p=Path();p.moveTo(12f,3f);p.lineTo(20f,6f);p.lineTo(19f,14f);p.quadraticTo(17f,19f,12f,22f);p.quadraticTo(7f,19f,5f,14f);p.lineTo(4f,6f);p.close();drawPath(p,color,style=stroke);path(8f,12f,11f,15f,16f,9f)}
    "battery"->{drawRoundRect(color,Offset(2f,6f),Size(18f,12f),CornerRadius(3f,3f),style=stroke);line(22f,10f,22f,14f);path(12f,8f,8f,12f,13f,12f,10f,16f)}
    "book"->{path(12f,6f,7f,4f,3f,4f,3f,19f,7f,19f,12f,21f,17f,19f,21f,19f,21f,4f,17f,4f,12f,6f,12f,21f)}
    "play"->{val p=Path();p.moveTo(8f,5f);p.lineTo(19f,12f);p.lineTo(8f,19f);p.close();drawPath(p,color)}
    "exit"->{path(10f,4f,4f,4f,4f,20f,10f,20f);line(9f,12f,21f,12f);path(16f,7f,21f,12f,16f,17f)}
    "download"->{line(12f,3f,12f,15f);path(7f,10f,12f,15f,17f,10f);path(4f,16f,4f,21f,20f,21f,20f,16f)}
    else->{drawCircle(color,9f,Offset(12f,12f),style=stroke);line(12f,11f,12f,17f);drawCircle(color,1f,Offset(12f,7f))}
   }
  }
 }
}
