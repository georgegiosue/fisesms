---
name: probar-en-emulador
description: Compila Fise SMS, la instala en el emulador, la abre y comprueba el resultado con capturas y logs. Úsala para ver la app funcionando, verificar un cambio de interfaz o de permisos, o reproducir un error en ejecución.
---

# Probar la app en el emulador

Trabaja solo contra un emulador. En un teléfono real, "Enviar" y "Consultar saldo" mandan SMS de verdad al servicio FISE: pueden canjear un vale y tener costo. No lo uses sin que te lo pidan expresamente.

`adb` y `emulator` pueden no estar en el PATH. En macOS están en `~/Library/Android/sdk/platform-tools/adb` y `~/Library/Android/sdk/emulator/emulator`.

## 1. Elegir el emulador

```bash
adb devices -l
```

Anota el serial `emulator-55xx`. Los ejemplos usan `emulator-5554`; cámbialo si es otro. Si no hay ninguno encendido, lista los disponibles y arranca uno en segundo plano:

```bash
emulator -list-avds
emulator -avd <nombre>
```

Está listo cuando `adb -s emulator-5554 shell getprop sys.boot_completed` devuelve `1`.

## 2. Compilar e instalar

```bash
ANDROID_SERIAL=emulator-5554 ./gradlew :app:installDebug
```

Sin `ANDROID_SERIAL`, Gradle instala en todos los dispositivos conectados, incluido un teléfono.

Si falla con `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, la app instalada tiene otra firma. Desinstalarla borra su historial y sus ajustes: pregunta antes.

## 3. Abrir y observar

```bash
adb -s emulator-5554 shell am start -n xyz.ggeorge.fisesms/.framework.ui.activities.MainActivity
adb -s emulator-5554 exec-out screencap -p > <carpeta temporal>/pantalla.png
adb -s emulator-5554 logcat -d -s SmsReceiver FiseViewModel SMSManager AndroidRuntime:E
```

Guarda las capturas fuera del repositorio y ábrelas para comprobar lo que muestran. `SmsReceiver` solo escribe en el log cuando falla: sin líneas suyas no significa que no haya recibido el SMS.

## 4. Permisos

Estado actual (`granted`, `USER_SET` = denegado una vez, `USER_FIXED` = denegado permanentemente):

```bash
adb -s emulator-5554 shell dumpsys package xyz.ggeorge.fisesms
```

Para volver a ver el diálogo nativo de un permiso:

```bash
adb -s emulator-5554 shell pm revoke xyz.ggeorge.fisesms android.permission.SEND_SMS
adb -s emulator-5554 shell pm clear-permission-flags xyz.ggeorge.fisesms android.permission.SEND_SMS user-set user-fixed
```

Revocar un permiso cierra la app; ábrela de nuevo.

## 5. Qué comprobar

- El cambio, en la pantalla afectada, con una captura.
- Si tocaste la interfaz: modo oscuro, teclado abierto y texto grande.
- Si tocaste el envío o las respuestas: sigue con la skill `simular-sms-fise`.

Informa de lo que viste, no de lo que debería pasar.
