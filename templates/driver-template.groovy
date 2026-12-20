// Goug Labs | John Goughenour | MIT | https://github.com/goug76/Hubitat
// Goug Labs Sample Contact | https://github.com/goug76/Hubitat/tree/main/templates
// Virtual demonstration only. Replace the simulator with a read-only transport.
String driverVersion() { '0.3.0' }

metadata {
    definition(name: 'Goug Labs Sample Contact', namespace: 'gouglabs', author: 'John Goughenour') {
        capability 'ContactSensor'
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
        input name: 'infoEnabled', type: 'bool', title: 'Enable description logging',
            description: 'Log the first contact reading and changes between open and closed.', defaultValue: true
        input name: 'debugEnabled', type: 'bool', title: 'Enable debug logging',
            description: 'Log diagnostics for 30 minutes. Saving settings does not extend the timer.', defaultValue: false
        input name: 'staleMinutes', type: 'number', title: 'Report timeout (minutes)',
            description: 'Mark the last reading stale after 1 to 1440 minutes without a valid report.', range: '1..1440', defaultValue: 60
    }
}

// Lifecycle. Saving preferences and restarting must preserve the last observation.
void installed() { initialize() }
void updated() { initialize() }
void configure() { initialize() }

void initialize() {
    if (state.lastReport != null) {
        if (state.lastReportMs == null) state.lastReportMs = state.lastReport
        state.remove('lastReport')
    }
    if (state.lastReportMs != null) publishReportTime()
    armDebug()
    publish('driverVersion', driverVersion())
    checkReportAge()
    debugLog('Initialized')
}

// Simulation only. A refresh reads the simulated source without changing it.
void simulateOpen() { state.sourceContact = 'open'; refresh() }
void simulateClosed() { state.sourceContact = 'closed'; refresh() }
void simulateTimeout() { state.sourceContact = null; refresh() }

void refresh() {
    if (!state.sourceContact) {
        state.readFailed = true
        if (state.lastReportMs != null) publish('reportStatus', 'stale')
        log.warn(logLine('No reading available. Retaining the last contact value.'))
        return
    }
    acceptReport(state.sourceContact)
}

// A valid duplicate is evidence of communication, not a contact transition.
private void acceptReport(String value) {
    if (!(value in ['open', 'closed'])) {
        log.warn(logLine('Ignored invalid contact report'))
        return
    }
    state.readFailed = false
    state.lastReportMs = now()
    publishReportTime()
    if (publish('contact', value) && settings.infoEnabled != false) log.info(logLine("Contact is ${value}"))
    checkReportAge()
    debugLog('Accepted contact report')
}

// Display time in the hub zone. Age calculations always use epoch milliseconds.
private void publishReportTime() {
    Date report = new Date(state.lastReportMs as long)
    publish('lastReport', report.format('MMM d, yyyy h:mm:ss a z', location.timeZone ?: TimeZone.getTimeZone('UTC')))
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

// Debug expires at a fixed deadline even across reconfiguration or restart.
private void armDebug() {
    unschedule('disableDebug')
    if (!settings.debugEnabled) {
        state.debugUntil = null
        return
    }
    if (state.debugUntil == null) state.debugUntil = now() + 1800000L
    long remaining = (state.debugUntil as long) - now()
    if (remaining <= 0) disableDebug()
    else runIn(secondsLeft(remaining), 'disableDebug', [overwrite: true])
}

void disableDebug() {
    device.updateSetting('debugEnabled', [value: 'false', type: 'bool'])
    state.debugUntil = null
}

// Diagnostics
private String logLine(String message) {
    return "${device.displayName} [v${driverVersion()}] ${message}"
}

private void debugLog(String message) {
    if (settings.debugEnabled && state.debugUntil != null && now() < state.debugUntil) log.debug(logLine(message))
}
