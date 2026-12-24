// Goug Labs LG NetCast Diagnostics 0.3.3 | MIT
// Standalone virtual test device. Adaptive polling. Power off is inferred from loss of service.
metadata {
    definition(name:'Goug Labs LG NetCast Diagnostics', namespace:'gouglabs', author:'John Goughenour') {
        capability 'Refresh'
        capability 'Initialize'
        attribute 'driverVersion','string'
        attribute 'diagnosticStatus','string'
        attribute 'volume','number'
        attribute 'mute','string'
        attribute 'inputSource','string'
        attribute 'inputLabel','string'
        attribute 'uiContext','string'
        attribute 'powerStatus','string'
        attribute 'connectionStatus','string'
        attribute 'pairingStatus','string'
        attribute 'consecutiveFailures','number'
        attribute 'lastPairResult','string'
        attribute 'lastSeen','string'
        attribute 'channel','string'
        attribute 'majorChannel','string'
        attribute 'minorChannel','string'
        attribute 'channelName','string'
        attribute 'currentProgram','string'
        attribute 'inputSourceIndex','string'
        attribute 'inputSourceType','string'
        command 'up'
        command 'down'
        command 'left'
        command 'right'
        command 'ok'
        command 'home'
        command 'back'
        command 'exitMenu'
        command 'channelUp'
        command 'channelDown'
        command 'play'
        command 'pause'
        command 'stop'
        command 'fastForward'
        command 'rewind'
        command 'powerOff'
        command 'wakeOnLan'
        command 'sendRemoteKey', [[name:'LG decimal key code', type:'NUMBER']]
        attribute 'eventsReceived','number'
        attribute 'duplicateEvents','number'
        attribute 'lastEvent','string'
        attribute 'lastEventTime','string'
        attribute 'callbackStatus','string'
        command 'resetEventStats'
        command 'showKey'
        command 'pairTV'
        command 'volumeUp'
        command 'volumeDown'
        command 'mute'
        command 'unmute'
    }
    preferences {
        input name:'enableWake', type:'bool', title:'Enable experimental Wake-on-LAN', defaultValue:false
        input name:'wakeMac', type:'text', title:'TV network adapter MAC address (optional)'
        input name:'udapEvents', type:'bool', title:'Receive UDAP events (use TV MAC as network ID, then Pair TV)', defaultValue:false
        input name:'tvIp', type:'text', title:'TV LAN IPv4 address', required:true
        input name:'tvPort', type:'number', title:'TV UDAP port', defaultValue:8080, range:'1..65535'
        input name:'tvKey', type:'password', title:'Six-digit TV pairing code'
        input name:'pollEnabled', type:'bool', title:'Automatic polling', defaultValue:true
        input name:'activeSeconds', type:'number', title:'Active interval (seconds)', range:'15..3600', defaultValue:30
        input name:'standbySeconds', type:'number', title:'Disconnected interval (seconds)', range:'30..86400', defaultValue:60
        input name:'failureLimit', type:'number', title:'Misses before disconnected', range:'1..10', defaultValue:3
        input name:'inferOff', type:'bool', title:'Infer power off after repeated missed responses', defaultValue:true
        input name:'autoPair', type:'bool', title:'Recover automatically on HTTP 401', defaultValue:true
    }
}

