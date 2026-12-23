# Fise SMS

App Android (Kotlin + Jetpack Compose) para que vendedores de GLP en Perú canjeen vales de descuento FISE por SMS. No hay backend propio para el canje: el "servidor" es el número SMS del servicio, y toda respuesta llega como SMS de texto libre que hay que parsear.

## Comandos

```bash
./gradlew :app:assembleDebug      # APK en app/build/outputs/apk/debug/
./gradlew testDebugUnitTest       # tests unitarios de :app, :components y :agent (lo que corre el CI)
./gradlew :app:testDebugUnitTest --tests "xyz.ggeorge.fisesms.FiseViewModelTest"   # una sola clase
```

Para simular respuestas de FISE en el emulador, usa la skill `simular-sms-fise`.

- JDK 21 (fijado también para el daemon en `gradle/gradle-daemon-jvm.properties`).
- `:core` es un módulo JVM puro: `testDebugUnitTest` **no** ejecuta sus tests. Se corren con `./gradlew :core:test`, y el CI no los incluye.
- El nombre del APK lleva paréntesis (`fisesms-<tag>-snapshot-(<hash>)-debug.apk`): entrecomilla la ruta en la shell.
- Los tests instrumentados están desactivados en el CI (`if: false`).

## Módulos

Dependencias: `:app` → `:components` → `:core`, `:app` → `:core` y `:app` → `:agent`. Nunca al revés, y `:agent` no depende de ningún otro.

- `:core`: dominio sin Android (`Fise`, `SMS`, estados, `FiseRegex`). Nada de `android.*` ni Timber aquí.
- `:components`: composables reutilizables, cámara (`camera/`) y tema (paquete `xyz.ggeorge.theme`). No conoce Room, DataStore ni los ViewModels: recibe estado y callbacks.
- `:app`: `data/` (Room, Retrofit, ajustes), `interactors/` (enviar y recibir SMS), `framework/` (UI, ViewModels, notificaciones), `agent/` (lo que el agente de voz sabe hacer en esta app: herramientas, instrucciones y estado).
- `:agent`: motor de conversación por voz (paquete `xyz.ggeorge.agent`): contrato (`VoiceAgent`, `VoiceSession`, `VoiceEvent`, `VoiceToolbox`), `VoiceConversation` (une proveedor, audio y herramientas), `audio/` (micrófono y altavoz) y `gemini/`, lo único que conoce al proveedor. No sabe nada de FISE ni guarda la clave: `FiseSMSApp` se la pasa.
- `buildSrc`: versionado y lectura de secretos para Gradle.

No hay framework de inyección: `FiseSMSApp` crea las dependencias y `MainActivity` las pasa a los ViewModels con factories.

## Flujo de un SMS

1. `ProcessScreen` muestra el formulario; el estado (DNI de 8 dígitos, vale de 13, solo dígitos) vive en `FiseViewModel`. "Enviar" solo se habilita con ambos completos y sin otro envío en curso.
2. `FiseViewModel` toma alias, número de servicio y SIM de `SettingsRepository` y arma el mensaje: `fise <alias> <DNI> <vale>` o, para el saldo, `Saldo <alias>`.
3. `SMSManager.send` suspende hasta que el sistema confirma el envío (`sentIntent`). Que el SMS salga no significa que el vale se procesó: eso lo dice la respuesta, que se espera con un tiempo límite.
4. `SmsReceiver` (declarado en el manifest, funciona con la app cerrada) descarta los remitentes que no son el número configurado ni los oficiales (`Fise.SERVICE_PHONE_NUMBERS`), pasa el texto a `FiseRepository.saveReply` y notifica.
5. `FiseRepository` clasifica con `FiseStateResolver`, extrae los datos con `Fise.fromSMS` y guarda en Room. Es la única puerta a los DAO.
6. La UI **observa el repositorio**; el receiver nunca habla directamente con el ViewModel.
7. Si Android cierra la app durante la espera, `FiseViewModel` la retoma desde `SavedStateHandle`. No quites esa parte: evita que se reenvíe un vale pendiente.

