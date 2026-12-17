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

/* En reposo se envia un mantenimiento cada 250 ms; los cambios son inmediatos. */
#define SEND_KEEPALIVE_INTERVAL_MS 250u

#endif
