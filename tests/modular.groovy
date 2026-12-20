// Compare native-style appended methods with the actual importable scripts.
def loadSource = { path ->
    def text = new File(path).getText('UTF-8')
    def parts = []
    text.readLines().findAll { it.startsWith('#include ') }.each { line ->
        def name = line.tokenize('.').last()
        def library = new File("libraries/${name.toLowerCase()}.groovy").getText('UTF-8')
        parts << library.readLines().dropWhile { !it.trim().endsWith(')') }.drop(1).join('\n')
        text = text.replace(line, '')
    }
    text + '\n' + parts.join('\n')
}
def exercise = { path ->
    def events = [], values = [:], jobs = [:], memory = [:], messages = [], subs = []
    def prefs = [debugEnabled:true, staleMinutes:1]
    long clock = 1751371200000L
    def ctx = new Binding([
        device:[displayName:'Demo', currentValue:{ values[it] }, updateSetting:{ k,s -> prefs[k]=s.value.toBoolean() }],
        metadata:{ c -> }, state:memory, settings:prefs, now:{ clock },
        location:[timeZone:TimeZone.getTimeZone('America/New_York')],
        sendEvent:{ e -> events << e; values[e.name]=e.value },
        unschedule:{ jobs.remove(it) }, runIn:{ delay,k,o -> jobs[k]=delay },
        log:['debug','info','warn','error'].collectEntries { level -> [(level):{ m -> messages << m.toString() }] },
        definition:{ m -> }, preferences:{ c -> }, app:[name:'Observer'], sourceSwitch:[:],
        subscribe:{ a,b,c -> subs << c }, unsubscribe:{ subs.clear() }
    ])
    def unit = new GroovyShell(ctx).parse(loadSource(path))
    unit.run()
    unit.installed()
    if (path.contains('observer')) {
        unit.updated()
        unit.switchHandler([value:'on'])
        assert subs == ['switchHandler','restoreLogging']
        assert messages.last().endsWith('Observed on')
    } else {
        assert values.reportStatus == 'unknown' && values.healthStatus == 'unknown' && !values.contact
        unit.simulateOpen()
        assert values.contact == 'open' && values.healthStatus == 'online'
        assert values.lastReport.endsWith('EDT') && jobs.checkReportAge == 60
        clock += 10000
        unit.refresh()
        assert events.count { it.name == 'contact' } == 1
        clock += 60000
        unit.checkReportAge()
        assert values.reportStatus == 'stale' && values.healthStatus == 'online'
        unit.simulateClosed()
        def stamp = values.lastReport
        unit.simulateTimeout()
        unit.configure()
        assert values.healthStatus == 'degraded' && values.reportStatus == 'stale'
        assert jobs.glExpireDebug == 1730 && !jobs.checkReportAge
        unit.simulateTimeout()
        unit.simulateTimeout()
        assert values.healthStatus == 'offline' && values.consecutiveFailures == 3
        assert values.contact == 'closed' && values.lastReport == stamp
        unit.simulateOpen()
        assert values.healthStatus == 'online' && values.reportStatus == 'current'
        assert values.consecutiveFailures == 0 && values.contact == 'open'
        prefs.healthEnabled = false
        unit.updated()
        unit.simulateTimeout()
        assert values.healthStatus == 'disabled' && values.reportStatus == 'stale'
        clock += 1800000
        unit.initialize()
        assert !prefs.debugEnabled && !jobs.glExpireDebug
    }
    return [events, jobs, messages, subs]
}
assert exercise('templates/modular-contact.groovy') == exercise('builds/drivers/modular-contact.groovy')
assert exercise('examples/logging/switch-observer.groovy') == exercise('builds/apps/switch-observer.groovy')
println 'Source and standalone simulations agree'
