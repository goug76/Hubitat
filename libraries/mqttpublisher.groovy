// Goug Labs | MIT | Based on This Old Smart Home's 2023 virtual switch
library(name:'MqttPublisher', namespace:'gouglabs', author:'John Goughenour',
    description:'Optional short-lived MQTT command publisher for Hubitat drivers')

String glMqttPublisherVersion() { '0.1.1' }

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

private void glMqttFail(String reason) {
    glMqttStop()
    glMqttStatus(reason)
    glLogWarn("MQTT ${reason}. No automatic replay.")
}

void glMqttTimeout() {
    if (!state.glMqttDeadline) return
    long left = (state.glMqttDeadline as long) - now()
    if (left <= 0) { glMqttFail('connection timeout'); return }
    try {
        if (interfaces.mqtt.isConnected()) {
            glLogDebug('MQTT ready on scheduled check')
            glMqttFlush()
        } else {
            runIn(1,'glMqttTimeout',[overwrite:true])
        }
    } catch (Exception ignored) {
        glMqttFail('status unavailable')
    }
}

void glMqttIdle() {
    if (!state.glMqttIdleAt) return
    long left = (state.glMqttIdleAt as long) - now()
    if (left > 0) runIn((int)Math.ceil(left / 1000.0d),'glMqttIdle',[overwrite:true])
    else {
        glMqttStop()
        glMqttStatus('idle')
    }
}

// Limited to short, non-sensitive command strings. Never log connection details.
void glMqttPublish(String topic, String payload) {
    if (settings.mqttEnabled != true) return
    String uri = glBrokerUri()
    if (!uri) { glMqttFail('invalid broker'); return }
    if (!topic?.trim() || topic.contains('+') || topic.contains('#') || topic.find(/[\x00-\x1f]/)) {
        glMqttFail('invalid topic')
        return
    }
    try {
        if (state.glMqttDeadline && now() >= (state.glMqttDeadline as long)) glMqttFail('connection timeout')
        List queue = (state.glMqttPending ?: []) as List
        if (queue.size() >= 8) { glMqttFail('queue full'); return }
        state.glMqttPending = queue + [[topic:topic, payload:payload]]
        state.remove('glMqttIdleAt')
        unschedule('glMqttIdle')
        if (interfaces.mqtt.isConnected()) { glMqttFlush(); return }
        if (state.glMqttDeadline) return
        state.glMqttDeadline = now() + 10000L
        runIn(1,'glMqttTimeout',[overwrite:true])
        glMqttStatus('connecting')
        String client = location.hub.name.toLowerCase().replace(' ','_') + '_' + device.getDeviceNetworkId()
        glLogDebug('MQTT starting connection')
        interfaces.mqtt.connect(uri,client,settings.mqttUsername ?: null,settings.mqttPassword ?: null)
        if (state.glMqttPending && interfaces.mqtt.isConnected()) {
            glLogDebug('MQTT ready on connect return')
            glMqttFlush()
        } else if (state.glMqttPending) glLogDebug('MQTT awaiting callback or scheduled check')
    } catch (Exception failure) {
        glMqttFail(glMqttReason(failure.message))
    }
}

private void glMqttFlush() {
    if (!state.glMqttPending || settings.mqttEnabled != true) return
    if (state.glMqttDeadline && now() >= (state.glMqttDeadline as long)) {
        glMqttFail('connection timeout')
        return
    }
    List pending = state.glMqttPending as List
    state.remove('glMqttPending')
    state.remove('glMqttDeadline')
    unschedule('glMqttTimeout')
    try {
        pending.each { item -> interfaces.mqtt.publish(item.topic, item.payload, 2, false) }
        glLogDebug("MQTT submitted ${pending.size()} message(s)")
        glMqttStatus('submitted')
        state.glMqttIdleAt = now() + 15000L
        runIn(15,'glMqttIdle',[overwrite:true])
    } catch (Exception ignored) {
        glMqttFail('publish failed')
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
    if (reason.contains('refused')) return 'connection refused'
    if (reason.contains('connection lost')) return 'connection lost'
    return 'connection failed'
}

void mqttClientStatus(message) {
    try {
        String status = message?.toString() ?: ''
        if (!state.glMqttPending && !state.glMqttIdleAt) {
            if (interfaces.mqtt.isConnected()) interfaces.mqtt.disconnect()
            return
        }
        if (status.contains('Connection succeeded') && state.glMqttPending) {
            // The explicit success callback can lead the isConnected flag.
            glLogDebug('MQTT ready on success callback')
            glMqttFlush()
        } else if (interfaces.mqtt.isConnected()) glMqttFlush()
        else if (status.toLowerCase().contains('error')) glMqttFail(glMqttReason(status))
    } catch (Exception ignored) {
        glMqttFail('status unavailable')
    }
}
