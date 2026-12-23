# Fise SMS

App Android (Kotlin + Jetpack Compose) para que vendedores de GLP en Perú canjeen vales de descuento FISE por SMS. No hay backend propio para el canje: el "servidor" es el número SMS del servicio, y toda respuesta llega como SMS de texto libre que hay que parsear.

## Comandos

```bash
./gradlew :app:assembleDebug      # APK en app/build/outputs/apk/debug/
./gradlew testDebugUnitTest       # tests unitarios de :app y :components (lo que corre el CI)
./gradlew :app:testDebugUnitTest --tests "xyz.ggeorge.fisesms.FiseViewModelTest"   # una sola clase
```

Para simular respuestas de FISE en el emulador, usa la skill `simular-sms-fise`.

- JDK 21 (fijado también para el daemon en `gradle/gradle-daemon-jvm.properties`).
- `:core` es un módulo JVM puro: `testDebugUnitTest` **no** ejecuta sus tests. Se corren con `./gradlew :core:test`, y el CI no los incluye.
- El nombre del APK lleva paréntesis (`fisesms-<tag>-snapshot-(<hash>)-debug.apk`): entrecomilla la ruta en la shell.
- Los tests instrumentados están desactivados en el CI (`if: false`).

## Módulos

Dependencias: `:app` → `:components` → `:core`, y `:app` → `:core`. Nunca al revés.

- `:core`: dominio sin Android (`Fise`, `SMS`, estados, `FiseRegex`). Nada de `android.*` ni Timber aquí.
- `:components`: composables reutilizables, cámara (`camera/`) y tema (paquete `xyz.ggeorge.theme`). No conoce Room, DataStore ni los ViewModels: recibe estado y callbacks.
- `:app`: `data/` (Room, Retrofit, ajustes), `interactors/` (enviar y recibir SMS), `framework/` (UI, ViewModels, notificaciones).
- `buildSrc`: versionado y lectura de secretos para Gradle.

No hay framework de inyección: `FiseSMSApp` crea las dependencias y `MainActivity` las pasa a los ViewModels con factories.

## Flujo de un SMS

1. `ProcessScreen` muestra el formulario; el estado (DNI de 8 dígitos, vale de 13, solo dígitos) vive en `FiseViewModel`. "Enviar" solo se habilita con ambos completos y sin otro envío en curso.
2. `FiseViewModel` toma alias, número de servicio y SIM de `SettingsRepository` y arma el mensaje: `fise <alias> <DNI> <vale>` o, para el saldo, `Saldo <alias>`.
3. `SMSManager.send` suspende hasta que el sistema confirma el envío (`sentIntent`). Que el SMS salga no significa que el vale se procesó: eso lo dice la respuesta, que se espera con un tiempo límite.
4. `SmsReceiver` (declarado en el manifest, funciona con la app cerrada) descarta los remitentes que no son el número configurado ni los oficiales (`Fise.SERVICE_PHONE_NUMBERS`), clasifica con `FiseStateResolver`, extrae datos con `Fise.fromSMS`, guarda en Room y notifica.
5. La UI **observa Room**; el receiver nunca habla directamente con el ViewModel.

Tablas de Room:
- `fise`: historial de vales procesados con éxito; la clave es el código del vale.
- `processing_result`: solo la última respuesta de cada tipo, `id = 1` para vales e `id = 2` para saldo. Se conserva: no se borra al leerla.

## Plantillas de respuesta

Están documentadas en `core/.../util/FiseRegex.kt`, junto a las regex. `FiseStateResolver` decide el estado comparando el texto con cada plantilla, no por su primera palabra, y `Fise.fromSMS` extrae los datos después:

| Respuesta | `FiseState` |
|---|---|
| `El cupon se proceso correctamente. DNI: … CUPON: … IMPORTE: S/. 20` | `PROCESSED` |
| `VALE PROCESADO: 2024/10/25 22:45:04 0000…` | `PREVIOUSLY_PROCESSED` (¡no es un éxito!) |
| `DOC.BENEF. O VALE ERRADO` | `WRONG` |
| `El saldo de su cuenta <alias> es: Saldo disponible: … Saldo contable: …` | `CHECK_BALANCE` |
| Cualquier otra cosa | `SYNTAX_ERROR` |

