---
name: simular-sms-fise
description: Simula en el emulador las respuestas por SMS del servicio FISE (vale procesado, ya usado, errado, saldo, texto desconocido) para probar SmsReceiver, el parseo, las notificaciones y la interfaz. Úsala al cambiar las plantillas, FiseRegex, FiseStateResolver, SmsReceiver o la pantalla de resultados.
---

# Simular respuestas SMS de FISE

`adb emu` solo funciona con emuladores. La app debe estar instalada, abierta al menos una vez y con el permiso `RECEIVE_SMS` concedido (skill `probar-en-emulador`).

El remitente tiene que ser `55555`, `58996` o el número configurado en Ajustes; los demás se ignoran.

Usa solo datos inventados, como los de abajo: un DNI o un vale real es información personal.

## Respuestas

Los mensajes van en una sola línea; las regex aceptan espacios donde el SMS real trae saltos de línea. Si hay varios emuladores, añade `-s <serial>` después de `adb`.

```bash
# PROCESSED
adb emu sms send 55555 "El cupon se proceso correctamente. DNI: 12345678 CUPON: 0505250000001 IMPORTE: S/. 20"

# PREVIOUSLY_PROCESSED
adb emu sms send 55555 "VALE PROCESADO: 2024/10/25 22:45:04 000010000000001"

# WRONG
adb emu sms send 55555 "DOC.BENEF. O VALE ERRADO"

# CHECK_BALANCE
adb emu sms send 55555 "El saldo de su cuenta ah01 es: Saldo disponible: S/. 150.00 Saldo contable: S/. 200.51"

# SYNTAX_ERROR (empieza por "El", pero no es un vale procesado)
adb emu sms send 55555 "El servicio no se encuentra disponible"

# Remitente ajeno: no debe pasar nada
adb emu sms send 99999 "El cupon se proceso correctamente. DNI: 12345678 CUPON: 0505250000002 IMPORTE: S/. 20"
```

## Resultado esperado

| Respuesta | Notificación | Historial |
|---|---|---|
| `PROCESSED` | "Vale procesado: S/ 20.00" | Añade el vale, o actualiza el que tenga el mismo código |
| `PREVIOUSLY_PROCESSED` | "Vale ya utilizado" | Sin cambios |
| `WRONG` | "DNI o vale incorrecto" | Sin cambios |
| `CHECK_BALANCE` | "Saldo contable": S/ 200.51, no 150.00 | Sin cambios |
| `SYNTAX_ERROR` | "Respuesta de FISE" con el texto recibido | Sin cambios |
| Remitente ajeno | Ninguna | Sin cambios |

Sin permiso de notificaciones no hay aviso, pero la pantalla sí se actualiza. Prueba también con la app en segundo plano: el receiver está en el manifest y debe funcionar igual.

## Si cambias una plantilla

El emulador no sustituye a los tests. Actualiza a la vez el comentario y la regex de `FiseRegex.kt`, `FiseStateResolver` si hace falta, `FiseMessagesTest` y los ejemplos de esta skill. Después:

```bash
./gradlew testDebugUnitTest
```
