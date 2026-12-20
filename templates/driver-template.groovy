// Goug Labs | John Goughenour | MIT | https://github.com/goug76/Hubitat
// Virtual demonstration only. Replace the simulator with a read-only transport.
String driverVersion() { '0.2.0' }

metadata {
    definition(name: 'Goug Labs Sample Contact', namespace: 'gouglabs', author: 'John Goughenour') {
        capability 'ContactSensor'
        capability 'Initialize'
        capability 'Configuration'
        capability 'Refresh'
        attribute 'reportStatus', 'enum', ['unknown', 'current', 'stale']
        attribute 'lastReportMs', 'number'
        attribute 'driverVersion', 'string'
        command 'simulateOpen'
        command 'simulateClosed'
        command 'simulateTimeout'
    }
    preferences {
        input name: 'infoEnabled', type: 'bool', title: 'Log contact changes', defaultValue: true
        input name: 'debugEnabled', type: 'bool', title: 'Debug for up to 30 minutes', defaultValue: false
        input name: 'staleMinutes', type: 'number', title: 'Minutes before a report becomes stale', range: '1..1440', defaultValue: 60
    }
}

// Lifecycle. Saving preferences and restarting must preserve the last observation.
void installed() { initialize() }
void updated() { initialize() }
void configure() { initialize() }

void initialize() {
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
        if (state.lastReport != null) publish('reportStatus', 'stale')
        log.warn 'No reading available. Retaining the last contact value.'
        return
    }
    acceptReport(state.sourceContact)
}

// A valid duplicate is evidence of communication, not a contact transition.
private void acceptReport(String value) {
    if (!(value in ['open', 'closed'])) {
        log.warn 'Ignored invalid contact report'
        return
    }
    state.readFailed = false
    state.lastReport = now()
    sendEvent(name: 'lastReportMs', value: state.lastReport)
    if (publish('contact', value) && settings.infoEnabled != false) log.info "Contact is ${value}"
    checkReportAge()
    debugLog('Accepted contact report')
}

private boolean publish(String key, String value) {
    if (device.currentValue(key) == value) return false
    sendEvent(name: key, value: value)
    return true
}

void checkReportAge() {
    unschedule('checkReportAge')
    if (state.lastReport == null) {
        publish('reportStatus', 'unknown')
        return
    }
    if (state.readFailed) {
        publish('reportStatus', 'stale')
        return
    }
    int minutes = Math.max(1, Math.min(1440, (settings.staleMinutes ?: 60) as int))
    long remaining = (state.lastReport as long) + minutes * 60000L - now()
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

private void debugLog(String message) {
    if (settings.debugEnabled && state.debugUntil != null && now() < state.debugUntil) log.debug message
}
