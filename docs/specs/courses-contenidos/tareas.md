# Tareas: secciones, enlaces y archivos

**T1, T2, T9 y T3 aprobadas por el dueño el 2026-12-24;** la segunda entrega, todavía no. Identificador para el gate: `courses-contenidos/T<n>`. Cada tarea es un pull request de unas
400 líneas con sus tests.

**Primera entrega:** T1 → T2 → T9 → T3. **Segunda:** T4 (independiente) → T5 → T6 → T10 → T7 → T8; T6 espera además a T9.

**T1 va antes que `courses-padron-e-invitaciones/T2`**: las dos tocan `CoursesPermissions` y `CoursesPermissionGrants`. La
fecha de cada migración tiene que ser posterior a la última de `develop` al juntar (hoy `V202612240100`).

Todas pueden anotar en `docs/remaster/PLAN.md` §11 y §12, en `docs/fallos.md`, en el mapa y en este archivo. Cada
criterio se entrega con su test y una rotura a propósito que ese test atrapa. No se cambian tests que ya existen. Los
archivos de prueba se arman en el test: no se sube material de nadie.

## T1 — Secciones

- **Depende de:** ninguna
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** medio
- **Qué hacer:** tabla, crear (al final de la lista), editar, borrar y listar; permisos `courses.contents.*`.
- **Listo cuando:** criterios 1, 4, 5, 6 y 7 en lo de secciones + gate en verde.
- **Evidencia:** `SeccionesIT`; rotura: mostrar las ocultas al alumno.
- **Tamaño estimado:** 380 líneas.
- **Estado (2026-12-24):** hecha; los criterios, en lo de secciones.

  | Criterio | Estado | Test (`SeccionesIT`) | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 1 | comprobado | `nace_oculta_...` | mostrar las ocultas en la lista; la oculta sin 404 por su dirección |
  | 4 | comprobado | `la_seccion_101_...`, `los_textos_...` | tope corrido en uno; contar sin normalizar; aceptar cualquier carácter |
  | 5 | comprobado | `el_material_lo_ven_...`, `quien_daba_la_cohorte_...` | leer sin papel ni inscripción; que el de solo lectura escriba |
  | 6 | comprobado | `con_la_cohorte_archivada_...`, `editar_mientras_se_borra_...` | no mirar el estado |
  | 7 | comprobado | `de_dos_que_editan_...` | no mirar la versión; escribir sin bloquear la cohorte |

  Se sumó `GET /sections/{id}`, que no está en la tabla de `plan.md`: el criterio 1 pide el 404 por su dirección.

## T2 — Enlaces

- **Depende de:** T1
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** medio, un enlace puede ser contenido activo
- **Qué hacer:** contenidos de tipo enlace, con la dirección leída con `URI`, como en `RoadmapLimits`, y además rechazando
  usuario o clave adentro, que `RoadmapLimits` deja pasar.
- **Listo cuando:** criterios 1, 3, 4 y 7 + gate en verde.
- **Evidencia:** `LinkRulesTest`, `ContenidosIT`; roturas: aceptar cualquier esquema, no mirar usuario y clave.
- **Tamaño estimado:** 360 líneas.
- **Estado (2026-12-24):** hecha; los criterios, en lo de enlaces.

  | Criterio | Estado | Test | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 1 | comprobado | `ContenidosIT.los_enlaces_aparecen_en_orden_...` | la lista en orden inverso; borrar la sección y dejar sus enlaces |
  | 3 | comprobado | `LinkRulesTest`, `ContenidosIT.un_enlace_o_un_texto_...` | aceptar cualquier esquema; no mirar usuario y clave; aceptar cualquier carácter; largo corrido en uno |
  | 4 | comprobado | `ContenidosIT.el_contenido_101_...`, `un_enlace_o_un_texto_...` | tope corrido en uno |
  | 7 | comprobado | `ContenidosIT.el_segundo_que_edita_...` | no mirar la versión; escribir sin bloquear la cohorte |

## T9 — Ordenar

