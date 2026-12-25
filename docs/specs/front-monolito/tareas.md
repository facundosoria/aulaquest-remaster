# Tareas: front actual contra el monolito

Cada tarea es un pull request contra `develop`. El código de referencia es la rama
`tarea/front-primer-tramo`: se llevan de ahí los archivos de la tarea. Las rutas son relativas a
`frontend/app/src/app/`.

Valen para todas:

- **No puede tocar:** `backend/`, los tests que ya existían, archivos de otra tarea y, en los
  compartidos (`adapters/index.ts`, `adapters/permissions.ts`, archivos de rutas, `topbar`,
  `assets/i18n/`), líneas que no sean las suyas.
- **Puede tocar además:** `docs/mapa-funcionalidades/` (la pantalla que conecta) y su evidencia en este
  archivo.
- **Traducciones:** ninguna tarea toca `assets/i18n/`. Todas las claves nuevas van juntas, al final, en
  T40 (`tarea/front-textos`). Hasta que entre, esos textos se ven como clave en el modo monolito, y el
  cuerpo de cada pull request lo dice. Un test que dependa de una clave nueva va con T40. El motivo: el
  paso "ip publicas" del gate marca un número que ya está en los archivos de traducciones de `develop`; lo
  resuelve el dueño.
- **Listo cuando**, además de lo propio: los comandos de "Cómo se verifica" del plan sin fallos
  nuevos en los dos modos y `git gate` en verde (que no mira el front).
- **Evidencia:** un estado por criterio (`comprobado`, `no hecho`, `no pude comprobar` con el
  motivo), la salida de los comandos, una captura del recorrido y `git gate --recibo`.

Los tamaños se midieron sobre la versión 5 más `tarea/front-sesion` f52133e75, que todavía no
cerró. T1 no lleva nada de sesión: el corte al salir y la renovación van en T39.

## Qué pull request llevó cada tarea

El número de tarea que vale es el de este archivo. Los pull requests #150 a #154 se titularon con los números del plan
general, que no coinciden. #145 es esta spec y #157, la imagen de la web.

| Tarea | Pull request |
|---|---|
| T1 | #147 |
| T2 | #155 |
| T3 | #181 |
| T4 | #182 |
| T5 | #185 |
| T6 | #186 |
| T7 | #187 |
| T8 | #188 |
| T9 | #189 |
| T10 | #190 |
| T11 | #179 |
| T12 | #180 |
| T13 | #150 (dice T10) |
| T14 | #151 (dice T11a) |
| T15 | #152 (dice T11b) |
| T16 | #153 (dice T12); arreglo posterior, #162 |
| T17 | #154 (dice T13) |
| T18 | #158 |
| T19 | #159 |
| T20 | #160 |
| T21 | #161 |
| T22 | #163 |
| T23 | #164 |
| T24 | #165 |
| T25 | #166 |
| T26 | #167 |
| T27 | #168 |
| T28 | #169 |
| T29 | #173 |
| T30 | #174 |
| T31 | #175 |
| T32 | #170 |
| T33 | #171; nombres en las inscripciones, #183 y #184 |
| T34 | #172 |
| T35 | #176 |
| T36 | #177 |
| T37 | #178 |
| T38 | #146 |
| T39 | #156 |
| T40 | **todavía no entró**: rama `tarea/front-textos`, sin subir |

## T1 — Modo monolito: configuración, interceptor y errores

- **Tamaño medido:** 282 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** ninguna
- **Puede tocar:** angular.json; package.json; proxy.conf.monolith.cjs; app.config.ts; core/interceptors/case-converter.interceptor.ts; core/monolith/adapter.ts; core/monolith/monolith-mode.on.ts; core/monolith/monolith-mode.ts; core/monolith/monolith.interceptor.ts; core/monolith/problem.ts; compartidos, solo sus líneas: `adapters/index.ts` vacío y `monolith.interceptor.ts` sin las dos líneas de sesión (renovar y corte al salir); `signing-out` pasa a T39
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, cambia cómo salen todos los pedidos
- **Qué hacer:** Sumar la configuración `monolith`, el interceptor con la lista de adaptadores vacía, la traducción de errores. Nada de sesión.
- **Listo cuando:** criterio 1 de la spec: con la lista vacía los dos modos compilan y se comportan como antes; `git gate` en verde.
- **Evidencia:** pendiente.

## T2 — Entrar, renovar, salir e inicio por rol, sin Google

