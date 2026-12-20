# Utilities 0.1.0

1. In Libraries Code, import and save [gouglabs.Utilities](../../libraries/utilities.groovy).
2. In Drivers Code, create a new entry and import [the test driver](test-driver.groovy). Leave the contact and logging examples in place.
3. Create a virtual device of type **Goug Labs Utilities Test**. Click **Test Utilities**. Expect **12/12 passed**, version **0.1.0**, a local timestamp and **1 day, 2 hours, 3 minutes, 4 seconds**. Compare Last Test with the hub clock. If the command stops before updating the result, check Logs for exceptions.
4. To remove the example, delete the virtual device before its driver code. Keep Utilities while any consumer uses it.

Use `#include gouglabs.Utilities` at column one in an app or driver. No Logging dependency, preferences, timers or persistent state are required.

| Method | Behavior |
| --- | --- |
| glFormatTimestamp(ms) | Hub time zone with abbreviation, UTC fallback |
| glFormatDuration(ms) | Whole seconds, omitting empty units. A day is 24 hours |
| glTimeSince(ms) | Elapsed milliseconds, zero for future timestamps |
| glIsExpired(ms) | True at or after the deadline |
| glToInteger(value) | Signed 32-bit integer, no fractional text |
| glToDecimal(value) | BigDecimal from plain decimal notation |
| glToBoolean(value) | Accepts true/false, on/off, yes/no and 1/0 ignoring case and surrounding spaces |
| glClamp(value, low, high) | Inclusive decimal bounds. Reversed bounds return null |
| glIsBlank(value) | True for null, empty or whitespace |
| glCleanString(value) | Trim and collapse whitespace. Null becomes empty text |
| glTruncate(value, limit) | Keep at most limit Unicode code points. Null text becomes empty. Invalid limits return null |
| glMask(value) | Four asterisks for any nonblank value, empty otherwise. Masks the whole input |

Times use nonnegative whole milliseconds. Invalid time or conversion inputs return null. Test explicitly for null before using a result in automation. For example, a missing report should remain unknown.

```groovy
Boolean active = glToBoolean(rawValue)
if (active == null) return
sendEvent(name: 'switch', value: active ? 'on' : 'off')
```

Run `groovy tests/utilities.groovy` from the repository root. Automated tests use a controlled clock and simulate library inclusion. Hubitat compilation and the device page require the live check above.
