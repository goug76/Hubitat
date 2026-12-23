# Hybrid Contact Switch (development)

Once published, install **Goug Labs Virtual Hybrid Contact Switch** from the development HPM catalog. Create a virtual device using this driver and save preferences. Keep MQTT disabled for the first test.

Set Auto off to 5 seconds. Use either contact opening or switch turning on to trigger a test announcement. Press On once. Expect one announcement, then off and closed after five seconds. The reset prepares the next trigger.

For MQTT, subscribe to an isolated test topic before enabling publishing. Select Exclude automatic Off to send only the initial on during a timed cycle. See the [driver guide](../../../drivers/virtual/README.md) for all modes and migration checks.
