// Goug Labs | John Goughenour | MIT
// Supervised development controller. Never connect to unattended routines.
metadata {
    definition(name:'Goug Labs Shelly Garage Controller', namespace:'gouglabs', author:'John Goughenour', singleThreaded:true) {
        capability 'Actuator'
        capability 'GarageDoorControl'
        capability 'PushableButton'
        capability 'Configuration'
        command 'toggle'
        command 'confirmFullyOpen'
        command 'confirmFullyClosed'
        command 'disarm'
        attribute 'controlStatus', 'string'
        attribute 'configurationStatus', 'string'
        attribute 'commandResult', 'string'
        attribute 'httpReports', 'number'
        attribute 'socketReports', 'number'
        attribute 'httpCorrections', 'number'
        capability 'Sensor'
        capability 'ContactSensor'
        capability 'Initialize'
        capability 'Refresh'
        attribute 'driverVersion', 'string'
        attribute 'inputState', 'string'
        attribute 'relay', 'string'
        attribute 'lastReport', 'string'
        attribute 'doorPosition', 'enum', ['open','not open','closed','not closed','unknown']
        attribute 'lastContactChange', 'string'
        attribute 'lastContactChangeSource', 'string'
        attribute 'lastWebSocketReport', 'string'
        attribute 'lastHttpReport', 'string'
        attribute 'reportSource', 'string'
        attribute 'reportStatus', 'string'
        attribute 'webSocketStatus', 'string'
        attribute 'healthStatus', 'string'
        attribute 'consecutiveFailures', 'number'
        attribute 'lastSuccessfulCommunication', 'string'
        attribute 'lastFailedCommunication', 'string'
    }
    preferences {
        input name:'reedPosition', type:'enum', title:'Reed switch position', required:true,
            options:['open':'Fully open','closed':'Fully closed'],
            description:'Select where the magnet aligns. Contact describes the electrical input only.'
        input name:'openSeconds', type:'number', title:'Opening travel time (seconds)', range:'1..120', defaultValue:11
        input name:'closeSeconds', type:'number', title:'Closing travel time (seconds)', range:'1..120', defaultValue:11
        input name:'bufferSeconds', type:'number', title:'Movement timeout buffer (seconds)', range:'1..30', defaultValue:5
        input name:'enableControl', type:'bool', title:'Allow supervised one-shot control', defaultValue:false,
            description:'Visually verify the door is stationary at an endpoint and the path is clear before confirming. No unattended operation.'
        input name:'ipAddress', type:'text', title:'Shelly private IPv4 address', required:true
        input name:'invertDoor', type:'bool', title:'Invert reed input', defaultValue:false
        input name:'enableLiveEvents', type:'bool', title:'Enable WebSocket events', defaultValue:true
        input name:'pollInterval', type:'enum', title:'Backup poll in seconds', options:['30','60','300'], defaultValue:'60'
        input name:'infoEnabled', type:'bool', title:'Log contact changes', defaultValue:true
        input name:'debugEnabled', type:'bool', title:'Debug for 30 minutes', defaultValue:false
    }
}

#include gouglabs.Logging
#include gouglabs.Utilities
#include gouglabs.Health
#include gouglabs.Http
#include gouglabs.ShellyRpc

boolean glIsDriver() { true }
def glLogOwner() { device }
String glComponentVersion() { '0.2.0' }
void installed() { initialize() }
void updated() { initialize() }
void uninstalled() {
    unschedule()
    state.live = false
    try { interfaces.webSocket.close() } catch (Exception ignored) {}
}