// UDP discovery is not needed here. The TV posts to the port in UDAP hello.
private boolean eventRouteReady(){
    String dni=device.deviceNetworkId?.toString() ?: ''
    return settings.udapEvents==true && (dni ==~ /[0-9A-F]{12}/)
}
def resetEventStats(){
    state.received=0
    state.duplicates=0
    state.lastSignature=null
    state.lastEventMs=null
    emitValue('eventsReceived',0)
    emitValue('duplicateEvents',0)
    emitValue('lastEvent','None')
    emitValue('lastEventTime','Never')
}
void parse(String description){
    if(!eventRouteReady() || !description || description.size()>65536) return
    try {
        Map msg=parseLanMessage(description)
        String ip=settings.tvIp?.trim()
        if(!ip) return
        String hex=ip.tokenize('.').collect{ Integer.toHexString(it.toInteger()).padLeft(2,'0') }.join('').toUpperCase()
        String src=msg.ip?.toString()?.toUpperCase()
        if(src!=ip && src!=hex) return
        if(msg.mac && msg.mac.toString().replaceAll(/[:-]/,'').toUpperCase()!=device.deviceNetworkId) return
        String body=msg.body?.toString()?.trim()
        if(!body || body.size()>32768 || body.toUpperCase().contains('<!DOCTYPE')) return
        def root=new XmlSlurper().parseText(body)
        if(root.name()!='envelope' || root.api.size()!=1) return
        def api=root.api
        String name=api.name.text().trim()
        String kind=api.@type.text()
        if(kind=='pairing'){
            if(name!='byebye') return
        } else if(kind!='event' || !(name ==~ /[A-Za-z][A-Za-z0-9_]{0,63}/)) return
        long time=now()
        state.received=(state.received ?: 0)+1
        emitValue('eventsReceived',state.received)
        String signature=name+'|'+api.inputSourceIdx.text().take(10)
        if(state.lastSignature==signature && time-(state.lastEventMs ?: 0L)<1000L){
            state.duplicates=(state.duplicates ?: 0)+1
            emitValue('duplicateEvents',state.duplicates)
            return
        }
        state.lastSignature=signature
        state.lastEventMs=time
        emitValue('lastEvent',name)
        emitValue('lastEventTime',new Date(time).format('yyyy-MM-dd HH:mm:ss',location.timeZone))
        if(name in ['byebye','inputSourceChanged','ChannelChanged']){
            if(name=='byebye') state.shutdownChecks=Math.min(3,(settings.failureLimit ?: 3) as int)
            state.eventDue=time+(state.shutdownChecks ? 2000L : 400L)
            scheduleEventCheck()
        }
    } catch(Exception ignored){ log.warn 'NetCast ignored an unreadable TV callback' }
}
// A callback is a hint only. Let active controls finish before reading the TV.
private void scheduleEventCheck(){
    if(!state.eventDue || state.token || state.locked || !eventRouteReady()) return
    int ms=Math.max(100L,(state.eventDue as long)-now()) as int
    runInMillis(ms,'eventCheck')
}
def eventCheck(){
    if(!state.eventDue || state.token || state.locked || !eventRouteReady()) return
    if(now()<state.eventDue){ scheduleEventCheck(); return }
    state.eventDue=null
    beginTest('refresh',true)
}

