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

#include gouglabs.Logging
#include gouglabs.MqttPublisher

boolean glIsDriver() { true }
def glLogOwner() { device }
String driverVersion() { '1.0.0' }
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
