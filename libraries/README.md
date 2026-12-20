Document each shared library’s consumers and version requirements. Test upgrades against every consumer.

## When to share code

Start standalone. Extract a helper when two real consumers need the same behavior and can share a tested update path. Prefix helper names to avoid collisions. Keep device state, commands, preferences and schedules in the consumer.

Hubitat supports named libraries. Include expansion occurs when saving a consumer. Test a fresh installation, library change, consumer re-save and rollback before relying on automatic distribution. No production package currently requires a library.

See [Hubitat library definition](https://docs2.hubitat.com/en/developer/library-definition), [include example](https://community.hubitat.com/t/how-to-use-library-code/76131) and [the sample exercise](../templates/).
