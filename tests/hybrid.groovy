long clock=100000L
def values=[:], memory=[:], prefs=[autoOff:5], jobs=[:], messages=[], sent=[], events=[]
boolean connected=false, fail=false, reject=false
def trace=[]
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
        isConnected:{ throw new AssertionError() },
        connect:{ host,id,user,pw ->
            trace << 'connect'
            attempts++
            assert user=='tester' && pw=='private-value'
            assert host=='tcp://broker.test:1883' && id=='test_hub_test'
            if(fail) throw new IOException('private-value')
            connected=true; return null
        },
        disconnect:{ trace << 'disconnect'; connected=false },
        publish:{ topic,body,qos,retain ->
            assert connected && qos==2 && !retain
            trace << 'publish'
            if(reject) throw new IOException('private-value')
            sent << [topic,body]
            return null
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

prefs.putAll([mqttEnabled:true,mqttBroker:'broker.test:1883',mqttUsername:'tester',mqttPassword:'private-value',debugEnabled:true])
memory.glMqttPending=[[topic:'old',payload:'on']]
jobs.glMqttTimeout=1
d.updated()
assert attempts==0 && !memory.glMqttPending && !jobs.glMqttTimeout
trace.clear()
// No callback or isConnected flag available. Both commands must still submit.
d.sendMqttOff()
d.sendMqttOn()
assert trace==['connect','publish','disconnect']*2
assert sent==[['cmnd/good_night','off'],['cmnd/good_night','on']]
assert values.mqttStatus=='submitted' && !connected && values.switch=='on'
d.mqttClientStatus('Status: Connection succeeded')
d.mqttClientStatus('Error: Not authorized private-value')
assert sent.size()==2 && messages.any{it.contains('authentication rejected')}
prefs.autoOff=2
prefs.topicOverride='test/hybrid'
d.on()
clock+=2000
d.autoOffDue()
assert sent[-2..-1]==[['test/hybrid','on'],['test/hybrid','off']] && values.contact=='closed'
fail=true
d.on()
assert values.mqttStatus=='connection failed' && values.contact=='open' && jobs.autoOffDue==2
fail=false
reject=true
clock+=2000
d.autoOffDue()
assert values.mqttStatus=='publish failed' && values.contact=='closed' && !connected
assert !messages.join().contains('private-value') && !memory.toString().contains('private-value')
assert sent.size()==4 && trace.last()=='disconnect'
prefs.topicOverride='invalid/#'
d.sendMqttOff()
assert values.mqttStatus=='invalid topic' && attempts==6
reject=false
prefs.topicOverride='test/hybrid'
prefs.autoOff=5
['all':['on','off','off'], 'on':['on'], 'off':['off','off'],
 'manual':[], 'explicit':['on','off']].each { mode, expected ->
    prefs.mqttMode=mode
    sent.clear()
    d.updated()
    d.on()
    assert values.switch=='on' && values.contact=='open' && jobs.autoOffDue==5
    clock+=5000
    d.autoOffDue()
    assert values.switch=='off' && values.contact=='closed'
    if (mode=='explicit') assert sent*.last()==['on']
    d.off()
    assert sent*.last()==expected
    d.sendMqttOn()
    assert values.switch=='off' && values.contact=='closed' && !jobs.autoOffDue
    d.sendMqttOff()
    assert sent*.last()==expected+['on','off']
}
prefs.mqttEnabled=false
prefs.mqttMode='all'
sent.clear()
d.updated()
d.on()
d.sendMqttOff()
assert values.contact=='open' && jobs.autoOffDue==5
d.off()
d.sendMqttOn()
assert !sent && values.contact=='closed'
d.uninstalled()
assert jobs.isEmpty() && !connected