Tablas de Room:
- `fise`: historial de vales procesados con éxito; la clave es el código del vale.
- `processing_result`: solo la última respuesta sobre un vale (`id = 1`), que se conserva al leerla, con el DNI y el código enviados: los textos de "errado" y "ya usado" no los traen, y sin ellos no se podría dibujar el vale con la app cerrada.
- `awaiting_reply`: una fila por cada SMS enviado sin respuesta. Caducan a las 2 horas (`LATE_REPLY_WINDOW_MS`): sin plazo, un vale que FISE nunca contestó haría dudar de todas las respuestas siguientes.
- `unmatched_rejection`: "errado" o "ya usado" que llegaron con varios vales en espera. No se adivina de cuál son: `CouponReply.doubt` lleva todos los candidatos y la pantalla los muestra juntos. Cuando otro SMS confirma uno, `FiseRepository.settle` deduce cuál se rechazó (`CouponReply.rejected`). Si el SMS confirma un vale anterior sin resolver dudas, va solo al historial y la espera sigue.
- `balance`: una fila por cada saldo contable recibido. La última es el saldo que se muestra en Procesar, también mientras se consulta otro; todas forman la gráfica de Historial > Saldo.

## Plantillas de respuesta

Están documentadas en `core/.../util/FiseRegex.kt`, junto a las regex. `FiseStateResolver` decide el estado comparando el texto con cada plantilla, no por su primera palabra, y `Fise.fromSMS` extrae los datos después:

| Respuesta | `FiseState` |
|---|---|
| `El cupon se proceso correctamente. DNI: … CUPON: … IMPORTE: S/. 20` | `PROCESSED` |
| `VALE PROCESADO: 2024/10/25 22:45:04 000010123456781` | `PREVIOUSLY_PROCESSED` (¡no es un éxito!) |
| `DOC.BENEF. O VALE ERRADO` | `WRONG` |
| `El saldo de su cuenta <alias> es: Saldo disponible: … Saldo contable: …` | `CHECK_BALANCE` |
| Cualquier otra cosa | `SYNTAX_ERROR` |

Otros avisos de FISE también empiezan por "El", así que no clasifiques por prefijo. En la pantalla se muestra el saldo **contable**, no el disponible. Si cambia una plantilla, actualiza el comentario, la regex, el resolver y sus tests a la vez.

## Ajustes y permisos

- `SettingsRepository` (DataStore `settings`) es la única fuente de alias (por defecto `ah01`), número de servicio (`55555`), SIM (`-1` = la predeterminada del sistema), DNI o RUC del usuario (vacío si no lo indicó), el interruptor del escáner y "Consultar saldo tras cada canje" (apagado por defecto). Este último lo ejecuta `SmsReceiver`, para que funcione con la app cerrada, y cuesta un SMS más por vale. No escribas esos valores a mano en otro sitio ni renombres las claves: los usuarios perderían su configuración.
- No hay diálogo propio de permisos al arrancar. Cada permiso se pide con el diálogo nativo al usarlo: SMS y notificaciones al enviar o consultar saldo, cámara al activar el escáner, micrófono al abrir el agente, estado del teléfono al abrir el selector de SIM. Si está denegado permanentemente, un snackbar lleva a los ajustes del sistema.

## Resultado de un envío

La usan personas mayores: textos grandes, lo importante primero (si ingresó dinero y cuánto) y sin tener que desplazarse.

