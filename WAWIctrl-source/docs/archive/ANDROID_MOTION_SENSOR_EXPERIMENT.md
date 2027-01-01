# Archived Android motion-sensor experiment

**Historical research only.** This document records an abandoned implementation from the `experiment/motion-sensors` branch. It is not the Android 2.0 product design and must not be used as current compatibility guidance.

The Android 2.0 implementation receives 3DMS v1 over UDP and maps samples to gamepad stick, D-pad, relative mouse, optional Accessibility touch and companion-app broadcasts. It does not create global Android sensors or a sensor-style uinput device. See [`android/README.md`](../../android/README.md) and [`PROTOCOL.md`](../PROTOCOL.md) for current behavior.

---

# Android: viabilidad de sensores de movimiento para aplicaciones externas

**Rama:** `experiment/motion-sensors`  
**Objetivo:** determinar qué puede conseguir WAWIctrl en Android sin root, con Shizuku iniciado mediante depuración inalámbrica.

## Resultado confirmado en el Redmi Note 13

La ruta ya implementada crea un dispositivo Linux de entrada mediante `/system/bin/uinput`, ejecutado por el UserService de Shizuku. El dispositivo usa `INPUT_PROP_ACCELEROMETER` y el mapeo AOSP de DualShock 4.

En la prueba del 25-12-2026, el receptor mostró:

- `WAWIctrl Motion Sensors`, VID/PID `054c:05c4`, `sensor=true`.
- Android enumeró acelerómetro y giroscopio para ese InputDevice.
- Los contadores de callbacks A y G crecieron; la transmisión registró TX y cero drops.
- Los valores variaban con las muestras recibidas de la 3DS.
- La APK independiente `motion-probe` confirmó callbacks desde otro proceso: A `603` y G `602`, con valores cambiantes al mover la 3DS.
- La prueba global devolvió `ACC=false, GYRO=false` y el mensaje `No se modificó SensorService`.

Esto demuestra que el kernel de entrada y el framework de sensores asociados a ese InputDevice están funcionando en ese teléfono. No demuestra que el teléfono publique esos sensores como sensores globales.

## Las dos APIs de sensores no son intercambiables

### A. Sensores de un InputDevice — posible sin root

Desde API 31, una aplicación puede llamar a `InputDevice.getSensorManager()`. Ese SensorManager está asociado al mando concreto; no es el mismo que `Context.getSystemService(SENSOR_SERVICE)`.

Una aplicación externa debe:
1. Enumerar los `InputDevice` disponibles.
2. Identificar el mando WAWIctrl.
3. Obtener `device.getSensorManager()`.
4. Enumerar acelerómetro/giroscopio y registrar listeners en ese administrador.

Una aplicación que solo obtiene el `SensorManager` global del teléfono no verá necesariamente la IMU del mando. Tampoco basta con que un juego soporte “gyro”: debe implementar soporte para sensores de entrada o para la API concreta del mando.

Referencias:
- Android API `InputDevice.getSensorManager()`: https://developer.android.com/reference/android/view/InputDevice#getSensorManager()
- Implementación AOSP: https://android.googlesource.com/platform/frameworks/base/+/master/core/java/android/view/InputDevice.java

### B. Sensores globales — no hay una API pública general para crearlos desde una APK

Las aplicaciones de juegos suelen consultar los sensores publicados por el servicio global de Android. Para añadir un sensor dinámico a esa lista, el Sensors HAL debe notificar al framework mediante `ISensorsCallback.onDynamicSensorsConnected()`. La documentación oficial pone como ejemplo precisamente un mando con acelerómetro.

WAWIctrl no es el Sensors HAL del Redmi. `uinput` crea un dispositivo Linux de entrada; no registra un nuevo sensor HAL global. Una APK normal tampoco puede sustituir el HAL del fabricante ni registrar otro proceso como HAL en el dominio SELinux correspondiente.

Referencia oficial:
- Sensors AIDL HAL, sensores dinámicos: https://source.android.com/docs/core/interaction/sensors/sensors-aidl-hal#dynamic-sensors

## Métodos investigados

