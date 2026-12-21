// Generated from packages/development/hpm-test/source.groovy. Edit the source and rebuild.
// Goug Labs | John Goughenour | MIT | Virtual HPM lifecycle test only
metadata {
    definition(name: 'Goug Labs HPM Test', namespace: 'gouglabs', author: 'John Goughenour') {
        capability 'Initialize'
        capability 'Refresh'
        attribute 'driverVersion', 'string'
        attribute 'testMarker', 'string'
        attribute 'testCount', 'number'
        command 'recordTest'
    }
    preferences {
        input name: 'marker', type: 'string', title: 'Test marker', defaultValue: 'Baseline',
              description: 'Enter a short non-sensitive value to compare after an update.'
    }
}


String driverVersion() { '0.1.0' }
void installed() { initialize() }
void updated() { initialize() }
void initialize() { refresh() }
void refresh() {
    String marker = glTruncate(glCleanString(settings.marker), 48) ?: 'Baseline'
    sendEvent(name: 'driverVersion', value: driverVersion())
    sendEvent(name: 'testMarker', value: marker)
    sendEvent(name: 'testCount', value: state.savedCount ?: 0)
}
void recordTest() {
    state.savedCount = (state.savedCount ?: 0) + 1
    refresh()
}

// Included library: gouglabs.Utilities
String glUtilitiesVersion() { '0.1.0' }

// Time inputs are nonnegative whole milliseconds. Zero is a valid timestamp.
private Long glReadMillis(value) {
    String text = value?.toString()?.trim()
    if (!text || !(text ==~ /[0-9]{1,19}/)) return null
    try { return text.toLong() } catch (NumberFormatException ignored) { return null }
}

String glFormatTimestamp(value) {
    Long ms = glReadMillis(value)
    if (ms == null) return null
    return new Date(ms).format('MMM d, yyyy h:mm:ss a z', location.timeZone ?: TimeZone.getTimeZone('UTC'))
}

String glFormatDuration(value) {
    Long ms = glReadMillis(value)
    if (ms == null) return null
    long seconds = ms.intdiv(1000L)
    def parts = []
    [day:86400L, hour:3600L, minute:60L, second:1L].each { unit, size ->
        long count = seconds.intdiv(size)
        if (count > 0) parts << (count.toString() + ' ' + unit + (count == 1 ? '' : 's'))
        seconds = seconds % size
    }
    return parts ? parts.join(', ') : '0 seconds'
}

Long glTimeSince(value) {
    Long ms = glReadMillis(value)
    return ms == null ? null : Math.max(0L, now() - ms)
}

Boolean glIsExpired(value) {
    Long deadline = glReadMillis(value)
    return deadline == null ? null : now() >= deadline
}

// A failed conversion stays distinct from zero or false.
Integer glToInteger(value) {
    String text = value?.toString()?.trim()
    if (!text || !(text ==~ /[+-]?[0-9]+/)) return null
    try { return text.toInteger() } catch (NumberFormatException ignored) { return null }
}

BigDecimal glToDecimal(value) {
    String text = value?.toString()?.trim()
    if (!text || !(text ==~ /[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)/)) return null
    return text.toBigDecimal()
}

Boolean glToBoolean(value) {
    switch (value?.toString()?.trim()?.toLowerCase()) {
        case ['true', 'yes', 'on', '1']: return true
        case ['false', 'no', 'off', '0']: return false
        default: return null
    }
}

BigDecimal glClamp(value, minimum, maximum) {
    BigDecimal n = glToDecimal(value)
    BigDecimal low = glToDecimal(minimum)
    BigDecimal high = glToDecimal(maximum)
    if (n == null || low == null || high == null || low > high) return null
    return n < low ? low : (n > high ? high : n)
}

boolean glIsBlank(value) { return glCleanString(value).isEmpty() }

String glCleanString(value) {
    return value == null ? '' : value.toString().replaceAll(/(?U)\s+/, ' ').trim()
}

String glTruncate(value, limit) {
    Integer length = glToInteger(limit)
    if (length == null || length < 0) return null
    String text = value == null ? '' : value.toString()
    if (text.codePointCount(0, text.length()) <= length) return text
    return text.substring(0, text.offsetByCodePoints(0, length))
}

String glMask(value) { return glIsBlank(value) ? '' : '****' }
