// Generated from drivers/shelly/garage-monitor.groovy. Edit the source and rebuild.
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

// Included library: gouglabs.Logging
String glLoggingVersion() { '0.1.0' }

// The consumer selects the owner and supplies its own version string.
private String glLine(String message) {
    def owner = glLogOwner()
    String label = glIsDriver() ? owner.displayName : (owner.label ?: owner.name)
    return "${label} [v${glComponentVersion()}] ${message}"
}

void glLogInfo(String message) {
    if (settings.infoEnabled != false) log.info(glLine(message))
}

void glLogWarn(String message) { log.warn(glLine(message)) }
void glLogError(String message) { log.error(glLine(message)) }

void glLogDebug(String message) {
    if (settings.debugEnabled && state.glDebugUntil != null && now() < state.glDebugUntil) {
        log.debug(glLine(message))
    }
}

void glInitLogging() {
    unschedule('glExpireDebug')
    if (!settings.debugEnabled) {
        state.remove('glDebugUntil')
        return
    }
    if (state.glDebugUntil == null) state.glDebugUntil = now() + 1800000L
    glExpireDebug()
}

// Early callbacks (including a prior session's timer) preserve the active deadline.
void glExpireDebug() {
    if (state.glDebugUntil == null) return
    long remaining = (state.glDebugUntil as long) - now()
    if (remaining > 0 && settings.debugEnabled) {
        int delay = (int) Math.ceil(remaining / 1000.0d)
        runIn(delay, 'glExpireDebug', [overwrite: true])
        return
    }
    if (settings.debugEnabled) {
        glLogOwner().updateSetting('debugEnabled', [type: 'bool', value: 'false'])
    }
    state.remove('glDebugUntil')
}

// Included library: gouglabs.Utilities
String glUtilitiesVersion() { '0.1.0' }

// Time inputs are nonnegative whole milliseconds. Zero is a valid timestamp.
private Long glReadMillis(value) {
    String text = value?.toString()?.trim()
    if (!text || !(text ==~ /[0-9]{1,19}/)) return null
    try { return text.toLong() } catch (NumberFormatException ignored) { return null }
}

String glFormatTimestamp(value) {
    Long ms = glReadMillis(value)
    if (ms == null) return null
    return new Date(ms).format('MMM d, yyyy h:mm:ss a z', location.timeZone ?: TimeZone.getTimeZone('UTC'))
}

String glFormatDuration(value) {
    Long ms = glReadMillis(value)
    if (ms == null) return null
    long seconds = ms.intdiv(1000L)
    def parts = []
    [day:86400L, hour:3600L, minute:60L, second:1L].each { unit, size ->
        long count = seconds.intdiv(size)
        if (count > 0) parts << (count.toString() + ' ' + unit + (count == 1 ? '' : 's'))
        seconds = seconds % size
    }
    return parts ? parts.join(', ') : '0 seconds'
}

Long glTimeSince(value) {
    Long ms = glReadMillis(value)
    return ms == null ? null : Math.max(0L, now() - ms)
}

Boolean glIsExpired(value) {
    Long deadline = glReadMillis(value)
    return deadline == null ? null : now() >= deadline
}

// A failed conversion stays distinct from zero or false.
Integer glToInteger(value) {
    String text = value?.toString()?.trim()
    if (!text || !(text ==~ /[+-]?[0-9]+/)) return null
    try { return text.toInteger() } catch (NumberFormatException ignored) { return null }
}

BigDecimal glToDecimal(value) {
    String text = value?.toString()?.trim()
    if (!text || !(text ==~ /[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)/)) return null
    return text.toBigDecimal()
}

Boolean glToBoolean(value) {
    switch (value?.toString()?.trim()?.toLowerCase()) {
        case ['true', 'yes', 'on', '1']: return true
        case ['false', 'no', 'off', '0']: return false
        default: return null
    }
}

BigDecimal glClamp(value, minimum, maximum) {
    BigDecimal n = glToDecimal(value)
    BigDecimal low = glToDecimal(minimum)
    BigDecimal high = glToDecimal(maximum)
    if (n == null || low == null || high == null || low > high) return null
    return n < low ? low : (n > high ? high : n)
}

boolean glIsBlank(value) { return glCleanString(value).isEmpty() }

String glCleanString(value) {
    return value == null ? '' : value.toString().replaceAll(/(?U)\s+/, ' ').trim()
}

String glTruncate(value, limit) {
    Integer length = glToInteger(limit)
    if (length == null || length < 0) return null
    String text = value == null ? '' : value.toString()
    if (text.codePointCount(0, text.length()) <= length) return text
    return text.substring(0, text.offsetByCodePoints(0, length))
}

String glMask(value) { return glIsBlank(value) ? '' : '****' }

// Included library: gouglabs.Health
String glHealthVersion() { '0.1.0' }

private boolean glHealthEnabled() {
    return settings.healthEnabled != false && !state.glHealthPaused
}

private int glHealthLimit() {
    return Math.max(1, Math.min(20, (settings.healthThreshold ?: 3) as int))
}

private void glHealthEmit(String key, value) {
    if (device.currentValue(key)?.toString() != value.toString()) sendEvent(name:key, value:value)
}

