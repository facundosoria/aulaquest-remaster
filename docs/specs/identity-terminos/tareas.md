# Tareas: términos legales

**Propuesta, sin aprobar.** Identificador para el gate: `identity-terminos/T<n>`. Cada tarea es un pull request de unas 400
líneas con sus tests.

Orden: T1 → T2 → T3 → T4 → T6. T5 va después de T2 y puede ir en paralelo con T3 y T4.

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
  bloquear la organización, publicar sin guardar la aceptación, no mirar la revisión del borrador.
- **Tamaño estimado:** 420 líneas.

## T2 — Leer y aceptar

- **Depende de:** T1
- **Puede tocar:** `identity`, `platform/spi/error/ProblemType` (solo sumar `terms-outdated`), sus tests, mapa
- **No puede tocar:** el resto de `platform`, la activación
- **Riesgo:** alto, dos endpoints públicos; lectura completa
- **Qué hacer:** leer la vigente y una por número, aceptar, las aceptaciones propias, la lista del administrador con sus
  cantidades, y `TermsPublished`.
- **Listo cuando:** criterios 1 (leer), 5, 11, 17 y 18 + probado con la app levantada + gate en verde.
- **Evidencia:** `TerminosIT`, `AceptarTerminosIT`, `ConstanciaDeTerminosIT`; roturas: mostrar el borrador, aceptar una
  versión vieja, contar en "falta" las cuentas pendientes o dadas de baja, leer la versión de otra organización.
- **Tamaño estimado:** 380 líneas.

## T3 — Aceptar al activar la cuenta

- **Depende de:** T2
- **Puede tocar:** `InvitationService.activate`, `ActivationRequest`, sus tests, mapa
- **No puede tocar:** cómo se invita, `platform`, los tests de activación que ya existen
- **Riesgo:** alto, puerta de entrada; lectura completa
- **Qué hacer:** `termsVersion` en la activación, y la llave `aulaquest.identity.terms.enforced` en ese paso.
- **Listo cuando:** criterios 1 (activar), 6, 7 y 8, y el 16 en activar + los tests actuales sin cambios + gate en verde.
- **Evidencia:** `ActivarConTerminosIT`; roturas: gastar el enlace al rechazar, mirar el número antes que el enlace, activar
  sin guardar la constancia.
- **Tamaño estimado:** 250 líneas.

## T4 — Frenar a quien no aceptó

- **Depende de:** T3
- **Puede tocar:** `platform/spi/security`, `EndpointAccessInterceptor`, `ProblemType` (solo sumar), `SessionService`,
  `AuthController` (`me` y las exenciones), sus tests, mapa, `backend/README.md` (la llave)
- **No puede tocar:** los demás controllers, los permisos
- **Riesgo:** alto, puede dejar afuera a todos; lectura completa
- **Qué hacer:** `TermsRule` (regla pura), `termsPending`, `@AllowedBeforeTerms`, el freno, y el dato en `me`.
- **Listo cuando:** criterios 9, 10 y 12 a 16 + la consulta de más medida y anotada en §12 + probado con la app levantada +
  gate en verde.
- **Evidencia:** `TermsRuleTest`, `FrenoDeTerminosIT`, `NadieAfueraIT`; roturas: mirar solo la última versión, frenar durante
  el plazo, sacar la exención de aceptar, de `me` y de cambiar la clave (una por una), ignorar la llave.
- **Tamaño estimado:** 400 líneas.

## T5 — Avisar en la campana

- **Depende de:** T2
- **Puede tocar:** `notifications`, su migración si el tipo de aviso lo pide, `identity/spi/AccountDirectory` y su
  implementación, sus tests, mapa
- **No puede tocar:** el resto de `identity`
- **Riesgo:** medio, muchos avisos de una vez
- **Qué hacer:** el oyente de `TermsPublished`, de a 500 cuentas, idempotente y sin lanzar.
- **Listo cuando:** criterio 19 con más de 500 cuentas + gate en verde.
- **Evidencia:** `AvisoDeTerminosIT`; roturas: cortar en la primera tanda, avisar dos veces con el evento repetido, avisar a
  pendientes o suspendidas.
- **Tamaño estimado:** 280 líneas.

## T6 — De punta a punta

- **Depende de:** T4
- **Puede tocar:** `e2e`, mapa
- **No puede tocar:** `backend`
- **Riesgo:** medio: publicar en la organización de los demás recorridos los frenaría. Usa una organización propia
- **Qué hacer:** publicar, activar aceptando, y que quien ya estaba vea lo que le falta y lo acepte.
- **Listo cuando:** pasa contra la app levantada, dos veces seguidas, con los demás recorridos en verde + gate en verde.
- **Evidencia:** `e2e/tests/terminos.spec.ts`. El vencimiento del plazo queda en los tests con el reloj de prueba.
- **Tamaño estimado:** 180 líneas.