- **Tamaño medido:** 334 líneas de código, 182 de tests, 0 de traducciones
- **Depende de:** T1
- **Puede tocar:** core/models/auth.model.ts; core/monolith/adapters/auth.adapter.spec.ts; core/monolith/adapters/auth.adapter.ts; core/monolith/adapters/session-ids.ts; core/monolith/alerts.guard.ts; core/monolith/monolith.interceptor.spec.ts; core/organization/organization-context.service.ts; core/routing/authenticated-shell.routes.ts; core/services/permissions.service.ts; core/services/token-store.service.ts; features/auth/ui/google-login/google-login.component.ts; features/profile/ui/google-account-card/google-account-card.component.html; features/profile/ui/google-account-card/google-account-card.component.ts; compartidos, solo sus líneas: `adapters/index.ts`, `permissions.ts` (tabla base, 22)
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, login y sesiones
- **Qué hacer:** Traducir las rutas de sesión, armar la tabla de permisos por rol y ocultar Google.
- **Listo cuando:** criterios 2, 11 de la spec: los cuatro roles entran, recargan y salen; no hay botón de Google en modo monolito; `git gate` en verde.
- **Evidencia:** pendiente.

## T3 — Activar la cuenta y registrarse con código

- **Tamaño medido:** 426 líneas de código, 0 de tests, sus traducciones en T40
- **Depende de:** T2
- **Puede tocar:** core/monolith/problem-text.ts; features/auth/monolith/account-screens.css; features/auth/monolith/accounts.api.ts; features/auth/monolith/activate.page.html; features/auth/monolith/activate.page.ts; features/auth/monolith/register.page.html; features/auth/monolith/register.page.ts; features/auth/pages/login-page/login-page.component.html; features/auth/pages/login-page/login-page.component.ts; compartidos, solo sus líneas: `auth.routes.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, alta de cuentas
- **Qué hacer:** Sumar las pantallas de activación y registro. Espera `POST /api/v1/auth/registration` en `develop`.
- **Listo cuando:** criterios 3, 4 de la spec: una cuenta invitada se activa y entra; un alumno se registra con el código; `git gate` en verde.
- **Evidencia:** pendiente.

## T4 — Inscripción con código y menú de la cuenta

- **Tamaño medido:** 226 líneas de código, 0 de tests, sus traducciones en T40
- **Depende de:** T3
- **Puede tocar:** features/auth/monolith/enrollment.page.html; features/auth/monolith/enrollment.page.ts; compartidos, solo sus líneas: `auth.routes.ts`, `topbar`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, alta en un curso
- **Qué hacer:** Sumar la pantalla de inscripción y los dos ítems del menú.
- **Listo cuando:** criterio 4 de la spec: un alumno se inscribe con el código y el curso aparece; `git gate` en verde.
- **Evidencia:** pendiente.

## T5 — Aceptar los términos

- **Tamaño medido:** 229 líneas de código, 174 de tests, sus traducciones en T40
- **Depende de:** T3
- **Puede tocar:** core/monolith/adapters/terms.adapter.spec.ts; core/monolith/adapters/terms.adapter.ts; features/auth/monolith/terms-text.spec.ts; features/auth/monolith/terms-text.ts; features/auth/pages/accept-terms-page/accept-terms-page.component.html; features/auth/pages/accept-terms-page/accept-terms-page.component.ts; features/auth/pages/accept-terms-page/accept-terms-page.monolith.spec.ts; compartidos, solo sus líneas: `adapters/index.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, login: pantalla previa a usar la cuenta
- **Qué hacer:** Traducir términos y adaptar la pantalla de aceptación.
- **Listo cuando:** criterio 3 de la spec: una cuenta nueva ve el texto vigente, lo acepta y no se le vuelve a pedir; `git gate` en verde.
- **Evidencia:** pendiente.

## T6 — Administración de cuentas: pedidos y estilos

- **Tamaño medido:** 148 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T2
- **Puede tocar:** features/admin/monolith/accounts.api.ts; features/admin/monolith/admin-screens.css
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, administración de cuentas
- **Qué hacer:** Sumar el cliente de cuentas; todavía sin ruta.
- **Listo cuando:** criterio 3 de la spec: compila en los dos modos y nada lo usa todavía; `git gate` en verde.
- **Evidencia:** pendiente.

## T7 — Administración de cuentas: la pantalla

