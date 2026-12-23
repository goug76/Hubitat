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
    definition(name: 'Goug Labs Virtual Hybrid Contact Switch', namespace: 'gouglabs',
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
        input name:'mqttMode',type:'enum',title:'MQTT publishing mode',defaultValue:'all',
            options:['all':'All commands','on':'On commands only','off':'Off commands only',
                     'manual':'Manual only (Send MQTT buttons)','explicit':'Exclude automatic Off'],
            description:'Filters switch commands only. Send MQTT On and Off work in every mode when MQTT is enabled.'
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
String driverVersion() { '1.0.1' }
String glComponentVersion() { driverVersion() }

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
    turnOff(true)
}

void on() {
    state.onSince = now()
    updatePair(true)
    scheduleOff()
    publishSwitch('on',false)
}

void off() { turnOff(false) }

private void turnOff(boolean automatic) {
    stopTimer()
    updatePair(false)
    publishSwitch('off',automatic)
}

private void publishSwitch(String payload, boolean automatic) {
    String mode = settings.mqttMode ?: 'all'
    if (mode == 'all' || mode == payload || (mode == 'explicit' && !automatic)) {
        publishCommand(payload)
    }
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
