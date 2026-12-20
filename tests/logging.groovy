// Simulate the method expansion and independent state of each Hubitat consumer.
def libraryText = new File('libraries/logging.groovy').getText('UTF-8')
assert libraryText.contains("name: 'Logging'") && libraryText.contains("namespace: 'gouglabs'")
def methods = libraryText.substring(libraryText.indexOf('String glLoggingVersion'))
['virtual-switch', 'switch-observer'].each { name ->
    boolean driver = name == 'virtual-switch'
    def src = new File("examples/logging/${name}.groovy").getText('UTF-8')
    assert src.readLines().count { it == '#include gouglabs.Logging' } == 1
    def lines = [], timers = [other:5], memory = [:], prefs = [:], events = [], subs = []
    long clock = 1234567L
    def owner = [updateSetting:{ k,spec ->
        assert spec == [type:'bool',value:'false']
        prefs[k] = false
    }]
    if (driver) {
        owner.displayName = 'Switch'
        owner.currentValue = { key -> events ? events.last().value : null }
    } else {
        owner.name = 'Observer'
    }
    def env = new Binding([
        metadata:{ ignored -> }, definition:{ ignored -> }, preferences:{ ignored -> },
        state:memory, settings:prefs, now:{ clock }, location:[:], sourceSwitch:[:],
        log:['info','warn','error','debug'].collectEntries { level ->
            [(level):{ msg -> lines << [level,msg] }]
        },
        subscribe:{ a,b,c -> subs << c }, unsubscribe:{ subs.clear() },
        sendEvent:{ e -> events << e }, unschedule:{ key -> timers.remove(key) },
        runIn:{ seconds,key,opt -> assert opt.overwrite; timers[key] = seconds }
    ])
    env.setVariable(driver ? 'device' : 'app', owner)
    def code = src.replace('#include gouglabs.Logging','') + '\n' + methods
    def unit = new GroovyShell(env).parse(code)
    unit.installed()
    unit.glLogInfo('hello')
    assert lines == [['info', (driver ? 'Switch' : 'Observer') + ' [v0.1.0] hello']]
    prefs.infoEnabled = false
    unit.glLogInfo('hidden')
    unit.glLogDebug('hidden')
    unit.glLogWarn('warning')
    unit.glLogError('error')
    assert lines*.first() == ['info','warn','error']
    prefs.debugEnabled = true
    unit.updated()
    assert timers.glExpireDebug == 1800
    clock += 60000L
    if (driver) unit.initialize() else unit.restoreLogging(null)
    assert timers.glExpireDebug == 1740
    lines.clear()
    prefs.infoEnabled = true
    if (driver) {
        unit.testLogging()
        assert lines*.first() == ['debug','info','warn','error']
        assert !events
        unit.on()
        unit.on()
        unit.off()
        assert events*.value == ['on','off']
    } else {
        assert subs == ['switchHandler','restoreLogging']
        owner.label = 'Custom'
        unit.switchHandler([value:'on'])
        assert lines.last() == ['info','Custom [v0.1.0] Observed on']
    }
    clock += 1740000L
    lines.clear()
    unit.glLogDebug('late callback')
    assert !lines
    timers.remove('glExpireDebug')
    unit.glExpireDebug()
    assert !prefs.debugEnabled && !memory.glDebugUntil
    prefs.debugEnabled = true
    unit.updated()
    unit.glExpireDebug()
    assert timers.glExpireDebug == 1800
    prefs.debugEnabled = false
    unit.updated()
    assert timers == [other:5] && !memory.glDebugUntil
}
println 'Shared logging simulations passed'