- **Tamaño medido:** 366 líneas de código, 0 de tests, sus traducciones en T40
- **Depende de:** T6
- **Puede tocar:** features/admin/monolith/accounts.page.html; features/admin/monolith/accounts.page.ts; compartidos, solo sus líneas: `admin.routes.ts`, `permissions.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, cambia roles y estados de cuentas
- **Qué hacer:** Sumar la pantalla y su ruta.
- **Listo cuando:** criterio 3 de la spec: el administrador invita, suspende, reactiva y cambia un rol; `git gate` en verde.
- **Evidencia:** pendiente.

## T8 — Parámetros

- **Tamaño medido:** 283 líneas de código, 0 de tests, sus traducciones en T40
- **Depende de:** T7
- **Puede tocar:** features/admin/monolith/configuration.api.ts; features/admin/monolith/parameters.page.html; features/admin/monolith/parameters.page.ts; compartidos, solo sus líneas: `admin.routes.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Sumar la pantalla de parámetros.
- **Listo cuando:** criterio 3 de la spec: el administrador cambia un parámetro, ve el historial y lo vuelve a fábrica; `git gate` en verde.
- **Evidencia:** pendiente.

## T9 — Ajustes de la organización

- **Tamaño medido:** 231 líneas de código, 29 de tests, sus traducciones en T40
- **Depende de:** T8
- **Puede tocar:** core/monolith/adapters/settings.adapter.spec.ts; core/monolith/adapters/settings.adapter.ts; features/admin/monolith/settings.page.html; features/admin/monolith/settings.page.ts; compartidos, solo sus líneas: `admin.routes.ts`, `adapters/index.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Traducir los ajustes y sumar su pantalla.
- **Listo cuando:** criterio 3 de la spec: un ajuste cambiado se ve después de recargar; `git gate` en verde.
- **Evidencia:** pendiente.

## T10 — Publicar los términos

- **Tamaño medido:** 285 líneas de código, 138 de tests, 0 de traducciones
- **Depende de:** T9, T5
- **Puede tocar:** features/admin/monolith/monolith-screens.spec.ts; features/admin/monolith/terms.page.html; features/admin/monolith/terms.page.ts; compartidos, solo sus líneas: `admin.routes.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, texto legal que aceptan las cuentas
- **Qué hacer:** Sumar la pantalla de publicación.
- **Listo cuando:** criterio 3 de la spec: el administrador publica una versión y la siguiente cuenta la ve; `git gate` en verde.
- **Evidencia:** pendiente.

## T11 — Avisos por sondeo

- **Tamaño medido:** 333 líneas de código, 109 de tests, 0 de traducciones
- **Depende de:** T2
- **Puede tocar:** core/monolith/adapters/notifications.adapter.spec.ts; core/monolith/adapters/notifications.adapter.ts; core/monolith/polling.spec.ts; core/monolith/polling.ts; core/realtime/notification-stream.service.ts; features/notifications/data-access/notification-feed.ts; features/notifications/data-access/services/notifications.service.ts; features/notifications/pages/notifications-page/notifications-page.component.ts; features/notifications/ui/notification-bell/notification-bell.component.html; features/notifications/ui/notification-bell/notification-bell.component.ts; features/notifications/ui/notification-filters/notification-filters.component.html; features/notifications/ui/notification-filters/notification-filters.component.ts; compartidos, solo sus líneas: `adapters/index.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Reemplazar el canal en vivo por sondeo en la campana y las notificaciones.
- **Listo cuando:** criterio 9 de la spec: un aviso nuevo aparece sin recargar y se puede marcar leído; `git gate` en verde.
- **Evidencia:** pendiente.

## T12 — Chat por sondeo

- **Tamaño medido:** 473 líneas de código, 65 de tests, sus traducciones en T40
- **Depende de:** T11
- **Puede tocar:** core/monolith/refusal.spec.ts; core/monolith/refusal.ts; features/chat/data-access/chat-stomp.service.ts; features/chat/monolith/chat-monolith.service.spec.ts; features/chat/monolith/chat-monolith.service.ts; features/chat/monolith/monolith-chat-panel.component.ts; compartidos, solo sus líneas: `topbar`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Sumar el panel de chat del modo monolito.
- **Listo cuando:** criterio 9 de la spec: dos cuentas del curso se escriben y se leen; `git gate` en verde.
- **Evidencia:** pendiente.

## T13 — Mis cursos y abrir uno

- **Tamaño medido:** 324 líneas de código, 96 de tests, sus traducciones en T40
- **Depende de:** T2
- **Puede tocar:** core/layout/navigation/backoffice-catalog.ts; core/layout/navigation/navigation.ts; core/monolith/adapters/courses.adapter.spec.ts; core/monolith/adapters/courses.adapter.ts; features/courses/pages/cohort-layout-page/cohort-layout-page.component.ts; features/courses/ui/cohort-professor-header/cohort-professor-header.component.html; features/courses/ui/cohort-professor-header/cohort-professor-header.component.ts; compartidos, solo sus líneas: `adapters/index.ts`, `permissions.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Traducir cursos y ajustar la cabecera del curso.
- **Listo cuando:** criterios 4, 5 de la spec: cada rol ve sus cursos y abre uno; `git gate` en verde.
- **Evidencia:** pendiente.

