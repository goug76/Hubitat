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

#include gouglabs.Logging
#include gouglabs.Utilities
#include gouglabs.Health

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
