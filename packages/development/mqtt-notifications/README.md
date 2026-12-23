# Goug Labs MQTT Notifications (development)

Use the [development catalog](https://raw.githubusercontent.com/goug76/Hubitat/develop/packages/development/repository.json) in Hubitat Package Manager. Use separate hubs for the two channels because both share one driver identity.

1. Install **Goug Labs MQTT Notifications** in HPM. Create a virtual device with that type. Publishing starts disabled.
2. Follow the [broker and listener walkthrough](../../../drivers/notifications/) on an isolated topic. Confirm one delivery per request before moving any rules.
3. For updates, use HPM Update, then Initialize. Check that settings and counts survived and that initialization sent nothing.
4. To roll back, redirect rules to the previous device. Remove the test device after checking its dependencies, then uninstall the package through HPM. For an in-place rollback, restore the previously saved standalone driver code and initialize.

## Finding the package

If Keyword Search or Match Up misses Goug Labs in a custom catalog, try disabling Fast Search temporarily and repeat the search. For a clean install, you can also choose **Install → From a URL** and paste the [package manifest](https://raw.githubusercontent.com/goug76/Hubitat/develop/packages/development/mqtt-notifications/packageManifest.json) link. Use Match Up for an existing manual installation.
