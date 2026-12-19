# Plan: parámetros y ajustes de la organización

Tamaño de partida (`services/backoffice`, contexto `administration`, contado el 2026-12-19): 239
archivos y 20.912 líneas de código de producción; 164 archivos de test con 47.122 líneas y 1.715
tests. El servicio entero tiene 803 archivos (71.066 líneas), 539 archivos de test (143.265
líneas, unos 5.470 tests) y 74 migraciones. De lo de `administration`, esta spec se queda con
parámetros y ajustes; LLM, Git, auditoría, outbox e idempotencia quedan afuera.

## Enfoque

- **Una regla pura por tipo de valor.** `ParameterRules` recibe la definición y el valor y
  devuelve la lista de errores. No conoce Spring ni la base. Se prueba con unitarios caso por
  caso; el endpoint `/validate` y el `PUT` usan la misma.
- **Catálogo en una tabla global sembrada por migración**, como hoy, pero una sola: la definición.
  El valor de fábrica vive en la definición. *Cambia* respecto de las dos tablas viejas
  (`global_parameter` y `parameter_definition`) que repetían nombre, tipo y valor.
- **El valor propio de la organización es una fila con `@TenantId`**: el aislamiento lo hace
  Hibernate, como en `identity`. Sin fila, vale el de fábrica.
- **Los demás módulos preguntan por el `spi`**, en el momento y dentro de su transacción. No hay
  copias, cachés ni eventos.
- **Los permisos de cada módulo se declaran en su módulo.** `platform.spi.security` suma
  `PermissionGrants`; `identity` junta todas las implementaciones al armar el usuario del pedido.
  Es la primera tarea porque `courses` y `reporting` la necesitan también.

## Contratos

### API (`/api/v1/administration`)

| Endpoint | Acceso | Entra | Sale |
|---|---|---|---|
| `GET /parameters?kind=` | `administration.parameters.read` | `kind`: `COURSE` o `SYSTEM`, opcional | 200 `[ParameterResponse]` ordenado por clave |
| `GET /parameters/course-defaults` | `administration.parameters.read` | — | 200 `[ParameterResponse]` solo de curso |
| `GET /parameters/{key}` | `administration.parameters.read` | — | 200 `ParameterResponse` o 404 |
| `PUT /parameters/{key}` | `administration.parameters.write` | `{value, reason?}` | 200 `ParameterResponse` |
| `DELETE /parameters/{key}` | `administration.parameters.write` | — | 200 `ParameterResponse` (el de fábrica) |
| `GET /parameters/{key}/history?page=&size=` | `administration.parameters.write` | — | 200 `PageResponse<ParameterChangeResponse>` |
| `POST /parameters/{key}/validate` | `administration.parameters.read` | `{value}` | 200 `{valid, errors: [{field, message}]}` |
| `GET /settings` | `@Authenticated` | — | 200 `[SettingResponse]` |
| `PUT /settings/{key}` | `administration.settings.write` | `{value}` (puede ser `null` en logo y favicon) | 200 `SettingResponse` |

- `ParameterResponse`: `{key, name, description, kind, valueType, scope, editable, value,
  version, updatedAt, updatedBy}`. `editable` es `false` en los de alcance plataforma.
- `ParameterChangeResponse`: `{version, value, previousValue, reason, changedBy, changedAt}`.
  `previousValue` de la versión 2 es el valor de fábrica.
- `SettingResponse`: `{key, name, value, version, updatedAt}`. `value` va como texto o como objeto
  según el ajuste (`SYS-05` es objeto).
- El catálogo tiene menos de 30 parámetros: el listado no se pagina. *Cambia:* el sistema viejo
  tenía dos formas (lista y página) según los parámetros del pedido.

### Errores (`ProblemType`)

No hacen falta tipos nuevos: `VALIDATION_ERROR` (400, con `errors`), `FORBIDDEN` (403, alcance
plataforma), `NOT_FOUND` (404), `CONFLICT` (409, volver a fábrica sin valor propio) y
`CONCURRENT_MODIFICATION` (409).

