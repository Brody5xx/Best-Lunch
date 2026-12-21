# Protocolo Bluetooth de la lonchera eléctrica

Sacado de la app oficial (versión 1.0.5). Sirve para hacer una app propia que hable con la lonchera.

## 1. Conexión

| Qué | UUID |
|---|---|
| Servicio | `FFF0` (`0000fff0-0000-1000-8000-00805f9b34fb`) |
| Escribir comandos | `FFF2` |
| Recibir respuestas (activar notificaciones) | `FFF1` |

Pasos al conectar:
1. Conectar y descubrir servicios.
2. Activar notificaciones en `FFF1`.
3. Mandar el comando **UUID del equipo**, luego **sincronizar hora**, luego **pedir estado**.
4. Mientras está conectado, la app oficial pide el estado cada cierto tiempo ("latido").

## 2. Forma de cada mensaje

```
02  CMD  [DATOS...]  CHK  03
```

- `02` = inicio, `03` = fin
- `CMD` = número del comando
- `CHK` = (suma de CMD + todos los DATOS) XOR `0x5A`, quedándose con el último byte (& 0xFF)
- Los números de 2 bytes van **al revés** (little-endian): primero el byte bajo y después el alto.

## 3. Comandos

| Comando | CMD | Datos | Ejemplo completo |
|---|---|---|---|
| UUID del equipo | fijo | — | `02 50 02 00 03` |
| Pedir estado | `51` | — | `02 51 0B 03` |
| Encender equipo | `53` | `04` | `02 53 04 0D 03` |
| Apagar equipo | `53` | `03` | `02 53 03 0C 03` |
| Sincronizar hora | `40` | `01, minutos_del_día (2 bytes), segundos, unidad, 00, 00` | 21:15:00 en °C → `02 40 01 FB 04 00 00 00 00 1A 03` |
| Programar trabajo | `40` | `00, modo, temperatura, duración_min (2 bytes), hora_programada_min (2 bytes)` | ver abajo |

- **minutos_del_día** = hora × 60 + minutos (ej. 12:30 → 750)
- **unidad**: `00` = °C, `01` = °F

### Modos

| Modo | Valor | Cómo lo usa la app oficial |
|---|---|---|
| Ninguno (parar) | `00` | todo en 0 |
| Mantener caliente | `01` | 120 min, temperatura 60 |
| Calentar | `02` | 20 a 50 min, hora programada 0 |
| Calentar programado (minutero) | `03` | duración + hora de comida |

### Ejemplos de "Programar trabajo"

| Acción | Bytes |
|---|---|
| Mantener caliente (120 min, 60) | `02 40 00 01 3C 78 00 00 00 AF 03` |
| Calentar 30 min a 60 | `02 40 00 02 3C 1E 00 00 00 C6 03` |
| Calentar 30 min, comida a las 12:30 | `02 40 00 03 3C 1E 00 EE 02 D7 03` |
| Parar | `02 40 00 00 00 00 00 00 00 1A 03` |

## 4. Respuesta de estado (por `FFF1`, 15 bytes)

| Byte | Significado |
|---|---|
| 0 | `02` inicio |
| 1 | comando |
| 2 | estado: 0 listo, 1 mantener caliente, 2 calentando, 3 programado; otros: pausa / falla / deshabilitado |
| 3–4 | minutos de calentado que faltan |
| 5 | temperatura |
| 6–7 | hora de comida (minutos del día) |
| 8 | batería |
| 9 | cargando |
| 10 | banderas: bit 0 = botones bloqueados, bit 1 = pantalla en °F (comprobado) |
| 11–12 | minutos de calentado programados (byte bajo primero; comprobado: `1E 00` = 30) |
| 13 | CHK |
| 14 | `03` fin |

Comprobado con la lonchera real:
- La temperatura de un trabajo **siempre va en °C** (75..100), aunque la lonchera muestre °F. Si se manda en °F (ej. 212) contesta `02 40 00 00 1A 03` y no lo acepta.
- La temperatura que manda en el estado (byte 5) viene en la unidad de la pantalla (°F si el bit 1 del byte 10 está prendido).
- Cada mensaje llega dos veces seguidas.
- Unos segundos después de recibir un comando, la lonchera bloquea sus botones sola (bit 0 del byte 10).

- Respuesta a un comando 0x40: `02 40 00 01 1B 03` = aceptado, `02 40 00 00 1A 03` = rechazado.
- El Minutero (modo 3) solo se acepta con la comida por lo menos 1 hora después (a las 3:23 aceptó 4:25, rechazó comida a 50 min). Para horas más cercanas la app manda "Calentar" a la hora de empezar.
- Estados (byte 2): 0 lista, 1 mantener, 2 calentando, 3 programada, 5 falla, 6 apagada, 10 pausa.

Falta confirmar: los valores exactos de pausa, falla y deshabilitado.

## 5. Límites de seguridad que respeta la app oficial

- Calentar: entre 20 y 50 minutos.
- Ningún calentado de más de 5 horas.
- Si se programa una hora, el calentado tiene que terminar antes de esa hora.
