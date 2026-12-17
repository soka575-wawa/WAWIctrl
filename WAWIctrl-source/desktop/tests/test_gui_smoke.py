import os
import unittest
from unittest.mock import patch

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

from PySide6.QtWidgets import QApplication

from wawictrl_desktop.settings import defaults
from wawictrl_desktop import window as window_module


class _MemorySettingsStore:
    def __init__(self):
        self.data = defaults()
        self.data["autostart"] = False

    def save(self):
        pass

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

                view.language_combo.setCurrentIndex(1)
                self.assertEqual(view.nav_buttons[0].text(), "Connection")
                self.assertEqual(view.language_form_label.text(), "Language")
                self.assertEqual(view.theme_form_label.text(), "Color palette")

                view.language_combo.setCurrentIndex(0)
                self.assertEqual(view.nav_buttons[0].text(), "Conexión")
                self.assertEqual(view.theme_form_label.text(), "Paleta de colores")
            finally:
                view.close()
                self.app.processEvents()


if __name__ == "__main__":
    unittest.main()
