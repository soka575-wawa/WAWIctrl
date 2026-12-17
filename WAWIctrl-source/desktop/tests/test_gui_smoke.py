import os
import unittest
from unittest.mock import patch

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

from PySide6.QtWidgets import QApplication, QMessageBox

from wawictrl_desktop.settings import PALETTES, defaults
from wawictrl_desktop import window as window_module


class _MemorySettingsStore:
    def __init__(self):
        self.data = defaults()
        self.data["autostart"] = False

    def save(self):
        pass

    def reset(self):
        self.data = defaults()
        self.data["autostart"] = False
        return self.data

    def save_profile(self, slot):
        if slot not in (1, 2, 3):
            raise ValueError(slot)

    def load_profile(self, slot):
        return False


class GuiSmokeTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app = QApplication.instance() or QApplication([])

    def test_window_builds_and_switches_between_languages(self):
        with patch.object(window_module, "SettingsStore", _MemorySettingsStore):
            view = window_module.MainWindow()
            try:
                self.assertEqual(view.pages.count(), 5)
                self.assertEqual(view.nav_buttons[0].text(), "Conexión")
                self.assertIsNotNone(view.reset_button)
                self.assertIsNotNone(view.github_button)
                self.assertIsNotNone(view.instagram_button)
                self.assertGreaterEqual(view.mapping_table.cellWidget(0, 1).minimumHeight(), 36)
                self.assertEqual(view.interface_combo.count() >= 1, True)
                self.assertNotIn("background: #", view.styleSheet().split("QWidget {", 1)[1].split("}", 1)[0])

                view.language_combo.setCurrentIndex(1)
                self.assertEqual(view.nav_buttons[0].text(), "Connection")
                self.assertEqual(view.language_form_label.text(), "Language")
                self.assertEqual(view.theme_form_label.text(), "Color palette")

                view.language_combo.setCurrentIndex(0)
                self.assertEqual(view.nav_buttons[0].text(), "Conexión")
                self.assertEqual(view.theme_form_label.text(), "Paleta de colores")
                self.assertGreaterEqual(view.mapping_table.cellWidget(0, 1).minimumHeight(), 36)

                view.theme_combo.setCurrentIndex(1)
                self.assertIn(PALETTES["Azul"]["background"], view.styleSheet())
                with patch.object(
                    window_module.QMessageBox, "question",
                    return_value=QMessageBox.Yes,
                ), patch.object(window_module.QMessageBox, "information"):
                    view._reset_settings()
                self.assertEqual(view.data["theme"], "Violeta")
                self.assertIn(PALETTES["Violeta"]["background"], view.styleSheet())
            finally:
                view.close()
                self.app.processEvents()


if __name__ == "__main__":
    unittest.main()
