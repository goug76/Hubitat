// Goug Labs | MIT | Virtual device only. No network requests.
metadata {
    definition(name:'Goug Labs Health Test', namespace:'gouglabs', author:'John Goughenour') {
        capability 'Sensor'
        capability 'Initialize'
        attribute 'healthStatus', 'enum', ['unknown','online','degraded','offline','disabled']
        attribute 'consecutiveFailures', 'number'
        attribute 'lastSuccessfulCommunication', 'string'
        attribute 'lastFailedCommunication', 'string'
        command 'simulateSuccess'
        command 'simulateFailure'
        command 'resetHealth'
        command 'simulateOutage'
        command 'restoreConnection'
    }
    preferences {
        input name:'healthEnabled', type:'bool', title:'Enable health monitoring', defaultValue:true
        input name:'healthThreshold', type:'number', title:'Failures before offline', range:'1..20', defaultValue:3
        input name:'healthProbeEnabled', type:'bool', title:'Schedule simulated status reads', defaultValue:false
        input name:'healthInterval', type:'number', title:'Check interval (minutes)', range:'1..1440', defaultValue:15
        input name:'healthRecovery', type:'bool', title:'Continue scheduled reads while offline', defaultValue:true
        input name:'healthLogging', type:'bool', title:'Log health changes', defaultValue:true
    }
}
#include gouglabs.Health

String glComponentVersion() { '0.1.0' }
void installed() { glHealthReset(); initialize() }
void updated() { initialize() }
void initialize() { glHealthInitialize() }
void simulateSuccess() { glHealthSuccess() }
void simulateFailure() { glHealthFailure() }
void resetHealth() { glHealthReset() }
void simulateOutage() { state.mockDown = true }
void restoreConnection() { state.mockDown = false }
Boolean glHealthProbe() { return !state.mockDown }