- `transactionOutcome` convierte `CouponStatus` en textos. Solo un vale procesado muestra un monto; cualquier otro caso debe dejar claro que no ingresó dinero.
- `TransactionResultScreen` ocupa toda la pantalla por encima de las pestañas; en Procesar queda el último vale dibujado, con cualquier resultado, o una fila con su miniatura si la pantalla es baja (`LastTransaction`).
- La pantalla se cierra sola a los 8 s solo si ingresó dinero y no hay nada más que leer (`canCloseItself`). No lo hace si el usuario la toca, mientras el agente lo cuenta ni con la app en segundo plano. Los demás resultados piden leer o corregir algo: no los cierres.
- Muchas veces el usuario no recuerda si ya canjeó un vale. Si está en el historial de este teléfono, `FiseViewModel` avisa sin gastar un SMS (`AlreadyRedeemed`). Si responde FISE, `FiseAgent` saca el DNI del RUC que cierra el SMS (`10` + DNI + dígito verificador) y se compara con "Mi DNI o RUC" de Ajustes, que también se guarda tocando "El DNI … es mío" en el resultado.
- El confeti sale solo la primera vez que se ve un canje (`isResultNew`): al repasar un vale viejo haría pensar que volvió a ingresar dinero.
- `FiseVoucher` (`:components`) dibuja el vale de papel y cuenta ahí toda la espera, sin barras ni círculos de carga: flota al enviarse, un recuadro va del código al DNI mientras lo revisa el Banco de la Nación y, con la respuesta, se escribe la fecha a mano junto al DNI, como hacen los agentes. `VoucherMark` es la etiqueta con el resultado: verde solo si ingresó dinero, rojo solo si hay algo que corregir y gris para lo demás. El mismo dibujo se usa en Procesar y en Historial > Vales. Los números van en una línea para poder compararlos con el original.
- Historial > Vales tiene un buscador: DNI o vale (enteros o una parte) y fechas ("23/12", "diciembre 2026", "ayer"). `CouponSearch` (`data/`) es la única búsqueda: la usan la pantalla y la herramienta `buscar_en_historial` del agente, que la escribe en el buscador para que se vea. Las palabras que no entiende van a `unknown`, para no decir que no hay vales cuando no se entendió. Se vacía al salir del historial.
- Diseño: sobrio, letra Roboto, un solo botón principal (siempre azul y en una línea, `ButtonLabel`) y color solo en la etiqueta del vale y en el monto. La única excepción es el agente: su esfera (`SignalOrb`), el borde luminoso (`VoiceEdgeGlow`) y el globo con lo que dice (`SpeechBubble`), en una misma familia de azules claros. La paleta es fija (`SignalColors` y `Theme.kt`), sin colores dinámicos. El papel es claro también en modo oscuro.
- Comprueba los cambios en una pantalla de 360x640 dp y con la letra del sistema al 150 %.

## Agente de voz

El motor está en `:agent` y lo propio de FISE en `agent/` de `:app`. Maneja la app conversando: registra y envía vales, consulta el saldo, lee el historial, cambia ajustes y abre pantallas. Es autónomo a propósito: decide él cuándo enviar, sin confirmación obligatoria.