void initialize() {
    uninstalled()
    glInitLogging()
    disarm()
    if (state.motion) result('tracking interrupted - verify position')
    clearTravel()
    state.remove('probeAt')
    sendEvent(name:'door',value:'unknown')
    sendEvent(name:'numberOfButtons',value:1)
    state.connected = false
    sendEvent(name:'doorPosition', value:'unknown')
    sendEvent(name:'driverVersion', value:glComponentVersion())
    sendEvent(name:'webSocketStatus', value:'disconnected')
    sendEvent(name:'reportStatus', value:'unknown')
    if (!glShellyHost(settings.ipAddress as String)) {
        sendEvent(name:'configurationStatus',value:'address required')
        glHealthReset()
        glLogWarn('Enter a private IPv4 address and save preferences.')
        return
    }
    state.live = settings.enableLiveEvents != false
    glHealthInitialize()
    boolean inverted = settings.invertDoor == true
    if (state.monitorHost != settings.ipAddress || state.monitorInvert != inverted || state.limit != settings.reedPosition) {
        state.limit = settings.reedPosition
        state.monitorHost = settings.ipAddress
        state.monitorInvert = inverted
        state.remove('lastContact')
        ['lastContactChange','lastContactChangeSource','lastWebSocketReport','lastHttpReport'].each {
            sendEvent(name:it, value:'None yet')
        }
    }
    configure()
    poll()
    if (state.live) socketWatch()
}

void poll() {
    if (!glShellyHost(settings.ipAddress as String)) return
    try {
        refresh()

    } finally {
        runIn(pollSeconds(), 'poll', [overwrite:true])
    }
}

private int pollSeconds() {
    return settings.pollInterval in ['30','60','300'] ? settings.pollInterval.toInteger() : 60
}

void expireReport() {
    if (state.lastValidMs == null) return
    long remaining = (state.lastValidMs as long) + (pollSeconds() + 15) * 1000L - now()
    if (remaining > 0) {
        runIn((int)Math.ceil(remaining / 1000.0d), 'expireReport', [overwrite:true])
    } else {
        markStale()
    }
}

private void markStale() {
    disarm()
    if (state.motion) result('tracking interrupted - verify position')
    clearTravel()
    sendEvent(name:'door',value:'unknown')
    sendEvent(name:'doorPosition', value:'unknown')
    sendEvent(name:'reportStatus', value:'stale')
}

void refresh() {
    if (!glShellyHost(settings.ipAddress as String)) return
    if (!observe(glShellyStatus(settings.ipAddress), 'HTTP')) {
        markStale()
        glHealthFailure()
        glLogDebug('No valid input reading. Retaining previous contact.')
    }
}

void webSocketStatus(String message) {
    if (!state.live) return
    if (message == 'status: open') {
        try {
            interfaces.webSocket.sendMessage(glShellySubscribe("goug-control-${device.id}"))
            state.probeAt = now()
            state.connected = true
            sendEvent(name:'webSocketStatus', value:'connected')
            return
        } catch (Exception ignored) {
            glLogDebug('Unable to subscribe to status events.')
        }
    } else if (!message.startsWith('failure:') && !message.startsWith('status: clos')) return
    state.connected = false
    sendEvent(name:'webSocketStatus', value:'disconnected')
}

void parse(String raw) {
    if (!state.live || !state.connected) return
    Map packet = glShellyFrame(raw)
    if (packet?.confirmInput) runIn(1, 'refresh', [overwrite:true])
    else if (observe(packet, 'WebSocket')) {
        state.remove('probeAt')
        state.retries = 0
        // A valid live report postpones the next probe. Keep the 10s response deadline.
        runIn(60,'socketWatch',[overwrite:true])
    }
}

private boolean observe(Map packet, String source) {
    if (!packet || packet.error != null) return false
    def sw = packet['switch:0']
    if (sw instanceof Map && sw.output instanceof Boolean) sendEvent(name:'relay', value:sw.output ? 'on' : 'off')
    def reed = packet['input:0']
    if (!(reed instanceof Map) || !(reed.state instanceof Boolean)) return false
    String contact = reed.state != (settings.invertDoor == true) ? 'closed' : 'open'
    sendEvent(name:'inputState', value:reed.state ? 'on' : 'off')
    long stamp = now()
    String time = glFormatTimestamp(stamp)
    state.lastValidMs = stamp
    runIn(pollSeconds() + 15, 'expireReport', [overwrite:true])
    sendEvent(name:source == 'HTTP' ? 'lastHttpReport' : 'lastWebSocketReport', value:time)
    if (state.lastContact != null && state.lastContact != contact) {
        sendEvent(name:'lastContactChange', value:time)
        sendEvent(name:'lastContactChangeSource', value:source)
    }
    boolean changed = state.lastContact != null && state.lastContact != contact
    if (changed) {
        disarm()
        if (source == 'HTTP' && state.live) {
            countReport('httpCorrections')
            glLogDebug('HTTP detected a contact transition before a live report.')
        }
    }
    countReport(source == 'HTTP' ? 'httpReports' : 'socketReports')
    glLogDebug("${source} input=${reed.state}, contact=${contact}")
    state.lastContact = contact
    reconcile(contact)
    // Reconcile even if the last known contact survived a communication failure.

    if (device.currentValue('contact') != contact) {
        sendEvent(name:'contact', value:contact)
        glLogInfo("Contact is ${contact}")
    }
    sendEvent(name:'reportStatus', value:'current')
    sendEvent(name:'reportSource', value:source)
    sendEvent(name:'lastReport', value:time)
    glHealthSuccess()
    return true
}