Otros avisos de FISE también empiezan por "El", así que no clasifiques por prefijo. En la pantalla se muestra el saldo **contable**, no el disponible. Si cambia una plantilla, actualiza el comentario, la regex, el resolver y sus tests a la vez.

## Ajustes y permisos

- `SettingsRepository` (DataStore `settings`) es la única fuente de alias (por defecto `ah01`), número de servicio (`55555`), SIM (`-1` = la predeterminada del sistema) y el interruptor del escáner. No escribas esos valores a mano en otro sitio ni renombres las claves: los usuarios perderían su configuración.
- No hay diálogo propio de permisos al arrancar. Cada permiso se pide con el diálogo nativo al usarlo: SMS y notificaciones al enviar o consultar saldo, cámara al activar el escáner, estado del teléfono al abrir el selector de SIM. Si está denegado permanentemente, un snackbar lleva a los ajustes del sistema.

## Escáner

"Escanear vale con la cámara" (`RealtimeVision` en el código) no procesa nada en el dispositivo: toma una foto, la comprime y la sube a una API propia (`data/api/`, `POST /inference`), que devuelve DNI y vale para rellenar el formulario. Es lo único de la app que usa Internet. `InferenceCouponFiseAnalyzer` es un esqueleto vacío.

## Versionado, firma y publicación

- No hay versión que editar: `Versioning` (buildSrc) saca `versionName` del último tag de git y `versionCode` de la hora actual. Sin `ANDROID_ENV=RELEASE` añade `-snapshot-(<hash>)`.
- Compilar necesita los tags: en un clon superficial o sin tags la configuración de Gradle falla (`git fetch --prune --unshallow`, como hace el CI).
- Firma debug: usa `secrets/debug-keystore.jks` si existe; si no, la de `~/.android`. En local no hace falta ningún secreto.
- Firma release: sin `secrets/release-keystore.jks` el APK sale sin firmar. En git solo están los `.jks.aes`; el CI los descifra. Contraseñas por variable de entorno o `local.properties` (`{DEBUG,RELEASE}_KEYSTORE_PASSWORD`, `{DEBUG,RELEASE}_KEY_PASSWORD`). Nunca subas un `.jks`.
- Push a `master` → artefacto snapshot. Tag `v*.*.*` → release en GitHub. El workflow manual "Bump version" crea y sube el tag, es decir, **publica**.
- "Bump version" recorta el tag a 6 caracteres: calcula mal la siguiente versión si algún número llega a dos dígitos (p. ej. `v2.10.0`).

## Convenciones

- Comentarios y textos de la interfaz en español, escritos directamente en los composables (`strings.xml` solo tiene el nombre de la app). Commits estilo Conventional Commits (`feat:`, `fix(ámbito):`…); el historial mezcla inglés y español.
- Los ViewModels exponen `StateFlow` y funciones normales; no hay un `onEvent` con enums de eventos.
- Dependencias en `gradle/libs.versions.toml`. Excepción: el plugin de serialización tiene su versión escrita en `app/build.gradle.kts`. Al subir Kotlin, sube también KSP.
- Logs con Timber. En release `ReleaseTree` no registra nada.

## Cuidado con

- `minSdk` 23 sin desugaring: `java.time` no existe antes de API 26 (`buildSrc` sí puede usarlo, corre en la JVM).
- R8 está desactivado a propósito en release: daba problemas con el plugin de serialización, que usan las rutas de navegación. No lo actives sin probar un APK release.
- Un cambio de esquema de Room exige subir la versión y escribir la `Migration` en `AppDatabase`, y registrarla en `FiseSMSApp`. No se exportan esquemas.
- Un SMS largo llega como varios PDU en el mismo broadcast: hay que unirlos antes de parsear.
- Las fotos del escáner contienen datos personales: se guardan en `cacheDir` y se borran al terminar la lectura (`CameraScreen` borra la original y `FiseViewModel` la comprimida).
- Algunos archivos usan CRLF: conserva el final de línea de cada uno para no ensuciar el diff.
- La ruta `Charts` está registrada en el `NavHost` pero ninguna pestaña lleva a ella.
