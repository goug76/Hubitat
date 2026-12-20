# Development standards

1. Copy the appropriate template. Replace the sample name and use the gouglabs namespace for new work. Preserve existing names and namespaces during upgrades unless you document a migration.
2. Declare only implemented capabilities. Keep lifecycle methods, commands, communication, event handling and logging in separate sections.
3. Prefer device events. Use refresh to read actual state. Test missed events, duplicate callbacks and reconnection. Startup and refresh must never pulse a relay.
4. Keep credentials in local settings. Review staged changes for tokens, device identifiers, addresses and private logs.
5. Test on a spare device. Record the hub model, platform version, observed events and rollback procedure. Update the component changelog using major.minor.patch versions.
