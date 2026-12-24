// Goug Labs LG NetCast Diagnostics 0.2.3 | MIT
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
        command 'showKey'
        command 'pairTV'
        command 'volumeUp'
        command 'volumeDown'
        command 'mute'
        command 'unmute'
    }
    preferences {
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

def installed(){ initialize() }
def updated(){ initialize() }
def initialize(){
    unschedule()
    state.token = null
    sendEvent(name:'driverVersion',value:'0.2.3')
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
    if(state.step=='pair') pairResult('No response')

    state.failures=(state.failures ?: 0)+1
    state.slow=state.failures >= ((settings.failureLimit ?: 3) as int)
    emitValue('consecutiveFailures',state.failures)
    emitValue('connectionStatus',state.slow ? 'disconnected' : 'checking')
    if(state.slow){
        emitValue('powerStatus',settings.inferOff==false ? 'unknown' : 'off')
        emitValue('pairingStatus','unknown')
    }
    finish(state.slow ? 'TV unreachable' : 'No response - checking')
}
private void reachable(){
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
    // Never replay a key after an ambiguous response.
    if(step in ['key','verify']) state.action='refresh'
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
def showKey(){ beginTest('show') }
def pairTV(){ beginTest('pair') }
def refresh(){ beginTest('refresh') }
def volumeUp(){ beginTest('up') }
def volumeDown(){ beginTest('down') }
def mute(){ beginTest('muted') }
def unmute(){ beginTest('unmuted') }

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
    state.action = action
    runIn(45,'testExpired')
    requestStep(action in ['show','pair'] ? action : 'audio')
}
def confirmPair(){
    if(state.token && state.step=='waitingForAudio') requestStep('audio')
}
def testExpired(){ if(state.token) missed() }
def verifyAudio(){ if(state.token) requestStep('verify') }

private void requestStep(String step){
    state.step=step
    def targets=[audio:'volume_info',verify:'volume_info',input:'cur_channel',context:'context_ui']
    def params=[timeout:8, headers:['User-Agent':'UDAP/2.0']]
    def data=[token:state.token,step:step]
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
            inner = "<name>hello</name><value>${pin}</value><port>8080</port>"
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
    if(!state.token || data.token!=state.token || data.step!=state.step) return
    String step=data.step
    try {
        def code = response.getStatus()
        if(!code || code<100 || code==408 || code==599){ missed(); return }
        if(step=='pair') pairResult("HTTP ${code}")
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

        if(step=='key'){ runIn(2,'verifyAudio'); return }
        def row = new XmlSlurper().parseText(response.getData()).dataList.data
        if(row.size()!=1){ finish("Unexpected ${step} response"); return }
        if(step=='input'){
            emitValue('inputSource',row.inputSourceName.text().trim() ?: 'Unknown')
            emitValue('inputLabel',row.labelName.text().trim() ?: 'Unknown')
            requestStep('context')
        } else if(step=='context'){
            emitValue('uiContext',row.mode.text().trim() ?: 'Unknown')
            finish('Refresh complete')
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
            if(step=='verify'){
                boolean ok=action=='up' ? level>state.before : action=='down' ? level<state.before : actual==action
                finish(ok ? 'Change confirmed' : 'Change unconfirmed - check TV')
            } else if(action in ['refresh','pair']){
                requestStep('input')
            } else if(action==actual || (action=='up' && level==high) || (action=='down' && level==low)){
                finish('Already at target')
            } else {
                state.before=level
                state.keyCode=action=='up'?24:action=='down'?25:26
                requestStep('key')
            }
        }
    } catch(Exception ignored){
        if(step=='pair') pairResult('Response processing failed')
        finish("Unable to read ${step} response")
    }
}
