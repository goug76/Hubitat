"""Prepare or verify the development-only HPM test package."""
import argparse
import json
import re
import subprocess
from datetime import date
from pathlib import Path

root = Path(__file__).resolve().parents[1]
dev = root / 'packages/development'
manifest = dev / 'hpm-test/packageManifest.json'
catalog = dev / 'repository.json'
driver = 'builds/drivers/hpm-test.groovy'
url = 'https://raw.githubusercontent.com/goug76/Hubitat/'
web = 'https://github.com/goug76/Hubitat'
author = 'John Goughenour'
name = 'Goug Labs HPM Test'
identity = 'c217334b-9213-4e23-9d4c-f5639ab21f42'
entry = dict(name=name, category='Convenience',
             location=url + 'develop/packages/development/hpm-test/packageManifest.json',
             description='Virtual driver for HPM installation, upgrade and repair testing.')


def documents(pin, released, notes, source):
    if not re.fullmatch('[0-9a-f]{40}', pin) or not notes.strip():
        raise ValueError('Provide a full commit SHA and release notes')
    version = re.search(r"String driverVersion\(\) \{ '(\d+\.\d+\.\d+)' \}", source)[1]
    if '#include' in source or f"definition(name: '{name}', namespace: 'gouglabs'" not in source:
        raise ValueError('Expected standalone test driver with the original identity')
    package = dict(packageName=name, author=author, version=version,
                   dateReleased=date.fromisoformat(released).isoformat(),
                   releaseNotes=notes, licenseFile=url + pin + '/LICENSE',
                   documentationLink=web + '/tree/develop/packages/development/hpm-test',
                   drivers=[dict(id=identity, name=name, namespace='gouglabs',
                                 location=url + pin + '/' + driver, required=True)])
    return {manifest: package, catalog: dict(author=author, gitHubUrl=web, packages=[entry])}


def verify_pin(pin):
    if not re.fullmatch('[0-9a-f]{40}', pin):
        raise ValueError('Invalid revision')
    return subprocess.check_output(['git', 'show', pin + ':' + driver], cwd=root).decode()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--prepare', nargs=3, metavar=('SHA', 'YYYY-MM-DD', 'NOTES'))
    args = parser.parse_args()
    if args.prepare:
        pin, released, notes = args.prepare
    else:
        actual = json.loads(manifest.read_text())
        pin = actual['drivers'][0]['location'].split('/')[-4]
        released, notes = actual['dateReleased'], actual['releaseNotes']
    expected = documents(pin, released, notes, verify_pin(pin))
    if entry['location'] in (root / 'repository.json').read_text() or name in (root / 'repository.json').read_text():
        raise ValueError('Development test package leaked into the production catalog')
    for path, doc in expected.items():
        if path == catalog:
            current = json.loads(path.read_text())
            others = [item for item in current["packages"] if item["location"] != entry["location"]]
            if any(item["name"] == name for item in others):
                raise ValueError("Duplicate test package")
            doc["packages"] = others + [entry]
            if not args.prepare:
                if current["packages"].count(entry) != 1:
                    raise ValueError("Missing or invalid test package entry")
                continue
        if args.prepare:
            path.write_text(json.dumps(doc, indent=2) + '\n')
        elif json.loads(path.read_text()) != doc:
            raise ValueError(f'Unexpected HPM fields in {path}')
    print('HPM test package', expected[manifest]['version'], pin)
