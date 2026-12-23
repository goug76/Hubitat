# Goug Labs Xfinity Contact Sensor • development

See [tested models and setup](../../../drivers/xfinity/) before changing an existing device. Save your driver code and preferences and check dependent rules first.

- **Existing Goug Labs driver** — After publication, use Match Up with the [development catalog](https://raw.githubusercontent.com/goug76/Hubitat/develop/packages/development/repository.json). Try disabling Fast Match if needed. Repair, then Initialize. Confirm preferences and last seen survive and test one open and close.
- **Original TOSH driver** — Install the Goug Labs package separately. Change the existing paired sensor’s type, save preferences and configure while awake. Keep the old driver for rollback.
- **Clean installation** — On a spare hub without the driver, choose Install → From a URL and use the [development manifest](https://raw.githubusercontent.com/goug76/Hubitat/develop/packages/development/xfinity-contact/packageManifest.json) after publication.
- **Removal** — Reassign every device using the driver to a working alternative before uninstalling via HPM. Leave the physical sensors paired. Restore the previous settings and verify contact and tamper events.
