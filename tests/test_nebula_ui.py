"""Regression checks for the Nebula desktop UX corrections."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = (ROOT / "genios/java/src/genios/desktop/GeniOSDesktop.java").read_text(encoding="utf-8")
QUICK = (ROOT / "genios/java/src/genios/desktop/QuickSettingsPanel.java").read_text(encoding="utf-8")


class NebulaUiTests(unittest.TestCase):
    def test_native_desktop_remains_primary_and_fullscreen(self):
        self.assertIn("frame.setUndecorated(true)", JAVA)
        self.assertIn("frame.setExtendedState(JFrame.MAXIMIZED_BOTH)", JAVA)
        self.assertIn("new WallpaperDesktop()", JAVA)
        self.assertNotIn("new JEditorPane", JAVA)

    def test_dock_supports_horizontal_navigation_without_truncating_identity(self):
        self.assertIn("HORIZONTAL_SCROLLBAR_AS_NEEDED", JAVA)
        self.assertIn("dock-right", JAVA)
        self.assertIn("dock-left", JAVA)
        self.assertIn("setToolTipText(tooltip)", JAVA)

    def test_desktop_context_menu_has_view_sort_refresh_and_new_actions(self):
        for label in ("Affichage", "Trier par", "Actualiser", "Nouveau",
                      "Petites icônes", "Icônes moyennes", "Grandes icônes",
                      "Ouvrir dans le Terminal", "Paramètres d’affichage"):
            with self.subTest(label=label):
                self.assertIn(label, JAVA)
        self.assertIn("refreshDesktopIcons(String sortKey)", JAVA)
        self.assertIn("styleContextMenu(context)", JAVA)
        self.assertIn("menuForeground=new Color(8,18,32)", JAVA)
        self.assertIn('"size"', JAVA)
        self.assertIn('"type"', JAVA)
        self.assertIn('"date"', JAVA)

    def test_notifications_are_right_aligned_and_rise_from_bottom(self):
        self.assertIn('root.resolve("notification.png")', QUICK)
        self.assertIn("launcher.setBounds(Math.max(8,screenW-size-margin)", QUICK)
        self.assertIn("int targetX=Math.max(8,desktop.getWidth()-width-8)", QUICK)
        self.assertIn("final int hiddenY=Math.max(targetY,desktop.getHeight())", QUICK)
        self.assertIn("panel.setBounds(targetX,y,width,h)", QUICK)

    def test_interface_sounds_are_subtle_throttled_and_configurable(self):
        self.assertIn("loadUiSoundSetting()", JAVA)
        self.assertIn("setUiSoundsEnabled(boolean enabled)", JAVA)
        self.assertIn("ui-sounds.txt", JAVA)
        self.assertIn("lastScrollSoundNanos", JAVA)
        self.assertIn("playUiInteractionSound", QUICK)
        self.assertIn("component instanceof AbstractButton", JAVA)

    def test_quick_settings_expose_system_controls_and_status(self):
        for label in ("Wi-Fi", "Bluetooth", "Mode avion", "Luminosité",
                      "Volume", "Ne pas déranger", "Batterie"):
            with self.subTest(label=label):
                self.assertIn(label, QUICK)
        self.assertIn("readBatteryStatus()", QUICK)
        self.assertIn("toggleDoNotDisturb()", QUICK)
        self.assertIn("currentPanelH", QUICK)
        self.assertIn("VERTICAL_SCROLLBAR_AS_NEEDED", QUICK)

    def test_file_associations_dispatch_local_media(self):
        self.assertIn("if(isMediaFile(p,name)) { openMedia(p); return; }", JAVA)
        self.assertIn("private void openMedia(Path file)", JAVA)
        self.assertIn("MPV", JAVA)
        self.assertIn("VLC", JAVA)


if __name__ == "__main__":
    unittest.main()
