# Goug Labs Xfinity Contact Sensor 1.0.0

Stable driver derived from This Old Smart Home v2.0.2. Hardware testing used existing paired devices.

| Manufacturer | Model | Validation |
| --- | --- | --- |
| Universal Electronics | URC4460BC0-X-R | Contact, tamper, MQTT, calibration, battery threshold, offline detection and recovery |
| Leedarson | LDHD2AZW | Build 00766620. Contact, tamper, temperature, battery, online status and MQTT |
| Visonic | MCT-350 SMA | Visonic hardware tested on an existing installation |

## Setup

1. Save the old driver and settings. Install via [HPM](../../packages/production/xfinity-contact/) or import the [standalone build](../../builds/drivers/xfinity-contact.groovy) as new driver code. Keep the original installed.
2. Use one noncritical paired sensor. Check dependent rules and avoid triggering active alarms. Change the existing device Type and save. Keep MQTT off initially.
3. Set battery reporting (1–18 hours, default 12), temperature (0 disables automatic reports, otherwise 1–1092 minutes) and offset in hub degrees. Save preferences while the device is awake. Configure repeats the requests. A sleeping sensor can miss them.
4. Check open and closed, tamper detected and clear if supported, then Refresh. Expect real reports only. Some models may ignore reads or reporting settings. Battery is an estimate from 2.3–3.0 V clamped to 1–100%. Record the battery replacement date manually.
5. Enable MQTT only if needed. By default, changed values use retained QoS 2 messages on the original stat/device_name/attribute/ topics, including the trailing slash. Labels become lowercase with spaces replaced by underscores. Check subscribers before enabling retained messages. Plain TCP is unencrypted.
6. Record model, firmware, hub version and observed events. To roll back, restore the original device type, preferences and reporting configuration. No unpairing is required.

For live report testing, turn debug on, wake the sensor and run Configure. Look for IAS enrolled=true if the device answers the enrollment read. Operate contact and tamper separately without Refresh. Debug output identifies notifications, commands and attribute reports. An unsupported reporting request may still allow standard IAS notifications.

## Passive monitoring

After upgrading, click Initialize. Health starts unknown until a valid IAS, battery or temperature report arrives. Even unchanged reports update lastSeen. The hub checks locally every 60 minutes and marks the sensor offline after 24 hours of silence at the next check. Choose a threshold longer than normal reporting gaps. A fresh report restores online immediately. Disabling monitoring stops the timer and marks health disabled. Last seen and battery tracking continue. No health checks poll the radio.

Battery status starts unknown and becomes low at or below 20% by default. Change the threshold to test against the current reading. With MQTT enabled, transitions use the healthStatus/ and batteryStatus/ suffixes. Turning off retain affects future publications and leaves older retained messages on the broker.
