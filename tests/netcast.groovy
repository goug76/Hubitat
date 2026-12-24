long clock=1798060000000L
def values=[:], jobs=[:], pending=[], prefs=[tvIp:'192.168.1.5',tvKey:'001234']
def wakes=[]
def ctx=new Binding([sendHubCommand:{wakes<<it.cmd},metadata:{c->},settings:prefs,state:[:],now:{++clock},device:[deviceNetworkId:"virtual",currentValue:{values[it]}],location:[timeZone:TimeZone.getTimeZone('UTC')],
    sendEvent:{e->if(e.name=='lastPairResult' && e.value.contains('HTTP')) assert e.isStateChange; values[e.name]=e.value},log:[info:{m->},warn:{m->}],
    runInMillis:{ms,n->jobs[n]=ms/1000.0},runIn:{s,n->jobs[n]=s},unschedule:{n=null->if(n) jobs.remove(n) else jobs.clear()},
    asynchttpGet:{n,p,d->pending<<[p,d]},asynchttpPost:{n,p,d->pending<<[p,d]}])
def shell=new GroovyShell(ctx)
shell.evaluate('package hubitat.device; enum Protocol { LAN }; class HubAction { String cmd; HubAction(String c, p){cmd=c} }; return null')
def tv=shell.parse(new File('drivers/lg/netcast-diagnostics.groovy').text)
tv.run()
tv.installed()
def tick={name->
    assert jobs.containsKey(name)
    clock+=(jobs.remove(name)*1000L) as long
    tv."${name}"()
}
def reply={step,body='',status=200->
    def item=pending.remove(0)
    assert item[1].step==step
    tv.netcastResponse([getStatus:{status},getData:{"<envelope><dataList><data>${body}</data></dataList></envelope>".toString()}],item[1])
}
def audio={step,v,m->reply(step,"<level>$v</level><minLevel>0</minLevel><maxLevel>100</maxLevel><mute>$m</mute>")}
tv.pairTV()
assert pending[0][0].body.contains('<value>001234</value>')
reply('pair')
tick('confirmPair')
audio('audio',10,false)
reply('input','<inputSourceName>HDMI1</inputSourceName><labelName>Fire TV Stick</labelName>')
reply('context','<mode>VolCh</mode>')
assert values.inputSource=='HDMI1' && values.uiContext=='VolCh'
[['volumeUp',24,11,false],['volumeDown',25,10,false],['mute',26,10,true],['unmute',26,10,false]].each{a,k,v,m->
    tv."${a}"()
    audio('audio',values.volume,values.mute=='muted')
    assert pending[0][0].body.contains("<value>$k</value>".toString())
    reply('key')
    assert jobs.verifyBurst==0.5
    tick('verifyBurst')
    audio('verify',v,m)
    assert values.diagnosticStatus=='Change confirmed'
}
tv.unmute()
audio('audio',10,false)
assert pending.empty && values.diagnosticStatus=='Already at target'
tv.mute()
reply('audio','',401)
assert pending.empty && jobs.recoverPair==3
tick('recoverPair')
assert pending[0][1].step=='pair'
reply('pair')
tick('confirmPair')
audio('audio',10,true)
assert pending.empty && values.diagnosticStatus=='Already at target'
assert jobs.pollTv==30
3.times{
    tv.pollTv()
    reply('audio','',0)
    if(it<2) assert values.connectionStatus=='checking'
}
assert values.consecutiveFailures==3 && values.powerStatus=='off' && jobs.pollTv==60
tv.pollTv()
reply('audio','',401)
tick('recoverPair')
assert values.lastPairResult=='Automatic pairing - HTTP 200'
assert pending[0][1].step=='pair'
reply('pair')
tick('confirmPair')
audio('audio',10,false)
reply('input','<inputSourceName>HDMI1</inputSourceName>')
reply('context','<mode>VolCh</mode>')
assert values.connectionStatus=='connected' && values.powerStatus=='on'
assert values.pairingStatus=='paired' && values.consecutiveFailures==0 && jobs.pollTv==30
tv.pollTv()
reply('audio','',401)
tick('recoverPair')
reply('pair','',401)
assert pending.empty && jobs.isEmpty() && values.pairingStatus=='unauthorized'
tv.pollTv()
assert pending.empty
prefs.pollEnabled=false
prefs.inferOff=false
prefs.failureLimit=1
tv.updated()
tv.refresh()
reply('audio','',408)
assert jobs.isEmpty() && values.powerStatus=='unknown' && values.connectionStatus=='disconnected'
prefs.pollEnabled=true
prefs.autoPair=false
tv.updated()
tv.pollTv()
reply('audio','',401)
assert values.diagnosticStatus.contains('disabled') && pending.empty && jobs.pollTv==60
prefs.autoPair=true
[null,'','123'].each{pin->
    prefs.tvKey=pin
    tv.updated()
    tv.pollTv()
    reply('audio','',401)
    assert values.diagnosticStatus.contains('six-digit') && pending.empty
}
prefs.tvKey='001234'
tv.updated()
prefs.standbySeconds=600
tv.pollTv()
reply('audio','',401)
tick('recoverPair')
reply('pair','',408)
tv.pollTv()
reply('audio','',401)
assert values.diagnosticStatus.contains('retry scheduled') && jobs.pollTv in 1..60 && pending.empty
assert values.lastPairResult.contains('No response')
tick('pollTv')
reply('audio','',401)
tick('recoverPair')
reply('pair')
tick('confirmPair')
audio('audio',14,false)
reply('input','<inputSourceName>HDMI1</inputSourceName>')
reply('context','<mode>VolCh</mode>')
assert values.diagnosticStatus=='Refresh complete' && values.volume==14 && jobs.pollTv==30

