import json
import re
from pathlib import Path

for path in Path(".").rglob("*.json"):
    json.loads(path.read_text(encoding="utf-8"))
catalog = json.loads(Path("repository.json").read_text())
assert isinstance(catalog["packages"], list)
for item in catalog["packages"]:
    assert item["name"].strip() and item["location"].startswith("https://")
for path in Path(".").rglob("*.md"):
    for link in re.findall(r"\]\(([^)]+)\)", path.read_text(encoding="utf-8")):
        if "://" not in link:
            assert (path.parent / link.split("#")[0]).exists(), (path, link)
