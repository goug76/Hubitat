# Goug Labs Virtual Hybrid Contact Switch

## 1.0.0

First stable release candidate based on the hub-tested 0.2.0 driver. On opens the virtual contact and Off closes it. Optional auto-off restarts on each On. Five MQTT modes control which switch commands publish. Dedicated MQTT commands leave the switch and timer unchanged.

For a momentary routine, choose one trigger per routine to avoid duplicate actions. Use a separate test device when migrating from the original tosh driver.
