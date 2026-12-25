# WAWIctrl — investigación experimental de giroscopio y acelerómetro

**Rama:** \`experiment/motion-sensors\`  
**Base:** HEAD corregido de \`release/2.0\`.  
**Estado:** investigación y diseño. Esta rama no modifica la candidata estable ni activa sensores todavía.

## 1. Lectura en Nintendo 3DS

La ruta soportada por libctru es el servicio HID. No hace falta acceder directamente al sensor por I2C:

1. La aplicación inicializa HID mediante \`hidInit()\` (ya se usa para botones y pantalla táctil).
2. Activa ambos sensores y comprueba los códigos Result:
   - \`HIDUSER_EnableAccelerometer()\`
   - \`HIDUSER_EnableGyroscope()\`
3. En cada ciclo de captura llama a \`hidScanInput()\`.
4. Lee la muestra más reciente con \`hidAccelRead(accelVector*)\` y \`hidGyroRead(angularRate*)\`.
5. Al cerrar, desactiva únicamente los sensores cuya activación tuvo éxito, antes de \`hidExit()\`.

Para el giroscopio existe \`HIDUSER_GetGyroscopeRawToDpsCoefficient(float*)\`. Hay que consultarlo, comprobar el resultado y utilizarlo para convertir las lecturas raw a grados por segundo. No deben tratarse los enteros raw como grados/s.

En libctru, el acelerómetro es un vector de tres enteros con signo de 16 bits. La estructura del giroscopio tiene campos \`x, z, y\`: X es roll, Z es yaw y Y es pitch. No se debe serializar suponiendo que el orden físico de los miembros equivale a XYZ convencional; se deben mapear los nombres y ejes explícitamente.

**Ejemplo mínimo contrastado:** el proyecto homebrew [R.O.B.](https://github.com/Swiftloke/ROB) activa ambos sensores, ejecuta \`hidScanInput()\` y obtiene sus datos con \`hidAccelRead()\` y \`hidGyroRead()\`. Demuestra que una aplicación homebrew normal puede leerlos, pero escanea una vez por frame y no resuelve captura de alta frecuencia.

## 2. Eventos HID y búferes circulares

libctru expone \`HIDEVENT_Accel\`, \`HIDEVENT_Gyro\`, \`hidWaitForEvent()\` y \`hidWaitForAnyEvent()\`. HID proporciona eventos independientes de acelerómetro y giroscopio; son preferibles a un bucle de espera ocupado.

La implementación actual de libctru lee el índice actual de cada región compartida y copia solamente la muestra más reciente:
- Acelerómetro: región en offset de bytes \`0x108\`, con 8 slots.
- Giroscopio: región en offset de bytes \`0x158\`, con 32 slots.

Los offsets y el detalle de los anillos proceden de ingeniería inversa documentada por 3dbrew; no son una API pública estable de libctru. Las capacidades de 8 y 32 entradas son tamaños de búfer, no frecuencias de muestreo.

**Consecuencia importante:** \`hidAccelRead()\` y \`hidGyroRead()\` sólo exponen la última muestra copiada por \`hidScanInput()\`. Si el sensor produce varias muestras entre dos iteraciones del bucle normal de 60 Hz, las anteriores pueden perderse aunque todavía estuvieran en el anillo.

### Captura propuesta

Crear un módulo aislado para sensores que:
- Lea y conserve el índice productor del anillo.
- Drene todas las entradas nuevas en el orden correcto; valide índices y límites.
- Detecte wraparound, sobreescritura del productor y pérdida de muestras.
- Guarde muestras en una cola local acotada y con timestamp.
- Use los eventos HID como despertador, no como contador de muestras: varios updates pueden quedar coalescidos mientras la aplicación está ocupada. El índice productor es la fuente de verdad.
- Mantenga offsets, tamaños y lectura del anillo encapsulados en un único módulo para facilitar correcciones futuras.

No se debe llamar a \`hidScanInput()\` en paralelo desde un hilo de sensores: actualiza estado global estático de libctru que también usa el escaneo normal de controles. Un solo propietario debe escanear la entrada convencional. El drenaje de sensores se integra inmediatamente después del scan o se implementa con una lectura aislada y sincronizada de las regiones compartidas.

## 3. Frecuencia real: límite de la API y medición

La API pública permite activar y desactivar sensores, leer valores, obtener eventos y recuperar el coeficiente raw-to-dps del giroscopio. No expone un setter público para solicitar una frecuencia de salida concreta.

El comando HID documentado se identifica como \`EnableGyroscopeLow\`; por tanto, no se debe prometer un modo de giroscopio de alta velocidad configurable mediante esta API. Tampoco se debe deducir una tasa a partir del tamaño del buffer.

**La frecuencia real debe medirse en hardware:**
1. Registrar el índice productor y \`svcGetSystemTick()\` en un intervalo sostenido.
2. Contar avances, vueltas del anillo y slots perdidos por separado para ambos sensores.
3. Estimar Hz a partir de los ticks transcurridos y del número de muestras nuevas, contemplando wraparound.
4. Repetir en reposo, con carga de red y con actividad de UI.
5. Medir Old 3DS y New 3DS por separado.
6. Exponer Hz efectivo, intervalo medio y extremos, jitter, overruns, muestras descartadas y Hz realmente transmitidos.

El receptor puede reducir la tasa mediante decimación; no puede crear muestras por encima de lo producido por el HID de la consola. El objetivo de tasa debe fijarse después de medir, no antes.

## 4. Calibración, unidades y orientación

### Giroscopio
- Aplicar el coeficiente entregado por \`HIDUSER_GetGyroscopeRawToDpsCoefficient()\`.
- En reposo, durante un periodo breve, estimar bias por eje y restarlo a la salida calibrada.
- Mantener la muestra raw disponible para diagnóstico.
- No integrar indefinidamente velocidades angulares sin corregir el bias: el error acumulado genera deriva de orientación.

### Acelerómetro
La API \`hidAccelRead()\` devuelve valores raw, pero libctru no proporciona junto a \`accelVector\` una conversión pública a m/s² o g. No etiquetar esos enteros como unidades físicas sin calibración.

Registrar valores raw en varias orientaciones estáticas conocidas. La magnitud en reposo debe ser compatible con una gravedad. Estimar offset/escala por eje, comprobar signos y asignación de ejes girando la consola en direcciones conocidas y documentar las unidades utilizadas en el protocolo.

El acelerómetro mide gravedad más aceleración traslacional. Durante movimientos arbitrarios no puede separar por sí solo ambas contribuciones.

### Orientación fusionada
Los sensores entregan aceleración y velocidad angular, no un quaternion ni rumbo absoluto. Más adelante se puede evaluar un filtro complementario, Mahony o Madgwick:
- Integrar el giroscopio usando el intervalo real entre muestras.
- Corregir roll/pitch con acelerómetro cuando la magnitud sea compatible con 1 g.
- No prometer yaw absoluto estable: la interfaz HID normal no documenta un magnetómetro de rumbo, así que el yaw derivado del giroscopio deriva.
- Conservar aceleración y velocidad angular calibradas como datos primarios incluso si también se calcula orientación fusionada.

## 5. Transporte sin alterar 3DCP v5

No extender ni cambiar silenciosamente el paquete de mando 3DCP v5. Botones, sticks, triggers y ACK deben conservar exactamente su comportamiento.

Añadir un datagrama independiente con magic/version propios, por ejemplo \`3DMS\`, enviado al mismo puerto UDP del receptor. Campos mínimos:
- magic, versión y flags de validez;
- sequence monotónico;
- timestamp monotónico del emisor, preferiblemente microsegundos derivados de ticks;
- unidades y orden de ejes explícitos;
- acelerómetro X/Y/Z;
- giroscopio roll/pitch/yaw;
- intervalo de muestra y, opcionalmente, un pequeño lote de muestras consecutivas.

Para sensores, usar UDP best-effort: no pedir ACK por muestra ni retransmitir valores antiguos. Una muestra de movimiento obsoleta suele ser peor que una pérdida. Sequence, timestamp, métricas de jitter y contador de overruns permiten observar pérdidas. Se pueden agrupar varias muestras por datagrama para reducir overhead, preservando el timing individual y manteniendo paquetes por debajo de un MTU LAN conservador.

El envío de sensores nunca debe bloquear el camino de mando convencional. Usar cola productor/consumidor acotada, prioridad estricta para botones/sticks y un ritmo de envío independiente. Si se llena la cola, descartar muestras antiguas y contar el descarte; no retrasar el mando.

## 6. Exposición real en cada receptor

Enviar seis números al PC/teléfono no equivale a registrar un sensor del sistema. Cada plataforma necesita un endpoint nativo que las aplicaciones puedan consumir.

### Windows: primera prueba con DualShock 4

El receptor Desktop ya tiene perfiles virtuales DualShock 4 y Xbox 360 a través de ViGEm. El camino inicial más prometedor es DS4: el reporte extendido de DS4 incluye acelerómetro, giroscopio y timestamp, y vgamepad 0.2.0 documenta setters para esos campos.

- El perfil Xbox 360 no ofrece IMU; usar DS4 para este experimento.
- La API Python documentada por vgamepad recibe los campos de acelerómetro y giroscopio como enteros con signo de 16 bits (-32768 a 32767). No asumir que esos enteros son grados/s o g: hay que convertir desde unidades físicas a la escala del reporte DS4, con calibración y validación contra un mando real/lector DS4.
- Mantener timestamp y cadencia coherentes; medir qué frecuencia acepta el camino virtual.
- Verificar primero con un lector que consuma explícitamente los reportes de movimiento DS4. Después probar Steam Input y un juego objetivo por separado.
- Un dispositivo DS4 visible no significa que cualquier juego ni la API genérica Windows Sensor API vean los sensores.

Si se exige un sensor genérico del sistema Windows, haría falta investigar una vía de driver/dispositivo HID Sensor independiente; el mando Xbox/ViGEm no es ese sensor.

### Linux: HID Sensor Hub / IIO

El backend actual \`/dev/uinput\` cubre botones, ejes y dispositivos de entrada convencionales, pero no crea automáticamente un sensor genérico IIO.

Ruta estándar para investigar:
1. Crear dispositivo virtual con \`/dev/uhid\`.
2. Describirlo con HID Usage Page Sensor (\`0x20\`), usages de acelerómetro 3D y velocidad angular, report IDs, unidades, rangos lógicos y longitudes correctas.
3. Comprobar que el kernel vincula \`hid-sensor-hub\` y los drivers de función.
4. Verificar la aparición de dispositivos IIO y validar datos/unidades.

También se puede probar una ruta DS4 extendida si el driver Linux del mando consume el reporte IMU, pero no equivale a exponer un sensor IIO genérico. El acceso a \`/dev/uhid\` necesita permisos/udev específicos. Un juego debe además consumir IIO o una API compatible; no todos los juegos lo harán automáticamente.

### Android: la limitación más fuerte

El receptor Android actual crea un mando HID genérico mediante \`/system/bin/hid\`. Añadir datos o descriptor al mando puede permitir que aplicaciones que leen directamente ese dispositivo HID/controlador accedan a ellos, pero no crea entradas en Android \`SensorManager\`.

AOSP documenta que VirtualDeviceManager/VirtualSensor requiere la capacidad privilegiada \`CREATE_VIRTUAL_DEVICE\` y asociación/rol adecuados; no es una capacidad que una APK normal pueda asumir. Ejecutar un UserService mediante Shizuku no concede automáticamente un permiso signature/privileged.

Orden recomendado:
1. Probar primero el stream 3DMS y un monitor IMU dentro de WAWIctrl Android.
2. Investigar un dispositivo HID Sensor separado como experimento raw-HID, verificando qué APIs lo ven en el firmware real.
3. Explorar VirtualDeviceManager/VirtualSensor sólo en un dispositivo donde se compruebe que los permisos de sistema necesarios están disponibles.
4. No afirmar que SensorManager recibe datos cuando lo único expuesto es un dispositivo HID de mando.

## 7. Orden de implementación recomendado

1. **Probe 3DS:** aplicación de diagnóstico que activa sensores y registra raw, coeficiente gyro, ticks, índices, tasa, jitter y overruns. Probar primero el Old 3DS XL del proyecto; repetir en New 3DS si está disponible.
2. **Captura:** módulo aislado con lectura de anillo, calibración, timestamps, cola acotada y contadores. No tocar el ritmo actual de controles ni el refresco de UI.
3. **Protocolo:** pruebas unitarias de parseo 3DMS, endianess, secuencia, timestamps, batch, flags inválidos y límites.
4. **Windows:** DS4 IMU virtual en el perfil PlayStation; Xbox 360 debe quedar idéntico. Validar con una app lectora DS4 real.
5. **Linux:** prototipo de /dev/uhid y Sensor Usage Page; verificar IIO en kernels/distribuciones objetivo.
6. **Android:** decidir entre acceso raw-HID/controlador y sensor virtual privilegiado, sin asumir que el segundo está permitido.
7. **Prueba end-to-end:** medir Hz real, jitter, antigüedad de muestras al llegar, pérdidas, drops de cola, CPU y batería. Sólo después decidir qué se puede integrar.

## 8. Referencias técnicas

- libctru HID API: https://github.com/devkitPro/libctru/blob/master/libctru/include/3ds/services/hid.h
- libctru HID implementation (lectura de anillos, eventos y llamadas HIDUSER): https://github.com/devkitPro/libctru/blob/master/libctru/source/services/hid.c
- 3dbrew HID Services: https://3dbrew.org/wiki/HID_Services
- 3dbrew HID Shared Memory: https://3dbrew.org/wiki/HID_Shared_Memory
- Ejemplo homebrew de lectura/log de sensores R.O.B.: https://github.com/Swiftloke/ROB
- vgamepad 0.2.0, extensión DS4 IMU: https://github.com/yannbouteiller/vgamepad/releases/tag/v0.2.0
- Linux HID Sensors Framework: https://www.kernel.org/doc/html/latest/hid/hid-sensor.html
- AOSP VirtualDeviceManager: https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/androidx-graphics-release/android-34/android/companion/virtual/VirtualDeviceManager.java

## 9. Límites explícitos de esta rama experimental

- No restaurar código de giroscopio/acelerómetro en \`release/2.0\`.
- No modificar el paquete 3DCP v5 para transportar sensores.
- No cambiar el procesamiento actual de controles de 60 Hz, refresco UI de 10 Hz, comportamiento de pantallas ni perfiles de salida existentes.
- No fusionar soporte de sensores hasta medir la tasa en hardware y validar receptores y aplicaciones reales.


### Implementation review update (2026-12-25)

- Accelerometer and gyroscope sample periods are now estimated from the HID shared-memory index-zero timestamps (current and previous values), with 104 Hz and 101 Hz used only as startup fallbacks. The firmware records measured rates and overrun counts in `network.log`.
- The Linux/Windows DS4 receiver now emits ordinary controller reports for 3DCP updates and extended DS4 reports only when a new 3DMS sample arrives. This avoids manufacturing repeated sensor events at the controller's 60 Hz update rate.
- DS4 gyro values are scaled to the virtual controller's 1024 units/(degree/second) sensor convention using the vgamepad Linux DS4 calibration scale. This still requires hardware/game validation of axis orientation and Windows driver behavior.


### Accelerometer calibration refinement (2026-12-25)

- The accelerometer no longer advertises a fixed 512 raw-counts-per-g scale as calibrated.
- The firmware estimates raw counts per g from the magnitude `sqrt(x²+y²+z²)` across 100 consecutive plausible samples. The estimate is accepted only when the coefficient of variation is at most 10%; an unstable window is discarded and calibration retries.
- Calibration samples are not forwarded. The receiver gets accelerometer samples only after bit 3 (`ACCEL_CALIBRATED`) is set in 3DMS flags. The gyro continues through its independent 64-sample zero-rate calibration and is gated by bit 2.
- The encoder, Python receiver and Android receiver reject samples whose sensor-specific calibration flag is absent. The fallback value in the packet header is metadata only until bit 3 is set.
- The calibration math is isolated in the portable C module `motion_accel_calibration.c` and exercised by native tests for orientation-independent magnitude, unstable-window rejection/retry and invalid samples.
- Keep the 3DS still during startup calibration. Physical raw scale, sensor axes, rate/jitter and game-level motion behavior still require validation on the target Old 3DS XL and receiving hosts.


## Implementación experimental Android InputDevice (2026-12-25)

La rama añade un segundo dispositivo virtual mediante `/system/bin/uinput`,
independiente del gamepad y del ratón existentes. Usa `INPUT_PROP_ACCELEROMETER`,
ABS_X/Y/Z para aceleración, ABS_RX/RY/RZ para velocidad angular y
`MSC_TIMESTAMP` para conservar los intervalos entre muestras. Se selecciona
el mapeo de sensores DualShock 4 que AOSP proporciona por VID/PID; la escala
Linux se fija en 8192 cuentas/g para acelerómetro y 1024 cuentas/(grado/s) para
giroscopio, y Android convierte después a m/s² y rad/s.

El receptor solo reenvía muestras cuando ambas fuentes están activas y
calibradas. La cola entre el receptor UDP y Shizuku es acotada y descarta las
muestras más antiguas si se satura; no bloquea la ruta de botones/sticks.
También se intenta esta ruta desde el backend Shizuku RemoteProcess alternativo.

**Compatibilidad aún pendiente de hardware:** confirmar en el Redmi Note 13 /
HyperOS que existe `/system/bin/uinput`, que la identidad shell puede abrir
`/dev/uinput`, que Android enumera ambos sensores en
`InputDevice.getSensorManager()`, y que una aplicación real recibe los eventos.
No equivale a sensores del `SensorManager` global; los juegos deben consultar
los sensores asociados al dispositivo de entrada (Android 12+).
