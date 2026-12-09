import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import sys
sys.path.insert(0, str(Path(__file__).parents[1] / "genios" / "mdc-engine"))
import genios_gpu


class AdaptiveGpuProfileTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="genios-gpu-")
        self.config = Path(self.temp.name) / "gpu.properties"
        self.state = Path(self.temp.name) / "state.json"
        self.config.write_text("mode=auto\nenabled=true\n", encoding="utf-8")
        self.state_patch = patch.object(genios_gpu, "STATE", self.state)
        self.state_patch.start()

    def tearDown(self):
        self.state_patch.stop()
        self.temp.cleanup()

    def test_auto_selects_economy_when_vram_pressure_is_critical(self):
        gpu = {"name": "Test GPU", "vendor": "nvidia", "used_mb": 920, "total_mb": 1000, "utilization": 75}
        with patch.object(genios_gpu, "detect_gpu", return_value=gpu):
            profile = genios_gpu.get_profile(self.config)
        self.assertEqual(profile["effective_mode"], "economy")
        self.assertEqual(profile["render_scale"], 70)
        self.assertTrue(profile["reduced_effects"])

    def test_auto_selects_performance_when_vram_is_available(self):
        gpu = {"name": "Test GPU", "vendor": "nvidia", "used_mb": 300, "total_mb": 1000, "utilization": 25}
        with patch.object(genios_gpu, "detect_gpu", return_value=gpu):
            profile = genios_gpu.get_profile(self.config)
        self.assertEqual(profile["effective_mode"], "performance")
        self.assertEqual(profile["render_scale"], 100)

    def test_manual_mode_overrides_automatic_detection(self):
        self.config.write_text("mode=balanced\nenabled=true\n", encoding="utf-8")
        gpu = {"name": "Test GPU", "vendor": "nvidia", "used_mb": 950, "total_mb": 1000, "utilization": 99}
        with patch.object(genios_gpu, "detect_gpu", return_value=gpu):
            profile = genios_gpu.get_profile(self.config)
        self.assertEqual(profile["effective_mode"], "balanced")

    def test_profile_file_is_atomic_json(self):
        destination = Path(self.temp.name) / "profile.json"
        with patch.object(genios_gpu, "detect_gpu", return_value={
            "name": "Test GPU", "vendor": "intel", "used_mb": None, "total_mb": None, "utilization": None
        }):
            profile = genios_gpu.write_profile(destination)
        self.assertEqual(json.loads(destination.read_text(encoding="utf-8"))["effective_mode"], profile["effective_mode"])


if __name__ == "__main__":
    unittest.main()