| Método | ¿Sin root? | ¿Hace sensores globales? | Evaluación |
|---|---:|---:|---|
| `/system/bin/uinput` + `INPUT_PROP_ACCELEROMETER` | Sí, si Shizuku shell puede abrir uinput | No; son sensores del InputDevice | **Implementado y confirmado en el Redmi** |
| `InputDevice.getSensorManager()` | Sí, Android 12+ | No; acceso por dispositivo | **API soportada; depende de que cada app la use** |
| Sensors HAL + sensores dinámicos | No en una APK normal | Sí | Requiere implementar/modificar el HAL o integración de fabricante/ROM |
| `VirtualDeviceManager` / `VirtualSensor` | No para una APK normal | En el contexto del dispositivo virtual | Requiere `CREATE_VIRTUAL_DEVICE`, permiso de sistema restringido a apps con roles privilegiados, además de asociación de Companion Device |
| `SensorManager.initDataInjection()` / `injectSensorData()` + Shizuku UserService | Potencialmente sí, como prueba temporal | Inyecta en los sensores globales existentes del teléfono; no crea sensores nuevos | **Evaluado y retirado del código experimental**: HAL Redmi no compatible, afecta datos físicos del sistema |
| `dumpsys sensorservice data_injection <paquete>` | Puede estar disponible para UID shell | Permite entregar muestras inyectadas a los sensores HAL existentes; las apps normales pueden solicitar esos sensores en este modo | Sustituye temporalmente los datos físicos, no crea un nuevo dispositivo IMU; exige recuperación explícita |
| Eventos de mando (sticks/ejes) | Sí, con uinput | No | Alternativa para juegos que acepten gamepad, no es gyro |
| Emulación de ratón/táctil con uinput | Depende de los permisos de uinput y mapeo | No | Puede dar control de cámara a juegos que acepten ratón/táctil; no expone una IMU ni garantiza compatibilidad |

### DATA_INJECTION: evaluación previa y retirada del código

AOSP documenta `DATA_INJECTION` como una función exclusiva de pruebas del Sensors HAL. El modo se activa con `dumpsys sensorservice data_injection <lista>` y la aplicación de inyección crea un canal mediante `SensorManager.initDataInjection(true)`, enviando valores con `injectSensorData()`. El HAL ignora temporalmente el acelerómetro/giroscopio físico y trata las muestras inyectadas como lecturas reales. Las aplicaciones que utilizan el `SensorManager` global pueden recibir esas lecturas, siempre que el HAL admita inyección para esos sensores y SensorService permita registrar sus listeners.

Se llegó a implementar un prototipo de esta ruta en Shizuku UserService. Consultaba `Sensor.isDataInjectionSupported()`, solicitaba `DATA_INJECTION` y enviaba las muestras de la 3DS. No creaba sensores: reemplazaba temporalmente las lecturas físicas globales del teléfono. Tras probarlo en el Redmi, se retiró del código Android experimental: no es compatible con este HAL y no aporta utilidad en este dispositivo.

Aunque AOSP permite restringir el cliente inyector, los listeners globales de otras aplicaciones podrían recibir los valores inyectados. Esta ruta sustituye los datos físicos mientras permanece activa y puede afectar a rotación automática y otras aplicaciones. Era un modo de prueba con impacto de sistema, no una salida de control apropiada para el uso normal. Por eso se eliminó el botón, la implementación y sus métodos AIDL en esta rama.

**Resultado medido en Redmi Note 13 / HyperOS 2 / Android 15 (25-12-2026): NO COMPATIBLE.** La implementación consultó el HAL y obtuvo `ACC=false, GYRO=false`. El rechazo ocurrió antes de cambiar el modo de SensorService; el propio mensaje confirmó `No se modificó SensorService`. No repetir intentos en esta combinación de firmware: la vía de inyección global queda descartada para este dispositivo mientras el fabricante no cambie el HAL.

AOSP también reserva `REPLAY_DATA_INJECTION` y `HAL_BYPASS_REPLAY_DATA_INJECTION` para builds de desarrollo. SensorService rechaza esos dos modos en builds `user`, por lo que no son una alternativa para un teléfono comercial. `DATA_INJECTION` es distinto: puede funcionar en un build `user` si el HAL anuncia y soporta la capacidad, pero continúa siendo una interfaz de pruebas.

