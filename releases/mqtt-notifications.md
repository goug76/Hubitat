# Goug Labs MQTT Notifications

## 1.0.0

First stable version based on the hub-tested 0.2.1 driver. Send plain text or timestamped JSON, track submitted, failed and skipped requests, and limit repeated MQTT warnings. Publishing starts disabled on new devices. After an upgrade, select Initialize and verify receipt on an isolated topic.

## 0.2.1

Repeated identical MQTT warnings are limited to once per minute per device. A successful submission after a failure clears suppression and logs recovery when info logging is enabled. No failed messages are replayed.

## 0.2.0

Plain text remains the default. Optional JSON includes the message and a Unix timestamp in milliseconds. Submitted, Failed and Skipped counters survive preference changes and initialization. Reset Statistics clears all three without publishing.

After upgrading, initialize the device. A submission does not confirm subscriber delivery. Failed messages are never retried automatically.
