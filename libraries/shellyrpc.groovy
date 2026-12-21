// Goug Labs | MIT
library(name: 'ShellyRpc', namespace: 'gouglabs', author: 'John Goughenour',
    description: 'Read-only Shelly status over HTTP and WebSocket')

String glShellyRpcVersion() { '0.1.0' }

boolean glShellyHost(String host) {
    if (!(host ==~ /(?:10\.|192\.168\.|172\.(?:1[6-9]|2[0-9]|3[01])\.).*/)) return false
    def parts = host.tokenize('.')
    return parts.size() == 4 && parts.join('.') == host &&
        parts.every { it ==~ /0|[1-9][0-9]{0,2}/ && it.toInteger() <= 255 }
}

Map glShellyStatus(String host) {
    return glShellyHost(host) ? glHttpRead("http://${host}/rpc/Shelly.GetStatus") : null
}

String glShellySubscribe(String source) {
    return groovy.json.JsonOutput.toJson([id:1,src:source,method:'Shelly.GetStatus'])
}

Map glShellyFrame(String raw) {
    try {
        def frame = new groovy.json.JsonSlurper().parseText(raw)
        if (!(frame instanceof Map) || frame.error != null) return null
        if (frame.id == 1 && frame.result instanceof Map) return frame.result
        if (frame.method in ['NotifyStatus','NotifyFullStatus'] && frame.params instanceof Map) return frame.params
        if (frame.method == 'NotifyEvent' && frame.params instanceof Map &&
            frame.params.events instanceof List && frame.params.events.any { it instanceof Map && it.component == 'input:0' }) {
            return [confirmInput:true]
        }
    } catch (Exception ignored) {
        return null
    }
    return null
}
