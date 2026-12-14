"""Regression tests for the ES-style GeniOS file explorer."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / "genios/java/src/genios/desktop/GeniOSDesktop.java").read_text(encoding="utf-8")


def method_body(start_marker: str, end_marker: str) -> str:
    start = SOURCE.index(start_marker)
    end = SOURCE.index(end_marker, start)
    return SOURCE[start:end]


class ExplorerEsStyleTests(unittest.TestCase):
    def test_homepage_has_only_four_media_categories_and_no_android_app_category(self):
        home = method_body("private JPanel buildHomeDashboard()", "private JPanel collapsibleSection")
        for category in ('"Images"', '"Musique"', '"Vidéos"', '"Documents"'):
            self.assertIn(category, home)
        self.assertNotIn('"Applications .MDC"', home)
        self.assertNotIn('"APP"', home)
        self.assertIn("countCategory(label)", home)

    def test_homepage_shows_one_internal_storage_card_and_each_external_volume(self):
        home = method_body("private JPanel buildHomeDashboard()", "private JPanel collapsibleSection")
        self.assertIn('buildStorageCard(HOME,"Stockage interne",true)', home)
        self.assertIn("for(Path volume:mountedExternalRoots())", home)
        self.assertIn("buildStorageCard(volume", home)
        self.assertIn("JProgressBar bar=new JProgressBar", SOURCE)
        self.assertIn("Files.getFileStore(root)", SOURCE)

    def test_tools_and_bookmarks_are_collapsible_and_system_manager_is_absent(self):
        home = method_body("private JPanel buildHomeDashboard()", "private JPanel collapsibleSection")
        self.assertIn('collapsibleSection("Tools"', home)
        self.assertIn('collapsibleSection("Bookmarks"', home)
        self.assertIn("openSendFiles()", home)
        self.assertIn("openTrash()", home)
        self.assertNotIn("System Manager", home)
        self.assertNotIn("System M...", home)

    def test_folder_navigation_has_history_and_clickable_breadcrumbs(self):
        self.assertIn("navigateHistory(false)", SOURCE)
        self.assertIn("navigateHistory(true)", SOURCE)
        self.assertIn("updateBreadcrumbs()", SOURCE)
        self.assertIn("crumb.addActionListener(e->navigate(destination))", SOURCE)

    def test_folder_grid_and_three_display_modes_exist(self):
        self.assertIn('new JComboBox<>(new String[]{"Icônes","Liste","Détails"})', SOURCE)
        self.assertIn("list.setVisibleRowCount(4)", SOURCE)
        self.assertIn("detailsRenderer()", SOURCE)
        self.assertIn("list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION)", SOURCE)

    def test_context_menu_and_file_operations_are_present(self):
        for feature in ("Trier par", "Affichage", "Afficher les fichiers cachés",
                        "Copier vers…", "Déplacer vers…", "Compresser en ZIP",
                        "Extraire ici", "Ajouter aux favoris", "Propriétés"):
            with self.subTest(feature=feature):
                self.assertIn(feature, SOURCE)
        for method in ("chooseDestination(boolean move)", "compressSelected()",
                       "extractSelected()", "openWithSelected()", "addBookmark(Path path)"):
            self.assertIn(method, SOURCE)

    def test_zip_extraction_blocks_path_traversal(self):
        self.assertIn("if(!output.startsWith(destination))", SOURCE)

    def test_system_directories_remain_hidden_even_when_hidden_files_are_enabled(self):
        self.assertIn("!isSystemEntryName(p.getFileName().toString())", SOURCE)
        self.assertIn('"proc","sys","dev","boot","etc","usr","var"', SOURCE)

    def test_home_refresh_and_folder_create_buttons_are_separated(self):
        self.assertIn("homeRefreshButton.setVisible(homePage)", SOURCE)
        self.assertIn("refreshHomeDashboard()", SOURCE)
        self.assertIn("folderActionButtons", SOURCE)


if __name__ == "__main__":
    unittest.main()
