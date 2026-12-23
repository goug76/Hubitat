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
// Goug Labs | Derived from This Old Smart Home MQTT Notifications v1.0.4
metadata {
    definition(name: 'Goug Labs MQTT Notifications', namespace: 'gouglabs',
        author:'John Goughenour', singleThreaded:true,
        importUrl:'https://raw.githubusercontent.com/goug76/Hubitat/develop/builds/drivers/mqtt-notifications.groovy') {
        command 'resetStatistics'
        attribute 'notificationsSubmitted','number'
        attribute 'notificationsFailed','number'
        attribute 'notificationsSkipped','number'
        capability 'Notification'
        capability 'Initialize'
        capability 'Actuator'
        attribute 'driverVersion','string'
        attribute 'mqttStatus','string'
    }
    preferences {
        input name:'payloadFormat',type:'enum',title:'Payload format',defaultValue:'text',
            options:['text':'Plain text','json':'JSON (message and timestamp)'],
            description:'Keep plain text for existing announcement routines. JSON includes a Unix timestamp in milliseconds.'
        input name:'mqttEnabled',type:'bool',title:'Publish notifications',defaultValue:false
        input name:'mqttBroker',type:'text',title:'Broker host and port',required:false,
            description:'host:1883 or ssl://host:8883. Plain TCP is unencrypted.'
        input name:'mqttUsername',type:'text',title:'MQTT username',required:false
        input name:'mqttPassword',type:'password',title:'MQTT password',required:false
        input name:'mqttTopic',type:'text',title:'Notification topic',required:false,
            description:'Use the exact topic your subscriber listens to. No wildcards.'
        input name:'infoEnabled',type:'bool',title:'Log notification requests without message text',defaultValue:true
        input name:'debugEnabled',type:'bool',title:'Debug for 30 minutes',defaultValue:false
    }
}

#include gouglabs.Logging
#include gouglabs.MqttPublisher

String driverVersion() { '1.0.0' }
String glComponentVersion() { driverVersion() }
boolean glIsDriver() { true }
def glLogOwner() { device }

void installed() { initialize() }
void updated() { initialize() }
void uninstalled() {
    unschedule()
    glMqttStop()
}

void initialize() {
    glInitLogging()
    ['notificationsSubmitted','notificationsFailed','notificationsSkipped'].each { key ->
        if (state[key] == null) state[key] = 0L
        if (device.currentValue(key) != state[key]) sendEvent(name:key,value:state[key])
    }
    glMqttInitialize()
    sendEvent(name:'driverVersion',value:driverVersion())
    if (settings.mqttEnabled == true && glBrokerUri() && !validNotificationTopic()) {
        glMqttStatus('invalid topic')
    }
}

private boolean validNotificationTopic() {
    String topic = settings.mqttTopic
    return topic?.trim() && !topic.find(/[+#\x00-\x1f]/)
}

private void setCount(String key, long count) {
    state[key] = count
    sendEvent(name:key,value:count)
}

private void incrementCount(String key) {
    setCount(key, ((state[key] ?: 0L) as long) + 1L)
}

void resetStatistics() {
    setCount('notificationsSubmitted',0L)
    setCount('notificationsFailed',0L)
    setCount('notificationsSkipped',0L)
}

void deviceNotification(message) {
    if (settings.mqttEnabled != true) {
        glMqttStatus('disabled')
        incrementCount('notificationsSkipped')
        glLogWarn('Notification skipped because publishing is disabled')
        return
    }
    String payload = message?.toString()
    if (!payload?.trim()) {
        glMqttStatus('empty message')
        incrementCount('notificationsSkipped')
        glLogWarn('Skipped blank notification')
        return
    }
    glLogInfo('MQTT notification requested')
    if (settings.payloadFormat == 'json') {
        payload = groovy.json.JsonOutput.toJson([message:payload,timestamp:now()])
    }
    boolean submitted = glMqttPublish(settings.mqttTopic, payload)
    incrementCount(submitted ? 'notificationsSubmitted' : 'notificationsFailed')
}
