#!/usr/bin/env python3
"""Copies the release APK and writes update.json, which the app reads to find updates.

Usage: make-release.py <apk output dir> <destination dir> [notes]
"""
import hashlib
import json
import pathlib
import sys

source, dest = map(pathlib.Path, sys.argv[1:3])
notes = sys.argv[3].strip() if len(sys.argv) > 3 else ""
metadata = json.loads((source / "output-metadata.json").read_text())
dest.mkdir(parents=True, exist_ok=True)

element = metadata["elements"][0]
apk = (source / element["outputFile"]).read_bytes()
name = "TapTranslate.apk"
(dest / name).write_bytes(apk)
update = {
    "versionCode": element["versionCode"],
    "versionName": element["versionName"],
    "notes": notes,
    "file": {"name": name, "size": len(apk), "sha256": hashlib.sha256(apk).hexdigest()},
}
(dest / "update.json").write_text(json.dumps(update, indent=2, ensure_ascii=False) + "\n")
print(element["versionName"])
