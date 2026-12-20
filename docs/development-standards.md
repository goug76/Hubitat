# Development standards

1. Copy the appropriate template. Replace the sample name and use the gouglabs namespace for new work. Preserve existing names and namespaces during upgrades unless you document a migration.
2. Declare only implemented capabilities. Keep lifecycle methods, commands, communication, event handling and logging in separate sections.
3. Prefer device events. Use refresh to read actual state. Test missed events, duplicate callbacks and reconnection. Startup and refresh must never pulse a relay.
4. Keep credentials in local settings. Review staged changes for tokens, device identifiers, addresses and private logs.
5. Test on a spare device. Record the hub model, platform version, observed events and rollback procedure. Update the component changelog using major.minor.patch versions.

## Driver contract

Use [the virtual walkthrough](../templates/) as a starting point. Keep public command and scheduled callback names stable. Make helpers private where supported.

| Entry point | Responsibility |
| --- | --- |
| installed | Establish safe defaults without assuming physical state |
| updated | Reconcile settings and replace only owned schedules or subscriptions |
| initialize | Restore timers and subscriptions idempotently after restart |
| configure | Apply documented configuration without operating equipment |
| refresh | Request an authoritative observation without actuating anything |

Separate transport, validation and event publication. Reject malformed responses and out-of-order callbacks. For asynchronous reads, correlate replies with the pending request and expire it on timeout. Never automatically retry a toggle. A command acknowledgment alone cannot establish physical position.

For a single garage reed switch, a released contact only proves the closed limit is no longer detected. Use a travel timeout and preserve uncertainty. Never infer fully open or keep reporting motion indefinitely from that observation.

## Diagnostics and recovery

Use error for failures requiring intervention, warn for recoverable failures, info for meaningful transitions and debug for temporary diagnostics. Avoid logging credentials, raw payloads or callback URLs at any level. Keep the original debug deadline across restarts. Rate-limit repeated transport failures in production.

## Release checklist

- Use a stable name and namespace. Record author, license, repository and version. Keep release versions consistent across source, changelog and package metadata.
- Increment patch for compatible fixes, minor for compatible features and major for breaking changes. Document migrations and rollback.
- Run CI and the relevant hub walkthrough. Record firmware, hardware, expected versus observed events, restart and recovery results.
- Verify clean install, upgrade and removal before publishing a package. Keep test templates out of the catalog.

References: [Hubitat device code](https://docs2.hubitat.com/en/developer/driver/code), [app lifecycle](https://docs2.hubitat.com/en/developer/app/overview), [HPM developer guide](https://hubitatpackagemanager.hubitatcommunity.com/devs1.html).

## Device page and logs

Give each preference a short title and a description explaining the effect and units. Keep the source, author, license and guide URL in the header. Use one version method for the displayed version and log prefix. Prefix messages with the device display name and version. Store timestamps as epoch milliseconds internally, display local time with its zone, and use UTC if the hub has no configured zone. Never refresh a reading just to reformat it.