- **Depende de:** T2
- **Puede tocar:** `courses`, sus tests, mapa
- **No puede tocar:** otros módulos
- **Riesgo:** bajo
- **Qué hacer:** los dos `PUT` de orden, de secciones y de contenidos, con la cohorte bloqueada.
- **Listo cuando:** criterios 2, 5 y 6 en ordenar + gate en verde.
- **Evidencia:** `OrdenarMaterialIT`; rotura: aceptar una lista incompleta.
- **Tamaño estimado:** 180 líneas.
- **Estado (2026-12-24):** hecha.

  | Criterio | Estado | Test (`OrdenarMaterialIT`) | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 2 | comprobado | `una_lista_de_menos_de_mas_...`, `el_orden_nuevo_se_guarda_...` | aceptar una lista incompleta, repetida o ajena; no guardar el orden |
  | 5 | comprobado | `solo_ordena_quien_escribe_...` | ordenar con permiso de lectura |
  | 6 | comprobado | `solo_ordena_quien_escribe_...` | ordenar sin el control de escritura, que es el que mira el archivo |

  Ordenar toma la cohorte (`ordenar_mientras_alguien_agrega_...`). Lo que cambia de lugar cambia de versión: quien
  lo tenía abierto recibe 409 al guardar y vuelve a cargar.

## T3 — Recorrido de la primera entrega

- **Depende de:** T9
- **Puede tocar:** `e2e`, mapa
- **No puede tocar:** `backend`
- **Riesgo:** bajo
- **Qué hacer:** docente arma dos secciones, el alumno ve la visible y no la oculta.
- **Listo cuando:** pasa contra la app levantada + gate en verde.
- **Evidencia:** `e2e/tests/material-del-curso.spec.ts`.
- **Tamaño estimado:** 150 líneas.
- **Estado (2026-12-24):** hecha. Contra la app levantada con base nueva: `material-del-curso.spec.ts` y `material.spec.ts`, dos
  corridas en verde y sin `ERROR` en el log. El gate va en el pull request.

## T4 — Reconocer el tipo de un archivo

- **Depende de:** ninguna
- **Puede tocar:** `platform/spi/files`, `platform/domain`, sus tests
- **No puede tocar:** el resto
- **Riesgo:** alto, regla de seguridad
- **Qué hacer:** `FileTypes`, con la lista de lo permitido.
- **Listo cuando:** criterio 9 y un ZIP que se infla sin límite + gate en verde.
- **Evidencia:** `FileTypesTest`; roturas: mirar solo la extensión, no buscar macros.
- **Tamaño estimado:** 350 líneas.
- **Estado (2026-12-24):** hecha; del criterio 9, lo del tipo ("no queda nada en el disco" es de T5 y T10).

  | Qué | Estado | Test (`FileTypesTest`) | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 9: HTML, SVG, ZIP cualquiera, macros, nulos | comprobado | `lo_que_no_es_lo_que_dice_...`, `un_office_con_macros_...`, `un_texto_con_nulos_...` | mirar solo la extensión; no mirar el tipo de cada parte; dejar pasar cualquier enlace de afuera; texto con controles; XML con DTD |
  | ZIP que se infla | comprobado | `un_zip_que_se_infla_...` | sin tope de tamaño; sin tope de entradas |
  | Índices anidados o enormes | comprobado | `indices_y_relaciones_muy_anidados_...` | sin tope de profundidad; sin tope de elementos |
  | Codificación que no existe | comprobado | `una_codificacion_que_no_existe_...` | dejar salir la falla de lectura |
  | Macros u OLE declarados como otra cosa | comprobado | `cada_parte_empieza_...`, `solo_valen_las_relaciones_...`, `el_libro_incrustado_...` | no mirar OLE ni `MZ`; no mirar XML ni imagen; sin lista de relaciones; no abrir el incrustado; dos niveles |
  | Índice y nombres tramposos | comprobado | `el_indice_las_entradas_...` | `.rels` con otro tipo; entradas repetidas; unidad en el nombre; sin `PK`; sin `WEBP` |
  | Afuera solo enlace y plantilla local, y el motivo | comprobado | `afuera_solo_apuntan_...`, `una_imagen_enlazada_...` | destino absoluto interno; cualquier plantilla; modo raro; sin motivo |
  | Un ZIP disfrazado de fuente, impresora, propiedad o video | comprobado | `un_zip_solo_entra_como_el_libro_...` | no mirar `PK` |
  | Tope a índice y relaciones juntos | comprobado | `el_indice_y_las_relaciones_juntos_...` | sin tope a la suma |
  | Enlaces: web, correo o el mismo documento | comprobado | `un_enlace_solo_lleva_...` | aceptar cualquier enlace |
  | Windows-1252 solo si no es UTF-8 | comprobado | `un_texto_en_windows_1252_...` | probarlo también tras un control |
  | Windows-1252 | comprobado | `un_texto_en_windows_1252_...` | solo UTF-8 |
  | Con el corpus público de Apache POI (659 DOCX, XLSX y PPTX, fuera del repo) | comprobado: 529 aceptados, ninguna excepción | | |
  | Con documentos reales de Word, Excel o PowerPoint | no pude comprobar | | |

