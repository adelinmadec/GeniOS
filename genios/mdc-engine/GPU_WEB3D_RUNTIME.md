# GeniOS GPU runtime for heavy HTML/Three.js games

The HTML .MDC host serves genios-gpu-runtime.js from the read-only system path
/usr/share/genios/genios-gpu-runtime.js and injects it before the game's scripts.
The runtime is local/offline; it does not download code or assets.

## Three.js integration

After creating the renderer, attach it once:

\`\`\`js
const renderer = new THREE.WebGLRenderer({ antialias: true, powerPreference: "high-performance" });
GeniOSPerformance.attachRenderer(renderer, THREE);
\`\`\`

The runtime caps device pixel ratio according to the active GeniOS profile and
device memory, tracks per-render renderer.info counters, and updates the
renderer when the profile changes. Classic global Three.js builds are detected and
attached automatically; module-based Three.js imports must call attachRenderer()
explicitly because they do not expose a global constructor.

Dispose resources when unloading a scene/chunk:

\`\`\`js
GeniOSPerformance.disposeObject3D(chunkRoot); // disposes geometry, materials, textures, skeletons and detaches
\`\`\`

For render targets or other standalone GPU resources:

\`\`\`js
GeniOSPerformance.disposeResources(renderTarget);
\`\`\`

Read monitoring data:

\`\`\`js
const caps = GeniOSPerformance.getCapabilities();
const frame = GeniOSPerformance.getStats(); // calls, triangles, geometries, textures, programs
\`\`\`

## KTX2/Basis and Draco

Compression is not automatic and cannot be safely retrofitted to arbitrary assets
at runtime. Convert textures to KTX2/Basis and include the matching Three.js
KTX2Loader module plus its basis/ transcoder files inside the .MDC.
Then configure it against the actual renderer:

\`\`\`js
const ktx2 = GeniOSPerformance.createKTX2Loader(THREE, renderer, "./basis/");
gltfLoader.setKTX2Loader(ktx2);
\`\`\`

For Draco-compressed GLB geometry, include the Three.js DRACOLoader module and
matching decoder assets in the package:

\`\`\`js
const draco = GeniOSPerformance.createDracoLoader(THREE, "./draco/");
gltfLoader.setDRACOLoader(draco);
\`\`\`

Use InstancedMesh for repeated props (grass, trees, rocks, repeated pickups)
at game-authoring time. The runtime cannot safely merge arbitrary scene objects
because they may have different transforms, animation, materials, or visibility.

## Limits and fallback behaviour

* WebGL does not expose a portable exact VRAM-used counter. The runtime reports
  Three.js resource/draw counters and device capabilities, not fabricated VRAM.
* navigator.deviceMemory and GPU renderer strings are optional browser hints.
* If WebGL, KTX2, Draco, or device-memory hints are unavailable, normal game
  loading remains available; optional helpers fail with a clear error.
* Heavy games must still implement chunk/LOD streaming, bounded enemy/object
  counts, texture budgets, and disposal when chunks unload.
* The runtime does not force a frame-rate cap or change game simulation speed.
