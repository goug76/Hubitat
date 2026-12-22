# Goug Labs Virtual Hybrid Contact Switch 0.1.1

A virtual command device for Hubitat. On sets switch on and contact open. Off sets switch off and contact closed. These values represent the virtual device only. Do not use them as physical door feedback or authorization.

Import the [standalone driver](../../builds/drivers/hybrid-contact-switch.groovy) as new Drivers Code. Create a separate virtual device with a unique label and no live rules or voice integrations. The original tosh driver remains installed.

## Local checks

1. Verify off and closed. Turn on and check open. Save preferences and initialize. On persists when Auto off is zero.
2. Turn off. Set Auto off to 5 seconds. Turn on twice three seconds apart. Expect a single close five seconds after the second command.
3. Turn on, then turn off manually. Check Scheduled Jobs for a canceled autoOffDue. Refresh reconciles contact to switch without publishing MQTT.
4. A saved delay is measured from the last On. An expired timer discovered on initialization or refresh resets locally without replaying commands. A live scheduled auto-off publishes off when MQTT is enabled. Set zero for a latching device.

## Optional MQTT

Leave publishing disabled unless needed. A broker address alone does not opt in. Use a dedicated test topic with no consumers other than your test listener. Subscribe before testing. Use ssl://host:8883 with a trusted certificate where available. Legacy host:1883 and tcp://host:1883 are unencrypted. Do not paste credentials into code, logs or screenshots.

| Action | Switch / contact | Message |
| --- | --- | --- |
| On | on / open | on |
| Off or live auto-off | off / closed | off |
| Send MQTT On | unchanged | on |
| Send MQTT Off | unchanged | off |
| Initialize, Refresh, save | reconcile locally | none |

The original topic convention is cmnd/ plus the lowercase display name with each space replaced by an underscore. Good Night becomes cmnd/good_night. Set the full topic override to preserve an old topic across label changes. Explicit repeated commands publish again. Local state changes are deduplicated. Payloads use QoS 2 without retention. Submitted means the hub accepted a publish call. Verify actual receipt with a subscriber.

Before migration check Home Assistant automation triggers, scripts, Node-RED flows and Rule Machine actions for the exact old topics or sendMqttOn/sendMqttOff. Keep live integrations on the original until tested. Never assign both devices the same live command topic during testing.

### Connection checks in 0.1.1

During a pending connection the driver checks readiness once per second for up to ten seconds. The explicit success callback can also release the queue. Neither path retries a publish. Debug logs identify the readiness path without exposing the broker address or raw messages. Connection timeout means the driver expired pending commands, not that the broker necessarily rejected them.

To test after upgrading, initialize and subscribe to an isolated topic. Use Send MQTT On once, verify one lowercase on with the listener and wait 15 seconds for idle. Then use On with a five-second auto-off. Expect one on followed by one off.
