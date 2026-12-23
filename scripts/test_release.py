import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import release
import hpm_test


class ReleaseTests(unittest.TestCase):
    def test_xfinity_development(self):
        key = 'xfinity-contact'
        sha = 'e'*40
        tag, files, changes = release.prepare(key, 'develop', sha, [], True)
        manifest = json.loads(files['packageManifest.json'])
        self.assertEqual(tag, key + '-v' + manifest['version'] + '-dev')
        self.assertEqual(manifest['drivers'][0]['location'], release.RAW + sha + '/builds/drivers/xfinity-contact.groovy')
        folder = Path('packages/development') / key
        catalog = folder.parent / 'repository.json'
        self.assertEqual(set(changes), {catalog, folder / 'packageManifest.json'})
        entry, = [item for item in json.loads(changes[catalog])['packages'] if item['name'] == manifest['packageName']]
        self.assertEqual(entry['tags'], ['Zigbee', 'Doors & Windows', 'Monitoring', 'MQTT'])
        self.assertTrue((folder / 'README.md').is_file())
        with self.assertRaises(ValueError):
            release.prepare(key, 'main', sha, [], True)

    def test_preview(self):
        for key, spec in release.read('releases/components.json').items():
            for branch in spec['branches']:
                tag, files, changes = release.prepare(key, branch, 'a'*40, [], True)
                for line in files['SHA256SUMS'].decode().splitlines():
                    digest, name = line.split('  ')
                    self.assertEqual(digest, hashlib.sha256(files[name]).hexdigest())
                self.assertEqual(bool(changes), spec['kind'] != 'library')
                with self.assertRaises(ValueError):
                    release.prepare(key, branch, 'a'*40, [tag], False)

    def test_notification_channels(self):
        key = 'mqtt-notifications'
        for branch, channel, catalog in [
            ('develop', 'development', 'packages/development/repository.json'),
            ('main', 'production', 'repository.json'),
        ]:
            sha = 'a' * 40
            _, assets, changes = release.prepare(key, branch, sha, [], True)
            folder = Path('packages', channel, key)
            self.assertTrue((folder / 'README.md').is_file())
            manifest = folder / 'packageManifest.json'
            self.assertEqual(set(changes), {manifest, Path(catalog)})
            self.assertEqual(changes[manifest], assets['packageManifest.json'])
            package = json.loads(changes[manifest])
            driver, = package['drivers']
            self.assertEqual(driver['id'], '86186529-b7fc-486f-bc2e-7a3f98a117d8')
            self.assertEqual(driver['location'], release.RAW + sha + '/builds/drivers/' + key + '.groovy')
            entries = json.loads(changes[Path(catalog)])['packages']
            entry, = [item for item in entries if item['name'] == package['packageName']]
            self.assertEqual(entry['location'], release.RAW + branch + '/' + str(manifest))

    def test_guards(self):
        for bad in ['1.2', 'v1.2.3', '01.2.3', '1.02.3', '1.2.3-beta']:
            with self.assertRaises(ValueError):
                release.version(bad)
        with self.assertRaises(ValueError):
            release.prepare('hpm-test', 'main', 'b'*40, [], True)
        with self.assertRaises(ValueError):
            release.prepare('logging', 'main', 'b'*40, ['logging-v9.0.0'], False)

    def test_new_package(self):
        specs = release.read('releases/components.json')
        specs['sample'] = dict(specs['hpm-test'], branches=['main'])
        original = release.read
        with patch.object(release, 'read', side_effect=lambda p: specs if str(p).endswith('components.json') else original(p)), \
                patch.object(Path, 'read_text', autospec=True, side_effect=self.read_fixture):
            _, _, changes = release.prepare('sample', 'main', 'd'*40, [], False)
            self.assertIn(Path('repository.json'), changes)
            self.assertIn(Path('packages/production/sample/packageManifest.json'), changes)

    @staticmethod
    def read_fixture(path):
        if path.name == 'sample.md':
            path = Path('releases/hpm-test.md')
        return path.read_bytes().decode()

    def test_sandbox_publish(self):
        # Local git only. Stub the GitHub CLI and verify its exact arguments.
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            repo = root / 'repo'
            repo.mkdir()
            for file in ['scripts/release.py', 'scripts/hpm_test.py', '.github/check.py',
                         'releases/components.json', 'releases/hpm-test.md', 'repository.json',
                         'packages/development/repository.json', hpm_test.driver]:
                (repo/file).parent.mkdir(parents=True, exist_ok=True)
                shutil.copy(file, repo/file)
            path = repo/'packages/development/hpm-test/packageManifest.json'
            path.parent.mkdir(parents=True)
            old = release.read(hpm_test.manifest)
            current = release.prepare('hpm-test','develop','a'*40,[],True)[0].split('-v')[1].removesuffix('-dev')
            old['version'] = '0.0.0'
            path.write_bytes(release.encode(old))
            def run(*cmd, **kw):
                return subprocess.run(cmd, cwd=repo, capture_output=True, text=True, **kw)
            def git(*args):
                return run('git', *args, check=True).stdout.strip()
            git('init', '-b', 'develop')
            git('add', '.')
            git('-c', 'user.name=Tester', '-c', 'user.email=test@example.org', 'commit', '-m', 'fixture')
            sha = git('rev-parse', 'HEAD')
            git('init', '--bare', str(root/'remote'))
            git('remote', 'add', 'origin', str(root/'remote'))
            git('push', 'origin', 'develop')
            cli = root/'gh'
            cli.write_text('#!/bin/sh\nprintf "%s\\n" "$@" > args\nexit "$STUB_EXIT"\n')
            cli.chmod(0o755)
            env = dict(os.environ, PATH=str(root)+os.pathsep+os.environ['PATH'], STUB_EXIT='1')
            cmd = ['python3', 'scripts/release.py', 'hpm-test', 'develop', '--publish']
            result = run(*cmd, env=env)
            self.assertNotEqual(result.returncode, 0)
            self.assertTrue((repo/'args').exists(), result.stderr)
            self.assertTrue(git('ls-remote', 'origin', 'refs/heads/develop').startswith(sha))
            git('reset', '--hard', sha)
            env['STUB_EXIT'] = '0'
            result = run(*cmd, env=env)
            self.assertEqual(result.returncode, 0, result.stderr)
            args = (repo/'args').read_text().splitlines()
            self.assertIn('--prerelease', args)
            self.assertEqual(args[args.index('--target')+1], sha)
            self.assertEqual(release.read(path)['version'], current)
            self.assertIn(sha, release.read(path)['drivers'][0]['location'])
            self.assertTrue(git('ls-remote', 'origin', 'refs/heads/develop').startswith(git('rev-parse','HEAD')))
            self.assertNotEqual(run(*cmd, env=env).returncode, 0)


if __name__ == '__main__':
    unittest.main()