## T14 — Crear y activar un curso: adaptador

- **Tamaño medido:** 268 líneas de código, 133 de tests, 0 de traducciones
- **Depende de:** T13
- **Puede tocar:** core/monolith/adapters/course-admin.adapter.spec.ts; core/monolith/adapters/course-admin.adapter.ts; compartidos, solo sus líneas: `adapters/index.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Traducir alta y activación.
- **Listo cuando:** criterio 5 de la spec: compila y sus pedidos coinciden con los del monolito; `git gate` en verde.
- **Evidencia:** pendiente.

## T15 — Crear un curso: el alta

- **Tamaño medido:** 280 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T14
- **Puede tocar:** features/courses/ui/course-cohort-form-modal/course-cohort-form-modal.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Ocultar del formulario lo que el monolito no guarda.
- **Listo cuando:** criterio 5 de la spec: el gestor crea un curso, lo activa y aparece en el listado; `git gate` en verde.
- **Evidencia:** pendiente.

## T16 — Secciones, enlaces y archivos

- **Tamaño medido:** 509 líneas de código, 99 de tests, 0 de traducciones
- **Depende de:** T13
- **Puede tocar:** core/monolith/adapters/sections.adapter.spec.ts; core/monolith/adapters/sections.adapter.ts; features/courses/data-access/content-preview.ts; features/courses/data-access/course-content.service.ts; features/courses/pages/cohort-general-page/cohort-general-page.component.ts; features/courses/pages/cohort-general-page/section-resources-container.component.css; features/courses/pages/cohort-general-page/section-resources-container.component.html; features/courses/pages/cohort-general-page/section-resources-container.component.ts; features/courses/pages/cohort-material-create-page/cohort-material-create-page.component.html; features/courses/pages/cohort-material-create-page/cohort-material-create-page.component.ts; features/courses/pages/cohort-section-detail-page/cohort-section-detail-page.component.ts; features/courses/pages/section-edit-page/section-edit-page.component.html; features/courses/pages/section-edit-page/section-edit-page.component.ts; features/courses/pages/subsection-create-page/subsection-create-page.component.html; features/courses/pages/subsection-create-page/subsection-create-page.component.ts; features/courses/ui/section-content-actions/section-content-actions.ts; compartidos, solo sus líneas: `adapters/index.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Traducir el contenido del curso.
- **Listo cuando:** criterio 5 de la spec: el docente suma sección, enlace y archivo; el alumno los ve y descarga; `git gate` en verde.
- **Evidencia:** pendiente.
- **Pendiente:** con el acceso vencido justo en ese momento, las imágenes y los botones "Abrir en pestaña nueva"
  y "Descargar" fallan: son pedidos del navegador a la URL del archivo, que no pasan por la renovación. Es raro,
  porque el temporizador renueva antes. El texto, el PDF y las tablas ya reintentan.

## T17 — Banco de preguntas

- **Tamaño medido:** 459 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T13
- **Puede tocar:** core/monolith/adapters/theory-bank.adapter.ts; core/monolith/adapters/theory-shapes.ts; features/challenges/theoretical-challenges/pages/question-editor-page/question-editor-page.component.html; features/challenges/theoretical-challenges/pages/question-editor-page/question-editor-page.component.ts; features/challenges/theoretical-challenges/pages/theory-bank-page/theory-bank-page.component.ts; compartidos, solo sus líneas: `adapters/index.ts`, `permissions.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Traducir el banco.
- **Listo cuando:** criterio 6 de la spec: el docente crea, edita y lista preguntas; `git gate` en verde.
- **Evidencia:** pendiente.

## T18 — Rendir un desafío teórico y ver la revisión

- **Tamaño medido:** 525 líneas de código, 118 de tests, 0 de traducciones
- **Depende de:** T17
- **Puede tocar:** core/monolith/adapters/theory-attempts.adapter.ts; core/monolith/adapters/theory.adapter.spec.ts; features/challenges/theoretical-challenges/data-access/integrity-telemetry.service.ts; features/challenges/theoretical-challenges/pages/attempt-review-page/attempt-review-page.component.ts; compartidos, solo sus líneas: `adapters/index.ts`, `permissions.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, intentos, nota y vidas
- **Qué hacer:** Traducir intentos y revisión.
- **Listo cuando:** criterio 6 de la spec: el alumno rinde, entrega y ve su resultado; recargar a mitad conserva el intento; `git gate` en verde.
- **Evidencia:** pendiente.

