// Reload using the same stored state and settings, as on an in-place update.
def settingsMap = [:], memory = [:], values = [:]
def load = { source ->
    def binding = new Binding([settings:settingsMap, state:memory, metadata:{ c -> },
        sendEvent:{ e -> values[e.name] = e.value }])
    def driver = new GroovyShell(binding).parse(source)
    driver.run()
    driver
}
def source = new File('builds/drivers/hpm-test.groovy').getText('UTF-8')
assert !source.contains('#include')
assert source.contains("input name: 'marker', type: 'text'")
assert source.contains("attribute 'testMarker', 'string'")
def d = load(source)
d.installed()
assert values.testCount == 0 && values.testMarker == 'Baseline'
settingsMap.marker = "   "
d.updated()
assert values.testMarker == "Baseline"
settingsMap.marker = 'Home HPM'
d.updated()
2.times { d.recordTest() }
def version = d.driverVersion()
assert values.driverVersion == version
def replacement = source.replace("'${version}'", "'9.9.9-test'")
def upgraded = load(replacement)
upgraded.initialize()
assert values.driverVersion == '9.9.9-test'
assert values.testCount == 2 && values.testMarker == 'Home HPM'
def repaired = load(source)
repaired.refresh()
assert values.driverVersion == version && values.testCount == 2 && values.testMarker == 'Home HPM'
println 'HPM sample driver reload checks passed'
