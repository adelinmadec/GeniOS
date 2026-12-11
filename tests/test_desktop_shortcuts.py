"""Regression checks for GeniOS Nebula desktop shortcuts and context menus."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / "genios/java/src/genios/desktop/GeniOSDesktop.java").read_text(encoding="utf-8")


class DesktopShortcutTests(unittest.TestCase):
    def test_global_windows_key_and_system_shortcuts_are_registered(self):
        expected = (
            '"meta E"', '"meta D"', '"meta I"', '"meta R"',
            '"ctrl alt T"', '"ctrl shift ESCAPE"', '"alt TAB"',
            '"meta TAB"', '"meta SPACE"', '"F1"',
            '"meta LEFT"', '"meta RIGHT"', '"meta UP"', '"meta DOWN"',
            '"meta M"', '"ctrl F4"',
        )
        for shortcut in expected:
            with self.subTest(shortcut=shortcut):
                self.assertIn(shortcut, SOURCE)

    def test_explorer_shortcuts_are_registered(self):
        expected = (
            'bindListShortcut("ctrl N","new-window"',
            'bindListShortcut("ctrl shift N","new-folder"' ,
            'bindListShortcut("ctrl alt N","new-file"',
            'bindListShortcut("ctrl A","select-all"',
            'bindListShortcut("ctrl C","copy-files"' ,
            'bindListShortcut("ctrl X","cut-files"' ,
            'bindListShortcut("ctrl V","paste-files"' ,
            'bindListShortcut("F2","rename"',
            'bindListShortcut("DELETE","delete"',
            'bindListShortcut("shift DELETE","permanent-delete"',
            'bindListShortcut("F5","refresh"',
            'bindListShortcut("ctrl F","find"',
            'bindListShortcut("ctrl L","location"',
            'bindListShortcut("ENTER","open"',
        )
        for shortcut in expected:
            with self.subTest(shortcut=shortcut):
                self.assertIn(shortcut, SOURCE)
        self.assertNotIn('getKeyStroke("ctrl N"),"new-file"', SOURCE)
        self.assertIn("WHEN_ANCESTOR_OF_FOCUSED_COMPONENT", SOURCE)

    def test_desktop_context_menu_exposes_about_and_keyboard_help(self):
        self.assertIn('new JMenuItem("À propos de GeniOS")', SOURCE)
        self.assertIn('new JMenuItem("Raccourcis clavier")', SOURCE)
        self.assertIn('"F1", "genios-keyboard-help"', SOURCE)

    def test_trash_supports_restore_and_permanent_delete(self):
        self.assertIn('private Path trashFilesDir()', SOURCE)
        self.assertIn('[Trash Info]', SOURCE)
        self.assertIn('private void restoreFromTrash(Path trashed)', SOURCE)
        self.assertIn('private void emptyTrash()', SOURCE)
        self.assertIn('private void deletePermanentlySelected()', SOURCE)
        self.assertIn('Files.isSymbolicLink(source)', SOURCE)
        self.assertIn('StandardCopyOption.REPLACE_EXISTING,LinkOption.NOFOLLOW_LINKS', SOURCE)


if __name__ == "__main__":
    unittest.main()
