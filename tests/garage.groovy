def values=[:], jobs=[:], prefs=[ipAddress:'192.168.100.42'], sent=[]
def reply=['input:0':[state:true]]
long clock = 1751371200000L
def ctx=new Binding([
    device:[id:8,displayName:'Monitor',currentValue:{ values[it] }],
    metadata:{ c -> },state:[:],settings:prefs,now:{ clock },
    location:[timeZone:TimeZone.getTimeZone('UTC')],
    sendEvent:{ e -> values[e.name]=e.value },
    unschedule:{ k=null -> if(k) jobs.remove(k) else jobs.clear() },
    runIn:{ delay,k,o -> jobs[k]=delay },
    log:[info:{},warn:{},debug:{}],
    interfaces:[webSocket:[connect:{ url -> },close:{},sendMessage:{ msg -> sent << msg }]],
    httpGet:{ req, cb ->
        assert req.uri.toString()=='http://192.168.100.42/rpc/Shelly.GetStatus'
        if (!reply) throw new IOException()
        cb([status:200,data:reply])
    }
])
def d=new GroovyShell(ctx).parse(new File('builds/drivers/garage-monitor.groovy').text)
d.run()
assert !d.glShellyHost(null)
assert !d.glShellyHost('192.168.1.999')
assert !d.glShellyHost('192.168.1.1/path')
d.initialize()
assert values.contact=='closed' && jobs.poll==60
assert values.doorPosition=='closed' && values.lastContactChange=='None yet'
clock+=2000
d.webSocketStatus('status: open')
assert sent.size()==1 && sent.first().contains('Shelly.GetStatus')
d.parse('{"method":"NotifyStatus","params":{"input:0":{"state":false}}}')
assert values.contact=='open' && values.reportSource=='WebSocket'
assert values.doorPosition=='not closed'
def change=values.lastContactChange
assert change==values.lastWebSocketReport
clock+=5000
reply=['input:0':[state:false]]
d.refresh()
assert values.reportSource=='HTTP' && values.lastContactChangeSource=='WebSocket'
assert values.lastContactChange==change && values.lastHttpReport!=change
d.expireReport()
assert jobs.expireReport==75
clock+=76000
d.expireReport()
assert values.doorPosition=='unknown' && values.reportStatus=='stale'
d.initialize()
assert values.doorPosition=='not closed' && values.lastContactChange==change
d.webSocketStatus('status: open')
reply=null
d.poll()
reply=['input:0':[state:'false']]
d.refresh()
d.refresh()
d.parse('bad')
d.parse('{"method":"NotifyStatus","params":{"switch:0":{"output":false}}}')
assert values.healthStatus=='offline' && values.contact=='open' && values.reportStatus=='stale'
reply=['input:0':[state:true]]
d.poll()
assert values.contact=='closed' && values.healthStatus=='online'
assert values.doorPosition=='closed' && values.lastContactChangeSource=='HTTP'
prefs.invertDoor=true
prefs.enableLiveEvents=false
d.updated()
assert values.contact=='open'
assert values.lastContactChange=='None yet'
d.uninstalled()
assert jobs.isEmpty()