def installed(){ initialize() }
def updated(){ initialize() }
def initialize(){
    unschedule()
    state.buttons=[]
    state.token = null
    sendEvent(name:'driverVersion',value:'0.3.3')
    state.eventDue=null
    state.shutdownChecks=0
    if(state.received==null) resetEventStats()
    emitValue('callbackStatus',settings.udapEvents!=true ? 'Disabled' : eventRouteReady() ? 'Run Pair TV' : 'Set network ID to uppercase TV MAC')
    state.locked = false
    state.retryAfter = 0L
    state.waitForRetry=false
    state.failures = 0
    state.slow = false
    state.background = false
    emitValue('powerStatus','unknown')
    emitValue('connectionStatus','unknown')
    emitValue('pairingStatus','unknown')
    emitValue('consecutiveFailures',0)
    String target = "${settings.tvIp}:${settings.tvPort ?: 8080}"
    if(state.target!=target) state.lastContact=null
    state.target=target
    emitValue('lastSeen',state.lastContact ?: 'Never')
    emitValue('lastPairResult','No attempt since initialization')
    report('Ready')
    scheduleNext()
}
private void emitValue(String key, value){
    if(device.currentValue(key)?.toString()!=value.toString()) sendEvent(name:key,value:value)
}
private void scheduleNext(){
    scheduleEventCheck()
    if(settings.pollEnabled!=false && settings.tvIp && !state.locked){
        int seconds = state.slow ? (settings.standbySeconds ?: 60) as int : (settings.activeSeconds ?: 30) as int
        if(state.waitForRetry){
            long remaining=(state.retryAfter as long)-now()
            seconds=Math.max(1,Math.ceil(remaining/1000.0) as int)
        } else {
            seconds=Math.max(state.slow ? 30 : 15,seconds)
        }
        runIn(seconds,'pollTv')
    }
}
def pollTv(){
    if(!state.token && !state.locked && settings.pollEnabled!=false) beginTest('refresh',true)
}
private void report(String s){
    if(state.background && s.startsWith('Running')) return
    if(device.currentValue('diagnosticStatus')!=s){
        emitValue('diagnosticStatus',s)
        if(!state.background) log.info "NetCast diagnostics - ${s}"
    }
}
private void finish(String s){
    state.buttons=[]
    state.token = null
    unschedule()
    report(s)
    scheduleNext()
}
private void pairResult(String result){
    String mode=state.action=='pair' ? 'Manual' : 'Automatic'
    String msg="${mode} pairing - ${result}"
    sendEvent(name:'lastPairResult',value:msg,isStateChange:true)
    log.info "NetCast ${msg}"
}
private void missed(){
    if(state.step=='key' && state.action in ['shutdown','remote']){
        afterRemote('Key response missing - checking status without replay')
        return
    }
    if(state.step=='pair') pairResult('No response')

    state.failures=(state.failures ?: 0)+1
    state.slow=state.failures >= ((settings.failureLimit ?: 3) as int)
    emitValue('consecutiveFailures',state.failures)
    emitValue('connectionStatus',state.slow ? 'disconnected' : 'checking')
    if(state.slow){
        emitValue('powerStatus',settings.inferOff==false ? 'unknown' : 'off')
        emitValue('pairingStatus','unknown')
    }
    if(state.shutdownChecks){
        state.shutdownChecks=state.shutdownChecks-1
        if(state.shutdownChecks && !state.slow) state.eventDue=now()+3000L
        else state.shutdownChecks=0
    }
    finish(state.slow ? 'TV unreachable' : 'No response - checking')
}
private void reachable(){
    if(state.step=='audio' && !state.eventDue) state.shutdownChecks=0
    state.failures=0
    state.slow=false
    emitValue('consecutiveFailures',0)
    emitValue('connectionStatus','connected')
    state.lastContact=new Date(now() as long).format('yyyy-MM-dd HH:mm:ss',location.timeZone)
    emitValue('lastSeen',state.lastContact)
}
private void unauthorized(String step){
    emitValue('pairingStatus','unauthorized')
    emitValue('connectionStatus','unauthorized')
    emitValue('powerStatus','unknown')
    if(step in ['pair','show'] || state.attempted){
        state.locked=true
        finish('Authorization failed - check key and use Pair TV')
        return
    }
    if(settings.autoPair==false){
        state.slow=true
        finish('HTTP 401 - automatic recovery disabled')
        return
    }
    if(!validPairingCode()){
        state.slow=true
        finish('HTTP 401 - save a six-digit TV code in Preferences')
        return
    }
    long remaining=((state.retryAfter ?: 0L) as long)-(now() as long)
    if(remaining>0L && remaining<=60000L){
        state.waitForRetry=true
        finish(settings.pollEnabled==false ? 'HTTP 401 - refresh after cooldown' : 'HTTP 401 - retry scheduled after cooldown')
        return
    }
    state.buttons=[]
    // Never replay a key after an ambiguous response.
    if(step in ['key','verify'] || state.action=='remote'){
        state.action='refresh'
        log.warn 'NetCast key unconfirmed - restoring authorization without resending'
    }
    state.attempted=true
    // Leave the 401 callback before starting the same POST used by Pair TV.
    state.step='waitingForPair'
    report('HTTP 401 - pairing in 3 seconds')
    runIn(3,'recoverPair')
}
def recoverPair(){
    if(!state.token || state.step!='waitingForPair') return
    state.retryAfter=(now() as long)+60000L
    log.info 'NetCast automatic pairing - sending request'
    requestStep('pair')
}
private Boolean validPairingCode(){
    return (settings.tvKey?.toString()?.replaceAll(/\s/,'') ?: '') ==~ /[0-9]{6}/
}
def up(){ sendRemoteKey(12) }
def down(){ sendRemoteKey(13) }
def left(){ sendRemoteKey(14) }
def right(){ sendRemoteKey(15) }
def ok(){ sendRemoteKey(20) }
def home(){ sendRemoteKey(21) }
def back(){ sendRemoteKey(23) }
def exitMenu(){ sendRemoteKey(412) }
def channelUp(){ sendRemoteKey(27) }
def channelDown(){ sendRemoteKey(28) }
def play(){ sendRemoteKey(33) }
def pause(){ sendRemoteKey(34) }
def stop(){ sendRemoteKey(35) }
def fastForward(){ sendRemoteKey(36) }
def rewind(){ sendRemoteKey(37) }
def powerOff(){ sendRemoteKey(1) }
def sendRemoteKey(code){

    String raw=code?.toString()?.trim()
    if(!raw || !(raw ==~ /[0-9]{1,3}/)){ report('Enter a documented integer key'); return }
    int k=raw.toInteger()
    if(!(k in 1..15 || k in 20..52 || k in 400..417)){ report('Unsupported remote key'); return }
    if(k==1){ beginTest('shutdown'); return }
    if(k==24){ volumeUp(); return }
    if(k==25){ volumeDown(); return }
    enqueueButton('remote',k)
}

