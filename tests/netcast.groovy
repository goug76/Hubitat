def values=[:], jobs=[:], pending=[], prefs=[tvIp:'192.168.1.5',tvKey:'001234']
def ctx=new Binding([metadata:{c->},settings:prefs,state:[:],now:{System.nanoTime()},
    sendEvent:{e->values[e.name]=e.value},log:[info:{m->},warn:{m->}],
    runIn:{s,n->jobs[n]=s},unschedule:{jobs.clear()},
    asynchttpGet:{n,p,d->pending<<[p,d]},asynchttpPost:{n,p,d->pending<<[p,d]}])
def tv=new GroovyShell(ctx).parse(new File('drivers/lg/netcast-diagnostics.groovy').text)
tv.run()
tv.installed()
def reply={step,body='',status=200->
    def item=pending.remove(0)
    assert item[1].step==step
    tv.netcastResponse([getStatus:{status},getData:{"<envelope><dataList><data>${body}</data></dataList></envelope>".toString()}],item[1])
}
def audio={step,v,m->reply(step,"<level>$v</level><minLevel>0</minLevel><maxLevel>100</maxLevel><mute>$m</mute>")}
tv.pairTV()
assert pending[0][0].body.contains('<value>001234</value>')
reply('pair')
audio('audio',10,false)
reply('input','<inputSourceName>HDMI1</inputSourceName><labelName>Fire TV Stick</labelName>')
reply('context','<mode>VolCh</mode>')
assert values.inputSource=='HDMI1' && values.uiContext=='VolCh'
[['volumeUp',24,11,false],['volumeDown',25,10,false],['mute',26,10,true],['unmute',26,10,false]].each{a,k,v,m->
    tv."${a}"()
    audio('audio',values.volume,values.mute=='muted')
    assert pending[0][0].body.contains("<value>$k</value>".toString())
    reply('key')
    assert jobs.verifyAudio==2
    tv.verifyAudio()
    audio('verify',v,m)
    assert values.diagnosticStatus=='Change confirmed'
}
tv.unmute()
audio('audio',10,false)
assert pending.empty && values.diagnosticStatus=='Already at target'
tv.mute()
reply('audio','',401)
assert pending.empty && values.diagnosticStatus.contains('401')
