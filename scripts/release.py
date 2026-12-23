"""Prepare versioned assets. Publishing is opt-in and restricted to branch tips."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
from uuid import UUID

RAW = 'https://raw.githubusercontent.com/goug76/Hubitat/'
WEB = 'https://github.com/goug76/Hubitat'
AUTHOR = 'John Goughenour'


def require(ok, message):
    if not ok:
        raise ValueError(message)


def git(*args):
    return subprocess.check_output(['git', *args], text=True).strip()


def version(value):
    require(re.fullmatch(r'(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}', value),
            'Expected MAJOR.MINOR.PATCH without leading zeroes')
    return tuple(map(int, value.split('.')))


def read(path):
    return json.loads(Path(path).read_text())


def encode(data):
    return (json.dumps(data, indent=2) + '\n').encode()


def prepare(key, branch, sha, tags, preview):
    spec = read('releases/components.json')[key]
    require(re.fullmatch('[a-z][a-z0-9-]*', key), 'Invalid component key')
    require(branch in ('main', 'develop') and branch in spec['branches'], 'Wrong release channel')
    require(re.fullmatch('[a-f0-9]{40}', sha), 'Invalid source revision')
    dev = branch == 'develop'
    artifact = Path(spec['file'])
    source = artifact.read_text()
    require('#include' not in source, 'Build the standalone file first')
    kind = spec['kind']
    require(kind in ('driver', 'app', 'library'), 'Unsupported component')
    method = 'gl' + spec['name'] + 'Version' if kind == 'library' else kind + 'Version'
    matches = re.findall(r"String\s+" + method + r"\(\)\s*\{\s*'([^']+)'\s*\}", source)
    require(len(matches) == 1, 'Expected one version method')
    current = matches[0]
    numeric = version(current)
    prefix = key + '-v'
    suffix = '-dev' if dev else ''
    tag = prefix + current + suffix
    for prior in tags:
        match = re.fullmatch(re.escape(prefix) + r'([0-9.]+)' + suffix, prior)
        if match:
            require(numeric > version(match[1]), 'Release tag already used or newer version exists')
    history = Path('releases', key + '.md').read_text()
    notes = re.findall(r'^## ' + re.escape(current) + r'\n(.*?)(?=^## |\Z)', history, re.M | re.S)
    require(len(notes) == 1 and notes[0].strip(), 'Missing or duplicate changelog entry')
    notes = notes[0].strip()
    assets = {artifact.name: artifact.read_bytes(), 'notes.md': (notes + '\n').encode()}
    changes = {}
    if kind != 'library':
        require(str(UUID(spec['id'])) == spec['id'], 'Invalid component UUID')
        require("name: '" + spec['name'] + "'" in source and "namespace: 'gouglabs'" in source,
                'Unexpected Hubitat identity')
        folder = Path('packages', 'development' if dev else 'production', key)
        manifest = folder / 'packageManifest.json'
        catalog = Path('packages/development/repository.json' if dev else 'repository.json')
        data = read(catalog)
        location = RAW + branch + '/' + manifest.as_posix()
        group = kind + 's'
        if manifest.exists():
            old = read(manifest)
            require(len(old[group]) == 1 and old[group][0]['id'] == spec['id']
                    and old[group][0]['name'] == spec['name']
                    and old[group][0]['namespace'] == 'gouglabs', 'Changed HPM identity')
            previous = version(old['version'])
            require(numeric > previous or (preview and numeric == previous),
                    'Bump version beyond the active HPM manifest')
        item = dict(id=spec['id'], name=spec['name'], namespace='gouglabs',
                    location=RAW + sha + '/' + artifact.as_posix(), required=True)
        if kind == 'app':
            item['oauth'] = spec.get('oauth', False)
        package = dict(packageName=spec['name'], author=AUTHOR, version=current,
                       dateReleased=datetime.now(timezone.utc).date().isoformat(),
                       releaseNotes=notes, licenseFile=RAW + sha + '/LICENSE',
                       documentationLink=WEB + '/tree/' + branch + '/' + folder.as_posix())
        package[group] = [item]
        entry = dict(name=spec['name'], category=spec.get('category', 'Convenience'), location=location,
                     description=spec['description'])
        if spec.get('tags'):
            entry['tags'] = spec['tags']
        others = [p for p in data['packages'] if p['location'] != location]
        require(all(p['name'] != spec['name'] for p in others), 'Duplicate package name')
        data['packages'] = others + [entry]
        changes = {manifest: encode(package), catalog: encode(data)}
        assets['packageManifest.json'] = changes[manifest]
    assets['SHA256SUMS'] = ''.join(
        f'{hashlib.sha256(content).hexdigest()}  {name}\n'
        for name, content in sorted(assets.items())).encode()
    return tag, assets, changes


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('component')
    parser.add_argument('branch', choices=['develop', 'main'])
    parser.add_argument('--publish', action='store_true')
    args = parser.parse_args()
    sha = git('rev-parse', 'HEAD')
    require(not git('status', '--porcelain', '--untracked-files=no'), 'Tracked files changed')
    tag, assets, changes = prepare(args.component, args.branch, sha,
                                   git('tag', '--list').splitlines(), not args.publish)
    out = Path('release-output')
    out.mkdir(exist_ok=True)
    for name, content in assets.items():
        (out / name).write_bytes(content)
    print(tag, sha, 'publish' if args.publish else 'preview')
    if not args.publish:
        return
    require(git('ls-remote', 'origin', 'refs/heads/' + args.branch).split()[0] == sha,
            'Branch moved, rerun against its latest commit')
    for path, content in changes.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(content)
    if changes:
        subprocess.run(['python3', '.github/check.py'], check=True)
        subprocess.run(['python3', 'scripts/hpm_test.py'], check=True)
        git('add', '--', *map(str, changes))
        git('-c', 'user.name=github-actions[bot]',
            '-c', 'user.email=41898282+github-actions[bot]@users.noreply.github.com',
            'commit', '-m', 'Publish HPM metadata for ' + tag)
    # A failed release must never advertise an unverified package to HPM.
    cmd = ['gh', 'release', 'create', tag, '--target', sha, '--title', tag,
           '--notes-file', str(out / 'notes.md')]
    if args.branch == 'develop':
        cmd += ['--prerelease', '--latest=false']
    subprocess.run(cmd + [str(out / name) for name in assets], check=True)
    if changes:
        git('push', 'origin', 'HEAD:refs/heads/' + args.branch)


if __name__ == '__main__':
    main()
