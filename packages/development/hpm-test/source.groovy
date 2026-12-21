// Goug Labs | John Goughenour | MIT | Virtual HPM lifecycle test only
metadata {
    definition(name: 'Goug Labs HPM Test', namespace: 'gouglabs', author: 'John Goughenour') {
        capability 'Initialize'
        capability 'Refresh'
        attribute 'driverVersion', 'string'
        attribute 'testMarker', 'string'
        attribute 'testCount', 'number'
        command 'recordTest'
    }
    preferences {
        input name: 'marker', type: 'string', title: 'Test marker', defaultValue: 'Baseline',
              description: 'Enter a short non-sensitive value to compare after an update.'
    }
}

#include gouglabs.Utilities

String driverVersion() { '0.1.0' }
void installed() { initialize() }
void updated() { initialize() }
void initialize() { refresh() }
void refresh() {
    String marker = glTruncate(glCleanString(settings.marker), 48) ?: 'Baseline'
    sendEvent(name: 'driverVersion', value: driverVersion())
    sendEvent(name: 'testMarker', value: marker)
    sendEvent(name: 'testCount', value: state.savedCount ?: 0)
}
void recordTest() {
    state.savedCount = (state.savedCount ?: 0) + 1
    refresh()
}