- `AgentTools` es todo lo que puede hacer. No ejecuta nada en la app: emite un `AgentRequest` y `AgentOverlay` lo cumple con las mismas funciones que los botones (`sendCoupon()`, `checkBalance()`…). No dupliques el envío. Solo comprueba hechos: números completos, vale no canjeado ya aquí y un solo envío a la vez.
- **Los números los manda el formulario**, no el modelo. `enviar_vale` no recibe números. Valida el largo antes de `onDniChange`/`onCodeChange`, que recortan lo que sobra: 9 dígitos pasarían por un DNI.
- `enviar_vale` se niega si ese mismo vale sigue en `awaiting_reply`; `reenviar_vale` es para cuando el usuario, ya advertido, insiste.
- `VoiceConversation` (`:agent`) lleva la conversación: reintenta sola los cortes breves (`VoiceLimits`), y toda llamada a una herramienta recibe respuesta aunque falle o se cuelgue, porque el modelo se queda mudo hasta tenerla. Tras un corte, el modelo recibe las últimas frases (`Recap`, solo en memoria), pero los números salen siempre del formulario.
- `enviar_vale` y `consultar_saldo` esperan hasta 8 s (`QUICK_ANSWER_MS`, menos que `VoiceLimits.toolMs`) y devuelven el resultado: mientras tanto el modelo calla, y así no está hablando cuando llega el SMS. Si tarda más, se le cuenta con `VoiceConversation.tell`, que corta lo que esté diciendo. Nunca por los dos caminos. En ambos casos, con los textos de `transactionOutcome`. Nunca le pases el texto crudo de un SMS: es de fuera, y él puede actuar.
- `AgentViewModel` no conoce a los demás ViewModels; los une `AgentOverlay`. Hasta `onStarted`, el estado que llega es el del vale anterior y no se cuenta.
- Interfaz: solo la esfera, que flota sin mover la app, los subtítulos y la bolita que escribe en el formulario (`FormGuide`). La esfera ondula un poco con la voz de quien hable, y más con la del usuario, para que sepa que se le oye; sin estirarse ni emitir ondas. La bolita es plana, negra en modo claro y blanca en oscuro, y es solo un dibujo: el número se guarda entero antes de animarlo. No añadas etiquetas ni botones: el estado se ve en el movimiento y se dice en palabras al lector de pantalla. Se termina tocándola o con "Parar", en la barra.
- Red lenta (3G): `AudioUplink` baja la voz a 8 kHz si se acumula sin salir, y `PlaybackGate` junta audio antes de seguir tras un corte. Con buena red no cambian nada.
- La sesión se cierra a los 3 minutos, al salir de la app o con una llamada. No hay servicio en segundo plano.
- Registro (Ajustes > Configuración avanzada > Registro del agente): `VoiceConversation.report` mide cada conversación y `AgentLogRepository` (DataStore `agent_log`) guarda las últimas 30, con el tipo de red. Sirve para saber qué pasa en 3G, porque en release no hay logs. Solo números, valores de listas cerradas y nombres de herramientas: nada de texto libre ni mensajes de error. No sale del teléfono si el usuario no lo comparte.
- Ni DNI, ni vale, ni transcripciones, ni audio, ni la URL de conexión (lleva la clave) van a logs o a disco.
- Proveedor y clave se eligen en Ajustes > Configuración avanzada > Agente. `AgentProviderRepository` (DataStore `agent`, aparte de `settings`) guarda una clave por proveedor, cifrada con el almacén de Android (`KeystoreCipher`). La clave no vuelve a la pantalla ni la lee el agente. Sin clave no aparece la pestaña "Agente".
- La pantalla solo ofrece los proveedores que existen, y su nombre y dónde se saca la clave salen de `VoiceProvider`: no los escribas en la interfaz.
- Para desarrollar, `GEMINI_API_KEY` por variable de entorno o `local.properties` sirve de clave de prueba solo en `debug`; en `release` va siempre vacía. El nivel gratuito puede usar lo que se dice para mejorar sus productos: prueba con datos ficticios.

### Cómo añadir un proveedor de voz

1. Crea en `:agent` el paquete `<proveedor>/` con una clase que implemente `VoiceAgent`: su `VoiceProvider`, su `audioFormat` y una `VoiceSession` que traduzca sus mensajes a `VoiceEvent` y los `VoiceTool` a su esquema. Las herramientas deben bloquear la respuesta hasta `respondToTool`.
2. Separa la conversión de mensajes en una clase pura y pruébala con ejemplos, como `GeminiMessages`.
3. Añádelo en `FiseSMSApp`, en `agentProviderRepository` y en `voiceAgents`. Aparecerá solo en Ajustes. Para usar tokens temporales basta otro `VoiceCredentialProvider`.

Nada más debería cambiar: ni pantalla, ni audio, ni herramientas, ni instrucciones.

## Escáner (obsoleto)

El modelo ya no se mantiene. El código se conserva marcado con `@Deprecated`, apagado por defecto y escondido en Ajustes > Configuración avanzada. No lo borres ni lo amplíes.

