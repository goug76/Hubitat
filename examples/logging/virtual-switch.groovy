// Goug Labs | MIT | Virtual test device only
metadata {
    definition(name: 'Goug Labs Logging Test Switch', namespace: 'gouglabs', author: 'John Goughenour') {
        capability 'Switch'
        capability 'Initialize'
        command 'testLogging'
    }
    preferences {
        input name: 'infoEnabled', type: 'bool', title: 'Enable description logging', defaultValue: true,
            description: 'Log virtual switch changes.'
        input name: 'debugEnabled', type: 'bool', title: 'Enable debug logging', defaultValue: false,
            description: 'Log diagnostics for 30 minutes from activation.'
    }
}

#include gouglabs.Logging

boolean glIsDriver() { true }
def glLogOwner() { device }
String glComponentVersion() { '0.1.0' }

void installed() { initialize() }
void updated() { initialize() }
void initialize() {
    glInitLogging()
    glLogDebug("Initialized with Logging ${glLoggingVersion()}")
}

void on() { setVirtualValue('on') }
void off() { setVirtualValue('off') }
private void setVirtualValue(String value) {
    glLogDebug("Requested ${value}")
    if (device.currentValue('switch') == value) return
    sendEvent(name: 'switch', value: value)
    glLogInfo("Switch is ${value}")
}

void testLogging() {
    glLogDebug("Test only - Logging ${glLoggingVersion()}")
    glLogInfo('Test only - description logging')
    glLogWarn('Test only - simulated warning')
    glLogError('Test only - simulated error')
}
