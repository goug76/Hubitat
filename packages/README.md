# Install a Goug Labs driver

For a new installation, open Hubitat Package Manager and select **Install → From a URL**. Copy the manifest link for your driver and paste it into HPM. Confirm the package name before installing.

| Driver guide | Package manifest |
| --- | --- |
| [Virtual Hybrid Contact Switch](production/hybrid-contact-switch/) | [Copy link](https://raw.githubusercontent.com/goug76/Hubitat/main/packages/production/hybrid-contact-switch/packageManifest.json) |
| [MQTT Notifications](production/mqtt-notifications/) | [Copy link](https://raw.githubusercontent.com/goug76/Hubitat/main/packages/production/mqtt-notifications/packageManifest.json) |
| [Xfinity Contact Sensor](production/xfinity-contact/) | [Copy link](https://raw.githubusercontent.com/goug76/Hubitat/main/packages/production/xfinity-contact/packageManifest.json) |

For a custom repository, use the [production catalog](https://raw.githubusercontent.com/goug76/Hubitat/main/repository.json). If you installed the driver manually, use **Match Up**. If it misses the driver, try turning off **Fast Match** and repeat Match Up. If your version offers **Fast Search**, try disabling it temporarily when keyword search misses a custom package.

## Development

[HPM lifecycle test](development/hpm-test/) uses a separate [development catalog](development/repository.json). Keep this test out of the production catalog.