private void countReport(String key) {
    state[key] = ((state[key] ?: 0) as long) + 1L
    sendEvent(name:key,value:state[key])
}

// A quiet reed is normal. Probe the socket explicitly before declaring it lost.
void socketWatch() {
    if (!state.live) return
    int delay = 30
    try {
        if (state.connected && !state.probeAt) {
            state.probeAt = now()
            interfaces.webSocket.sendMessage(glShellySubscribe("goug-control-${device.id}"))
            delay = 10
        } else {
            if (state.connected) {
                state.connected = false
                interfaces.webSocket.close()
            }
            int attempt = Math.min(5, (state.retries ?: 0) as int)
            delay = [10,20,40,80,160,300][attempt]
            state.retries = attempt + 1
            sendEvent(name:'webSocketStatus',value:'reconnecting')
            interfaces.webSocket.connect("ws://${settings.ipAddress}/rpc")
        }
    } catch (Exception ignored) {
        state.connected = false
        sendEvent(name:'webSocketStatus',value:'disconnected')
        glLogDebug('Socket check failed. HTTP polling remains active.')
    } finally {
        runIn(delay,'socketWatch',[overwrite:true])
    }
}

void configure() { validateConfig() }

private boolean validateConfig() {
    String host = settings.ipAddress
    Map cfg = glShellyHost(host) ? glHttpRead("http://${host}/rpc/Shelly.GetConfig") : null
    def sw = cfg?.get('switch:0')
    def reed = cfg?.get('input:0')
    List issues = []
    if (!(settings.reedPosition in ['open','closed'])) issues << 'select reed position'
    if (!cfg || cfg.error || !(sw instanceof Map) || !(reed instanceof Map)) issues << 'configuration unavailable'
    else {
        if (reed.type != 'switch' || reed.enable != true) issues << 'input must be enabled switch'
        if (sw.in_mode != 'detached') issues << 'input must be detached'
        if (sw.initial_state != 'off') issues << 'startup must be off'
        if (sw.auto_on != false) issues << 'disable auto-on'
        if (sw.auto_off != true || sw.auto_off_delay != 1) issues << 'require one-second auto-off'
    }
    sendEvent(name:'configurationStatus',value:issues ? issues.join(', ') : 'verified')
    if (issues) disarm()
    return !issues
}

void disarm() {
    state.remove('confirmed')
    state.remove('untilMs')
    sendEvent(name:'controlStatus',value:settings.enableControl == true ? 'disarmed' : 'disabled')
}

void confirmFullyOpen() { confirmEndpoint('open') }
void confirmFullyClosed() { confirmEndpoint('closed') }

private void confirmEndpoint(String endpoint) {
    disarm()
    if (settings.enableControl != true || lockedOut() || !validateConfig() || !readyAt(endpoint)) {
        result('confirmation rejected')
        return
    }
    state.confirmed = endpoint
    state.untilMs = now() + 15000L
    sendEvent(name:'controlStatus',value:"confirmed ${endpoint} for 15 seconds")
    runIn(15,'disarm',[overwrite:true])
}

private boolean lockedOut() { return now() < ((state.blockUntil ?: 0L) as long) }

private boolean readyAt(String endpoint) {
    Map snapshot = glShellyStatus(settings.ipAddress)
    if (!observe(snapshot,'HTTP')) {
        markStale()
        glHealthFailure()
        return false
    }
    def sw = snapshot['switch:0']
    return state.lastContact == endpoint && sw instanceof Map && sw.output == false && !sw.errors
}

