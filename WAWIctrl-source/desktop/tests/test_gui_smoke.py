import os
import unittest
from unittest.mock import PropertyMock, patch

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

from PySide6.QtWidgets import QApplication, QMessageBox

from wawictrl_desktop.settings import PALETTES, defaults
from wawictrl_desktop import window as window_module
from wawictrl_desktop.protocol import ControllerPacket


class _MemorySettingsStore:
    def __init__(self):
        self.data = defaults()
        self.data["autostart"] = False
        self.save_count = 0

    def save(self):
        self.save_count += 1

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

    def test_tuning_controls_sync_and_update_backend_without_recreation(self):
        with patch.object(window_module, "SettingsStore", _MemorySettingsStore):
            view = window_module.MainWindow()
            try:
                backend = type("FakeGamepad", (), {"deadzone": 8, "sensitivity": 100})()
                view.data["mode"] = "gamepad"
                view._backend = backend

                with patch.object(
                    type(view.receiver), "running",
                    new_callable=PropertyMock, return_value=True,
                ), patch.object(view, "_refresh_backend") as recreate_backend:
                    view.deadzone_slider.setValue(23)
                    self.assertEqual(view.deadzone_value.value(), 23)
                    self.assertEqual(view.data["deadzone"], 23)
                    self.assertEqual(backend.deadzone, 23)

                    view.sensitivity_value.setValue(127)
                    self.assertEqual(view.sensitivity_slider.value(), 127)
                    self.assertEqual(view.data["sensitivity"], 127)
                    self.assertEqual(backend.sensitivity, 127)
                    self.assertIs(view._backend, backend)
                    recreate_backend.assert_not_called()
                    self.assertEqual(view.store.save_count, 0)

                view._save_tuning_settings()
                self.assertEqual(view.store.save_count, 1)
            finally:
                view.close()
                self.app.processEvents()

    def test_new3ds_monitor_and_right_stick_show_physical_cstick_state(self):
        with patch.object(window_module, "SettingsStore", _MemorySettingsStore):
            view = window_module.MainWindow()
            try:
                packet = ControllerPacket(
                    sequence=1, buttons=0, circle_x=0, circle_y=0,
                    touching=False, touch_x=0, touch_y=0, protocol_version=5,
                    right_stick_x=-31, right_stick_y=42,
                    new3ds_inputs_enabled=True, new3ds_cstick_x=-31, new3ds_cstick_y=42,
                    new3ds_zl_pressed=True, new3ds_zr_pressed=False,
                )
                view._display_packet(packet)
                self.assertEqual("X:  -31     Y:   42", view.right_value.text())
                self.assertEqual("C-STICK · X:  -31     Y:   42", view.new3ds_cstick_value.text())
                self.assertNotEqual("", view.new3ds_tiles["ZL"].styleSheet())
                self.assertEqual("", view.new3ds_tiles["ZR"].styleSheet())

                released = ControllerPacket(
                    sequence=2, buttons=0, circle_x=0, circle_y=0,
                    touching=False, touch_x=0, touch_y=0, protocol_version=5,
                    right_stick_x=0, right_stick_y=0,
                    new3ds_inputs_enabled=True, new3ds_zl_pressed=False, new3ds_zr_pressed=False,
                )
                view._display_packet(released)
                self.assertEqual("", view.new3ds_tiles["ZL"].styleSheet())
                self.assertEqual("X:    0     Y:    0", view.right_value.text())
            finally:
                view.close()
                self.app.processEvents()

    def test_all_interfaces_option_is_explicit_and_survives_refresh(self):
        with patch.object(window_module, "SettingsStore", _MemorySettingsStore), patch.object(
            window_module, "available_ipv4_interfaces",
            return_value=[("wlan0", "192.168.1.20")],
        ):
            view = window_module.MainWindow()
            try:
                self.assertEqual(view.interface_combo.currentData(), "192.168.1.20")
                all_index = view.interface_combo.findData("0.0.0.0")
                self.assertGreaterEqual(all_index, 0)
                self.assertEqual(view.interface_combo.itemText(all_index), "Todas las interfaces · 0.0.0.0")
                self.assertIn("todas las interfaces IPv4", view.interface_combo.itemData(all_index, window_module.Qt.ToolTipRole))

                view.interface_combo.setCurrentIndex(all_index)
                view._refresh_network_interfaces()
                self.assertEqual(view.interface_combo.currentData(), "0.0.0.0")

                view.language_combo.setCurrentIndex(1)
                self.assertEqual(
                    view.interface_combo.itemText(view.interface_combo.findData("0.0.0.0")),
                    "All interfaces · 0.0.0.0",
                )
            finally:
                view.close()
                self.app.processEvents()

    def test_window_builds_and_switches_between_languages(self):
        with patch.object(window_module, "SettingsStore", _MemorySettingsStore):
            view = window_module.MainWindow()
            try:
                self.assertEqual(view.pages.count(), 5)
                expected_platform = "Windows" if window_module.sys.platform == "win32" else "Linux"
                self.assertEqual(view.product_name, f"WAWIctrl for {expected_platform}")
                self.assertEqual(view.window_title_label.text(), view.product_name)
                self.assertEqual(view.brand_subtitle.text(), f"FOR {expected_platform.upper()}")
                self.assertEqual(view.nav_buttons[0].text(), "Conexión")
                self.assertEqual(
                    view.new3ds_card.layout().itemAt(0).widget().text(),
                    "ENTRADAS NEW 3DS: DESACTIVADO",
                )
                self.assertEqual(view.new3ds_status.text(), "ENTRADAS NEW 3DS: DESACTIVADO")
                self.assertEqual(view.install_driver_button.text(), "INSTALAR CONTROLADOR DE MANDO")
                self.assertIsNotNone(view.reset_button)
                self.assertIsNotNone(view.github_button)
                self.assertIsNotNone(view.instagram_button)
                self.assertEqual(view.install_driver_button.text(), "INSTALAR CONTROLADOR DE MANDO")
                self.assertGreaterEqual(view.mapping_table.cellWidget(0, 1).minimumHeight(), 36)
                self.assertEqual(view.deadzone_value.suffix(), " %")
                self.assertEqual(view.deadzone_value.minimum(), 0)
                self.assertEqual(view.deadzone_value.maximum(), 50)
                self.assertEqual(view.sensitivity_value.minimum(), 50)
                self.assertEqual(view.sensitivity_value.maximum(), 150)
                self.assertIn("QSlider::groove:horizontal", view.styleSheet())
                self.assertIn("QSlider::sub-page:horizontal", view.styleSheet())
                self.assertEqual(view.interface_combo.count() >= 1, True)
                self.assertNotIn("background: #", view.styleSheet().split("QWidget {", 1)[1].split("}", 1)[0])

                view.language_combo.setCurrentIndex(1)
                self.assertEqual(view.nav_buttons[0].text(), "Connection")
                self.assertEqual(
                    view.new3ds_card.layout().itemAt(0).widget().text(),
                    "NEW 3DS INPUTS: DISABLED",
                )
                self.assertEqual(view.new3ds_status.text(), "NEW 3DS INPUTS: DISABLED")
                self.assertEqual(view.install_driver_button.text(), "INSTALL GAMEPAD DRIVER")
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
                self.assertEqual(view.deadzone_value.value(), defaults()["deadzone"])
                self.assertEqual(view.sensitivity_value.value(), defaults()["sensitivity"])
                self.assertIn(PALETTES["Violeta"]["background"], view.styleSheet())
            finally:
                view.close()
                self.app.processEvents()


if __name__ == "__main__":
    unittest.main()
