import importlib
import sys
import tempfile
import threading
import unittest
import zipfile
from unittest.mock import patch
from http.server import ThreadingHTTPServer
from pathlib import Path
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "genios" / "mdc-engine"))
webview = importlib.import_module("genios_mdc_webview")


class MDCWebViewTests(unittest.TestCase):
    def test_manifest_txt_selects_html_entrypoint(self):
        with tempfile.TemporaryDirectory() as temp:
            archive_path = Path(temp) / "sample.MDC"
            with zipfile.ZipFile(archive_path, "w", zipfile.ZIP_DEFLATED) as archive:
                archive.writestr("manifest.txt", "NAME=Sample\nENTRY=web/home.html\n")
                archive.writestr("manifest.json", '{"entrypoint":"wrong.html"}')
                archive.writestr("web/home.html", "<h1>TXT manifest</h1>")
            with zipfile.ZipFile(archive_path, "r") as archive:
                self.assertEqual(webview.get_entrypoint(archive), "web/home.html")

    def test_manifest_txt_rejects_invalid_entrypoint(self):
        with tempfile.TemporaryDirectory() as temp:
            archive_path = Path(temp) / "sample.MDC"
            with zipfile.ZipFile(archive_path, "w") as archive:
                archive.writestr("manifest.txt", "ENTRY=../outside.html\n")
                archive.writestr("index.html", "fallback must not hide invalid manifest")
            with zipfile.ZipFile(archive_path, "r") as archive:
                with self.assertRaises(ValueError):
                    webview.get_entrypoint(archive)

    def test_html_entrypoint_and_resources_are_served_from_archive(self):
        with tempfile.TemporaryDirectory() as temp:
            archive_path = Path(temp) / "sample.MDC"
            with zipfile.ZipFile(archive_path, "w", zipfile.ZIP_DEFLATED) as archive:
                archive.writestr("manifest.json", '{"name":"Sample","entrypoint":"web/index.html"}')
                archive.writestr("web/index.html", "<h1>GeniOS MDC</h1>")
                archive.writestr("web/app.js", "window.ready = true;")

            runtime_path = Path(temp) / "genios-gpu-runtime.js"
            runtime_path.write_text("window.__gpuRuntimeLoaded = true;", encoding="utf-8")
            with zipfile.ZipFile(archive_path, "r") as archive:
                entry = webview.get_entrypoint(archive)
                self.assertEqual(entry, "web/index.html")
                server = ThreadingHTTPServer(
                    ("127.0.0.1", 0), webview.make_handler(archive, entry)
                )
                thread = threading.Thread(target=server.serve_forever, daemon=True)
                thread.start()
                try:
                    base = "http://127.0.0.1:%d/" % server.server_port
                    with patch.object(webview, "GPU_RUNTIME_PATH", str(runtime_path)):
                        with urlopen(base + "web/index.html", timeout=2) as response:
                            html = response.read()
                            self.assertIn(b"GeniOS MDC", html)
                            self.assertIn(b"/__genios/gpu-runtime.js", html)
                            self.assertEqual(response.headers.get("Content-Type"), "text/html")
                        with urlopen(base + "__genios/gpu-runtime.js", timeout=2) as response:
                            self.assertIn(b"__gpuRuntimeLoaded", response.read())
                            self.assertIn("javascript", response.headers.get("Content-Type"))
                    with urlopen(base + "web/app.js", timeout=2) as response:
                        self.assertIn(b"window.ready", response.read())
                finally:
                    server.shutdown()
                    server.server_close()
                    thread.join(timeout=2)

            # The only sidecar is the test runtime itself; application resources
            # must remain inside the original .MDC archive (no extracted app tree).
            self.assertEqual(
                sorted(p.name for p in Path(temp).iterdir()),
                ["genios-gpu-runtime.js", "sample.MDC"],
            )

    def test_rejects_traversal_resource_path(self):
        with tempfile.TemporaryDirectory() as temp:
            archive_path = Path(temp) / "sample.MDC"
            with zipfile.ZipFile(archive_path, "w") as archive:
                archive.writestr("index.html", "ok")
            with zipfile.ZipFile(archive_path, "r") as archive:
                server = ThreadingHTTPServer(("127.0.0.1", 0), webview.make_handler(archive, "index.html"))
                thread = threading.Thread(target=server.serve_forever, daemon=True)
                thread.start()
                try:
                    with self.assertRaises(Exception):
                        urlopen("http://127.0.0.1:%d/%%2e%%2e/secret" % server.server_port, timeout=2)
                finally:
                    server.shutdown()
                    server.server_close()
                    thread.join(timeout=2)


if __name__ == "__main__":
    unittest.main()