Referencias:
- SensorManager AOSP, modos de inyección y restricciones: https://android.googlesource.com/platform/frameworks/base/+/HEAD/core/java/android/hardware/SensorManager.java
- SensorService AOSP (cliente inyector restringido por lista; listeners normales permitidos para sensores compatibles): https://android.googlesource.com/platform/frameworks/native/+/master/services/sensorservice/SensorService.cpp
- SensorService AOSP (interfaz y modo de sensores): https://android.googlesource.com/platform/frameworks/native/+/master/services/sensorservice/SensorService.h

### Por qué Shizuku no elimina la restricción

Shizuku iniciado por depuración inalámbrica ejecuta servicios con identidad/privilegios de ADB shell y permite a una app usar funciones accesibles a ese UID. Eso es suficiente para la ruta `uinput` cuando el firmware permite abrir `/dev/uinput`; no convierte la app en una app de sistema, no firma el binario con la clave del fabricante y no cambia por sí solo la política SELinux.

`VirtualDeviceManager.createVirtualDevice()` exige `android.permission.CREATE_VIRTUAL_DEVICE`, que la API define para aplicaciones de sistema con roles específicos. En Android 15 la protección es `internal|role`, y el servicio aplica la comprobación de permiso en la llamada Binder. Shizuku iniciado por ADB ejecuta el UserService como UID `shell` (2000), pero eso no convierte a WAWIctrl en titular de un rol del sistema ni concede ese permiso. No hay un permiso normal de usuario ni una llamada de reflexión que elimine la comprobación.

Referencias:
- Shizuku: https://shizuku.rikka.app/introduction/
- VirtualDeviceManager: https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/main/android-35/android/companion/virtual/VirtualDeviceManager.java

## Prueba de interoperabilidad añadida

Se añadió el módulo independiente `motion-probe`, con paquete `com.wiwi.wawictrl.motionprobe`. Es otra APK, separada de WAWIctrl, sin dependencia de su código, sin Shizuku y sin permisos privilegiados.

La prueba muestra por separado:
- Sensores globales del teléfono mediante el SensorManager normal.
- Todos los InputDevice visibles y sus identificadores.
- Sensores obtenidos desde el `SensorManager` del dispositivo WAWIctrl.
- Contadores y valores en vivo de acelerómetro/giroscopio.

Interpretación:
- Si esta APK independiente recibe A/G y los valores siguen el movimiento de la 3DS, queda probado que cualquier aplicación Android que implemente `InputDevice.getSensorManager()` puede leer la IMU sin root.
- Si los sensores aparecen pero no llegan callbacks en esta APK, habrá que investigar acceso/compatibilidad del framework del fabricante entre procesos.
- Si solo se mueven los valores de la sección global, esos son los sensores físicos del teléfono y no la 3DS.

## Decisión técnica y límite de alcance

En el código actual queda una ruta de sensores por dispositivo: uinput/InputDevice para las aplicaciones que consultan explícitamente el sensor manager de ese mando. La inyección global temporal fue descartada por `ACC=false, GYRO=false` y ya no forma parte del APK.

Para que funcionen juegos de forma estable y sin sustituir los sensores físicos, las opciones reales son:
1. que el desarrollador del juego añada soporte para la IMU de mandos externos;
2. modificar el sistema/HAL en una ROM compatible, con integración privilegiada (normalmente root, ROM propia o soporte del fabricante);
3. ofrecer perfiles alternativos de apuntado que traduzcan movimiento a sticks, ratón o toques, sabiendo que no equivalen a un sensor del sistema.

La APK `motion-probe` comprobó la ruta per-InputDevice desde otro proceso y recibió callbacks A/G. La prueba global anterior obtuvo `ACC=false, GYRO=false`; su botón y su implementación se retiraron posteriormente. Para este firmware, WAWIctrl no puede publicar la IMU como sensores globales del teléfono mediante una APK + Shizuku.


## Cierre de investigación para Redmi Note 13 / HyperOS 2

La ruta per-InputDevice queda **validada en hardware y desde una APK independiente**. Las aplicaciones que enumeran el `InputDevice` WAWIctrl, obtienen `InputDevice.getSensorManager()` y se suscriben a sus sensores pueden recibir la IMU. Esto no hace que un juego que solo consulta `Context.getSystemService(SENSOR_SERVICE)` la reciba.

