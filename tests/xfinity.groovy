long clock=1704067200000L
def jobs=[:]
def values=[:], sent=[], frames=[], prefs=[:], events=[]
def reports=[volts:[clusterInt:1,attrInt:32,value:'1B'], cold:[clusterInt:1026,attrInt:0,value:'FF38'],
             invalid:[clusterInt:1026,attrInt:0,value:'8000'], missing:[clusterInt:1,attrInt:32,value:'FF'],
             closed:[clusterInt:1280,attrInt:2,value:'0000'], bad:[clusterInt:1280,attrInt:2,value:'xx']]
def ctx=new Binding([device:[displayName:'Front Door',deviceNetworkId:'1234',zigbeeId:'test',
    currentValue:{ values[it] },getDeviceNetworkId:{'1234'}],settings:prefs,state:[:],
    location:[temperatureScale:'F',hub:[name:'Hub'],timeZone:TimeZone.getTimeZone('UTC')],
    now:{ clock }, runIn:{s,k,o-> jobs[k]=s}, unschedule:{ k=null -> if(k) jobs.remove(k) else jobs.clear() },metadata:{ c -> },
    sendEvent:{ e -> values[e.name]=e.value; events << e.name },sendHubCommand:{ frames << it.commands },
    log:[info:{m->},warn:{m->},debug:{m->}],
    interfaces:[mqtt:[disconnect:{},connect:{a,b,c,d->true},publish:{a,b,c,d->sent << [a,b,c,d];true}]],
    zigbee:[parseZoneStatus:{[alarm1:true,tamper:true]},parseDescriptionAsMap:{reports[it]},
            readAttribute:{c,a->[[c,a]]},configureReporting:{c,a,t,min,max,delta->[[c,a,t,min,max,delta]]},
            enrollResponse:{delay->['enroll']} ]])
def shell=new GroovyShell(ctx)
shell.evaluate('package hubitat.device; class HubMultiAction { List commands; HubMultiAction(List c,p){commands=c} }; enum Protocol { ZIGBEE }; return null')
def d=shell.parse(new File('builds/drivers/xfinity-contact.groovy').text)
d.run()
d.installed()
assert values.lastSeen=='Never' && values.healthStatus=='unknown' && values.batteryStatus=='unknown'
assert values.driverVersion=='1.0.0' && !values.contact && values.mqttStatus=='disabled'
assert frames[0].contains([1026,0,41,0,65535,10])
assert frames[0].contains([1,32,32,0,43200,1])
assert frames[0].contains([1280,2,25,0,3600,null])
assert frames[0].contains([1280,0])
d.parse('enroll request')
assert frames.last()==['enroll']
d.parse('zone status')
assert values.contact=='open' && values.tamper=='detected' && !sent
prefs.putAll([mqttEnabled:true,mqttBroker:'broker.test:1883',tempOffset:0.5,tempInterval:15])
d.updated()
assert frames.last().contains([1026,0,41,0,900,10])
d.parse('closed')
d.parse('closed')
assert values.contact=='closed' && values.tamper=='clear'
assert sent.size()==2 && sent[0]==['stat/front_door/contact/','closed',2,true]
d.parse('volts')
assert values.battery==57 && values.batteryVoltage==2.7
d.parse('cold')
assert values.temperature==28.9
ctx.location.temperatureScale='C'
d.parse('cold')
assert values.temperature==-1.5
def before=events.size()
['bad','invalid','missing','unknown'].each { d.parse(it) }
assert events.size()==before
d.resetBatteryReplacedDate()
assert values.batteryLastReplaced=='2024-01-01'
d.initialize()
assert values.contact=='closed' && values.battery==57
prefs.mqttEnabled=false
def frameCount=frames.size()
d.parse('zone status 0x0021 -- extended status 0x00')
assert values.contact=='open' && values.tamper=='clear'
d.parse('zone report 0x0024')
assert values.contact=='closed' && values.tamper=='detected'
reports.live=[clusterId:'0500',isClusterSpecific:true,command:'00',direction:'01',data:['25','00','00','01','00','00']]
d.parse('live')
assert values.contact=='open' && values.tamper=='detected'
reports.live.direction='00'
reports.live.data=['00','00','00']
d.parse('live')
assert values.contact=='open' && values.tamper=='detected'
d.parse('zone status 0x0020')
assert values.contact=='closed' && values.tamper=='clear'
assert frames.size()==frameCount
assert jobs.checkInactivity==3600 && values.healthStatus=='online' && values.batteryStatus=='normal'
prefs.mqttEnabled=true
sent.clear()
def last=values.lastSeen
clock+=86400000L
d.parse('bad')
d.checkInactivity()
assert values.healthStatus=='offline' && values.lastSeen==last
assert sent==[['stat/front_door/healthStatus/','offline',2,true]]
d.initialize()
d.checkInactivity()
assert sent.size()==1 && frames.size()==frameCount
d.parse('zone status 0x0020')
assert values.lastSeen!=last && values.healthStatus=='online'
assert sent.size()==2 && sent.last()[1]=='online'
prefs.mqttRetain=false
prefs.lowBatteryPct=57
prefs.checkMinutes=5
d.initialize()
assert jobs.checkInactivity==300 && values.batteryStatus=='low'
assert sent.last()==['stat/front_door/batteryStatus/','low',2,false]
prefs.healthEnabled=false
d.initialize()
assert !jobs.checkInactivity && values.healthStatus=='disabled'
clock+=10000L
reports.volts.value='1E'
d.parse('volts')
assert values.batteryStatus=='normal' && values.healthStatus=='disabled'
prefs.healthEnabled=true
d.initialize()
assert values.healthStatus=='online' && frames.size()==frameCount
d.uninstalled()
assert !jobs
