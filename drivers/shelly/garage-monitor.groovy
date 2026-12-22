// Goug Labs | John Goughenour | MIT
// Separate observer for side-by-side testing with the existing opener.
metadata {
    definition(name:'Goug Labs Shelly Garage Monitor', namespace:'gouglabs', author:'John Goughenour') {
        capability 'Sensor'
        capability 'ContactSensor'
        capability 'Initialize'
        capability 'Refresh'
        attribute 'driverVersion', 'string'
        attribute 'inputState', 'string'
        attribute 'relay', 'string'
        attribute 'lastReport', 'string'
        attribute 'doorPosition', 'enum', ['closed','not closed','unknown']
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
    state.connected = false
    sendEvent(name:'doorPosition', value:'unknown')
    sendEvent(name:'driverVersion', value:glComponentVersion())
    sendEvent(name:'webSocketStatus', value:'disconnected')
    sendEvent(name:'reportStatus', value:'unknown')
    if (!glShellyHost(settings.ipAddress as String)) {
        glHealthReset()
        glLogWarn('Enter a private IPv4 address and save preferences.')
        return
    }
    state.live = settings.enableLiveEvents != false
    glHealthInitialize()
    boolean inverted = settings.invertDoor == true
    if (state.monitorHost != settings.ipAddress || state.monitorInvert != inverted) {
        state.monitorHost = settings.ipAddress
        state.monitorInvert = inverted
        state.remove('lastContact')
        ['lastContactChange','lastContactChangeSource','lastWebSocketReport','lastHttpReport'].each {
            sendEvent(name:it, value:'None yet')
        }
    }
    poll()
}

void poll() {
    if (!glShellyHost(settings.ipAddress as String)) return
    try {
        refresh()
        if (state.live && !state.connected) {
            interfaces.webSocket.connect("ws://${settings.ipAddress}/rpc")
        }
    } catch (Exception ignored) {
        glLogWarn('Live connection unavailable. Retrying on next poll.')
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
            interfaces.webSocket.sendMessage(glShellySubscribe("goug-monitor-${device.id}"))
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
    else observe(packet, 'WebSocket')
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
    state.lastContact = contact
    // Reconcile even if the last known contact survived a communication failure.
    sendEvent(name:'doorPosition', value:contact == 'closed' ? 'closed' : 'not closed')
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
