"""PySide6 desktop interface for WAWIctrl."""

from __future__ import annotations

import threading
import time
import sys
from typing import Any

from PySide6.QtCore import QObject, Qt, QTimer, Signal, QUrl
from PySide6.QtGui import QDesktopServices, QIcon, QPixmap, QPainter, QPen, QBrush, QColor
from PySide6.QtWidgets import (
    QApplication, QCheckBox, QComboBox, QFrame, QGridLayout, QHBoxLayout, QLabel,
    QLineEdit, QMainWindow, QMessageBox, QPushButton, QSpinBox, QSlider,
    QStackedWidget, QTableWidget, QTableWidgetItem, QVBoxLayout, QWidget,
    QHeaderView, QAbstractItemView, QSizePolicy, QSpacerItem, QGroupBox,
    QFormLayout, QDialog, QDialogButtonBox, QListWidget, QScrollArea,
)

from . import __version__
from .backends import KeyboardBackend, create_gamepad_backend, create_mouse_backend
from .windows_driver import download_vigem_installer, launch_vigem_installer
from .diagnostics import Diagnostics
from .protocol import ControllerPacket
from .motion import MotionControlEngine, MotionControlSettings, MotionFrame
from .receiver import UdpReceiver
from .settings import PALETTES, SettingsStore
from .network import available_ipv4_interfaces


TEXT = {
    "es": {
        "connection": "Conexión", "inputs": "Entradas", "profiles": "Perfiles",
        "diagnostics": "Diagnóstico", "settings": "Ajustes",
        "subtitle": "RECEPTOR UDP · NINTENDO 3DS → WINDOWS / LINUX",
        "start": "INICIAR RECEPTOR", "stop": "DETENER RECEPTOR",
        "waiting": "RECEPTOR ACTIVO · ESPERANDO LA 3DS",
        "connected": "3DS CONECTADA · DATOS ENTRANTES",
        "stopped": "RECEPTOR DETENIDO", "recovering": "RECUPERANDO SOCKET UDP",
        "port": "Puerto UDP", "mode": "Modo de salida", "gamepad": "Mando virtual",
        "keyboard": "Teclado", "controller_type": "Tipo de mando",
        "controller_playstation": "PlayStation (DualShock 4)", "controller_xbox": "Xbox 360",
        "invert_stick_x": "Invertir eje horizontal de los sticks",
        "invert_stick_y": "Invertir eje vertical de los sticks",
        "invert_dpad_x": "Invertir izquierda / derecha de la cruceta",
        "invert_dpad_y": "Invertir arriba / abajo de la cruceta",
        "status": "Estado de conexión",
        "packets": "Paquetes válidos", "rate": "Paquetes/s", "interval": "Intervalo medio",
        "loss": "Pérdida estimada", "sender": "Origen de entrada",
        "not_received": "Ningún paquete recibido", "latest": "Último estado recibido",
        "circle": "CIRCLE PAD", "right_stick": "STICK DERECHO",
        "touch": "PANTALLA TÁCTIL · TELEMETRÍA",
        "inactive": "INACTIVO", "profiles_title": "Perfiles por juego",
        "profile_desc": "Guarda o carga asignaciones de teclado, macros y ajustes de sticks.",
        "save": "GUARDAR", "load": "CARGAR", "empty": "Vacío",
        "saved": "Perfil guardado.", "loaded": "Perfil cargado.",
        "settings_title": "Configuración del receptor",
        "network_ip": "IP DEL PC PARA LA 3DS", "ip_hint": "Selecciona la interfaz y escribe esta IP en la configuración de red de la 3DS.",
        "no_ip": "No se detectó una IPv4 LAN activa.", "ack_sent": "ACK enviados", "ack_errors": "Errores de ACK",
        "reset_settings": "RESTABLECER CONFIGURACIÓN", "reset_title": "Restablecer configuración",
        "tutorial": "TUTORIAL", "more_guides": "MAS GUIAS",
        "guide_gamepad": "Modo mando virtual",
        "guide_keyboard": "Modo teclado y asignacion",
        "guide_profiles": "Perfiles por juego",
        "guide_macros": "Macros M1-M4",
        "guide_sticks": "Zona muerta y sensibilidad",
        "guide_diagnostics": "Conexion y diagnostico",
        "guide_motion": "Controles por movimiento",
        "reset_confirm": "Se restaurarán los ajustes predeterminados y se borrarán los tres perfiles guardados. ¿Continuar?",
        "reset_done": "Configuración restablecida.", "github": "GITHUB", "instagram": "INSTAGRAM",
        "language": "Idioma", "theme": "Paleta de colores",
        "deadzone": "Zona muerta (Circle Pad)", "sensitivity": "Sensibilidad (Circle Pad)",
        "right_deadzone": "Zona muerta (stick derecho)", "right_sensitivity": "Sensibilidad (stick derecho)",
        "touchpad_sensitivity": "Sensibilidad del touchpad",
        "keyboard_mapping": "ASIGNACIÓN DE TECLAS",
        "macro_mapping": "ATAJOS PARA MACROS M1–M4",
        "control": "Control", "key": "Tecla o combinación",
        "mapping_hint": "Ejemplos: Z, ENTER, ESC, F1, CTRL+ALT+1 o NONE.",
        "save_settings": "GUARDAR AJUSTES", "report": "COPIAR INFORME DE DIAGNÓSTICO",
        "report_copied": "Informe copiado. No incluye IP ni MAC.",
        "backend": "Backend de salida", "network": "Red y recepción",
        "diagnostic_intro": "Estado del proceso, socket UDP, paquetes, secuencias y backend.",
        "no_backend": "Backend no iniciado", "error": "Error",
        "port_error": "Introduce un puerto entre 1024 y 65535.",
        "profile_slot": "Perfil", "connected_device": "Dispositivo",
        "buttons": "BOTONES", "triggers": "GATILLOS", "macros": "MACROS",
        "new3ds_inputs": "ENTRADAS NEW 3DS", "new3ds_cstick": "C-STICK",
        "new3ds_zl": "ZL", "new3ds_zr": "ZR",
        "new3ds_not_enabled": "ENTRADAS NEW 3DS: DESACTIVADO",
        "new3ds_enabled": "ENTRADAS NEW 3DS: ACTIVADO",
        "new3ds_data_not_available": "DATOS NEW 3DS NO DISPONIBLES CON ESTE PROTOCOLO",
        "recent_events": "Eventos recientes", "open_folder": "Carpeta de ajustes",
        "copy": "Copiar", "system": "Sistema", "auto_start": "Iniciar recepción al abrir",
        "macro_note": "Los botones M1–M4 ya llegan identificados en 3DCP v2. Las combinaciones de botones configuradas en la 3DS se reciben como botones normales; aquí puedes añadir además una combinación de teclado a cada macro.",
        "gamepad_note": "Windows no ofrece una API integrada de usuario para crear mandos virtuales; por eso WAWIctrl usa ViGEmBus. Pulsa el botón para descargar el instalador oficial, verificarlo y abrirlo con permisos de administrador. Es una dependencia antigua y retirada; después, vuelve a abrir WAWIctrl. El modo teclado no la necesita. Linux usa /dev/uinput.",
        "install_driver": "INSTALAR CONTROLADOR DE MANDO",
        "gamepad_driver_title": "Controlador de mando virtual",
        "gamepad_driver_confirm": "WAWIctrl descargará el instalador oficial ViGEmBus 1.22.0 y verificará su SHA-256 antes de abrirlo con permisos de administrador. Este controlador es necesario para que Windows y Gamepad Tester detecten el mando virtual. ¿Continuar?",
        "gamepad_driver_started": "Se abrió el instalador oficial. Sigue sus instrucciones y acepta el aviso de administrador de Windows. Cuando termine, cierra y vuelve a abrir WAWIctrl. Si Windows solicita reiniciar el equipo, hazlo.",
        "gamepad_driver_error": "No se pudo preparar o iniciar el instalador de ViGEmBus.",
        "privacy": "El informe técnico omite direcciones IP y MAC.",
        "mode_changed": "Modo de salida cambiado.",
        "touching": "TOCANDO",
        "diag_udp": "Receptor UDP",
        "diag_connection": "Conexión 3DS",
        "diag_process": "Proceso",
        "diag_socket": "Socket",
        "diag_retries": "Reintentos UDP",
        "diag_packets": "Paquetes válidos / inválidos / antiguos",
        "diag_loss": "Pérdida estimada",
        "diag_rate": "Frecuencia",
        "diag_sequence": "Última secuencia",
        "diag_state": "Cambios de estado / keepalive",
        "diag_socket_error": "Último error de socket",
        "diag_ack_error": "Último error de ACK",
        "diag_output": "Modo / backend",
        "diag_output_error": "Último error de salida",
        "diag_socket_binds": "Enlaces / reaperturas de socket",
        "diag_process_uptime": "Tiempo del proceso",
        "diag_socket_uptime": "Tiempo del socket",
        "diag_average_jitter": "Intervalo medio / jitter",
        "diag_recent_events": "Eventos recientes",
        "diag_listening": "ESCUCHANDO",
        "diag_stopped": "DETENIDO",
        "diag_connected": "conectada",
        "diag_no_packets": "sin paquetes recientes",
        "diag_seconds": "s",
        "diag_changes": "Cambios de estado / keepalive",
        "none": "ninguno",
        "service_error": "No se pudo iniciar el backend de entrada",
        "close_error": "No se pudo cerrar el dispositivo virtual correctamente.",
        "about": "WAWIctrl Desktop recibe el protocolo 3DCP de WAWIctrl for 3DS y crea un mando virtual o eventos de teclado.",
    },
    "en": {
        "connection": "Connection", "inputs": "Inputs", "profiles": "Profiles",
        "diagnostics": "Diagnostics", "settings": "Settings",
        "subtitle": "UDP RECEIVER · NINTENDO 3DS → WINDOWS / LINUX",
        "start": "START RECEIVER", "stop": "STOP RECEIVER",
        "waiting": "RECEIVER ACTIVE · WAITING FOR 3DS",
        "connected": "3DS CONNECTED · INPUT RECEIVING",
        "stopped": "RECEIVER STOPPED", "recovering": "RECOVERING UDP SOCKET",
        "port": "UDP port", "mode": "Output mode", "gamepad": "Virtual gamepad",
        "keyboard": "Keyboard", "controller_type": "Controller type",
        "controller_playstation": "PlayStation (DualShock 4)", "controller_xbox": "Xbox 360",
        "invert_stick_x": "Invert horizontal stick axes",
        "invert_stick_y": "Invert vertical stick axes",
        "invert_dpad_x": "Invert D-pad left / right",
        "invert_dpad_y": "Invert D-pad up / down",
        "status": "Connection status",
        "packets": "Valid packets", "rate": "Packets/s", "interval": "Average interval",
        "loss": "Estimated loss", "sender": "Input source",
        "not_received": "No packet received", "latest": "Latest received state",
        "circle": "CIRCLE PAD", "right_stick": "RIGHT STICK",
        "touch": "TOUCHSCREEN · TELEMETRY",
        "inactive": "INACTIVE", "profiles_title": "Per-game profiles",
        "profile_desc": "Save or load keyboard mappings, macro shortcuts and stick tuning.",
        "save": "SAVE", "load": "LOAD", "empty": "Empty",
        "saved": "Profile saved.", "loaded": "Profile loaded.",
        "settings_title": "Receiver configuration",
        "network_ip": "PC IP FOR THE 3DS", "ip_hint": "Select the network interface and enter this IP in the 3DS network settings.",
        "no_ip": "No active LAN IPv4 address was found.", "ack_sent": "ACK packets sent", "ack_errors": "ACK errors",
        "reset_settings": "RESET CONFIGURATION", "reset_title": "Reset configuration",
        "tutorial": "TUTORIAL", "more_guides": "MORE GUIDES",
        "guide_gamepad": "Virtual gamepad mode",
        "guide_keyboard": "Keyboard mode and mapping",
        "guide_profiles": "Per-game profiles",
        "guide_macros": "M1-M4 macros",
        "guide_sticks": "Dead zone and sensitivity",
        "guide_diagnostics": "Connection and diagnostics",
        "guide_motion": "Motion controls",
        "reset_confirm": "Default settings will be restored and all three saved profiles will be deleted. Continue?",
        "reset_done": "Configuration restored.", "github": "GITHUB", "instagram": "INSTAGRAM",
        "language": "Language", "theme": "Color palette",
        "deadzone": "Dead zone (Circle Pad)", "sensitivity": "Sensitivity (Circle Pad)",
        "right_deadzone": "Dead zone (right stick)", "right_sensitivity": "Sensitivity (right stick)",
        "touchpad_sensitivity": "Touchpad sensitivity",
        "keyboard_mapping": "KEY MAPPING",
        "macro_mapping": "M1–M4 MACRO SHORTCUTS",
        "control": "Control", "key": "Key or combination",
        "mapping_hint": "Examples: Z, ENTER, ESC, F1, CTRL+ALT+1 or NONE.",
        "save_settings": "SAVE SETTINGS", "report": "COPY DIAGNOSTIC REPORT",
        "report_copied": "Report copied. It contains no IP or MAC address.",
        "backend": "Output backend", "network": "Network and reception",
        "diagnostic_intro": "Process, UDP socket, packet, sequence and output-backend status.",
        "no_backend": "Backend not started", "error": "Error",
        "port_error": "Enter a port from 1024 to 65535.",
        "profile_slot": "Profile", "connected_device": "Device",
        "buttons": "BUTTONS", "triggers": "TRIGGERS", "macros": "MACROS",
        "new3ds_inputs": "NEW 3DS INPUTS", "new3ds_cstick": "C-STICK",
        "new3ds_zl": "ZL", "new3ds_zr": "ZR",
        "new3ds_not_enabled": "NEW 3DS INPUTS: DISABLED",
        "new3ds_enabled": "NEW 3DS INPUTS: ENABLED",
        "new3ds_data_not_available": "NEW 3DS DATA NOT AVAILABLE WITH THIS PROTOCOL",
        "recent_events": "Recent events", "open_folder": "Settings folder",
        "copy": "Copy", "system": "System", "auto_start": "Start receiving on launch",
        "macro_note": "M1–M4 arrive as dedicated flags in 3DCP v2. Button combinations configured on the 3DS are also received as normal buttons; here you can additionally assign a keyboard shortcut to each macro.",
        "gamepad_note": "Windows has no built-in user-mode API for creating virtual gamepads, so WAWIctrl uses ViGEmBus. Use the button to download the official installer; WAWIctrl verifies its SHA-256 before requesting administrator permission. This is a legacy, retired dependency; restart WAWIctrl after installation. Keyboard mode does not need it. Linux uses /dev/uinput.",
        "install_driver": "INSTALL GAMEPAD DRIVER",
        "gamepad_driver_title": "Virtual gamepad driver",
        "gamepad_driver_confirm": "WAWIctrl will download the official ViGEmBus 1.22.0 installer and verify its SHA-256 before opening it with administrator permissions. This driver is required for Windows and Gamepad Tester to detect the virtual gamepad. Continue?",
        "gamepad_driver_started": "The official installer has been opened. Follow its instructions and approve the Windows administrator prompt. When it finishes, close and reopen WAWIctrl. Restart Windows if the installer requests it.",
        "gamepad_driver_error": "Could not prepare or start the ViGEmBus installer.",
        "privacy": "The technical report omits IP and MAC addresses.",
        "mode_changed": "Output mode changed.",
        "touching": "TOUCHING",
        "diag_udp": "UDP receiver",
        "diag_connection": "3DS connection",
        "diag_process": "Process",
        "diag_socket": "Socket",
        "diag_retries": "UDP retries",
        "diag_packets": "Valid / invalid / stale packets",
        "diag_loss": "Estimated loss",
        "diag_rate": "Rate",
        "diag_sequence": "Last sequence",
        "diag_state": "State changes / keepalives",
        "diag_socket_error": "Last socket error",
        "diag_ack_error": "Last ACK error",
        "diag_output": "Mode / backend",
        "diag_output_error": "Last output error",
        "diag_socket_binds": "Socket binds / reopenings",
        "diag_process_uptime": "Process uptime",
        "diag_socket_uptime": "Socket uptime",
        "diag_average_jitter": "Average interval / jitter",
        "diag_recent_events": "Recent events",
        "diag_listening": "LISTENING",
        "diag_stopped": "STOPPED",
        "diag_connected": "connected",
        "diag_no_packets": "no recent packets",
        "diag_seconds": "s",
        "diag_changes": "State changes / keepalives",
        "none": "none",
        "service_error": "Could not start the input backend",
        "close_error": "Could not close the virtual device cleanly.",
        "about": "WAWIctrl Desktop receives the 3DCP protocol from WAWIctrl for 3DS and creates a virtual gamepad or keyboard events.",
    },
}


