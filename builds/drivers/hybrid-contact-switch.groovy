// Generated from drivers/virtual/hybrid-contact-switch.groovy. Edit the source and rebuild.
/*
MIT License

Copyright (c) 2023 This Old Smart Home
Copyright (c) 2026 John Goughenour

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
*/
// Goug Labs | Derived from Virtual Hybrid Contact Switch v2.0.3
metadata {
    definition(name:'Goug Labs Virtual Hybrid Contact Switch', namespace:'gouglabs',
        author:'John Goughenour', singleThreaded:true,
        importUrl:'https://raw.githubusercontent.com/goug76/Hubitat/develop/builds/drivers/hybrid-contact-switch.groovy') {
        capability 'Sensor'
        capability 'Actuator'
        capability 'Switch'
        capability 'ContactSensor'
        capability 'Initialize'
        capability 'Refresh'
        command 'sendMqttOn'
        command 'sendMqttOff'
        attribute 'driverVersion','string'
        attribute 'mqttStatus','string'
        attribute 'mqttTopic','string'
    }
    preferences {
        input name:'autoOff',type:'number',title:'Auto off (seconds)',range:'0..86400',defaultValue:0,
            description:'Zero disables auto-off. Each On restarts the timer.'
        input name:'mqttEnabled',type:'bool',title:'Publish MQTT commands',defaultValue:false
        input name:'mqttBroker',type:'text',title:'Broker host and port',required:false,
            description:'host:1883 or ssl://host:8883. Plain TCP is unencrypted.'
        input name:'mqttUsername',type:'text',title:'MQTT username',required:false
        input name:'mqttPassword',type:'password',title:'MQTT password',required:false
        input name:'topicOverride',type:'text',title:'Full MQTT topic override',required:false,
            description:'Blank uses cmnd/ plus the lowercase device label with spaces replaced by underscores.'
        input name:'infoEnabled',type:'bool',title:'Log state changes',defaultValue:true
        input name:'debugEnabled',type:'bool',title:'Debug for 30 minutes',defaultValue:false
    }
}


boolean glIsDriver() { true }
def glLogOwner() { device }
String glComponentVersion() { '0.1.1' }

void installed() { initialize() }
void updated() { initialize() }
void uninstalled() {
    unschedule()
    glMqttStop()
}

void initialize() {
    glInitLogging()
    glMqttInitialize()
    sendEvent(name:'driverVersion',value:glComponentVersion())
    refresh()
}

private String activeTopic() {
    return settings.topicOverride?.trim() ?: ('cmnd/' + device.displayName.toLowerCase().replace(' ','_'))
}

private void updatePair(boolean active) {
    String sw = active ? 'on' : 'off'
    String contact = active ? 'open' : 'closed'
    if (device.currentValue('switch') != sw) {
        sendEvent(name:'switch',value:sw)
        glLogInfo("Switch is ${sw}")
    }
    if (device.currentValue('contact') != contact) sendEvent(name:'contact',value:contact)
}

private void stopTimer() {
    unschedule('autoOffDue')
    state.remove('onSince')
    state.remove('offAt')
}

private void scheduleOff() {
    unschedule('autoOffDue')
    int seconds = Math.max(0,Math.min(86400,(settings.autoOff ?: 0) as int))
    if (!seconds) { state.remove('offAt'); return }
    state.offAt = (state.onSince as long) + seconds * 1000L
    long remaining = (state.offAt as long) - now()
    if (remaining <= 0) {
        stopTimer()
        updatePair(false)
    } else runIn((int)Math.ceil(remaining / 1000.0d),'autoOffDue',[overwrite:true])
}

void refresh() {
    String topic = activeTopic()
    if (device.currentValue('mqttTopic') != topic) sendEvent(name:'mqttTopic',value:topic)
    boolean active = device.currentValue('switch') == 'on'
    if (active) {
        if (state.onSince == null) state.onSince = now()
        scheduleOff()
        if (state.onSince == null) return
    } else stopTimer()
    updatePair(active)
}

void autoOffDue() {
    if (state.offAt == null) return
    if (now() < (state.offAt as long)) { scheduleOff(); return }
    off()
}

void on() {
    state.onSince = now()
    updatePair(true)
    scheduleOff()
    sendMqttOn()
}

void off() {
    stopTimer()
    updatePair(false)
    sendMqttOff()
}

void sendMqttOn() { publishCommand('on') }
void sendMqttOff() { publishCommand('off') }

private void publishCommand(String payload) {
    if (settings.mqttEnabled != true) return
    String topic = activeTopic()
    if (device.currentValue('mqttTopic') != topic) sendEvent(name:'mqttTopic',value:topic)
    glLogDebug("MQTT command requested (${payload})")
    glMqttPublish(topic,payload)
}

// Included library: gouglabs.Logging
String glLoggingVersion() { '0.1.0' }

// The consumer selects the owner and supplies its own version string.
private String glLine(String message) {
    def owner = glLogOwner()
    String label = glIsDriver() ? owner.displayName : (owner.label ?: owner.name)
    return "${label} [v${glComponentVersion()}] ${message}"
}

void glLogInfo(String message) {
    if (settings.infoEnabled != false) log.info(glLine(message))
}

void glLogWarn(String message) { log.warn(glLine(message)) }
void glLogError(String message) { log.error(glLine(message)) }

void glLogDebug(String message) {
    if (settings.debugEnabled && state.glDebugUntil != null && now() < state.glDebugUntil) {
        log.debug(glLine(message))
    }
}

void glInitLogging() {
    unschedule('glExpireDebug')
    if (!settings.debugEnabled) {
        state.remove('glDebugUntil')
        return
    }
    if (state.glDebugUntil == null) state.glDebugUntil = now() + 1800000L
    glExpireDebug()
}

// Early callbacks (including a prior session's timer) preserve the active deadline.
void glExpireDebug() {
    if (state.glDebugUntil == null) return
    long remaining = (state.glDebugUntil as long) - now()
    if (remaining > 0 && settings.debugEnabled) {
        int delay = (int) Math.ceil(remaining / 1000.0d)
        runIn(delay, 'glExpireDebug', [overwrite: true])
        return
    }
    if (settings.debugEnabled) {
        glLogOwner().updateSetting('debugEnabled', [type: 'bool', value: 'false'])
    }
    state.remove('glDebugUntil')
}

// Included library: gouglabs.MqttPublisher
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
