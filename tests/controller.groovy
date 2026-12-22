def values=[:], jobs=[:], prefs=[ipAddress:'192.168.100.42'], posts=[], sockets=[]
long clock=1751371200000L
def sw=[in_mode:'detached',initial_state:'off',auto_on:false,auto_off:true,auto_off_delay:1]
def cfg=['switch:0':sw,'input:0':[type:'switch',enable:true]]
def reed=[state:true], relay=[output:false]
boolean lost=false
def ctx=new Binding([
    device:[id:9,displayName:'Controller',currentValue:{ values[it] }],
    metadata:{ c -> },state:[:],settings:prefs,now:{ clock },
    location:[timeZone:TimeZone.getTimeZone('UTC')],
    sendEvent:{ e -> values[e.name]=e.value },
    unschedule:{ k=null -> if(k) jobs.remove(k) else jobs.clear() },
    runIn:{ delay,k,o -> jobs[k]=delay },
    log:[info:{},warn:{},debug:{}],
    interfaces:[webSocket:[connect:{ url -> sockets << url },close:{},sendMessage:{ msg -> }]],
    httpGet:{ req, cb ->
        assert req.uri.toString().tokenize('/').last() in ['Shelly.GetStatus','Shelly.GetConfig']
        cb([status:200,data:req.uri.toString().endsWith('GetConfig') ? cfg : ['input:0':reed,'switch:0':relay]])
    },
    httpPost:{ req,cb ->
        posts << req.body
        assert req.body==[id:7,method:'Switch.Set',params:[id:0,on:true,toggle_after:1]]
        if(lost) throw new IOException()
        cb([status:200,data:[id:7,result:[was_on:false]]])
    }
])
def d=new GroovyShell(ctx).parse(new File('builds/drivers/garage-controller.groovy').text)
d.run()
d.initialize()
assert values.door=='unknown' && values.configurationStatus.contains('select reed')
prefs.enableControl=true
d.confirmFullyClosed()
d.open()
assert posts.empty
prefs.enableControl=false
prefs.reedPosition='closed'
sockets.clear()
d.updated()
assert values.door=='closed' && values.configurationStatus=='verified' && sockets.size()==1
d.confirmFullyClosed()
d.open()
assert posts.empty && values.controlStatus=='disabled'
d.webSocketStatus('status: open')
d.parse('{"id":1,"result":{"input:0":{"state":true}}}')
assert jobs.socketWatch==60
d.socketWatch()
assert jobs.socketWatch==10
d.socketWatch()
assert sockets.size()==2
prefs.enableControl=true
d.updated()
d.open()
d.confirmFullyClosed()
d.close()
d.confirmFullyClosed()
clock+=16000
d.toggle()
d.confirmFullyClosed()
sw.auto_off=false
d.open()
assert posts.empty && values.configurationStatus.contains('auto-off')
sw.auto_off=true
d.confirmFullyClosed()
relay.output=true
d.open()
relay.output=false
d.confirmFullyClosed()
reed.state=null
d.open()
assert posts.empty && values.door=='unknown'
reed.state=true
d.confirmFullyClosed()
d.open()
assert posts.size()==1 && values.door=='opening'
d.confirmFullyClosed()
d.open()
assert posts.size()==1
reed.state=false
d.refresh()
assert values.door=='opening' && values.doorPosition=='not closed'
clock+=46000
d.confirmFullyOpen()
d.close()
assert values.door=='closing'
clock+=46000
d.finishTravel()
assert values.door=='unknown' && posts.size()==2
d.confirmFullyOpen()
d.push(1)
assert values.pushed==1 && posts.size()==3
reed.state=true
d.refresh()
assert values.door=='closed'
clock+=46000
lost=true
d.confirmFullyClosed()
d.toggle()
assert values.door=='unknown' && posts.size()==4
d.initialize()
d.confirmFullyClosed()
d.open()
assert posts.size()==4
// Fully open limit, normal input polarity. On cannot prove closure.
clock+=46000
lost=false
prefs.reedPosition='open'
d.updated()
assert values.door=='unknown' && values.doorPosition=='not open'
d.confirmFullyClosed()
d.open()
assert jobs.finishTravel==16
clock+=11000
reed.state=false
d.refresh()
assert values.door=='open' && values.commandResult=='open limit confirmed'
clock+=35000
d.confirmFullyOpen()
d.close()
d.refresh()
assert values.door=='closing'
reed.state=true
clock+=300
d.refresh()
assert values.door=='closing' && values.doorPosition=='not open'
clock+=9000
reed.state=false
d.webSocketStatus('status: open')
d.parse('{"method":"NotifyStatus","params":{"input:0":{"state":false}}}')
assert values.door=='open' && values.commandResult.contains('returned')
assert !jobs.finishTravel && posts.size()==6
d.confirmFullyOpen()
d.close()
assert posts.size()==6
clock+=46000
d.confirmFullyOpen()
d.close()
reed.state=true
clock+=16000
d.finishTravel()
assert values.door=='unknown' && values.commandResult.contains('closed unconfirmed')
clock+=5000
reed.state=false
d.refresh()
assert values.door=='open' && values.commandResult.contains('returned')
assert posts.size()==7
clock+=46000
prefs.closeSeconds=52
prefs.bufferSeconds=8
d.confirmFullyOpen()
d.close()
assert jobs.finishTravel==60
reed.state=true
clock+=61000
d.finishTravel()
d.initialize()
assert values.door=='unknown' && values.doorPosition=='not open'
prefs.invertDoor=true
d.updated()
assert values.door=='open'
d.uninstalled()
assert jobs.isEmpty()
