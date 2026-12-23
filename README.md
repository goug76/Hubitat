# Hubitat · Goug Labs

Local-first applications, drivers and libraries for Hubitat Elevation.

## Stable drivers

| Driver | What it does |
| --- | --- |
| [Virtual Hybrid Contact Switch](packages/production/hybrid-contact-switch/) | Mirror a virtual switch as a contact sensor with optional auto-off and MQTT. |
| [MQTT Notifications](packages/production/mqtt-notifications/) | Publish Hubitat notifications as plain text or JSON and track submission counts. |
| [Xfinity Contact Sensor](packages/production/xfinity-contact/) | Track Zigbee contact, tamper, temperature, battery and device health with optional MQTT. |

[Install with Hubitat Package Manager](packages/) or browse the [production catalog](repository.json).

## Find your starting point

| Goal | Guide |
| --- | --- |
| Compare modular and standalone scripts | [Build and hub test guide](builds/) |
| Test a virtual sensor | [Template walkthrough](templates/) |
| Test shared logging | [Library and two examples](libraries/) |
| Review device health | [Read-only app and virtual simulator](apps/device-health/) |
| Test time, conversion and text helpers | [Utilities walkthrough](examples/utilities/) |
| Set up a released integration | [Installation and rollback](docs/installation.md) |
| Investigate a missed event | [Troubleshooting](docs/troubleshooting.md) |
| Write a driver or app | [Development standards](docs/development-standards.md) and [templates](templates/) |
| Prepare a package | [Hubitat Package Manager](packages/) |
| Preview or publish a component | [Release guide](docs/releases.md) |

Browse [drivers by manufacturer](drivers/), [apps](apps/) and [shared libraries](libraries/).

[John Goughenour · Goug Labs](https://gouglabs.com) · [MIT license](LICENSE)
