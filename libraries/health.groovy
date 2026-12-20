// Goug Labs | MIT | https://github.com/goug76/Hubitat
library(name: 'Health', namespace: 'gouglabs', author: 'John Goughenour',
    description: 'Track communication outcomes independently of sensor readings')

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
