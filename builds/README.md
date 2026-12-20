# Standalone Groovy builds

| Component | Native source | Single-file import |
| --- | --- | --- |
| Modular Contact 0.4.0 | [Driver with includes](../templates/modular-contact.groovy) | [Raw driver](https://raw.githubusercontent.com/goug76/Hubitat/main/builds/drivers/modular-contact.groovy) |
| Logging Observer 0.1.0 | [App with includes](../examples/logging/switch-observer.groovy) | [Raw app](https://raw.githubusercontent.com/goug76/Hubitat/main/builds/apps/switch-observer.groovy) |

These examples are for manual testing. The generated files contain their own library methods. Choose one form per component. Both forms share the same Hubitat definition. Keep the original Sample Contact 0.3.0 installed for comparison.

## Compare on a hub

1. For the native test, save Logging, Utilities and Health under Libraries Code on the same hub. In a new Drivers Code entry, import [the modular source](https://raw.githubusercontent.com/goug76/Hubitat/main/templates/modular-contact.groovy). Save and create a new virtual device of type Goug Labs Modular Contact. Use only a disposable virtual device.
2. Set the report timeout to one minute and failure threshold to three. Enable monitoring. With debug enabled, verify one glExpireDebug job. There is no polling job.
3. Run the sequence below. Check Current States and Events.
4. Replace the code in that same modular driver entry with the raw standalone driver above. Save, click Initialize, and confirm the previous state survived. Repeat from Simulate Open. The driver version stays 0.4.0 in both forms.
5. To prove independence, optionally use a separate test hub without the three libraries. Do not remove libraries from an active hub to test. To revert, import the native source into the modular entry with libraries installed.
6. For the optional observer comparison, use a virtual switch. The observer expects switch events, so keep it separate from the contact test. If the observer is already installed, use its existing code entry after saving any local edits.

| Step | Contact | Report | Health | Failures |
| --- | --- | --- | --- | --- |
| Fresh device | unset | unknown | unknown | 0 |
| Simulate Open | open | current | online | 0 |
| Refresh | open | current | online | 0 |
| Wait 65 seconds | open | stale | online | 0 |
| Simulate Closed | closed | current | online | 0 |
| Simulate Timeout | closed | stale | degraded | 1 |
| Initialize | closed | stale | degraded | 1 |
| Simulate Timeout twice more | closed | stale | offline | 3 |
| Simulate Open | open | current | online | 0 |

Refresh renews a valid simulated report without duplicating a contact transition. After a timeout, Refresh counts as another failed attempt until Simulate Open or Simulate Closed supplies a valid value. Initialization never counts as communication.

## Build and verify

Edit the sources, then run these commands from the project root.

```sh
python3 scripts/build.py
python3 scripts/build.py --check
groovy tests/modular.groovy
```

Commit both sources and outputs. CI rejects stale generated files, rebuilds, compares simulated behavior and uploads the tested Groovy files. It does not push commits. The raw URLs follow main. For a fixed version replace main with the tested commit SHA.

Add new entry points to TARGETS in [the builder](../scripts/build.py). This project supports flat includes at column one using gouglabs.Name and lowercase filenames under libraries/. Begin each library with its metadata and then String glNameVersion(). Nested dependencies and duplicate includes are rejected. The builder appends methods in include order. The simulation skips Hubitat metadata evaluation and cannot verify hub-specific compilation, scheduling or interface rendering.
