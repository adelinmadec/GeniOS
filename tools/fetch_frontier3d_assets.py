#!/usr/bin/env python3
"""Fetch pinned, license-attributed offline runtime and GLB assets for Frontier 3D."""
from pathlib import Path
from urllib.request import Request, urlopen
from hashlib import sha1
ROOT=Path(__file__).resolve().parents[1]/"games"/"frontier3d"
FILES={
 "vendor/three.module.js":("https://raw.githubusercontent.com/mrdoob/three.js/r180/build/three.module.js","477ca4dafa7af919a2b9818e01b5ae25198d4aa4"),
 "vendor/three.core.js":("https://raw.githubusercontent.com/mrdoob/three.js/r180/build/three.core.js","7dcd0fbcbc04b8d9a20ecb96c1ce344cb55150d5"),
 "vendor/GLTFLoader.js":("https://raw.githubusercontent.com/mrdoob/three.js/r180/examples/jsm/loaders/GLTFLoader.js","38f8c14fb500631f01d39cd54c202eefddcf0987"),
 "vendor/BufferGeometryUtils.js":("https://raw.githubusercontent.com/mrdoob/three.js/r180/examples/jsm/utils/BufferGeometryUtils.js","c84dc7b2bbc99849373e17a6efae609e326f9536"),
 "vendor/SkeletonUtils.js":("https://raw.githubusercontent.com/mrdoob/three.js/r180/examples/jsm/utils/SkeletonUtils.js","e208c7422862941bc55a4cfca4fd2b3a91285954"),
 "assets/CesiumMan.glb":("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/CesiumMan/glTF-Binary/CesiumMan.glb","8586c4e6a59bf8ef585c2a685c50a80d28503216"),
 "assets/Fox.glb":("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/Fox/glTF-Binary/Fox.glb","1ef5c0d05658caea339680fe581aa2c8302b3365"),
}
def git_blob_sha(data):
 return sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()
def main():
 for name,(url,expected) in FILES.items():
  target=ROOT/name;target.parent.mkdir(parents=True,exist_ok=True)
  req=Request(url,headers={"User-Agent":"GeniOS-Frontier3D-builder"})
  with urlopen(req,timeout=60) as response:data=response.read()
  actual=git_blob_sha(data)
  if actual!=expected:raise SystemExit(f"SHA mismatch for {name}: {actual}")
  if name.endswith(".glb") and not data.startswith(b"glTF"):raise SystemExit(f"Invalid GLB: {name}")
  if name.endswith(".js"):
   text=data.decode("utf-8")
   text=text.replace("from 'three';","from './three.module.js';")
   text=text.replace("../utils/BufferGeometryUtils.js","./BufferGeometryUtils.js")
   data=text.encode("utf-8")
  target.write_bytes(data)
  print(f"OK {name}: {len(data)} bytes")
 (ROOT/"LICENSE-CESIUM.txt").write_text("Cesium Man © 2017 Cesium. Licensed under Creative Commons Attribution 4.0 International (CC BY 4.0). Source: KhronosGroup/glTF-Sample-Assets, Models/CesiumMan.\n",encoding="utf-8")
 (ROOT/"LICENSE-FOX.txt").write_text("Fox model: PixelMannen, CC0 1.0 Universal. Rigging and animation: tomkranis, CC BY 4.0. glTF conversion: AsoboStudio and scurest, CC BY 4.0. Source: KhronosGroup/glTF-Sample-Assets, Models/Fox.\n",encoding="utf-8")
if __name__=="__main__":main()