## T5 — Guardar en el disco

- **Depende de:** T4 y el sí del dueño a la pregunta 1
- **Puede tocar:** `platform` (`spi/files`, `infrastructure/files`), configuración, `backend/README.md`, sus tests
- **No puede tocar:** `platform/infrastructure/security`, otros módulos
- **Riesgo:** alto
- **Qué hacer:** `FileStore` en disco, espacio libre, tope de transferencias en total y por persona, y tiempo máximo.
- **Listo cuando:** criterios 13, 15, 16 y 17 en lo que es de `platform` + gate en verde.
- **Evidencia:** `DiskFileStoreTest`, `TransferenciasTest`; roturas: usar el nombre del usuario en la ruta, no borrar el
  temporal, no soltar el lugar al cortar una bajada.
- **Tamaño estimado:** 420 líneas.
- **Estado (2026-12-24):** hecha, en lo que es de `platform`.

  | Qué | Estado | Test | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 13: nada del nombre en la ruta | comprobado | `DiskFileStoreTest.guarda_con_su_propio_nombre_...` | `FileStore` no recibe ningún nombre; guardar fuera de `<2 letras>/<id>` |
  | 15: cortado al subir no queda a medias | comprobado | `lo_que_se_rechaza_o_se_corta_...` | no borrar el temporal |
  | 15: limpiar lo viejo de `tmp` | no hecho: es de T7 | | |
  | 16: 10, 4, 2 por persona y 10 minutos | comprobado sin HTTP; por el endpoint es de T6 | `TransferenciasTest` | no soltar el lugar; sin tope por persona; sin tiempo máximo |
  | Disco lleno o carpeta que desaparece al subir: 503 | comprobado, simulando la falla; con un disco lleno de verdad lo vio la revisión (daba 500) | `DiskFileStoreTest.una_falla_del_disco_...` | dejar salir la falla; crear la carpeta que falta |
  | Dos subidas que estrenan la misma subcarpeta | comprobado | `DiskFileStoreTest.dos_subidas_que_estrenan_...` | no tolerar que ya exista |
  | La carpeta se fuerza a disco después de mover | no pude comprobar: Windows no deja abrirla y un corte de luz no se prueba | | |
  | 17: sin carpeta arranca | comprobado; el 503 al subir es de T10 | `ArchivosApagadosIT`, `sin_carpeta_o_...` | dar por disponible sin carpeta |

## T6 — Bajar

- **Depende de:** T9, T5
- **Puede tocar:** `courses`, su migración, sus tests, mapa
- **No puede tocar:** `platform`
- **Riesgo:** alto, quién ve los archivos; lectura completa
- **Qué hacer:** las columnas y el `CHECK` de archivos, y `GET /contents/{id}/file`. Los tests ponen el archivo con
  `FileStore`: todavía no se puede subir.
- **Listo cuando:** criterios 8 y 12 en bajar, y 16 y 17 por el endpoint + gate en verde.
- **Evidencia:** `BajarArchivoIT`; roturas: no mirar la inscripción al bajar, servirlo sin `attachment`.
- **Tamaño estimado:** 270 líneas.
- **Estado (2026-12-24):** hecha, sin probar con la aplicación levantada (se prueba con la subida, en T10).

  | Criterio | Estado | Test (`BajarArchivoIT`) | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 8, bajar | comprobado | `el_alumno_que_cursa_lo_baja_...` | servirlo sin `attachment`; sin `Content-Security-Policy` |
  | 12 | comprobado | `no_baja_nada_quien_no_cursa_...` | no mirar la inscripción; servir lo de una sección oculta |
  | 16, por el endpoint | comprobado, con los lugares tomados por el test; no con bajadas lentas de verdad | `sin_lugar_entre_las_transferencias_...` | no soltar el lugar al terminar |
  | 17, por el endpoint | comprobado | `sin_carpeta_o_sin_el_archivo_...` | |

  Los tests de integración usan `SwitchableFiles` (en `src/test`, paquete de `platform`): el `FileStore` configurado,
  que un test prende sobre `target/archivos-test` mientras corre. No toca código de `platform` ni el contexto único.

## T10 — Subir, y anotar lo que se borra