assert values.lastPairResult=='Automatic pairing - HTTP 200'
tick('pollTv')
reply('audio','',401)
tv.initialize()
tv.recoverPair()
assert pending.empty && jobs.pollTv==30
tv.wakeOnLan()
assert wakes.empty
prefs.enableWake=true
prefs.wakeMac='invalid'
tv.wakeOnLan()
assert wakes.empty
prefs.wakeMac='02:01:aa:bb:cc:dd'
tv.wakeOnLan()
assert wakes==['wake on lan 0201AABBCCDD']
tick('checkRemoteStatus')
audio('audio',14,false)
reply('input','<inputSourceName>Antenna</inputSourceName><displayMajor>11</displayMajor><displayMinor>1</displayMinor><chname>Local</chname><progName>News</progName>')
reply('context','<mode>VolCh</mode>')
assert values.channel=='11.1' && values.currentProgram=='News'
def hdmi={
    reply('input','<inputSourceName>HDMI1</inputSourceName><displayMajor>65520</displayMajor><displayMinor>-16</displayMinor><inputSourceIdx>3</inputSourceIdx><inputSourceType>6</inputSourceType>')
    reply('context','<mode>VolCh</mode>')
}
tv.sendRemoteKey(16)
assert pending.empty
[up:12,down:13,left:14,right:15,ok:20,home:21,back:23,exitMenu:412,channelUp:27,channelDown:28,play:33,pause:34,stop:35,fastForward:36,rewind:37].each{k,v->
    tv."${k}"()
    assert pending[0][0].body.contains("<value>$v</value>".toString())
    reply('key')
    assert jobs.verifyBurst==1
    tick('verifyBurst')
    if(v in 12..15) reply('context','<mode>TouchPad</mode>')
    else if(v in [27,28]) reply('input','<inputSourceName>HDMI1</inputSourceName><inputSourceIdx>3</inputSourceIdx>')
    else hdmi()
    assert pending.empty

}
prefs.inferOff=true
prefs.failureLimit=3
tv.powerOff()
audio('audio',14,false)
assert pending[0][0].body.contains('<value>1</value>')
reply('key','',401)
tick('recoverPair')
reply('pair')
tick('confirmPair')
audio('audio',14,false)
hdmi()
assert pending.empty && values.powerStatus=='on'
tv.sendRemoteKey(1)
audio('audio',14,false)
reply('key','',408)
assert jobs.checkRemoteStatus==3 && pending.empty && values.powerStatus=='on'
tick('checkRemoteStatus')
reply('audio','',0)
assert values.powerStatus=="on" && values.connectionStatus=="checking"
2.times{tick('pollTv');reply('audio','',0)}
assert values.powerStatus=='off' && pending.empty
tv.initialize()
5.times{tv.volumeUp()}
assert pending.size()==1
audio('audio',10,false)
def first=pending[0][1]
5.times{i->
    assert pending.size()==1 && pending[0][0].body.contains('<value>24</value>')
    reply('key')
    if(i==0) tv.netcastResponse([getStatus:{200}],first)
}
assert pending.empty && jobs.verifyBurst==0.5
clock+=250
tv.volumeDown()
assert !jobs.containsKey('verifyBurst') && pending[0][0].body.contains('<value>25</value>')
reply('key')
tv.verifyBurst()
assert pending.empty
tick('verifyBurst')
audio('verify',14,false)
assert pending.empty && values.diagnosticStatus=='Change confirmed'
tv.pollTv()
tv.left()
tv.channelUp()
tv.mute()
tv.mute()
audio('audio',14,false)
hdmi()
[14,27].each{k->
    assert pending.size()==1 && pending[0][0].body.contains("<value>$k</value>".toString())
    reply('key')
}
tick('verifyBurst')
hdmi()
audio('audio',14,false)
reply('key')
tick('verifyBurst')
audio('verify',14,true)
audio('audio',14,true)
assert pending.empty && values.diagnosticStatus=='Already at target'
tv.right()
tv.ok()
tv.powerOff()
reply('key','',408)
assert pending.empty
tick('checkRemoteStatus')
audio('audio',14,false)
hdmi()
assert pending.empty
tv.volumeUp()
tv.volumeUp()
audio('audio',100,false)
audio('audio',100,false)
assert pending.empty
tv.up()
tv.down()
tv.initialize()
reply('key')
assert pending.empty && jobs.pollTv==30
def peer=[ip:'C0A80105',mac:'0201AABBCCDD']
ctx.setVariable('parseLanMessage',{body->peer+[body:body]})
def change='<envelope><api type="event"><name>inputSourceChanged</name><inputSourceIdx>3</inputSourceIdx></api></envelope>'
def bye='<envelope><api type="pairing"><name>byebye</name><port>39501</port></api></envelope>'
tv.parse(change)
assert values.eventsReceived==0
prefs.udapEvents=true
tv.updated()
assert values.callbackStatus.contains('network ID')
ctx.getVariable('device').deviceNetworkId=peer.mac
tv.updated()
tv.pairTV()
assert pending[0][0].body.contains('<port>39501</port>')
reply('pair')
tick('confirmPair')
audio('audio',14,false)
hdmi()
peer.ip='C0A80106'
tv.parse(bye)
assert values.eventsReceived==0
peer.ip='192.168.1.5'
tv.volumeUp()
tv.parse(change)
assert values.lastEvent=='inputSourceChanged' && pending.size()==1
audio('audio',14,false)
reply('key')
tick('verifyBurst')
audio('verify',15,false)
tick('eventCheck')
audio('audio',15,false)
hdmi()
tv.parse(bye)
clock+=248
tv.parse(bye)
assert values.duplicateEvents==1 && values.eventsReceived==3 && values.powerStatus=='on'
tick('eventCheck')
audio('audio',15,false)
hdmi()
assert values.powerStatus=='on' && !jobs.containsKey('eventCheck')
clock+=2000
tv.parse(bye)
3.times{
    tick('eventCheck')
    reply('audio','',408)
}
assert values.powerStatus=='off' && values.consecutiveFailures==3 && !jobs.containsKey('eventCheck')
tv.resetEventStats()
assert values.eventsReceived==0 && values.duplicateEvents==0
