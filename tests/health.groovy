def lib = new File('libraries/health.groovy').text
def src = new File('examples/health/test-driver.groovy').text
def memory = [:], prefs = [:], values = [:], jobs = [other:10], logs = []
def ctx = new Binding([state:memory, settings:prefs, metadata:{ closure -> }, now:{ 1751371200000L },
    location:[timeZone:TimeZone.getTimeZone('America/New_York')],
    device:[displayName:'Sample', currentValue:{ key -> values[key] }],
    sendEvent:{ event -> values[event.name] = event.value },
    runIn:{ delay,key,opts -> jobs[key] = delay }, unschedule:{ key -> jobs.remove(key) },
    log:[info:{ msg -> logs << msg }, warn:{ msg -> logs << msg }]])
def d = new GroovyShell(ctx).parse(src.replace('#include gouglabs.Health','') + '\n' + lib.substring(lib.indexOf('String glHealthVersion')))
d.run()
d.installed()
assert values.healthStatus == 'unknown' && jobs == [other:10]
d.simulateSuccess()
assert values.healthStatus == 'online' && values.lastSuccessfulCommunication.endsWith('EDT')
d.simulateFailure()
assert values.healthStatus == 'degraded'
d.initialize()
d.simulateFailure()
assert values.consecutiveFailures == 2 && values.healthStatus == 'degraded'
d.simulateFailure()
assert values.healthStatus == 'offline' && values.consecutiveFailures == 3
prefs.healthThreshold = 4
d.updated()
assert values.healthStatus == 'degraded'
d.glHealthRecover()
assert values.healthStatus == 'online' && values.consecutiveFailures == 0
prefs.healthEnabled = false
d.updated()
d.simulateFailure()
assert values.healthStatus == 'disabled' && values.consecutiveFailures == 0
prefs.healthEnabled = true
prefs.healthThreshold = 1
prefs.healthProbeEnabled = true
d.updated()
assert values.healthStatus == 'unknown' && jobs.glHealthCheck == 900
d.simulateOutage()
d.glHealthCheck()
assert values.healthStatus == 'offline' && jobs.glHealthCheck == 900
d.restoreConnection()
assert values.healthStatus == 'offline'
d.glHealthCheck()
assert values.healthStatus == 'online'
prefs.healthRecovery = false
d.simulateOutage()
d.glHealthCheck()
assert jobs == [other:10]
d.simulateSuccess()
assert jobs.glHealthCheck == 900
d.resetHealth()
assert values.healthStatus == 'unknown' && values.lastFailedCommunication == 'Never'

def deviceFor = { id, age, attrs ->
    [id:id,displayName:"Device <${id}>",hasAttribute:{ key -> attrs.containsKey(key) },
     currentValue:{ key -> attrs[key] },getLastActivity:{ age == null ? null : new Date(1751371200000L - age) }]
}
def custom = deviceFor(1, 0, [healthStatus:'offline',consecutiveFailures:3])
prefs.sensors = [custom,deviceFor(2,86400000L,[:]),deviceFor(3,null,[:])]
prefs.actuators = [custom,deviceFor(4,42,[:])]
def app = new GroovyShell(ctx).parse(new File('apps/device-health/device-health.groovy').text)
def rows = app.healthRows()
assert rows*.status == ['offline','quiet','unknown','recent']
assert rows[0].label == 'Device &lt;1&gt;' && rows[0].detail.endsWith('3')
println 'Health driver and app simulations passed'
