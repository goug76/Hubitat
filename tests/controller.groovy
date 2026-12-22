def values=[:], jobs=[:], prefs=[ipAddress:'192.168.100.42'], posts=[], sockets=[]
long clock=1751371200000L
def sw=[in_mode:'detached',initial_state:'off',auto_on:false,auto_off:true,auto_off_delay:1]
def cfg=['switch:0':sw,'input:0':[type:'switch',enable:true]]
def reed=[state:true], relay=[output:false]
boolean lost=false
def events=[]
def ctx=new Binding([
    device:[id:9,displayName:'Controller',currentValue:{ values[it] }],
    metadata:{ c -> },state:[:],settings:prefs,now:{ clock },
    location:[timeZone:TimeZone.getTimeZone('UTC')],
    sendEvent:{ e -> events << e.name; values[e.name]=e.value },
    unschedule:{ k=null -> if(k) jobs.remove(k) else jobs.clear() },
    runIn:{ delay,k,o -> jobs[k]=delay },
    log:[info:{},warn:{},debug:{}],
    interfaces:[webSocket:[connect:{ url -> sockets << url },close:{},sendMessage:{ msg -> }]],
    httpGet:{ req, cb ->
        assert req.uri.toString().tokenize('/').last() in ['Shelly.GetStatus','Shelly.GetConfig','Shelly.GetDeviceInfo']
        if(req.uri.toString().endsWith('Shelly.GetDeviceInfo')) return cb([status:200,data:[ver:'test-fw']])
        cb([status:200,data:req.uri.toString().endsWith('GetConfig') ? cfg : ['input:0':reed,'switch:0':relay,wifi:[rssi:-58],sys:[uptime:90061]]])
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
assert jobs.socketWatch==60 && values.webSocketStatus=='connected'
assert values.positionConfidence=='confirmed' && values.estimatedDoorPosition=='closed'
assert values.firmwareVersion=='test-fw' && values.rssi==-58 && values.uptime=='1 day, 1 hour, 1 minute, 1 second'
d.webSocketStatus('status: closing')
assert values.webSocketStatus=='disconnected'
d.parse('{"method":"NotifyStatus","params":{"switch:0":{"output":false}}}')
assert values.webSocketStatus=='disconnected'
d.parse('{"method":"NotifyStatus","params":{"input:0":{"state":true}}}')
assert values.webSocketStatus=='connected' && jobs.socketWatch==60
events.clear()
clock+=60000
d.poll()
assert !events.intersect(['door','doorPosition','httpReports','socketReports','lastReport','estimatedDoorPosition'])
d.resetStatistics()
assert values.httpReports==0 && values.socketReports==0 && values.httpCorrections==0
d.refresh()
assert values.httpReports==1 && values.socketReports==0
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
clock+=16000
d.finishTravel()
assert values.door=='unknown' && values.estimatedDoorPosition=='open' && values.positionConfidence=='estimated'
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
assert values.positionConfidence=='unverified'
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
assert jobs.finishTravel==16 && values.estimatedDoorPosition=='opening' && values.positionConfidence=='estimated'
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
clock+=300
d.refresh()
clock+=15700
d.finishTravel()
assert values.estimatedDoorPosition=='closed' && values.positionConfidence=='estimated'
assert values.door=='unknown' && values.commandResult.contains('closed unconfirmed')
clock+=5000
reed.state=false
d.refresh()
assert values.door=='open' && values.commandResult.contains('returned')
assert values.estimatedDoorPosition=='open' && values.positionConfidence=='confirmed'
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
assert values.positionConfidence=='unverified' // No observed departure before timeout.
d.initialize()
assert values.door=='unknown' && values.doorPosition=='not open'
prefs.invertDoor=true
d.updated()
assert values.door=='open'
// Run additional cases with inverted wiring and custom travel times.
prefs.closeSeconds=11
prefs.bufferSeconds=5
// Model a normal close with a 16-second timeout.
def closeCycle = {
    clock+=46000
    reed.state=true
    d.refresh()
    d.confirmFullyOpen()
    d.close()
    clock+=500
    reed.state=false
    d.refresh()
    clock+=15500
    d.finishTravel()
    assert values.estimatedDoorPosition=='closed' && values.door=='unknown'
}
closeCycle()
d.initialize()
assert values.estimatedDoorPosition=='unknown' && values.positionConfidence=='unverified'
closeCycle()
reed.state=null
d.refresh()
assert values.estimatedDoorPosition=='unknown' && values.positionConfidence=='unverified'
closeCycle()
clock+=300000
d.expireEstimate()
assert values.estimatedDoorPosition=='unknown' && values.positionConfidence=='unverified'
prefs.enableLiveEvents=false
d.updated()
d.parse('{"method":"NotifyStatus","params":{"input:0":{"state":true}}}')
assert values.webSocketStatus=='disabled' && values.door=='unknown'
d.uninstalled()
assert jobs.isEmpty()
