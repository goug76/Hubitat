// Generated from drivers/xfinity/xfinity-contact.groovy. Edit the source and rebuild.
/**
 *  Xfinity Contact Sensor
 *
 *  MIT License
 *
 *  Copyright (c) 2023 This Old Smart Home
 *
 *  Permission is hereby granted, free of charge, to any person obtaining a copy
 *  of this software and associated documentation files (the "Software"), to deal
 *  in the Software without restriction, including without limitation the rights
 *  to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 *  copies of the Software, and to permit persons to whom the Software is
 *  furnished to do so, subject to the following conditions:
 *
 *  The above copyright notice and this permission notice shall be included in all
 *  copies or substantial portions of the Software.
 *
 *  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *  IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 *  FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 *  AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 *  LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 *  OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 *  SOFTWARE.
 *
 */
// Goug Labs | Adapted from TOSH-SmartHome v2.0.2
// https://github.com/goug76/Hubitat/tree/develop/drivers/xfinity
metadata {
    definition(name: 'Goug Labs Xfinity Contact Sensor', namespace: 'gouglabs',
        author: 'John Goughenour', singleThreaded:true,
        importUrl:'https://raw.githubusercontent.com/goug76/Hubitat/develop/builds/drivers/xfinity-contact.groovy') {
        capability 'Initialize'
        attribute 'driverVersion','string'
        attribute 'mqttStatus','string'
        attribute 'batteryVoltage','number'
        capability "Configuration"
        capability "Sensor"
        capability "ContactSensor"
        capability "Battery"
        capability "TemperatureMeasurement"
        capability "TamperAlert"
        capability "Refresh"

        attribute "batteryLastReplaced", "string"

        command "resetBatteryReplacedDate", [[name: "Date Changed", type: "DATE", description: "Enter the date the battery was last changed. If blank will use current date."]]

        fingerprint profileId:"0104", endpointId:"01", inClusters:"0000,0001,0003,0020,0402,0500,0B05,FD50", outClusters:"0019", model:"LDHD2AZW", manufacturer:"Leedarson"
        fingerprint profileId:"0104", endpointId:"01", inClusters:"0000,0001,0003,0020,0402,0500,0B05", outClusters:"0019", model:"URC4460BC0-X-R", manufacturer:"Universal Electronics Inc"
        fingerprint profileId:"0104", endpointId:"01", inClusters:"0000,0001,0003,0020,0402,0500,0B05", outClusters:"0019", model:"MCT-350 SMA", manufacturer:"Visonic"
    }
    preferences {
        input name:'batteryInterval', type:'number', title:'Battery interval (hours)', range:'1..18', defaultValue:12, description:'Maximum time between requested reports.'
        input name:'tempInterval', type:'number', title:'Temperature interval (minutes)', range:'0..1092', defaultValue:0, description:'0 disables periodic reports. Refresh still requests temperature.'
        input name:'tempOffset', type:'decimal', title:'Temperature offset', range:'-128..127', defaultValue:0, description:'Added in hub degrees on the next reading.'
        input name:'mqttEnabled', type:'bool', title:'Publish retained sensor changes', defaultValue:false, description:'Uses the original stat/device_name/attribute/ topics.'
        input name:'mqttBroker', type:'text', title:'Broker host and port', description:'host:1883 uses plain TCP. Use ssl://host:8883 for TLS.'
        input name:'mqttUsername', type:'text', title:'MQTT username', description:'Optional broker account.'
        input name:'mqttPassword', type:'password', title:'MQTT password', description:'Optional broker password.'
        input name:'infoEnabled', type:'bool', title:'Log sensor changes', defaultValue:true
        input name:'debugEnabled', type:'bool', title:'Debug for 30 minutes', defaultValue:false
    }
}


String driverVersion() { '0.1.1' }
String glComponentVersion() { driverVersion() }
boolean glIsDriver() { true }
def glLogOwner() { device }

void initialize() {
    glInitLogging()
    glMqttInitialize()
    sendEvent(name:'driverVersion',value:driverVersion())
}

void installed() { initialize(); transmit(configure()) }
void updated() { initialize(); transmit(configure()) }
void uninstalled() { unschedule(); glMqttStop() }

private void transmit(List commands) {
    if (commands) sendHubCommand(new hubitat.device.HubMultiAction(commands, hubitat.device.Protocol.ZIGBEE))
}

List refresh() {
    return zigbee.readAttribute(0x0500, 0x0002) +
           zigbee.readAttribute(0x0001, 0x0020) +
           zigbee.readAttribute(0x0402, 0x0000)
}

List configure() {
    int hours = Math.max(1, Math.min(18, (settings.batteryInterval ?: 12) as int))
    int minutes = Math.max(0, Math.min(1092, (settings.tempInterval ?: 0) as int))
    List commands = ["zdo bind 0x${device.deviceNetworkId} 0x01 0x01 0x0500 {${device.zigbeeId}} {}".toString(), 'delay 333']
    glLogDebug('Configuring IAS enrollment and change reporting')
    commands += zigbee.enrollResponse(1200)
    // Request change-driven bitmap reports as well as IAS notifications.
    commands += zigbee.configureReporting(0x0500, 2, 0x19, 0, 3600, null)
    commands += zigbee.readAttribute(0x0500, 0)
    // ZCL unsigned 8-bit voltage in tenths of a volt, signed 16-bit temperature in hundredths C.
    commands += zigbee.configureReporting(0x0001, 0x0020, 0x20, 0, hours * 3600, 1)
    commands += zigbee.configureReporting(0x0402, 0, 0x29, 0, minutes ? minutes * 60 : 0xFFFF, 10)
    return commands + refresh()
}

