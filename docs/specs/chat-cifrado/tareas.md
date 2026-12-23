# Tareas: chat cifrado

## T1 — El cifrado y sus claves

- **Depende de:** ninguna
- **Puede tocar:** `docs/specs/chat-cifrado/`, `chat/domain/port`, `chat/infrastructure`, `application*.yml` (main y test),
  `backend/README.md`, tests nuevos de `chat`
- **No puede tocar:** tests existentes, migraciones existentes
- **Riesgo:** alto (datos personales, arranque de la aplicación)
- **Qué hacer:** puerto `MessageSeal`, AES-256-GCM, configuración y arranque que falla sin clave.
- **Listo cuando:** criterios 2 a 5 + `git gate` en verde.
- **Evidencia:**

## T2 — Los mensajes se guardan cifrados

- **Depende de:** T1
- **Puede tocar:** `chat/domain`, `chat/application`, `db/migration/chat` (nueva), tests nuevos de `chat`,
  `docs/mapa-funcionalidades/chat.md`, `docs/specs/chat/spec.md` (solo la referencia), `docs/remaster/PLAN.md` §11
- **No puede tocar:** tests existentes, migraciones existentes, contrato HTTP
- **Riesgo:** alto (migración de datos)
- **Qué hacer:** columna `body_sealed`, cifrar al insertar y descifrar al cargar.
- **Listo cuando:** criterios 1, 2, 4, 6 y 7 + `git gate` en verde + la app en `local` con `curl` y la fila en la base.
- **Evidencia:**
