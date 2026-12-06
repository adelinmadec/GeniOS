#!/usr/bin/env python3
"""Fetch the offline Frontier 3D runtime, rigged hero and distinct CC0 enemy models."""
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError
from hashlib import sha1, sha256
import json, struct

ROOT = Path(__file__).resolve().parents[1] / "games" / "frontier3d"
FILES = {
    "vendor/three.module.js": "https://raw.githubusercontent.com/mrdoob/three.js/r160/build/three.module.js",
    "vendor/GLTFLoader.js": "https://raw.githubusercontent.com/mrdoob/three.js/r160/examples/jsm/loaders/GLTFLoader.js",
    "vendor/BufferGeometryUtils.js": "https://raw.githubusercontent.com/mrdoob/three.js/r160/examples/jsm/utils/BufferGeometryUtils.js",
    "vendor/SkeletonUtils.js": "https://raw.githubusercontent.com/mrdoob/three.js/r160/examples/jsm/utils/SkeletonUtils.js",
    "LICENSE-THREE.txt": "https://raw.githubusercontent.com/mrdoob/three.js/r160/LICENSE",
}

# The hero GLB was already uploaded to the user's Frontier3D repository.
HERO = ("https://raw.githubusercontent.com/adelinmadec/Frontier3D/main/chase_-_epic_conquest_2.glb",
        "b05f305a9d2617afbf4155595fed6a54e738fdc2", 3536932)
# Distinct static alien models from the CC0 1.0 Alien Creatures and Monsters pack.
# Their immutable /v1 URLs and published byte lengths are pinned here.
ENEMIES = {
    "Insectoid": ("https://cdn.3dassets.dev/assets/21113/v1/model.glb", 290064),
    "Reptile": ("https://cdn.3dassets.dev/assets/21111/v1/model.glb", 381680),
    "Amphibian": ("https://cdn.3dassets.dev/assets/21112/v1/model.glb", 308636),
    "Floater": ("https://cdn.3dassets.dev/assets/21106/v1/model.glb", 314384),
    "Strider": ("https://cdn.3dassets.dev/assets/21107/v1/model.glb", 189248),
}

def fetch(url):
    req = Request(url, headers={"User-Agent": "GeniOS-Frontier3D-builder"})
    with urlopen(req, timeout=120) as response:
        return response.read()

def git_blob_sha(data):
    return sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest()

def validate_glb(data, name):
    if len(data) < 20 or data[:4] != b"glTF":
        raise SystemExit(f"Invalid GLB header: {name}")
    version, total = struct.unpack_from("<II", data, 4)
    if version != 2 or total != len(data):
        raise SystemExit(f"Invalid GLB 2 version/length: {name}")
    return data

def inspect_json(data, name):
    offset = 12
    while offset < len(data):
        size, kind = struct.unpack_from("<II", data, offset)
        offset += 8
        chunk = data[offset:offset + size]
        offset += size
        if kind == 0x4E4F534A:
            return json.loads(chunk.decode("utf-8").rstrip(" \t\r\n\0"))
    raise SystemExit(f"Missing GLB JSON chunk: {name}")