def wakeOnLan(){
    if(state.token){ log.warn 'NetCast busy - wake skipped'; return }
    state.background=false
    if(settings.enableWake!=true){ report('Wake-on-LAN disabled'); return }
    String mac=settings.wakeMac?.toString()?.replaceAll(/[: -]/,'')?.toUpperCase()
    if(!mac || !(mac ==~ /[0-9A-F]{12}/) || mac=='000000000000' || mac=='FFFFFFFFFFFF'){
        report('Check the TV MAC address')
        return
    }
    try {
        sendHubCommand(new hubitat.device.HubAction("wake on lan ${mac}".toString(),hubitat.device.Protocol.LAN))
        report('Wake requested - checking in 20 seconds')
        runIn(20,'checkRemoteStatus')
    } catch(Exception ignored){ report('Unable to send wake request') }
}
def checkRemoteStatus(){
    if(!state.token) beginTest('refresh',true)
}
private void afterRemote(String message){
    boolean power=state.action=='shutdown'
    finish(message)
    runIn(power ? 3 : 2,'checkRemoteStatus')
}
private String channelPart(String preferred,String fallback){
    String n=preferred?.trim() ?: fallback?.trim()
    if(!n || !(n ==~ /[0-9]{1,5}/) || n.toInteger()>=65520) return ''
    return n
}
private void readChannel(row){
    String src=row.inputSourceName.text().trim()
    String major=channelPart(row.displayMajor.text(),row.major.text())
    String minor=channelPart(row.displayMinor.text(),row.minor.text())
    boolean tuner=major && !(src.toUpperCase() ==~ /^(HDMI|AV|RGB|COMPONENT|USB|PC).*/)
    String channel=tuner ? (minor && minor!='0' ? major+'.'+minor : major) : 'Unknown'
    emitValue('channel',channel)
    emitValue('majorChannel',tuner ? major : 'Unknown')
    emitValue('minorChannel',tuner && minor ? minor : 'Unknown')
    emitValue('channelName',tuner ? (row.chname.text().trim() ?: 'Unknown') : 'Unknown')
    emitValue('currentProgram',tuner ? (row.progName.text().trim() ?: 'Unknown') : 'Unknown')
    emitValue('inputSourceIndex',row.inputSourceIdx.text().trim() ?: 'Unknown')
    emitValue('inputSourceType',row.inputSourceType.text().trim() ?: 'Unknown')
}