private void glHealthPublish() {
    int failures = (state.glFailures ?: 0) as int
    String status = 'unknown'
    if (!glHealthEnabled()) status = 'disabled'
    else if (failures >= glHealthLimit()) status = 'offline'
    else if (failures > 0) status = 'degraded'
    else if (state.glSuccessMs != null && !state.glAwaitingReport) status = 'online'
    glHealthEmit('consecutiveFailures', failures)
    if (device.currentValue('healthStatus') != status) {
        sendEvent(name:'healthStatus', value:status)
        if (settings.healthLogging != false) log.info("${device.displayName} [v${glComponentVersion()}] Health changed to ${status}")
    }
}

private String glHealthTime(long ms) {
    return new Date(ms).format('MMM d, yyyy h:mm:ss a z', location.timeZone ?: TimeZone.getTimeZone('UTC'))
}

void glHealthInitialize() {
    if (settings.healthEnabled == false) {
        glHealthDisable()
        return
    }
    if (state.glHealthPaused) {
        state.glFailures = 0
        state.glAwaitingReport = true
        state.remove('glHealthPaused')
    }
    glHealthPublish()
    glHealthSchedule()
}

void glHealthDisable() {
    state.glHealthPaused = true
    unschedule('glHealthCheck')
    glHealthPublish()
}

void glHealthReset() {
    state.glFailures = 0
    state.remove('glSuccessMs')
    state.remove('glFailureMs')
    glHealthEmit('lastSuccessfulCommunication', 'Never')
    glHealthEmit('lastFailedCommunication', 'Never')
    glHealthPublish()
    glHealthSchedule()
}

void glHealthSuccess() {
    if (!glHealthEnabled()) return
    boolean resume = settings.healthRecovery == false && (state.glFailures ?: 0) >= glHealthLimit()
    state.glSuccessMs = now()
    state.glFailures = 0
    state.remove('glAwaitingReport')
    glHealthEmit('lastSuccessfulCommunication', glHealthTime(state.glSuccessMs))
    glHealthPublish()
    if (resume) glHealthSchedule()
}

// Call only after a verified successful read.
void glHealthRecover() { glHealthSuccess() }

void glHealthFailure() {
    if (!glHealthEnabled()) return
    state.glFailureMs = now()
    state.glFailures = Math.min(1000000000L, ((state.glFailures ?: 0) as long) + 1L)
    glHealthEmit('lastFailedCommunication', glHealthTime(state.glFailureMs))
    glHealthPublish()
    if (!glHealthShouldProbe()) unschedule('glHealthCheck')
}

private boolean glHealthShouldProbe() {
    return glHealthEnabled() && settings.healthProbeEnabled == true &&
        (settings.healthRecovery != false || (state.glFailures ?: 0) < glHealthLimit())
}

private void glHealthSchedule() {
    unschedule('glHealthCheck')
    if (!glHealthShouldProbe()) return
    int minutes = Math.max(1, Math.min(1440, (settings.healthInterval ?: 15) as int))
    runIn(minutes * 60, 'glHealthCheck', [overwrite:true])
}

// Optional synchronous status read. A null result supplies no evidence.
void glHealthCheck() {
    if (!glHealthShouldProbe()) return
    try {
        def result = glHealthProbe()
        if (result == true) glHealthSuccess()
        else if (result == false) glHealthFailure()
    } catch (Exception ignored) {
        log.warn('Health probe raised an exception. Check the driver implementation.')
    } finally {
        glHealthSchedule()
    }
}

// Included library: gouglabs.Http
String glHttpVersion() { '0.1.0' }

Map glHttpRead(String url) {
    Map result = null
    try {
        httpGet([uri:url, contentType:'application/json', timeout:5]) { response ->
            if (response.status == 200 && response.data instanceof Map) result = response.data
        }
    } catch (Exception ignored) {
        return null
    }
    return result
}

// Included library: gouglabs.ShellyRpc
String glShellyRpcVersion() { '0.1.0' }

boolean glShellyHost(String host) {
    if (!(host ==~ /(?:10\.|192\.168\.|172\.(?:1[6-9]|2[0-9]|3[01])\.).*/)) return false
    def parts = host.tokenize('.')
    return parts.size() == 4 && parts.join('.') == host &&
        parts.every { it ==~ /0|[1-9][0-9]{0,2}/ && it.toInteger() <= 255 }
}

Map glShellyStatus(String host) {
    return glShellyHost(host) ? glHttpRead("http://${host}/rpc/Shelly.GetStatus") : null
}

String glShellySubscribe(String source) {
    return groovy.json.JsonOutput.toJson([id:1,src:source,method:'Shelly.GetStatus'])
}

Map glShellyFrame(String raw) {
    try {
        def frame = new groovy.json.JsonSlurper().parseText(raw)
        if (!(frame instanceof Map) || frame.error != null) return null
        if (frame.id == 1 && frame.result instanceof Map) return frame.result
        if (frame.method in ['NotifyStatus','NotifyFullStatus'] && frame.params instanceof Map) return frame.params
        if (frame.method == 'NotifyEvent' && frame.params instanceof Map &&
            frame.params.events instanceof List && frame.params.events.any { it instanceof Map && it.component == 'input:0' }) {
            return [confirmInput:true]
        }
    } catch (Exception ignored) {
        return null
    }
    return null
}
