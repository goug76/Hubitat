// Goug Labs | MIT | Read-only switch observer
definition(name: 'Goug Labs Logging Observer', namespace: 'gouglabs', author: 'John Goughenour',
    description: 'Test shared logging with a virtual switch.', category: 'Convenience', iconUrl: '', iconX2Url: '')
preferences {
    section('Virtual switch') {
        input 'sourceSwitch', 'capability.switch', title: 'Test switch', required: true
    }
    section('Logging') {
        input 'infoEnabled', 'bool', title: 'Enable description logging', defaultValue: true
        input 'debugEnabled', 'bool', title: 'Enable debug logging for 30 minutes', defaultValue: false
    }
}

#include gouglabs.Logging

boolean glIsDriver() { false }
def glLogOwner() { app }
String glComponentVersion() { '0.1.0' }

void installed() { initialize() }
void updated() { initialize() }
void initialize() {
    unsubscribe()
    subscribe(sourceSwitch, 'switch', 'switchHandler')
    subscribe(location, 'systemStart', 'restoreLogging')
    glInitLogging()
}
void restoreLogging(evt) { glInitLogging() }
void switchHandler(evt) {
    glLogDebug("Received switch event with Logging ${glLoggingVersion()}")
    glLogInfo("Observed ${evt.value}")
}
