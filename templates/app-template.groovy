// Goug Labs | John Goughenour | MIT | 0.2.0 | https://github.com/goug76/Hubitat
definition(name: "Goug Labs Sample Switch Observer", namespace: "gouglabs", author: "John Goughenour",
           description: "Observe switch events", category: "Convenience", iconUrl: "", iconX2Url: "")
preferences {
    section("Event source") {
        input "sourceSwitch", "capability.switch", title: "Switch", required: true
    }
}
void installed() { initialize() }
void updated() {
    unsubscribe()
    initialize()
}
void initialize() {
    subscribe(sourceSwitch, "switch", "switchHandler")
    state.lastSwitchValue = sourceSwitch.currentValue("switch")
}
void switchHandler(evt) { state.lastSwitchValue = evt.value }