- **Depende de:** T6
- **Puede tocar:** `courses`, su migración, `BodyLimitFilter` (solo sumar la ruta), `max-swallow-size`, sus tests, mapa
- **No puede tocar:** el resto de `platform/infrastructure/security`
- **Riesgo:** alto, entrada de afuera y migración; lectura completa
- **Qué hacer:** subir, el cupo, y `courses_deleted_file`: desde el primer archivo que se puede subir, borrar un contenido o
  una sección anota cuándo.
- **Listo cuando:** criterios 8 a 13 y 17, y del 14 el 404, el cupo y la anotación + probado con la app levantada + gate en
  verde.
- **Evidencia:** `ArchivosIT`; roturas: contar el cupo sin bloquear, borrar la sección sin anotar sus archivos.
- **Tamaño estimado:** 380 líneas.
- **Estado (2026-12-24):** hecha.

  | Criterio | Estado | Test (`ArchivosIT`) | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 8 | comprobado, también con la app levantada | `lo_que_sube_el_docente_...` | (las de T6) |
  | 9 | comprobado; el DOCX con macros, en `FileTypesTest` | `lo_que_no_es_lo_que_dice_...` | no mirar el tipo |
  | 10 | comprobado | `hasta_20_mb_justos_...` | la ruta con 1 MB |
  | 11 | comprobado, con hilos | `el_cupo_es_de_la_cohorte_...`, `el_cupo_se_vuelve_a_mirar_...` | contar sin bloquear; no volver a mirar; no borrar lo rechazado |
  | 12 | comprobado en T6 | `BajarArchivoIT` | |
  | 13 | comprobado | `lo_que_no_es_lo_que_dice_...` | nombre sin revisar |
  | 14: 404, cupo y anotación | comprobado; los 7 días son de T7 | `borrar_un_contenido_o_su_seccion_...` | no anotar al borrar la sección o el contenido |
  | 16 | comprobado a mano con la app levantada: diez bajadas que no leen, la once 503 con `Retry-After: 30` y las secciones de otra cohorte en 29 ms. Los 10 minutos, en `TransferenciasTest` | | |
  | 17 | comprobado | `solo_sube_quien_escribe_...` | |

  Probado con la aplicación levantada y una carpeta en `D:`: subir, bajar idéntico con sus encabezados, los rechazos
  (400, 403, 404, 413, 415), el cupo y el borrado.

## T7 — Borrar y limpiar

- **Depende de:** T10
- **Puede tocar:** `platform` (la limpieza), `courses` (`FileReferences`), sus tests; en `identity`, solo la clase que
  implementa `AllOrganizations` y su consulta de solo lectura (§11 n.º 833)
- **No puede tocar:** los endpoints
- **Riesgo:** alto, borra archivos
- **Qué hacer:** la tarea nocturna como en `plan.md`. **Mira todas las organizaciones** antes de borrar. Y al arrancar,
  si la carpeta está vacía y la base tiene archivos, avisar en el log: es un disco sin montar o perdido.
- **Listo cuando:** criterios 14 y 15, y que con una carpeta vacía o un módulo que falla no borra nada, y un test con dos
  organizaciones que tienen archivos en uso y borrados + gate en verde.
- **Evidencia:** `LimpiezaDeArchivosIT`, con un archivo subido 60 días antes; roturas: contar los 7 días desde la subida, mirar una sola
  organización, seguir si un módulo falla.
