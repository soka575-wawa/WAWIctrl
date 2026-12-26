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
| `SensorManager.initDataInjection()` / `injectSensorData()` | No como función normal de producto | No crea sensores; inyecta en sensores HAL existentes | API oculta/de sistema, expresamente de prueba; el HAL debe soportarlo |
| `dumpsys sensorservice data_injection` | El comando puede estar disponible para shell | No crea sensores nuevos | Cambia el servicio a modo de prueba; no resuelve sensores externos en una ROM de producción |
| Eventos de mando (sticks/ejes) | Sí, con uinput | No | Alternativa para juegos que acepten gamepad, no es gyro |
| Emulación de ratón/táctil con uinput | Depende de los permisos de uinput y mapeo | No | Puede dar control de cámara a juegos que acepten ratón/táctil; no expone una IMU ni garantiza compatibilidad |

### Por qué no usar DATA_INJECTION como solución

AOSP documenta `DATA_INJECTION` para pruebas de los sensores del propio HAL. El servicio entra en ese modo mediante `dumpsys sensorservice data_injection`; la API `initDataInjection` y `injectSensorData` está marcada como oculta y “solo para pruebas”. No todos los HAL la soportan. Además, el modo entrega datos a sensores que ya existen y soportan inyección: no permite registrar un nuevo acelerómetro/giroscopio externo.

AOSP también reserva `REPLAY_DATA_INJECTION` para builds de desarrollo y pruebas. No es correcto activarlo en un teléfono comercial como una supuesta solución universal, porque puede alterar o sustituir temporalmente la lectura física de sensores.

Referencias:
- SensorManager AOSP, modos de inyección y restricciones: https://android.googlesource.com/platform/frameworks/base/+/HEAD/core/java/android/hardware/SensorManager.java
- SensorService AOSP: https://android.googlesource.com/platform/frameworks/native/+/master/services/sensorservice/SensorService.h

### Por qué Shizuku no elimina la restricción

Shizuku iniciado por depuración inalámbrica ejecuta servicios con identidad/privilegios de ADB shell y permite a una app usar funciones accesibles a ese UID. Eso es suficiente para la ruta `uinput` cuando el firmware permite abrir `/dev/uinput`; no convierte la app en una app de sistema, no firma el binario con la clave del fabricante y no cambia por sí solo la política SELinux.

`VirtualDeviceManager.createVirtualDevice()` exige `android.permission.CREATE_VIRTUAL_DEVICE`, que la API define para aplicaciones de sistema con roles específicos. Ejecutar un comando mediante Shizuku no concede automáticamente ese permiso a WAWIctrl.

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

No se añadirá una falsa “inyección global” que dependa de APIs ocultas de prueba o que pueda inutilizar temporalmente los sensores físicos. La ruta uinput/InputDevice se mantiene como la opción real sin root.

Para que funcionen juegos que solo leen el SensorManager global, las opciones reales son:
1. que el desarrollador del juego añada soporte para la IMU de mandos externos;
2. modificar el sistema/HAL en una ROM compatible, con integración privilegiada (normalmente root, ROM propia o soporte del fabricante);
3. ofrecer perfiles alternativos de apuntado que traduzcan movimiento a sticks, ratón o toques, sabiendo que no equivalen a un sensor del sistema.

La APK `motion-probe` permite cerrar primero el diagnóstico de interoperabilidad sin entrar en otra ronda de cambios de transmisión, calibración o uinput que ya están demostrados en el equipo.