private void publishChange(String key, value) {
    if (settings.mqttEnabled == true) {
        String label = device.displayName.toLowerCase().replace(' ', '_')
        glMqttPublish("stat/${label}/${key}/", value.toString(), true)
    }
}

private boolean changed(String key, value, String unit = null) {
    if (device.currentValue(key)?.toString() == value.toString()) return false
    Map event = [name:key, value:value, type:'physical', descriptionText:"${key} is ${value}${unit ?: ''}"]
    if (unit) event.unit = unit
    sendEvent(event)
    glLogInfo(event.descriptionText.toString())
    return true
}

void resetBatteryReplacedDate(date = null) {
    String day = (date ?: new Date(now())).format('yyyy-MM-dd', location.timeZone ?: TimeZone.getTimeZone('UTC'))
    sendEvent(name:'batteryLastReplaced', value:day)
    publishChange('batteryLastReplaced', day)
}

private void zone(boolean open, boolean tampered) {
    String contact = open ? 'open' : 'closed'
    String tamper = tampered ? 'detected' : 'clear'
    boolean contactChanged = changed('contact', contact)
    boolean tamperChanged = changed('tamper', tamper)
    if (contactChanged) publishChange('contact', contact)
    if (tamperChanged) publishChange('tamper', tamper)
}

private void zoneBits(int bits, String source) {
    if (bits == 0xFFFF) return
    glLogDebug("IAS ${source} status=${bits}")
    zone((bits & 1) != 0, (bits & 4) != 0)
}

void parse(String description) {
    if (!description?.trim()) return
    description = description.trim()
    String kind = description.toLowerCase()
    if (kind.startsWith('enroll request')) {
        glLogDebug('IAS enrollment requested')
        transmit(zigbee.enrollResponse(1200))
        return
    }
    if (kind.startsWith('zone status') || kind.startsWith('zone report')) {
        def bits = kind =~ /^zone (?:status|report)[: ]+0x([0-9a-f]{1,4})\b/
        if (bits.find()) {
            zoneBits(Integer.parseInt(bits.group(1),16), 'notification')
            return
        }
        def status
        try { status = zigbee.parseZoneStatus(description) }
        catch (Exception ignored) { glLogDebug('Invalid IAS report'); return }
        if (status?.alarm1 != null && status.tamper != null) {
            glLogDebug("IAS notification alarm=${status.alarm1} tamper=${status.tamper}")
            zone(status.alarm1, status.tamper)
        } else glLogDebug('Incomplete IAS notification')
        return
    }
    Map report
    try { report = zigbee.parseDescriptionAsMap(description) }
    catch (Exception ignored) { glLogDebug('Invalid attribute report'); return }
    if (!report) { glLogDebug('Unrecognized Zigbee message'); return }
    def cluster = report.clusterInt
    if (cluster == null && report.clusterId ==~ /[0-9a-fA-F]{4}/) cluster = Integer.parseInt(report.clusterId,16)
    glLogDebug("Zigbee cluster=${cluster} command=${report.command} attribute=${report.attrId}")
    // IAS Zone Status Change Notification, little-endian bitmap followed by extended status.
    if (cluster == 0x0500 && report.isClusterSpecific == true && report.command == '00' &&
            report.direction in ['01','1',1] && report.data instanceof List && report.data.size() >= 3 &&
            report.data.take(2).every { it ==~ /[0-9A-Fa-f]{2}/ }) {
        zoneBits(Integer.parseInt(report.data[1] + report.data[0],16), 'command')
        return
    }
    ([report] + (report.additionalAttrs ?: [])).each { attr ->
        if (attr instanceof Map) attributeReport(cluster, attr)
    }
}

private void attributeReport(cluster, Map attr) {
    String raw = attr.value?.toString()
    if (!(raw ==~ /[0-9a-fA-F]{1,4}/)) return
    int n = Integer.parseInt(raw,16)
    def id = attr.attrInt
    if (id == null && attr.attrId ==~ /[0-9A-Fa-f]{4}/) id = Integer.parseInt(attr.attrId,16)
    if (cluster == 0x0500 && id == 2 && raw.size()==4 && n != 0xFFFF) {
        zoneBits(n, 'attribute')
    } else if (cluster == 0x0500 && id == 0 && n in [0,1]) {
        glLogDebug("IAS enrolled=${n == 1}")
    } else if (cluster == 1 && id == 0x20 && raw.size()==2 && n > 0 && n < 255) {
        changed('batteryVoltage', n / 10.0, 'V')
        int pct = Math.max(1, Math.min(100, ((n - 23) * 100 + 3).intdiv(7)))
        if (changed('battery',pct,'%')) publishChange('battery',pct)
    } else if (cluster == 0x0402 && id == 0 && raw.size()==4 && n != 0x8000) {
        BigDecimal c = (n >= 32768 ? n - 65536 : n) / 100.0
        if (c < -273.15) return
        String scale = location.temperatureScale
        BigDecimal reading = scale == 'F' ? c * 1.8 + 32 : c
        reading = (reading + ((settings.tempOffset ?: 0) as BigDecimal)).setScale(1, BigDecimal.ROUND_HALF_UP)
        if (changed('temperature',reading,"°${scale}")) publishChange('temperature',reading)
    }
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