- **Tamaño estimado:** 330 líneas.
- **Estado (2026-12-24):** hecha.

  | Criterio | Estado | Test | Rotura que lo pone en rojo |
  |---|---|---|---|
  | 14: los 7 días cuentan desde el borrado | comprobado | `LimpiezaDeArchivosIT`, `borra_lo_anotado_...` | contar desde la subida |
  | 15: lo cortado se borra y la limpieza cortada termina | comprobado | `borra_lo_anotado_...`, `lo_que_dejo_una_limpieza_cortada_...` | no borrar los temporales; no sacar lo que ya no está |
  | 15: mira todas las organizaciones | comprobado, con una suspendida | `LimpiezaDeArchivosIT` | solo las activas; una sola |
  | Si un módulo falla o no hay organizaciones, nada | comprobado | `si_una_pregunta_falla_...` | seguir tras la falla |
  | Carpeta vacía, ajena o incompleta, o base que no conoce nada: nada | comprobado | `si_falta_un_archivo_en_uso_...`, `si_la_base_no_conoce_...` | sin cada uno de los dos controles |
  | Aviso al arrancar | comprobado el control; el texto en el log, no | `al_arrancar_nota_...` | no mirar la base |
  | Cohorte dada de baja: lo que no está anotado queda | comprobado | `LimpiezaDeArchivosIT`, `con_dos_organizaciones_...` | |

  No hay organizaciones "dadas de baja": solo activas y suspendidas.

  Menores de la revisión de T6 y T10 (§11 n.º 834, 860 y 861):

  | Criterio | Estado | Test | Rotura que lo pone en rojo |
  |---|---|---|---|
  | Dar de baja una cohorte anota sus archivos y a los 7 días salen del disco | comprobado | `LimpiezaDeArchivosIT`, `dar_de_baja_una_cohorte_...` | no anotar; no sacar la fila |
  | La baja no toca los enlaces (§11 n.º 834) | comprobado | `dar_de_baja_una_cohorte_no_toca_sus_enlaces` | sacar el control de tipo en `CohortService.delete` |
  | Lo que entra mientras se la da de baja también se anota | comprobado | `un_archivo_que_entra_mientras_...` | no tomar la cohorte |
  | Ante una falla que no es un rechazo, el archivo queda hasta la limpieza | comprobado | `si_la_base_falla_al_guardar_...` | borrar ante cualquier falla |
  | El permiso se mira antes de recibir el cuerpo | comprobado | `TransferenciasArchivosIT`, `a_quien_no_puede_subir_...` | no mirarlo antes |
  | Tiempo máximo al subir y al bajar, y la bajada cortada cierra la conexión | comprobado, con el reloj adelantado | `una_subida_que_pasa_...`, `una_bajada_que_pasa_...` | sin el tiempo en cada una; sin `Connection: close` |

  Corrección tras la revisión (§11 n.º 875 y 876), en `FileCleanupTest`:

  | Criterio | Estado | Test | Rotura que lo pone en rojo |
  |---|---|---|---|
  | Carpeta de otra instalación, base restaurada vieja y módulo sin `FileReferences`: no se borra lo desconocido | comprobado | `una_base_con_un_solo_archivo_...`, `una_base_restaurada_...`, `un_modulo_que_no_contesta_...` | sin el tope |
  | El tope justo se borra y con uno más, ninguno | comprobado | `el_tope_justo_...`, `el_tope_de_desconocidos_...` | `>=` en vez de `>` |
  | Lo anotado se sigue limpiando | comprobado | `un_modulo_que_no_contesta_...` | frenar toda la limpieza |
  | Lo anotado que sigue en uso no se borra | comprobado | `lo_anotado_que_sigue_en_uso_...` | borrar lo anotado sin mirar el uso |
  | No se siguen subcarpetas enlazadas | comprobado con una unión de Windows | `una_subcarpeta_que_es_un_enlace_...` | volver a `Files::isDirectory` |
  | Al borrar un desconocido el log dice cuál | comprobado | `al_borrar_un_desconocido_...` | sin el aviso |
  | Al frenar, la cantidad y hasta 20 ids | comprobado | `cuando_frena_el_error_...` | sin los ids; sin el tope de 20 |

## T8 — Copia, restauración y recorrido

- **Depende de:** T7
- **Puede tocar:** `backend/README.md`, `e2e`, mapa
- **No puede tocar:** `backend/src`
- **Riesgo:** medio
- **Qué hacer:** los pasos de copia y restauración, probados, y el recorrido de subir y bajar.
- **Listo cuando:** criterio 18 + gate en verde.
- **Evidencia:** la restauración hecha, con lo que se vio; `e2e/tests/material-del-curso.spec.ts`.
- **Tamaño estimado:** 200 líneas.
- **Estado (2026-12-24):** hecha.

  | Criterio | Estado | Cómo se comprobó |
  |---|---|---|
  | 18: copia y restauración | comprobado | Base y carpeta de prueba en `D:`: 2 archivos subidos por la app, `pg_dump`, copia, borrado de las dos, `pg_restore` en base vacía y copia a carpeta vacía; las 2 bajadas idénticas y el cupo 54.000 |
  | Restaurar la base sin la carpeta se nota | comprobado | El log avisó que la carpeta está vacía; con la carpeta copiada, ningún aviso |
  | Recorrido de subir y bajar | comprobado | `material-del-curso.spec.ts`, 13 de 13, con la reserva de disco puesta |
  | El disparo de las 3:30 | no pude comprobar | La tarea se prueba llamándola |

  Tras la revisión: el README dice con qué usuario copiar en Linux y qué código de `robocopy` es falla (tomado de la
  revisión, que lo corrió; no lo repetí en Linux), y el recorrido se saltea solo sin `AULAQUEST_FILES_DIR`.
