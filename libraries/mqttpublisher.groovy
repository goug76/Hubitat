// Goug Labs | MIT | Based on This Old Smart Home's 2023 virtual switch
library(name:'MqttPublisher', namespace:'gouglabs', author:'John Goughenour',
    description:'Optional short-lived MQTT command publisher for Hubitat drivers')

String glMqttPublisherVersion() { '0.1.5' }

private void glMqttStatus(String status) {
    // A connect and publish can finish in the same Hubitat invocation.
    sendEvent(name:'mqttStatus',value:status)
}

private String glBrokerUri() {
    String value = settings.mqttBroker?.toString()?.trim() ?: ''
    if (!value.contains('://')) value = 'tcp://' + value
    if (!(value ==~ /(?:tcp|ssl):\/\/[a-zA-Z0-9_-]+(?:\.[a-zA-Z0-9_-]+)*:[0-9]{1,5}/)) return null
    int port = value.tokenize(':').last().toInteger()
    return port > 0 && port <= 65535 ? value : null
}

void glMqttStop() {
    unschedule('glMqttTimeout')
    unschedule('glMqttIdle')
    state.remove('glMqttPending')
    state.remove('glMqttDeadline')
    state.remove('glMqttIdleAt')
    try {
        interfaces.mqtt.disconnect()
    } catch (Exception ignored) {
        glLogDebug('MQTT disconnect unavailable')
    }
}

void glMqttInitialize() {
    glMqttStop()
    glMqttStatus(settings.mqttEnabled != true ? 'disabled' : (glBrokerUri() ? 'idle' : 'invalid broker'))
}

// Only fixed, sanitized messages are keys. Never store broker text or payloads.
private void glMqttWarn(String message, boolean submissionFailure = true) {
    if (submissionFailure) state.glMqttFailed = true
    long current = now()
    Map warnings = state.glMqttWarnings ?: [:]
    Long previous = warnings[message] as Long
    if (previous != null && current >= previous && current - previous < 60000L) return
    warnings[message] = current
    state.glMqttWarnings = warnings
    glLogWarn(message)
}

private void glMqttFail(String reason) {
    glMqttStatus(reason)
    glMqttWarn("MQTT ${reason}. No automatic replay.")
}

// Use the original driver's per-command lifecycle. Never retry a command
// after an ambiguous result, including a late callback from another session.
// True means the publish call returned without a detected error.
boolean glMqttPublish(String topic, String payload, boolean retain = false) {
    if (settings.mqttEnabled != true) return false
    String uri = glBrokerUri()
    if (!uri) { glMqttFail('invalid broker'); return false }
    if (!topic?.trim() || topic.contains('+') || topic.contains('#') || topic.find(/[\x00-\x1f]/)) {
        glMqttFail('invalid topic')
        return false
    }
    String stage = 'connect'
    try {
        String client = location.hub.name.toLowerCase().replace(' ','_') + '_' + device.getDeviceNetworkId()
        glMqttStatus('connecting')
        glLogDebug("MQTT direct connect (username supplied: ${settings.mqttUsername ? 'yes' : 'no'}, password supplied: ${settings.mqttPassword ? 'yes' : 'no'})")
        def opened = interfaces.mqtt.connect(uri,client,settings.mqttUsername,settings.mqttPassword)
        if (opened == false) {
            glMqttStatus('connection failed')
            glMqttWarn('MQTT connect returned false')
            return false
        }
        stage = 'publish'
        glLogDebug('MQTT connect returned, attempting publish')
        def accepted = interfaces.mqtt.publish(topic,payload,2,retain)
        if (accepted == false) {
            glMqttStatus('publish failed')
            glMqttWarn('MQTT publish returned false')
            return false
        }
        glMqttStatus('submitted')
        if (state.glMqttFailed) {
            state.remove('glMqttFailed')
            state.remove('glMqttWarnings')
            glLogInfo('MQTT submission recovered')
        }
        glLogDebug('MQTT publish returned. Verify receipt with the subscriber.')
        return true
    } catch (Exception failure) {
        String reason = glMqttReason(failure.message)
        if (reason == 'connection failed' && stage == 'publish') reason = 'publish failed'
        glMqttStatus(reason)
        glMqttWarn("MQTT ${stage} failed (${reason}). No automatic replay.")
        return false
    } finally {
        try { interfaces.mqtt.disconnect() }
        catch (Exception ignored) { glMqttWarn('MQTT disconnect failed', false) }
    }
}

// Return fixed strings only. Broker messages and exceptions may include credentials.
private String glMqttReason(String message) {
    String reason = (message ?: '').toLowerCase()
    if (reason.contains('not authorized') || reason.contains('not authorised') ||
        reason.contains('authentication') || reason.contains('password')) return 'authentication rejected'
    if (reason.contains('identifier rejected')) return 'client ID rejected'
    if (reason.contains('handshake') || reason.contains('certificate')) return 'TLS error'
    if (reason.contains('unknownhost') || reason.contains('unknown host')) return 'host lookup failed'
    if (reason.contains('not connected')) return 'client not connected'
    if (reason.contains('refused')) return 'connection refused'
    if (reason.contains('connection lost')) return 'connection lost'
    return 'connection failed'
}


// A callback has no command identifier. Log it without changing a newer result.
void mqttClientStatus(message) {
    String status = message?.toString()?.toLowerCase() ?: ''
    if (status.contains('connection succeeded')) glLogDebug('MQTT callback reported connection success')
    else if (status.contains('error') || status.contains('failed')) {
        glMqttWarn("MQTT callback reported ${glMqttReason(status)}", false)
    } else glLogDebug('MQTT status callback received')
}
