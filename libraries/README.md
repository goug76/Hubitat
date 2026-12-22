# Goug Labs shared libraries

## Logging 0.1.0

[Logging source](logging.groovy) · [Virtual switch](../examples/logging/virtual-switch.groovy) · [Observer app](../examples/logging/switch-observer.groovy)

These examples exercise native Hubitat includes. The standalone 0.3.0 contact driver remains independent. The examples are for manual testing and are outside the HPM catalog.

### Test on one hub

1. Under Developer Tools → Libraries Code, add and save the Logging source. Confirm the namespace is gouglabs and the name is Logging.
2. In Drivers Code, add the virtual switch as a **new** driver. Under Devices, add a virtual device of type Goug Labs Logging Test Switch. Give it a distinct label and leave it out of existing rules.
3. With default settings, click Test Logging. Expect info, warn and error entries labeled as tests. No switch event should appear. Enable debug and save, then repeat for all four levels. Disable description logging to suppress info only.
4. Add the observer under Apps Code, then install it from Apps as a user app. Select the virtual switch and enable description logging in both examples. Turn the switch on and off. Look for one switch change and one observer message per transition. Repeating the same command should produce no new observer message.
5. Enable debug on only one side. Confirm only that component logs debug messages. Check its glExpireDebug job. Save again after a minute and confirm the deadline stays fixed. After 30 minutes, confirm debug is off and a new test produces no debug entry.
6. To check recompilation on a test hub, temporarily change only glLoggingVersion() to return '0.1.0-test' in the library. With debug on in both examples, run Test Logging and toggle the switch. Both diagnostics should show the new library version without manually saving either consumer. The prefix still shows the component version. Restore the original library and verify both again.
7. To clean up, remove the installed observer and virtual device, then their app and driver code. Remove the library last if no other consumers use it.

### Consumer contract

Put `#include gouglabs.Logging` at column one. Provide glIsDriver(), glLogOwner() and glComponentVersion() as in the examples. Call glInitLogging() after installation, preference changes and restart. Reserve state.glDebugUntil and the callback glExpireDebug for this library. Each consumer owns its settings and deadline.

| Method | Purpose | Default |
| --- | --- | --- |
| glLogInfo | Meaningful transitions | Enabled unless infoEnabled is false |
| glLogDebug | Temporary diagnostics | Off until debugEnabled is saved |
| glLogWarn | Recoverable issue | Always logged |
| glLogError | Failure requiring attention | Always logged |

Pass sanitized messages only. The library formats text verbatim. Avoid secrets, full URLs, headers and raw responses. Debug stops at the deadline even if the scheduled callback runs late.

Run `groovy tests/logging.groovy` from the repository root. CI appends the library methods to each example in memory. Live testing covers Hubitat's include processing, UI, job persistence and actual subscription delivery.

[Hubitat library definition and recompilation](https://docs2.hubitat.com/en/developer/library-definition)

## Utilities 0.1.0

[Source](utilities.groovy) · [Reference and virtual device walkthrough](../examples/utilities/)

Independent time, conversion and text helpers. No logging dependency.

## Health 0.1.0

[Source](health.groovy) · [Integration and simulation guide](../apps/device-health/)

### ShellyDiagnostics 0.1.0

Include Http, ShellyRpc and Utilities with [ShellyDiagnostics](shellydiagnostics.groovy). Declare string firmwareVersion and uptime attributes and a numeric rssi attribute. Call glShellyFirmware(host) on configuration and glShellyMetrics(packet) on selected status snapshots. Missing optional telemetry does not establish sensor health. The library sends no device commands.

### MqttPublisher 0.1.0

Use [MqttPublisher](mqttpublisher.groovy) with Logging in a single-threaded driver that owns its MQTT connection. Declare mqttStatus and preferences mqttEnabled, mqttBroker, mqttUsername and mqttPassword. Call glMqttInitialize on setup, glMqttPublish(topic, payload) for short non-sensitive commands, and glMqttStop on uninstall. The library owns mqttClientStatus. Up to eight commands can wait in device state for ten seconds while connecting. Timeout, overflow, preference changes and initialization discard pending commands. No automatic retries. Disconnect after 15 idle seconds. Never use this queue for secrets or personal notification text.
