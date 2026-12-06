from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
GAME = ROOT / "games/frontier3d"
MODELS = ("Chase", "Insectoid", "Reptile", "Amphibian", "Floater", "Strider")

class FrontierPackageTests(unittest.TestCase):
    def test_manifest_declares_new_game_version(self):
        text = (GAME / "manifest.txt").read_text(encoding="utf-8")
        self.assertIn("ENTRY=index.html", text)
        self.assertIn("TYPE=GAME", text)
        self.assertIn("VERSION=2.7.0", text)
        self.assertIn("ENGINE=THREEJS_WEBGL1", text)
        self.assertIn("18 ennemis", text)

    def test_all_new_glb_assets_are_valid(self):
        for name in MODELS:
            path = GAME / "assets" / f"{name}.glb"
            if path.exists():
                self.assertTrue(path.read_bytes().startswith(b"glTF"), name)

    def test_new_player_and_enemy_gameplay(self):
        html = (GAME / "index.html").read_text(encoding="utf-8")
        for token in (
            "GLTFLoader", "loadLocalModel", "parseAsync", "function attack()",
            'id="joy"', 'id="attack"', "function useAction()",
            "getContext('webgl'", "playPlayerAnimation", "ANIM_Chase_Attack_0",
            "ENEMY_TYPES", "Insectoid", "Reptile", "Amphibian", "Floater",
            "Strider", "boss", "0 / 18"
        ):
            self.assertIn(token, html)
        for obsolete in ("CesiumMan", "Fox", "buildExosuit", "player.armBones", "foxAsset"):
            self.assertNotIn(obsolete, html)
        self.assertNotIn("https://", html)
        self.assertIn('content="landscape"', html)
        self.assertIn("orientation:portrait", html)
        self.assertIn("screen.orientation?.lock?.('landscape')", html)
        self.assertIn("@media (pointer:coarse){", html)
        self.assertIn("#menu{display:none!important}", html)
        self.assertIn("Téléphone (PAYSAGE)", html)
        self.assertIn("-state.moveX", html)
        self.assertIn("state.velX", html)
        self.assertIn("state.attackAnim", html)
        for token in ("function setupAudio()", "m.emissive.setHex(color)", "m.emissiveIntensity=.22", "m.vertexColors=false", "0x168f9c", "0xe0a477", "0x244d83", "function colorizePlayer(root)", "function spawnExplosion(", "function killEnemy(", "function updateEffects(", "state.attackAnim=0", "previous:mesh.position.clone()", "baseVisualY", "attackPulse", "const moving=active", "e.visual.rotation.x", "e.visual.rotation.z"):
            self.assertIn(token, html)
        self.assertIn("function sound(name)", html)
        self.assertIn("scene.userData.wildlife", html)
        self.assertIn("scene.userData.butterflies", html)
        self.assertIn("sound('crystal')", html)
        self.assertIn("sound('attack')", html)

    def test_asset_fetcher_pins_and_validates_sources(self):
        script = (ROOT / "tools/fetch_frontier3d_assets.py").read_text(encoding="utf-8")
        self.assertIn("git_blob_sha", script)
        self.assertIn("GLTFLoader.js", script)
        self.assertIn("r160", script)
        self.assertIn("chase_-_epic_conquest_2.glb", script)
        self.assertIn("cdn.3dassets.dev/assets/21113/v1/model.glb", script)
        self.assertIn("CC0 1.0 Universal", script)
        self.assertIn("at least 10 clips", script)

    def test_package_script_embeds_every_model(self):
        script = (ROOT / "tools/package_frontier3d.py").read_text(encoding="utf-8")
        self.assertIn('MODELS = ("Chase", "Insectoid", "Reptile", "Amphibian", "Floater", "Strider")', script)
        self.assertIn('f"assets/{name}.glb"', script)
        self.assertIn("vendor/three.module.js", script)
        self.assertIn("models-integrity.json", script)

if __name__ == "__main__":
    unittest.main()
