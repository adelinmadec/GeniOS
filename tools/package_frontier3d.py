#!/usr/bin/env python3
"""Build the self-contained Frontier 3D MDC package."""
from pathlib import Path
from zipfile import ZIP_DEFLATED,ZipFile
import sys
ROOT=Path(__file__).resolve().parents[1];SOURCE=ROOT/"games"/"frontier3d";OUTPUT=ROOT/"dist"/"Frontier3D.MDC"
REQUIRED=("manifest.txt","index.html","vendor/three.module.js","vendor/GLTFLoader.js","vendor/BufferGeometryUtils.js","vendor/SkeletonUtils.js","assets/CesiumMan.glb","assets/Fox.glb","LICENSE-THREE.txt","LICENSE-CESIUM.txt","LICENSE-FOX.txt")
def main():
 for name in REQUIRED:
  p=SOURCE/name
  if not p.is_file() or not p.stat().st_size:raise SystemExit(f"Missing required asset: {p}")
 html=(SOURCE/"index.html").read_text(encoding="utf-8")
 if "GLTFLoader" not in html or "assets/CesiumMan.glb" not in html or "assets/Fox.glb" not in html:raise SystemExit("Real local GLB models are not loaded")
 if "function attack()" not in html or 'id="joy"' not in html:raise SystemExit("Combat or touch controls missing")
 if "getContext('webgl'" not in html and "getContext('webgl2'" not in html:raise SystemExit("WebGL 1/2 compatibility context missing")
 for name in REQUIRED:
  p=SOURCE/name
  if p.suffix==".js":
   text=p.read_text(encoding="utf-8")
   if "from 'three';" in text or 'from "three";' in text:raise SystemExit(f"Unresolved bare Three.js import in {name}")
 for name in ("assets/CesiumMan.glb","assets/Fox.glb"):
  if (SOURCE/name).read_bytes()[:4]!=b"glTF":raise SystemExit(f"Invalid GLB: {name}")
 OUTPUT.parent.mkdir(parents=True,exist_ok=True)
 # Embed both GLB models directly in the HTML. This avoids WebView "Failed to fetch"
 # errors when an MDC is opened from a file/content URI or without network access.
 import base64,json
 embedded={"CesiumMan":base64.b64encode((SOURCE/"assets/CesiumMan.glb").read_bytes()).decode("ascii"),
           "Fox":base64.b64encode((SOURCE/"assets/Fox.glb").read_bytes()).decode("ascii")}
 embedded_tag='<script id="frontier-models" type="application/json">'+json.dumps(embedded,separators=(",",":"))+'</script>'
 packaged_html=html.replace("</head>",embedded_tag+"</head>",1)
 if packaged_html==html:raise SystemExit("Could not inject embedded local 3D models into HTML")
 with ZipFile(OUTPUT,"w",ZIP_DEFLATED,compresslevel=6) as z:
  for name in REQUIRED:
   if name=="index.html":z.writestr(name,packaged_html)
   else:z.write(SOURCE/name,arcname=name)
 with ZipFile(OUTPUT) as z:
  assert z.testzip() is None
  assert set(z.namelist())==set(REQUIRED)
 print(f"Built {OUTPUT} ({OUTPUT.stat().st_size} bytes, {len(REQUIRED)} files)")
 return 0
if __name__=="__main__":sys.exit(main())
