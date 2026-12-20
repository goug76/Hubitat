// Goug Labs | MIT | 0.1.0
metadata {
    definition(name: "Sample Driver", namespace: "gouglabs", author: "John Goughenour") {
        capability "Initialize"
    }
    preferences {
        input name: "debugEnabled", type: "bool", title: "Enable debug logging for 30 minutes", defaultValue: false
    }
}

def installed() { initialize() }
def updated() { initialize() }

def initialize() {
    unschedule("disableDebug")
    if (settings.debugEnabled) {
        runIn(1800, "disableDebug")
        log.debug "Driver initialized"
    }
}

def disableDebug() {
    device.updateSetting("debugEnabled", [value: "false", type: "bool"])
}
