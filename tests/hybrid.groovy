long clock=100000L
def values=[:], memory=[:], prefs=[autoOff:5], jobs=[:], messages=[], sent=[], events=[]
boolean staleFlag=false, connected=false, fail=false, immediate=false
int attempts=0
def virtual=[displayName:'Good Night',getDeviceNetworkId:{'test'},currentValue:{ values[it] }]
def ctx=new Binding([
    device:virtual, metadata:{ c -> },state:memory,settings:prefs,now:{ clock },
    location:[hub:[name:'Test Hub']],
    sendEvent:{ e -> values[e.name]=e.value; events << e.name },
    unschedule:{ k=null -> if(k) jobs.remove(k) else jobs.clear() },
    runIn:{ delay,k,o -> jobs[k]=delay },
    log:['info','debug','warn','error'].collectEntries { level -> [(level):{ m -> messages << m.toString() }] },
    interfaces:[mqtt:[
        isConnected:{ connected && !staleFlag },
        connect:{ host,id,user,pw ->
            attempts++
            assert host=='tcp://broker.test:1883' && id=='test_hub_test'
            if(fail) throw new IOException('private-value')
            connected=immediate
        },
        disconnect:{ connected=false },
        publish:{ topic,body,qos,retain ->
            assert connected && qos==2 && !retain
            sent << [topic,body]
        }
    ]]
])
def load={ new GroovyShell(ctx).parse(new File('builds/drivers/hybrid-contact-switch.groovy').text) }
def d=load()
d.run()
d.installed()
assert values.switch=='off' && values.contact=='closed' && values.mqttStatus=='disabled'
assert values.mqttTopic=='cmnd/good_night'
d.on()
assert values.switch=='on' && values.contact=='open' && jobs.autoOffDue==5
clock+=2000
d.updated()
assert jobs.autoOffDue==3 && values.switch=='on'
events.clear()
d.on()
assert events.empty && jobs.autoOffDue==5
clock+=3000
d.autoOffDue()
assert jobs.autoOffDue==2 && values.contact=='open'
d=load()
d.initialize()
clock+=2000
d.autoOffDue()
assert values.contact=='closed' && values.switch=='off' && !jobs.autoOffDue
d.on()
d.off()
d.autoOffDue()
assert !jobs.autoOffDue && attempts==0
prefs.autoOff=0
d.on()
values.contact='closed'
d.refresh()
assert values.contact=='open' && !jobs.autoOffDue
prefs.putAll([mqttEnabled:true,mqttBroker:'broker.test:1883',mqttPassword:'private-value'])
d.updated()
assert attempts==0 && values.switch=='on'
d.sendMqttOff()
d.sendMqttOn()
assert attempts==1 && values.mqttStatus=='connecting' && sent.empty && values.switch=='on'
connected=true
d.mqttClientStatus('Status: Connection succeeded')
d.mqttClientStatus('Status: Connection succeeded')
assert sent==[['cmnd/good_night','off'],['cmnd/good_night','on']]
prefs.autoOff=2
d.on()
clock+=2000
d.autoOffDue()
assert sent*.last()==['off','on','on','off'] && values.contact=='closed'
clock+=15000
d.glMqttIdle()
assert !connected && values.mqttStatus=='idle'
d.sendMqttOn()
clock+=11000
d.glMqttTimeout()
connected=true
d.mqttClientStatus('Status: Connection succeeded')
assert sent.size()==4 && !connected
fail=true
d.on()
assert values.mqttStatus=='connection failed' && values.contact=='open' && jobs.autoOffDue==2
assert !messages.join().contains('private-value') && !memory.toString().contains('private-value')
clock+=3000
d.initialize()
assert values.contact=='closed' && sent.size()==4
fail=false
immediate=true
prefs.topicOverride='test/hybrid'
d.updated()
d.sendMqttOn()
assert sent.last()==['test/hybrid','on'] && values.switch=='off'
prefs.topicOverride='invalid/#'
d.sendMqttOff()
assert sent.size()==5 && values.mqttStatus=='invalid topic'
// Delayed readiness without callback: publish once, even after duplicate callbacks.
prefs.topicOverride='test/hybrid'
immediate=false
d.updated()
d.sendMqttOn()
assert jobs.glMqttTimeout==1
clock+=1000
d.glMqttTimeout()
assert sent.size()==5
connected=true
clock+=1000
d.glMqttTimeout()
d.mqttClientStatus('Status: Connection succeeded')
d.glMqttTimeout()
assert sent.size()==6 && !jobs.glMqttTimeout && values.mqttStatus=='submitted'
// Callback before flag visibility, with auto-off queued behind on.
d.initialize()
staleFlag=true
d.on()
clock+=2000
d.autoOffDue()
connected=true
d.mqttClientStatus('Status: Connection succeeded')
d.mqttClientStatus('Status: Connection succeeded')
staleFlag=false
assert sent[-2..-1]*.last()==['on','off'] && sent.size()==8
assert values.switch=='off' && !jobs.glMqttTimeout
d.initialize()
d.sendMqttOn()
d.mqttClientStatus('Error: Not authorized private-value')
assert values.mqttStatus=='authentication rejected' && !messages.join().contains('private-value')
assert !jobs.glMqttTimeout && !memory.glMqttPending
d.sendMqttOn()
clock+=10001
connected=true
d.glMqttTimeout()
assert sent.size()==8 && values.mqttStatus=='connection timeout'
d.uninstalled()
assert jobs.isEmpty() && !connected
