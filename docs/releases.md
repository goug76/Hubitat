# Component releases

Open [Release component](https://github.com/goug76/Hubitat/actions/workflows/release.yml) in GitHub Actions. Select **Run workflow**, choose the branch and component, and leave **Publish** clear for a preview. Download the release-preview artifact and inspect its files. No tag, release or branch change occurs during preview. The check workflow also exercises the HPM preview on ordinary pushes and saves an hpm-test-dry-run artifact.

| Branch | Release example | Distribution |
| --- | --- | --- |
| develop | logging-v0.2.0-dev | Public GitHub prerelease. Development HPM catalog for eligible drivers and apps |
| main | logging-v0.2.0 | Stable public GitHub release. Production HPM catalog for eligible drivers and apps |

Logging, Utilities and Health publish native library files only. HPM Test is restricted to develop. Its live manifest stays on 0.1.1 until a newer version is explicitly published. No community directory submission is performed. Hybrid Contact Switch and MQTT Notifications support both channels. Registration alone does not publish a package.

## Publishing

1. Use feature/* or fix/* branches. Change the source version and add a matching level-two heading such as **## 0.2.0** with notes in releases/COMPONENT.md. Use three numeric fields without leading zeros. Each component and channel has independent tags.
2. Run python3 scripts/build.py and commit the generated outputs with the sources. Library changes may regenerate several consumers. Each distributed consumer needs its own version bump to ship those changes.
3. Integrate on develop, test on a hub and preview. Merge tested work into main before a stable release. Verify the preview commit is still the intended branch tip.
4. Run the same workflow with **Publish** selected. The checks rerun. GitHub Actions needs contents write permission and the target branch must allow the automated manifest commit. The job uses the built-in token.
5. Inspect release assets and verify SHA256SUMS from the extracted directory with sha256sum --check SHA256SUMS. For HPM check the channel manifest, then verify an update from an existing hub. Previewing the current HPM version is allowed before its first tag. Publishing requires a version above the active channel manifest.

## Registering a component

Add an entry in [components.json](../releases/components.json), the workflow choice list, a changelog, and tests. The builder must generate a committed standalone script for each app or driver. The current adapter supports one required script per package. Use driverVersion(), appVersion() or glNameVersion() following the existing String method conventions. Use the gouglabs namespace, a unique persistent UUID, an exact Hubitat name and a description. Keep package keys stable. Set oauth for apps that need it. For a new package, add its installation guide under packages/development/KEY or packages/production/KEY. Channel manifests point at the exact tested source commit. Keep development and production instances on separate test hubs when identities overlap.

## Recovery

If validation fails, fix the cause and preview again. If GitHub release creation fails, inspect drafts, tags and assets before retrying. No catalog push occurs on this path.

If GitHub publishes but the branch advances or rejects the push, the release may exist without an HPM update. Do not force-push or move the tag. Review the release manifest asset and checksums, confirm that the referenced SHA and driver identity are correct, and reconcile that manifest and its catalog entry on a fresh branch through review. Never overwrite a newer package. Ship corrections under a new version. For rollback, restore known-good source and issue a higher patch version.

## Validation

Run python3 -B scripts/test_release.py for component previews, version guards and a temporary local Git remote with a simulated GitHub CLI. No GitHub release is created by those tests. The regular repository workflow runs Groovy checks, rebuilds the files and validates the pinned HPM package.
