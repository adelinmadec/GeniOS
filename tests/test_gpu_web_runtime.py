import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / "genios" / "mdc-engine" / "genios-gpu-runtime.js"


class GpuWebRuntimeTests(unittest.TestCase):
    def test_runtime_exposes_threejs_optimization_helpers(self):
        source = RUNTIME.read_text(encoding="utf-8")
        for symbol in (
            "attachRenderer", "collectStats", "disposeObject3D",
            "disposeResources", "createKTX2Loader", "createDracoLoader",
            "getCapabilities", "applyProfile", "hookGlobalThree", "new Proxy",
        ):
            with self.subTest(symbol=symbol):
                self.assertIn(symbol, source)

    def test_runtime_uses_conservative_mobile_pixel_ratio_caps(self):
        source = RUNTIME.read_text(encoding="utf-8")
        self.assertIn("caps.mobile ? 1.25 : 1.5", source)
        self.assertIn("caps.deviceMemoryGB <= 2", source)

    def test_runtime_does_not_claim_exact_webgl_vram_usage(self):
        docs = (ROOT / "genios" / "mdc-engine" / "GPU_WEB3D_RUNTIME.md").read_text(encoding="utf-8")
        self.assertIn("does not expose a portable exact VRAM-used counter", docs)


if __name__ == "__main__":
    unittest.main()
