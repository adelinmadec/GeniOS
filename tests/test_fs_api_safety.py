import importlib.util
import json
import os
import pathlib
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
import urllib.parse
from http.server import ThreadingHTTPServer

TEST_ROOT = tempfile.mkdtemp(prefix="genios-fs-test-")
os.environ["GENIOS_ROOT"] = os.path.join(TEST_ROOT, "system")
SPEC = importlib.util.spec_from_file_location(
    "genios_fs_api", pathlib.Path(__file__).parents[1] / "genios" / "mdc-engine" / "genios_fs_api.py"
)
API = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(API)


class FilesystemApiSafetyTests(unittest.TestCase):
    def setUp(self):
        os.makedirs(API.GENIOS_ROOT, exist_ok=True)
        os.makedirs(os.path.join(API.GENIOS_ROOT, "Users"), exist_ok=True)
        self.outside = os.path.join(TEST_ROOT, "outside")
        os.makedirs(self.outside, exist_ok=True)

    def test_rejects_paths_outside_allowed_roots(self):
        self.assertIsNone(API.safe_resolve(self.outside))

    def test_rejects_symlink_escape(self):
        link = os.path.join(API.GENIOS_ROOT, "Users", "escape")
        try:
            os.symlink(self.outside, link)
        except FileExistsError:
            pass
        self.assertIsNone(API.safe_resolve(link))

    def test_only_user_storage_is_writable(self):
        user_file = os.path.join(API.GENIOS_ROOT, "Users", "notes.txt")
        system_file = os.path.join(API.GENIOS_ROOT, "System", "boot.cfg")
        self.assertTrue(API.is_writable_path(user_file))
        self.assertFalse(API.is_writable_path(system_file))


    def test_transfer_does_not_follow_nested_symlinks(self):
        source = os.path.join(API.GENIOS_ROOT, "Users", "source")
        destination = os.path.join(API.GENIOS_ROOT, "Users", "destination")
        os.makedirs(source, exist_ok=True)
        os.makedirs(destination, exist_ok=True)
        outside_file = os.path.join(self.outside, "secret.txt")
        with open(outside_file, "w", encoding="utf-8") as handle:
            handle.write("outside")
        link = os.path.join(source, "outside-link")
        try:
            os.symlink(outside_file, link)
        except FileExistsError:
            pass

        server = ThreadingHTTPServer(("127.0.0.1", 0), API.GeniFSHandler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            payload = json.dumps({"paths": [source], "destDir": destination, "move": False}).encode("utf-8")
            request = urllib.request.Request(
                "http://127.0.0.1:%d/api/transfer" % server.server_port,
                data=payload,
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            with urllib.request.urlopen(request, timeout=3) as response:
                self.assertEqual(response.status, 200)
            copied_link = os.path.join(destination, "source", "outside-link")
            self.assertTrue(os.path.islink(copied_link))
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=2)

    def test_native_reader_streams_text_from_user_storage(self):
        path = os.path.join(API.GENIOS_ROOT, "Users", "reader-test.txt")
        with open(path, "w", encoding="utf-8") as handle:
            handle.write("GeniOS reader OK")
        server = ThreadingHTTPServer(("127.0.0.1", 0), API.GeniFSHandler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            url = "http://127.0.0.1:%d/api/file?path=%s" % (
                server.server_address[1], urllib.parse.quote(path)
            )
            with urllib.request.urlopen(url, timeout=3) as response:
                self.assertEqual(response.status, 200)
                self.assertEqual(response.headers.get_content_type(), "text/plain")
                self.assertEqual(response.read(), b"GeniOS reader OK")
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=2)

    def test_native_reader_supports_video_byte_ranges(self):
        path = os.path.join(API.GENIOS_ROOT, "Users", "clip.mp4")
        with open(path, "wb") as handle:
            handle.write(b"0123456789")
        server = ThreadingHTTPServer(("127.0.0.1", 0), API.GeniFSHandler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            url = "http://127.0.0.1:%d/api/file?path=%s" % (
                server.server_address[1], urllib.parse.quote(path)
            )
            request = urllib.request.Request(url, headers={"Range": "bytes=2-5"})
            with urllib.request.urlopen(request, timeout=3) as response:
                self.assertEqual(response.status, 206)
                self.assertEqual(response.headers.get("Content-Range"), "bytes 2-5/10")
                self.assertEqual(response.read(), b"2345")
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=2)

    def test_native_reader_rejects_unsupported_extensions(self):
        path = os.path.join(API.GENIOS_ROOT, "Users", "run.sh")
        with open(path, "w", encoding="utf-8") as handle:
            handle.write("echo unsafe")
        server = ThreadingHTTPServer(("127.0.0.1", 0), API.GeniFSHandler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            url = "http://127.0.0.1:%d/api/file?path=%s" % (
                server.server_address[1], urllib.parse.quote(path)
            )
            with self.assertRaises(urllib.error.HTTPError) as caught:
                urllib.request.urlopen(url, timeout=3)
            self.assertEqual(caught.exception.code, 415)
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=2)



if __name__ == "__main__":
    unittest.main()
