# Tracking a missed event

Compare the physical state with the device event history on the owning hub. Record the last correct event and its time. Run a read-only refresh if supported.

- If refresh corrects the state, inspect subscriptions and callback delivery.
- If the owning hub is correct, compare the linked device and rule logs.
- If refresh fails, check device connectivity and driver logs.

Turn off debug logging after testing. Redact identifiers, tokens and callback URLs before filing an issue.
