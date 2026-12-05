from pathlib import Path
import unittest
ROOT=Path(__file__).resolve().parents[1];GAME=ROOT/"games/frontier3d"
class FrontierPackageTests(unittest.TestCase):
 def test_manifest_declares_threejs_game(self):
  t=(GAME/"manifest.txt").read_text(encoding="utf-8")
  self.assertIn("ENTRY=index.html",t);self.assertIn("TYPE=GAME",t);self.assertIn("VERSION=2.2.0",t)
  self.assertIn("ENGINE=THREEJS_WEBGL1",t)
 def test_real_models_are_embedded_glb(self):
  for n in ("CesiumMan.glb","Fox.glb"):
   p=GAME/"assets"/n
   if p.exists():self.assertTrue(p.read_bytes().startswith(b"glTF"))
 def test_combat_mobile_and_local_models(self):
  h=(GAME/"index.html").read_text(encoding="utf-8")
  for token in ("GLTFLoader","assets/CesiumMan.glb","assets/Fox.glb","function attack()",'id="joy"','id="attack"',"function useAction()","getContext('webgl'"):
   self.assertIn(token,h)
  self.assertNotIn("https://",h)
 def test_asset_fetcher_pins_sources(self):
  s=(ROOT/"tools/fetch_frontier3d_assets.py").read_text(encoding="utf-8")
  self.assertIn("git_blob_sha",s);self.assertIn("GLTFLoader.js",s);self.assertIn("r160",s)
 def test_package_script_contains_models_and_engine(self):
  s=(ROOT/"tools/package_frontier3d.py").read_text(encoding="utf-8")
  self.assertIn("assets/CesiumMan.glb",s);self.assertIn("vendor/three.module.js",s)
 def test_modern_combat_hud_and_restart_regressions(self):
  h=(GAME/"index.html").read_text(encoding="utf-8")
  self.assertIn("#toast{position:absolute;top:255px;left:12px;",h)
  self.assertIn("if(!target)return;",h)
  self.assertIn("if(!started||mobile)return;",h)
  self.assertIn("function animatePlayer(",h)
  self.assertIn("function resetGame()",h)
  self.assertNotIn("Aucune créature dans ta portée",h)

 def test_models_load_without_web_fetch_in_mdc_webview(self):
  h=(GAME/"index.html").read_text(encoding="utf-8")
  p=(ROOT/"tools/package_frontier3d.py").read_text(encoding="utf-8")
  self.assertIn("parseEmbedded",h)
  self.assertIn("window.__FRONTIER_MODELS__",h)
  self.assertNotIn("loader.loadAsync(",h)
  self.assertIn("b64encode(hero)",p)
  self.assertIn("b64encode(enemy)",p)

 def test_selectable_heroes_and_startup_safety(self):
  h=(GAME/"index.html").read_text(encoding="utf-8")
  for token in ('data-hero="aurion"','data-hero="nyx"','data-hero="kael"',"function equipHero(","player.sword"):
   self.assertIn(token,h)
  self.assertIn("document.getElementById('start').disabled=false",h)
  self.assertIn("a.mixer.stopAllAction()",h)
