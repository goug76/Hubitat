# Goug Labs HPM Test

Development only. This public test package is outside the production catalog. It has one virtual driver with embedded Utilities and no physical device commands. It can coexist with the modular contact examples.

## Install the baseline

1. On the test hub open Hubitat Package Manager → Install → From a URL. Enter the [package JSON](https://raw.githubusercontent.com/goug76/Hubitat/develop/packages/development/hpm-test/packageManifest.json). Confirm Goug Labs HPM Test before installing.
2. Create a virtual device of type Goug Labs HPM Test. Save the test marker as **Home HPM**. Click Record Test twice, then Refresh.
3. Record the device ID and confirm version 0.1.0, marker Home HPM and count 2. Leave the device and package installed.

## After a new manifest is published

Run HPM Update. If automatic updates already installed the new version, continue with Refresh. Check the new version, original device ID, marker and count. Next, run HPM Repair on this test package alone. Refresh and verify those values again. Record Test should advance the count to 3.

When finished, check In Use By and remove only the disposable virtual device before uninstalling its package in HPM. Removing the device discards its test history. Keep other test devices, drivers and shared libraries in place.

## Preparing an update

Use feature/* for additions and fix/* for corrections. Test candidates on develop. Reserve main for validated work. Keep the package URL, driver name, namespace and UUID stable.

1. Edit source.groovy, increment driverVersion(), run python3 scripts/build.py and commit both files. Check CI. A candidate build does not change the current package.
2. From a clone containing the build commit, run the following with the new SHA, date and notes.

```sh
python3 scripts/hpm_test.py --prepare FULL_COMMIT_SHA YYYY-MM-DD "Describe the change"
python3 scripts/hpm_test.py
```

3. Review the generated JSON, especially the version and revision. Commit the manifest and advance develop after CI passes. The manifest generator is specific to this development package. Publishing to the community catalog is a separate decision.
