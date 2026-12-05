import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]


class GraphicalSessionTests(unittest.TestCase):
    def test_startup_mdc_runs_after_java_desktop_is_started(self):
        script = (ROOT / "genios" / "desktop" / "genios-graphical-session.sh").read_text(encoding="utf-8")
        java_start = script.index("GeniOSDesktop' >>")
        mdc_start = script.index("genios_mdc.py autoboot")
        wait_desktop = script.index("wait \"$JAVA_PID\"")
        self.assertLess(java_start, mdc_start)
        self.assertLess(mdc_start, wait_desktop)
        self.assertIn("kill -0 \"$JAVA_PID\"", script)
        self.assertIn("genios-desktop.ready", script)
        self.assertIn("genios-desktop.ready", (ROOT / "genios" / "java" / "src" / "genios" / "desktop" / "GeniOSDesktop.java").read_text(encoding="utf-8"))

    def test_session_cleanup_tracks_java_desktop_process(self):
        script = (ROOT / "genios" / "desktop" / "genios-graphical-session.sh").read_text(encoding="utf-8")
        self.assertIn('JAVA_PID=""', script)
        self.assertIn('kill "$JAVA_PID"', script)
        self.assertIn('wait "$JAVA_PID"', script)


if __name__ == "__main__":
    unittest.main()
