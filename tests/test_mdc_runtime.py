import importlib.util
import os
import pathlib
import tempfile
import unittest
import zipfile

TEST_ROOT = tempfile.mkdtemp(prefix="genios-test-")
os.environ["GENIOS_ROOT"] = os.path.join(TEST_ROOT, "system")

SPEC = importlib.util.spec_from_file_location(
    "genios_mdc", pathlib.Path(__file__).parents[1] / "genios" / "mdc-engine" / "genios_mdc.py"
)
MDC = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MDC)


class MdcRuntimeTests(unittest.TestCase):
    def setUp(self):
        MDC.ensure_dirs()
        self.temp = tempfile.TemporaryDirectory(prefix="mdc-case-")
        self.source = os.path.join(self.temp.name, "Hello.MDC")

    def tearDown(self):
        self.temp.cleanup()

    def make_archive(self, path, files):
        with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for name, data in files.items():
                archive.writestr(name, data)

    def test_manifest_txt_is_preferred_and_original_is_preserved(self):
        self.make_archive(self.source, {
            "manifest.txt": "NAME=Hello\nVERSION=1.0\nTYPE=APP\nENTRY=web/index.html\n",
            "manifest.json": '{"name":"Old","entrypoint":"wrong.html"}',
            "web/index.html": "<h1>Hello</h1>",
        })
        with zipfile.ZipFile(self.source, "r") as archive:
            manifest = MDC.read_archive_manifest(archive)
        self.assertEqual(MDC.manifest_entrypoint(manifest), "web/index.html")
        self.assertTrue(MDC.install_mdc(self.source))
        self.assertTrue(os.path.isfile(os.path.join(MDC.APPS_DIR, "Hello.MDC")))

    def test_manifest_txt_rejects_duplicate_keys(self):
        with self.assertRaises(ValueError):
            MDC.parse_manifest_txt("NAME=One\nNAME=Two\n")

    def test_manifest_json_remains_supported(self):
        self.make_archive(self.source, {
            "manifest.json": '{"name":"Hello","entrypoint":"run.sh"}',
            "run.sh": "#!/bin/sh\necho hello\n",
        })
        with zipfile.ZipFile(self.source, "r") as archive:
            manifest = MDC.read_archive_manifest(archive)
        self.assertEqual(MDC.manifest_entrypoint(manifest), "run.sh")

    def test_install_keeps_original_and_copies_package(self):
        self.make_archive(self.source, {
            "manifest.json": '{"name":"Hello","version":"1.0","entrypoint":"run.sh"}',
            "run.sh": "#!/bin/sh\necho hello\n",
        })
        original = pathlib.Path(self.source).read_bytes()
        self.assertTrue(MDC.install_mdc(self.source))
        installed = os.path.join(MDC.APPS_DIR, "Hello.MDC")
        self.assertTrue(os.path.isfile(installed))
        self.assertEqual(pathlib.Path(self.source).read_bytes(), original)
        self.assertEqual(pathlib.Path(installed).read_bytes(), original)

    def test_rejects_zip_slip_archive(self):
        self.make_archive(self.source, {"../escape.txt": "not allowed"})
        self.assertFalse(MDC.install_mdc(self.source))
        self.assertFalse(os.path.exists(os.path.join(TEST_ROOT, "escape.txt")))

    def test_startup_setting_is_removed_on_uninstall(self):
        self.make_archive(self.source, {"run.sh": "echo hello"})
        self.assertTrue(MDC.install_mdc(self.source))
        self.assertTrue(MDC.set_startup_app("Hello.MDC"))
        self.assertEqual(MDC.get_startup_app(), "Hello.MDC")
        self.assertTrue(MDC.uninstall_mdc("Hello"))
        self.assertIsNone(MDC.get_startup_app())

    def test_runs_a_shell_entrypoint(self):
        self.make_archive(self.source, {"run.sh": "#!/bin/sh\nexit 0\n"})
        self.assertTrue(MDC.install_mdc(self.source))
        self.assertEqual(MDC.run_mdc("Hello"), 0)

    def test_java_mdc_uses_native_java_runtime(self):
        from unittest.mock import patch
        self.make_archive(self.source, {
            "manifest.txt": "NAME=Hello Java\nTYPE=JAVA\nENTRY=app.jar\n",
            "app.jar": "test jar payload",
        })
        self.assertTrue(MDC.install_mdc(self.source))
        # The CI host is not required to have Java installed.
        java_stub = pathlib.Path(self.temp.name) / "java"
        java_stub.write_text("#!/bin/sh\nexit 0\n", encoding="utf-8")
        java_stub.chmod(0o755)
        # Isolate GPU profile discovery: this test verifies Java dispatch only.
        gpu_profile = os.path.join(self.temp.name, "gpu-profile.json")
        with patch.object(MDC, "gpu_launch_environment",
                          return_value=(os.environ.copy(), gpu_profile)), \
             patch.object(MDC.shutil, "which", return_value=str(java_stub)), \
             patch.object(MDC.subprocess, "Popen") as spawn:
            self.assertEqual(MDC.run_mdc("Hello"), 0)
        command = spawn.call_args_list[0].args[0]
        self.assertEqual(command[-2:], ["-jar", os.path.join(MDC.CACHE_DIR, "Hello", "app.jar")])

    def test_autoboot_spawns_the_configured_application(self):
        from unittest.mock import patch
        self.make_archive(self.source, {"run.sh": "#!/bin/sh\necho startup\n"})
        self.assertTrue(MDC.install_mdc(self.source))
        self.assertTrue(MDC.set_startup_app("Hello.MDC"))
        with patch.object(MDC.os.path, "isfile", return_value=True), patch.object(MDC.subprocess, "Popen") as spawn:
            spawn.return_value.pid = 4242
            self.assertEqual(MDC.autoboot(), 4242)
        command = spawn.call_args.args[0]
        self.assertEqual(command, [MDC.sys.executable, MDC.__file__, "run", "Hello.MDC"])

    def test_rejects_invalid_application_names(self):
        for name in ("../system", "/tmp/evil", "", ".."):
            with self.assertRaises(ValueError):
                MDC.clean_app_name(name)


if __name__ == "__main__":
    unittest.main()
