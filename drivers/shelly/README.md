# Shelly 1 Gen4 garage monitor

This development driver observes a single closed-position reed. Open means the closed contact is released. Direction and full travel are unknown. The driver has no relay commands or configuration writes.

1. Import the [standalone driver](../../builds/drivers/garage-monitor.groovy) as new Drivers Code. Create a separate virtual device with a unique network ID. Leave the opener and its automations alone.
2. Enter the private IPv4 address of a Shelly with unauthenticated local RPC and a switch input. Match the existing inversion preference. Save and refresh with the door closed. Expect closed, current, HTTP and online.
3. During normal supervised use check Events for both contact changes. Check reportSource promptly because each backup poll replaces it. A socket connection alone does not verify input delivery.
4. Disable live events on the monitor only. After the next normal change verify the 60-second poll corrects contact. Refresh should reconcile immediately. Restore live events and initialize.
5. Check for interruptions in the original driver. If observed, disable live events on the monitor.

Health counts consecutive failed status reads. Three failures indicate offline. A failed read retains the last contact and marks it stale. A valid input clears the failure count. Relay-only messages do not refresh the contact. This test does not validate motion controls or authorize unattended operation.