"Escanear vale con la cámara" (`RealtimeVision` en el código) no procesa nada en el dispositivo: toma una foto, la comprime y la sube a una API propia (`data/api/`, `POST /inference`), que devuelve DNI y vale para rellenar el formulario. Junto con el agente de voz, es lo único de la app que usa Internet. `InferenceCouponFiseAnalyzer` es un esqueleto vacío.

## Versionado, firma y publicación

- No hay versión que editar: `Versioning` (buildSrc) saca `versionName` del último tag de git y `versionCode` de la hora actual. Sin `ANDROID_ENV=RELEASE` añade `-snapshot-(<hash>)`.
- Compilar necesita los tags: en un clon superficial o sin tags la configuración de Gradle falla (`git fetch --prune --unshallow`, como hace el CI).
- Firma debug: usa `secrets/debug-keystore.jks` si existe; si no, la de `~/.android`. En local no hace falta ningún secreto.
- Firma release: sin `secrets/release-keystore.jks` el APK sale sin firmar. En git solo están los `.jks.aes`; el CI los descifra. Contraseñas por variable de entorno o `local.properties` (`{DEBUG,RELEASE}_KEYSTORE_PASSWORD`, `{DEBUG,RELEASE}_KEY_PASSWORD`). Nunca subas un `.jks`.
- Push a `master` → artefacto snapshot. Tag `v*.*.*` → release en GitHub. El workflow manual "Bump version" crea y sube el tag, es decir, **publica**.
- "Bump version" recorta el tag a 6 caracteres: calcula mal la siguiente versión si algún número llega a dos dígitos (p. ej. `v2.10.0`).

## Convenciones

- Comentarios y textos de la interfaz en español, escritos directamente en los composables (`strings.xml` solo tiene el nombre de la app). Commits estilo Conventional Commits (`feat:`, `fix(ámbito):`…); el historial mezcla inglés y español.
- Cada pantalla tiene un `XRoute` que conoce el ViewModel y un `XScreen` privado que solo recibe estado y lambdas. El estado se recoge con `collectAsStateWithLifecycle()`.
- Los ViewModels exponen un único `uiState` inmutable y funciones normales (el texto del formulario va aparte, en `dni` y `code`); no hay un `onEvent` con enums de eventos.
- Dependencias en `gradle/libs.versions.toml`. Kotlin en los módulos Android lo pone AGP (no apliques `org.jetbrains.kotlin.android`); su versión sale de `kotlin` en el catálogo. Al subir Kotlin, comprueba que KSP lo admite.
- Logs con Timber. En release `ReleaseTree` no registra nada.

## Cuidado con

- `minSdk` 23 sin desugaring: `java.time` no existe antes de API 26 (`buildSrc` sí puede usarlo, corre en la JVM). Compose 1.13, Material 3 1.5, Navigation 2.10, core 1.20, DataStore 1.3 y CameraX 1.7 ya exigen `minSdk` 24: están en la última versión que admite 23.
- No subas `targetSdk` a 37 sin probarlo con SMS reales: desde ahí Android retiene 3 horas los SMS que parecen códigos de verificación, y `SmsReceiver` podría recibir tarde la respuesta de FISE. `compileSdk` sí puede subir.
- R8 está desactivado a propósito en release: daba problemas con el plugin de serialización, que usan las rutas de navegación. No lo actives sin probar un APK release.
- Un cambio de esquema de Room exige subir la versión y escribir la `Migration` en `AppDatabase`, y registrarla en `FiseSMSApp`. No se exportan esquemas.
- Un SMS largo llega como varios PDU en el mismo broadcast: hay que unirlos antes de parsear.
- Las fotos del escáner (y las de vales reales) contienen datos personales: se guardan en `cacheDir` y se borran al terminar la lectura (`CameraScreen` borra la original y `FiseViewModel` la comprimida).
- Algunos archivos usan CRLF: conserva el final de línea de cada uno para no ensuciar el diff.
- Cada tipo de notificación tiene su id: con uno solo, el aviso del saldo borraba el de un vale sin leer.
