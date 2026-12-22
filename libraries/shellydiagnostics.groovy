// Goug Labs | MIT
library(name: 'ShellyDiagnostics', namespace: 'gouglabs', author: 'John Goughenour',
    description: 'Read-only firmware and status diagnostics using ShellyRpc, Http and Utilities')

String glShellyDiagnosticsVersion() { '0.1.0' }

void glShellyFirmware(String host) {
    Map info = glShellyHost(host) ? glHttpRead("http://${host}/rpc/Shelly.GetDeviceInfo") : null
    String version = info?.ver instanceof String && info.ver.trim() ? info.ver.trim() : 'unavailable'
    if (device.currentValue('firmwareVersion') != version) sendEvent(name:'firmwareVersion',value:version)
}

void glShellyMetrics(Map packet) {
    def wifi = packet?.wifi
    def sys = packet?.sys
    if (wifi instanceof Map && wifi.rssi instanceof Number && wifi.rssi >= -127 && wifi.rssi <= 0) {
        int signal = wifi.rssi.intValue()
        if (device.currentValue('rssi') != signal) sendEvent(name:'rssi',value:signal,unit:'dBm')
    }
    if (sys instanceof Map && sys.uptime instanceof Number && sys.uptime >= 0) {
        String duration = glFormatDuration(sys.uptime.longValue() * 1000L)
        if (duration && device.currentValue('uptime') != duration) sendEvent(name:'uptime',value:duration)
    }
}
