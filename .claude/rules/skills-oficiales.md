# Skills oficiales de Android en este proyecto

Las skills de Google en `.claude/skills/` son guías genéricas. Donde choquen con `CLAUDE.md`, manda `CLAUDE.md`. En concreto:

- **`android-permissions-security`**: su ejemplo muestra un `AlertDialog` antes de pedir el permiso. Aquí no: se lanza directamente el diálogo nativo al usar la función y, si está denegado permanentemente, un snackbar lleva a los ajustes.
- **`testing-setup`**: no instales Hilt, Koin, JaCoCo, Robolectric ni plugins de capturas, ni crees `AGENTS.md`, salvo que se pida. Las dependencias se pasan por constructor; prueba con fakes y JUnit4.
- **`camerax`**: propone `CameraXViewfinder` y ML Kit. La app usa `PreviewView` y lee el vale en un servidor; cambiarlo es una migración aparte, no parte de un arreglo.
- **`android-intent-security`**: `SmsReceiver` debe seguir con `exported="true"` y el permiso `BROADCAST_SMS`; si no, no recibe los SMS del sistema.
- **`edge-to-edge`**: `MainActivity` ya aplica los insets del `Scaffold` y `imePadding()`. Comprueba qué insets están ya consumidos antes de añadir otro padding.
