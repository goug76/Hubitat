"""Build single-file Hubitat scripts from the project's flat library includes."""
import argparse
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
TARGETS = {
    'drivers/xfinity/xfinity-contact.groovy': 'drivers/xfinity-contact.groovy',
    'drivers/notifications/mqtt-notifications.groovy': 'drivers/mqtt-notifications.groovy',
    'drivers/virtual/hybrid-contact-switch.groovy': 'drivers/hybrid-contact-switch.groovy',
    'drivers/shelly/garage-controller.groovy': 'drivers/garage-controller.groovy',
    'drivers/shelly/garage-monitor.groovy': 'drivers/garage-monitor.groovy',
    'packages/development/hpm-test/source.groovy': 'drivers/hpm-test.groovy',
    'templates/modular-contact.groovy': 'drivers/modular-contact.groovy',
    'examples/logging/switch-observer.groovy': 'apps/switch-observer.groovy',
}
INCLUDE = re.compile(r'#include gouglabs\.([A-Za-z][A-Za-z0-9]*)')


def body(name):
    path = ROOT / 'libraries' / (name.lower() + '.groovy')
    text = path.read_text(encoding='utf-8')
    header, marker, methods = text.partition('String gl' + name + 'Version()')
    if (not marker or not re.search(r"\bname:\s*'" + name + "'", header)
            or not re.search(r"namespace:\s*'gouglabs'", header)
            or not re.fullmatch(r'(?:\s*//[^\n]*\n)*\s*library\s*\([^()]*\)\s*', header) or '#include' in text):
        raise ValueError(f'Unsupported library layout in {path}')
    return marker + methods.rstrip()


def assemble(source, text):
    main, includes = [], []
    for line in text.splitlines():
        if not line.strip().startswith('#include'):
            main.append(line)
            continue
        match = INCLUDE.fullmatch(line)
        if not match or match[1] in includes:
            raise ValueError(f'Invalid or duplicate include in {source}: {line}')
        includes.append(match[1])
    if not includes:
        raise ValueError(f'Expected includes in {source}')
    chunks = [f'// Generated from {source}. Edit the source and rebuild.\n' + '\n'.join(main).rstrip()]
    for name in includes:
        chunks.append(f'// Included library: gouglabs.{name}\n' + body(name))
    return '\n\n'.join(chunks) + '\n'


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for source, target in TARGETS.items():
        out = ROOT / 'builds' / target
        data = assemble(source, (ROOT / source).read_text(encoding='utf-8')).encode()
        if args.check:
            if not out.exists() or out.read_bytes() != data:
                raise SystemExit(f'Run python3 scripts/build.py to regenerate {target}')
        else:
            out.parent.mkdir(parents=True, exist_ok=True)
            out.write_bytes(data)
        print(target)