Se comprobaron las alternativas que podrían acercarse al `SensorManager` global:

- **DATA_INJECTION:** rechazado por el HAL para ambos sensores (`ACC=false`, `GYRO=false`).
- **VirtualSensor / VirtualDeviceManager:** no es una API disponible a una APK ordinaria; requiere `CREATE_VIRTUAL_DEVICE` (`internal|role`) y una asociación de dispositivo complementario. El UserService de Shizuku con UID shell no obtiene ese rol por estar ejecutándose fuera del proceso de la APK.
- **Sensores dinámicos del HAL:** requieren que el Sensors HAL del fabricante anuncie la conexión mediante `ISensorsCallback`; no existe una llamada de aplicación para registrar directamente un sensor global.
- **REPLAY_DATA_INJECTION / HAL_BYPASS_REPLAY_DATA_INJECTION:** son modos de desarrollo y no una salida para una compilación comercial de Android.

**Decisión:** no existe una implementación adicional, solo con Kotlin/NDK + Shizuku y sin root/ROM del fabricante, que permita registrar esta IMU como acelerómetro y giroscopio globales en este teléfono. No se debe prometer compatibilidad con juegos que dependen exclusivamente del SensorManager global.

Las alternativas de software que sí quedan abiertas son de otro tipo: convertir la IMU en joystick derecho, ratón o entrada táctil virtual. Son controles convencionales; no hacen que el juego reciba eventos de sensor. Deben desarrollarse como un modo explícito, seleccionable y con sensibilidad/zona muerta, sin sustituir la ruta per-InputDevice que ya funciona.

Referencias adicionales:
- Android 15 CREATE_VIRTUAL_DEVICE: https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/androidx-constraintlayout-release/android-35/android/companion/virtual/VirtualDeviceManager.java
- Declaración del permiso CREATE_VIRTUAL_DEVICE (internal|role): https://android.googlesource.com/platform/frameworks/base/+/android14-release/core/res/AndroidManifest.xml
- Interfaz Binder que aplica CREATE_VIRTUAL_DEVICE: https://android.googlesource.com/platform/frameworks/base/+/HEAD/core/java/android/companion/virtual/IVirtualDeviceManager.aidl
- Identidad del UserService de Shizuku: https://github.com/RikkaApps/Shizuku-API


## Alternativa implementada: movimiento como gamepad, ratón, teclado o macro

