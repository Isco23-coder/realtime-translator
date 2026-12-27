#!/usr/bin/env python3
"""Collects the release APKs and writes update.json, which the app reads to find updates.

Usage: make-release.py <apk output dir> <destination dir> [notes]
"""
import hashlib
import json
import pathlib
import shutil
import sys

source, dest = map(pathlib.Path, sys.argv[1:3])
notes = sys.argv[3].strip() if len(sys.argv) > 3 else ""
metadata = json.loads((source / "output-metadata.json").read_text())
dest.mkdir(parents=True, exist_ok=True)

files = {}
for element in metadata["elements"]:
    abi = element["filters"][0]["value"]
    data = (source / element["outputFile"]).read_bytes()
    name = f"TapTranslate-{abi}.apk"
    shutil.copyfile(source / element["outputFile"], dest / name)
    files[abi] = {"name": name, "size": len(data), "sha256": hashlib.sha256(data).hexdigest()}

first = metadata["elements"][0]
update = {
    "versionCode": first["versionCode"],
    "versionName": first["versionName"],
    "notes": notes,
    "files": files,
}
(dest / "update.json").write_text(json.dumps(update, indent=2, ensure_ascii=False) + "\n")
print(first["versionName"])