### Permisos (`administration.entidad.accion`)

| Permiso | Roles | Sistema viejo |
|---|---|---|
| `administration.parameters.read` | administrador, docente | `backoffice.parameter.read` |
| `administration.parameters.write` | administrador | `backoffice.parameters.write` |
| `administration.settings.write` | administrador | `backoffice.settings.write` |

### Entre módulos

`platform.spi.security` (nuevo, tarea T1):

```java
public interface PermissionGrants {          // lo implementa cada módulo
    Set<String> forRole(String role);        // "ADMIN", "GESTOR", "PROFESSOR", "STUDENT"
}
```

`identity` suma a `IdentityPermissions.of(role)` lo que devuelven todas las implementaciones, en
`SessionIssuer` y en `SessionService`. Un permiso que no sigue `modulo.entidad.accion` o cuyo
prefijo no es el módulo que lo declara hace fallar el arranque (y un test).

`administration.spi` (nuevo):

```java
public final class ParameterKeys { public static final String MAX_RETRIES = "PAR-13"; ... }

public interface Parameters {
    <T> T effective(String key, Class<T> type);   // organización del hilo (TenantScope)
    Map<String, Object> courseDefaults();          // los de curso, para courses
}

public interface OrganizationSettings {
    SettingsView current();                        // idioma, zona, formatos, límites de reportes
}
```

- Sin organización en el hilo, `effective` lanza un error: nunca devuelve el de otra.
- `type` puede ser `Integer`, `Long`, `BigDecimal`, `Boolean`, `String`, `List` o `Map`. Un tipo
  que no corresponde es un error de programación (`IllegalArgumentException`), no un 400.
- `administration` no usa a ningún otro módulo.

### Datos (prefijo `administration_`)

- `administration_parameter_definition` (global, `@GlobalEntity("catálogo de la plataforma")`):
  key (PK), name, description, owner_module, kind (`COURSE`/`SYSTEM`), value_type, rules (jsonb),
  default_value (jsonb), scope (`PLATFORM`/`ORGANIZATION`), status (`ACTIVE`/`DEPRECATED`).
- `administration_parameter_value` (por organización): id, organization_id, key, value (jsonb),
  version, updated_by, updated_at. Único `(organization_id, key)`. Con `@Version` para el criterio
  18.
- `administration_parameter_change` (por organización): id, organization_id, key, version, value,
  reason, changed_by, changed_at. Único `(organization_id, key, version)`.
- `administration_setting_definition` (global): key (PK), name, description, default_value,
  value_type (`TEXT`/`JSON`).
- `administration_setting_value` (por organización): id, organization_id, key, value, version,
  updated_by, updated_at. Único `(organization_id, key)`.

Catálogo sembrado (valores de fábrica, tomados de las migraciones V35, V43 y V166 del sistema
viejo):

