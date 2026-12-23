// Goug Labs LG NetCast Diagnostics 0.1.0 | MIT
// Standalone virtual test device. No scheduled polling or event listener.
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
    }
}

def installed(){ initialize() }
def updated(){ initialize() }
def initialize(){
    unschedule()
    state.token = null
    sendEvent(name:'driverVersion',value:'0.1.0')
    report('Ready')
}
private void report(String s){
    sendEvent(name:'diagnosticStatus',value:s)
    log.info "NetCast diagnostics - ${s}"
}
private void finish(String s){
    state.token = null
    unschedule()
    report(s)
}
def showKey(){ beginTest('show') }
def pairTV(){ beginTest('pair') }
def refresh(){ beginTest('refresh') }
def volumeUp(){ beginTest('up') }
def volumeDown(){ beginTest('down') }
def mute(){ beginTest('muted') }
def unmute(){ beginTest('unmuted') }

private void beginTest(String action){
    if(state.token){ log.warn 'NetCast busy. Wait for the current test to finish.'; return }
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
    state.base = "http://${ip}:${port}/udap/api".toString()
    state.token = now().toString()
    state.action = action
    runIn(45,'testExpired')
    requestStep(action in ['show','pair'] ? action : 'audio')
}
def testExpired(){ if(state.token) finish('Timeout - refresh before trying again') }
def verifyAudio(){ if(state.token) requestStep('verify') }

private void requestStep(String step){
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
            if(!pin || !(pin ==~ /[0-9]{6}/)){ finish('Enter the six-digit pairing code and save preferences'); return }
            inner = "<name>hello</name><value>${pin}</value><port>8080</port>"
        }
        params.uri = state.base + (remote ? '/command' : '/pairing')
        params.requestContentType = 'text/xml'
        params.headers['Content-Type'] = 'text/xml; charset=utf-8'
        params.body = """<?xml version="1.0" encoding="utf-8"?><envelope><api type="${remote?'command':'pairing'}">${inner}</api></envelope>""".toString()
        asynchttpPost('netcastResponse',params,data)
    } catch(Exception ignored){ finish("Could not send ${step}") }
}

def netcastResponse(response,data){
    if(!state.token || data.token!=state.token) return
    String step=data.step
    try {
        int code = response.getStatus()
        if(code!=200){
            finish(code==401 ? "HTTP 401 at ${step} - check pairing" : "${step} HTTP ${code}")
            return
        }
        if(step=='show'){ finish('Check TV for code, save preferences and run Pair TV'); return }
        if(step=='pair'){ requestStep('audio'); return }
        if(step=='key'){ runIn(2,'verifyAudio'); return }
        def row = new XmlSlurper().parseText(response.getData()).dataList.data
        if(row.size()!=1){ finish("Unexpected ${step} response"); return }
        if(step=='input'){
            sendEvent(name:'inputSource',value:row.inputSourceName.text().trim() ?: 'Unknown')
            sendEvent(name:'inputLabel',value:row.labelName.text().trim() ?: 'Unknown')
            requestStep('context')
        } else if(step=='context'){
            sendEvent(name:'uiContext',value:row.mode.text().trim() ?: 'Unknown')
            finish('Refresh complete')
        } else {
            int level=row.level.text().trim().toInteger()
            int low=row.minLevel.text().trim().toInteger()
            int high=row.maxLevel.text().trim().toInteger()
            String flag=row.mute.text().trim().toLowerCase()
            if(!(flag in ['true','false']) || level<low || level>high){ finish('Invalid audio reading'); return }
            String actual=flag=='true'?'muted':'unmuted'
            sendEvent(name:'volume', value:level)
            sendEvent(name:'mute', value:actual)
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
    } catch(Exception ignored){ finish("Unable to read ${step} response") }
}
