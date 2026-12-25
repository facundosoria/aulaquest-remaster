# Ajustes de la organización

Leer cómo quiere la organización que se muestre todo (idioma, zona horaria, formatos de fecha y
números, límites de los reportes, logo, favicon, gráfico por defecto) y cambiarlo.

## Partes

- Leer los ocho, con su valor vigente: `GET /api/v1/administration/settings`.
- Cambiar uno: `PUT /api/v1/administration/settings/{key}` con `{value}`. En `SYS-07` (logo) y
  `SYS-08` (favicon), `null` borra la imagen.
- Desde otro módulo: `administration.spi.OrganizationSettings.current()` (sin logo ni favicon).
  Lee la organización del hilo.

## Cómo se llega

Pantalla (modo monolito): Los ajustes de la organización están en `/admin/system-settings`.

Solo backend, con sesión (ver [`iniciar-sesion.md`](iniciar-sesion.md)).

| Endpoint | Acceso | Quién |
|---|---|---|
| Leer | `@Authenticated` | Cualquier usuario con sesión |
| Cambiar | `administration.settings.write` | Administrador |

Código: `backend/.../administration` (`SettingController`, `SettingService`, reglas en
`domain/rules/SettingRules`).

## Cómo se prueba

Después de entrar como `admin@demo.test` guardando las cookies en `admin.jar`:

```
curl -b admin.jar http://localhost:8080/api/v1/administration/settings
curl -b admin.jar -X PUT http://localhost:8080/api/v1/administration/settings/SYS-03 \
  -H 'Content-Type: application/json' -d '{"value":"yyyy-MM-dd"}'
```

Los tests que la recorren son `AjustesIT` y `SettingRulesTest` (reglas, imágenes falsas y SVG con
contenido activo, sin base): desde `backend/`, `./mvnw verify -Dmodulo=administration`.

## Qué prueba que funciona

- Un alumno recibe los ocho ajustes (`SYS-01` a `SYS-05`, `SYS-07` a `SYS-09`) con versión 1 y
  `updatedAt: null` mientras nadie los cambió.
- `PUT` de `SYS-03` a `yyyy-MM-dd` responde 200 con `version: 2`; con `HH:mm` (sin día, mes ni año)
  responde 400 con `errors`.
- Un logo PNG real en `data:image/png;base64,…` se guarda; un SVG con `<script>` o un "PNG" que no
  empieza con la firma de PNG responden 400.

## Cuidados

- Las imágenes van en un `data:` URL en base64, de hasta 512 KB: no hay subida de archivos todavía.
- El SVG se lee con el parser XML de la JDK y se rechaza si está mal formado (eso incluye
  entidades con nombre como `&colon;`), si trae DOCTYPE (también el de SVG 1.1, que pone
  Illustrator: hay que sacarlo) o instrucciones de proceso, o si la raíz no es `svg` en el
  namespace de SVG. Adentro, con cualquier prefijo o namespace y sin importar mayúsculas: nada de
  `script`, `foreignObject`, `iframe`, `embed`, `object` ni elementos de HTML; ningún atributo
  `on…`; ningún `href` (ni `xlink:href`) que, sin espacios ni caracteres de control, empiece con
  `javascript:`, `vbscript:` o `data:` (un SVG con una imagen incrustada en `data:` no pasa: subila
  como PNG); y ninguna animación (`set`, `animate`…) que cambie un `href` o un `on…`.
- No hay historial de ajustes (como en el sistema viejo); cada cambio sube la versión.
- `SYS-06` ya no existe: los dominios de correo son el parámetro `PAR-26`.
- Docente, gestor y alumno reciben 403 al cambiar.
