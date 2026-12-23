# Skills de Android en este proyecto

Las skills de `.claude/skills/` tomadas de Google o de la comunidad (`android-architecture`) son guías genéricas. Donde choquen con `CLAUDE.md`, manda `CLAUDE.md`. En concreto:

- **`android-permissions-security`**: su ejemplo muestra un `AlertDialog` antes de pedir el permiso. Aquí no: se lanza directamente el diálogo nativo al usar la función y, si está denegado permanentemente, un snackbar lleva a los ajustes.
- **`testing-setup`**: no instales Hilt, Koin, JaCoCo, Robolectric ni plugins de capturas, ni crees `AGENTS.md`, salvo que se pida. Las dependencias se pasan por constructor; prueba con fakes y JUnit4.
- **`camerax`**: propone `CameraXViewfinder` y ML Kit. La app usa `PreviewView` y lee el vale en un servidor; cambiarlo es una migración aparte, no parte de un arreglo.
- **`android-intent-security`**: `SmsReceiver` debe seguir con `exported="true"` y el permiso `BROADCAST_SMS`; si no, no recibe los SMS del sistema.
- **`edge-to-edge`**: `MainActivity` ya aplica los insets del `Scaffold` y `imePadding()`. Comprueba qué insets están ya consumidos antes de añadir otro padding.

## `android-architecture`

Úsala para revisar capas, estado y flujo de datos. Es de la comunidad y resume la guía de Google. Aquí no apliques:

- **Hilt**: sus ejemplos lo usan siempre. Las dependencias se crean en `FiseSMSApp` y se pasan por constructor.
- **Más módulos o Navigation 3**: bastan `:app`, `:components`, `:core` y `:agent`, con Navigation Compose. Un repositorio nuevo va en el paquete `data/` de `:app`.
- **Casos de uso** que solo reenvían una llamada, y **sincronización con WorkManager u offline-first**: no hay backend que sincronizar; Room ya es la fuente única de verdad.
- **R8 y Baseline Profiles** (P-1 a P-3): R8 está desactivado a propósito.
- **`Instant` y `java.time`** en sus plantillas: `minSdk` 23 sin desugaring.
- **`stringResource`** para los mensajes: los textos van en los composables. Sí vale su idea de fondo: el ViewModel expone qué pasó y la interfaz elige el texto.
- **Escáner obsoleto** (`data/api/`, `camera/`): no lo refactorices.

Haz los cambios por pasos, con los tests en verde, sin renombrar tablas de Room ni claves de DataStore.
