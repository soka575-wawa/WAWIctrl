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
    private lateinit var motionEnabledSwitch: Switch
    private val touchpadMotionScaler = RelativeMotionScaler()
    private val motionMouseScaler = RelativeMotionScaler()
    private val motionControlEngine = MotionControlEngine()
    private val motionKeyMapperTriggerTracker = KeyMapperTriggerTracker()
    @Volatile private var latestMotionFrame = MotionControlFrame()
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
        "Invertir eje X de los sticks" to "Invert stick X axes",
        "Invertir eje Y de los sticks" to "Invert stick Y axes",
        "Invertir izquierda / derecha de la cruceta" to "Invert D-pad left / right",
        "Invertir arriba / abajo de la cruceta" to "Invert D-pad up / down",
        "Ajusta zona muerta, sensibilidad e inversión de los ejes." to "Adjust dead zone, sensitivity and axis inversion.",
        "Stick izquierdo · L3" to "Left stick · L3",
        "Stick derecho · R3" to "Right stick · R3",
        "Gatillo izquierdo · L2" to "Left trigger · L2",
        "Gatillo derecho · R2" to "Right trigger · R2",
        "Macro M1" to "Macro M1",
        "Macro M2" to "Macro M2",
        "Macro M3" to "Macro M3",
        "Macro M4" to "Macro M4",
        "TUTORIAL" to "TUTORIAL",
        "Controles por movimiento" to "Motion controls",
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
        "Activa la integración con el interruptor general y configura un UUID por control o dirección de movimiento. En Key Mapper habilita «Allow other apps to trigger this key map» en cada macro que quieras lanzar. Para movimiento puedes asignar UUID a las direcciones ↑/↓/←/→." to "Enable the integration with the single global switch and configure one UUID per control or motion direction. In Key Mapper, enable “Allow other apps to trigger this key map” for each macro. Motion UUIDs can be assigned to ↑/↓/←/→.",
        "Los perfiles conservan asignaciones y ajustes para distintos juegos. Guarda el estado actual antes de cambiar de juego y carga el perfil correspondiente. La zona muerta elimina pequeños movimientos involuntarios; la sensibilidad modifica cuánto responde cada stick. Circle Pad y stick derecho se ajustan por separado." to "Profiles preserve mappings and tuning for different games. Save the current state before switching games and load the relevant profile. Dead zone removes small unintended movements; sensitivity changes how strongly each stick responds. Circle Pad and right stick are tuned independently.",
        "Las macros M1-M4 envían combinaciones de botones configuradas en la 3DS. Los gatillos analógicos envían presión gradual; los digitales solo envían pulsado/liberado. Un juego puede interpretar cada tipo de forma distinta, así que prueba el modo que espere ese juego." to "Macros M1-M4 send button combinations configured on the 3DS. Analog triggers send gradual pressure; digital triggers send only pressed/released. Games may interpret each mode differently, so choose the mode expected by the game.",
        "Ambos dispositivos deben estar en la misma red local y usar el mismo puerto UDP. Diagnóstico permite comprobar paquetes recibidos, pérdidas, secuencias, latencia estimada y estado HID/Shizuku. Si no llegan paquetes, revisa aislamiento del hotspot, firewall y la IP del receptor." to "Both devices must be on the same local network and use the same UDP port. Diagnostics lets you inspect received packets, losses, sequences, estimated latency and HID/Shizuku state. If packets do not arrive, check hotspot isolation, firewall and receiver IP.",
        "ABRIR SHIZUKU NEXT" to "OPEN SHIZUKU NEXT",
        "No se pudo abrir el repositorio." to "Could not open the repository.",
        "Toca una guía para ver sus instrucciones." to "Choose a guide to view its instructions.",
        "Siguiente" to "Next",
        "Anterior" to "Previous",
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
        "Desactivar eje horizontal" to "Disable horizontal axis",
        "Desactivar eje vertical" to "Disable vertical axis",
        "En 3DS: X=ROLL, Y=PITCH, Z=YAW. Recomendado: horizontal Z y vertical Y. La inclinación usa ROLL/PITCH del acelerómetro." to "On 3DS: X=ROLL, Y=PITCH, Z=YAW. Recommended: horizontal Z and vertical Y. Tilt uses accelerometer ROLL/PITCH.",
        "Sensibilidad del movimiento" to "Motion sensitivity",
        "Sensibilidad del ratón" to "Mouse sensitivity",
        "Zona muerta del movimiento" to "Motion dead zone",
        "Umbral de direcciones" to "Direction threshold",
        "Calibrar giroscopio" to "Calibrate gyroscope",
        "Centrar inclinación" to "Recenter tilt",
        "Mantén la 3DS quieta mientras se recogen 64 muestras." to "Keep the 3DS still while 64 samples are collected.",
        "Inclinación usa la gravedad para centrar la posición. No proporciona rumbo absoluto." to "Tilt uses gravity to reference position. It does not provide absolute heading.",
        "Ratón usa movimiento relativo. Key Mapper puede lanzar la acción o macro configurada para cada dirección." to "Mouse uses relative movement. Key Mapper can trigger the action or macro configured for each direction.",
        "Para integrar las direcciones, activa Key Mapper y asigna UUID a Movimiento ↑/↓/←/→." to "To integrate motion directions, enable Key Mapper and assign UUIDs to Motion Up/Down/Left/Right.",
        "Mantén activado al menos un tipo de salida." to "Keep at least one output type enabled.",
        "Las salidas de movimiento por joystick, cruceta o ratón requieren Shizuku y sus dispositivos virtuales correspondientes." to "Motion joystick, D-pad and mouse outputs require Shizuku and their corresponding virtual devices.",
        "El movimiento puede alimentar varias salidas a la vez. Para evitar órdenes duplicadas, activa solo las que el juego necesite." to "Motion can feed several outputs at once. To avoid duplicate input, enable only the outputs needed by the game.",
        "El ratón usa desplazamiento relativo. La inclinación toma la gravedad como referencia y no ofrece rumbo absoluto (yaw)." to "The mouse uses relative movement. Tilt uses gravity-referenced roll/pitch and cannot provide absolute heading (yaw).",
        "El giroscopio produce control relativo por velocidad angular. La inclinación usa roll/pitch respecto a la gravedad; puede recentrarse, pero no mide rumbo/yaw absoluto." to "Gyroscope mode is relative angular-rate control. Tilt uses gravity-referenced roll/pitch; it can be recentered but cannot measure absolute heading/yaw.",
        "Para cada dirección, configura en Key Mapper la acción o macro, activa «Allow other apps to trigger this key map», copia su UUID y pégalo en Configurar UUID de Key Mapper." to "For each direction, configure its Key Mapper action or macro, enable “Allow other apps to trigger this key map”, then paste its UUID into Configure Key Mapper UUIDs.",
        "CONTROLES POR MOVIMIENTO" to "MOTION CONTROLS",
        "CONFIGURAR" to "CONFIGURE",
        "OCULTAR AJUSTES" to "HIDE SETTINGS",
        "CALIBRACIÓN" to "CALIBRATION",
        "SALIDAS" to "OUTPUTS",
        "MODO Y DESTINO" to "MODE AND TARGET",
        "EJES Y ORIENTACIÓN" to "AXES AND ORIENTATION",
        "SENSIBILIDAD Y UMBRALES" to "SENSITIVITY AND THRESHOLDS",
        "Realiza primero ambas calibraciones. Para el giroscopio mantén la 3DS inmóvil." to "Perform both calibration steps first. Keep the 3DS still while calibrating the gyroscope.",
        "Selecciona qué entrada virtual responderá al movimiento." to "Choose which virtual input should respond to motion.",
        "El giroscopio usa componentes X/Y/Z. La inclinación selecciona ROLL/PITCH respecto a la gravedad." to "Gyroscope uses X/Y/Z components. Tilt selects ROLL/PITCH relative to gravity.",
        "Sensibilidad del puntero / toque" to "Pointer / touch sensitivity",
        "ENTRADAS NEW 3DS: DESACTIVADO" to "NEW 3DS INPUTS: DISABLED",
        "ENTRADAS NEW 3DS: ACTIVADO" to "NEW 3DS INPUTS: ENABLED",
        "UUID DE MOVIMIENTO" to "MOTION UUIDs",
        "UUID DE CONTROLES" to "CONTROL UUIDs",
        "En modo Gamepad se muestran solo las cuatro direcciones que pueden activar Key Mapper." to "In Gamepad mode, only the four directions that can trigger Key Mapper are shown.",
        "Asigna un UUID a cada control físico. Las entradas New 3DS aparecen solo cuando están activadas en la consola." to "Assign a UUID to each physical control. New 3DS entries appear only when enabled on the console.",
        "Pega aquí el UUID de Key Mapper" to "Paste the Key Mapper UUID here",
        "UUID inválido. Usa el identificador completo de Key Mapper." to "Invalid UUID. Use the full Key Mapper identifier.",
        "UUID guardados." to "UUIDs saved.",
        "GUARDAR" to "SAVE",
        "CANCELAR" to "CANCEL",
        "Configura la conversión de sensores a movimientos y entradas." to "Configure how sensor data becomes movement and input.",
        "Toque táctil continuo (Accesibilidad)" to "Continuous touchscreen touch (Accessibility)",
        "Mostrar punto de contacto" to "Show touch indicator",
        "Accesibilidad activa: el toque táctil está disponible." to "Accessibility enabled: touchscreen output is available.",
        "Accesibilidad no activada: habilita WAWIctrl Motion Touch para usar el toque continuo." to "Accessibility is off: enable WAWIctrl Motion Touch to use continuous touch.",
        "ABRIR AJUSTES DE ACCESIBILIDAD" to "OPEN ACCESSIBILITY SETTINGS",
        "No se pudieron abrir los ajustes de Accesibilidad." to "Could not open Accessibility settings.",
        "El ratón mueve el puntero relativamente y no hace clic. El toque continuo mantiene un dedo virtual en la pantalla de Android mediante Accesibilidad. El punto es solo un indicador opcional." to "Mouse moves the pointer relatively and does not click. Continuous touch holds a virtual finger on the Android screen through Accessibility. The dot is only an optional indicator.",
        "Activa WAWIctrl Motion Touch en Ajustes de Accesibilidad para usar el toque continuo." to "Enable WAWIctrl Motion Touch in Accessibility settings to use continuous touch.",
        "CONFIGURAR UUID" to "CONFIGURE UUIDS",
        "Integración con Key Mapper" to "Key Mapper integration",
        "Calibración" to "Calibration",
        "Realiza primero ambas calibraciones. Para el giroscopio mantén la 3DS inmóvil." to "Perform both calibrations first. Keep the 3DS still while calibrating the gyroscope.",
        "Selecciona qué entrada virtual responderá al movimiento." to "Choose which virtual input responds to motion.",
        "Calibrar giroscopio" to "Calibrate gyroscope",
        "Centrar inclinación" to "Recenter tilt",
        "Calibración iniciada: mantén la 3DS quieta hasta recibir el aviso de finalización." to "Calibration started: keep the 3DS still until the completion notice appears.",
        "Calibración del giroscopio completada correctamente." to "Gyroscope calibration completed successfully.",
        "Inclinación calibrada correctamente." to "Tilt calibrated successfully.",
        "Activa CONTROLES POR MOVIMIENTO y abre CONFIGURAR. RAW son las lecturas enteras originales del sensor: no son grados ni coordenadas de pantalla. X, Y y Z identifican los tres ejes físicos del sensor. El giroscopio mide velocidad angular, es decir, cuánto y qué tan rápido gira cada eje; por eso responde al girar y necesita calibración para calcular y restar el sesgo que puede registrar incluso estando quieto. La calibración promedia 64 muestras con la 3DS inmóvil. El acelerómetro mide aceleración, incluida la gravedad. ROLL es la inclinación lateral alrededor del eje longitudinal; PITCH es la inclinación hacia delante o atrás; YAW es el rumbo o giro horizontal como una brújula. El acelerómetro por sí solo no puede determinar el YAW absoluto porque no sabe hacia dónde apunta el dispositivo en el plano horizontal. Centrar inclinación guarda el ROLL/PITCH actual como posición neutra. SALIDAS: joystick mueve un stick virtual; cruceta mantiene direcciones; ratón mueve el puntero con desplazamiento relativo, pero no hace clic ni simula un dedo. Para tocar y arrastrar sobre la pantalla de Android se usa la salida táctil continua, que requiere activar WAWIctrl Motion Touch en Ajustes de Accesibilidad. El punto visible es un indicador opcional y no forma parte del toque. SENSIBILIDAD amplifica la respuesta (25-400 %); ZONA MUERTA descarta ruido cerca del centro (0-50 %); UMBRAL define cuándo se activa una dirección (20-90 %). Los ejes seleccionan X/Y/Z del giroscopio o ROLL/PITCH de la inclinación; INVERTIR cambia el sentido. El C-Stick y ZL/ZR tienen asignaciones de teclado propias cuando la fuente New 3DS está activada en la consola." to "Enable MOTION CONTROLS and open CONFIGURE. RAW means the original integer sensor readings; they are not degrees or screen coordinates. X, Y and Z identify the sensor's three physical axes. The gyroscope measures angular velocity: how much and how fast each axis rotates. It responds while turning and needs calibration to estimate and subtract bias that may appear even while the device is still. Calibration averages 64 samples while the 3DS is still. The accelerometer measures acceleration, including gravity. ROLL is side-to-side tilt around the device's length; PITCH is forward/backward tilt; YAW is horizontal heading, like a compass. An accelerometer alone cannot determine absolute YAW because it cannot tell which direction the device faces on the horizontal plane. Recenter tilt stores the current ROLL/PITCH as neutral. OUTPUTS: joystick moves a virtual stick; D-pad holds directions; mouse moves the pointer relatively but does not click or simulate a finger. To touch and drag on Android, use continuous touch output, which requires enabling WAWIctrl Motion Touch in Accessibility settings. The visible dot is optional feedback and is not itself the touch. SENSITIVITY amplifies response (25–400%); DEAD ZONE filters noise near center (0–50%); THRESHOLD controls when a direction activates (20–90%). Axes select gyroscope X/Y/Z or tilt ROLL/PITCH; INVERT reverses direction. C-Stick and ZL/ZR have dedicated keyboard mappings when New 3DS inputs are enabled on the console.",
        "Centrado pendiente: se completará al recibir la primera muestra válida." to "Recenter pending: it will complete when the first valid sample arrives.",
        "Salida por joystick" to "Joystick output",
        "Salida por cruceta del mando" to "Controller D-pad output",
        "Salida por ratón" to "Mouse output",
        "Modo de movimiento" to "Motion mode",
        "Joystick de destino" to "Target joystick",
        "Eje horizontal del giroscopio" to "Gyroscope horizontal axis",
        "Eje vertical del giroscopio" to "Gyroscope vertical axis",
        "Eje horizontal de inclinación" to "Tilt horizontal axis",
        "Eje vertical de inclinación" to "Tilt vertical axis",
        "Invertir eje horizontal" to "Invert horizontal axis",
        "Invertir eje vertical" to "Invert vertical axis",
        "Sensibilidad del movimiento" to "Motion sensitivity",
        "Zona muerta del movimiento" to "Motion dead zone",
        "Umbral de direcciones" to "Direction threshold",
        "Sensibilidad del ratón" to "Mouse sensitivity",
        "Ajustes de movimiento guardados." to "Motion settings saved.",
        "Calibración del giroscopio iniciada. Mantén la 3DS quieta." to "Gyroscope calibration started. Keep the 3DS still.",
        "Inclinación centrada en la posición actual." to "Tilt recentered at the current position.",
        "Movimiento ↑" to "Motion Up",
        "Movimiento ↓" to "Motion Down",
        "Movimiento ←" to "Motion Left",
        "Movimiento →" to "Motion Right",
        "CANCELAR" to "CANCEL",
        "CONTINUAR" to "CONTINUE",
        "Conecta primero el mando virtual mediante Shizuku UserService." to "Connect the virtual gamepad using Shizuku UserService first.",
        "Inicia el receptor y activa el acelerómetro y giroscopio en la 3DS antes de probar." to "Start the receiver and enable the 3DS accelerometer and gyroscope before testing.",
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
    private val gamepadDrainScheduled = AtomicBoolean(false)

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
    private lateinit var new3dsCStickPadView: CirclePadView
    private lateinit var new3dsCStickAxisView: TextView
    private lateinit var motionSensorDiagramView: MotionSensorDiagramView
    private lateinit var motionSettingsPanel: LinearLayout
    private lateinit var keyMapperConfigPanel: LinearLayout
    private lateinit var motionConfigureButton: Button
    private var lastKeyMapperNew3dsEnabled = false
    private lateinit var motionStatusView: TextView
    private lateinit var motionAccelView: TextView
    private lateinit var motionGyroView: TextView
    private lateinit var motionOutputView: TextView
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
    private var lastPersistedMotionSettings = MotionControlSettings()
    private val motionSettingsPersistTask = Runnable { persistPendingMotionSettings() }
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
        ).daemon(false).tag("3ds-controller-hid").processNameSuffix("hid").debuggable(false).version(9)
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
        lastPersistedMotionSettings = MotionControlSettingsStore.load(this)
        themeIndex = getPreferences(MODE_PRIVATE).getInt("theme_palette", 0).coerceIn(themePalettes.indices)
        languageCode = getPreferences(MODE_PRIVATE).getString("ui_language", "es")?.takeIf { it == "en" } ?: "es"
        udpPort = getPreferences(MODE_PRIVATE).getInt("udp_port", 4950).takeIf { it in 1024..65535 } ?: 4950
        requestNotificationPermissionIfNeeded()
        ControllerDiagnostics.setControlMode(controlMode.name)
        buildScreen()
        mainHandler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                val preferences = getPreferences(MODE_PRIVATE)
                val completed = preferences.getBoolean("tutorial_completed", false)
                if (completed) {
                    showBatteryOptimizationWarningIfNeeded()
                } else {
                    // Mark first-run onboarding as shown before presenting it. Closing it
                    // early must not cause the same automatic tutorial to reappear forever.
                    preferences.edit().putBoolean("tutorial_completed", true).apply()
                    showTutorialStep(0, firstRun = true)
                }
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
        flushPendingMotionSettings()
        ControllerPacketRouter.unregister(this)
        MotionPacketRouter.unregister(this)
        mainHandler.removeCallbacks(motionInputReleaseTask)
        listening = false
        // The foreground service owns the UDP socket and intentionally survives Activity
        // destruction. Only UI/HID resources belong to this Activity.
        releaseAllControls()
        MotionTouchAccessibilityService.stopTouch()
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

        val motionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        motionEnabledSwitch = Switch(this).apply {
            text = tr("CONTROLES POR MOVIMIENTO")
            setTextColor(Color.WHITE)
            isChecked = MotionControlSettingsStore.current.enabled
            setOnCheckedChangeListener { _, enabled -> setMotionControlsEnabled(enabled) }
        }
        motionConfigureButton = Button(this).apply {
            text = tr("CONFIGURAR")
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 2
            isSingleLine = false
            gravity = android.view.Gravity.CENTER
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showMotionControlsDialog() }
        }
        motionRow.addView(motionEnabledSwitch, LinearLayout.LayoutParams(0, -2, 1f))
        motionRow.addView(motionConfigureButton, LinearLayout.LayoutParams(dp(136), dp(56)))
        modeCard.addView(motionRow, verticalParams(top = 5))

        motionSettingsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = tintBackground(cardColor, 14)
            visibility = android.view.View.GONE
        }
        modeCard.addView(motionSettingsPanel, verticalParams(top = 6))

        val keyMapperSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        keyMapperSection.addView(label("INTEGRACIÓN CON KEY MAPPER", 11f, mutedColor, true).apply {
            setPadding(0, dp(7), 0, dp(2))
        })
        val keyMapperRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val keyMapperSwitch = Switch(this).apply {
            text = tr("Integración con Key Mapper")
            setTextColor(Color.WHITE)
            isChecked = KeyMapperIntegrationStore.isEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, enabled -> KeyMapperIntegrationStore.setEnabled(this@MainActivity, enabled) }
        }
        val keyMapperConfigButton = Button(this).apply {
            text = tr("CONFIGURAR UUID")
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 2
            isSingleLine = false
            gravity = android.view.Gravity.CENTER
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setBackground(tintBackground(cardColor, 14))
            setOnClickListener { showKeyMapperConfigurationDialog() }
        }
        keyMapperRow.addView(keyMapperSwitch, LinearLayout.LayoutParams(0, -2, 1f))
        keyMapperRow.addView(keyMapperConfigButton, LinearLayout.LayoutParams(dp(144), dp(56)))
        keyMapperSection.addView(keyMapperRow)
        keyMapperConfigPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = tintBackground(cardColor, 14)
            visibility = android.view.View.GONE
        }
        keyMapperSection.addView(keyMapperConfigPanel, verticalParams(top = 6))
        modeCard.addView(keyMapperSection, verticalParams(top = 4))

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
        hidCard.addView(label("Necesita Shizuku activo y permiso concedido. Registra un mando y un ratón HID virtuales.", 11f, mutedColor, false).apply {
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

        new3dsCStickView = sectionTitle("ENTRADAS NEW 3DS: DESACTIVADO")
        // The section title itself carries the live enabled/disabled state.
        // Avoid rendering a second, redundant status line below the title.
        inputCard.addView(new3dsCStickView)
        addIndicatorRow(inputCard, listOf("ZL", "ZR"), compact = true)
        val cStickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val cStickColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        cStickColumn.addView(label("C-STICK", 11f, mutedColor, true).apply {
            gravity = android.view.Gravity.CENTER
        })
        new3dsCStickPadView = CirclePadView(this).apply {
            setThemeColors(cardColor, mutedColor, accentColor)
        }
        cStickColumn.addView(new3dsCStickPadView, LinearLayout.LayoutParams(dp(118), dp(118)))
        cStickRow.addView(cStickColumn)
        new3dsCStickAxisView = label("X: 0   Y: 0", 11f, mutedColor, true).apply {
            typeface = Typeface.MONOSPACE
            gravity = android.view.Gravity.CENTER
        }
        cStickRow.addView(new3dsCStickAxisView, LinearLayout.LayoutParams(0, -2, 1f))
        inputCard.addView(cStickRow, verticalParams(bottom = 8))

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
        motionSensorDiagramView = MotionSensorDiagramView(this).apply {
            setThemeColors(cardColor, mutedColor, accentColor, activeColor)
        }
        inputCard.addView(motionSensorDiagramView, LinearLayout.LayoutParams(-1, dp(174)))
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
        if (motionControlEngine.consumeGyroCalibrationCompleted()) {
            mainHandler.post { Toast.makeText(this, tr("Calibración del giroscopio completada correctamente."), Toast.LENGTH_LONG).show() }
        }
        if (motionControlEngine.consumeTiltRecenterCompleted()) {
            mainHandler.post { Toast.makeText(this, tr("Inclinación calibrada correctamente."), Toast.LENGTH_SHORT).show() }
        }
        if (!settings.enabled) {
            mainHandler.removeCallbacks(motionInputReleaseTask)
            motionKeyMapperTriggerTracker.newlyPressed(emptySet())
            MotionTouchAccessibilityService.stopTouch()
            synchronized(pendingMotionMouseLock) { pendingMotionMouseX = 0; pendingMotionMouseY = 0 }
            motionMouseScaler.reset()
            return
        }
        mainHandler.removeCallbacks(motionInputReleaseTask)
        mainHandler.postDelayed(motionInputReleaseTask, 300L)
        if (settings.touchEnabled && MotionTouchAccessibilityService.isAccessibilityEnabled(this)) {
            MotionTouchAccessibilityService.updateFromMotion(
                frame.mouseDx, frame.mouseDy, settings.mouseSensitivityPercent, settings.touchIndicatorEnabled
            )
        } else {
            MotionTouchAccessibilityService.stopTouch()
        }
        if (settings.mouseEnabled && hidActive && (frame.mouseDx != 0 || frame.mouseDy != 0)) {
            val scaled = motionMouseScaler.scale(frame.mouseDx, frame.mouseDy, settings.mouseSensitivityPercent)
            accumulateMotionMouse(scaled.first, scaled.second)
        }
        val enabled = KeyMapperIntegrationStore.isEnabled(this)
        val newlyPressed = if (enabled) motionKeyMapperTriggerTracker.newlyPressed(frame.directions)
            else motionKeyMapperTriggerTracker.newlyPressed(emptySet())
        if (enabled) newlyPressed.forEach { KeyMapperIntegrationStore.trigger(this, it) }
        if (hidActive && (settings.gamepadEnabled || settings.gamepadDpadEnabled)) {
            val physical = lastPacket
            val report = if (controlMode == ControlMode.GAMEPAD && physical != null) {
                HidReportEncoder.encodeWithMotion(
                    physical, if (settings.gamepadEnabled) frame.stickX else 0,
                    if (settings.gamepadEnabled) frame.stickY else 0, settings.targetStick,
                    motionDirections = if (settings.gamepadDpadEnabled) frame.directions else emptySet()
                )
            } else {
                HidReportEncoder.encodeMotionOnly(
                    if (settings.gamepadEnabled) frame.stickX else 0,
                    if (settings.gamepadEnabled) frame.stickY else 0, settings.targetStick,
                    motionDirections = if (settings.gamepadDpadEnabled) frame.directions else emptySet()
                )
            }
            sendHidReport(report)
        }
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
        motionKeyMapperTriggerTracker.newlyPressed(emptySet())
        MotionTouchAccessibilityService.stopTouch()
        if (hidActive && (settings.gamepadEnabled || settings.gamepadDpadEnabled)) {
            val physical = lastPacket
            sendHidReport(if (controlMode == ControlMode.GAMEPAD && physical != null) HidReportEncoder.encode(physical) else HidReportEncoder.neutral())
        }
        synchronized(pendingMotionMouseLock) { pendingMotionMouseX = 0; pendingMotionMouseY = 0 }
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
        val new3dsActive = packet.protocolVersion >= 4 && packet.new3dsInputsEnabled
        if (lastKeyMapperNew3dsEnabled != new3dsActive) {
            lastKeyMapperNew3dsEnabled = new3dsActive
            if (::keyMapperConfigPanel.isInitialized && keyMapperConfigPanel.visibility == android.view.View.VISIBLE) {
                renderKeyMapperConfigurationPanel()
            }
        }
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
        paint("ZL", new3dsActive && packet.protocolVersion >= 5 && packet.new3dsZlPressed)
        paint("ZR", new3dsActive && packet.protocolVersion >= 5 && packet.new3dsZrPressed)
        new3dsCStickView.text = tr(
            if (new3dsActive) "ENTRADAS NEW 3DS: ACTIVADO"
            else "ENTRADAS NEW 3DS: DESACTIVADO"
        )
        val cStickX = if (new3dsActive && packet.protocolVersion >= 5) packet.new3dsCStickX else 0
        val cStickY = if (new3dsActive && packet.protocolVersion >= 5) packet.new3dsCStickY else 0
        new3dsCStickPadView.setAxes(cStickX, cStickY)
        new3dsCStickAxisView.text = if (new3dsActive && packet.protocolVersion >= 5) {
            "X: $cStickX   Y: $cStickY"
        } else {
            "X: —   Y: —"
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

        motionSensorDiagramView.setSamples(snapshot.latestAccel, snapshot.latestGyro, english)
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

        motionOutputView.text = if (english) {
            "RX ${snapshot.packets} packets / ${snapshot.samples} samples · ${snapshot.packetsPerSecond} pkt/s · seq ${snapshot.sequence ?: "—"} · app broadcasts ${snapshot.broadcastPackets} calls / ${snapshot.broadcastErrors} errors"
        } else {
            "RX ${snapshot.packets} paquetes / ${snapshot.samples} muestras · ${snapshot.packetsPerSecond} pkt/s · sec ${snapshot.sequence ?: "—"} · broadcasts app ${snapshot.broadcastPackets} llamadas / ${snapshot.broadcastErrors} errores"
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
        hidOutputHandler.post {
            lastSentHidReport = null
            lastSentMouseReport = null
        }
    }

    /**
     * Queue HID writes away from UDP/UI threads. Gamepad reports are state
     * reports, so only the newest pending state is retained; mouse deltas stay FIFO.
     */
    private fun sendHidReport(report: ByteArray, deduplicate: Boolean = true) {
        if (!hidActive) return
        val generation = synchronized(hidOutputGenerationLock) { hidOutputGeneration }
        val pending = PendingHidReport(report.copyOf(), deduplicate, generation)
        when (report.size) {
            HidDeviceProtocol.REPORT_SIZE -> enqueueLatestHidReport(
                latestGamepadReport, gamepadDrainScheduled, pending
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
        val cached = when (report.size) {
            HidDeviceProtocol.REPORT_SIZE -> lastSentHidReport
            HidDeviceProtocol.MOUSE_REPORT_SIZE -> lastSentMouseReport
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
        }
    }

    private fun clearHidReportCache(reportSize: Int) {
        when (reportSize) {
            HidDeviceProtocol.REPORT_SIZE -> lastSentHidReport = null
            HidDeviceProtocol.MOUSE_REPORT_SIZE -> lastSentMouseReport = null
        }
    }

    private fun stopHidController(finalStatus: String = "MANDO VIRTUAL DETENIDO") {
        resetHidReportDeduplication()
        ControllerDiagnostics.setHidBackend("No activo")
        ControllerDiagnostics.setHidRecognized(false)
        hidStarting = false
        hidActive = false
        hidWaitingForDevice = false
        mainHandler.removeCallbacks(hidUserServiceBindTimeout)
        mainHandler.removeCallbacks(hidRegistrationTimeout)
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
            try { remote?.sendReport(byteArrayOf(0, 0, 0)) } catch (_: Exception) {}
            try { remote?.stopDevice() } catch (_: Exception) {}
            try { remoteProcess?.sendReport(HidReportEncoder.neutral()) } catch (_: Exception) {}
            try { remoteProcess?.sendReport(byteArrayOf(0, 0, 0)) } catch (_: Exception) {}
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
        val hadUserServiceBinding = hidBound
        hidBound = false

        Thread({
            try { remote?.sendReport(HidReportEncoder.neutral()) } catch (_: Exception) {}
            try { remote?.sendReport(byteArrayOf(0, 0, 0)) } catch (_: Exception) {}
            try { remote?.stopDevice() } catch (_: Exception) {}
            try { remoteProcess?.sendReport(HidReportEncoder.neutral()) } catch (_: Exception) {}
            try { remoteProcess?.sendReport(byteArrayOf(0, 0, 0)) } catch (_: Exception) {}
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
        val devices = inputManager.inputDeviceIds
            .asSequence()
            .mapNotNull { InputDevice.getDevice(it) }
            .toList()
        if (hidActive) {
            updateVirtualHidStatus()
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
        mainHandler.removeCallbacks(hidRegistrationTimeout)
        if (::hidButton.isInitialized) hidButton.text = tr("DETENER MANDO VIRTUAL")
        updateVirtualHidStatus()
    }

    private fun updateVirtualHidStatus() {
        val devices = inputManager.inputDeviceIds
            .asSequence()
            .mapNotNull { InputDevice.getDevice(it) }
            .map { it.name }
            .toSet()
        val gamepad = virtualGamepadName in devices
        val mouse = "WAWIctrl Mouse" in devices
        val summary = if (languageCode == "en") {
            "HID · GAMEPAD " + (if (gamepad) "OK" else "NO") + " · MOUSE " + (if (mouse) "OK" else "NO")
        } else {
            "HID · MANDO " + (if (gamepad) "OK" else "NO") + " · RATÓN " + (if (mouse) "OK" else "NO")
        }
        setHidStatus(summary, muted = !gamepad || !mouse)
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
            // Keep virtual devices alive because motion may still target the gamepad or mouse.
            sendHidReport(HidReportEncoder.neutral())
        }
        controlMode = mode
        getPreferences(MODE_PRIVATE).edit().putString("control_mode", mode.name).apply()
        updateControlModeUi()
        if (listening) updateControllerStatusService()
    }

    private fun motionNeedsHid(): Boolean {
        val settings = MotionControlSettingsStore.current
        return settings.enabled && (settings.gamepadEnabled || settings.gamepadDpadEnabled || settings.mouseEnabled)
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
            "$setup\nLas teclas se pueden personalizar con MAPEAR TECLAS. Cruceta y Circle Pad comparten asignación. Usa PERFILES en AJUSTES para guardar configuraciones. Las salidas de movimiento por joystick, cruceta o ratón requieren conectar el mando y/o ratón virtual."
        })
        modeStatusView.setTextColor(if (isGamepad) mutedColor else activeColor)
        keyboardActionsView.visibility = if (isGamepad) android.view.View.GONE else android.view.View.VISIBLE
        if (::keyMapperConfigPanel.isInitialized && keyMapperConfigPanel.visibility == android.view.View.VISIBLE) {
            renderKeyMapperConfigurationPanel()
        }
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
        if (keyMapperConfigPanel.visibility == android.view.View.VISIBLE) {
            keyMapperConfigPanel.visibility = android.view.View.GONE
            return
        }
        renderKeyMapperConfigurationPanel()
    }

    private fun renderKeyMapperConfigurationPanel() {
        keyMapperConfigPanel.removeAllViews()
        val isGamepad = controlMode == ControlMode.GAMEPAD
        val new3dsActive = lastPacket?.let {
            it.protocolVersion >= 5 && it.new3dsInputsEnabled
        } == true
        keyMapperConfigPanel.addView(
            label(
                tr(if (isGamepad) "UUID DE MOVIMIENTO" else "UUID DE CONTROLES"),
                11f, activeColor, true
            ), verticalParams(bottom = 3)
        )
        keyMapperConfigPanel.addView(label(
            tr(if (isGamepad) {
                "En modo Gamepad se muestran solo las cuatro direcciones que pueden activar Key Mapper."
            } else {
                "Asigna un UUID a cada control físico. Las entradas New 3DS aparecen solo cuando están activadas en la consola."
            }), 10f, mutedColor, false
        ).apply { setPadding(0, 0, 0, dp(7)) })

        val entries = if (isGamepad) {
            KeyMapperIntegrationStore.motionEntries
        } else {
            (KeyboardMappingStore.entries.filterNot { it.id.startsWith("MOTION_") } +
                KeyMapperIntegrationStore.motionEntries).filterNot { entry ->
                entry.id in setOf("ZL", "ZR", "CSTICK_UP", "CSTICK_DOWN", "CSTICK_LEFT", "CSTICK_RIGHT") &&
                    !new3dsActive
            }
        }
        val editors = linkedMapOf<String, EditText>()
        entries.forEach { entry ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(9), dp(6), dp(9), dp(6))
                background = tintBackground(bgColor, 10)
            }
            row.addView(label(tr(entry.label), 11f, Color.WHITE, true))
            val editor = EditText(this).apply {
                setSingleLine(true)
                inputType = InputType.TYPE_CLASS_TEXT
                textSize = 12f
                setTextColor(Color.WHITE)
                setHintTextColor(mutedColor)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = tintBackground(cardColor, 8)
                hint = tr("Pega aquí el UUID de Key Mapper")
                setText(KeyMapperIntegrationStore.getUuid(this@MainActivity, entry.id))
            }
            editors[entry.id] = editor
            editor.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    KeyMapperIntegrationStore.saveUuidDraft(
                        this@MainActivity, entry.id, s?.toString().orEmpty()
                    )
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
            row.addView(editor, verticalParams(top = 3))
            keyMapperConfigPanel.addView(row, verticalParams(bottom = 5))
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cancel = Button(this).apply {
            text = tr("CANCELAR")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 12))
            setOnClickListener { keyMapperConfigPanel.visibility = android.view.View.GONE }
        }
        val save = Button(this).apply {
            text = tr("GUARDAR")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(accentColor, 12))
            setOnClickListener {
                for ((_, editor) in editors) {
                    val value = editor.text.toString().trim()
                    if (value.isNotEmpty() && !KeyMapperIntegrationStore.isValidUuid(value)) {
                        editor.error = tr("UUID inválido. Usa el identificador completo de Key Mapper.")
                        editor.requestFocus()
                        return@setOnClickListener
                    }
                }
                editors.forEach { (id, editor) ->
                    KeyMapperIntegrationStore.setUuid(this@MainActivity, id, editor.text.toString().trim())
                }
                Toast.makeText(this@MainActivity, tr("UUID guardados."), Toast.LENGTH_SHORT).show()
                keyMapperConfigPanel.visibility = android.view.View.GONE
            }
        }
        actions.addView(cancel, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(4) })
        actions.addView(save, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(4) })
        keyMapperConfigPanel.addView(actions, verticalParams(top = 5))
        keyMapperConfigPanel.visibility = android.view.View.VISIBLE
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

        val new3dsActive = lastPacket?.let { it.protocolVersion >= 5 && it.new3dsInputsEnabled } == true
        KeyboardMappingStore.entries.filterNot { entry ->
            entry.id in setOf("ZL", "ZR", "CSTICK_UP", "CSTICK_DOWN", "CSTICK_LEFT", "CSTICK_RIGHT") && !new3dsActive
        }.forEach { entry ->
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
                KeyboardInputBridge.reloadMapping()
                Toast.makeText(this, "${tr(entry.label)} → ${KeyboardMappingStore.keyName(keyCode)}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                showKeyboardMappingDialog()
            }
        }
        dialog.show()
    }

    private fun setMotionControlsEnabled(enabled: Boolean) {
        val old = MotionControlSettingsStore.current
        if (old.enabled == enabled) return
        lastPersistedMotionSettings = MotionControlSettingsStore.save(this, old.copy(
            enabled = enabled
        ))
        if (!enabled) {
            mainHandler.removeCallbacks(motionInputReleaseTask)
            MotionTouchAccessibilityService.stopTouch()
            latestMotionFrame = MotionControlFrame()
            motionControlEngine.clearOutputState()
            motionKeyMapperTriggerTracker.newlyPressed(emptySet())
            synchronized(pendingMotionMouseLock) { pendingMotionMouseX = 0; pendingMotionMouseY = 0 }
            motionMouseScaler.reset()
            if (hidActive) sendHidReport(if (controlMode == ControlMode.GAMEPAD && lastPacket != null) HidReportEncoder.encode(lastPacket!!) else HidReportEncoder.neutral())
        } else if (motionNeedsHid() && !hidActive && !hidStarting && !hidBound) toggleHidController()
        Toast.makeText(this, tr(if (enabled) "Controles por movimiento activados." else "Controles por movimiento desactivados."), Toast.LENGTH_SHORT).show()
    }

    private fun previewMotionSettings(
        settings: MotionControlSettings,
        previous: MotionControlSettings = MotionControlSettingsStore.current
    ) {
        val preview = MotionControlSettingsStore.preview(settings)
        if (
            previous.outputMode != preview.outputMode ||
            previous.tiltXAxis != preview.tiltXAxis ||
            previous.tiltYAxis != preview.tiltYAxis ||
            previous.invertX != preview.invertX ||
            previous.invertY != preview.invertY
        ) motionControlEngine.resetTiltReference()

        if (previous.mouseEnabled && !preview.mouseEnabled) {
            synchronized(pendingMotionMouseLock) {
                pendingMotionMouseX = 0
                pendingMotionMouseY = 0
            }
            motionMouseScaler.reset()
        }
        if (previous.disableX != preview.disableX) {
            synchronized(pendingMotionMouseLock) { pendingMotionMouseX = 0 }
            motionMouseScaler.resetX()
        }
        if (previous.disableY != preview.disableY) {
            synchronized(pendingMotionMouseLock) { pendingMotionMouseY = 0 }
            motionMouseScaler.resetY()
        }
        if (
            (previous.gamepadEnabled || previous.gamepadDpadEnabled) &&
            !preview.gamepadEnabled && !preview.gamepadDpadEnabled && hidActive
        ) {
            val physical = lastPacket
            sendHidReport(
                if (controlMode == ControlMode.GAMEPAD && physical != null) {
                    HidReportEncoder.encode(physical)
                } else {
                    HidReportEncoder.neutral()
                }
            )
        }
        if (!preview.touchEnabled) {
            MotionTouchAccessibilityService.stopTouch()
        } else if (!previous.touchEnabled && !MotionTouchAccessibilityService.isAccessibilityEnabled(this)) {
            Toast.makeText(
                this,
                tr("Activa WAWIctrl Motion Touch en Ajustes de Accesibilidad para usar el toque continuo."),
                Toast.LENGTH_LONG
            ).show()
        }

        mainHandler.removeCallbacks(motionSettingsPersistTask)
        mainHandler.postDelayed(motionSettingsPersistTask, 450L)
        if (motionNeedsHid() && !hidActive && !hidStarting && !hidBound) {
            toggleHidController()
        }
    }

    private fun persistPendingMotionSettings() {
        mainHandler.removeCallbacks(motionSettingsPersistTask)
        val current = MotionControlSettingsStore.current
        lastPersistedMotionSettings = MotionControlSettingsStore.save(this, current)
    }

    private fun flushPendingMotionSettings() {
        mainHandler.removeCallbacks(motionSettingsPersistTask)
        if (MotionControlSettingsStore.current != lastPersistedMotionSettings) {
            persistPendingMotionSettings()
        }
    }

    private fun showMotionControlsDialog() {
        if (motionSettingsPanel.visibility == android.view.View.VISIBLE) {
            motionSettingsPanel.visibility = android.view.View.GONE
            motionConfigureButton.text = tr("CONFIGURAR")
            return
        }
        buildMotionControlsPanel()
        motionSettingsPanel.visibility = android.view.View.VISIBLE
        motionConfigureButton.text = tr("OCULTAR AJUSTES")
    }

    private fun buildMotionControlsPanel() {
        motionSettingsPanel.removeAllViews()
        val current = MotionControlSettingsStore.current
        var onSettingsChanged: (() -> Unit)? = null
        fun section(title: String, description: String? = null) {
            motionSettingsPanel.addView(label(tr(title), 11f, activeColor, true), verticalParams(top = 9, bottom = 2))
            if (description != null) motionSettingsPanel.addView(
                label(tr(description), 10f, mutedColor, false), verticalParams(bottom = 3)
            )
        }
        fun toggle(title: String, checked: Boolean): Switch {
            val value = Switch(this).apply {
                text = tr(title)
                setTextColor(Color.WHITE)
                isChecked = checked
                setOnCheckedChangeListener { _, _ -> onSettingsChanged?.invoke() }
            }
            motionSettingsPanel.addView(value, verticalParams(top = 3, bottom = 2))
            return value
        }
        fun combo(title: String, options: List<String>, selected: Int): Spinner {
            motionSettingsPanel.addView(label(tr(title), 12f, Color.WHITE, true), verticalParams(top = 7, bottom = 2))
            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(
                this, android.R.layout.simple_spinner_item, options.map { tr(it) }
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            spinner.setSelection(selected.coerceIn(options.indices))
            spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    onSettingsChanged?.invoke()
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            }
            motionSettingsPanel.addView(spinner, verticalParams(bottom = 2))
            return spinner
        }
        fun slider(title: String, min: Int, max: Int, value: Int): SeekBar {
            val valueLabel = label("${tr(title)}: $value%", 12f, Color.WHITE, true)
            motionSettingsPanel.addView(valueLabel, verticalParams(top = 6, bottom = 1))
            val bar = SeekBar(this).apply { this.max = max - min; progress = value.coerceIn(min, max) - min }
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    valueLabel.text = "${tr(title)}: ${progress + min}%"
                    if (fromUser) onSettingsChanged?.invoke()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
            motionSettingsPanel.addView(bar, verticalParams(bottom = 3))
            return bar
        }

        motionSettingsPanel.addView(label(
            tr("Configura la conversión de sensores a movimientos y entradas."),
            10f, mutedColor, false
        ), verticalParams(bottom = 3))
        section("CALIBRACIÓN", "Realiza primero ambas calibraciones. Para el giroscopio mantén la 3DS inmóvil.")
        val calibrationRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val gyroButton = Button(this).apply {
            text = tr("Calibrar giroscopio")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 12))
            maxLines = 2
            isSingleLine = false
            gravity = android.view.Gravity.CENTER
            setTextSize(13f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener {
                motionControlEngine.beginGyroCalibration(64)
                Toast.makeText(this@MainActivity, tr("Calibración del giroscopio iniciada. Mantén la 3DS quieta."), Toast.LENGTH_LONG).show()
            }
        }
        val tiltButton = Button(this).apply {
            text = tr("Centrar inclinación")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 12))
            maxLines = 2
            isSingleLine = false
            gravity = android.view.Gravity.CENTER
            setTextSize(13f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener {
                val immediate = motionControlEngine.recenterTilt()
                Toast.makeText(
                    this@MainActivity,
                    tr(if (immediate) "Inclinación centrada en la posición actual." else "Centrado pendiente: se completará al recibir la primera muestra válida."),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        calibrationRow.addView(gyroButton, LinearLayout.LayoutParams(0, dp(64), 1f).apply { marginEnd = dp(4) })
        calibrationRow.addView(tiltButton, LinearLayout.LayoutParams(0, dp(64), 1f).apply { marginStart = dp(4) })
        motionSettingsPanel.addView(calibrationRow, verticalParams(top = 3))

        section("SALIDAS", "Selecciona qué entrada virtual responderá al movimiento.")
        val joystick = toggle("Salida por joystick", current.gamepadEnabled)
        val dpad = toggle("Salida por cruceta del mando", current.gamepadDpadEnabled)
        val mouse = toggle("Salida por ratón", current.mouseEnabled)
        val touch = toggle("Toque táctil continuo (Accesibilidad)", current.touchEnabled)
        val touchIndicator = toggle("Mostrar punto de contacto", current.touchIndicatorEnabled)
        val accessibilityEnabled = MotionTouchAccessibilityService.isAccessibilityEnabled(this)
        val accessibilityStatus = label(
            tr(if (accessibilityEnabled) "Accesibilidad activa: el toque táctil está disponible." else "Accesibilidad no activada: habilita WAWIctrl Motion Touch para usar el toque continuo."),
            10f, if (accessibilityEnabled) activeColor else mutedColor, false
        )
        accessibilityStatus.setPadding(0, dp(3), 0, dp(3))
        motionSettingsPanel.addView(accessibilityStatus)
        val accessibilityButton = Button(this).apply {
            text = tr("ABRIR AJUSTES DE ACCESIBILIDAD")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(cardColor, 12))
            setOnClickListener {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { Toast.makeText(this@MainActivity, tr("No se pudieron abrir los ajustes de Accesibilidad."), Toast.LENGTH_SHORT).show() }
            }
        }
        motionSettingsPanel.addView(accessibilityButton, verticalParams(bottom = 4))

        section("MODO Y DESTINO")
        val mode = combo(
            "Modo de movimiento",
            listOf("Giroscopio · relativo (velocidad angular)", "Inclinación · gravedad (roll/pitch)"),
            if (current.outputMode == MotionOutputMode.GYROSCOPE) 0 else 1
        )
        val target = combo(
            "Joystick de destino", listOf("JOYSTICK DERECHO", "JOYSTICK IZQUIERDO"),
            if (current.targetStick == MotionTargetStick.RIGHT) 0 else 1
        )

        section("EJES Y ORIENTACIÓN", "En 3DS: X=ROLL, Y=PITCH, Z=YAW. Recomendado: horizontal Z y vertical Y. La inclinación usa ROLL/PITCH del acelerómetro.")
        val gyroX = combo("Eje horizontal del giroscopio", listOf("X", "Y", "Z"), current.xAxis)
        val gyroY = combo("Eje vertical del giroscopio", listOf("X", "Y", "Z"), current.yAxis)
        val tiltX = combo("Eje horizontal de inclinación", listOf("ROLL", "PITCH"), current.tiltXAxis)
        val tiltY = combo("Eje vertical de inclinación", listOf("ROLL", "PITCH"), current.tiltYAxis)
        val invertX = toggle("Invertir eje horizontal", current.invertX)
        val invertY = toggle("Invertir eje vertical", current.invertY)
        val disableX = toggle("Desactivar eje horizontal", current.disableX)
        val disableY = toggle("Desactivar eje vertical", current.disableY)

        section("SENSIBILIDAD Y UMBRALES")
        val sensitivity = slider("Sensibilidad del movimiento", 25, 400, current.sensitivityPercent)
        val deadzone = slider("Zona muerta del movimiento", 0, 50, current.deadzonePercent)
        val threshold = slider("Umbral de direcciones", 20, 90, current.buttonThresholdPercent)
        val mouseSensitivity = slider("Sensibilidad del puntero / toque", 25, 400, current.mouseSensitivityPercent)
        motionSettingsPanel.addView(label(
            tr("El ratón mueve el puntero relativamente y no hace clic. El toque continuo mantiene un dedo virtual en la pantalla de Android mediante Accesibilidad. El punto es solo un indicador opcional."),
            10f, mutedColor, false
        ), verticalParams(top = 8, bottom = 5))

        onSettingsChanged = {
            val before = MotionControlSettingsStore.current
            val draft = before.copy(
                gamepadEnabled = joystick.isChecked,
                gamepadDpadEnabled = dpad.isChecked,
                mouseEnabled = mouse.isChecked,
                touchEnabled = touch.isChecked,
                touchIndicatorEnabled = touchIndicator.isChecked,
                outputMode = if (mode.selectedItemPosition == 0) MotionOutputMode.GYROSCOPE else MotionOutputMode.TILT,
                targetStick = if (target.selectedItemPosition == 0) MotionTargetStick.RIGHT else MotionTargetStick.LEFT,
                xAxis = gyroX.selectedItemPosition, yAxis = gyroY.selectedItemPosition,
                tiltXAxis = tiltX.selectedItemPosition, tiltYAxis = tiltY.selectedItemPosition,
                invertX = invertX.isChecked, invertY = invertY.isChecked,
                disableX = disableX.isChecked, disableY = disableY.isChecked,
                sensitivityPercent = sensitivity.progress + 25,
                deadzonePercent = deadzone.progress,
                buttonThresholdPercent = threshold.progress + 20,
                mouseSensitivityPercent = mouseSensitivity.progress + 25
            )
            previewMotionSettings(draft, before)
        }

        val closeButton = Button(this).apply {
            text = tr("Cerrar")
            setTextColor(Color.WHITE)
            setBackground(tintBackground(accentColor, 12))
            setOnClickListener {
                flushPendingMotionSettings()
                motionSettingsPanel.visibility = android.view.View.GONE
                motionConfigureButton.text = tr("CONFIGURAR")
            }
        }
        motionSettingsPanel.addView(closeButton, verticalParams(top = 7))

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

        fun addInversionSwitch(labelText: String, checked: Boolean, top: Int = 0): Switch {
            return Switch(this).apply {
                text = tr(labelText)
                isChecked = checked
                setPadding(0, dp(top), 0, dp(2))
                container.addView(this, verticalParams(top = top, bottom = 4))
            }
        }
        val invertStickX = addInversionSwitch("Invertir eje X de los sticks", current.invertStickX, 6)
        val invertStickY = addInversionSwitch("Invertir eje Y de los sticks", current.invertStickY)
        val invertDpadX = addInversionSwitch("Invertir izquierda / derecha de la cruceta", current.invertDpadX)
        val invertDpadY = addInversionSwitch("Invertir arriba / abajo de la cruceta", current.invertDpadY)
        val dialogScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(container)
        }

        AlertDialog.Builder(this)
            .setTitle(tr("AJUSTAR JOYSTICKS"))
            .setMessage(tr("Ajusta zona muerta, sensibilidad e inversión de los ejes."))
            .setView(dialogScroll)
            .setNegativeButton(tr("Cancelar"), null)
            .setPositiveButton(tr("Guardar")) { _, _ ->
                ControllerTuningStore.save(
                    this,
                    current.copy(
                        deadzonePercent = left.first.progress,
                        sensitivityPercent = left.second.progress + 50,
                        rightDeadzonePercent = right.first.progress,
                        rightSensitivityPercent = right.second.progress + 50,
                        invertStickX = invertStickX.isChecked,
                        invertStickY = invertStickY.isChecked,
                        invertDpadX = invertDpadX.isChecked,
                        invertDpadY = invertDpadY.isChecked
                    )
                )
                Toast.makeText(this, tr("Ajustes de los joysticks guardados."), Toast.LENGTH_SHORT).show()
            }
            .show()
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
        motionControlEngine.clearOutputState()
        motionKeyMapperTriggerTracker.newlyPressed(emptySet())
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
            tr("Conexión y diagnóstico"),
            tr("Controles por movimiento")
        )
        AlertDialog.Builder(this)
            .setTitle(tr("TUTORIALES ADICIONALES"))
            .setItems(topics) { _, index -> showAdditionalTutorial(index) }
            .setNegativeButton(tr("Cerrar"), null)
            .show()
    }

    private fun showAdditionalTutorial(index: Int) {
        if (index == 6) {
            showMotionGuideStep(0)
            return
        }
        val topics = listOf(
            tr("Modo Gamepad y Shizuku") to tr("El modo Gamepad registra un mando HID virtual. Inicia Shizuku, concede el permiso a WAWIctrl y conecta el mando virtual desde esta aplicación. Shizuku no convierte automáticamente la app en root: los privilegios dependen de cómo se inicie el servicio y de lo que permita tu ROM. Si /system/bin/hid no está disponible, el modo puede no funcionar en ese dispositivo."),
            tr("Modo Teclado y asignación de teclas") to tr("El modo Teclado no requiere Shizuku. Habilita WAWIctrl Keyboard en los ajustes de métodos de entrada y selecciónalo como teclado activo. Después entra en Mapear teclas y asigna una tecla a cada control; usa NONE para dejarlo sin asignación. Prueba primero con un campo de texto para confirmar que Android recibe las pulsaciones."),
            tr("Integración con Key Mapper") to tr("Activa o desactiva la integración con el interruptor general. Después configura un UUID por control o dirección de movimiento. En Key Mapper habilita «Allow other apps to trigger this key map» en cada acción o macro que quieras lanzar. Los UUID de las direcciones ↑/↓/←/→ permiten asociar acciones al movimiento."),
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

    private fun showMotionGuideStep(pageIndex: Int) {
        val english = languageCode == "en"
        val pages = if (!english) {
            listOf(
                "1/4 · Datos RAW y sensores" to "RAW son las cuentas numéricas originales que entrega el sensor antes de convertirlas a unidades físicas. No son grados, píxeles ni una posición de pantalla. X, Y y Z son los tres ejes del sensor, no los ejes de la pantalla. El acelerómetro mide aceleración; cuando la consola está quieta también detecta la gravedad y permite deducir cómo está inclinada. El giroscopio mide velocidad angular: cuánto y con qué rapidez gira la consola en cada eje. No mide directamente el ángulo. Por eso puede seguir un giro suave con buena respuesta, pero acumula error si se integra durante mucho tiempo. La calibración toma 64 muestras con la 3DS inmóvil y estima el sesgo: una lectura pequeña que el giroscopio puede producir aunque no se esté moviendo. Ese sesgo se resta de las muestras posteriores.",
                "2/4 · ROLL, PITCH, YAW y centrar" to "ROLL es la inclinación lateral, como inclinar la consola hacia un hombro. PITCH es la inclinación hacia delante o hacia atrás, como mirar hacia abajo o levantar la parte frontal. YAW es el giro de rumbo sobre el plano horizontal, como girar una brújula. El acelerómetro puede estimar ROLL y PITCH usando la gravedad, pero no puede conocer el YAW absoluto: al girar horizontalmente, la gravedad no cambia de dirección. Para medir rumbo absoluto haría falta otra referencia, por ejemplo un magnetómetro. «Centrar inclinación» guarda la orientación actual como posición neutra; úsalo con la consola colocada como quieres que sea el centro. No calibra el giroscopio ni corrige su sesgo: son operaciones distintas.",
                "3/4 · Modos, ejes y salidas" to "Modo Giroscopio: el giro de la consola produce movimiento relativo; deja de mover cuando dejas de girar. Modo Inclinación: la inclinación respecto a la gravedad determina la posición del stick; al volver a la orientación neutra, la salida vuelve al centro. Ejes X/Y del giroscopio eligen qué componente física alimenta el eje horizontal y el vertical de salida. ROLL/PITCH eligen qué inclinaciones controlan esos ejes. «Invertir» cambia el signo si el movimiento sale al revés. «Joystick de destino» decide si se mueve el stick izquierdo o el derecho. La salida Joystick envía ejes analógicos; Cruceta convierte el movimiento en direcciones digitales al superar el umbral; Ratón envía desplazamiento relativo del puntero. El ratón no hace clic y no simula un dedo. El toque táctil continuo es otra salida: Android mantiene un contacto virtual mediante el permiso de Accesibilidad.",
                "4/4 · Sensibilidad, zona muerta y umbrales" to "Sensibilidad (25–400 %) multiplica la respuesta: más porcentaje significa más desplazamiento con el mismo movimiento físico. Zona muerta (0–50 %) elimina lecturas pequeñas cerca del centro para evitar deriva o vibración; una zona demasiado alta hace que los movimientos suaves no se registren. Umbral de direcciones (20–90 %) decide cuánta inclinación o giro se necesita antes de activar una dirección de la cruceta o Key Mapper; un umbral alto evita diagonales involuntarias, pero exige mover más la consola. Sensibilidad del puntero/toque (25–400 %) escala el desplazamiento del ratón o del toque continuo. El punto de contacto es solo un marcador visual opcional: mostrarlo o esconderlo no cambia el gesto enviado. Calibra primero, ajusta una opción a la vez y prueba con movimientos pequeños antes de subir la sensibilidad."
            )
        } else {
            listOf(
                "1/4 · RAW data and sensors" to "RAW means the sensor's original numeric counts before conversion into physical units. They are not degrees, pixels or screen coordinates. X, Y and Z are the sensor's three physical axes, not screen axes. The accelerometer measures acceleration; while the console is still, it also detects gravity and lets the receiver estimate tilt. The gyroscope measures angular velocity: how much and how quickly the console rotates on each axis. It does not directly measure angle. It follows smooth rotations well, but integrating it for a long time accumulates drift. Calibration averages 64 samples while the 3DS is still and estimates bias: a small reading the gyroscope may produce even when it is not moving. That bias is subtracted from subsequent samples.",
                "2/4 · ROLL, PITCH, YAW and recentering" to "ROLL is side-to-side tilt, as if leaning the console toward one shoulder. PITCH is forward/backward tilt, as if looking down or raising the front edge. YAW is horizontal heading rotation, like turning a compass. An accelerometer can estimate ROLL and PITCH from gravity, but cannot determine absolute YAW: gravity does not change direction when the console turns horizontally. Absolute heading needs another reference, such as a magnetometer. «Recenter tilt» stores the current orientation as neutral; place the console in the desired resting position first. This does not calibrate the gyroscope or remove its bias: those are separate operations.",
                "3/4 · Modes, axes and outputs" to "Gyroscope mode: rotation produces relative movement; output stops when you stop rotating. Tilt mode: orientation relative to gravity determines the stick position; returning to neutral recenters the output. Gyroscope X/Y axes choose which physical component drives the horizontal and vertical output axes. ROLL/PITCH choose which tilt angles drive those axes. «Invert» reverses an axis when movement goes the wrong way. «Target stick» selects the left or right stick. Joystick output sends analog axes; D-pad converts motion into digital directions after the threshold is crossed; Mouse sends relative pointer movement. Mouse does not click or simulate a finger. Continuous touchscreen touch is a separate output: Android holds a virtual contact using the Accessibility permission.",
                "4/4 · Sensitivity, dead zone and thresholds" to "Sensitivity (25–400%) multiplies response: a higher percentage means more movement for the same physical motion. Dead zone (0–50%) ignores small readings near center to prevent drift or vibration; a value that is too high hides gentle movements. Direction threshold (20–90%) decides how much tilt or rotation is required before a D-pad direction or Key Mapper action activates; a high threshold prevents accidental diagonals but requires more movement. Pointer/touch sensitivity (25–400%) scales relative mouse or continuous-touch movement. The touch marker is an optional visual dot only: showing or hiding it does not change the gesture. Calibrate first, change one setting at a time, and test small movements before raising sensitivity."
            )
        }
        if (pageIndex !in pages.indices) return
        val (title, body) = pages[pageIndex]
        val builder = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setNegativeButton(tr("Cerrar"), null)
            .setPositiveButton(if (pageIndex == pages.lastIndex) tr("Finalizar") else tr("Siguiente")) { _, _ ->
                if (pageIndex < pages.lastIndex) showMotionGuideStep(pageIndex + 1)
            }
        if (pageIndex > 0) {
            builder.setNeutralButton(tr("Anterior")) { _, _ -> showMotionGuideStep(pageIndex - 1) }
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
