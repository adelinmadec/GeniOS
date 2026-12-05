#!/usr/bin/env python3
"""Build the self-contained Frontier 3D MDC package."""
from base64 import b64encode
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile
import sys

ROOT=Path(__file__).resolve().parents[1]
SOURCE=ROOT/"games"/"frontier3d"
OUTPUT=ROOT/"dist"/"Frontier3D.MDC"
REQUIRED=("manifest.txt","index.html","vendor/three.module.js","vendor/GLTFLoader.js","vendor/BufferGeometryUtils.js","vendor/SkeletonUtils.js","assets/CesiumMan.glb","assets/Fox.glb","LICENSE-THREE.txt","LICENSE-CESIUM.txt","LICENSE-FOX.txt")

def main():
    for name in REQUIRED:
        path=SOURCE/name
        if not path.is_file() or not path.stat().st_size:
            raise SystemExit(f"Missing required asset: {path}")
    html=(SOURCE/"index.html").read_text(encoding="utf-8")
    marker="<!-- FRONTIER_EMBEDDED_MODELS -->"
    if marker not in html:
        raise SystemExit("Missing embedded-model insertion marker in index.html")
    if "parseEmbedded" not in html or "GLTFLoader" not in html:
        raise SystemExit("Game must parse embedded GLB models without network fetch")
    if "function attack()" not in html or 'id="joy"' not in html:
        raise SystemExit("Combat or touch controls missing")
    if "getContext('webgl'" not in html and "getContext('webgl2'" not in html:
        raise SystemExit("WebGL 1/2 compatibility context missing")
    for name in REQUIRED:
        path=SOURCE/name
        if path.suffix==".js":
            text=path.read_text(encoding="utf-8")
            if "from 'three';" in text or 'from "three";' in text:
                raise SystemExit(f"Unresolved bare Three.js import in {name}")
    hero=(SOURCE/"assets/CesiumMan.glb").read_bytes()
    enemy=(SOURCE/"assets/Fox.glb").read_bytes()
    for name,data in (("CesiumMan.glb",hero),("Fox.glb",enemy)):
        if data[:4]!=b"glTF":
            raise SystemExit(f"Invalid GLB: {name}")
    injection=(
        "<script>window.__FRONTIER_MODELS__={hero:'"
        +b64encode(hero).decode("ascii")
        +"',enemy:'"
        +b64encode(enemy).decode("ascii")
        +"'};</script>"
    )
    packaged_html=html.replace(marker,injection,1)
    if marker in packaged_html or "window.__FRONTIER_MODELS__" not in packaged_html:
        raise SystemExit("Embedded GLB injection failed")
    OUTPUT.parent.mkdir(parents=True,exist_ok=True)
    with ZipFile(OUTPUT,"w",ZIP_DEFLATED,compresslevel=6) as archive:
        for name in REQUIRED:
            if name=="index.html":
                archive.writestr(name,packaged_html)
            else:
                archive.write(SOURCE/name,arcname=name)
    with ZipFile(OUTPUT) as archive:
        assert archive.testzip() is None
        assert set(archive.namelist())==set(REQUIRED)
        built=archive.read("index.html").decode("utf-8")
        assert "window.__FRONTIER_MODELS__" in built
        assert "parseEmbedded" in built
    print(f"Built {OUTPUT} ({OUTPUT.stat().st_size} bytes, {len(REQUIRED)} files; GLB models embedded)")
    return 0

if __name__=="__main__":
    sys.exit(main())
