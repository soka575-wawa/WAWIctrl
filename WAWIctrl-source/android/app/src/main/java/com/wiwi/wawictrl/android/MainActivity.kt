package com.wiwi.wawictrl.android

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.IBinder
import android.os.RemoteException
import android.os.SystemClock
import android.net.Uri
import android.view.WindowInsets
import android.text.InputType
import android.view.InputDevice
import android.hardware.input.InputManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import rikka.shizuku.Shizuku

class MainActivity : Activity(), ControllerPacketRouter.Listener, MotionPacketRouter.Listener {
    private var languageCode = "es"
    private val touchpadMotionScaler = RelativeMotionScaler()
    private val motionMouseScaler = RelativeMotionScaler()
    private val motionTouchScaler = RelativeMotionScaler()
    private val motionControlEngine = MotionControlEngine()
    private val motionKeyMapperTriggerTracker = KeyMapperTriggerTracker()
    private var motionTouchStatusView: TextView? = null
    @Volatile private var latestMotionFrame = MotionControlFrame()
    @Volatile private var motionKeyboardMappings: Map<String, Int> = emptyMap()
    private var lastSentKeyboardReport: ByteArray? = null
    private val pendingMotionMouseLock = Any()
    private var pendingMotionMouseX = 0
    private var pendingMotionMouseY = 0

    private val englishText = mapOf(
        "WAWICTRL FOR ANDROID" to "WAWIctrl for Android",
        "RECEPTOR UDP · GAMEPAD + TECLADO" to "UDP RECEIVER · GAMEPAD + KEYBOARD",
        "CONEXIÓN" to "CONNECTION",
        "DETENER RECEPTOR" to "STOP RECEIVER",
        "INICIAR RECEPTOR" to "START RECEIVER",
        "MODO DE CONTROL" to "CONTROL MODE",
        "TECLADO" to "KEYBOARD",
        "CONFIGURAR" to "SET UP",
        "SELECCIONAR" to "SELECT",
        "MAPEAR TECLAS · PERFILES" to "KEY MAPPING · PROFILES",
        "AJUSTAR CIRCLE PAD" to "TUNE CIRCLE PAD",
        "AJUSTAR JOYSTICKS" to "TUNE STICKS",
        "TUTORIAL" to "TUTORIAL",
        "GUIAS" to "MORE GUIDES",
        "TUTORIALES ADICIONALES" to "ADDITIONAL GUIDES",
        "Modo Gamepad y Shizuku" to "Gamepad mode and Shizuku",
        "Modo Teclado y asignación de teclas" to "Keyboard mode and key mapping",
        "Integración con Key Mapper" to "Key Mapper integration",
        "Perfiles y ajuste de joysticks" to "Profiles and stick tuning",
        "Macros y gatillos" to "Macros and triggers",
        "Conexión y diagnóstico" to "Connection and diagnostics",
        "El modo Gamepad registra un mando HID virtual. Inicia Shizuku, concede el permiso a WAWIctrl y conecta el mando virtual desde esta aplicación. Shizuku no convierte automáticamente la app en root: los privilegios dependen de cómo se inicie el servicio y de lo que permita tu ROM. Si /system/bin/hid no está disponible, el modo puede no funcionar en ese dispositivo." to "Gamepad mode registers a virtual HID controller. Start Shizuku, grant WAWIctrl permission and connect the virtual gamepad in this app. Shizuku does not automatically make the app root: privileges depend on how the service is started and what your ROM permits. If /system/bin/hid is unavailable, this mode may not work on that device.",
        "Shizuku Next es una alternativa mantenida con métodos de inicio y recuperación adicionales. Conserva la API compatible con Shizuku, pero usa una firma distinta: para instalarlo sobre Shizuku oficial tendrás que desinstalar primero la versión anterior. Comprueba siempre la información del proyecto antes de cambiar." to "Shizuku Next is an enhanced alternative with additional start and recovery methods. It keeps the Shizuku-compatible API but uses a different signing key: to install it over official Shizuku, you must uninstall the previous version first. Review the project information before switching.",
        "El modo Teclado no requiere Shizuku. Habilita WAWIctrl Keyboard en los ajustes de métodos de entrada y selecciónalo como teclado activo. Después entra en Mapear teclas y asigna una tecla a cada control; usa NONE para dejarlo sin asignación. Prueba primero con un campo de texto para confirmar que Android recibe las pulsaciones." to "Keyboard mode does not require Shizuku. Enable WAWIctrl Keyboard in Android input-method settings and select it as the active keyboard. Then open Map Keys and assign a key to each control; use NONE to leave a control unassigned. Test in a text field first to confirm Android receives the key events.",
        "Cada macro de WAWIctrl puede activar una acción configurada en Key Mapper. En Key Mapper habilita «Allow other apps to trigger this key map» en la macro correspondiente. Copia su UUID en la configuración de WAWIctrl y prueba cada M1-M4 por separado." to "Each WAWIctrl macro can trigger an action configured in Key Mapper. In Key Mapper, enable “Allow other apps to trigger this key map” for the relevant macro. Copy its UUID into WAWIctrl settings and test M1-M4 separately.",
        "Los perfiles conservan asignaciones y ajustes para distintos juegos. Guarda el estado actual antes de cambiar de juego y carga el perfil correspondiente. La zona muerta elimina pequeños movimientos involuntarios; la sensibilidad modifica cuánto responde cada stick. Circle Pad y stick derecho se ajustan por separado." to "Profiles preserve mappings and tuning for different games. Save the current state before switching games and load the relevant profile. Dead zone removes small unintended movements; sensitivity changes how strongly each stick responds. Circle Pad and right stick are tuned independently.",
        "Las macros M1-M4 envían combinaciones de botones configuradas en la 3DS. Los gatillos analógicos envían presión gradual; los digitales solo envían pulsado/liberado. Un juego puede interpretar cada tipo de forma distinta, así que prueba el modo que espere ese juego." to "Macros M1-M4 send button combinations configured on the 3DS. Analog triggers send gradual pressure; digital triggers send only pressed/released. Games may interpret each mode differently, so choose the mode expected by the game.",
        "Ambos dispositivos deben estar en la misma red local y usar el mismo puerto UDP. Diagnóstico permite comprobar paquetes recibidos, pérdidas, secuencias, latencia estimada y estado HID/Shizuku. Si no llegan paquetes, revisa aislamiento del hotspot, firewall y la IP del receptor." to "Both devices must be on the same local network and use the same UDP port. Diagnostics lets you inspect received packets, losses, sequences, estimated latency and HID/Shizuku state. If packets do not arrive, check hotspot isolation, firewall and receiver IP.",
        "ABRIR SHIZUKU NEXT" to "OPEN SHIZUKU NEXT",
        "No se pudo abrir el repositorio." to "Could not open the repository.",
        "Toca una guía para ver sus instrucciones." to "Choose a guide to view its instructions.",
        "Siguiente" to "Next",
        "Finalizar" to "Finish",
        "Cerrar" to "Close",
        "CONEXIÓN" to "CONNECTION",
        "Conecta la 3DS y el dispositivo Android a la misma red Wi-Fi o al mismo hotspot. El receptor UDP se inicia al abrir la app; usa la IP local que aparece aquí y el mismo puerto (4950 por defecto) en la 3DS." to "Connect the 3DS and Android device to the same Wi-Fi network or hotspot. The UDP receiver starts when the app opens; use the local IP shown here and the same port (4950 by default) on the 3DS.",
        "MODOS DE CONTROL" to "CONTROL MODES",
        "Gamepad requiere Shizuku activo y autorizado, además de que la ROM permita /system/bin/hid. Teclado requiere habilitar y seleccionar WAWIctrl Keyboard en los ajustes de métodos de entrada. Key Mapper es una integración opcional." to "Gamepad requires Shizuku to be running and authorized, plus a ROM that supports /system/bin/hid. Keyboard requires enabling and selecting WAWIctrl Keyboard in Android input-method settings. Key Mapper integration is optional.",
        "ENTRADAS" to "INPUTS",
        "ENTRADAS NEW 3DS" to "NEW 3DS INPUTS",
        "SENSORES DE MOVIMIENTO · 3DMS" to "MOTION SENSORS · 3DMS",
        "CONTROLES POR MOVIMIENTO" to "MOTION CONTROLS",
        "Activa el movimiento y elige qué entrada virtual debe recibirlo." to "Enable motion and choose which virtual input should receive it.",
        "CONFIGURACIÓN DE CONTROLES POR MOVIMIENTO" to "MOTION CONTROL CONFIGURATION",
        "Activar controles por movimiento" to "Enable motion controls",
        "Salida por joystick" to "Gamepad stick output",
        "Salida por cruceta del mando" to "Gamepad D-pad output",
        "Salida por ratón" to "Mouse output",
        "Salida táctil continua" to "Continuous touchscreen output",
        "Sensibilidad táctil" to "Touch sensitivity",
        "Punto inicial táctil · X" to "Touch start point · X",
        "Punto inicial táctil · Y" to "Touch start point · Y",
        "Servicio táctil: ACTIVO" to "Touch service: ACTIVE",
        "Servicio táctil: NO ACTIVADO" to "Touch service: NOT ENABLED",
        "ABRIR AJUSTES DE ACCESIBILIDAD" to "OPEN ACCESSIBILITY SETTINGS",
        "El arrastre táctil continuo requiere activar el servicio WAWIctrl Motion Touch en los ajustes de Accesibilidad. El servicio solo emula gestos cuando esta salida está activa y no lee el contenido de la pantalla." to "Continuous touch drag requires enabling WAWIctrl Motion Touch in Accessibility settings. It only emulates gestures when this output is enabled and does not read screen content.",
        "Salida por teclado HID" to "HID keyboard output",
        "Publicar sensores como InputDevice (experimental)" to "Expose sensors as an InputDevice (experimental)",
        "Esta opción inicia /system/bin/uinput y solo sirve para apps que consultan sensores del InputDevice. No es necesaria para convertir movimiento en controles; déjala apagada si no la utilizas." to "This starts /system/bin/uinput and is only for apps that read sensors from the InputDevice. It is not required for motion-to-controls; leave it off unless you use it.",
        "Disparadores de Key Mapper" to "Key Mapper motion triggers",
        "Integración global con Key Mapper" to "Global Key Mapper integration",
        "Modo de movimiento" to "Motion mode",
        "Giroscopio · velocidad angular" to "Gyroscope · angular rate",
        "Inclinación · acelerómetro" to "Tilt · accelerometer",
        "Giroscopio · relativo (velocidad angular)" to "Gyroscope · relative (angular rate)",
        "Inclinación · gravedad (roll/pitch)" to "Gravity-referenced tilt (roll/pitch)",
        "Eje horizontal de inclinación" to "Horizontal tilt axis",
        "Eje vertical de inclinación" to "Vertical tilt axis",
        "ROLL" to "ROLL",
        "PITCH" to "PITCH",
        "Joystick de destino" to "Target stick",
        "JOYSTICK IZQUIERDO" to "LEFT STICK",
        "JOYSTICK DERECHO" to "RIGHT STICK",
        "Eje horizontal del giroscopio" to "Gyroscope horizontal axis",
        "Eje vertical del giroscopio" to "Gyroscope vertical axis",
        "Invertir eje horizontal" to "Invert horizontal axis",
        "Invertir eje vertical" to "Invert vertical axis",
        "Sensibilidad del movimiento" to "Motion sensitivity",
        "Sensibilidad del ratón" to "Mouse sensitivity",
        "Zona muerta del movimiento" to "Motion dead zone",
        "Umbral de direcciones" to "Direction threshold",
        "Calibrar giroscopio" to "Calibrate gyroscope",
        "Centrar inclinación" to "Recenter tilt",
        "Mantén la 3DS quieta mientras se recogen 64 muestras." to "Keep the 3DS still while 64 samples are collected.",
        "Inclinación usa la gravedad para centrar la posición. No proporciona rumbo absoluto." to "Tilt uses gravity to reference position. It does not provide absolute heading.",
        "Ratón usa movimiento relativo. Key Mapper puede asociar cada dirección a una acción táctil o macro configurada allí." to "Mouse uses relative movement. Key Mapper can bind each direction to a touch action or macro configured there.",
        "Para las acciones táctiles, activa también la integración general de Key Mapper y asigna UUID a Movimiento ↑/↓/←/→." to "For touch actions, also enable the general Key Mapper integration and assign UUIDs to Motion Up/Down/Left/Right.",
        "Mantén activado al menos un tipo de salida." to "Keep at least one output type enabled.",
        "DISPOSITIVOS VIRTUALES PARA MOVIMIENTO" to "VIRTUAL DEVICES FOR MOTION",
        "Los controles de movimiento requieren Shizuku para conectar el mando, ratón y teclado virtuales." to "Motion controls require Shizuku to connect the virtual gamepad, mouse and keyboard.",
        "El movimiento puede alimentar varias salidas a la vez. Para evitar órdenes duplicadas, activa solo las que el juego necesite." to "Motion can feed several outputs at once. To avoid duplicate input, enable only the outputs needed by the game.",
        "El ratón usa desplazamiento relativo. La inclinación toma la gravedad como referencia y no ofrece rumbo absoluto (yaw)." to "The mouse uses relative movement. Tilt uses gravity-referenced roll/pitch and cannot provide absolute heading (yaw).",
        "El giroscopio produce control relativo por velocidad angular. La inclinación usa roll/pitch respecto a la gravedad; puede recentrarse, pero no mide rumbo/yaw absoluto." to "Gyroscope mode is relative angular-rate control. Tilt uses gravity-referenced roll/pitch; it can be recentered but cannot measure absolute heading/yaw.",
        "Para acciones táctiles, crea la macro en Key Mapper, activa «Allow other apps to trigger this key map», copia su UUID y pégalo en Configurar UUID de Key Mapper para Movimiento ↑/↓/←/→." to "For touch actions, create a macro in Key Mapper, enable “Allow other apps to trigger this key map”, copy its UUID and paste it into Configure Key Mapper UUIDs for Motion Up/Down/Left/Right.",
        "Ajustes de movimiento guardados." to "Motion settings saved.",
        "Calibración del giroscopio iniciada. Mantén la 3DS quieta." to "Gyroscope calibration started. Keep the 3DS still.",
        "Inclinación centrada en la posición actual." to "Tilt recentered at the current position.",
        "Movimiento ↑" to "Motion Up",
        "Movimiento ↓" to "Motion Down",
        "Movimiento ←" to "Motion Left",
        "Movimiento →" to "Motion Right",
        "PROBAR INYECCIÓN GLOBAL · EXPERIMENTAL" to "TEST GLOBAL SENSOR INJECTION · EXPERIMENTAL",
        "DETENER INYECCIÓN GLOBAL" to "STOP GLOBAL SENSOR INJECTION",
        "Inyección global de sensores (experimental)" to "Global sensor injection (experimental)",
        "Esta prueba sustituye temporalmente las lecturas del acelerómetro y giroscopio físicos del teléfono por los datos de la 3DS. Afecta a otras aplicaciones y funciones del sistema, puede alterar la rotación automática y navegación, y no crea sensores nuevos. Solo continúa si aceptas este efecto. La prueba caduca automáticamente a los 90 segundos; también puedes detenerla manualmente. Requiere Shizuku UserService y que el HAL de tu teléfono admita DATA_INJECTION." to "This test temporarily replaces the phone's physical accelerometer and gyroscope readings with 3DS data and lets other apps using global sensors receive those values. It affects the whole system, may disrupt auto-rotation/navigation, and does not create new sensors. The test expires automatically after 90 seconds and can also be stopped manually. It requires a Shizuku UserService and a HAL that supports DATA_INJECTION. Requires Shizuku UserService and HAL DATA_INJECTION support.",
        "CANCELAR" to "CANCEL",
        "CONTINUAR" to "CONTINUE",
        "Conecta primero el mando virtual mediante Shizuku UserService." to "Connect the virtual gamepad using Shizuku UserService first.",
        "Inicia el receptor y activa el acelerómetro y giroscopio en la 3DS antes de probar." to "Start the receiver and enable the 3DS accelerometer and gyroscope before testing.",
        "No se pudo activar la inyección global: " to "Could not start global sensor injection: ",
        "Inyección global detenida: " to "Global sensor injection stopped: ",
        "No se pudo activar la inyección global" to "Global sensor injection could not be started",
        "CERRAR" to "CLOSE",
        "NEW 3DS: NO ACTIVADO" to "NEW 3DS: NOT ENABLED",
        "NEW 3DS: DATOS NO DISPONIBLES" to "NEW 3DS: DATA NOT AVAILABLE",
        "La sección Entradas muestra el Circle Pad, joystick derecho, botones, gatillos y estado táctil recibido. L2/R2 pueden ser analógicos (presión gradual) o digitales (pulsado/liberado). Las coordenadas táctiles son telemetría: Android no convierte esa pantalla táctil de 3DS en toques de pantalla." to "The Inputs section shows the Circle Pad, right stick, buttons, triggers and received touch state. L2/R2 can be analog (gradual pressure) or digital (pressed/released). Touch coordinates are telemetry: Android does not convert the 3DS touchscreen into Android screen taps.",
        "AJUSTES Y DIAGNÓSTICO" to "SETTINGS AND DIAGNOSTICS",
        "En Ajustes también encontrarás Guías con explicaciones más detalladas de las funciones del programa." to "Settings also contains More Guides with deeper explanations of the app's features.",
        "En Ajustes puedes cambiar idioma y tema, configurar el inicio automático, batería y notificaciones, editar teclas, perfiles por juego y sensibilidad/zona muerta independiente para cada joystick. Diagnóstico muestra paquetes, pérdidas, tiempos, Shizuku/HID y permite copiar un informe sin IP ni MAC." to "Settings lets you change language and theme, auto-start, battery and notifications, keyboard mappings, per-game profiles, and independent dead zone/sensitivity for each stick. Diagnostics shows packets, losses, timing, Shizuku/HID state and lets you copy a report without IP or MAC addresses.",
        "CIRCLE PAD" to "CIRCLE PAD",
        "JOYSTICK DERECHO" to "RIGHT STICK",
        "SENSIBILIDAD DEL TOUCHPAD" to "TOUCHPAD SENSITIVITY",
        "Ajusta cuánto se desplaza el puntero por cada movimiento de la 3DS." to "Adjust how far the pointer moves for each 3DS movement.",
        "Ajusta la zona muerta y sensibilidad de cada joystick por separado." to "Adjust the dead zone and sensitivity of each stick independently.",
        "AVISO DE OPTIMIZACIÓN DE BATERÍA" to "BATTERY OPTIMIZATION NOTICE",
        "Para mantener la conexión mientras WAWIctrl está en segundo plano, excluye la app de la optimización de batería de Android y revisa también las restricciones de batería, suspensión y autoinicio del fabricante de tu teléfono. La opción Configurar abre el ajuste de Android; las restricciones del fabricante pueden requerir cambios manuales." to "To keep the connection alive while WAWIctrl is in the background, exempt the app from Android battery optimization and also review your phone manufacturer's battery, sleep, and auto-start restrictions. Configure opens the Android setting; manufacturer restrictions may need to be changed manually.",
        "No volver a mostrar este aviso" to "Do not show this notice again",
        "MANDO VIRTUAL ANDROID" to "ANDROID VIRTUAL GAMEPAD",
        "CONECTAR MANDO VIRTUAL" to "CONNECT VIRTUAL GAMEPAD",
        "DETENER MANDO VIRTUAL" to "STOP VIRTUAL GAMEPAD",
        "CONTROLES TÁCTILES" to "TOUCH CONTROLS",
        "ACTIVAR PANEL FLOTANTE" to "SHOW FLOATING PANEL",
        "OCULTAR PANEL FLOTANTE" to "HIDE FLOATING PANEL",
        "Inicia el receptor UDP para usar los controles táctiles." to "Start the UDP receiver to use touch controls.",
        "Conecta el mando HID con Shizuku para usar los controles táctiles." to "Connect the HID gamepad through Shizuku to use touch controls.",
        "Permite que WAWIctrl aparezca sobre otras aplicaciones y vuelve aquí." to "Allow WAWIctrl to appear over other apps, then return here.",
        "Panel listo. Activa el panel para usarlo encima de los juegos." to "Ready. Show the panel to use it over games.",
        "Panel activo. Arrastra la cabecera para moverlo; pulsa × para cerrarlo." to "Panel active. Drag its header to move it; tap × to close it.",
        "Disponible solamente en modo Gamepad." to "Available only in Gamepad mode.",
        "Espera a que la 3DS se conecte al receptor." to "Wait for the 3DS to connect to the receiver.",
        "Necesita Shizuku activo y permiso concedido. Android lo reconocerá como un mando HID." to "Shizuku must be active and authorized. Android will recognize it as an HID gamepad.",
        "RED LOCAL" to "LOCAL NETWORK",
        "Buscando dirección IPv4…" to "Looking for IPv4 address…",
        "Esta es la dirección que debe usar la 3DS como IP del receptor." to "Use this address as the receiver IP on the 3DS.",
        "CAMBIAR PUERTO UDP" to "CHANGE UDP PORT",
        "ACTUALIZAR DIRECCIÓN IP" to "REFRESH IP ADDRESS",
        "RESTABLECER CONFIGURACIÓN" to "RESET CONFIGURATION",
        "RESTABLECER CONFIGURACION" to "RESET CONFIGURATION",
        "MANTENIMIENTO" to "MAINTENANCE",
        "INICIO Y SEGUNDO PLANO" to "STARTUP AND BACKGROUND",
        "INICIAR AUTOMÁTICAMENTE" to "START AUTOMATICALLY",
        "Al abrir WAWIctrl, prepara el último modo utilizado. Android puede pedir confirmación para Shizuku o el teclado." to "On launch, prepare the last used mode. Android may ask you to authorize Shizuku or select the keyboard.",
        "EXCLUIR DE OPTIMIZACIÓN DE BATERÍA" to "EXEMPT FROM BATTERY OPTIMIZATION",
        "Abre los ajustes del sistema para permitir que WAWIctrl siga activo en segundo plano." to "Open system settings to let WAWIctrl keep running in the background.",
        "NOTIFICACIONES DE WAWICTRL" to "WAWICTRL NOTIFICATIONS",
        "Abre los ajustes de Android para activar o desactivar todas las notificaciones de la aplicación." to "Open Android settings to enable or disable all app notifications.",
        "CONFIGURACIÓN DEL CONTROLADOR" to "CONTROLLER CONFIGURATION",
        "MAPEAR TECLAS" to "MAP KEYS",
        "AJUSTAR CIRCLE PAD" to "TUNE CIRCLE PAD",
        "WAWIctrl ya está excluido de la optimización de batería." to "WAWIctrl is already exempt from battery optimization.",
        "Edita las teclas que envía el modo teclado." to "Edit the keys sent by Keyboard mode.",
        "Ajusta la zona muerta y sensibilidad del Circle Pad." to "Adjust Circle Pad dead zone and sensitivity.",
        "Restaura los ajustes de WAWIctrl en este teléfono." to "Restore WAWIctrl settings on this phone.",
        "Abre el repositorio del código y las versiones." to "Open the source repository and releases.",
        "Abre el perfil de Instagram del proyecto." to "Open the project's Instagram profile.",
        "PERFILES" to "PROFILES",
        "Guarda o carga configuraciones para distintos juegos." to "Save or load configurations for different games.",
        "INTEGRACIÓN CON KEY MAPPER" to "KEY MAPPER INTEGRATION",
        "Envía una señal a Key Mapper al presionar un control. Requiere habilitar «Allow other apps to trigger this key map» en cada macro." to "Send a signal to Key Mapper when a control is pressed. Enable “Allow other apps to trigger this key map” for each macro.",
        "CONFIGURAR UUID DE KEY MAPPER" to "CONFIGURE KEY MAPPER UUIDS",
        "Integración con Key Mapper" to "Key Mapper integration",
        "UUID inválido. Usa el identificador completo de Key Mapper." to "Invalid UUID. Enter the full Key Mapper identifier.",
        "Identificador UUID de la macro" to "Key Mapper macro UUID",
        "UUID guardados." to "UUIDs saved.",
        "Para iniciar el modo teclado, habilita WAWIctrl Keyboard en los ajustes de Android." to "To start Keyboard mode, enable WAWIctrl Keyboard in Android settings.",
        "Abrir ajustes del teclado" to "Open keyboard settings",
        "Para iniciar el modo teclado, selecciona WAWIctrl Keyboard." to "To start Keyboard mode, select WAWIctrl Keyboard.",
        "Abrir Shizuku" to "Open Shizuku",
        "Shizuku no está iniciado. Inícialo para poder solicitar el permiso del mando." to "Shizuku is not running. Start it to request gamepad permission.",
        "MODO TECLADO" to "KEYBOARD MODE",
        "Idioma de la interfaz de WAWIctrl." to "WAWIctrl interface language.",
        "Cambia la paleta de colores de la aplicación." to "Change the app color palette.",
        "Pega el UUID de cada Key Map. Deja vacío un control para no asignarle una macro. Los cambios se guardan automáticamente al escribir." to "Paste the UUID for each Key Map. Leave a control blank to leave it unassigned. Changes are saved automatically as you type.",
        "ESTADÍSTICAS DE RECEPCIÓN" to "RECEPTION STATISTICS",
        "DIAGNÓSTICO DEL MANDO" to "CONTROLLER DIAGNOSTICS",
        "PAQUETES" to "PACKETS",
        "INVÁLIDOS" to "INVALID",
        "SECUENCIA" to "SEQUENCE",
        "PAQ./SEG" to "PKT/SEC",
        "INTERVALO" to "INTERVAL",
        "ANTIGUOS" to "STALE",
        "ENTRADAS DE LA 3DS" to "3DS INPUTS",
        "BOTONES" to "BUTTONS",
        "CRUCETA" to "D-PAD",
        "CIRCLE PAD" to "CIRCLE PAD",
        "PANTALLA TÁCTIL · DATOS RECIBIDOS" to "TOUCHSCREEN · RECEIVED DATA",
        "Sin tocar" to "Not touching",
        "ÚLTIMO DISPOSITIVO" to "LAST DEVICE",
        "El receptor funciona en segundo plano mientras esté iniciado. El tema de color solo cambia la apariencia y se guarda en este teléfono." to "The receiver keeps running in the background while active. Color themes are saved on this phone.",
        "Violeta" to "Purple", "Azul" to "Blue", "Esmeralda" to "Emerald", "Ámbar" to "Amber", "Rosa" to "Pink",
        "Cambiar color del programa" to "Change app color",
        "Color del programa" to "App color",
        "Cerrar" to "Close",
        "Cancelar" to "Cancel",
        "Guardar" to "Save",
        "Puerto UDP de escucha" to "UDP listening port",
        "Puerto UDP del receptor" to "Receiver UDP port",
        "Usa un valor entre 1024 y 65535 e introdúcelo también en la 3DS." to "Use a value from 1024 to 65535 and enter the same value on the 3DS.",
        "Introduce un puerto entre 1024 y 65535." to "Enter a port from 1024 to 65535.",
        "Puerto cambiado a" to "Port changed to",
        "Perfil" to "Profile",
        "Perfiles por juego" to "Per-game profiles",
        "GESTIONAR PERFILES" to "MANAGE PROFILES",
        "Guardar configuración actual" to "Save current configuration",
        "Cargar este perfil" to "Load this profile",
        "Volver" to "Back",
        "Asignación de teclas" to "Key mapping",
        "Restaurar" to "Reset",
        "Asignación predeterminada restaurada." to "Default mapping restored.",
        "Ej. F, J, SPACE, ENTER, ESC, F1 o NONE" to "E.g. F, J, SPACE, ENTER, ESC, F1 or NONE",
        "Escribe la tecla Android que debe enviar este control. Usa NONE para desactivarlo." to "Enter the Android key this control should send. Use NONE to disable it.",
        "Tecla no reconocida. Prueba F, SPACE, ENTER, ESC o F1." to "Unknown key. Try F, SPACE, ENTER, ESC or F1.",
        "Ajustes del Circle Pad" to "Circle Pad settings",
        "Se aplican al mando virtual y al umbral del modo teclado." to "These apply to the virtual gamepad and keyboard-mode threshold.",
        "Ajustes del Circle Pad guardados." to "Circle Pad settings saved.",
        "Ajustes de los joysticks guardados." to "Stick settings saved.",
        "Zona muerta" to "Dead zone",
        "Sensibilidad" to "Sensitivity",
        "Mando HID real para Android. Requiere Shizuku activo y conectar el mando virtual." to "Native Android HID gamepad. Shizuku must be active and the virtual gamepad connected.",
        "Sin Shizuku ni root. Pulsa CONFIGURAR y habilita «WAWIctrl Keyboard»." to "No Shizuku or root needed. Tap SET UP and enable «WAWIctrl Keyboard».",
        "Método habilitado. Pulsa SELECCIONAR y elige «WAWIctrl Keyboard»." to "Input method enabled. Tap SELECT and choose «WAWIctrl Keyboard».",
        "Teclado 3DS seleccionado. La app destino debe aceptar eventos de un método de entrada." to "3DS keyboard selected. The target app must accept input-method events.",
        "Las teclas se pueden personalizar con MAPEAR TECLAS. Cruceta y Circle Pad comparten asignación." to "Keys can be customized with KEY MAPPING. D-pad and Circle Pad share mappings.",
        "Ningún paquete recibido" to "No packets received",
        "No se detectó. Enciende el hotspot y actualiza." to "Not detected. Turn on the hotspot and refresh.",
        "INICIANDO RECEPTOR…" to "STARTING RECEIVER…",
        "ESCUCHANDO · esperando la 3DS" to "LISTENING · waiting for 3DS",
        "SIN PAQUETES · sigo escuchando" to "NO PACKETS · still listening",
        "RECIBIENDO DATOS · CONEXIÓN ACTIVA" to "RECEIVING DATA · CONNECTION ACTIVE",
        "INICIANDO UDP" to "STARTING UDP",
        "ESCUCHANDO EN" to "LISTENING ON",
        "RECEPTOR DETENIDO" to "RECEIVER STOPPED",
        "REINTENTAR RECEPCIÓN" to "RETRY RECEIVING",
        "COMPROBANDO SHIZUKU…" to "CHECKING SHIZUKU…",
        "SHIZUKU no está iniciado. Actívalo y vuelve a pulsar." to "Shizuku is not running. Start it and tap again.",
        "Versión de Shizuku no compatible. Actualízala." to "This Shizuku version is not supported. Update it.",
        "Solicitando permiso de Shizuku…" to "Requesting Shizuku permission…",
        "Conectando con el servicio privilegiado…" to "Connecting to privileged service…",
        "UserService no respondió; probando proceso remoto…" to "UserService did not respond; trying the remote-process fallback…",
        "Probando vía alternativa de Shizuku…" to "Trying the Shizuku fallback…",
        "SHIZUKU: conexión inválida" to "SHIZUKU: invalid connection",
        "SHIZUKU: permiso denegado" to "SHIZUKU: permission denied",
        "SHIZUKU: servicio desconectado" to "SHIZUKU: service disconnected",
        "SHIZUKU: sin conectar" to "SHIZUKU: not connected",
        "HID: se perdió la conexión con Shizuku" to "HID: Shizuku connection lost",
        "MANDO VIRTUAL DETENIDO" to "VIRTUAL GAMEPAD STOPPED",
        "Deteniendo mando virtual…" to "Stopping virtual gamepad…",
        "Permite las notificaciones para ver «WAWIctrl for Android · Servicio activo»." to "Allow notifications to see «WAWIctrl for Android · Active service».",
        "RECEPTOR ACTIVO, PERO NO SE PUDO MOSTRAR LA NOTIFICACIÓN" to "RECEIVER ACTIVE, BUT THE NOTIFICATION COULD NOT BE SHOWN",
        "Tema" to "Theme",
        "aplicado." to "applied.",
        "actual" to "current",
        "IDIOMA" to "LANGUAGE",
        "IDIOMA Y APARIENCIA" to "LANGUAGE AND APPEARANCE",
        "IDIOMA: ESPAÑOL" to "LANGUAGE: SPANISH",
        "IDIOMA: INGLÉS" to "LANGUAGE: ENGLISH",
        "CAMBIAR COLORES" to "CHANGE COLORS",
        "ENLACES" to "LINKS",
        "No se pudo abrir el enlace." to "Could not open the link.",
        "● SIN 3DS" to "● NO 3DS",
        "● 3DS RECIBIENDO" to "● 3DS RECEIVING",
        "Botón A" to "Button A", "Botón B" to "Button B", "Botón X" to "Button X", "Botón Y" to "Button Y",
        "Botón L" to "Button L", "Botón R" to "Button R",
        "Cruceta ↑ / Circle Pad ↑" to "D-pad ↑ / Circle Pad ↑",
        "Cruceta ↓ / Circle Pad ↓" to "D-pad ↓ / Circle Pad ↓",
        "Cruceta ← / Circle Pad ←" to "D-pad ← / Circle Pad ←",
        "Cruceta → / Circle Pad →" to "D-pad → / Circle Pad →",
        "NINGUNA" to "NONE",
        "Cambiar idioma a ingles" to "Switch language to English",
        "Cambiar idioma a espanol" to "Switch language to Spanish",
        "Restablecer configuración" to "Reset configuration",
        "Restablecer configuracion" to "Reset configuration",
        "Restablecer" to "Reset",
        "Se restaurarán el idioma español, el tema inicial, el puerto 4950, el modo Gamepad, las asignaciones de teclas y los ajustes del Circle Pad. La dirección IP detectada no se modifica." to "The Spanish language, default theme, port 4950, Gamepad mode, key mappings and Circle Pad settings will be restored. The detected IP address will not change.",
        "Configuración predeterminada restaurada." to "Default settings restored.",
        "Configuracion predeterminada restaurada." to "Default settings restored.",
        "nueva tecla" to "new key",
        "guardado" to "saved",
        "vacío" to "empty",
        "vacio" to "empty",
        "Modo teclado" to "Keyboard mode",
        "Modo Gamepad" to "Gamepad mode",
        "Configuración guardada en Perfil" to "Configuration saved to profile",
        "Asignacion predeterminada restaurada." to "Default mapping restored.",
    )
    private fun tr(text: String): String {
        if (languageCode != "en") return text
        if (text.contains('\n')) return text.split('\n').joinToString("\n") { tr(it) }
        englishText[text]?.let { return it }
        return when {
            text.startsWith("Puerto UDP de escucha:") -> text.replaceFirst("Puerto UDP de escucha:", "UDP listening port:")
            text.startsWith("Puerto UDP de escucha") -> text.replaceFirst("Puerto UDP de escucha", "UDP listening port")
            text.startsWith("Puerto cambiado a ") -> text.replaceFirst("Puerto cambiado a ", "Port changed to ")
            text.startsWith("INICIANDO UDP ") -> text.replaceFirst("INICIANDO UDP ", "STARTING UDP ")
            text.startsWith("ESCUCHANDO EN ") -> text.replaceFirst("ESCUCHANDO EN ", "LISTENING ON ")
            text.startsWith("Error del socket:") -> text.replaceFirst("Error del socket:", "Socket error:")
            text.startsWith("ERROR DEL SOCKET:") -> text.replaceFirst("ERROR DEL SOCKET:", "SOCKET ERROR:")
            text.startsWith("No se pudo abrir UDP ") -> text.replaceFirst("No se pudo abrir UDP ", "Could not open UDP ")
            text.startsWith("NO SE PUDO ABRIR UDP ") -> text.replaceFirst("NO SE PUDO ABRIR UDP ", "COULD NOT OPEN UDP ")
            text.startsWith("TOCANDO · X:") -> text.replaceFirst("TOCANDO ·", "TOUCHING ·")
            text.startsWith("X: ") -> text
            text.startsWith("HID: Registro enviado a Android") -> "HID: Registration sent to Android; waiting for the gamepad to appear."
            text.startsWith("HID: El proceso HID ya está iniciado") -> "HID: The process is already running."
            text.startsWith("HID: ") -> text
            text.startsWith("ERROR HID:") -> text.replaceFirst("ERROR HID:", "HID ERROR:")
            text.startsWith("No se pudo conectar con Shizuku:") -> text.replaceFirst("No se pudo conectar con Shizuku:", "Could not connect to Shizuku:")
            text.startsWith("SHIZUKU:") -> text
            text.startsWith("ANDROID DETECTA EL MANDO") -> text.replaceFirst("ANDROID DETECTA EL MANDO", "ANDROID DETECTS THE GAMEPAD")
            text.startsWith("Registro enviado, pero Android aún no enumera el mando.") -> "Registration sent, but Android has not enumerated the gamepad yet."
            text.startsWith("Tema ") && text.endsWith(" aplicado.") -> "Theme ${themeName(text.removePrefix("Tema ").removeSuffix(" aplicado."))} applied."
            text.startsWith("Configuración guardada en Perfil ") -> text.replaceFirst("Configuración guardada en Perfil ", "Configuration saved to profile ")
            text.startsWith("Configuracion guardada en Perfil ") -> text.replaceFirst("Configuracion guardada en Perfil ", "Configuration saved to profile ")
            text.startsWith("Perfil ") && text.endsWith(" cargado.") -> text.replace(" cargado.", " loaded.")
            text.startsWith("Perfil ") && text.contains(" · ") -> "Profile " + text.substringAfter("Perfil ").substringBefore(" · ") + " · " + (if (text.endsWith("guardado")) "saved" else "empty")
            text.startsWith("Perfil ") -> text.replaceFirst("Perfil ", "Profile ")
            text.startsWith("Zona muerta: ") -> text.replaceFirst("Zona muerta:", "Dead zone:")
            text.startsWith("Sensibilidad: ") -> text.replaceFirst("Sensibilidad:", "Sensitivity:")
            text.contains(" · formato incorrecto (") -> text.replace("formato incorrecto", "invalid format")
            text.startsWith("No se detectó.") -> "Not detected. Turn on the hotspot and refresh."
            text.startsWith("RECEPTOR ACTIVO, PERO NO SE PUDO MOSTRAR LA NOTIFICACIÓN:") -> text.replaceFirst("RECEPTOR ACTIVO, PERO NO SE PUDO MOSTRAR LA NOTIFICACIÓN:", "RECEIVER ACTIVE, BUT NOTIFICATION COULD NOT BE SHOWN:")
            else -> text
        }
    }

