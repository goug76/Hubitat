# Goug Labs MQTT Notifications 0.2.1

Import the [standalone driver](../../builds/drivers/mqtt-notifications.groovy) into a new Hubitat Drivers Code entry. Keep the original TOSH-SmartHome driver and rules intact while testing.

1. Create a virtual device of type Goug Labs MQTT Notifications. Publishing starts disabled.
2. Enter the broker host and port, credentials if required, and an isolated topic such as gouglabs/testing/notifications. Enable publishing and save. Expect idle. Saving and initializing do not send a message.
3. Start an MQTT listener in Home Assistant on that exact topic. Send Check garage door using Device Notification. Expect one plain-text message with QoS 2 and retain off when subscribed at QoS 2.
4. Send the same message again. Each request should arrive once. Check a Rule Machine notification with the test device before switching a live rule.
5. For migration, copy the original topic exactly and switch one rule to the new notification device. Avoid targeting both devices. To roll back, select the old device again.

Submitted means the publish call returned. Verify receipt in Home Assistant and check Alexa separately. The driver skips blank messages and makes no automatic retries. It omits message text and credentials from its own logs. Other systems may record them. Plain TCP is unencrypted.

## Payload format and statistics

Existing devices use plain text automatically. After importing an update, click Initialize. Use JSON only with a subscriber that extracts the message field. A sample payload follows.

```json
{"message":"Check garage door","timestamp":1797984000000}
```

The timestamp is Unix time in milliseconds at serialization. The sender omits device names and credentials. The driver keeps counters across initialization and preference changes.

- Submitted counts publish calls that returned without a detected failure. Verify downstream delivery separately.
- Failed counts invalid broker or topic settings and detected connection or publishing failures.
- Skipped counts commands received while disabled or with blank messages.

Reset Statistics clears the counters without sending a notification or changing settings. Test on an isolated topic before changing a live announcement routine.

Every detected failure still counts. To test warning suppression, send several messages to an unused broker port within 60 seconds, then restore the port and send a fresh message. Expect one warning per distinct error and one recovery entry with info logging enabled.