def tr(language: str, key: str) -> str:
    return TEXT.get(language, TEXT["es"]).get(key, key)


class UiBridge(QObject):
    packet = Signal(object)
    status = Signal(str)
    motion_calibrated = Signal(str)


def card(title: str, body: QWidget | None = None) -> QFrame:
    frame = QFrame()
    frame.setObjectName("Card")
    layout = QVBoxLayout(frame)
    layout.setContentsMargins(16, 14, 16, 16)
    layout.setSpacing(9)
    heading = QLabel(title)
    heading.setObjectName("CardHeading")
    layout.addWidget(heading)
    if body is not None:
        layout.addWidget(body)
    return frame


class StickMonitor(QWidget):
    """Compact live diagram for an analog stick or C-stick."""

    def __init__(self, parent: QWidget | None = None) -> None:
        super().__init__(parent)
        self._x = 0
        self._y = 0
        self.setMinimumSize(112, 112)
        self.setMaximumHeight(140)
        self.setSizePolicy(QSizePolicy.Fixed, QSizePolicy.Fixed)

    def set_axes(self, x: int, y: int) -> None:
        x, y = int(x), int(y)
        if (x, y) != (self._x, self._y):
            self._x, self._y = x, y
            self.update()

    def paintEvent(self, event) -> None:
        painter = QPainter(self)
        painter.setRenderHint(QPainter.Antialiasing)
        palette = PALETTES.get(getattr(self, "_theme", "Violeta"), PALETTES["Violeta"])
        cx, cy = self.width() / 2, self.height() / 2
        radius = min(self.width(), self.height()) * 0.40
        painter.setPen(QPen(QColor("#46536A"), 1.5))
        painter.setBrush(QBrush(QColor("#141B27")))
        painter.drawEllipse(cx - radius, cy - radius, radius * 2, radius * 2)
        painter.drawLine(cx - radius, cy, cx + radius, cy)
        painter.drawLine(cx, cy - radius, cx, cy + radius)
        nx = max(-1.0, min(1.0, self._x / 156.0))
        ny = max(-1.0, min(1.0, self._y / 156.0))
        px = cx + nx * radius * 0.76
        py = cy - ny * radius * 0.76
        accent = QColor(palette["accent"])
        painter.setPen(QPen(accent, 1))
        painter.setBrush(QBrush(accent))
        painter.drawEllipse(px - 7, py - 7, 14, 14)
        painter.end()


class MotionSensorMonitor(QWidget):
    """Draws separate live XY vector diagrams for accelerometer and gyroscope."""

    def __init__(self, parent: QWidget | None = None) -> None:
        super().__init__(parent)
        self.accel = None
        self.gyro = None
        self.setMinimumHeight(182)

    def set_packet(self, packet) -> None:
        accel = gyro = None
        if packet is not None:
            for sample in packet.samples:
                if sample.sensor_type == 1:
                    accel = (sample.x, sample.y, sample.z)
                elif sample.sensor_type == 2:
                    gyro = (sample.x, sample.y, sample.z)
        if (accel, gyro) != (self.accel, self.gyro):
            self.accel, self.gyro = accel, gyro
            self.update()

    def paintEvent(self, event) -> None:
        painter = QPainter(self)
        painter.setRenderHint(QPainter.Antialiasing)
        width = self.width()
        panel_w = max(120, (width - 24) / 2)
        for index, (title, values, offset) in enumerate((
            ("ACCELEROMETER", self.accel, 8),
            ("GYROSCOPE", self.gyro, panel_w + 16),
        )):
            rect = (offset, 6, panel_w - 8, self.height() - 12)
            painter.setPen(QPen(QColor("#344158"), 1))
            painter.setBrush(QBrush(QColor("#101722")))
            painter.drawRoundedRect(*rect, 10, 10)
            painter.setPen(QColor("#C8D2E2"))
            painter.drawText(offset + 10, 24, title)
            cx, cy = offset + panel_w / 2 - 4, self.height() / 2 + 3
            radius = min(panel_w * 0.23, self.height() * 0.29)
            painter.setPen(QPen(QColor("#46536A"), 1))
            painter.setBrush(Qt.NoBrush)
            painter.drawEllipse(cx - radius, cy - radius, radius * 2, radius * 2)
            painter.drawLine(cx - radius, cy, cx + radius, cy)
            painter.drawLine(cx, cy - radius, cx, cy + radius)
            if values is None:
                painter.setPen(QColor("#939DB1"))
                painter.drawText(offset + 10, self.height() - 18, "X: —   Y: —   Z: —")
                continue
            x, y, z = values
            scale = 1000.0
            px = cx + max(-1.0, min(1.0, x / scale)) * radius * 0.8
            py = cy - max(-1.0, min(1.0, y / scale)) * radius * 0.8
            accent = QColor("#9B8CFF" if index == 0 else "#31BE8B")
            painter.setPen(QPen(accent, 2))
            painter.drawLine(cx, cy, px, py)
            painter.setBrush(QBrush(accent))
            painter.drawEllipse(px - 4, py - 4, 8, 8)
            painter.setPen(QColor("#C8D2E2"))
            painter.drawText(offset + 10, self.height() - 18, f"X: {x:>5}   Y: {y:>5}   Z: {z:>5}")
        painter.end()


