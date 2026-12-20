// Goug Labs | MIT | 0.1.0
definition(name: "Sample App", namespace: "gouglabs", author: "John Goughenour",
           description: "Observe switch events", category: "Convenience", iconUrl: "", iconX2Url: "")
preferences {
    section("Event source") {
        input "sourceSwitch", "capability.switch", title: "Switch", required: true
    }
}
def installed() { initialize() }
def updated() {
    unsubscribe()
    initialize()
}
def initialize() { subscribe(sourceSwitch, "switch", "switchHandler") }
def switchHandler(evt) { state.lastSwitchValue = evt.value }
