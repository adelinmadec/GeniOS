import importlib.util
import os
import pathlib
import tempfile
import unittest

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


if __name__ == "__main__":
    unittest.main()
