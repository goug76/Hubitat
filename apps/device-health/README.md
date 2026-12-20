# Goug Labs Device Health 0.1.0

The [app](device-health.groovy) displays a read-only snapshot when opened. It has no library dependencies. It sends no device commands, notifications or external requests. It only sees devices available to the local hub. Run a separate instance on each independent hub or select linked devices after setting up Hub Mesh. A linked device reflects the local copy and can lag the owning hub.

## Install and check the overview

1. Import the app into Apps Code and save. Add Goug Labs Device Health under Apps → Add User App.
2. Choose a few sensors and actuators. A device selected twice appears once. Devices outside these capability filters may be unavailable.
3. Set the inactivity threshold in hours (default 24). Save with Done. Reopen the app for a fresh snapshot.
4. Compare a known active device and a rarely used contact. Adjust the threshold for your mix of devices. The threshold is common to this app instance.

A recognized healthStatus takes priority. The app displays the latest driver assessment, which can outlive a lost connection. For other devices, recent and quiet describe the age of hub activity. Virtual devices and locally generated events can also produce activity. Missing history is unknown. No group is a guarantee of physical position or reachability.

## Virtual test on one hub

1. Save [Health](../../libraries/health.groovy) in Libraries Code, then [the simulator](../../examples/health/test-driver.groovy) in Drivers Code. Create a virtual device of type Goug Labs Health Test. Select it under Sensors in the overview.
2. Leave scheduled reads off. Click Reset Health, Simulate Success, then Simulate Failure three times. Expect unknown, online, degraded, degraded and offline. Reopen the app to verify three failures. Simulate Success should clear the count and restore online.
3. Disable monitoring and save. Simulated failures should leave the device disabled. Re-enable and save to start at unknown.
4. To test scheduled recovery, use a one-minute interval, threshold one and scheduled reads enabled. Click Simulate Outage and wait for the next glHealthCheck. Expect offline. Click Restore Connection and wait for the following read before expecting online. These commands only change the simulated connection. Simulate Success and Simulate Failure inject individual results.
5. Restore the connection and turn off scheduled reads. For removal, deselect the simulator in the app, remove the virtual device, then remove the driver and finally the library if unused.

## Driver integration

Copy the four attribute declarations and relevant preferences from the simulator. Define glComponentVersion() and include `#include gouglabs.Health` at column one. Call glHealthInitialize() on install, update and restart. State survives restarts. Use glHealthReset() only to deliberately clear health history. glHealthDisable() pauses until the next enabled initialization. Use healthEnabled for a persistent preference.

Report one glHealthSuccess() or glHealthFailure() per completed communication attempt. glHealthRecover() also records success. Keep sensor freshness separate. Ignore obsolete responses and never count silence from an event-only device as a failed attempt.

For optional scheduled reads implement glHealthProbe() with a bounded read-only check returning true, false or null (inconclusive). Never issue an actuator command. For asynchronous transports return null and account for the result once in the callback or timeout. The driver owns correlation and cancellation. Offline recovery continues at the configured interval by default when scheduled reads are enabled. Disabling recovery stops offline probes until another successful report or reset.

Run `groovy tests/health.groovy` for simulations. Hub compilation, device selection, live scheduling and actual activity timestamps require separate verification.
