package com.kp.routeros

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge();setContent{MaterialTheme(colorScheme=if(isSystemInDarkTheme())darkColorScheme() else lightColorScheme()){Manager()}}}}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Manager(){
    val context=LocalContext.current;val vault=remember{Vault(context)};val scope=rememberCoroutineScope()
    var config by remember{mutableStateOf<Config?>(null)};var snapshot by remember{mutableStateOf<Snapshot?>(null)}
    var tab by remember{mutableIntStateOf(2)};var busy by remember{mutableStateOf(false)};var message by remember{mutableStateOf("")};var selected by remember{mutableStateOf(setOf<String>())}
    var dialog by remember{mutableStateOf("")};var target by remember{mutableStateOf<Device?>(null)};var deletion by remember{mutableStateOf(setOf<String>())}
    var host by remember{mutableStateOf("192.168.2.1")};var port by remember{mutableStateOf("8728")};var user by remember{mutableStateOf("")};var password by remember{mutableStateOf("")};var keyword by remember{mutableStateOf("Weekend-Block")};var list by remember{mutableStateOf("weekend-only")}
    fun populate(c:Config){host=c.host;port=c.port.toString();user=c.user;password=c.password;keyword=c.keyword;list=c.list}
    fun run(c:Config,save:Boolean=false,operation:((RouterApi)->String)?=null){if(busy)return;busy=true;message="";scope.launch{try{val result=withContext(Dispatchers.IO){val msg=if(operation!=null)RouterApi(c).use{operation(it)} else "";try{val s=if(operation!=null){var last:Exception?=null;var fresh:Snapshot?=null;for(attempt in 0..2){try{fresh=RouterApi(c).use{it.snapshot()};break}catch(e:CancellationException){throw e}catch(e:Exception){last=e;if(attempt<2)delay(500L*(attempt+1))}};fresh?:throw (last?:IllegalStateException("刷新失败"))}else RouterApi(c).use{it.snapshot()};if(save)vault.save(c);Triple(s,msg,"")}catch(e:Exception){if(operation==null)throw e;Triple(null,msg,"操作后刷新失败：${e.message}")}};snapshot=result.first;message=listOf(result.second,result.third,result.first?.leaseWarning.orEmpty()).filter{it.isNotBlank()}.joinToString("\n");if(save){config=c;tab=0;selected=emptySet()};selected=selected.intersect(snapshot?.devices?.map{it.id}?.toSet()?:emptySet())}catch(e:CancellationException){throw e}catch(e:Exception){snapshot=null;message=(if(operation!=null)"操作结果未确认，请刷新：" else "连接或读取失败：")+(e.message?:e.javaClass.simpleName)}finally{busy=false}}}
    fun mutate(op:(RouterApi)->String){config?.let{run(it,operation=op)}}
    LaunchedEffect(Unit){try{val c=withContext(Dispatchers.IO){vault.load()};if(c!=null){config=c;populate(c);tab=0;run(c)}}catch(e:Exception){message="保存的凭证无法读取，请重新配置"}}
    val enabledColor=if(isSystemInDarkTheme()) Color(0xFF81C784) else Color(0xFF2E7D32)
    val s=snapshot;val devices=s?.devices.orEmpty();val editable=devices.filter{!it.dynamic}.map{it.id}.toSet();val enabled= s?.rules?.count{it["disabled"]!="true"}?:0
    Scaffold(topBar={TopAppBar(title={Column{Text(if(tab==0)"RouterOS 时间管理" else if(tab==1)"设备管理" else "连接设置");if(tab==0)Text("老婆治儿子专用",style=MaterialTheme.typography.bodyMedium)}},actions={TextButton(enabled=!busy&&config!=null,onClick={config?.let{run(it)}}){Text("刷新")}})},bottomBar={NavigationBar{listOf("总览","设备","设置").forEachIndexed{i,n->NavigationBarItem(selected=tab==i,onClick={tab=i},enabled=!busy&&(config!=null||i==2),icon={Text(listOf("⌂","▤","⚙")[i])},label={Text(n)})}}}){padding->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp)){
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if(s!=null)"${config?.host?:host} · 最近读取成功" else "未连接 / 状态未知",style=MaterialTheme.typography.bodySmall)
            if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.tertiary,modifier=Modifier.padding(vertical=6.dp))
            when(tab){
                0->LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=12.dp)){
                    item{Card(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){Text("全局时间限制",style=MaterialTheme.typography.titleMedium);Text(when{ s==null->"状态未知";s.rules.isEmpty()->"未找到规则";enabled==0->"已禁用";enabled==s.rules.size->"已启用";else->"部分启用"},style=MaterialTheme.typography.headlineMedium,color=if(s!=null&&s.rules.isNotEmpty()&&enabled==s.rules.size)enabledColor else Color.Unspecified);Text("启用规则：$enabled / ${s?.rules?.size?:0}");Button(onClick={mutate{it.global(true)}},enabled=!busy&&s!=null&&enabled>0,modifier=Modifier.fillMaxWidth()){Text("临时解除所有时间限制")};Button(onClick={mutate{it.global(false)}},enabled=!busy&&s!=null&&enabled<s.rules.size,modifier=Modifier.fillMaxWidth()){Text("恢复所有时间限制")};Text("暂停后须手动恢复；关闭 APP 不会恢复限制。")}}}
                    item{Text("设备总数 ${devices.size}　启用 ${devices.count{!it.disabled}}　停用 ${devices.count{it.disabled}}")}
                    item{Text("路由器当前规则时间",style=MaterialTheme.typography.titleMedium)}
                    items(s?.rules.orEmpty()){r->Text("${r["comment"]}\n${r["time"]?:"无时间条件"} · ${if(r["disabled"]=="true")"停用" else "启用"}")}
                }
                1->Column(Modifier.weight(1f)){
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(enabled=!busy&&s!=null,onClick={dialog="add"}){Text("手动添加")};OutlinedButton(enabled=!busy&&s!=null,onClick={dialog="dhcp"}){Text("从 DHCP 添加")}}
                    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=editable.isNotEmpty()&&selected.containsAll(editable),onCheckedChange={selected=if(it)editable else emptySet()},enabled=!busy);Text("全选");TextButton(enabled=!busy,onClick={selected=editable-selected}){Text("反选")};Text("已选 ${selected.size}")}
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("enable" to "启用","disable" to "停用","delete" to "删除").forEach{(a,n)->OutlinedButton(modifier=Modifier.weight(1f),enabled=!busy&&s!=null&&selected.isNotEmpty(),onClick={val ids=selected.toSet();if(a=="delete"){deletion=ids;dialog="delete"}else mutate{it.change(ids,a)}}){Text(n)}}}
                    LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=8.dp)){items(devices,key={it.id}){d->Card(onClick={target=d;dialog="device"},enabled=!busy){Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){Checkbox(checked=d.id in selected,onCheckedChange={selected=if(it)selected+d.id else selected-d.id},enabled=!busy&&!d.dynamic);Column(Modifier.weight(1f)){Text(d.address,style=MaterialTheme.typography.titleMedium);if(d.comment.isNotBlank())Text(d.comment);if(d.displayHost.isNotBlank())Text(d.displayHost);if(d.mac.isNotBlank())Text(d.mac,style=MaterialTheme.typography.bodySmall);Text(if(d.dynamic)"动态记录（只读）" else if(d.disabled)"限制停用" else if(enabled==0)"设备启用 · 全局已暂停" else "设备限制启用",style=MaterialTheme.typography.bodySmall,color=if(!d.dynamic&&!d.disabled)enabledColor else Color.Unspecified)}}}}}
                }
                else->LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=12.dp)){
                    item{Text("仅 RouterOS 7.x 原生 API（非 SSL）。请在可信局域网或 VPN 使用，网络传输未加密。")}
                    item{Field(host,{host=it},"路由器 IP / 域名",busy)};item{Field(port,{port=it},"端口",busy,number=true)};item{Field(user,{user=it},"用户名",busy)};item{Field(password,{password=it},"密码",busy,secret=true)};item{Field(keyword,{keyword=it},"规则注释关键词",busy)};item{Field(list,{list=it},"地址列表名称",busy)}
                    item{Button(modifier=Modifier.fillMaxWidth(),enabled=!busy&&host.isNotBlank()&&user.isNotBlank()&&keyword.isNotBlank()&&list.isNotBlank()&&(port.toIntOrNull()?:0) in 1..65535,onClick={run(Config(host.trim(),port.toInt(),user,password,keyword.trim(),list.trim()),save=true)}){Text("测试连接并保存")}}
                    item{OutlinedButton(enabled=!busy,onClick={scope.launch{try{withContext(Dispatchers.IO){vault.clear()};config=null;snapshot=null;selected=emptySet();populate(Config());message="已清除连接配置"}catch(e:Exception){message="清除失败：${e.message}"}}}){Text("清除保存的凭证")}}
                }
            }
        }
    }
    if(dialog=="add"||dialog=="comment"){val editing=dialog=="comment";var ip by remember(dialog){mutableStateOf(if(editing)target?.address.orEmpty() else "")};var note by remember(dialog){mutableStateOf(if(editing)target?.comment.orEmpty() else "")};AlertDialog(onDismissRequest={dialog=""},title={Text(if(editing)"修改备注" else "添加设备")},text={Column{if(!editing)Field(ip,{ip=it},"IPv4 地址",false);Field(note,{note=it},"备注（可选）",false)}},confirmButton={TextButton(enabled=editing||(validIp(ip.trim())&&devices.none{it.address==ip.trim()}),onClick={val id=target?.id;val entry=ip.trim() to note;dialog="";if(editing&&id!=null)mutate{it.change(setOf(id),"comment",entry.second)}else mutate{it.add(listOf(entry))}}){Text("保存")}},dismissButton={TextButton(onClick={dialog=""}){Text("取消")}})}
    if(dialog=="device"){target?.let{d->AlertDialog(onDismissRequest={dialog=""},title={Text(d.address)},text={Column{Text(d.comment);Text(d.displayHost);Text(d.mac);if(!d.dynamic){TextButton(onClick={dialog="";mutate{it.change(setOf(d.id),if(d.disabled)"enable" else "disable")}}){Text(if(d.disabled)"启用限制" else "停用限制")};TextButton(onClick={dialog="comment"}){Text("修改备注")};TextButton(onClick={deletion=setOf(d.id);dialog="delete"}){Text("删除设备",color=MaterialTheme.colorScheme.error)}}}},confirmButton={TextButton(onClick={dialog=""}){Text("关闭")}})}}
    if(dialog=="delete"){AlertDialog(onDismissRequest={dialog=""},title={Text("确认删除 ${deletion.size} 条限制记录？")},text={Text(devices.filter{it.id in deletion}.joinToString("\n"){it.address}+"\n不会删除 DHCP 租约。")},confirmButton={TextButton(onClick={val ids=deletion;dialog="";mutate{it.change(ids,"delete")}}){Text("确认删除",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton(onClick={dialog=""}){Text("取消")}})}
    if(dialog=="dhcp"){var chosen by remember{mutableStateOf(setOf<String>())};val existing=devices.map{it.address}.toSet();val leases=s?.leases.orEmpty();AlertDialog(onDismissRequest={dialog=""},title={Text("从 DHCP 租约添加")},text={Column{if(leases.isEmpty())Text("没有可读取的租约");LazyColumn(Modifier.heightIn(max=360.dp)){items(leases,key={it.address}){l->Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=l.address in chosen||l.address in existing,enabled=l.address !in existing,onCheckedChange={chosen=if(it)chosen+l.address else chosen-l.address});Column{Text(l.address+if(l.address in existing)"（已添加）" else "");Text(listOf(l.displayHost,l.mac).filter{it.isNotBlank()}.joinToString(" "),style=MaterialTheme.typography.bodySmall)}}}}}},confirmButton={TextButton(enabled=chosen.isNotEmpty(),onClick={val entries=leases.filter{it.address in chosen}.map{it.address to it.comment.ifBlank{it.host}};dialog="";mutate{it.add(entries)}}){Text("添加 ${chosen.size} 台")}},dismissButton={TextButton(onClick={dialog=""}){Text("取消")}})}
}
@Composable private fun Field(value:String,change:(String)->Unit,label:String,busy:Boolean,number:Boolean=false,secret:Boolean=false){OutlinedTextField(value,change,modifier=Modifier.fillMaxWidth(),enabled=!busy,label={Text(label)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=if(number)KeyboardType.Number else if(secret)KeyboardType.Password else KeyboardType.Text),visualTransformation=if(secret)PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)}
