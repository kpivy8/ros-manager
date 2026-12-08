package com.kp.routeros
import java.io.*
import java.net.ServerSocket
import kotlin.concurrent.thread

fun main(){
    for(n in listOf(0,1,127,128,16383,16384,2097151,2097152,8388608)){val b=ByteArrayOutputStream();Wire.writeLength(b,n);check(Wire.readLength(ByteArrayInputStream(b.toByteArray()))==n)}
    check(validIp("192.168.2.5"));check(!validIp("192.168.2.256"));check(!validIp("192.168.02.5"))
    check(formatHost("PC", "客厅")=="PC（客厅）");check(formatHost("PC", " ")=="PC");check(formatHost("", "客厅")=="（客厅）");check(formatHost("", "")=="")
    val server=ServerSocket(0);val lock=Any();val failures=java.util.concurrent.ConcurrentLinkedQueue<Throwable>();val workers=mutableListOf<Thread>()
    val devices=linkedMapOf("*2" to mutableMapOf("address" to "192.168.2.5","disabled" to "false"));var ruleDisabled=false;var clears=0;var removals=0;var dropCleanup=false;var rejectAdd=false;var rejectEnable=false
    val listener=thread {while(!server.isClosed){val sock=try{server.accept()}catch(e:java.net.SocketException){break};workers.add(thread {try{sock.use{val input=sock.getInputStream();val out=sock.getOutputStream();fun reply(vararg w:String){Wire.writeSentence(out,w.toList())};while(true){val q=try{Wire.readSentence(input)}catch(e:EOFException){break};var disconnect=false;synchronized(lock){
        fun arg(key:String)=q.first{it.startsWith("=$key=")}.substringAfter("=$key=")
        when(q.first()){
        "/login"->{check("=name=test" in q);check("=password=secret" in q)}
        "/ip/firewall/filter/print"->{reply("!re","=.id=*1","=comment=Weekend-Block-Fri","=disabled=$ruleDisabled");reply("!re","=.id=*9","=comment=unrelated","=disabled=false")}
        "/ip/firewall/filter/set"->{check(arg(".id")=="*1");ruleDisabled=arg("disabled")=="yes"}
        "/ip/firewall/address-list/print"->{check("?list=weekend-only" in q);for((id,d) in devices)reply("!re","=.id=$id","=list=weekend-only","=address=${d["address"]}","=disabled=${d["disabled"]}","=comment=${d["comment"].orEmpty()}","=dynamic=false")}
        "/ip/dhcp-server/lease/print"->reply("!re","=address=192.168.2.5","=host-name=测试设备","=comment=客厅电脑","=mac-address=AA:BB:CC:00:00:01")
        "/ip/firewall/address-list/set"->{val d=devices.getValue(arg(".id"));if(rejectEnable&&arg(".id")=="*4")reply("!trap","=message=denied") else if(q.any{it.startsWith("=comment=")})d["comment"]=arg("comment") else d["disabled"]=(arg("disabled")=="yes").toString()}
        "/ip/firewall/address-list/add"->{val ip=arg("address");if(rejectAdd&&ip.endsWith(".60"))reply("!trap","=message=denied") else devices["*${ip.substringAfterLast('.').toInt()/10+(-1)}"]=mutableMapOf("address" to ip,"disabled" to "false")}
        "/ip/firewall/address-list/remove"->{devices.remove(arg(".id"))}
        "/ip/firewall/connection/print"->{clears++;check("=.proplist=.id,src-address,dst-address" in q);reply("!re","=.id=*A","=src-address=192.168.2.5:1234");reply("!re","=.id=*B","=src-address=${sock.inetAddress.hostAddress}:${sock.port}")}
        "/ip/firewall/connection/remove"->{check(arg(".id")==if(removals%2==0)"*A" else "*B");removals++;if(dropCleanup&&arg(".id")=="*B")disconnect=true}
        "/test-error"->reply("!trap","=message=denied")
        else->error("Unexpected ${q.first()}")};if(!disconnect)reply("!done")};if(disconnect)break}}}catch(e:Throwable){failures.add(e)}})}}
    val c=Config("127.0.0.1",server.localPort,"test","secret")
    try{RouterApi(c).use{a->
        val s=a.snapshot();check(s.rules.size==1);check(s.devices.single().host=="测试设备");check(s.devices.single().displayHost=="测试设备（客厅电脑）");check(s.devices.single().comment.isEmpty());check(s.leases.single().displayHost=="测试设备（客厅电脑）")
        check(a.global(true)=="成功 1/1");check(clears==0);check(a.rules().single()["disabled"]=="true")
        check(a.global(false).contains("已确认删除 2/2"));check(clears==1)
        check(a.change(setOf("*2"),"disable")=="成功 1/1");check(a.snapshot().devices.single().disabled);check(clears==1)
        check(a.change(setOf("*2"),"enable").contains("已确认删除 2/2"));check(clears==2)
        check(a.add(listOf("192.168.2.40" to "备注","192.168.2.50" to "")).contains("已确认删除 2/2"));check(clears==3)
        check(a.add(listOf("192.168.2.40" to ""))=="设备已经存在");check(clears==3)
        check(a.change(setOf("*3","*4"),"disable")=="成功 2/2");check(clears==3)
        rejectEnable=true;check(a.change(setOf("*3","*4"),"enable").contains("成功 1/2"));check(clears==4);rejectEnable=false
        check(a.change(setOf("*3","*4"),"enable").contains("成功 2/2"));check(clears==5)
        rejectAdd=true;check(a.add(listOf("192.168.2.60" to "")).startsWith("成功 0/1"));check(clears==5)
        check(a.add(listOf("192.168.2.60" to "","192.168.2.70" to "")).contains("成功 1/2"));check(clears==6)
        check(a.change(setOf("*2"),"comment","备注")=="成功 1/1");check(a.change(setOf("*2"),"delete")=="成功 1/1");check(clears==6)
        dropCleanup=true;val interrupted=a.global(false);check(interrupted.contains("连接中断"));check(clears==7);check(removals==14)
        check(runCatching{a.command("/test-error")}.exceptionOrNull()?.message=="denied");check(a.rules().size==1)
    };RouterApi(c).use{check(it.snapshot().rules.size==1)};check(clears==7)
    }finally{server.close();listener.join();workers.forEach{it.join(2000)}}
    failures.peek()?.let{throw it};println("PASS: framing, IPv4, login, rules, DHCP comment display, add, duplicate, delete, trap recovery; cleanup triggers, batch once, partial success, zero success, self-connection last, interrupted cleanup, reconnect without replay")
}
