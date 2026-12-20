# Developing with the templates

These are independent examples. Use disposable virtual devices with no rule references. Never assign a sample to a physical device.

## Contact driver walkthrough

1. On a test hub, paste [the contact driver](driver-template.groovy) into Drivers Code, save and create a virtual device of type **Goug Labs Sample Contact**.
2. Set the age threshold to one minute. Enable debug and save. Use the device page and Events to check the table in order.

| Action | Contact | Report status |
| --- | --- | --- |
| Refresh before any reading | Unset | unknown |
| Simulate Open | open | current |
| Refresh after ten seconds | open, no second transition | current, newer Last Report |
| Wait over a minute from that refresh | open | stale |
| Simulate Closed | closed | current |
| Simulate Timeout, then Initialize and Configure | closed | stale |
| Simulate Closed again | closed | current |

3. Confirm debug expires 30 minutes after enabling it, even if you save preferences halfway through. Inspect scheduled jobs for duplicate timers. Check restart behavior during a planned maintenance window.
4. Remove the test device before deleting the sample driver.

The simulator caches an imaginary sensor value. A real refresh must read the actual sensor. Remove all simulation commands and state before adapting this example. Set an age threshold only for devices that report periodically. A quiet event-only sensor can be healthy for weeks.

## App and library

Install [the observer](app-template.groovy) under Apps Code and add it as a user app. Select a separate virtual switch. Check lastSwitchValue in app state, toggle the switch, then change the selection. Confirm the old switch no longer changes the value.

The [library](library-template.groovy) is optional. To test reuse, save it in Libraries Code. In a disposable copy of the observer, insert this line at column one outside any method.

```groovy
#include gouglabs.SampleLibrary
```

Change the handler assignment to `state.lastSwitchValue = gougCleanText(evt.value)`. Save and repeat the switch test. Re-save the consumer after library changes and verify the updated behavior. Remove consumers before removing a library.

## Automated checks

From the repository root run `python3 .github/check.py` and `groovy tests/templates.groovy`. The Groovy harness simulates time, events, settings and subscriptions. It skips the metadata and preferences closures. Hub compilation, UI, event history, radio traffic, real scheduling and HPM upgrades require separate tests.

## Contact sample 0.3.0 upgrade

Edit the existing driver in Drivers Code, import the new source, save, then click Initialize on the virtual device. Existing preferences and contact history are retained. Initialize migrates the old timestamp without inventing a new reading. Check Last Report against the hub clock after Simulate Open. Expect a zone abbreviation and an unchanged time after Simulate Timeout.

The public numeric lastReportMs attribute has been retired. Update any test rules using it. The new lastReport string is for display. Use reportStatus for freshness checks. An old Last Report Ms entry may linger on an upgraded device and will no longer update.
