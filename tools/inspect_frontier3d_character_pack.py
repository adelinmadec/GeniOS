#!/usr/bin/env python3
"""Inspect the real replacement character model pinned in Frontier3D."""
from hashlib import sha1
from pathlib import Path
from urllib.request import Request, urlopen
import json, struct

URL = "https://raw.githubusercontent.com/adelinmadec/Frontier3D/main/chase_-_epic_conquest_2.glb"
EXPECTED = "b05f305a9d2617afbf4155595fed6a54e738fdc2"
OUT = Path("build/frontier3d-character-pack")
OUT.mkdir(parents=True, exist_ok=True)
req = Request(URL, headers={"User-Agent": "GeniOS-Frontier3D-builder"})
with urlopen(req, timeout=120) as response:
    data = response.read()
actual = sha1(b"blob " + str(len(data)).encode() + b"\\0" + data).hexdigest()
if actual != EXPECTED:
    raise SystemExit(f"Git blob SHA mismatch: expected {EXPECTED}, got {actual}")
if data[:4] != b"glTF":
    raise SystemExit("Replacement character is not a GLB file")
version, total = struct.unpack_from("<II", data, 4)
if version != 2 or total != len(data):
    raise SystemExit("Invalid GLB 2 header/length")
offset = 12
doc = None
while offset < len(data):
    size, kind = struct.unpack_from("<II", data, offset)
    offset += 8
    chunk = data[offset:offset + size]
    offset += size
    if kind == 0x4E4F534A:
        doc = json.loads(chunk.decode("utf-8").rstrip(" \\t\\r\\n\\0"))
        break
if doc is None:
    raise SystemExit("GLB JSON chunk missing")
report = {
    "file": "chase_-_epic_conquest_2.glb",
    "bytes": len(data),
    "git_blob_sha": actual,
    "animations": [a.get("name", f"Animation {i+1}") for i, a in enumerate(doc.get("animations", []))],
    "skins": len(doc.get("skins", [])),
    "meshes": len(doc.get("meshes", [])),
    "nodes": len(doc.get("nodes", [])),
    "extensionsUsed": doc.get("extensionsUsed", []),
    "extensionsRequired": doc.get("extensionsRequired", []),
}
(OUT / "character-pack-report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\\n", encoding="utf-8")
(OUT / "replacement-character.glb").write_bytes(data)
print(json.dumps(report, ensure_ascii=False))
print("INSPECTION_OK")