void open() { requestPulse('closed',false) }
void close() { requestPulse('open',false) }
void toggle() { requestPulse(state.confirmed as String,false) }
void push(buttonNumber) {
    if (buttonNumber?.toString() == '1') requestPulse(state.confirmed as String,true)
    else result('only button 1 is supported')
}

private void result(String message) {
    sendEvent(name:'commandResult',value:message)
    glLogInfo(message)
}

private void requestPulse(String endpoint, boolean button) {
    long deadline = (state.untilMs ?: 0L) as long
    boolean matches = endpoint in ['closed','open'] && endpoint == state.confirmed
    disarm()
    if (!matches || settings.enableControl != true || now() >= deadline || lockedOut()) {
        result('blocked - check confirmation, direction and cooldown')
        return
    }
    if (!validateConfig() || !readyAt(endpoint) || now() >= deadline) {
        result('blocked - preflight failed or confirmation expired')
        return
    }
    // A missing response can mean the opener already moved. Never resend.
    int travel = Math.max(1, Math.min(120, ((endpoint == 'closed' ? settings.openSeconds : settings.closeSeconds) ?: 11) as int))
    int buffer = Math.max(1, Math.min(30, (settings.bufferSeconds ?: 5) as int))
    int timeout = travel + buffer
    state.blockUntil = now() + Math.max(45, timeout) * 1000L
    runIn(3,'refresh',[overwrite:true])
    boolean accepted = false
    try {
        httpPost([uri:"http://${settings.ipAddress}/rpc",timeout:3,contentType:'application/json',
            requestContentType:'application/json',
            body:[id:7,method:'Switch.Set',params:[id:0,on:true,toggle_after:1]]]) { res ->
            def data = res.data
            accepted = res.status == 200 && data instanceof Map && data.id == 7 &&
                data.error == null && data.result instanceof Map && data.result.was_on == false
        }
    } catch (Exception ignored) {
        accepted = false
    }
    if (!accepted) {
        markStale()
        result('pulse outcome uncertain - inspect door, no retry')
        return
    }
    state.motion = endpoint == 'closed' ? 'opening' : 'closing'
    state.departed = false
    state.travelUntil = now() + timeout * 1000L
    state.blockUntil = now() + Math.max(45, timeout) * 1000L
    runIn(timeout,'finishTravel',[overwrite:true])
    sendEvent(name:'door',value:state.motion)
    result("${state.motion} requested - awaiting input")
    if (button) sendEvent(name:'pushed',value:1,isStateChange:true)
}

private void clearTravel() {
    state.remove('motion')
    state.remove('travelUntil')
    state.remove('departed')
    state.remove('watchReturn')
    unschedule('finishTravel')
}

// With normal polarity, off maps to open and on to closed. Only the
// selected limit is evidence of arrival. The other input is ambiguous.
private void reconcile(String contact) {
    String limit = settings.reedPosition
    if (!(limit in ['open','closed'])) {
        sendEvent(name:'doorPosition',value:'unknown')
        sendEvent(name:'door',value:'unknown')
        return
    }
    boolean atLimit = contact == limit
    sendEvent(name:'doorPosition',value:atLimit ? limit : "not ${limit}")
    if (state.motion) {
        String target = state.motion == 'opening' ? 'open' : 'closed'
        if (!atLimit) state.departed = true
        if (atLimit && target == limit) {
            clearTravel()
            result("${limit} limit confirmed")
        } else if (atLimit && state.departed) {
            clearTravel()
            result("returned to ${limit} limit - check door")
        } else if (now() >= (state.travelUntil as long)) {
            boolean watch = state.departed && target != limit
            clearTravel()
            state.watchReturn = watch
            result(atLimit ? "still at ${limit} limit" : "${target} unconfirmed - check door")
        }
    } else if (state.watchReturn && atLimit) {
        state.remove('watchReturn')
        if (lockedOut()) result("returned to ${limit} limit - check door")
    }
    sendEvent(name:'door',value:state.motion ?: (atLimit ? limit : 'unknown'))
}

void finishTravel() {
    if (!state.motion) return
    long remaining = (state.travelUntil as long) - now()
    if (remaining > 0) {
        runIn((int)Math.ceil(remaining / 1000.0d),'finishTravel',[overwrite:true])
        return
    }
    refresh()
}
