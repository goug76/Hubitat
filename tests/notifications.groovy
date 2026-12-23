long clock=100000L
def values=[:], memory=[:], prefs=[debugEnabled:true,infoEnabled:true], jobs=[:], messages=[], sent=[], events=[]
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
def load={ new GroovyShell(ctx).parse(new File('builds/drivers/mqtt-notifications.groovy').text) }
def d=load()
d.run()
d.installed()
d.deviceNotification('disabled')
assert attempts==0 && values.mqttStatus=='disabled' && values.driverVersion=='1.0.0'
prefs.putAll([mqttEnabled:true,mqttUsername:'tester',mqttPassword:'private-value'])
d.updated()
assert values.mqttStatus=='invalid broker'
prefs.mqttBroker='broker.test:1883'
[null,'','test/#','test/+','test\n'].each { topic ->
    prefs.mqttTopic=topic
    d.updated()
    assert values.mqttStatus=='invalid topic'
    d.deviceNotification('blocked')
    assert values.mqttStatus=='invalid topic'
}
prefs.mqttTopic='test/Notify'
d.updated()
assert values.mqttStatus=='idle'
[null,'','  '].each { d.deviceNotification(it); assert values.mqttStatus=='empty message' }
assert attempts==0
String body='  Private test — 70°F\n"Check garage door"  '
trace.clear()
2.times { d.deviceNotification(body) }
assert sent==[['test/Notify',body]]*2 && values.mqttStatus=='submitted'
assert trace==['connect','publish','disconnect']*2
fail=true
d.deviceNotification(body)
assert values.mqttStatus=='connection failed' && !connected
fail=false
reject=true
d.deviceNotification(body)
assert values.mqttStatus=='publish failed' && !connected
d.mqttClientStatus('Error: not authorized private-value')
d.initialize()
assert attempts==4 && sent.size()==2
assert ![messages,memory,values].toString().contains('Private test')
assert ![messages,memory,values].toString().contains('private-value')
assert values.notificationsSubmitted==2 && values.notificationsFailed==7 && values.notificationsSkipped==4
reject=false
prefs.payloadFormat='json'
d.updated()
assert values.notificationsSubmitted==2 && sent.size()==2
d.deviceNotification(body)
def parsed=new groovy.json.JsonSlurper().parseText(sent.last()[1])
assert parsed==[message:body,timestamp:clock]
assert sent.last()[0]=='test/Notify' && values.notificationsSubmitted==3
assert ![messages,memory,values].toString().contains('Private test')
d.resetStatistics()
assert values.notificationsSubmitted==0 && values.notificationsFailed==0 && values.notificationsSkipped==0
assert values.mqttStatus=='submitted' && sent.size()==3 && attempts==5
prefs.payloadFormat='text'
d.initialize()
d.deviceNotification(body)
assert sent.last()==['test/Notify',body] && values.notificationsSubmitted==1
messages.clear()
fail=true
def countLog={ phrase -> messages.count { it.contains(phrase) } }
3.times { d.deviceNotification(body) }
assert values.notificationsFailed==3 && countLog('MQTT connect failed')==1
clock+=59999L
d.initialize()
d.deviceNotification(body)
assert countLog('MQTT connect failed')==1
clock++
d.deviceNotification(body)
assert countLog('MQTT connect failed')==2 && values.notificationsFailed==5
2.times { d.mqttClientStatus('Error: not authorized private-value') }
assert countLog('callback reported authentication rejected')==1
assert countLog('submission recovered')==0
fail=false
2.times { d.deviceNotification(body) }
assert countLog('submission recovered')==1 && sent.size()==6
fail=true
d.deviceNotification(body)
assert countLog('MQTT connect failed')==3 && values.notificationsFailed==6
assert ![memory,messages].toString().contains('private-value')
d.uninstalled()
assert jobs.isEmpty() && !connected
