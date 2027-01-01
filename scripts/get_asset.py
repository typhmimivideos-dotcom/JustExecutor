#!/usr/bin/env python3
import json, os, re, sys, urllib.request

repo, version, pattern, out = sys.argv[1:5]
if version in ("", "latest"):
    api = f"https://api.github.com/repos/{repo}/releases/latest"
else:
    api = f"https://api.github.com/repos/{repo}/releases/tags/{version}"

headers = {"User-Agent": "omega-build"}
token = os.environ.get("GITHUB_TOKEN")
if token:
    headers["Authorization"] = f"Bearer {token}"

req = urllib.request.Request(api, headers=headers)
with urllib.request.urlopen(req, timeout=60) as r:
    data = json.load(r)

for asset in data.get("assets", []):
    name = asset.get("name", "")
    if re.search(pattern, name, re.I):
        url = asset["browser_download_url"]
        print(f"Downloading {name} -> {out}")
        urllib.request.urlretrieve(url, out)
        sys.exit(0)

raise SystemExit(f"Asset not found: repo={repo} version={version} pattern={pattern}")