    private fun translateViewTree(view: android.view.View) {
        if (view is TextView) view.text = tr(view.text.toString())
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) translateViewTree(view.getChildAt(index))
        }
    }

    private fun themeName(name: String): String = if (languageCode == "en") {
        englishText[name] ?: name
    } else name

    private data class ThemePalette(
        val name: String,
        val background: Int,
        val card: Int,
        val muted: Int,
        val active: Int,
        val accent: Int
    )

    private val themePalettes = listOf(
        ThemePalette("Violeta", Color.rgb(11, 13, 18), Color.rgb(21, 27, 39), Color.rgb(147, 157, 177), Color.rgb(49, 190, 139), Color.rgb(155, 140, 255)),
        ThemePalette("Azul", Color.rgb(9, 15, 24), Color.rgb(19, 31, 47), Color.rgb(145, 166, 190), Color.rgb(49, 190, 139), Color.rgb(75, 166, 255)),
        ThemePalette("Esmeralda", Color.rgb(9, 17, 14), Color.rgb(20, 34, 28), Color.rgb(151, 175, 163), Color.rgb(55, 207, 148), Color.rgb(67, 197, 145)),
        ThemePalette("Ámbar", Color.rgb(20, 16, 10), Color.rgb(39, 32, 21), Color.rgb(183, 169, 143), Color.rgb(83, 202, 151), Color.rgb(239, 181, 68)),
        ThemePalette("Rosa", Color.rgb(20, 11, 19), Color.rgb(39, 23, 37), Color.rgb(181, 157, 177), Color.rgb(55, 199, 147), Color.rgb(231, 123, 194))
    )
    private var themeIndex = 0
    private var selectedSection = "connection"
    private val currentPalette: ThemePalette get() = themePalettes[themeIndex.coerceIn(themePalettes.indices)]
    private val bgColor: Int get() = currentPalette.background
    private val cardColor: Int get() = currentPalette.card
    private val mutedColor: Int get() = currentPalette.muted
    private val activeColor: Int get() = currentPalette.active
    private val accentColor: Int get() = currentPalette.accent
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hidOutputThread = HandlerThread("WAWIctrl-HID-Output").apply { start() }
    private val hidOutputHandler = Handler(hidOutputThread.looper)
    @Volatile private var hidOutputGeneration = 0L
    private val hidOutputGenerationLock = Any()
    private data class PendingHidReport(
        val report: ByteArray,
        val deduplicate: Boolean,
        val generation: Long
    )
    private val latestGamepadReport = AtomicReference<PendingHidReport?>(null)
    private val latestKeyboardReport = AtomicReference<PendingHidReport?>(null)
    private val gamepadDrainScheduled = AtomicBoolean(false)
    private val keyboardDrainScheduled = AtomicBoolean(false)

    private lateinit var statusView: TextView
    private lateinit var addressView: TextView
    private lateinit var connectionIndicatorView: TextView
    private lateinit var portInfoView: TextView
    private lateinit var portButton: Button
    private lateinit var senderView: TextView
    private lateinit var packetCountView: TextView
    private lateinit var invalidCountView: TextView
    private lateinit var packetRateView: TextView
    private lateinit var intervalView: TextView
    private lateinit var staleCountView: TextView
    private lateinit var sequenceView: TextView
    private lateinit var axisView: TextView
    private lateinit var touchValueView: TextView
    private lateinit var receiverButton: Button
    private lateinit var modeStatusView: TextView
    private lateinit var keyboardActionsView: LinearLayout
    private lateinit var gamepadModeButton: Button
    private lateinit var keyboardModeButton: Button
    private lateinit var configureKeyboardButton: Button
    private lateinit var selectKeyboardButton: Button
    private lateinit var mapKeyboardButton: Button
    private lateinit var tuneCirclePadButton: Button
    private lateinit var hidStatusView: TextView
    private lateinit var hidButton: Button
    private lateinit var circlePadView: CirclePadView
    private lateinit var rightStickView: CirclePadView
    private lateinit var rightStickAxisView: TextView
    private lateinit var new3dsCStickView: TextView
    private lateinit var motionStatusView: TextView
    private lateinit var motionAccelView: TextView
    private lateinit var motionGyroView: TextView
    private lateinit var motionOutputView: TextView
    @Volatile private var keyboardHidReady = false
    @Volatile private var keyboardRegistrationRequested = false
    @Volatile private var keyboardRegistrationAttempted = false
    @Volatile private var motionInputDeviceSensorsStarting = false
    private var motionSensorManager: SensorManager? = null
    private var motionSensorDeviceId = -1
    private var motionSensorHandlerThread: HandlerThread? = null
    private var motionSensorHandler: Handler? = null
    private var motionInputSensors: List<Sensor> = emptyList()
    private val motionSensorEventListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            MotionSensorInputBridge.recordAndroidSensorEvent(
                event.sensor.type, event.values, event.timestamp
            )
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    private lateinit var touchPanelView: TouchPanelView

    private val indicators = linkedMapOf<String, TextView>()
    private val indicatorPressedStates = mutableMapOf<String, Boolean>()
    private val inputUiRefreshGate = ControllerPacketUiRefreshGate()
    private var lastSentHidReport: ByteArray? = null
    private var lastSentMouseReport: ByteArray? = null
    @Volatile private var heldMouseButtons = 0
    @Volatile private var lastSlowHidWriteEventAtMs = 0L
    @Volatile private var lastMouseButtons = 0
    private val mouseReleaseTask = Runnable {
        lastMouseButtons = heldMouseButtons
        if (hidActive) sendHidReport(byteArrayOf(heldMouseButtons.toByte(), 0, 0), deduplicate = false)
    }
    private val motionInputReleaseTask = Runnable { releaseMotionOutputsAfterTimeout() }
    @Volatile private var packetCount = 0L
    private var invalidCount = 0L
    private var staleCount = 0L
    @Volatile private var lastPacketAt = 0L
    @Volatile private var lastInterPacketIntervalMs = 0L
    private var rateBaselineAt = 0L
    private var rateBaselineCount = 0L
    @Volatile private var listening = false
    private var udpPort = 4950
    private var addressText = "Buscando dirección IPv4…"
    private var currentStatusText = "INICIANDO RECEPTOR…"
    private var currentStatusMuted = true
    @Volatile private var lastPacket: ControllerPacket? = null
    private var lastPacketSource = "Ningún paquete recibido"

    private enum class ControlMode { GAMEPAD, KEYBOARD }
    @Volatile private var controlMode = ControlMode.GAMEPAD
    private var autoStartWaitingForShizuku = false
    private var autoStartWaitingForKeyboard = false

    @Volatile private var hidService: IHidUserService? = null
    @Volatile private var hidRemoteProcessController: ShizukuRemoteProcessHidController? = null
    @Volatile private var hidActive = false
    private var hidStarting = false
    @Volatile private var hidBound = false
    private var hidWaitingForDevice = false
    private var hidInputListenerRegistered = false
    private var hidDeviceId: Int? = null
    private val inputManager: InputManager by lazy {
        getSystemService(INPUT_SERVICE) as InputManager
    }
    private val virtualGamepadName = "WAWIctrl Gamepad"
    private val hidRegistrationTimeout = Runnable {
        if (hidWaitingForDevice && !hidActive) {
            stopHidController("ERROR HID: Android no enumeró el mando en 8 segundos.")
        }
    }
    private val keyboardRegistrationTimeout = Runnable {
        if (keyboardRegistrationRequested && !keyboardHidReady) {
            keyboardRegistrationRequested = false
            setHidStatus("TECLADO HID: Android no lo enumeró en 5 segundos.", muted = true)
        }
    }
    private val hidUserServiceBindTimeout = Runnable {
        if (hidStarting && hidBound && hidService == null && hidRemoteProcessController == null) {
            startRemoteProcessFallback("UserService no respondió durante el inicio.")
        }
    }
    private val hidInputDeviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            handleHidInputDeviceUpdate()
        }

        override fun onInputDeviceChanged(deviceId: Int) {
            handleHidInputDeviceUpdate()
        }

        override fun onInputDeviceRemoved(deviceId: Int) {
            handleHidInputDeviceUpdate()
            if (hidDeviceId == deviceId && hidActive) {
                hidDeviceId = null
                stopHidController("ERROR HID: Android dejó de detectar el mando.")
            }
        }
    }
    private var currentHidStatusText = "SHIZUKU: sin conectar"
    private var currentHidStatusMuted = true
    @Volatile private var neutralSentForDisconnect = false
    private val shizukuRequestCode = 3401

    private val hidUserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(packageName, HidUserService::class.java.name)
        ).daemon(false).tag("3ds-controller-hid").processNameSuffix("hid").debuggable(false).version(8)
    }

    private val hidServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            mainHandler.removeCallbacks(hidUserServiceBindTimeout)

            // A late UserService callback must not start a second HID device after
            // the remote-process fallback has already taken over.
            if (hidRemoteProcessController != null || !hidStarting) {
                try {
                    if (Shizuku.pingBinder()) {
                        Shizuku.unbindUserService(hidUserServiceArgs, this, true)
                    }
                } catch (_: Exception) {
                }
                hidBound = false
                return
            }

            if (binder == null || !binder.pingBinder()) {
                startRemoteProcessFallback("Shizuku devolvió una conexión UserService inválida.")
                return
            }
            val remote = IHidUserService.Stub.asInterface(binder)
            hidService = remote
            ControllerDiagnostics.setHidBackend("UserService")
            Thread({
                try {
                    val result = remote.startDevice()
                    attachMotionInputDeviceIfEnabled(remote = remote)
                    runOnUiThread {
                        if (!hidActive && hidRemoteProcessController == null) {
                            setHidStatus("HID: $result", muted = true)
                            handleHidInputDeviceUpdate()
                            if (hidWaitingForDevice && !hidActive) {
                                mainHandler.removeCallbacks(hidRegistrationTimeout)
                                mainHandler.postDelayed(hidRegistrationTimeout, 8_000L)
                            }
                        }
                    }
                } catch (e: Exception) {
                    try { remote.stopDevice() } catch (_: Exception) {}
                    runOnUiThread {
                        if (hidRemoteProcessController == null && Shizuku.pingBinder()) {
                            hidService = null
                            startRemoteProcessFallback(
                                "UserService no pudo inicializar HID: ${e.message ?: e.javaClass.simpleName}"
                            )
                        } else {
                            stopHidController("ERROR HID: ${e.message ?: e.javaClass.simpleName}")
                        }
                    }
                }
            }, "3DS-HID-Register").start()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            val shouldFallback = hidBound && hidRemoteProcessController == null
            resetHidReportDeduplication()
            hidService = null
            hidActive = false
            hidStarting = shouldFallback
            hidWaitingForDevice = false
            hidBound = false
            mainHandler.removeCallbacks(hidUserServiceBindTimeout)
            mainHandler.removeCallbacks(hidRegistrationTimeout)
            unregisterHidInputListener()
            runOnUiThread {
                if (shouldFallback && Shizuku.pingBinder()) {
                    startRemoteProcessFallback("UserService se desconectó.")
                } else {
                    if (::hidButton.isInitialized) hidButton.text = tr("CONECTAR MANDO VIRTUAL")
                    setHidStatus("SHIZUKU: servicio desconectado", muted = true)
                }
            }
        }
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == shizukuRequestCode) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                bindHidUserService()
            } else {
                hidStarting = false
                setHidStatus("SHIZUKU: permiso denegado", muted = true)
            }
        }
    }

    private val statusTicker = object : Runnable {
        override fun run() {
            val now = android.os.SystemClock.elapsedRealtime()
            if (listening) {
                val elapsed = if (lastPacketAt == 0L) Long.MAX_VALUE else now - lastPacketAt
                when {
                    lastPacketAt == 0L -> setStatus("ESCUCHANDO · esperando la 3DS", muted = true)
                    elapsed > 1800L -> {
                        setStatus("SIN PAQUETES · sigo escuchando", muted = true)
                        if (!neutralSentForDisconnect) {
                            releaseAllControls()
                            neutralSentForDisconnect = true
                        }
                    }
                    else -> setStatus("RECIBIENDO DATOS · CONEXIÓN ACTIVA", muted = false)
                }
            }
            updateConnectionIndicator(now)
            if (::packetRateView.isInitialized) {
                val deltaMs = (now - rateBaselineAt).coerceAtLeast(1L)
                if (rateBaselineAt == 0L || deltaMs >= 1000L) {
                    val rate = ((packetCount - rateBaselineCount) * 1000L / deltaMs).coerceAtLeast(0L)
                    packetRateView.text = "$rate/s"
                    rateBaselineAt = now
                    rateBaselineCount = packetCount
                }
                intervalView.text = if (lastInterPacketIntervalMs > 0L) "${lastInterPacketIntervalMs} ms" else "—"
                staleCountView.text = staleCount.toString()
            }
            if (::motionStatusView.isInitialized) updateMotionInputMonitor(now)
            mainHandler.postDelayed(this, 500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controlMode = if (getPreferences(MODE_PRIVATE).getString("control_mode", "GAMEPAD") == "KEYBOARD") {
            ControlMode.KEYBOARD
        } else {
            ControlMode.GAMEPAD
        }
        ControllerTuningStore.load(this)
        MotionControlSettingsStore.load(this)
        motionKeyboardMappings = KeyboardMappingStore.load(this)
        themeIndex = getPreferences(MODE_PRIVATE).getInt("theme_palette", 0).coerceIn(themePalettes.indices)
        languageCode = getPreferences(MODE_PRIVATE).getString("ui_language", "es")?.takeIf { it == "en" } ?: "es"
        udpPort = getPreferences(MODE_PRIVATE).getInt("udp_port", 4950).takeIf { it in 1024..65535 } ?: 4950
        requestNotificationPermissionIfNeeded()
        ControllerDiagnostics.setControlMode(controlMode.name)
        buildScreen()
        mainHandler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                val completed = getPreferences(MODE_PRIVATE).getBoolean("tutorial_completed", false)
                if (completed) showBatteryOptimizationWarningIfNeeded()
                else showTutorialStep(0, firstRun = true)
            }
        }, 700L)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        refreshLocalAddresses()
        ControllerPacketRouter.register(this)
        MotionPacketRouter.register(this)
        startReceiver()
        mainHandler.post(statusTicker)
        mainHandler.postDelayed({ attemptAutoStartLastMode() }, 1800L)
    }

    override fun onResume() {
        super.onResume()
        refreshMotionTouchStatus()
        if (::modeStatusView.isInitialized) updateControlModeUi()

        if (autoStartWaitingForShizuku && (controlMode == ControlMode.GAMEPAD || motionNeedsHid())) {
            mainHandler.postDelayed({
                if (autoStartWaitingForShizuku && Shizuku.pingBinder()) {
                    autoStartWaitingForShizuku = false
                    toggleHidController()
                }
            }, 700L)
        }

        if (autoStartWaitingForKeyboard && controlMode == ControlMode.KEYBOARD) {
            val (enabled, selected) = keyboardImeState()
            if (enabled) {
                autoStartWaitingForKeyboard = false
                if (!selected) showKeyboardPicker()
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(statusTicker)
        ControllerPacketRouter.unregister(this)
        MotionPacketRouter.unregister(this)
        mainHandler.removeCallbacks(motionInputReleaseTask)
        listening = false
        // The foreground service owns the UDP socket and intentionally survives Activity
        // destruction. Only UI/HID resources belong to this Activity.
        releaseAllControls()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        cleanupHidController()
        hidOutputHandler.post { hidOutputThread.quitSafely() }
        super.onDestroy()
    }

    private fun buildScreen() {
        indicators.clear()
        indicatorPressedStates.clear()
        window.decorView.setBackgroundColor(bgColor)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgColor)
            clipToPadding = false
            isFillViewport = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(28))
        }
        scroll.addView(content)
        setContentView(scroll)
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(0, bars.top, 0, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            }
            insets
        }

        // Encabezado principal. Idioma y apariencia se gestionan desde Ajustes.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(label("WAWIctrl for Android", 24f, Color.WHITE, true))
        heading.addView(label("RECEPTOR UDP · GAMEPAD + TECLADO", 10f, mutedColor, true).apply {
            letterSpacing = 0.10f
            setPadding(0, dp(3), 0, 0)
        })
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(header, verticalParams(bottom = 16))

        // Navegación por secciones. Cambiar de sección no detiene UDP ni HID.
        val connectionPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val inputsPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val diagnosticsPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val settingsPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(sectionTitle("PREFERENCIAS"))
        }

        val appearanceCard = card()
        appearanceCard.addView(label("IDIOMA Y APARIENCIA", 11f, mutedColor, true))
        val languageButton = Button(this).apply {
            text = tr(if (languageCode == "es") "IDIOMA: ESPAÑOL" else "IDIOMA: INGLÉS")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener {
                languageCode = if (languageCode == "es") "en" else "es"
                getPreferences(MODE_PRIVATE).edit().putString("ui_language", languageCode).apply()
                buildScreen()
                if (listening) updateControllerStatusService()
            }
        }
        appearanceCard.addView(languageButton, verticalParams(top = 7))
        appearanceCard.addView(label("Idioma de la interfaz de WAWIctrl.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(5))
        })
        val themeButton = Button(this).apply {
            text = tr("CAMBIAR COLORES")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showThemePicker() }
        }
        appearanceCard.addView(themeButton, verticalParams(top = 5))
        appearanceCard.addView(label("Cambia la paleta de colores de la aplicación.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(5))
        })
        settingsPage.addView(appearanceCard, verticalParams(bottom = 12))

        val backgroundCard = card()
        backgroundCard.addView(label("INICIO Y SEGUNDO PLANO", 11f, mutedColor, true))
        val autoStartSwitch = Switch(this).apply {
            text = tr("INICIAR AUTOMÁTICAMENTE")
            setTextColor(Color.WHITE)
            isChecked = getPreferences(MODE_PRIVATE).getBoolean("auto_start_last_mode", false)
            setOnCheckedChangeListener { _, enabled ->
                getPreferences(MODE_PRIVATE).edit().putBoolean("auto_start_last_mode", enabled).apply()
            }
        }
        backgroundCard.addView(autoStartSwitch, verticalParams(top = 5))
        backgroundCard.addView(label("Al abrir WAWIctrl, prepara el último modo utilizado. Android puede pedir confirmación para Shizuku o el teclado.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(7))
        })
        val batteryButton = Button(this).apply {
            text = tr("EXCLUIR DE OPTIMIZACIÓN DE BATERÍA")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { openBatteryOptimizationSettings() }
        }
        backgroundCard.addView(batteryButton, verticalParams(top = 4))
        backgroundCard.addView(label("Abre los ajustes del sistema para permitir que WAWIctrl siga activo en segundo plano.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(7))
        })
        val notificationsButton = Button(this).apply {
            text = tr("NOTIFICACIONES DE WAWICTRL")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { openNotificationSettings() }
        }
        backgroundCard.addView(notificationsButton, verticalParams(top = 4))
        backgroundCard.addView(label("Abre los ajustes de Android para activar o desactivar todas las notificaciones de la aplicación.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(5))
        })
        settingsPage.addView(backgroundCard, verticalParams(bottom = 12))

        val maintenanceCard = card()
        maintenanceCard.addView(label("MANTENIMIENTO", 11f, mutedColor, true))
        val tutorialRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }
        val tutorialButton = Button(this).apply {
            text = tr("TUTORIAL")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showTutorialStep(0, firstRun = false) }
        }
        val extraTutorialButton = Button(this).apply {
            text = tr("GUIAS")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showAdditionalTutorialMenu() }
        }
        tutorialRow.addView(tutorialButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            marginEnd = dp(4)
        })
        tutorialRow.addView(extraTutorialButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            marginStart = dp(4)
        })
        maintenanceCard.addView(tutorialRow, verticalParams(top = 7, bottom = 5))
        val resetButton = Button(this).apply {
            text = "RESTABLECER CONFIGURACIÓN"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showResetConfigurationDialog() }
        }
        maintenanceCard.addView(resetButton, verticalParams(top = 7))
        maintenanceCard.addView(label("Restaura los ajustes de WAWIctrl en este teléfono.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(5))
        })
        settingsPage.addView(maintenanceCard, verticalParams(bottom = 12))

        val pageContainers = linkedMapOf(
            "connection" to connectionPage,
            "inputs" to inputsPage,
            "diagnostics" to diagnosticsPage,
            "settings" to settingsPage
        )
        val navigationButtons = linkedMapOf<String, Button>()
        var selectSection: (String) -> Unit = {}

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(cardColor, 14)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }

        val navItems = if (languageCode == "es") {
            listOf(
                "connection" to "CONEXIÓN",
                "inputs" to "INPUTS",
                "diagnostics" to "DIAGNÓSTICO",
                "settings" to "AJUSTES"
            )
        } else {
            listOf(
                "connection" to "CONNECTION",
                "inputs" to "INPUTS",
                "diagnostics" to "DIAGNOSTICS",
                "settings" to "SETTINGS"
            )
        }

        navItems.forEach { (id, title) ->
            val button = Button(this).apply {
                text = title
                textSize = 9f
                typeface = Typeface.create(typeface, Typeface.BOLD)
                minWidth = 0
                minHeight = dp(45)
                setPadding(dp(2), 0, dp(2), 0)
                setTextColor(Color.WHITE)
                setOnClickListener { selectSection(id) }
            }
            navigationButtons[id] = button
            navigation.addView(
                button,
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginEnd = dp(2)
                }
            )
        }

        content.addView(navigation, verticalParams(bottom = 12))
        pageContainers.values.forEach { page ->
            content.addView(page, verticalParams(bottom = 12))
        }

        selectSection = { requested ->
            selectedSection = if (pageContainers.containsKey(requested)) requested else "connection"
            pageContainers.forEach { (id, page) ->
                page.visibility = if (id == selectedSection) {
                    android.view.View.VISIBLE
                } else {
                    android.view.View.GONE
                }
            }
            navigationButtons.forEach { (id, button) ->
                button.background = tintBackground(
                    if (id == selectedSection) accentColor else cardColor,
                    12
                )
            }
            scroll.smoothScrollTo(0, 0)
        }
        selectSection(selectedSection)


        // Estado general y control de inicio/detención del receptor.
        val connectionCard = card()
        connectionCard.addView(label("CONEXIÓN", 11f, mutedColor, true))
        statusView = label(currentStatusText, 13f, if (currentStatusMuted) mutedColor else activeColor, true).apply {
            setPadding(0, dp(7), 0, dp(10))
        }
        connectionCard.addView(statusView)
        receiverButton = Button(this).apply {
            text = if (listening) "DETENER RECEPTOR" else "INICIAR RECEPTOR"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(accentColor, 14))
            setOnClickListener { toggleReceiver() }
        }
        connectionCard.addView(receiverButton)
        connectionPage.addView(connectionCard, verticalParams(bottom = 12))

        // Selección del modo y herramientas asociadas.
        val modeCard = card()
        modeCard.addView(label("MODO DE CONTROL", 11f, mutedColor, true))
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        gamepadModeButton = Button(this).apply {
            text = "GAMEPAD"
            setTextColor(Color.WHITE)
            setOnClickListener { setControlMode(ControlMode.GAMEPAD) }
        }
        keyboardModeButton = Button(this).apply {
            text = "TECLADO"
            setTextColor(Color.WHITE)
            setOnClickListener { setControlMode(ControlMode.KEYBOARD) }
        }
        modeRow.addView(gamepadModeButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        modeRow.addView(keyboardModeButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        modeCard.addView(modeRow, verticalParams(top = 6))

        modeStatusView = label("", 11f, mutedColor, false).apply {
            setPadding(0, dp(7), 0, dp(8))
        }
        modeCard.addView(modeStatusView)

        keyboardActionsView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        configureKeyboardButton = Button(this).apply {
            text = "CONFIGURAR"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { openKeyboardSettings() }
        }
        selectKeyboardButton = Button(this).apply {
            text = "SELECCIONAR"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showKeyboardPicker() }
        }
        val keyboardSetupRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        keyboardSetupRow.addView(configureKeyboardButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        keyboardSetupRow.addView(selectKeyboardButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        keyboardActionsView.addView(keyboardSetupRow)
        keyboardActionsView.addView(label("INTEGRACIÓN CON KEY MAPPER", 11f, mutedColor, true).apply {
            setPadding(0, dp(7), 0, dp(2))
        })
        val keyMapperSwitch = Switch(this).apply {
            text = tr("Integración con Key Mapper")
            setTextColor(Color.WHITE)
            isChecked = KeyMapperIntegrationStore.isEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, enabled ->
                KeyMapperIntegrationStore.setEnabled(this@MainActivity, enabled)
            }
        }
        keyboardActionsView.addView(keyMapperSwitch, verticalParams(top = 3))
        keyboardActionsView.addView(label("Envía una señal a Key Mapper al presionar un control. Requiere habilitar «Allow other apps to trigger this key map» en cada macro.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(5))
        })
        val keyMapperConfigButton = Button(this).apply {
            text = tr("CONFIGURAR UUID DE KEY MAPPER")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showKeyMapperConfigurationDialog() }
        }
        keyboardActionsView.addView(keyMapperConfigButton, verticalParams(top = 3))
        modeCard.addView(keyboardActionsView, verticalParams(top = 6))

        val controllerSettingsCard = card()
        controllerSettingsCard.addView(label("CONFIGURACIÓN DEL CONTROLADOR", 11f, mutedColor, true))
        mapKeyboardButton = Button(this).apply {
            text = tr("MAPEAR TECLAS")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showKeyboardMappingDialog() }
        }
        controllerSettingsCard.addView(mapKeyboardButton, verticalParams(top = 6))
        controllerSettingsCard.addView(label("Edita las teclas que envía el modo teclado.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(7))
        })
        val profilesButton = Button(this).apply {
            text = tr("PERFILES")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showControllerProfilesDialog() }
        }
        controllerSettingsCard.addView(profilesButton, verticalParams(top = 4))
        controllerSettingsCard.addView(label("Guarda o carga configuraciones para distintos juegos.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(7))
        })
        tuneCirclePadButton = Button(this).apply {
            text = tr("AJUSTAR JOYSTICKS")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showControllerTuningDialog() }
        }
        val touchpadSensitivityButton = Button(this).apply {
            text = tr("SENSIBILIDAD DEL TOUCHPAD")
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showTouchpadSensitivityDialog() }
        }
        val tuningButtonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(tuneCirclePadButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) })
            addView(touchpadSensitivityButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(4) })
        }
        controllerSettingsCard.addView(tuningButtonsRow, verticalParams(top = 4))
        val motionControlsButton = Button(this).apply {
            text = tr("CONTROLES POR MOVIMIENTO")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showMotionControlsDialog() }
        }
        controllerSettingsCard.addView(motionControlsButton, verticalParams(top = 5))
        controllerSettingsCard.addView(label("Ajusta los joysticks y la sensibilidad del touchpad.", 11f, mutedColor, false).apply {
            setPadding(0, dp(2), 0, dp(5))
        })
        settingsPage.addView(controllerSettingsCard, verticalParams(bottom = 12))

        val linksCard = card()
        linksCard.addView(label(tr("ENLACES"), 11f, mutedColor, true))
        val linksRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val githubButton = Button(this).apply {
            text = "GITHUB"
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            setBackground(tintBackground(cardColor, 14))
            setCompoundDrawablesRelativeWithIntrinsicBounds(
                resources.getDrawable(R.drawable.ic_github, getTheme()), null, null, null
            )
            compoundDrawablePadding = dp(10)
            setPadding(dp(18), paddingTop, dp(18), paddingBottom)
            setOnClickListener {
                openExternalLink("https://github.com/soka575-wawa/WAWIctrl")
            }
        }
        val instagramButton = Button(this).apply {
            text = "INSTAGRAM"
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            setBackground(tintBackground(cardColor, 14))
            setCompoundDrawablesRelativeWithIntrinsicBounds(
                resources.getDrawable(R.drawable.ic_instagram, getTheme()), null, null, null
            )
            compoundDrawablePadding = dp(10)
            setPadding(dp(18), paddingTop, dp(18), paddingBottom)
            setOnClickListener {
                openExternalLink("https://www.instagram.com/_soka575_/")
            }
        }
        val githubColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        githubColumn.addView(githubButton, LinearLayout.LayoutParams(-1, dp(48)))
        githubColumn.addView(label("Abre el repositorio del código y las versiones.", 10f, mutedColor, false).apply {
            setPadding(dp(2), dp(3), dp(2), 0)
        })
        val instagramColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        instagramColumn.addView(instagramButton, LinearLayout.LayoutParams(-1, dp(48)))
        instagramColumn.addView(label("Abre el perfil de Instagram del proyecto.", 10f, mutedColor, false).apply {
            setPadding(dp(2), dp(3), dp(2), 0)
        })
        linksRow.addView(githubColumn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        linksRow.addView(instagramColumn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        linksCard.addView(linksRow, verticalParams(top = 7))
        settingsPage.addView(linksCard, verticalParams(top = 10, bottom = 12))

        connectionPage.addView(modeCard, verticalParams(bottom = 12))

        // Mando virtual HID, independiente del receptor UDP.
        val hidCard = card()
        hidCard.addView(label("MANDO VIRTUAL ANDROID", 11f, mutedColor, true))
        hidStatusView = label(currentHidStatusText, 13f, if (currentHidStatusMuted) mutedColor else activeColor, true).apply {
            setPadding(0, dp(7), 0, dp(5))
        }
        hidCard.addView(hidStatusView)
        hidButton = Button(this).apply {
            text = if (hidActive || hidStarting || hidBound) "DETENER MANDO VIRTUAL" else "CONECTAR MANDO VIRTUAL"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(accentColor, 14))
            setOnClickListener { toggleHidController() }
        }
        hidCard.addView(hidButton)
        hidCard.addView(label("Necesita Shizuku activo y permiso concedido. Registra un gamepad, ratón y teclado HID virtuales.", 11f, mutedColor, false).apply {
            setPadding(0, dp(7), 0, 0)
        })
        connectionPage.addView(hidCard, verticalParams(bottom = 12))

        // Dirección de red e información del puerto.
        val ipCard = card()
        ipCard.addView(label("RED LOCAL", 11f, mutedColor, true))
        addressView = label(addressText, 17f, Color.WHITE, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(7), 0, dp(4))
        }
        ipCard.addView(addressView)
        ipCard.addView(label("Esta es la dirección que debe usar la 3DS como IP del receptor.", 11f, mutedColor, false))
        connectionIndicatorView = label("● SIN 3DS", 10f, mutedColor, true).apply {
            setPadding(0, dp(7), 0, dp(1))
        }
        ipCard.addView(connectionIndicatorView)
        portInfoView = label("Puerto UDP de escucha: $udpPort", 12f, mutedColor, true).apply {
            setPadding(0, dp(8), 0, dp(3))
        }
        ipCard.addView(portInfoView)
        portButton = Button(this).apply {
            text = "CAMBIAR PUERTO UDP"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(accentColor, 14))
            setOnClickListener { showUdpPortDialog() }
        }
        ipCard.addView(portButton, verticalParams(top = 5))
        val refreshButton = Button(this).apply {
            text = "ACTUALIZAR DIRECCIÓN IP"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { refreshLocalAddresses() }
        }
        ipCard.addView(refreshButton, verticalParams(top = 5))
        connectionPage.addView(ipCard, verticalParams(bottom = 14))

        // Estadísticas resumidas: se mantienen separadas del monitor de entradas.
        diagnosticsPage.addView(sectionTitle("ESTADÍSTICAS DE RECEPCIÓN"))
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        packetCountView = statCard(stats, "PAQUETES", packetCount.toString())
        invalidCountView = statCard(stats, "INVÁLIDOS", invalidCount.toString())
        sequenceView = statCard(stats, "SECUENCIA", lastPacket?.sequence?.toString() ?: "—")
        diagnosticsPage.addView(stats, verticalParams(bottom = 7))
        val liveStats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        packetRateView = statCard(liveStats, "PAQ./SEG", "0/s")
        intervalView = statCard(liveStats, "INTERVALO", "—")
        staleCountView = statCard(liveStats, "ANTIGUOS", staleCount.toString())
        diagnosticsPage.addView(liveStats, verticalParams(bottom = 8))

        val diagnosticsButton = Button(this).apply {
            text = "DIAGNÓSTICO DEL MANDO"
            setTextColor(Color.WHITE)
            setBackground(tintBackground(accentColor, 14))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, DiagnosticsActivity::class.java).apply {
                    putExtra(DiagnosticsActivity.EXTRA_LANGUAGE, languageCode)
                    putExtra(DiagnosticsActivity.EXTRA_THEME, themeIndex)
                })
            }
        }
        diagnosticsPage.addView(diagnosticsButton, verticalParams(bottom = 14))

        // Monitor de botones, cruceta, Circle Pad y datos táctiles recibidos.
        val inputCard = card()
        inputCard.addView(label("ENTRADAS DE LA 3DS", 11f, mutedColor, true))
        inputCard.addView(sectionTitle("BOTONES"))
        addIndicatorRow(inputCard, listOf("A", "B", "X", "Y"))
        addIndicatorRow(inputCard, listOf("L", "R", "START", "SELECT"))

        inputCard.addView(sectionTitle("CRUCETA"))
        addIndicatorRow(inputCard, listOf("↑", "↓", "←", "→"), compact = true)

        inputCard.addView(sectionTitle("GATILLOS Y CLICS"))
        addIndicatorRow(inputCard, listOf("L2", "R2", "L3", "R3"), compact = true)

        inputCard.addView(sectionTitle("MACROS"))
        addIndicatorRow(inputCard, listOf("M1", "M2", "M3", "M4"), compact = true)

        inputCard.addView(sectionTitle("ENTRADAS NEW 3DS"))
        addIndicatorRow(inputCard, listOf("ZL", "ZR"), compact = true)
        new3dsCStickView = label("NEW 3DS: NO ACTIVADO", 12f, mutedColor, true).apply {
            gravity = android.view.Gravity.CENTER
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(4), 0, dp(8))
        }
        inputCard.addView(new3dsCStickView)

        inputCard.addView(sectionTitle("SENSORES DE MOVIMIENTO · 3DMS"))
        motionStatusView = label("3DMS: ESPERANDO PAQUETES", 12f, mutedColor, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(3), 0, dp(4))
        }
        motionAccelView = label("ACC RAW · X: —  Y: —  Z: —", 11f, mutedColor, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(2), 0, dp(2))
        }
        motionGyroView = label("GYRO RAW · X: —  Y: —  Z: —", 11f, mutedColor, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(2), 0, dp(2))
        }
        motionOutputView = label("RX: 0 pkt · 0 muestras · broadcast app: 0", 10f, mutedColor, false).apply {
            setPadding(0, dp(3), 0, dp(8))
        }
        inputCard.addView(motionStatusView)
        inputCard.addView(motionAccelView)
        inputCard.addView(motionGyroView)
        inputCard.addView(motionOutputView)

        // Los dos sticks comparten una fila con columnas del mismo ancho y vistas de igual altura.
        val sticksRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }

        val circlePadColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        circlePadColumn.addView(label("CIRCLE PAD", 11f, mutedColor, true).apply {
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(4), 0, dp(2))
        }, LinearLayout.LayoutParams(-1, -2))
        circlePadView = CirclePadView(this).apply { minimumHeight = dp(140) }
        circlePadView.setThemeColors(cardColor, mutedColor, accentColor)
        circlePadColumn.addView(circlePadView, LinearLayout.LayoutParams(-1, dp(140)))
        axisView = label("X: 0     Y: 0", 12f, mutedColor, true).apply {
            typeface = Typeface.MONOSPACE
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(3), 0, dp(10))
        }
        circlePadColumn.addView(axisView, LinearLayout.LayoutParams(-1, -2))

        val rightStickColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        rightStickColumn.addView(label("STICK DERECHO", 11f, mutedColor, true).apply {
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(4), 0, dp(2))
        }, LinearLayout.LayoutParams(-1, -2))
        rightStickView = CirclePadView(this).apply { minimumHeight = dp(140) }
        rightStickView.setThemeColors(cardColor, mutedColor, accentColor)
        rightStickColumn.addView(rightStickView, LinearLayout.LayoutParams(-1, dp(140)))
        rightStickAxisView = label("X: 0     Y: 0", 12f, mutedColor, true).apply {
            typeface = Typeface.MONOSPACE
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(3), 0, dp(10))
        }
        rightStickColumn.addView(rightStickAxisView, LinearLayout.LayoutParams(-1, -2))

        sticksRow.addView(circlePadColumn, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginEnd = dp(4)
        })
        sticksRow.addView(rightStickColumn, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = dp(4)
        })
        inputCard.addView(sticksRow, verticalParams(bottom = 10))

        inputCard.addView(sectionTitle("PANTALLA TÁCTIL · DATOS RECIBIDOS"))
        touchPanelView = TouchPanelView(this)
        touchPanelView.setThemeColors(cardColor, mutedColor, activeColor)
        inputCard.addView(touchPanelView, LinearLayout.LayoutParams(-1, dp(150)))
        touchValueView = label("Sin tocar", 12f, mutedColor, true).apply {
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(5), 0, dp(4))
        }
        inputCard.addView(touchValueView)
        inputsPage.addView(inputCard, verticalParams(bottom = 12))

        // Diagnóstico de origen del datagrama recibido.
        val sourceCard = card()
        sourceCard.addView(label("ÚLTIMO DISPOSITIVO", 11f, mutedColor, true))
        senderView = label(lastPacketSource, 13f, Color.WHITE, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(6), 0, 0)
        }
        sourceCard.addView(senderView)
        diagnosticsPage.addView(sourceCard, verticalParams(bottom = 12))

        diagnosticsPage.addView(label("El receptor funciona en segundo plano mientras esté iniciado. El tema de color solo cambia la apariencia y se guarda en este teléfono.", 10f, mutedColor, false).apply {
            gravity = android.view.Gravity.CENTER
            setPadding(dp(8), dp(3), dp(8), 0)
        })

        updateControlModeUi()
        setHidStatus(currentHidStatusText, currentHidStatusMuted)
        packetCountView.text = packetCount.toString()
        invalidCountView.text = invalidCount.toString()
        staleCountView.text = staleCount.toString()
        lastPacket?.let { showPacket(lastPacketSource, it) }
        setStatus(currentStatusText, currentStatusMuted)
        translateViewTree(content)
        val initialNow = android.os.SystemClock.elapsedRealtime()
        updateConnectionIndicator(initialNow)
        updateMotionInputMonitor(initialNow)
    }

    private fun showThemePicker() {
        val names = themePalettes.map { palette ->
            if (palette == currentPalette) "${themeName(palette.name)} · ${tr("actual")}" else themeName(palette.name)
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(tr("Color del programa"))
            .setSingleChoiceItems(names, themeIndex) { dialog, which ->
                dialog.dismiss()
                if (which != themeIndex) {
                    themeIndex = which
                    getPreferences(MODE_PRIVATE).edit().putInt("theme_palette", themeIndex).apply()
                    buildScreen()
                    Toast.makeText(this, tr("Tema ${currentPalette.name} aplicado."), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(tr("Cerrar"), null)
            .show()
    }

    private fun statCard(parent: LinearLayout, caption: String, initial: String): TextView {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(13), dp(8), dp(13))
            background = rounded(cardColor, 16)
        }
        box.addView(label(caption, 10f, mutedColor, true))
        val value = label(initial, 21f, Color.WHITE, true).apply {
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(5), 0, 0)
        }
        box.addView(value)
        val params = LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginEnd = dp(7)
        }
        parent.addView(box, params)
        return value
    }

    private fun addIndicatorRow(parent: LinearLayout, keys: List<String>, compact: Boolean = false) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (key in keys) {
            val tile = label(if (key.isEmpty()) " " else key, if (key.length > 4) 11f else 15f, mutedColor, true).apply {
                gravity = android.view.Gravity.CENTER
                background = rounded(if (key == "·") Color.rgb(29, 36, 50) else cardColor, 13)
                setPadding(dp(3), dp(if (compact) 10 else 16), dp(3), dp(if (compact) 10 else 16))
            }
            if (key.isNotEmpty() && key != "·") indicators[key] = tile
            val params = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = dp(7)
                bottomMargin = dp(7)
            }
            row.addView(tile, params)
        }
        parent.addView(row)
    }

    private fun sectionTitle(text: String): TextView = label(text, 12f, accentColor, true).apply {
        letterSpacing = 0.10f
        setPadding(0, dp(4), 0, dp(9))
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = rounded(cardColor, 17)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean): TextView = TextView(this).apply {
        this.text = tr(text)
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun tintBackground(color: Int, radiusDp: Int): GradientDrawable = rounded(color, radiusDp).apply {
        setStroke(dp(1), Color.argb(55, 255, 255, 255))
    }

    private fun verticalParams(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2).apply {
            if (top > 0) topMargin = dp(top)
            if (bottom > 0) bottomMargin = dp(bottom)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun setStatus(message: String, muted: Boolean) {
        currentStatusText = message
        currentStatusMuted = muted
        if (!::statusView.isInitialized) return
        val displayMessage = tr(message)
        if (statusView.text.toString() != displayMessage) statusView.text = displayMessage
        val color = if (muted) mutedColor else activeColor
        if (statusView.currentTextColor != color) statusView.setTextColor(color)
    }

    private fun updateConnectionIndicator(now: Long) {
        if (!::connectionIndicatorView.isInitialized) return
        val active = listening && lastPacketAt > 0L && now - lastPacketAt <= 1800L
        val text = if (active) "● 3DS RECIBIENDO" else "● SIN 3DS"
        connectionIndicatorView.text = tr(text)
        connectionIndicatorView.setTextColor(if (active) activeColor else mutedColor)
    }

    private fun showResetConfigurationDialog() {
        AlertDialog.Builder(this)
            .setTitle(tr("Restablecer configuración"))
            .setMessage(tr("Se restaurarán el idioma español, el tema inicial, el puerto 4950, el modo Gamepad, las asignaciones de teclas, los ajustes de sticks y la sensibilidad del touchpad. La dirección IP detectada no se modifica."))
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Restablecer")) { _, _ ->
                val restartReceiver = listening
                if (restartReceiver) stopReceiver()
                udpPort = 4950
                themeIndex = 0
                languageCode = "es"
                getPreferences(MODE_PRIVATE).edit()
                    .putInt("udp_port", udpPort)
                    .putInt("theme_palette", themeIndex)
                    .putString("ui_language", languageCode)
                    .putString("control_mode", ControlMode.GAMEPAD.name)
                    .apply()
                KeyboardMappingStore.reset(this)
                motionKeyboardMappings = KeyboardMappingStore.load(this)
                KeyboardInputBridge.reloadMapping()
                ControllerProfileStore.reset(this)
                ControllerTuningStore.save(this, ControllerTuningStore.Settings())
                KeyboardInputBridge.releaseAll()
                controlMode = ControlMode.GAMEPAD
                if (restartReceiver) startReceiver()
                buildScreen()
                Toast.makeText(this, tr("Configuración predeterminada restaurada."), Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showUdpPortDialog() {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setText(udpPort.toString())
            selectAll()
            hint = "1024–65535"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(label("Usa un valor entre 1024 y 65535 e introdúcelo también en la 3DS.", 12f, mutedColor, false).apply {
                setPadding(0, dp(8), 0, 0)
            })
        }
        AlertDialog.Builder(this)
            .setTitle(tr("Puerto UDP del receptor"))
            .setView(container)
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Guardar")) { _, _ ->
                val newPort = field.text.toString().toIntOrNull()
                if (newPort == null || newPort !in 1024..65535) {
                    Toast.makeText(this, tr("Introduce un puerto entre 1024 y 65535."), Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                if (newPort == udpPort) return@setPositiveButton
                val restart = listening
                if (restart) stopReceiver()
                udpPort = newPort
                getPreferences(MODE_PRIVATE).edit().putInt("udp_port", udpPort).apply()
                portInfoView.text = tr("Puerto UDP de escucha: $udpPort")
                Toast.makeText(this, tr("Puerto cambiado a $udpPort."), Toast.LENGTH_SHORT).show()
                if (restart) startReceiver()
            }
            .show()
    }

    private fun startReceiver() {
        if (listening) return
        listening = true
        lastPacketAt = 0L
        lastInterPacketIntervalMs = 0L
        inputUiRefreshGate.reset()
        rateBaselineAt = android.os.SystemClock.elapsedRealtime()
        rateBaselineCount = packetCount
        setStatus("INICIANDO UDP $udpPort…", muted = true)
        receiverButton.text = tr("DETENER RECEPTOR")
        startControllerStatusService()
    }

    override fun onReceiverListening(port: Int) {
        if (!listening || port != udpPort) return
        runOnUiThread {
            if (!listening) return@runOnUiThread
            setStatus("ESCUCHANDO EN 0.0.0.0:$port", muted = true)
            receiverButton.text = tr("DETENER RECEPTOR")
        }
    }

    override fun onControllerPacket(source: String, packet: ControllerPacket) {
        if (!listening) return
        neutralSentForDisconnect = false
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastPacketAt > 0L) lastInterPacketIntervalMs = (now - lastPacketAt).coerceAtLeast(0L)
        lastPacketAt = now
        packetCount++
        // Publica el estado visible antes de una posible escritura lenta por Shizuku/HID.
        // Cada transicion (incluidas pulsaciones de un solo frame) actualiza Inputs de inmediato.
        if (inputUiRefreshGate.shouldRefresh(packet, now)) {
            runOnUiThread {
                if (!listening) return@runOnUiThread
                showPacket(source, packet)
            }
        }
        lastPacket = packet
        val motionSettings = MotionControlSettingsStore.current
        when (controlMode) {
            ControlMode.GAMEPAD -> {
                val frame = latestMotionFrame
                if (motionSettings.enabled && (motionSettings.gamepadEnabled || motionSettings.gamepadDpadEnabled)) {
                    sendHidReport(
                        HidReportEncoder.encodeWithMotion(
                            packet,
                            if (motionSettings.gamepadEnabled) frame.stickX else 0,
                            if (motionSettings.gamepadEnabled) frame.stickY else 0,
                            motionSettings.targetStick,
                            motionDirections = if (motionSettings.gamepadDpadEnabled) frame.directions else emptySet()
                        )
                    )
                } else {
                    sendHidReport(HidReportEncoder.encode(packet))
                }
            }
            ControlMode.KEYBOARD -> {
                KeyboardInputBridge.dispatch(packet)
                if (motionSettings.enabled &&
                    (motionSettings.gamepadEnabled || motionSettings.gamepadDpadEnabled) && hidActive
                ) {
                    val frame = latestMotionFrame
                    sendHidReport(
                        HidReportEncoder.encodeMotionOnly(
                            if (motionSettings.gamepadEnabled) frame.stickX else 0,
                            if (motionSettings.gamepadEnabled) frame.stickY else 0,
                            motionSettings.targetStick,
                            motionDirections = if (motionSettings.gamepadDpadEnabled) frame.directions else emptySet()
                        )
                    )
                }
            }
        }
        sendTouchpadMouse(packet)
    }

    override fun onMotionPacket(packet: MotionPacket) {
        if (!listening) return
        val settings = MotionControlSettingsStore.current
        val frame = motionControlEngine.process(packet, settings)
        latestMotionFrame = frame

        if (!settings.enabled) {
            mainHandler.removeCallbacks(motionInputReleaseTask)
            MotionTouchAccessibilityService.release()
            motionTouchScaler.reset()
            motionKeyMapperTriggerTracker.newlyPressed(emptySet())
            synchronized(pendingMotionMouseLock) {
                pendingMotionMouseX = 0
                pendingMotionMouseY = 0
            }
            motionMouseScaler.reset()
            if (hidActive) sendHidReport(MotionKeyboardReportEncoder.neutral())
            return
        }

        mainHandler.removeCallbacks(motionInputReleaseTask)
        mainHandler.postDelayed(motionInputReleaseTask, 300L)

        if (settings.mouseEnabled && hidActive && (frame.mouseDx != 0 || frame.mouseDy != 0)) {
            val scaled = motionMouseScaler.scale(
                frame.mouseDx, frame.mouseDy, settings.mouseSensitivityPercent
            )
            accumulateMotionMouse(scaled.first, scaled.second)
        }

        if (settings.touchEnabled && (frame.mouseDx != 0 || frame.mouseDy != 0)) {
            val scaled = motionTouchScaler.scale(
                frame.mouseDx, frame.mouseDy, settings.touchSensitivityPercent
            )
            MotionTouchAccessibilityService.move(
                scaled.first, scaled.second,
                settings.touchAnchorXPercent, settings.touchAnchorYPercent
            )
        }

        if (settings.keyboardEnabled && keyboardHidReady) {
            sendHidReport(MotionKeyboardReportEncoder.encode(frame.directions, motionKeyboardMappings))
        }

        val newlyPressed = if (settings.keyMapperEnabled) {
            motionKeyMapperTriggerTracker.newlyPressed(frame.directions)
        } else {
            motionKeyMapperTriggerTracker.newlyPressed(emptySet())
            emptySet()
        }
        if (settings.keyMapperEnabled) {
            newlyPressed.forEach { controlId ->
                KeyMapperIntegrationStore.trigger(this, controlId)
            }
        }
    }

    private fun attachMotionInputDeviceIfEnabled(
        remote: IHidUserService? = null,
        remoteProcess: ShizukuRemoteProcessHidController? = null
    ) {
        if (!MotionControlSettingsStore.current.inputDeviceSensorsEnabled) {
            MotionSensorInputBridge.detach()
            return
        }
        try {
            val result = remote?.startMotionDevice()
                ?: remoteProcess?.startMotionDevice()
                ?: throw IllegalStateException("No hay backend Shizuku disponible para uinput.")
            if (remote != null) MotionSensorInputBridge.attachUserService(remote, result)
            else if (remoteProcess != null) MotionSensorInputBridge.attachRemoteProcess(remoteProcess, result)
        } catch (error: Exception) {
            MotionSensorInputBridge.detach()
            MotionSensorInputBridge.setError(
                "uinput: ${error.message ?: error.javaClass.simpleName}"
            )
            ControllerDiagnostics.recordEvent(
                "Optional motion InputDevice could not start: ${error.javaClass.simpleName}: ${error.message}"
            )
        }
    }

    private fun applyMotionInputDeviceSetting(enabled: Boolean) {
        if (!enabled) {
            MotionSensorInputBridge.detach()
            stopMotionSensorMonitoring()
            val remote = hidService
            val remoteProcess = hidRemoteProcessController
            if (remote != null || remoteProcess != null) {
                Thread({
                    try { remote?.stopMotionDevice() } catch (_: Exception) {}
                    try { remoteProcess?.stopMotionDevice() } catch (_: Exception) {}
                }, "WAWIctrl-Motion-Input-Stop").start()
            }
            return
        }
        if (!hidActive) {
            if (!hidStarting && !hidBound) toggleHidController()
            return
        }
        if (motionInputDeviceSensorsStarting) return
        motionInputDeviceSensorsStarting = true
        val remote = hidService
        val remoteProcess = hidRemoteProcessController
        Thread({
            attachMotionInputDeviceIfEnabled(remote, remoteProcess)
            runOnUiThread {
                motionInputDeviceSensorsStarting = false
                handleHidInputDeviceUpdate()
            }
        }, "WAWIctrl-Motion-Input-Start").start()
    }

    private fun ensureMotionKeyboardRegistered() {
        val settings = MotionControlSettingsStore.current
        if (!settings.enabled || !settings.keyboardEnabled || !hidActive ||
            keyboardHidReady || keyboardRegistrationRequested || keyboardRegistrationAttempted
        ) return
        val remote = hidService
        val remoteProcess = hidRemoteProcessController
        if (remote == null && remoteProcess == null) return
        keyboardRegistrationRequested = true
        keyboardRegistrationAttempted = true
        Thread({
            try {
                val message = remote?.registerMotionKeyboard()
                    ?: remoteProcess?.registerMotionKeyboard()
                    ?: throw IllegalStateException("No hay backend HID disponible.")
                runOnUiThread {
                    if (keyboardHidReady) {
                        keyboardRegistrationRequested = false
                        mainHandler.removeCallbacks(keyboardRegistrationTimeout)
                    } else {
                        setHidStatus(message + " · esperando enumeración Android", muted = true)
                        mainHandler.removeCallbacks(keyboardRegistrationTimeout)
                        mainHandler.postDelayed(keyboardRegistrationTimeout, 5_000L)
                    }
                    handleHidInputDeviceUpdate()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    keyboardRegistrationRequested = false
                    mainHandler.removeCallbacks(keyboardRegistrationTimeout)
                    setHidStatus(
                        "TECLADO HID OPCIONAL: ${error.message ?: error.javaClass.simpleName}",
                        muted = true
                    )
                }
            }
        }, "WAWIctrl-Keyboard-HID-Register").start()
    }

    private fun accumulateMotionMouse(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        synchronized(pendingMotionMouseLock) {
            pendingMotionMouseX = (pendingMotionMouseX + dx).coerceIn(-8192, 8192)
            pendingMotionMouseY = (pendingMotionMouseY + dy).coerceIn(-8192, 8192)
        }
    }

    private fun consumeMotionMouse(): Pair<Int, Int> = synchronized(pendingMotionMouseLock) {
        val result = pendingMotionMouseX to pendingMotionMouseY
        pendingMotionMouseX = 0
        pendingMotionMouseY = 0
        result
    }

    private fun releaseMotionOutputsAfterTimeout() {
        if (!MotionControlSettingsStore.current.enabled) return
        val settings = MotionControlSettingsStore.current
        latestMotionFrame = MotionControlFrame()
        MotionTouchAccessibilityService.release()
        motionTouchScaler.reset()
        motionKeyMapperTriggerTracker.newlyPressed(emptySet())
        if (hidActive && (settings.gamepadEnabled || settings.gamepadDpadEnabled)) {
            val physical = lastPacket
            val report = if (controlMode == ControlMode.GAMEPAD && physical != null) {
                HidReportEncoder.encode(physical)
            } else {
                HidReportEncoder.neutral()
            }
            sendHidReport(report)
        }
        if (hidActive && settings.keyboardEnabled) {
            sendHidReport(MotionKeyboardReportEncoder.neutral())
        }
        synchronized(pendingMotionMouseLock) {
            pendingMotionMouseX = 0
            pendingMotionMouseY = 0
        }
        motionMouseScaler.reset()
        motionControlEngine.clearOutputState()
    }

    override fun onInvalidPacket(source: String, length: Int) {
        runOnUiThread {
            if (!listening) return@runOnUiThread
            invalidCount++
            invalidCountView.text = invalidCount.toString()
            senderView.text = tr("$source · formato incorrecto ($length bytes)")
        }
    }

    override fun onStalePacket(source: String, sequence: Int) {
        runOnUiThread {
            if (!listening) return@runOnUiThread
            staleCount++
            staleCountView.text = staleCount.toString()
        }
    }

    override fun onReceiverError(message: String) {
        runOnUiThread {
            if (!listening) return@runOnUiThread
            // Socket errors are recoverable: the service records them and retries the bind.
            setStatus("RECUPERANDO RECEPTOR UDP: $message", muted = true)
            receiverButton.text = tr("DETENER RECEPTOR")
        }
    }

    private fun stopReceiver() {
        listening = false
        releaseAllControls()
        stopControllerStatusService()
        setStatus("RECEPTOR DETENIDO", muted = true)
        receiverButton.text = tr("INICIAR RECEPTOR")
    }

    private fun toggleReceiver() {
        if (listening) stopReceiver() else startReceiver()
    }

    private fun showPacket(source: String, packet: ControllerPacket) {
        lastPacket = packet
        lastPacketSource = source
        updateConnectionIndicator(android.os.SystemClock.elapsedRealtime())
        packetCountView.text = packetCount.toString()
        sequenceView.text = packet.sequence.toString()
        senderView.text = source
        setStatus("RECIBIENDO DATOS · CONEXIÓN ACTIVA", muted = false)

        fun paint(key: String, pressed: Boolean, caption: String = key) {
            val view = indicators[key] ?: return
            if (view.text.toString() != caption) view.text = caption
            if (indicatorPressedStates[key] != pressed) {
                view.background = rounded(if (pressed) activeColor else cardColor, 13)
                view.setTextColor(if (pressed) Color.rgb(7, 25, 20) else mutedColor)
                indicatorPressedStates[key] = pressed
            }
        }

        val names = listOf("A", "B", "X", "Y", "L", "R", "START", "SELECT", "↑", "↓", "←", "→")
        names.forEachIndexed { bit, name ->
            paint(name, (packet.buttons and (1L shl bit)) != 0L)
        }

        paint("L3", (packet.buttons and (1L shl 12)) != 0L)
        paint("R3", (packet.buttons and (1L shl 13)) != 0L)
        paint("ZL", packet.protocolVersion >= 5 && packet.new3dsZlPressed)
        paint("ZR", packet.protocolVersion >= 5 && packet.new3dsZrPressed)
        new3dsCStickView.text = when {
            !packet.new3dsInputsEnabled -> tr("NEW 3DS: NO ACTIVADO")
            packet.protocolVersion >= 5 ->
                "C-STICK · X: ${packet.new3dsCStickX}     Y: ${packet.new3dsCStickY}"
            else -> tr("NEW 3DS: DATOS NO DISPONIBLES")
        }
        val cStickColor = if (packet.new3dsInputsEnabled) Color.WHITE else mutedColor
        if (new3dsCStickView.currentTextColor != cStickColor) {
            new3dsCStickView.setTextColor(cStickColor)
        }

        for (index in 0..3) {
            val active = (packet.buttons and (1L shl (14 + index))) != 0L
            paint("M${index + 1}", active)
        }

        val l2Percent = (packet.leftTriggerValue * 100 + 127) / 255
        val l2Active = if (packet.leftTriggerDigitalMode) {
            packet.leftTriggerPressed
        } else {
            packet.leftTriggerValue > 0
        }
        val l2Label = if (packet.leftTriggerDigitalMode) {
            "L2 DIG"
        } else {
            "L2 $l2Percent%"
        }
        paint("L2", l2Active, l2Label)

        val r2Percent = (packet.rightTriggerValue * 100 + 127) / 255
        val r2Active = if (packet.rightTriggerDigitalMode) {
            packet.rightTriggerPressed
        } else {
            packet.rightTriggerValue > 0
        }
        val r2Label = if (packet.rightTriggerDigitalMode) {
            "R2 DIG"
        } else {
            "R2 $r2Percent%"
        }
        paint("R2", r2Active, r2Label)

        circlePadView.setAxes(packet.circleX, packet.circleY)
        val circleAxesText = "X: ${packet.circleX}     Y: ${packet.circleY}"
        if (axisView.text.toString() != circleAxesText) axisView.text = circleAxesText

        rightStickView.setAxes(packet.rightStickX, packet.rightStickY)
        val rightAxesText = "X: ${packet.rightStickX}     Y: ${packet.rightStickY}"
        if (rightStickAxisView.text.toString() != rightAxesText) {
            rightStickAxisView.text = rightAxesText
        }

        touchPanelView.setTouch(packet.touching, packet.touchX, packet.touchY)
        val touchText = tr(if (packet.touching) {
            "TOCANDO · X: ${packet.touchX}   Y: ${packet.touchY}"
        } else {
            "Sin tocar"
        })
        if (touchValueView.text.toString() != touchText) touchValueView.text = touchText
    }

    private fun updateMotionInputMonitor(nowMs: Long) {
        if (!::motionStatusView.isInitialized) return
        val snapshot = ControllerDiagnostics.motionSnapshot(nowMs)
        val english = languageCode == "en"
        val age = snapshot.lastPacketAgeMs
        val recent = age != null && age <= 1_800L

        motionStatusView.text = when {
            snapshot.packets == 0L -> if (english) {
                "3DMS: WAITING FOR SENSOR DATA"
            } else {
                "3DMS: ESPERANDO DATOS DE SENSORES"
            }
            recent -> if (english) {
                "3DMS RECEIVED · ${snapshot.packetsPerSecond} pkt/s · seq ${snapshot.sequence}"
            } else {
                "3DMS RECIBIDO · ${snapshot.packetsPerSecond} pkt/s · sec ${snapshot.sequence}"
            }
            else -> if (english) {
                "3DMS STALE · last packet ${age} ms ago"
            } else {
                "3DMS SIN ACTUALIZAR · ultimo paquete hace ${age} ms"
            }
        }

        val accel = snapshot.latestAccel
        motionAccelView.text = if (accel != null) {
            "ACC RAW · X:${accel.x}  Y:${accel.y}  Z:${accel.z} · ${if (snapshot.accelCalibrated) "CAL OK" else "CAL..."}"
        } else {
            if (english) "ACC · NO SAMPLES" else "ACC · SIN MUESTRAS"
        }
        val gyro = snapshot.latestGyro
        motionGyroView.text = if (gyro != null) {
            "GYRO RAW · X:${gyro.x}  Y:${gyro.y}  Z:${gyro.z} · ${if (snapshot.gyroCalibrated) "CAL OK" else "CAL..."}"
        } else {
            if (english) "GYRO · NO SAMPLES" else "GYRO · SIN MUESTRAS"
        }

        val sensorInputStatus = MotionSensorInputBridge.status(english)
        motionOutputView.text = if (english) {
            "RX ${snapshot.packets} packets / ${snapshot.samples} samples · ${snapshot.broadcastPackets} app broadcasts OK / ${snapshot.broadcastErrors} errors\nInputDevice sensors: $sensorInputStatus"
        } else {
            "RX ${snapshot.packets} paquetes / ${snapshot.samples} muestras · ${snapshot.broadcastPackets} broadcasts app OK / ${snapshot.broadcastErrors} errores\nSensores InputDevice: $sensorInputStatus"
        }
    }

    private fun sendTouchpadMouse(packet: ControllerPacket) {
        if (!hidActive) return

        val previousHeldButtons = heldMouseButtons
        val heldButtons = (if (packet.mouseLeftHeld) 1 else 0) or
            (if (packet.mouseRightHeld) 2 else 0)
        heldMouseButtons = heldButtons

        val scaled = touchpadMotionScaler.scale(
            packet.mouseDx,
            packet.mouseDy,
            ControllerTuningStore.current.touchpadSensitivityPercent
        )
        val motionDelta = consumeMotionMouse()
        var dx = scaled.first + motionDelta.first
        var dy = scaled.second + motionDelta.second
        val moved = dx != 0 || dy != 0
        if (moved) {
            // Motion reports carry the held-button mask so the OS keeps dragging.
            mainHandler.removeCallbacks(mouseReleaseTask)
            lastMouseButtons = heldButtons
        }
        while (dx != 0 || dy != 0) {
            val stepX = dx.coerceIn(-127, 127)
            val stepY = dy.coerceIn(-127, 127)
            sendHidReport(byteArrayOf(heldButtons.toByte(), stepX.toByte(), stepY.toByte()), deduplicate = false)
            dx -= stepX
            dy -= stepY
        }

        if (!moved && heldButtons != previousHeldButtons) {
            // Press/release reaches HID immediately even when the finger is stationary.
            mainHandler.removeCallbacks(mouseReleaseTask)
            lastMouseButtons = heldButtons
            sendHidReport(byteArrayOf(heldButtons.toByte(), 0, 0), deduplicate = false)
        }

        val clickPulse = (if (packet.mouseLeftClick) 1 else 0) or
            (if (packet.mouseRightClick) 2 else 0)
        if (clickPulse != 0) {
            mainHandler.removeCallbacks(mouseReleaseTask)
            val pulseButtons = heldButtons or clickPulse
            if (lastMouseButtons != pulseButtons || moved) {
                sendHidReport(byteArrayOf(pulseButtons.toByte(), 0, 0), deduplicate = false)
            }
            lastMouseButtons = pulseButtons
            mainHandler.postDelayed(mouseReleaseTask, 45L)
        }
    }
    private fun resetHidReportDeduplication() {
        synchronized(hidOutputGenerationLock) { hidOutputGeneration++ }
        latestGamepadReport.set(null)
        latestKeyboardReport.set(null)
        hidOutputHandler.post {
            lastSentHidReport = null
            lastSentMouseReport = null
            lastSentKeyboardReport = null
        }
    }

    /**
     * Queue HID writes away from UDP/UI threads. Gamepad and keyboard are state
     * reports, so only the newest pending state is retained; mouse deltas stay FIFO.
     */
    private fun sendHidReport(report: ByteArray, deduplicate: Boolean = true) {
        if (!hidActive) return
        if (report.size == HidDeviceProtocol.KEYBOARD_REPORT_SIZE && !keyboardHidReady) return
        val generation = synchronized(hidOutputGenerationLock) { hidOutputGeneration }
        val pending = PendingHidReport(report.copyOf(), deduplicate, generation)
        when (report.size) {
            HidDeviceProtocol.REPORT_SIZE -> enqueueLatestHidReport(
                latestGamepadReport, gamepadDrainScheduled, pending
            )
            HidDeviceProtocol.KEYBOARD_REPORT_SIZE -> enqueueLatestHidReport(
                latestKeyboardReport, keyboardDrainScheduled, pending
            )
            else -> hidOutputHandler.post { sendHidReportNow(pending) }
        }
    }

    private fun enqueueLatestHidReport(
        slot: AtomicReference<PendingHidReport?>,
        scheduled: AtomicBoolean,
        pending: PendingHidReport
    ) {
        slot.set(pending)
        if (scheduled.compareAndSet(false, true)) {
            hidOutputHandler.post { drainLatestHidReports(slot, scheduled) }
        }
    }

    private fun drainLatestHidReports(
        slot: AtomicReference<PendingHidReport?>,
        scheduled: AtomicBoolean
    ) {
        while (true) {
            val pending = slot.getAndSet(null)
            if (pending != null) sendHidReportNow(pending)
            scheduled.set(false)
            if (slot.get() == null || !scheduled.compareAndSet(false, true)) return
        }
    }

    private fun sendHidReportNow(pending: PendingHidReport) {
        val report = pending.report
        val currentGeneration = synchronized(hidOutputGenerationLock) { hidOutputGeneration }
        if (pending.generation != currentGeneration || !hidActive) return
        if (report.size == HidDeviceProtocol.KEYBOARD_REPORT_SIZE && !keyboardHidReady) return
        val cached = when (report.size) {
            HidDeviceProtocol.REPORT_SIZE -> lastSentHidReport
            HidDeviceProtocol.MOUSE_REPORT_SIZE -> lastSentMouseReport
            HidDeviceProtocol.KEYBOARD_REPORT_SIZE -> lastSentKeyboardReport
            else -> null
        }
        if (pending.deduplicate && cached?.contentEquals(report) == true) return

        val remoteProcess = hidRemoteProcessController
        val remote = hidService
        if (remoteProcess == null && remote == null) return
        val writeStartedAt = SystemClock.elapsedRealtime()
        try {
            if (remoteProcess != null) remoteProcess.sendReport(report)
            else remote!!.sendReport(report)
            rememberHidReport(report, pending.deduplicate)
        } catch (error: Exception) {
            clearHidReportCache(report.size)
            runOnUiThread {
                if (remoteProcess != null) {
                    stopHidController("HID: se perdió el proceso remoto: ${error.message ?: error.javaClass.simpleName}")
                } else if (error is RemoteException) {
                    hidActive = false
                    hidService = null
                    if (Shizuku.pingBinder()) {
                        startRemoteProcessFallback("Se perdió el binder del UserService mientras el mando estaba activo.")
                    } else {
                        if (::hidButton.isInitialized) hidButton.text = tr("CONECTAR MANDO VIRTUAL")
                        setHidStatus("HID: se perdió la conexión con Shizuku", muted = true)
                    }
                } else {
                    ControllerDiagnostics.recordEvent(
                        "HID report failed: ${error.javaClass.simpleName}: ${error.message}"
                    )
                }
            }
        } finally {
            recordSlowHidWrite(writeStartedAt)
        }
    }

    private fun recordSlowHidWrite(startedAtMs: Long) {
        val now = SystemClock.elapsedRealtime()
        val duration = now - startedAtMs
        if (duration >= 16L && now - lastSlowHidWriteEventAtMs >= 1_000L) {
            lastSlowHidWriteEventAtMs = now
            ControllerDiagnostics.recordEvent("Escritura HID lenta: ${duration} ms")
        }
    }

    private fun toggleHidController() {
        if (hidActive || hidStarting || hidBound) {
            stopHidController()
            return
        }
        resetHidReportDeduplication()
        hidStarting = true
        setHidStatus("COMPROBANDO SHIZUKU…", muted = true)
        if (!Shizuku.pingBinder()) {
            hidStarting = false
            setHidStatus("SHIZUKU no está iniciado. Actívalo y vuelve a pulsar.", muted = true)
            return
        }
        if (Shizuku.isPreV11()) {
            hidStarting = false
            setHidStatus("Versión de Shizuku no compatible. Actualízala.", muted = true)
            return
        }
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindHidUserService()
            } else {
                setHidStatus("Solicitando permiso de Shizuku…", muted = true)
                Shizuku.requestPermission(shizukuRequestCode)
            }
        } catch (error: Exception) {
            hidStarting = false
            setHidStatus("SHIZUKU: ${error.message ?: error.javaClass.simpleName}", muted = true)
        }
    }

    private fun bindHidUserService() {
        try {
            setHidStatus("Conectando con el servicio privilegiado…", muted = true)
            registerHidInputListener()
            hidWaitingForDevice = true
            hidBound = true
            Shizuku.bindUserService(hidUserServiceArgs, hidServiceConnection)
            mainHandler.removeCallbacks(hidUserServiceBindTimeout)
            mainHandler.postDelayed(hidUserServiceBindTimeout, 7_000L)
        } catch (error: Exception) {
            hidBound = false
            hidStarting = false
            hidWaitingForDevice = false
            unregisterHidInputListener()
            startRemoteProcessFallback(
                "No se pudo enlazar UserService: ${error.message ?: error.javaClass.simpleName}"
            )
        }
    }

    private fun startRemoteProcessFallback(reason: String) {
        mainHandler.removeCallbacks(hidUserServiceBindTimeout)
        if (hidRemoteProcessController != null) return
        resetHidReportDeduplication()

        if (!Shizuku.pingBinder()) {
            stopHidController("SHIZUKU: se perdió la conexión antes del proceso remoto.")
            return
        }
        try {
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                stopHidController("SHIZUKU: permiso no disponible para el proceso remoto.")
                return
            }
            registerHidInputListener()
        } catch (error: Exception) {
            stopHidController("ERROR HID: no se pudo preparar el proceso remoto: ${error.message}")
            return
        }

        hidStarting = true
        hidActive = false
        hidWaitingForDevice = true
        setHidStatus("UserService no respondió; probando proceso remoto…", muted = true)

        ControllerDiagnostics.setHidBackend("RemoteProcess (fallback)")
        val controller = ShizukuRemoteProcessHidController()
        hidRemoteProcessController = controller
        Thread({
            try {
                val result = controller.startDevice()
                attachMotionInputDeviceIfEnabled(remoteProcess = controller)
                runOnUiThread {
                    if (hidRemoteProcessController !== controller) {
                        controller.stopDevice()
                        return@runOnUiThread
                    }
                    if (!hidActive) {
                        setHidStatus("HID: proceso remoto iniciado. $result", muted = true)
                        handleHidInputDeviceUpdate()
                        if (hidWaitingForDevice && !hidActive) {
                            mainHandler.removeCallbacks(hidRegistrationTimeout)
                            mainHandler.postDelayed(hidRegistrationTimeout, 8_000L)
                        }
                    }
                }
            } catch (error: Exception) {
                controller.stopDevice()
                runOnUiThread {
                    if (hidRemoteProcessController === controller) {
                        hidRemoteProcessController = null
                        stopHidController(
                            "ERROR HID: fallaron UserService y el proceso remoto ($reason): ${error.message ?: error.javaClass.simpleName}"
                        )
                    }
                }
            }
        }, "3DS-HID-RemoteProcess").start()
    }

    private fun rememberHidReport(report: ByteArray, deduplicate: Boolean) {
        val copy = if (deduplicate) report.copyOf() else null
        when (report.size) {
            HidDeviceProtocol.REPORT_SIZE -> lastSentHidReport = copy
            HidDeviceProtocol.MOUSE_REPORT_SIZE -> lastSentMouseReport = copy
            HidDeviceProtocol.KEYBOARD_REPORT_SIZE -> lastSentKeyboardReport = copy
        }
    }

    private fun clearHidReportCache(reportSize: Int) {
        when (reportSize) {
            HidDeviceProtocol.REPORT_SIZE -> lastSentHidReport = null
            HidDeviceProtocol.MOUSE_REPORT_SIZE -> lastSentMouseReport = null
            HidDeviceProtocol.KEYBOARD_REPORT_SIZE -> lastSentKeyboardReport = null
        }
    }

    private fun stopHidController(finalStatus: String = "MANDO VIRTUAL DETENIDO") {
        val keyboardWasReady = keyboardHidReady
        stopMotionSensorMonitoring()
        MotionSensorInputBridge.detach()
        resetHidReportDeduplication()
        ControllerDiagnostics.setHidBackend("No activo")
        ControllerDiagnostics.setHidRecognized(false)
        hidStarting = false
        hidActive = false
        keyboardHidReady = false
        keyboardRegistrationRequested = false
        keyboardRegistrationAttempted = false
        motionInputDeviceSensorsStarting = false
        mainHandler.removeCallbacks(keyboardRegistrationTimeout)
        hidWaitingForDevice = false
        mainHandler.removeCallbacks(hidUserServiceBindTimeout)
        mainHandler.removeCallbacks(hidRegistrationTimeout)
        mainHandler.removeCallbacks(keyboardRegistrationTimeout)
        unregisterHidInputListener()
        setHidStatus("Deteniendo mando virtual…", muted = true)
        if (::hidButton.isInitialized) hidButton.text = tr("CONECTAR MANDO VIRTUAL")

        val remote = hidService
        hidService = null
        val remoteProcess = hidRemoteProcessController
        hidRemoteProcessController = null
        val hadUserServiceBinding = hidBound
        hidBound = false

        Thread({
            try { remote?.sendReport(HidReportEncoder.neutral()) } catch (_: Exception) {}
            try { if (keyboardWasReady) remote?.sendReport(MotionKeyboardReportEncoder.neutral()) } catch (_: Exception) {}
            try { remote?.stopMotionDevice() } catch (_: Exception) {}
            try { remote?.stopDevice() } catch (_: Exception) {}
            try { remoteProcess?.sendReport(HidReportEncoder.neutral()) } catch (_: Exception) {}
            try { if (keyboardWasReady) remoteProcess?.sendReport(MotionKeyboardReportEncoder.neutral()) } catch (_: Exception) {}
            try { remoteProcess?.stopMotionDevice() } catch (_: Exception) {}
            try { remoteProcess?.stopDevice() } catch (_: Exception) {}
            try {
                if (Shizuku.pingBinder() && hadUserServiceBinding) {
                    Shizuku.unbindUserService(hidUserServiceArgs, hidServiceConnection, true)
                }
            } catch (_: Exception) {
            }
            runOnUiThread { setHidStatus(finalStatus, muted = true) }
        }, "3DS-HID-Stop").start()
    }

    private fun cleanupHidController() {
        val keyboardWasReady = keyboardHidReady
        stopMotionSensorMonitoring()
        MotionSensorInputBridge.detach()
        resetHidReportDeduplication()
        ControllerDiagnostics.setHidBackend("No activo")
        ControllerDiagnostics.setHidRecognized(false)
        hidWaitingForDevice = false
        hidStarting = false
        mainHandler.removeCallbacks(hidUserServiceBindTimeout)
        mainHandler.removeCallbacks(hidRegistrationTimeout)
        unregisterHidInputListener()

        val remote = hidService
        hidService = null
        val remoteProcess = hidRemoteProcessController
        hidRemoteProcessController = null
        hidActive = false
        keyboardHidReady = false
        keyboardRegistrationRequested = false
        keyboardRegistrationAttempted = false
        motionInputDeviceSensorsStarting = false
        mainHandler.removeCallbacks(keyboardRegistrationTimeout)
        val hadUserServiceBinding = hidBound
        hidBound = false

        Thread({
            try { remote?.sendReport(HidReportEncoder.neutral()) } catch (_: Exception) {}
            try { if (keyboardWasReady) remote?.sendReport(MotionKeyboardReportEncoder.neutral()) } catch (_: Exception) {}
            try { remote?.stopMotionDevice() } catch (_: Exception) {}
            try { remote?.stopDevice() } catch (_: Exception) {}
            try { remoteProcess?.sendReport(HidReportEncoder.neutral()) } catch (_: Exception) {}
            try { if (keyboardWasReady) remoteProcess?.sendReport(MotionKeyboardReportEncoder.neutral()) } catch (_: Exception) {}
            try { remoteProcess?.stopMotionDevice() } catch (_: Exception) {}
            try { remoteProcess?.stopDevice() } catch (_: Exception) {}
            try {
                if (Shizuku.pingBinder() && hadUserServiceBinding) {
                    Shizuku.unbindUserService(hidUserServiceArgs, hidServiceConnection, true)
                }
            } catch (_: Exception) {}
        }, "WAWIctrl-HID-Cleanup").start()
    }

    private fun registerHidInputListener() {
        if (hidInputListenerRegistered) return
        inputManager.registerInputDeviceListener(hidInputDeviceListener, mainHandler)
        hidInputListenerRegistered = true
        handleHidInputDeviceUpdate()
    }

    private fun unregisterHidInputListener() {
        ControllerDiagnostics.setHidRecognized(false)
        if (!hidInputListenerRegistered) return
        try {
            inputManager.unregisterInputDeviceListener(hidInputDeviceListener)
        } catch (_: Exception) {
        }
        hidInputListenerRegistered = false
        hidDeviceId = null
    }

    private fun handleHidInputDeviceUpdate() {
        updateMotionSensorInputDevice()
        val devices = inputManager.inputDeviceIds
            .asSequence()
            .mapNotNull { InputDevice.getDevice(it) }
            .toList()
        if (hidActive) {
            keyboardHidReady = devices.any { it.name == "WAWIctrl Motion Keyboard" }
            if (keyboardHidReady) {
                keyboardRegistrationRequested = false
                mainHandler.removeCallbacks(keyboardRegistrationTimeout)
            }
            updateVirtualHidStatus()
            if (MotionControlSettingsStore.current.keyboardEnabled) ensureMotionKeyboardRegistered()
            return
        }
        if (!hidWaitingForDevice) return
        val device = devices.firstOrNull { it.name == virtualGamepadName } ?: return
        hidDeviceId = device.id
        ControllerDiagnostics.setHidRecognized(true)
        hidWaitingForDevice = false
        hidStarting = false
        resetHidReportDeduplication()
        hidActive = true
        keyboardRegistrationRequested = false
        keyboardRegistrationAttempted = false
        keyboardHidReady = devices.any { it.name == "WAWIctrl Motion Keyboard" }
        mainHandler.removeCallbacks(hidRegistrationTimeout)
        if (::hidButton.isInitialized) hidButton.text = tr("DETENER MANDO VIRTUAL")
        updateVirtualHidStatus()
        if (MotionControlSettingsStore.current.keyboardEnabled) ensureMotionKeyboardRegistered()
    }

    private fun updateVirtualHidStatus() {
        val devices = inputManager.inputDeviceIds
            .asSequence()
            .mapNotNull { InputDevice.getDevice(it) }
            .map { it.name }
            .toSet()
        val gamepad = if (virtualGamepadName in devices) "OK" else "NO"
        val mouse = if ("WAWIctrl Mouse" in devices) "OK" else "NO"
        keyboardHidReady = "WAWIctrl Motion Keyboard" in devices
        val keyboard = when {
            !MotionControlSettingsStore.current.keyboardEnabled -> "OFF"
            keyboardHidReady -> "OK"
            keyboardRegistrationRequested -> "WAIT"
            keyboardRegistrationAttempted -> "ERR"
            else -> "OFF"
        }
        val allReady = gamepad == "OK" && mouse == "OK" &&
            (!MotionControlSettingsStore.current.keyboardEnabled || keyboardHidReady)
        val summary = if (languageCode == "en") {
            "HID · GAMEPAD $gamepad · MOUSE $mouse · KEYBOARD $keyboard"
        } else {
            "HID · MANDO $gamepad · RATÓN $mouse · TECLADO $keyboard"
        }
        setHidStatus(summary, muted = !allReady)
    }

    private fun updateMotionSensorInputDevice() {
        if (!MotionControlSettingsStore.current.inputDeviceSensorsEnabled) {
            stopMotionSensorMonitoring()
            MotionSensorInputBridge.updateAndroidDevice(false, false, false)
            return
        }
        val devices = inputManager.inputDeviceIds
            .asSequence()
            .mapNotNull { InputDevice.getDevice(it) }
            .toList()
        val device = devices.firstOrNull { it.name == MotionUinputEncoder.DEVICE_NAME }
            ?: devices.firstOrNull {
                it.vendorId == 0x054c && it.productId == 0x05c4
            }
        val orderedDevices = if (device == null) devices else {
            listOf(device) + devices.filter { it.id != device.id }
        }
        val summary = if (orderedDevices.isEmpty()) {
            "ninguno"
        } else {
            orderedDevices.take(5).joinToString(";") { candidate ->
                val sensorSource = candidate.supportsSource(InputDevice.SOURCE_SENSOR)
                "${candidate.id}:${candidate.name.take(13)} ${candidate.vendorId.toString(16)}:${candidate.productId.toString(16)} sensor=$sensorSource"
            }
        }
        MotionSensorInputBridge.setInputDeviceScanSummary(summary)
        if (device == null) {
            stopMotionSensorMonitoring()
            MotionSensorInputBridge.updateAndroidDevice(false, false, false)
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            stopMotionSensorMonitoring()
            MotionSensorInputBridge.updateAndroidDevice(false, false, false, supported = false)
            return
        }
        try {
            val supportsSensorSource = device.supportsSource(InputDevice.SOURCE_SENSOR)
            if (motionSensorDeviceId != device.id || motionSensorManager == null) {
                stopMotionSensorMonitoring()
                val manager = device.sensorManager
                val available = manager.getSensorList(Sensor.TYPE_ALL).filter {
                    it.type == Sensor.TYPE_ACCELEROMETER || it.type == Sensor.TYPE_GYROSCOPE
                }
                val thread = HandlerThread("WAWIctrl-InputDevice-Sensors").apply { start() }
                val handler = Handler(thread.looper)
                val registered = available.filter { sensor ->
                    manager.registerListener(
                        motionSensorEventListener, sensor,
                        SensorManager.SENSOR_DELAY_FASTEST, handler
                    )
                }
                motionSensorManager = manager
                motionSensorDeviceId = device.id
                motionSensorHandlerThread = thread
                motionSensorHandler = handler
                motionInputSensors = registered
                if (registered.isEmpty()) {
                    stopMotionSensorMonitoring()
                    MotionSensorInputBridge.updateAndroidDevice(true, false, false)
                    if (!supportsSensorSource) {
                        MotionSensorInputBridge.setInputDeviceScanSummary(
                            "$summary · encontrado sin SOURCE_SENSOR"
                        )
                    }
                    return
                }
            }
            val hasAccelerometer = supportsSensorSource &&
                motionInputSensors.any { it.type == Sensor.TYPE_ACCELEROMETER }
            val hasGyroscope = supportsSensorSource &&
                motionInputSensors.any { it.type == Sensor.TYPE_GYROSCOPE }
            MotionSensorInputBridge.updateAndroidDevice(true, hasAccelerometer, hasGyroscope)
            if (!supportsSensorSource) {
                MotionSensorInputBridge.setInputDeviceScanSummary(
                    "$summary · encontrado sin SOURCE_SENSOR"
                )
            }
        } catch (error: Exception) {
            stopMotionSensorMonitoring()
            MotionSensorInputBridge.setError(
                "No se pudieron registrar los sensores del dispositivo: ${error.message ?: error.javaClass.simpleName}"
            )
        }
    }

    private fun stopMotionSensorMonitoring() {
        val manager = motionSensorManager
        if (manager != null) {
            try { manager.unregisterListener(motionSensorEventListener) } catch (_: Exception) { }
        }
        motionSensorManager = null
        motionSensorDeviceId = -1
        motionInputSensors = emptyList()
        motionSensorHandler = null
        motionSensorHandlerThread?.quitSafely()
        motionSensorHandlerThread = null
    }

    private fun setHidStatus(message: String, muted: Boolean) {
        ControllerDiagnostics.setHidStatus(message)
        currentHidStatusText = message
        currentHidStatusMuted = muted
        if (!::hidStatusView.isInitialized) return
        hidStatusView.text = tr(message)
        hidStatusView.setTextColor(if (muted) mutedColor else activeColor)
    }

    private fun setControlMode(mode: ControlMode) {
        ControllerDiagnostics.setControlMode(mode.name)
        if (controlMode == mode) {
            updateControlModeUi()
            return
        }
        KeyboardInputBridge.releaseAll()
        if (mode == ControlMode.KEYBOARD && hidActive) {
            // Keep virtual devices alive: motion may still target gamepad, mouse or HID keyboard.
            sendHidReport(HidReportEncoder.neutral())
        }
        controlMode = mode
        getPreferences(MODE_PRIVATE).edit().putString("control_mode", mode.name).apply()
        updateControlModeUi()
        if (listening) updateControllerStatusService()
    }

    private fun motionNeedsHid(): Boolean {
        val settings = MotionControlSettingsStore.current
        return (settings.enabled && (settings.gamepadEnabled || settings.gamepadDpadEnabled ||
            settings.mouseEnabled || settings.keyboardEnabled)) || settings.inputDeviceSensorsEnabled
    }

    private fun updateControlModeUi() {
        if (!::modeStatusView.isInitialized) return
        val isGamepad = controlMode == ControlMode.GAMEPAD
        gamepadModeButton.setBackground(tintBackground(if (isGamepad) accentColor else cardColor, 14))
        keyboardModeButton.setBackground(tintBackground(if (!isGamepad) accentColor else cardColor, 14))
        hidButton.isEnabled = true
        hidButton.alpha = 1f
        modeStatusView.text = tr(if (isGamepad) {
            "Mando HID real para Android. Requiere Shizuku activo y conectar el mando virtual."
        } else {
            val info = keyboardImeState()
            val setup = when {
                !info.first -> "Sin Shizuku ni root. Pulsa CONFIGURAR y habilita «WAWIctrl Keyboard»."
                !info.second -> "Método habilitado. Pulsa SELECCIONAR y elige «WAWIctrl Keyboard»."
                else -> "Teclado 3DS seleccionado. La app destino debe aceptar eventos de un método de entrada."
            }
            "$setup\nLas teclas se pueden personalizar con MAPEAR TECLAS. Cruceta y Circle Pad comparten asignación. Usa PERFILES en AJUSTES para guardar configuraciones. Las salidas de movimiento por joystick, ratón o teclado HID requieren conectar los dispositivos virtuales."
        })
        modeStatusView.setTextColor(if (isGamepad) mutedColor else activeColor)
        keyboardActionsView.visibility = if (isGamepad) android.view.View.GONE else android.view.View.VISIBLE
        if (isGamepad) {
            configureKeyboardButton.isEnabled = false
            selectKeyboardButton.isEnabled = false
            mapKeyboardButton.isEnabled = false
            configureKeyboardButton.alpha = 0.45f
            selectKeyboardButton.alpha = 0.45f
            mapKeyboardButton.alpha = 0.45f
        } else {
            configureKeyboardButton.isEnabled = true
            selectKeyboardButton.isEnabled = true
            mapKeyboardButton.isEnabled = true
            configureKeyboardButton.alpha = 1f
            selectKeyboardButton.alpha = 1f
            mapKeyboardButton.alpha = 1f
        }
    }

    private fun showKeyMapperConfigurationDialog() {
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        val editors = linkedMapOf<String, EditText>()
        KeyboardMappingStore.entries.forEach { entry ->
            list.addView(label(tr(entry.label), 12f, Color.WHITE, true).apply {
                setPadding(0, dp(7), 0, dp(3))
            })
            val editor = EditText(this).apply {
                setSingleLine(true)
                inputType = InputType.TYPE_CLASS_TEXT
                hint = tr("Identificador UUID de la macro")
                setText(KeyMapperIntegrationStore.getUuid(this@MainActivity, entry.id))
            }
            editors[entry.id] = editor
            editor.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    KeyMapperIntegrationStore.saveUuidDraft(
                        this@MainActivity,
                        entry.id,
                        s?.toString().orEmpty()
                    )
                }

                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
            list.addView(editor, verticalParams(bottom = 3))
        }
        val scroll = ScrollView(this).apply {
            addView(list)
            layoutParams = LinearLayout.LayoutParams(-1, dp(420))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("CONFIGURAR UUID DE KEY MAPPER"))
            .setMessage(tr("Pega el UUID de cada Key Map. Deja vacío un control para no asignarle una macro. Los cambios se guardan automáticamente al escribir."))
            .setView(scroll)
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Guardar"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                for ((_, editor) in editors) {
                    val value = editor.text.toString().trim()
                    if (value.isNotEmpty() && !KeyMapperIntegrationStore.isValidUuid(value)) {
                        editor.error = tr("UUID inválido. Usa el identificador completo de Key Mapper.")
                        return@setOnClickListener
                    }
                }
                editors.forEach { (id, editor) ->
                    KeyMapperIntegrationStore.setUuid(this, id, editor.text.toString().trim())
                }
                Toast.makeText(this, tr("UUID guardados."), Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showKeyboardMappingDialog() {
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        val scroll = ScrollView(this).apply { addView(list) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("Asignación de teclas"))
            .setView(scroll)
            .setNegativeButton(tr("Cerrar"), null)
            .setNeutralButton(tr("Restaurar"), null)
            .create()

        KeyboardMappingStore.entries.forEach { entry ->
            val current = KeyboardMappingStore.get(this, entry.id)
            val row = Button(this).apply {
                text = "${tr(entry.label)}  →  ${KeyboardMappingStore.keyName(current)}"
                setTextColor(Color.WHITE)
                setOnClickListener {
                    dialog.dismiss()
                    showKeyboardKeyEditor(entry)
                }
            }
            list.addView(row, verticalParams(bottom = 4))
        }

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                KeyboardMappingStore.reset(this)
                KeyboardInputBridge.reloadMapping()
                Toast.makeText(this, tr("Asignación predeterminada restaurada."), Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                showKeyboardMappingDialog()
            }
        }
        dialog.show()
    }

    private fun showControllerProfilesDialog() {
        val options = (1..ControllerProfileStore.SLOT_COUNT).map { slot ->
            val status = if (ControllerProfileStore.hasProfile(this, slot)) tr("guardado") else tr("vacío")
            "${tr("Perfil")} $slot · $status"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(tr("Perfiles por juego"))
            .setItems(options) { _, index ->
                val slot = index + 1
                val actions = if (ControllerProfileStore.hasProfile(this, slot)) {
                    arrayOf(tr("Guardar configuración actual"), tr("Cargar este perfil"))
                } else {
                    arrayOf(tr("Guardar configuración actual"))
                }
                AlertDialog.Builder(this)
                    .setTitle("${tr("Perfil")} $slot")
                    .setItems(actions) { _, action ->
                        if (action == 0) {
                            ControllerProfileStore.save(this, slot)
                            Toast.makeText(this, tr("Configuración guardada en Perfil $slot."), Toast.LENGTH_SHORT).show()
                        } else if (ControllerProfileStore.load(this, slot)) {
                            KeyboardInputBridge.reloadMapping()
                            Toast.makeText(this, tr("Perfil $slot cargado."), Toast.LENGTH_SHORT).show()
                        }
                        showControllerProfilesDialog()
                    }
                    .setNegativeButton(tr("Cancelar"), null)
                    .show()
            }
            .setNegativeButton(tr("Cerrar"), null)
            .show()
    }

    private fun showKeyboardKeyEditor(entry: KeyboardMappingStore.Entry) {
        val editor = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
            hint = tr("Ej. F, J, SPACE, ENTER, ESC, F1 o NONE")
            setText(KeyboardMappingStore.keyName(KeyboardMappingStore.get(this@MainActivity, entry.id)))
            selectAll()
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("${tr(entry.label)}: ${tr("nueva tecla")}")
            .setMessage(tr("Escribe la tecla Android que debe enviar este control. Usa NONE para desactivarlo."))
            .setView(editor)
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Guardar"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val keyCode = KeyboardMappingStore.parseKeyName(editor.text.toString())
                if (keyCode == null) {
                    editor.error = tr("Tecla no reconocida. Prueba F, SPACE, ENTER, ESC o F1.")
                    return@setOnClickListener
                }
                KeyboardMappingStore.set(this, entry.id, keyCode)
                motionKeyboardMappings = KeyboardMappingStore.load(this)
                KeyboardInputBridge.reloadMapping()
                Toast.makeText(this, "${tr(entry.label)} → ${KeyboardMappingStore.keyName(keyCode)}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                showKeyboardMappingDialog()
            }
        }
        dialog.show()
    }

    private fun showMotionControlsDialog() {
        val current = MotionControlSettingsStore.current
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val scroll = ScrollView(this).apply { addView(content) }

        fun addSwitch(title: String, checked: Boolean): Switch {
            val control = Switch(this).apply {
                text = tr(title)
                setTextColor(Color.WHITE)
                isChecked = checked
            }
            content.addView(control, verticalParams(top = 5, bottom = 3))
            return control
        }

        fun addSpinner(title: String, items: List<String>, selected: Int): Spinner {
            content.addView(label(tr(title), 12f, mutedColor, true), verticalParams(top = 8, bottom = 3))
            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_item,
                items.map { tr(it) }
            ).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            spinner.setSelection(selected.coerceIn(items.indices))
            content.addView(spinner, verticalParams(bottom = 3))
            return spinner
        }

        fun addSlider(title: String, minimum: Int, maximum: Int, initial: Int): SeekBar {
            val value = label(tr(title) + ": " + initial + "%", 12f, Color.WHITE, true)
            content.addView(value, verticalParams(top = 7, bottom = 2))
            val slider = SeekBar(this).apply {
                max = maximum - minimum
                progress = initial.coerceIn(minimum, maximum) - minimum
            }
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    value.text = tr(title) + ": " + (progress + minimum) + "%"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
            content.addView(slider, verticalParams(bottom = 4))
            return slider
        }

        content.addView(label(
            "El movimiento puede alimentar varias salidas a la vez. Para evitar órdenes duplicadas, activa solo las que el juego necesite.",
            11f, mutedColor, false
        ))
        val enabled = addSwitch("Activar controles por movimiento", current.enabled)
        val gamepad = addSwitch("Salida por joystick", current.gamepadEnabled)
        val gamepadDpad = addSwitch("Salida por cruceta del mando", current.gamepadDpadEnabled)
        val mouse = addSwitch("Salida por ratón", current.mouseEnabled)
        val keyboard = addSwitch("Salida por teclado HID", current.keyboardEnabled)
        val inputDeviceSensors = addSwitch(
            "Publicar sensores como InputDevice (experimental)",
            current.inputDeviceSensorsEnabled
        )
        content.addView(label(
            "Esta opción inicia /system/bin/uinput y solo sirve para apps que consultan sensores del InputDevice. No es necesaria para convertir movimiento en controles; déjala apagada si no la utilizas.",
            11f, mutedColor, false
        ), verticalParams(top = 1, bottom = 3))
        val keyMapper = addSwitch("Disparadores de Key Mapper", current.keyMapperEnabled)
        val keyMapperIntegration = addSwitch(
            "Integración global con Key Mapper",
            KeyMapperIntegrationStore.isEnabled(this)
        )

        val mode = addSpinner(
            "Modo de movimiento",
            listOf("Giroscopio · relativo (velocidad angular)", "Inclinación · gravedad (roll/pitch)"),
            if (current.outputMode == MotionOutputMode.GYROSCOPE) 0 else 1
        )
        val stick = addSpinner(
            "Joystick de destino",
            listOf("JOYSTICK DERECHO", "JOYSTICK IZQUIERDO"),
            if (current.targetStick == MotionTargetStick.RIGHT) 0 else 1
        )
        val axisItems = listOf("X", "Y", "Z")
        val xAxis = addSpinner("Eje horizontal del giroscopio", axisItems, current.xAxis)
        val yAxis = addSpinner("Eje vertical del giroscopio", axisItems, current.yAxis)
        val tiltAxisItems = listOf("ROLL", "PITCH")
        val tiltXAxis = addSpinner("Eje horizontal de inclinación", tiltAxisItems, current.tiltXAxis)
        val tiltYAxis = addSpinner("Eje vertical de inclinación", tiltAxisItems, current.tiltYAxis)
        val invertX = addSwitch("Invertir eje horizontal", current.invertX)
        val invertY = addSwitch("Invertir eje vertical", current.invertY)

        val sensitivity = addSlider("Sensibilidad del movimiento", 25, 400, current.sensitivityPercent)
        val deadzone = addSlider("Zona muerta del movimiento", 0, 50, current.deadzonePercent)
        val threshold = addSlider("Umbral de direcciones", 20, 90, current.buttonThresholdPercent)
        val mouseSensitivity = addSlider("Sensibilidad del ratón", 25, 400, current.mouseSensitivityPercent)
        val touchEnabled = addSwitch("Salida táctil continua", current.touchEnabled)
        val touchSensitivity = addSlider("Sensibilidad táctil", 25, 400, current.touchSensitivityPercent)
        val touchAnchorX = addSlider("Punto inicial táctil · X", 10, 90, current.touchAnchorXPercent)
        val touchAnchorY = addSlider("Punto inicial táctil · Y", 10, 90, current.touchAnchorYPercent)
        val touchServiceActive = MotionTouchAccessibilityService.isConnected()
        val touchServiceStatus = label(
            tr(if (touchServiceActive) "Servicio táctil: ACTIVO" else "Servicio táctil: NO ACTIVADO"),
            11f, if (touchServiceActive) Color.WHITE else mutedColor, false
        )
        motionTouchStatusView = touchServiceStatus
        content.addView(touchServiceStatus, verticalParams(top = 4, bottom = 2))
        content.addView(label(
            "El arrastre táctil continuo requiere activar el servicio WAWIctrl Motion Touch en los ajustes de Accesibilidad. El servicio solo emula gestos cuando esta salida está activa y no lee el contenido de la pantalla.",
            11f, mutedColor, false
        ), verticalParams(top = 2, bottom = 3))
        val openAccessibilitySettings = Button(this).apply {
            text = tr("ABRIR AJUSTES DE ACCESIBILIDAD")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        content.addView(openAccessibilitySettings, verticalParams(top = 2, bottom = 5))

        content.addView(label(
            "El giroscopio produce control relativo por velocidad angular. La inclinación usa roll/pitch respecto a la gravedad; puede recentrarse, pero no mide rumbo/yaw absoluto.",
            11f, mutedColor, false
        ), verticalParams(top = 5, bottom = 3))
        content.addView(label(
            "Para acciones táctiles, crea la macro en Key Mapper, activa «Allow other apps to trigger this key map», copia su UUID y pégalo en Configurar UUID de Key Mapper para Movimiento ↑/↓/←/→.",
            11f, mutedColor, false
        ), verticalParams(top = 2, bottom = 5))
        val configureMotionKeyMapper = Button(this).apply {
            text = tr("CONFIGURAR UUID DE KEY MAPPER")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showKeyMapperConfigurationDialog() }
        }
        content.addView(configureMotionKeyMapper, verticalParams(top = 2, bottom = 5))

        val calibrate = Button(this).apply {
            text = tr("Calibrar giroscopio")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener {
                motionControlEngine.beginGyroCalibration(64)
                Toast.makeText(
                    this@MainActivity,
                    tr("Calibración del giroscopio iniciada. Mantén la 3DS quieta."),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        val recenter = Button(this).apply {
            text = tr("Centrar inclinación")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener {
                motionControlEngine.recenterTilt()
                Toast.makeText(
                    this@MainActivity,
                    tr("Inclinación centrada en la posición actual."),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        content.addView(calibrate, verticalParams(top = 5))
        content.addView(recenter, verticalParams(top = 4, bottom = 5))

        AlertDialog.Builder(this)
            .setTitle(tr("CONFIGURACIÓN DE CONTROLES POR MOVIMIENTO"))
            .setView(scroll)
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Guardar")) { _, _ ->
                KeyMapperIntegrationStore.setEnabled(this, keyMapperIntegration.isChecked)
                val saved = MotionControlSettingsStore.save(
                    this,
                    current.copy(
                        enabled = enabled.isChecked,
                        gamepadEnabled = gamepad.isChecked,
                        gamepadDpadEnabled = gamepadDpad.isChecked,
                        mouseEnabled = mouse.isChecked,
                        touchEnabled = touchEnabled.isChecked,
                        touchSensitivityPercent = touchSensitivity.progress + 25,
                        touchAnchorXPercent = touchAnchorX.progress + 10,
                        touchAnchorYPercent = touchAnchorY.progress + 10,
                        keyboardEnabled = keyboard.isChecked,
                        inputDeviceSensorsEnabled = inputDeviceSensors.isChecked,
                        keyMapperEnabled = keyMapper.isChecked,
                        outputMode = if (mode.selectedItemPosition == 0) MotionOutputMode.GYROSCOPE else MotionOutputMode.TILT,
                        targetStick = if (stick.selectedItemPosition == 0) MotionTargetStick.RIGHT else MotionTargetStick.LEFT,
                        xAxis = xAxis.selectedItemPosition,
                        yAxis = yAxis.selectedItemPosition,
                        tiltXAxis = tiltXAxis.selectedItemPosition,
                        tiltYAxis = tiltYAxis.selectedItemPosition,
                        invertX = invertX.isChecked,
                        invertY = invertY.isChecked,
                        sensitivityPercent = sensitivity.progress + 25,
                        deadzonePercent = deadzone.progress,
                        buttonThresholdPercent = threshold.progress + 20,
                        mouseSensitivityPercent = mouseSensitivity.progress + 25
                    )
                )
                if (
                    current.outputMode != saved.outputMode ||
                    current.tiltXAxis != saved.tiltXAxis ||
                    current.tiltYAxis != saved.tiltYAxis ||
                    current.invertX != saved.invertX ||
                    current.invertY != saved.invertY
                ) {
                    motionControlEngine.resetTiltReference()
                }
                if ((current.mouseEnabled && !saved.mouseEnabled) || !saved.enabled) {
                    synchronized(pendingMotionMouseLock) {
                        pendingMotionMouseX = 0
                        pendingMotionMouseY = 0
                    }
                    motionMouseScaler.reset()
                }
                if ((current.touchEnabled && !saved.touchEnabled) || !saved.enabled) {
                    MotionTouchAccessibilityService.release()
                    motionTouchScaler.reset()
                }
                if (!saved.enabled) {
                    motionControlEngine.clearOutputState()
                    latestMotionFrame = MotionControlFrame()
                    motionKeyMapperTriggerTracker.newlyPressed(emptySet())
                    if (hidActive) sendHidReport(MotionKeyboardReportEncoder.neutral())
                    if (hidActive && controlMode == ControlMode.GAMEPAD) {
                        lastPacket?.let { sendHidReport(HidReportEncoder.encode(it)) }
                    } else if (hidActive) {
                        sendHidReport(HidReportEncoder.neutral())
                    }
                }
                if (current.inputDeviceSensorsEnabled != saved.inputDeviceSensorsEnabled) {
                    applyMotionInputDeviceSetting(saved.inputDeviceSensorsEnabled)
                }
                if (current.keyboardEnabled != saved.keyboardEnabled && saved.keyboardEnabled) {
                    ensureMotionKeyboardRegistered()
                }
                if (current.keyboardEnabled && !saved.keyboardEnabled) {
                    if (keyboardHidReady) sendHidReport(MotionKeyboardReportEncoder.neutral())
                    else keyboardRegistrationAttempted = false
                }
                Toast.makeText(this, tr("Ajustes de movimiento guardados."), Toast.LENGTH_SHORT).show()
                if (motionNeedsHid() && !hidActive && !hidStarting && !hidBound) {
                    toggleHidController()
                }
            }
            .show()
    }

    private fun showTouchpadSensitivityDialog() {
        val current = ControllerTuningStore.current.touchpadSensitivityPercent.coerceIn(25, 400)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(4))
        }
        val valueLabel = label("$current%", 16f, Color.WHITE, true)
        val slider = SeekBar(this).apply {
            max = 375
            progress = current - 25
        }
        container.addView(valueLabel)
        container.addView(slider, verticalParams(top = 4, bottom = 8))
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                valueLabel.text = "${value + 25}%"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        AlertDialog.Builder(this)
            .setTitle(tr("SENSIBILIDAD DEL TOUCHPAD"))
            .setMessage(tr("Ajusta el desplazamiento del puntero; máximo 400%."))
            .setView(container)
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Guardar")) { _, _ ->
                ControllerTuningStore.save(
                    this,
                    ControllerTuningStore.current.copy(touchpadSensitivityPercent = slider.progress + 25)
                )
                Toast.makeText(this, tr("Sensibilidad del touchpad guardada."), Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showControllerTuningDialog() {
        val current = ControllerTuningStore.current
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(4))
        }

        fun addStickControls(
            title: String,
            deadzoneValue: Int,
            sensitivityValue: Int
        ): Pair<SeekBar, SeekBar> {
            container.addView(label(title, 13f, accentColor, true), verticalParams(top = 8, bottom = 6))

            val deadzoneLabel = label(tr("Zona muerta: $deadzoneValue%"), 14f, Color.WHITE, true)
            val deadzone = SeekBar(this).apply {
                max = 50
                progress = deadzoneValue
            }
            container.addView(deadzoneLabel)
            container.addView(deadzone, verticalParams(bottom = 8))
            deadzone.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    deadzoneLabel.text = tr("Zona muerta: $value%")
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })

            val sensitivityLabel = label(tr("Sensibilidad: $sensitivityValue%"), 14f, Color.WHITE, true)
            val sensitivity = SeekBar(this).apply {
                max = 100
                progress = sensitivityValue - 50
            }
            container.addView(sensitivityLabel)
            container.addView(sensitivity, verticalParams(bottom = 8))
            sensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    sensitivityLabel.text = tr("Sensibilidad: ${value + 50}%")
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
            return deadzone to sensitivity
        }

        val left = addStickControls(tr("CIRCLE PAD"), current.deadzonePercent, current.sensitivityPercent)
        val right = addStickControls(tr("JOYSTICK DERECHO"), current.rightDeadzonePercent, current.rightSensitivityPercent)

        AlertDialog.Builder(this)
            .setTitle(tr("AJUSTAR JOYSTICKS"))
            .setMessage(tr("Ajusta la zona muerta y sensibilidad de cada joystick por separado."))
            .setView(container)
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Guardar")) { _, _ ->
                ControllerTuningStore.save(
                    this,
                    ControllerTuningStore.Settings(
                        deadzonePercent = left.first.progress,
                        sensitivityPercent = left.second.progress + 50,
                        rightDeadzonePercent = right.first.progress,
                        rightSensitivityPercent = right.second.progress + 50,
                        touchpadSensitivityPercent = ControllerTuningStore.current.touchpadSensitivityPercent
                    )
                )
                Toast.makeText(this, tr("Ajustes de los joysticks guardados."), Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun refreshMotionTouchStatus() {
        val active = MotionTouchAccessibilityService.isConnected()
        motionTouchStatusView?.apply {
            text = tr(if (active) "Servicio táctil: ACTIVO" else "Servicio táctil: NO ACTIVADO")
            setTextColor(if (active) Color.WHITE else mutedColor)
        }
    }

    private fun releaseAllControls() {
        // This can be called by UdpReceiver's worker thread: clear only thread-safe state here.
        VirtualControlsState.reset()
        mainHandler.removeCallbacks(mouseReleaseTask)
        heldMouseButtons = 0
        lastMouseButtons = 0
        mainHandler.removeCallbacks(motionInputReleaseTask)
        latestMotionFrame = MotionControlFrame()
        synchronized(pendingMotionMouseLock) {
            pendingMotionMouseX = 0
            pendingMotionMouseY = 0
        }
        motionMouseScaler.reset()
        motionTouchScaler.reset()
        MotionTouchAccessibilityService.release()
        motionControlEngine.clearOutputState()
        motionKeyMapperTriggerTracker.newlyPressed(emptySet())
        if (hidActive) sendHidReport(MotionKeyboardReportEncoder.neutral())
        if (controlMode == ControlMode.GAMEPAD || motionNeedsHid()) {
            sendHidReport(HidReportEncoder.neutral())
        }
        if (hidActive) sendHidReport(byteArrayOf(0, 0, 0), deduplicate = false)
        KeyboardInputBridge.releaseAll()
    }

    private fun keyboardImeState(): Pair<Boolean, Boolean> {
        val component = ComponentName(this, ControllerKeyboardService::class.java)
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any {
            it.packageName == packageName && it.serviceName == component.className
        }
        val selectedComponent = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )?.let { ComponentName.unflattenFromString(it) }
        val selected = selectedComponent == component
        return Pair(enabled, selected)
    }

    private fun openKeyboardSettings() {
        try {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun showKeyboardPicker() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
        mainHandler.postDelayed({ updateControlModeUi() }, 1200L)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 3402) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("notification_permission_requested", true).apply()
            if (grantResults.isNotEmpty() && grantResults[0] != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, tr("Permite las notificaciones para ver «WAWIctrl for Android · Servicio activo»."), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        val requested = getPreferences(MODE_PRIVATE).getBoolean("notification_permission_requested", false)
        if (Build.VERSION.SDK_INT >= 33 && !requested &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 3402)
        }
    }

    private fun showAdditionalTutorialMenu() {
        val topics = arrayOf(
            tr("Modo Gamepad y Shizuku"),
            tr("Modo Teclado y asignación de teclas"),
            tr("Integración con Key Mapper"),
            tr("Perfiles y ajuste de joysticks"),
            tr("Macros y gatillos"),
            tr("Conexión y diagnóstico")
        )
        AlertDialog.Builder(this)
            .setTitle(tr("TUTORIALES ADICIONALES"))
            .setItems(topics) { _, index -> showAdditionalTutorial(index) }
            .setNegativeButton(tr("Cerrar"), null)
            .show()
    }

    private fun showAdditionalTutorial(index: Int) {
        val topics = listOf(
            tr("Modo Gamepad y Shizuku") to tr("El modo Gamepad registra un mando HID virtual. Inicia Shizuku, concede el permiso a WAWIctrl y conecta el mando virtual desde esta aplicación. Shizuku no convierte automáticamente la app en root: los privilegios dependen de cómo se inicie el servicio y de lo que permita tu ROM. Si /system/bin/hid no está disponible, el modo puede no funcionar en ese dispositivo."),
            tr("Modo Teclado y asignación de teclas") to tr("El modo Teclado no requiere Shizuku. Habilita WAWIctrl Keyboard en los ajustes de métodos de entrada y selecciónalo como teclado activo. Después entra en Mapear teclas y asigna una tecla a cada control; usa NONE para dejarlo sin asignación. Prueba primero con un campo de texto para confirmar que Android recibe las pulsaciones."),
            tr("Integración con Key Mapper") to tr("Cada macro de WAWIctrl puede activar una acción configurada en Key Mapper. En Key Mapper habilita «Allow other apps to trigger this key map» en la macro correspondiente. Copia su UUID en la configuración de WAWIctrl y prueba cada M1-M4 por separado."),
            tr("Perfiles y ajuste de joysticks") to tr("Los perfiles conservan asignaciones y ajustes para distintos juegos. Guarda el estado actual antes de cambiar de juego y carga el perfil correspondiente. La zona muerta elimina pequeños movimientos involuntarios; la sensibilidad modifica cuánto responde cada stick. Circle Pad y stick derecho se ajustan por separado."),
            tr("Macros y gatillos") to tr("Las macros M1-M4 envían combinaciones de botones configuradas en la 3DS. Los gatillos analógicos envían presión gradual; los digitales solo envían pulsado/liberado. Un juego puede interpretar cada tipo de forma distinta, así que prueba el modo que espere ese juego."),
            tr("Conexión y diagnóstico") to tr("Ambos dispositivos deben estar en la misma red local y usar el mismo puerto UDP. Diagnóstico permite comprobar paquetes recibidos, pérdidas, secuencias, latencia estimada y estado HID/Shizuku. Si no llegan paquetes, revisa aislamiento del hotspot, firewall y la IP del receptor.")
        )
        if (index !in topics.indices) return
        val (title, body) = topics[index]
        val builder = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(tr("Cerrar"), null)
        if (index == 0) {
            builder.setNeutralButton(tr("ABRIR SHIZUKU NEXT")) { _, _ ->
                try {
                    startActivity(Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/rushiranpise/Shizuku-Next")
                    ))
                } catch (_: Exception) {
                    Toast.makeText(this, tr("No se pudo abrir el repositorio."), Toast.LENGTH_SHORT).show()
                }
            }
        }
        builder.show()
    }

    private fun showTutorialStep(index: Int, firstRun: Boolean) {
        val pages = listOf(
            tr("CONEXIÓN") to tr("Conecta la 3DS y el dispositivo Android a la misma red Wi-Fi o al mismo hotspot. El receptor UDP se inicia al abrir la app; usa la IP local que aparece aquí y el mismo puerto (4950 por defecto) en la 3DS."),
            tr("MODOS DE CONTROL") to tr("Gamepad requiere Shizuku activo y autorizado, además de que la ROM permita /system/bin/hid. Teclado requiere habilitar y seleccionar WAWIctrl Keyboard en los ajustes de métodos de entrada. Key Mapper es una integración opcional."),
            tr("ENTRADAS") to tr("La sección Entradas muestra el Circle Pad, joystick derecho, botones, gatillos y estado táctil recibido. L2/R2 pueden ser analógicos (presión gradual) o digitales (pulsado/liberado). Las coordenadas táctiles son telemetría: Android no convierte esa pantalla táctil de 3DS en toques de pantalla."),
            tr("AJUSTES Y DIAGNÓSTICO") to (
                tr("En Ajustes puedes cambiar idioma y tema, configurar el inicio automático, batería y notificaciones, editar teclas, perfiles por juego y sensibilidad/zona muerta independiente para cada joystick. Diagnóstico muestra paquetes, pérdidas, tiempos, Shizuku/HID y permite copiar un informe sin IP ni MAC.") +
                "\n\n" + tr("En Ajustes también encontrarás Guías con explicaciones más detalladas de las funciones del programa.")
            )
        )
        if (index !in pages.indices) {
            if (firstRun) {
                getPreferences(MODE_PRIVATE).edit().putBoolean("tutorial_completed", true).apply()
                showBatteryOptimizationWarningIfNeeded()
            }
            return
        }
        val (title, body) = pages[index]
        val last = index == pages.lastIndex
        val dialog = AlertDialog.Builder(this)
            .setTitle((index + 1).toString() + "/" + pages.size + " · " + title)
            .setMessage(body)
            .setNegativeButton(tr("Cerrar")) { _, _ ->
                if (firstRun) showBatteryOptimizationWarningIfNeeded()
            }
            .setPositiveButton(tr(if (last) "Finalizar" else "Siguiente")) { _, _ ->
                if (last) {
                    if (firstRun) {
                        getPreferences(MODE_PRIVATE).edit().putBoolean("tutorial_completed", true).apply()
                        showBatteryOptimizationWarningIfNeeded()
                    }
                } else {
                    showTutorialStep(index + 1, firstRun)
                }
            }
            .create()
        dialog.setOnCancelListener {
            if (firstRun) showBatteryOptimizationWarningIfNeeded()
        }
        dialog.show()
    }

    private fun showBatteryOptimizationWarningIfNeeded() {
        val preferences = getPreferences(MODE_PRIVATE)
        if (preferences.getBoolean("battery_optimization_notice_dismissed", false)) return

        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) return

        AlertDialog.Builder(this)
            .setTitle(tr("AVISO DE OPTIMIZACIÓN DE BATERÍA"))
            .setMessage(tr("Para mantener la conexión mientras WAWIctrl está en segundo plano, excluye la app de la optimización de batería de Android y revisa también las restricciones de batería, suspensión y autoinicio del fabricante de tu teléfono. La opción Configurar abre el ajuste de Android; las restricciones del fabricante pueden requerir cambios manuales."))
            .setNegativeButton(tr("No volver a mostrar este aviso")) { _, _ ->
                preferences.edit()
                    .putBoolean("battery_optimization_notice_dismissed", true)
                    .apply()
            }
            .setPositiveButton(tr("CONFIGURAR")) { _, _ ->
                openBatteryOptimizationSettings()
            }
            .show()
    }

    private fun openBatteryOptimizationSettings() {
        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, tr("WAWIctrl ya está excluido de la optimización de batería."), Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:$packageName")))
            }
        }
    }

    private fun openNotificationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun attemptAutoStartLastMode() {
        if (!getPreferences(MODE_PRIVATE).getBoolean("auto_start_last_mode", false)) return
        when (controlMode) {
            ControlMode.GAMEPAD -> {
                if (Shizuku.pingBinder()) {
                    toggleHidController()
                } else {
                    setHidStatus("Shizuku no está iniciado. Inícialo para poder solicitar el permiso del mando.", muted = true)
                    val launchIntent = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                    AlertDialog.Builder(this)
                        .setTitle(tr("MANDO VIRTUAL ANDROID"))
                        .setMessage(tr("Shizuku no está iniciado. Inícialo para poder solicitar el permiso del mando."))
                        .setPositiveButton(tr("Abrir Shizuku")) { _, _ ->
                            if (launchIntent != null) {
                                autoStartWaitingForShizuku = true
                                startActivity(launchIntent)
                            }
                        }
                        .setNegativeButton(tr("Cancelar"), null)
                        .show()
                }
            }
            ControlMode.KEYBOARD -> {
                val (enabled, selected) = keyboardImeState()
                when {
                    !enabled -> AlertDialog.Builder(this)
                        .setTitle(tr("MODO TECLADO"))
                        .setMessage(tr("Para iniciar el modo teclado, habilita WAWIctrl Keyboard en los ajustes de Android."))
                        .setPositiveButton(tr("Abrir ajustes del teclado")) { _, _ ->
                            autoStartWaitingForKeyboard = true
                            openKeyboardSettings()
                        }
                        .setNegativeButton(tr("Cancelar"), null)
                        .show()
                    !selected -> {
                        Toast.makeText(this, tr("Para iniciar el modo teclado, selecciona WAWIctrl Keyboard."), Toast.LENGTH_LONG).show()
                        showKeyboardPicker()
                    }
                    else -> {
                        updateControlModeUi()
                        if (motionNeedsHid() && Shizuku.pingBinder() && !hidActive && !hidStarting && !hidBound) {
                            toggleHidController()
                        }
                    }
                }
            }
        }
    }

    private fun startControllerStatusService() {
        val intent = Intent(this, ControllerStatusService::class.java).apply {
            action = ControllerStatusService.ACTION_START
            putExtra(ControllerStatusService.EXTRA_MODE, controlMode.name)
            putExtra(ControllerStatusService.EXTRA_LANGUAGE, languageCode)
            putExtra(ControllerStatusService.EXTRA_PORT, udpPort)
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        } catch (e: Exception) {
            listening = false
            setStatus("NO SE PUDO INICIAR EL SERVICIO UDP: ${e.message ?: e.javaClass.simpleName}", muted = true)
            receiverButton.text = tr("REINTENTAR RECEPCIÓN")
        }
    }

    private fun updateControllerStatusService() {
        val intent = Intent(this, ControllerStatusService::class.java).apply {
            action = ControllerStatusService.ACTION_UPDATE
            putExtra(ControllerStatusService.EXTRA_MODE, controlMode.name)
            putExtra(ControllerStatusService.EXTRA_LANGUAGE, languageCode)
            putExtra(ControllerStatusService.EXTRA_PORT, udpPort)
        }
        try { startService(intent) } catch (_: Exception) { }
    }

    private fun stopControllerStatusService() {
        try {
            stopService(Intent(this, ControllerStatusService::class.java))
        } catch (_: Exception) { }
    }

    private fun openExternalLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, tr("No se pudo abrir el enlace."), Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshLocalAddresses() {
        val candidates = try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            val found = mutableListOf<Triple<Int, String, String>>()
            for (networkInterface in interfaces) {
                try {
                    if (!networkInterface.isUp || networkInterface.isLoopback) continue
                    val name = networkInterface.name.lowercase()
                    if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
                        name.startsWith("tun") || name.startsWith("tap") ||
                        name.startsWith("lo") || name.contains("dummy")) continue
                    val rank = when {
                        name.startsWith("wlan") -> 0
                        name.startsWith("ap") || name.contains("softap") -> 1
                        name.contains("swlan") -> 2
                        else -> 3
                    }
                    for (address in Collections.list(networkInterface.inetAddresses)) {
                        if (address !is Inet4Address || address.isLoopbackAddress || address.isLinkLocalAddress) continue
                        found.add(Triple(rank, networkInterface.name, address.hostAddress ?: continue))
                    }
                } catch (_: Exception) {
                }
            }
            found.sortedBy { it.first }.distinctBy { it.third }
        } catch (_: Exception) {
            emptyList()
        }

        addressText = if (candidates.isEmpty()) {
            "No se detectó. Enciende el hotspot y actualiza."
        } else {
            candidates.joinToString("\n") { "${it.second}: ${it.third}" }
        }
        if (::addressView.isInitialized) addressView.text = tr(addressText)
    }
}