def main():
    hashes = {}
    for name, url in FILES.items():
        data = fetch(url)
        if not data:
            raise SystemExit(f"Empty vendor file: {name}")
        if name == "vendor/three.module.js" and b"REVISION = '160'" not in data and b'REVISION = "160"' not in data:
            raise SystemExit("The downloaded Three.js engine is not r160.")
        if name.endswith(".js"):
            text = data.decode("utf-8").replace("from 'three';", "from './three.module.js';")
            text = text.replace("../utils/BufferGeometryUtils.js", "./BufferGeometryUtils.js")
            data = text.encode("utf-8")
        target = ROOT / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
        hashes[name] = {"bytes": len(data), "sha256": sha256(data).hexdigest(), "source": url}
        print(f"OK {name}: {len(data)} bytes")

    (ROOT / "assets").mkdir(parents=True, exist_ok=True)

    # Fetch and validate all five CC0 enemy models first. The previous Chase
    # URL points to a separate repository that is not publicly reachable from
    # GitHub Actions (HTTP 404), so it must not block creation of the MDC.
    for kind, (url, expected_size) in ENEMIES.items():
        data = validate_glb(fetch(url), kind + ".glb")
        if len(data) != expected_size:
            raise SystemExit(f"Unexpected size for {kind}.glb: expected {expected_size}, got {len(data)}")
        doc = inspect_json(data, kind + ".glb")
        if not doc.get("meshes"):
            raise SystemExit(f"No mesh in enemy model: {kind}")
        name = f"assets/{kind}.glb"
        (ROOT / name).write_bytes(data)
        hashes[name] = {"bytes": len(data), "sha256": sha256(data).hexdigest(), "source": url,
                        "meshes": len(doc.get("meshes", [])), "license": "CC0 1.0 Universal"}
        print(f"OK {name}: {len(data)} bytes, {len(doc.get('meshes', []))} meshes")

    # Prefer the original animated Chase model when its source is available and
    # its immutable checksum matches. If the external repository returns 404,
    # use the CC0 Reptile GLB as a visible playable-character fallback. The game
    # already has procedural movement/attack effects and safely handles no clips.
    hero_fallback = False
    try:
        hero_data = validate_glb(fetch(HERO[0]), "Chase.glb")
    except HTTPError as exc:
        if exc.code != 404:
            raise
        hero_data = (ROOT / "assets/Reptile.glb").read_bytes()
        hero_fallback = True
        print("NOTICE: Chase source returned HTTP 404; using the validated CC0 Reptile model as player fallback.")
    if not hero_fallback:
        if len(hero_data) != HERO[2] or git_blob_sha(hero_data) != HERO[1]:
            raise SystemExit("The pinned Chase hero model changed; refusing an unverified replacement.")
    hero_doc = inspect_json(hero_data, "Chase.glb")
    if not hero_fallback and (len(hero_doc.get("skins", [])) < 1 or len(hero_doc.get("animations", [])) < 10):
        raise SystemExit("Chase hero must be a skinned, animated character (at least 10 clips).")
    (ROOT / "assets/Chase.glb").write_bytes(hero_data)
    hashes["assets/Chase.glb"] = {
        "bytes": len(hero_data), "sha256": sha256(hero_data).hexdigest(),
        "source": "CC0 Reptile fallback (original Chase source returned HTTP 404)" if hero_fallback else HERO[0],
        "skins": len(hero_doc.get("skins", [])), "animations": len(hero_doc.get("animations", [])),
        "fallback": hero_fallback,
        "license": "CC0 1.0 Universal" if hero_fallback else "Unverified original asset; verify rights before redistribution"
    }
    print(f"OK assets/Chase.glb: {len(hero_data)} bytes, {len(hero_doc.get('animations', []))} animations, fallback={hero_fallback}")

    (ROOT / "LICENSE-CHASE.txt").write_text(
        "The preferred Chase character source is an external repository that returned HTTP 404 "
        "to the build runner. This build therefore uses the Reptile model from the CC0 1.0 "
        "Alien Creatures and Monsters pack as a temporary playable-character fallback. "
        "Replace it with a verified animated Chase GLB when the original asset is accessible.\n",
        encoding="utf-8")
    (ROOT / "LICENSE-XENO.txt").write_text(
        "Alien enemy models Insectoid, Reptile, Amphibian, Floater and Strider are from "
        "Alien Creatures and Monsters by 3DAssets.dev, CC0 1.0 Universal. "
        "Source pack: https://3dassets.dev/packs/xeno-species-and-alien-creatures\n", encoding="utf-8")
    (ROOT / "assets/models-integrity.json").write_text(
        json.dumps(hashes, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"ASSET_FETCH_OK: {len(hashes)} pinned/validated runtime files")

if __name__ == "__main__":
    main()