La rama experimental \`experiment/motion-sensors\` implementa una salida distinta a la publicación de sensores globales:

- **Gamepad:** velocidad angular del giroscopio o inclinación por gravedad se convierten en el stick izquierdo o derecho. Los valores se suman al stick físico seleccionado; botones y demás controles físicos siguen transmitiéndose.
- **D-pad de gamepad:** direcciones digitales de movimiento se combinan con la cruceta física; puede usarse sin salida de stick analógico.
- **Ratón:** movimiento HID relativo, integrado por tiempo de muestra y combinado con el ratón del panel táctil de la 3DS.
- **Teclado HID:** se registra un teclado físico virtual independiente del IME; las cuatro direcciones pueden mapearse a teclas editables.
- **Key Mapper:** las direcciones pueden disparar UUID de macros, lo que permite al usuario enlazar acciones que Key Mapper admita, como toques o deslizamientos. El gesto no es inyectado directamente por WAWIctrl.

El modo \`GYROSCOPE\` es relativo (velocidad angular). El modo \`TILT\` calcula roll/pitch a partir del vector de gravedad y usa la postura inicial o la última posición recentrada como neutra; no proporciona rumbo/yaw absoluto. Los ejes de gyro (X/Y/Z) y tilt (Roll/Pitch) se configuran por separado. Sensibilidad, zona muerta, ejes, inversión, stick de destino, calibración y umbral se configuran en la pantalla Controles por movimiento.

El backend HID se mantiene disponible también cuando el modo principal está en Teclado. Las entradas físicas pueden seguir usando el IME mientras las salidas de movimiento usan dispositivos HID. La salida por Key Mapper se puede utilizar sin iniciar esos dispositivos HID, siempre que la integración y las macros correspondientes estén configuradas.

**Límite:** esta ruta produce controles convencionales; no hace que un juego reciba la IMU como sensores del SensorManager global. La enumeración HID y los tests unitarios no sustituyen una prueba dentro de juegos reales. La rama experimental aún necesita comprobar en el Redmi Note 13 / HyperOS 2 la enumeración del teclado, ratón y gamepad, además de la compatibilidad/latencia en juegos concretos.


## Arrastre táctil continuo (servicio opcional de Accesibilidad)

Además de las macros discretas de Key Mapper, la rama experimental incorpora \`WAWIctrl Motion Touch\`: un servicio de accesibilidad con capacidad para ejecutar gestos, pero configurado con \`canRetrieveWindowContent=false\` (no lee el contenido de pantalla). Convierte deltas de movimiento en segmentos encadenados de un arrastre con un único dedo virtual.

Se puede ajustar la sensibilidad (25–400 %) y el punto inicial en X/Y (10–90 %). Se activa manualmente en Ajustes de Android → Accesibilidad; no requiere Shizuku ni root. WAWIctrl solo envía gestos cuando el usuario habilita tanto el servicio de Android como la salida táctil en los ajustes de movimiento. Libera el dedo cuando cesan los paquetes o se desactiva el modo.

Limitaciones: solo un dedo; no genera multitáctil, no elige automáticamente la zona de cámara del juego y al alcanzar un borde levanta/reinicia el contacto desde el punto inicial, lo que puede introducir una pausa. La aceptación depende del juego. La API de gestos existe desde API 24 y la continuación de trazos desde API 26, compatible con el minSdk 26 del proyecto. La implementación aún necesita prueba manual en HyperOS 2 y en juegos reales.

## Revisión de estabilidad Android (2026-12-26)

La conexión normal del mando ya no inicializa funciones experimentales innecesarias:

- El arranque HID normal registra solo gamepad y ratón. El teclado HID se registra bajo demanda al activar su salida y queda aislado de los errores de la conexión base.
- El dispositivo uinput de sensores está desactivado por defecto. Solo se inicia al activar explícitamente **Publicar sensores como InputDevice**. Las salidas de stick, D-pad, ratón, teclado, Key Mapper y Motion Touch no dependen de esa opción.
- El envío de informes HID se realiza en un hilo de salida separado del receptor UDP y de la interfaz. Los estados de gamepad/teclado pendientes se coalescen; los deltas relativos de ratón conservan su orden.
- El cierre de Shizuku se ejecuta fuera del hilo principal. El UserService sube a versión 8 para impedir que Shizuku reutilice un proceso anterior con una interfaz AIDL distinta.
- El puente de muestras invalida la generación del hilo anterior al desconectar/reconectar, de modo que una llamada Binder tardía no pueda consumir paquetes de una sesión nueva.
- Se retiró DATA_INJECTION, su UI, métodos AIDL y servicio. El proyecto no modifica SensorService ni sustituye los sensores físicos del teléfono.

Los tests unitarios, lint y builds de Android/3DS deben ejecutarse en CI sobre la revisión final. La estabilidad en el Redmi sigue requiriendo instalar y probar ese APK concreto; un build verde no sustituye una prueba real de Shizuku/HyperOS.

## Receptor 2.0: entradas de movimiento admitidas

La implementación de producto convierte 3DMS en controles de entrada convencionales: eje de joystick, cruceta y movimiento relativo del ratón. No publica acelerómetro/giroscopio como sensores de un `InputDevice` Android y tampoco registra un teclado HID para el movimiento. Esas dos rutas se retiraron: la primera solo la consumían aplicaciones que consultaban expresamente `InputDevice.getSensorManager()` y no hacía que el sistema ofreciera sensores globales a juegos comunes; la segunda duplicaba el modo Teclado existente.

La calibración manual del giroscopio recopila 64 muestras y solo muestra éxito cuando el promedio de bias se ha calculado. El centrado de inclinación se completa inmediatamente cuando ya hay una muestra válida o queda pendiente hasta la primera muestra válida. Los controles de movimiento comparten una única preferencia de activación; Key Mapper usa una única activación global para controles físicos y direcciones de movimiento.
