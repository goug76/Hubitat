// Run each script with a minimal fake Hubitat binding. No network or real devices.
def values = [:], events = [], timers = [:], prefs = [debugEnabled:true, staleMinutes:1]
def memory = [:], subscriptions = [], clock = 1000000L
def deviceStub = [currentValue:{ values[it] }, updateSetting:{ key, spec -> prefs[key] = spec.value.toBoolean() }]
def ctx = new Binding([
    metadata:{ Closure ignored -> }, definition:{ Map ignored -> }, preferences:{ Closure ignored -> },
    library:{ Map ignored -> }, device:deviceStub, settings:prefs, state:memory, now:{ clock },
    log:[debug:{ msg -> }, warn:{ msg -> }, info:{ msg -> }],
    sendEvent:{ e -> values[e.name] = e.value; events << e },
    unschedule:{ timers.remove(it) }, runIn:{ seconds, name, opts -> timers[name] = seconds },
    sourceSwitch:[currentValue:{ 'off' }], subscribe:{ a,b,c -> subscriptions << c },
    unsubscribe:{ subscriptions.clear() }
])
def loadTemplate = { name ->
    def script = new GroovyShell(ctx).parse(new File("templates/${name}-template.groovy").getText("UTF-8"), "${name}Template.groovy")
    script.run()
    script
}
def d = loadTemplate('driver')
d.installed()
assert values.reportStatus == 'unknown' && !values.containsKey('contact')
d.refresh()
assert !values.containsKey('contact')
d.simulateOpen()
assert values.contact == 'open' && values.reportStatus == 'current'
clock += 10000
d.refresh()
assert events.count { it.name == 'contact' } == 1
assert values.lastReportMs == clock
clock += 50000
d.initialize()
assert timers.checkReportAge == 10 && timers.disableDebug == 1740
clock += 10000
d.checkReportAge()
assert values.reportStatus == 'stale' && values.contact == 'open'
d.simulateClosed()
assert values.reportStatus == 'current' && values.contact == 'closed'
d.simulateTimeout()
d.updated()
assert values.reportStatus == 'stale' && values.contact == 'closed'
memory.sourceContact = 'invalid'
d.refresh()
assert values.contact == 'closed' && values.reportStatus == 'stale'
d.simulateOpen()
assert values.reportStatus == 'current'
clock += 1800000
d.configure()
assert !prefs.debugEnabled && !timers.containsKey('disableDebug')
d.updated()
assert values.reportStatus == 'stale'
def app = loadTemplate('app')
app.installed()
app.updated()
assert subscriptions == ['switchHandler'] && memory.lastSwitchValue == 'off'
app.switchHandler([value:'on'])
assert memory.lastSwitchValue == 'on'
def lib = loadTemplate('library')
assert lib.gougCleanText('  sample ') == 'sample'
assert lib.gougCleanText(null) == ''
println 'Template simulations passed'
