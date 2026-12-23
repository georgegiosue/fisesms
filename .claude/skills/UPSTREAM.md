# Origen de las skills oficiales de Android

Copiadas sin modificar de <https://github.com/android/skills> (enlazado desde
<https://developer.android.com/tools/agents/android-skills>). © Google LLC, Apache License 2.0;
cada carpeta incluye su `LICENSE.txt`.

- Versión: `v1.0.28`
- Commit: `8e780adf75c24cefcd8d0f239c4b9cd0a4227724` (2026-12-17)

| Skill | Ruta en el repositorio oficial |
|---|---|
| `edge-to-edge` | `system/edge-to-edge` |
| `camerax` | `camera/camerax` |
| `android-permissions-security` | `security/android-permissions-security` |
| `android-intent-security` | `security/android-intent-security` |
| `testing-setup` | `testing/testing-setup` |

No las edites aquí: una actualización sobrescribiría los cambios. Lo que en este proyecto se hace de
otra forma está en `.claude/rules/skills-oficiales.md`.

Para actualizarlas, con Android CLI (`android skills add --agent=claude --project=. <skill>`) o
copiando de nuevo la carpeta desde el repositorio. Revisa el diff y cambia la versión de arriba.

`probar-en-emulador` y `simular-sms-fise` son propias de este repositorio.
