#ifndef CONTROLLER_CONFIG_H
#define CONTROLLER_CONFIG_H

/*
 * IP de ejemplo inicial del receptor Android. Cada usuario debe cambiarla
 * a la direccion IPv4 que muestra WAWIctrl for Android en su red local.
 * Tambien puede editarse desde la 3DS; el valor elegido queda guardado en la SD.
 */
#define TARGET_IP "192.168.1.100"

/* Puerto inicial. Puede cambiarse en la 3DS; Android debe usar el mismo valor. */
#define TARGET_PORT 4950

/* Un paquete por fotograma: normalmente hasta 60 paquetes por segundo. */
#define SEND_EVERY_N_FRAMES 1

#endif
