# Origen de las skills

## Oficiales de Android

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

## De la comunidad: `android-architecture`

Google no publica una skill de arquitectura (comprobado en `v1.0.28`). Esta resume su guía oficial de
<https://developer.android.com/topic/architecture>, pero **no es de Google** ni está avalada por Google.

- Origen: <https://github.com/yamixst/android-architecture-skills>, carpeta `skills/android-architecture`
- Commit: `392311b5cd60ddf6f26da785648a4c05104f431f` (2026-10-17). Instalada el 2026-12-23.
- Licencia: Apache 2.0, © 2026 Mikhail Yatsenko (`LICENSE.txt`). Deriva de documentación de Google con
  licencia CC BY 4.0 (`NOTICE`).
- Omitido: `scripts/audit_architecture.py`, `evals/` y `README.md`. Solo se instala Markdown.
- Modificado: en `SKILL.md` se quitó el paso que ejecutaba el script y se añadió `license` a la
  cabecera; en `SKILL.md` y `references/sources.md` se quitó la indicación de descargar páginas en vivo.
  Ambos llevan un comentario que lo avisa. El resto es idéntico al original.

Para actualizarla no hay instalador: lee completos los archivos nuevos antes de copiarlos, repite las
omisiones y cambia el commit de arriba.

## Propias

`probar-en-emulador` y `simular-sms-fise` son de este repositorio.
