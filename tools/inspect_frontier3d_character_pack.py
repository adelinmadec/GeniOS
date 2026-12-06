#!/usr/bin/env python3
"""Inspect the pinned Cyber-Fantasy avatar pack before wiring models into gameplay."""
from hashlib import sha256
from pathlib import Path
from urllib.request import Request, urlopen
from zipfile import ZipFile
import json, struct

URL = "https://github.com/adelinmadec/Frontier3D/releases/download/Asset/LBG_CyberFantasy_Pack1_ALL4.zip"
EXPECTED = "2bae2a3d3b5a76a9e91aab2a19f66449250c1f5685069f1895e705632a375c71"
OUT = Path("build/frontier3d-character-pack")
OUT.mkdir(parents=True, exist_ok=True)
req = Request(URL, headers={"User-Agent": "GeniOS-Frontier3D-builder"})
with urlopen(req, timeout=120) as response:
    archive = response.read()
actual = sha256(archive).hexdigest()
if actual != EXPECTED:
    raise SystemExit(f"SHA-256 mismatch: expected {EXPECTED}, got {actual}")
zip_path = OUT / "avatar-pack.zip"
zip_path.write_bytes(archive)

def inspect_glb(data):
    if data[:4] != b"glTF":
        raise ValueError("not a GLB/VRM container")
    version, total = struct.unpack_from("<II", data, 4)
    if version != 2 or total != len(data):
        raise ValueError("invalid GLB 2 header/length")
    offset = 12
    while offset < len(data):
        size, kind = struct.unpack_from("<II", data, offset)
        offset += 8
        chunk = data[offset:offset + size]
        offset += size
        if kind == 0x4E4F534A:
            doc = json.loads(chunk.decode("utf-8").rstrip(" \\t\\r\\n\\0"))
            return {
                "animations": [a.get("name", f"Animation {i+1}") for i, a in enumerate(doc.get("animations", []))],
                "skins": len(doc.get("skins", [])),
                "meshes": len(doc.get("meshes", [])),
                "nodes": len(doc.get("nodes", [])),
                "extensionsUsed": doc.get("extensionsUsed", []),
                "extensionsRequired": doc.get("extensionsRequired", []),
            }
    raise ValueError("GLB JSON chunk missing")

rows = []
files = []
with ZipFile(zip_path) as z:
    candidates = sorted(n for n in z.namelist()
                        if n.lower().endswith((".glb", ".vrm")) and not n.startswith("__MACOSX/"))
    candidates = [n for n in candidates if len(z.read(n)) > 4096]
    if len(candidates) < 4:
        raise SystemExit(f"Expected at least 4 full VRM/GLB avatars, found {len(candidates)}: {candidates}")
    print("ARCHIVE_FILES_BEGIN")
    for item in z.namelist():
        print(item)
        files.append({"file": item, "bytes": z.getinfo(item).file_size})
    print("ARCHIVE_FILES_END")
    for name in candidates:
        data = z.read(name)
        info = inspect_glb(data)
        rows.append({"file": name, "bytes": len(data), **info})
        print(json.dumps(rows[-1], ensure_ascii=False))
report = {"archive_sha256": actual, "archive_bytes": len(archive), "files": files, "models": rows}
(OUT / "character-pack-report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\\n", encoding="utf-8")
print(f"INSPECTION_OK: {len(rows)} GLB/VRM avatars; SHA-256 verified.")
