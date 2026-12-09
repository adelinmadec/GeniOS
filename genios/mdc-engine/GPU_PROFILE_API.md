# GeniOS adaptive GPU profile API for .MDC games

GeniOS provides one shared GPU profile service to installed `.MDC` games. The default mode is `auto`.

## Profile modes
- `auto`: adapts to measured dedicated VRAM pressure. Critical pressure (85%+) selects economy; moderate pressure selects balanced; low pressure selects performance when GPU utilization permits.
- `performance`: high texture quality, full render scale, no forced effect reduction.
- `balanced`: medium textures, 90% render scale and a 60 FPS target.
- `economy`: low textures, 70% render scale, reduced effects and a 45 FPS target.
- `off`: disables automatic profile adjustments.

The detector uses NVIDIA `nvidia-smi` or AMD DRM sysfs counters when available. Integrated GPUs and systems without readable VRAM counters use a conservative balanced profile; GeniOS does not invent dedicated VRAM values.

## Native Linux and Java games
Game processes receive `GENIOS_GPU_MODE`, `GENIOS_GPU_EFFECTIVE_MODE`, `GENIOS_GPU_TEXTURE_QUALITY`, `GENIOS_GPU_RENDER_SCALE`, `GENIOS_GPU_REDUCED_EFFECTS`, `GENIOS_GPU_FPS_LIMIT`, `GENIOS_GPU_STREAMING`, `GENIOS_GPU_PROFILE_JSON` and `GENIOS_GPU_PROFILE_FILE`.

The JSON profile file is refreshed every three seconds while the game process remains alive. Native/JVM engines can watch this file and update texture streaming, LOD, shadows, post-processing, render scale and frame pacing without restarting.

## HTML/CSS/JavaScript games
The GeniOS WebView injects `window.GeniOSPerformance` before the package entry page runs. It exposes:

```js
const profile = window.GeniOSPerformance.getProfile();
const unsubscribe = window.GeniOSPerformance.onChange(profile => {
  // Adapt texture resolution, LOD, effects and render scale in the game engine.
});
// Optional when the game is being shut down:
unsubscribe();
```

It also dispatches the `genios-performance-change` window event with the new profile in `event.detail`. Profiles are refreshed every three seconds from the local GeniOS runtime; no internet connection is required.

## Important compatibility note
The runtime detects hardware and distributes a live profile. Each game engine must consume the profile and map it to its own graphics settings. GeniOS cannot safely rewrite arbitrary engine settings or force a render-scale change in a game that ignores the API.