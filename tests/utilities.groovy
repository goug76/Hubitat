def source = new File('libraries/utilities.groovy').getText('UTF-8')
assert !source.contains('#include')
def values = [:]
def zone = [timeZone:TimeZone.getTimeZone('America/New_York')]
def ctx = new Binding([location:zone, now:{ 10000L }, metadata:{ ignored -> },
    library:{ spec -> assert spec.name == 'Utilities' && spec.namespace == 'gouglabs' },
    sendEvent:{ e -> values[e.name] = e.value }])
def u = new GroovyShell(ctx).parse(source)
u.run()
assert u.glFormatTimestamp(0).endsWith('EST')
assert u.glFormatTimestamp('1751371200000') == 'Jul 1, 2025 8:00:00 AM EDT'
zone.timeZone = null
assert u.glFormatTimestamp(0).endsWith('UTC')
assert u.glFormatDuration(999) == '0 seconds'
assert u.glFormatDuration(3601000) == '1 hour, 1 second'
assert u.glFormatDuration(2592000000L) == '30 days'
assert u.glTimeSince(9999) == 1L && u.glTimeSince(10001) == 0L
assert u.glIsExpired(10000) && !u.glIsExpired(10001)
[null, '', -1, 'abc', 0.5, '9223372036854775808'].each { bad ->
    assert u.glFormatTimestamp(bad) == null && u.glFormatDuration(bad) == null
    assert u.glTimeSince(bad) == null && u.glIsExpired(bad) == null
}
assert u.glToInteger('-2147483648') == Integer.MIN_VALUE
assert u.glToInteger('2147483648') == null && u.glToInteger('1.5') == null
assert u.glToDecimal('-.5') == -0.5 && u.glToDecimal('NaN') == null
assert u.glToDecimal('1e6') == null && u.glToDecimal(null) == null
[true,1,' on ','YES'].each { assert u.glToBoolean(it) == true }
[false,0,'OFF','no'].each { assert u.glToBoolean(it) == false }
assert u.glToBoolean(null) == null && u.glToBoolean(2) == null
assert u.glClamp(-1,0,10) == 0 && u.glClamp('2.1',0,10) == 2.1
assert u.glClamp(0,2,1) == null && u.glClamp(null,0,1) == null
assert u.glIsBlank(null) && u.glIsBlank('\u00a0') && !u.glIsBlank(false)
assert u.glCleanString(' a\t\nb ') == 'a b' && u.glCleanString(0) == '0'
assert u.glMask(null) == '' && u.glMask('x') == '****'
assert u.glTruncate('🔧abc',1) == '🔧' && u.glTruncate('a',0) == ''
assert u.glTruncate('abc',-1) == null && u.glTruncate(null,2) == ''
def driver = new File('examples/utilities/test-driver.groovy').getText('UTF-8')
def script = new GroovyShell(ctx).parse(driver.replace('#include gouglabs.Utilities','') +
    '\n' + source.substring(source.indexOf('String glUtilitiesVersion')))
script.run()
script.testUtilities()
assert values.testResult == '12/12 passed' && values.utilitiesVersion == '0.1.0'
println 'Utilities and virtual driver checks passed'