## T19 — Antes de empezar y cola de corrección

- **Tamaño medido:** 348 líneas de código, 101 de tests, 0 de traducciones
- **Depende de:** T18
- **Puede tocar:** core/monolith/adapters/attempt-opening.adapter.ts; core/monolith/adapters/grade-breakdown.adapter.spec.ts; core/monolith/adapters/grade-breakdown.adapter.ts; core/monolith/adapters/teacher-review.adapter.ts; core/monolith/adapters/theory-grading.adapter.spec.ts; compartidos, solo sus líneas: `adapters/index.ts`, `permissions.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, corrección y nota
- **Qué hacer:** Traducir la apertura del intento, la cola del docente y el desglose.
- **Listo cuando:** criterio 6 de la spec: el docente corrige una respuesta y la nota cambia; `git gate` en verde.
- **Evidencia:** pendiente.

## T20 — Desafíos del docente: pedidos y estilos

- **Tamaño medido:** 249 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T17
- **Puede tocar:** features/challenges/monolith/monolith-challenges.api.ts; features/challenges/monolith/monolith-page.css
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Sumar el cliente de desafíos; todavía sin ruta.
- **Listo cuando:** criterio 6 de la spec: compila en los dos modos y nada lo usa todavía; `git gate` en verde.
- **Evidencia:** pendiente.

## T21 — Desafíos del docente: la pantalla

- **Tamaño medido:** 340 líneas de código, 55 de tests, 0 de traducciones
- **Depende de:** T20
- **Puede tocar:** features/challenges/monolith/challenges-admin-page.component.spec.ts; features/challenges/monolith/challenges-admin-page.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Sumar la pantalla.
- **Listo cuando:** criterio 6 de la spec: el docente compone, publica y archiva un desafío; `git gate` en verde.
- **Evidencia:** pendiente.

## T22 — Camino del curso

- **Tamaño medido:** 505 líneas de código, 75 de tests, 0 de traducciones
- **Depende de:** T21
- **Puede tocar:** core/monolith/adapters/roadmap.adapter.ts; features/challenges/monolith/monolith-challenges.routes.ts; features/challenges/monolith/path-content.component.spec.ts; features/challenges/monolith/path-editor-page.component.ts; features/challenges/monolith/student-path-page.component.ts; features/roadmap/data-access/roadmap/roadmap.store.ts; features/roadmap/roadmap.routes.ts; features/roadmap/ui/challenge-entry-confirm/challenge-entry-confirm.component.ts; compartidos, solo sus líneas: `courses.routes.ts`, `adapters/index.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Sumar el editor del camino y el camino del alumno, con sus rutas.
- **Listo cuando:** criterio 7 de la spec: el docente arma un camino y el alumno entra a un desafío desde él; `git gate` en verde.
- **Evidencia:** pendiente.

## T23 — Billetera, inventario y lo que dio un desafío

- **Tamaño medido:** 491 líneas de código, 145 de tests, 0 de traducciones
- **Depende de:** T18
- **Puede tocar:** core/monolith/adapters/challenge-economy.adapter.spec.ts; core/monolith/adapters/challenge-economy.adapter.ts; core/monolith/adapters/economy.adapter.spec.ts; core/monolith/adapters/economy.adapter.ts; features/accounting/pages/accounting-page/accounting-page.component.html; features/accounting/pages/accounting-page/accounting-page.component.ts; features/accounting/ui/economy-stats/economy-stats.component.ts; compartidos, solo sus líneas: `adapters/index.ts`, `permissions.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, saldo, monedas y vidas
- **Qué hacer:** Traducir `economy` en billetera y en el resultado.
- **Listo cuando:** criterios 6, 8 de la spec: después de aprobar, la billetera muestra las monedas y el XP que informa el monolito; `git gate` en verde.
- **Evidencia:** pendiente.

## T24 — Ofertas del docente

- **Tamaño medido:** 346 líneas de código, 35 de tests, sus traducciones en T40
- **Depende de:** T23
- **Puede tocar:** features/marketplace/monolith/market-monolith.service.spec.ts; features/marketplace/monolith/market-monolith.service.ts; features/marketplace/monolith/monolith-market.css; features/marketplace/monolith/monolith-store-page.component.ts; features/marketplace/monolith/route-cohort.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, `market`
- **Qué hacer:** Sumar el cliente de la tienda y la pantalla de ofertas; todavía sin ruta.
- **Listo cuando:** criterio 8 de la spec: compila en los dos modos y sus tests pasan; `git gate` en verde.
- **Evidencia:** pendiente.

## T25 — Tienda del alumno y rutas

- **Tamaño medido:** 296 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T24
- **Puede tocar:** features/marketplace/marketplace.routes.ts; features/marketplace/monolith/monolith-shop-page.component.ts; features/marketplace/monolith/store.routes.ts; compartidos, solo sus líneas: `courses.routes.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, compra con saldo
- **Qué hacer:** Sumar la tienda del alumno y las rutas.
- **Listo cuando:** criterio 8 de la spec: el docente publica una oferta, el alumno compra y baja su saldo; `git gate` en verde.
- **Evidencia:** pendiente.

