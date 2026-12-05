from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[1]
class FrontierPackageTests(unittest.TestCase):
    def test_manifest_declares_html_entrypoint(self):
        text = (ROOT / "games/frontier3d/manifest.txt").read_text()
        self.assertIn("ENTRY=index.html", text)
        self.assertIn("TYPE=GAME", text)
    def test_game_has_local_webgl_runtime_and_controls(self):
        html = (ROOT / "games/frontier3d/index.html").read_text()
        for token in ("getContext('webgl'", "requestAnimationFrame", "crystalObjects", "terrainHeight", "function interact()"):
            self.assertIn(token, html)
        self.assertNotIn("https://", html)