| Clave | Qué | Tipo | Alcance | Fábrica | Regla |
|---|---|---|---|---|---|
| PAR-01 | XP base por dificultad | curso | org | `{easy:100, medium:250, hard:500}` | XP por dificultad |
| PAR-02 | XP de desafíos personalizados | curso | org | `{low:10, medium:20, high:30}` | XP por dificultad |
| PAR-03 | Monedas por desafío | curso | org | `{mandatory:100, optional:50}` | montos |
| PAR-04 | Variación por calidad y tiempo | curso | org | 15 | 0 a 100 |
| PAR-05 | Ajuste por uso de IA | curso | org | 20 | 0 a 100 |
| PAR-06 | Precio de una vida | sistema | org | 300 | 1 a 2.147.483.647 |
| PAR-07 | Precio de equipamiento | sistema | org | `{avatarBorder:150, badgeGlow:300, titleColor:500}` | montos |
| PAR-08 | XP para desbloquear | curso | org | 500 | 1 a 2.147.483.647 |
| PAR-09 | Curva de niveles | curso | org | 10 niveles, de 0 a 12.000 | curva |
| PAR-10 | Muestreo de auditoría de IA | sistema | plataforma | 10 | 0 a 100 |
| PAR-11 | Umbral anti-fuga | sistema | plataforma | 70 | 0 a 100 |
| PAR-12 | Vidas iniciales y máximo | curso | org | `{initial_lives:3, max_lives:3}` | vidas |
| PAR-13 | Máximo de reintentos | curso | org | 3 | 1 a 2.147.483.647 |
| PAR-14 | Tolerancia de calibración | sistema | org | `{average:5, dimension:10}` | tolerancia |
| PAR-15 | Recalibración periódica | sistema | org | `"mensual"` | texto no vacío |
| PAR-16 | Retención académica (años) | sistema | org | 5 | 1 a 2.147.483.647 |
| PAR-17 | Preaviso de retención (días) | sistema | org | 90 | 1 a 2.147.483.647 |
| PAR-18 | Mínimo de respuestas de encuesta | sistema | org | 5 | 1 a 2.147.483.647 |
| PAR-19 | Penalidad por entrega tardía | curso | org | 30 | 0 a 100 |
| PAR-20 | Ventana de entrega tardía (horas) | curso | org | 48 | 1 a 168 |
| PAR-22 | Desafíos personalizados por día | sistema | org | 3 | 1 a 20 |
| PAR-24 | Vencimiento de sesión (minutos) | sistema | plataforma | 30 | 1 a 2.147.483.647 |
| PAR-26 | Dominios de correo institucional | sistema | org | `[]` | dominios |
| PAR-27 | Dispositivos de confianza | sistema | plataforma | 5 | 0 a 10 |

La curva de `PAR-09` es la de la migración V35 vieja (`level_1: 0` … `level_10: 12000`).

## Qué se toca

| Parte | Cambio |
|---|---|
| `platform.spi.security` | `PermissionGrants` |
| `identity.application` | `SessionIssuer` y `SessionService` suman los permisos de los módulos |
| `administration` (las cinco capas) | Todo lo de esta spec |
| `db/migration/administration` | Una migración: cinco tablas y la siembra del catálogo y los ajustes |
| Tests de `architecture` | Ninguna regla nueva; el módulo tiene que pasar las que hay |
| `docs/mapa-funcionalidades` | Parámetros y ajustes de la organización |

## Cómo se verifica

| Criterio | Verificación |
|---|---|
| 1 a 5, 8, 9 | `ParametrosIT` |
| 6, 7 | `ParameterRulesTest` (cada regla, con sus bordes) y un caso de cada uno en `ParametrosIT` |
| 10, 11, 15 | `ParametrosIT` y `AjustesIT`, con cada rol de la organización de prueba |
| 12 a 14 | `AjustesIT`; `SettingRulesTest` (cada ajuste, imágenes falsas y SVG con contenido activo) |
| 16 | `ParametrosIT` con dos organizaciones de prueba |
| 17 | `ParametrosIT`: una sonda anidada que llama a `Parameters.effective` dentro de un pedido |
| 18 | `ParameterValueTest` (la versión sube de a uno) y un caso en `ParametrosIT` con dos hilos |
| Permisos de los módulos | `PermissionGrantsTest` (nombre mal formado, prefijo ajeno) y `CuentasIT` de `identity` sigue verde |

## Riesgos

- **El catálogo tiene reglas que el sistema viejo fue agregando en 180 migraciones.** Las de esta
  spec salen de `*Rules.java` del sistema viejo; si falta una, se nota cuando la ola B use el
  parámetro. Cada regla lleva su unitario con los mismos bordes.
- **Tocar `identity` desde otro módulo.** T1 cambia dos clases de `identity`. Corre sola, antes que
  las tareas de `courses` y `reporting` que la usan, y su gate corre `identity` completo.
- **Leer un parámetro por cada uso.** Son lecturas por clave única; si un módulo lee muchos en un
  bucle, conviene `courseDefaults()` o una lectura de varios. Se mide cuando aparezca.
- **Imágenes en la base.** Logo y favicon van como `data:` de hasta 512 KB en una columna de texto,
  como hoy. Si pesa, pasan al storage de `platform` cuando exista.
