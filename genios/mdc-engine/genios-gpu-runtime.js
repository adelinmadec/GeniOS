/* GeniOS GPU runtime for HTML/WebGL .MDC games.
 * Games opt in after creating their Three.js renderer:
 * GeniOSPerformance.attachRenderer(renderer, THREE)
 */
(function (global) {
  "use strict";
  if (global.GeniOSPerformance && global.GeniOSPerformance.__gpuRuntime) return;

  var profile = null;
  var renderers = new Set();
  var lastStats = null;
  var textureTypes = new Set(["map", "alphaMap", "aoMap", "bumpMap", "displacementMap",
    "emissiveMap", "envMap", "lightMap", "metalnessMap", "normalMap", "roughnessMap",
    "specularMap", "gradientMap", "matcap", "clearcoatMap", "clearcoatNormalMap",
    "clearcoatRoughnessMap", "transmissionMap", "thicknessMap", "sheenColorMap",
    "sheenRoughnessMap", "iridescenceMap", "iridescenceThicknessMap"]);

  function safeDispose(value, seen) {
    if (!value || (typeof value !== "object" && typeof value !== "function") || seen.has(value)) return;
    seen.add(value);
    if (Array.isArray(value)) {
      value.forEach(function (item) { safeDispose(item, seen); });
      return;
    }
    if (value.isTexture || value.isWebGLRenderTarget || value.isBufferGeometry ||
        value.isMaterial || value.isSkeleton || value.isWebGLCubeRenderTarget) {
      if (value.isMaterial) {
        Object.keys(value).forEach(function (key) {
          var child = value[key];
          if (child && (child.isTexture || Array.isArray(child))) safeDispose(child, seen);
        });
        if (value.uniforms) {
          Object.keys(value.uniforms).forEach(function (key) {
            var uniform = value.uniforms[key];
            if (uniform && uniform.value !== undefined) safeDispose(uniform.value, seen);
          });
        }
      }
      if (value.isWebGLRenderTarget && value.texture) safeDispose(value.texture, seen);
      if (typeof value.dispose === "function") {
        try { value.dispose(); } catch (_) {}
      }
      return;
    }
    if (value.value !== undefined && (value.value && (value.value.isTexture || Array.isArray(value.value)))) {
      safeDispose(value.value, seen);
    }
    if (value.uniforms) safeDispose(value.uniforms, seen);
    if (value.children && Array.isArray(value.children)) value.children.forEach(function (child) { safeDispose(child, seen); });
  }

  function disposeObject3D(object, options) {
    if (!object) return;
    options = options || {};
    var seen = new Set();
    if (object.traverse) {
      object.traverse(function (node) {
        if (node.geometry) safeDispose(node.geometry, seen);
        if (node.material) safeDispose(node.material, seen);
        if (node.skeleton) safeDispose(node.skeleton, seen);
      });
    } else {
      safeDispose(object, seen);
    }
    if (options.remove !== false && object.parent && object.parent.remove) object.parent.remove(object);
  }

  function getCaps() {
    var canvas = document.createElement("canvas");
    var gl = canvas.getContext("webgl2") || canvas.getContext("webgl") || canvas.getContext("experimental-webgl");
    var debug = null, rendererName = "unknown";
    try {
      if (gl) {
        debug = gl.getExtension("WEBGL_debug_renderer_info");
        if (debug) rendererName = gl.getParameter(debug.UNMASKED_RENDERER_WEBGL) || rendererName;
      }
    } catch (_) {}
    var memory = navigator.deviceMemory || null;
    var mobile = /Android|iPhone|iPad|iPod|Mobile/i.test(navigator.userAgent || "");
    return {
      webgl: !!gl, webgl2: !!(canvas.getContext("webgl2")),
      maxTextureSize: gl ? gl.getParameter(gl.MAX_TEXTURE_SIZE) : null,
      maxRenderbufferSize: gl ? gl.getParameter(gl.MAX_RENDERBUFFER_SIZE) : null,
      deviceMemoryGB: memory, mobile: mobile, renderer: rendererName,
      pixelRatio: global.devicePixelRatio || 1
    };
  }

  function effectiveScale() {
    var requested = profile && Number(profile.render_scale);
    if (!Number.isFinite(requested) || requested <= 0) requested = 100;
    var caps = getCaps();
    var ceiling = caps.mobile ? 1.25 : 1.5;
    if (caps.deviceMemoryGB && caps.deviceMemoryGB <= 2) ceiling = Math.min(ceiling, 1);
    if (profile && profile.effective_mode === "performance") ceiling = caps.mobile ? 1.5 : 2;
    if (caps.deviceMemoryGB && caps.deviceMemoryGB <= 2) ceiling = Math.min(ceiling, 1);
    if (profile && profile.effective_mode === "economy") ceiling = 1;
    return Math.min((requested / 100) * caps.pixelRatio, ceiling);
  }

  function attachRenderer(renderer, THREE) {
    if (!renderer || typeof renderer.setPixelRatio !== "function") return false;
    var record = { renderer: renderer, THREE: THREE || global.THREE || null };
    renderers.add(record);
    try {
      renderer.setPixelRatio(effectiveScale());
      if (renderer.info) renderer.info.autoReset = false;
      if (!renderer.__geniosStatsWrapped && typeof renderer.render === "function") {
        var originalRender = renderer.render;
        renderer.render = function () {
          var result = originalRender.apply(this, arguments);
          collectStats(this);
          if (this.info && typeof this.info.reset === "function") this.info.reset();
          return result;
        };
        renderer.__geniosStatsWrapped = true;
      }
    } catch (_) {}
    return true;
  }

  function collectStats(renderer) {
    if (!renderer || !renderer.info) return null;
    var info = renderer.info;
    var stats = {
      calls: info.render ? info.render.calls : null,
      triangles: info.render ? info.render.triangles : null,
      points: info.render ? info.render.points : null,
      lines: info.render ? info.render.lines : null,
      geometries: info.memory ? info.memory.geometries : null,
      textures: info.memory ? info.memory.textures : null,
      programs: info.programs ? info.programs.length : null
    };
    lastStats = stats;
    return stats;
  }

  function applyProfile(next) {
    if (!next || typeof next !== "object") return;
    profile = next;
    if (api) api.profile = next;
    var scale = effectiveScale();
    renderers.forEach(function (record) {
      try {
        record.renderer.setPixelRatio(scale);
        if (record.renderer.domElement && record.renderer.setSize) {
          var canvas = record.renderer.domElement;
          var ratio = renderer.getPixelRatio ? renderer.getPixelRatio() : 1;
          var width = canvas.clientWidth || Math.round(canvas.width / Math.max(ratio, 1));
          var height = canvas.clientHeight || Math.round(canvas.height / Math.max(ratio, 1));
          if (width && height) record.renderer.setSize(width, height, false);
        }
        collectStats(record.renderer);
      } catch (_) {}
    });
  }

  function createKTX2Loader(THREE, renderer, transcoderPath) {
    if (!THREE || typeof THREE.KTX2Loader !== "function") {
      throw new Error("KTX2Loader absent : ajoutez le module Three.js KTX2Loader au jeu.");
    }
    if (!transcoderPath) throw new Error("Chemin du transcoder Basis/KTX2 requis.");
    var loader = new THREE.KTX2Loader();
    loader.setTranscoderPath(transcoderPath);
    if (renderer && loader.detectSupport) loader.detectSupport(renderer);
    return loader;
  }

  function createDracoLoader(THREE, decoderPath, decoderConfig) {
    if (!THREE || typeof THREE.DRACOLoader !== "function") {
      throw new Error("DRACOLoader absent : ajoutez le module Three.js DRACOLoader au jeu.");
    }
    if (!decoderPath) throw new Error("Chemin des décodeurs Draco requis.");
    var loader = new THREE.DRACOLoader();
    loader.setDecoderPath(decoderPath);
    if (decoderConfig && loader.setDecoderConfig) loader.setDecoderConfig(decoderConfig);
    return loader;
  }

  var api = global.GeniOSPerformance || {};
  api.__gpuRuntime = true;
  api.profile = profile;
  api.getProfile = function () { return profile; };
  api.getCapabilities = getCaps;
  api.getStats = function () { return lastStats; };
  api.attachRenderer = attachRenderer;
  api.collectStats = collectStats;
  api.disposeObject3D = disposeObject3D;
  api.disposeResources = function (value) { safeDispose(value, new Set()); };
  api.createKTX2Loader = createKTX2Loader;
  api.createDracoLoader = createDracoLoader;
  api.applyProfile = applyProfile;
  api.onChange = function (fn) {
    if (typeof fn !== "function") return function () {};
    var listener = function (event) { fn(event.detail); };
    global.addEventListener("genios-performance-change", listener);
    if (profile) fn(profile);
    return function () { global.removeEventListener("genios-performance-change", listener); };
  };
  global.GeniOSPerformance = api;
  global.addEventListener("genios-performance-change", function (event) { applyProfile(event.detail); });
  function refreshProfile() {
    if (typeof global.fetch !== "function") return;
    global.fetch("/__genios/performance", { cache: "no-store" }).then(function (response) {
      if (!response.ok) throw new Error("profile unavailable");
      return response.json();
    }).then(function (next) {
      var changed = JSON.stringify(profile) !== JSON.stringify(next);
      if (changed) {
        api.profile = next;
        global.dispatchEvent(new CustomEvent("genios-performance-change", { detail: next }));
      }
    }).catch(function () {});
  }
  refreshProfile();
  global.setInterval(refreshProfile, 3000);
  function hookGlobalThree() {
    var THREE = global.THREE;
    if (!THREE || typeof THREE.WebGLRenderer !== "function" ||
        THREE.WebGLRenderer.__geniosGpuWrapped) return false;
    try {
      var OriginalRenderer = THREE.WebGLRenderer;
      var WrappedRenderer = new Proxy(OriginalRenderer, {
        construct: function (target, args, newTarget) {
          var renderer = Reflect.construct(target, args, newTarget);
          attachRenderer(renderer, THREE);
          return renderer;
        }
      });
      Object.defineProperty(WrappedRenderer, "__geniosGpuWrapped", { value: true });
      THREE.WebGLRenderer = WrappedRenderer;
      return true;
    } catch (_) {
      return false;
    }
  }
  if (!hookGlobalThree()) {
    var hookAttempts = 0;
    var hookTimer = global.setInterval(function () {
      hookAttempts += 1;
      if (hookGlobalThree() || hookAttempts >= 120) global.clearInterval(hookTimer);
    }, 250);
  }
})(window);
