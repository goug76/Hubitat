// Generated from templates/modular-contact.groovy. Edit the source and rebuild.
// Goug Labs | John Goughenour | MIT | https://github.com/goug76/Hubitat
// Goug Labs Modular Contact | https://github.com/goug76/Hubitat/tree/main/templates
// Virtual demonstration only. Replace the simulator with a read-only transport.
String driverVersion() { '0.4.0' }

metadata {
    definition(name: 'Goug Labs Modular Contact', namespace: 'gouglabs', author: 'John Goughenour') {
        capability 'ContactSensor'
        capability 'Sensor'
        attribute 'healthStatus', 'enum', ['unknown','online','degraded','offline','disabled']
        attribute 'consecutiveFailures', 'number'
        attribute 'lastSuccessfulCommunication', 'string'
        attribute 'lastFailedCommunication', 'string'
        capability 'Initialize'
        capability 'Configuration'
        capability 'Refresh'
        attribute 'reportStatus', 'enum', ['unknown', 'current', 'stale']
        attribute 'lastReport', 'string'
        attribute 'driverVersion', 'string'
        command 'simulateOpen'
        command 'simulateClosed'
        command 'simulateTimeout'
    }
    preferences {
        input name:'healthEnabled', type:'bool', title:'Monitor communication', defaultValue:true,
            description:'Track simulated reads separately from report age.'
        input name:'healthThreshold', type:'number', title:'Failures before offline', range:'1..20', defaultValue:3,
            description:'Count consecutive unsuccessful reads.'
        input name:'healthLogging', type:'bool', title:'Log health changes', defaultValue:true,
            description:'Log transitions between communication states.'
        input name: 'infoEnabled', type: 'bool', title: 'Enable description logging',
            description: 'Log the first contact reading and changes between open and closed.', defaultValue: true
        input name: 'debugEnabled', type: 'bool', title: 'Enable debug logging',
            description: 'Log diagnostics for 30 minutes. Saving settings does not extend the timer.', defaultValue: false
        input name: 'staleMinutes', type: 'number', title: 'Report timeout (minutes)',
            description: 'Mark the last reading stale after 1 to 1440 minutes without a valid report.', range: '1..1440', defaultValue: 60
    }
}


boolean glIsDriver() { true }
def glLogOwner() { device }
String glComponentVersion() { driverVersion() }

// Lifecycle. Saving preferences and restarting must preserve the last observation.
void installed() { initialize() }
void updated() { initialize() }
void configure() { initialize() }

void initialize() {
    if (state.lastReportMs != null) publishReportTime()
    glInitLogging()
    glHealthInitialize()
    publish('driverVersion', driverVersion())
    checkReportAge()
    glLogDebug('Initialized')
}

// Simulation only. A refresh reads the simulated source without changing it.
void simulateOpen() { state.sourceContact = 'open'; refresh() }
void simulateClosed() { state.sourceContact = 'closed'; refresh() }
void simulateTimeout() { state.sourceContact = null; refresh() }

void refresh() {
    if (!state.sourceContact) {
        state.readFailed = true
        glHealthFailure()
        checkReportAge()
        glLogWarn('No reading available. Retaining the last contact value.')
        return
    }
    acceptReport(state.sourceContact)
}

// A valid duplicate is evidence of communication, not a contact transition.
private void acceptReport(String value) {
    if (!(value in ['open', 'closed'])) {
        state.readFailed = true
        glHealthFailure()
        checkReportAge()
        glLogWarn('Ignored invalid contact report')
        return
    }
    glHealthSuccess()
    state.readFailed = false
    state.lastReportMs = now()
    publishReportTime()
    if (publish('contact', value)) glLogInfo("Contact is ${value}")
    checkReportAge()
    glLogDebug('Accepted contact report')
}

// Display time in the hub zone. Age calculations always use epoch milliseconds.
private void publishReportTime() {
    publish('lastReport', glFormatTimestamp(state.lastReportMs))
}

private boolean publish(String key, String value) {
    if (device.currentValue(key) == value) return false
    sendEvent(name: key, value: value)
    return true
}

// Report freshness
void checkReportAge() {
    unschedule('checkReportAge')
    if (state.lastReportMs == null) {
        publish('reportStatus', 'unknown')
        return
    }
    if (state.readFailed) {
        publish('reportStatus', 'stale')
        return
    }
    int minutes = Math.max(1, Math.min(1440, (settings.staleMinutes ?: 60) as int))
    long remaining = (state.lastReportMs as long) + minutes * 60000L - now()
    publish('reportStatus', remaining > 0 ? 'current' : 'stale')
    if (remaining > 0) runIn(secondsLeft(remaining), 'checkReportAge', [overwrite: true])
}

private int secondsLeft(long ms) { Math.max(1, (int) Math.ceil(ms / 1000.0d)) }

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
