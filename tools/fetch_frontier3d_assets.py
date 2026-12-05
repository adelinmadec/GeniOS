#!/usr/bin/env python3
"""Fetch pinned Three.js r160 and licensed glTF models for offline Frontier 3D."""
from pathlib import Path
from urllib.request import Request,urlopen
from hashlib import sha1
ROOT=Path(__file__).resolve().parents[1]/"games"/"frontier3d"
FILES={
 "vendor/three.module.js":("https://raw.githubusercontent.com/mrdoob/three.js/r160/build/three.module.js","0bcc7a286da2c115853ceec9deea19923e10ddc1"),
 "vendor/GLTFLoader.js":("https://raw.githubusercontent.com/mrdoob/three.js/r160/examples/jsm/loaders/GLTFLoader.js","440ecb714846d41bcce840bec05eb9dcb5513793"),
 "vendor/BufferGeometryUtils.js":("https://raw.githubusercontent.com/mrdoob/three.js/r160/examples/jsm/utils/BufferGeometryUtils.js","087878da3e5f593f586ea421da522fc0a8244c85"),
 "vendor/SkeletonUtils.js":("https://raw.githubusercontent.com/mrdoob/three.js/r160/examples/jsm/utils/SkeletonUtils.js","f14195ca5ec048c6347c9a28705656cd638511b9"),
 "LICENSE-THREE.txt":("https://raw.githubusercontent.com/mrdoob/three.js/r160/LICENSE","d07e209686512b9ac93d7df5481a4a6f622093e7"),
 "assets/CesiumMan.glb":("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/CesiumMan/glTF-Binary/CesiumMan.glb","8586c4e6a59bf8ef585c2a685c50a80d28503216"),
 "assets/Fox.glb":("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/Fox/glTF-Binary/Fox.glb","1ef5c0d05658caea339680fe581aa2c8302b3365"),
}
def git_blob_sha(data):
 return sha1(b"blob "+str(len(data)).encode()+b"\\0"+data).hexdigest()
def main():
 for name,(url,expected) in FILES.items():
  target=ROOT/name;target.parent.mkdir(parents=True,exist_ok=True)
  req=Request(url,headers={"User-Agent":"GeniOS-Frontier3D-builder"})
  with urlopen(req,timeout=60) as response:data=response.read()
  actual=git_blob_sha(data)
  if actual!=expected:raise SystemExit(f"SHA mismatch for {name}: {actual}")
  if name.endswith(".glb") and not data.startswith(b"glTF"):raise SystemExit(f"Invalid GLB: {name}")
  if name.endswith(".js"):
   text=data.decode("utf-8").replace("from 'three';","from './three.module.js';")
   text=text.replace("../utils/BufferGeometryUtils.js","./BufferGeometryUtils.js")
   data=text.encode("utf-8")
  target.write_bytes(data);print(f"OK {name}: {len(data)} bytes")
 (ROOT/"LICENSE-CESIUM.txt").write_text("Cesium Man © 2017 Cesium. Licensed under Creative Commons Attribution 4.0 International (CC BY 4.0). Source: KhronosGroup/glTF-Sample-Assets, Models/CesiumMan.\\n",encoding="utf-8")
 (ROOT/"LICENSE-FOX.txt").write_text("Fox model: PixelMannen, CC0 1.0 Universal. Rigging and animation: tomkranis, CC BY 4.0. glTF conversion: AsoboStudio and scurest, CC BY 4.0. Source: KhronosGroup/glTF-Sample-Assets, Models/Fox.\\n",encoding="utf-8")
if __name__=="__main__":main()
