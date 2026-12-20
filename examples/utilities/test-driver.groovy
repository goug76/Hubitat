// Goug Labs | MIT | Virtual test only
metadata {
    definition(name: 'Goug Labs Utilities Test', namespace: 'gouglabs', author: 'John Goughenour') {
        command 'testUtilities'
        attribute 'testResult', 'string'
        attribute 'lastTest', 'string'
        attribute 'sampleDuration', 'string'
        attribute 'utilitiesVersion', 'string'
    }
}

#include gouglabs.Utilities

void testUtilities() {
    long stamp = now()
    String formatted = glFormatTimestamp(stamp)
    String duration = glFormatDuration(93784000L)
    def checks = [
        timestamp: formatted != null && formatted.length() > 0,
        duration: duration == '1 day, 2 hours, 3 minutes, 4 seconds',
        elapsed: glTimeSince(stamp) >= 0L,
        deadline: glIsExpired(stamp) == true,
        integer: glToInteger(' 42 ') == 42,
        decimal: glToDecimal('3.50') == 3.5,
        booleanValue: glToBoolean('OFF') == false && glToBoolean('unknown') == null,
        clamp: glClamp(110, 0, 100) == 100,
        blank: glIsBlank('  '),
        truncate: glTruncate('Hubitat', 3) == 'Hub',
        mask: glMask('sample') == '****',
        clean: glCleanString('  test   device ') == 'test device'
    ]
    def failed = checks.findAll { key, passed -> !passed }.keySet()
    sendEvent(name: 'utilitiesVersion', value: glUtilitiesVersion())
    sendEvent(name: 'lastTest', value: formatted ?: 'Unavailable')
    sendEvent(name: 'sampleDuration', value: duration ?: 'Unavailable')
    sendEvent(name: 'testResult', value: failed ? 'Failed - ' + failed.join(', ') : '12/12 passed')
}