## T26 — Planilla de notas

- **Tamaño medido:** 192 líneas de código, 88 de tests, sus traducciones en T40
- **Depende de:** T13
- **Puede tocar:** features/courses/monolith/monolith-grades-final-status.spec.ts; features/courses/monolith/monolith-grades-page.component.spec.ts; features/courses/monolith/monolith-grades-page.component.ts; compartidos, solo sus líneas: `courses.routes.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Sumar la planilla y su ruta.
- **Listo cuando:** criterio 10 de la spec: el docente ve las notas y baja el CSV; `git gate` en verde.
- **Evidencia:** pendiente.

## T27 — Progreso, panel docente e inicio

- **Tamaño medido:** 399 líneas de código, 63 de tests, sus traducciones en T40
- **Depende de:** T13, T22
- **Puede tocar:** core/monolith/adapters/progress.adapter.ts; core/monolith/adapters/reporting.adapter.spec.ts; core/monolith/adapters/reporting.adapter.ts; features/admin/slices/16-teacher-panel/pages/teacher-panel-page/teacher-panel-page.component.html; features/admin/slices/16-teacher-panel/pages/teacher-panel-page/teacher-panel-page.component.ts; features/dashboard/data-access/dashboard.service.ts; features/dashboard/data-access/home-widgets.ts; features/dashboard/data-access/professor-overview.service.ts; features/dashboard/data-access/student-home-size.spec.ts; features/dashboard/monolith/monolith-progress-page.component.ts; features/dashboard/pages/dashboard-page/dashboard-page.component.ts; compartidos, solo sus líneas: `courses.routes.ts`, `admin.routes.ts`, `adapters/index.ts`, `permissions.ts`
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Traducir el panel y sumar la pantalla de progreso.
- **Listo cuando:** criterios 10, 11 de la spec: el docente ve el panel y el alumno su nivel, sin pedidos con 404; `git gate` en verde.
- **Evidencia:** pendiente.

## T28 — Alertas y umbrales

- **Tamaño medido:** 198 líneas de código, 35 de tests, 0 de traducciones
- **Depende de:** T27
- **Puede tocar:** core/monolith/adapters/alerts.adapter.spec.ts; core/monolith/adapters/alerts.adapter.ts; features/admin/slices/14-alerts/data-access/alerts.service.ts; features/admin/slices/14-alerts/pages/alerts-page/alerts-page.component.html; features/admin/slices/14-alerts/pages/alerts-page/alerts-page.component.ts; features/admin/slices/14-alerts/ui/active-alerts-list/active-alerts-list.component.html; features/admin/slices/14-alerts/ui/active-alerts-list/active-alerts-list.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Traducir alertas y umbrales.
- **Listo cuando:** criterio 10 de la spec: el administrador crea un umbral y el docente ve la alerta; `git gate` en verde.
- **Evidencia:** pendiente.

## T29 — Comunidad: adaptador de foros y publicaciones

- **Tamaño medido:** 578 líneas de código, 112 de tests, 0 de traducciones
- **Depende de:** T13
- **Puede tocar:** core/monolith/adapters/community.adapter.spec.ts; core/monolith/adapters/community.adapter.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, aislamiento entre cursos
- **Qué hacer:** Traducir foros, publicaciones y respuestas. Medir las líneas al cortar; si pasa de 400, partir.
- **Listo cuando:** criterio 9 de la spec: sus tests pasan y compila en los dos modos; `git gate` en verde.
- **Evidencia:** pendiente.

## T30 — Comunidad: pantallas

- **Tamaño medido:** 171 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T29
- **Puede tocar:** features/community/data-access/community-side.store.ts; features/community/pages/community-page/community-page.component.html; features/community/pages/community-page/community-page.component.ts; features/community/pages/thread-page/thread-page.component.html; features/community/pages/thread-page/thread-page.component.ts; features/community/ui/community-content-editor/community-content-editor.component.html; features/community/ui/community-content-editor/community-content-editor.component.ts; features/community/ui/community-forum-selector/forum-menu.ts; features/community/ui/community-views-nav/community-views-nav.component.ts; features/community/ui/post-editor/post-editor.component.html; features/community/ui/post-editor/post-editor.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** bajo, se deshace con un revert y no cambia datos ni contratos
- **Qué hacer:** Ajustar las pantallas al modo monolito.
- **Listo cuando:** criterio 9 de la spec: dos cuentas publican, responden y votan en un foro del curso; `git gate` en verde.
- **Evidencia:** pendiente.

## T31 — Comunidad: reportes y moderación

- **Tamaño medido:** 68 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T30
- **Puede tocar:** features/community/ui/moderation-filters/moderation-filters.component.html; features/community/ui/moderation-filters/moderation-filters.component.ts; features/community/ui/moderation-table/moderation-table.component.ts; features/community/ui/report-modal/report-modal.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, quién puede ocultar contenido ajeno
- **Qué hacer:** Traducir la bandeja de reportes.
- **Listo cuando:** criterio 9 de la spec: un alumno reporta y el docente oculta, restaura y rechaza; el alumno no ve la bandeja; `git gate` en verde.
- **Evidencia:** pendiente.

## T32 — Participantes: lista, CSV e invitaciones

- **Tamaño medido:** 441 líneas de código, 32 de tests, 0 de traducciones
- **Depende de:** T14
- **Puede tocar:** core/monolith/adapters/roster.adapter.spec.ts; core/monolith/adapters/roster.adapter.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, padrón: datos de personas e inscripciones
- **Qué hacer:** Traducir participantes y la carga por CSV. El archivo solo pasa de 400 líneas: partirlo al cortar.
- **Listo cuando:** criterio 5 de la spec: el docente carga un CSV sintético y ve el resultado por fila; `git gate` en verde.
- **Evidencia:** pendiente.

## T33 — Participantes: inscripciones y nombres

- **Tamaño medido:** 439 líneas de código, 221 de tests, 0 de traducciones
- **Depende de:** T32
- **Puede tocar:** core/monolith/adapters/enrollments.adapter.spec.ts; core/monolith/adapters/enrollments.adapter.ts; core/monolith/adapters/student-names.adapter.spec.ts; core/monolith/adapters/student-names.adapter.ts; features/courses/data-access/csv-import.models.ts; features/courses/data-access/roster-upload.facade.ts; features/courses/data-access/roster-upload.models.ts; features/courses/pages/cohort-invitations-page/cohort-invitations-page.component.html; features/courses/pages/cohort-invitations-page/cohort-invitations-page.component.ts; features/courses/pages/cohort-participants-page/cohort-participants-page.component.html; features/courses/pages/cohort-participants-page/cohort-participants-page.component.ts; features/courses/ui/cohort-participants-table/cohort-participants-table.component.html; features/courses/ui/cohort-participants-table/cohort-participants-table.component.ts; features/courses/ui/cohort-participants-table/cohort-participants-table.monolith.spec.ts; features/courses/ui/enrollment-decision-modal/enrollment-decision-modal.component.ts; features/courses/ui/enrollment-decision-modal/enrollment-decision-modal.monolith.spec.ts; features/courses/ui/participant-row-actions/participant-row-actions.component.ts; features/courses/ui/roster-upload-modal/roster-upload-modal.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, aprueba y rechaza inscripciones
- **Qué hacer:** Traducir inscripciones y nombres de alumnos.
- **Listo cuando:** criterios 4, 5 de la spec: el docente aprueba y rechaza; las listas muestran nombres, no identificadores; `git gate` en verde.
- **Evidencia:** pendiente.

## T34 — Condición final y archivado

- **Tamaño medido:** 324 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T14, T16
- **Puede tocar:** features/courses/pages/cohort-settings-page/cohort-settings-page.component.ts; features/courses/ui/monolith-cohort-settings/monolith-cohort-settings.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, archivar no se deshace
- **Qué hacer:** Traducir configuración de la cursada, condición final y archivado.
- **Listo cuando:** criterio 5 de la spec: archivar muestra qué lo bloquea y, sin bloqueos, el curso queda archivado; `git gate` en verde.
- **Evidencia:** pendiente.

## T35 — Anular un intento

- **Tamaño medido:** 404 líneas de código, 38 de tests, 0 de traducciones
- **Depende de:** T19, T21
- **Puede tocar:** features/challenges/monolith/annul-attempt.component.ts; features/challenges/monolith/annulled-notice.component.ts; features/challenges/theoretical-challenges/data-access/manual-correction-titles.service.spec.ts; features/challenges/theoretical-challenges/data-access/manual-correction.service.ts; features/challenges/theoretical-challenges/pages/teacher-attempt-detail-page/teacher-attempt-detail-page.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, nota y vidas
- **Qué hacer:** Sumar la anulación desde el detalle del docente.
- **Listo cuando:** criterio 6 de la spec: el docente anula y el intento figura anulado; `git gate` en verde.
- **Evidencia:** pendiente.

## T36 — Intento anulado, visto por el alumno

- **Tamaño medido:** 49 líneas de código, 0 de tests, 0 de traducciones
- **Depende de:** T35, T22
- **Puede tocar:** features/challenges/theoretical-challenges/pages/attempt-page/attempt-page.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, vidas
- **Qué hacer:** Mostrar el aviso de anulado en intento, revisión y camino.
- **Listo cuando:** criterio 6 de la spec: el alumno ve el aviso en las tres pantallas; `git gate` en verde.
- **Evidencia:** pendiente.

## T37 — Aviso de vida en juego e intentos gratis

- **Tamaño medido:** 53 líneas de código, 116 de tests, 0 de traducciones
- **Depende de:** T36, T26
- **Puede tocar:** core/monolith/adapters/challenge-intro.adapter.spec.ts; core/monolith/problem-no-lives.spec.ts; features/courses/data-access/challenge-intro-facts.ts; features/courses/data-access/challenge-intro.service.ts; features/courses/pages/challenge-intro-page/challenge-intro-page.component.html; features/courses/pages/challenge-intro-page/challenge-intro-page.component.spec.ts; features/courses/pages/challenge-intro-page/challenge-intro-page.component.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, vidas
- **Qué hacer:** Mostrar los intentos sin riesgo y confirmar antes de arriesgar una vida.
- **Listo cuando:** criterio 6 de la spec: sin intentos gratis el alumno ve el aviso antes de empezar y puede volver atrás; `git gate` en verde.
- **Evidencia:** pendiente.

## T38 — Arreglo: una lectura ya contestada deja de compartirse

- **Tamaño medido:** 9 líneas de código, 28 de tests, 0 de traducciones
- **Depende de:** ninguna
- **Puede tocar:** core/interceptors/in-flight-get-dedupe-reentry.interceptor.spec.ts; core/interceptors/in-flight-get-dedupe.interceptor.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, cambia cómo salen las lecturas también en el modo viejo
- **Qué hacer:** Es un arreglo de un fallo, no parte de la conexión: quien volvía a pedir una lectura apenas contestada recibía la respuesta anterior (un resultado reabierto quedaba en "Confirmando"). Dejar de compartirla en cuanto llega la respuesta. Puede entrar antes de T1.
- **Listo cuando:** criterio 1 de la spec: el test que vuelve a pedir desde la respuesta falla sin el arreglo y pasa con él; los tests que ya tenía el interceptor siguen en verde; `git gate` en verde.
- **Evidencia:** pendiente.

## T39 — Sesión: corte al salir, renovación y lo que queda de la sesión anterior

- **Tamaño medido:** 127 líneas de código, 219 de tests, 0 de traducciones
- **Depende de:** T2
- **Puede tocar:** core/auth/auth.service.session.spec.ts; core/auth/auth.service.ts; core/auth/session-reset.spec.ts; core/monolith/session-renewal.interceptor.spec.ts; core/monolith/session-renewal.interceptor.ts; core/monolith/signing-out.interceptor.spec.ts; core/monolith/signing-out.interceptor.ts
- **No puede tocar:** lo común de arriba
- **Riesgo:** alto, login, sesiones y permisos
- **Qué hacer:** Lo que corrige `tarea/front-sesion`, que todavía no cerró: esta tarea se completa con su commit final y su revisión.
- **Listo cuando:** criterio 2 de la spec: los que fije la revisión de sesión, más: salir no deja pedidos con error y un acceso vencido se renueva una vez; `git gate` en verde.
- **Evidencia:** pendiente.

## T40 — Textos nuevos en los tres idiomas

- **Tamaño medido:** unas 700 líneas de traducciones; se parte por zona (cuentas y administración; cursos y
  lo demás)
- **Depende de:** las tareas que usan cada clave; va al final
- **Puede tocar:** assets/i18n/es.json; assets/i18n/en.json; assets/i18n/pt.json; los tests que dependan de
  una clave nueva
- **No puede tocar:** las claves y los textos que ya existían
- **Riesgo:** bajo, solo textos
- **Qué hacer:** Sumar las claves que usan las tareas anteriores.
- **Listo cuando:** criterio 12 de la spec: `core/i18n/dictionaries.spec.ts` en verde y ninguna pantalla de
  los criterios 2 a 10 muestra una clave; `git gate` en verde.
- **Evidencia:** pendiente.