// Keep one request in flight. Never save power commands for later.
private void enqueueButton(String action, int key=0){
    if(state.token && (state.action in ['shutdown','pair','show'] || state.attempted)){
        log.warn 'NetCast pairing or powering down - button ignored'
        return
    }
    List q=(state.buttons ?: []).toList()
    if(q.size()>=20){ log.warn 'NetCast queue full - button ignored'; return }
    q << [action:action,key:key,at:now()]
    state.buttons=q
    if(!state.token) startNextButton()
    else if(state.step=='settle') continueBurst()
}
private Map takeButton(){
    List q=(state.buttons ?: []).toList()
    if(!q) return null
    Map item=q.remove(0)
    if(now()-item.at>10000L){
        state.buttons=[]
        log.warn 'NetCast discarded stale button presses'
        return null
    }
    state.buttons=q
    return item
}
private void startNextButton(){
    Map item=takeButton()
    if(!item){ scheduleNext(); return }
    state.remoteCode=item.key
    beginTest(item.action)
}
private void completeButton(String message){
    state.token=null
    unschedule()
    report(message)
    startNextButton()
}
private boolean continueBurst(){
    if(!state.buttons) return false
    String next=state.buttons[0].action
    boolean volume=state.action in ['up','down']
    if(!(volume && next in ['up','down']) && !(state.action=='remote' && next=='remote')) return false
    Map item=takeButton()
    if(!item) return false
    unschedule('verifyBurst')
    if(volume){
        state.keyCode=item.action=='up' ? 24 : 25
        state.expected=Math.max(state.low as int,Math.min(state.high as int,(state.expected as int)+(state.keyCode==24 ? 1 : -1)))
    } else state.keyCode=item.key
    requestStep('key')
    return true
}
private void buttonAccepted(){
    if(state.action=='remote'){
        if(state.keyCode in [26]) state.readAudio=true
        else if(state.keyCode in [27,28,47,403,404] || state.keyCode in 2..11) state.readInput=true
        else {
            state.readContext=true
            if(!(state.keyCode in 12..15)) state.readInput=true
        }
    }
    if(continueBurst()) return
    int delay=(state.readInput || state.readContext) ? 1000 : 500
    state.step='settle'
    state.due=now()+delay
    runInMillis(delay,'verifyBurst')
}
def verifyBurst(){
    if(!state.token || state.step!='settle') return
    long left=state.due-now()
    if(left>0){ runInMillis(left as int,'verifyBurst'); return }
    if(state.action!='remote') requestStep('verify')
    else if(state.readAudio) requestStep('audio')
    else if(state.readInput) requestStep('input')
    else requestStep('context')
}

def showKey(){ beginTest('show') }
def pairTV(){ beginTest('pair') }
def refresh(){ beginTest('refresh') }
def volumeUp(){ enqueueButton('up') }
def volumeDown(){ enqueueButton('down') }
def mute(){ enqueueButton('muted') }
def unmute(){ enqueueButton('unmuted') }

private void beginTest(String action, boolean background=false){
    if(state.token){ log.warn 'NetCast busy. Wait for the current test to finish.'; return }
    state.waitForRetry=false
    state.background=background
    state.attempted=action=='pair'
    String ip = settings.tvIp?.trim()
    def parts = ip?.tokenize('.')
    int port = (settings.tvPort ?: 8080) as int
    if(!ip || !(ip ==~ /[0-9]{1,3}(\.[0-9]{1,3}){3}/) ||
        parts.any{ it.toInteger()>255 || it.toInteger().toString()!=it } ||
        !(ip.startsWith('192.168.') || ip.startsWith('10.') ||
          (parts[0]=='172' && parts[1].toInteger() in 16..31)) || port<1 || port>65535){
        report('Set a private LAN IPv4 address and valid port')
        return
    }
    unschedule('pollTv')
    state.base = "http://${ip}:${port}/udap/api".toString()
    state.token = now().toString()
    state.readAudio=false
    state.readInput=false
    state.readContext=false
    state.action = action
    runIn(45,'testExpired')
    if(action=='remote'){
        state.keyCode=state.remoteCode
        requestStep('key')
    } else requestStep(action in ['show','pair'] ? action : 'audio')
}
def confirmPair(){
    if(state.token && state.step=='waitingForAudio') requestStep('audio')
}
def testExpired(){ if(state.token) missed() }


