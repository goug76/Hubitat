def values=[:], jobs=[:], prefs=[ipAddress:'192.168.100.42'], sent=[]
def reply=['input:0':[state:true]]
def ctx=new Binding([
    device:[id:8,displayName:'Monitor',currentValue:{ values[it] }],
    metadata:{ c -> },state:[:],settings:prefs,now:{ 1751371200000L },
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
d.webSocketStatus('status: open')
assert sent.size()==1 && sent.first().contains('Shelly.GetStatus')
d.parse('{"method":"NotifyStatus","params":{"input:0":{"state":false}}}')
assert values.contact=='open' && values.reportSource=='WebSocket'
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
prefs.invertDoor=true
prefs.enableLiveEvents=false
d.updated()
assert values.contact=='open'
d.uninstalled()
assert jobs.isEmpty()
