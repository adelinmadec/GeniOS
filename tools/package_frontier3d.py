#!/usr/bin/env python3
"""Build the self-contained Frontier 3D MDC package."""
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile
import sys, base64, json, struct

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "games" / "frontier3d"
OUTPUT = ROOT / "dist" / "Frontier3D.MDC"
MODELS = ("Chase", "Insectoid", "Reptile", "Amphibian", "Floater", "Strider")
REQUIRED = (
    "manifest.txt", "index.html",
    "vendor/three.module.js", "vendor/GLTFLoader.js",
    "vendor/BufferGeometryUtils.js", "vendor/SkeletonUtils.js",
    "assets/models-integrity.json",
    *(f"assets/{name}.glb" for name in MODELS),
    "LICENSE-THREE.txt", "LICENSE-CHASE.txt", "LICENSE-XENO.txt",
)

def validate_glb(path):
    data = path.read_bytes()
    if len(data) < 20 or data[:4] != b"glTF":
        raise SystemExit(f"Invalid GLB header: {path.name}")
    version, total = struct.unpack_from("<II", data, 4)
    if version != 2 or total != len(data):
        raise SystemExit(f"Invalid GLB 2 version/length: {path.name}")

def main():
    for name in REQUIRED:
        path = SOURCE / name
        if not path.is_file() or not path.stat().st_size:
            raise SystemExit(f"Missing required asset: {path}")
    html = (SOURCE / "index.html").read_text(encoding="utf-8")
    for token in ("GLTFLoader", "loadLocalModel", "parseAsync", "function attack()", 'id="joy"', "enemyAssets", "playPlayerAnimation"):
        if token not in html:
            raise SystemExit(f"Required game feature missing: {token}")
    if "getContext('webgl'" not in html and "getContext('webgl2'" not in html:
        raise SystemExit("WebGL 1/2 compatibility context missing")
    for name in REQUIRED:
        path = SOURCE / name
        if path.suffix == ".js":
            text = path.read_text(encoding="utf-8")
            if "from 'three';" in text or 'from "three";' in text:
                raise SystemExit(f"Unresolved bare Three.js import in {name}")
    for name in MODELS:
        validate_glb(SOURCE / f"assets/{name}.glb")
    integrity = json.loads((SOURCE / "assets/models-integrity.json").read_text(encoding="utf-8"))
    for name in MODELS:
        key = f"assets/{name}.glb"
        if integrity.get(key, {}).get("bytes") != (SOURCE / key).stat().st_size:
            raise SystemExit(f"Asset integrity metadata mismatch: {key}")

    embedded = {
        name: base64.b64encode((SOURCE / f"assets/{name}.glb").read_bytes()).decode("ascii")
        for name in MODELS
    }
    embedded_tag = '<script id="frontier-models" type="application/json">' + json.dumps(embedded, separators=(",", ":")) + "</script>"
    packaged_html = html.replace("</head>", embedded_tag + "</head>", 1)
    if packaged_html == html:
        raise SystemExit("Could not inject embedded local 3D models into HTML")

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(OUTPUT, "w", ZIP_DEFLATED, compresslevel=6) as archive:
        for name in REQUIRED:
            if name == "index.html":
                archive.writestr(name, packaged_html)
            else:
                archive.write(SOURCE / name, arcname=name)
    with ZipFile(OUTPUT) as archive:
        if archive.testzip() is not None:
            raise SystemExit("MDC archive integrity check failed")
        if set(archive.namelist()) != set(REQUIRED):
            raise SystemExit("MDC archive file list does not match required manifest")
    print(f"Built {OUTPUT} ({OUTPUT.stat().st_size} bytes, {len(REQUIRED)} files, {len(MODELS)} embedded GLB models)")
    return 0

if __name__ == "__main__":
    sys.exit(main())
