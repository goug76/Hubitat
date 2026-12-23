# Goug Labs Virtual Hybrid Contact Switch 1.0.0

A virtual command device for Hubitat. On sets switch on and contact open. Off sets switch off and contact closed. These values represent the virtual device only. Do not use them as physical door feedback or authorization.

Import the [standalone driver](../../builds/drivers/hybrid-contact-switch.groovy) as new Drivers Code. Create a separate virtual device with a unique label and no live rules or voice integrations. The original tosh driver remains installed.

## Local checks

1. Verify off and closed. Turn on and check open. Save preferences and initialize. On persists when Auto off is zero.
2. Turn off. Set Auto off to 5 seconds. Turn on twice three seconds apart. Expect a single close five seconds after the second command.
3. Turn on, then turn off manually. Check Scheduled Jobs for a canceled autoOffDue. Refresh reconciles contact to switch without publishing MQTT.
4. A saved delay is measured from the last On. An expired timer discovered on initialization or refresh resets locally without replaying commands. A live scheduled auto-off publishes off when MQTT is enabled and the selected mode allows it. Set zero for a latching device.

## Optional MQTT

Leave publishing disabled unless needed. A broker address alone does not opt in. Use a dedicated test topic with no consumers other than your test listener. Subscribe before testing. Use ssl://host:8883 with a trusted certificate where available. Legacy host:1883 and tcp://host:1883 are unencrypted. Do not paste credentials into code, logs or screenshots.

| Action | Switch / contact | Message |
| --- | --- | --- |
| On | on / open | on |
| Off or live auto-off | off / closed | off |
| Send MQTT On | unchanged | on |
| Send MQTT Off | unchanged | off |
| Initialize, Refresh, save | reconcile locally | none |

The original topic convention is cmnd/ plus the lowercase display name with each space replaced by an underscore. Good Night becomes cmnd/good_night. Set the full topic override to preserve an old topic across label changes. Explicit repeated commands publish again. Local state changes are deduplicated. Payloads use QoS 2 without retention. Submitted means the publish call returned without a detected failure. Verify actual receipt with a subscriber.

Before migration check Home Assistant automation triggers, scripts, Node-RED flows and Rule Machine actions for the exact old topics or sendMqttOn/sendMqttOff. Keep live integrations on the original until tested. Never assign both devices the same live command topic during testing.

### MQTT publishing mode

With MQTT enabled, Send MQTT On and Send MQTT Off always publish without changing the local switch or timer. With MQTT disabled nothing publishes.

| Mode | On | Explicit Off | Timer Off |
|---|---|---|---|
| All commands (default) | Yes | Yes | Yes |
| On commands only | Yes | No | No |
| Off commands only | No | Yes | Yes |
| Manual only (Send MQTT buttons) | No | No | No |
| Exclude automatic Off | Yes | Yes | No |

For a momentary trigger, select Exclude automatic Off. Press On and wait five seconds with a five-second timer. Verify one on message and a local reset to off and closed. Press Off while already off and verify one off message.

### Direct MQTT publishing in 0.2.0

Initialize once after import to discard old pending state and timers. Each command connects, publishes once and disconnects immediately. There is no readiness gate, queue or 15-second idle wait. MQTT Status retains the most recent submission result. Callbacks are diagnostic only. A successful return cannot prove broker delivery.

Subscribe to an isolated topic before clicking Send MQTT On once. Verify one lowercase on at the listener. If missing, compare the broker and credentials with the working instance locally and check broker logs for authentication, client ID and publish permissions on the test topic. Never share passwords.
