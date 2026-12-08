package com.kp.routeros

import java.io.*
import java.net.Socket
import java.net.InetSocketAddress

data class Config(val host:String="192.168.2.1", val port:Int=8728, val user:String="", val password:String="", val keyword:String="Weekend-Block", val list:String="weekend-only")
data class Device(val id:String,val address:String,val comment:String,val disabled:Boolean,val dynamic:Boolean,val host:String="",val mac:String="",val leaseComment:String="") { val displayHost:String get()=formatHost(host,leaseComment) }
data class Lease(val address:String,val host:String,val mac:String,val comment:String) { val displayHost:String get()=formatHost(host,comment) }
fun formatHost(host:String,comment:String):String = if(comment.isBlank()) host else if(host.isBlank()) "（${comment.trim()}）" else "$host（${comment.trim()}）"
data class Snapshot(val rules:List<Map<String,String>>,val devices:List<Device>,val leases:List<Lease>,val leaseWarning:String="")
object Wire {
    fun writeLength(out:OutputStream,n:Int) { require(n>=0); when { n<0x80 -> out.write(n); n<0x4000 -> {out.write((n shr 8) or 0x80);out.write(n)}; n<0x200000 -> {out.write((n shr 16) or 0xc0);out.write(n shr 8);out.write(n)}; n<0x10000000 -> {out.write((n shr 24) or 0xe0);out.write(n shr 16);out.write(n shr 8);out.write(n)}; else -> {out.write(0xf0);out.write(n shr 24);out.write(n shr 16);out.write(n shr 8);out.write(n)} } }
    fun readLength(input:InputStream):Int { fun b():Int { val x=input.read(); if(x<0) throw EOFException("连接已关闭");return x }; val x=b(); val n=when { x<0x80 -> x; x<0xc0 -> ((x and 0x3f) shl 8) or b(); x<0xe0 -> ((x and 0x1f) shl 16) or (b() shl 8) or b(); x<0xf0 -> ((x and 15) shl 24) or (b() shl 16) or (b() shl 8) or b(); x==0xf0 -> (b() shl 24) or (b() shl 16) or (b() shl 8) or b(); else -> throw IOException("无效协议长度") }; if(n<0||n>8*1024*1024) throw IOException("响应过大");return n }
    fun writeSentence(out:OutputStream,words:List<String>) { for(w in words){val a=w.toByteArray(Charsets.UTF_8);writeLength(out,a.size);out.write(a)};out.write(0);out.flush() }
    fun readSentence(input:InputStream):List<String> { val words=mutableListOf<String>();while(true){val n=readLength(input);if(n==0)return words;val a=ByteArray(n);DataInputStream(input).readFully(a);words.add(a.toString(Charsets.UTF_8));if(words.size>10000)throw IOException("响应过大")} }
}
class RouterApi(private val config:Config):Closeable {
    private val socket=Socket(); private lateinit var input:InputStream; private lateinit var out:OutputStream
    init { try { socket.connect(InetSocketAddress(config.host,config.port),5000);socket.soTimeout=10000;input=BufferedInputStream(socket.getInputStream());out=BufferedOutputStream(socket.getOutputStream());command("/login","=name=${config.user}","=password=${config.password}") } catch(e:Exception){socket.close();throw e} }
    fun command(path:String,vararg args:String):List<Map<String,String>> { Wire.writeSentence(out,listOf(path)+args);val rows=mutableListOf<Map<String,String>>();var error:String?=null;while(true){val s=Wire.readSentence(input);if(s.isEmpty())continue;val m=s.drop(1).filter{it.startsWith("=")}.mapNotNull{ val p=it.indexOf('=',1);if(p<0)null else it.substring(1,p) to it.substring(p+1)}.toMap();when(s[0]){"!re"->rows.add(m);"!trap"->error=m["message"]?:"RouterOS 拒绝操作";"!fatal"->throw IOException(m["message"]?:"连接终止");"!done"->{if(error!=null)throw IOException(error);return rows};"!empty"->Unit;else->throw IOException("未知 API 响应")}} }
    fun rules()=command("/ip/firewall/filter/print","=.proplist=.id,comment,disabled,time").filter{it["comment"]?.contains(config.keyword)==true}
    fun addresses()=command("/ip/firewall/address-list/print","?list=${config.list}","=.proplist=.id,list,address,comment,disabled,dynamic").filter{it["list"]==config.list}
    fun snapshot():Snapshot { val r=rules();val a=addresses();var warning="";val l=try{command("/ip/dhcp-server/lease/print","=.proplist=address,active-address,host-name,mac-address,active-mac-address,comment,status").mapNotNull{val ip=it["active-address"].orEmpty().ifBlank{it["address"].orEmpty()};if(!validIp(ip))null else Lease(ip,it["host-name"].orEmpty(),it["active-mac-address"].orEmpty().ifBlank{it["mac-address"].orEmpty()},it["comment"].orEmpty())}.distinctBy{it.address}}catch(e:Exception){warning="DHCP 租约读取失败：${e.message}";emptyList()};return Snapshot(r,a.mapNotNull{val id=it[".id"]?:return@mapNotNull null;val ip=it["address"].orEmpty();val lease=l.find{it.address==ip};Device(id,ip,it["comment"].orEmpty(),it["disabled"]=="true",it["dynamic"]=="true",lease?.host.orEmpty(),lease?.mac.orEmpty(),lease?.comment.orEmpty())},l,warning) }
    fun global(disable:Boolean):String {val ids=rules().mapNotNull{it[".id"]};require(ids.isNotEmpty()){ "未找到匹配规则" };return batch(ids,clearAfter=!disable){command("/ip/firewall/filter/set","=.id=$it","=disabled=${if(disable) "yes" else "no"}")} }
    fun change(ids:Set<String>,action:String,comment:String=""):String {val rows=addresses().filter{it[".id"] in ids && it["dynamic"]!="true"};val safe=rows.mapNotNull{it[".id"]};require(safe.isNotEmpty()){ "没有可操作的记录，请刷新" };val result=batch(safe,clearAfter=action=="enable"){id->when(action){"delete"->command("/ip/firewall/address-list/remove","=.id=$id");"enable","disable"->command("/ip/firewall/address-list/set","=.id=$id","=disabled=${if(action=="disable") "yes" else "no"}");"comment"->command("/ip/firewall/address-list/set","=.id=$id","=comment=$comment");else->error("未知操作")}};return result+if(safe.size!=ids.size)"；${ids.size-safe.size} 条已变化或不可修改" else "" }
    fun add(entries:List<Pair<String,String>>):String {require(entries.all{validIp(it.first)}){"IP 格式错误"};val existing=addresses().map{it["address"]}.toMutableSet();val new=entries.distinctBy{it.first}.filter{it.first !in existing};if(new.isEmpty())return "设备已经存在";return batch(new,clearAfter=true){(ip,n)->command("/ip/firewall/address-list/add","=list=${config.list}","=address=$ip","=comment=$n") }+if(new.size!=entries.size)"；已跳过重复记录" else "" }
    private fun transportFailure(e:Exception)=e is EOFException || e is java.net.SocketException || e is java.net.SocketTimeoutException
    private fun <T> batch(items:List<T>,clearAfter:Boolean=false,op:(T)->Unit):String {
        var ok=0;var uncertain=false;val errors=mutableListOf<String>()
        for(item in items){try{op(item);ok++}catch(e:Exception){errors.add("$item: ${e.message}");if(transportFailure(e)){uncertain=true;break}}}
        val result="成功 $ok/${items.size}"+if(errors.isNotEmpty())"；失败或未确认：${errors.joinToString("；")}" else ""
        // Clean once per batch, including partial success. A lost mutation reply may also have committed.
        return result+if(clearAfter&&(ok>0||uncertain))"\n"+try{RouterApi(config).use{it.clearConnections()}}catch(e:Exception){"连接清理未确认：${e.message}（不会自动重复清理）"} else ""
    }
    private fun clearConnections():String {
        val rows=command("/ip/firewall/connection/print","=.proplist=.id,src-address,dst-address")
        val own="${socket.localAddress.hostAddress}:${socket.localPort}"
        val ids=rows.filter{!it[".id"].isNullOrBlank()}.sortedBy{if(it["src-address"]==own)1 else 0}.mapNotNull{it[".id"]}.distinct()
        var removed=0;var rejected=0;var firstError=""
        for(id in ids){try{command("/ip/firewall/connection/remove","=.id=$id");removed++}catch(e:Exception){
            if(transportFailure(e))return "连接清理：已确认 $removed/${ids.size}，拒绝 $rejected；连接中断，剩余结果未确认（不会自动重复清理）"
            rejected++;if(firstError.isEmpty())firstError=e.message.orEmpty()
        }}
        return "连接清理：已确认删除 $removed/${ids.size}"+if(rejected>0)"；$rejected 条未确认删除（可能已自然过期）：$firstError" else ""
    }
    override fun close(){socket.close()}
}
fun validIp(s:String):Boolean {val p=s.split('.');return p.size==4&&p.all{it.matches(Regex("0|[1-9][0-9]{0,2}"))&&(it.toIntOrNull()?:256)<=255}}