private void requestStep(String step){
    state.serial=(state.serial ?: 0)+1
    state.step=step
    def targets=[audio:'volume_info',verify:'volume_info',input:'cur_channel',context:'context_ui']
    def params=[timeout:8, headers:['User-Agent':'UDAP/2.0']]
    def data=[token:state.token,step:step,serial:state.serial]
    report("Running ${step}")
    try {
        if(targets[step]){
            params.uri = state.base + '/data'
            params.query = [target:targets[step]]
            asynchttpGet('netcastResponse',params,data)
            return
        }
        boolean remote = step=='key'
        String inner
        if(remote){
            inner = "<name>HandleKeyInput</name><value>${state.keyCode}</value>"
        } else if(step=='show'){
            inner = '<name>showKey</name>'
        } else {
            String pin = settings.tvKey?.toString()?.replaceAll(/\s/,'')
            if(!validPairingCode()){ finish('Enter the six-digit pairing code and save preferences'); return }
            inner = "<name>hello</name><value>${pin}</value><port>${eventRouteReady()?39501:8080}</port>"
        }
        params.uri = state.base + (remote ? '/command' : '/pairing')
        params.requestContentType = 'text/xml'
        params.headers['Content-Type'] = 'text/xml; charset=utf-8'
        params.body = """<?xml version="1.0" encoding="utf-8"?><envelope><api type="${remote?'command':'pairing'}">${inner}</api></envelope>""".toString()
        asynchttpPost('netcastResponse',params,data)
    } catch(Exception ignored){
        if(step=='pair') pairResult('Could not send request')
        finish("Could not send ${step}")
    }
}

def netcastResponse(response,data){
    if(!state.token || data.token!=state.token || data.step!=state.step || data.serial!=state.serial) return
    String step=data.step
    try {
        def code = response.getStatus()
        if(!code || code<100 || code==408 || code==599){ missed(); return }
        if(step=='pair'){
            pairResult("HTTP ${code}")
            if(eventRouteReady()) emitValue('callbackStatus',code==200 ? 'Port 39501 advertised' : 'Pairing failed')
        }
        reachable()
        if(code==401){ unauthorized(step); return }
        if(code!=200){ finish("${step} HTTP ${code}"); return }
        if(step=='pair'){
            state.locked=false
            state.step='waitingForAudio'
            runIn(1,'confirmPair')
            return
        }
        if(step=='show'){ finish('Check TV for code, save preferences and run Pair TV'); return }

        if(step=='key' && state.action=='shutdown'){
            afterRemote(state.action=='shutdown' ? 'Power requested - checking availability' : 'Key accepted - checking status')
            return
        }
        if(step=='key'){ buttonAccepted(); return }
        def row = new XmlSlurper().parseText(response.getData()).dataList.data
        if(row.size()!=1){ finish("Unexpected ${step} response"); return }
        if(step=='input'){
            readChannel(row)
            emitValue('inputSource',row.inputSourceName.text().trim() ?: 'Unknown')
            emitValue('inputLabel',row.labelName.text().trim() ?: 'Unknown')
            if(state.action=='remote' && !state.readContext) completeButton('Input refreshed')
            else requestStep('context')
        } else if(step=='context'){
            emitValue('uiContext',row.mode.text().trim() ?: 'Unknown')
            completeButton('Refresh complete')
        } else {
            int level=row.level.text().trim().toInteger()
            int low=row.minLevel.text().trim().toInteger()
            int high=row.maxLevel.text().trim().toInteger()
            String flag=row.mute.text().trim().toLowerCase()
            if(!(flag in ['true','false']) || level<low || level>high){ finish('Invalid audio reading'); return }
            state.locked=false
            state.retryAfter=0L
            emitValue('powerStatus','on')
            emitValue('pairingStatus','paired')
            String actual=flag=='true'?'muted':'unmuted'
            emitValue('volume',level)
            emitValue('mute',actual)
            String action=state.action
            if(action=='remote'){
                if(state.readInput) requestStep('input')
                else if(state.readContext) requestStep('context')
                else completeButton('Audio refreshed')
            } else if(action=='shutdown'){
                state.keyCode=1
                requestStep('key')
            } else if(step=='verify'){
                boolean ok=(action in ['up','down']) ? level==state.expected : actual==action
                completeButton(ok ? 'Change confirmed' : 'Change unconfirmed - check TV')
            } else if(action in ['refresh','pair']){
                requestStep('input')
            } else if(action==actual || (action=='up' && level==high) || (action=='down' && level==low)){
                completeButton('Already at target')
            } else {
                state.low=low
                state.high=high
                state.expected=level+(action=='up' ? 1 : -1)
                state.keyCode=action=='up'?24:action=='down'?25:26
                requestStep('key')
            }
        }
    } catch(Exception ignored){
        if(step=='pair') pairResult('Response processing failed')
        finish("Unable to read ${step} response")
    }
}
