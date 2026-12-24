# Mapa de funcionalidades

Dónde está cada funcionalidad, para que un agente pueda llegar a ella, probarla y reproducir un
error sin que nadie lo guíe. Se actualiza en el mismo cambio que agrega o mueve algo.

Esta página es el índice. Cada funcionalidad tiene su propio archivo en esta carpeta, copiado de
`_plantilla.md`.

El mapa cubre el backend nuevo (`backend/`). Se llena módulo por módulo, a medida que se migra;
un módulo no se cierra sin sus funcionalidades acá.

Una sección por módulo: cada uno agrega sus filas solo en la suya.

### `identity`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Iniciar sesión (entrar, renovar, salir, quién soy) | Todos los roles | [`iniciar-sesion.md`](iniciar-sesion.md) | `backend/.../identity` (`AuthController`, `SessionService`) |
| Segundo factor por correo (código al entrar, pedir otro) | Todos los roles | [`segundo-factor.md`](segundo-factor.md) | `backend/.../identity` (`AuthController`, `SecondFactorService`) |
| Clave (recuperarla, cambiarla, clave inicial, bloqueo por intentos) | Todos los roles | [`clave.md`](clave.md) | `backend/.../identity` (`AuthController`, `PasswordService`, `AttemptGuard`) |
| Cuentas (listar, ver, crear un administrador, suspender, reactivar, dar de baja, cambiar el rol y corregir el nombre propio) | Administrador y gestor | [`cuentas.md`](cuentas.md) | `backend/.../identity` (`AccountController`, `AccountService`, `AccountStatusService`, `AccountRoleService`, `OwnNameService`; `courses`: `CourseRoleCommitments`) |
| Invitaciones (dar de alta por correo una cuenta de cualquier rol y activarla; reenviar y anular) | Administrador y gestor; activa la persona invitada | [`invitaciones.md`](invitaciones.md) | `backend/.../identity` (`AccountController`, `AuthController`, `InvitationService`, `InvitationPolicy`) |
| Recuperar al administrador que perdió su correo (un comando del servidor emite un código) | Quien opera la instalación y ese administrador | [`primer-administrador.md`](primer-administrador.md#recuperar-a-un-administrador) | `backend/.../identity` (`RecoverAdminCommand`, `AdminRecoveryService`) |
| Términos legales (borrador, publicación, lectura y aceptación; todavía no frenan) | Administrador; lee y acepta cualquiera | [`terminos.md`](terminos.md) | `backend/.../identity` (`TermsController`, `AuthTermsController`, `TermsPublishingService`, `TermsReadingService`) |
| Primer administrador (crear una organización y su primer administrador con un comando del servidor) | Quien opera la instalación | [`primer-administrador.md`](primer-administrador.md) | `backend/.../identity` (`FirstAdminCommand`, `FirstAdminService`) |

### `ai`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| IA: tutor del intento práctico, ajustes y consumo | Alumno (tutor); administrador (ajustes y consumo) | [`ia.md`](ia.md) | `backend/.../ai` (`TutorController`, `TutorService`, `SettingsController`, `UsageController`, `Gateway`; `ai.spi.AiGateway`) |

### `administration`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Parámetros (ver, cambiar, historial, volver a fábrica, validar) | Administrador; el docente solo ve | [`parametros.md`](parametros.md) | `backend/.../administration` (`ParameterController`, `ParameterService`, `ParameterRules`) |
| Ajustes de la organización (idioma, zona, formatos, logo) | Todos leen; el administrador cambia | [`ajustes.md`](ajustes.md) | `backend/.../administration` (`SettingController`, `SettingService`, `SettingRules`) |

### `courses`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Materias (crear, editar, activar, desactivar) | Administrador, gestor y docente | [`materias.md`](materias.md) | `backend/.../courses` (`CourseBaseController`, `CourseBaseService`, `NameKeys`) |
| Cohortes (crear, activar, código, docentes, baja, archivar) | Administrador, gestor y docente; el alumno ve las que cursa | [`cohortes.md`](cohortes.md) | `backend/.../courses` (`CohortController`, `CohortService`, `CohortArchiveService`, `CohortAccess`) |
| Inscripción (inscribirse con código, aprobar, rechazar, retirar, condición final) | Alumno; docentes de la cohorte | [`inscripcion.md`](inscripcion.md) | `backend/.../courses` (`EnrollmentController`, `EnrollmentService`, `EnrollmentRules`) |
| Lista (padrón) de una cohorte: importar un CSV, verla, agregar y borrar de a uno | Docentes de la cohorte y administrador | [`padron.md`](padron.md) | `backend/.../courses` (`RosterController`, `RosterService`, `RosterCsv`, `CohortAccess`) |
| Material del curso (secciones: crear, editar, mostrar u ocultar, borrar, ordenar; enlaces) | Docentes de la cohorte y administrador; el alumno ve las visibles | [`material-del-curso.md`](material-del-curso.md) | `backend/.../courses` (`SectionController`, `ContentController`, `SectionService`, `ContentService`, `LinkRules`, `CohortAccess`) |

### `reporting`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Panel del docente (alumnos de una cohorte, riesgo, aprobación) | Administrador, gestor y docente | [`panel-docente.md`](panel-docente.md) | `backend/.../reporting` (`PanelController`, `CohortPanelService`, `RiskClassifier`, `ActivityRecorder`) |
| Alertas (umbrales, evaluar, cerrar a mano, evaluación cada 15 minutos) | Administrador; el docente ve las de sus cohortes | [`alertas.md`](alertas.md) | `backend/.../reporting` (`ThresholdController`, `AlertController`, `AlertEvaluator`, `ThresholdEvaluation`) |

### `economy`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Cuenta del alumno (monedas, vidas, movimientos, apertura y cierre, cuenta asegurada al primer uso, vidas en juego, `LivesExhausted`) | Alumno; docentes de la cohorte; administrador; `market` y `challenges` por el `spi` | [`cuenta-economia.md`](cuenta-economia.md) | `backend/.../economy` (`EconomyAccountController`, `EconomyAccountService`, `AccountOpener`, `Ledger`, `EconomySpiService`) |
| Ajuste manual de monedas (dar, quitar, anular) | Docente con escritura en la cohorte; administrador | [`ajuste-manual.md`](ajuste-manual.md) | `backend/.../economy` (`GrantController`, `GrantService`, `Ledger`) |
| Inventario (ítems del alumno, entrega por orden) | Alumno; administrador; `market` por el `spi` | [`inventario.md`](inventario.md) | `backend/.../economy` (`EconomyAccountController`, `EconomySpiService`, `Item`) |

### `market`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Ofertas de la tienda (plantillas, publicar, editar, desactivar) | Docente con papel en la cohorte; administrador | [`ofertas.md`](ofertas.md) | `backend/.../market` (`OfferController`, `OfferService`, `OfferRules`, `StockRules`, `MarketAccess`) |
| Tienda y compra directa (tienda, comprar con clave, mis compras, `PurchaseConfirmed`) | Alumno validado; el administrador ve la tienda | [`compra.md`](compra.md) | `backend/.../market` (`StoreController`, `StoreService`, `PurchaseService`) |

### `challenges`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Desafíos (crear, editar, publicar con el contenido listo, archivar) | Administrador, gestor y docente; el alumno ve los publicados | [`desafios.md`](desafios.md) | `backend/.../challenges` (`ChallengeController`, `ChallengeService`, `ChallengesAccess`) |
| Intentos (abrir, entregar, vencimiento, vida en juego, monedas y XP) | Alumno; docentes de la cohorte | [`intentos.md`](intentos.md) | `backend/.../challenges` (`AttemptController`, `AttemptService`, `AttemptCloser`, `AttemptExpirySweep`) |
| Resultados de un desafío (por alumno, los propios, bloqueo del archivo de la cohorte) | Docentes de la cohorte; alumno | [`resultados.md`](resultados.md) | `backend/.../challenges` (`ResultController`, `ResultService`, `ChallengesSpiService`) |
| La planilla de la cohorte (notas por desafío y nota final) | Personal de la cohorte; alumno (la suya) | [`planilla.md`](planilla.md) | `backend/.../challenges` (`GradesheetController`, `GradesheetService`, `CourseGrade`) |

### `theoretical`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Banco de preguntas teóricas (siete tipos, versiones, borrado lógico) | Gestor y docente de la cohorte | [`banco-teorico.md`](banco-teorico.md) | `backend/.../theoretical` (`QuestionController`, `QuestionService`, `QuestionShapes`) |
| Composición de un desafío teórico (puntos, grupos, congelada al publicar) | Gestor y docente; el administrador ve | [`composicion-teorica.md`](composicion-teorica.md) | `backend/.../theoretical` (`CompositionController`, `CompositionService`, `TheoreticalContent`) |
| Responder un desafío teórico (preguntas sin clave, respuestas, corrección, revisión) | Alumno; docentes de la cohorte | [`responder-desafio-teorico.md`](responder-desafio-teorico.md) | `backend/.../theoretical` (`AttemptContentController`, `AttemptContentService`, `PublicView`, correctores) |
| Corrección manual de las abiertas (lista de pendientes, puntaje y devolución, publicar la nota) | Gestor y docente corrigen; de solo lectura y administrador ven la lista; el alumno ve su devolución | [`correccion-manual.md`](correccion-manual.md) | `backend/.../theoretical` (`ManualGradingController`, `ManualGradingService`, `PendingGradingService`) |

### `practical`

Todavía no se empezó.

### `grading`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Corrección automática (encolar, cupos, API del worker, lease y su vencimiento, perfiles, trabajos de la organización, `GradingFinished`) | Otros módulos por el `spi`; el worker con su credencial; administrador; gestor y docente ven los perfiles | [`correccion-automatica.md`](correccion-automatica.md) | `backend/.../grading` (`WorkerController`, `GradingController`, `GradingQueueService`, `WorkerService`, `LeaseExpirySweep`, `WorkerGate`, `GradingAccess`) |

### `community`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Comunidad de la cohorte (foros, preguntas, respuestas, votos, aceptar, moderación, sello docente, reportes, solo lectura al archivar) | Alumno validado; docentes de la cohorte; administrador y gestor | [`comunidad.md`](comunidad.md) | `backend/.../community` (`PostController`, `AnswerController`, `ModerationController`, `ReportController`, `CommunityAccess`, `CommunityMarkdown`) |

### `chat`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Chat (sala de la cohorte, mensajes, no leídos, directos, bloqueo, reportes y moderación de la sala) | Alumno validado; docentes de la cohorte; administrador | [`chat.md`](chat.md) | `backend/.../chat` (`RoomController`, `MessageController`, `BlockController`, `ChatModerationController`, `ChatAccess`, `MessageService`, `MessageText`) |

### `roadmap`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| Camino de la cohorte (secciones, nodos, reglas sin ciclos, apertura, topes) | Docente con papel, gestor y administrador | [`camino.md`](camino.md) | `backend/.../roadmap` (`RoadmapController`, `RoadmapStructureService`, `RoadmapAccess`, `RuleParser`, `DependencyGraph`) |
| Progreso del alumno en el camino (estados, lo que falta, XP y nivel, apertura de desafíos según el camino, XP acreditada) | Alumno; docentes de la cohorte; administrador; otros módulos por el `spi` | [`progreso-roadmap.md`](progreso-roadmap.md) | `backend/.../roadmap` (`ProgressService`, `ProgressEvaluator`, `RoadmapOpeningCondition`, `RoadmapSpiService`) |
| Recuperación de vidas (nodo de recuperación con cero vidas, intento `RECOVERY`, `RECOVERY_CREDIT`) | Alumno validado | [`recuperacion-vidas.md`](recuperacion-vidas.md) | `backend/.../roadmap` (`ProgressEvaluator`), `backend/.../challenges` (`AttemptService`, `AttemptCloser`), `backend/.../economy` (`EconomySpiService.recoverLife`) |

### `notifications`

| Funcionalidad | Quién la usa | Archivo | Código |
|---|---|---|---|
| La campana (avisos de cada cuenta: verlos, contar los no leídos, marcar leído, retención; los diez hechos que avisan) | Cualquier cuenta con sesión, solo sus avisos | [`campana.md`](campana.md) | `backend/.../notifications` (`NotificationController`, `NotificationService`, `Inbox`, `ChallengeNotices`, `CoinNotices`, `CommunityNotices`) |

### `ai`

Todavía no se empezó.

## Cómo entrar para probar

- Levantar la app, desde `backend/`: `docker compose up -d` y después
  `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`.
- URL de la API: `http://localhost:8080`. Sin sesión responden `GET /api/v1/version` y
  `GET /actuator/health`.
- Usuarios de prueba: el perfil `local` crea dos organizaciones. Todos tienen la clave `aulaquest-demo`.
  Son datos inventados y solo existen con ese perfil. Al arrancar se crea lo que falte y no se toca lo que
  ya está. `demo2` sirve para comprobar que una organización no ve lo de otra.

  | Rol | `demo` | `demo2` |
  |---|---|---|
  | Administrador | `admin@demo.test` | `admin@demo2.test` |
  | Gestor | `gestor@demo.test` | `gestor@demo2.test` |
  | Docente | `docente@demo.test`, `docente2@demo.test` | `docente@demo2.test` |
  | Alumno | `alumno@demo.test`, `alumno2@demo.test` | `alumno@demo2.test` |

- Correos: en `local` ninguno sale de la máquina. Van a la casilla de desarrollo (Mailpit, que
  levanta el mismo `docker compose up -d`): se leen en `http://localhost:8025` o con
  `GET http://localhost:8025/api/v1/messages`.
- En `local` el código por correo al entrar está apagado. Para probarlo, ver
  [`segundo-factor.md`](segundo-factor.md).
- Los usuarios se crean un instante después de que el log dice "Started". Un script que espere
  a la app tiene que esperar `GET /actuator/health/readiness`, no `/actuator/health`.
- Para empezar de cero: `docker compose down -v` borra la base local; al levantar de nuevo se
  vuelven a crear.

## Entrar desde un test

- **Test de integración del backend:** `TestOrganizations` crea una organización con un usuario
  por rol y da un cliente con la sesión puesta: `organizations.create().as(Role.ADMIN)`.
- **Playwright (`e2e/`):** con la app levantada, `npm install` una vez y `npx playwright test`.
  Antes de las pruebas entra una vez con cada rol y guarda la sesión en `e2e/.auth/<rol>.json`.
  Una prueba la usa con `test.use({ storageState: sesionDe('docente') })` y no pasa por el login.
  Mientras no haya pantallas no hace falta instalar navegadores.
- **Leer un correo desde un test de integración:** el bean `SentMails` guarda los que mandó la
  aplicación: `mails.lastCodeTo(email)`, `mails.lastTokenTo(email)`.
