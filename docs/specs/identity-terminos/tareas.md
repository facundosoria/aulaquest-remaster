# Tareas: términos legales

**Aprobada por el dueño (2026-12-24).** Identificador para el gate: `identity-terminos/T<n>`. Cada tarea es un pull request de unas 400
líneas con sus tests.

Orden: T1 → T2 → T3 → T4 → T5 → T7. T6 va después de T2 y puede ir en paralelo con T3 a T5. **T5 no se junta sin T4:** T4
trae el freno con sus exenciones y T5 lo prende.

Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md`, en el mapa y en este archivo. Cada criterio se
entrega con su test y una rotura a propósito que ese test atrapa. No se cambian tests que ya existen. Ningún test, dato de
ejemplo ni documento lleva un texto que parezca legal. La fecha de la migración, posterior a la última de `develop` al juntar.

## T1 — Cargar el texto y publicarlo

- **Depende de:** ninguna
- **Puede tocar:** `identity`, su migración, sus tests, mapa
- **No puede tocar:** `platform`, la activación, `IdentityPermissions`, otros módulos
- **Riesgo:** alto, migración y constancia legal; lectura completa
- **Qué hacer:** las tres tablas, el borrador, y publicar con la aceptación de quien publica.
- **Listo cuando:** criterios 2, 3 y 4 + gate en verde.
- **Evidencia:** `PublicarTerminosIT`, `PublicarTerminosConcurrenteIT`, `TermsTextTest`; roturas: tomar el número sin
  bloquear la organización, publicar sin guardar la aceptación, no mirar la revisión del borrador, no mirar
  su `id` (el caso de Ana y Bruno).
- **Tamaño estimado:** 420 líneas.

**Comprobada el 2026-12-24** (decisiones: `PLAN.md` §11 n.º 810 a 812). Cada rotura se hizo a propósito y el test falló.

| Criterio | Test | Rotura |
|---|---|---|
| 2 | `PublicarTerminosIT` (`el_administrador_guarda_...`, `solo_el_administrador_...`) | Publicar sin guardar la aceptación |
| 3 | `PublicarTerminosIT.lo_que_no_cumple_...`, `TermsTextTest` | — |
| 4 | `PublicarTerminosIT.con_un_borrador_que_ya_no_es_...`, `PublicarTerminosConcurrenteIT` | No mirar la revisión; no mirar el `id`; no bloquear la organización |

De la revisión (§11 n.º 842): `TermsTextTest` rechaza lo que no se ve y lo que invierte la lectura; roturas: volver a
`isBlank()` solo y aceptar `U+202E`, y el test falló.

## T2 — Leer y aceptar

- **Depende de:** T1
- **Puede tocar:** `identity`, `platform/spi/error/ProblemType` (solo sumar `terms-outdated`), sus tests, mapa
- **No puede tocar:** el resto de `platform`, la activación
- **Riesgo:** alto, dos endpoints públicos; lectura completa
- **Qué hacer:** leer la vigente y una por número, aceptar, las aceptaciones propias, la lista del administrador con sus
  cantidades, y `TermsPublished`.
- **Listo cuando:** criterios 1 (leer), 5, 11, 17 y 18 + probado con la app levantada + gate en verde.
- **Evidencia:** `TerminosIT`, `AceptarTerminosIT`, `ConstanciaDeTerminosIT`; roturas: mostrar el borrador, aceptar una
  versión vieja, no contar a quien aceptó una posterior, contar en "falta" las cuentas pendientes o dadas de baja, leer la versión de otra organización.
- **Tamaño estimado:** 380 líneas.

**Comprobada el 2026-12-24** (decisiones: `PLAN.md` §11 n.º 813 a 815). Cada rotura se hizo a propósito y el test falló.

| Criterio | Test | Rotura |
|---|---|---|
| 1 (leer) | `TerminosIT.sin_texto_publicado_...` | Mostrar un borrador |
| 5 | `TerminosIT.la_vigente_es_la_ultima_...` | — |
| 11 | `AceptarTerminosIT` | Aceptar una versión vieja; no tragar la constancia repetida |
| 17 | `ConstanciaDeTerminosIT.dar_de_baja_...` | — |
| 18 | `ConstanciaDeTerminosIT.se_cuentan_...` | No contar la posterior; contar pendientes, suspendidas y bajas |

"Leer la versión de otra organización" no se probó rompiéndolo: lo impide `@TenantId`.

Roturas sumadas tras la revisión (criterios 5 y 17): un `DELETE` de una versión, devolver la vigente cuando se pide otra,
listar solo la última constancia propia y borrar las constancias al dar de baja. El test falló en las cuatro.

## T3 — Aceptar al activar la cuenta

- **Depende de:** T2
- **Puede tocar:** `InvitationService`, `AuthController` (solo pasar el dato en `activate`), `ActivationRequest`,
  `TermsSettings` (nueva) con su registro en `IdentityConfig` y su línea en `application.yml`, `backend/README.md` (la llave),
  sus tests, mapa
- **No puede tocar:** cómo se invita, `IdentitySettings`, `platform`, los tests de activación que ya existen
- **Riesgo:** alto, puerta de entrada; lectura completa
- **Qué hacer:** `termsVersion` en la activación, y la llave `aulaquest.identity.terms.enforced` en ese paso.
- **Listo cuando:** criterios 1 (activar), 6, 7 y 8, y el 16 en activar + los tests actuales sin cambios + gate en verde.
- **Evidencia:** `ActivarConTerminosIT`; roturas: gastar el enlace al rechazar, mirar el número antes que el enlace, activar
  sin guardar la constancia.
- **Tamaño estimado:** 280 líneas.

**Comprobada el 2026-12-24** (decisiones: `PLAN.md` §11 n.º 816 a 818). Cada rotura se hizo a propósito y el test falló.

| Criterio | Test (`ActivarConTerminosIT`) | Rotura |
|---|---|---|
| 1 (activar) | `sin_texto_publicado_se_activa_como_siempre_...` | — |
| 6 | `sin_el_numero_o_con_uno_viejo_...` | Gastar el enlace al rechazar; activar sin guardar la constancia |
| 7 | `un_enlace_que_no_sirve_contesta_lo_mismo_...` | Mirar el número antes que el enlace |
| 8 | `el_primer_administrador_y_el_alumno_de_la_lista_...` | Activar sin guardar la constancia |
| 16 (activar) | `con_la_exigencia_apagada_...` | — |

La llave apagada se prueba armando el servicio a mano: otra configuración sería otro arranque de Spring.
Con la app levantada: sin texto se activa; publicado, 409 sin número y 204 con la vigente; el enlace inventado o usado
da 400 igual con y sin número; con `AULAQUEST_IDENTITY_TERMS_ENFORCED=false` se activa sin número y sale el aviso.

## T4 — El freno y sus exenciones, sin prenderlo

- **Depende de:** T3
- **Puede tocar:** `platform/spi/security` (`AuthenticatedUser`, las dos anotaciones, `OpenAttempts`),
  `EndpointAccessInterceptor`, `EndpointAccessConfig`, `ProblemType` (solo sumar `terms-not-accepted`); en `identity/api`,
  `AuthController` y el controller de términos de T2 (solo las anotaciones); en `challenges`, la implementación de
  `OpenAttempts` y las anotaciones de `AttemptController`; en `theoretical`, las de `AttemptContentController`; sus tests, mapa
- **No puede tocar:** la lógica de los intentos, los permisos, `SessionService`
- **Riesgo:** alto, control de acceso; lectura completa
- **Qué hacer:** `termsPending` (siempre falso todavía), el freno en el interceptor, y las exenciones **en la misma tarea**:
  datos propios, cambiar la clave, **aceptar** y ver las aceptaciones propias, y los cuatro del intento abierto.
- **Listo cuando:** criterio 10 y el 20 en lo que decide el interceptor, con una persona frenada armada en el test + los tests
  actuales sin cambios + gate en verde.
- **Evidencia:** `EndpointsFrenadosIT`, `EndpointAccessInterceptorTest`; roturas: sacar cada exención de a una (la de aceptar
  primero), que la anotación del intento alcance sin preguntar, aceptar un intento ajeno, cerrado o en corrección, dejar
  pasar si nadie implementa `OpenAttempts` **o si lanza**, poner la anotación en un quinto endpoint.
- **Tamaño estimado:** 380 líneas.

**Comprobada el 2026-12-24** (decisiones: `PLAN.md` §11 n.º 819, 840 y 841). Cada rotura se hizo a propósito y el test falló.

| Criterio | Test | Rotura |
|---|---|---|
| 10 | `EndpointsFrenadosIT.de_todo_lo_que_pide_sesion_...`, `EndpointAccessInterceptorTest` | Sacar cada una de las cuatro exenciones, de a una |
| 13 (interceptor) | `EndpointAccessInterceptorTest.con_la_clave_inicial_...` | — |
| 20 (interceptor) | `EndpointsFrenadosIT.los_cuatro_del_intento_...`, `EndpointAccessInterceptorTest.el_intento_...` | Que la marca alcance sin preguntar; aceptar ajeno, cerrado, en corrección o vencido; dejar pasar sin quien conteste o si lanza; la marca en un quinto endpoint |

De la revisión: `EndpointsFrenadosIT` falla también con un endpoint declarado sin método HTTP (se probó agregando uno).

Nada frena todavía: `termsPending` es falso para todos. Por eso no se probó por HTTP; lo hace T5.

## T5 — Prender el freno

- **Depende de:** T4
- **Puede tocar:** `identity` (`TermsRule` en `domain`, la consulta en `domain/port` e `infrastructure`, `SessionService`,
  `SessionView`, `SessionResponse`), sus tests, mapa
- **No puede tocar:** `SessionIssuer`, `IdentitySettings`, `platform`, otros módulos
- **Riesgo:** alto, puede dejar afuera a todos; lectura completa
- **Qué hacer:** la regla pura, la consulta por pedido **sin traer el texto**, `termsPending` de verdad, el dato en `me` y la
  llave de apagado.
- **Listo cuando:** criterios 9, 12 a 16 y 20 por HTTP + la consulta de más medida y anotada en §12 + probado con la app
  levantada + gate en verde.
- **Evidencia:** `TermsRuleTest`, `FrenoDeTerminosIT`, `TerminarIntentoFrenadoIT`, `NadieAfueraIT`; roturas: mirar solo la
  última versión, mostrar la fecha de la última en vez de la más cercana, frenar durante el plazo, ignorar la llave.
- **Tamaño estimado:** 380 líneas.

**Comprobada el 2026-12-24** (decisiones: `PLAN.md` §11 n.º 843 y 844; medición en §12). Cada rotura se hizo a propósito y el test falló.

| Criterio | Test | Rotura |
|---|---|---|
| 9 | `FrenoDeTerminosIT.dentro_del_plazo_...` | Frenar durante el plazo |
| 12 | `FrenoDeTerminosIT.publicar_otra_...` | Mirar solo la última versión; mostrar la fecha de la última |
| 13 | `FrenoDeTerminosIT.con_la_clave_inicial_...` | — |
| 14 y 15 | `NadieAfueraIT` | — |
| 16 | `FrenoDeTerminosIT.con_la_exigencia_apagada_...`, `TermsRuleTest` | Ignorar la llave |
| 20 | `TerminarIntentoFrenadoIT` | las de T4 |

De la revisión: si la consulta de los términos falla, `me` contesta sin `terms`
(`FrenoDeTerminosIT.si_la_consulta_...`; rotura: sacar la captura del error, y el test falló).

Con la app levantada: dentro del plazo `me` lo dice y todo anda; vencido, 403 `terms-not-accepted`, quien publicó sigue
administrando, y al aceptar el pedido siguiente anda.

## T6 — Avisar en la campana

- **Depende de:** T2
- **Puede tocar:** `notifications`, su migración si el tipo de aviso lo pide, `identity/spi/AccountDirectory` y su
  implementación, sus tests, mapa
- **No puede tocar:** el resto de `identity`
- **Riesgo:** medio, muchos avisos de una vez
- **Qué hacer:** el oyente de `TermsPublished`, de a 500 cuentas, idempotente y sin lanzar.
- **Listo cuando:** criterio 19 con más de 500 cuentas + medido y anotado en §12 cuánto tarda publicar con 5.000 cuentas +
  gate en verde.
- **Evidencia:** `AvisoDeTerminosIT`; roturas: cortar en la primera tanda, avisar dos veces con el evento repetido, avisar a
  pendientes o suspendidas.
- **Tamaño estimado:** 280 líneas.

**Comprobada el 2026-12-24** (decisiones: `PLAN.md` §11 n.º 845 a 848; medición en §12). Cada rotura se hizo a propósito y el test falló.

| Criterio | Test (`AvisoDeTerminosIT`) | Rotura |
|---|---|---|
| 19 | `cada_cuenta_activada_recibe_uno_...`, con 1.050 cuentas | Cortar en la primera tanda; avisar dos veces con el evento repetido; avisar a pendientes y suspendidas |

El tipo nuevo cambia la lista cerrada que comprueba `NotificationKindTest`: suma `TERMS_PUBLISHED` (dueño, 2026-12-25).

Después de la revisión: `AvisoDeTerminosFallidoIT` prueba `PLAN.md` §11 n.º 847 (falla la segunda tanda: publicar da 201,
quedan los avisos de la primera y la línea del oyente lleva la clase del error, sin mensaje ni traza). Rotura atrapada:
`TenantScope.run` en lugar de `EventScope.run`. Aparte del oyente, Hibernate copia el mensaje de todo error de la base en
un `WARN` de `org.hibernate.orm.jdbc.error`: el test deja esas líneas afuera.

## T7 — De punta a punta

- **Depende de:** T5
- **Puede tocar:** `e2e`, mapa
- **No puede tocar:** `backend`
- **Riesgo:** medio: publicar en la organización de los demás recorridos los frenaría. Usa una organización propia, como
  `e2e/tests/clave-y-sesion.spec.ts`
- **Qué hacer:** publicar, activar aceptando, y que quien ya estaba vea lo que le falta y lo acepte.
- **Listo cuando:** pasa contra la app levantada, dos veces seguidas, con los demás recorridos en verde + gate en verde.
- **Evidencia:** `e2e/tests/terminos.spec.ts`. El vencimiento del plazo queda en los tests con el reloj de prueba.
- **Tamaño estimado:** 180 líneas.

**Comprobada el 2026-12-24.** Contra la app levantada con una base y una casilla propias: `npx playwright test` dos veces
seguidas, 80 en verde y 1 salteado (el del tutor) en cada una, sin líneas `ERROR` en el log.

| Criterio | Test | Rotura |
|---|---|---|
| Publicar, activar aceptando, ver lo que falta y aceptarlo | `e2e/tests/terminos.spec.ts` | `GET /auth/me` sin `terms`: el recorrido falla |

El vencimiento del plazo y el aviso en la campana (T6) no los toca este recorrido: quedan en los tests del backend.
