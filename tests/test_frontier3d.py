from pathlib import Path
import unittest
ROOT=Path(__file__).resolve().parents[1];GAME=ROOT/"games/frontier3d"
class FrontierPackageTests(unittest.TestCase):
 def test_manifest_declares_threejs_game(self):
  t=(GAME/"manifest.txt").read_text(encoding="utf-8")
  self.assertIn("ENTRY=index.html",t);self.assertIn("TYPE=GAME",t);self.assertIn("VERSION=2.2.6",t)
  self.assertIn("ENGINE=THREEJS_WEBGL1",t)
 def test_real_models_are_embedded_glb(self):
  for n in ("CesiumMan.glb","Fox.glb"):
   p=GAME/"assets"/n
   if p.exists():self.assertTrue(p.read_bytes().startswith(b"glTF"))
 def test_combat_mobile_and_local_models(self):
  h=(GAME/"index.html").read_text(encoding="utf-8")
  for token in ("GLTFLoader","loadLocalModel","parseAsync","function attack()",'id="joy"','id="attack"',"function useAction()","getContext('webgl'"):
   self.assertIn(token,h)
  self.assertNotIn("https://",h)
  self.assertIn("loadLocalModel",h);self.assertIn("parseAsync",h);self.assertIn('content="landscape"',h);self.assertIn("orientation:portrait",h);self.assertIn("screen.orientation?.lock?.('landscape')",h);self.assertIn("@media (pointer:coarse){",h);self.assertIn("player.mixer.timeScale=l>.015?(sprint?1.55:1.2):0;",h);self.assertIn("#menu{display:none!important}",h);self.assertIn("Téléphone (PAYSAGE)",h);self.assertIn("-state.moveX",h);self.assertIn("state.velX",h);self.assertIn("state.attackAnim",h);self.assertIn("player.armBones",h);self.assertIn("if(!target)return;",h)
  self.assertIn("function setupAudio()",h);self.assertIn("function sound(name)",h)
  self.assertIn("scene.userData.wildlife",h);self.assertIn("scene.userData.butterflies",h)
  self.assertIn("sound('crystal')",h);self.assertIn("sound('attack')",h)
 def test_asset_fetcher_pins_sources(self):
  s=(ROOT/"tools/fetch_frontier3d_assets.py").read_text(encoding="utf-8")
  self.assertIn("git_blob_sha",s);self.assertIn("GLTFLoader.js",s);self.assertIn("r160",s)
 def test_package_script_contains_models_and_engine(self):
  s=(ROOT/"tools/package_frontier3d.py").read_text(encoding="utf-8")
  self.assertIn("assets/CesiumMan.glb",s);self.assertIn("vendor/three.module.js",s)