class MainWindow(QMainWindow):
    def __init__(self) -> None:
        super().__init__()
        self.platform_name = "Windows" if sys.platform == "win32" else "Linux"
        self.product_name = f"WAWIctrl for {self.platform_name}"
        self.store = SettingsStore()
        self.data = self.store.data
        self._tuning_save_timer = QTimer(self)
        self._tuning_save_timer.setSingleShot(True)
        self._tuning_save_timer.setInterval(350)
        self._tuning_save_timer.timeout.connect(self.store.save)
        self._motion_settings_save_timer = QTimer(self)
        self._motion_settings_save_timer.setSingleShot(True)
        self._motion_settings_save_timer.setInterval(450)
        self._motion_settings_save_timer.timeout.connect(self._persist_motion_settings)
        self._motion_backend_refresh_pending = False
        self.diagnostics = Diagnostics()
        self.diagnostics.set_mode(self.data["mode"])
        self.bridge = UiBridge()
        self.bridge.packet.connect(self._display_packet)
        self.bridge.status.connect(self._display_receiver_status)
        self.bridge.motion_calibrated.connect(self._display_motion_calibration)
        self._motion_engine = MotionControlEngine()
        self._latest_motion_frame = MotionFrame()
        self._last_motion_received_at = 0.0
        self.receiver = UdpReceiver(
            self.diagnostics,
            self._process_packet,
            self.bridge.status.emit,
            self._process_motion,
        )
        self._backend: Any = None
        self._mouse_backend: Any = None
        self._motion_gamepad_backend: Any = None
        self._backend_lock = threading.RLock()
        self._last_connected = False
        self._latest_packet: ControllerPacket | None = None
        self._latest_motion_packet = None
        self._mapping_edits: dict[str, QLineEdit] = {}
        self._macro_edits: dict[str, QLineEdit] = {}
        self._status_message = ""
        self._network_interfaces: list[tuple[str, str]] = []
        self._build_ui()
        self._apply_theme()
        self._refresh_network_interfaces()
        self.diagnostics.set_backend_status("Backend pendiente de iniciar recepción")
        self._refresh_timer = QTimer(self)
        self._refresh_timer.timeout.connect(self._refresh_live_status)
        self._refresh_timer.start(250)
        if not self.data.get("tutorial_completed", False):
            QTimer.singleShot(700, self._show_first_run_tutorial)
        self._network_timer = QTimer(self)
        self._network_timer.timeout.connect(self._refresh_network_interfaces)
        self._network_timer.start(5000)
        if self.data.get("autostart", True):
            QTimer.singleShot(400, self.start_receiver)

    def _build_ui(self) -> None:
        self.setWindowTitle(self.product_name)
        self.setMinimumSize(640, 420)
        self.resize(1120, 760)
        icon_path = __import__("pathlib").Path(__file__).parent / "assets" / "wawictrl-icon.png"
        if icon_path.exists():
            self.setWindowIcon(QIcon(str(icon_path)))

        root = QWidget()
        root.setObjectName("AppRoot")
        root_layout = QHBoxLayout(root)
        root_layout.setContentsMargins(16, 16, 16, 16)
        root_layout.setSpacing(16)

        self.sidebar = QFrame()
        self.sidebar.setObjectName("Sidebar")
        self.sidebar.setFixedWidth(184)
        side_layout = QVBoxLayout(self.sidebar)
        side_layout.setContentsMargins(12, 16, 12, 14)
        side_layout.setSpacing(7)

        logo = QLabel()
        pixmap = QPixmap(str(icon_path))
        if not pixmap.isNull():
            logo.setPixmap(pixmap.scaled(52, 52, Qt.KeepAspectRatio, Qt.SmoothTransformation))
        logo.setAlignment(Qt.AlignCenter)
        side_layout.addWidget(logo)
        brand = QLabel("WAWIctrl")
        brand.setObjectName("Brand")
        brand.setAlignment(Qt.AlignCenter)
        side_layout.addWidget(brand)
        subtitle = QLabel(f"FOR {self.platform_name.upper()}")
        subtitle.setObjectName("BrandSub")
        subtitle.setAlignment(Qt.AlignCenter)
        self.brand_subtitle = subtitle
        side_layout.addWidget(subtitle)
        side_layout.addSpacing(18)

        self.nav_buttons: list[QPushButton] = []
        self.pages = QStackedWidget()
        self.page_names = ("connection", "inputs", "profiles", "diagnostics", "settings")
        self.page_builders = (
            self._build_connection_page,
            self._build_inputs_page,
            self._build_profiles_page,
            self._build_diagnostics_page,
            self._build_settings_page,
        )
        for index, key in enumerate(self.page_names):
            button = QPushButton(tr(self.data["language"], key))
            button.setCheckable(True)
            button.setObjectName("NavButton")
            button.clicked.connect(lambda checked=False, page=index: self._select_page(page))
            side_layout.addWidget(button)
            self.nav_buttons.append(button)
            page = self.page_builders[index]()
            scroll = QScrollArea()
            scroll.setWidgetResizable(True)
            scroll.setFrameShape(QFrame.NoFrame)
            scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarAsNeeded)
            scroll.setWidget(page)
            self.pages.addWidget(scroll)
        side_layout.addItem(QSpacerItem(1, 1, QSizePolicy.Minimum, QSizePolicy.Expanding))
        footer = QLabel(f"v{__version__}\n{self.platform_name}")
        footer.setObjectName("Muted")
        footer.setAlignment(Qt.AlignCenter)
        side_layout.addWidget(footer)

        main = QVBoxLayout()
        main.setSpacing(12)
        header = QFrame()
        header.setObjectName("Header")
        header_layout = QHBoxLayout(header)
        header_layout.setContentsMargins(18, 12, 18, 12)
        title_group = QVBoxLayout()
        title = QLabel(self.product_name)
        title.setObjectName("PageTitle")
        self.window_title_label = title
        title_group.addWidget(title)
        subtitle = QLabel(tr(self.data["language"], "subtitle"))
        subtitle.setObjectName("Muted")
        self.header_subtitle = subtitle
        title_group.addWidget(subtitle)
        header_layout.addLayout(title_group)
        header_layout.addItem(QSpacerItem(1, 1, QSizePolicy.Expanding, QSizePolicy.Minimum))
        self.header_status = QLabel(tr(self.data["language"], "stopped"))
        self.header_status.setObjectName("StatusPill")
        header_layout.addWidget(self.header_status)
        main.addWidget(header)
        main.addWidget(self.pages, 1)

        root_layout.addWidget(self.sidebar)
        root_layout.addLayout(main, 1)
        self.setCentralWidget(root)
        self._select_page(0)

    def _build_connection_page(self) -> QWidget:
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 4, 0, 0)
        layout.setSpacing(12)

        top = QFrame()
        top.setObjectName("Card")
        top_layout = QHBoxLayout(top)
        top_layout.setContentsMargins(18, 16, 18, 16)
        port_group = QVBoxLayout()
        self.port_label = QLabel(tr(self.data["language"], "port"))
        self.port_label.setObjectName("Muted")
        port_group.addWidget(self.port_label)
        self.port_spin = QSpinBox()
        self.port_spin.setRange(1024, 65535)
        self.port_spin.setValue(self.data["port"])
        self.port_spin.setFixedWidth(130)
        self.port_spin.valueChanged.connect(self._port_changed)
        port_group.addWidget(self.port_spin)
        top_layout.addLayout(port_group)
        top_layout.addItem(QSpacerItem(1, 1, QSizePolicy.Expanding, QSizePolicy.Minimum))
        self.receiver_button = QPushButton(tr(self.data["language"], "start"))
        self.receiver_button.setObjectName("PrimaryButton")
        self.receiver_button.setMinimumWidth(190)
        self.receiver_button.clicked.connect(self._toggle_receiver)
        top_layout.addWidget(self.receiver_button)
        layout.addWidget(top)

        self.ip_card = card(tr(self.data["language"], "network_ip"))
        self.interface_combo = QComboBox()
        self.interface_combo.currentIndexChanged.connect(self._interface_changed)
        self.ip_card.layout().addWidget(self.interface_combo)
        self.network_hint = QLabel(tr(self.data["language"], "ip_hint"))
        self.network_hint.setObjectName("Muted")
        self.network_hint.setWordWrap(True)
        self.ip_card.layout().addWidget(self.network_hint)
        layout.addWidget(self.ip_card)

        self.connection_card = card(tr(self.data["language"], "network"))
        self.connection_status = QLabel(tr(self.data["language"], "stopped"))
        self.connection_status.setObjectName("ConnectionStatus")
        self.connection_card.layout().addWidget(self.connection_status)
        self.backend_status = QLabel(tr(self.data["language"], "no_backend"))
        self.backend_status.setObjectName("Muted")
        self.connection_card.layout().addWidget(self.backend_status)
        layout.addWidget(self.connection_card)

        stats_grid = QGridLayout()
        self.stat_labels: dict[str, QLabel] = {}
        self.stat_title_labels: dict[str, QLabel] = {}
        stat_keys = ("packets", "rate", "interval", "loss")
        for index, key in enumerate(stat_keys):
            value = QLabel("—")
            value.setObjectName("StatValue")
            label = QLabel(tr(self.data["language"], key))
            label.setObjectName("Muted")
            body = QWidget()
            body_layout = QVBoxLayout(body)
            body_layout.setContentsMargins(0, 0, 0, 0)
            body_layout.addWidget(value)
            body_layout.addWidget(label)
            stats_grid.addWidget(card("", body), 0, index)
            self.stat_labels[key] = value
            self.stat_title_labels[key] = label
        layout.addLayout(stats_grid)
        note = QLabel(tr(self.data["language"], "gamepad_note"))
        note.setObjectName("Muted")
        note.setWordWrap(True)
        self.gamepad_note = note
        layout.addWidget(note)
        self.install_driver_button = QPushButton(tr(self.data["language"], "install_driver"))
        self.install_driver_button.setVisible(sys.platform == "win32")
        self.install_driver_button.clicked.connect(self._install_windows_gamepad_driver)
        layout.addWidget(self.install_driver_button)
        layout.addStretch(1)
        return page

    def _build_inputs_page(self) -> QWidget:
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 4, 0, 0)
        layout.setSpacing(12)

        button_card = card(tr(self.data["language"], "buttons"))
        self.input_card = button_card
        grid = QGridLayout()
        self.input_tiles: dict[str, QLabel] = {}
        controls = [
            "A", "B", "X", "Y", "L", "R", "START", "SELECT",
            "UP", "DOWN", "LEFT", "RIGHT", "L3", "R3", "L2", "R2",
            "M1", "M2", "M3", "M4",
        ]
        for index, name in enumerate(controls):
            tile = QLabel(name)
            tile.setObjectName("InputTile")
            tile.setAlignment(Qt.AlignCenter)
            tile.setMinimumHeight(44)
            if name in ("L2", "R2"):
                tile.setMinimumWidth(104)
            grid.addWidget(tile, index // 5, index % 5)
            self.input_tiles[name] = tile
        button_card.layout().addLayout(grid)
        layout.addWidget(button_card)

        new3ds_card = card(tr(self.data["language"], "new3ds_not_enabled"))
        self.new3ds_card = new3ds_card
        new3ds_grid = QGridLayout()
        self.new3ds_tiles: dict[str, QLabel] = {}
        for index, key in enumerate(("ZL", "ZR")):
            tile = QLabel(key)
            tile.setObjectName("InputTile")
            tile.setAlignment(Qt.AlignCenter)
            tile.setMinimumHeight(42)
            new3ds_grid.addWidget(tile, 0, index)
            self.new3ds_tiles[key] = tile
        new3ds_card.layout().addLayout(new3ds_grid)
        # Reuse the same left-aligned accent CardHeading used by BUTTONS and MACROS.
        self.new3ds_status = new3ds_card.layout().itemAt(0).widget()
        self.new3ds_status.setObjectName("CardHeading")
        self.new3ds_status.setAlignment(Qt.AlignLeft | Qt.AlignVCenter)
        cstick_row = QHBoxLayout()
        self.new3ds_cstick_visual = StickMonitor()
        cstick_row.addWidget(self.new3ds_cstick_visual)
        self.new3ds_cstick_value = QLabel("C-STICK · X: —     Y: —")
        self.new3ds_cstick_value.setObjectName("AxisValue")
        cstick_row.addWidget(self.new3ds_cstick_value, 1)
        new3ds_card.layout().addLayout(cstick_row)
        layout.addWidget(new3ds_card)

        self.motion_sensor_monitor = MotionSensorMonitor()
        self.motion_sensor_card = card(
            "SENSORES DE MOVIMIENTO · 3DMS" if self.data["language"] == "es" else "MOTION SENSORS · 3DMS",
            self.motion_sensor_monitor,
        )
        layout.addWidget(self.motion_sensor_card)

        sticks = QGridLayout()
        self.circle_value = QLabel("X: 0     Y: 0")
        self.circle_value.setObjectName("AxisValue")
        self.right_value = QLabel("X: 0     Y: 0")
        self.right_value.setObjectName("AxisValue")
        self.circle_card = card(tr(self.data["language"], "circle"), self.circle_value)
        self.right_card = card(tr(self.data["language"], "right_stick"), self.right_value)
        sticks.addWidget(self.circle_card, 0, 0)
        sticks.addWidget(self.right_card, 0, 1)
        layout.addLayout(sticks)

        self.touch_value = QLabel(tr(self.data["language"], "no_touch"))
        self.touch_value.setObjectName("AxisValue")
        self.touch_card = card(tr(self.data["language"], "touch"), self.touch_value)
        layout.addWidget(self.touch_card)
        foot = QLabel(tr(self.data["language"], "about"))
        foot.setObjectName("Muted")
        foot.setWordWrap(True)
        layout.addWidget(foot)
        layout.addStretch(1)
        return page

    def _build_profiles_page(self) -> QWidget:
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 4, 0, 0)
        layout.setSpacing(12)
        title = QLabel(tr(self.data["language"], "profiles_title"))
        title.setObjectName("SectionTitle")
        self.profile_title = title
        layout.addWidget(title)
        desc = QLabel(tr(self.data["language"], "profile_desc"))
        desc.setObjectName("Muted")
        desc.setWordWrap(True)
        self.profile_desc = desc
        layout.addWidget(desc)
        self.profile_cards: list[tuple[QLabel, QPushButton, QPushButton]] = []
        for slot in (1, 2, 3):
            frame = QFrame()
            frame.setObjectName("Card")
            row = QHBoxLayout(frame)
            label = QLabel(f"Perfil {slot}" if self.data["language"] == "es" else f"Profile {slot}")
            label.setObjectName("CardHeading")
            row.addWidget(label)
            row.addItem(QSpacerItem(1, 1, QSizePolicy.Expanding, QSizePolicy.Minimum))
            save_button = QPushButton(tr(self.data["language"], "save"))
            load_button = QPushButton(tr(self.data["language"], "load"))
            save_button.clicked.connect(lambda checked=False, n=slot: self._save_profile(n))
            load_button.clicked.connect(lambda checked=False, n=slot: self._load_profile(n))
            row.addWidget(save_button)
            row.addWidget(load_button)
            layout.addWidget(frame)
            self.profile_cards.append((label, save_button, load_button))
        layout.addStretch(1)
        return page

    def _build_diagnostics_page(self) -> QWidget:
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 4, 0, 0)
        layout.setSpacing(12)
        title = QLabel(tr(self.data["language"], "diagnostic_intro"))
        title.setObjectName("Muted")
        title.setWordWrap(True)
        self.diagnostic_intro = title
        layout.addWidget(title)
        self.diagnostics_text = QLabel("—")
        self.diagnostics_text.setObjectName("DiagnosticText")
        self.diagnostics_text.setTextInteractionFlags(Qt.TextSelectableByMouse)
        self.diagnostics_text.setWordWrap(True)
        diagnostics_card = card(tr(self.data["language"], "diagnostics"), self.diagnostics_text)
        layout.addWidget(diagnostics_card, 1)
        copy_button = QPushButton(tr(self.data["language"], "report"))
        copy_button.setObjectName("PrimaryButton")
        copy_button.clicked.connect(self._copy_report)
        self.copy_button = copy_button
        layout.addWidget(copy_button)
        privacy = QLabel(tr(self.data["language"], "privacy"))
        privacy.setObjectName("Muted")
        self.privacy_note = privacy
        layout.addWidget(privacy)
        return page

    def _build_settings_page(self) -> QWidget:
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 4, 0, 0)
        layout.setSpacing(12)
        form_card = QFrame()
        form_card.setObjectName("Card")
        form = QFormLayout(form_card)
        form.setContentsMargins(16, 14, 16, 16)
        form.setVerticalSpacing(10)

        self.language_combo = QComboBox()
        self.language_combo.addItem("Español", "es")
        self.language_combo.addItem("English", "en")
        self.language_combo.setCurrentIndex(0 if self.data["language"] == "es" else 1)
        self.language_combo.currentIndexChanged.connect(self._language_changed)
        self.language_form_label = QLabel(tr(self.data["language"], "language"))
        form.addRow(self.language_form_label, self.language_combo)

        self.theme_combo = QComboBox()
        self._palette_names = {
            "Violeta": ("Violeta", "Violet"),
            "Azul": ("Azul", "Blue"),
            "Esmeralda": ("Esmeralda", "Emerald"),
            "Ámbar": ("Ámbar", "Amber"),
            "Rosa": ("Rosa", "Pink"),
        }
        for key, labels in self._palette_names.items():
            self.theme_combo.addItem(labels[0] if self.data["language"] == "es" else labels[1])
        current_theme = self.data["theme"]
        self.theme_combo.setCurrentIndex(list(self._palette_names).index(current_theme))
        self.theme_combo.currentTextChanged.connect(self._theme_changed)
        self.theme_form_label = QLabel(tr(self.data["language"], "theme"))
        form.addRow(self.theme_form_label, self.theme_combo)

        self.mode_combo = QComboBox()
        self.mode_combo.addItem(tr(self.data["language"], "gamepad"), "gamepad")
        self.mode_combo.addItem(tr(self.data["language"], "keyboard"), "keyboard")
        self.mode_combo.setCurrentIndex(0 if self.data["mode"] == "gamepad" else 1)
        self.mode_combo.currentIndexChanged.connect(self._mode_changed)
        self.mode_form_label = QLabel(tr(self.data["language"], "mode"))
        form.addRow(self.mode_form_label, self.mode_combo)

        motion_row = QHBoxLayout()
        self.motion_enabled_checkbox = QCheckBox(
            "Controles por movimiento" if self.data["language"] == "es" else "Motion controls"
        )
        self.motion_enabled_checkbox.setChecked(bool(self.data.get("motion_enabled", False)))
        self.motion_enabled_checkbox.toggled.connect(self._motion_enabled_changed)
        self.motion_configure_button = QPushButton(
            "Configurar" if self.data["language"] == "es" else "Configure"
        )
        self.motion_configure_button.setMinimumWidth(142)
        self.motion_configure_button.setMinimumHeight(42)
        self.motion_configure_button.clicked.connect(self._show_motion_controls_dialog)
        motion_row.addWidget(self.motion_enabled_checkbox)
        motion_row.addStretch(1)
        motion_row.addWidget(self.motion_configure_button)
        form.addRow(motion_row)

        self.gamepad_type_combo = QComboBox()
        self.gamepad_type_combo.addItem(
            tr(self.data["language"], "controller_playstation"), "playstation"
        )
        self.gamepad_type_combo.addItem(
            tr(self.data["language"], "controller_xbox"), "xbox360"
        )
        self.gamepad_type_combo.setCurrentIndex(
            0 if self.data["gamepad_type"] == "playstation" else 1
        )
        self.gamepad_type_combo.setEnabled(self.data["mode"] == "gamepad")
        self.gamepad_type_combo.currentIndexChanged.connect(self._controller_type_changed)
        self.gamepad_type_form_label = QLabel(tr(self.data["language"], "controller_type"))
        form.addRow(self.gamepad_type_form_label, self.gamepad_type_combo)

        self.invert_stick_x_checkbox = QCheckBox(tr(self.data["language"], "invert_stick_x"))
        self.invert_stick_y_checkbox = QCheckBox(tr(self.data["language"], "invert_stick_y"))
        self.invert_dpad_x_checkbox = QCheckBox(tr(self.data["language"], "invert_dpad_x"))
        self.invert_dpad_y_checkbox = QCheckBox(tr(self.data["language"], "invert_dpad_y"))
        for key, checkbox in (
            ("invert_stick_x", self.invert_stick_x_checkbox),
            ("invert_stick_y", self.invert_stick_y_checkbox),
            ("invert_dpad_x", self.invert_dpad_x_checkbox),
            ("invert_dpad_y", self.invert_dpad_y_checkbox),
        ):
            checkbox.setChecked(bool(self.data.get(key, False)))
            checkbox.toggled.connect(
                lambda enabled, setting=key: self._axis_inversion_changed(setting, enabled)
            )
            form.addRow(checkbox)

        self.tutorial_button = QPushButton(tr(self.data["language"], "tutorial"))
        self.tutorial_button.clicked.connect(lambda: self._show_tutorial(first_run=False))
        self.additional_tutorial_button = QPushButton(tr(self.data["language"], "more_guides"))
        self.additional_tutorial_button.clicked.connect(self._show_additional_tutorials)
        tutorial_row = QHBoxLayout()
        tutorial_row.addWidget(self.tutorial_button)
        tutorial_row.addWidget(self.additional_tutorial_button)
        form.addRow(tutorial_row)

        self.deadzone_slider = QSlider(Qt.Horizontal)
        self.deadzone_slider.setRange(0, 50)
        self.deadzone_slider.setValue(self.data["deadzone"])
        self.deadzone_value = QSpinBox()
        self.deadzone_value.setRange(0, 50)
        self.deadzone_value.setSuffix(" %")
        self.deadzone_value.setAlignment(Qt.AlignCenter)
        self.deadzone_value.setKeyboardTracking(False)
        self.deadzone_value.setFixedWidth(88)
        self.deadzone_value.setValue(self.data["deadzone"])
        deadzone_row = QHBoxLayout()
        deadzone_row.addWidget(self.deadzone_slider, 1)
        deadzone_row.addWidget(self.deadzone_value)
        self.deadzone_slider.valueChanged.connect(lambda v: self._tuning_changed("deadzone", v, "slider"))
        self.deadzone_slider.sliderReleased.connect(self._save_tuning_settings)
        self.deadzone_value.valueChanged.connect(lambda v: self._tuning_changed("deadzone", v, "spin"))
        self.deadzone_value.editingFinished.connect(self._save_tuning_settings)
        self.deadzone_form_label = QLabel(tr(self.data["language"], "deadzone"))
        form.addRow(self.deadzone_form_label, deadzone_row)

        self.sensitivity_slider = QSlider(Qt.Horizontal)
        self.sensitivity_slider.setRange(50, 150)
        self.sensitivity_slider.setValue(self.data["sensitivity"])
        self.sensitivity_value = QSpinBox()
        self.sensitivity_value.setRange(50, 150)
        self.sensitivity_value.setSuffix(" %")
        self.sensitivity_value.setAlignment(Qt.AlignCenter)
        self.sensitivity_value.setKeyboardTracking(False)
        self.sensitivity_value.setFixedWidth(88)
        self.sensitivity_value.setValue(self.data["sensitivity"])
        sensitivity_row = QHBoxLayout()
        sensitivity_row.addWidget(self.sensitivity_slider, 1)
        sensitivity_row.addWidget(self.sensitivity_value)
        self.sensitivity_slider.valueChanged.connect(lambda v: self._tuning_changed("sensitivity", v, "slider"))
        self.sensitivity_slider.sliderReleased.connect(self._save_tuning_settings)
        self.sensitivity_value.valueChanged.connect(lambda v: self._tuning_changed("sensitivity", v, "spin"))
        self.sensitivity_value.editingFinished.connect(self._save_tuning_settings)
        self.sensitivity_form_label = QLabel(tr(self.data["language"], "sensitivity"))
        form.addRow(self.sensitivity_form_label, sensitivity_row)

        self.right_deadzone_slider = QSlider(Qt.Horizontal)
        self.right_deadzone_slider.setRange(0, 50)
        self.right_deadzone_slider.setValue(self.data["right_deadzone"])
        self.right_deadzone_value = QSpinBox()
        self.right_deadzone_value.setRange(0, 50)
        self.right_deadzone_value.setSuffix(" %")
        self.right_deadzone_value.setAlignment(Qt.AlignCenter)
        self.right_deadzone_value.setKeyboardTracking(False)
        self.right_deadzone_value.setFixedWidth(88)
        self.right_deadzone_value.setValue(self.data["right_deadzone"])
        right_deadzone_row = QHBoxLayout()
        right_deadzone_row.addWidget(self.right_deadzone_slider, 1)
        right_deadzone_row.addWidget(self.right_deadzone_value)
        self.right_deadzone_slider.valueChanged.connect(lambda v: self._tuning_changed("right_deadzone", v, "slider"))
        self.right_deadzone_slider.sliderReleased.connect(self._save_tuning_settings)
        self.right_deadzone_value.valueChanged.connect(lambda v: self._tuning_changed("right_deadzone", v, "spin"))
        self.right_deadzone_value.editingFinished.connect(self._save_tuning_settings)
        self.right_deadzone_form_label = QLabel(tr(self.data["language"], "right_deadzone"))
        form.addRow(self.right_deadzone_form_label, right_deadzone_row)

        self.right_sensitivity_slider = QSlider(Qt.Horizontal)
        self.right_sensitivity_slider.setRange(50, 150)
        self.right_sensitivity_slider.setValue(self.data["right_sensitivity"])
        self.right_sensitivity_value = QSpinBox()
        self.right_sensitivity_value.setRange(50, 150)
        self.right_sensitivity_value.setSuffix(" %")
        self.right_sensitivity_value.setAlignment(Qt.AlignCenter)
        self.right_sensitivity_value.setKeyboardTracking(False)
        self.right_sensitivity_value.setFixedWidth(88)
        self.right_sensitivity_value.setValue(self.data["right_sensitivity"])
        right_sensitivity_row = QHBoxLayout()
        right_sensitivity_row.addWidget(self.right_sensitivity_slider, 1)
        right_sensitivity_row.addWidget(self.right_sensitivity_value)
        self.right_sensitivity_slider.valueChanged.connect(lambda v: self._tuning_changed("right_sensitivity", v, "slider"))
        self.right_sensitivity_slider.sliderReleased.connect(self._save_tuning_settings)
        self.right_sensitivity_value.valueChanged.connect(lambda v: self._tuning_changed("right_sensitivity", v, "spin"))
        self.right_sensitivity_value.editingFinished.connect(self._save_tuning_settings)
        self.right_sensitivity_form_label = QLabel(tr(self.data["language"], "right_sensitivity"))
        form.addRow(self.right_sensitivity_form_label, right_sensitivity_row)

        self.touchpad_sensitivity_slider = QSlider(Qt.Horizontal)
        self.touchpad_sensitivity_slider.setRange(25, 400)
        self.touchpad_sensitivity_slider.setValue(self.data["touchpad_sensitivity"])
        self.touchpad_sensitivity_value = QSpinBox()
        self.touchpad_sensitivity_value.setRange(25, 400)
        self.touchpad_sensitivity_value.setSuffix(" %")
        self.touchpad_sensitivity_value.setAlignment(Qt.AlignCenter)
        self.touchpad_sensitivity_value.setKeyboardTracking(False)
        self.touchpad_sensitivity_value.setFixedWidth(88)
        self.touchpad_sensitivity_value.setValue(self.data["touchpad_sensitivity"])
        touchpad_sensitivity_row = QHBoxLayout()
        touchpad_sensitivity_row.addWidget(self.touchpad_sensitivity_slider, 1)
        touchpad_sensitivity_row.addWidget(self.touchpad_sensitivity_value)
        self.touchpad_sensitivity_slider.valueChanged.connect(
            lambda v: self._tuning_changed("touchpad_sensitivity", v, "slider")
        )
        self.touchpad_sensitivity_slider.sliderReleased.connect(self._save_tuning_settings)
        self.touchpad_sensitivity_value.valueChanged.connect(
            lambda v: self._tuning_changed("touchpad_sensitivity", v, "spin")
        )
        self.touchpad_sensitivity_value.editingFinished.connect(self._save_tuning_settings)
        self.touchpad_sensitivity_form_label = QLabel(
            tr(self.data["language"], "touchpad_sensitivity")
        )
        form.addRow(self.touchpad_sensitivity_form_label, touchpad_sensitivity_row)

        self.auto_start_checkbox = QCheckBox(tr(self.data["language"], "auto_start"))
        self.auto_start_checkbox.setChecked(bool(self.data.get("autostart", True)))
        self.auto_start_checkbox.toggled.connect(self._autostart_changed)
        form.addRow(self.auto_start_checkbox)
        layout.addWidget(form_card)

        self.motion_config_panel = QFrame()
        self.motion_config_panel.setObjectName("Card")
        self.motion_config_panel.setVisible(False)
        self.motion_config_layout = QVBoxLayout(self.motion_config_panel)
        self.motion_config_layout.setContentsMargins(16, 14, 16, 16)
        self.motion_config_layout.setSpacing(10)
        self._motion_config_built = False
        layout.addWidget(self.motion_config_panel)

        self.mapping_table = QTableWidget()
        self.mapping_table.setColumnCount(2)
        self.mapping_table.setHorizontalHeaderLabels([
            tr(self.data["language"], "control"),
            tr(self.data["language"], "key"),
        ])
        self.mapping_table.horizontalHeader().setSectionResizeMode(0, QHeaderView.ResizeToContents)
        self.mapping_table.horizontalHeader().setSectionResizeMode(1, QHeaderView.Stretch)
        self.mapping_table.verticalHeader().setVisible(False)
        self.mapping_table.verticalHeader().setDefaultSectionSize(44)
        self.mapping_table.verticalHeader().setMinimumSectionSize(44)
        self.mapping_table.setSelectionMode(QAbstractItemView.NoSelection)
        self.mapping_table.setEditTriggers(QAbstractItemView.NoEditTriggers)
        self._rebuild_mapping_table()
        layout.addWidget(card(tr(self.data["language"], "keyboard_mapping"), self.mapping_table), 1)

        self.mapping_hint = QLabel(tr(self.data["language"], "mapping_hint"))
        self.mapping_hint.setObjectName("Muted")
        self.mapping_hint.setWordWrap(True)
        layout.addWidget(self.mapping_hint)

        self.macro_note = QLabel(tr(self.data["language"], "macro_note"))
        self.macro_note.setObjectName("Muted")
        self.macro_note.setWordWrap(True)
        layout.addWidget(self.macro_note)

        links_row = QHBoxLayout()
        self.github_button = QPushButton(tr(self.data["language"], "github"))
        self.instagram_button = QPushButton(tr(self.data["language"], "instagram"))
        self.github_button.clicked.connect(lambda: self._open_external_link("https://github.com/soka575-wawa/WAWIctrl"))
        self.instagram_button.clicked.connect(lambda: self._open_external_link("https://www.instagram.com/_soka575_/"))
        links_row.addWidget(self.github_button)
        links_row.addWidget(self.instagram_button)
        layout.addLayout(links_row)

        self.reset_button = QPushButton(tr(self.data["language"], "reset_settings"))
        self.reset_button.clicked.connect(self._reset_settings)
        layout.addWidget(self.reset_button)
        return page

    def _rebuild_mapping_table(self) -> None:
        if not hasattr(self, "mapping_table"):
            return
        self.mapping_table.clearContents()
        self._mapping_edits.clear()
        self._macro_edits.clear()
        mapping = self.data["keyboard_mapping"]
        macros = self.data["macro_mapping"]
        controls = list(mapping.items()) + list(macros.items())
        new3ds_active = bool(
            self.data.get("mode") == "keyboard"
            and self._latest_packet is not None
            and self._latest_packet.protocol_version >= 5
            and self._latest_packet.new3ds_inputs_enabled
        )
        new3ds_controls = {
            "ZL", "ZR", "CSTICK_UP", "CSTICK_DOWN",
            "CSTICK_LEFT", "CSTICK_RIGHT",
        }
        controls = [
            (key, value) for key, value in controls
            if key not in new3ds_controls or new3ds_active
        ]
        self.mapping_table.setRowCount(len(controls))
        for row, (control, value) in enumerate(controls):
            item = QTableWidgetItem(control)
            item.setFlags(item.flags() & ~Qt.ItemIsEditable)
            self.mapping_table.setItem(row, 0, item)
            edit = QLineEdit(str(value))
            edit.setPlaceholderText("NONE")
            edit.setClearButtonEnabled(True)
            edit.setMinimumHeight(36)
            edit.setMinimumWidth(150)
            edit.editingFinished.connect(self._save_mapping_edits)
            self.mapping_table.setCellWidget(row, 1, edit)
            self.mapping_table.setRowHeight(row, 44)
            if control.startswith("M"):
                self._macro_edits[control] = edit
            else:
                self._mapping_edits[control] = edit
        self.mapping_table.resizeRowsToContents()

    def _save_mapping_edits(self) -> None:
        self.data["keyboard_mapping"] = {
            key: edit.text().strip().upper() or "NONE"
            for key, edit in self._mapping_edits.items()
        }
        self.data["macro_mapping"] = {
            key: edit.text().strip().upper() or "NONE"
            for key, edit in self._macro_edits.items()
        }
        self.store.save()
        if self.receiver.running and self.data["mode"] == "keyboard":
            self._refresh_backend(force=True)

    def _select_page(self, index: int) -> None:
        self.pages.setCurrentIndex(index)
        for i, button in enumerate(self.nav_buttons):
            button.setChecked(i == index)

    def _apply_theme(self) -> None:
        palette = PALETTES[self.data["theme"]]
        bg, surface, muted, active, accent = (
            palette["background"], palette["card"], palette["muted"],
            palette["active"], palette["accent"],
        )
        self.setStyleSheet(f"""
            QWidget {{
                color: #f2f4f8;
                font-family: "Inter", "Segoe UI", sans-serif; font-size: 13px;
            }}
            QMainWindow, QWidget#AppRoot, QStackedWidget {{
                background-color: {bg};
            }}
            QFrame#Sidebar, QFrame#Header, QFrame#Card {{
                background: {surface}; border: 1px solid rgba(255,255,255,0.055);
                border-radius: 15px;
            }}
            QLabel#Brand {{ font-size: 21px; font-weight: 800; letter-spacing: 1px; }}
            QLabel#BrandSub {{ color: {accent}; font-size: 10px; font-weight: 800; letter-spacing: 2px; }}
            QLabel#PageTitle {{ font-size: 19px; font-weight: 800; }}
            QLabel#SectionTitle {{ font-size: 20px; font-weight: 800; }}
            QLabel#CardHeading {{ color: {accent}; font-size: 11px; font-weight: 800; letter-spacing: 1px; }}
            QLabel#Muted {{ color: {muted}; }}
            QLabel#StatusPill {{
                background: rgba(255,255,255,0.08); color: {active};
                border: 1px solid rgba(255,255,255,0.07); border-radius: 10px;
                padding: 7px 11px; font-size: 10px; font-weight: 800;
            }}
            QLabel#ConnectionStatus {{ font-size: 18px; font-weight: 800; }}
            QLabel#StatValue {{ font-size: 23px; font-weight: 800; }}
            QLabel#AxisValue, QLabel#DiagnosticText {{
                color: #f2f4f8; font-family: "JetBrains Mono", "Consolas", monospace;
                font-size: 13px; line-height: 1.35;
            }}
            QLabel#InputTile {{
                background: {surface}; border: 1px solid rgba(255,255,255,0.08);
                border-radius: 11px; padding: 8px; font-weight: 800;
                color: {muted};
            }}
            QPushButton {{
                background: {surface}; color: #f2f4f8; border: 1px solid rgba(255,255,255,0.1);
                border-radius: 10px; padding: 9px 14px; font-weight: 700;
            }}
            QPushButton:hover {{ border-color: {accent}; }}
            QPushButton:checked, QPushButton#PrimaryButton {{
                background: {accent}; color: {bg}; border-color: {accent};
            }}
            QPushButton#NavButton {{
                text-align: left; padding: 12px 13px; background: transparent;
                border: 0; color: {muted}; font-weight: 700;
            }}
            QPushButton#NavButton:checked {{ background: {bg}; color: {accent}; border-radius: 10px; }}
            QLineEdit, QComboBox, QSpinBox, QTableWidget {{
                background: {bg}; color: #f2f4f8; border: 1px solid rgba(255,255,255,0.12);
                border-radius: 8px; padding: 7px;
                selection-background-color: {accent}; selection-color: {bg};
            }}
            QComboBox QAbstractItemView {{ background: {surface}; color: #f2f4f8; selection-background-color: {accent}; }}
            QHeaderView::section {{
                background: {surface}; color: {muted}; border: 0; padding: 7px;
                font-size: 10px; font-weight: 800;
            }}
            QTableWidget {{ gridline-color: rgba(255,255,255,0.06); }}
            QSlider {{ min-height: 30px; }}
            QSlider::groove:horizontal {{
                height: 6px; background: {muted}; border: 1px solid rgba(255,255,255,0.24);
                border-radius: 3px;
            }}
            QSlider::sub-page:horizontal {{ background: {accent}; border-radius: 3px; }}
            QSlider::add-page:horizontal {{ background: {surface}; border-radius: 3px; }}
            QSlider::handle:horizontal {{
                background: {accent}; border: 2px solid #f2f4f8;
                width: 16px; height: 16px; margin: -7px 0; border-radius: 9px;
            }}
            QSpinBox {{ min-height: 22px; font-weight: 700; }}
            QScrollBar:vertical {{ background: {bg}; width: 10px; }}
            QScrollBar::handle:vertical {{ background: {surface}; min-height: 20px; border-radius: 5px; }}
        """)
        self._refresh_input_tiles()

    def _language_changed(self) -> None:
        self.data["language"] = self.language_combo.currentData()
        self.store.save()
        self._refresh_language()

    def _refresh_language(self) -> None:
        language = self.data["language"]
        for index, key in enumerate(self.page_names):
            self.nav_buttons[index].setText(tr(language, key))
        self.setWindowTitle(tr(language, "app_title"))
        self.header_subtitle.setText(tr(language, "subtitle"))
        self.port_label.setText(tr(language, "port"))
        self.ip_card.layout().itemAt(0).widget().setText(tr(language, "network_ip"))
        self.reset_button.setText(tr(language, "reset_settings"))
        self.github_button.setText(tr(language, "github"))
        self.instagram_button.setText(tr(language, "instagram"))
        self.network_hint.setText(
            f"{tr(language, 'ip_hint')}  {tr(language, 'port')}: {self.port_spin.value()} · "
            f"IP: {self._selected_bind_address()}" if self._network_interfaces
            else tr(language, "no_ip")
        )
        self.receiver_button.setText(tr(language, "stop" if self.receiver.running else "start"))
        snap = self.diagnostics.snapshot()
        self.connection_status.setText(
            tr(language, "connected" if snap["connected"] else
               "waiting" if self.receiver.running and snap["listening"] else
               "recovering" if self.receiver.running else "stopped")
        )
        self.connection_card.layout().itemAt(0).widget().setText(tr(language, "network"))
        self.gamepad_note.setText(tr(language, "gamepad_note"))
        self.install_driver_button.setText(tr(language, "install_driver"))
        self.input_card.layout().itemAt(0).widget().setText(tr(language, "buttons"))
        self._refresh_new3ds_monitor()
        self.circle_card.layout().itemAt(0).widget().setText(tr(language, "circle"))
        self.right_card.layout().itemAt(0).widget().setText(tr(language, "right_stick"))
        self.touch_card.layout().itemAt(0).widget().setText(tr(language, "touch"))
        self.touch_value.setText(
            tr(language, "no_touch") if not self._latest_packet or not self._latest_packet.touching
            else f"{tr(language, 'touching')} · X: {self._latest_packet.touch_x}  Y: {self._latest_packet.touch_y}"
        )
        self.profile_title.setText(tr(language, "profiles_title"))
        self.profile_desc.setText(tr(language, "profile_desc"))
        for slot, (label, save_button, load_button) in enumerate(self.profile_cards, start=1):
            saved = bool(self.data["profiles"].get(str(slot)))
            label.setText(
                (f"Perfil {slot}" if language == "es" else f"Profile {slot}")
                + ((" · guardado" if language == "es" else " · saved") if saved else "")
            )
            save_button.setText(tr(language, "save"))
            load_button.setText(tr(language, "load"))
        self.diagnostic_intro.setText(tr(language, "diagnostic_intro"))
        self.copy_button.setText(tr(language, "report"))
        self.privacy_note.setText(tr(language, "privacy"))
        self.language_form_label.setText(tr(language, "language"))
        self.theme_form_label.setText(tr(language, "theme"))
        self.mode_form_label.setText(tr(language, "mode"))
        self.motion_enabled_checkbox.setText(
            "Controles por movimiento" if language == "es" else "Motion controls"
        )
        self.motion_configure_button.setText(
            ("Ocultar ajustes" if language == "es" else "Hide settings")
            if hasattr(self, "motion_config_panel") and self.motion_config_panel.isVisible()
            else ("Configurar" if language == "es" else "Configure")
        )
        self.gamepad_type_form_label.setText(tr(language, "controller_type"))
        self.invert_stick_x_checkbox.setText(tr(language, "invert_stick_x"))
        self.invert_stick_y_checkbox.setText(tr(language, "invert_stick_y"))
        self.invert_dpad_x_checkbox.setText(tr(language, "invert_dpad_x"))
        self.invert_dpad_y_checkbox.setText(tr(language, "invert_dpad_y"))
        self.tutorial_button.setText(tr(language, "tutorial"))
        self.additional_tutorial_button.setText(tr(language, "more_guides"))
        self.deadzone_form_label.setText(tr(language, "deadzone"))
        self.sensitivity_form_label.setText(tr(language, "sensitivity"))
        self.right_deadzone_form_label.setText(tr(language, "right_deadzone"))
        self.right_sensitivity_form_label.setText(tr(language, "right_sensitivity"))
        self.touchpad_sensitivity_form_label.setText(tr(language, "touchpad_sensitivity"))
        self.auto_start_checkbox.setText(tr(language, "auto_start"))
        self.mode_combo.blockSignals(True)
        self.mode_combo.setItemText(0, tr(language, "gamepad"))
        self.mode_combo.setItemText(1, tr(language, "keyboard"))
        self.mode_combo.blockSignals(False)
        self.gamepad_type_combo.blockSignals(True)
        self.gamepad_type_combo.setItemText(0, tr(language, "controller_playstation"))
        self.gamepad_type_combo.setItemText(1, tr(language, "controller_xbox"))
        self.gamepad_type_combo.setCurrentIndex(
            0 if self.data["gamepad_type"] == "playstation" else 1
        )
        self.gamepad_type_combo.setEnabled(self.data["mode"] == "gamepad")
        self.gamepad_type_combo.blockSignals(False)
        for index, (es_name, en_name) in enumerate(self._palette_names.values()):
            self.theme_combo.setItemText(index, es_name if language == "es" else en_name)
        self.theme_combo.blockSignals(True)
        self.theme_combo.setCurrentIndex(list(self._palette_names).index(self.data["theme"]))
        self.theme_combo.blockSignals(False)
        for key, label in self.stat_title_labels.items():
            label.setText(tr(language, key))
        self.mapping_table.setHorizontalHeaderLabels([
            tr(language, "control"), tr(language, "key")
        ])
        self.mapping_hint.setText(tr(language, "mapping_hint"))
        self.macro_note.setText(tr(language, "macro_note"))
        self._rebuild_mapping_table()
        self._refresh_network_interfaces()
        self._apply_theme()
        self._refresh_live_status()

    def _show_additional_tutorials(self) -> None:
        language = self.data.get("language", "es")
        topic_keys = [
            "guide_gamepad", "guide_keyboard", "guide_profiles",
            "guide_macros", "guide_sticks", "guide_diagnostics", "guide_motion",
        ]
        labels = [tr(language, key) for key in topic_keys]
        dialog = QDialog(self)
        dialog.setWindowTitle(
            "WAWIctrl · " + ("Guias adicionales" if language == "es" else "Additional guides")
        )
        dialog.resize(440, 320)
        dialog_layout = QVBoxLayout(dialog)
        prompt = QLabel(
            "Selecciona una guia para ver sus instrucciones:"
            if language == "es" else "Select a guide to read its instructions:"
        )
        dialog_layout.addWidget(prompt)
        topic_list = QListWidget(dialog)
        topic_list.addItems(labels)
        topic_list.setSelectionMode(QAbstractItemView.SingleSelection)
        topic_list.setCurrentRow(0)
        dialog_layout.addWidget(topic_list, 1)
        buttons = QDialogButtonBox(
            QDialogButtonBox.Ok | QDialogButtonBox.Cancel, dialog
        )
        buttons.button(QDialogButtonBox.Ok).setText(
            "Abrir" if language == "es" else "Open"
        )
        buttons.button(QDialogButtonBox.Cancel).setText(
            "Cerrar" if language == "es" else "Cancel"
        )
        buttons.accepted.connect(dialog.accept)
        buttons.rejected.connect(dialog.reject)
        topic_list.itemDoubleClicked.connect(lambda _item: dialog.accept())
        dialog_layout.addWidget(buttons)
        if dialog.exec() != QDialog.Accepted:
            return
        index = topic_list.currentRow()
        if index < 0:
            return
        if index == 6:
            self._show_motion_guide()
            return
        contents = [
            (
                "El modo Mando virtual crea un dispositivo XInput. En Windows necesita ViGEmBus, que puedes instalar desde la pagina Conexion; acepta el aviso de administrador y reinicia WAWIctrl cuando termine. En Linux crea un dispositivo virtual mediante /dev/uinput: configura los permisos del dispositivo y vuelve a iniciar sesion; no ejecutes la aplicacion como root."
                if language == "es" else
                "Virtual Gamepad creates an XInput device. On Windows it requires ViGEmBus, available from the Connection page; approve the administrator prompt and restart WAWIctrl afterwards. On Linux it creates a virtual device through /dev/uinput: configure device permissions and log in again; do not run the application as root."
            ),
            (
                "Selecciona Teclado como modo de salida. En Asignacion de teclas puedes asociar cada boton a una tecla o combinacion, por ejemplo CTRL+ALT+1. Usa NONE para desactivar un control. Las pulsaciones se mantienen mientras el control esta activo y se liberan al soltarlo o detener el receptor."
                if language == "es" else
                "Select Keyboard as the output mode. In Key Mapping, assign each control a key or combination, such as CTRL+ALT+1. Use NONE to disable a control. Key-down events remain active while the control is pressed and are released when it is released or the receiver stops."
            ),
            (
                "Hay tres perfiles. Usa Guardar para conservar las asignaciones de teclado, las combinaciones de macros y los ajustes independientes de ambos sticks. Usa Cargar al cambiar de juego. Si creas un perfil nuevo, guardalo antes de cambiar cualquier asignacion."
                if language == "es" else
                "There are three profiles. Use Save to preserve keyboard mappings, macro shortcuts and the independent tuning of both sticks. Use Load when switching games. Save a new profile before changing any mappings."
            ),
            (
                "M1-M4 llegan desde la 3DS como indicadores separados. En Desktop puedes asociar una combinacion adicional de teclado a cada macro. La combinacion se activa mientras la macro esta pulsada y se libera al soltarla."
                if language == "es" else
                "M1-M4 arrive from the 3DS as separate flags. Desktop lets you assign an additional keyboard shortcut to each macro. The shortcut is held while the macro is pressed and released when it is released."
            ),
            (
                "La zona muerta descarta movimientos pequenos alrededor del centro; aumentala si el stick deriva. La sensibilidad escala la respuesta despues de la zona muerta. El Circle Pad y el stick derecho tienen controles separados. Los cambios se aplican inmediatamente y se guardan en Ajustes y perfiles."
                if language == "es" else
                "Dead zone ignores small movements around the center; increase it if a stick drifts. Sensitivity scales the response after the dead zone. Circle Pad and right stick have separate controls. Changes apply immediately and are stored in Settings and profiles."
            ),
            (
                "Conecta PC y 3DS a la misma red, introduce en la 3DS la IP que muestra Conexion y permite el puerto UDP en el firewall. Diagnostico muestra paquetes, secuencias, ACK, intervalo, jitter y estado del backend. Si no hay entradas, revisa la IP, el puerto, el firewall y el aislamiento del hotspot."
                if language == "es" else
                "Connect the PC and 3DS to the same network, enter the IP shown on the Connection page in the 3DS, and allow the UDP port through the firewall. Diagnostics shows packets, sequences, ACKs, interval, jitter and backend state. If no input arrives, check the IP, port, firewall and hotspot isolation."
            ),
            (
                "Activa Controles por movimiento y abre Configurar. Primero calibra el giroscopio: deja la 3DS inmovil mientras el receptor promedia 64 muestras y calcula el sesgo del sensor. RAW son las lecturas enteras originales enviadas por la 3DS; no son grados ni una posicion de pantalla. X, Y y Z son los tres ejes fisicos del sensor. El giroscopio mide velocidad angular (cuanto y que tan rapido gira cada eje); por eso responde mientras giras y necesita calibracion para quitar el pequeno sesgo en reposo. El acelerometro mide aceleracion, incluida la gravedad. ROLL es la inclinacion lateral alrededor del eje longitudinal; PITCH es la inclinacion hacia delante/atras; YAW es el giro horizontal como una brujula. Con solo acelerometro no se puede conocer YAW absoluto: para eso haria falta una referencia magnetica. Centrar inclinacion guarda ROLL/PITCH actuales como posicion neutra. Salidas: joystick mueve un stick virtual, cruceta mantiene direcciones y raton envia desplazamiento relativo del puntero, sin clic ni contacto tactil. Para arrastrar un dedo por la pantalla de Android se usa la salida tactil independiente con permiso de Accesibilidad. Sensibilidad amplifica la respuesta (25-400 %); zona muerta descarta ruido alrededor del centro (0-50 %); umbral determina cuando se activa una direccion (20-90 %). X/Y del giroscopio eligen componentes X/Y/Z; inclinacion elige ROLL/PITCH; Invertir cambia el sentido. El C-Stick y ZL/ZR de New 3DS tienen asignaciones de teclado separadas cuando la fuente esta activada en la consola."
                if language == "es" else
                "Enable Motion controls and open Configure. Calibrate the gyroscope first: keep the 3DS still while the receiver averages 64 samples and estimates sensor bias. RAW means the original integer readings sent by the 3DS; they are not degrees or screen coordinates. X, Y and Z are the sensor's three physical axes. The gyroscope measures angular velocity (how fast each axis rotates), so it responds while you turn and needs calibration to remove its small resting bias. The accelerometer measures acceleration, including gravity. ROLL is side-to-side tilt around the device's length; PITCH is forward/backward tilt; YAW is horizontal heading like a compass. An accelerometer alone cannot determine absolute YAW; that requires a magnetic reference. Recenter tilt stores the current ROLL/PITCH as neutral. Outputs: joystick moves a virtual stick, D-pad holds directions and mouse sends relative pointer movement, without a click or touchscreen contact. To drag a finger on Android, use the separate Accessibility touch output. Sensitivity amplifies response (25-400 %); dead zone filters noise around center (0-50 %); direction threshold controls when a direction activates (20-90 %). Gyroscope axes select X/Y/Z; tilt axes select ROLL/PITCH; Invert reverses direction. New 3DS C-Stick and ZL/ZR have separate keyboard mappings when that input source is enabled on the console."
            ),
        ]
        box = QMessageBox(self)
        box.setWindowTitle("WAWIctrl · " + ("Guia" if language == "es" else "Guide"))
        box.setText(labels[index])
        box.setInformativeText(contents[index])
        box.setIcon(QMessageBox.Information)
        box.setStandardButtons(QMessageBox.Ok)
        box.button(QMessageBox.Ok).setText("Cerrar" if language == "es" else "Close")
        box.exec()

    def _show_first_run_tutorial(self) -> None:
        if self.data.get("tutorial_completed", False):
            return
        # Mark it as shown before opening the first-run flow. Closing any page
        # must not trigger the same automatic tutorial on the next launch.
        self.data["tutorial_completed"] = True
        self.store.save()
        self._show_tutorial(first_run=True)

    def _show_motion_guide(self) -> None:
        es = self.data.get("language", "es") == "es"
        pages = (
            [
                ("1/4 · Datos RAW y sensores",
                 "RAW son las cuentas numéricas originales que entrega el sensor antes de convertirlas a unidades físicas. No son grados, píxeles ni una posición de pantalla. X, Y y Z son los tres ejes físicos del sensor, no los ejes de la pantalla. El acelerómetro mide aceleración; cuando la consola está quieta también detecta la gravedad y permite deducir cómo está inclinada. El giroscopio mide velocidad angular: cuánto y con qué rapidez gira la consola en cada eje. No mide directamente el ángulo. Por eso responde bien a los giros, pero acumula error si se integra durante mucho tiempo. La calibración promedia 64 muestras con la 3DS inmóvil y estima el sesgo: una lectura pequeña que el giroscopio puede producir aunque no se esté moviendo. Ese sesgo se resta de las muestras posteriores."),
                ("2/4 · ROLL, PITCH, YAW y centrar",
                 "ROLL es la inclinación lateral, como inclinar la consola hacia un hombro. PITCH es la inclinación hacia delante o hacia atrás, como mirar hacia abajo o levantar la parte frontal. YAW es el giro de rumbo sobre el plano horizontal, como girar una brújula. El acelerómetro puede estimar ROLL y PITCH usando la gravedad, pero no puede conocer el YAW absoluto: al girar horizontalmente, la gravedad no cambia de dirección. Para medir rumbo absoluto haría falta otra referencia, por ejemplo un magnetómetro. «Centrar inclinación» guarda la orientación actual como posición neutra; úsalo con la consola colocada como quieres que sea el centro. No calibra el giroscopio ni corrige su sesgo: son operaciones distintas."),
                ("3/4 · Modos, ejes y salidas",
                 "Modo Giroscopio: el giro de la consola produce movimiento relativo; deja de mover cuando dejas de girar. Modo Inclinación: la inclinación respecto a la gravedad determina la posición del stick; al volver a la orientación neutra, la salida vuelve al centro. Ejes X/Y del giroscopio eligen qué componente física alimenta el eje horizontal y el vertical de salida. ROLL/PITCH eligen qué inclinaciones controlan esos ejes. «Invertir» cambia el signo si el movimiento sale al revés. «Joystick de destino» decide si se mueve el stick izquierdo o el derecho. La salida Joystick envía ejes analógicos; Cruceta convierte el movimiento en direcciones digitales al superar el umbral; Ratón envía desplazamiento relativo del puntero. El ratón no hace clic y no simula un dedo. El toque táctil continuo es otra salida de Android y requiere el permiso de Accesibilidad."),
                ("4/4 · Sensibilidad, zona muerta y umbrales",
                 "Sensibilidad (25–400 %) multiplica la respuesta: más porcentaje significa más desplazamiento con el mismo movimiento físico. Zona muerta (0–50 %) elimina lecturas pequeñas cerca del centro para evitar deriva o vibración; una zona demasiado alta hace que los movimientos suaves no se registren. Umbral de direcciones (20–90 %) decide cuánta inclinación o giro se necesita antes de activar una dirección de la cruceta o Key Mapper; un umbral alto evita diagonales involuntarias, pero exige mover más la consola. Sensibilidad del ratón (25–400 %) escala el desplazamiento relativo. En Android, esa misma escala se usa para el toque continuo. El punto de contacto es solo un marcador visual opcional: mostrarlo u ocultarlo no cambia el gesto enviado. Calibra primero, ajusta una opción a la vez y prueba con movimientos pequeños antes de subir la sensibilidad."),
            ]
            if es else
            [
                ("1/4 · RAW data and sensors",
                 "RAW means the sensor's original numeric counts before conversion into physical units. They are not degrees, pixels or screen coordinates. X, Y and Z are the sensor's three physical axes, not screen axes. The accelerometer measures acceleration; while the console is still, it also detects gravity and lets the receiver estimate tilt. The gyroscope measures angular velocity: how much and how quickly the console rotates on each axis. It does not directly measure angle. It responds well to rotation, but integrating it over time accumulates drift. Calibration averages 64 samples while the 3DS is still and estimates bias: a small reading the gyroscope may produce even when it is not moving. That bias is subtracted from subsequent samples."),
                ("2/4 · ROLL, PITCH, YAW and recentering",
                 "ROLL is side-to-side tilt, as if leaning the console toward one shoulder. PITCH is forward/backward tilt, as if looking down or raising the front edge. YAW is horizontal heading rotation, like turning a compass. An accelerometer can estimate ROLL and PITCH from gravity, but cannot determine absolute YAW: gravity does not change direction when the console turns horizontally. Absolute heading needs another reference, such as a magnetometer. «Recenter tilt» stores the current orientation as neutral; place the console in the desired resting position first. This does not calibrate the gyroscope or remove its bias: those are separate operations."),
                ("3/4 · Modes, axes and outputs",
                 "Gyroscope mode: rotation produces relative movement; output stops when you stop rotating. Tilt mode: orientation relative to gravity determines the stick position; returning to neutral recenters the output. Gyroscope X/Y axes choose which physical component drives the horizontal and vertical output axes. ROLL/PITCH choose which tilt angles drive those axes. «Invert» reverses an axis when movement goes the wrong way. «Target stick» selects the left or right stick. Joystick output sends analog axes; D-pad converts motion into digital directions after the threshold is crossed; Mouse sends relative pointer movement. Mouse does not click or simulate a finger. Continuous touchscreen touch is a separate Android output and requires the Accessibility permission."),
                ("4/4 · Sensitivity, dead zone and thresholds",
                 "Sensitivity (25–400%) multiplies response: a higher percentage means more movement for the same physical motion. Dead zone (0–50%) ignores small readings near center to prevent drift or vibration; a value that is too high hides gentle movements. Direction threshold (20–90%) decides how much tilt or rotation is required before a D-pad direction or Key Mapper action activates; a high threshold prevents accidental diagonals but requires more movement. Mouse sensitivity (25–400%) scales relative pointer movement. On Android, the same scale is used for continuous touch. The touch marker is an optional visual dot only: showing or hiding it does not change the gesture. Calibrate first, change one setting at a time, and test small movements before raising sensitivity."),
            ]
        )
        dialog = QDialog(self)
        dialog.setWindowTitle("WAWIctrl · " + ("Controles por movimiento" if es else "Motion controls"))
        dialog.resize(650, 560)
        layout = QVBoxLayout(dialog)
        title = QLabel()
        title.setObjectName("CardHeading")
        layout.addWidget(title)
        scroll = QScrollArea(dialog)
        scroll.setWidgetResizable(True)
        content = QLabel()
        content.setWordWrap(True)
        content.setAlignment(Qt.AlignTop | Qt.AlignLeft)
        content.setTextInteractionFlags(Qt.TextSelectableByMouse)
        content.setMargin(12)
        scroll.setWidget(content)
        layout.addWidget(scroll, 1)
        row = QHBoxLayout()
        previous = QPushButton("Anterior" if es else "Previous")
        close = QPushButton("Cerrar" if es else "Close")
        following = QPushButton("Siguiente" if es else "Next")
        row.addWidget(previous)
        row.addStretch(1)
        row.addWidget(close)
        row.addWidget(following)
        layout.addLayout(row)
        index = 0

        def render() -> None:
            title.setText(pages[index][0])
            content.setText(pages[index][1])
            previous.setEnabled(index > 0)
            following.setText(("Finalizar" if es else "Finish") if index == len(pages) - 1 else ("Siguiente" if es else "Next"))

        def go_previous() -> None:
            nonlocal index
            index = max(0, index - 1)
            render()

        def go_next() -> None:
            nonlocal index
            if index >= len(pages) - 1:
                dialog.accept()
                return
            index += 1
            render()

        previous.clicked.connect(go_previous)
        following.clicked.connect(go_next)
        close.clicked.connect(dialog.reject)
        render()
        dialog.exec()

    def _show_tutorial(self, first_run: bool = False) -> None:
        language = self.data.get("language", "es")
        windows = sys.platform == "win32"
        platform_requirement = (
            "En Windows, el modo Mando virtual necesita ViGEmBus. Instálalo desde el botón de la página Conexión; acepta UAC y reinicia WAWIctrl. El modo Teclado no necesita ese controlador."
            if language == "es" and windows else
            "En Linux, el modo Mando virtual y el modo Teclado necesitan permisos de acceso a /dev/uinput. Configura el grupo uinput y vuelve a iniciar sesión. No ejecutes el programa como root."
            if language == "es" else
            "On Windows, virtual gamepad mode requires ViGEmBus. Install it from the Connection page; approve UAC and restart WAWIctrl. Keyboard mode does not need this driver."
            if windows else
            "On Linux, virtual gamepad and keyboard modes need access to /dev/uinput. Configure the uinput group and log in again. Do not run the app as root."
        )
        pages = [
            (
                "Conexión" if language == "es" else "Connection",
                "El PC ejecuta el receptor UDP. Conecta PC y 3DS a la misma red, selecciona la interfaz LAN, permite UDP 4950 en el firewall y escribe la IP mostrada en la 3DS. El puerto predeterminado es 4950."
                if language == "es" else
                "The PC runs the UDP receiver. Connect the PC and 3DS to the same network, select the LAN interface, allow UDP 4950 through the firewall and enter the displayed IP on the 3DS. The default port is 4950."
            ),
            (
                "Entradas y modos" if language == "es" else "Inputs and modes",
                "La página Entradas muestra botones, Circle Pad, stick derecho, gatillos y telemetría táctil. Gamepad crea un mando virtual; Teclado envía pulsaciones globales según las asignaciones y macros. L2/R2 analógico transmite presión y digital transmite pulsado/liberado."
                if language == "es" else
                "The Inputs page displays buttons, Circle Pad, right stick, triggers and touch telemetry. Gamepad creates a virtual controller; Keyboard sends global key presses using mappings and macros. Analog L2/R2 send pressure; digital mode sends pressed/released state."
            ),
            (
                "Perfiles" if language == "es" else "Profiles",
                "Guarda o carga perfiles para distintos juegos. Cada perfil conserva asignaciones de teclado, macros y ajuste de sticks. Los cambios se guardan en la carpeta de configuración del usuario."
                if language == "es" else
                "Save or load profiles for different games. Each profile stores keyboard mappings, macros and stick tuning. Settings are saved in the current user's configuration folder."
            ),
            (
                "Ajustes y diagnóstico" if language == "es" else "Settings and diagnostics",
                "En Ajustes puedes cambiar idioma, tema, puerto, asignaciones y zona muerta/sensibilidad de ambos sticks de forma independiente. Diagnóstico muestra el estado UDP, paquetes, secuencias, ACK, jitter y backend; el informe copiado omite IP y MAC. En Ajustes también puedes abrir Más guías para consultar explicaciones detalladas de las funciones."
                if language == "es" else
                "Settings lets you change language, theme, port, mappings and independent dead-zone/sensitivity for both sticks. Diagnostics shows UDP state, packets, sequences, ACKs, jitter and backend status; copied reports omit IP and MAC. Settings also includes More Guides for deeper explanations of the app's features."
            ),
            ("Requisitos de plataforma" if language == "es" else "Platform requirements", platform_requirement),
        ]
        completed = True
        for index, (title, body) in enumerate(pages):
            box = QMessageBox(self)
            box.setWindowTitle("WAWIctrl Desktop · " + ("Tutorial" if language == "es" else "Tutorial"))
            box.setText(f"{index + 1}/{len(pages)} · {title}")
            box.setInformativeText(body)
            box.setIcon(QMessageBox.Information)
            box.setStandardButtons(QMessageBox.Ok | QMessageBox.Cancel)
            box.button(QMessageBox.Ok).setText(
                ("Finalizar" if language == "es" else "Finish")
                if index == len(pages) - 1 else
                ("Siguiente" if language == "es" else "Next")
            )
            box.button(QMessageBox.Cancel).setText("Cerrar" if language == "es" else "Close")
            if box.exec() != QMessageBox.Ok:
                completed = False
                break
        if first_run and completed:
            self.data["tutorial_completed"] = True
            self.store.save()

    def _theme_changed(self, theme: str) -> None:
        chosen = self.theme_combo.currentText()
        english_names = {"Violet": "Violeta", "Blue": "Azul", "Emerald": "Esmeralda", "Amber": "Ámbar", "Pink": "Rosa"}
        self.data["theme"] = english_names.get(chosen, chosen)
        self.store.save()
        self._apply_theme()
        self._refresh_input_tiles()

    def _autostart_changed(self, enabled: bool) -> None:
        self.data["autostart"] = bool(enabled)
        self.store.save()

    def _axis_inversion_changed(self, key: str, enabled: bool) -> None:
        if key not in ("invert_stick_x", "invert_stick_y", "invert_dpad_x", "invert_dpad_y"):
            return
        self.data[key] = bool(enabled)
        self.store.save()

    def _mode_changed(self) -> None:
        self.data["mode"] = self.mode_combo.currentData()
        self.gamepad_type_combo.setEnabled(self.data["mode"] == "gamepad")
        self._rebuild_mapping_table()
        self.store.save()
        self.diagnostics.set_mode(self.data["mode"])
        self._refresh_backend()
        self.backend_status.setText(self.diagnostics.snapshot()["backend_status"])

    def _controller_type_changed(self) -> None:
        self.data["gamepad_type"] = self.gamepad_type_combo.currentData()
        self.store.save()
        self._refresh_backend()
        self.backend_status.setText(self.diagnostics.snapshot()["backend_status"])

    def _tuning_changed(self, key: str, value: int, source: str = "slider") -> None:
        """Preview tuning immediately without recreating the active virtual device."""
        value = int(value)
        self.data[key] = value
        widgets = {
            "deadzone": (self.deadzone_slider, self.deadzone_value),
            "sensitivity": (self.sensitivity_slider, self.sensitivity_value),
            "right_deadzone": (self.right_deadzone_slider, self.right_deadzone_value),
            "right_sensitivity": (self.right_sensitivity_slider, self.right_sensitivity_value),
            "touchpad_sensitivity": (self.touchpad_sensitivity_slider, self.touchpad_sensitivity_value),
        }
        slider, number = widgets[key]
        target = number if source == "slider" else slider
        target.blockSignals(True)
        target.setValue(value)
        target.blockSignals(False)

        self._apply_tuning_to_backend()
        # Avoid disk I/O on every mouse-move event. The timer is restarted by
        # each change; slider release and completed numeric edits save at once.
        self._tuning_save_timer.start()

    def _apply_tuning_to_backend(self) -> None:
        """Update the existing gamepad backend in place on Linux and Windows."""
        with self._backend_lock:
            if self.data["mode"] == "gamepad" and self._backend is not None:
                self._backend.deadzone = int(self.data["deadzone"])
                self._backend.sensitivity = int(self.data["sensitivity"])
                self._backend.right_deadzone = int(self.data["right_deadzone"])
                self._backend.right_sensitivity = int(self.data["right_sensitivity"])
            if self._mouse_backend is not None:
                self._mouse_backend.set_sensitivity(int(self.data["touchpad_sensitivity"]))

    def _save_tuning_settings(self) -> None:
        self._tuning_save_timer.stop()
        self.store.save()

    def _motion_enabled_changed(self, enabled: bool) -> None:
        self.data["motion_enabled"] = bool(enabled)
        self._motion_engine.clear_output_state()
        self._latest_motion_frame = MotionFrame()
        self._last_motion_received_at = 0.0
        self.store.save()
        self._refresh_backend(force=True)

    def _display_motion_calibration(self, kind: str) -> None:
        language = self.data.get("language", "es")
        if kind == "gyro":
            message = "Giroscopio calibrado correctamente." if language == "es" else "Gyroscope calibrated successfully."
        else:
            message = "Inclinación centrada correctamente." if language == "es" else "Tilt reference centered successfully."
        self.statusBar().showMessage(message, 5000)
        self.diagnostics.event(message)

    def _show_motion_controls_dialog(self) -> None:
        """Toggle the embedded motion settings panel; no modal popup is used."""
        if self.motion_config_panel.isVisible():
            self.motion_config_panel.setVisible(False)
            self.motion_configure_button.setText(
                "Configurar" if self.data["language"] == "es" else "Configure"
            )
            return
        if not self._motion_config_built:
            self._build_motion_controls_panel()
            self._motion_config_built = True
        self.motion_config_panel.setVisible(True)
        self.motion_configure_button.setText(
            "Ocultar ajustes" if self.data["language"] == "es" else "Hide settings"
        )

    def _build_motion_controls_panel(self) -> None:
        language = self.data.get("language", "es")
        es = language == "es"
        outer = self.motion_config_layout

        heading = QLabel(
            "CONTROLES POR MOVIMIENTO" if es else "MOTION CONTROLS"
        )
        heading.setObjectName("CardHeading")
        outer.addWidget(heading)
        intro = QLabel(
            "Los cambios se aplican mientras editas y se guardan automáticamente."
            if es else
            "Changes apply as you edit and are saved automatically."
        )
        intro.setObjectName("Muted")
        intro.setWordWrap(True)
        outer.addWidget(intro)

        calibration_box = QGroupBox("1 · Calibración" if es else "1 · Calibration")
        calibration_layout = QHBoxLayout(calibration_box)
        gyro_button = QPushButton("Calibrar giroscopio" if es else "Calibrate gyroscope")
        tilt_button = QPushButton("Centrar inclinación" if es else "Recenter tilt")
        calibration_layout.addWidget(gyro_button)
        calibration_layout.addWidget(tilt_button)
        outer.addWidget(calibration_box)

        instructions = QLabel(
            "Mantén la 3DS quieta durante la calibración del giroscopio. Se promedian 64 muestras."
            if es else
            "Keep the 3DS still during gyroscope calibration. The receiver averages 64 samples."
        )
        instructions.setObjectName("Muted")
        instructions.setWordWrap(True)
        outer.addWidget(instructions)
        gyro_button.clicked.connect(lambda: (
            self._motion_engine.begin_gyro_calibration(64),
            self.statusBar().showMessage(
                "Calibración del giroscopio iniciada…" if es else "Gyroscope calibration started…", 5000
            )
        ))

        def begin_tilt_recenter() -> None:
            immediate = self._motion_engine.recenter_tilt()
            message = (
                "Inclinación centrada correctamente." if immediate
                else "Centrado pendiente: espera la primera muestra válida."
            ) if es else (
                "Tilt reference centered successfully." if immediate
                else "Recenter pending: waiting for the first valid sample."
            )
            self.statusBar().showMessage(message, 5000)
        tilt_button.clicked.connect(begin_tilt_recenter)

        output_box = QGroupBox("2 · Salidas" if es else "2 · Outputs")
        output_layout = QVBoxLayout(output_box)
        gamepad = QCheckBox("Joystick virtual" if es else "Virtual joystick")
        gamepad.setChecked(bool(self.data.get("motion_gamepad", True)))
        dpad = QCheckBox("Cruceta del mando" if es else "Controller D-pad")
        dpad.setChecked(bool(self.data.get("motion_dpad", False)))
        mouse = QCheckBox("Ratón · desplazamiento relativo" if es else "Mouse · relative movement")
        mouse.setChecked(bool(self.data.get("motion_mouse", False)))
        for widget in (gamepad, dpad, mouse):
            output_layout.addWidget(widget)
        outer.addWidget(output_box)

        mode_box = QGroupBox("3 · Modo y destino" if es else "3 · Mode and target")
        mode_form = QFormLayout(mode_box)
        mode = QComboBox()
        mode.addItem("Giroscopio · velocidad angular" if es else "Gyroscope · angular velocity", "gyroscope")
        mode.addItem("Inclinación · gravedad (ROLL/PITCH)" if es else "Tilt · gravity (ROLL/PITCH)", "tilt")
        mode.setCurrentIndex(0 if self.data.get("motion_mode") == "gyroscope" else 1)
        mode_form.addRow("Modo" if es else "Mode", mode)
        target = QComboBox()
        target.addItem("Joystick derecho" if es else "Right stick", "right")
        target.addItem("Joystick izquierdo" if es else "Left stick", "left")
        target.setCurrentIndex(0 if self.data.get("motion_target_stick", "right") == "right" else 1)
        mode_form.addRow("Joystick de destino" if es else "Target stick", target)
        outer.addWidget(mode_box)

        axes_box = QGroupBox("4 · Ejes y orientación" if es else "4 · Axes and orientation")
        axes_form = QFormLayout(axes_box)

        def axis_combo(label: str, key: str, names: list[str], default: int):
            combo = QComboBox()
            for index, name in enumerate(names):
                combo.addItem(name, index)
            combo.setCurrentIndex(max(0, min(len(names) - 1, int(self.data.get(key, default)))))
            axes_form.addRow(label, combo)
            return combo

        gyro_x = axis_combo(
            "Eje horizontal del giroscopio" if es else "Gyroscope horizontal axis",
            "motion_x_axis", ["X", "Y", "Z"], 2
        )
        gyro_y = axis_combo(
            "Eje vertical del giroscopio" if es else "Gyroscope vertical axis",
            "motion_y_axis", ["X", "Y", "Z"], 1
        )
        tilt_x = axis_combo(
            "Eje horizontal de inclinación" if es else "Horizontal tilt axis",
            "motion_tilt_x_axis", ["ROLL", "PITCH"], 0
        )
        tilt_y = axis_combo(
            "Eje vertical de inclinación" if es else "Vertical tilt axis",
            "motion_tilt_y_axis", ["ROLL", "PITCH"], 1
        )
        invert_x = QCheckBox("Invertir eje horizontal" if es else "Invert horizontal axis")
        invert_x.setChecked(bool(self.data.get("motion_invert_x", False)))
        axes_form.addRow(invert_x)
        invert_y = QCheckBox("Invertir eje vertical" if es else "Invert vertical axis")
        invert_y.setChecked(bool(self.data.get("motion_invert_y", False)))
        axes_form.addRow(invert_y)
        disable_x = QCheckBox("Desactivar eje horizontal" if es else "Disable horizontal axis")
        disable_x.setChecked(bool(self.data.get("motion_disable_x", False)))
        axes_form.addRow(disable_x)
        disable_y = QCheckBox("Desactivar eje vertical" if es else "Disable vertical axis")
        disable_y.setChecked(bool(self.data.get("motion_disable_y", False)))
        axes_form.addRow(disable_y)
        outer.addWidget(axes_box)

        sensitivity_box = QGroupBox("5 · Sensibilidad y umbrales" if es else "5 · Sensitivity and thresholds")
        sensitivity_form = QFormLayout(sensitivity_box)

        def add_sensitivity(label: str, key: str, minimum: int, maximum: int):
            spin = QSpinBox()
            spin.setRange(minimum, maximum)
            spin.setSuffix(" %")
            spin.setValue(int(self.data.get(key, 100)))
            sensitivity_form.addRow(label, spin)
            return spin

        motion_sensitivity = add_sensitivity(
            "Sensibilidad del movimiento" if es else "Motion sensitivity",
            "motion_sensitivity", 25, 400
        )
        deadzone = add_sensitivity("Zona muerta" if es else "Dead zone", "motion_deadzone", 0, 50)
        threshold = add_sensitivity(
            "Umbral de direcciones" if es else "Direction threshold",
            "motion_button_threshold", 20, 90
        )
        mouse_sensitivity = add_sensitivity(
            "Sensibilidad del ratón" if es else "Mouse sensitivity",
            "motion_mouse_sensitivity", 25, 400
        )
        outer.addWidget(sensitivity_box)

        mouse_note = QLabel(
            "Importante: el ratón mueve el puntero de forma relativa; no hace clic ni simula un dedo en la pantalla. Para mantener un toque sobre Android se necesita la salida táctil por Accesibilidad de la app Android."
            if es else
            "Important: mouse output moves the pointer relatively; it does not click or simulate a finger on the screen. Sustained Android touch is a separate Android Accessibility output."
        )
        mouse_note.setObjectName("Muted")
        mouse_note.setWordWrap(True)
        outer.addWidget(mouse_note)

        def update_motion_settings(*_args) -> None:
            backend_was_needed = bool(
                self.data.get("mode") == "keyboard"
                and self.data.get("motion_enabled")
                and (self.data.get("motion_gamepad", True) or self.data.get("motion_dpad", False))
            )
            before = (
                self.data.get("motion_mode"), self.data.get("motion_tilt_x_axis"),
                self.data.get("motion_tilt_y_axis"), self.data.get("motion_invert_x"),
                self.data.get("motion_invert_y"),
            )
            self.data.update({
                "motion_gamepad": gamepad.isChecked(),
                "motion_dpad": dpad.isChecked(),
                "motion_mouse": mouse.isChecked(),
                "motion_mode": mode.currentData(),
                "motion_target_stick": target.currentData(),
                "motion_x_axis": gyro_x.currentData(),
                "motion_y_axis": gyro_y.currentData(),
                "motion_tilt_x_axis": tilt_x.currentData(),
                "motion_tilt_y_axis": tilt_y.currentData(),
                "motion_invert_x": invert_x.isChecked(),
                "motion_invert_y": invert_y.isChecked(),
                "motion_disable_x": disable_x.isChecked(),
                "motion_disable_y": disable_y.isChecked(),
                "motion_sensitivity": motion_sensitivity.value(),
                "motion_deadzone": deadzone.value(),
                "motion_button_threshold": threshold.value(),
                "motion_mouse_sensitivity": mouse_sensitivity.value(),
            })
            after = (
                self.data["motion_mode"], self.data["motion_tilt_x_axis"],
                self.data["motion_tilt_y_axis"], self.data["motion_invert_x"],
                self.data["motion_invert_y"],
            )
            if before != after:
                self._motion_engine.reset_tilt_reference()
            backend_is_needed = bool(
                self.data.get("mode") == "keyboard"
                and self.data.get("motion_enabled")
                and (self.data.get("motion_gamepad", True) or self.data.get("motion_dpad", False))
            )
            if backend_was_needed != backend_is_needed:
                self._motion_backend_refresh_pending = True
            self._motion_settings_save_timer.start()

        for widget in (gamepad, dpad, mouse, invert_x, invert_y, disable_x, disable_y):
            widget.toggled.connect(update_motion_settings)
        for widget in (mode, target, gyro_x, gyro_y, tilt_x, tilt_y):
            widget.currentIndexChanged.connect(update_motion_settings)
        for widget in (motion_sensitivity, deadzone, threshold, mouse_sensitivity):
            widget.valueChanged.connect(update_motion_settings)

        close_row = QHBoxLayout()
        close_row.addStretch(1)
        close_button = QPushButton("Cerrar" if es else "Close")
        close_button.setObjectName("PrimaryButton")
        close_button.clicked.connect(self._show_motion_controls_dialog)
        close_row.addWidget(close_button)
        outer.addLayout(close_row)


    def _persist_motion_settings(self) -> None:
        self._motion_settings_save_timer.stop()
        self.store.save()
        # Only rebuild when keyboard mode actually needs a newly enabled/disabled
        # virtual motion gamepad. Slider movement never closes/recreates devices.
        if self._motion_backend_refresh_pending:
            self._motion_backend_refresh_pending = False
            self._refresh_backend(force=True)

    def _port_changed(self, port: int) -> None:
        self.data["port"] = int(port)
        self.store.save()
        if self.receiver.running:
            self.receiver.start(port, self._selected_bind_address())


    def _refresh_backend(self, force: bool = False) -> None:
        with self._backend_lock:
            old, old_mouse, old_motion = self._backend, self._mouse_backend, self._motion_gamepad_backend
            self._backend = None
            self._mouse_backend = None
            self._motion_gamepad_backend = None
            for previous in (old, old_mouse, old_motion):
                if previous is not None:
                    try:
                        previous.close()
                    except Exception as error:
                        self.diagnostics.backend_error(f"Error al liberar backend: {error}")
            if not (force or self.receiver.running):
                self.diagnostics.set_backend_status("Backend seleccionado; se inicializa al iniciar recepción")
                return
            try:
                if self.data["mode"] == "gamepad":
                    self._backend = create_gamepad_backend(
                        self.data["deadzone"], self.data["sensitivity"],
                        self.data["right_deadzone"], self.data["right_sensitivity"],
                        self.data["gamepad_type"],
                    )
                else:
                    self._backend = KeyboardBackend(self.data["keyboard_mapping"], self.data["macro_mapping"])
                    if self.data.get("motion_enabled") and (
                        self.data.get("motion_gamepad", True) or self.data.get("motion_dpad", False)
                    ):
                        self._motion_gamepad_backend = create_gamepad_backend(
                            0, 100, 0, 100, self.data["gamepad_type"]
                        )
                try:
                    self._mouse_backend = create_mouse_backend(self.data["touchpad_sensitivity"])
                except Exception as error:
                    self._mouse_backend = None
                    self.diagnostics.backend_error(f"Ratón virtual no disponible: {error}")
                if self.data["mode"] == "gamepad":
                    controller_label = "Xbox 360" if self.data["gamepad_type"] == "xbox360" else "DualShock 4"
                    label = f"{controller_label} virtual"
                else:
                    label = "Teclado virtual"
                if self._motion_gamepad_backend is not None:
                    label += " + mando para movimiento"
                if self.data.get("motion_enabled") and self.data.get("motion_mouse"):
                    label += " + ratón de movimiento"
                self.diagnostics.set_backend_status(f"{label} · listo")
                self.diagnostics.event(f"Backend inicializado: {label}")
            except Exception as error:
                self._backend = None
                self._motion_gamepad_backend = None
                self.diagnostics.backend_error(str(error))

    def _process_packet(self, packet: ControllerPacket) -> None:
        # The UDP worker never waits for the Qt UI thread.
        self.bridge.packet.emit(packet)
        with self._backend_lock:
            self._latest_packet = packet
            backend = self._backend
            if backend is not None:
                if self.data["mode"] == "gamepad":
                    motion_frame = self._latest_motion_frame if self.data.get("motion_enabled") else None
                    backend.apply(packet, motion_frame, self.data)
                else:
                    backend.apply(
                        packet, self.data["deadzone"], self.data["sensitivity"],
                        self.data["invert_stick_x"], self.data["invert_stick_y"],
                        self.data["invert_dpad_x"], self.data["invert_dpad_y"],
                    )
            if self._mouse_backend is not None:
                try:
                    self._mouse_backend.apply(packet)
                except Exception as error:
                    self.diagnostics.backend_error(f"Error de ratón virtual: {error}")

    def _process_motion(self, _source: str, packet) -> None:
        try:
            settings = MotionControlSettings.from_mapping(self.data)
            self._latest_motion_packet = packet
            frame = self._motion_engine.process(packet, settings)
            if self._motion_engine.consume_gyro_calibration_completed():
                self.bridge.motion_calibrated.emit("gyro")
            if self._motion_engine.consume_tilt_recenter_completed():
                self.bridge.motion_calibrated.emit("tilt")
            with self._backend_lock:
                self._latest_motion_frame = frame
                self._last_motion_received_at = time.monotonic()
                if not settings.enabled:
                    return
                if self.data["mode"] == "gamepad" and self._backend is not None:
                    if self._latest_packet is not None:
                        self._backend.apply(self._latest_packet, frame, self.data)
                    else:
                        self._backend.apply_motion(frame, self.data)
                elif self._motion_gamepad_backend is not None:
                    self._motion_gamepad_backend.apply_motion(frame, self.data)
                if settings.mouse and self._mouse_backend is not None and (frame.mouse_dx or frame.mouse_dy):
                    self._mouse_backend.apply_motion(frame.mouse_dx, frame.mouse_dy, settings.mouse_sensitivity)
        except Exception as error:
            self.diagnostics.backend_error(f"Error de controles por movimiento: {error}")

    def _neutralize_backend(self) -> None:
        with self._backend_lock:
            for backend in (self._backend, self._mouse_backend, self._motion_gamepad_backend):
                if backend is not None:
                    try:
                        backend.release_all()
                    except Exception as error:
                        self.diagnostics.backend_error(str(error))


    def _selected_bind_address(self) -> str:
        return str(self.interface_combo.currentData() or "0.0.0.0")

    def _refresh_network_interfaces(self) -> None:
        combo = self.interface_combo
        had_previous_selection = combo.count() > 0
        previous = self._selected_bind_address()
        interfaces = available_ipv4_interfaces()
        self._network_interfaces = interfaces
        combo.blockSignals(True)
        combo.clear()
        if interfaces:
            for name, address in interfaces:
                combo.addItem(f"{name} · {address}", address)
            all_label = (
                "Todas las interfaces · 0.0.0.0"
                if self.data["language"] == "es"
                else "All interfaces · 0.0.0.0"
            )
            all_tooltip = (
                "Escucha paquetes de control y solicitudes de búsqueda en todas las interfaces IPv4. "
                "Esto amplía dónde puede aceptar entradas el receptor."
                if self.data["language"] == "es"
                else "Listens for controller packets and discovery probes on every IPv4 interface. "
                "This widens where the receiver can accept input."
            )
            combo.addItem(all_label, "0.0.0.0")
            combo.setItemData(combo.count() - 1, all_tooltip, Qt.ToolTipRole)
            addresses = [address for _name, address in interfaces]
            if previous == "0.0.0.0" and had_previous_selection:
                combo.setCurrentIndex(combo.count() - 1)
            else:
                combo.setCurrentIndex(addresses.index(previous) if previous in addresses else 0)
        else:
            combo.addItem("0.0.0.0", "0.0.0.0")
        combo.blockSignals(False)
        chosen = self._selected_bind_address()
        self.network_hint.setText(
            f"{tr(self.data['language'], 'ip_hint')}  {tr(self.data['language'], 'port')}: "
            f"{self.port_spin.value()} · IP: {chosen}" if interfaces
            else tr(self.data['language'], 'no_ip')
        )
        if self.receiver.running and chosen != self.receiver.bind_address:
            self.receiver.start(self.port_spin.value(), chosen)
            self.diagnostics.event("Interfaz de red actualizada")

    def _interface_changed(self, _index: int) -> None:
        chosen = self._selected_bind_address()
        self.network_hint.setText(
            f"{tr(self.data['language'], 'ip_hint')}  {tr(self.data['language'], 'port')}: "
            f"{self.port_spin.value()} · IP: {chosen}"
        )
        if self.receiver.running and chosen != self.receiver.bind_address:
            self.receiver.start(self.port_spin.value(), chosen)
            self.diagnostics.event("Interfaz de red seleccionada")

    def _install_windows_gamepad_driver(self) -> None:
        if sys.platform != "win32":
            return
        language = self.data["language"]
        answer = QMessageBox.question(
            self,
            tr(language, "gamepad_driver_title"),
            tr(language, "gamepad_driver_confirm"),
            QMessageBox.Yes | QMessageBox.No,
            QMessageBox.No,
        )
        if answer != QMessageBox.Yes:
            return
        try:
            installer = download_vigem_installer()
            launch_vigem_installer(installer)
        except Exception as error:
            QMessageBox.critical(
                self,
                tr(language, "error"),
                f"{tr(language, 'gamepad_driver_error')}\n\n{error}",
            )
            return
        QMessageBox.information(
            self,
            tr(language, "gamepad_driver_title"),
            tr(language, "gamepad_driver_started"),
        )

    def _open_external_link(self, url: str) -> None:
        if not QDesktopServices.openUrl(QUrl(url)):
            QMessageBox.warning(self, tr(self.data["language"], "error"),
                                "No se pudo abrir el enlace en el navegador.")

    def _reset_settings(self) -> None:
        language = self.data["language"]
        answer = QMessageBox.question(
            self, tr(language, "reset_title"), tr(language, "reset_confirm"),
            QMessageBox.Yes | QMessageBox.No, QMessageBox.No,
        )
        if answer != QMessageBox.Yes:
            return
        self._tuning_save_timer.stop()
        self._motion_settings_save_timer.stop()
        self._motion_backend_refresh_pending = False
        was_running = self.receiver.running
        if was_running:
            self.receiver.stop()
            self._neutralize_backend()
        self.data = self.store.reset()
        controls = (
            (self.port_spin, self.data["port"]),
            (self.language_combo, 0 if self.data["language"] == "es" else 1),
            (self.theme_combo, list(self._palette_names).index(self.data["theme"])),
            (self.mode_combo, 0 if self.data["mode"] == "gamepad" else 1),
            (self.deadzone_slider, self.data["deadzone"]),
            (self.deadzone_value, self.data["deadzone"]),
            (self.sensitivity_slider, self.data["sensitivity"]),
            (self.sensitivity_value, self.data["sensitivity"]),
            (self.right_deadzone_slider, self.data["right_deadzone"]),
            (self.right_deadzone_value, self.data["right_deadzone"]),
            (self.right_sensitivity_slider, self.data["right_sensitivity"]),
            (self.right_sensitivity_value, self.data["right_sensitivity"]),
            (self.touchpad_sensitivity_slider, self.data["touchpad_sensitivity"]),
            (self.touchpad_sensitivity_value, self.data["touchpad_sensitivity"]),
            (self.invert_stick_x_checkbox, self.data["invert_stick_x"]),
            (self.invert_stick_y_checkbox, self.data["invert_stick_y"]),
            (self.invert_dpad_x_checkbox, self.data["invert_dpad_x"]),
            (self.invert_dpad_y_checkbox, self.data["invert_dpad_y"]),
            (self.auto_start_checkbox, self.data["autostart"]),
        )
        for widget, value in controls:
            widget.blockSignals(True)
            if isinstance(widget, QCheckBox):
                widget.setChecked(bool(value))
            elif isinstance(widget, (QSlider, QSpinBox)):
                widget.setValue(int(value))
            else:
                widget.setCurrentIndex(int(value))
            widget.blockSignals(False)
        self._rebuild_mapping_table()
        self._apply_theme()
        self._refresh_language()
        if was_running:
            self.start_receiver()
        else:
            self._refresh_backend()
        QMessageBox.information(self, tr(self.data["language"], "settings"),
                                tr(self.data["language"], "reset_done"))

    def _toggle_receiver(self) -> None:
        if self.receiver.running:
            self.stop_receiver()
        else:
            self.start_receiver()

    def start_receiver(self) -> None:
        try:
            port = self.port_spin.value()
            self.data["port"] = port
            self.store.save()
            self.receiver.start(port, self._selected_bind_address())
            self._refresh_backend(force=True)
            self.receiver_button.setText(tr(self.data["language"], "stop"))
        except Exception as error:
            QMessageBox.critical(self, tr(self.data["language"], "error"), str(error))

    def stop_receiver(self) -> None:
        self.receiver.stop()
        self._neutralize_backend()
        self.receiver_button.setText(tr(self.data["language"], "start"))
        self._refresh_live_status()

    def _display_receiver_status(self, message: str) -> None:
        self._status_message = message

    def _display_packet(self, packet: ControllerPacket) -> None:
        previous = self._latest_packet
        self._latest_packet = packet
        if previous is None or previous.new3ds_inputs_enabled != packet.new3ds_inputs_enabled or previous.protocol_version != packet.protocol_version:
            self._rebuild_mapping_table()
        self._refresh_input_tiles()
        circle_text = f"X: {packet.circle_x:4d}     Y: {packet.circle_y:4d}"
        right_text = f"X: {packet.right_stick_x:4d}     Y: {packet.right_stick_y:4d}"
        touch_text = (
            f"{tr(self.data['language'], 'touching')} · X: {packet.touch_x}  Y: {packet.touch_y}"
            if packet.touching else tr(self.data['language'], 'no_touch')
        )
        if self.circle_value.text() != circle_text:
            self.circle_value.setText(circle_text)
        if self.right_value.text() != right_text:
            self.right_value.setText(right_text)
        if self.touch_value.text() != touch_text:
            self.touch_value.setText(touch_text)
        self._refresh_new3ds_monitor()

    def _refresh_new3ds_monitor(self) -> None:
        packet = self._latest_packet
        language = self.data["language"]
        enabled = bool(
            packet is not None
            and packet.protocol_version >= 4
            and packet.new3ds_inputs_enabled
        )
        status_text = tr(language, "new3ds_enabled" if enabled else "new3ds_not_enabled")
        if enabled and packet.protocol_version >= 5:
            cstick_text = f"C-STICK · X: {packet.new3ds_cstick_x:4d}     Y: {packet.new3ds_cstick_y:4d}"
        elif enabled:
            cstick_text = tr(language, "new3ds_data_not_available")
        else:
            cstick_text = "C-STICK · X: —     Y: —"
        if self.new3ds_status.text() != status_text:
            self.new3ds_status.setText(status_text)
        if self.new3ds_cstick_value.text() != cstick_text:
            self.new3ds_cstick_value.setText(cstick_text)
        axes = (
            (packet.new3ds_cstick_x, packet.new3ds_cstick_y)
            if enabled and packet.protocol_version >= 5 else (0, 0)
        )
        self.new3ds_cstick_visual.set_axes(*axes)

    def _refresh_input_tiles(self) -> None:
        packet = self._latest_packet
        if not hasattr(self, "input_tiles"):
            return
        palette = PALETTES[self.data["theme"]]

        for name, tile in self.input_tiles.items():
            caption = name
            if packet is None:
                pressed = False
            elif name in ("L2", "R2"):
                if name == "L2":
                    digital, trigger_pressed, pressure = (
                        packet.left_trigger_digital, packet.left_trigger_pressed, packet.left_trigger
                    )
                else:
                    digital, trigger_pressed, pressure = (
                        packet.right_trigger_digital, packet.right_trigger_pressed, packet.right_trigger
                    )
                pressed = trigger_pressed if digital else pressure > 0
                caption = (
                    f"{name} [DIG {'ON' if trigger_pressed else 'OFF'}]"
                    if digital else f"{name} [ANA {pressure:03d}]"
                )
            elif name in ("M1", "M2", "M3", "M4"):
                pressed = packet.macro_pressed(int(name[1]) - 1)
            elif name in ("UP", "DOWN", "LEFT", "RIGHT"):
                bit = {"UP": 8, "DOWN": 9, "LEFT": 10, "RIGHT": 11}[name]
                pressed = packet.pressed(bit)
            else:
                bit = {"A": 0, "B": 1, "X": 2, "Y": 3, "L": 4, "R": 5,
                       "START": 6, "SELECT": 7, "L3": 12, "R3": 13}.get(name)
                pressed = packet.pressed(bit) if packet is not None and bit is not None else False

            if tile.text() != caption:
                tile.setText(caption)
            style = (
                f"QLabel#InputTile {{ background: {palette['active']}; color: {palette['background']}; "
                "border: 1px solid transparent; border-radius: 11px; font-weight: 900; }}"
                if pressed else ""
            )
            if tile.styleSheet() != style:
                tile.setStyleSheet(style)

        for name, tile in getattr(self, "new3ds_tiles", {}).items():
            pressed = bool(
                packet is not None
                and packet.protocol_version >= 5
                and packet.new3ds_inputs_enabled
                and (packet.new3ds_zl_pressed if name == "ZL" else packet.new3ds_zr_pressed)
            )
            style = (
                f"QLabel#InputTile {{ background: {palette['active']}; color: {palette['background']}; "
                "border: 1px solid transparent; border-radius: 11px; font-weight: 900; }}"
                if pressed else ""
            )
            if tile.styleSheet() != style:
                tile.setStyleSheet(style)

    def _expire_motion_outputs(self) -> None:
        """Release the motion overlay when the separate 3DMS stream goes stale."""
        if not self.data.get("motion_enabled") or not self._last_motion_received_at:
            return
        if time.monotonic() - self._last_motion_received_at <= 0.30:
            return
        with self._backend_lock:
            if self._latest_motion_frame == MotionFrame():
                self._last_motion_received_at = 0.0
                return
            self._latest_motion_frame = MotionFrame()
            self._last_motion_received_at = 0.0
            self._motion_engine.clear_output_state()
            if self.data.get("mode") == "gamepad" and self._backend is not None:
                if self._latest_packet is not None:
                    self._backend.apply(self._latest_packet, MotionFrame(), self.data)
                else:
                    self._backend.apply_motion(MotionFrame(), self.data)
            elif self._motion_gamepad_backend is not None:
                self._motion_gamepad_backend.apply_motion(MotionFrame(), self.data)

    def _refresh_live_status(self) -> None:
        self._expire_motion_outputs()
        if hasattr(self, "motion_sensor_monitor"):
            self.motion_sensor_monitor.set_packet(self._latest_motion_packet)
        snap = self.diagnostics.snapshot()
        language = self.data["language"]
        connected = snap["connected"]
        if connected:
            status = tr(language, "connected")
        elif self.receiver.running and snap["listening"]:
            status = tr(language, "waiting")
        elif self.receiver.running:
            status = tr(language, "recovering")
        else:
            status = tr(language, "stopped")

        if hasattr(self, "header_status"):
            self.header_status.setText(status)
            self.connection_status.setText(status)
            self.backend_status.setText(snap["backend_status"])
            self.receiver_button.setText(tr(language, "stop" if self.receiver.running else "start"))
            self.stat_labels["packets"].setText(str(snap["valid_packets"]))
            self.stat_labels["rate"].setText(str(snap["packets_per_second"]))
            self.stat_labels["interval"].setText(f"{snap['average_interval_ms']:.1f} ms")
            self.stat_labels["loss"].setText(f"{snap['loss_percent']:.1f}%")
        if self._last_connected and not connected:
            self._neutralize_backend()
            self.diagnostics.event("Se perdio la recepcion; controles liberados")
        self._last_connected = connected
        if hasattr(self, "diagnostics_text"):
            none = tr(language, "none")
            connection_state = (
                tr(language, "diag_connected") if connected
                else tr(language, "diag_no_packets")
            )
            lines = [
                f"{tr(language, 'diag_udp')}: {tr(language, 'diag_listening') if snap['listening'] else tr(language, 'diag_stopped')} · {tr(language, 'port')} {snap['port']}",
                f"{tr(language, 'ack_sent')}: {snap['ack_sent_packets']} · {tr(language, 'ack_errors')}: {snap['ack_errors']}",
                f"{tr(language, 'diag_connection')}: {connection_state}",
                f"{tr(language, 'diag_process')}: PID {snap['process_id']} · {snap['process_uptime_seconds']} {tr(language, 'diag_seconds')}",
                f"{tr(language, 'diag_socket')}: {snap['socket_uptime_seconds'] if snap['socket_uptime_seconds'] is not None else '—'} {tr(language, 'diag_seconds')} · {tr(language, 'diag_socket_binds')}: {snap['socket_binds']} / {snap['socket_reopens']}",
                f"{tr(language, 'diag_retries')}: {snap['socket_retries']}",
                f"{tr(language, 'diag_packets')}: {snap['valid_packets']} / {snap['invalid_packets']} / {snap['stale_packets']}",
                f"{tr(language, 'diag_loss')}: {snap['lost_packets']} ({snap['loss_percent']:.1f}%)",
                f"{tr(language, 'diag_rate')}: {snap['packets_per_second']} pkt/s · {tr(language, 'diag_average_jitter')}: {snap['average_interval_ms']:.1f} / {snap['jitter_ms']:.1f} ms",
                f"{tr(language, 'diag_sequence')}: {snap['last_sequence'] if snap['last_sequence'] is not None else '—'}",
                f"{tr(language, 'diag_changes')}: {snap['state_changes']} / {snap['keepalives']}",
                f"{tr(language, 'diag_socket_error')}: {snap['last_socket_error'] or none}",
                f"{tr(language, 'diag_ack_error')}: {snap['last_ack_error'] or none}",
                f"{tr(language, 'diag_output')}: {snap['mode']} · {snap['backend_status']}",
                f"{tr(language, 'diag_output_error')}: {snap['last_backend_error'] or none}",
                "",
                tr(language, "diag_recent_events") + ":",
                *snap["recent_events"],
            ]
            self.diagnostics_text.setText("\n".join(lines))

    def _copy_report(self) -> None:
        QApplication.clipboard().setText(self.diagnostics.report())
        QMessageBox.information(
            self,
            tr(self.data["language"], "diagnostics"),
            tr(self.data["language"], "report_copied"),
        )

    def _save_profile(self, slot: int) -> None:
        self._save_mapping_edits()
        self.store.save_profile(slot)
        self.profile_cards[slot - 1][0].setText(
            (f"Perfil {slot} · guardado" if self.data["language"] == "es" else f"Profile {slot} · saved")
        )

    def _load_profile(self, slot: int) -> None:
        if not self.store.load_profile(slot):
            QMessageBox.information(
                self, tr(self.data["language"], "profiles"),
                tr(self.data["language"], "empty"),
            )
            return
        self.data = self.store.data
        self._tuning_save_timer.stop()
        self._rebuild_mapping_table()
        for widget, value in (
            (self.deadzone_slider, self.data["deadzone"]),
            (self.deadzone_value, self.data["deadzone"]),
            (self.sensitivity_slider, self.data["sensitivity"]),
            (self.sensitivity_value, self.data["sensitivity"]),
        ):
            widget.blockSignals(True)
            widget.setValue(value)
            widget.blockSignals(False)
        self._apply_tuning_to_backend()
        self._refresh_backend()
        QMessageBox.information(
            self, tr(self.data["language"], "profiles"),
            tr(self.data["language"], "loaded"),
        )

    def closeEvent(self, event) -> None:
        try:
            self._save_tuning_settings()
            self._motion_settings_save_timer.stop()
            self.store.save()
            self._motion_backend_refresh_pending = False
            self._refresh_timer.stop()
            self._network_timer.stop()
            self.receiver.stop()
            self._neutralize_backend()
            with self._backend_lock:
                if self._backend is not None:
                    self._backend.close()
                    self._backend = None
                if self._mouse_backend is not None:
                    self._mouse_backend.close()
                    self._mouse_backend = None
                if self._motion_gamepad_backend is not None:
                    self._motion_gamepad_backend.close()
                    self._motion_gamepad_backend = None
        except Exception as error:
            self.diagnostics.backend_error(str(error))
        event.accept()
