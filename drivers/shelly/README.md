# Shelly 1 Gen4 garage monitor

This development driver observes a single closed-position reed. Open means the closed contact is released. Direction and full travel are unknown. The driver has no relay commands or configuration writes.

1. Import the [standalone driver](../../builds/drivers/garage-monitor.groovy) as new Drivers Code. Create a separate virtual device with a unique network ID. Leave the opener and its automations alone.
2. Enter the private IPv4 address of a Shelly with unauthenticated local RPC and a switch input. Match the existing inversion preference. Save and refresh with the door closed. Expect closed, current, HTTP and online.
3. During normal supervised use check Events for both contact changes. Check reportSource promptly because each backup poll replaces it. A socket connection alone does not verify input delivery.
4. Disable live events on the monitor only. After the next normal change verify the 60-second poll corrects contact. Refresh should reconcile immediately. Restore live events and initialize.
5. Check for interruptions in the original driver. If observed, disable live events on the monitor.

Health counts consecutive failed status reads. Three failures indicate offline. A failed read retains the last contact and marks it stale. A valid input clears the failure count. Relay-only messages do not refresh the contact. This test does not validate motion controls or authorize unattended operation.

## 0.2.0 recovery checks

Update the existing monitor code and initialize. The first reading establishes a baseline. Changing the address or inversion starts a new history. Last Contact Change records when the hub observed a transition, which may be later than physical movement. HTTP confirmation updates Report Source while preserving the transition time and source.

Door Position is closed, not closed, or unknown. A failed HTTP read or silence exceeding the poll interval plus 15 seconds makes position unknown. Contact retains its last value. The next valid reading restores position even if contact is unchanged. Health counts failed reads separately.

After a normal contact change, note the change fields, press Refresh, and verify only the report fields advance. Initialize again with the door stationary and confirm the history survives. Leave the working opener unchanged.

## Supervised Garage Controller 0.3.0

Import [standalone controller](../../builds/drivers/garage-controller.groovy) separately as a new virtual device. Keep the existing opener and monitor unchanged. Use a distinct network ID. Leave control disabled and keep this test device out of routines, voice assistants and remote controls. Use only a trusted private LAN with unauthenticated local RPC.

For an upgrade, disable control first, update the existing controller code and save preferences. Select the endpoint where the magnet aligns. Without this selection the door remains unknown and commands are blocked. The separate monitor assumes a closed limit and cannot verify closure on an open-limit installation.

With inversion off, input off maps to contact open and input on to contact closed. Inversion swaps that mapping. Only the selected endpoint can be confirmed. Contact is the normalized switch reading. Never use Contact to infer the other endpoint. For a fully open magnet with input off at alignment, choose Fully open and leave inversion off. Away from that sensor Door Position reads not open and Door settles to unknown, including when physically closed.

Enter the Shelly address and match the tested inversion. Save, then Configure. This reads settings only. Verify configurationStatus, contact, inputState, doorPosition, health and live reporting. Compare both endpoints with the physical door during normal operation. If live updates fail, check logs and socket availability. HTTP corrections count transitions observed over HTTP first, including startup reconciliation. They cannot prove a dropped notification.

Configure checks for an enabled switch input, detached relay, startup off, auto-on disabled and one-second auto-off. Verified only describes these settings. Confirm the correct physical opener, working entrapment protection and clear path independently. Do not use unattended. Never operate other controls concurrently.

For later supervised testing only, enable control while in direct sight. With the door stationary at a visually verified endpoint, use Confirm Fully Closed before Open or Confirm Fully Open before Close. Confirmation lasts 15 seconds and is consumed on a request. Toggle and Push 1 use the same gate. All actions pulse the same relay. Confirmation is a user assertion, not a second sensor. Hubitat commands can be invoked by apps. Disable control after testing.

The driver checks configuration and input again, requires relay off and blocks further pulses for at least 45 seconds or the travel timeout, whichever is longer. The lock applies only to this instance. A timeout never retries a pulse. Opening and closing are estimates. Set opening and closing time separately (default 11 seconds each) plus a buffer (default 5 seconds). On timeout the controller reads status. A manual stop and arrival at an unsensed endpoint are indistinguishable. A return to the sensed endpoint restores its state immediately upon receipt. A return during the cooldown after observed departure can be flagged even after timeout. The driver cannot determine why it returned.

Stale readings clear motion and set door and position unknown. Initialize cancels motion, keeps the cooldown and reads the contact again. A valid socket report defers the next probe by 60 seconds. HTTP polling remains independent. Test reversals in the mock suite only. Never deliberately obstruct travel.

### Position confidence and diagnostics

For an upgrade, keep control disabled and initialize after saving the new code. Existing settings carry over. Use Door and Door Position for the measured limit. Estimated Door Position is display-only. Never use an estimate or the electrical Contact value as proof of closure or for authorization. A person can stop the door partway without changing the input again.

| Observation | Door | Estimated Door Position | Position Confidence |
|---|---|---|---|
| At selected limit, idle | Sensed endpoint | Sensed endpoint | confirmed |
| Acknowledged command in progress | opening or closing | opening or closing | estimated |
| Departed selected limit before timeout and still away at timeout | unknown | Requested endpoint | estimated |
| Away after restart, stale reading or estimate expiry | unknown | unknown | unverified |

An endpoint estimate expires after five minutes. Refresh cannot extend it. Initialization, preference saves, failed reads and an observed return clear it. Movement estimates are based on command acknowledgments. Physical wall controls alone do not create a timed estimate. The controller never sends a pulse on timeout.

Configure reads firmware. Refresh updates the last available Wi-Fi RSSI, uptime, counters and report timestamps. Idle diagnostic snapshots publish roughly every five minutes, with earlier updates for changes, manual reads and travel. Health and contact processing continue on every valid reading. Reset Statistics clears only HTTP Reports, Socket Reports and HTTP Corrections. Counters continue internally between snapshots.

WebSocket Status shows verifying until a valid input arrives. A valid live input can restore connected after a delayed close callback. HTTP health is independent of socket status. For a read-only check, disable WebSocket events, save and confirm disabled with current HTTP readings. Re-enable and save, then check for connected and a new socket report after Refresh. Keep control disabled throughout.
